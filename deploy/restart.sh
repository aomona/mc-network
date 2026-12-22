#!/usr/bin/env bash
# Only a trusted SSH operator can request a restart. Minecraft votes only shorten the wait.
set -euo pipefail
cd "$(dirname "$0")"
host=opc@129.225.132.162
dir=/srv/enderpin/proxy/workspace/proxy/run/plugins/aomonabridge
if (( $# == 0 )); then
    echo "Usage: $0 lobby|survival|creative_flat|creative_seed|proxy [more targets...]" >&2
    exit 2
fi
for name in "$@"; do
    case "$name" in
        lobby|survival|creative_flat|creative_seed|proxy) ;;
        *) echo "Unknown service: $name" >&2; exit 2 ;;
    esac
done
notice() {
    ssh "$host" sudo -u ep_proxy python3 -I - "$dir" "$@" < ansible/files/maintenance.py
}
notice wait "$@"
for name in "$@"; do
    notice drain "$name"
    ssh "$host" sudo systemctl restart "enderpin-$name"
    case "$name" in
        lobby) port=25571 ;;
        survival) port=25572 ;;
        creative_flat) port=25573 ;;
        creative_seed) port=25574 ;;
        proxy) port=25575 ;;
    esac
    ssh "$host" "for n in {1..180}; do ss -Hltn 'sport = :$port' | grep -q . && exit 0; sleep 1; done; exit 1"
done
