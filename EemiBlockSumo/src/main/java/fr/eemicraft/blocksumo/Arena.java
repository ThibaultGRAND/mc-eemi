package fr.eemicraft.blocksumo;

import fr.eemicraft.blocksumo.build.Connect;
import fr.eemicraft.blocksumo.build.Mat;
import fr.eemicraft.blocksumo.build.Noise;
import fr.eemicraft.blocksumo.build.Palette;
import fr.eemicraft.blocksumo.build.Sdf;
import fr.eemicraft.blocksumo.build.Sink;
import java.util.ArrayList;
import java.util.List;

/**
 * « L'Augure » : arene de Block Sumo dans l'esprit des sanctuaires celestes (map originale, pas une copie).
 * Centre (0, FLOOR, 0), aucun acces au monde (tout passe par un Sink).
 * <ul>
 * <li>disque central violet (rayon 5,5, sol en y FLOOR) avec LE bloc d'or au centre (bonus, victoire « roi de l'or ») ;</li>
 * <li>8 anneaux de couleur (orange, jaune, rose) a 11 blocs du centre, sols alternes FLOOR / FLOOR+1, trou central
 * (fosse vitree de 2), poses sur des socles de verre teinte ; 1 a 2 blocs de vide entre eux : il faut poser de la laine ;</li>
 * <li>8 menhirs de terre cuite a 18,5 blocs (avant-postes, jouables) ;</li>
 * <li>decor hors d'atteinte : lames d'obsidienne en triples barres, medaillons de verre violet, losanges flottants ;</li>
 * <li>salle d'attente ronde en y WY, plancher vitre au-dessus de l'arene.</li>
 * </ul>
 */
public final class Arena {
    public static final int VERSION = 2;
    public static final String NAME = "L'Augure";
    public static final int FLOOR = 100;
    public static final int WY = FLOOR + 34;
    /** Rayon jouable de depart (le retrecissement part de la). */
    public static final int PLAY_R = 21;
    /** Boite de decor (pour la pose et le nettoyage). */
    public static final int DECOR = 44;
    public static final int Y_MIN = FLOOR - 26;
    public static final int Y_MAX = WY + 6;

    public static final double CENTER_R = 5.5;
    public static final double RING_DIST = 11;
    public static final double RING_OUT = 3.6;
    public static final double RING_IN = 1.6;
    public static final double MENHIR_DIST = 18.5;

    static final String[][] RING_COLORS = {
        {"minecraft:orange_concrete", "minecraft:orange_terracotta", "minecraft:orange_stained_glass", "minecraft:orange_glazed_terracotta"},
        {"minecraft:yellow_concrete", "minecraft:yellow_terracotta", "minecraft:yellow_stained_glass", "minecraft:yellow_glazed_terracotta"},
        {"minecraft:pink_terracotta", "minecraft:magenta_terracotta", "minecraft:pink_stained_glass", "minecraft:pink_glazed_terracotta"},
    };

    private Arena() {
    }

    static double ringAngle(int i) {
        return Math.PI / 8 + i * Math.PI / 4;
    }

    public static double ringX(int i) {
        return Math.cos(ringAngle(i)) * RING_DIST;
    }

    public static double ringZ(int i) {
        return Math.sin(ringAngle(i)) * RING_DIST;
    }

    /** Hauteur du sol de l'anneau i (y du bloc de surface). */
    public static int ringTop(int i) {
        return FLOOR + (i % 2);
    }

    /** Points de depart : 2 par anneau (sur le rebord, de part et d'autre du trou), soit 16. Chaque entree : x, y du sol, z. */
    public static List<int[]> starts() {
        List<int[]> out = new ArrayList<>();
        for (int k = 0; k < 2; k++) {
            for (int i = 0; i < 8; i++) {
                double a = ringAngle(i) + Math.PI / 2;
                double s = k == 0 ? 2.5 : -2.5;
                double tx = ringX(i) + Math.cos(a) * s;
                double tz = ringZ(i) + Math.sin(a) * s;
                // case du rebord (centre de case entre le trou et les crans) la plus proche du point vise
                int[] best = null;
                double bd = 1e9;
                for (int x = (int) Math.floor(tx) - 2; x <= (int) Math.floor(tx) + 2; x++) {
                    for (int z = (int) Math.floor(tz) - 2; z <= (int) Math.floor(tz) + 2; z++) {
                        double d = Math.hypot(x + 0.5 - ringX(i), z + 0.5 - ringZ(i));
                        double e = Math.hypot(x + 0.5 - tx, z + 0.5 - tz);
                        if (d >= RING_IN + 0.3 && d <= RING_OUT - 1.0 && e < bd) {
                            bd = e;
                            best = new int[]{x, ringTop(i), z};
                        }
                    }
                }
                out.add(best);
            }
        }
        return out;
    }

    public static void build(Sink s) {
        Noise n = new Noise(4729L);
        center(s, n);
        for (int i = 0; i < 8; i++) {
            ring(s, n, i);
        }
        for (int i = 0; i < 8; i++) {
            menhir(s, n, i);
        }
        for (int i = 0; i < 8; i++) {
            blades(s, n, i);
            medallion(s, n, i);
        }
        for (int i = 0; i < 4; i++) {
            lozenge(s, i);
        }
        waitingRoom(s);
        Connect.fix(s, -10, WY - 2, -10, 10, WY + 4, 10);
    }

    // ------------------------------------------------------------ disque central

    static void center(Sink s, Noise n) {
        Palette rim = Palette.of(51, "minecraft:purpur_block", 60, "minecraft:purple_terracotta", 25, "minecraft:purpur_pillar[axis=y]", 15).period(4).amp(0.25);
        int R = (int) Math.ceil(CENTER_R);
        for (int x = -R; x <= R; x++) {
            for (int z = -R; z <= R; z++) {
                double d = Math.hypot(x, z);
                if (d > CENTER_R) {
                    continue;
                }
                String top;
                int ax = Math.abs(x);
                int az = Math.abs(z);
                if (x == 0 && z == 0) {
                    top = "minecraft:gold_block";
                } else if (d <= 1.5) {
                    top = "minecraft:yellow_glazed_terracotta";
                } else if ((ax == 0 || az == 0) && d <= 3.6) {
                    top = "minecraft:orange_concrete"; // etoile a 4 branches
                } else if (ax == az && d <= 3.0) {
                    top = "minecraft:yellow_terracotta";
                } else if (d <= 3.6) {
                    top = "minecraft:purpur_block";
                } else if (d <= 4.5) {
                    top = "minecraft:amethyst_block";
                } else {
                    top = rim.at(x, FLOOR, z);
                }
                s.set(x, FLOOR, z, top);
                s.set(x, FLOOR - 1, z, d > 4.6 ? "minecraft:purple_terracotta" : "minecraft:purpur_block");
                // dents du rebord : 8 crans d'un bloc (couverts), jamais devant les branches de l'etoile
                if (d > 4.6) {
                    double a = Math.atan2(z, x);
                    double ph = Math.floorMod((int) Math.round(a / (Math.PI / 8)), 2);
                    if (ph == 1 && ax != az && ax != 0 && az != 0 && n.uniform2(x * 3.1, z * 3.1) > 0.35) {
                        s.set(x, FLOOR + 1, z, "minecraft:purpur_slab[type=bottom]");
                    }
                }
            }
        }
        // cone renverse sous le disque : purpur et amethyste, veines d'obsidienne pleureuse
        Noise vn = n.derive(3);
        Mat core = (x, y, z) -> {
            double v = vn.noise3(x / 4.0, y / 5.0, z / 4.0);
            if (v > 0.55) {
                return "minecraft:crying_obsidian";
            }
            if (v > 0.2) {
                return "minecraft:amethyst_block";
            }
            return y > FLOOR - 6 ? "minecraft:purpur_block" : "minecraft:obsidian";
        };
        Sdf.cone(0, 0, FLOOR - 2, -16, CENTER_R - 0.3, 0.8).deform(n.derive(5), 1.0, 5)
                .intersect(Sdf.box(-6, FLOOR - 22, -6, 6, FLOOR - 2, 6)).fill(s, core);
        // cristaux pendants sous le cone
        for (int i = 0; i < 9; i++) {
            double a = i * 2.39996;
            double r = 1 + (i % 4);
            int cx = (int) Math.round(Math.cos(a) * r);
            int cz = (int) Math.round(Math.sin(a) * r);
            int low = lowestSolid(s, cx, cz, FLOOR - 2, FLOOR - 24);
            if (low != Integer.MIN_VALUE && s.isAir(cx, low - 1, cz)) {
                s.set(cx, low - 1, cz, "minecraft:amethyst_cluster[facing=down]");
            }
        }
        // lanternes sous le debord du disque
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4 + 0.2;
            int x = (int) Math.round(Math.cos(a) * 4.6);
            int z = (int) Math.round(Math.sin(a) * 4.6);
            if (!s.isAir(x, FLOOR - 1, z) && s.isAir(x, FLOOR - 2, z) && s.isAir(x, FLOOR - 3, z)) {
                s.set(x, FLOOR - 2, z, "minecraft:iron_chain[axis=y]");
                s.set(x, FLOOR - 3, z, "minecraft:soul_lantern[hanging=true]");
            }
        }
    }

    static int lowestSolid(Sink s, int x, int z, int yTop, int yBot) {
        int found = Integer.MIN_VALUE;
        for (int y = yTop; y >= yBot; y--) {
            if (!s.isAir(x, y, z)) {
                found = y;
            } else if (found != Integer.MIN_VALUE) {
                break;
            }
        }
        return found;
    }

    // ------------------------------------------------------------ anneaux

    static void ring(Sink s, Noise n, int i) {
        String[] c = RING_COLORS[i % 3];
        double cx = ringX(i);
        double cz = ringZ(i);
        int top = ringTop(i);
        Palette surf = Palette.of(100 + i, c[0], 70, c[1], 22, c[3], 8).period(5).amp(0.3);
        int R = (int) Math.ceil(RING_OUT) + 1;
        int bx = (int) Math.floor(cx);
        int bz = (int) Math.floor(cz);
        for (int x = bx - R; x <= bx + R; x++) {
            for (int z = bz - R; z <= bz + R; z++) {
                double d = Math.hypot(x + 0.5 - cx, z + 0.5 - cz);
                if (d > RING_OUT) {
                    continue;
                }
                if (d < RING_IN) {
                    // fosse : verre teinte 2 plus bas, lanterne de mer dessous
                    s.set(x, top - 2, z, c[2]);
                    s.set(x, top - 3, z, "minecraft:sea_lantern");
                    continue;
                }
                s.set(x, top, z, surf.at(x, top, z));
                s.set(x, top - 1, z, c[1]);
                // crans du rebord exterieur (3 par anneau, decales d'un anneau a l'autre)
                if (d > RING_OUT - 0.9) {
                    double a = Math.atan2(z + 0.5 - cz, x + 0.5 - cx) + i * 0.7;
                    double m = Math.floorMod((int) Math.floor(a / (2 * Math.PI / 3) * 4), 4);
                    if (m == 0 && n.uniform2(x * 2.3, z * 2.3) > 0.25) {
                        s.set(x, top + 1, z, c[1]);
                    }
                }
            }
        }
        // socle de verre sous l'anneau (cylindre creux), qui s'effile vers le bas
        for (int y = top - 2; y >= FLOOR - 7; y--) {
            double ro = RING_OUT - 0.6 - (top - 2 - y) * 0.35;
            if (ro < 0.8) {
                break;
            }
            for (int x = bx - R; x <= bx + R; x++) {
                for (int z = bz - R; z <= bz + R; z++) {
                    double d = Math.hypot(x + 0.5 - cx, z + 0.5 - cz);
                    if (d <= ro && d > ro - 1.2 && s.isAir(x, y, z)) {
                        s.set(x, y, z, c[2]);
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------ menhirs (avant-postes)

    static void menhir(Sink s, Noise n, int i) {
        double a = i * Math.PI / 4;
        double cx = Math.cos(a) * MENHIR_DIST;
        double cz = Math.sin(a) * MENHIR_DIST;
        boolean red = i % 2 == 0;
        String body = red ? "minecraft:red_terracotta" : "minecraft:purple_terracotta";
        String trim = red ? "minecraft:pink_terracotta" : "minecraft:magenta_terracotta";
        int bx = (int) Math.floor(cx);
        int bz = (int) Math.floor(cz);
        // socle : ellipse de 2,4 x 1,5 orientee le long du cercle
        double tx = -Math.sin(a);
        double tz = Math.cos(a);
        int hBase = 2 + (i % 3);
        for (int x = bx - 4; x <= bx + 4; x++) {
            for (int z = bz - 4; z <= bz + 4; z++) {
                double dx = x + 0.5 - cx;
                double dz = z + 0.5 - cz;
                double u = dx * tx + dz * tz; // tangentiel
                double v = dx * Math.cos(a) + dz * Math.sin(a); // radial
                double e = (u * u) / (2.6 * 2.6) + (v * v) / (1.6 * 1.6);
                if (e > 1) {
                    continue;
                }
                int hgt = hBase + (Math.abs(u) < 0.9 ? 3 : (Math.abs(u) < 1.8 ? 1 : 0));
                for (int y = FLOOR - 2; y <= FLOOR + hgt - 1; y++) {
                    boolean band = y == FLOOR + hBase - 1;
                    s.set(x, y, z, band ? trim : body);
                }
                // encoche verticale cote centre, comme une fente
                if (Math.abs(u) < 0.5 && v < -0.6) {
                    s.set(x, FLOOR + hgt - 1, z, "minecraft:air");
                }
            }
        }
        // pointe sous le socle
        Sdf.cone(cx, cz, FLOOR - 2, -6, 1.6, 0.4).deform(n.derive(40 + i), 0.6, 3).fill(s, Mat.of(body));
    }

    // ------------------------------------------------------------ decor lointain

    /** Triple lame d'obsidienne verticale, derriere l'anneau i, legerement penchee vers l'exterieur. */
    static void blades(Sink s, Noise n, int i) {
        double a = ringAngle(i);
        double ca = Math.cos(a);
        double sa = Math.sin(a);
        Noise gn = n.derive(70 + i);
        for (int b = -1; b <= 1; b++) {
            int y0 = FLOOR - 8 + Math.abs(b) * 3 + (i % 2) * 2;
            int y1 = FLOOR + 16 + (b == 0 ? 6 : 0) + (i % 3) * 3;
            for (int y = y0; y <= y1; y++) {
                double r = 31 + (y - FLOOR) * 0.12;
                double t = b * 2.0;
                int x = (int) Math.floor(ca * r - sa * t);
                int z = (int) Math.floor(sa * r + ca * t);
                // coupures franches (pointilles) : la lame se lit en segments
                if (Math.floorMod(y - y0 + b * 3 + i, 8) == 7) {
                    continue;
                }
                String m = gn.noise2(y / 5.0, b * 3.0 + 11) > 0.45 ? "minecraft:crying_obsidian" : "minecraft:obsidian";
                s.set(x, y, z, m);
                s.set(x + (Math.abs(ca) > Math.abs(sa) ? 0 : 1), y, z + (Math.abs(ca) > Math.abs(sa) ? 1 : 0), m);
            }
        }
    }

    /** Medaillon vertical (face au centre) entre deux lames : oeil de verre, couronne de purpur, pointilles d'obsidienne. */
    static void medallion(Sink s, Noise n, int i) {
        double a = i * Math.PI / 4;
        double ca = Math.cos(a);
        double sa = Math.sin(a);
        double r0 = 33;
        int yc = FLOOR + 9 + (i % 2) * 5;
        for (int u = -6; u <= 6; u++) {
            for (int v = -6; v <= 6; v++) {
                double d = Math.hypot(u, v);
                String m = null;
                if (d <= 1.2) {
                    m = "minecraft:amethyst_block";
                } else if (d <= 2.3) {
                    m = "minecraft:purple_stained_glass";
                } else if (d <= 3.3) {
                    m = "minecraft:purpur_block";
                } else if (d > 4.3 && d <= 5.4) {
                    double ang = Math.atan2(v, u);
                    int sector = Math.floorMod((int) Math.floor(ang / (Math.PI / 6)), 2);
                    m = sector == 0 ? "minecraft:obsidian" : null;
                }
                if (m == null) {
                    continue;
                }
                int x = (int) Math.floor(ca * r0 - sa * u);
                int z = (int) Math.floor(sa * r0 + ca * u);
                s.set(x, yc + v, z, m);
            }
        }
    }

    /** Grands losanges de verre violet flottants, tres loin (silhouette de fond). */
    static void lozenge(Sink s, int i) {
        double a = Math.PI / 2 * i + Math.PI / 4;
        double ca = Math.cos(a);
        double sa = Math.sin(a);
        double r0 = 40;
        int yc = FLOOR + 3 + (i % 2) * 8;
        for (int k = 0; k < 2; k++) {
            int size = 6 - k * 3;
            for (int u = -size; u <= size; u++) {
                int v = size - Math.abs(u);
                for (int sg = -1; sg <= 1; sg += 2) {
                    int x = (int) Math.floor(ca * r0 - sa * u);
                    int z = (int) Math.floor(sa * r0 + ca * u);
                    s.set(x, yc + sg * v, z, k == 0 ? "minecraft:purple_stained_glass" : "minecraft:magenta_stained_glass");
                }
            }
        }
    }

    // ------------------------------------------------------------ salle d'attente

    static void waitingRoom(Sink s) {
        int R = 7;
        for (int x = -R; x <= R; x++) {
            for (int z = -R; z <= R; z++) {
                double d = Math.hypot(x, z);
                if (d > R + 0.3) {
                    continue;
                }
                String fl;
                if (d <= 2.5) {
                    fl = "minecraft:glass"; // on voit l'arene en dessous
                } else if (d <= 3.5) {
                    fl = "minecraft:amethyst_block";
                } else if (d <= 5.5) {
                    fl = (Math.floorMod(x + z, 2) == 0) ? "minecraft:purpur_block" : "minecraft:purple_concrete";
                } else {
                    fl = "minecraft:polished_blackstone";
                }
                s.set(x, WY, z, fl);
                s.set(x, WY - 1, z, d > 6.3 ? "minecraft:obsidian" : "minecraft:purpur_block");
                if (d > 6.3) {
                    double ang = Math.atan2(z, x);
                    boolean post = Math.abs(Math.IEEEremainder(ang, Math.PI / 4)) < 0.12;
                    if (post) {
                        s.set(x, WY + 1, z, "minecraft:purpur_pillar[axis=y]");
                        s.set(x, WY + 2, z, "minecraft:purpur_pillar[axis=y]");
                        s.set(x, WY + 3, z, "minecraft:soul_lantern[hanging=false]");
                    } else {
                        s.set(x, WY + 1, z, "minecraft:purple_stained_glass_pane");
                        s.set(x, WY + 2, z, "minecraft:purple_stained_glass_pane");
                    }
                }
            }
        }
        // sous la salle : pointe d'obsidienne
        Sdf.cone(0, 0, WY - 2, -6, 6.5, 1).fill(s, (x, y, z) -> y > WY - 4 ? "minecraft:purpur_block" : "minecraft:obsidian");
        s.set(0, WY - 9, 0, "minecraft:amethyst_cluster[facing=down]");
        s.set(0, WY - 8, 0, "minecraft:amethyst_block");
    }
}
