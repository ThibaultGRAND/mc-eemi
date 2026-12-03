package fr.eemicraft.studio;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Modèles 3D du pack du studio (StudioPack, namespace {@code studio:}), décrits en boîtes (sans Bukkit) : la même
 * description sert à écrire le pack (outil-test GenPack) et aux aperçus hors serveur ({@link Ride#boxes}).
 *
 * <p>Unités du modèle : 16 = 1 bloc, centre (8, 8, 8) au point de l'ItemDisplay, avant de l'objet vers +z
 * (l'écran d'un moniteur regarde +z). Coordonnées entre -16 et 32. Un élément « teint » prend la couleur du composant
 * dyed_color de l'objet (une couleur par chaise, par boîte de jeu, par néon...).
 */
public final class Models {
    private Models() {
    }

    /** Élément : coins, couleur (0xRRGGBB), teint (dyed_color), rotation facultative (axe x/y/z, angle ±22,5/45, origine). */
    public record El(double x1, double y1, double z1, double x2, double y2, double z2, int color, boolean tint,
                     char axis, double angle, double ox, double oy, double oz) {
    }

    public static final Map<String, List<El>> MODELS = new LinkedHashMap<>();

    // palette « néon » du studio
    static final int BLACK = 0x17181C, DARK = 0x2A2D34, GREY = 0x6E7480, LIGHT = 0xC9CED6, WHITE = 0xF2F3F5,
            CYAN = 0x35E0FF, PINK = 0xFF3FD0, GREEN = 0x7DFF6A, YELLOW = 0xFFD23F, PURPLE = 0x8A5CFF, RED = 0xFF3B3B,
            ORANGE = 0xFF8A2A, BLUE = 0x2B6BFF, SCREEN = 0x0E1626, WOOD = 0x8A5A2B, SKIN = 0xE9B796, BROWN = 0x5A3216,
            LEAF = 0x3E8E3A, LEAF_D = 0x2A6A2A, POT = 0xE8E2D6, CREAM = 0xFFF3DE, FOX = 0xE8742A, FOX_D = 0xB8501A;

    private static El b(double x1, double y1, double z1, double x2, double y2, double z2, int c) {
        return new El(x1, y1, z1, x2, y2, z2, c, false, 'n', 0, 0, 0, 0);
    }

    private static El t(double x1, double y1, double z1, double x2, double y2, double z2) {
        return new El(x1, y1, z1, x2, y2, z2, 0xFFFFFF, true, 'n', 0, 0, 0, 0);
    }

    private static El r(El e, char axis, double angle, double ox, double oy, double oz) {
        return new El(e.x1(), e.y1(), e.z1(), e.x2(), e.y2(), e.z2(), e.color(), e.tint(), axis, angle, ox, oy, oz);
    }

    /** Moniteur 16:9 sur pied (dalle 14 x 8), image donnée par des bandes de couleur sur fond sombre. */
    private static List<El> monitor(int[][] img) {
        List<El> m = new ArrayList<>();
        m.add(b(4, 0, 5, 12, 0.6, 10, DARK));                       // pied
        m.add(b(7, 0.6, 6, 9, 5, 7, DARK));                          // colonne
        m.add(b(0.5, 4, 6.5, 15.5, 13.5, 8, BLACK));                 // dalle
        m.add(b(1.2, 4.7, 8, 14.8, 12.8, 8.15, SCREEN));             // écran
        for (int[] s : img) m.add(b(s[0] / 2.0 + 1.2, s[1] / 2.0 + 4.7, 8.15, s[2] / 2.0 + 1.2, s[3] / 2.0 + 4.7, 8.3, s[4]));
        return m;
    }

    static {
        // ---------------------------------------------------------------- écrans (6 images, demi-unités sur 27 x 16)
        MODELS.put("ecran_code", monitor(new int[][]{
                {1, 13, 9, 14, PINK}, {3, 11, 15, 12, CYAN}, {3, 9, 12, 10, GREEN}, {5, 7, 20, 8, CYAN}, {5, 5, 14, 6, YELLOW},
                {3, 3, 10, 4, CYAN}, {1, 1, 6, 2, PINK}, {22, 1, 26, 15, 0x1E2A40}}));
        MODELS.put("ecran_art", monitor(new int[][]{
                {0, 0, 27, 6, 0x2E7D32}, {0, 6, 27, 16, 0x4FA8FF}, {4, 6, 8, 11, ORANGE}, {5, 11, 7, 13, SKIN}, {18, 6, 26, 9, 0x8B5A2B},
                {20, 12, 24, 14, YELLOW}}));
        MODELS.put("ecran_3d", monitor(new int[][]{
                {9, 2, 18, 4, GREY}, {10, 4, 17, 11, LIGHT}, {11, 11, 16, 14, LIGHT}, {0, 0, 27, 1, PURPLE}, {0, 15, 27, 16, PURPLE},
                {1, 1, 2, 15, PURPLE}}));
        MODELS.put("ecran_anim", monitor(new int[][]{
                {1, 2, 26, 3, GREY}, {3, 2, 4, 5, YELLOW}, {8, 2, 9, 4, YELLOW}, {14, 2, 15, 6, YELLOW}, {20, 2, 21, 4, YELLOW},
                {6, 7, 10, 14, CYAN}, {16, 7, 20, 13, PINK}}));
        MODELS.put("ecran_son", monitor(new int[][]{
                {1, 7, 2, 9, GREEN}, {3, 5, 4, 11, GREEN}, {5, 3, 6, 13, YELLOW}, {7, 6, 8, 10, GREEN}, {9, 2, 10, 14, ORANGE},
                {11, 5, 12, 11, GREEN}, {13, 7, 14, 9, GREEN}, {15, 4, 16, 12, YELLOW}, {17, 6, 18, 10, GREEN}, {19, 3, 20, 13, RED},
                {21, 6, 22, 10, GREEN}, {23, 7, 24, 9, GREEN}}));
        MODELS.put("ecran_reseau", monitor(new int[][]{
                {3, 3, 6, 6, CYAN}, {20, 3, 23, 6, CYAN}, {12, 10, 15, 13, PINK}, {5, 5, 13, 6, GREY}, {14, 5, 21, 6, GREY},
                {13, 6, 14, 11, GREY}, {3, 11, 6, 14, GREEN}, {6, 11, 12, 12, GREY}}));
        MODELS.put("ecran_chat", monitor(new int[][]{
                {1, 13, 26, 15, 0x1E2A40}, {2, 10, 16, 12, 0x3A4A66}, {10, 6, 25, 9, 0x10A37F}, {2, 3, 18, 5, 0x3A4A66},
                {1, 0, 26, 2, LIGHT}, {23, 0, 25, 2, 0x10A37F}}));

        // ---------------------------------------------------------------- poste de travail
        List<El> tour = new ArrayList<>();                            // tour de PC grise
        tour.add(b(4, 0, 2, 12, 15, 14, DARK));
        tour.add(b(4.5, 1, 13.9, 11.5, 14, 14.1, BLACK));
        tour.add(b(7, 12, 14.05, 9, 13, 14.2, GREEN));                // voyant
        MODELS.put("pc_tour", tour);

        List<El> rgb = new ArrayList<>();                              // tour RGB vitrée (PC plus puissants)
        rgb.add(b(4, 0, 2, 12, 15, 14, BLACK));
        rgb.add(b(11.9, 1, 3, 12.1, 14, 13, 0x3A4A66));               // vitre latérale
        rgb.add(t(4.5, 1, 13.9, 11.5, 1.6, 14.1));                    // barres RGB
        rgb.add(t(4.5, 13.4, 13.9, 11.5, 14, 14.1));
        rgb.add(t(6, 4, 14.1, 10, 8, 14.2));                          // ventilateur avant
        rgb.add(t(11.95, 6, 5, 12.15, 10, 11));                       // carte graphique éclairée
        MODELS.put("pc_rgb", rgb);

        List<El> cl = new ArrayList<>();                               // clavier + souris
        cl.add(b(1, 0, 5, 12, 0.8, 9, BLACK));
        for (int k = 0; k < 5; k++) cl.add(b(1.5 + k * 2.1, 0.8, 5.5, 3.1 + k * 2.1, 1.1, 8.5, DARK));
        cl.add(b(13, 0, 6, 15, 1, 9, BLACK));
        cl.add(b(13.6, 1, 8, 14.4, 1.1, 8.6, CYAN));
        MODELS.put("clavier", cl);

        List<El> ch = new ArrayList<>();                               // chaise gamer (accents teints), assise vers +z
        ch.add(b(7, 0, 7, 9, 1, 9, BLACK));
        for (double[] c : new double[][]{{2, 7}, {12, 7}, {7, 2}, {7, 12}}) ch.add(b(c[0], 0, c[1], c[0] + 2, 0.8, c[1] + 2, DARK));
        ch.add(b(7.3, 1, 7.3, 8.7, 6, 8.7, GREY));                    // vérin
        ch.add(b(2, 6, 3, 14, 8, 14, BLACK));                         // assise
        ch.add(t(2.5, 8, 4, 13.5, 8.3, 13));                          // coussin teint
        ch.add(b(2, 8, 1, 14, 24, 3, BLACK));                         // dossier
        ch.add(t(5, 9, 3, 11, 23, 3.3));                              // bande teinte
        ch.add(b(4, 24, 1.5, 12, 27, 3, BLACK));                      // appui-tête
        ch.add(b(0.5, 11, 5, 2, 12, 12, DARK));                       // accoudoirs
        ch.add(b(14, 11, 5, 15.5, 12, 12, DARK));
        MODELS.put("chaise", ch);

        List<El> bu = new ArrayList<>();                               // bureau (2 x 1 blocs), plateau blanc, pieds noirs
        bu.add(b(-7.5, 14.5, 0.5, 23.5, 16, 15.5, WHITE));
        for (double x : new double[]{-7, 22}) bu.add(b(x, 0, 1, x + 1, 14.5, 15, BLACK));
        bu.add(b(-6, 6, 13, 22, 7, 14, BLACK));                        // traverse
        MODELS.put("bureau", bu);

        // ---------------------------------------------------------------- chaîne de production
        List<El> pq = new ArrayList<>();                               // paquet de code « </> » lumineux (teint)
        pq.add(t(4, 4, 4, 12, 12, 12));
        pq.add(b(5, 7, 12, 6, 9, 12.2, WHITE));                       // <
        pq.add(b(6, 6, 12, 7, 7, 12.2, WHITE));
        pq.add(b(6, 9, 12, 7, 10, 12.2, WHITE));
        pq.add(b(7.5, 5.5, 12, 8.5, 10.5, 12.2, WHITE));              // /
        pq.add(b(10, 7, 12, 11, 9, 12.2, WHITE));                     // >
        pq.add(b(9, 6, 12, 10, 7, 12.2, WHITE));
        pq.add(b(9, 9, 12, 10, 10, 12.2, WHITE));
        MODELS.put("paquet_code", pq);

        List<El> bj = new ArrayList<>();                               // boîte de jeu (jaquette teinte)
        bj.add(t(3, 0, 6.5, 13, 14, 9.5));
        bj.add(b(3, 0, 6.3, 13, 14, 6.5, WHITE));                     // dos
        bj.add(b(3.5, 10.5, 9.45, 12.5, 13.5, 9.6, WHITE));           // bandeau du titre
        bj.add(b(5, 3, 9.45, 11, 9, 9.6, 0x101010));                  // illustration
        bj.add(b(6.5, 4, 9.5, 9.5, 8, 9.65, YELLOW));
        bj.add(b(12.6, 0, 6.5, 13.05, 14, 9.5, BLACK));               // tranche
        MODELS.put("boite_jeu", bj);

        List<El> cart = new ArrayList<>();                             // cartouche
        cart.add(t(3, 0, 6, 13, 12, 10));
        cart.add(b(4, 4, 10, 12, 11, 10.2, WHITE));
        cart.add(b(4, 0, 6.2, 12, 1.5, 9.8, 0xC8A040));
        MODELS.put("cartouche", cart);

        List<El> bv = new ArrayList<>();                               // borne de vente : écran incliné sur pied
        bv.add(b(4, 0, 4, 12, 1, 12, BLACK));
        bv.add(b(6, 1, 6, 10, 18, 10, DARK));
        bv.add(r(b(1, 18, 4, 15, 28, 7, BLACK), 'x', -22.5, 8, 18, 6));
        bv.add(r(b(2, 19, 6.9, 14, 27, 7.2, CYAN), 'x', -22.5, 8, 18, 6));
        MODELS.put("borne", bv);

        // ---------------------------------------------------------------- serveurs
        List<El> ba = new ArrayList<>();                               // baie de serveur (1 x 2,5 blocs à l'échelle 1,25)
        ba.add(b(1, 0, 1, 15, 31, 15, BLACK));
        for (int k = 0; k < 9; k++) {
            ba.add(b(2, 2 + k * 3.2, 15, 14, 4.4 + k * 3.2, 15.2, DARK));
            ba.add(t(2.6 + (k * 5) % 9, 3 + k * 3.2, 15.2, 3.4 + (k * 5) % 9, 3.6 + k * 3.2, 15.3)); // LED teintes
            ba.add(b(11.5, 3 + k * 3.2, 15.2, 12.3, 3.6 + k * 3.2, 15.3, GREEN));
        }
        MODELS.put("baie", ba);

        List<El> ve = new ArrayList<>();                               // groupe de ventilation (caisson)
        ve.add(b(0, 0, 0, 16, 10, 16, 0x8A8F98));
        ve.add(b(1, 10, 1, 15, 10.5, 15, DARK));
        for (int k = 0; k < 4; k++) ve.add(b(1, 1 + k * 2.2, -0.1, 15, 1.8 + k * 2.2, 0.1, GREY));
        MODELS.put("ventilation", ve);

        List<El> pa = new ArrayList<>();                               // pales du ventilateur (tournent autour de Y)
        pa.add(b(7, 0, 7, 9, 1.2, 9, GREY));
        pa.add(r(b(1, 0.3, 7, 15, 0.9, 9, LIGHT), 'y', 22.5, 8, 0.6, 8));
        pa.add(r(b(7, 0.3, 1, 9, 0.9, 15, LIGHT), 'y', 22.5, 8, 0.6, 8));
        MODELS.put("pales", pa);

        // ---------------------------------------------------------------- tests et détente
        List<El> tv = new ArrayList<>();                               // télé murale (2 blocs)
        tv.add(b(-7, 0, 13, 23, 17, 15, BLACK));
        tv.add(t(-6, 1, 15, 22, 16, 15.1));                           // image teinte
        tv.add(b(-2, 3, 15.1, 4, 9, 15.2, WHITE));                    // personnage
        tv.add(b(10, 5, 15.1, 18, 7, 15.2, YELLOW));
        MODELS.put("tele", tv);

        List<El> ma = new ArrayList<>();                               // manette (teinte), posée à plat
        ma.add(t(3, 0, 6, 13, 2, 10));
        ma.add(t(2, 0, 4, 6, 2, 7));
        ma.add(t(10, 0, 4, 14, 2, 7));
        ma.add(b(4, 2, 7.5, 6, 2.4, 8.5, BLACK));                     // croix
        ma.add(b(4.5, 2, 7, 5.5, 2.4, 9, BLACK));
        ma.add(b(10, 2, 8, 11, 2.4, 9, RED));
        ma.add(b(11.5, 2, 7, 12.5, 2.4, 8, GREEN));
        MODELS.put("manette", ma);

        List<El> vr = new ArrayList<>();                               // casque VR
        vr.add(b(3, 3, 6, 13, 9, 11, WHITE));
        vr.add(b(3.5, 3.5, 10.9, 12.5, 8.5, 11.2, BLACK));
        vr.add(b(2, 5, 3, 3, 7, 10, DARK));
        vr.add(b(13, 5, 3, 14, 7, 10, DARK));
        vr.add(b(3, 5, 2, 13, 7, 3, DARK));
        MODELS.put("casque_vr", vr);

        List<El> bf = new ArrayList<>();                               // baby-foot (2 x 1)
        bf.add(b(-6, 9, 1, 22, 14, 15, WOOD));
        bf.add(b(-5, 13.9, 2, 21, 14.1, 14, 0x2E8B3A));               // terrain
        for (double x : new double[]{-6, 21}) for (double z : new double[]{2, 13}) bf.add(b(x, 0, z, x + 1, 9, z + 1, BLACK));
        for (int k = 0; k < 6; k++) {
            double x = -3 + k * 4.5;
            bf.add(b(x, 15, -2, x + 0.6, 15.6, 18, LIGHT));              // barres
            bf.add(b(x - 0.4, 13, 6.5, x + 1, 16, 9.5, k % 2 == 0 ? RED : BLUE)); // joueurs
        }
        MODELS.put("babyfoot", bf);

        List<El> ar = new ArrayList<>();                               // borne d'arcade (2 blocs de haut, caisse teinte)
        ar.add(t(2, 0, 2, 14, 30, 14));
        ar.add(b(2.5, 16, 13.5, 13.5, 26, 14.2, BLACK));              // écran
        ar.add(b(3.5, 17, 14.2, 12.5, 25, 14.3, 0x101830));
        ar.add(b(5, 19, 14.3, 7, 21, 14.4, YELLOW));                  // jeu
        ar.add(b(9, 22, 14.3, 11, 24, 14.4, PINK));
        ar.add(b(3, 26.5, 13.8, 13, 29, 14.2, CYAN));                 // fronton lumineux
        ar.add(b(2, 12, 14, 14, 15, 18, BLACK));                      // panneau de commande
        ar.add(b(4.5, 15, 15.5, 5.5, 17, 16.5, RED));                 // joystick
        ar.add(b(8, 15, 15.5, 9.5, 15.5, 17, YELLOW));
        ar.add(b(10.5, 15, 15.5, 12, 15.5, 17, GREEN));
        MODELS.put("arcade", ar);

        List<El> po = new ArrayList<>();                               // pouf (teint)
        po.add(t(2, 0, 2, 14, 7, 14));
        po.add(t(3, 7, 3, 13, 8.5, 13));
        MODELS.put("pouf", po);

        List<El> ca = new ArrayList<>();                               // machine à café
        ca.add(b(3, 0, 4, 13, 14, 12, DARK));
        ca.add(b(4, 4, 11.9, 12, 9, 12.5, BLACK));                    // niche
        ca.add(b(6.5, 4, 9, 9.5, 7, 12, WHITE));                      // tasse
        ca.add(b(4, 11, 12, 7, 13, 12.2, CYAN));                      // écran
        ca.add(b(9, 11.5, 12, 10, 12.5, 12.3, RED));
        MODELS.put("cafe", ca);

        List<El> fr = new ArrayList<>();                               // frigo de la cuisine (2 blocs)
        fr.add(b(1, 0, 2, 15, 31, 15, WHITE));
        fr.add(b(1, 19, 14.9, 15, 19.5, 15.2, LIGHT));                // séparation
        fr.add(b(12, 8, 15, 13, 17, 16, GREY));                       // poignées
        fr.add(b(12, 21, 15, 13, 28, 16, GREY));
        fr.add(b(4, 24, 15.05, 7, 27, 15.2, YELLOW));                 // magnet
        MODELS.put("frigo", fr);

        List<El> pl = new ArrayList<>();                               // plante en pot
        pl.add(b(4, 0, 4, 12, 7, 12, POT));
        pl.add(b(4.5, 6, 4.5, 11.5, 7, 11.5, BROWN));
        pl.add(b(3, 7, 6, 13, 13, 10, LEAF));
        pl.add(b(6, 7, 3, 10, 15, 13, LEAF_D));
        pl.add(b(5, 13, 5, 11, 18, 11, LEAF));
        MODELS.put("plante", pl);

        // ---------------------------------------------------------------- motion capture, stream, cinéma
        List<El> cm = new ArrayList<>();                               // caméra de motion capture (voyant rouge)
        cm.add(b(5, 5, 4, 11, 10, 12, BLACK));
        cm.add(b(6, 6, 12, 10, 9, 13.5, DARK));
        cm.add(b(6.5, 6.5, 13.5, 9.5, 8.5, 13.7, RED));
        cm.add(b(7.5, 10, 7, 8.5, 16, 8, GREY));
        MODELS.put("camera_mocap", cm);

        List<El> cs = new ArrayList<>();                               // caméra de stream sur trépied
        cs.add(b(4, 18, 3, 12, 24, 13, BLACK));
        cs.add(b(5, 19, 13, 11, 23, 15, DARK));
        cs.add(b(6, 20, 15, 10, 22, 15.2, 0x3A4A66));
        cs.add(b(9, 24, 6, 11, 25, 8, RED));                          // voyant « en direct »
        cs.add(b(7.5, 0, 7.5, 8.5, 18, 8.5, GREY));
        cs.add(r(b(7.5, 0, 7.5, 8.5, 12, 8.5, GREY), 'x', 22.5, 8, 12, 8));
        cs.add(r(b(7.5, 0, 7.5, 8.5, 12, 8.5, GREY), 'x', -22.5, 8, 12, 8));
        MODELS.put("camera_stream", cs);

        List<El> rl = new ArrayList<>();                               // ring light sur pied
        rl.add(b(7.5, 0, 7.5, 8.5, 22, 8.5, GREY));
        rl.add(b(2, 22, 7.5, 14, 23.5, 8.5, WHITE));
        rl.add(b(2, 31.5, 7.5, 14, 32, 8.5, WHITE));
        rl.add(b(1, 23, 7.5, 2.5, 31.5, 8.5, WHITE));
        rl.add(b(13.5, 23, 7.5, 15, 31.5, 8.5, WHITE));
        rl.add(b(4, 0, 4, 12, 0.6, 12, DARK));
        MODELS.put("ring_light", rl);

        List<El> mi = new ArrayList<>();                               // micro sur bras
        mi.add(b(7, 0, 7, 9, 1, 9, BLACK));
        mi.add(b(7.6, 1, 7.6, 8.4, 9, 8.4, GREY));
        mi.add(r(b(7.6, 9, 7.6, 8.4, 9.8, 15, GREY), 'x', -22.5, 8, 9.4, 8));
        mi.add(b(6.5, 9, 14, 9.5, 14, 17, DARK));
        mi.add(b(6.8, 13.5, 14.3, 9.2, 14.2, 16.7, LIGHT));
        MODELS.put("micro", mi);

        List<El> cn = new ArrayList<>();                               // canapé (3 x 1, teint), assise vers +z
        cn.add(t(-15, 0, 2, 31, 7, 15));
        cn.add(t(-15, 7, 1, 31, 16, 4));                              // dossier
        cn.add(t(-16, 0, 2, -14, 11, 15));                            // accoudoirs
        cn.add(t(30, 0, 2, 32, 11, 15));
        for (int k = 0; k < 3; k++) cn.add(b(-13 + k * 15, 7, 4.5, -1 + k * 15, 8, 14, LIGHT)); // coussins
        MODELS.put("canape", cn);

        List<El> ct = new ArrayList<>(cn);                             // le même, avec une tache suspecte
        ct.add(b(1, 8, 6, 9, 8.15, 12, 0xB7B23A));
        ct.add(b(3, 8, 5, 7, 8.2, 13, 0xA39A2E));
        ct.add(b(6, 8, 11, 12, 8.15, 13.5, 0xB7B23A));
        MODELS.put("canape_tache", ct);

        List<El> pj = new ArrayList<>();                               // projecteur de plateau (teint)
        pj.add(b(5, 0, 5, 11, 1, 11, BLACK));
        pj.add(b(7.5, 1, 7.5, 8.5, 6, 8.5, GREY));
        pj.add(b(4, 6, 3, 12, 13, 12, BLACK));
        pj.add(t(4.5, 6.5, 12, 11.5, 12.5, 12.2));
        MODELS.put("projecteur", pj);

        // ---------------------------------------------------------------- néons et façade
        List<El> px = new ArrayList<>();                               // pixel de néon / d'écran géant (teint, lumineux)
        px.add(t(0, 0, 6, 16, 16, 10));
        MODELS.put("pixel", px);

        List<El> nb = new ArrayList<>();                               // barre de néon (teinte, 1 bloc de long)
        nb.add(t(0, 7, 7, 16, 9, 9));
        MODELS.put("neon", nb);

        // ---------------------------------------------------------------- objets cachés
        List<El> cd = new ArrayList<>();                               // chandelle éteinte (bougeoir)
        cd.add(b(5, 0, 5, 11, 1, 11, 0xC8A040));
        cd.add(b(7, 1, 7, 9, 2, 9, 0xC8A040));
        cd.add(b(7, 2, 7, 9, 10, 9, CREAM));
        cd.add(b(7.8, 10, 7.8, 8.2, 11, 8.2, BLACK));
        MODELS.put("chandelle", cd);
        List<El> cdl = new ArrayList<>(cd);                            // allumée
        cdl.add(b(7.4, 11, 7.4, 8.6, 13.5, 8.6, 0xFFB43A));
        cdl.add(b(7.7, 13.5, 7.7, 8.3, 14.5, 8.3, 0xFFF0A0));
        MODELS.put("chandelle_allumee", cdl);

        List<El> fl = new ArrayList<>();                               // petit flacon brun
        fl.add(b(6, 0, 6, 10, 6, 10, 0x6A3A12));
        fl.add(b(7, 6, 7, 9, 7.5, 9, 0x6A3A12));
        fl.add(b(6.8, 7.5, 6.8, 9.2, 9, 9.2, 0xD8D0C0));
        fl.add(b(6.4, 2, 9.95, 9.6, 4.5, 10.1, YELLOW));
        MODELS.put("flacon", fl);

        List<El> rn = new ArrayList<>();                               // tête de costume de renard (portée par l'acteur)
        rn.add(b(3, 2, 3, 13, 12, 13, FOX));
        rn.add(b(5, 2, 12.9, 11, 7, 17, WHITE));                      // museau
        rn.add(b(7, 5.5, 16.9, 9, 7, 17.3, BLACK));                   // truffe
        rn.add(b(4.5, 8, 12.95, 6.5, 10, 13.1, BLACK));               // yeux
        rn.add(b(9.5, 8, 12.95, 11.5, 10, 13.1, BLACK));
        rn.add(b(3, 12, 6, 6, 17, 9, FOX));                           // oreilles
        rn.add(b(10, 12, 6, 13, 17, 9, FOX));
        rn.add(b(3.8, 15, 8.9, 5.2, 17, 9.1, FOX_D));
        rn.add(b(10.8, 15, 8.9, 12.2, 17, 9.1, FOX_D));
        rn.add(b(2.9, 2, 3, 3.1, 6, 12, WHITE));                      // joues
        rn.add(b(12.9, 2, 3, 13.1, 6, 12, WHITE));
        MODELS.put("tete_renard", rn);

        List<El> ia = new ArrayList<>();                               // ordinateur portable d'Anass, une IA qui lui écrit son code
        ia.add(b(1, 0, 3, 15, 1, 13, DARK));                          // base
        ia.add(b(2, 1, 4, 14, 1.2, 10, BLACK));                       // clavier
        for (int r = 0; r < 3; r++) for (int c = 0; c < 6; c++) ia.add(b(2.6 + c * 1.9, 1.2, 4.6 + r * 1.8, 3.9 + c * 1.9, 1.4, 5.8 + r * 1.8, GREY));
        ia.add(b(5.5, 1, 10.8, 10.5, 1.2, 12.4, GREY));               // pavé tactile
        ia.add(b(1, 1, 2, 15, 12, 3, DARK));                          // capot de l'écran
        ia.add(b(2, 2, 3, 14, 11, 3.1, SCREEN));                     // face de l'écran, côté clavier
        ia.add(b(2.8, 8.4, 3.1, 9.5, 10.2, 3.2, GREEN));              // bulles de discussion
        ia.add(b(6.5, 5.6, 3.1, 13.2, 7.4, 3.2, WHITE));
        ia.add(b(2.8, 2.8, 3.1, 10.5, 4.6, 3.2, GREEN));
        ia.add(b(11.4, 3.2, 3.1, 12.2, 4.2, 3.2, WHITE));             // curseur
        MODELS.put("chatgpt", ia);

        List<El> dz = new ArrayList<>();                               // dossier classé secret (secrets pas encore trouvés)
        dz.add(b(1, 0, 3, 15, 1, 14, 0xC9A35A));                      // chemise cartonnée
        dz.add(b(2, 1, 3.5, 14, 1.3, 13.5, CREAM));                   // feuilles
        dz.add(b(1, 1.3, 3, 15, 2, 14, 0xD9B46A));                    // rabat
        dz.add(b(1, 1.3, 14, 6, 2, 15, 0xD9B46A));                    // onglet
        dz.add(b(2.5, 2, 7, 13.5, 2.15, 10, RED));                    // tampon « SECRET »
        dz.add(b(3.5, 2.15, 8, 12.5, 2.25, 9, 0xFFD0D0));
        MODELS.put("dossier", dz);
    }

    /** Modèles teints (dyed_color) : la couleur est donnée par l'objet. */
    public static boolean tinted(String id) {
        for (El e : MODELS.getOrDefault(id, List.of())) if (e.tint()) return true;
        return false;
    }
}
