package fr.eemicraft.studio;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Contenu du Tycoon Studio de jeux vidéo (sans Bukkit) : plan du studio, postes (producteurs de pixels), étapes de la
 * chaîne (multiplicateurs), ordre des achats.
 *
 * <p>Coordonnées LOCALES du lot (voir {@link Geo}) : u 0..47 le long de l'avenue, v 0..47 vers le fond ; l'avenue
 * est du côté v &lt; 0. Sol en y = FLOOR, on marche en FLOOR + 1.
 *
 * <p>Plan (v croissant = vers le fond) :
 * <ul>
 * <li>v 0..7 : parvis (portail, boutons d'achat, borne de vente = caisse) ;</li>
 * <li>v 8..15 : façade vitrée ; le garage des débuts (u 2..13) ; le hall et la boutique (u 14..30) ; la salle de tests (u 32..44) ;</li>
 * <li>v 16..17 : couloir de la chaîne (chemin de câbles au plafond) ;</li>
 * <li>v 18..33 : open space (u 3..30) et salle des serveurs (u 32..44) ;</li>
 * <li>v 35..45 : motion capture, studio son, plateau de stream, studio de cinématiques ;</li>
 * <li>toit (y FLOOR + 8) : toit-terrasse, ventilateurs, enseigne.</li>
 * </ul>
 */
public final class Defs {
    private Defs() {
    }

    // ------------------------------------------------------------------ plan

    /** Portail sur la clôture (v = 0). */
    public static final int GATE_U1 = 21, GATE_U2 = 26;
    /** Borne de vente (dalle d'or) : on encaisse en marchant dessus. */
    public static final int[] COLLECTOR = {19, 4};
    /** Emplacements des boutons d'achat, sur le parvis. */
    public static final int[][] SLOTS = {{22, 3}, {25, 3}, {22, 6}, {25, 6}};

    /** Enveloppe du bâtiment (murs compris) : u 2..45, v 8..46. Plafond y FLOOR + 8. */
    public static final int[] BAT = {2, 8, 45, 46};
    public static final int CEIL = Geo.FLOOR + 8;
    /** Garage des débuts : murs u 2..13, v 8..17, toit FLOOR + 5. */
    public static final int[] GARAGE = {2, 8, 13, 17};
    /** Hall et boutique. */
    public static final int[] HALL = {14, 9, 30, 15};
    /** Salle de tests (QA), vitrée. */
    public static final int[] QA = {32, 9, 44, 15};
    /** Open space. */
    public static final int[] OPEN = {3, 18, 30, 33};
    /** Salle des serveurs (serveurs de build puis ferme de rendu). */
    public static final int[] SERVEURS = {32, 18, 44, 33};
    /** Pièces du fond. */
    public static final int[] MOCAP = {3, 35, 15, 45};
    public static final int[] SON = {17, 35, 21, 45};
    public static final int[] STREAM = {23, 35, 31, 45};
    public static final int[] CINE = {33, 35, 44, 45};
    /** Atelier de packaging (dans le hall, à droite de l'entrée). */
    public static final int[] PACK = {26, 10, 30, 14};
    /** Plateforme de l'équipe AAA (surélevée de 1). */
    public static final int[] AAA = {23, 18, 30, 26};
    /** Coin détente. */
    public static final int[] DETENTE = {16, 29, 30, 33};

    /** Îlot de bureaux d'un poste : achat, centre (u, v), nombre de bureaux (2 ou 4). */
    public record Desk(String purchase, int u, int v, int seats) {
    }

    public static final Desk[] DESKS = {
            new Desk("stagiaire", 5, 13, 1),
            new Desk("junior", 9, 13, 1),
            new Desk("integrateur", 6, 20, 4),
            new Desk("designer", 12, 20, 4),
            new Desk("gameplay", 18, 20, 4),
            new Desk("graphiste", 6, 25, 4),
            new Desk("anim3d", 12, 25, 4),
            new Desk("reseau", 18, 25, 4),
            new Desk("ia", 9, 31, 4)};

    /**
     * Chemin de la chaîne (au plafond, y FLOOR + 6) : des postes jusqu'à la borne de vente, en passant par les tests,
     * les serveurs de build et le packaging. Les paquets de code y glissent (affichage seulement).
     */
    public static final double[][] FLOW = {
            {4.5, 17.5}, {31.5, 17.5}, {38.5, 17.5}, {38.5, 12.5}, {31.5, 12.5}, {28.5, 12.5}, {28.5, 9.5}, {19.5, 9.5}, {19.5, 5.5}};

    // ------------------------------------------------------------------ postes (producteurs)

    /** Poste : achat, nom, pixels d'un cycle, durée d'un cycle (s). */
    public record Poste(String purchase, String name, double value, double cycle) {
    }

    public static final Poste[] POSTES = {
            new Poste("stagiaire", "PC du stagiaire", 2, 4.0),
            new Poste("junior", "Poste junior", 5, 4.0),
            new Poste("integrateur", "Intégrateurs", 12, 4.5),
            new Poste("designer", "Game designers", 20, 6.0),
            new Poste("gameplay", "Devs gameplay", 30, 5.0),
            new Poste("graphiste", "Graphistes 2D", 50, 4.5),
            new Poste("anim3d", "Animateurs 3D", 75, 5.0),
            new Poste("son", "Studio son", 180, 4.0),
            new Poste("reseau", "Devs réseau", 450, 4.5),
            new Poste("ia", "Pôle moteur", 900, 5.0),
            new Poste("mocap", "Motion capture", 1100, 5.0),
            new Poste("stream", "Plateau de stream", 2600, 4.0),
            new Poste("rendu", "Ferme de rendu", 6500, 5.0),
            new Poste("aaa", "Équipe AAA", 16000, 4.5),
            new Poste("cinematiques", "Studio de cinématiques", 40000, 5.0)};

    /** Étapes de la chaîne et améliorations : multiplient les pixels de TOUS les postes. */
    public static final Map<String, Double> BOOSTS = Map.of(
            "qa", 1.5, "build", 2.0, "packaging", 1.5, "marketing", 2.0, "enseigne", 1.5);
    /** PC plus puissants : les cycles durent 15 % de moins. */
    public static final List<String> SPEED = List.of("pc1", "pc2", "pc3");

    // ------------------------------------------------------------------ achats

    /** Achat (bouton au sol). auto = donné à la réclamation. */
    public record Purchase(String id, String name, String desc, boolean auto) {
    }

    public static final List<Purchase> PURCHASES = List.of(
            new Purchase("entree", "Parvis", "Le portail, le parvis et la borne de vente.", true),
            new Purchase("garage", "Le garage", "Tout commence dans un garage.", true),
            new Purchase("stagiaire", "PC du stagiaire", "Un vieux PC qui chauffe. Premières lignes de code.", true),
            new Purchase("junior", "Poste junior", "Un deuxième bureau dans le garage.", false),
            new Purchase("lampadaires", "Lampadaires", "Le parvis s'éclaire.", false),
            new Purchase("batiment", "Les bureaux", "Le studio quitte le garage : façade vitrée, hall, open space.", false),
            new Purchase("integrateur", "Intégrateurs", "Premier îlot de l'open space.", false),
            new Purchase("cafe", "Machine à café", "Le carburant du studio.", false),
            new Purchase("designer", "Game designers", "Ils écrivent les règles du jeu.", false),
            new Purchase("qa", "Salle de tests", "Chaîne : les builds sont testés. Pixels ×1,5.", false),
            new Purchase("gameplay", "Devs gameplay", "Sauter, courir, tirer : ça se code.", false),
            new Purchase("graphiste", "Graphistes 2D", "Du pixel art plein les écrans.", false),
            new Purchase("plantes", "Plantes", "Un peu de vert entre les écrans.", false),
            new Purchase("neons", "Néons", "Des néons partout. Ça fait studio.", false),
            new Purchase("anim3d", "Animateurs 3D", "Des personnages qui bougent enfin.", false),
            new Purchase("pc1", "PC plus puissants I", "Les cycles vont 15 % plus vite.", false),
            new Purchase("detente", "Coin détente", "Baby-foot, poufs et borne d'arcade.", false),
            new Purchase("build", "Serveurs de build", "Chaîne : le code est compilé. Pixels ×2.", false),
            new Purchase("son", "Studio son", "Bruitages et musiques, cabine insonorisée.", false),
            new Purchase("reseau", "Devs réseau", "Le jeu passe en multijoueur.", false),
            new Purchase("packaging", "Atelier de packaging", "Chaîne : les jeux sont mis en boîte. Pixels ×1,5.", false),
            new Purchase("terrasse", "Toit-terrasse", "Verrière, plantes et ventilateurs sur le toit.", false),
            new Purchase("ia", "Pôle moteur", "Un moteur de jeu fait maison.", false),
            new Purchase("mocap", "Motion capture", "Combinaisons à capteurs et caméras partout.", false),
            new Purchase("pc2", "PC plus puissants II", "Les cycles vont encore 15 % plus vite.", false),
            new Purchase("stream", "Plateau de stream", "Le studio joue en direct devant le public.", false),
            new Purchase("rendu", "Ferme de rendu", "Des rangées de serveurs qui calculent les images.", false),
            new Purchase("marketing", "Bande-annonce", "Un écran géant sur la façade. Pixels ×2.", false),
            new Purchase("enseigne", "Enseigne géante", "Le nom du studio en néon sur le toit. Pixels ×1,5.", false),
            new Purchase("aaa", "Équipe AAA", "La grosse équipe, sur sa plateforme.", false),
            new Purchase("pc3", "PC plus puissants III", "Les cycles vont encore 15 % plus vite.", false),
            new Purchase("cinematiques", "Studio de cinématiques", "Un écran de cinéma au fond du studio.", false),
            new Purchase("lancement", "Soirée de lancement", "La consécration : ton studio est complet.", false));

    public static final Map<String, Integer> INDEX = new HashMap<>();

    static {
        for (int i = 0; i < PURCHASES.size(); i++) INDEX.put(PURCHASES.get(i).id(), i);
    }

    /** Un achat i s'affiche quand tous les achats &lt; i - WINDOW sont faits (comme le resto et la fête). */
    public static final int WINDOW = 2;

    // ------------------------------------------------------------------ objets cachés

    /** Objet caché : id, nom, indice tant qu'il n'est pas trouvé, réplique à la découverte, poste du jackpot. */
    public record Secret(String id, String name, String hint, String line, String poste) {
    }

    /**
     * Références données par Esteban (03/12), en sous-entendus légers (Mathilde et Julian sont d'accord). Chacun ne
     * se trouve qu'une fois (pas de jackpot répétable, faille de la fête corrigée dès le départ).
     */
    public static final List<Secret> SECRETS = List.of(
            new Secret("chandelle", "La chandelle de Mathilde",
                    "Le vendredi soir, une petite flamme s'allume sur le comptoir du hall.",
                    "Une chandelle allumée sur le comptoir, posée là par Mathilde. Chabbat shalom !", "integrateur"),
            new Secret("renard", "Le costume du frère d'Esteban",
                    "L'acteur de motion capture emprunte parfois un costume très… poilu.",
                    "Le frère de l'autre Esteban a prêté son costume de renard pour la motion capture. Il dit qu'il est « plus à l'aise dedans ». On respecte.", "mocap"),
            new Secret("flacon", "Le petit flacon de Julian",
                    "Julian range un petit flacon brun au frigo. Il dit que ça l'aide à se détendre.",
                    "Un petit flacon brun derrière les yaourts. Étiquette : « Julian, NE PAS TOUCHER ». On referme le frigo sans rien dire.", "gameplay"),
            new Secret("canape", "Le canapé de Paloma",
                    "Le canapé du plateau de stream a connu des soirées difficiles.",
                    "Le canapé de Paloma… Julian était passé la veille. On ne dira rien.", "stream"),
            new Secret("chatgpt", "Le ChatGPT d'Anass",
                    "Un dev ne code jamais sans son assistant. Regarde par-dessus son épaule.",
                    "Anass ne code jamais sans ChatGPT ouvert. Il dit qu'il « relit ».", "ia"));

    public static Secret secret(String id) {
        for (Secret s : SECRETS) if (s.id().equals(id)) return s;
        return null;
    }

    /** Titres tirés au hasard pour un jeu sorti sans nom (/studio jeu). */
    public static final String[] GAME_TITLES = {"Pixel Odyssey", "Néon Rush", "Donjon Express", "Cube Legends", "Galaxie Zéro",
            "Retro Racer", "Mystère à l'EEMI", "Slime Party", "Chroniques du Bug", "Super Café Simulator", "Turbo Pixel",
            "Les Ombres du Serveur", "Dragon Délai", "Kart Infini", "Île aux Codes", "Patch Day"};

    /** Bonus permanent de pixels par objet caché trouvé (+10 %). */
    public static final double SECRET_BONUS = 0.10;

    public static Poste poste(String purchase) {
        for (Poste p : POSTES) if (p.purchase().equals(purchase)) return p;
        return null;
    }
}
