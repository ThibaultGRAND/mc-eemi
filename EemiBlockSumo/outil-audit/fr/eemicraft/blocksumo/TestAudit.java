package fr.eemicraft.blocksumo;

import fr.eemicraft.blocksumo.build.Audit;
import fr.eemicraft.blocksumo.build.Check;
import fr.eemicraft.blocksumo.build.RecordingSink;
import fr.eemicraft.blocksumo.build.SchemWriter;
import java.io.File;
import java.nio.file.Path;

/** Controle hors serveur de l'arene (etats, escaliers, supports) + .schem pour analyze.py. Hors jar. */
public final class TestAudit {
    public static void main(String[] args) throws Exception {
        Path json = Path.of(args[0]);
        int total = 0;
        for (int h : new int[]{0}) {
            RecordingSink s = new RecordingSink();
            Arena.build(s);
            Audit a = new Audit(s);
            a.run(json);
            System.out.print(a.report("block sumo H" + h));
            total += a.total();
            if (h == 0) {
                System.out.println(Check.run(s));
                File out = new File(System.getProperty("out", "."), "blocksumo.schem");
                SchemWriter.write(s, out);
                System.out.println("schem : " + out + " ops " + s.operations() + " palette " + s.paletteSize());
            }
        }
        System.out.println("TOTAL " + total);
        System.exit(total == 0 ? 0 : 2);
    }
}
