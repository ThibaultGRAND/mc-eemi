package fr.eemicraft.casino;

import fr.eemicraft.casino.build.B;
import fr.eemicraft.casino.build.Connect;
import fr.eemicraft.casino.build.Dir;
import fr.eemicraft.casino.build.MemSink;
import fr.eemicraft.casino.build.Noise;
import fr.eemicraft.casino.build.Palette;
import fr.eemicraft.casino.build.Sink;
import fr.eemicraft.casino.build.Stairs;

/**
 * Hippodrome du casino (« Hippodrome EEMICRAFT », nocturne), au sud de la salle : on sort par le portail sud.
 * Sol en y 100 comme la salle. Nord = z negatif. Voir CHEVAUX.md (plan).
 *
 * <ul>
 * <li>Tribune couverte x -36..36, z 32..55 : 8 rangs de gradins (rang k en z 53-2k..54-2k, dessus en y 102+k),
 * salle des paris dessous (x -30..30, z 34..48, y 101..104) ouverte au bout par deux couloirs (z 40..42).</li>
 * <li>Piste ovale en cendree : lignes droites x -32..32, axe z 84, bord interieur a 18 du segment, exterieur a 27
 * (9 de large, 8 couloirs). Arrivee en x 12 sur la ligne droite nord, devant la tribune ; on tourne dans le sens
 * horaire vu du dessus (est sur la ligne droite nord).</li>
 * <li>Paddock (rond de presentation) et ecuries a l'est, rond des vainqueurs, pavillon des jockeys a l'ouest,
 * grand ecran au sud derriere la ligne droite opposee, lac et massifs dans l'interieur, pylones d'eclairage,
 * foret et collines en limite.</li>
 * </ul>
 * Comme la salle : tout est ecrit dans un tampon puis pose une seule fois, le builder ne lit jamais le monde.
 */
final class HippoBuilder {
    static final int F = Layout.FLOOR;
    static final int XS = 32, ZC = 84, RI = 18, RO = 27;
    /** Ligne d'arrivee (x) sur la ligne droite nord. */
    static final int FINISH_X = 12;
    /** Rond des vainqueurs (le gagnant y est amene apres la course). */
    static final int WIN_X = 40, WIN_Z = 54;
    static final int X1 = -72, X2 = 71, Z1 = 32, Z2 = 124;
    /** Passage secret casino -> salle des paris : x -24, de la bibliotheque du mur sud (z 30) a celle de la salle (z 34). */
    static final int SECRET_X = -24, SECRET_Z1 = 30, SECRET_Z2 = 34;
    /** Allees des gradins (escaliers). */
    static final int[] AISLES = {-24, -12, 0, 12, 24};
    /** Paddock : ellipse centre (50, 46), demi-axes 8 x 5. */
    static final double PAD_X = 50, PAD_Z = 46, PAD_RX = 8, PAD_RZ = 5;

    private static final String AIR = B.AIR;
    private static final String PBB = "minecraft:polished_blackstone_bricks";
    private static final String PB = "minecraft:polished_blackstone";
    private static final String CPB = "minecraft:chiseled_polished_blackstone";
    private static final String GOLD = "minecraft:gold_block";
    private static final String QP = "minecraft:quartz_pillar[axis=y]";
    private static final String SQ = "minecraft:smooth_quartz";
    private static final String RAIL = "minecraft:pale_oak_fence";
    private static final String DO = "minecraft:dark_oak_planks";
    private static final String GRASS = "minecraft:grass_block";

    private final MemSink s;
    private final Noise n = new Noise(0xC4E7A1L);
    private final Palette cendre = Palette.of(31, "minecraft:terracotta", 64, "minecraft:packed_mud", 22, "minecraft:brown_terracotta", 14).period(6);
    private final Palette wall = Palette.of(12, PBB, 72, PB, 28).period(7);
    int cells;

    HippoBuilder(Sink target) {
        this.s = new MemSink(target, X1, F - 3, Z1, X2, F + 26, Z2);
    }

    void build() {
        ground();
        track();
        infield();
        tribune();
        hall();
        roof();
        finish();
        paddock();
        stables();
        winners();
        pavilion();
        screen();
        lights();
        forest();
        secret();
        portal();
        bounds();
        Stairs.fix(s, X1, F, Z1, X2, F + 25, Z2);
        Connect.fix(s, X1, F, Z1, X2, F + 25, Z2);
        cells = s.flush();
    }

    // ------------------------------------------------------------------ geometrie

    /** Distance au segment (-XS, ZC) - (XS, ZC) : la piste est la couronne RI..RO. */
    static double dist(double x, double z) {
        double cx = Math.max(-XS, Math.min(XS, x));
        return Math.hypot(x - cx, z - ZC);
    }

    static boolean onTrack(int x, int z) {
        double d = dist(x + 0.5, z + 0.5);
        return d >= RI && d <= RO;
    }

    private static boolean inTribune(int x, int z) {
        return x >= -36 && x <= 36 && z >= Z1 && z <= 55;
    }

    private static boolean inPaddock(double x, double z, double grow) {
        double u = (x - PAD_X) / (PAD_RX + grow), v = (z - PAD_Z) / (PAD_RZ + grow);
        return u * u + v * v <= 1;
    }

    private static boolean inStables(int x, int z) {
        return x >= 38 && x <= 64 && z >= Z1 && z <= 38;
    }

    private static boolean inPavilion(int x, int z) {
        return x >= -62 && x <= -42 && z >= 33 && z <= 41;
    }

    /** Hauteur du sol (y du bloc d'herbe) hors des zones batites. */
    int groundY(int x, int z) {
        double d = dist(x + 0.5, z + 0.5);
        double edge = d - (RO + 13);
        double border = Math.min(Math.min(x - X1, X2 - x), Z2 - z);
        double h = 0;
        if (edge > 0) h = Math.min(7, edge * 0.35) * (0.7 + 0.6 * (0.5 + 0.5 * n.fbm2(x / 18.0, z / 18.0, 3, 0.5, 2)));
        if (border < 8) h = Math.max(h, (8 - border) * 0.9);
        // pas de relief a cote des batiments du nord
        if (z < 58 && x > -66 && x < 66) h = Math.min(h, Math.max(0, (z - 50) * 0.4));
        return F + (int) Math.round(h);
    }

    // ------------------------------------------------------------------ outils

    private void set(int x, int y, int z, String b) {
        s.set(x, y, z, b.indexOf(':') < 0 ? "minecraft:" + b : b);
    }

    private void fill(int x1, int y1, int z1, int x2, int y2, int z2, String b) {
        for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++)
            for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++)
                for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++)
                    set(x, y, z, b);
    }

    private static String st(String id, Dir f, boolean top) {
        return B.stairs(id, f, top);
    }

    private double h(int x, int z, long salt) {
        return Noise.hash(0x5EEDL + salt, x, 0, z);
    }

    // ------------------------------------------------------------------ sol

    private void ground() {
        for (int x = X1; x <= X2; x++) {
            for (int z = Z1; z <= Z2; z++) {
                int gy = groundY(x, z);
                for (int y = F - 3; y < gy; y++) set(x, y, z, y < gy - 2 ? "stone" : "dirt");
                set(x, gy, z, GRASS);
                for (int y = gy + 1; y <= F + 25; y++) set(x, y, z, AIR);
            }
        }
    }

    // ------------------------------------------------------------------ piste

    private void track() {
        for (int x = X1; x <= X2; x++) {
            for (int z = Z1; z <= Z2; z++) {
                double d = dist(x + 0.5, z + 0.5);
                if (d >= RI && d <= RO) {
                    set(x, F, z, cendre.at(x, F, z));
                    set(x, F - 1, z, "dirt");
                } else if (d > RO && d <= RO + 1.0) {
                    set(x, F, z, "minecraft:gravel");
                    set(x, F + 1, z, RAIL);
                } else if (d < RI && d >= RI - 1.0) {
                    set(x, F, z, "minecraft:gravel");
                    set(x, F + 1, z, RAIL);
                } else if (d > RO + 1.0 && d <= RO + 3.0 && z >= 57) {
                    // allee de graviers le long de la lice exterieure (sauf devant la tribune)
                    set(x, F, z, Noise.hash(77, x, 0, z) < 0.2 ? "minecraft:coarse_dirt" : "minecraft:dirt_path");
                }
            }
        }
        // poteaux blancs de la lice tous les 6 blocs (repere de vitesse), plus hauts
        for (double a = 0; a < perimeter(RO + 0.5); a += 6) {
            int[] p = along(a, RO + 0.5);
            set(p[0], F + 1, p[1], "minecraft:pale_oak_log[axis=y]");
        }
    }

    static double perimeter(double r) {
        return 4 * XS + 2 * Math.PI * r;
    }

    /**
     * Point a l'abscisse curviligne a (0 = ligne d'arrivee) sur la ligne a distance r de l'axe, dans le sens de la
     * course (est sur la ligne droite nord, sens horaire vu du dessus). Renvoie {x, z} arrondis.
     */
    static int[] along(double a, double r) {
        double[] p = alongD(a, r);
        return new int[]{(int) Math.floor(p[0]), (int) Math.floor(p[1])};
    }

    /** Meme chose en double : {x, z, cap en degres (yaw Minecraft)}. */
    static double[] alongD(double a, double r) {
        double per = perimeter(r);
        a = ((a % per) + per) % per;
        double turn = Math.PI * r;
        // segment 1 : ligne droite nord, de x FINISH_X a x XS (vers l'est)
        double s1 = XS - FINISH_X;
        if (a < s1) return new double[]{FINISH_X + a, ZC - r, -90};
        a -= s1;
        if (a < turn) {
            double t = a / r - Math.PI / 2; // de -90 deg (nord) a +90 deg (sud), autour de (XS, ZC)
            double x = XS + r * Math.cos(t), z = ZC + r * Math.sin(t);
            return new double[]{x, z, Math.toDegrees(t)};
        }
        a -= turn;
        if (a < 2 * XS) return new double[]{XS - a, ZC + r, 90};
        a -= 2 * XS;
        if (a < turn) {
            double t = a / r + Math.PI / 2;
            double x = -XS + r * Math.cos(t), z = ZC + r * Math.sin(t);
            return new double[]{x, z, Math.toDegrees(t)};
        }
        a -= turn;
        return new double[]{-XS + a, ZC - r, -90};
    }

    // ------------------------------------------------------------------ interieur de l'ovale

    private void infield() {
        for (int x = X1; x <= X2; x++) {
            for (int z = Z1; z <= Z2; z++) {
                double d = dist(x + 0.5, z + 0.5);
                if (d >= RI - 1.0) continue;
                // haie taillee le long de la lice interieure
                if (d >= RI - 2.2) {
                    boolean gap = Math.abs(x - FINISH_X) <= 2 && z < ZC; // tour du juge
                    if (!gap) set(x, F + 1, z, B.leaves("minecraft:oak_leaves"));
                    continue;
                }
                // lac central
                double u = x / 15.0, v = (z + 0.5 - 87) / 6.5;
                double e = u * u + v * v + 0.08 * n.noise2(x / 5.0, z / 5.0);
                if (e < 1) {
                    set(x, F, z, B.WATER);
                    set(x, F - 1, z, e < 0.55 ? B.WATER : "minecraft:sand");
                    set(x, F - 2, z, "minecraft:sand");
                } else if (e < 1.18) {
                    set(x, F, z, Noise.hash(9, x, 0, z) < 0.5 ? "minecraft:sand" : "minecraft:gravel");
                } else if (d < RI - 4 && Math.abs(x) <= 30 && z >= 72 && z <= 76) {
                    // allee de buis devant le lac : massifs de fleurs aux couleurs du casino
                    if (z == 72 || z == 76) set(x, F + 1, z, "minecraft:red_tulip");
                    else if (z == 74 && Math.floorMod(x, 4) == 0) set(x, F + 1, z, "minecraft:rose_bush[half=lower]");
                }
            }
        }
        // fontaine au centre du lac
        fill(-1, F, 86, 1, F, 88, "minecraft:quartz_bricks");
        set(0, F + 1, 87, SQ);
        set(0, F + 2, 87, "minecraft:quartz_slab[type=bottom]");
        set(0, F + 3, 87, B.WATER);
        for (int[] c : new int[][]{{-1, 86}, {1, 86}, {-1, 88}, {1, 88}}) set(c[0], F + 1, c[1], "minecraft:quartz_stairs[facing=north]");
        // bosquets dans les virages de l'interieur
        tree(-40, 82, 0);
        tree(-36, 90, 1);
        tree(38, 80, 2);
        tree(41, 89, 3);
        tree(-24, 79, 4);
        tree(26, 92, 5);
    }

    // ------------------------------------------------------------------ tribune

    static int rowTop(int k) {
        return F + 2 + k;
    }

    private static boolean aisle(int x) {
        for (int a : AISLES) if (x == a) return true;
        return Math.abs(x) == 35 || Math.abs(x) == 36;
    }

    private void tribune() {
        // mur du fond (habille la masse du casino), pilastres de pierre noire ciselee couronnes d'or
        for (int x = -36; x <= 36; x++) {
            for (int y = F; y <= F + 22; y++) {
                boolean pil = Math.floorMod(x, 6) == 0;
                set(x, y, 32, pil ? (y >= F + 20 ? GOLD : CPB) : wall.at(x, y, 32));
                set(x, y, 33, wall.at(x, y, 33));
                if (y == F + 18) set(x, y, 34, st("minecraft:polished_blackstone_brick_stairs", Dir.SOUTH, true));
            }
            set(x, F + 23, 32, Math.floorMod(x, 6) == 0 ? GOLD : st("minecraft:polished_blackstone_brick_stairs", Dir.SOUTH, false));
        }
        // socle plein sous toute la tribune (la salle des paris y est creusee ensuite)
        fill(-37, F, 34, 37, F + 4, 54, PB);
        // gradins : masse pleine, rang k en z 53-2k..54-2k
        for (int k = 0; k <= 7; k++) {
            int top = rowTop(k);
            for (int z = 53 - 2 * k; z <= 54 - 2 * k; z++) {
                boolean front = z == 54 - 2 * k;
                for (int x = -36; x <= 36; x++) {
                    for (int y = F; y < top; y++) set(x, y, z, k >= 3 && y < F + 5 && Math.abs(x) <= 30 ? AIR : wall.at(x, y, z));
                    if (aisle(x) && front) set(x, top, z, st("minecraft:polished_blackstone_brick_stairs", Dir.NORTH, false));
                    else set(x, top, z, front ? PBB : PB);
                    for (int y = top + 1; y <= F + 16; y++) set(x, y, z, AIR);
                    // sieges rouges sur la rangee arriere, tournes vers la piste
                    if (!front && !aisle(x)) set(x, top + 1, z, st("minecraft:red_nether_brick_stairs", Dir.NORTH, false));
                }
            }
        }
        // rangs du haut contre le mur : passage de 1 (z 34..38) au niveau du dernier rang
        for (int z = 34; z <= 38; z++)
            for (int x = -36; x <= 36; x++) {
                for (int y = F + 5; y < rowTop(7); y++) set(x, y, z, wall.at(x, y, z));
                set(x, rowTop(7), z, PB);
            }
        // parapet devant la piste (z 55) et rambardes des escaliers lateraux (x +-37)
        for (int x = -37; x <= 37; x++) {
            set(x, F + 1, 55, PBB);
            set(x, F + 2, 55, Math.floorMod(x, 6) == 0 ? GOLD : "minecraft:polished_blackstone_brick_wall");
        }
        for (int z = 34; z <= 55; z++) {
            int k = Math.max(0, Math.min(7, (54 - z) / 2));
            for (int sx : new int[]{-37, 37}) {
                for (int y = F; y <= rowTop(k); y++) set(sx, y, z, wall.at(sx, y, z));
                set(sx, rowTop(k) + 1, z, "minecraft:polished_blackstone_brick_wall");
            }
        }
    }

    // ------------------------------------------------------------------ salle des paris (sous les gradins)

    private void hall() {
        for (int x = -30; x <= 30; x++) {
            for (int z = 34; z <= 48; z++) {
                set(x, F, z, ((x + z) & 1) == 0 ? SQ : PB);
                for (int y = F + 1; y <= F + 4; y++) set(x, y, z, AIR);
                set(x, F + 5, z, Math.floorMod(x, 6) == 0 || z == 41 ? DO : "minecraft:dark_oak_slab[type=top]");
            }
        }
        // tapis rouge dans l'axe (portail -> salle)
        for (int z = 34; z <= 46; z++) for (int x = -2; x <= 2; x++) set(x, F + 1, z, Math.abs(x) == 2 ? "minecraft:yellow_carpet" : "minecraft:red_carpet");
        // couloirs de sortie aux deux bouts (z 40..42), a travers les bouts de la tribune
        for (int x = -38; x <= 38; x++) {
            if (Math.abs(x) <= 30) continue;
            for (int z = 40; z <= 42; z++) {
                set(x, F, z, PB);
                for (int y = F + 1; y <= F + 3; y++) set(x, y, z, AIR);
            }
        }
        // guichets du mur sud (sous les gradins, face au nord) : comptoir, grille, enseigne doree
        for (int gx = -24; gx <= 24; gx += 8) {
            if (gx == 0) continue;
            for (int dx = -2; dx <= 2; dx++) {
                set(gx + dx, F + 1, 47, dx == 0 ? "minecraft:polished_blackstone_brick_wall" : DO);
                set(gx + dx, F + 2, 47, dx == 0 ? "minecraft:iron_bars" : "minecraft:dark_oak_slab[type=bottom]");
                set(gx + dx, F + 3, 48, "minecraft:iron_bars");
                set(gx + dx, F + 4, 48, dx == 0 ? GOLD : st("minecraft:dark_oak_stairs", Dir.NORTH, true));
                set(gx + dx, F + 1, 48, DO);
                set(gx + dx, F + 2, 48, "minecraft:red_wool");
            }
            set(gx, F + 4, 46, "minecraft:lantern[hanging=true]");
        }
        // tableau des cotes au milieu du mur sud (TextDisplay pose par le plugin devant)
        fill(-4, F + 1, 48, 4, F + 4, 48, "minecraft:black_concrete");
        for (int x = -5; x <= 5; x++) {
            set(x, F + 1, 47, Math.abs(x) == 5 ? GOLD : "minecraft:polished_blackstone_slab[type=bottom]");
        }
        // mur nord (dos du casino) : boiseries et panneaux de velours
        for (int x = -30; x <= 30; x++) {
            boolean frame = Math.floorMod(x, 6) == 0;
            set(x, F + 1, 34, PBB);
            set(x, F + 2, 34, frame ? "minecraft:stripped_dark_oak_log[axis=y]" : "minecraft:red_wool");
            set(x, F + 3, 34, frame ? "minecraft:stripped_dark_oak_log[axis=y]" : "minecraft:red_wool");
            set(x, F + 4, 34, GOLD);
        }
        // colonnes et appliques
        for (int x = -24; x <= 24; x += 12) {
            for (int z : new int[]{38, 44}) {
                for (int y = F + 1; y <= F + 4; y++) set(x, y, z, y == F + 1 ? "minecraft:chiseled_quartz_block" : QP);
                set(x, F + 4, z, GOLD);
            }
        }
        for (int x = -27; x <= 27; x += 6)
            for (int z : new int[]{36, 41, 46}) set(x, F + 5, z, "minecraft:pearlescent_froglight");
        // bar a l'ouest
        for (int z = 36; z <= 46; z++) {
            set(-28, F + 1, z, z == 36 || z == 46 ? CPB : DO);
            set(-28, F + 2, z, "minecraft:dark_oak_slab[type=bottom]");
            if (z % 3 == 0) set(-30, F + 2, z, "minecraft:decorated_pot");
            set(-30, F + 1, z, "minecraft:barrel[facing=up]");
        }
        // banquettes a l'est
        for (int z = 36; z <= 46; z += 2) {
            set(29, F + 1, z, st("minecraft:dark_oak_stairs", Dir.EAST, false));
            set(30, F + 1, z, "minecraft:red_wool");
        }
    }

    // ------------------------------------------------------------------ toit en porte-a-faux

    private void roof() {
        for (int z = 33; z <= 57; z++) {
            int y = F + 17 - (z - 33) / 8;
            for (int x = -38; x <= 38; x++) {
                boolean edge = Math.abs(x) == 38 || z == 57;
                set(x, y, z, edge ? GOLD : "minecraft:polished_blackstone_brick_slab[type=top]");
                if (z == 57 && !edge) set(x, y, z, Math.floorMod(x, 4) == 0 ? GOLD : PBB);
                if (z == 57) {
                    set(x, y - 1, z, Math.floorMod(x, 4) == 2 ? "minecraft:red_banner[rotation=8]" : st("minecraft:polished_blackstone_brick_stairs", Dir.SOUTH, true));
                    set(x, y + 1, z, Math.floorMod(x, 4) == 0 ? "minecraft:gold_block" : "minecraft:polished_blackstone_brick_wall");
                }
                if (!edge && z % 6 == 3 && Math.floorMod(x, 6) == 3) set(x, y - 1, z, "minecraft:pearlescent_froglight");
                // verriere (bande de verre teinte) et nervures dorees sur le dessus
                if (!edge && z >= 43 && z <= 46 && Math.floorMod(x, 6) != 0) set(x, y, z, "minecraft:gray_stained_glass");
                if (!edge && Math.floorMod(x, 6) == 0 && z < 57) set(x, y + 1, z, z == 33 || z % 4 == 0 ? GOLD : "minecraft:polished_blackstone_brick_slab[type=bottom]");
            }
        }
        // poteaux fins aux bouts et tous les 24 (portee du porte-a-faux)
        for (int x : new int[]{-37, -12, 12, 37}) {
            int k = 0;
            int top = F + 15;
            for (int y = rowTop(k) + 1; y <= top; y++) set(x, y, 55, y == top ? GOLD : QP);
        }
    }

    // ------------------------------------------------------------------ arrivee

    private void finish() {
        // ligne d'arrivee peinte en travers de la piste
        for (int z = Z1; z <= Z2; z++) if (onTrack(FINISH_X, z) && z < ZC) set(FINISH_X, F, z, "minecraft:white_concrete");
        // poteaux d'arrivee (blanc, disque rouge)
        for (int z : new int[]{56, 66}) {
            for (int y = F + 1; y <= F + 3; y++) set(FINISH_X, y, z, "minecraft:white_concrete");
            set(FINISH_X, F + 4, z, "minecraft:red_concrete");
        }
        // tour du juge / photo-finish dans l'interieur, juste apres la lice
        int tx = FINISH_X, tz = 68;
        for (int x = tx - 1; x <= tx + 1; x++)
            for (int z = tz; z <= tz + 2; z++) {
                for (int y = F; y <= F + 5; y++) set(x, y, z, (x == tx && z == tz + 1) ? AIR : "minecraft:white_concrete");
                for (int y = F + 6; y <= F + 7; y++) set(x, y, z, (x == tx && z == tz + 1) ? AIR : "minecraft:glass");
                set(x, F + 8, z, "minecraft:quartz_slab[type=bottom]");
            }
        set(tx, F + 8, tz + 1, "minecraft:red_concrete");
        set(tx, F + 9, tz + 1, "minecraft:lightning_rod");
        set(tx, F + 5, tz - 1, "minecraft:red_banner[rotation=8]");
    }

    // ------------------------------------------------------------------ paddock et ecuries

    private void paddock() {
        for (int x = 38; x <= 62; x++) {
            for (int z = 39; z <= 53; z++) {
                if (inPaddock(x + 0.5, z + 0.5, 1.2) && !inPaddock(x + 0.5, z + 0.5, 0.2)) {
                    set(x, F + 1, z, RAIL);
                } else if (inPaddock(x + 0.5, z + 0.5, 0.2) && !inPaddock(x + 0.5, z + 0.5, -2.2)) {
                    set(x, F, z, "minecraft:coarse_dirt");
                } else if (inPaddock(x + 0.5, z + 0.5, -2.2)) {
                    set(x, F, z, GRASS);
                    if (inPaddock(x + 0.5, z + 0.5, -3.8)) set(x, F + 1, z, "minecraft:poppy");
                }
            }
        }
        tree((int) PAD_X, (int) PAD_Z, 6);
        // entree du paddock (portillon) cote ecuries
        set((int) PAD_X, F + 1, 40, "minecraft:pale_oak_fence_gate[facing=north]");
    }

    private void stables() {
        int x1 = 38, x2 = 64, z1 = Z1, z2 = 37;
        for (int x = x1; x <= x2; x++) {
            for (int z = z1; z <= z2; z++) {
                set(x, F, z, "minecraft:spruce_planks");
                boolean wallCell = x == x1 || x == x2 || z == z1 || z == z2;
                for (int y = F + 1; y <= F + 4; y++) {
                    if (!wallCell) set(x, y, z, AIR);
                    else {
                        boolean post = Math.floorMod(x - x1, 4) == 0 || x == x1 || x == x2;
                        set(x, y, z, y == F + 1 ? "minecraft:stone_bricks" : post ? "minecraft:stripped_spruce_log[axis=y]" : "minecraft:white_terracotta");
                    }
                }
            }
            // boxes : portes coupees cote sud (z2), une tous les 4 blocs
            if (Math.floorMod(x - x1, 4) == 2) {
                set(x, F + 1, z2, "minecraft:spruce_trapdoor[facing=south,half=bottom,open=true]");
                set(x, F + 1, z2, B.door("minecraft:spruce_door", Dir.NORTH, false, false));
                set(x, F + 2, z2, B.door("minecraft:spruce_door", Dir.NORTH, true, false));
                set(x, F + 3, z2 + 1, st("minecraft:spruce_stairs", Dir.NORTH, true));
                set(x, F + 4, z2 + 1, "minecraft:lantern");
            }
        }
        // toit a deux pans (faitage est-ouest), debord de 1
        for (int x = x1 - 1; x <= x2 + 1; x++) {
            for (int z = z1 - 1; z <= z2 + 1; z++) {
                int mid = (z1 + z2) / 2;
                int dz = z <= mid ? z - (z1 - 1) : (z2 + 1) - z;
                int y = F + 5 + dz;
                if (z == mid || z == mid + 1) set(x, y, z, "minecraft:dark_oak_slab[type=bottom]");
                else set(x, y, z, st("minecraft:deepslate_tile_stairs", z <= mid ? Dir.SOUTH : Dir.NORTH, false));
                // pignons
                if (x == x1 || x == x2) for (int yy = F + 5; yy < y; yy++) set(x, yy, z, "minecraft:white_terracotta");
            }
        }
        // tour de l'horloge au milieu
        int cx = (x1 + x2) / 2;
        for (int y = F + 5; y <= F + 13; y++)
            for (int x = cx - 1; x <= cx + 1; x++)
                for (int z = 34; z <= 36; z++) set(x, y, z, y >= F + 10 ? (x == cx || z == 35 ? AIR : "minecraft:stripped_spruce_log[axis=y]") : "minecraft:white_terracotta");
        set(cx, F + 9, 37, "minecraft:gold_block");
        set(cx, F + 13, 35, "minecraft:bell[attachment=ceiling,facing=north]");
        for (int x = cx - 2; x <= cx + 2; x++)
            for (int z = 33; z <= 37; z++) set(x, F + 14, z, st("minecraft:deepslate_tile_stairs", Math.abs(x - cx) >= Math.abs(z - 35) ? (x < cx ? Dir.EAST : Dir.WEST) : (z < 35 ? Dir.SOUTH : Dir.NORTH), false));
        set(cx, F + 15, 35, "minecraft:lightning_rod");
    }

    private void winners() {
        // rond des vainqueurs entre la tribune et le paddock, au bord de la piste
        int cx = WIN_X, cz = WIN_Z;
        for (int x = cx - 3; x <= cx + 3; x++)
            for (int z = cz - 3; z <= cz + 3; z++) {
                double d = Math.hypot(x - cx, z - cz);
                if (d <= 1.0) set(x, F, z, GOLD);
                else if (d <= 1.9) set(x, F, z, SQ);
                else if (d <= 2.6) set(x, F + 1, z, Noise.hash(3, x, 0, z) < 0.5 ? "minecraft:red_tulip" : "minecraft:white_tulip");
            }
        for (int[] c : new int[][]{{cx - 2, cz - 2}, {cx + 2, cz - 2}, {cx - 2, cz + 2}, {cx + 2, cz + 2}}) {
            set(c[0], F + 1, c[1], "minecraft:chiseled_quartz_block");
            set(c[0], F + 2, c[1], "minecraft:lantern");
        }
    }

    private void pavilion() {
        // pavillon des jockeys (pesage) a l'ouest de la tribune
        int x1 = -62, x2 = -42, z1 = 33, z2 = 41;
        for (int x = x1; x <= x2; x++)
            for (int z = z1; z <= z2; z++) {
                set(x, F, z, "minecraft:smooth_stone");
                boolean wallCell = x == x1 || x == x2 || z == z1 || z == z2;
                for (int y = F + 1; y <= F + 5; y++) {
                    if (!wallCell) set(x, y, z, AIR);
                    else {
                        boolean post = Math.floorMod(x - x1, 5) == 0 || z == z1 && (x == x1 || x == x2);
                        String fillB = (y == F + 3 || y == F + 4) && z == z2 && !post ? "minecraft:glass_pane" : "minecraft:bricks";
                        set(x, y, z, y == F + 1 ? "minecraft:stone_bricks" : post ? QP : fillB);
                    }
                }
            }
        // porte et marquise
        set(-52, F + 1, z2, B.door("minecraft:dark_oak_door", Dir.SOUTH, false, false));
        set(-52, F + 2, z2, B.door("minecraft:dark_oak_door", Dir.SOUTH, true, false));
        for (int x = -54; x <= -50; x++) set(x, F + 4, z2 + 1, st("minecraft:red_nether_brick_stairs", Dir.NORTH, true));
        // toit a croupe
        for (int i = 0; i <= 5; i++) {
            for (int x = x1 - 1 + i; x <= x2 + 1 - i; x++)
                for (int z = z1 - 1 + i; z <= z2 + 1 - i; z++) {
                    boolean border = x == x1 - 1 + i || x == x2 + 1 - i || z == z1 - 1 + i || z == z2 + 1 - i;
                    if (!border && i < 5) continue;
                    Dir d = z == z1 - 1 + i ? Dir.SOUTH : z == z2 + 1 - i ? Dir.NORTH : x == x1 - 1 + i ? Dir.EAST : Dir.WEST;
                    set(x, F + 6 + i, z, i == 5 ? "minecraft:red_nether_brick_slab[type=bottom]" : st("minecraft:red_nether_brick_stairs", d, false));
                }
        }
        // jardin a la francaise devant : buis tailles et allee
        for (int x = -62; x <= -42; x++)
            for (int z = 43; z <= 53; z++) {
                boolean path = x == -52 || z == 48;
                if (path) set(x, F, z, "minecraft:gravel");
                else if ((x + 100) % 4 == 1 && (z == 45 || z == 51)) set(x, F + 1, z, B.leaves("minecraft:azalea_leaves"));
                else if (Noise.hash(5, x, 0, z) < 0.08) set(x, F + 1, z, "minecraft:short_grass");
            }
        set(-52, F + 1, 48, "minecraft:chiseled_quartz_block");
        set(-52, F + 2, 48, "minecraft:potted_flowering_azalea_bush");
    }

    // ------------------------------------------------------------------ grand ecran

    private void screen() {
        int z = 116, x1 = -14, x2 = 14, y1 = F + 6, y2 = F + 16;
        int base = groundY(0, z);
        for (int x = x1 - 1; x <= x2 + 1; x++) {
            for (int y = y1 - 1; y <= y2 + 1; y++) {
                boolean frame = x == x1 - 1 || x == x2 + 1 || y == y1 - 1 || y == y2 + 1;
                set(x, y, z, frame ? (Math.floorMod(x, 4) == 0 || y == y2 + 1 && x % 2 == 0 ? GOLD : PBB) : "minecraft:black_concrete");
                set(x, y, z + 1, PB);
            }
        }
        for (int x : new int[]{x1 + 3, x2 - 3})
            for (int y = base + 1; y < y1 - 1; y++) {
                set(x, y, z + 1, "minecraft:polished_blackstone_wall");
                set(x, y, z + 2, "minecraft:polished_blackstone_wall");
            }
        for (int x = x1 + 1; x <= x2 - 1; x += 4) set(x, y2 + 2, z, "minecraft:lantern");
    }

    // ------------------------------------------------------------------ eclairage

    private void lights() {
        // pylones autour de la piste (pas devant la tribune) : mat de pierre, tete de lanternes tournee vers la piste
        for (int i = 0; i < 10; i++) {
            double a = perimeter(RO + 7) * (i + 0.5) / 10;
            double[] p = alongD(a + (XS - FINISH_X), RO + 7);
            int x = (int) Math.floor(p[0]), z = (int) Math.floor(p[1]);
            if (z < 60) continue;
            int gy = groundY(x, z);
            for (int y = gy + 1; y <= F + 18; y++) set(x, y, z, y < F + 4 ? "minecraft:polished_andesite" : "minecraft:andesite_wall");
            for (int dx = -1; dx <= 1; dx++) {
                set(x + dx, F + 19, z, "minecraft:polished_andesite");
                set(x + dx, F + 20, z, "minecraft:sea_lantern");
                set(x + dx, F + 21, z, "minecraft:polished_andesite_slab[type=bottom]");
            }
        }
        // lampadaires le long de l'allee exterieure
        for (double a = 3; a < perimeter(RO + 2); a += 15) {
            double[] p = alongD(a, RO + 2.5);
            int x = (int) Math.floor(p[0]), z = (int) Math.floor(p[1]);
            if (z < 58) continue;
            set(x, F + 1, z, "minecraft:polished_blackstone_wall");
            set(x, F + 2, z, "minecraft:polished_blackstone_wall");
            set(x, F + 3, z, "minecraft:lantern");
        }
    }

    // ------------------------------------------------------------------ foret et arbres

    private void forest() {
        for (int x = X1; x <= X2; x++) {
            for (int z = Z1; z <= Z2; z++) {
                double d = dist(x + 0.5, z + 0.5);
                if (d < RO + 10 || z < 56 && Math.abs(x) < 66) continue;
                if (Math.abs(x) <= 16 && z >= 112 && z <= 120) continue; // ecran
                double dens = 0.5 + 0.5 * n.noise2(x / 14.0, z / 14.0);
                if (h(x, z, 11) < 0.07 * dens * dens + 0.006 && isFreeForTree(x, z)) tree(x, z, (int) (h(x, z, 12) * 1000));
                else if (h(x, z, 13) < 0.12) set(x, groundY(x, z) + 1, z, h(x, z, 14) < 0.7 ? "minecraft:short_grass" : "minecraft:fern");
            }
        }
    }

    private boolean isFreeForTree(int x, int z) {
        return x > X1 + 2 && x < X2 - 2 && z < Z2 - 2;
    }

    private void tree(int x, int z, int seed) {
        int gy = groundY(x, z);
        boolean dark = Math.floorMod(seed, 3) == 0;
        String log = dark ? "minecraft:dark_oak_log[axis=y]" : "minecraft:oak_log[axis=y]";
        String leaves = B.leaves(dark ? "minecraft:dark_oak_leaves" : "minecraft:oak_leaves");
        int hgt = 4 + Math.floorMod(seed * 7, 3);
        int tx = x, tz = z;
        for (int y = gy + 1; y <= gy + hgt; y++) {
            set(tx, y, tz, log);
            if (y == gy + hgt - 2 && Math.floorMod(seed, 2) == 0) tx += 1;
        }
        double r = 2.4 + Math.floorMod(seed * 13, 10) / 10.0;
        int cy = gy + hgt;
        for (int dx = -3; dx <= 3; dx++)
            for (int dy = -2; dy <= 2; dy++)
                for (int dz = -3; dz <= 3; dz++) {
                    double dd = Math.sqrt(dx * dx + dy * dy * 1.8 + dz * dz) + 0.6 * n.noise3((tx + dx) / 2.5, (cy + dy) / 2.5, (tz + dz) / 2.5);
                    if (dd <= r && B.isAir(s.get(tx + dx, cy + dy, tz + dz))) set(tx + dx, cy + dy, tz + dz, leaves);
                }
    }

    // ------------------------------------------------------------------ portail du casino

    /** Le portail sud de la salle devient un vrai passage vers la salle des paris (vitres noires retirees). */
    /** Limites : barrieres invisibles derriere la foret (bords de la boite) et au nord hors de la salle (z 32, |x| > 32). */
    private void bounds() {
        for (int x = X1; x <= X2; x++)
            for (int z = Z1; z <= Z2; z++) {
                boolean edge = x == X1 || x == X2 || z == Z2 || z == Z1 && Math.abs(x) > 32;
                if (!edge) continue;
                for (int y = F - 2; y <= F + 24; y++)
                    if (B.isAir(s.get(x, y, z))) set(x, y, z, "minecraft:barrier");
            }
    }

    /**
     * Passage secret : une bibliotheque de 3 x 3 dans la travee du mur sud du casino (x -25..-23) et la meme contre le
     * mur nord de la salle des paris ; seule la colonne du milieu (2 blocs) s'ouvre (Hippodrome.secretDoor), sur un
     * couloir d'un bloc de large, 2 de haut, eclaire par un bloc de lumiere.
     */
    private void secret() {
        int x = SECRET_X;
        for (int dx = -1; dx <= 1; dx++)
            for (int y = F + 1; y <= F + 3; y++) {
                set(x + dx, y, SECRET_Z1, "minecraft:bookshelf");
                set(x + dx, y, SECRET_Z2, "minecraft:bookshelf");
            }
        for (int z = SECRET_Z1 + 1; z < SECRET_Z2; z++) {
            set(x, F, z, PB);
            set(x, F + 1, z, AIR);
            set(x, F + 2, z, z == (SECRET_Z1 + SECRET_Z2) / 2 ? "minecraft:light[level=9]" : AIR);
            set(x, F + 3, z, PB);
            for (int sx : new int[]{x - 1, x + 1})
                for (int y = F + 1; y <= F + 2; y++) set(sx, y, z, PB);
        }
    }

    private void portal() {
        for (int x = -2; x <= 2; x++)
            for (int z = 30; z <= 33; z++)
                for (int y = F + 1; y <= F + 4; y++) set(x, y, z, AIR);
        for (int x = -1; x <= 1; x++) set(x, F + 5, 31, AIR);
        for (int x = -2; x <= 2; x++) for (int z = 31; z <= 33; z++) set(x, F, z, z == 31 || Math.abs(x) == 2 ? GOLD : PB);
    }
}
