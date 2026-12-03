package fr.eemicraft.studio;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Objets du studio (sans Bukkit) : PC, écrans, chaises, baies, boîtes de jeux, néons, paquets de code… décrits comme
 * les manèges de la fête ({@link Ride}) : en jeu, chaque objet est un ItemDisplay du pack StudioPack (modèle 3D),
 * ou, sans le pack, un BlockDisplay de repli. Les chaises portent des places (employés assis).
 *
 * <p>Repère local du lot (u, y, v), y absolu ; un objet est posé sur le sol en y0 : pivot = y0 + échelle / 2.
 */
public final class Props {
    private Props() {
    }

    static final int F = Geo.FLOOR;
    static final int CYAN = 0x35E0FF, PINK = 0xFF3FD0, GREEN = 0x7DFF6A, YELLOW = 0xFFD23F, PURPLE = 0x8A5CFF, ORANGE = 0xFF8A2A;
    static final int[] NEON = {CYAN, PINK, GREEN, YELLOW, PURPLE};
    /** Couleurs des chaises (une par îlot). */
    static final int[] CHAIRS = {0xE0303A, 0x2B6BFF, 0x7DFF6A, 0xFFD23F, 0xFF3FD0, 0x35E0FF, 0xFF8A2A, 0x8A5CFF, 0xF2F3F5};

    /** Image des écrans de chaque poste. */
    static final Map<String, String> SCREENS = Map.of("stagiaire", "ecran_code", "junior", "ecran_code", "integrateur", "ecran_code",
            "designer", "ecran_anim", "gameplay", "ecran_code", "graphiste", "ecran_art", "anim3d", "ecran_3d", "reseau", "ecran_reseau",
            "ia", "ecran_code");

    /** Place d'un employé : poste, numéro du bureau dans l'îlot, et regard (yaw local). */
    public record SeatTag(String poste, int index, double yaw) {
    }

    /** Poste d'Anass (son premier bureau a l'écran de ChatGPT). */
    public static final String ANASS_POSTE = "ia";

    /** Objet simple : modèle (lumineux ou non) + bloc de repli sans le pack. */
    static Ride.Part obj(Ride r, String name, double u, double y0, double v, double yaw, double scale, String model, int tint, boolean glow,
                         String fallback, double sx, double sy, double sz) {
        Ride.Part p = r.part(name, u, y0 + scale / 2, v, Ride.Axis.Y, Ride.fixed());
        if (glow) p.modelGlow(0, 0, 0, scale, yaw, model, tint);
        else p.model(0, 0, 0, scale, yaw, model, tint);
        if (fallback != null) {
            p.blocksOnly().cube(0, -scale / 2 + sy / 2, 0, sx, sy, sz, yaw, fallback);
            p.always();
        }
        return p;
    }

    /** Points du trajet des paquets de code (fermé : le retour passe sous le sol, invisible). */
    static double[][] flowPath() {
        List<double[]> l = new ArrayList<>();
        double yc = F + 6.2;
        for (double[] p : Defs.FLOW) l.add(new double[]{p[0], yc, p[1]});
        // de la porte du hall jusqu'à l'écran de la borne de vente, puis sous le sol jusqu'au départ
        double[] last = l.remove(l.size() - 1);
        l.add(new double[]{last[0], F + 3.2, Defs.BAT[1] - 2.0});
        l.add(new double[]{Defs.COLLECTOR[0] - 0.4, F + 2.4, Defs.COLLECTOR[1] + 0.5});
        l.add(new double[]{Defs.COLLECTOR[0] - 0.4, F + 0.4, Defs.COLLECTOR[1] + 0.5});
        l.add(new double[]{Defs.FLOW[0][0], F + 0.4, Defs.COLLECTOR[1] + 0.5});
        l.add(new double[]{Defs.FLOW[0][0], F + 0.4, Defs.FLOW[0][1]});
        return l.toArray(new double[0][]);
    }

    /** Durée d'un tour complet des paquets (s) : 2,5 blocs/s. */
    static double flowPeriod() {
        double[][] p = flowPath();
        double d = 0;
        for (int i = 0; i < p.length; i++) {
            double[] a = p[i], b = p[(i + 1) % p.length];
            d += Math.sqrt(Ride.sq(b[0] - a[0]) + Ride.sq(b[1] - a[1]) + Ride.sq(b[2] - a[2]));
        }
        return d / 2.5;
    }

    /**
     * Objets du studio pour un état donné.
     *
     * @param games    couleurs (0xRRGGBB) des jeux sortis, du plus ancien au plus récent (mur des jeux du hall)
     * @param rebirths nombre de jeux sortis (le canapé du plateau se tache après le premier)
     */
    public static List<Ride> rides(Set<String> b, List<Integer> games, int rebirths) {
        // Part.tag : SeatTag (place d'un employé), "frigo", "canape", "ecran_anass" (objets cachés)
        List<Ride> out = new ArrayList<>();
        Ride r = new Ride("studio");
        out.add(r);
        boolean bat = b.contains("batiment");

        // borne de vente (toujours là : donnée avec le parvis)
        int[] c = Defs.COLLECTOR;
        obj(r, "borne", c[0] - 0.5, F + 1, c[1] + 0.5, -90, 1, "borne", -1, true, "minecraft:black_concrete", 0.5, 1.7, 0.5);

        // postes de travail (îlots)
        int k = 0;
        for (Defs.Desk d : Defs.DESKS) {
            if (!b.contains(d.purchase())) continue;
            int chair = CHAIRS[k++ % CHAIRS.length];
            if (d.seats() == 1) {
                desk(r, d.purchase(), 0, d.u(), d.v() + 0.5, 0, chair, b);
            } else {
                desk(r, d.purchase(), 0, d.u() - 1, d.v() - 0.5, 180, chair, b);
                desk(r, d.purchase(), 1, d.u() + 1, d.v() - 0.5, 180, chair, b);
                desk(r, d.purchase(), 2, d.u() - 1, d.v() + 0.5, 0, chair, b);
                desk(r, d.purchase(), 3, d.u() + 1, d.v() + 0.5, 0, chair, b);
            }
        }

        if (b.contains("qa")) {
            for (int i = 0; i < 3; i++) {
                double u = 34.5 + i * 4;
                obj(r, "tele" + i, u, F + 1.6, 9.6, 0, 1, "tele", NEON[i], true, "minecraft:black_concrete", 1.9, 1.1, 0.15);
                for (int j = 0; j < 2; j++) {
                    Ride.Part p = obj(r, "pouf" + i + j, u - 0.6 + j * 1.2, F + 1, 12.5, 180, 0.8, "pouf", NEON[(i + j + 1) % 5], false,
                            "minecraft:purple_wool", 0.7, 0.45, 0.7);
                    p.seat(0, 0.12, 0);
                    p.tag = new SeatTag("qa", i * 2 + j, 180);
                }
                obj(r, "manette" + i, u, F + 1.0, 11.3, 0, 0.5, "manette", NEON[(i + 2) % 5], false, null, 0, 0, 0);
            }
            obj(r, "vr", 43.5, F + 1, 14.2, 180, 0.6, "casque_vr", -1, false, null, 0, 0, 0);
        }
        if (b.contains("cafe")) obj(r, "cafe", 28.5, F + 2, 32.5, 180, 0.8, "cafe", -1, false, "minecraft:gray_concrete", 0.6, 0.8, 0.5);
        if (b.contains("detente")) {
            obj(r, "babyfoot", 18.5, F + 1, 31.5, 0, 1, "babyfoot", -1, false, "minecraft:green_concrete", 1.8, 0.9, 0.9);
            obj(r, "arcade", 24.5, F + 1, 32.5, 180, 1, "arcade", PURPLE, false, "minecraft:purple_concrete", 0.8, 1.9, 0.8);
            Ride.Part fr = obj(r, "frigo", 26.5, F + 1, 32.5, 180, 1, "frigo", -1, false, "minecraft:white_concrete", 0.9, 1.9, 0.85);
            fr.tag = "frigo";
            for (int i = 0; i < 3; i++) obj(r, "poufd" + i, 21.5 + i, F + 1, 30.5 + (i % 2), 0, 0.8, "pouf", NEON[i], false,
                    "minecraft:pink_wool", 0.7, 0.45, 0.7);
        }
        if (b.contains("plantes") && bat) {
            double[][] pots = {{4.5, 31.5}, {29.5, 19.5}, {16.5, 10.5}, {29.5, 26.5}, {13.5, 32.5}};
            for (int i = 0; i < pots.length; i++) obj(r, "plante" + i, pots[i][0], F + 1, pots[i][1], i * 37, 1, "plante", -1, false,
                    "minecraft:moss_block", 0.6, 1.1, 0.6);
        }
        if (b.contains("build")) {
            racks(r, 33, 38, CYAN);
            for (int i = 0; i < 3; i++) {
                double u = 37 + i * 3;
                obj(r, "ventilation" + i, u, Defs.CEIL + 1, 29, 0, 2, "ventilation", -1, false, "minecraft:light_gray_concrete", 2, 1.25, 2);
                // pales posées sur le caisson (haut du caisson : CEIL + 2,25 ; le bas du modèle est à -0,85 du pivot)
                Ride.Part pa = r.part("pales" + i, u, Defs.CEIL + 3.1, 29, Ride.Axis.Y, Ride.spin(1.2 + i * 0.15));
                pa.model(0, 0, 0, 1.7, 0, "pales", -1);
                pa.blocksOnly().cube(0, -0.8, 0, 1.5, 0.08, 0.2, "minecraft:gray_concrete");
                pa.always();
            }
        }
        if (b.contains("rendu")) racks(r, 40, 43, PINK);
        if (b.contains("son")) {
            obj(r, "console", 19, F + 1, 42.3, 0, 1, "bureau", -1, false, "minecraft:black_concrete", 1.9, 0.8, 0.9);
            obj(r, "ecran_son", 19, F + 1.8, 42.6, 180, 0.6, "ecran_son", -1, true, null, 0, 0, 0);
            obj(r, "micro", 20.3, F + 1.8, 42.0, 180, 0.6, "micro", -1, false, null, 0, 0, 0);
            Ride.Part ch = obj(r, "chaise_son", 19, F + 1, 41.0, 0, 0.9, "chaise", 0x222222, false, "minecraft:black_concrete", 0.6, 0.5, 0.6);
            ch.seat(0, 0, 0);
            ch.tag = new SeatTag("son", 0, 180);
        }
        if (b.contains("packaging")) {
            for (int i = 0; i < 5; i++) {
                obj(r, "boite_a" + i, 26.5 + i, F + 2, 11.5, 180, 0.7, "boite_jeu", NEON[i], false, "minecraft:cyan_concrete", 0.5, 0.6, 0.2);
                obj(r, "boite_b" + i, 26.5 + i, F + 2, 13.5, 180, 0.7, "boite_jeu", NEON[(i + 2) % 5], false, "minecraft:pink_concrete", 0.5, 0.6, 0.2);
            }
        }
        // mur des jeux sortis : une boîte par jeu (12 au plus, les plus récents)
        if (bat) {
            int from = Math.max(0, games.size() - 12);
            for (int i = from; i < games.size(); i++) {
                int j = i - from;
                obj(r, "jeu" + i, 15.5 + (j % 6), F + 3 + (j / 6) * 2, 15.5, 180, 0.9, "boite_jeu", games.get(i), false,
                        "minecraft:yellow_concrete", 0.6, 0.8, 0.2);
            }
        }
        if (b.contains("mocap")) {
            double[][] cams = {{4.5, 36.5, 45}, {14.5, 36.5, -45}, {4.5, 44.5, 135}, {14.5, 44.5, -135}};
            for (int i = 0; i < cams.length; i++) obj(r, "cam" + i, cams[i][0], F + 6, cams[i][1], cams[i][2], 0.8, "camera_mocap", -1, true,
                    "minecraft:black_concrete", 0.4, 0.4, 0.4);
        }
        if (b.contains("stream")) {
            Ride.Part cn = obj(r, "canape", 27, F + 1.5, 42, 180, 1, rebirths >= 1 ? "canape_tache" : "canape", PURPLE, false,
                    "minecraft:purple_wool", 2.9, 0.6, 0.9);
            cn.seat(0, 0.0, 0);
            cn.tag = "canape";
            obj(r, "cam_stream", 27, F + 1.5, 38.5, 0, 1.2, "camera_stream", -1, false, "minecraft:black_concrete", 0.4, 1.6, 0.4);
            obj(r, "ring1", 24.5, F + 1.5, 39, 0, 1, "ring_light", -1, true, "minecraft:white_concrete", 0.2, 1.8, 0.2);
            obj(r, "ring2", 29.5, F + 1.5, 39, 0, 1, "ring_light", -1, true, "minecraft:white_concrete", 0.2, 1.8, 0.2);
            obj(r, "projo", 23.8, F + 1.5, 44, 150, 0.8, "projecteur", PINK, true, null, 0, 0, 0);
        }
        if (b.contains("cinematiques")) {
            obj(r, "ecran_cine", 38.5, F + 1.6, 44.4, 180, 5, "tele", CYAN, true, "minecraft:light_blue_concrete", 9.6, 5.2, 0.2);
        }
        if (b.contains("aaa")) {
            for (int i = 0; i < 3; i++) desk(r, "aaa", i, 24.5 + i * 2.5, 22.5, 180, 0xF2F3F5, b);
            obj(r, "mur_aaa", 26.5, F + 2.6, 18.3, 0, 3.6, "tele", PINK, true, "minecraft:magenta_concrete", 6.8, 3.8, 0.15);
        }
        if (b.contains("enseigne")) {
            int y0 = Defs.CEIL + 2;
            String[] art = Draw.ENSEIGNE;
            for (int row = 0; row < art.length; row++)
                for (int col = 0; col < art[row].length(); col++) {
                    char ch = art[row].charAt(col);
                    if (ch == '.') continue;
                    obj(r, "enseigne" + row + "_" + col, 15.5 + col, y0 + art.length - 1 - row, Defs.BAT[1] + 1.85, 0, 1, "pixel",
                            ch == 'X' ? PINK : CYAN, true, ch == 'X' ? "minecraft:pearlescent_froglight[axis=y]" : "minecraft:sea_lantern", 1, 1, 0.25);
                }
        }
        if (b.contains("marketing")) {
            for (int u = 29; u <= 40; u++)
                for (int y = F + 3; y <= F + 6; y++) {
                    int col = Integer.parseInt(Draw.hex(Draw.cover(u - 29, y - F - 3)).substring(1), 16);
                    obj(r, "pub" + u + "_" + y, u + 0.5, y, Defs.BAT[1] - 1.15, 0, 1, "pixel", col, true, Draw.cover(u - 29, y - F - 3), 1, 1, 0.25);
                }
        }
        if (b.contains("neons") && bat) {
            for (int u = Defs.BAT[0]; u <= Defs.BAT[2]; u++) {
                obj(r, "neon_f" + u, u + 0.5, F + 6.3, Defs.BAT[1] - 0.15, 0, 1, "neon", PINK, true, null, 0, 0, 0);
            }
        }
        // paquets de code : glissent des postes jusqu'à la borne (affichage seulement ; le revenu est calculé)
        if (bat) {
            double[][] path = flowPath();
            double period = flowPeriod();
            int n = 14;
            for (int i = 0; i < n; i++) {
                Ride.Part p = r.part("paquet" + i, path[0][0], path[0][1], path[0][2], Ride.Axis.Y,
                        Ride.shifted(Ride.path(path, period, path[0][0], path[0][1], path[0][2]), i * period / n));
                p.modelGlow(0, 0, 0, 0.45, 0, "paquet_code", i % 2 == 0 ? CYAN : GREEN);
                p.blocksOnly().cube(0, 0, 0, 0.35, 0.35, 0.35, "minecraft:sea_lantern");
                p.always();
            }
        }
        return out;
    }


    /**
     * Un bureau : plateau, écran, clavier, tour, chaise avec une place. yaw 0 = l'écran regarde +v (l'employé est
     * assis du côté +v, tourné vers -v) ; yaw 180 = l'inverse.
     */
    static void desk(Ride r, String poste, int index, double u, double v, double yaw, int chair, Set<String> b) {
        double s = yaw == 0 ? 1 : -1; // sens vers l'employé
        String screen = poste.equals(ANASS_POSTE) && index == 0 ? "ecran_chat" : SCREENS.getOrDefault(poste, "ecran_code");
        int pcs = (b.contains("pc1") ? 1 : 0) + (b.contains("pc2") ? 1 : 0) + (b.contains("pc3") ? 1 : 0);
        String nm = poste + index;
        obj(r, "bureau_" + nm, u, F + 1, v, yaw, 0.8, "bureau", -1, false, "minecraft:smooth_quartz", 1.6, 0.8, 0.8);
        Ride.Part ec = obj(r, "ecran_" + nm, u, F + 1.8, v - s * 0.2, yaw, 0.65, screen, -1, true, "minecraft:light_blue_concrete", 0.9, 0.55, 0.06);
        if (screen.equals("ecran_chat")) ec.tag = "ecran_anass";
        obj(r, "clavier_" + nm, u, F + 1.8, v + s * 0.15, yaw, 0.6, "clavier", -1, false, null, 0, 0, 0);
        obj(r, "pc_" + nm, u + 0.75, F + 1, v - s * 0.1, yaw, 0.55, pcs == 0 ? "pc_tour" : "pc_rgb", NEON[(index + pcs) % 5], pcs > 0,
                "minecraft:black_concrete", 0.3, 0.5, 0.4);
        Ride.Part ch = obj(r, "chaise_" + nm, u, F + 1, v + s * 0.95, yaw + 180, 0.9, "chaise", chair, false, "minecraft:black_wool", 0.6, 0.5, 0.6);
        ch.seat(0, 0, 0);
        ch.tag = new SeatTag(poste, index, yaw + 180);
    }

    static void racks(Ride r, int u1, int u2, int led) {
        for (int v = 20; v <= 31; v += 3)
            for (int u = u1; u <= u2; u++)
                obj(r, "baie" + u + "_" + v, u + 0.5, F + 1, v + 0.5, 0, 1.25, "baie", led, true, "minecraft:polished_blackstone", 0.9, 2.4, 0.9);
    }

    /** Point (u, y, v) au-dessus de chaque poste : « +pixels » à chaque cycle. */
    public static double[] popup(String poste) {
        for (Defs.Desk d : Defs.DESKS) if (d.purchase().equals(poste)) return new double[]{d.u() + 0.5, F + 4.2, d.v() + 0.5};
        return switch (poste) {
            case "son" -> new double[]{19.5, F + 5, 40.5};
            case "mocap" -> new double[]{9.5, F + 6, 40.5};
            case "stream" -> new double[]{27.5, F + 6, 41.5};
            case "rendu" -> new double[]{41.5, F + 5, 25.5};
            case "aaa" -> new double[]{27, F + 6, 22.5};
            case "cinematiques" -> new double[]{38.5, F + 7.2, 40.5};
            default -> null;
        };
    }
}
