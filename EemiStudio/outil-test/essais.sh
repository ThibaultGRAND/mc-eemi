#!/usr/bin/env bash
# Outils hors serveur du studio (sans Maven : compile les classes sans Bukkit).
#   bash outil-test/essais.sh econ [attente croissance]    simulation de l'économie (durée d'un studio)
#   bash outil-test/essais.sh render <dossier>               vidages de la maquette pour render_iso.py
#   bash outil-test/essais.sh apercus <dossier>              vidages + tous les rendus de apercus/
# Variable JDK : dossier bin d'un JDK 21+ (par défaut le JDK des outils de la session).
set -e
cd "$(dirname "$0")/.."
JDK="${JDK:-$(ls -d "$LOCALAPPDATA"/Temp/claude/*/*/scratchpad/tools/jdk-25*/bin 2>/dev/null | head -1)}"
OUT="${TMPDIR:-/tmp}/studio_outils"
rm -rf "$OUT"; mkdir -p "$OUT"
"$JDK/javac" --release 21 -encoding UTF-8 -nowarn -d "$(cygpath -w "$OUT")" \
  $(ls src/main/java/fr/eemicraft/studio/*.java src/main/java/fr/eemicraft/studio/build/*.java | grep -v BukkitSink) outil-test/fr/eemicraft/studio/*.java
run() { "$JDK/java" -Xmx3g -cp "$(cygpath -w "$OUT")" "$@"; }
case "$1" in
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
    ;;
  *) echo "usage : essais.sh econ|render|apercus" ;;
esac
