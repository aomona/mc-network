#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
runtime=${ENDERPIN_RUNTIME:-"$HOME/Library/Caches/enderpin/sha512/runtime"}
srv="$runtime/server-20079a472e74225dc17f924ae69eb7710b372f58"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
src=map-id/src/me/aomona/map
unzip -qj survival/run/mods/fabric-api-0.170.0+26.4.1.jar 'META-INF/jars/*.jar' -d "$tmp"
fabric="$tmp/*:$srv/versions/26.4.1/server-26.4.1.jar:$(find "$srv/libraries" "$runtime"/sha1-*/fabric-loader-0.20.1.jar -name '*.jar' | paste -sd: -)"
paper=$(find lobby/run/libraries -name '*.jar' | LC_ALL=C sort | paste -sd: -)
mkdir -p shared/map-id/files/mods lobby/files/plugins
javac -proc:none -d "$tmp/tests" "$src/MapId.java" map-id/test/MapIdTest.java
java -ea -cp "$tmp/tests" me.aomona.map.MapIdTest "$tmp"
build_adapter() {
    javac -proc:none -encoding UTF-8 -cp "$2" -d "$tmp/$1" "$src/MapId.java" "$src/${1}MapId.java"
    jar --create --date=2026-01-01T00:00:00Z --file "$4/aomona-map-id.jar" \
        -C "$tmp/$1" . -C map-id/resources "$3"
}
build_adapter Fabric "$fabric" fabric.mod.json shared/map-id/files/mods
build_adapter Paper "$paper" plugin.yml lobby/files/plugins
client="$tmp/Fabric:$fabric:$PWD/client/run/mods/*"
javac -proc:none -cp "$client" -d "$tmp/tests" map-id/test/CompatibilityTest.java
(cd "$tmp" && java -ea -cp "$tmp/tests:$client" me.aomona.map.CompatibilityTest)
