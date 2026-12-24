#!/usr/bin/env bash
# Java 25. Sync the client with Enderpin first; its mods and libraries are used as is.
set -euo pipefail
cd "$(dirname "$0")/.."
sep=:
native() { printf '%s\n' "$1"; }
native_list() { cat; }
runtime="$HOME/Library/Caches/enderpin/sha512/runtime"
if command -v cygpath >/dev/null; then # Git Bash on Windows
    sep=';'
    native() { cygpath -m "$1"; }
    native_list() { cygpath -m -f -; }
    runtime="$(cygpath -u "$LOCALAPPDATA")/enderpin/cache/sha512/runtime"
fi
runtime=${ENDERPIN_RUNTIME:-$runtime}
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
root=litematica-fix
out=client/files/mods/aomona-litematica-fix.jar

join() { native_list | paste -sd "$sep" -; }
# One loader and one mixin version; other cached versions would conflict.
game=$(find "$runtime"/sha* -name '*.jar' ! -path '*/versions/*' | awk -F/ '
    $NF ~ /^fabric-loader-/ && $NF != "fabric-loader-0.20.1.jar" {next}
    $NF ~ /^sponge-mixin-/ && $NF !~ /^sponge-mixin-0\.17\.5\+/ {next}
    $NF ~ /^minecraft-/ && $NF != "minecraft-26.4.1-client.jar" {next}
    $NF ~ /^(server|velocity|paper)/ {next}
    !seen[$NF]++' | join)
mods=$(printf '%s\n' "$PWD"/client/run/mods/{litematica,malilib,fabric-api}-*.jar | join)

mkdir -p "$tmp/mod" "$tmp/test" "$tmp/nomods" "$tmp/game-false" "$tmp/game-true" "$(dirname "$out")"
unzip -qj client/run/mods/fabric-api-*.jar 'META-INF/jars/*.jar' -d "$tmp/api"
api=$(find "$tmp/api" -name '*.jar' | join)
# @argfile: the class path is too long for a Windows command line.
printf -- '-cp "%s"\n' "$mods$sep$api$sep$game" >"$tmp/javac.args"
javac -proc:none -encoding UTF-8 "@$(native "$tmp/javac.args")" -d "$(native "$tmp/mod")" \
    $(find $root/src -name '*.java')
jar --create --date=2026-01-01T00:00:00Z --file "$out" -C "$(native "$tmp/mod")" . -C $root/resources .
javac -proc:none -encoding UTF-8 "@$(native "$tmp/javac.args")" -d "$(native "$tmp/test")" \
    $(find $root/test/src -name '*.java')
jar --create --file "$(native "$tmp/locktest.jar")" -C "$(native "$tmp/test")" . -C $root/test/resources .

printf -- '-cp "%s"\n' "$game" >"$tmp/java.args"
run() { # expectFixed, extra mods
    (cd "$tmp/game-$1" && java "@$(native "$tmp/java.args")" -Daomona.expectFixed="$1" \
        -Dfabric.modsFolder="$(native "$tmp/nomods")" -Dfabric.addMods="$mods$sep$(native "$tmp/locktest.jar")$2" \
        net.fabricmc.loader.impl.launch.knot.KnotClient \
        --gameDir "$(native "$tmp/game-$1")" --version 26.4.1 --accessToken 0)
}
# Without the mod the bug must reproduce; with it the lock must clear.
run false "" >"$tmp/false.log" 2>&1 & without=$!
run true "$sep$(native "$PWD/$out")" >"$tmp/true.log" 2>&1 & with=$!
status=0
wait $without || status=1
wait $with || status=1
if [ $status = 0 ]; then grep -h 'LockTest OK' "$tmp"/*.log; else cat "$tmp"/*.log; fi
exit $status
