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
            for (int i = 0; i < g.parcels; i++) if (upto[i] > 0) props(w, g, i, Draw.props(first(upto[i]), i * 1.3));
        }
        System.out.println("campus : " + (System.currentTimeMillis() - t0) + " ms, " + s.count() + " blocs");
        System.out.println(Check.run(s));
        SchemWriter.write(s, new File(out, "campus.schem"));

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
                props(w, g, 0, sansToit(Draw.props(all, f * 0.4)));
            }
            if (f == 0) {
                try (BufferedWriter w = new BufferedWriter(new FileWriter(new File(out, "studio_complet.txt")))) {
                    dump(one, w, null, Integer.MAX_VALUE);
                    props(w, g, 0, Draw.props(all, 0));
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
                props(w, g, 0, sansToit(Draw.props(b, 0)));
            }
        }
    }

    /** Objets sous le plafond seulement (vues sans toit). */
    static List<Draw.Prop> sansToit(List<Draw.Prop> l) {
        return l.stream().filter(p -> p.y() < Defs.CEIL).toList();
    }

    static Set<String> first(int k) {
        Set<String> b = new HashSet<>();
        for (int i = 0; i < k; i++) b.add(Defs.PURCHASES.get(i).id());
        return b;
    }

    static void props(BufferedWriter w, Geo g, int parcel, List<Draw.Prop> l) throws Exception {
        for (Draw.Prop p : l) {
            StringBuilder sb = new StringBuilder("box ").append(p.color()).append(' ').append(p.glow() ? 1 : 0);
            for (int i = 0; i < 8; i++) {
                double u = p.u() + ((i & 1) != 0 ? p.du() : 0), y = p.y() + ((i & 2) != 0 ? p.dy() : 0), v = p.v() + ((i & 4) != 0 ? p.dv() : 0);
                sb.append(' ').append(String.format(java.util.Locale.ROOT, "%.3f %.3f %.3f", g.wxd(parcel, u, v), y, g.wzd(parcel, u, v)));
            }
            w.write(sb.append('\n').toString());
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
