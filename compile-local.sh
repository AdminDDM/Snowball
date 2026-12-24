#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
: "${JAVA_HOME:?JDK 25 required}" "${PAPER_LEGACY_DIR:?Path to a bootstrapped Paper 1.20.1 server required}" "${PAPER_MODERN_DIR:?Path to a bootstrapped Paper 1.21.1 server required}"
old_cp="$PAPER_LEGACY_DIR/versions/1.20.1/paper-1.20.1.jar:$(find "$PAPER_LEGACY_DIR/libraries" -type f -name '*.jar' -printf '%p:' | sed 's/:$//')"
new_cp="$PAPER_MODERN_DIR/versions/1.21.1/paper-1.21.1.jar:$(find "$PAPER_MODERN_DIR/libraries" -type f -name '*.jar' -printf '%p:' | sed 's/:$//')"
rm -rf build/classes
mkdir -p build/classes build/libs
"$JAVA_HOME/bin/javac" --release 17 -proc:none -cp "$old_cp${JAVAC_EXTRA_CP:+:$JAVAC_EXTRA_CP}" -d build/classes $(find src/main/java src/legacy/java -name '*.java')
"$JAVA_HOME/bin/javac" --release 17 -proc:none -cp "build/classes:$new_cp${JAVAC_EXTRA_CP:+:$JAVAC_EXTRA_CP}" -d build/classes $(find src/modern/java -name '*.java')
printf 'Manifest-Version: 1.0\nPaperweight-Mappings-Namespace: mojang\n\n' > build/manifest.mf
"$JAVA_HOME/bin/jar" --create --file build/libs/Snowball-1.1.1-Paper-Universal.jar --manifest build/manifest.mf -C build/classes . -C src/main/resources .
