package fr.eemicraft.casino;

import io.papermc.paper.entity.TeleportFlag;
import io.papermc.paper.event.player.AsyncChatEvent;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Horse;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

/**
 * Course de chevaux de l'hippodrome (voir CHEVAUX.md). Une course partagee toutes les ~2 minutes :
 * paris (75 s, chevaux au paddock) -> depart (stalles) -> course (~32 s, chevaux montes teleportes a chaque tick
 * le long de leur couloir, d'apres les temps de passage tires par {@link CourseModel}) -> photo-finish eventuel ->
 * arrivee et paiement. Les cotes sont fixees a l'ouverture des paris.
 */
final class Hippodrome {
    enum Phase { OFF, PARIS, DEPART, COURSE, PHOTO, ARRIVEE }

    enum Type {
        GAGNANT("Gagnant", 1, "&a"), PLACE("Placé", 1, "&b"), COUPLE("Couplé", 2, "&d"), TIERCE("Tiercé", 3, "&6");
        final String label;
        final int picks;
        final String color;

        Type(String label, int picks, String color) {
            this.label = label;
            this.picks = picks;
            this.color = color;
        }
    }

    /** Un pari : chevaux = indices dans les partants (ordre compte pour le tierce). */
    record Bet(UUID id, String name, Type type, int[] horses, long stake, double cote) {
    }

    final class Session {
        Type type = Type.GAGNANT;
        final List<Integer> picks = new ArrayList<>();
        Gui gui;
        /** Montant libre tape dans le chat (0 = barre des mises). */
        long custom;
    }

    /** Joueurs qui doivent taper un montant libre dans le chat, et jusqu'a quand. */
    private final Map<UUID, Long> askingAmount = new java.util.concurrent.ConcurrentHashMap<>();
    private boolean listening;
    /** Passage secret : ouvert jusqu'a doorCloseAt (ms), refermé seulement quand personne n'est dedans. */
    private boolean doorOpen;
    private long doorCloseAt;
    private final Set<UUID> foundDoor = new HashSet<>();

    static final double RM = (HippoBuilder.RI + HippoBuilder.RO) / 2.0;
    static final double P = 4 * HippoBuilder.XS + 2 * Math.PI * RM;
    static final double S0 = -1.4;
    static final int N = 8;
    static final int[] HORSE_SLOTS = {9, 10, 11, 12, 13, 14, 15, 16};
    static final int[] TYPE_SLOTS = {19, 21, 23, 25};
    static final int[] BET_SLOTS = {37, 38, 39, 40, 41, 42, 43};
    static final double PAD_RX = 7.0, PAD_RZ = 4.0;

    private final EemiCasino pl;
    private final Random rnd = new Random();
    final Ecurie ecurie;
    private volatile CourseModel.Params params = new CourseModel.Params();
    private volatile CourseModel.Pay pay = new CourseModel.Pay();
    /** Partants figes a l'ouverture des paris (cotes et course tirees sur les memes stats). */
    private List<CourseModel.Runner> raceRunners = new ArrayList<>();
    /** Generation de course (jamais decrementee) : des cotes en retard ne s'appliquent pas a une autre course. */
    private long gen;
    private final Map<UUID, Session> sessions = new HashMap<>();
    final List<Bet> bets = new ArrayList<>();

    Phase phase = Phase.OFF;
    private int ticks;
    private long raceId;
    List<Ecurie.Cheval> field = new ArrayList<>();
    String terrain = "souple";
    CourseModel.Odds odds;
    private CourseModel.Run run;
    private double raceTime;
    private boolean photoDone;
    private int photoWait;
    private int idle;

    private final Horse[] horses = new Horse[N];
    private final Mannequin[] jockeys = new Mannequin[N];
    private final double[] lane = new double[N], laneWant = new double[N], frac = new double[N];
    private final List<BlockDisplay> gate = new ArrayList<>();
    private TextDisplay hallBoard, screenBoard, paddockLabel;
    private BossBar bar;
    private final Set<UUID> barViewers = new HashSet<>();
    private int commentStep;
    private int lastLeader = -1;
    private int leaderTicks;
    private final int[] lastRank = new int[N];
    private int rankCheckTick;
    private int remontes;
    private boolean geneSaid;
    private boolean winnerSaid;
    String lastWinner = "";

    Hippodrome(EemiCasino pl) {
        this.pl = pl;
        this.ecurie = new Ecurie(new java.io.File(pl.getDataFolder(), "chevaux.yml"), pl.getLogger());
    }

    boolean enabled() {
        return pl.getConfig().getBoolean("chevaux.enabled", true);
    }

    void load() {
        ecurie.load();
        readConfig();
        if (!listening) {
            listening = true;
            Bukkit.getPluginManager().registerEvents(new AmountInput(), pl);
        }
    }

    void readConfig() {
        var c = pl.getConfig();
        CourseModel.Params params = new CourseModel.Params();
        CourseModel.Pay pay = new CourseModel.Pay();
        String m = "chevaux.modele.";
        params.vBase = c.getDouble(m + "vitesse-base", params.vBase);
        params.vGain = c.getDouble(m + "vitesse-gain", params.vGain);
        params.departA = c.getDouble(m + "depart-a", params.departA);
        params.departB = c.getDouble(m + "depart-b", params.departB);
        params.fatigueStart = c.getDouble(m + "fatigue-debut", params.fatigueStart);
        params.fatigueMax = c.getDouble(m + "fatigue-max", params.fatigueMax);
        params.forme = c.getDouble(m + "forme", params.forme);
        params.terrain = c.getDouble(m + "terrain", params.terrain);
        params.noise = c.getDouble(m + "bruit", params.noise);
        params.incident = c.getDouble(m + "incident", params.incident);
        params.day = c.getDouble(m + "jour", params.day);
        pay.rWin = c.getDouble("chevaux.retour.gagnant", pay.rWin);
        pay.rPlace = c.getDouble("chevaux.retour.place", pay.rPlace);
        pay.rCouple = c.getDouble("chevaux.retour.couple", pay.rCouple);
        pay.rTierce = c.getDouble("chevaux.retour.tierce", pay.rTierce);
        pay.maxWin = c.getDouble("chevaux.cote-max.gagnant", pay.maxWin);
        pay.maxPlace = c.getDouble("chevaux.cote-max.place", pay.maxPlace);
        pay.maxCouple = c.getDouble("chevaux.cote-max.couple", pay.maxCouple);
        pay.maxTierce = c.getDouble("chevaux.cote-max.tierce", pay.maxTierce);
        this.params = params;
        this.pay = pay;
    }

    int betSeconds() {
        return Math.max(20, pl.getConfig().getInt("chevaux.paris-secondes", 75));
    }

    /** Plafond du gain net par pari (0 = sans plafond, par defaut depuis la 1.6.1 : mises sans limite). */
    long gainMax() {
        return pl.cfgLong("chevaux.gain-max", 0);
    }

    long payout(long stake, double cote) {
        long gross = (long) Math.floor(stake * cote + 1e-9);
        long gm = gainMax();
        return gm > 0 ? Math.min(gross, stake + gm) : gross;
    }

    /** Mise du joueur pour le type choisi : montant libre s'il en a tape un, sinon la barre des mises. */
    long stake(Player p, Session s) {
        long max = pl.maxBet(game(s.type));
        long v = s.custom > 0 ? s.custom : pl.currentBet(p, game(s.type));
        return max > 0 ? Math.min(v, max) : v;
    }

    static String game(Type t) {
        return switch (t) {
            case COUPLE -> "chevaux-couple";
            case TIERCE -> "chevaux-tierce";
            default -> "chevaux";
        };
    }

    // =========================================================== geometrie

    static double lane(double l) {
        return HippoBuilder.RI + 0.8 + l * 1.05;
    }

    /** Point de la piste a l'abscisse s (0 = ligne d'arrivee, ligne de reference au milieu de la piste), a r de l'axe. */
    static double[] at(double s, double r) {
        int xs = HippoBuilder.XS, zc = HippoBuilder.ZC, fx = HippoBuilder.FINISH_X;
        s = ((s % P) + P) % P;
        double s1 = xs - fx;
        if (s < s1) {
            return new double[]{fx + s, zc - r, -90};
        }
        s -= s1;
        double turn = Math.PI * RM;
        if (s < turn) {
            double t = s / RM - Math.PI / 2;
            return new double[]{xs + r * Math.cos(t), zc + r * Math.sin(t), Math.toDegrees(t)};
        }
        s -= turn;
        if (s < 2 * xs) {
            return new double[]{xs - s, zc + r, 90};
        }
        s -= 2 * xs;
        if (s < turn) {
            double t = s / RM + Math.PI / 2;
            return new double[]{-xs + r * Math.cos(t), zc + r * Math.sin(t), Math.toDegrees(t)};
        }
        s -= turn;
        return new double[]{-xs + s, zc - r, -90};
    }

    static double s(double f) {
        return S0 + f * (P - S0);
    }

    private Location loc(double x, double z, double yaw) {
        return new Location(pl.world, x, Layout.FLOOR + 1, z, (float) yaw, 0f);
    }

    private Location paddock(int i, double angle) {
        double a = angle + i * 2 * Math.PI / N;
        double x = HippoBuilder.PAD_X + 0.5 + PAD_RX * Math.cos(a), z = HippoBuilder.PAD_Z + 0.5 + PAD_RZ * Math.sin(a);
        // marche dans le sens trigonometrique : tangente (-sin, cos) mise a l'echelle
        double dx = -PAD_RX * Math.sin(a), dz = PAD_RZ * Math.cos(a);
        return loc(x, z, Math.toDegrees(Math.atan2(-dx, dz)));
    }

    boolean inArea(Player p) {
        return pl.inCasino(p) && p.getLocation().getZ() >= 30;
    }

    // =========================================================== entites

    /** Panneaux fixes (recrees avec les entites du casino). */
    void spawn() {
        for (int i = 0; i < N; i++) {
            horses[i] = null;
            jockeys[i] = null;
        }
        gate.clear();
        if (pl.world == null || !enabled()) {
            return;
        }
        double y = Layout.FLOOR;
        hallBoard = pl.text(0.5, y + 1.15, 47.92, "", 0.42f, Display.Billboard.FIXED);
        hallBoard.setRotation(180, 0);
        hallBoard.setLineWidth(600);
        screenBoard = pl.text(0.5, y + 6.3, 115.9, "", 2.6f, Display.Billboard.FIXED);
        screenBoard.setRotation(180, 0);
        screenBoard.setLineWidth(400);
        screenBoard.setViewRange(4f);
        screenBoard.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
        paddockLabel = pl.text(HippoBuilder.PAD_X + 0.5, y + 5.2, HippoBuilder.PAD_Z + 0.5, "", 0.9f, Display.Billboard.CENTER);
        pl.text(0.5, y + 4.0, 32.2, "&6&lHIPPODROME\n&7Salle des paris - guichets au fond", 0.9f, Display.Billboard.VERTICAL);
        pl.text(HippoBuilder.WIN_X + 0.5, y + 3.4, HippoBuilder.WIN_Z + 0.5, "&6&lROND DES VAINQUEURS", 0.7f, Display.Billboard.CENTER);
        for (int gx = -24; gx <= 24; gx += 8) {
            if (gx == 0) {
                continue;
            }
            pl.station(pl.interactionAt(gx + 0.5, y + 1, 46.6, 3.2f, 2.6f), new EemiCasino.Station(EemiCasino.Kind.HIPPO, -1));
            pl.text(gx + 0.5, y + 3.75, 47.6, "&e&lGUICHET\n&7Paris sur les chevaux", 0.55f, Display.Billboard.FIXED).setRotation(180, 0);
        }
        pl.station(pl.interactionAt(0.5, y + 1, 47.3, 9.2f, 3.6f), new EemiCasino.Station(EemiCasino.Kind.HIPPO, -1));
        // passage secret : seule la colonne du milieu des deux bibliotheques reagit
        doorOpen = false;
        pl.station(pl.interactionAt(HippoBuilder.SECRET_X + 0.5, y + 1, HippoBuilder.SECRET_Z1 + 0.5, 1.02f, 2.02f), new EemiCasino.Station(EemiCasino.Kind.HIPPO, -2));
        pl.station(pl.interactionAt(HippoBuilder.SECRET_X + 0.5, y + 1, HippoBuilder.SECRET_Z2 + 0.5, 1.02f, 2.02f), new EemiCasino.Station(EemiCasino.Kind.HIPPO, -3));
        if (!field.isEmpty()) {
            spawnHorses();
            if (phase == Phase.PARIS || phase == Phase.OFF) {
                placePaddock(0);
            } else if (phase == Phase.ARRIVEE && run != null) {
                // seul le gagnant reste, au rond des vainqueurs
                for (int i = 0; i < field.size(); i++) {
                    if (i != run.order()[0]) {
                        drop(i);
                    }
                }
                move(run.order()[0], loc(HippoBuilder.WIN_X + 0.5, HippoBuilder.WIN_Z + 0.5, 180));
            } else {
                placeTrack();
                if (phase == Phase.DEPART) {
                    spawnGate();
                }
            }
        }
        updateBoards();
    }

    private void spawnHorses() {
        removeHorses();
        for (int i = 0; i < field.size() && i < N; i++) {
            Ecurie.Cheval c = field.get(i);
            Location l = paddock(i, 0);
            int num = i + 1;
            horses[i] = pl.spawnTagged(l, Horse.class, h -> {
                h.setAI(false);
                h.setInvulnerable(true);
                h.setSilent(true);
                h.setGravity(false);
                h.setAdult();
                h.setTamed(true);
                h.setCollidable(false);
                h.setRemoveWhenFarAway(false);
                try {
                    h.setColor(Horse.Color.valueOf(c.color));
                    h.setStyle(Horse.Style.valueOf(c.style));
                } catch (IllegalArgumentException ignored) {
                }
                h.getInventory().setSaddle(new ItemStack(Material.SADDLE));
                h.customName(U.c("&f&l" + num + " &e" + c.name));
                h.setCustomNameVisible(true);
            });
            if (horses[i] == null) {
                continue;
            }
            pl.station(horses[i], new EemiCasino.Station(EemiCasino.Kind.HIPPO, i));
            jockeys[i] = pl.spawnTagged(l, Mannequin.class, m -> {
                m.setInvulnerable(true);
                m.setGravity(false);
                m.setSilent(true);
                m.setCollidable(false);
                m.getEquipment().setHelmet(leather(Material.LEATHER_HELMET, c.silk2));
                m.getEquipment().setChestplate(leather(Material.LEATHER_CHESTPLATE, c.silk1));
                m.getEquipment().setLeggings(leather(Material.LEATHER_LEGGINGS, 0xF2F2F2));
                m.getEquipment().setBoots(leather(Material.LEATHER_BOOTS, 0x1C1C1C));
                try {
                    m.setDescription(null);
                } catch (RuntimeException ignored) {
                }
            });
            if (jockeys[i] != null) {
                horses[i].addPassenger(jockeys[i]);
                pl.station(jockeys[i], new EemiCasino.Station(EemiCasino.Kind.HIPPO, i));
            }
        }
    }

    private void removeHorses() {
        for (int i = 0; i < N; i++) {
            drop(i);
        }
        removeGate();
    }

    /** Retire un cheval et son jockey (et les oublie dans les postes du casino). */
    private void drop(int i) {
        if (jockeys[i] != null) {
            pl.forget(jockeys[i]);
            jockeys[i].remove();
        }
        if (horses[i] != null) {
            pl.forget(horses[i]);
            horses[i].remove();
        }
        horses[i] = null;
        jockeys[i] = null;
    }

    static ItemStack leather(Material m, int rgb) {
        ItemStack it = new ItemStack(m);
        if (it.getItemMeta() instanceof LeatherArmorMeta lm) {
            lm.setColor(Color.fromRGB(rgb));
            it.setItemMeta(lm);
        }
        return it;
    }

    private void move(int i, Location l) {
        Horse h = horses[i];
        if (h == null || !h.isValid()) {
            return;
        }
        h.teleport(l, TeleportFlag.EntityState.RETAIN_PASSENGERS);
        h.setRotation(l.getYaw(), 0);
        h.setBodyYaw(l.getYaw());
    }

    private void placePaddock(double angle) {
        for (int i = 0; i < field.size(); i++) {
            move(i, paddock(i, angle));
        }
    }

    private void placeTrack() {
        for (int i = 0; i < field.size(); i++) {
            double[] p = at(s(frac[i]), lane(lane[i]));
            move(i, loc(p[0], p[1], p[2]));
        }
    }

    // ------------------------------------------------------------------ stalles

    private void spawnGate() {
        removeGate();
        double x0 = HippoBuilder.FINISH_X - 2.9;
        double zc = HippoBuilder.ZC;
        for (int k = 0; k <= N; k++) {
            double z = zc - lane(k - 0.5);
            gate.add(display(Material.WHITE_CONCRETE, x0, z - 0.06, 2.8f, 2.1f, 0.12f));
        }
        double zTop = zc - lane(N - 0.5);
        gate.add(display(Material.RED_CONCRETE, x0, zTop, 2.8f, 0.25f, (float) (lane(N - 0.5) - lane(-0.5)), 2.1));
        for (int k = 0; k < N; k++) {
            double z1 = zc - lane(k + 0.5) + 0.06, z2 = zc - lane(k - 0.5) - 0.06;
            BlockDisplay d = display(Material.RED_CONCRETE, x0 + 2.75, z1, 0.1f, 1.7f, (float) (z2 - z1));
            if (d != null) {
                d.addScoreboardTag("porte");
            }
            gate.add(d);
        }
        gate.removeIf(d -> d == null);
    }

    private BlockDisplay display(Material m, double x, double z, float sx, float sy, float sz) {
        return display(m, x, z, sx, sy, sz, 0);
    }

    private BlockDisplay display(Material m, double x, double z, float sx, float sy, float sz, double dy) {
        return pl.spawnTagged(new Location(pl.world, x, Layout.FLOOR + 1 + dy, z), BlockDisplay.class, d -> {
            d.setBlock(m.createBlockData());
            d.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(sx, sy, sz), new AxisAngle4f()));
            d.setViewRange(3f);
        });
    }

    private void openGate() {
        for (BlockDisplay d : new ArrayList<>(gate)) {
            if (!d.isValid()) {
                continue;
            }
            if (d.getScoreboardTags().contains("porte")) {
                pl.forget(d);
                d.remove();
                continue;
            }
            Transformation t = d.getTransformation();
            d.setInterpolationDelay(0);
            d.setInterpolationDuration(40);
            d.setTransformation(new Transformation(new Vector3f(0, -2.6f, 0), t.getLeftRotation(), t.getScale(), t.getRightRotation()));
        }
        pl.later(45, this::removeGate);
    }

    private void removeGate() {
        for (BlockDisplay d : gate) {
            if (d != null) {
                pl.forget(d);
                d.remove();
            }
        }
        gate.clear();
    }

    // =========================================================== cycle

    void tick() {
        if (pl.world == null) {
            return;
        }
        if (doorOpen && System.currentTimeMillis() >= doorCloseAt) {
            closeDoor(true);
        }
        if (!enabled()) {
            if (phase != Phase.OFF || !bets.isEmpty()) {
                cancel();
            }
            return;
        }
        boolean someone = !pl.world.getPlayers().isEmpty();
        switch (phase) {
            case OFF -> {
                if (someone) {
                    newRace();
                }
            }
            case PARIS -> tickParis(someone);
            case DEPART -> tickDepart();
            case COURSE -> tickCourse();
            case PHOTO -> tickPhoto();
            case ARRIVEE -> {
                if (--ticks <= 0) {
                    newRace();
                }
            }
        }
    }

    private void newRace() {
        removeHorses();
        hideBar();
        sessions.values().forEach(s -> s.picks.clear());
        LocalDate today = LocalDate.now(ZoneId.of("Europe/Paris"));
        if (ecurie.updateForme(today.toString(), rnd)) {
            ecurie.save();
        }
        ecurie.raceNumber++;
        raceId = ecurie.raceNumber;
        field = ecurie.draw(N, rnd);
        raceRunners = runners();
        gen++;
        terrain = CourseModel.TERRAINS[rnd.nextInt(3)];
        odds = null;
        run = null;
        photoDone = false;
        winnerSaid = false;
        geneSaid = false;
        commentStep = 0;
        remontes = 0;
        lastLeader = -1;
        for (int i = 0; i < N; i++) {
            frac[i] = 0;
            lane[i] = laneWant[i] = i;
        }
        phase = Phase.PARIS;
        ticks = betSeconds() * 20;
        idle = 0;
        spawnHorses();
        placePaddock(0);
        computeOdds();
        for (Player p : pl.world.getPlayers()) {
            U.msg(p, "&6&lHippodrome &7: paris ouverts pour la course n°" + raceId + " &8(terrain " + terrain + ")&7. Guichets au sud de la salle, ou &f/casino chevaux&7.");
        }
        updateBoards();
    }

    private void computeOdds() {
        final long id = gen;
        final List<CourseModel.Runner> rs = List.copyOf(raceRunners);
        final String terr = terrain;
        final int samples = Math.max(20000, pl.getConfig().getInt("chevaux.simulations", 200000));
        final long seed = rnd.nextLong();
        final CourseModel model = new CourseModel(params);
        final CourseModel.Pay py = pay;
        Bukkit.getScheduler().runTaskAsynchronously(pl, () -> {
            CourseModel.Odds o;
            try {
                o = model.odds(rs, terr, samples, py, seed);
            } catch (RuntimeException ex) {
                pl.getLogger().warning("Hippodrome : calcul des cotes impossible (" + ex + "), course annulee.");
                o = null;
            }
            final CourseModel.Odds res = o;
            Bukkit.getScheduler().runTask(pl, () -> {
                if (gen != id) {
                    return;
                }
                if (res == null) {
                    cancel();
                    return;
                }
                odds = res;
                updateBoards();
                refreshAll();
            });
        });
    }

    private void tickParis(boolean someone) {
        double angle = (System.currentTimeMillis() % 120000L) / 120000.0 * 2 * Math.PI * 1.6;
        placePaddock(angle);
        if (!someone && bets.isEmpty()) {
            if (++idle > 600) {
                // personne au casino depuis 30 s : on met l'hippodrome en pause
                phase = Phase.OFF;
                removeHorses();
                field = new ArrayList<>();
                gen++;
                ecurie.raceNumber--;
                clearPicks();
                updateBoards();
            }
            return;
        }
        idle = 0;
        if (odds == null) {
            ticks = Math.max(ticks, 60);
        }
        ticks--;
        if (ticks % 20 == 0) {
            updateBoards();
        }
        if (ticks == 200) {
            audience(true, "&6&lHippodrome &7: fermeture des paris dans &e10 s &7!");
        }
        if (ticks <= 0) {
            startDepart();
        }
    }

    private void startDepart() {
        phase = Phase.DEPART;
        ticks = 100;
        closeMenus();
        run = new CourseModel(params).run(raceRunners, terrain, rnd);
        for (int i = 0; i < field.size(); i++) {
            frac[i] = 0;
            lane[i] = laneWant[i] = i;
            lastRank[i] = i;
        }
        placeTrack();
        spawnGate();
        audience(false, "&6&lHippodrome &7: les paris sont fermés. Les chevaux entrent dans les stalles...");
        updateBoards();
    }

    private List<CourseModel.Runner> runners() {
        List<CourseModel.Runner> l = new ArrayList<>();
        for (Ecurie.Cheval c : field) {
            l.add(c.runner());
        }
        return l;
    }

    private void tickDepart() {
        ticks--;
        if (ticks == 40) {
            for (Player p : audience()) {
                p.showTitle(Title.title(U.c("&e3"), U.c("&7Course n°" + raceId), Title.Times.times(java.time.Duration.ZERO, java.time.Duration.ofMillis(900), java.time.Duration.ZERO)));
            }
        } else if (ticks == 20) {
            for (Player p : audience()) {
                p.showTitle(Title.title(U.c("&62"), U.c(""), Title.Times.times(java.time.Duration.ZERO, java.time.Duration.ofMillis(900), java.time.Duration.ZERO)));
            }
        }
        if (ticks > 0) {
            return;
        }
        phase = Phase.COURSE;
        raceTime = 0;
        openGate();
        Location bell = new Location(pl.world, 51.5, Layout.FLOOR + 13, 35.5);
        pl.world.playSound(bell, Sound.BLOCK_BELL_USE, 3f, 1f);
        for (Player p : audience()) {
            p.showTitle(Title.title(U.c("&a&lPARTIS !"), U.c("&7Course n°" + raceId), Title.Times.times(java.time.Duration.ZERO, java.time.Duration.ofMillis(900), java.time.Duration.ofMillis(300))));
            p.playSound(p.getLocation(), Sound.BLOCK_BELL_USE, 0.8f, 1.2f);
        }
        say("Ils sont partis !");
        showBar();
    }

    private void tickCourse() {
        raceTime += 0.05;
        positions(raceTime);
        // photo-finish : le gagnant franchit la ligne alors que le 2e est a moins de 0,05 s
        int w = run.order()[0];
        double tw = run.finish(w);
        double gap = run.finish(run.order()[1]) - tw;
        if (!photoDone && raceTime >= tw && gap < pl.getConfig().getDouble("chevaux.photo-finish", 0.05)) {
            photoDone = true;
            positions(tw);
            placeTrack();
            phase = Phase.PHOTO;
            photoWait = 60;
            for (Player p : audience()) {
                p.showTitle(Title.title(U.c("&f&lPHOTO-FINISH !"), U.c("&7Le juge examine la photo..."), Title.Times.times(java.time.Duration.ZERO, java.time.Duration.ofSeconds(3), java.time.Duration.ofMillis(300))));
            }
            pl.world.playSound(new Location(pl.world, HippoBuilder.FINISH_X + 0.5, Layout.FLOOR + 7, 69.5), Sound.BLOCK_BEACON_ACTIVATE, 2f, 1.6f);
            return;
        }
        if (!winnerSaid && raceTime >= tw) {
            announceWinner();
        }
        placeTrack();
        comment();
        sounds();
        if ((int) (raceTime * 20) % 5 == 0) {
            updateBar();
            updateBoards();
        }
        double last = run.finish(run.order()[field.size() - 1]);
        if (raceTime >= last + 1.5) {
            finish();
        }
    }

    private void tickPhoto() {
        photoWait--;
        if (photoWait % 5 == 0) {
            for (double z = HippoBuilder.ZC - HippoBuilder.RO; z <= HippoBuilder.ZC - HippoBuilder.RI; z += 0.5) {
                pl.world.spawnParticle(Particle.END_ROD, HippoBuilder.FINISH_X + 0.5, Layout.FLOOR + 1.5 + rnd.nextDouble() * 1.5, z, 1, 0, 0, 0, 0);
            }
        }
        if (photoWait == 30) {
            pl.world.spawnParticle(Particle.FLASH, HippoBuilder.FINISH_X + 0.5, Layout.FLOOR + 7, 69.5, 1, 0, 0, 0, 0);
        }
        if (photoWait <= 0) {
            phase = Phase.COURSE;
            announceWinner();
        }
    }

    private void positions(double t) {
        for (int i = 0; i < field.size(); i++) {
            frac[i] = CourseModel.fraction(run.t()[i], t);
        }
        if ((int) (t * 20) % 4 == 0) {
            lanes();
        }
        for (int i = 0; i < field.size(); i++) {
            double step = frac[i] < 0.02 ? 0 : 0.035;
            if (Math.abs(laneWant[i] - lane[i]) <= step) {
                lane[i] = laneWant[i];
            } else {
                lane[i] += Math.signum(laneWant[i] - lane[i]) * step;
            }
        }
    }

    /** Couloir voulu : on rentre vers la corde sans se chevaucher (2,6 blocs d'ecart), en restant pres de son couloir. */
    private void lanes() {
        int n = field.size();
        Integer[] o = rankOrder();
        List<Integer> done = new ArrayList<>();
        for (int k = 0; k < n; k++) {
            int i = o[k];
            if (frac[i] < 0.03) {
                laneWant[i] = i;
                done.add(i);
                continue;
            }
            double best = -1, bestCost = Double.MAX_VALUE;
            for (int l = 0; l < N; l++) {
                boolean clash = false;
                for (int j : done) {
                    if (Math.abs(frac[i] - frac[j]) * P < 2.6 && (Math.abs(l - laneWant[j]) < 1.0 || Math.abs(l - lane[j]) < 1.0)) {
                        clash = true;
                        break;
                    }
                }
                if (clash) {
                    continue;
                }
                double cost = Math.abs(l - lane[i]) + 0.35 * l;
                if (cost < bestCost) {
                    bestCost = cost;
                    best = l;
                }
            }
            laneWant[i] = best >= 0 ? best : Math.min(N - 1, Math.ceil(lane[i]) + 1);
            done.add(i);
        }
    }

    /** Ordre courant : les arrives par temps d'arrivee, puis les autres par distance parcourue. */
    private Integer[] rankOrder() {
        int n = field.size();
        Integer[] o = new Integer[n];
        for (int i = 0; i < n; i++) {
            o[i] = i;
        }
        java.util.Arrays.sort(o, (a, b) -> {
            boolean fa = frac[a] >= 1, fb = frac[b] >= 1;
            if (fa && fb) {
                return Double.compare(run.finish(a), run.finish(b));
            }
            if (fa != fb) {
                return fa ? -1 : 1;
            }
            return Double.compare(frac[b], frac[a]);
        });
        return o;
    }

    private String nm(int i) {
        return "&e" + field.get(i).name + "&7";
    }

    private void comment() {
        Integer[] o = rankOrder();
        int lead = o[0];
        double f = frac[lead];
        double fTurn1 = (HippoBuilder.XS - HippoBuilder.FINISH_X) / P, fBack = fTurn1 + Math.PI * RM / P, fTurn2 = fBack + 2 * HippoBuilder.XS / P,
                fFinal = fTurn2 + Math.PI * RM / P;
        if (commentStep == 0 && f >= fTurn1) {
            commentStep = 1;
            say(nm(lead) + " mène l'entrée du premier virage devant " + nm(o[1]) + ".");
        } else if (commentStep == 1 && f >= fBack + 0.02) {
            commentStep = 2;
            say("Ligne droite opposée : " + nm(lead) + " en tête, " + nm(o[1]) + " et " + nm(o[2]) + " suivent.");
        } else if (commentStep == 2 && f >= fTurn2) {
            commentStep = 3;
            say("Dernier virage ! " + nm(lead) + " toujours devant, " + nm(o[1]) + " à l'attaque.");
        } else if (commentStep == 3 && f >= fFinal) {
            commentStep = 4;
            double gap = (frac[o[0]] - frac[o[1]]) * P;
            say(gap < 1.5 ? "Dans la ligne droite ! " + nm(o[0]) + " et " + nm(o[1]) + " au coude à coude !"
                    : "Dans la ligne droite ! " + nm(o[0]) + " résiste à " + nm(o[1]) + " !");
        }
        // changement de tete (une fois toutes les 3 s au plus)
        leaderTicks++;
        if (lastLeader >= 0 && lead != lastLeader && f > 0.08 && f < 1 && leaderTicks > 60) {
            say(nm(lead) + " prend la tête !");
            leaderTicks = 0;
        }
        lastLeader = lead;
        // remontee : 3 places gagnees en 4 s (2 fois par course au plus)
        if (++rankCheckTick >= 80) {
            rankCheckTick = 0;
            for (int k = 0; k < o.length; k++) {
                int i = o[k];
                if (remontes < 2 && lastRank[i] - k >= 3 && frac[i] > 0.15 && frac[i] < 0.97) {
                    say(nm(i) + " remonte à l'extérieur !");
                    remontes++;
                }
            }
            for (int k = 0; k < o.length; k++) {
                lastRank[o[k]] = k;
            }
        }
        if (!geneSaid && run.gene() >= 0) {
            int g = run.gene();
            double fg = frac[g];
            if (fg > (run.geneSeg() + 0.3) / CourseModel.SEG && fg < 1) {
                geneSaid = true;
                say(nm(g) + " est gêné et perd du terrain !");
            }
        }
    }

    private void sounds() {
        if ((int) (raceTime * 20) % 6 != 0) {
            return;
        }
        Integer[] o = rankOrder();
        for (int k = 0; k < 3 && k < o.length; k++) {
            Horse h = horses[o[k]];
            if (h != null && h.isValid() && frac[o[k]] < 1.05) {
                pl.world.playSound(h.getLocation(), Sound.ENTITY_HORSE_GALLOP, 0.7f, 0.9f + rnd.nextFloat() * 0.2f);
            }
        }
    }

    private static String margin(double gap) {
        if (gap < 0.05) {
            return "d'un nez";
        }
        if (gap < 0.1) {
            return "d'une courte tête";
        }
        if (gap < 0.16) {
            return "d'une tête";
        }
        if (gap < 0.25) {
            return "d'une encolure";
        }
        long l = Math.max(1, Math.round(gap / 0.16));
        return l == 1 ? "d'une longueur" : "de " + l + " longueurs";
    }

    private void announceWinner() {
        winnerSaid = true;
        int w = run.order()[0];
        double gap = run.finish(run.order()[1]) - run.finish(w);
        say("&6&l" + field.get(w).name + " &7l'emporte " + margin(gap) + " devant " + nm(run.order()[1]) + " !");
        for (Player p : audience()) {
            p.showTitle(Title.title(U.c("&6&l" + field.get(w).name), U.c("&7gagne " + margin(gap)), Title.Times.times(java.time.Duration.ZERO, java.time.Duration.ofSeconds(2), java.time.Duration.ofMillis(500))));
            p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.6f, 1.4f);
        }
    }

    private void finish() {
        phase = Phase.ARRIVEE;
        ticks = 200;
        hideBar();
        int[] o = run.order();
        // historique des chevaux
        for (int k = 0; k < field.size(); k++) {
            Ecurie.Cheval c = field.get(o[k]);
            c.courses++;
            if (k == 0) {
                c.victoires++;
            }
            if (k < 3) {
                c.places++;
            }
            c.last = raceId;
            double cote = odds == null ? 0 : odds.win[o[k]];
            c.history.add(0, (k < 9 ? k + 1 : 0) + "|" + terrain + "|" + String.format(Locale.ROOT, "%.1f", cote));
            while (c.history.size() > 10) {
                c.history.remove(c.history.size() - 1);
            }
        }
        lastWinner = field.get(o[0]).name;
        ecurie.results.add(0, raceId + "|" + terrain + "|" + field.get(o[0]).name + "," + field.get(o[1]).name + "," + field.get(o[2]).name);
        while (ecurie.results.size() > 20) {
            ecurie.results.remove(ecurie.results.size() - 1);
        }
        settle(o);
        ecurie.save();
        pl.saveData();
        // le gagnant au rond des vainqueurs, feu d'artifice
        for (int i = 0; i < field.size(); i++) {
            if (i != o[0] && horses[i] != null && horses[i].isValid()) {
                int k = i;
                pl.later(40 + 4L * i, () -> {
                    if (horses[k] != null && horses[k].isValid() && phase == Phase.ARRIVEE) {
                        pl.world.spawnParticle(Particle.CLOUD, horses[k].getLocation().add(0, 1, 0), 8, 0.4, 0.4, 0.4, 0.01);
                        drop(k);
                    }
                });
            }
        }
        pl.later(60, () -> {
            if (phase != Phase.ARRIVEE) {
                return;
            }
            move(o[0], loc(HippoBuilder.WIN_X + 0.5, HippoBuilder.WIN_Z + 0.5, 180));
            Location l = new Location(pl.world, HippoBuilder.WIN_X + 0.5, Layout.FLOOR + 2, HippoBuilder.WIN_Z + 0.5);
            firework(l, Color.fromRGB(field.get(o[0]).silk1));
            firework(l.clone().add(2, 0, 0), Color.YELLOW);
        });
        updateBoards();
        refreshAll();
    }

    private void firework(Location l, Color c) {
        Firework fw = pl.spawnTagged(l, Firework.class, f -> {
            FireworkMeta m = f.getFireworkMeta();
            m.addEffect(FireworkEffect.builder().with(FireworkEffect.Type.BALL_LARGE).withColor(c, Color.WHITE).withFade(Color.YELLOW).flicker(true).build());
            m.setPower(1);
            f.setFireworkMeta(m);
        });
        if (fw != null) {
            pl.later(25, fw::detonate);
        }
    }

    // =========================================================== paris

    boolean wins(Bet b, int[] o) {
        return switch (b.type()) {
            case GAGNANT -> o[0] == b.horses()[0];
            case PLACE -> o[0] == b.horses()[0] || o[1] == b.horses()[0] || o[2] == b.horses()[0];
            case COUPLE -> (o[0] == b.horses()[0] && o[1] == b.horses()[1]) || (o[0] == b.horses()[1] && o[1] == b.horses()[0]);
            case TIERCE -> o[0] == b.horses()[0] && o[1] == b.horses()[1] && o[2] == b.horses()[2];
        };
    }

    private void settle(int[] o) {
        Map<UUID, long[]> perPlayer = new HashMap<>();
        for (Bet b : bets) {
            long[] tot = perPlayer.computeIfAbsent(b.id(), k -> new long[2]);
            tot[0] += b.stake();
            if (!wins(b, o)) {
                continue;
            }
            long gross = payout(b.stake(), b.cote());
            tot[1] += gross;
            for (int h : b.horses()) {
                field.get(h).rapporte += gross / b.horses().length;
            }
            Player p = Bukkit.getPlayer(b.id());
            if (p != null) {
                pl.win(p, gross, b.stake(), "course de chevaux");
                U.msg(p, "&a&l✔ &7" + b.type().label + " " + picks(b) + " &7: &a+" + U.fmt(gross) + " jetons &8(cote " + cote(b.cote()) + ")");
            } else {
                pl.deposit(b.id(), gross);
            }
        }
        for (Map.Entry<UUID, long[]> e : perPlayer.entrySet()) {
            Player p = Bukkit.getPlayer(e.getKey());
            if (p == null) {
                continue;
            }
            long net = e.getValue()[1] - e.getValue()[0];
            p.sendActionBar(U.c("&6Hippodrome &7: " + (net >= 0 ? "&a+" + U.fmt(net) : "&c" + U.fmt(net)) + " jetons sur la course"));
            if (e.getValue()[1] == 0) {
                U.msg(p, "&7Aucun pari gagnant sur la course n°" + raceId + ". &8(mises : " + U.fmt(e.getValue()[0]) + ")");
            } else if (net > 0) {
                pl.celebrate(p, net >= pl.cfgLong("broadcast-min", 5000));
            }
        }
        StringBuilder sb = new StringBuilder("&6&lArrivée &7: ");
        for (int k = 0; k < 3; k++) {
            sb.append(k == 0 ? "" : " &8- ").append("&f").append(k + 1).append(". &e").append(field.get(o[k]).name);
        }
        audience(false, sb.toString());
        if (odds != null) {
            audience(false, "&7Rapports pour 1 : gagnant &a" + cote(odds.win[o[0]]) + " &8| &7placés &b" + cote(odds.place[o[0]]) + " / " + cote(odds.place[o[1]]) + " / "
                    + cote(odds.place[o[2]]) + " &8| &7couplé &d" + cote(odds.couple(o[0], o[1])) + " &8| &7tiercé &6" + cote(odds.tierce(o[0], o[1], o[2])));
        }
        bets.clear();
        pl.markDirty();
    }

    /** Arret du serveur ou course annulee : les mises en cours sont rendues. */
    void refundAll(String why) {
        for (Bet b : bets) {
            pl.refund(b.id(), b.stake());
            Player p = Bukkit.getPlayer(b.id());
            if (p != null) {
                U.msg(p, "&7Hippodrome : ta mise de &e" + U.fmt(b.stake()) + " &7t'est rendue (" + why + ").");
            }
        }
        bets.clear();
        pl.markDirty();
    }

    /** Mises en cours par joueur (sauvegardees : rendues au demarrage apres un arret brutal). */
    Map<UUID, Long> pending() {
        Map<UUID, Long> m = new HashMap<>();
        for (Bet b : bets) {
            m.merge(b.id(), b.stake(), Long::sum);
        }
        return m;
    }

    private void place(Player p, Session s) {
        if (phase != Phase.PARIS || odds == null) {
            U.msg(p, "&cLes paris sont fermés pour cette course.");
            return;
        }
        if (s.picks.size() != s.type.picks) {
            U.msg(p, "&cChoisis " + s.type.picks + " cheva" + (s.type.picks > 1 ? "ux" : "l") + " pour un " + s.type.label.toLowerCase() + ".");
            return;
        }
        long stake = stake(p, s);
        double cote = cote(s);
        if (cote <= 0) {
            U.msg(p, "&cCe pari n'est pas proposé (cheval trop favori).");
            return;
        }
        long already = 0;
        for (Bet b : bets) {
            if (b.id().equals(p.getUniqueId()) && game(b.type()).equals(game(s.type))) {
                already += b.stake();
            }
        }
        long cap = perRaceCap(s.type);
        if (cap > 0 && already + stake > cap) {
            U.msg(p, "&cMise maximale sur cette course pour ce type de pari : " + U.fmt(cap) + " jetons (déjà misé : " + U.fmt(already) + ").");
            return;
        }
        if (!pl.take(p, stake)) {
            U.msg(p, "&cIl te faut " + U.fmt(stake) + " jetons. Passe à la caisse !");
            s.custom = 0;
            return;
        }
        int[] h = s.picks.stream().mapToInt(Integer::intValue).toArray();
        Bet b = new Bet(p.getUniqueId(), p.getName(), s.type, h, stake, cote);
        bets.add(b);
        U.msg(p, "&a&l✔ &7Pari pris : " + s.type.color + s.type.label + " " + picks(b) + " &7- mise &e" + U.fmt(stake) + " &7- cote &f" + cote(cote)
                + " &8(gain possible " + U.fmt(payout(stake, cote)) + ")");
        p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.3f);
        s.picks.clear();
        pl.markDirty();
    }

    /** Total misable par joueur, par course et par famille de pari (gagnant + place, couple, tierce). */
    long perRaceCap(Type t) {
        long max = pl.maxBet(game(t));
        return max <= 0 ? 0 : max * Math.max(1, pl.getConfig().getInt("chevaux.paris-max-par-course", 3));
    }

    /** Plus petite et plus grande cote proposee pour un type de pari (multiplicateurs affiches dans le menu). */
    double[] coteRange(Type t) {
        CourseModel.Odds o = odds;
        if (o == null) {
            return null;
        }
        java.util.Collection<Double> vals = switch (t) {
            case GAGNANT -> java.util.Arrays.stream(o.win).boxed().toList();
            case PLACE -> java.util.Arrays.stream(o.place).boxed().toList();
            case COUPLE -> o.couple.values();
            case TIERCE -> o.tierce.values();
        };
        double lo = Double.MAX_VALUE, hi = 0;
        for (double v : vals) {
            if (v > 0) {
                lo = Math.min(lo, v);
                hi = Math.max(hi, v);
            }
        }
        return hi <= 0 ? null : new double[]{lo, hi};
    }

    double cote(Session s) {
        if (odds == null || s.picks.size() != s.type.picks) {
            return 0;
        }
        List<Integer> k = s.picks;
        return switch (s.type) {
            case GAGNANT -> odds.win[k.get(0)];
            case PLACE -> odds.place[k.get(0)];
            case COUPLE -> odds.couple(k.get(0), k.get(1));
            case TIERCE -> odds.tierce(k.get(0), k.get(1), k.get(2));
        };
    }

    static String cote(double c) {
        return c <= 0 ? "-" : (c < 2 ? String.format(Locale.ROOT, "%.2f", c) : String.format(Locale.ROOT, "%.1f", c)).replace('.', ',');
    }

    private String picks(Bet b) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < b.horses().length; i++) {
            int h = b.horses()[i];
            sb.append(i == 0 ? "" : b.type() == Type.TIERCE ? " &8> " : " &8+ ").append("&f").append(h + 1).append(" &e").append(h < field.size() ? field.get(h).name : "?");
        }
        return sb.toString();
    }

    // =========================================================== menus

    void open(Player p) {
        if (!enabled()) {
            U.msg(p, "&7L'hippodrome est fermé.");
            return;
        }
        if (phase == Phase.OFF || field.isEmpty()) {
            newRace();
        }
        Session s = sessions.computeIfAbsent(p.getUniqueId(), k -> new Session());
        s.gui = new Gui("chevaux", 54, "&8Hippodrome - course n°" + raceId);
        render(p, s);
        p.openInventory(s.gui.inv);
    }

    private void render(Player p, Session s) {
        Gui g = s.gui;
        if (g == null) {
            return;
        }
        g.fill(Material.GREEN_STAINED_GLASS_PANE);
        boolean open = phase == Phase.PARIS && odds != null;
        String state = switch (phase) {
            case PARIS -> odds == null ? "&7Calcul des cotes..." : "&aParis ouverts &7- fermeture dans &e" + Math.max(0, ticks / 20) + " s";
            case DEPART -> "&6Départ imminent";
            case COURSE, PHOTO -> "&c&lCourse en cours !";
            case ARRIVEE -> "&7Course terminée - prochaine dans " + Math.max(0, ticks / 20) + " s";
            default -> "&7En attente";
        };
        g.set(4, Icons.icon(U.item(Material.CLOCK, "&6&lCourse n°" + raceId, List.of(state, "&7Terrain : &f" + terrain, "", "&7Clic gauche sur un cheval : le choisir",
                "&7Clic droit : sa fiche (historique)", "&8Cotes fixes : rapport pour 1 jeton, mise comprise."), false), "horloge"), c -> render(p, s));
        for (int i = 0; i < field.size() && i < HORSE_SLOTS.length; i++) {
            int k = i;
            g.set(HORSE_SLOTS[i], horseItem(i, s), click -> {
                if (k >= field.size()) {
                    return;
                }
                if (click.isRightClick()) {
                    openFiche(p, field.get(k));
                    return;
                }
                pick(p, s, k);
            });
        }
        // mes paris
        List<String> mine = new ArrayList<>();
        long tot = 0;
        for (Bet b : bets) {
            if (b.id().equals(p.getUniqueId())) {
                mine.add(b.type().color + b.type().label + " " + picks(b) + " &7: &e" + U.fmt(b.stake()) + " &8x" + cote(b.cote()));
                tot += b.stake();
            }
        }
        if (mine.isEmpty()) {
            mine.add("&8aucun pari sur cette course");
        } else {
            mine.add("&7Total misé : &e" + U.fmt(tot));
        }
        g.set(17, Icons.icon(U.item(Material.PAPER, "&eMes paris", mine, false), "etiquette"), null);
        for (int t = 0; t < Type.values().length; t++) {
            Type ty = Type.values()[t];
            boolean sel = s.type == ty;
            List<String> lore = new ArrayList<>(switch (ty) {
                case GAGNANT -> List.of("&7Ton cheval finit &f1er&7.");
                case PLACE -> List.of("&7Ton cheval finit dans les &f3 premiers&7.");
                case COUPLE -> List.of("&7Tes 2 chevaux finissent &f1er et 2e&7,", "&7dans n'importe quel ordre.");
                case TIERCE -> List.of("&7Tes 3 chevaux finissent &f1er, 2e, 3e", "&7dans l'ordre choisi. Gros rapports !");
            });
            double[] range = coteRange(ty);
            String mult = range == null ? "" : " &fx" + cote(range[0]) + " &7à &fx" + cote(range[1]);
            lore.add("");
            lore.add(range == null ? "&7Multiplicateurs : &8calcul..." : "&7Ta mise multipliée par" + mult);
            if (sel && cote(s) > 0) {
                lore.add("&7Ta sélection : &a&lx" + cote(cote(s)));
            }
            long mx = pl.maxBet(game(ty));
            lore.add("&8Mise : " + (mx > 0 ? "jusqu'à " + U.fmt(mx) : "sans limite"));
            lore.add(sel ? "&a▶ Pari choisi" : "&7Clic pour choisir");
            g.set(TYPE_SLOTS[t], Icons.icon(U.item(sel ? Material.LIME_CONCRETE : Material.WHITE_CONCRETE, ty.color + "&l" + ty.label.toUpperCase() + mult, lore, sel),
                    "ch_" + ty.name().toLowerCase()), c -> {
                if (s.type != ty) {
                    s.type = ty;
                    s.picks.clear();
                    p.playSound(p.getLocation(), Sound.BLOCK_STONE_BUTTON_CLICK_ON, 0.5f, 1.6f);
                }
                render(p, s);
            });
        }
        // resume de la selection
        List<String> sel = new ArrayList<>();
        for (int i = 0; i < s.picks.size(); i++) {
            int h = s.picks.get(i);
            if (h >= field.size()) {
                continue;
            }
            sel.add("&f" + (s.type == Type.TIERCE ? (i + 1) + "e : " : "") + (h + 1) + " &e" + field.get(h).name);
        }
        for (int i = s.picks.size(); i < s.type.picks; i++) {
            sel.add("&8" + (s.type == Type.TIERCE ? (i + 1) + "e : " : "") + "choisis un cheval");
        }
        double c = cote(s);
        long stake = stake(p, s);
        if (c > 0) {
            sel.add("");
            sel.add("&7Multiplicateur : &a&lx" + cote(c));
            sel.add("&7Mise : &e" + U.fmt(stake) + " &7-> gain &a" + U.fmt(payout(stake, c)));
        }
        g.set(31, Icons.icon(U.item(Material.NAME_TAG, s.type.color + "&l" + s.type.label + (c > 0 ? " &a&lx" + cote(c) : " &7- ta sélection"), sel, c > 0), "etiquette"), null);
        g.set(29, U.item(Material.SPONGE, "&7Effacer la sélection", List.of(), false), click -> {
            s.picks.clear();
            render(p, s);
        });
        List<String> res = new ArrayList<>();
        res.add("&7Dernières arrivées :");
        for (int i = 0; i < ecurie.results.size() && i < 6; i++) {
            String[] r = ecurie.results.get(i).split("\\|");
            res.add("&8n°" + r[0] + (r.length > 1 ? " &7(" + r[1] + ")" : "") + " &f" + (r.length > 2 ? r[2].replace(",", "&8, &f") : ""));
        }
        g.set(33, U.item(Material.BOOK, "&eRésultats", res, false), null);
        pl.betBar(g, p, game(s.type), BET_SLOTS, () -> {
            s.custom = 0;
            render(p, s);
        });
        g.set(45, U.item(Material.SUNFLOWER, "&6Tes jetons : &e" + U.fmt(pl.data(p).chips),
                List.of(s.custom > 0 ? "&7Montant libre : &e" + U.fmt(s.custom) : "&7Mise de la barre : &e" + U.fmt(stake), "",
                        "&e&lClic : miser le montant de ton choix", "&7(25000, 2k, 1,5m, tout...)"), s.custom > 0), click -> askAmount(p));
        g.set(47, U.item(Material.ARROW, "&eMenu du casino", List.of(), false), click -> pl.openMain(p));
        boolean ok = open && c > 0 && pl.data(p).chips >= stake;
        g.set(49, Icons.icon(U.item(ok ? Material.EMERALD_BLOCK : Material.GRAY_DYE, ok ? "&a&lPARIER " + U.fmt(stake) : "&7&lPARIER",
                List.of(open ? (c > 0 ? "&7Cote &f" + cote(c) : "&7Choisis tes chevaux") : "&cParis fermés"), ok), ok ? "lancer" : "desactive"), ok ? click -> {
            place(p, s);
            render(p, s);
        } : null);
        g.set(53, U.item(Material.ENDER_EYE, "&eAller à la tribune", List.of("&7Regarder la course"), false), click -> {
            p.closeInventory();
            if (pl.inCasino(p)) {
                p.teleport(new Location(pl.world, 0.5, HippoBuilder.rowTop(5) + 1, 43.5, 180, 8));
            }
        });
    }

    private void pick(Player p, Session s, int k) {
        if (phase != Phase.PARIS) {
            return;
        }
        if (s.picks.contains(k)) {
            s.picks.remove(Integer.valueOf(k));
        } else {
            if (s.picks.size() >= s.type.picks) {
                if (s.type.picks == 1) {
                    s.picks.clear();
                } else {
                    s.picks.remove(s.picks.size() - 1);
                }
            }
            s.picks.add(k);
        }
        p.playSound(p.getLocation(), Sound.ENTITY_HORSE_STEP, 0.6f, 1.2f);
        render(p, s);
    }

    private ItemStack horseItem(int i, Session s) {
        Ecurie.Cheval c = field.get(i);
        int pos = s.picks.indexOf(i);
        List<String> lore = new ArrayList<>();
        lore.add("&7Vitesse   " + bar(c.vitesse));
        lore.add("&7Endurance " + bar(c.endurance));
        lore.add("&7Départ    " + bar(c.depart));
        boolean good = c.terrain.equals(terrain);
        lore.add("&7Terrain préféré : &f" + c.terrain + (good ? " &a★ terrain du jour" : ""));
        lore.add("&7Forme du jour : " + forme(c.forme));
        lore.add("&7Musique : &f" + c.musique());
        lore.add("&7" + c.courses + " courses, &f" + c.victoires + " &7victoire" + (c.victoires > 1 ? "s" : "") + ", &f" + c.places + " &7places");
        lore.add("");
        if (odds != null) {
            lore.add("&7Cote gagnant : &a" + cote(odds.win[i]) + "   &7placé : &b" + cote(odds.place[i]));
        } else {
            lore.add("&8Cotes en calcul...");
        }
        if (pos >= 0) {
            lore.add("&a✔ choisi" + (s.type == Type.TIERCE ? " (" + (pos + 1) + "e)" : ""));
        }
        ItemStack it = U.item(Material.LEATHER_HORSE_ARMOR, "&f&l" + (i + 1) + " &e&l" + c.name, lore, pos >= 0);
        if (it.getItemMeta() instanceof LeatherArmorMeta lm) {
            lm.setColor(Color.fromRGB(c.silk1));
            lm.addItemFlags(org.bukkit.inventory.ItemFlag.HIDE_DYE, org.bukkit.inventory.ItemFlag.HIDE_ATTRIBUTES);
            it.setItemMeta(lm);
        }
        return it;
    }

    static String bar(int v) {
        int n = Math.round(v / 10f);
        String col = v >= 80 ? "&a" : v >= 60 ? "&e" : "&6";
        return col + "▮".repeat(n) + "&8" + "▮".repeat(10 - n) + " &7" + v;
    }

    static String forme(int f) {
        return switch (f) {
            case 3 -> "&a▲▲▲ excellente";
            case 2 -> "&a▲▲ très bonne";
            case 1 -> "&a▲ bonne";
            case 0 -> "&7= normale";
            case -1 -> "&6▼ moyenne";
            case -2 -> "&c▼▼ mauvaise";
            default -> "&c▼▼▼ très mauvaise";
        };
    }

    void openFiche(Player p, Ecurie.Cheval c) {
        Gui g = new Gui("chevaux-fiche", 45, "&8" + c.name);
        g.fill(Material.GREEN_STAINED_GLASS_PANE);
        List<String> lore = new ArrayList<>();
        if (!c.owner.isEmpty()) {
            lore.add("&7Propriétaire : &d" + c.owner);
        }
        lore.add("&7Vitesse   " + bar(c.vitesse));
        lore.add("&7Endurance " + bar(c.endurance));
        lore.add("&7Départ    " + bar(c.depart));
        lore.add("&7Terrain préféré : &f" + c.terrain);
        lore.add("&7Forme du jour : " + forme(c.forme));
        lore.add("&7Musique : &f" + c.musique());
        lore.add("&7" + c.courses + " courses, " + c.victoires + " victoires, " + c.places + " places");
        lore.add("&7A rapporté &e" + U.fmt(c.rapporte) + " &7jetons aux parieurs");
        ItemStack head = U.item(Material.LEATHER_HORSE_ARMOR, "&e&l" + c.name, lore, false);
        if (head.getItemMeta() instanceof LeatherArmorMeta lm) {
            lm.setColor(Color.fromRGB(c.silk1));
            lm.addItemFlags(org.bukkit.inventory.ItemFlag.HIDE_DYE, org.bukkit.inventory.ItemFlag.HIDE_ATTRIBUTES);
            head.setItemMeta(lm);
        }
        g.set(4, head, null);
        int[] slots = {19, 20, 21, 22, 23, 24, 25, 29, 30, 31};
        for (int i = 0; i < slots.length; i++) {
            if (i >= c.history.size()) {
                g.set(slots[i], Icons.icon(U.item(Material.GRAY_DYE, "&8Pas de course", List.of(), false), "vide"), null);
                continue;
            }
            String[] h = c.history.get(i).split("\\|");
            int place;
            try {
                place = Integer.parseInt(h[0]);
            } catch (NumberFormatException e) {
                place = 0;
            }
            Material m = place == 1 ? Material.GOLD_BLOCK : place <= 3 ? Material.LIME_CONCRETE : Material.RED_CONCRETE;
            String pl2 = place == 0 ? "non classé" : place == 1 ? "1er" : place + "e";
            g.set(slots[i], U.item(m, (place == 1 ? "&6&l" : place <= 3 ? "&a" : "&7") + pl2 + " sur " + N, List.of("&7Terrain : &f" + (h.length > 1 ? h[1] : "?"),
                    "&7Cote gagnant : &f" + (h.length > 2 ? h[2].replace('.', ',') : "?"), i == 0 ? "&8dernière course" : "&8il y a " + (i + 1) + " courses"), false), null);
        }
        g.set(40, U.item(Material.ARROW, "&eRetour aux paris", List.of(), false), click -> open(p));
        p.openInventory(g.inv);
    }

    private void refresh(Player p) {
        Session s = sessions.get(p.getUniqueId());
        if (s != null && s.gui != null && p.getOpenInventory().getTopInventory().getHolder() == s.gui) {
            render(p, s);
        }
    }

    private void refreshAll() {
        for (UUID id : sessions.keySet()) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) {
                refresh(p);
            }
        }
    }

    private void closeMenus() {
        for (UUID id : sessions.keySet()) {
            Player p = Bukkit.getPlayer(id);
            Session s = sessions.get(id);
            if (p != null && s.gui != null && p.getOpenInventory().getTopInventory().getHolder() == s.gui) {
                render(p, s);
            }
        }
    }

    /** Clic sur un poste de l'hippodrome : guichet (-1) ou cheval (indice dans les partants). */
    void click(Player p, int index) {
        if (index <= -2) {
            secretDoor(p);
            return;
        }
        if (index >= 0 && index < field.size()) {
            if (phase == Phase.PARIS) {
                Session s = sessions.computeIfAbsent(p.getUniqueId(), k -> new Session());
                open(p);
                if (!s.picks.contains(index)) {
                    pick(p, s, index);
                }
            } else {
                openFiche(p, field.get(index));
            }
            return;
        }
        open(p);
    }

    void quit(Player p) {
        sessions.remove(p.getUniqueId());
        askingAmount.remove(p.getUniqueId());
        if (bar != null && barViewers.remove(p.getUniqueId())) {
            p.hideBossBar(bar);
        }
    }

    // =========================================================== affichage

    private List<Player> audience() {
        List<Player> l = new ArrayList<>();
        if (pl.world == null) {
            return l;
        }
        Set<UUID> bettors = new HashSet<>();
        for (Bet b : bets) {
            bettors.add(b.id());
        }
        for (Player p : pl.world.getPlayers()) {
            if (inArea(p) || bettors.contains(p.getUniqueId())) {
                l.add(p);
            }
        }
        return l;
    }

    private void audience(boolean wholeCasino, String m) {
        for (Player p : wholeCasino ? pl.world.getPlayers() : audience()) {
            U.msg(p, m);
        }
    }

    private void say(String m) {
        audience(false, "&6&l🎙 &f" + m);
    }

    private void showBar() {
        hideBar();
        bar = BossBar.bossBar(U.c("&6Course n°" + raceId), 0f, BossBar.Color.YELLOW, BossBar.Overlay.NOTCHED_10);
        updateBar();
    }

    private void updateBar() {
        if (bar == null) {
            return;
        }
        Integer[] o = rankOrder();
        StringBuilder sb = new StringBuilder();
        for (int k = 0; k < 3 && k < o.length; k++) {
            sb.append(k == 0 ? "&6" : " &8- &f").append(k + 1).append(". ").append(field.get(o[k]).name);
        }
        bar.name(U.c(sb.toString()));
        bar.progress((float) Math.max(0, Math.min(1, frac[o[0]])));
        Set<UUID> now = new HashSet<>();
        Map<UUID, List<Bet>> mine = new HashMap<>();
        for (Bet b : bets) {
            mine.computeIfAbsent(b.id(), k -> new ArrayList<>()).add(b);
        }
        for (Player p : audience()) {
            now.add(p.getUniqueId());
            if (barViewers.add(p.getUniqueId())) {
                p.showBossBar(bar);
            }
            List<Bet> l = mine.get(p.getUniqueId());
            if (l != null) {
                int h = l.get(0).horses()[0];
                int rank = 0;
                for (int k = 0; k < o.length; k++) {
                    if (o[k] == h) {
                        rank = k + 1;
                    }
                }
                p.sendActionBar(U.c("&7Ton cheval &e" + field.get(h).name + " &7: &f" + rank + (rank == 1 ? "er" : "e") + (l.size() > 1 ? " &8(+" + (l.size() - 1) + " paris)" : "")));
            }
        }
        for (UUID id : new ArrayList<>(barViewers)) {
            if (!now.contains(id)) {
                Player p = Bukkit.getPlayer(id);
                if (p != null) {
                    p.hideBossBar(bar);
                }
                barViewers.remove(id);
            }
        }
    }

    private void hideBar() {
        if (bar != null) {
            for (UUID id : barViewers) {
                Player p = Bukkit.getPlayer(id);
                if (p != null) {
                    p.hideBossBar(bar);
                }
            }
        }
        barViewers.clear();
        bar = null;
    }

    void updateBoards() {
        String text = boardText();
        if (hallBoard != null && hallBoard.isValid()) {
            hallBoard.text(U.c(text));
        }
        if (screenBoard != null && screenBoard.isValid()) {
            screenBoard.text(U.c(text));
        }
        if (paddockLabel != null && paddockLabel.isValid()) {
            paddockLabel.text(U.c(phase == Phase.PARIS ? "&6&lPADDOCK\n&7Les partants de la course n°" + raceId + "\n&eClic sur un cheval : parier" : "&6&lPADDOCK"));
        }
    }

    private String boardText() {
        StringBuilder sb = new StringBuilder("&6&lHIPPODROME EEMICRAFT\n");
        if (field.isEmpty() || phase == Phase.OFF) {
            return sb.append("&7Prochaine course dès qu'un joueur arrive").toString();
        }
        sb.append("&fCourse n°").append(raceId).append(" &8- &7terrain ").append(terrain).append("\n");
        switch (phase) {
            case PARIS -> sb.append(odds == null ? "&7Calcul des cotes..." : "&aParis ouverts &7- départ dans &e" + Math.max(0, ticks / 20) + " s").append("\n");
            case DEPART -> sb.append("&6Les chevaux entrent dans les stalles\n");
            case COURSE, PHOTO -> sb.append("&c&lEN DIRECT\n");
            default -> sb.append("&7Arrivée\n");
        }
        if (phase == Phase.PARIS || phase == Phase.DEPART) {
            for (int i = 0; i < field.size(); i++) {
                Ecurie.Cheval c = field.get(i);
                sb.append("&f").append(i + 1).append(". &e").append(c.name).append(" &8- &7cote &a").append(odds == null ? "?" : cote(odds.win[i])).append("\n");
            }
        } else if (run != null) {
            Integer[] o = rankOrder();
            for (int k = 0; k < o.length; k++) {
                sb.append(k == 0 ? "&6&l" : k < 3 ? "&f" : "&7").append(k + 1).append(". ").append(field.get(o[k]).name).append("\n");
            }
        }
        return sb.toString().trim();
    }

    // =========================================================== admin

    String info() {
        return "&7Hippodrome : phase " + phase + ", course n°" + raceId + ", terrain " + terrain + ", " + bets.size() + " pari(s), cotes "
                + (odds == null ? "en calcul" : "pretes") + ", " + ecurie.horses.size() + " chevaux.";
    }

    /** Ferme les paris tout de suite (5 s). */
    void forceStart() {
        if (phase == Phase.OFF) {
            newRace();
        }
        if (phase == Phase.PARIS) {
            ticks = Math.min(ticks, 100);
        }
    }

    /** Annule la course en cours, rend les mises, relance des paris. */
    void cancel() {
        refundAll("course annulée");
        removeHorses();
        hideBar();
        phase = Phase.OFF;
        field = new ArrayList<>();
        odds = null;
        run = null;
        gen++;
        clearPicks();
        updateBoards();
        refreshAll();
        pl.saveData();
    }

    private void clearPicks() {
        for (Session s : sessions.values()) {
            s.picks.clear();
        }
    }

    void shutdown() {
        closeDoor(false);
        if (!bets.isEmpty()) {
            refundAll("arrêt du serveur");
        }
        hideBar();
        removeHorses();
        ecurie.save();
        sessions.clear();
    }

    // =========================================================== passage secret

    private Block[] doorBlocks() {
        int x = HippoBuilder.SECRET_X, f = Layout.FLOOR;
        return new Block[]{pl.world.getBlockAt(x, f + 1, HippoBuilder.SECRET_Z1), pl.world.getBlockAt(x, f + 2, HippoBuilder.SECRET_Z1),
                pl.world.getBlockAt(x, f + 1, HippoBuilder.SECRET_Z2), pl.world.getBlockAt(x, f + 2, HippoBuilder.SECRET_Z2)};
    }

    /** Clic sur le livre qui depasse : la colonne du milieu des deux bibliotheques s'efface, le couloir s'ouvre. */
    void secretDoor(Player p) {
        if (pl.world == null || !enabled()) {
            return;
        }
        boolean first = foundDoor.add(p.getUniqueId());
        doorCloseAt = System.currentTimeMillis() + 6000;
        if (doorOpen) {
            return;
        }
        doorOpen = true;
        for (Block b : doorBlocks()) {
            b.setType(Material.AIR, false);
            Location c = b.getLocation().add(0.5, 0.5, 0.5);
            pl.world.spawnParticle(Particle.ENCHANT, c, 25, 0.4, 0.5, 0.4, 0.6);
            pl.world.spawnParticle(Particle.BLOCK, c, 12, 0.3, 0.4, 0.3, 0, Material.BOOKSHELF.createBlockData());
        }
        for (int z : new int[]{HippoBuilder.SECRET_Z1, HippoBuilder.SECRET_Z2}) {
            Location l = new Location(pl.world, HippoBuilder.SECRET_X + 0.5, Layout.FLOOR + 1.5, z + 0.5);
            pl.world.playSound(l, Sound.ITEM_BOOK_PAGE_TURN, 1f, 0.8f);
            pl.world.playSound(l, Sound.BLOCK_PISTON_CONTRACT, 0.8f, 0.6f);
            pl.world.playSound(l, Sound.BLOCK_WOODEN_DOOR_OPEN, 0.8f, 0.7f);
        }
        if (first) {
            U.msg(p, "&d✦ &7Tu tires sur un vieux livre... &d&ola bibliothèque pivote !");
            U.msg(p, "&8Un passage secret relie le casino à la salle des paris de l'hippodrome.");
        } else {
            p.sendActionBar(U.c("&dLa bibliothèque pivote..."));
        }
    }

    /** Referme le passage, sauf si quelqu'un est encore dedans (alors nouvel essai dans 1 s). */
    private void closeDoor(boolean checkInside) {
        if (!doorOpen || pl.world == null) {
            return;
        }
        if (checkInside) {
            for (Player p : pl.world.getPlayers()) {
                Location l = p.getLocation();
                if (l.getX() > HippoBuilder.SECRET_X - 1.2 && l.getX() < HippoBuilder.SECRET_X + 2.2 && l.getZ() > HippoBuilder.SECRET_Z1 - 0.4
                        && l.getZ() < HippoBuilder.SECRET_Z2 + 1.4 && l.getY() > Layout.FLOOR - 1 && l.getY() < Layout.FLOOR + 4) {
                    doorCloseAt = System.currentTimeMillis() + 1000;
                    return;
                }
            }
        }
        doorOpen = false;
        for (Block b : doorBlocks()) {
            b.setType(Material.BOOKSHELF, false);
        }
        for (int z : new int[]{HippoBuilder.SECRET_Z1, HippoBuilder.SECRET_Z2}) {
            pl.world.playSound(new Location(pl.world, HippoBuilder.SECRET_X + 0.5, Layout.FLOOR + 1.5, z + 0.5), Sound.BLOCK_PISTON_EXTEND, 0.7f, 0.6f);
        }
    }

    // =========================================================== montant libre (tape dans le chat)

    private void askAmount(Player p) {
        if (phase != Phase.PARIS) {
            U.msg(p, "&cLes paris sont fermés pour cette course.");
            return;
        }
        askingAmount.put(p.getUniqueId(), System.currentTimeMillis() + 30000);
        p.closeInventory();
        U.msg(p, "&6Hippodrome &7: tape ta mise dans le chat &8(ex : 25000, 2k, 1,5m, tout) &7ou &cannuler&7.");
    }

    private void handleAmount(Player p, String text) {
        Session s = sessions.computeIfAbsent(p.getUniqueId(), k -> new Session());
        String t = text.trim().toLowerCase(Locale.ROOT);
        if (!t.equals("annuler")) {
            long chips = pl.data(p).chips;
            long v = t.equals("tout") || t.equals("tapis") || t.equals("all") ? chips : Poker.parseAmount(t, chips);
            if (v <= 0) {
                U.msg(p, "&cMontant illisible. &7Reclique sur &eTes jetons &7pour réessayer.");
            } else if (v > chips) {
                U.msg(p, "&cTu n'as que &e" + U.fmt(chips) + " &cjetons.");
            } else {
                s.custom = v;
                U.msg(p, "&7Mise choisie : &e" + U.fmt(v) + " jetons&7.");
            }
        }
        if (pl.inCasino(p)) {
            open(p);
        }
    }

    private final class AmountInput implements Listener {
        @EventHandler(priority = EventPriority.LOWEST)
        public void onChat(AsyncChatEvent e) {
            Long until = askingAmount.remove(e.getPlayer().getUniqueId());
            if (until == null || System.currentTimeMillis() > until) {
                return;
            }
            e.setCancelled(true);
            String text = PlainTextComponentSerializer.plainText().serialize(e.message());
            Player p = e.getPlayer();
            Bukkit.getScheduler().runTask(pl, () -> handleAmount(p, text));
        }

        @EventHandler
        public void onQuit(PlayerQuitEvent e) {
            askingAmount.remove(e.getPlayer().getUniqueId());
        }
    }

    void handleClick(Player p, ClickType c) {
        // reserve
    }
}
