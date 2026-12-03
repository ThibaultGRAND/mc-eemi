package fr.eemicraft.casino;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Test hors serveur de la course de chevaux :
 * 1) geometrie : Hippodrome.at(s, r) reste sur la piste (distance a l'axe = r) tout le tour, pas de saut entre deux ticks ;
 * 2) cotes : retour reel au joueur, mesure sur des courses tirees a part (autre graine), pour chaque type de pari
 *    (moyenne sur toutes les combinaisons et meilleur pari possible).
 * java -cp ... fr.eemicraft.casino.TestCourse [courses]
 */
public final class TestCourse {
    public static void main(String[] a) {
        geometry();
        int races = a.length > 0 ? Integer.parseInt(a[0]) : 20;
        odds(races);
    }

    static void geometry() {
        double maxErr = 0, maxJump = 0;
        double[] prev = null;
        for (double r : new double[]{Hippodrome.lane(0), Hippodrome.lane(7)}) {
            prev = null;
            for (double s = -2; s <= Hippodrome.P + 2; s += 0.05) {
                double[] p = Hippodrome.at(s, r);
                double d = HippoBuilder.dist(p[0] + 0, p[1] + 0);
                maxErr = Math.max(maxErr, Math.abs(d - r));
                if (d < HippoBuilder.RI || d > HippoBuilder.RO) {
                    System.out.println("HORS PISTE s=" + s + " r=" + r + " d=" + d);
                    return;
                }
                if (prev != null) {
                    maxJump = Math.max(maxJump, Math.hypot(p[0] - prev[0], p[1] - prev[1]));
                }
                prev = p;
            }
        }
        double[] start = Hippodrome.at(Hippodrome.s(0), Hippodrome.lane(3));
        double[] fin = Hippodrome.at(Hippodrome.s(1), Hippodrome.lane(3));
        System.out.printf("Geometrie : P=%.1f, ecart a l'axe max %.4f, saut max %.3f (pas 0,05), depart x=%.2f z=%.2f, arrivee x=%.2f z=%.2f, couloir 7 r=%.2f (RO %d)%n",
                Hippodrome.P, maxErr, maxJump, start[0], start[1], fin[0], fin[1], Hippodrome.lane(7), HippoBuilder.RO);
    }

    static void odds(int races) {
        Random r = new Random(7);
        CourseModel m = new CourseModel(new CourseModel.Params());
        CourseModel.Pay pay = new CourseModel.Pay();
        double[] sumAvg = new double[4], best = new double[4], sumBest = new double[4];
        int fav = 0;
        long t0 = System.currentTimeMillis();
        for (int k = 0; k < races; k++) {
            List<CourseModel.Runner> field = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                int v = 45 + r.nextInt(51), e = 45 + r.nextInt(51), d = 45 + r.nextInt(51);
                field.add(new CourseModel.Runner(v, e, d, r.nextInt(7) - 3, CourseModel.TERRAINS[r.nextInt(3)]));
            }
            String terr = CourseModel.TERRAINS[r.nextInt(3)];
            CourseModel.Odds o = m.odds(field, terr, 200000, pay, r.nextLong());
            CourseModel.Odds truth = m.odds(field, terr, 400000, pay, r.nextLong());
            int f = 0;
            for (int i = 1; i < 8; i++) {
                if (o.win[i] < o.win[f]) {
                    f = i;
                }
            }
            if (truth.pWin[f] == max(truth.pWin)) {
                fav++;
            }
            // retours : proba "vraie" (autre tirage, 2x plus grand) x cote
            double[] avg = new double[4], bst = new double[4];
            int[] cnt = new int[4];
            for (int i = 0; i < 8; i++) {
                double rw = truth.pWin[i] * o.win[i], rp = truth.pPlace[i] * o.place[i];
                avg[0] += rw * truth.pWin[i];
                avg[1] += rp * truth.pPlace[i];
                bst[0] = Math.max(bst[0], rw);
                bst[1] = Math.max(bst[1], rp);
            }
            double sw = 0, sp = 0;
            for (int i = 0; i < 8; i++) {
                sw += truth.pWin[i];
                sp += truth.pPlace[i];
            }
            avg[0] /= sw;
            avg[1] /= sp;
            double sc = 0, st = 0;
            for (int i = 0; i < 8; i++) {
                for (int j = i + 1; j < 8; j++) {
                    double p = truth.pCouple.getOrDefault(CourseModel.keyCouple(i, j), 0.0);
                    double rc = p * o.couple(i, j);
                    avg[2] += rc * p;
                    sc += p;
                    if (p * 200000 > 200) {
                        bst[2] = Math.max(bst[2], rc);
                    }
                    for (int l = 0; l < 8; l++) {
                        if (l == i || l == j) {
                            continue;
                        }
                        for (int[] q : new int[][]{{i, j, l}, {j, i, l}}) {
                            double pt = truth.pTierce.getOrDefault(CourseModel.keyTierce(q[0], q[1], q[2]), 0.0);
                            double rt = pt * o.tierce(q[0], q[1], q[2]);
                            avg[3] += rt * pt;
                            st += pt;
                            if (pt * 400000 > 400) {
                                bst[3] = Math.max(bst[3], rt);
                            }
                        }
                    }
                }
            }
            avg[2] /= sc;
            avg[3] /= st;
            for (int t = 0; t < 4; t++) {
                sumAvg[t] += avg[t];
                sumBest[t] += bst[t];
                best[t] = Math.max(best[t], bst[t]);
            }
        }
        String[] names = {"gagnant", "place", "couple", "tierce"};
        for (int t = 0; t < 4; t++) {
            System.out.printf("%-8s retour moyen (pondere par les paris) %.1f %%, meilleur pari moyen %.1f %%, meilleur pari max %.1f %%%n", names[t],
                    100 * sumAvg[t] / races, 100 * sumBest[t] / races, 100 * best[t]);
        }
        System.out.printf("Favori des cotes = vrai favori dans %d/%d courses ; %d ms par course (cotes 200k + 400k)%n", fav, races,
                (System.currentTimeMillis() - t0) / races);
    }

    static double max(double[] v) {
        double m = v[0];
        for (double x : v) {
            m = Math.max(m, x);
        }
        return m;
    }
}
