package fr.eemicraft.studio;

import fr.eemicraft.studio.build.B;
import fr.eemicraft.studio.build.Check;
import fr.eemicraft.studio.build.RecordingSink;
import fr.eemicraft.studio.build.SchemWriter;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileWriter;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Hors jar. Maquette du Campus du numérique : avenue + 10 studios à différents stades, un studio complet (avec et
 * sans toit, plusieurs instants pour l'animation) et la progression d'un studio (garage → complet).
 * Vidages « x y z etat » + « box etat glow 8 coins » pour render_iso.py.
 * Usage : java ... TestRender &lt;dossier de sortie&gt;
 */
public final class TestRender {
    public static void main(String[] args) throws Exception {
        File out = new File(args.length > 0 ? args[0] : "out");
        out.mkdirs();
        Geo g = new Geo(10);
        int n = Defs.PURCHASES.size();
        RecordingSink s = new RecordingSink();
        long t0 = System.currentTimeMillis();
        Draw.street(s, g, 42);
        int[] upto = {0, 3, 10, 20, n, n, 26, 6, n, 15};
        try (BufferedWriter w = new BufferedWriter(new FileWriter(new File(out, "campus.txt")))) {
            for (int i = 0; i < g.parcels; i++) {
                Set<String> b = first(upto[i]);
                Draw.parcel(s, g, i, new Draw.State(upto[i] > 0, b, upto[i] > 0 && upto[i] < n ? List.of(0, 1) : List.of(), upto[i] == n));
            }
            dump(s, w, null, Integer.MAX_VALUE);
            for (int i = 0; i < g.parcels; i++) if (upto[i] > 0) props(w, g, i, boxes(first(upto[i]), i * 1.3, Integer.MAX_VALUE));
        }
        System.out.println("campus : " + (System.currentTimeMillis() - t0) + " ms, " + s.count() + " blocs");
        System.out.println(Check.run(s));
        SchemWriter.write(s, new File(out, "campus.schem"));

        planche(new File(out, "modeles.txt"));
        // un studio complet (lot 0 + un bout d'avenue), avec et sans toit, et une animation
        Set<String> all = first(n);
        File anim = new File(out, "anim");
        anim.mkdirs();
        for (int f = 0; f < 16; f++) {
            RecordingSink one = new RecordingSink();
            Draw.parcel(one, g, 0, new Draw.State(true, all, List.of(), true));
            int[] bx = g.box(0);
            try (BufferedWriter w = new BufferedWriter(new FileWriter(new File(anim, String.format("parc_%02d.txt", f))))) {
                dump(one, w, new int[]{bx[0], bx[1], bx[2], bx[3]}, Defs.CEIL - 1);
                props(w, g, 0, boxes(all, f * 0.4, Defs.CEIL));
            }
            if (f == 0) {
                try (BufferedWriter w = new BufferedWriter(new FileWriter(new File(out, "studio_complet.txt")))) {
                    dump(one, w, null, Integer.MAX_VALUE);
                    props(w, g, 0, boxes(all, 0, Integer.MAX_VALUE));
                }
                SchemWriter.write(one, new File(out, "studio_complet.schem"));
                System.out.println("studio complet : " + Check.run(one));
            }
        }
        // progression : garage seul, studio à mi-chemin, complet (sans toit pour voir l'intérieur)
        int[] stages = {3, 9, 20, n};
        for (int k = 0; k < stages.length; k++) {
            RecordingSink one = new RecordingSink();
            Set<String> b = first(stages[k]);
            Draw.parcel(one, g, 0, new Draw.State(true, b, List.of(0, 1), stages[k] == n));
            try (BufferedWriter w = new BufferedWriter(new FileWriter(new File(out, "etape_" + k + ".txt")))) {
                dump(one, w, null, Defs.CEIL - 1);
                props(w, g, 0, boxes(b, 0, Defs.CEIL));
            }
        }
    }

    /** Jeux sortis de la maquette (3 boîtes sur le mur du hall). */
    static final List<Integer> GAMES = List.of(0xFF3FD0, 0x35E0FF, 0xFFD23F);

    /** Objets du studio (modèles du pack) à l'instant t, sous yMax seulement (vues sans toit). */
    static List<Ride.Box> boxes(Set<String> b, double t, double yMax) {
        List<Ride.Box> out = new java.util.ArrayList<>();
        for (Ride r : Props.rides(b, GAMES, 1))
            for (Ride.Box x : r.boxes(t, true)) {
                double lo = 1e9;
                for (double[] c : x.corners()) lo = Math.min(lo, c[1]);
                if (lo < yMax) out.add(x);
            }
        return out;
    }

    static Set<String> first(int k) {
        Set<String> b = new HashSet<>();
        for (int i = 0; i < k; i++) b.add(Defs.PURCHASES.get(i).id());
        return b;
    }

    static void props(BufferedWriter w, Geo g, int parcel, List<Ride.Box> l) throws Exception {
        for (Ride.Box p : l) {
            StringBuilder sb = new StringBuilder("box ").append(p.state()).append(' ').append(p.glow() ? 1 : 0);
            for (double[] c : p.corners())
                sb.append(' ').append(String.format(java.util.Locale.ROOT, "%.3f %.3f %.3f", g.wxd(parcel, c[0], c[2]), c[1], g.wzd(parcel, c[0], c[2])));
            w.write(sb.append('\n').toString());
        }
    }

    /** Planche des modèles du pack : une case par modèle sur un sol clair (aperçu apercus/modeles_pack.png). */
    static void planche(File f) throws Exception {
        try (BufferedWriter w = new BufferedWriter(new FileWriter(f))) {
            int k = 0, cols = 8;
            for (String id : Models.MODELS.keySet()) {
                int cx = (k % cols) * 4, cz = (k / cols) * 4;
                k++;
                for (int x = cx; x < cx + 3; x++) for (int z = cz; z < cz + 3; z++) w.write(x + " 63 " + z + " minecraft:smooth_quartz\n");
                Ride r = new Ride(id);
                double sc = id.equals("baie") || id.equals("frigo") || id.equals("arcade") || id.equals("ring_light") ? 1.2 : id.startsWith("ecran") ? 1.6 : 1.6;
                r.part(id, cx + 1.5, 64 + sc / 2, cz + 1.5, Ride.Axis.Y, Ride.fixed()).model(0, 0, 0, sc, 180, id, Models.tinted(id) ? 0xFF3FD0 : -1);
                for (Ride.Box x : r.boxes(0, true)) {
                    StringBuilder sb = new StringBuilder("box ").append(x.state()).append(' ').append(x.glow() ? 1 : 0);
                    for (double[] c : x.corners()) sb.append(' ').append(String.format(java.util.Locale.ROOT, "%.3f %.3f %.3f", c[0], c[1], c[2]));
                    w.write(sb.append('\n').toString());
                }
            }
        }
    }

    /** Vidage des blocs non vides (boîte {x1, z1, x2, z2} optionnelle, y ≤ yMax). */
    static void dump(RecordingSink s, BufferedWriter w, int[] box, int yMax) throws Exception {
        int[] b = s.bounds();
        for (int x = b[0]; x <= b[3]; x++) {
            if (box != null && (x < box[0] || x > box[2])) continue;
            for (int z = b[2]; z <= b[5]; z++) {
                if (box != null && (z < box[1] || z > box[3])) continue;
                for (int y = b[1]; y <= Math.min(b[4], yMax); y++) {
                    String st = s.get(x, y, z);
                    if (st == null || B.isAir(st)) continue;
                    w.write(x + " " + y + " " + z + " " + st + "\n");
                }
            }
        }
    }
}
