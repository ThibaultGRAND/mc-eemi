package fr.eemicraft.casino;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Modele de la course de chevaux (sans Bukkit : teste hors serveur). Meme modele que outils/chevaux/sim_chevaux.py,
 * voir CHEVAUX.md §4 et §5. Une course = 13 segments ; chaque cheval a un rythme lisse qui varie a chaque segment.
 * Les cotes viennent d'un grand nombre de courses simulees ; la course reelle est tiree avec le meme modele.
 */
final class CourseModel {
    static final int SEG = 13;
    static final String[] TERRAINS = {"sec", "souple", "lourd"};

    /** Parametres (config chevaux.modele.*). */
    static final class Params {
        double length = 260, vBase = 7.6, vGain = 0.55, departA = 1.0, departB = 0.5, fatigueStart = 0.55, fatigueMax = 0.06,
                forme = 0.015, terrain = 0.015, noise = 0.045, incident = 0.03, incidentLoss = 0.08, day = 0.012;
    }

    /** Stats d'un partant (copie figee au moment des cotes). */
    record Runner(int vitesse, int endurance, int depart, int forme, String terrain) {
    }

    /** Une course tiree : temps de passage cumules (s) a la fin de chaque segment, t[i][0] = sortie des stalles. */
    record Run(double[][] t, int[] order, int gene, int geneSeg) {
        double finish(int i) {
            return t[i][SEG];
        }
    }

    /** Probabilites estimees et cotes d'une course. */
    static final class Odds {
        final int n;
        final int samples;
        final double[] pWin, pPlace;
        final Map<Long, Double> pCouple = new HashMap<>(), pTierce = new HashMap<>();
        final double[] win, place;
        final Map<Long, Double> couple = new HashMap<>(), tierce = new HashMap<>();

        Odds(int n, int samples) {
            this.n = n;
            this.samples = samples;
            pWin = new double[n];
            pPlace = new double[n];
            win = new double[n];
            place = new double[n];
        }

        double couple(int a, int b) {
            return couple.getOrDefault(keyCouple(a, b), 0.0);
        }

        double tierce(int a, int b, int c) {
            return tierce.getOrDefault(keyTierce(a, b, c), 0.0);
        }
    }

    static long keyCouple(int a, int b) {
        return Math.min(a, b) * 16L + Math.max(a, b);
    }

    static long keyTierce(int a, int b, int c) {
        return (a * 16L + b) * 16L + c;
    }

    /** Retours vises, prudence (ecarts types) et cotes max par pari (config chevaux.retour / cote-max). */
    static final class Pay {
        double rWin = 0.97, rPlace = 0.96, rCouple = 0.96, rTierce = 0.93;
        double kWin = 2, kPlace = 2, kCouple = 2, kTierce = 3;
        double maxWin = 150, maxPlace = 25, maxCouple = 500, maxTierce = 2000;
    }

    private final Params p;

    CourseModel(Params p) {
        this.p = p;
    }

    private double speed(Runner r, String terrain, double dayForm) {
        double v = p.vBase + p.vGain * r.vitesse() / 100.0;
        v *= 1 + p.forme * r.forme() / 3.0;
        int ti = idx(terrain), pi = idx(r.terrain());
        if (ti == pi) {
            v *= 1 + p.terrain;
        } else if (Math.abs(ti - pi) == 2) {
            v *= 1 - p.terrain;
        }
        return v * dayForm;
    }

    static int idx(String terrain) {
        for (int i = 0; i < TERRAINS.length; i++) {
            if (TERRAINS[i].equals(terrain)) {
                return i;
            }
        }
        return 1;
    }

    /** Tire une course. gene = indice du cheval gene (ou -1, pour le commentaire : le premier gene vu). */
    Run run(List<Runner> field, String terrain, Random rnd) {
        int n = field.size();
        double[][] t = new double[n][SEG + 1];
        double[] fin = new double[n];
        int geneHorse = -1, geneSeg = -1;
        double segLen = p.length / SEG;
        for (int i = 0; i < n; i++) {
            Runner r = field.get(i);
            double v = speed(r, terrain, 1 + rnd.nextGaussian() * p.day);
            double time = p.departA - p.departB * r.depart() / 100.0;
            int gene = rnd.nextDouble() < p.incident ? rnd.nextInt(SEG) : -1;
            if (gene >= 0 && geneHorse < 0) {
                geneHorse = i;
                geneSeg = gene;
            }
            double rythme = 0;
            t[i][0] = time;
            for (int s = 0; s < SEG; s++) {
                rythme = 0.5 * rythme + rnd.nextGaussian() * p.noise;
                double d0 = s / (double) SEG;
                double fat = d0 > p.fatigueStart ? p.fatigueMax * (1 - r.endurance() / 100.0) * (d0 - p.fatigueStart) / (1 - p.fatigueStart) : 0;
                double vs = v * (1 + rythme) * (1 - fat) * (s == gene ? 1 - p.incidentLoss : 1);
                time += segLen / Math.max(0.5, vs);
                t[i][s + 1] = time;
            }
            fin[i] = time;
        }
        Integer[] o = new Integer[n];
        for (int i = 0; i < n; i++) {
            o[i] = i;
        }
        Arrays.sort(o, (a, b) -> Double.compare(fin[a], fin[b]));
        int[] order = new int[n];
        for (int i = 0; i < n; i++) {
            order[i] = o[i];
        }
        return new Run(t, order, geneHorse, geneSeg);
    }

    /** Ordre d'arrivee seul (plus rapide : pas de tableau des temps). */
    private void order3(List<Runner> field, String terrain, Random rnd, double[] v, double[] t0, double[][] fat, int[] out) {
        int n = field.size();
        double segLen = p.length / SEG;
        double b1 = Double.MAX_VALUE, b2 = Double.MAX_VALUE, b3 = Double.MAX_VALUE;
        int i1 = -1, i2 = -1, i3 = -1;
        for (int i = 0; i < n; i++) {
            double vi = v[i] * (1 + rnd.nextGaussian() * p.day);
            double time = t0[i];
            int gene = rnd.nextDouble() < p.incident ? rnd.nextInt(SEG) : -1;
            double rythme = 0;
            for (int s = 0; s < SEG; s++) {
                rythme = 0.5 * rythme + rnd.nextGaussian() * p.noise;
                double vs = vi * (1 + rythme) * (1 - fat[i][s]) * (s == gene ? 1 - p.incidentLoss : 1);
                time += segLen / Math.max(0.5, vs);
            }
            if (time < b1) {
                b3 = b2; i3 = i2; b2 = b1; i2 = i1; b1 = time; i1 = i;
            } else if (time < b2) {
                b3 = b2; i3 = i2; b2 = time; i2 = i;
            } else if (time < b3) {
                b3 = time; i3 = i;
            }
        }
        out[0] = i1;
        out[1] = i2;
        out[2] = i3;
    }

    /** Estime les probabilites sur `samples` courses puis calcule les cotes. */
    Odds odds(List<Runner> field, String terrain, int samples, Pay pay, long seed) {
        int n = field.size();
        Random rnd = new Random(seed);
        double[] v = new double[n], t0 = new double[n];
        double[][] fat = new double[n][SEG];
        for (int i = 0; i < n; i++) {
            Runner r = field.get(i);
            v[i] = speed(r, terrain, 1.0);
            t0[i] = p.departA - p.departB * r.depart() / 100.0;
            for (int s = 0; s < SEG; s++) {
                double d0 = s / (double) SEG;
                fat[i][s] = d0 > p.fatigueStart ? p.fatigueMax * (1 - r.endurance() / 100.0) * (d0 - p.fatigueStart) / (1 - p.fatigueStart) : 0;
            }
        }
        long[] win = new long[n], place = new long[n];
        long[] cp = new long[16 * 16], tc = new long[16 * 16 * 16];
        int[] o = new int[3];
        for (int k = 0; k < samples; k++) {
            order3(field, terrain, rnd, v, t0, fat, o);
            win[o[0]]++;
            place[o[0]]++;
            place[o[1]]++;
            place[o[2]]++;
            cp[(int) keyCouple(o[0], o[1])]++;
            tc[(int) keyTierce(o[0], o[1], o[2])]++;
        }
        Odds od = new Odds(n, samples);
        for (int i = 0; i < n; i++) {
            od.pWin[i] = win[i] / (double) samples;
            od.pPlace[i] = place[i] / (double) samples;
            od.win[i] = cote(od.pWin[i], pay.rWin, pay.kWin, pay.maxWin, samples);
            od.place[i] = cote(od.pPlace[i], pay.rPlace, pay.kPlace, pay.maxPlace, samples);
        }
        for (int a = 0; a < n; a++) {
            for (int b = a + 1; b < n; b++) {
                long key = keyCouple(a, b);
                double pmc = cp[(int) key] / (double) samples;
                double ph = harvilleCouple(od.pWin, a, b);
                double pe = smooth(pmc, ph, samples);
                od.pCouple.put(key, pe);
                od.couple.put(key, cote(pe, pay.rCouple, pay.kCouple, pay.maxCouple, samples));
            }
        }
        for (int a = 0; a < n; a++) {
            for (int b = 0; b < n; b++) {
                for (int c = 0; c < n; c++) {
                    if (a == b || a == c || b == c) {
                        continue;
                    }
                    long key = keyTierce(a, b, c);
                    double pmc = tc[(int) key] / (double) samples;
                    double pe = smooth(pmc, harvilleTierce(od.pWin, a, b, c), samples);
                    od.pTierce.put(key, pe);
                    od.tierce.put(key, cote(pe, pay.rTierce, pay.kTierce, pay.maxTierce, samples));
                }
            }
        }
        return od;
    }

    static double harvilleCouple(double[] pw, int a, int b) {
        double x = pw[a] < 1 ? pw[a] * pw[b] / (1 - pw[a]) : 0;
        double y = pw[b] < 1 ? pw[b] * pw[a] / (1 - pw[b]) : 0;
        return x + y;
    }

    static double harvilleTierce(double[] pw, int a, int b, int c) {
        double d1 = 1 - pw[a], d2 = 1 - pw[a] - pw[b];
        if (d1 <= 0 || d2 <= 0) {
            return 0;
        }
        return pw[a] * pw[b] / d1 * pw[c] / d2;
    }

    /** Combinaisons rares (< 50 tirages) : melange avec Harville. */
    static double smooth(double pmc, double ph, int samples) {
        double w = Math.min(1.0, pmc * samples / 50.0);
        return w * pmc + (1 - w) * ph;
    }

    /** Cote = retour / proba prudente, arrondie au dixieme inferieur (centieme sous 2), entre 1,01 et le plafond. */
    static double cote(double prob, double ret, double k, double max, int samples) {
        double pr = prob + k * Math.sqrt(Math.max(prob, 1.0 / samples) * (1 - Math.min(prob, 1)) / samples);
        if (pr <= 0) {
            return max;
        }
        double raw = ret / pr;
        if (raw < 1.01) {
            return 0;
        }
        double c = raw < 2 ? Math.floor(raw * 100 + 1e-9) / 100 : Math.floor(raw * 10 + 1e-9) / 10;
        return Math.max(1.01, Math.min(max, c));
    }

    /** Position (fraction 0..1 de la course) d'un cheval a l'instant t (s) ; > 1 apres l'arrivee (il continue). */
    static double fraction(double[] times, double t) {
        if (t <= times[0]) {
            return 0;
        }
        for (int s = 0; s < SEG; s++) {
            if (t <= times[s + 1]) {
                double a = (t - times[s]) / (times[s + 1] - times[s]);
                return (s + a) / SEG;
            }
        }
        // apres l'arrivee : il ralentit (vitesse du dernier segment, divisee par 2 en 4 s, puis au pas)
        double lastSpeed = (1.0 / SEG) / (times[SEG] - times[SEG - 1]);
        double dt = t - times[SEG];
        double slow = Math.min(dt, 4.0);
        double f = 1 + lastSpeed * (slow - slow * slow / 16.0);
        if (dt > 4) {
            f += lastSpeed * 0.3 * (dt - 4);
        }
        return f;
    }

    /** Liste des partants : outil de test. */
    static List<Runner> runners(int[][] s, String[] terr) {
        List<Runner> l = new ArrayList<>();
        for (int i = 0; i < s.length; i++) {
            l.add(new Runner(s[i][0], s[i][1], s[i][2], s[i][3], terr[i]));
        }
        return l;
    }
}
