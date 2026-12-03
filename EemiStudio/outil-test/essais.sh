#!/usr/bin/env bash
# Outils hors serveur du studio (sans Maven : build.sh puis les outils).
#   bash outil-test/essais.sh show                          vérifie les transformations des objets (avec et sans pack)
#   bash outil-test/essais.sh pack                          écrit pack/StudioPack.zip
#   bash outil-test/essais.sh econ [attente croissance]    simulation de l'économie (durée d'un studio)
#   bash outil-test/essais.sh render <dossier>               vidages de la maquette pour render_iso.py
#   bash outil-test/essais.sh apercus <dossier>              vidages + tous les rendus de apercus/
# Variable JDK : dossier bin d'un JDK 21+ (par défaut le JDK des outils de la session).
set -e
cd "$(dirname "$0")/.."
JDK="${JDK:-$(ls -d "$LOCALAPPDATA"/Temp/claude/*/*/scratchpad/tools/jdk-25*/bin "$LOCALAPPDATA"/Temp/claude/*/*/scratchpad/tools/jdk/jdk-25*/bin 2>/dev/null | head -1)}"
# compile d'abord le plugin (target/classes, voir build.sh), puis les outils avec paper-api et ses dépendances
JDK="$JDK" bash outil-test/build.sh >/dev/null
M2="$HOME/.m2/repository"
CP="$(cygpath -w target/classes)"
for f in $(find "$M2/io/papermc/paper/paper-api/26.3.build.218-stable" "$M2/org/joml" "$M2/net/kyori" "$M2/org/jetbrains" "$M2/com/google/guava" "$M2/net/md-5" -name '*.jar' 2>/dev/null | grep -v sources); do CP="$CP;$(cygpath -w "$f")"; done
OUT="${TMPDIR:-/tmp}/studio_outils"
rm -rf "$OUT"; mkdir -p "$OUT"
"$JDK/javac" --release 21 -encoding UTF-8 -nowarn -proc:none -cp "$CP" -d "$(cygpath -w "$OUT")" outil-test/fr/eemicraft/studio/*.java
run() { "$JDK/java" -Xmx3g -cp "$(cygpath -w "$OUT");$CP" "$@"; }
case "$1" in
  show) run fr.eemicraft.studio.TestShow ;;
  pack) mkdir -p pack; run fr.eemicraft.studio.GenPack "$(cygpath -w pack/StudioPack.zip)" ;;
  econ) run fr.eemicraft.studio.TestEcon ${2:+"$2"} ${3:+"$3"} ;;
  render) rm -rf "$2"; run fr.eemicraft.studio.TestRender "$(cygpath -w "$2")" ;;
  apercus)
    R="$2"; rm -rf "$R"; run fr.eemicraft.studio.TestRender "$(cygpath -w "$R")"
    P="python -I outil-test/render_iso.py"
    $P "$R/studio_complet.txt" apercus/studio_complet_nuit.png --nuit --px 9
    $P "$R/studio_complet.txt" apercus/studio_complet_jour.png --px 9
    $P "$R/etape_3.txt" apercus/studio_interieur.png --px 10
    $P "$R/etape_3.txt" apercus/studio_interieur_nuit.png --px 10 --nuit
    for k in 0 1 2 3; do $P "$R/etape_$k.txt" "$R/etape_$k.png" --px 6; done
    python -I outil-test/planche.py "$R" apercus/progression.png
    $P "$R/anim" apercus/studio_anim.gif --nuit --px 7
    $P "$R/campus.txt" apercus/campus_nuit.png --nuit --px 3
    $P "$R/modeles.txt" apercus/modeles_pack.png --px 22
    ;;
  *) echo "usage : essais.sh show|pack|econ|render|apercus" ;;
esac
