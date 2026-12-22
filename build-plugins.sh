#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
# Use the two exact releases pinned in enderpin.lock.
runtime=${ENDERPIN_RUNTIME:-"$HOME/Library/Caches/enderpin/sha512/runtime"}
sha=b42e65870c967e066c4ec464fcebfa115658facb676e0cce6077116b094e0b78
velocity="$runtime/sha256-$sha/velocity-4.4.1-1.jar"
echo "$sha  $velocity" | shasum -a 256 -c -
gradle -p bridge -PvelocityJar="$velocity" clean build
test -d lobby/run/libraries/io/papermc/paper/paper-api/26.4.1.build.79-alpha
classes=$(mktemp -d)
trap 'rm -rf "$classes"' EXIT
javac -proc:none -encoding UTF-8 -cp "$(find lobby/run/libraries -name '*.jar' | LC_ALL=C sort | paste -sd: -)" \
    -d "$classes" snow-lobby/src/me/aomona/lobby/*.java
jar --create --date=2026-01-01T00:00:00Z --file lobby/files/plugins/snow-lobby.jar \
    -C "$classes" . -C snow-lobby plugin.yml
cp bridge/build/libs/aomona-bridge.jar proxy/files/plugins/
cp bridge/build/libs/features.jar bridge/dist/
shasum -a 256 bridge/dist/features.jar | cut -d" " -f1 >bridge/dist/features.sha256
