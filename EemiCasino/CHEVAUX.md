# Course de chevaux du casino (EemiCasino 1.6.0) — conception

Demande d'Esteban (03/12/2026) : « un vrai hippodrome, aléatoire à chaque course mais les chevaux ont des vrais stats ». Ce document est à valider AVANT d'écrire le code du jeu (seul le générateur de la map, `HippoBuilder.java`, est déjà écrit, pour les aperçus).

L'Hippodrome EEMICRAFT est une piste ovale en cendrée, construite par le plugin au sud de la salle du casino : on y entre par le portail sud, qui devient un vrai passage. Une écurie de 16 chevaux nommés y court, chacun avec des stats persistantes (vitesse, endurance, départ, forme du jour, terrain préféré, historique). Toutes les 2 minutes environ, 8 de ces chevaux disputent une course partagée par tous les joueurs présents. Chacun parie ses jetons sur le gagnant, un placé, un couplé ou un tiercé. Les cotes viennent de 200 000 courses simulées avec les stats, puis on garde 3 à 5 % pour la maison. La course est ensuite tirée avec le même modèle et elle se regarde en vrai : des chevaux montés galopent sur la piste, avec commentaire, classement en direct et photo-finish.

## 1. Où et quoi

- **Accès** : le portail sud de la salle (aujourd'hui de fausses portes en verre noir) devient un passage vers la **salle des paris**, sous la tribune. Les portes de la salle restent fermées, et rien de la salle actuelle ne bouge.
- **Monde** : `casino`, sans téléportation, sol en y 100 comme la salle. 60 chunks de plus en forceload (x -80..79, z 32..127).
- **Nuit** : j'en propose une (« nocturne », comme à Vincennes), avec pylônes d'éclairage, lanternes et ampoules sous la tribune. Elle ne change rien dans la salle, qui est fermée. Clé `chevaux.nuit` (true/false), à trancher (question 1).
- **Le menu `/casino`** gagne une case « Hippodrome » (fer à cheval doré) : elle ouvre le guichet des paris de la course en cours, depuis n'importe où dans le casino. On peut aussi parier aux guichets de la salle des paris.

## 2. Plan de l'hippodrome (construit par `HippoBuilder.java`)

Aperçus dans `apercus/hippodrome/` :
- `plan_dessus.png` : vue du dessus ;
- `vue_no.png` : vue de jour depuis le nord-ouest ;
- `vue_se_nuit.png` : vue de nuit depuis le sud-est ;
- `arrivee_so.png` : tribune et ligne d'arrivée, avec les chevaux en boîtes schématiques ;
- `salle_des_paris.png` : coupe à 4 blocs de haut.

| Zone | Où | Contenu |
|---|---|---|
| Tribune couverte | x -37..37, z 32..55 | 8 rangs de gradins (sièges rouges tournés vers la piste, 5 allées en escalier + escaliers latéraux), toit en porte-à-faux noir et or, verrière, nervures dorées, lambrequin de bannières rouges, ampoules dessous. Le mur du fond habille la masse noire du casino. |
| Salle des paris | sous les gradins, x -30..30, z 34..48 | Sol en damier comme la salle, tapis rouge dans l'axe du portail, 6 guichets (grilles, enseignes dorées, lanternes), tableau des cotes au centre (TextDisplay), bar à l'ouest, banquettes à l'est. Deux couloirs (z 40..42) sortent aux deux bouts vers la pelouse. |
| Piste | ovale : lignes droites x -32..32, axe z 84, couronne de 18 à 27 blocs (9 de large, 8 couloirs) | Cendrée (terracotta, boue tassée, terracotta brune en grappes), lices blanches en pale oak des deux côtés, avec un poteau tous les 6 blocs. Tour à la corde : 246 blocs. |
| Arrivée | x 12, devant la tribune | Ligne blanche en travers de la piste, poteaux blanc et rouge, tour du juge (photo-finish) vitrée dans l'intérieur. |
| Intérieur de l'ovale | — | Haie taillée le long de la corde, lac avec fontaine, massifs de tulipes et rosiers, bosquets dans les virages. Les arbres sont bas pour ne pas cacher la course. |
| Grand écran | z 116, derrière la ligne droite opposée | Écran noir de 29 × 11 cadré d'or : classement en direct et cotes (TextDisplay). |
| Paddock | est, ellipse centrée (50, 46) | Rond de présentation où les 8 partants tournent pendant les paris. Un clic sur un cheval ouvre sa fiche. |
| Écuries | x 38..64, z 32..38 | 6 boxes à portes coupées, toit à deux pans, tour de l'horloge avec cloche (elle sonne au départ). |
| Rond des vainqueurs | (41, 56), au bord de la piste | Dalle d'or. Le gagnant y est ramené après la course, avec un feu d'artifice. |
| Pavillon des jockeys | ouest, x -62..-42 | Briques et quartz, toit à croupe rouge, jardin à la française. |
| Limites | — | Pylônes d'éclairage, allée de graviers et lampadaires autour de la lice extérieure, puis forêt et collines (pas de barrière visible). |

Mesures (`analyze.py`, hippodrome seul) :
- 78 types de blocs, dont 43 à 0,1 % ou plus (cible : 40 et 20) ;
- détail sur le bâti visible 31,9 % (cible ≥ 15) ;
- mélange local 10,1 % (cible < 15) ;
- végétation visible 5,5 % (cible 5-9) ;
- marches de 1 : 15 % (cible 12-30).

Limite connue : le mur du fond de la tribune est un pan droit de 73 blocs (rythmé par des pilastres en pierre ciselée, mais dans le même plan). Il n'est visible qu'au-dessus du toit (5 blocs). Rien n'a été vu en jeu.

## 3. L'écurie : 16 chevaux, des stats persistantes

Fichier `plugins/EemiCasino/chevaux.yml`, créé au premier démarrage (graine fixe) et réglable ensuite à la main.

| Stat | Échelle | Effet dans la course |
|---|---|---|
| Vitesse | 45-95 | vitesse de pointe : 7,6 + 0,55 × vitesse/100 blocs/s |
| Endurance | 45-95 | après 55 % de la course, la vitesse baisse jusqu'à 6 % × (1 - endurance/100) à l'arrivée |
| Départ | 45-95 | temps perdu dans les stalles : 1,0 - 0,5 × départ/100 s |
| Forme du jour | -3..+3 | ±1,5 % de vitesse ; change chaque jour à minuit (heure de Paris), de ±1 au plus |
| Terrain préféré | sec / souple / lourd | +1,5 % sur son terrain, -1,5 % sur le terrain opposé (sec ↔ lourd). Le terrain de chaque course est tiré au hasard et annoncé. |
| Historique | — | courses, victoires, places, la « musique » des 6 dernières courses (`1p 4p 2p…` comme au PMU), gains rapportés aux parieurs |

Les noms (propositions, à changer librement) :
- Éclair de Lune
- Tonnerre Noir
- Jackpot Royal
- Roi de Cœur
- As de Pique
- Belle de Nuit
- Mistral Gagnant
- Baron Rouge
- Flamme d'Or
- Ombre Fugitive
- Comète Bleue
- Brise Marine
- Fleur de Lys
- Petit Prince
- Tempête de Sable
- Dernier Carré

Chaque cheval a sa robe : un vrai cheval Minecraft, couleur et marques (`Horse.Color`, `Horse.Style`). Chaque jockey a sa casaque : deux couleurs, sur le plastron et sur la toque.

**Les partants** : 8 chevaux sur 16 à chaque course. Ceux qui n'ont pas couru depuis le plus longtemps sont favorisés au tirage, pour que tout le monde tourne.

## 4. Le modèle de course (aléatoire, mais pondéré par les stats)

La course fait 1 tour, environ 250 blocs, soit à peu près 32 secondes. Elle est découpée en 13 segments, et à chaque segment le « rythme » de chaque cheval varie : un bruit lissé d'écart type 4,5 %, qui reprend la moitié du segment précédent. S'y ajoutent :
- une « forme de la course » par cheval (écart type 1,2 %) ;
- 3 % de chances d'être gêné sur un segment (-8 %).

Le temps d'arrivée de chaque cheval sort de tout ça, et le classement est l'ordre des temps. Les stats font donc gagner plus souvent sans jamais garantir la victoire. Sur 20 courses simulées :
- le favori gagne 33 % du temps (médiane), entre 22 et 61 % selon le plateau ;
- un outsider gagne 1 à 5 % du temps ;
- 7 % des courses se finissent en photo-finish (moins de 0,05 s entre le 1er et le 2e).

La course est tirée UNE fois, hors du fil principal, au moment où les paris ferment. Elle donne un temps de passage par segment pour chaque cheval, et l'animation rejoue exactement ces temps. Ce qu'on voit est donc le vrai résultat : pas de tirage caché suivi d'un film arrangé.

## 5. Les paris et les cotes

Les cotes sont fixes, en « rapport pour 1 jeton » : une cote de 3,8 rend 3,8 × la mise (mise comprise). Elles sont affichées dès l'ouverture des paris et ne bougent plus.

| Pari | Gagne si | Retour visé | Cote max | Mise max (config) |
|---|---|---|---|---|
| Gagnant | le cheval finit 1er | 97 % de la proba | 150 | `max-bet.chevaux` 5 000 |
| Placé | le cheval finit dans les 3 premiers | 96 % | 25 | 5 000 |
| Couplé | les 2 chevaux choisis font 1er et 2e, dans n'importe quel ordre | 96 % | 500 | `chevaux.max-bet-couple` 2 000 |
| Tiercé (ordre) | les 3 chevaux choisis finissent 1er, 2e, 3e dans l'ordre | 90 % | 2 000 | `chevaux.max-bet-tierce` 500 |

Le gain d'un seul pari est plafonné à `chevaux.gain-max` (500 000 jetons). On peut placer plusieurs paris sur une même course.

### Calcul d'une cote

1. 200 000 courses sont simulées avec le même modèle, hors du fil principal (environ 0,3 s en Java), pour obtenir la probabilité de chaque issue.
2. **Prudence** : on prend la borne haute de la proba, soit p + 2 écarts types d'échantillonnage (3 pour le tiercé). Une combinaison rare n'est ainsi jamais trop payée à cause du hasard de la simulation.
3. Couplé et tiercé rares (moins de 50 occurrences) : on mélange avec la formule de Harville, qui se calcule à partir des probas « gagnant ».
4. Cote = retour visé / proba, arrondie au dixième INFÉRIEUR (au centième sous 2), avec un minimum de 1,01 et le plafond du tableau.

### Retour au joueur

Résultats de `outils/chevaux/sim_chevaux.py`, sur 20 courses, en comparant à une vraie loi mesurée sur 1 million de courses indépendantes :

| Pari | Retour pour un joueur qui suit les chances | Retour moyen, toutes mises au hasard | Meilleur pari repéré |
|---|---|---|---|
| Gagnant | 95,0 % | 92 % | 98 % |
| Placé | 94,6 % | 93 % | 96 % |
| Couplé | ≈ 95 % | 87 % | 98-99 % |
| Tiercé | ≈ 88 % | ≈ 75 % | 97 % |

La moyenne « toutes mises au hasard » est plus basse à cause des cotes plafonnées : parier sur un tocard à 0,3 % de chances, avec une cote bloquée à 150, rapporte moins.

La note sur le tiercé : `outils/chevaux/verif_tierce.py` remesure les 3 meilleurs paris repérés de chaque course sur 3 millions de courses indépendantes. Avec un retour visé de 95 %, les meilleurs tiercés revenaient en moyenne à 99,5 %, et jusqu'à 117 % : sur 336 combinaisons, le bruit de la simulation laissait des coups trop payés, donc exploitables. D'où un tiercé à 90 %, 3 écarts types de prudence et une cote max de 2 000. Résultat sur 2 × 12 courses : les meilleurs tiercés reviennent à 88 % en moyenne (97 % au maximum), les meilleurs couplés à 95 % (98 % au maximum). Le tiercé est donc le pari le moins rentable, comme au PMU, et il n'est jamais rentable pour le joueur.

Ces retours restent comparables au plinko (94,6 %) et à la roue (96 %).

## 6. Le déroulé d'une course (environ 2 min, partagée)

1. **Paris ouverts : 75 s.**
   - Les 8 partants tournent au paddock.
   - Le tableau des cotes s'allume dans la salle des paris et sur le grand écran.
   - Annonces : dans le chat du casino à l'ouverture, puis « Fermeture des paris dans 10 s ».
2. **Départ : 5 s.**
   - Les chevaux passent dans les stalles. Ce sont des BlockDisplay, posées sur la piste à la ligne d'arrivée.
   - La cloche des écuries sonne et les portes s'ouvrent. Les stalles glissent ensuite hors de la piste, vers l'intérieur, en 8 s.
3. **Course : environ 32 s.**
   - Les chevaux sont téléportés à chaque tick le long de leur couloir. Les couloirs se resserrent vers la corde dans les virages, ce qui ne change rien au résultat : on se cale sur la fraction de course parcourue.
   - Pour le classement en direct :
     - une barre de boss (« 1. Jackpot Royal — 2. Baron Rouge — 3. … ») ;
     - le grand écran et le tableau de la salle ;
     - la barre d'action de chaque parieur, avec la place de SON cheval.
   - Le commentaire passe dans le chat aux moments clés, depuis les positions réelles :
     - « Ils sont partis ! » ;
     - « X mène dans le premier virage » ;
     - « Y remonte à l'extérieur ! » (gain de 2 places ou plus) ;
     - « Ligne droite opposée » ;
     - « Dernier virage » ;
     - « X résiste à Y dans la ligne droite ! ».
   - Les messages vont seulement aux joueurs de l'hippodrome et de la salle des paris, et à ceux qui ont parié.
4. **Photo-finish** : quand le 1er et le 2e franchissent la ligne à moins de 0,05 s d'écart (7 % des courses).
   - Tout se fige à l'instant où le gagnant franchit la ligne : ligne de particules sur l'arrivée, flash sur la tour du juge, titre « PHOTO-FINISH ! ».
   - Après 3 s de suspense, le résultat tombe : « X l'emporte d'un nez ».
5. **Arrivée et paiement : 10 s.**
   - Les gains sont versés, et les gros gains annoncés comme pour les autres jeux.
   - Le gagnant fait un tour d'honneur jusqu'au rond des vainqueurs, avec un feu d'artifice.

Si personne n'est dans le monde `casino`, le cycle s'arrête. Sans paris, la course a quand même lieu s'il y a des spectateurs.

## 7. Le menu des paris

- Un **coffre de 54 cases** affiche les 8 partants, chacun en armure de cheval en cuir teinte à sa casaque. Survoler un cheval montre :
  - ses stats en barres (`▮▮▮▮▮▮▮▯▯▯`) ;
  - son terrain préféré et sa forme ;
  - sa musique ;
  - ses cotes gagnant et placé.
- **Pour parier** :
  1. choisir le type de pari (Gagnant, Placé, Couplé, Tiercé) ;
  2. cliquer sur le ou les chevaux, dans l'ordre pour le tiercé ;
  3. choisir la mise : les montants de `bets`, plus « Autre montant » à taper dans le chat comme la relance du Hold'em ;
  4. valider.
- **Mes paris** : la liste des paris pris sur la course, avec leur gain possible.
- **Fiche d'un cheval** (clic droit) : ses 10 dernières courses, avec le terrain, la place et la cote.
- **Le fond** : en v1, j'utilise les icônes et le coffre classique, sans fond dessiné. Un fond au style des autres menus du casino demanderait de publier le pack (question 3).

## 8. Technique

- **Chevaux** : de vrais `Horse` vanilla, sans IA, invulnérables, silencieux, non persistants (recréés au démarrage) et marqués d'un tag. Ils sont téléportés à chaque tick avec leurs passagers (`RETAIN_PASSENGERS`, comme les bateaux de la Course de bateaux). Pas besoin du pack.
- **Jockeys** : un `Mannequin` passager de chaque cheval, en armure de cuir teinte (casaque et toque). À vérifier en jeu : la pose assise du Mannequin sur un cheval. Repli possible : un ItemDisplay de casaque.
- **Sons** : galop rejoué près des spectateurs, cloche au départ, foule (`entity.generic.*`, ambiance) à l'arrivée.
- **Données** :
  - `chevaux.yml` : écurie, stats, historique, et le jour de la dernière mise à jour de forme ;
  - `data.yml` : les paris en cours (`chevaux-paris`), remboursés au démarrage après un arrêt brutal, comme les tapis du poker.
- **Top « Plus gros gains »** : `win(p, brut, mise, "course de chevaux")`, et `BigWins.gameName` affiche « Course de chevaux ».
- **PlaceholderAPI** : `%eemicasino_chevaux_prochaine%` (temps avant le départ), `%eemicasino_chevaux_dernier%` (dernier gagnant).
- **Admin** (`/casino admin chevaux …`) :
  - `info` ;
  - `course` : lance tout de suite ;
  - `stop` : annule et rembourse ;
  - `cheval <nom> <stat> <valeur>` ;
  - `reset-historique` ;
  - `build` : reconstruit l'hippodrome.
- **Config** :
  - section `chevaux` : `enabled`, `nuit`, `paris-secondes` 75, `retour.*`, `cote-max.*`, `max-bet-couple`, `max-bet-tierce`, `gain-max`, `simulations` 200000, `modele.*` (les constantes du §4) ;
  - `max-bet.chevaux` 5000.
- **Pack** : rien dans la v1. Tout est vanilla (chevaux, armures teintes, TextDisplay).
- **Reconstruction** : l'hippodrome entre dans la signature de construction de la salle (`Layout.BUILD_VERSION` → 7). Au redémarrage de l'installation, la salle et l'hippodrome sont reposés, la salle d'abord, puis le passage du portail.

## 9. Questions pour Esteban

1. **Nocturne** (nuit fixe, pylônes allumés) ou **jour** ?
2. **Paris** : les 4 types (gagnant, placé, couplé, tiercé), ou seulement gagnant et placé pour commencer ?
3. **Menu des paris** : coffre classique dans la v1, ou fond dessiné comme les autres menus du casino ? Le fond dessiné oblige à republier le pack global.
4. **Noms** des 16 chevaux : ceux du §3, ou tu en proposes (références du serveur bienvenues) ?
5. **Cycle** : 75 s de paris pour 32 s de course, ça te va ?

Vue depuis les gradins, calculée : depuis le rang du haut (œil en y 110,6, z 39), la ligne de vue vers la ligne droite opposée passe sous le bord du toit (y 113 en z 57). Elle passe aussi juste sous le lambrequin pour le bas du grand écran.

Non vérifié en jeu (tout est hors serveur à ce stade) :
- la fluidité des chevaux téléportés à chaque tick ;
- la pose des Mannequin à cheval.
