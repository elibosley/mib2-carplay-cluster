#!/bin/sh
# The phone as courier between the Mac and the car (wireless/ota/README.md): the Mac publishes packs to the relay server, the
# store page there (/store, on the phone) chooses which the car should have, the phone's shortcut carries what is missing to
# the unit and brings the unit's status and logs back.
#
#   wireless/courier.sh deploy [HOST]       the relay (ota/relay.py) on an Unraid server (default unraid.local) as the
#                                           car-relay container on its appnet network, with a token made there once
#   wireless/courier.sh unit KEYFILE        once, with the Mac on the car's hotspot: ota.sh and wlcp-unpack to /mnt/ota/wlcp,
#                                           and the phone's public key (an ssh-rsa line in KEYFILE) beside the Mac's on the unit
#   wireless/courier.sh packs [ID...]       publish the packs built by make -C wireless packs (all, or these)
#   wireless/courier.sh store               what the server knows: the packs, what the store asks for, what the car said
#   wireless/courier.sh fetch               the newest status and logs report into build/logs/courier-<time>/
#   wireless/courier.sh latest              the bundle the car would get at the next connection
#   wireless/courier.sh shortcut            the phone's shortcut (ota/courier.cherri) with the server's address and token,
#                                           compiled and signed on this Mac by Cherri: build/courier/Car Courier.shortcut
#
# The server's address and token are kept out of the repository, in ~/.config/mib2-courier:
#   URL=https://car.example.com
#   TOKEN=...
set -eu
R=$(cd "$(dirname "$0")/.." && pwd)
CONF=$HOME/.config/mib2-courier
conf() {
    [ -r "$CONF" ] || { echo "courier: no $CONF (URL= and TOKEN= lines; wireless/ota/README.md)" >&2; exit 1; }
    URL=$(sed -n 's/^URL=//p' "$CONF"); TOKEN=$(sed -n 's/^TOKEN=//p' "$CONF")
    [ -n "$URL" ] && [ -n "$TOKEN" ] || { echo "courier: $CONF needs URL= and TOKEN=" >&2; exit 1; }
}
api() {     # METHOD PATH [curl options...]
    m=$1 p=$2; shift 2
    curl -fsS --max-time 300 -X "$m" -H "Authorization: Bearer $TOKEN" "$@" "$URL$p"
}

case "${1:-}" in
deploy)
    H=${2:-unraid.local}
    D=/mnt/user/appdata/car-relay
    ssh "$H" "mkdir -p $D/data && chmod 700 $D/data"
    scp -q "$R/wireless/ota/relay.py" "$R/wireless/ota/store.html" "$H:$D/"
    # the token is made on the server and never leaves it except into ~/.config/mib2-courier by hand
    ssh "$H" "test -s $D/data/token || (umask 077; head -c 32 /dev/urandom | od -An -tx1 | tr -d ' \n' > $D/data/token)
        docker rm -f car-relay >/dev/null 2>&1 || true
        docker run -d --name car-relay --restart unless-stopped --network appnet \
            -v $D/relay.py:/app/relay.py:ro -v $D/store.html:/app/store.html:ro -v $D/data:/data -e RELAY_DATA=/data \
            python:3.13-slim python -u /app/relay.py >/dev/null
        sleep 2; docker exec car-relay python -c \"import urllib.request; print(urllib.request.urlopen('http://127.0.0.1:8080/health').read().decode().strip())\""
    echo "courier: car-relay runs on $H; the token is in $D/data/token" ;;
unit)
    K=${2:?usage: courier.sh unit KEYFILE}
    head -c 8 "$K" | grep -q '^ssh-rsa ' || { echo "courier: $K is not an ssh-rsa key; the unit's OpenSSH 5.2 knows no other (make an RSA key in Shortcuts)" >&2; exit 1; }
    U() { sh "$R/tools/unit-ssh.sh" wifi "$@"; }
    B=$R/build/wireless/ota/wlcp-unpack
    [ -f "$B" ] || { echo "courier: no $B; run: make -C wireless unpack" >&2; exit 1; }
    U "mkdir -p /mnt/ota/wlcp/bin && cat > /mnt/ota/wlcp/ota.sh && chmod 755 /mnt/ota/wlcp/ota.sh" < "$R/wireless/ota/ota.sh"
    U "cat > /mnt/ota/wlcp/bin/wlcp-unpack.new && chmod 755 /mnt/ota/wlcp/bin/wlcp-unpack.new && mv -f /mnt/ota/wlcp/bin/wlcp-unpack.new /mnt/ota/wlcp/bin/wlcp-unpack" < "$B"
    # the file that holds the Mac's key (comment mib2-head-unit) is the one the unit's sshd reads
    A=$(U "grep -l mib2-head-unit \$(find /mnt /etc /root -name 'authorized_keys*' 2>/dev/null) 2>/dev/null | head -1" | tr -d '\r')
    [ -n "$A" ] || { echo "courier: the unit's authorized_keys file was not found" >&2; exit 1; }
    k=$(tr -d '\r\n' < "$K")
    if U "grep -qF '$(echo "$k" | cut -d' ' -f2)' $A"; then echo "courier: the phone's key is already in $A"
    else U "cp $A $A.before-courier 2>/dev/null; echo '$k' >> $A" && echo "courier: the phone's key added to $A"; fi
    U "ksh /mnt/ota/wlcp/ota.sh status" ;;
packs)
    conf
    shift
    D=$R/build/wireless/packs
    ls "$D"/*.tar > /dev/null 2>&1 || { echo "courier: no packs; run: make -C wireless packs" >&2; exit 1; }
    for f in "$D"/*.tar; do
        id=$(basename "$f" .tar)
        if [ $# -gt 0 ]; then case " $* " in *" $id "*) ;; *) continue ;; esac; fi
        api PUT /v1/packs --data-binary "@$f" -H 'Content-Type: application/x-tar' > /dev/null && echo "courier: published $id ($(wc -c < "$f" | tr -d ' ') bytes)"
    done
    echo "courier: choose on $URL/store; the phone carries them at the next CarPlay connection" ;;
store)
    conf; api GET /v1/store ;;
latest)
    conf; api GET /v1/latest ;;
fetch)
    conf
    OUT=$R/build/logs/courier-$(date +%Y%m%d-%H%M%S); mkdir -p "$OUT"
    names=$(api GET /v1/reports)
    for kind in status logs; do
        n=$(echo "$names" | grep -- "-$kind.txt\$" | head -1)
        [ -n "$n" ] || { echo "courier: no $kind report yet"; continue; }
        api GET "/v1/reports/$n" -o "$OUT/$n"
        echo "courier: $n"
    done
    # the logs report as the files unit.sh logs would have written
    L=$(ls "$OUT"/*-logs.txt 2>/dev/null | head -1)
    if [ -n "$L" ]; then
        awk -v d="$OUT" '/^==> .* <==$/ { f = $2; sub(/.*\//, "", f); out = d "/" f; next } out { print > out }' "$L"
        mv "$OUT/VCAndroidAuto.log" "$OUT/cluster.log" 2>/dev/null || true
    fi
    echo "courier: in $OUT" ;;
shortcut)
    conf
    C=${CHERRI:-$(command -v cherri || echo "$HOME/go/bin/cherri")}
    [ -x "$C" ] || { echo "courier: no Cherri; run: go install github.com/electrikmilk/cherri/v3@v3.0.1" >&2; exit 1; }
    # only characters that can't break out of a Cherri string
    echo "$URL" | grep -qE '^https://[A-Za-z0-9.-]+(:[0-9]+)?$' || { echo "courier: URL must be https://host" >&2; exit 1; }
    echo "$TOKEN" | grep -qE '^[A-Za-z0-9]+$' || { echo "courier: TOKEN must be letters and digits" >&2; exit 1; }
    OUT=$R/build/courier; mkdir -p "$OUT"; chmod 700 "$OUT"
    # the source with the token, and every file made from it, only in build/courier (mode 700): the token is in the shortcut
    (umask 077; sed "s|__URL__|$URL|; s|__TOKEN__|$TOKEN|g" "$R/wireless/ota/courier.cherri" > "$OUT/courier.cherri")
    (cd "$OUT" && "$C" courier.cherri --share=anyone -o "Car Courier.shortcut")
    rm -f "$OUT/courier.cherri" "$OUT/courier_processed.cherri" "$OUT/Car Courier_unsigned.shortcut"
    [ -s "$OUT/Car Courier.shortcut" ] || { echo "courier: no signed shortcut came out" >&2; exit 1; }
    chmod 600 "$OUT/Car Courier.shortcut"
    echo "courier: $OUT/Car Courier.shortcut (it holds the token: AirDrop it to the phone only)" ;;
*) sed -n '2,19p' "$0"; exit 1 ;;
esac
