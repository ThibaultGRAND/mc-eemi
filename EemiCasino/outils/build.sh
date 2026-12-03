#!/usr/bin/env bash
# Compile le jar SANS Maven (javac + jar du JDK, dependances prises dans ~/.m2), comme EemiStudio/outil-test/build.sh.
# Sortie : target/EemiCasino-<version du pom>.jar (plugin.yml filtre : ${project.version}).
#   JDK=<dossier bin d'un JDK 21+> bash outils/build.sh
set -e
cd "$(dirname "$0")/.."
JDK="${JDK:-$(ls -d "$LOCALAPPDATA"/Temp/claude/*/*/scratchpad/tools/jdk-25*/bin 2>/dev/null | head -1)}"
VER=$(sed -n '/<artifactId>EemiCasino<\/artifactId>/,/<\/version>/p' pom.xml | grep -m1 -oP '(?<=<version>)[^<]+')
M2="$HOME/.m2/repository"
CP=""
for j in io/papermc/paper/paper-api/26.3.build.218-stable/paper-api-26.3.build.218-stable.jar \
         net/kyori/adventure-api/5.2.0/adventure-api-5.2.0.jar net/kyori/adventure-key/5.2.0/adventure-key-5.2.0.jar \
         net/kyori/examination-api/1.3.0/examination-api-1.3.0.jar net/kyori/option/1.1.0/option-1.1.0.jar \
         net/kyori/adventure-text-serializer-legacy/5.2.0/adventure-text-serializer-legacy-5.2.0.jar \
         org/joml/joml/1.10.9/joml-1.10.9.jar com/google/guava/guava/33.6.0-jre/guava-33.6.0-jre.jar \
         org/jspecify/jspecify/1.0.0/jspecify-1.0.0.jar org/jetbrains/annotations/26.1.0/annotations-26.1.0.jar \
         net/md-5/bungeecord-chat/1.21-R0.2-deprecated+build.21/bungeecord-chat-1.21-R0.2-deprecated+build.21.jar \
         com/google/code/gson/gson/2.14.0/gson-2.14.0.jar org/slf4j/slf4j-api/2.0.17/slf4j-api-2.0.17.jar \
         me/clip/placeholderapi/2.11.6/placeholderapi-2.11.6.jar \
         net/kyori/adventure-text-serializer-plain/5.2.0/adventure-text-serializer-plain-5.2.0.jar; do
  CP="$CP;$(cygpath -w "$M2/$j")"
done
OUT=target/classes
rm -rf target; mkdir -p "$OUT"
"$JDK/javac" --release 21 -encoding UTF-8 -nowarn -Xlint:none -cp "${CP#;}" -d "$OUT" $(find src/main/java -name '*.java')
cp -r src/main/resources/. "$OUT/"
sed "s/\${project.version}/$VER/" src/main/resources/plugin.yml > "$OUT/plugin.yml"
"$JDK/jar" --create --file "target/EemiCasino-$VER.jar" -C "$OUT" .
echo "target/EemiCasino-$VER.jar"
