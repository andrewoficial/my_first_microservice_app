#!/usr/bin/env sh
set -eu

SAMPLE_DIR=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
ROOT=$(CDPATH= cd -- "$SAMPLE_DIR/../.." && pwd)
BUILD_DIR="$SAMPLE_DIR/build/classes"

if [ ! -d "$ROOT/target/classes" ]; then
    echo "Build the host first: mvn -B package" >&2
    exit 1
fi

rm -rf "$BUILD_DIR"
mkdir -p "$BUILD_DIR"

javac -encoding UTF-8 -cp "$ROOT/target/classes" -d "$BUILD_DIR" \
    "$SAMPLE_DIR/src/main/java/org/example/plugins/samples/ArduinoDiyCatalog.java"

jar --create --file "$ROOT/plugins/arduino-diy-1.0.3.jar" \
    -C "$BUILD_DIR" . -C "$SAMPLE_DIR" META-INF

echo "Sample plugin built: $ROOT/plugins/arduino-diy-1.0.3.jar"
