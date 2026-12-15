#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT
javac -encoding UTF-8 -d "$TMP" \
  app/src/com/dsh/doomwalker/GameEngine.java \
  tests/DoomEngineSmokeTest.java
java -cp "$TMP" DoomEngineSmokeTest
