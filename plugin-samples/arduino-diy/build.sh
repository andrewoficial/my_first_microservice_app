#!/usr/bin/env sh
set -eu

SAMPLE_DIR=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
ROOT=$(CDPATH= cd -- "$SAMPLE_DIR/../.." && pwd)
BUILD_DIR="$SAMPLE_DIR/build/classes"
API_JAR="$ROOT/local-mvn/org/example/plugin-api/1.0.0/plugin-api-1.0.0.jar"

if [ ! -f "$API_JAR" ]; then
    echo "Missing plugin-api jar: $API_JAR" >&2
    echo "Build it: mvn -f plugin-api/pom.xml -B package" >&2
    exit 1
fi

rm -rf "$BUILD_DIR"
mkdir -p "$BUILD_DIR"

javac -encoding UTF-8 -cp "$API_JAR" -d "$BUILD_DIR" \
    "$SAMPLE_DIR/src/main/java/org/example/plugins/samples/ArduinoDiyCatalog.java"

jar --create --file "$ROOT/plugins/arduino-diy-1.0.3.jar" \
    -C "$BUILD_DIR" . -C "$SAMPLE_DIR" META-INF

echo "Sample plugin built: $ROOT/plugins/arduino-diy-1.0.3.jar"
