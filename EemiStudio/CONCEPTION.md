# Tycoon Studio de jeux vidéo (EemiStudio) : conception

Demande d'Esteban (03/12/2026) : un 3e Tycoon après le resto et la fête foraine, sur le thème d'un studio de jeux vidéo, en lien avec l'EEMI (école du numérique). Il doit avoir son propre pack de textures, bien dessiné, comme FetePack. **Rien n'est codé tant que cette conception n'est pas validée.**

Le joueur part d'un vieux PC dans un garage et finit à la tête d'un studio vitré plein de néons : open space, salle des serveurs, motion capture, plateau de stream, studio de cinématiques et enseigne géante sur le toit. Chaque jeu « sorti » relance la partie plus fort.

## Principe
- **Réclamer et construire.** On réclame un terrain vide du « Campus du numérique » en passant sous son portail, puis on construit son studio avec des boutons d'achat au sol, comme le resto et la fête.
- **Produire.** Chaque poste de travail produit des « lignes de code » à chaque cycle. Elles traversent la chaîne de production jusqu'à la vente.
- **Encaisser.** On encaisse les pixels (la monnaie du studio, « ▣ ») en marchant sur la dalle d'or de la borne de vente, sur le parvis.
- **Progresser.** Environ 3 h 20 pour finir le 1er studio, revenus réduits hors ligne, renaissance (« sortir un nouveau jeu »), classement, nom du studio, visite.
- **Animer.** Des employés travaillent à leur bureau, des paquets de code glissent au plafond, les serveurs clignotent, le plateau de stream tourne.

## La chaîne de production
```
postes de devs ──► lignes de code ──► salle de tests ──► serveurs de build ──► atelier de packaging ──► borne de vente
  (producteurs)       (paquets)          (QA, ×1,5)          (compile, ×2)          (mise en boîte, ×1,5)      (caisse)
```
- **Postes = producteurs.** Chaque poste produit une valeur fixe de pixels par cycle (tableau plus bas).
- **Étapes de la chaîne = multiplicateurs.** Une fois achetées, les tests, le build et le packaging multiplient la valeur de TOUT ce qui passe. Avant leur achat, le code part directement à la vente.
- **Affichage seulement.** Les paquets de code (petits objets lumineux « </> ») suivent le chemin de câbles au plafond, des bureaux jusqu'à la borne (`Defs.FLOW`). Ils ne transportent pas l'argent : le revenu est calculé, comme les tickets de la fête. On évite ainsi des centaines d'entités qui se perdent ou font ramer.
- **Ce qu'on voit.** Un « +▣ » s'affiche au-dessus d'un poste à chaque cycle, et une boîte de jeu sort de l'atelier de packaging.

## Postes (producteurs)
Valeurs reprises de la fête, dont l'équilibre a déjà été testé.

| Poste | Où | Pixels par cycle | Cycle |
|---|---|---:|---:|
| PC du stagiaire (donné) | garage | 2 | 4 s |
| Poste junior | garage | 5 | 4 s |
| Intégrateurs | open space | 12 | 4,5 s |
| Game designers | open space | 20 | 6 s |
| Devs gameplay | open space | 30 | 5 s |
| Graphistes 2D | open space | 50 | 4,5 s |
| Animateurs 3D | open space | 75 | 5 s |
| Studio son | cabine insonorisée | 180 | 4 s |
| Devs réseau | open space | 450 | 4,5 s |
| Pôle moteur | open space | 900 | 5 s |
| Motion capture | salle du fond | 1 100 | 5 s |
| Plateau de stream | salle du fond | 2 600 | 4 s |
| Ferme de rendu | salle des serveurs | 6 500 | 5 s |
| Équipe AAA | plateforme surélevée | 16 000 | 4,5 s |
| Studio de cinématiques | salle du fond | 40 000 | 5 s |

## Améliorations
- **Chaîne** : salle de tests ×1,5, serveurs de build ×2, atelier de packaging ×1,5.
- **Image du studio** : bande-annonce (écran géant sur la façade) ×2, enseigne géante en néon sur le toit ×1,5.
- **PC plus puissants I, II, III** : chaque palier rend les cycles 15 % plus rapides. Les tours des PC passent du gris au RGB.
- **Total** : ×13,5 sur les pixels, cycles ×0,61.
- **Décor sans effet sur les gains** : lampadaires, bâtiment, machine à café, plantes, néons, coin détente (baby-foot, poufs, borne d'arcade), toit-terrasse.

## Achats et prix
Les prix sont calculés comme ceux de la fête (`Econ`) : prix = revenu par seconde juste avant l'achat × une attente de 25 s qui grandit de 15,5 % par achat, arrondi à 2 chiffres. La simulation `TestEcon` achète toujours le moins cher disponible, à plein revenu.

| # | Achat | Prix (▣) | Fini vers |
|---:|---|---:|---:|
| – | Parvis, garage, PC du stagiaire | donnés | 0 |
| 1 | Poste junior | 13 | 0 min |
| 2 | Lampadaires | 51 | 1 min |
| 3 | Les bureaux (le studio quitte le garage) | 58 | 2 min |
| 4 | Intégrateurs | 67 | 2 min |
| 5 | Machine à café | 200 | 3 min |
| 6 | Game designers | 230 | 4 min |
| 7 | Salle de tests ×1,5 | 460 | 5 min |
| 8 | Devs gameplay | 800 | 6 min |
| 9 | Graphistes 2D | 1 600 | 7 min |
| 10 | Plantes | 3 400 | 9 min |
| 11 | Néons | 3 900 | 10 min |
| 12 | Animateurs 3D | 4 500 | 12 min |
| 13 | PC plus puissants I | 8 400 | 15 min |
| 14 | Coin détente | 11 000 | 17 min |
| 15 | Serveurs de build ×2 | 13 000 | 21 min |
| 16 | Studio son | 31 000 | 24 min |
| 17 | Devs réseau | 75 000 | 28 min |
| 18 | Atelier de packaging ×1,5 | 190 000 | 33 min |
| 19 | Toit-terrasse | 330 000 | 39 min |
| 20 | Pôle moteur | 380 000 | 45 min |
| 21 | Motion capture | 860 000 | 53 min |
| 22 | PC plus puissants II | 1,6 M | 1 h 01 |
| 23 | Plateau de stream | 2,2 M | 1 h 11 |
| 24 | Ferme de rendu | 5,3 M | 1 h 23 |
| 25 | Bande-annonce ×2 | 13 M | 1 h 37 |
| 26 | Enseigne géante ×1,5 | 29 M | 1 h 52 |
| 27 | Équipe AAA | 50 M | 2 h 10 |
| 28 | PC plus puissants III | 140 M | 2 h 30 |
| 29 | Studio de cinématiques | 190 M | 2 h 54 |
| 30 | Soirée de lancement (studio complet) | 510 M | **3 h 21** |

- **Renaissances** : 1er studio 3 h 21, puis 2 h 49, 2 h 32 et 2 h 21 (+50 % de pixels par renaissance, prix +25 %).
- **Comme le resto et la fête** : 2 boutons d'avance visibles (`WINDOW`), revenu hors ligne à 40 % plafonné à 6 h.

## Renaissance = « Sortir un nouveau jeu »
- **Quand** : une fois le studio complet, un bouton « Sortir le jeu » apparaît sur le parvis.
- **Le jeu** : le joueur lui donne un nom avec `/studio jeu <nom>`. Sinon, un titre est tiré au hasard (ex. « Pixel Odyssey », « Néon Rush 2 »), avec les mêmes filtres que `/studio nom`.
- **Le studio** : il est vidé et on repart du garage, avec +50 % de pixels pour toujours et des prix +25 %.
- **Le mur des jeux sortis** : la boîte du jeu (jaquette de couleur tirée au hasard) s'ajoute aux étagères du hall. C'est le trophée visible par les visiteurs.
- **Récompenses** : annonce à tout le serveur, `eemi reward <joueur> studio win`, et 250 pièces + 300 xp EemiCore comme la fête.
- **Classement** : `/studio top` classe d'abord par jeux sortis, puis par pixels gagnés au total.

## Look : le « Campus du numérique »
Le style doit être très différent du resto (rue de village, collines) et de la fête (terre battue, rayures rouge et blanc, guirlandes). Ici : une avenue urbaine moderne la nuit, du verre, du béton noir et des néons rose et cyan.

**Monde `studio`**, de nuit fixe (comme la fête) pour que les néons ressortent.

**Avenue**
- Chaussée en asphalte, un cran plus bas que les trottoirs, avec un marquage blanc au centre.
- Trottoirs en pierre lisse et andésite polie, posés en grappes.
- Lampadaires LED en mât d'acier et cerisiers en bacs de deepslate, en quinconce.
- Haies basses entre les lots.

**Place du campus**, au centre
- Dallage de deepslate, anneau lumineux au sol.
- Écran-totem géant à 4 faces (pixel art d'une manette sur un dégradé violet, rose et cyan), bancs et arbres.
- Elle s'appelle **« Place de l'EEMI »** (Esteban, 03/12) : texte flottant au-dessus du totem (`plazaLabel`).

**Au loin** : une silhouette de tours aux fenêtres allumées, hors d'atteinte.

**10 lots de 48 × 48**, 5 de chaque côté, comme la fête (`Geo` repris tel quel). Un lot libre est un terrain vague avec une clôture de chantier.

**Un studio**
- **Parvis** en deepslate avec deux lignes lumineuses, un portail noir bordé de néons, les boutons d'achat et la borne de vente.
- **Garage en briques**, à l'avant gauche : c'est le point de départ. Quand le joueur achète « Les bureaux », le garage reste, enchâssé dans le coin du nouveau bâtiment (clin d'œil aux studios nés dans un garage).
- **Bâtiment de 44 × 39 sur 7 de haut**
  - Façade avant en mur-rideau vitré, entre des poteaux noirs tous les 4 blocs, sur un socle de deepslate.
  - Corniche noire avec un filet de néon rose et cyan.
  - Côtés en béton blanc avec un bandeau vitré.
- **Intérieur**
  - **Hall** : comptoir et mur des jeux sortis.
  - **Salle de tests vitrée** : télés, canapés, manettes.
  - **Couloir de la chaîne**, avec son chemin de câbles au plafond.
  - **Open space** : îlots de 4 bureaux, plafond à bandes de néons alternées.
  - **Plateforme de l'équipe AAA** et **coin détente**.
  - **Salle des serveurs** : grille de cuivre au sol, baies dont les LED clignotent.
  - **Au fond** : motion capture (sol quadrillé, portique de caméras rouges), cabine son en laine noire, plateau de stream (mur LED, canapé, ring lights), studio de cinématiques (gradins rouges, grand écran).
- **Toit** : verrière au-dessus de l'open space, terrasse en bois, ventilateurs qui tournent, salle de réunion vitrée posée sur le toit (silhouette), et une manette géante en néon face à l'avenue.

### Aperçus (maquette calculée hors serveur)
Tous les fichiers sont dans `apercus/`.

| Fichier | Contenu |
|---|---|
| `campus_nuit.png` | L'avenue entière, la place et les 10 lots à différents stades. |
| `studio_complet_jour.png`, `studio_complet_nuit.png` | Un studio complet. |
| `studio_interieur.png`, `studio_interieur_nuit.png` | Le même studio, sans toit, pour voir l'intérieur. |
| `progression.png` | Garage → bureaux → mi-parcours → complet. |
| `studio_anim.gif` | Paquets de code, serveurs, motion capture, écrans. |
| `modeles_pack.png` | Les 47 modèles du StudioPack. |

Depuis l'étape 2, les objets de ces rendus sont les vrais modèles du StudioPack (`Props.rides`, `Ride.boxes(t, true)`). `modeles_pack.png` montre les 47 modèles un par un.

Contrôle `Check` du studio complet (étape 2) :
- 50 types de blocs ;
- détail sur le bâti 17,5 % (cible ≥ 15) ;
- pan coplanaire max 28, p90 13 (44 à l'étape 1) : pilastres en saillie tous les 8 blocs sur l'arrière et les côtés ;
- mélange local 22 % (cible < 15) : le sol de l'open space et le toit sont maintenant d'un seul bloc ; ce qui reste vient du rythme poteaux noirs / vitrage des façades (une règle régulière, pas des variantes tirées au hasard). Accepté tel quel.

## Pack de textures StudioPack (namespace `studio:`)
Il est séparé du pack global, comme FetePack et RefugePack :
- envoyé en entrant dans le monde `studio`, retiré en sortant (`addResourcePack` / `removeResourcePack(UUID)`, UUID fixe) ;
- publié sur `https://eemicraft.strator.gg/pack/StudioPack.zip`, avec son SHA-1 dans le config ;
- généré par code, comme `GenPack.java` de la fête (PNG écrits sans AWT) ;
- vérifié par `EemiRefuge/pack/verifier_pack.py` (0 erreur) ;
- aucune retexture de bloc vanilla, ni dans ce pack ni dans le pack global ;
- sans le pack (`pack.enabled: false`), les objets reviennent en blocs simples.

**Modèles 3D prévus** (`ItemDisplay`, comme les manèges de la fête)
- **Postes** : PC tour (gris, puis RGB avec les PC plus puissants), écran plat et double écran, clavier et souris, chaise gamer (5 couleurs), bureau d'angle.
- **Écrans** : 6 images (code, pixel art, modèle 3D, timeline d'animation, table de mixage, carte réseau), qui changent pendant le cycle.
- **Serveurs** : baie de serveur (LED en 3 images clignotantes), ventilateur de toit (pales qui tournent), chemin de câbles.
- **Chaîne** : paquet de code « </> » lumineux, boîte de jeu (6 jaquettes + carton), cartouche, tapis de l'atelier de packaging.
- **Salle de tests et détente** : télé, manette, casque VR, baby-foot, borne d'arcade, poufs, machine à café.
- **Motion capture** : caméras sur portique, combinaison à capteurs (skin du Mannequin acteur).
- **Stream** : caméra, micro sur bras, ring light, mur LED, logo « EN DIRECT ».
- **Cinéma** : grand écran (images de bande-annonce), projecteur.
- **Façade et toit** : écran géant de la bande-annonce, enseigne en néon (manette rose et cyan qui clignote), néons de façade.
- **Trophées** : la boîte de chaque jeu sorti, sur le mur du hall.

Les aperçus PNG de chaque modèle (planche comme `EemiFete/apercus/stands_pack.png`) seront faits à l'étape 2, avant l'installation.

## Personnages (`Staff.java`)
- **Employés** : des Mannequin assis aux bureaux comme passagers d'un siège invisible (`Show.boardAt`), tournés vers leur écran. Ils tapent (`swingMainHand`) et lèvent parfois la tête.
  - Un employé par bureau acheté, les testeurs sur un pouf sur deux, l'ingénieur du son ; plafond `employes.max-per-studio` (40).
  - Skins variés, comme les visiteurs de la fête : 2 sur 3 sont des joueurs déjà venus sur le serveur.
  - Le premier bureau du pôle moteur est celui d'**Anass** (nom affiché), son écran montre une fenêtre de chat.
- **Acteur de motion capture** : debout au milieu du plateau, il tourne et change de pose (`Mannequin.validPoses`).
- **Streamer** : assis sur le canapé du plateau, il salue la caméra.
- **Clients** : de temps en temps, un client marche du portail à la borne de vente et repart avec une boîte de jeu en main.
- Seuls les studios proches d'un joueur sont animés : `show-distance` 80, `max-shows` 6.

## Objets cachés (références d'Esteban, 03/12)
Mathilde et Julian sont d'accord (Esteban, 03/12). « Le Fury » = l'autre Esteban et son frère sont des furries (costume d'animal).

Mécanique commune (`Defs.SECRETS`, `EemiStudio.discover`) :
- chacun ne se trouve **qu'une fois** par joueur : la faille du jackpot répétable de la fête est corrigée dès le départ ;
- à la découverte : jackpot = 100 cycles du poste lié (au moins 2 min de revenu), annonce à tous, 25 pièces EEMICRAFT, +10 % de pixels pour toujours ;
- le livre « Dossiers secrets du studio » (case 7 du kit) donne les indices ;
- seul le directeur du studio peut trouver les secrets de son studio ;
- textes en sous-entendus légers, rien d'explicite.

| Objet | Où et comment | Indice |
|---|---|---|
| La chandelle de Mathilde | Bougie sur le comptoir du hall, allumée du vendredi 18 h au samedi 19 h (heure de Paris). Clic quand elle brille. « Chabbat shalom ! » | « Le vendredi soir, une petite flamme s'allume sur le comptoir du hall. » |
| Le costume du frère d'Esteban | Toutes les 15 s, 20 % de chances que l'acteur de motion capture enfile une tête de renard pour 40 s. Clic sur l'acteur pendant qu'il la porte. | « L'acteur de motion capture emprunte parfois un costume très… poilu. » |
| Le petit flacon de Julian | Clic sur le frigo du coin détente : 15 % de chances par ouverture (une ouverture toutes les 1,5 s), garanti à la 5e ouverture (`flacon-max`). | « Julian range un petit flacon brun au frigo. Il dit que ça l'aide à se détendre. » |
| Le canapé de Paloma | Après le 1er jeu sorti, le canapé du plateau de stream porte une tache ; clic dessus (ou sur le streamer assis au milieu ; avant le 1er jeu, un message dit de revenir plus tard). « Julian était passé la veille. On ne dira rien. » | « Le canapé du plateau de stream a connu des soirées difficiles. » |
| Le ChatGPT d'Anass | 3 clics en 10 s sur Anass ou sur son écran. | « Un dev ne code jamais sans son assistant. Regarde par-dessus son épaule. » |

Réglages : section `secrets` du config (`flacon-chance`, `flacon-max`, `renard-chance`, `renard-seconds`, `chandelle-toujours` pour tester la chandelle hors du vendredi).

## Commandes et intégrations (étape 2)
**Commandes**
- `/studio` (alias `/gamedev`) : `menu|aller|visiter <joueur>|top|nom <nom>|jeu <nom>|quitter`, plus le bouton « Changer de tycoon » (resto, fête).
- Admin `eemistudio.admin` : `reload|info|reset <joueur> [garder]|give|acheter|build [maintenant]|secret`.

**EemiCore**
- `games.studio` (« &bTycoon studio », icône à choisir, join `studio`, monde `studio`, 1-20) ;
- `eemi reward … studio play` toutes les 30 min, `win` à chaque jeu sorti, paliers de pixels.

**Entrée et déclarations**
- Boussole : sous-menu `tycoon.yml`, case libre, mention « NOUVEAU » datée. Pas de PNJ.
- Déclarations : AuraSkills `disabled_worlds`, mondes désactivés de DeluxeHub, disable-condition TAB, EemiAdmin `blocked-commands` (`studio`, `gamedev`).
- Bêta d'abord : `/droits jeu studio beta`.

## Outils hors serveur
- `outil-test/essais.sh econ` : simulation de l'économie.
- `outil-test/essais.sh render <dossier>` : vidages de la maquette.
- `outil-test/essais.sh apercus <dossier>` : vidages + tous les rendus de `apercus/`.
- `outil-test/render_iso.py` : copie de celui de la fête ; `outil-test/planche.py` : planche de progression.
- Sources sans Bukkit déjà écrites : `Defs.java` (plan, postes, achats, chaîne, emplacement des objets cachés), `Econ.java` (repris de la fête), `Geo.java` (repris de la fête), `Draw.java` (maquette de l'avenue et du studio), bibliothèque `build/` copiée.

## Étapes
1. **Conception, économie et maquette** : faite le 03/12, validée par Esteban (« Oui, lance l'étape 2 »).
2. **Jeu** : fait le 03/12. EemiStudio 0.1.1 compilé (`a_deposer/EemiStudio-0.1.1.jar`) et StudioPack (`a_deposer/StudioPack.zip`, SHA-1 `3522e88d1182c703329cf1bfbb63bce3edfb4b77`, 0 erreur au vérificateur). Contrôle `essais.sh show` : 168 432 coins, écart max 0 (avec et sans pack, côtés nord et sud).
3. **Installation en bêta** : faite le 03/12 (EemiStudio 0.1.1 + StudioPack 3522e88d, redémarrage de 10:18 sans erreur, `droits jeu studio beta` à 10:20). Reste : tests à quelques joueurs, puis ouverture à tous.

## Compilation sans Maven
Le 03/12, Maven et le JDK du dossier temporaire des sessions avaient été vidés. `outil-test/build.sh` compile le jar avec `javac` et `jar` d'un JDK 21+ (variable `JDK`, dossier `bin`), dépendances prises dans `~/.m2` ; `essais.sh` l'appelle avant les outils.

## Réponses d'Esteban (03/12)
1. « Le Fury » : furry (costume d'animal) → costume de renard de l'acteur de motion capture.
2. Mathilde et Julian sont d'accord pour leurs références.
3. La place s'appelle « Place de l'EEMI ».
4. La monnaie : « pixels ▣ » (glyphe dessiné par la police unifont du jeu ; pas vu en jeu).

## Non vu en jeu
Rien n'a été vu en jeu : la maquette, les rendus, les transformations et l'économie sont calculés hors serveur. À regarder à l'installation : construction de l'avenue (≈ 1 M blocs), employés bien assis et tournés vers l'écran, tête de renard à la bonne hauteur, client qui marche, glyphe ▣, charge des ItemDisplay (≈ 600 par studio complet animé).
