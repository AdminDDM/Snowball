#!/usr/bin/env bash
# Run with a Java 25 JDK and local, unobfuscated 26.2 client or server game JAR.
# LIBRARIES points at a directory containing Mojang/Fabric Loader dependency JARs.
# FABRIC_API_JAR is the regular Fabric API 26.2 distribution JAR.
set -euo pipefail
cd "$(dirname "$0")"
: "${MINECRAFT_JAR:?Set MINECRAFT_JAR to an absolute path}"
: "${LIBRARIES:?Set LIBRARIES to an absolute path}"
: "${FABRIC_API_JAR:?Set FABRIC_API_JAR to an absolute path}"
j="${JAVA_HOME:+$JAVA_HOME/bin/}"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
unzip -oq "$FABRIC_API_JAR" 'META-INF/jars/*' -d "$tmp/api"
dep=$(find "$LIBRARIES" -name '*.jar' -print | paste -sd:)
mkdir -p "$tmp/classes" dist
cp LICENSE "$tmp/classes/"
find src/main/java -name '*.java' -print0 | xargs -0 "${j}javac" --release 25 -proc:none \
    -cp "$MINECRAFT_JAR:$dep:$tmp/api/META-INF/jars/*" -d "$tmp/classes"
"${j}jar" --create --file dist/Snowball-1.1.0-Fabric-26.2.jar -C "$tmp/classes" . -C src/main/resources .
