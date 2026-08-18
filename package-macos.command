#!/bin/zsh
set -euo pipefail

PROJECT_DIR="$(cd "$(dirname "$0")" && pwd)"
CLASSES_DIR="$PROJECT_DIR/build/classes"
INPUT_DIR="$PROJECT_DIR/build/input"
DIST_DIR="$PROJECT_DIR/dist"

for tool in javac jar jpackage; do
  if ! command -v "$tool" >/dev/null 2>&1; then
    echo "Chybí nástroj $tool. Použij plné JDK 17 nebo novější."
    read -r "?Stiskni Enter pro ukončení…"
    exit 1
  fi
done

rm -rf "$PROJECT_DIR/build" "$DIST_DIR"
mkdir -p "$CLASSES_DIR" "$INPUT_DIR" "$DIST_DIR"

find "$PROJECT_DIR/src/main/java" -name '*.java' -print0 \
  | xargs -0 javac --release 17 -encoding UTF-8 -d "$CLASSES_DIR"

jar --create \
  --file "$INPUT_DIR/MacDiskLens.jar" \
  --main-class cz.jirkadolezal.macdisklens.App \
  -C "$CLASSES_DIR" .

jpackage \
  --type app-image \
  --name MacDiskLens \
  --app-version 0.1.0 \
  --vendor "Jirka Dolezal" \
  --input "$INPUT_DIR" \
  --main-jar MacDiskLens.jar \
  --dest "$DIST_DIR" \
  --java-options "-Dapple.laf.useScreenMenuBar=true"

echo "Hotovo: $DIST_DIR/MacDiskLens.app"
open "$DIST_DIR"
