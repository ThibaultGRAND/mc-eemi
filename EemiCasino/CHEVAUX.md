# Course de chevaux du casino (EemiCasino 1.6.0) — conception

Demande d'Esteban (03/12/2026) : « un vrai hippodrome, aléatoire à chaque course mais les chevaux ont des vrais stats ». Ce document est à valider AVANT d'écrire le code du jeu (seul le générateur de la map, `HippoBuilder.java`, est déjà écrit, pour les aperçus).

L'Hippodrome EEMICRAFT est une piste ovale en cendrée, construite par le plugin au sud de la salle du casino : on y entre par le portail sud, qui devient un vrai passage. Une écurie de 16 chevaux nommés y court, chacun avec des stats persistantes (vitesse, endurance, départ, forme du jour, terrain préféré, historique). Toutes les 2 minutes environ, 8 de ces chevaux disputent une course partagée par tous les joueurs présents. Chacun parie ses jetons sur le gagnant, un placé, un couplé ou un tiercé. Les cotes viennent de 200 000 courses simulées avec les stats, puis on garde 3 à 5 % pour la maison. La course est ensuite tirée avec le même modèle et elle se regarde en vrai : des chevaux montés galopent sur la piste, avec commentaire, classement en direct et photo-finish.

## 1. Où et quoi

- **Accès** : le portail sud de la salle (aujourd'hui de fausses portes en verre noir) devient un passage vers la **salle des paris**, sous la tribune. Les portes de la salle restent fermées, et rien de la salle actuelle ne bouge.
- **Monde** : `casino`, sans téléportation, sol en y 100 comme la salle. 60 chunks de plus en forceload (x -80..79, z 32..127).
- **Jour** (choix d'Esteban, 03/12) : le monde `casino` reste à midi fixe. Les pylônes d'éclairage restent en décor. L'aperçu de nuit ci-dessous date de la conception.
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
| Gagnant | le cheval finit 1er | 97 % de la proba | 150 | `max-bet.chevaux` 0 (sans limite, 1.6.1) |
| Placé | le cheval finit dans les 3 premiers | 96 % | 25 | 5 000 |
| Couplé | les 2 chevaux choisis font 1er et 2e, dans n'importe quel ordre | 96 % | 500 | `max-bet.chevaux-couple` 0 |
| Tiercé (ordre) | les 3 chevaux choisis finissent 1er, 2e, 3e dans l'ordre | 93 % | 2 000 | `max-bet.chevaux-tierce` 0 |

Depuis la 1.6.1 (Esteban : « on peut miser autant qu'on veut »), ni mise max, ni plafond par course, ni plafond de gain (`chevaux.gain-max` 0) ; une valeur > 0 remet un plafond. On peut placer plusieurs paris sur une même course.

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

La note sur le tiercé : `outils/chevaux/verif_tierce.py` remesure les 3 meilleurs paris repérés de chaque course sur 3 millions de courses indépendantes. Avec un retour visé de 95 %, les meilleurs tiercés revenaient en moyenne à 99,5 %, et jusqu'à 117 % : sur 336 combinaisons, le bruit de la simulation laissait des coups trop payés, donc exploitables. D'où un tiercé à 90 %, 3 écarts types de prudence et une cote max de 2 000 (remonté ensuite à 93 %, voir le test Java ci-dessous). Résultat sur 2 × 12 courses : les meilleurs tiercés reviennent à 88 % en moyenne (97 % au maximum), les meilleurs couplés à 95 % (98 % au maximum). Le tiercé est donc le pari le moins rentable, comme au PMU, et il n'est jamais rentable pour le joueur.

Test Java du code livré (`outils/test/fr/eemicraft/casino/TestCourse.java`, 16 courses au hasard, cotes sur 200 000 courses, vraie proba sur 400 000 autres) :

| Pari | Retour moyen (pondéré par la proba) | Meilleur pari, moyenne | Meilleur pari, maximum |
|---|---|---|---|
| Gagnant | 95,1 % | 96,4 % | 97,1 % |
| Placé | 94,9 % | 95,6 % | 96,0 % |
| Couplé | 93,5 % | 97,0 % | 99,0 % |
| Tiercé (93 %) | 85,5 % | 94,1 % | 98,3 % |

Le favori des cotes est le vrai favori dans 16 courses sur 16. Le calcul des cotes prend environ 1,4 s, hors du fil principal.

Ces retours restent comparables au plinko (94,6 %) et à la roue (96 %).

## 6. Le déroulé d'une course (environ 2 min, partagée)

1. **Paris ouverts : 75 s.**
   - Les 8 partants tournent au paddock.
   - Le tableau des cotes s'allume dans la salle des paris et sur le grand écran.
   - Annonces : dans le chat du casino à l'ouverture, puis « Fermeture des paris dans 10 s ».
2. **Départ : 5 s.**
   - Les chevaux passent dans les stalles. Ce sont des BlockDisplay, posées sur la piste à la ligne d'arrivée.
   - La cloche des écuries sonne et les portes disparaissent. Le reste des stalles s'enfonce dans le sol en 2 s, puis est retiré.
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
   - Les autres chevaux disparaissent dans un nuage, le gagnant est amené au rond des vainqueurs (40, 54), avec deux feux d'artifice.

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
  3. choisir la mise dans la barre des montants de `bets` (comme les autres jeux du casino), ou un montant libre tapé dans le chat (clic sur « Tes jetons », case 45) ; les cases des paris affichent les multiplicateurs (x min à x max, et celui de la sélection) ;
  4. valider.
- **Mes paris** : la liste des paris pris sur la course, avec leur gain possible.
- **Fiche d'un cheval** (clic droit) : ses 10 dernières courses, avec le terrain, la place et la cote.
- **Le fond** (choix d'Esteban) : fonds dessinés `chevaux` (54 cases) et `chevaux-fiche` (45 cases) dans la police `eemicraft:casino`, comme les autres menus, plus 5 icônes (`jeu_chevaux`, `ch_gagnant`, `ch_place`, `ch_couple`, `ch_tierce`). Le pack global est donc à republier avec le jar.
- **Entrées** : case 38 du menu `/casino`, `/casino chevaux` (alias `course`, `hippodrome`, `turf`), clic sur un guichet de la salle des paris, ou sur un cheval au paddock (pendant les paris : le choisit).

## 8. Technique

- **Chevaux** : de vrais `Horse` vanilla, sans IA, invulnérables, silencieux, non persistants (recréés au démarrage) et marqués d'un tag. Ils sont téléportés à chaque tick avec leurs passagers (`RETAIN_PASSENGERS`, comme les bateaux de la Course de bateaux). Pas besoin du pack.
- **Jockeys** : un `Mannequin` passager de chaque cheval, en armure de cuir teinte (casaque et toque). À vérifier en jeu : la pose assise du Mannequin sur un cheval. Repli possible : un ItemDisplay de casaque.
- **Sons** : galop rejoué près des spectateurs, cloche au départ, foule (`entity.generic.*`, ambiance) à l'arrivée.
- **Données** :
  - `chevaux.yml` : écurie, stats, historique, et le jour de la dernière mise à jour de forme ;
  - `data.yml` : les mises en cours par joueur (`on-horses`), remboursées au démarrage après un arrêt brutal, comme les tapis du poker ; un arrêt normal les rembourse tout de suite.
- **Top « Plus gros gains »** : `win(p, brut, mise, "course de chevaux")`, et `BigWins.gameName` affiche « Course de chevaux ».
- **PlaceholderAPI** : `%eemicasino_chevaux_etat%` (paris ouverts, course en cours…), `%eemicasino_chevaux_dernier%` (dernier gagnant).
- **Admin** (`/casino admin chevaux …`) :
  - `info` : état et liste des chevaux ;
  - `course` : ferme les paris dans 5 s ;
  - `annuler` : annule et rembourse ;
  - `cheval <id> <vitesse|endurance|depart|forme|terrain> <valeur>` ;
  - `reset-historique` ;
  - `/casino admin build` reconstruit la salle et l'hippodrome.
- **Config** :
  - section `chevaux` : `enabled`, `paris-secondes` 75, `simulations` 200000, `gain-max` 0 (sans plafond), `photo-finish` 0.05, `retour.*`, `cote-max.*`, `modele.*` facultatif (les constantes du §4) ;
  - `max-bet.chevaux`, `max-bet.chevaux-couple`, `max-bet.chevaux-tierce` : 0 = sans limite (défaut depuis la 1.6.1).
- **Passage secret** (1.6.1) : bibliothèque cachée derrière le panneau des classements, au sud-ouest du casino (x -24, z 30), reliée par un couloir à la même bibliothèque de la salle des paris (z 34) ; un clic l'ouvre 6 s.
- **Pack** : fonds des deux menus et icônes (voir §7). Les chevaux, jockeys et stalles sont vanilla.
- **Reconstruction** : `chevaux.enabled` entre dans la signature de construction de la salle. Au redémarrage de l'installation, la salle puis l'hippodrome sont reposés (passage du portail compris) ; 60 chunks de l'hippodrome passent en forceload. Limites : barrières invisibles derrière la forêt.
- **Portée d'affichage** : les Mannequin (catégorie « other ») ne sont suivis qu'à 64 blocs dans `spigot.yml` : à monter à 128 pour le monde `casino` (`world-settings: casino: entity-tracking-range: other: 128`), sinon les jockeys peuvent disparaître vus des gradins.

## 9. Réponses d'Esteban (03/12)

1. **Jour** (pas de nocturne).
2. **Paris** : les 4 types (« ce qui te semble le plus fun »).
3. **Menus** : fonds dessinés, pack à republier.
4. **Noms** : la liste du §3 reste.
5. **Cycle** : 75 s de paris, oui.

Vue depuis les gradins, calculée : depuis le rang du haut (œil en y 110,6, z 39), la ligne de vue vers la ligne droite opposée passe sous le bord du toit (y 113 en z 57). Elle passe aussi juste sous le lambrequin pour le bas du grand écran.

Non vérifié en jeu (tout est hors serveur à ce stade) :
- la fluidité des chevaux téléportés à chaque tick ;
- la pose des Mannequin à cheval.
