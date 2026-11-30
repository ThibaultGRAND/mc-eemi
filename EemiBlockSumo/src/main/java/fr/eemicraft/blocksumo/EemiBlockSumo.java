package fr.eemicraft.blocksumo;

import fr.eemicraft.blocksumo.build.RecordingSink;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.GameRules;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.EnderPearl;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Explosive;
import org.bukkit.entity.Fireball;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Snowball;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockDamageEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityToggleGlideEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.entity.ItemMergeEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

/**
 * Block Sumo : FFA sur une plateforme au-dessus du vide. Laine infinie (on construit et on casse), baton de recul,
 * tomber = -1 vie, dernier en vie gagne. Bonus au centre, plateforme qui retrecit en fin de partie.
 * Plusieurs parties en meme temps : une arene par partie dans le meme monde, decalees en x.
 */
public final class EemiBlockSumo extends JavaPlugin implements Listener {
    static final String P = "&8[&cBlock Sumo&8] &7";
    private static final LegacyComponentSerializer L = LegacyComponentSerializer.legacyAmpersand();

    World world;
    int spacing;
    int maxInstances;
    Game[] games;
    boolean[] verified;
    RecordingSink template;
    BlockData[] templateData;
    NamespacedKey kitKey;
    NamespacedKey bonusKey;
    NamespacedKey gameKey;
    NamespacedKey expireKey;

    static Component c(String s) {
        return L.deserialize(s).decoration(TextDecoration.ITALIC, false);
    }

    static void msg(CommandSender s, String m) {
        s.sendMessage(c(P + m));
    }

    static boolean isWool(Material m) {
        return Tag.WOOL.isTagged(m);
    }

    /** Vide tout : inventaire, curseur, grille de craft (via fermeture), effets. */
    static void clearAll(Player p) {
        p.setItemOnCursor(null);
        p.closeInventory();
        p.getInventory().clear();
        Game.clearEffects(p);
    }

    /** Retire objets au sol, TNT et projectiles autour de l'arene idx (bonus restes apres un crash compris). */
    void clearEntities(int idx, int r) {
        if (world == null) {
            return;
        }
        for (Entity e : world.getNearbyEntities(new Location(world, idx * spacing + 0.5, Arena.FLOOR, 0.5), r, 60, r)) {
            if (e instanceof Item || e instanceof TNTPrimed || e instanceof Projectile) {
                e.remove();
            }
        }
    }

    // ================================================================ cycle de vie

    @Override
    public void onEnable() {
        saveDefaultConfig();
        kitKey = new NamespacedKey(this, "kit");
        bonusKey = new NamespacedKey(this, "bonus");
        gameKey = new NamespacedKey(this, "game");
        expireKey = new NamespacedKey(this, "expire");
        readSizes();
        games = new Game[maxInstances];
        verified = new boolean[maxInstances];
        drawTemplate();
        createWorld();
        if (world != null) {
            ensureArena(0);
            // les autres arenes sont preparees au demarrage, une toutes les 2 s (pas au milieu d'une partie)
            for (int i = 1; i < maxInstances; i++) {
                int idx = i;
                Bukkit.getScheduler().runTaskLater(this, () -> ensureArena(idx), 40L * i);
            }
        }
        getServer().getPluginManager().registerEvents(this, this);
        Bukkit.getScheduler().runTaskTimer(this, this::tickSecond, 20L, 20L);
        Bukkit.getScheduler().runTaskTimer(this, this::tickFast, 2L, 2L);
        sendStatus();
    }

    void readSizes() {
        spacing = Math.max(150, getConfig().getInt("arena-spacing", 300));
        maxInstances = Math.max(1, Math.min(8, getConfig().getInt("max-instances", 3)));
    }

    @Override
    public void onDisable() {
        if (games == null) {
            return;
        }
        for (Game g : games) {
            if (g == null) {
                continue;
            }
            for (UUID id : g.all()) {
                Player p = Bukkit.getPlayer(id);
                if (p != null) {
                    p.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
                    if (inWorld(p)) {
                        clearAll(p);
                        if (p.getGameMode() == GameMode.SPECTATOR) {
                            p.setGameMode(GameMode.ADVENTURE);
                        }
                        p.teleport(Bukkit.getWorlds().get(0).getSpawnLocation());
                    }
                }
            }
            g.fighters.clear();
            g.spectators.clear();
            if (world != null) {
                for (UUID u : g.bonusItems) {
                    Entity e = Bukkit.getEntity(u);
                    if (e != null) {
                        e.remove();
                    }
                }
            }
        }
    }

    static final class Empty extends ChunkGenerator {
        @Override
        public boolean shouldGenerateNoise() {
            return false;
        }

        @Override
        public boolean shouldGenerateSurface() {
            return false;
        }

        @Override
        public boolean shouldGenerateCaves() {
            return false;
        }

        @Override
        public boolean shouldGenerateDecorations() {
            return false;
        }

        @Override
        public boolean shouldGenerateMobs() {
            return false;
        }

        @Override
        public boolean shouldGenerateStructures() {
            return false;
        }
    }

    private void createWorld() {
        String name = getConfig().getString("world", "blocksumo");
        world = Bukkit.getWorld(name);
        if (world == null) {
            world = new WorldCreator(name).generator(new Empty()).environment(World.Environment.NORMAL).generateStructures(false).createWorld();
            getLogger().info("Monde " + name + " charge.");
        }
        if (world == null) {
            getLogger().severe("Impossible de creer le monde " + name);
            return;
        }
        world.setGameRule(GameRules.ADVANCE_TIME, false);
        world.setGameRule(GameRules.ADVANCE_WEATHER, false);
        world.setGameRule(GameRules.SPAWN_MOBS, false);
        world.setGameRule(GameRules.SPAWN_MONSTERS, false);
        world.setGameRule(GameRules.FALL_DAMAGE, false);
        world.setTime(6000);
        world.setStorm(false);
        world.setSpawnLocation(new Location(world, 0.5, Arena.WY + 1, -3.5));
    }

    /** Dessine l'arene modele en memoire (une seule fois, puis a chaque changement de taille). */
    void drawTemplate() {
        long t0 = System.currentTimeMillis();
        template = new RecordingSink();
        Arena.build(template);
        templateData = new BlockData[template.paletteSize()];
        int invalid = 0;
        for (int i = 0; i < templateData.length; i++) {
            String st = template.state(i);
            try {
                templateData[i] = Bukkit.createBlockData(st == null ? "minecraft:air" : st);
            } catch (IllegalArgumentException e) {
                getLogger().warning("Bloc invalide ignore : " + st);
                templateData[i] = Material.AIR.createBlockData();
                invalid++;
            }
        }
        getLogger().info("Arene dessinee (" + Arena.NAME.replace("'", " ") + " v" + Arena.VERSION + ") : "
                + template.count() + " blocs, " + templateData.length + " etats, " + invalid + " invalide(s), en "
                + (System.currentTimeMillis() - t0) + " ms.");
    }

    BlockData want(int x, int y, int z) {
        int id = template.id(x, y, z);
        return id <= 0 || id >= templateData.length ? null : templateData[id];
    }

    /** Remet la boite (|x|,|z| <= r, y1..y2) de l'arene idx comme le modele ; renvoie le nombre de blocs changes. */
    int restore(int idx, int r, int y1, int y2) {
        int ox = idx * spacing;
        BlockData air = Material.AIR.createBlockData();
        int changed = 0;
        for (int x = -r; x <= r; x++) {
            for (int z = -r; z <= r; z++) {
                for (int y = y1; y <= y2; y++) {
                    BlockData w = want(x, y, z);
                    Block b = world.getBlockAt(ox + x, y, z);
                    if (w == null) {
                        if (!b.getType().isAir()) {
                            b.setBlockData(air, false);
                            changed++;
                        }
                    } else if (!b.getBlockData().equals(w)) {
                        b.setBlockData(w, false);
                        changed++;
                    }
                }
            }
        }
        return changed;
    }

    /** Pose complete de l'arene idx si elle n'a pas encore ete verifiee depuis le demarrage. */
    void ensureArena(int idx) {
        if (verified[idx] || world == null) {
            return;
        }
        long t0 = System.currentTimeMillis();
        int n = restore(idx, Arena.DECOR, Arena.Y_MIN, Arena.Y_MAX);
        verified[idx] = true;
        clearEntities(idx, Arena.DECOR + 4);
        getLogger().info("Arene #" + (idx + 1) + " prete (x " + (idx * spacing) + ") : " + n + " blocs poses en "
                + (System.currentTimeMillis() - t0) + " ms.");
    }

    boolean inWorld(Player p) {
        return world != null && p.getWorld().equals(world);
    }

    // ================================================================ boucles

    private void tickSecond() {
        if (world == null) {
            return;
        }
        for (Game g : games) {
            if (g != null) {
                g.tickSecond();
            }
        }
    }

    private void tickFast() {
        if (world == null) {
            return;
        }
        for (Player p : world.getPlayers()) {
            if (p.getHealth() < p.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH).getValue()) {
                p.setHealth(p.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH).getValue());
            }
            if (p.getFoodLevel() < 20) {
                p.setFoodLevel(20);
            }
            p.setFireTicks(0);
            Game g = gameOf(p.getUniqueId());
            if (g == null) {
                continue;
            }
            Game.Fighter f = g.fighters.get(p.getUniqueId());
            Location l = p.getLocation();
            if (f != null && g.state == Game.State.PLAYING && f.alive && !f.gone && p.getGameMode() != GameMode.SPECTATOR) {
                g.checkFall(p, f);
            } else if (f != null && (g.state == Game.State.WAITING || g.state == Game.State.COUNTDOWN)) {
                if (l.getY() < Arena.WY - 4 || Math.abs(l.getX() - (g.ox + 0.5)) > 9 || Math.abs(l.getZ() - 0.5) > 9) {
                    p.teleport(g.waitSpawn());
                    p.setFallDistance(0);
                }
            } else if (g.state == Game.State.ENDING && l.getY() < Arena.FLOOR - 5 && p.getGameMode() != GameMode.SPECTATOR) {
                p.teleport(g.waitSpawn());
                p.setFallDistance(0);
            } else if (p.getGameMode() == GameMode.SPECTATOR) {
                if (l.distanceSquared(new Location(world, g.ox + 0.5, Arena.FLOOR, 0.5)) > 80 * 80) {
                    p.teleport(g.specSpot());
                }
            }
        }
    }

    // ================================================================ parties

    Game gameOf(UUID id) {
        for (Game g : games) {
            if (g != null && g.contains(id)) {
                return g;
            }
        }
        return null;
    }

    Game gameOfBlock(int x) {
        int idx = Math.floorDiv(x + spacing / 2, spacing);
        return idx >= 0 && idx < games.length ? games[idx] : null;
    }

    Game slot(int i) {
        if (games[i] == null) {
            games[i] = new Game(this, i);
        }
        ensureArena(i);
        return games[i];
    }

    String coreId() {
        return getConfig().getString("eemicore-id", "blocksumo");
    }

    void eemi(String cmd) {
        if (Bukkit.getPluginManager().getPlugin("EemiCore") != null) {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
        }
    }

    /** Statut agrege de toutes les parties pour EemiCore. */
    void sendStatus() {
        int waiting = 0;
        int inGame = 0;
        boolean anyWait = false;
        boolean anyPlay = false;
        boolean anyEnd = false;
        for (Game g : games) {
            if (g == null) {
                continue;
            }
            switch (g.state) {
                case WAITING, COUNTDOWN -> {
                    waiting += g.size();
                    if (g.size() > 0) {
                        anyWait = true;
                    }
                }
                case PLAYING -> {
                    inGame += g.alive();
                    anyPlay = true;
                }
                case ENDING -> anyEnd = true;
            }
        }
        String st = anyWait ? "waiting" : anyPlay ? "playing" : anyEnd ? "ending" : "waiting";
        eemi("eemi status " + coreId() + " " + st + " " + waiting + " " + inGame + " " + getConfig().getInt("max-players", 16));
    }

    boolean canEnter(Player p) {
        List<String> from = getConfig().getStringList("join-from");
        if (!inWorld(p) && !from.isEmpty() && !from.contains(p.getWorld().getName()) && !p.hasPermission("eemiblocksumo.admin")) {
            msg(p, "&cOn rejoint le Block Sumo depuis le lobby (&f/lobby&c).");
            return false;
        }
        return true;
    }

    void join(Player p) {
        if (world == null) {
            msg(p, "&cLe jeu est indisponible.");
            return;
        }
        if (!canEnter(p)) {
            return;
        }
        UUID id = p.getUniqueId();
        Game cur = gameOf(id);
        if (cur != null) {
            if (cur.spectators.contains(id) && (cur.state == Game.State.WAITING || cur.state == Game.State.COUNTDOWN)
                    && cur.size() < getConfig().getInt("max-players", 16)) {
                cur.spectators.remove(id);
                cur.addFighter(p);
                sendStatus();
                return;
            }
            msg(p, "&7Tu es deja dans une partie. &f/bsumo leave &7pour sortir.");
            return;
        }
        int max = getConfig().getInt("max-players", 16);
        Game best = null;
        for (Game g : games) {
            if (g != null && (g.state == Game.State.WAITING || g.state == Game.State.COUNTDOWN) && g.size() < max
                    && (best == null || g.size() > best.size())) {
                best = g;
            }
        }
        if (best == null) {
            for (int i = 0; i < games.length; i++) {
                if (games[i] == null) {
                    best = slot(i);
                    break;
                }
            }
        }
        if (best == null) {
            msg(p, "&cToutes les parties sont pleines ou en cours. &7Regarde avec &f/bsumo spectate&7.");
            return;
        }
        ensureArena(best.idx);
        best.addFighter(p);
        sendStatus();
    }

    void spectate(Player p, String target) {
        if (!canEnter(p)) {
            return;
        }
        Game g = null;
        if (target != null) {
            Player t = Bukkit.getPlayerExact(target);
            if (t == null) {
                msg(p, "&cJoueur introuvable.");
                return;
            }
            g = gameOf(t.getUniqueId());
            if (g == null) {
                msg(p, "&c" + t.getName() + " n'est pas en Block Sumo.");
                return;
            }
        }
        if (g == null) {
            for (Game x : games) {
                if (x != null && (x.state == Game.State.PLAYING || x.state == Game.State.ENDING)) {
                    g = x;
                    break;
                }
            }
        }
        if (g == null) {
            msg(p, "&7Aucune partie en cours a regarder.");
            return;
        }
        Game cur = gameOf(p.getUniqueId());
        if (cur != null) {
            if (cur.fighters.containsKey(p.getUniqueId())) {
                msg(p, "&7Tu es deja inscrit.");
                return;
            }
            cur.spectators.remove(p.getUniqueId());
        }
        g.spectators.add(p.getUniqueId());
        p.teleport(g.specSpot());
        p.setGameMode(GameMode.SPECTATOR);
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (p.isOnline() && inWorld(p)) {
                p.getInventory().clear();
            }
        }, 2L);
        if (g.board != null) {
            p.setScoreboard(g.board);
        }
        msg(p, "&7Tu regardes la partie #" + (g.idx + 1) + ". &f/bsumo leave &7pour sortir.");
    }

    void leave(Player p, boolean teleport) {
        Game g = gameOf(p.getUniqueId());
        if (g == null) {
            return;
        }
        g.leave(p);
        if (g.board != null && p.getScoreboard() == g.board) {
            p.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
        }
        if (teleport && inWorld(p)) {
            toLobby(p);
        }
        sendStatus();
    }

    void toLobby(Player p) {
        clearAll(p);
        p.setGlowing(false);
        p.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
        if (p.getGameMode() == GameMode.SPECTATOR) {
            p.setGameMode(GameMode.ADVENTURE);
        }
        String cmd = getConfig().getString("lobby-command", "lobby");
        if (!p.performCommand(cmd) || inWorld(p)) {
            Bukkit.getScheduler().runTaskLater(this, () -> {
                if (p.isOnline() && inWorld(p)) {
                    p.teleport(Bukkit.getWorlds().get(0).getSpawnLocation());
                }
            }, 5L);
        }
    }

    // ================================================================ evenements

    private boolean builder(Player p) {
        return p.isOp() && p.getGameMode() == GameMode.CREATIVE && gameOf(p.getUniqueId()) == null;
    }

    /** Combattant en vie dans une partie en cours (sinon null). */
    Game.Fighter fighting(Player p) {
        Game g = gameOf(p.getUniqueId());
        if (g == null || g.state != Game.State.PLAYING) {
            return null;
        }
        Game.Fighter f = g.fighters.get(p.getUniqueId());
        return f != null && f.alive && !f.gone ? f : null;
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent e) {
        if (world != null && e.getFrom().equals(world)) {
            leave(e.getPlayer(), false);
            Player p = e.getPlayer();
            // on ne garde rien du jeu en partant (laine, baton...)
            Bukkit.getScheduler().runTask(this, () -> removeKit(p));
        }
    }

    void removeKit(Player p) {
        if (!p.isOnline() || inWorld(p)) {
            return;
        }
        p.removePotionEffect(org.bukkit.potion.PotionEffectType.JUMP_BOOST);
        ItemStack cursor = p.getItemOnCursor();
        if (cursor != null && cursor.hasItemMeta() && cursor.getItemMeta().getPersistentDataContainer().has(kitKey, PersistentDataType.STRING)) {
            p.setItemOnCursor(null);
        }
        ItemStack[] cont = p.getInventory().getContents();
        for (int i = 0; i < cont.length; i++) {
            ItemStack s = cont[i];
            if (s != null && s.hasItemMeta() && s.getItemMeta().getPersistentDataContainer().has(kitKey, PersistentDataType.STRING)) {
                p.getInventory().setItem(i, null);
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        boolean was = gameOf(p.getUniqueId()) != null;
        UUID qid = p.getUniqueId();
        placeSeen.remove(qid);
        placeWarned.remove(qid);
        breakWarned.remove(qid);
        debugDone.removeIf(s -> s.startsWith(qid.toString()));
        leave(p, false);
        if (was && inWorld(p)) {
            clearAll(p);
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        if (inWorld(p)) {
            Bukkit.getScheduler().runTaskLater(this, () -> {
                if (p.isOnline() && inWorld(p)) {
                    toLobby(p);
                }
            }, 10L);
        }
    }

    // ---------------------------------------------------------------- pose, casse : reprise si un autre plugin bloque
    // 17/11/2026 : sur ce serveur un plugin non identifie annule des PlayerInteractEvent (journal d'EemiEntrainement :
    // useItemInHand=ALLOW, useInteractedBlock=DENY, annule=true, aucun BlockPlaceEvent). Nos evenements passent en
    // HIGHEST, et des replis MONITOR font l'action eux-memes (en respectant les regles du jeu) quand elle n'a pas eu lieu.

    /** Pose validee par onPlace (pour la reprise si un autre plugin l'annule apres nous). */
    private BlockPlaceEvent approvedPlace;
    private BlockData approvedData;
    private boolean placeCancelledEarly;
    /** Casse validee par onBreak (meme principe). */
    private BlockBreakEvent approvedBreak;
    private final Set<UUID> placeWarned = new HashSet<>();
    private final Set<UUID> breakWarned = new HashSet<>();
    /** Joueurs pour qui un BlockPlaceEvent est arrive jusqu'a nous depuis leur dernier clic droit. */
    private final Set<UUID> placeSeen = new HashSet<>();
    private final Set<String> debugDone = new HashSet<>();

    String kitOf(ItemStack it) {
        return it != null && it.hasItemMeta() ? it.getItemMeta().getPersistentDataContainer().get(kitKey, PersistentDataType.STRING) : null;
    }

    /** Une ligne de diagnostic par joueur et par raison, dans la console. */
    void debugOnce(Player p, String what) {
        if (getConfig().getBoolean("debug-place", true) && debugDone.add(p.getUniqueId() + what)) {
            getLogger().info("[pose] " + p.getName() + " : " + what);
        }
    }

    /** Raison pour laquelle le jeu refuse une pose de laine ou de TNT en b, ou null si elle est permise. */
    static String refusal(Game g, Game.Fighter f, Block b, String kit) {
        if (g == null) {
            return "pas dans une partie";
        }
        if (f == null) {
            return "pas en jeu (partie " + g.state + ")";
        }
        if (!"wool".equals(kit) && !"tnt".equals(kit)) {
            return "objet " + (kit == null ? "hors kit" : kit);
        }
        if (!g.inBuildZone(b.getX(), b.getY(), b.getZ())) {
            return "hors de la zone de construction (" + b.getX() + " " + b.getY() + " " + b.getZ() + ")";
        }
        return null;
    }

    /** Pose une TNT allumee de la partie g en b et retire une TNT de la main hs. */
    void spawnTnt(Player p, Game g, Block b, EquipmentSlot hs) {
        ItemStack it = p.getInventory().getItem(hs);
        if (it != null && it.getType() == Material.TNT) {
            it.setAmount(it.getAmount() - 1);
            p.getInventory().setItem(hs, it.getAmount() > 0 ? it : null);
        }
        Location l = b.getLocation().add(0.5, 0, 0.5);
        int fuse = Math.max(10, getConfig().getInt("bonus.tnt-fuse", 30));
        world.spawn(l, TNTPrimed.class, t -> {
            t.setFuseTicks(fuse);
            t.setSource(p);
            t.getPersistentDataContainer().set(gameKey, PersistentDataType.INTEGER, g.idx);
        });
    }

    /** Un joueur (hors spectateurs) ou une TNT allumee occupe-t-il la case b ? */
    boolean occupied(Block b) {
        BoundingBox box = BoundingBox.of(b);
        for (Player o : b.getWorld().getPlayers()) {
            if (o.getGameMode() != GameMode.SPECTATOR && o.getBoundingBox().overlaps(box)) {
                return true;
            }
        }
        return !b.getWorld().getNearbyEntities(box, en -> en instanceof TNTPrimed).isEmpty();
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlaceEarly(BlockPlaceEvent e) {
        placeCancelledEarly = e.isCancelled();
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlace(BlockPlaceEvent e) {
        Block b = e.getBlock();
        if (world == null || !b.getWorld().equals(world)) {
            return;
        }
        Player p = e.getPlayer();
        if (builder(p)) {
            return;
        }
        Game g = gameOf(p.getUniqueId());
        Game.Fighter f = fighting(p);
        String kit = kitOf(e.getItemInHand());
        if (g != null) {
            placeSeen.add(p.getUniqueId());
        }
        String why = refusal(g, f, b, kit);
        if (why != null) {
            e.setCancelled(true);
            if (f != null && ("wool".equals(kit) || "tnt".equals(kit))) {
                p.sendActionBar(c("&cTu ne peux pas construire ici."));
            }
            if (g != null) {
                debugOnce(p, "pose refusee par EemiBlockSumo : " + why);
            }
            return;
        }
        if (kit.equals("tnt")) {
            e.setCancelled(true);
            spawnTnt(p, g, b, e.getHand());
            return;
        }
        if (!isWool(b.getType())) {
            e.setCancelled(true);
            return;
        }
        e.setCancelled(false);
        e.setBuild(true);
        approvedPlace = e;
        approvedData = e.getBlockPlaced().getBlockData().clone();
        g.wool.put(Game.key(b.getX(), b.getY(), b.getZ()), System.currentTimeMillis());
        g.lava.remove(Game.key(b.getX(), b.getY(), b.getZ()));
        boolean off = e.getHand() == EquipmentSlot.OFF_HAND;
        int slot = p.getInventory().getHeldItemSlot();
        Bukkit.getScheduler().runTask(this, () -> {
            if (p.isOnline() && fighting(p) == f) {
                g.refillWool(p, f, off, slot);
            }
        });
    }

    /** Un autre plugin a annule une pose de laine que nous avions validee : on la repose au tick suivant. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlaceMonitor(BlockPlaceEvent e) {
        if (e != approvedPlace) {
            return;
        }
        approvedPlace = null;
        if (!e.isCancelled() && e.canBuild()) {
            return;
        }
        Player p = e.getPlayer();
        Block b = e.getBlock();
        BlockData data = approvedData;
        if (placeWarned.add(p.getUniqueId())) {
            getLogger().warning("Pose de " + p.getName() + " refusee par un autre plugin (annulee=" + e.isCancelled()
                    + ", canBuild=" + e.canBuild() + ", " + (placeCancelledEarly ? "deja annulee avant nous" : "pas annulee avant nous")
                    + ") : laine reposee par EemiBlockSumo.");
        }
        Game.Fighter f = fighting(p);
        Game g = gameOf(p.getUniqueId());
        long k = Game.key(b.getX(), b.getY(), b.getZ());
        Bukkit.getScheduler().runTask(this, () -> {
            boolean ok = p.isOnline() && f != null && fighting(p) == f && (b.getType().isAir() || b.getType() == Material.LAVA) && !occupied(b);
            if (!ok) {
                if (g != null && !isWool(b.getType())) {
                    g.wool.remove(k);
                }
                return;
            }
            b.setBlockData(data, false);
            g.wool.put(k, System.currentTimeMillis());
        });
    }

    /**
     * Repli de tout clic droit / gauche d'un combattant avec un objet du kit : si l'action (pose de laine ou de TNT,
     * lancer de boule ou de perle, casse aux cisailles) n'a pas eu lieu au tick suivant, on la fait nous-memes.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onInteractMonitor(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        if (world == null || !p.getWorld().equals(world) || builder(p) || e.getHand() == null) {
            return;
        }
        Game.Fighter f = fighting(p);
        if (f == null) {
            return;
        }
        Game g = gameOf(p.getUniqueId());
        Action a = e.getAction();
        String kit = kitOf(e.getItem());
        EquipmentSlot hand = e.getHand();
        String state = "useItemInHand=" + e.useItemInHand() + ", useInteractedBlock=" + e.useInteractedBlock() + ", annule=" + e.isCancelled();
        UUID id = p.getUniqueId();
        if (a == Action.RIGHT_CLICK_BLOCK && e.getClickedBlock() != null && ("wool".equals(kit) || "tnt".equals(kit))) {
            Block clicked = e.getClickedBlock();
            Block target = clicked.isReplaceable() ? clicked : clicked.getRelative(e.getBlockFace());
            Material mat = e.getItem().getType();
            placeSeen.remove(id);
            int slot = p.getInventory().getHeldItemSlot();
            Bukkit.getScheduler().runTask(this, () -> placeFallback(p, g, f, target, kit, mat, hand, slot, state));
        } else if ((a == Action.RIGHT_CLICK_AIR || a == Action.RIGHT_CLICK_BLOCK) && ("neige".equals(kit) || "perle".equals(kit))) {
            Material mat = e.getItem().getType();
            if (p.hasCooldown(mat)) {
                return;
            }
            int slot = hand == EquipmentSlot.OFF_HAND ? 40 : p.getInventory().getHeldItemSlot();
            int amount = e.getItem().getAmount();
            Bukkit.getScheduler().runTask(this, () -> launchFallback(p, f, kit, mat, slot, amount, state));
        } else if (a == Action.LEFT_CLICK_BLOCK && "shears".equals(kit) && e.getClickedBlock() != null
                && (e.isCancelled() || e.useItemInHand() == Event.Result.DENY)) {
            // un clic gauche annule empeche de commencer a casser : on casse nous-memes la laine de la partie
            Block b = e.getClickedBlock();
            Bukkit.getScheduler().runTask(this, () -> {
                if (!p.isOnline() || fighting(p) != f) {
                    return;
                }
                debugOnce(p, "clic gauche annule par un autre plugin (" + state + ") : laine cassee par EemiBlockSumo");
                g.breakGameBlock(b);
            });
        }
    }

    private void placeFallback(Player p, Game g, Game.Fighter f, Block target, String kit, Material mat, EquipmentSlot hand, int slot, String state) {
        UUID id = p.getUniqueId();
        if (!p.isOnline() || fighting(p) != f || !inWorld(p)) {
            return;
        }
        if (!(target.getType().isAir() || target.isReplaceable()) || placeSeen.contains(id)) {
            return; // la pose normale a marche, ou notre onPlace l'a vue (et refusee : raison deja notee)
        }
        ItemStack held = p.getInventory().getItem(hand);
        if (held == null || held.getType() != mat || !kit.equals(kitOf(held))) {
            return; // objet change entre-temps
        }
        String why = refusal(g, f, target, kit);
        if (why != null) {
            debugOnce(p, "clic droit sans pose, refusee : " + why);
            return;
        }
        if (p.getEyeLocation().distanceSquared(target.getLocation().add(0.5, 0.5, 0.5)) > 7 * 7) {
            return;
        }
        debugOnce(p, "clic droit sans pose (" + state + ", aucun BlockPlaceEvent recu) : " + kit + " pose par EemiBlockSumo");
        if (kit.equals("tnt")) {
            spawnTnt(p, g, target, hand);
            return;
        }
        if (!isWool(mat) || occupied(target)) {
            return;
        }
        g.lava.remove(Game.key(target.getX(), target.getY(), target.getZ()));
        target.setType(mat, false);
        g.wool.put(Game.key(target.getX(), target.getY(), target.getZ()), System.currentTimeMillis());
        p.playSound(target.getLocation(), target.getBlockData().getSoundGroup().getPlaceSound(), 1f, 0.8f);
        g.refillWool(p, f, hand == EquipmentSlot.OFF_HAND, slot);
    }

    private void launchFallback(Player p, Game.Fighter f, String kit, Material mat, int slot, int amount, String state) {
        if (!p.isOnline() || fighting(p) != f || !inWorld(p)) {
            return;
        }
        ItemStack cur = p.getInventory().getItem(slot);
        if (cur == null || cur.getType() != mat || !kit.equals(kitOf(cur)) || cur.getAmount() != amount || p.hasCooldown(mat)) {
            return; // lance normalement (pile diminuee), ou objet change
        }
        debugOnce(p, "clic droit sans lancer (" + state + ") : " + kit + " lance par EemiBlockSumo");
        Projectile pr;
        if (mat == Material.SNOWBALL) {
            Snowball sb = p.launchProjectile(Snowball.class);
            ItemStack one = cur.clone();
            one.setAmount(1);
            sb.setItem(one);
            pr = sb;
        } else {
            pr = p.launchProjectile(EnderPearl.class);
        }
        if (!pr.isValid()) {
            return; // lancer refuse (ProjectileLaunchEvent annule)
        }
        cur.setAmount(cur.getAmount() - 1);
        p.getInventory().setItem(slot, cur.getAmount() > 0 ? cur : null);
        p.setCooldown(mat, mat == Material.ENDER_PEARL ? 20 : 4);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onBreak(BlockBreakEvent e) {
        Block b = e.getBlock();
        if (world == null || !b.getWorld().equals(world)) {
            return;
        }
        Player p = e.getPlayer();
        if (builder(p)) {
            return;
        }
        Game g = gameOf(p.getUniqueId());
        Game.Fighter f = fighting(p);
        if (g == null || f == null || !g.isGameBlock(b)) {
            e.setCancelled(true);
            return;
        }
        e.setCancelled(false);
        e.setDropItems(false);
        e.setExpToDrop(0);
        approvedBreak = e;
    }

    /** Casse validee : on oublie le bloc ; si un autre plugin l'a annulee, on casse la laine nous-memes. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onBreakMonitor(BlockBreakEvent e) {
        if (e != approvedBreak) {
            return;
        }
        approvedBreak = null;
        Player p = e.getPlayer();
        Block b = e.getBlock();
        Game g = gameOf(p.getUniqueId());
        if (g == null) {
            return;
        }
        if (!e.isCancelled()) {
            long k = Game.key(b.getX(), b.getY(), b.getZ());
            g.wool.remove(k);
            return;
        }
        if (breakWarned.add(p.getUniqueId())) {
            getLogger().warning("Casse de " + p.getName() + " refusee par un autre plugin : laine retiree par EemiBlockSumo.");
        }
        Game.Fighter f = fighting(p);
        Bukkit.getScheduler().runTask(this, () -> {
            if (p.isOnline() && f != null && fighting(p) == f) {
                g.breakGameBlock(b);
            }
        });
    }

    /** Un BlockDamageEvent annule bloque aussi la casse : permis sur la laine de la partie. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onBlockDamage(BlockDamageEvent e) {
        Block b = e.getBlock();
        if (world == null || !b.getWorld().equals(world) || builder(e.getPlayer())) {
            return;
        }
        Game g = gameOf(e.getPlayer().getUniqueId());
        if (g != null && fighting(e.getPlayer()) != null && g.isGameBlock(b)) {
            e.setCancelled(false);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onExplode(EntityExplodeEvent e) {
        if (world == null || !e.getEntity().getWorld().equals(world)) {
            return;
        }
        e.setYield(0f);
        Integer gi = e.getEntity().getPersistentDataContainer().get(gameKey, PersistentDataType.INTEGER);
        Game g = gi == null || gi < 0 || gi >= games.length ? null : games[gi];
        if (g == null || g.state != Game.State.PLAYING) {
            e.blockList().clear();
            return;
        }
        // TNT de la partie : on la laisse exploser meme si un autre plugin l'a refusee (seule la laine casse)
        e.setCancelled(false);
        e.blockList().removeIf(b -> {
            if (!isWool(b.getType())) {
                return true;
            }
            long k = Game.key(b.getX(), b.getY(), b.getZ());
            return g.wool.remove(k) == null;
        });
        // recul de l'explosion, applique nous-memes (les degats d'explosion sont annules)
        Location c = e.getLocation();
        double radius = 4.5;
        boolean fire = e.getEntity() instanceof Fireball;
        double power = fire ? getConfig().getDouble("bonus.fireball-power", 1.4) : getConfig().getDouble("bonus.tnt-power", 1.6);
        UUID src = e.getEntity() instanceof TNTPrimed t && t.getSource() instanceof Player sp ? sp.getUniqueId()
                : e.getEntity() instanceof Fireball fb && fb.getShooter() instanceof Player sp2 ? sp2.getUniqueId() : null;
        for (Game.Fighter f : g.fighters.values()) {
            Player p = Bukkit.getPlayer(f.id);
            if (p == null || !f.alive || f.gone || !inWorld(p) || g.protectedNow(f)) {
                continue;
            }
            Vector d = p.getLocation().toVector().subtract(c.toVector());
            double dist = d.length();
            if (dist > radius) {
                continue;
            }
            double k = 1 - dist / radius;
            Vector hz = new Vector(d.getX(), 0, d.getZ());
            if (hz.lengthSquared() < 0.01) {
                hz = new Vector(0.01, 0, 0);
            }
            Vector v = hz.normalize().multiply(power * (0.4 + k)).setY(0.45 + 0.5 * k);
            if (src != null && !src.equals(f.id)) {
                g.hit(f, src);
            }
            Bukkit.getScheduler().runTask(this, () -> p.setVelocity(v));
        }
    }

    static Player attacker(Entity damager) {
        if (damager instanceof Player p) {
            return p;
        }
        if (damager instanceof Projectile pr && pr.getShooter() instanceof Player p) {
            return p;
        }
        return null;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDamage(EntityDamageEvent e) {
        if (world == null || !e.getEntity().getWorld().equals(world)) {
            return;
        }
        if (!(e.getEntity() instanceof Player v)) {
            e.setCancelled(true);
            return;
        }
        Game g = gameOf(v.getUniqueId());
        Game.Fighter fv = fighting(v);
        if (g == null || fv == null || g.protectedNow(fv) || !(e instanceof EntityDamageByEntityEvent ed)
                || ed.getDamager() instanceof Explosive) {
            e.setCancelled(true);
            return;
        }
        Player a = attacker(ed.getDamager());
        Game.Fighter fa = a == null ? null : fighting(a);
        if (fa == null || a.equals(v) || gameOf(a.getUniqueId()) != g) {
            e.setCancelled(true);
            return;
        }
        if (e.isCancelled()) {
            // coup refuse par un autre plugin : rien n'est compte
            return;
        }
        if (g.protectedNow(fa)) {
            // frapper fait perdre sa protection de reapparition
            fa.protectUntil = 0;
        }
        g.hit(fv, a.getUniqueId());
        // pas de vrais degats : un coup minuscule (le recul reste), la vie est remise au maximum toutes les 2 ticks
        e.setDamage(Math.min(e.getDamage(), 0.5));
    }

    @EventHandler
    public void onProjectileHit(ProjectileHitEvent e) {
        if (world == null || !(e.getEntity() instanceof Snowball sb) || !sb.getWorld().equals(world)) {
            return;
        }
        ItemStack it = sb.getItem();
        if (!it.hasItemMeta() || !"neige".equals(it.getItemMeta().getPersistentDataContainer().get(kitKey, PersistentDataType.STRING))) {
            return;
        }
        if (!(e.getHitEntity() instanceof Player v) || !(sb.getShooter() instanceof Player a) || a.equals(v)) {
            return;
        }
        Game g = gameOf(v.getUniqueId());
        Game.Fighter fv = fighting(v);
        Game.Fighter fa = fighting(a);
        if (g == null || fv == null || fa == null || gameOf(a.getUniqueId()) != g || g.protectedNow(fv)) {
            return;
        }
        g.hit(fv, a.getUniqueId());
        Vector dir = sb.getVelocity().setY(0);
        if (dir.lengthSquared() < 0.0001) {
            return;
        }
        double pw = getConfig().getDouble("bonus.snowball-power", 0.9);
        Vector vel = dir.normalize().multiply(pw).setY(0.38);
        Bukkit.getScheduler().runTask(this, () -> v.setVelocity(vel));
    }

    @EventHandler(ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent e) {
        Item item = e.getItem();
        if (world == null || !item.getWorld().equals(world)) {
            return;
        }
        String type = item.getPersistentDataContainer().get(bonusKey, PersistentDataType.STRING);
        e.setCancelled(true);
        if (type == null || !(e.getEntity() instanceof Player p)) {
            return;
        }
        Integer gi = item.getPersistentDataContainer().get(gameKey, PersistentDataType.INTEGER);
        Game g = gameOf(p.getUniqueId());
        Game.Fighter f = fighting(p);
        if (g == null || f == null || gi == null || gi != g.idx) {
            return;
        }
        g.pickup(p, f, item, type);
    }

    @EventHandler(ignoreCancelled = true)
    public void onMerge(ItemMergeEvent e) {
        if (e.getEntity().getPersistentDataContainer().has(bonusKey, PersistentDataType.STRING)
                || e.getTarget().getPersistentDataContainer().has(bonusKey, PersistentDataType.STRING)) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInteract(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        if (world == null || !p.getWorld().equals(world) || builder(p)) {
            return;
        }
        if (e.getAction() == Action.LEFT_CLICK_BLOCK && e.getClickedBlock() != null) {
            // un clic gauche annule empeche de casser : on le permet sur la laine de la partie
            Game g = gameOf(p.getUniqueId());
            if (g != null && fighting(p) != null && g.isGameBlock(e.getClickedBlock())) {
                e.setUseInteractedBlock(Event.Result.ALLOW);
                e.setUseItemInHand(Event.Result.ALLOW);
            }
            return;
        }
        // on ne refuse le bloc clique que s'il s'actionne (portillon, lanterne...) : refuser un bloc ordinaire
        // (quartz, laine) peut empecher Paper de poser l'objet tenu (le bloc se pose puis disparait chez le client)
        if (e.getAction() == Action.PHYSICAL
                || (e.getAction() == Action.RIGHT_CLICK_BLOCK && e.getClickedBlock() != null && e.getClickedBlock().getType().isInteractable())) {
            e.setUseInteractedBlock(Event.Result.DENY);
        }
        if ((e.getAction() == Action.RIGHT_CLICK_AIR || e.getAction() == Action.RIGHT_CLICK_BLOCK) && "feu".equals(kitOf(e.getItem()))) {
            e.setUseItemInHand(Event.Result.DENY);
            e.setUseInteractedBlock(Event.Result.DENY);
            if (e.getHand() != null) {
                launchFireball(p, e.getHand());
            }
            return;
        }
        if (e.getAction() == Action.RIGHT_CLICK_AIR || e.getAction() == Action.RIGHT_CLICK_BLOCK) {
            ItemStack it = e.getItem();
            boolean kit = it != null && it.hasItemMeta() && it.getItemMeta().getPersistentDataContainer().has(kitKey, PersistentDataType.STRING);
            // piege connu : si on refuse le bloc clique, il faut AUTORISER l'objet sinon la laine n'est pas posee
            e.setUseItemInHand(kit && fighting(p) != null ? Event.Result.ALLOW : Event.Result.DENY);
        }
    }

    /** Lance une boule de feu de la partie (recul seulement, ne casse que la laine). */
    void launchFireball(Player p, EquipmentSlot hand) {
        Game.Fighter f = fighting(p);
        Game g = gameOf(p.getUniqueId());
        if (f == null || g == null || p.hasCooldown(Material.FIRE_CHARGE)) {
            return;
        }
        ItemStack it = p.getInventory().getItem(hand);
        if (it == null || it.getType() != Material.FIRE_CHARGE) {
            return;
        }
        Fireball fb = p.launchProjectile(Fireball.class);
        if (!fb.isValid()) {
            return;
        }
        fb.setYield(1.5f);
        fb.setIsIncendiary(false);
        fb.setVelocity(p.getEyeLocation().getDirection().multiply(1.1));
        fb.getPersistentDataContainer().set(gameKey, PersistentDataType.INTEGER, g.idx);
        it.setAmount(it.getAmount() - 1);
        p.getInventory().setItem(hand, it.getAmount() > 0 ? it : null);
        p.setCooldown(Material.FIRE_CHARGE, 15);
        p.getWorld().playSound(p.getLocation(), org.bukkit.Sound.ENTITY_GHAST_SHOOT, 0.8f, 1.2f);
    }

    // ---------------------------------------------------------------- lave : ni coulee, ni feu
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onFlow(BlockFromToEvent e) {
        if (world != null && e.getBlock().getWorld().equals(world)) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onIgnite(BlockIgniteEvent e) {
        if (world != null && e.getBlock().getWorld().equals(world)) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onBurn(BlockBurnEvent e) {
        if (world != null && e.getBlock().getWorld().equals(world)) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onLaunch(ProjectileLaunchEvent e) {
        if (world == null || !e.getEntity().getWorld().equals(world)) {
            return;
        }
        if (e.getEntity().getShooter() instanceof Player p) {
            if (builder(p)) {
                return;
            }
            if (fighting(p) != null) {
                e.setCancelled(false);
                return;
            }
        }
        e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onTeleport(PlayerTeleportEvent e) {
        if (e.getCause() != PlayerTeleportEvent.TeleportCause.ENDER_PEARL || world == null || !e.getTo().getWorld().equals(world)) {
            return;
        }
        Player p = e.getPlayer();
        Game g = gameOf(p.getUniqueId());
        if (g == null || fighting(p) == null || !g.inArea(e.getTo())) {
            if (!e.isCancelled()) {
                msg(p, "&cTa perle est sortie de l'arene.");
            }
            e.setCancelled(true);
        } else {
            e.setCancelled(false);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onGlide(EntityToggleGlideEvent e) {
        if (world != null && e.getEntity().getWorld().equals(world) && e.isGliding()) {
            e.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onFood(FoodLevelChangeEvent e) {
        if (world != null && e.getEntity().getWorld().equals(world)) {
            e.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent e) {
        if (world != null && e.getPlayer().getWorld().equals(world) && !builder(e.getPlayer())) {
            e.setCancelled(true);
        }
    }

    // ================================================================ commandes

    Game gameArg(CommandSender s, String[] a, int i, boolean create) {
        if (a.length > i) {
            try {
                int n = Integer.parseInt(a[i]) - 1;
                if (n >= 0 && n < games.length) {
                    if (!create && games[n] == null) {
                        msg(s, "&7La partie #" + (n + 1) + " n'existe pas encore.");
                        return null;
                    }
                    return slot(n);
                }
            } catch (NumberFormatException ignored) {
                // pas un numero
            }
            msg(s, "&cNumero de partie invalide (1 a " + games.length + ").");
            return null;
        }
        if (s instanceof Player p) {
            Game g = gameOf(p.getUniqueId());
            if (g != null) {
                return g;
            }
        }
        for (Game g : games) {
            if (g != null && g.size() > 0) {
                return g;
            }
        }
        return create || games[0] != null ? slot(0) : null;
    }

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        String sub = a.length == 0 ? "join" : a[0].toLowerCase();
        boolean admin = s.hasPermission("eemiblocksumo.admin");
        switch (sub) {
            case "join", "rejoindre" -> {
                if (s instanceof Player p) {
                    join(p);
                }
            }
            case "leave", "quitter" -> {
                if (s instanceof Player p) {
                    if (gameOf(p.getUniqueId()) != null) {
                        leave(p, true);
                    } else {
                        msg(p, "&7Tu n'es pas dans une partie.");
                    }
                }
            }
            case "spectate", "regarder" -> {
                if (s instanceof Player p) {
                    spectate(p, a.length > 1 ? a[1] : null);
                }
            }
            case "parties" -> {
                if (!admin) {
                    msg(s, "&cPermission refusee.");
                    return true;
                }
                for (int i = 0; i < games.length; i++) {
                    Game g = games[i];
                    msg(s, "&f#" + (i + 1) + " &7" + (g == null ? "libre" : g.state + ", inscrits " + g.size() + ", en vie " + g.alive()
                            + ", spectateurs " + g.spectators.size() + (g.state == Game.State.PLAYING ? ", " + Game.fmt(g.elapsed) : "")));
                }
            }
            case "start" -> {
                if (!admin) {
                    msg(s, "&cPermission refusee.");
                    return true;
                }
                Game g = gameArg(s, a, 1, !sub.equals("stop"));
                if (g == null) {
                    return true;
                }
                if (g.state == Game.State.PLAYING || g.state == Game.State.ENDING) {
                    msg(s, "&cLa partie #" + (g.idx + 1) + " est deja en cours.");
                } else if (g.size() == 0) {
                    msg(s, "&cPersonne n'est inscrit a la partie #" + (g.idx + 1) + ".");
                } else {
                    g.start();
                }
            }
            case "stop" -> {
                if (!admin) {
                    msg(s, "&cPermission refusee.");
                    return true;
                }
                Game g = gameArg(s, a, 1, !sub.equals("stop"));
                if (g == null) {
                    return true;
                }
                if (g.state == Game.State.PLAYING) {
                    g.tell("&cPartie arretee par un admin.");
                }
                g.state = Game.State.ENDING;
                g.finish();
                msg(s, "&7Partie #" + (g.idx + 1) + " remise a zero.");
            }
            case "build" -> {
                if (!admin) {
                    msg(s, "&cPermission refusee.");
                    return true;
                }
                Game g = gameArg(s, a, 1, !sub.equals("stop"));
                if (g == null) {
                    return true;
                }
                if (g.state == Game.State.PLAYING || g.state == Game.State.ENDING) {
                    msg(s, "&cImpossible pendant une partie.");
                    return true;
                }
                verified[g.idx] = false;
                ensureArena(g.idx);
                msg(s, "&aArene #" + (g.idx + 1) + " reposee.");
            }
            case "reload" -> {
                if (!admin) {
                    msg(s, "&cPermission refusee.");
                    return true;
                }
                reloadConfig();
                msg(s, "&aConfig rechargee. &7(max-instances et arena-spacing : au redemarrage)");
            }
            case "info" -> {
                int n = 0;
                for (Game g : games) {
                    n += g == null ? 0 : g.size();
                }
                msg(s, "&7Map &d" + Arena.NAME + " &7(v" + Arena.VERSION + ")&7, parties max &f" + games.length + "&7, joueurs &f" + n);
            }
            default -> {
                msg(s, "&f/bsumo join &7- rejoindre | &f/bsumo leave &7- quitter | &f/bsumo spectate [joueur] &7- regarder");
                if (admin) {
                    msg(s, "&c/bsumo parties | start [n] | stop [n] | build [n] | reload | info");
                }
            }
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String label, String[] a) {
        List<String> out = new ArrayList<>(List.of("join", "leave", "spectate"));
        if (s.hasPermission("eemiblocksumo.admin")) {
            out.addAll(List.of("parties", "start", "stop", "build", "reload", "info"));
        }
        if (a.length == 1) {
            out.removeIf(x -> !x.startsWith(a[0].toLowerCase()));
            return out;
        }
        if (a.length == 2 && a[0].equalsIgnoreCase("spectate")) {
            List<String> names = new ArrayList<>();
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (gameOf(p.getUniqueId()) != null && p.getName().toLowerCase().startsWith(a[1].toLowerCase())) {
                    names.add(p.getName());
                }
            }
            return names;
        }
        return List.of();
    }
}
