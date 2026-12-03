package fr.eemicraft.casino;

import fr.eemicraft.casino.build.B;
import fr.eemicraft.casino.build.Check;
import fr.eemicraft.casino.build.RecordingSink;
import fr.eemicraft.casino.build.SchemWriter;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileWriter;
import java.util.Locale;

/**
 * Hors jar. Construit la salle du casino puis l'hippodrome dans un RecordingSink, ecrit :
 * hippo.txt (vidage « x y z etat » + chevaux en boites, pour render_iso.py), hippo.schem (pour analyze.py).
 * Usage : TestHippo <dossier> [distance de course en blocs pour la photo, defaut 6]
 */
public final class TestHippo {
    static final String[] SILKS = {"minecraft:red_wool", "minecraft:blue_wool", "minecraft:yellow_wool", "minecraft:lime_wool",
            "minecraft:white_wool", "minecraft:magenta_wool", "minecraft:orange_wool", "minecraft:cyan_wool"};
    static final String[] COATS = {"minecraft:brown_terracotta", "minecraft:black_concrete", "minecraft:white_concrete",
            "minecraft:orange_terracotta", "minecraft:gray_terracotta", "minecraft:brown_concrete", "minecraft:light_gray_concrete",
            "minecraft:terracotta"};

    public static void main(String[] a) throws Exception {
        File out = new File(a.length > 0 ? a[0] : "out");
        out.mkdirs();
        double at = a.length > 1 ? Double.parseDouble(a[1]) : 6;
        RecordingSink r = new RecordingSink();
        long t0 = System.currentTimeMillis();
        new Builder(r, true).build();
        HippoBuilder hb = new HippoBuilder(r);
        hb.build();
        System.out.println("hippodrome : " + hb.cells + " cases, " + (System.currentTimeMillis() - t0) + " ms");
        System.out.println("tour de piste (corde + 0,8) : " + String.format(Locale.ROOT, "%.1f", HippoBuilder.perimeter(HippoBuilder.RI + 0.8)) + " blocs");
        // .schem de l'hippodrome seul (sans la salle)
        RecordingSink h = new RecordingSink();
        int[] b = r.bounds();
        for (int x = HippoBuilder.X1; x <= HippoBuilder.X2; x++)
            for (int z = HippoBuilder.Z1; z <= HippoBuilder.Z2; z++)
                for (int y = HippoBuilder.F - 1; y <= b[4]; y++) {
                    String st = r.get(x, y, z);
                    if (st != null && !B.isAir(st)) h.set(x, y, z, st);
                }
        SchemWriter.write(h, new File(out, "hippo.schem"));
        System.out.println(Check.run(h));
        try (BufferedWriter w = new BufferedWriter(new FileWriter(new File(out, "hippo.txt")))) {
            for (int x = b[0]; x <= b[3]; x++)
                for (int z = b[2]; z <= b[5]; z++)
                    for (int y = Math.max(b[1], HippoBuilder.F - 1); y <= b[4]; y++) {
                        String st = r.get(x, y, z);
                        if (st == null || B.isAir(st) || hidden(r, x, y, z)) continue;
                        w.write(x + " " + y + " " + z + " " + st + "\n");
                    }
        }
        // coupe de la salle des paris : tribune arasee en y 104
        try (BufferedWriter w = new BufferedWriter(new FileWriter(new File(out, "salle.txt")))) {
            for (int x = -40; x <= 40; x++)
                for (int z = 26; z <= 58; z++)
                    for (int y = HippoBuilder.F - 1; y <= HippoBuilder.F + 4; y++) {
                        String st = r.get(x, y, z);
                        if (st == null || B.isAir(st) || hidden(r, x, y, z) && y < HippoBuilder.F + 4) continue;
                        w.write(x + " " + y + " " + z + " " + st + "\n");
                    }
        }
        try (BufferedWriter w = new BufferedWriter(new FileWriter(new File(out, "hippo.txt"), true))) {
            // 8 chevaux a l'instant de la photo, en peloton (ecarts de 0 a 5 blocs)
            double[] gap = {0, 0.6, 1.5, 2.1, 2.6, 3.4, 4.2, 5.0};
            int[] lane = {2, 0, 4, 1, 6, 3, 5, 7};
            for (int i = 0; i < 8; i++) {
                double rr = HippoBuilder.RI + 0.8 + lane[i] * 1.05;
                double[] p = HippoBuilder.alongD(at - gap[i], rr);
                horse(w, p[0], p[2], p[1], COATS[i], SILKS[i]);
            }
        }
    }

    static boolean hidden(RecordingSink r, int x, int y, int z) {
        int[][] nb = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        for (int[] d : nb) {
            String s = r.get(x + d[0], y + d[1], z + d[2]);
            if (s == null || !B.isSolid(s)) return false;
        }
        return true;
    }

    /** Cheval schematique : corps, cou + tete, jockey (casaque) ; cap en degres (yaw Minecraft). */
    static void horse(BufferedWriter w, double x, double yaw, double z, String coat, String silk) throws Exception {
        double f = HippoBuilder.F + 1;
        box(w, x, z, yaw, -0.75, 0.75, -0.32, 0.32, f + 0.75, f + 1.45, coat);       // corps
        box(w, x, z, yaw, 0.55, 1.05, -0.2, 0.2, f + 1.2, f + 2.0, coat);            // cou
        box(w, x, z, yaw, 0.85, 1.45, -0.18, 0.18, f + 1.75, f + 2.1, coat);         // tete
        for (double dx : new double[]{-0.55, 0.5}) for (double dz : new double[]{-0.2, 0.12})
            box(w, x, z, yaw, dx, dx + 0.14, dz, dz + 0.1, f, f + 0.75, coat);       // jambes
        box(w, x, z, yaw, -0.15, 0.25, -0.22, 0.22, f + 1.45, f + 2.15, silk);       // jockey
        box(w, x, z, yaw, 0.0, 0.3, -0.15, 0.15, f + 2.15, f + 2.45, silk);          // toque
    }

    /** Boite dans le repere du cheval (u vers l'avant, v a droite), tournee selon le cap. */
    static void box(BufferedWriter w, double x, double z, double yaw, double u1, double u2, double v1, double v2, double y1, double y2,
                    String st) throws Exception {
        double r = Math.toRadians(yaw);
        // yaw Minecraft : 0 = sud (+z), -90 = est (+x)
        double fx = -Math.sin(r), fz = Math.cos(r);
        double rx = -fz, rz = fx;
        StringBuilder sb = new StringBuilder("box ").append(st).append(" 0");
        for (int ix = 0; ix < 2; ix++)
            for (int iy = 0; iy < 2; iy++)
                for (int iz = 0; iz < 2; iz++) {
                    double u = ix == 0 ? u1 : u2, v = iz == 0 ? v1 : v2, y = iy == 0 ? y1 : y2;
                    sb.append(String.format(Locale.ROOT, " %.3f %.3f %.3f", x + fx * u + rx * v, y, z + fz * u + rz * v));
                }
        w.write(sb.append('\n').toString());
    }
}
