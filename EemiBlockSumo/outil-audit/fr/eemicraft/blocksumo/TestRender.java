package fr.eemicraft.blocksumo;

import fr.eemicraft.blocksumo.build.RecordingSink;
import fr.eemicraft.blocksumo.build.SchemWriter;
import java.io.File;
import java.io.PrintWriter;
import java.util.TreeMap;

/**
 * Hors jar : dessine l'arene en memoire, ecrit un vidage « x y z etat » (pour render_iso.py), un .schem (analyze.py)
 * et la liste des etats utilises avec leur nombre (pour la verification contre le jar client).
 * usage : TestRender <dossier de sortie> [arene|jeu]  (« jeu » = sans salle d'attente ni decor lointain au-dela de 26)
 */
public final class TestRender {
    public static void main(String[] args) throws Exception {
        File dir = new File(args[0]);
        dir.mkdirs();
        boolean jeu = args.length > 1 && args[1].equals("jeu");
        RecordingSink s = new RecordingSink();
        Arena.build(s);
        int[] b = s.bounds();
        TreeMap<String, Integer> states = new TreeMap<>();
        try (PrintWriter w = new PrintWriter(new File(dir, jeu ? "jeu.txt" : "arene.txt"), "UTF-8")) {
            for (int x = b[0]; x <= b[3]; x++) {
                for (int y = b[1]; y <= b[4]; y++) {
                    for (int z = b[2]; z <= b[5]; z++) {
                        String st = s.get(x, y, z);
                        if (s.isAir(x, y, z)) {
                            continue;
                        }
                        if (jeu && (y > Arena.WY - 12 || Math.hypot(x, z) > 26)) {
                            continue;
                        }
                        w.println(x + " " + y + " " + z + " " + st);
                        states.merge(st, 1, Integer::sum);
                    }
                }
            }
        }
        try (PrintWriter w = new PrintWriter(new File(dir, "etats.txt"), "UTF-8")) {
            states.forEach((k, v) -> w.println(v + " " + k));
        }
        SchemWriter.write(s, new File(dir, "blocksumo.schem"));
        System.out.println("blocs " + s.count() + ", etats " + states.size() + ", boite " + java.util.Arrays.toString(b));
        int n = 0;
        for (int[] st : Arena.starts()) {
            String under = s.get(st[0], st[1], st[2]);
            boolean ok = !s.isAir(st[0], st[1], st[2]) && s.isAir(st[0], st[1] + 1, st[2]) && s.isAir(st[0], st[1] + 2, st[2]);
            if (!ok) {
                System.out.println("DEPART INVALIDE " + java.util.Arrays.toString(st) + " sous=" + under);
                n++;
            }
        }
        System.out.println("departs : " + Arena.starts().size() + ", invalides " + n);
    }
}
