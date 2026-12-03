package fr.eemicraft.studio;

import fr.eemicraft.studio.build.B;
import fr.eemicraft.studio.build.Connect;
import fr.eemicraft.studio.build.Dir;
import fr.eemicraft.studio.build.Palette;
import fr.eemicraft.studio.build.Sink;
import fr.eemicraft.studio.build.Stairs;
import fr.eemicraft.studio.build.Terrain;
import fr.eemicraft.studio.build.Tree;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Dessin du « Campus du numérique » (sans Bukkit) : avenue commune, place du campus, studios des joueurs.
 *
 * <p>Les blocs posés ici sont le décor fixe. Les objets du studio (PC, écrans, chaises, baies de serveurs, boîtes de
 * jeux, ventilateurs…) seront en jeu des {@code ItemDisplay} du pack StudioPack : dans la maquette, {@link #props}
 * les décrit par des boîtes colorées (lumineuses ou non) que le rendu dessine.
 */
public final class Draw {
    public static final int VERSION = 1;
    static final int F = Geo.FLOOR;
    static final int Y0 = F + 1;
    static final String AIR = B.AIR;

    private Draw() {
    }

    public record State(boolean claimed, Set<String> bought, List<Integer> slots, boolean complete) {
    }

    // =================================================================== avenue

    public static void street(Sink s, Geo g, long seed) {
        int[] wb = g.worldBox();
        int xa = g.xStart - 3, xb = g.xStart + g.length + 3;
        int za = -Geo.EDGE - Geo.D - 1, zb = Geo.EDGE + Geo.D;
        Terrain t = new Terrain(seed, wb[0], wb[1], wb[2], wb[3]).fbm(66, 4, 50, 3, 10)
                .pad(xa, za, xb, zb, F, 10).smooth(2).meltFill();
        Terrain.Surface sf = new Terrain.Surface();
        sf.bareFrac = 0.02;
        t.place(s, sf, 54);

        Palette asphalt = Palette.of(seed + 1, "minecraft:black_concrete", 70, "minecraft:gray_concrete_powder", 0,
                "minecraft:blackstone", 18, "minecraft:polished_blackstone", 12).period(7);
        Palette walk = Palette.of(seed + 2, "minecraft:smooth_stone", 50, "minecraft:polished_andesite", 30,
                "minecraft:light_gray_concrete", 20).period(5);
        Palette plazaP = Palette.of(seed + 3, "minecraft:polished_deepslate", 45, "minecraft:deepslate_tiles", 35,
                "minecraft:polished_blackstone", 20).period(9);
        int p0 = g.plazaX0, p1 = g.plazaX0 + Geo.PLAZA - 1, pc = g.plazaX0 + Geo.PLAZA / 2;
        int half = Geo.EDGE - 1;
        for (int x = xa; x <= xb; x++) {
            boolean inPlaza = x >= p0 && x <= p1;
            for (int z = -half; z <= half; z++) {
                String st;
                if (inPlaza) st = plazaP.at(x, F, z);
                else if (Math.abs(z) <= 5) {
                    st = asphalt.at(x, F, z);
                    if (z == 0 && Math.floorMod(x, 6) < 3) st = "minecraft:white_concrete";
                } else if (Math.abs(z) == 6) st = "minecraft:polished_andesite";
                else st = walk.at(x, F, z);
                s.set(x, inPlaza || Math.abs(z) > 5 ? F : F - 1, z, st);
                if (!inPlaza && Math.abs(z) <= 5) s.set(x, F, z, AIR); // chaussée un cran plus bas
                for (int y = F + 1; y <= F + 14; y++) s.set(x, y, z, AIR);
            }
            if (!inPlaza) {
                // bordures de trottoir : dalle de pierre lisse posée sur la chaussée
                s.set(x, F, 6, "minecraft:smooth_stone_slab[type=bottom,waterlogged=false]");
                s.set(x, F, -6, "minecraft:smooth_stone_slab[type=bottom,waterlogged=false]");
            }
        }
        // lampadaires LED et arbres en bac, en quinconce
        int k = 0;
        for (int x = xa + 5; x <= xb - 5; x += 12) {
            if (x >= p0 - 3 && x <= p1 + 3) continue;
            lamp(s, x, -8, Dir.SOUTH);
            lamp(s, x + 6, 8, Dir.NORTH);
            planterTree(s, x + 6, -9, seed + k++);
            planterTree(s, x, 9, seed + k++);
        }
        // bandes entre les lots : haie basse et arceaux à vélos
        for (int col = 0; col < g.cols; col++) {
            int px = g.colX(col);
            for (int side = -1; side <= 1; side += 2) {
                for (int gx = px - Geo.GAP; gx < px; gx++) {
                    if (gx >= p0 && gx <= p1) continue;
                    for (int v = 0; v < Geo.D; v++) {
                        int z = side * (Geo.EDGE + v);
                        s.set(gx, F, z, "minecraft:grass_block[snowy=false]");
                        for (int y = F + 1; y <= F + 12; y++) s.set(gx, y, z, AIR);
                        int dx = gx - (px - Geo.GAP);
                        if (dx >= 1 && dx <= Geo.GAP - 2 && v >= 3) {
                            s.set(gx, F + 1, z, B.leaves((v + dx) % 6 < 4 ? "minecraft:spruce_leaves" : "minecraft:azalea_leaves"));
                            if ((v * 3 + dx) % 7 == 0) s.set(gx, F + 2, z, B.leaves("minecraft:spruce_leaves"));
                        }
                    }
                }
            }
        }
        plaza(s, seed, p0, p1, pc);
        skyline(s, g, seed, t);
        t.vegetation(s, seed, 0.35);
        Stairs.fix(s, wb[0], F - 2, wb[1], wb[2], F + 30, wb[3]);
        Connect.fix(s, xa - 1, F - 1, za - 1, xb + 1, F + 30, zb + 1);
    }

    /** Lampadaire LED : mât en barreaux, crosse vers l'avenue, tête en lanterne de mer sous une dalle. */
    static void lamp(Sink s, int x, int z, Dir towardRoad) {
        for (int y = F + 1; y <= F + 6; y++) s.set(x, y, z, "minecraft:iron_bars");
        s.set(x, F + 7, z, "minecraft:polished_blackstone_wall");
        int hx = x + towardRoad.dx, hz = z + towardRoad.dz;
        s.set(hx, F + 7, hz, "minecraft:polished_blackstone_slab[type=top,waterlogged=false]");
        s.set(hx, F + 6, hz, "minecraft:sea_lantern");
    }

    static void planterTree(Sink s, int x, int z, long seed) {
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++) {
                boolean edge = dx != 0 || dz != 0;
                s.set(x + dx, F + 1, z + dz, edge ? "minecraft:polished_deepslate_slab[type=bottom,waterlogged=false]" : "minecraft:moss_block");
            }
        new Tree("minecraft:cherry_log", "minecraft:cherry_leaves", "minecraft:flowering_azalea_leaves")
                .height(5).crown(2.2).place(s, x, F + 2, z, seed);
    }

    /** Place du campus : dallage, écran-totem géant à 4 faces (pixel art), bancs, massifs. */
    static void plaza(Sink s, long seed, int p0, int p1, int pc) {
        int half = Geo.EDGE - 1;
        // anneau lumineux au sol
        for (int x = p0; x <= p1; x++)
            for (int z = -half; z <= half; z++) {
                double d = Math.hypot(x + 0.5 - pc, z + 0.5);
                if (Math.abs(d - 9.5) < 0.5) s.set(x, F, z, "minecraft:sea_lantern");
                else if (Math.abs(d - 10.5) < 0.5) s.set(x, F, z, "minecraft:cyan_terracotta");
            }
        // totem : socle 6x6, écran de 13 de haut sur chaque face
        int c0 = pc - 3, c1 = pc + 2;
        for (int x = c0; x <= c1; x++)
            for (int z = -3; z <= 2; z++) {
                s.set(x, F + 1, z, "minecraft:polished_blackstone_bricks");
                for (int y = F + 2; y <= F + 16; y++) {
                    boolean edge = x == c0 || x == c1 || z == -3 || z == 2;
                    boolean corner = (x == c0 || x == c1) && (z == -3 || z == 2);
                    if (corner) s.set(x, y, z, "minecraft:black_concrete");
                    else if (edge) s.set(x, y, z, y >= F + 15 ? "minecraft:black_concrete" : pixel(x - c0 + z + 3, y - F));
                    else s.set(x, y, z, "minecraft:black_concrete");
                }
                s.set(x, F + 17, z, "minecraft:polished_blackstone_slab[type=bottom,waterlogged=false]");
            }
        // bancs et massifs autour
        for (int a = 0; a < 8; a++) {
            double ang = a * Math.PI / 4 + Math.PI / 8;
            int x = pc + (int) Math.round(Math.cos(ang) * 14), z = (int) Math.round(Math.sin(ang) * 7.5);
            if (a % 2 == 0) planterTree(s, x, z, seed + 50 + a);
            else s.set(x, F + 1, z, "minecraft:spruce_slab[type=bottom,waterlogged=false]");
        }
    }

    /** Pixel art de l'écran-totem : une manette stylisée sur fond dégradé. */
    static String pixel(int i, int y) {
        String[] grad = {"minecraft:purple_concrete", "minecraft:magenta_concrete", "minecraft:pink_concrete", "minecraft:light_blue_concrete", "minecraft:cyan_concrete"};
        int col = Math.floorMod(i, 10);
        boolean pad = y >= 6 && y <= 9 && col >= 2 && col <= 7 || (y == 5 || y == 10) && col >= 3 && col <= 6;
        if (pad) return (y == 7 && (col == 3 || col == 6)) ? "minecraft:black_concrete" : "minecraft:white_concrete";
        return grad[Math.min(4, Math.max(0, (y - 2) / 3))];
    }

    /** Silhouette de tours au loin (hors jeu), fenêtres allumées en grappes. */
    static void skyline(Sink s, Geo g, long seed, Terrain t) {
        java.util.SplittableRandom r = new java.util.SplittableRandom(seed + 9);
        int[] wb = g.worldBox();
        for (int side = -1; side <= 1; side += 2) {
            int x = wb[0] + 8;
            while (x < wb[2] - 12) {
                int w = 7 + r.nextInt(6), d = 7 + r.nextInt(5), h = 18 + r.nextInt(26);
                int z0 = side < 0 ? wb[1] + 2 + r.nextInt(6) : wb[3] - 2 - d - r.nextInt(6);
                int base = t.height(x + w / 2, z0 + d / 2);
                for (int dx = 0; dx < w; dx++)
                    for (int dz = 0; dz < d; dz++)
                        for (int y = base + 1; y <= base + h; y++) {
                            boolean shell = dx == 0 || dz == 0 || dx == w - 1 || dz == d - 1;
                            if (!shell && y < base + h) continue;
                            String st = "minecraft:gray_concrete";
                            boolean post = dx % 3 == 0 && dz % 3 == 0 || y % 4 == 0;
                            if (shell && !post && y < base + h) {
                                long hsh = (x * 73856093L) ^ (y / 2 * 19349663L) ^ ((dx + dz) / 3 * 83492791L);
                                st = Math.floorMod(hsh, 11) == 0 ? "minecraft:ochre_froglight[axis=y]" : "minecraft:tinted_glass";
                            }
                            if (y == base + h) st = "minecraft:polished_blackstone";
                            s.set(x + dx, y, z0 + dz, st);
                        }
                x += w + 2 + r.nextInt(5);
            }
        }
    }

    // =================================================================== lot d'un joueur

    static final Palette PARVIS = Palette.of(601, "minecraft:polished_deepslate", 50, "minecraft:deepslate_tiles", 30, "minecraft:polished_blackstone", 20).period(9);
    // sol de l'open space et toit d'un seul bloc (étape 2 : le mélange en grappes donnait 22 % de mélange local)
    static final Palette FLOOR_OPEN = Palette.of(602, "minecraft:light_gray_concrete", 100).period(7);
    static final Palette ROOF = Palette.of(604, "minecraft:gray_concrete", 100).period(10);
    static final Palette BRICK = Palette.of(603, "minecraft:bricks", 60, "minecraft:mud_bricks", 25, "minecraft:granite", 15).period(4);

    public static void parcel(Sink world, Geo g, int idx, State st) {
        Sink s = g.local(world, idx);
        for (int u = 0; u < Geo.W; u++)
            for (int v = 0; v < Geo.D; v++) {
                s.set(u, F, v, st.claimed ? "minecraft:grass_block[snowy=false]" : ((u * 7 + v * 3) % 11 == 0 ? "minecraft:coarse_dirt" : "minecraft:grass_block[snowy=false]"));
                for (int y = F + 1; y <= Geo.TOP; y++) s.set(u, y, v, AIR);
            }
        if (!st.claimed) {
            // terrain vague : clôture de chantier et panneau « à louer »
            for (int u = 0; u < Geo.W; u++) if (u < Defs.GATE_U1 || u > Defs.GATE_U2) s.set(u, F + 1, 0, "minecraft:iron_bars");
            for (int y = F + 1; y <= F + 3; y++) s.set(Defs.GATE_U1 - 1, y, 0, "minecraft:polished_blackstone_wall");
            for (int y = F + 1; y <= F + 3; y++) s.set(Defs.GATE_U2 + 1, y, 0, "minecraft:polished_blackstone_wall");
            for (int u = Defs.GATE_U1; u <= Defs.GATE_U2; u++) s.set(u, F + 4, 0, "minecraft:cyan_concrete");
            return;
        }
        Set<String> b = st.bought;
        for (String id : new String[]{"entree", "garage", "lampadaires", "batiment", "neons", "plantes", "qa", "cafe", "detente",
                "build", "son", "packaging", "terrasse", "mocap", "stream", "rendu", "marketing", "enseigne", "aaa", "cinematiques", "lancement"}) {
            if (b.contains(id)) piece(s, id, b);
        }
        // dalle d'or de la borne reposée APRÈS tous les achats (dans le resto, un sol acheté ensuite la recouvrait)
        if (b.contains("entree")) {
            s.set(Defs.COLLECTOR[0], F, Defs.COLLECTOR[1], "minecraft:gold_block");
            s.set(Defs.COLLECTOR[0], F + 1, Defs.COLLECTOR[1], AIR);
        }
        // boutons d'achat (tapis), comme la fête
        for (int i = 0; i < st.slots.size() && i < Defs.SLOTS.length; i++) {
            int[] p = Defs.SLOTS[i];
            s.set(p[0], F + 1, p[1], i == 0 ? "minecraft:lime_carpet" : "minecraft:red_carpet");
        }
        int[] bx = g.box(idx);
        Connect.fix(world, bx[0] - 1, F, bx[1] - 1, bx[2] + 1, F + 20, bx[3] + 1);
    }

    static void fill(Sink s, int u1, int y1, int v1, int u2, int y2, int v2, String st) {
        for (int u = Math.min(u1, u2); u <= Math.max(u1, u2); u++)
            for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++)
                for (int v = Math.min(v1, v2); v <= Math.max(v1, v2); v++) s.set(u, y, v, st);
    }

    static boolean has(Set<String> b, String id) {
        return b.contains(id);
    }

    static void piece(Sink s, String id, Set<String> b) {
        switch (id) {
            case "entree" -> entree(s, b);
            case "garage" -> garage(s);
            case "lampadaires" -> {
                for (int u : new int[]{3, 14, 33, 44}) {
                    for (int y = F + 1; y <= F + 4; y++) s.set(u, y, 2, "minecraft:polished_blackstone_wall");
                    s.set(u, F + 5, 2, "minecraft:end_rod[facing=up]");
                }
            }
            case "batiment" -> batiment(s, b);
            case "neons" -> neons(s, b);
            case "plantes" -> plantes(s, b);
            case "qa" -> {
                glassRoom(s, Defs.QA, b);
                fill(s, 33, F, 10, 43, F, 14, "minecraft:cyan_terracotta");
                for (int u = 34; u <= 42; u += 4) s.set(u, F + 1, 12, "minecraft:gray_wool");
            }
            case "cafe" -> {
                fill(s, 27, F + 1, 32, 30, F + 1, 32, "minecraft:polished_blackstone_slab[type=top,waterlogged=false]");
            }
            case "detente" -> {
                fill(s, 17, F, 29, 26, F, 33, "minecraft:magenta_terracotta");
                for (int u = 18; u <= 24; u += 3) s.set(u, F + 1, 33, "minecraft:purple_wool");
            }
            case "build" -> {
                serverRoom(s, b);
                fill(s, 33, F, 19, 38, F, 32, "minecraft:waxed_copper_grate");
            }
            case "son" -> {
                fill(s, Defs.SON[0], F + 1, Defs.SON[1], Defs.SON[2], F + 6, Defs.SON[3], "minecraft:black_wool");
                fill(s, Defs.SON[0] + 1, F + 1, Defs.SON[1] + 1, Defs.SON[2] - 1, F + 6, Defs.SON[3] - 1, AIR);
                fill(s, 18, F + 1, 34, 20, F + 3, 34, AIR);
                fill(s, 18, F, 36, 20, F, 44, "minecraft:gray_wool");
            }
            case "packaging" -> {
                fill(s, 26, F + 1, 11, 30, F + 1, 11, "minecraft:smooth_stone_slab[type=top,waterlogged=false]");
                fill(s, 26, F + 1, 13, 30, F + 1, 13, "minecraft:smooth_stone_slab[type=top,waterlogged=false]");
            }
            case "terrasse" -> terrasse(s, b);
            case "mocap" -> {
                fill(s, 4, F, 36, 14, F, 44, "minecraft:gray_concrete");
                for (int u = 4; u <= 14; u++) for (int v = 36; v <= 44; v++)
                    if (u % 3 == 0 || v % 3 == 0) s.set(u, F, v, "minecraft:lime_concrete");
                for (int u = 4; u <= 14; u++) { s.set(u, F + 7, 36, "minecraft:iron_bars"); s.set(u, F + 7, 44, "minecraft:iron_bars"); }
                for (int v = 36; v <= 44; v++) { s.set(4, F + 7, v, "minecraft:iron_bars"); s.set(14, F + 7, v, "minecraft:iron_bars"); }
            }
            case "stream" -> {
                fill(s, 24, F + 1, 39, 30, F + 1, 44, "minecraft:polished_deepslate_slab[type=bottom,waterlogged=false]");
                for (int u = 24; u <= 30; u++) for (int y = F + 2; y <= F + 6; y++)
                    s.set(u, y, 45, ((u + y) % 4 == 0) ? "minecraft:pearlescent_froglight[axis=y]" : ((u + y) % 4 == 2 ? "minecraft:sea_lantern" : "minecraft:black_concrete"));
            }
            case "rendu" -> fill(s, 40, F, 19, 43, F, 32, "minecraft:waxed_copper_grate");
            case "marketing" -> marketing(s);
            case "enseigne" -> enseigne(s);
            case "aaa" -> {
                fill(s, Defs.AAA[0], F + 1, Defs.AAA[1], Defs.AAA[2], F + 1, Defs.AAA[3], "minecraft:polished_deepslate_slab[type=bottom,waterlogged=false]");
                for (int u = Defs.AAA[0]; u <= Defs.AAA[2]; u++) s.set(u, F + 1, Defs.AAA[3] + 1, "minecraft:polished_deepslate_stairs[facing=north,half=bottom,shape=straight,waterlogged=false]");
                for (int v = Defs.AAA[1]; v <= Defs.AAA[3]; v++) s.set(Defs.AAA[0], F + 2, v, "minecraft:glass_pane");
            }
            case "cinematiques" -> {
                for (int v = 38; v <= 43; v += 2)
                    for (int u = 35; u <= 42; u++) s.set(u, F + 1 + (v - 38) / 2, v, "minecraft:red_wool");
                fill(s, 35, F + 1, 39, 42, F + 1, 39, "minecraft:polished_blackstone_slab[type=bottom,waterlogged=false]");
            }
            case "lancement" -> {
                fill(s, 22, F, 1, 25, F, 7, "minecraft:red_wool");
                for (int u : new int[]{20, 27}) for (int v = 2; v <= 6; v += 2) s.set(u, F + 1, v, "minecraft:end_rod[facing=up]");
            }
            default -> {
            }
        }
    }

    static void entree(Sink s, Set<String> b) {
        for (int u = 0; u < Geo.W; u++)
            for (int v = 0; v <= 7; v++) s.set(u, F, v, PARVIS.at(u, F, v));
        // allée lumineuse jusqu'à la porte
        for (int v = 1; v <= 7; v++) {
            s.set(Defs.GATE_U1, F, v, "minecraft:sea_lantern");
            s.set(Defs.GATE_U2, F, v, "minecraft:sea_lantern");
        }
        // muret bas le long de l'avenue, portail en portique
        for (int u = 0; u < Geo.W; u++) {
            if (u >= Defs.GATE_U1 && u <= Defs.GATE_U2) continue;
            s.set(u, F + 1, 0, "minecraft:polished_deepslate_slab[type=bottom,waterlogged=false]");
        }
        for (int y = F + 1; y <= F + 6; y++) {
            s.set(Defs.GATE_U1 - 1, y, 0, "minecraft:black_concrete");
            s.set(Defs.GATE_U2 + 1, y, 0, "minecraft:black_concrete");
            s.set(Defs.GATE_U1 - 1, y, 1, y % 2 == 0 ? "minecraft:sea_lantern" : "minecraft:black_concrete");
            s.set(Defs.GATE_U2 + 1, y, 1, y % 2 == 0 ? "minecraft:sea_lantern" : "minecraft:black_concrete");
        }
        for (int u = Defs.GATE_U1 - 1; u <= Defs.GATE_U2 + 1; u++) {
            s.set(u, F + 7, 0, "minecraft:black_concrete");
            s.set(u, F + 7, 1, "minecraft:polished_blackstone_slab[type=top,waterlogged=false]");
        }
        // borne de vente : dalle d'or + comptoir
        int[] c = Defs.COLLECTOR;
        s.set(c[0], F, c[1], "minecraft:gold_block");
        s.set(c[0] - 1, F + 1, c[1], "minecraft:polished_blackstone_slab[type=top,waterlogged=false]");
        s.set(c[0] - 1, F + 1, c[1] + 1, "minecraft:polished_blackstone_slab[type=top,waterlogged=false]");
    }

    static void garage(Sink s) {
        int[] gr = Defs.GARAGE;
        for (int u = gr[0]; u <= gr[2]; u++)
            for (int v = gr[1]; v <= gr[3]; v++) {
                boolean wall = u == gr[0] || u == gr[2] || v == gr[1] || v == gr[3];
                s.set(u, F, v, "minecraft:smooth_stone");
                for (int y = F + 1; y <= F + 4; y++) s.set(u, y, v, wall ? BRICK.at(u, y, v) : AIR);
                s.set(u, F + 5, v, wall ? "minecraft:stone_brick_slab[type=bottom,waterlogged=false]" : "minecraft:gray_concrete");
            }
        // porte de garage relevée (trappes en fer sous le linteau), côté avenue
        for (int u = 5; u <= 10; u++) {
            for (int y = F + 1; y <= F + 3; y++) s.set(u, y, gr[1], AIR);
            s.set(u, F + 3, gr[1], "minecraft:iron_trapdoor[facing=south,half=top,open=false,powered=false,waterlogged=false]");
        }
        s.set(4, F + 4, gr[1] - 1, "minecraft:lantern[hanging=false,waterlogged=false]");
        // petite fenêtre côté hall
        s.set(gr[2], F + 2, 12, "minecraft:glass_pane");
        s.set(gr[2], F + 2, 13, "minecraft:glass_pane");
        fill(s, 3, F + 1, 16, 4, F + 2, 16, "minecraft:barrel[facing=up,open=false]");
    }

    static void batiment(Sink s, Set<String> b) {
        int[] B0 = Defs.BAT;
        int ceil = Defs.CEIL;
        for (int u = B0[0]; u <= B0[2]; u++)
            for (int v = B0[1]; v <= B0[3]; v++) {
                if (inGarage(u, v)) continue;
                boolean wall = u == B0[0] || u == B0[2] || v == B0[1] || v == B0[3];
                s.set(u, F, v, wall ? "minecraft:polished_deepslate" : FLOOR_OPEN.at(u, F, v));
                for (int y = F + 1; y < ceil; y++) s.set(u, y, v, wall ? facade(u, y, v) : AIR);
                s.set(u, ceil, v, ROOF.at(u, ceil, v));
                if (wall) {
                    s.set(u, ceil, v, "minecraft:black_concrete");
                    s.set(u, ceil + 1, v, "minecraft:polished_blackstone_slab[type=bottom,waterlogged=false]");
                }
            }
        // pilastres en saillie tous les 8 sur l'arrière et les côtés : plus de grand pan plat (44 blocs à l'étape 1)
        for (int u = B0[0]; u <= B0[2]; u += 8) pilastre(s, u, B0[3] + 1, ceil);
        for (int v = B0[1] + 4; v <= B0[3]; v += 8) {
            pilastre(s, B0[0] - 1, v, ceil);
            pilastre(s, B0[2] + 1, v, ceil);
        }
        // au-dessus du garage : le bâtiment le coiffe (bandeau et toit)
        for (int u = Defs.GARAGE[0]; u <= Defs.GARAGE[2]; u++)
            for (int v = Defs.GARAGE[1]; v <= Defs.GARAGE[3]; v++) {
                boolean front = v == Defs.GARAGE[1] || u == Defs.GARAGE[0];
                for (int y = F + 6; y < ceil; y++) s.set(u, y, v, front ? (y == F + 7 ? "minecraft:black_concrete" : "minecraft:tinted_glass") : AIR);
                s.set(u, ceil, v, front ? "minecraft:black_concrete" : "minecraft:gray_concrete");
                if (front) s.set(u, ceil + 1, v, "minecraft:polished_blackstone_slab[type=bottom,waterlogged=false]");
            }
        // salle de réunion vitrée posée sur le toit (silhouette), groupes de climatisation
        for (int u = 31; u <= 43; u++)
            for (int v = 35; v <= 44; v++) {
                boolean e = u == 31 || u == 43 || v == 35 || v == 44;
                for (int y = ceil + 1; y <= ceil + 4; y++)
                    s.set(u, y, v, !e ? AIR : (y == ceil + 4 ? "minecraft:black_concrete" : ((u == 31 || u == 43 ? v : u) % 3 == 1 ? "minecraft:black_concrete" : "minecraft:light_gray_stained_glass_pane")));
                s.set(u, ceil + 5, v, e ? "minecraft:polished_blackstone_slab[type=bottom,waterlogged=false]" : "minecraft:gray_concrete");
            }
        for (int u = 6; u <= 26; u += 5) {
            fill(s, u, ceil + 1, 41, u + 2, ceil + 2, 43, "minecraft:light_gray_concrete");
            s.set(u + 1, ceil + 3, 42, "minecraft:iron_trapdoor[facing=north,half=bottom,open=false,powered=false,waterlogged=false]");
        }
        // porte d'entrée vitrée
        for (int u = 22; u <= 25; u++) for (int y = F + 1; y <= F + 3; y++) s.set(u, y, B0[1], AIR);
        for (int u = 21; u <= 26; u++) s.set(u, F + 4, B0[1] - 1, "minecraft:polished_blackstone_slab[type=top,waterlogged=false]");
        // cloisons intérieures : couloir de la chaîne (v 16..17), fond (v 34), salle des serveurs (u 31)
        for (int u = B0[0] + 1; u < B0[2]; u++) {
            boolean door = u == 9 || u == 19 || u == 27 || u == 38;
            for (int y = F + 1; y < ceil; y++)
                s.set(u, y, 34, door && y <= F + 3 ? AIR : (y >= F + 3 && y <= F + 5 && u % 4 != 0 ? "minecraft:light_gray_stained_glass_pane" : "minecraft:white_concrete"));
        }
        for (int v = 35; v < B0[3]; v++) {
            for (int u : new int[]{16, 22, 32}) for (int y = F + 1; y < ceil; y++) s.set(u, y, v, "minecraft:white_concrete");
        }
        // hall : comptoir et mur des jeux sortis (étagères)
        fill(s, 15, F + 1, 12, 19, F + 1, 12, "minecraft:polished_blackstone_slab[type=top,waterlogged=false]");
        for (int u = 15; u <= 20; u++) for (int y = F + 2; y <= F + 5; y++) s.set(u, y, 15, y % 2 == 0 ? "minecraft:dark_oak_slab[type=top,waterlogged=false]" : AIR);
        fill(s, 15, F + 1, 15, 20, F + 1, 15, "minecraft:dark_oak_planks");
    }

    static void pilastre(Sink s, int u, int v, int ceil) {
        s.set(u, F, v, "minecraft:polished_deepslate");
        s.set(u, F + 1, v, "minecraft:polished_deepslate");
        for (int y = F + 2; y < ceil; y++) s.set(u, y, v, "minecraft:black_concrete");
        s.set(u, ceil, v, "minecraft:polished_blackstone_slab[type=bottom,waterlogged=false]");
    }

    static boolean inGarage(int u, int v) {
        int[] g = Defs.GARAGE;
        return u >= g[0] && u <= g[2] && v >= g[1] && v <= g[3];
    }

    /** Façade : socle, poteaux noirs tous les 4, vitrage toute hauteur devant, bandeau vitré sur les autres côtés, corniche. */
    static String facade(int u, int y, int v) {
        boolean front = v == Defs.BAT[1];
        int t = front ? u : (u == Defs.BAT[0] || u == Defs.BAT[2] ? v : u);
        boolean post = t % 4 == 2;
        if (y == F + 1) return "minecraft:polished_deepslate";
        if (y == F + 7) return "minecraft:black_concrete";
        if (post) return "minecraft:black_concrete";
        if (front) return y == F + 4 ? "minecraft:gray_concrete" : "minecraft:light_gray_stained_glass_pane";
        if (y >= F + 3 && y <= F + 5) return "minecraft:light_gray_stained_glass_pane";
        return "minecraft:white_concrete";
    }

    static void glassRoom(Sink s, int[] r, Set<String> b) {
        for (int u = r[0] - 1; u <= r[2] + 1; u++)
            for (int v = r[1] - 1; v <= r[3] + 1; v++) {
                boolean edge = u == r[0] - 1 || u == r[2] + 1 || v == r[1] - 1 || v == r[3] + 1;
                if (!edge || u == Defs.BAT[2] || v == Defs.BAT[1]) continue;
                for (int y = F + 1; y < Defs.CEIL; y++) s.set(u, y, v, (u + v) % 4 == 0 ? "minecraft:black_concrete" : "minecraft:light_gray_stained_glass_pane");
            }
        for (int y = F + 1; y <= F + 3; y++) s.set(r[0] - 1, y, (r[1] + r[3]) / 2, AIR);
    }

    static void serverRoom(Sink s, Set<String> b) {
        int[] r = Defs.SERVEURS;
        for (int v = r[1]; v <= r[3]; v++)
            for (int y = F + 1; y < Defs.CEIL; y++)
                s.set(r[0] - 1, y, v, v % 4 == 0 ? "minecraft:black_concrete" : (y <= F + 2 ? "minecraft:gray_concrete" : "minecraft:light_gray_stained_glass_pane"));
        for (int y = F + 1; y <= F + 3; y++) s.set(r[0] - 1, y, 25, AIR);
        // chemin de câbles au plafond
        for (int u = 33; u <= 43; u++) s.set(u, F + 7, 25, "minecraft:iron_chain[axis=x]");
    }

    static void neons(Sink s, Set<String> b) {
        // bandes au plafond de l'open space (rose et cyan en alternance), filet néon sous la corniche de la façade
        if (b.contains("batiment")) {
            for (int v = 19; v <= 32; v += 4)
                for (int u = 4; u <= 29; u++) s.set(u, Defs.CEIL, v, (v / 4) % 2 == 0 ? "minecraft:pearlescent_froglight[axis=y]" : "minecraft:sea_lantern");
            for (int u = Defs.BAT[0]; u <= Defs.BAT[2]; u++) {
                String cur = s.get(u, F + 7, Defs.BAT[1]);
                if (cur != null && cur.contains("black_concrete")) s.set(u, F + 7, Defs.BAT[1], u % 2 == 0 ? "minecraft:pearlescent_froglight[axis=y]" : "minecraft:black_concrete");
            }
        }
        // néons du parvis : cadre du portail
        for (int u = Defs.GATE_U1 - 1; u <= Defs.GATE_U2 + 1; u++) s.set(u, F + 7, 0, "minecraft:pearlescent_froglight[axis=y]");
    }

    static void plantes(Sink s, Set<String> b) {
        int[][] pots = {{3, 6}, {44, 6}, {14, 2}, {33, 2}};
        for (int[] p : pots) {
            s.set(p[0], F + 1, p[1], "minecraft:moss_block");
            s.set(p[0], F + 2, p[1], "minecraft:flowering_azalea");
        }
        if (b.contains("batiment")) {
            int[][] in = {{3, 19}, {3, 33}, {30, 28}, {14, 10}, {30, 10}, {15, 33}};
            for (int[] p : in) {
                s.set(p[0], F + 1, p[1], "minecraft:moss_block");
                s.set(p[0], F + 2, p[1], "minecraft:azalea");
            }
        }
    }

    static void terrasse(Sink s, Set<String> b) {
        int y = Defs.CEIL;
        // verrière au-dessus de l'open space
        for (int u = 6; u <= 26; u++) for (int v = 21; v <= 30; v++) if (u % 5 != 0) s.set(u, y, v, "minecraft:light_blue_stained_glass");
        // terrasse en bois au-dessus du hall, bacs à plantes, garde-corps
        for (int u = 15; u <= 43; u++) for (int v = 9; v <= 15; v++) s.set(u, y, v, "minecraft:spruce_planks");
        for (int u = 15; u <= 43; u += 4) {
            s.set(u, y + 1, 14, "minecraft:moss_block");
            s.set(u, y + 2, 14, "minecraft:flowering_azalea");
        }
        for (int u = 15; u <= 43; u++) s.set(u, y + 1, 16, "minecraft:glass_pane");
    }

    static void marketing(Sink s) {
        // écran géant sur la façade (au-dessus de l'entrée) : cadre noir, image en pixel art
        int v = Defs.BAT[1] - 1;
        for (int u = 28; u <= 41; u++)
            for (int y = F + 2; y <= F + 7; y++) {
                boolean frame = u == 28 || u == 41 || y == F + 2 || y == F + 7;
                s.set(u, y, v, frame ? "minecraft:black_concrete" : cover(u - 29, y - F - 3));
            }
    }

    /** Image de la bande-annonce : un héros pixel sur ciel couchant. */
    static String cover(int x, int y) {
        String sky = y >= 3 ? "minecraft:purple_concrete" : (y >= 2 ? "minecraft:magenta_concrete" : "minecraft:orange_concrete");
        if (y == 0) return "minecraft:black_concrete";
        if (x >= 5 && x <= 6 && y >= 1 && y <= 3) return y == 3 ? "minecraft:yellow_concrete" : "minecraft:cyan_concrete";
        if ((x == 1 || x == 10) && y >= 1 && y <= 2) return "minecraft:black_concrete";
        return sky;
    }

    static void enseigne(Sink s) {
        // cadre et supports de l'enseigne (les néons sont des objets lumineux du pack, voir props)
        int y0 = Defs.CEIL + 2, v = Defs.BAT[1] + 1;
        String[] art = ENSEIGNE;
        int u0 = 15;
        for (int r = 0; r < art.length; r++)
            for (int c = 0; c < art[r].length(); c++) {
                char ch = art[r].charAt(c);
                int y = y0 + art.length - 1 - r;
                s.set(u0 + c, y, v + 1, "minecraft:black_concrete");
            }
        for (int u = u0; u < u0 + 18; u += 5) for (int y = Defs.CEIL + 1; y < y0; y++) s.set(u, y, v + 2, "minecraft:iron_bars");
    }

    static final String[] ENSEIGNE = {
            "..XXXX......XXXX..",
            ".XXXXXXXXXXXXXXXX.",
            "XX.X.XXXXXXXX.O.XX",
            "X.XXX.XXXXXX.O.O.X",
            "XX.X.XXXXXXXX.O.XX",
            "XXXXXXX....XXXXXXX",
            ".XXXXX......XXXXX."};

    static String hex(String block) {
        return switch (block.replace("minecraft:", "")) {
            case "purple_concrete" -> "#7a2bd6";
            case "magenta_concrete" -> "#ff3fbf";
            case "orange_concrete" -> "#ff8a2a";
            case "yellow_concrete" -> "#ffe34a";
            case "cyan_concrete" -> "#35e0ff";
            default -> "#101014";
        };
    }

    // Les objets (PC, écrans, chaises, baies, néons, paquets de code...) sont dans Props : modèles du StudioPack.

    /** Point d'arrivée : sur la place, face au totem. */
    public static double[] spawn(Geo g) {
        return new double[]{g.plazaX0 + Geo.PLAZA / 2 + 0.5, F + 1, Geo.EDGE - 3.5, 180};
    }
}
