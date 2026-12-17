#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
: "${JAVA_HOME:?Java 25 JDK required}" "${PAPER_DIR:?Path to a bootstrapped Paper 26.2 server required}"
mkdir -p build/classes build/libs
cp=$(find "$PAPER_DIR/libraries" -type f -name '*.jar' -printf '%p:' | sed 's/:$//')
"$JAVA_HOME/bin/javac" --release 25 -cp "$PAPER_DIR/versions/26.2/paper-26.2.jar:$cp${JAVAC_EXTRA_CP:+:$JAVAC_EXTRA_CP}" -d build/classes $(find src/main/java -name '*.java')
"$JAVA_HOME/bin/jar" --create --file build/libs/Snowball-1.1.0.jar -C build/classes . -C src/main/resources .
