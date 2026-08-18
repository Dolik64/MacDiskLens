#!/bin/zsh
set -euo pipefail

PROJECT_DIR="$(cd "$(dirname "$0")" && pwd)"
BUILD_DIR="$PROJECT_DIR/build/classes"

if ! command -v javac >/dev/null 2>&1; then
  echo "Chybí JDK 17 nebo novější (příkaz javac)."
  echo "Nainstaluj JDK v IntelliJ IDEA: Project Structure → SDK → Download JDK."
  read -r "?Stiskni Enter pro ukončení…"
  exit 1
fi

rm -rf "$PROJECT_DIR/build"
mkdir -p "$BUILD_DIR"
find "$PROJECT_DIR/src/main/java" -name '*.java' -print0 \
  | xargs -0 javac --release 17 -encoding UTF-8 -d "$BUILD_DIR"

java -cp "$BUILD_DIR" cz.jirkadolezal.macdisklens.App
