package fr.eemicraft.casino;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.logging.Logger;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

/**
 * Ecurie de l'hippodrome : 16 chevaux aux stats persistantes (plugins/EemiCasino/chevaux.yml), creee au premier
 * demarrage avec une graine fixe, modifiable a la main ensuite. La forme change chaque jour (heure de Paris).
 */
final class Ecurie {
    static final String[] NAMES = {"Éclair de Lune", "Tonnerre Noir", "Jackpot Royal", "Roi de Cœur", "As de Pique", "Belle de Nuit",
            "Mistral Gagnant", "Baron Rouge", "Flamme d'Or", "Ombre Fugitive", "Comète Bleue", "Brise Marine", "Fleur de Lys", "Chance",
            "Tempête de Sable", "Dernier Carré"};
    /** Robes : couleur et marques (noms de org.bukkit.entity.Horse.Color / Style). */
    static final String[] COLORS = {"WHITE", "BLACK", "CHESTNUT", "DARK_BROWN", "BLACK", "GRAY", "CREAMY", "CHESTNUT", "BROWN", "BLACK", "GRAY",
            "WHITE", "CREAMY", "BROWN", "CHESTNUT", "DARK_BROWN"};
    static final String[] STYLES = {"NONE", "WHITE", "NONE", "WHITE_DOTS", "NONE", "BLACK_DOTS", "WHITE", "NONE", "WHITEFIELD", "NONE", "WHITE",
            "NONE", "WHITE_DOTS", "WHITE", "NONE", "WHITEFIELD"};
    /** Casaques : couleur du corps, couleur de la toque (RGB). */
    static final int[][] SILKS = {{0x2E6BD6, 0xF2F2F2}, {0x1C1C1C, 0xD8A62A}, {0xD8A62A, 0xB3121F}, {0xB3121F, 0xF2F2F2}, {0x111111, 0xF2F2F2},
            {0x6B2C8F, 0xE8C8F0}, {0x2E9E4F, 0xF2D23C}, {0xB3121F, 0x111111}, {0xE8A21A, 0x6E3B10}, {0x3A3A48, 0x9AA0B4}, {0x3C8FE0, 0x16336B},
            {0x23A6A0, 0xF2F2F2}, {0xF2F2F2, 0x2E6BD6}, {0x8CC8F0, 0xF2D23C}, {0xC98A3A, 0xF2E3B5}, {0x5A8C2A, 0xD8A62A}};

    static final class Cheval {
        String id, name, color, style, terrain;
        /** Proprietaire affiche sur la fiche (vide = aucun). */
        String owner = "";
        int silk1, silk2;
        int vitesse, endurance, depart, forme;
        int courses, victoires, places;
        /** Jetons verses aux parieurs grace a lui. */
        long rapporte;
        /** Numero de la derniere course courue (rotation des partants). */
        long last;
        /** 10 dernieres courses, la plus recente en premier : "place|terrain|cote" (place 0 = non classe). */
        final List<String> history = new ArrayList<>();

        CourseModel.Runner runner() {
            return new CourseModel.Runner(vitesse, endurance, depart, forme, terrain);
        }

        /** Musique a la PMU : places des 6 dernieres courses (0 = au-dela de la 9e). */
        String musique() {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < history.size() && i < 6; i++) {
                int place = Integer.parseInt(history.get(i).split("\\|")[0]);
                sb.append(place == 0 ? "0" : String.valueOf(place)).append("p ");
            }
            return sb.length() == 0 ? "inédit" : sb.toString().trim();
        }
    }

    final Map<String, Cheval> horses = new LinkedHashMap<>();
    long raceNumber;
    String formeDate = "";
    /** Derniers resultats : "numero|terrain|nom1,nom2,nom3". */
    final List<String> results = new ArrayList<>();
    private final File file;
    private final Logger log;

    Ecurie(File file, Logger log) {
        this.file = file;
        this.log = log;
    }

    void load() {
        horses.clear();
        results.clear();
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        raceNumber = y.getLong("course", 0);
        formeDate = y.getString("forme-date", "");
        results.addAll(y.getStringList("resultats"));
        ConfigurationSection cs = y.getConfigurationSection("chevaux");
        if (cs != null) {
            for (String k : cs.getKeys(false)) {
                ConfigurationSection s = cs.getConfigurationSection(k);
                if (s == null) {
                    continue;
                }
                Cheval c = new Cheval();
                c.id = k;
                c.name = s.getString("nom", k);
                c.color = s.getString("robe", "BROWN");
                c.style = s.getString("marques", "NONE");
                c.silk1 = parseColor(s.getString("casaque", "#B3121F"));
                c.silk2 = parseColor(s.getString("toque", "#F2F2F2"));
                c.vitesse = clamp(s.getInt("vitesse", 70), 1, 100);
                c.endurance = clamp(s.getInt("endurance", 70), 1, 100);
                c.depart = clamp(s.getInt("depart", 70), 1, 100);
                c.forme = clamp(s.getInt("forme", 0), -3, 3);
                c.terrain = s.getString("terrain", "souple");
                c.owner = s.getString("proprietaire", "");
                if (CourseModel.idx(c.terrain) == 1 && !c.terrain.equals("souple")) {
                    c.terrain = "souple";
                }
                c.courses = s.getInt("courses");
                c.victoires = s.getInt("victoires");
                c.places = s.getInt("places");
                c.rapporte = s.getLong("rapporte");
                c.last = s.getLong("derniere-course");
                c.history.addAll(s.getStringList("historique"));
                horses.put(k, c);
            }
        }
        if (horses.size() < 8) {
            Map<String, Cheval> keep = new LinkedHashMap<>(horses);
            create();
            horses.putAll(keep);
            save();
            log.info("Ecurie de l'hippodrome creee : " + horses.size() + " chevaux.");
        }
    }

    /** Ecurie par defaut (graine fixe) : stats 45..95, une reference forte par stat, aucun cheval parfait. */
    private void create() {
        Random r = new Random(20261203L);
        horses.clear();
        for (int i = 0; i < NAMES.length; i++) {
            Cheval c = new Cheval();
            c.id = "c" + (i + 1);
            c.name = NAMES[i];
            c.color = COLORS[i];
            c.style = STYLES[i];
            c.silk1 = SILKS[i][0];
            c.silk2 = SILKS[i][1];
            // total des 3 stats entre 180 et 230 : chacun a un point fort et un point faible
            do {
                c.vitesse = 45 + r.nextInt(51);
                c.endurance = 45 + r.nextInt(51);
                c.depart = 45 + r.nextInt(51);
            } while (c.vitesse + c.endurance + c.depart < 180 || c.vitesse + c.endurance + c.depart > 230);
            c.terrain = CourseModel.TERRAINS[r.nextInt(3)];
            c.forme = r.nextInt(5) - 2;
            if (c.name.equals("Chance")) {
                // le cheval de Clarisse : un peu au-dessus des autres (total 234, sans stat a 95)
                c.vitesse = 82;
                c.endurance = 78;
                c.depart = 74;
                c.owner = "Clarisse";
            }
            horses.put(c.id, c);
        }
    }

    void save() {
        YamlConfiguration y = new YamlConfiguration();
        y.options().setHeader(List.of("Ecurie de l'hippodrome (EemiCasino). Modifiable serveur arrete ou suivi de /casino admin chevaux reload.",
                "Stats de 1 a 100 (vitesse, endurance, depart), forme -3..+3 (change chaque jour), terrain : sec, souple ou lourd.",
                "robe : WHITE, CREAMY, CHESTNUT, BROWN, BLACK, GRAY, DARK_BROWN ; marques : NONE, WHITE, WHITEFIELD, WHITE_DOTS, BLACK_DOTS."));
        y.set("course", raceNumber);
        y.set("forme-date", formeDate);
        y.set("resultats", results);
        for (Cheval c : horses.values()) {
            String b = "chevaux." + c.id + ".";
            y.set(b + "nom", c.name);
            y.set(b + "robe", c.color);
            y.set(b + "marques", c.style);
            y.set(b + "casaque", String.format("#%06X", c.silk1));
            y.set(b + "toque", String.format("#%06X", c.silk2));
            y.set(b + "vitesse", c.vitesse);
            y.set(b + "endurance", c.endurance);
            y.set(b + "depart", c.depart);
            y.set(b + "forme", c.forme);
            y.set(b + "terrain", c.terrain);
            if (!c.owner.isEmpty()) {
                y.set(b + "proprietaire", c.owner);
            }
            y.set(b + "courses", c.courses);
            y.set(b + "victoires", c.victoires);
            y.set(b + "places", c.places);
            y.set(b + "rapporte", c.rapporte);
            y.set(b + "derniere-course", c.last);
            y.set(b + "historique", c.history);
        }
        try {
            file.getParentFile().mkdirs();
            y.save(file);
        } catch (IOException e) {
            log.warning("Sauvegarde de l'ecurie impossible : " + e.getMessage());
        }
    }

    /** Nouvelle forme du jour : marche aleatoire de +-1, bornee a -3..+3. Renvoie true si la date a change. */
    boolean updateForme(String today, Random r) {
        if (today.equals(formeDate)) {
            return false;
        }
        for (Cheval c : horses.values()) {
            int d = r.nextInt(3) - 1;
            // rappel vers 0 : une forme extreme a plus de chances de revenir
            if (Math.abs(c.forme) == 3 && r.nextBoolean()) {
                d = -Integer.signum(c.forme);
            }
            c.forme = clamp(c.forme + d, -3, 3);
        }
        formeDate = today;
        return true;
    }

    /** 8 partants : ceux qui n'ont pas couru depuis le plus longtemps sont favorises. */
    List<Cheval> draw(int n, Random r) {
        List<Cheval> pool = new ArrayList<>(horses.values());
        List<Cheval> out = new ArrayList<>();
        while (out.size() < n && !pool.isEmpty()) {
            double total = 0;
            double[] w = new double[pool.size()];
            for (int i = 0; i < pool.size(); i++) {
                long rest = Math.max(0, raceNumber - pool.get(i).last);
                w[i] = 1 + Math.min(4, rest);
                total += w[i];
            }
            double x = r.nextDouble() * total;
            int pick = pool.size() - 1;
            for (int i = 0; i < pool.size(); i++) {
                x -= w[i];
                if (x < 0) {
                    pick = i;
                    break;
                }
            }
            out.add(pool.remove(pick));
        }
        return out;
    }

    Cheval byName(String s) {
        String q = s.toLowerCase().replace('_', ' ');
        for (Cheval c : horses.values()) {
            if (c.id.equalsIgnoreCase(s) || c.name.toLowerCase().equals(q) || plain(c.name).equals(plain(q))) {
                return c;
            }
        }
        return null;
    }

    static String plain(String s) {
        return java.text.Normalizer.normalize(s.toLowerCase(), java.text.Normalizer.Form.NFD).replaceAll("[^a-z0-9]", "");
    }

    static int parseColor(String s) {
        try {
            return Integer.parseInt(s.startsWith("#") ? s.substring(1) : s, 16) & 0xFFFFFF;
        } catch (NumberFormatException e) {
            return 0xB3121F;
        }
    }

    static int clamp(int v, int a, int b) {
        return Math.max(a, Math.min(b, v));
    }
}
