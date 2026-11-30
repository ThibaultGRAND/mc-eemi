package fr.eemicraft.blocksumo;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;
import org.bukkit.util.Vector;

/**
 * Une partie de Block Sumo (regles facon Hylex), sur l'arene numero idx (decalee de idx * arena-spacing en x).
 * 5 vies, -1 par chute ; dernier en vie gagne, OU rester gold-win-seconds sur le bloc d'or central sans etre touche.
 * Reapparition en hauteur loin des adversaires ; bonus sur le bloc d'or ; evenements : lave qui monte, zone qui retrecit.
 */
final class Game {
    enum State { WAITING, COUNTDOWN, PLAYING, ENDING }

    static final Material[] WOOL = {
        Material.RED_WOOL, Material.BLUE_WOOL, Material.LIME_WOOL, Material.YELLOW_WOOL,
        Material.ORANGE_WOOL, Material.PURPLE_WOOL, Material.CYAN_WOOL, Material.PINK_WOOL,
        Material.WHITE_WOOL, Material.BLACK_WOOL, Material.MAGENTA_WOOL, Material.LIGHT_BLUE_WOOL,
        Material.GREEN_WOOL, Material.BROWN_WOOL, Material.GRAY_WOOL, Material.LIGHT_GRAY_WOOL};
    static final String[] CODE = {"&c", "&9", "&a", "&e", "&6", "&5", "&3", "&d", "&f", "&8", "&d", "&b", "&2", "&6", "&7", "&7"};
    static final NamedTextColor[] TEAM = {
        NamedTextColor.RED, NamedTextColor.BLUE, NamedTextColor.GREEN, NamedTextColor.YELLOW,
        NamedTextColor.GOLD, NamedTextColor.DARK_PURPLE, NamedTextColor.DARK_AQUA, NamedTextColor.LIGHT_PURPLE,
        NamedTextColor.WHITE, NamedTextColor.DARK_GRAY, NamedTextColor.LIGHT_PURPLE, NamedTextColor.AQUA,
        NamedTextColor.DARK_GREEN, NamedTextColor.GOLD, NamedTextColor.GRAY, NamedTextColor.GRAY};
    static final String[] COLOR_NAME = {"rouge", "bleue", "vert clair", "jaune", "orange", "violette", "cyan", "rose",
        "blanche", "noire", "magenta", "bleu clair", "verte", "marron", "grise", "gris clair"};

    static final class Fighter {
        final UUID id;
        final String name;
        final int color;
        int lives;
        int kills;
        /** Eliminations depuis sa derniere chute (serie). */
        int streak;
        boolean alive = true;
        boolean gone;
        UUID lastHitter;
        long lastHitAt;
        long protectUntil;
        /** Temps passe d'affilee sur le bloc d'or (ticks). */
        int goldTicks;

        Fighter(UUID id, String name, int color) {
            this.id = id;
            this.name = name;
            this.color = color;
        }

        String colored() {
            return CODE[color] + name;
        }
    }

    final EemiBlockSumo pl;
    final int idx;
    final int ox;
    State state = State.WAITING;
    final Map<UUID, Fighter> fighters = new LinkedHashMap<>();
    final List<UUID> spectators = new ArrayList<>();
    /** Laine posee pendant la partie : position -> heure de pose (ms). */
    final Map<Long, Long> wool = new HashMap<>();
    /** Lave posee par l'evenement « la lave monte ». */
    final Set<Long> lava = new HashSet<>();
    final List<UUID> bonusItems = new ArrayList<>();
    int gen;
    int countdown;
    int elapsed;
    /** Rayon jouable actuel (retrecit avec l'evenement). */
    int radius = Arena.PLAY_R;
    int nextBonus;
    boolean solo;
    int fallElims;
    // evenements
    int nextEvent;
    String pendingEvent;
    /** Niveau de la lave (y du bloc le plus haut), MIN_VALUE si pas de lave. */
    int lavaY = Integer.MIN_VALUE;
    int lavaStepIn;
    int lavaHold;
    boolean lavaRising;
    Scoreboard board;

    Game(EemiBlockSumo pl, int idx) {
        this.pl = pl;
        this.idx = idx;
        this.ox = idx * pl.spacing;
    }

    FileConfiguration cfg() {
        return pl.getConfig();
    }

    World world() {
        return pl.world;
    }

    // ------------------------------------------------------------ utilitaires

    void later(long ticks, Runnable r) {
        int g = gen;
        Bukkit.getScheduler().runTaskLater(pl, () -> {
            if (g == gen) {
                r.run();
            }
        }, ticks);
    }

    List<UUID> all() {
        List<UUID> l = new ArrayList<>();
        for (Fighter f : fighters.values()) {
            if (!f.gone) {
                l.add(f.id);
            }
        }
        l.addAll(spectators);
        return l;
    }

    void tell(String m) {
        for (UUID id : all()) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) {
                EemiBlockSumo.msg(p, m);
            }
        }
    }

    void soundAll(Sound s, float vol, float pitch) {
        for (UUID id : all()) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) {
                p.playSound(p.getLocation(), s, vol, pitch);
            }
        }
    }

    void titleAll(String title, String sub) {
        for (UUID id : all()) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) {
                p.showTitle(Title.title(EemiBlockSumo.c(title), EemiBlockSumo.c(sub),
                        Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(1800), Duration.ofMillis(400))));
            }
        }
    }

    int size() {
        return fighters.size();
    }

    int alive() {
        int n = 0;
        for (Fighter f : fighters.values()) {
            if (f.alive && !f.gone) {
                n++;
            }
        }
        return n;
    }

    boolean contains(UUID id) {
        Fighter f = fighters.get(id);
        return (f != null && !f.gone) || spectators.contains(id);
    }

    static long key(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF);
    }

    Block blockOf(long k) {
        int x = (int) (k >> 38);
        int z = (int) ((k << 26) >> 38);
        int y = (int) (k & 0xFFF);
        if (y >= 2048) {
            y -= 4096;
        }
        return world().getBlockAt(x, y, z);
    }

    Location waitSpawn() {
        return new Location(world(), ox + 0.5, Arena.WY + 1, -3.5, 0f, 30f);
    }

    Location specSpot() {
        return new Location(world(), ox + 0.5, Arena.FLOOR + 16, -radius - 8.5, 0f, 40f);
    }

    /** Distance horizontale au centre de l'arene. */
    double dist(double x, double z) {
        return Math.hypot(x - ox - 0.5, z - 0.5);
    }

    double distBlock(int bx, int bz) {
        return Math.hypot(bx - ox, bz);
    }

    int topY() {
        return Arena.FLOOR + Math.max(4, cfg().getInt("build-height", 10));
    }

    int buildRadius() {
        return Math.min(cfg().getInt("build-radius", 23), radius + 2);
    }

    /** Zone ou l'on peut poser de la laine : cylindre autour du centre, jamais sur la colonne du bloc d'or. */
    boolean inBuildZone(int bx, int by, int bz) {
        if (bx == ox && bz == 0 && by > Arena.FLOOR) {
            return false;
        }
        return distBlock(bx, bz) <= buildRadius() && by >= Arena.FLOOR - 4 && by <= topY();
    }

    boolean onGoldColumn(int bx, int bz) {
        return bx == ox && bz == 0;
    }

    boolean inArea(Location l) {
        return dist(l.getX(), l.getZ()) <= radius + 4 && l.getY() <= topY() + 6;
    }

    /** Laine posee pendant la partie : seuls blocs que les joueurs cassent. */
    boolean isGameBlock(Block b) {
        return EemiBlockSumo.isWool(b.getType()) && wool.containsKey(key(b.getX(), b.getY(), b.getZ()));
    }

    void breakGameBlock(Block b) {
        if (state != State.PLAYING || !isGameBlock(b)) {
            return;
        }
        wool.remove(key(b.getX(), b.getY(), b.getZ()));
        b.setType(Material.AIR, false);
        world().playSound(b.getLocation(), Sound.BLOCK_WOOL_BREAK, 1f, 1f);
        world().spawnParticle(Particle.BLOCK, b.getLocation().add(0.5, 0.5, 0.5), 8, 0.25, 0.25, 0.25, 0, Material.WHITE_WOOL.createBlockData());
    }

    /** Plus haut bloc plein de la colonne (x, z relatifs), entre FLOOR-3 et topY, MIN_VALUE si aucun. */
    int topSolid(int x, int z) {
        for (int y = topY(); y >= Arena.FLOOR - 3; y--) {
            Block b = world().getBlockAt(ox + x, y, z);
            if (b.getType().isSolid()) {
                return y;
            }
        }
        return Integer.MIN_VALUE;
    }

    // ------------------------------------------------------------ attente

    void addFighter(Player p) {
        Fighter f = new Fighter(p.getUniqueId(), p.getName(), freeColor());
        fighters.put(p.getUniqueId(), f);
        p.teleport(waitSpawn());
        prepareWaiting(p);
        int max = cfg().getInt("max-players", 16);
        tell(f.colored() + " &7rejoint la partie (&f" + size() + "&7/&f" + max + "&7) - laine " + CODE[f.color] + COLOR_NAME[f.color]);
        int min = cfg().getInt("min-players", 2);
        if (size() < min) {
            EemiBlockSumo.msg(p, "&7En attente de &f" + (min - size()) + " &7joueur(s)...");
        }
        ensureBoard();
        p.setScoreboard(board);
        updateBoard();
    }

    void prepareWaiting(Player p) {
        p.setGameMode(GameMode.ADVENTURE);
        p.setAllowFlight(false);
        p.setFlying(false);
        p.setFallDistance(0);
        // MV-Inventories : on vide 2 ticks apres la teleportation
        Bukkit.getScheduler().runTaskLater(pl, () -> {
            if (p.isOnline() && pl.inWorld(p) && contains(p.getUniqueId()) && state != State.PLAYING) {
                EemiBlockSumo.clearAll(p);
            }
        }, 2L);
    }

    static void clearEffects(Player p) {
        for (PotionEffect e : p.getActivePotionEffects()) {
            p.removePotionEffect(e.getType());
        }
    }

    int freeColor() {
        boolean[] used = new boolean[WOOL.length];
        for (Fighter f : fighters.values()) {
            used[f.color] = true;
        }
        for (int i = 0; i < used.length; i++) {
            if (!used[i]) {
                return i;
            }
        }
        return fighters.size() % WOOL.length;
    }

    void tickSecond() {
        int min = Math.max(1, cfg().getInt("min-players", 2));
        switch (state) {
            case WAITING -> {
                if (size() >= min) {
                    state = State.COUNTDOWN;
                    countdown = cfg().getInt("countdown", 20);
                    tell("&aLa partie commence dans &e" + countdown + " s&a.");
                    pl.sendStatus();
                }
            }
            case COUNTDOWN -> {
                if (size() < min) {
                    state = State.WAITING;
                    tell("&cPas assez de joueurs, décompte annulé.");
                    pl.sendStatus();
                    updateBoard();
                    return;
                }
                if (size() >= cfg().getInt("max-players", 16) && countdown > 5) {
                    countdown = 5;
                }
                countdown--;
                if (countdown <= 0) {
                    start();
                    return;
                } else if (countdown <= 5 || countdown % 10 == 0) {
                    for (UUID id : fighters.keySet()) {
                        Player p = Bukkit.getPlayer(id);
                        if (p != null) {
                            p.showTitle(Title.title(EemiBlockSumo.c("&e" + countdown), EemiBlockSumo.c("&7Pousse-les dans le vide !"),
                                    Title.Times.times(Duration.ZERO, Duration.ofMillis(900), Duration.ofMillis(200))));
                            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 1f, 1.5f);
                        }
                    }
                }
                updateBoard();
            }
            case PLAYING -> playingSecond();
            default -> {
            }
        }
    }

    // ------------------------------------------------------------ partie

    /** Ordre des places de depart : anneaux opposes d'abord, pour etaler les joueurs. */
    static final int[] START_ORDER = {0, 4, 2, 6, 1, 5, 3, 7};

    void start() {
        pl.ensureArena(idx);
        gen++;
        state = State.PLAYING;
        elapsed = 0;
        radius = Arena.PLAY_R;
        fallElims = 0;
        wool.clear();
        lava.clear();
        lavaY = Integer.MIN_VALUE;
        pendingEvent = null;
        nextEvent = Math.max(30, cfg().getInt("events.first", 150));
        nextBonus = Math.max(5, cfg().getInt("bonus.first", 15));
        int lives = Math.max(1, cfg().getInt("lives", 5));
        long prot = System.currentTimeMillis() + 1000L * Math.max(0, cfg().getInt("start-protection", 3));
        List<Fighter> list = new ArrayList<>(fighters.values());
        Collections.shuffle(list);
        List<Fighter> present = new ArrayList<>();
        for (Fighter f : list) {
            f.lives = lives;
            f.kills = 0;
            f.streak = 0;
            f.goldTicks = 0;
            f.alive = true;
            f.gone = false;
            f.lastHitter = null;
            f.protectUntil = prot;
            if (Bukkit.getPlayer(f.id) == null) {
                f.alive = false;
                f.gone = true;
            } else {
                present.add(f);
            }
        }
        List<int[]> starts = Arena.starts();
        int rot = ThreadLocalRandom.current().nextInt(8);
        ensureBoard();
        for (int i = 0; i < present.size(); i++) {
            Fighter f = present.get(i);
            int ring = (START_ORDER[i % 8] + rot) % 8;
            int[] st = starts.get(ring + 8 * ((i / 8) % 2));
            Player p = Bukkit.getPlayer(f.id);
            Location l = new Location(world(), ox + st[0] + 0.5, st[1] + 1, st[2] + 0.5);
            l.setDirection(new Vector(-st[0], 0, -st[2]));
            p.teleport(l);
            p.setVelocity(new Vector(0, 0, 0));
            p.setGameMode(GameMode.SURVIVAL);
            p.setAllowFlight(false);
            p.setFlying(false);
            p.setFallDistance(0);
            EemiBlockSumo.clearAll(p);
            giveKit(p, f);
            p.setScoreboard(board);
            pl.eemi("eemi reward " + f.name + " " + pl.coreId() + " play");
        }
        solo = alive() < 2;
        int gold = cfg().getInt("gold-win-seconds", 20);
        titleAll("&e&lBLOCK SUMO", "&7" + lives + " vies - pousse-les dans le vide");
        tell("&e&lC'est parti ! &7Pousse les autres dans le vide : chaque chute coûte une vie, le dernier en vie gagne.");
        tell("&7Laine infinie pour construire, cisailles pour casser la laine. La map, elle, ne se casse pas.");
        if (gold > 0) {
            tell("&6Bloc d'or au centre : &7reste &e" + gold + " s &7dessus sans te faire toucher et tu gagnes !");
        }
        tell("&7Des bonus apparaissent sur le bloc d'or. &8Après " + fmt(nextEvent) + " : lave et zone qui rétrécit.");
        if (solo) {
            tell("&8(Partie test à un joueur : elle s'arrête au temps maximum ou quand tu n'as plus de vie.)");
        }
        pl.sendStatus();
        updateBoard();
        checkEnd();
    }

    ItemStack tagged(Material m, int amount, String name, String kit) {
        ItemStack it = new ItemStack(m, amount);
        ItemMeta meta = it.getItemMeta();
        if (name != null) {
            meta.displayName(EemiBlockSumo.c(name));
        }
        meta.getPersistentDataContainer().set(pl.kitKey, PersistentDataType.STRING, kit);
        it.setItemMeta(meta);
        return it;
    }

    void giveKit(Player p, Fighter f) {
        ItemStack stick = tagged(Material.STICK, 1, "&eBâton de recul", "stick");
        ItemMeta sm = stick.getItemMeta();
        sm.addEnchant(Enchantment.KNOCKBACK, Math.max(1, cfg().getInt("stick-knockback", 1)), true);
        stick.setItemMeta(sm);
        ItemStack shears = tagged(Material.SHEARS, 1, "&fCisailles", "shears");
        ItemMeta hm = shears.getItemMeta();
        hm.addEnchant(Enchantment.EFFICIENCY, 3, true);
        hm.setUnbreakable(true);
        hm.addItemFlags(ItemFlag.HIDE_UNBREAKABLE);
        shears.setItemMeta(hm);
        p.getInventory().setItem(0, stick);
        p.getInventory().setItem(1, woolStack(f));
        p.getInventory().setItem(2, shears);
        p.getInventory().setHeldItemSlot(0);
    }

    ItemStack woolStack(Fighter f) {
        return tagged(WOOL[f.color], 64, CODE[f.color] + "Laine infinie", "wool");
    }

    /** Remet la pile de laine a 64 (appele un tick apres une pose). */
    void refillWool(Player p, Fighter f, boolean offHand, int slot) {
        ItemStack cur = offHand ? p.getInventory().getItemInOffHand() : p.getInventory().getItem(slot);
        if (cur == null || cur.getType().isAir() || cur.getType() == WOOL[f.color]) {
            if (offHand) {
                p.getInventory().setItemInOffHand(woolStack(f));
            } else {
                p.getInventory().setItem(slot, woolStack(f));
            }
        }
    }

    void playingSecond() {
        elapsed++;
        long now = System.currentTimeMillis();
        // usure de la laine : vite loin du centre, lentement ailleurs
        int decay = cfg().getInt("wool-decay", 45);
        int farR = cfg().getInt("wool-far-radius", 16);
        int farDecay = Math.max(1, cfg().getInt("wool-far-decay", 5));
        Iterator<Map.Entry<Long, Long>> it = wool.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Long, Long> e = it.next();
            Block b = blockOf(e.getKey());
            boolean far = farR > 0 && distBlock(b.getX(), b.getZ()) > farR;
            int life = far ? farDecay : decay;
            if (life > 0 && now - e.getValue() >= life * 1000L) {
                if (EemiBlockSumo.isWool(b.getType())) {
                    b.setType(Material.AIR, false);
                    world().spawnParticle(Particle.CLOUD, b.getLocation().add(0.5, 0.5, 0.5), 2, 0.2, 0.2, 0.2, 0.01);
                }
                it.remove();
            }
        }
        // baton renforce expire
        for (Fighter f : fighters.values()) {
            Player p = Bukkit.getPlayer(f.id);
            if (p == null || !f.alive || f.gone) {
                continue;
            }
            ItemStack[] contents = p.getInventory().getContents();
            for (int i = 0; i < contents.length; i++) {
                ItemStack s = contents[i];
                if (s == null || !s.hasItemMeta()) {
                    continue;
                }
                Long exp = s.getItemMeta().getPersistentDataContainer().get(pl.expireKey, PersistentDataType.LONG);
                if (exp != null && exp <= now) {
                    p.getInventory().setItem(i, null);
                    EemiBlockSumo.msg(p, "&7Ton bâton renforcé a disparu.");
                }
            }
        }
        // bonus
        nextBonus--;
        if (nextBonus <= 0) {
            nextBonus = Math.max(5, cfg().getInt("bonus.interval", 15));
            spawnBonus();
        }
        cleanBonus();
        events();
        int max = cfg().getInt("game-time", 600);
        if (max > 0 && elapsed >= max) {
            tell("&7Temps écoulé !");
            end(null);
            return;
        }
        updateBoard();
    }

    // ------------------------------------------------------------ evenements : lave, zone qui retrecit

    List<Integer> shrinkSteps() {
        List<Integer> l = new ArrayList<>(cfg().getIntegerList("events.shrink-steps"));
        if (l.isEmpty()) {
            l = new ArrayList<>(List.of(16, 10, 6));
        }
        return l;
    }

    Integer nextShrink() {
        Integer best = null;
        for (int r : shrinkSteps()) {
            if (r < radius && r >= 3 && (best == null || r > best)) {
                best = r;
            }
        }
        return best;
    }

    String pickEvent() {
        int wl = Math.max(0, cfg().getInt("events.weights.lave", 1));
        int ws = nextShrink() == null ? 0 : Math.max(0, cfg().getInt("events.weights.retrecit", 1));
        if (wl + ws <= 0) {
            return null;
        }
        return ThreadLocalRandom.current().nextInt(wl + ws) < wl ? "lave" : "retrecit";
    }

    void events() {
        if (lavaY != Integer.MIN_VALUE) {
            lavaSecond();
            return; // un evenement a la fois
        }
        if (cfg().getInt("events.first", 150) <= 0) {
            return;
        }
        nextEvent--;
        int warn = Math.max(1, cfg().getInt("events.warn", 5));
        if (nextEvent == warn) {
            pendingEvent = pickEvent();
            if (pendingEvent == null) {
                return;
            }
            if (pendingEvent.equals("lave")) {
                titleAll("&c&lLAVE !", "&7Elle monte dans " + warn + " s : construis !");
                tell("&c&lAttention ! &7La lave monte dans &e" + warn + " s&7. Grimpe sur de la laine !");
            } else {
                titleAll("&c&lLA ZONE RÉTRÉCIT", "&7Dans " + warn + " s : rapproche-toi du centre");
                tell("&c&lAttention ! &7Dans &e" + warn + " s&7, tout ce qui est à plus de &e" + nextShrink() + " &7blocs du centre tombe.");
            }
            soundAll(Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.6f);
        } else if (nextEvent < warn && nextEvent > 0 && "retrecit".equals(pendingEvent)) {
            warnCircle(nextShrink());
            soundAll(Sound.BLOCK_NOTE_BLOCK_BASS, 0.5f, 0.6f);
        } else if (nextEvent <= 0) {
            nextEvent = Math.max(20, cfg().getInt("events.interval", 70));
            String ev = pendingEvent == null ? pickEvent() : pendingEvent;
            pendingEvent = null;
            if ("lave".equals(ev)) {
                startLava();
            } else if ("retrecit".equals(ev)) {
                Integer r = nextShrink();
                if (r != null) {
                    shrink(r);
                }
            }
        }
    }

    void warnCircle(Integer r) {
        if (r == null) {
            return;
        }
        Particle.DustOptions dust = new Particle.DustOptions(Color.RED, 1.6f);
        int n = (int) Math.ceil(2 * Math.PI * r / 1.5);
        for (int i = 0; i < n; i++) {
            double a = 2 * Math.PI * i / n;
            world().spawnParticle(Particle.DUST, ox + 0.5 + Math.cos(a) * r, Arena.FLOOR + 1.3, 0.5 + Math.sin(a) * r, 2, 0.1, 0.3, 0.1, 0, dust);
        }
    }

    /** Fait tomber tout ce qui est au-dela du rayon r (map, laine, lave). Jamais le bloc d'or. */
    void shrink(int r) {
        int outer = Arena.PLAY_R + 4;
        for (int x = -outer; x <= outer; x++) {
            for (int z = -outer; z <= outer; z++) {
                double d = Math.hypot(x, z);
                if (d <= r + 0.5 || d > outer) {
                    continue;
                }
                for (int y = Arena.FLOOR - 26; y <= topY(); y++) {
                    Block b = world().getBlockAt(ox + x, y, z);
                    if (!b.getType().isAir()) {
                        if (y >= Arena.FLOOR - 1 && Math.floorMod(x * 7 + z * 3 + y, 5) == 0) {
                            world().spawnParticle(Particle.BLOCK, b.getLocation().add(0.5, 0.5, 0.5), 3, 0.3, 0.3, 0.3, 0, b.getBlockData());
                        }
                        b.setType(Material.AIR, false);
                        long k = key(b.getX(), y, z);
                        wool.remove(k);
                        lava.remove(k);
                    }
                }
            }
        }
        radius = r;
        tell("&cLa zone rétrécit ! &7Rayon : &f" + r + " &7blocs.");
        soundAll(Sound.ENTITY_GENERIC_EXPLODE, 0.6f, 1.3f);
    }

    int lavaMaxY() {
        return Arena.FLOOR + Math.max(0, Math.min(6, cfg().getInt("lava.max-height", 2)));
    }

    void startLava() {
        lavaY = Arena.FLOOR - 4;
        lavaRising = true;
        lavaStepIn = 0;
        lavaHold = Math.max(5, cfg().getInt("lava.hold", 20));
        titleAll("&c&lLA LAVE MONTE", "&7Grimpe sur ta laine !");
        soundAll(Sound.ITEM_BUCKET_FILL_LAVA, 1f, 0.6f);
        fillLavaLayer(lavaY);
    }

    void lavaSecond() {
        if (lavaRising) {
            lavaStepIn++;
            if (lavaStepIn >= Math.max(1, cfg().getInt("lava.step-seconds", 3))) {
                lavaStepIn = 0;
                if (lavaY < lavaMaxY()) {
                    lavaY++;
                    fillLavaLayer(lavaY);
                    soundAll(Sound.BLOCK_LAVA_POP, 0.8f, 0.8f);
                    if (lavaY == lavaMaxY()) {
                        lavaRising = false;
                        tell("&cLa lave est à son plus haut ! &7Elle redescend dans &e" + lavaHold + " s&7.");
                    }
                } else {
                    lavaRising = false;
                }
            }
            return;
        }
        lavaHold--;
        if (lavaHold <= 0) {
            drainLava();
            tell("&aLa lave redescend.");
        }
    }

    void fillLavaLayer(int y) {
        int r = radius + 2;
        org.bukkit.block.data.BlockData lavaData = Material.LAVA.createBlockData();
        for (int x = -r; x <= r; x++) {
            for (int z = -r; z <= r; z++) {
                if (Math.hypot(x, z) > r + 0.5) {
                    continue;
                }
                Block b = world().getBlockAt(ox + x, y, z);
                if (b.getType().isAir()) {
                    b.setBlockData(lavaData, false);
                    lava.add(key(b.getX(), y, z));
                }
            }
        }
    }

    void drainLava() {
        for (long k : lava) {
            Block b = blockOf(k);
            if (b.getType() == Material.LAVA) {
                b.setType(Material.AIR, false);
            }
        }
        lava.clear();
        lavaY = Integer.MIN_VALUE;
        lavaRising = false;
    }

    // ------------------------------------------------------------ bonus

    Location goldTop() {
        return new Location(world(), ox + 0.5, Arena.FLOOR + 1, 0.5);
    }

    boolean centerHasBonus() {
        for (UUID u : bonusItems) {
            Entity e = Bukkit.getEntity(u);
            if (e != null && dist(e.getLocation().getX(), e.getLocation().getZ()) < 1.2) {
                return true;
            }
        }
        return false;
    }

    void spawnBonus() {
        int max = Math.max(1, cfg().getInt("bonus.max", 2));
        if (bonusItems.size() >= max) {
            return;
        }
        String type = pickBonus();
        if (type == null) {
            return;
        }
        Location l = null;
        boolean center = false;
        Block gold = world().getBlockAt(ox, Arena.FLOOR, 0);
        if (!centerHasBonus() && gold.getType() == Material.GOLD_BLOCK && world().getBlockAt(ox, Arena.FLOOR + 1, 0).isPassable()
                && world().getBlockAt(ox, Arena.FLOOR + 1, 0).getType() != Material.LAVA) {
            l = goldTop().add(0, 0.3, 0);
            center = true;
        } else {
            ThreadLocalRandom r = ThreadLocalRandom.current();
            for (int t = 0; t < 30 && l == null; t++) {
                int x = r.nextInt(-radius + 1, radius);
                int z = r.nextInt(-radius + 1, radius);
                if (Math.hypot(x, z) > radius - 1) {
                    continue;
                }
                for (int y = Arena.FLOOR + 1; y >= Arena.FLOOR - 1; y--) {
                    Block b = world().getBlockAt(ox + x, y, z);
                    Block a1 = b.getRelative(0, 1, 0);
                    if (b.getType().isSolid() && !EemiBlockSumo.isWool(b.getType()) && a1.getType().isAir() && a1.getRelative(0, 1, 0).getType().isAir()) {
                        l = new Location(world(), ox + x + 0.5, y + 1.3, z + 0.5);
                        break;
                    }
                }
            }
        }
        if (l == null) {
            return;
        }
        ItemStack stack = bonusStack(type, false);
        Item item = world().dropItem(l, stack);
        item.setVelocity(new Vector(0, 0, 0));
        item.setPickupDelay(10);
        item.setUnlimitedLifetime(true);
        item.setGlowing(true);
        item.setCanMobPickup(false);
        item.customName(EemiBlockSumo.c(bonusName(type)));
        item.setCustomNameVisible(true);
        item.getPersistentDataContainer().set(pl.bonusKey, PersistentDataType.STRING, type);
        item.getPersistentDataContainer().set(pl.gameKey, PersistentDataType.INTEGER, idx);
        bonusItems.add(item.getUniqueId());
        world().spawnParticle(Particle.HAPPY_VILLAGER, l, 20, 0.4, 0.4, 0.4, 0);
        world().playSound(l, Sound.ENTITY_ITEM_PICKUP, 1f, 0.6f);
        tell("&6Bonus : " + bonusName(type) + " &7" + (center ? "sur le bloc d'or." : "est apparu sur la map."));
    }

    static final String[] BONUS = {"baton", "feu", "perle", "tnt", "neige", "saut", "vie"};
    static final int[] BONUS_DEF = {3, 3, 3, 2, 2, 2, 1};

    String pickBonus() {
        int tot = 0;
        int[] w = new int[BONUS.length];
        for (int i = 0; i < BONUS.length; i++) {
            w[i] = Math.max(0, cfg().getInt("bonus.weights." + BONUS[i], BONUS_DEF[i]));
            tot += w[i];
        }
        if (tot <= 0) {
            return null;
        }
        int r = ThreadLocalRandom.current().nextInt(tot);
        for (int i = 0; i < BONUS.length; i++) {
            r -= w[i];
            if (r < 0) {
                return BONUS[i];
            }
        }
        return null;
    }

    static String bonusName(String type) {
        return switch (type) {
            case "perle" -> "&5Perle de l'Ender";
            case "baton" -> "&c&lBâton renforcé";
            case "feu" -> "&6Boule de feu";
            case "tnt" -> "&4TNT";
            case "neige" -> "&fBoules de recul";
            case "saut" -> "&aSuper saut";
            case "vie" -> "&c+1 vie";
            default -> type;
        };
    }

    ItemStack bonusStack(String type, boolean forPlayer) {
        return switch (type) {
            case "perle" -> tagged(Material.ENDER_PEARL, 1, "&5Perle de l'Ender", "perle");
            case "baton" -> {
                ItemStack s = tagged(Material.BLAZE_ROD, 1, "&c&lBâton renforcé", "baton");
                ItemMeta m = s.getItemMeta();
                m.addEnchant(Enchantment.KNOCKBACK, Math.max(1, cfg().getInt("bonus.strong-stick-knockback", 3)), true);
                if (forPlayer) {
                    m.getPersistentDataContainer().set(pl.expireKey, PersistentDataType.LONG,
                            System.currentTimeMillis() + 1000L * Math.max(3, cfg().getInt("bonus.strong-stick-seconds", 12)));
                }
                s.setItemMeta(m);
                yield s;
            }
            case "feu" -> tagged(Material.FIRE_CHARGE, Math.max(1, cfg().getInt("bonus.fireballs", 2)), "&6Boule de feu &7(clic droit)", "feu");
            case "tnt" -> tagged(Material.TNT, Math.max(1, cfg().getInt("bonus.tnt-amount", 2)), "&4TNT &7(pose-la, elle explose)", "tnt");
            case "neige" -> tagged(Material.SNOWBALL, Math.max(1, cfg().getInt("bonus.snowballs", 4)), "&fBoule de recul", "neige");
            case "saut" -> tagged(Material.FEATHER, 1, "&aSuper saut", "saut");
            default -> tagged(Material.RED_DYE, 1, "&c+1 vie", "vie");
        };
    }

    int maxLives() {
        return Math.max(1, cfg().getInt("max-lives", 7));
    }

    /** Ramassage d'un bonus par un combattant (l'evenement de ramassage est annule par l'appelant). */
    void pickup(Player p, Fighter f, Item item, String type) {
        if (type.equals("vie") && f.lives >= maxLives()) {
            p.sendActionBar(EemiBlockSumo.c("&7Tu as déjà le maximum de vies."));
            return;
        }
        if (!type.equals("vie") && !type.equals("saut") && p.getInventory().firstEmpty() < 0) {
            p.sendActionBar(EemiBlockSumo.c("&cInventaire plein."));
            return;
        }
        bonusItems.remove(item.getUniqueId());
        item.remove();
        switch (type) {
            case "saut" -> {
                int sec = Math.max(2, cfg().getInt("bonus.jump-seconds", 10));
                int lvl = Math.max(1, cfg().getInt("bonus.jump-level", 2));
                p.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, sec * 20, lvl - 1, false, true, true));
                EemiBlockSumo.msg(p, "&aSuper saut pendant " + sec + " s !");
            }
            case "vie" -> {
                f.lives++;
                tell(f.colored() + " &7gagne une vie (" + hearts(f.lives) + "&7)");
            }
            default -> {
                p.getInventory().addItem(bonusStack(type, true));
                EemiBlockSumo.msg(p, "&6Bonus : " + bonusName(type));
            }
        }
        p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.6f);
        updateBoard();
    }

    void cleanBonus() {
        Iterator<UUID> it = bonusItems.iterator();
        while (it.hasNext()) {
            Entity e = Bukkit.getEntity(it.next());
            if (e == null || !e.isValid() || e.getLocation().getY() < Arena.FLOOR - 6) {
                if (e != null) {
                    e.remove();
                }
                it.remove();
            }
        }
    }

    // ------------------------------------------------------------ coups, or, chutes, reapparition

    void hit(Fighter victim, UUID attacker) {
        victim.lastHitter = attacker;
        victim.lastHitAt = System.currentTimeMillis();
        if (victim.goldTicks > 0) {
            victim.goldTicks = 0;
            Player p = Bukkit.getPlayer(victim.id);
            if (p != null) {
                p.sendActionBar(EemiBlockSumo.c("&cTouché ! Le compteur de l'or repart à zéro."));
            }
        }
    }

    boolean protectedNow(Fighter f) {
        return System.currentTimeMillis() < f.protectUntil;
    }

    boolean onGold(Player p) {
        Location l = p.getLocation();
        @SuppressWarnings("deprecation")
        boolean ground = p.isOnGround();
        return ground && l.getBlockX() == ox && l.getBlockZ() == 0 && l.getY() >= Arena.FLOOR + 1 && l.getY() < Arena.FLOOR + 1.3
                && world().getBlockAt(ox, Arena.FLOOR, 0).getType() == Material.GOLD_BLOCK;
    }

    /** Appele toutes les 2 ticks pour chaque combattant en vie. */
    void checkFall(Player p, Fighter f) {
        Location l = p.getLocation();
        boolean fell = l.getY() < Arena.FLOOR - 5;
        @SuppressWarnings("deprecation")
        boolean ground = p.isOnGround();
        if (!fell && l.getY() > topY() + 12) {
            respawn(p, f);
            EemiBlockSumo.msg(p, "&cTrop haut ! Retour sur l'arène.");
            return;
        }
        if (!fell && ground && !inArea(l)) {
            fell = true; // pose hors de la zone (decor lointain) : compte comme une chute
        }
        if (!fell && lavaY != Integer.MIN_VALUE) {
            Material feet = l.getBlock().getType();
            Material head = p.getEyeLocation().getBlock().getType();
            if (feet == Material.LAVA || head == Material.LAVA) {
                fell = true;
            }
        }
        if (fell) {
            fall(p, f);
            return;
        }
        goldTick(p, f);
    }

    void goldTick(Player p, Fighter f) {
        int need = cfg().getInt("gold-win-seconds", 20) * 20;
        if (need <= 0) {
            return;
        }
        if (!onGold(p) || (alive() < 2 && !solo)) {
            if (f.goldTicks > 0) {
                f.goldTicks = 0;
                p.setGlowing(false);
                p.sendActionBar(EemiBlockSumo.c("&7Tu as quitté le bloc d'or."));
            }
            return;
        }
        int before = f.goldTicks;
        f.goldTicks += 2;
        if (before == 0) {
            p.setGlowing(true);
            tell(f.colored() + " &6est sur le bloc d'or ! &7Poussez-le !");
            soundAll(Sound.BLOCK_NOTE_BLOCK_BELL, 0.8f, 1.2f);
        }
        int left = (need - f.goldTicks + 19) / 20;
        int leftBefore = (need - before + 19) / 20;
        p.sendActionBar(EemiBlockSumo.c("&6Bloc d'or : &e" + (f.goldTicks / 20) + "&7/&e" + (need / 20) + " s"));
        if (left != leftBefore && left > 0 && (left == 10 || left <= 5)) {
            tell(f.colored() + " &6gagne dans &e" + left + " s &6s'il reste sur l'or !");
            soundAll(Sound.BLOCK_NOTE_BLOCK_PLING, 0.7f, 0.8f + 0.1f * (10 - Math.min(10, left)));
        }
        if (f.goldTicks >= need) {
            p.setGlowing(false);
            tell(f.colored() + " &6&lest resté sur le bloc d'or !");
            end(f);
        }
    }

    void fall(Player p, Fighter f) {
        if (!f.alive || state != State.PLAYING) {
            return;
        }
        f.lives--;
        f.goldTicks = 0;
        f.streak = 0;
        p.setGlowing(false);
        long credit = 1000L * cfg().getInt("kill-credit", 10);
        Fighter killer = null;
        if (f.lastHitter != null && !f.lastHitter.equals(f.id) && System.currentTimeMillis() - f.lastHitAt <= credit) {
            killer = fighters.get(f.lastHitter);
        }
        f.lastHitter = null;
        if (killer != null) {
            killer.kills++;
            killer.streak++;
            pl.eemi("eemi reward " + killer.name + " " + pl.coreId() + " kill");
            tell(f.colored() + " &7a été poussé par " + killer.colored() + " &7(" + hearts(Math.max(0, f.lives)) + "&7)");
            Player kp = Bukkit.getPlayer(killer.id);
            if (kp != null) {
                kp.playSound(kp.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1.2f);
            }
            int every = cfg().getInt("streak-life", 3);
            if (every > 0 && killer.alive && !killer.gone && killer.streak % every == 0) {
                if (killer.lives < maxLives()) {
                    killer.lives++;
                    tell(killer.colored() + " &7enchaîne &e" + killer.streak + " éliminations &7: &c+1 vie &7(" + hearts(killer.lives) + "&7)");
                }
            }
        } else {
            tell(f.colored() + " &7est tombé dans le vide (" + hearts(Math.max(0, f.lives)) + "&7)");
        }
        p.setFallDistance(0);
        p.setVelocity(new Vector(0, 0, 0));
        p.setFireTicks(0);
        if (f.lives <= 0) {
            f.alive = false;
            fallElims++;
            p.teleport(specSpot());
            EemiBlockSumo.clearAll(p);
            p.setGameMode(GameMode.SPECTATOR);
            p.showTitle(Title.title(EemiBlockSumo.c("&c&lÉLIMINÉ"), EemiBlockSumo.c("&7Tu regardes la fin de la partie"),
                    Title.Times.times(Duration.ofMillis(100), Duration.ofSeconds(2), Duration.ofMillis(500))));
            tell(f.colored() + " &cest éliminé !");
            checkEnd();
        } else {
            respawn(p, f);
            p.showTitle(Title.title(EemiBlockSumo.c("&c-1 vie"), EemiBlockSumo.c("&7Il te reste " + f.lives + " vie" + (f.lives > 1 ? "s" : "")),
                    Title.Times.times(Duration.ofMillis(100), Duration.ofSeconds(1), Duration.ofMillis(300))));
            p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_HURT, 1f, 0.8f);
        }
        updateBoard();
    }

    /**
     * Reapparition en hauteur, au-dessus d'une colonne pleine de l'arene (jamais le bloc d'or), la plus eloignee des
     * adversaires ; au-dessus de la lave s'il y en a. Protection de respawn-protection secondes (aucun recul subi).
     */
    void respawn(Player p, Fighter f) {
        List<double[]> foes = new ArrayList<>();
        for (Fighter o : fighters.values()) {
            Player op = Bukkit.getPlayer(o.id);
            if (o != f && o.alive && !o.gone && op != null && pl.inWorld(op)) {
                foes.add(new double[]{op.getLocation().getX() - ox - 0.5, op.getLocation().getZ() - 0.5});
            }
        }
        int minTop = lavaY == Integer.MIN_VALUE ? Arena.FLOOR - 3 : lavaY;
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        int r = Math.max(1, radius - 1);
        int[] best = null;
        double bestScore = -1e9;
        for (int x = -r; x <= r; x++) {
            for (int z = -r; z <= r; z++) {
                if ((x == 0 && z == 0) || Math.hypot(x, z) > r) {
                    continue;
                }
                int top = topSolid(x, z);
                if (top == Integer.MIN_VALUE || top < minTop) {
                    continue;
                }
                Material m = world().getBlockAt(ox + x, top, z).getType();
                if (m == Material.LAVA) {
                    continue;
                }
                double dFoe = 30;
                for (double[] o : foes) {
                    dFoe = Math.min(dFoe, Math.hypot(o[0] - x, o[1] - z));
                }
                // loin des adversaires, mais pas tout au bord (on veut pouvoir revenir)
                double score = Math.min(dFoe, 14) * 10 - Math.max(0, Math.hypot(x, z) - (radius - 4)) * 6 + rnd.nextDouble() * 3;
                if (EemiBlockSumo.isWool(m)) {
                    score -= 25; // une tour de laine peut disparaitre
                }
                if (score > bestScore) {
                    bestScore = score;
                    best = new int[]{x, z, top};
                }
            }
        }
        if (best == null) {
            // plus rien de sur (lave partout) : petit radeau de laine au-dessus de la lave
            int y = (lavaY == Integer.MIN_VALUE ? Arena.FLOOR : lavaY) + 1;
            int bx = rnd.nextInt(-3, 4);
            int bz = rnd.nextInt(-3, 4);
            if (bx == 0 && bz == 0) {
                bx = 2;
            }
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    Block b = world().getBlockAt(ox + bx + dx, y, bz + dz);
                    if ((b.getType().isAir() || b.getType() == Material.LAVA) && !onGoldColumn(b.getX(), b.getZ())) {
                        lava.remove(key(b.getX(), y, b.getZ()));
                        b.setType(WOOL[f.color], false);
                        wool.put(key(b.getX(), y, b.getZ()), System.currentTimeMillis());
                    }
                }
            }
            best = new int[]{bx, bz, y};
        }
        int height = Math.max(2, cfg().getInt("respawn-height", 8));
        int y = Math.min(best[2] + 1 + height, topY() + 8);
        Location l = new Location(world(), ox + best[0] + 0.5, y, best[1] + 0.5);
        Vector look = new Vector(-best[0], 0, -best[1]);
        l.setDirection(look.lengthSquared() < 0.01 ? new Vector(0, 0, 1) : look);
        p.teleport(l);
        p.setFallDistance(0);
        p.setVelocity(new Vector(0, 0, 0));
        int prot = Math.max(0, cfg().getInt("respawn-protection", 3));
        f.protectUntil = System.currentTimeMillis() + 1000L * prot;
        p.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, 30, 0, false, false, false));
        p.getWorld().spawnParticle(Particle.END_ROD, l, 15, 0.3, 0.6, 0.3, 0.02);
        Bukkit.getScheduler().runTaskLater(pl, () -> p.setVelocity(new Vector(0, 0, 0)), 1L);
    }

    void checkEnd() {
        if (state != State.PLAYING) {
            return;
        }
        int a = alive();
        if (a == 0 || (a == 1 && !solo)) {
            end(null);
        }
    }

    // ------------------------------------------------------------ fin

    /** Fin de partie ; goldWinner non nul = victoire « roi de l'or ». */
    void end(Fighter goldWinner) {
        if (state != State.PLAYING) {
            return;
        }
        state = State.ENDING;
        List<Fighter> winners = new ArrayList<>();
        if (goldWinner != null) {
            winners.add(goldWinner);
        } else {
            int best = 0;
            for (Fighter f : fighters.values()) {
                if (f.alive && !f.gone) {
                    best = Math.max(best, f.lives);
                }
            }
            if (best > 0) {
                for (Fighter f : fighters.values()) {
                    if (f.alive && !f.gone && f.lives == best) {
                        winners.add(f);
                    }
                }
            }
        }
        int gameTime = cfg().getInt("game-time", 600);
        boolean rewarded = !solo && elapsed >= cfg().getInt("reward-min-seconds", 60)
                && (goldWinner != null || fallElims > 0 || (gameTime > 0 && elapsed >= gameTime));
        if (winners.isEmpty()) {
            tell("&7Personne ne gagne cette fois.");
        } else {
            StringBuilder names = new StringBuilder();
            for (Fighter f : winners) {
                if (names.length() > 0) {
                    names.append("&7, ");
                }
                names.append(f.colored());
                if (rewarded) {
                    pl.eemi("eemi reward " + f.name + " " + pl.coreId() + " win");
                }
            }
            tell("&6&lVictoire de " + names + " &6&l!" + (goldWinner != null ? " &7(bloc d'or)" : ""));
            if (!rewarded && !solo) {
                tell("&8(Partie trop courte ou gagnée sur abandon : pas de récompense de victoire.)");
            }
            if (rewarded) {
                Bukkit.broadcast(EemiBlockSumo.c(EemiBlockSumo.P + names + " &7gagne une partie de Block Sumo !"));
            }
        }
        Fighter top = null;
        for (Fighter f : fighters.values()) {
            if (top == null || f.kills > top.kills) {
                top = f;
            }
        }
        if (top != null && top.kills > 0) {
            tell("&7Meilleur pousseur : " + top.colored() + " &7(" + top.kills + ")");
        }
        for (UUID id : all()) {
            Player p = Bukkit.getPlayer(id);
            if (p == null) {
                continue;
            }
            p.setGlowing(false);
            Fighter f = fighters.get(id);
            boolean won = f != null && winners.contains(f);
            String sub = winners.isEmpty() ? "" : winners.size() > 1 ? "&e" + winners.size() + " gagnants" : "&e" + winners.get(0).name;
            String title = won ? "&6&lVICTOIRE !" : winners.size() > 1 ? "&e&lÉgalité !" : "&7Fin de partie";
            p.showTitle(Title.title(EemiBlockSumo.c(title), EemiBlockSumo.c(sub),
                    Title.Times.times(Duration.ofMillis(200), Duration.ofSeconds(3), Duration.ofMillis(800))));
            if (won) {
                p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
                world().spawnParticle(Particle.TOTEM_OF_UNDYING, p.getLocation().add(0, 1, 0), 80, 0.6, 0.8, 0.6, 0.3);
            }
        }
        pl.sendStatus();
        updateBoard();
        later(160L, this::finish);
    }

    /** Tout le monde au lobby, arene remise a neuf. */
    void finish() {
        gen++;
        List<UUID> everyone = all();
        fighters.clear();
        spectators.clear();
        for (UUID id : everyone) {
            Player p = Bukkit.getPlayer(id);
            if (p != null && pl.inWorld(p)) {
                pl.toLobby(p);
            }
        }
        board = null;
        reset();
        state = State.WAITING;
        pl.sendStatus();
    }

    /** Remet l'arene comme le modele (laine, lave, zone tombee, TNT, bonus). */
    void reset() {
        for (UUID u : bonusItems) {
            Entity e = Bukkit.getEntity(u);
            if (e != null) {
                e.remove();
            }
        }
        bonusItems.clear();
        int m = Arena.PLAY_R + 6;
        pl.clearEntities(idx, m + 4);
        wool.clear();
        lava.clear();
        lavaY = Integer.MIN_VALUE;
        radius = Arena.PLAY_R;
        pl.restore(idx, m, Arena.FLOOR - 28, topY() + 2);
    }

    // ------------------------------------------------------------ sortie

    void leave(Player p) {
        UUID id = p.getUniqueId();
        spectators.remove(id);
        Fighter f = fighters.get(id);
        if (f == null) {
            return;
        }
        p.setGlowing(false);
        if (state == State.PLAYING || state == State.ENDING) {
            boolean was = f.alive && !f.gone;
            f.alive = false;
            f.gone = true;
            f.lives = 0;
            f.goldTicks = 0;
            if (was && state == State.PLAYING) {
                tell(f.colored() + " &7abandonne.");
                checkEnd();
            }
            updateBoard();
        } else {
            fighters.remove(id);
            tell(f.colored() + " &7quitte la partie.");
            updateBoard();
        }
    }

    // ------------------------------------------------------------ tableau

    void ensureBoard() {
        if (board == null) {
            board = Bukkit.getScoreboardManager().getNewScoreboard();
        }
    }

    void updateBoard() {
        if (board == null) {
            return;
        }
        for (Fighter f : fighters.values()) {
            String tn = "bs" + f.color;
            Team t = board.getTeam(tn);
            if (t == null) {
                t = board.registerNewTeam(tn);
                t.color(TEAM[f.color]);
            }
            if (!t.hasEntry(f.name)) {
                t.addEntry(f.name);
            }
        }
        Objective o = board.getObjective("bsumo");
        if (o != null) {
            o.unregister();
        }
        o = board.registerNewObjective("bsumo", Criteria.DUMMY, EemiBlockSumo.c("&e&lBLOCK SUMO"));
        o.setDisplaySlot(DisplaySlot.SIDEBAR);
        int line = 15;
        if (state == State.WAITING || state == State.COUNTDOWN) {
            o.getScore(legacy("&7Map : &d" + Arena.NAME)).setScore(line--);
            o.getScore(legacy("&7Joueurs : &f" + size() + "/" + cfg().getInt("max-players", 16))).setScore(line--);
            o.getScore(legacy(state == State.COUNTDOWN ? "&7Départ dans &e" + countdown + " s" : "&7En attente...")).setScore(line--);
            o.getScore(legacy(" ")).setScore(line--);
            o.getScore(legacy("&7Vies : &c" + cfg().getInt("lives", 5))).setScore(line--);
            o.getScore(legacy("&7Partie &f#" + (idx + 1))).setScore(line--);
            return;
        }
        int max = cfg().getInt("game-time", 600);
        o.getScore(legacy("&7Temps : &f" + fmt(elapsed) + (max > 0 ? " &8/ " + fmt(max) : ""))).setScore(line--);
        String ev;
        if (lavaY != Integer.MIN_VALUE) {
            ev = "&cLave !";
        } else if (cfg().getInt("events.first", 150) > 0 && nextEvent > 0) {
            ev = "&f" + fmt(nextEvent);
        } else {
            ev = "&8-";
        }
        o.getScore(legacy("&7Événement : " + ev)).setScore(line--);
        o.getScore(legacy("&7Zone : &f" + radius + " &7blocs")).setScore(line--);
        Fighter onGold = null;
        for (Fighter f : fighters.values()) {
            if (f.goldTicks > 0 && f.alive && !f.gone) {
                onGold = f;
            }
        }
        if (onGold != null) {
            o.getScore(legacy("&6Or : " + onGold.colored() + " &e" + onGold.goldTicks / 20 + " s")).setScore(line--);
        }
        o.getScore(legacy("  ")).setScore(line--);
        List<Fighter> list = new ArrayList<>(fighters.values());
        list.sort((a, b) -> Integer.compare(b.alive ? b.lives : -1, a.alive ? a.lives : -1));
        for (Fighter f : list) {
            if (line <= 0) {
                break;
            }
            String s = f.alive && !f.gone ? f.colored() + " " + hearts(f.lives) : "&8&m" + f.name;
            o.getScore(legacy(s)).setScore(line--);
        }
    }

    static String hearts(int n) {
        if (n > 5) {
            return "&c❤x" + n;
        }
        return "&c" + "❤".repeat(Math.max(0, n));
    }

    static String fmt(int s) {
        return (s / 60) + ":" + String.format("%02d", s % 60);
    }

    static String legacy(String s) {
        return s.replace('&', '§');
    }
}
