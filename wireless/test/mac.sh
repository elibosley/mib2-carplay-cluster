#!/bin/sh
# unit.sh as it runs on the Mac, with an ssh that goes into a simulated unit in a container.
set -eu
HERE=$(cd "$(dirname "$0")" && pwd); R=$(cd "$HERE/../.." && pwd)
T=$(mktemp -d)
C=$(docker run -d --network none -v "$HERE":/test:ro -v "$R/firmware":/fw:ro -v "$R/build/wireless/package":/pkg:ro mibwl sleep 900)
trap 'docker rm -f $C > /dev/null 2>&1; rm -rf "$T"' EXIT
docker exec $C sh -c 'set -- ksh; . /test/simunit.sh'
mkdir -p "$T/.ssh" "$T/bin"; echo none > "$T/.ssh/mib2_rsa"
cat > "$T/bin/ssh" <<S
#!/bin/sh
while [ "\$1" != root@10.173.189.1 ]; do [ \$# -gt 1 ] || { echo "ssh: no unit address" >&2; exit 255; }; shift; done
shift
exec docker exec -i $C /bin/ksh -c "\$*"
S
chmod +x "$T/bin/ssh"
export HOME_REAL="$HOME"
fails=0; n=0
unit() { rc=0; HOME="$T" PATH="$T/bin:$PATH" DOCKER_CONFIG="${DOCKER_CONFIG:-$HOME_REAL/.docker}" sh "$R/wireless/unit.sh" "$@" > "$T/out" 2>&1 || rc=$?; }
ok() { n=$((n + 1)); if eval "$1"; then echo "  ok   $2"; else echo "  FAIL $2"; sed 's/^/       | /' "$T/out" | tail -15; fails=$((fails + 1)); fi; }
on_unit() { docker exec $C sh -c "$1"; }

unit nonsense; ok '[ $rc = 1 ] && grep -q "wireless/unit.sh check" "$T/out"' "unknown word: the usage"
unit check; ok '[ $rc = 0 ]' "check runs to the end"; cp "$T/out" "$R/build/wireless/mac-check.txt"
unit status; ok '[ $rc != 0 ]' "status before copy: an error, not silence"
unit copy; ok '[ $rc = 0 ] && grep -q "copied and checked" "$T/out"' "copy"
ok 'on_unit "cd /pkg && find . -type f | while read f; do cmp \$f /net/mmx/mnt/ota/wlcp-card/\$f || exit 1; done"' "... every file is the same on the unit"
ok 'on_unit "cmp /fw/btstack /net/mmx/mnt/app/eso/bin/apps/btstack && [ ! -e /net/mmx/mnt/app/wlcp ]"' "... and nothing uses it yet"
unit copy; ok '[ $rc = 0 ] && on_unit "cd /net/mmx/mnt/ota && [ ! -e wlcp-card.new ] && [ ! -e wlcp-card.old ] && cmp /pkg/wl.sh wlcp-card/wl.sh"' "copy again: swapped, nothing left over"
on_unit "mkdir -p /net/mmx/mnt/ota/wlcp-card.new && cp /pkg/wl.sh /net/mmx/mnt/ota/wlcp-card.new/ && echo broken > /net/mmx/mnt/ota/wlcp-card.new/SHA1SUMS"
unit copy; ok '[ $rc = 0 ] && grep -q "already there: wl.sh" "$T/out" && grep -q "copying SHA1SUMS" "$T/out" && on_unit "cmp /pkg/SHA1SUMS /net/mmx/mnt/ota/wlcp-card/SHA1SUMS"' "a copy that broke off: carried on, the broken file sent again"
unit install; ok '[ $rc = 0 ] && grep -q "Installed at level log" "$T/out"' "install"
unit level probe; ok '[ $rc = 0 ] && on_unit "grep -q probe /net/mmx/mnt/persist/wlcp/BT_LEVEL"' "level probe"
unit level bridge; ok '[ $rc = 1 ] && grep -q "register has not passed" "$T/out"' "level bridge too early: refused"
on_unit 'mkdir -p /ramdisk/wlcp; echo "[9] level 2b done: x" > /ramdisk/wlcp/bthook.log; echo 1 > /ramdisk/wlcp/bt-count'
unit level bridge; ok '[ $rc = 0 ] && on_unit "cmp /pkg/cpnav-cluster-wireless.jar /net/mmx/mnt/app/cpnav/cpnav-cluster.jar"' "level bridge"
unit off; ok '[ $rc = 0 ] && on_unit "[ -e /net/mmx/mnt/persist/wlcp/BT_DISABLED ]"' "off"
unit on; ok '[ $rc = 0 ] && on_unit "[ ! -e /net/mmx/mnt/persist/wlcp/BT_DISABLED ]"' "on"
unit status; ok '[ $rc = 0 ] && grep -q "level: bridge" "$T/out"' "status"
PIC="$R/build/wireless/package/wlcp/payload/bt/oem-icon.png"
sips -s format jpeg -z 900 1400 "$PIC" --out "$T/my car.jpg" > /dev/null 2>&1
unit icon "$T/my car.jpg"; ok '[ $rc = 0 ] && on_unit "cd /net/mmx/mnt/persist/wlcp && grep -qx icon=own settings && [ \$(wc -c < icon.png) -le 8192 ] && head -c 4 icon.png | grep -q PNG && [ ! -e icon.png.new ]"' "icon: a large photo, made small, on the unit and chosen"
echo text > "$T/no.png"; unit icon "$T/no.png"; ok '[ $rc = 1 ] && grep -q "not a picture" "$T/out"' "icon: not a picture, refused"
unit look drive left; ok '[ $rc = 0 ] && on_unit "grep -qx drive=left /net/mmx/mnt/persist/wlcp/settings && grep -qx icon=own /net/mmx/mnt/persist/wlcp/settings"' "look drive"
on_unit 'echo "a test line" > /net/mmx/mnt/ota/wlcp/logs/bt-wrapper.log'
unit logs; D=$(sed -n 's/^unit.sh: logs in //p' "$T/out"); ok '[ $rc = 0 ] && grep -q "a test line" "$D/bt-wrapper.log" && grep -q "level 2b done" "$D/bthook-ramdisk.log"' "logs, the one in memory too"
case "$D" in "$R"/build/logs/wireless-*) rm -rf "$D" ;; esac
unit remove; ok '[ $rc = 0 ] && on_unit "cmp /fw/btstack /net/mmx/mnt/app/eso/bin/apps/btstack && cmp /pkg/cpnav-cluster-cable.jar /net/mmx/mnt/app/cpnav/cpnav-cluster.jar"' "remove: the factory Bluetooth program and the cable jar are back"

# the rescue card, on a folder that looks like an M.I.B. card
K="$T/a card"; mkdir -p "$K/mod/cpnav" "$K/esd/scripts"; echo arrows > "$K/mod/custom.sh"
card() { rc=0; sh "$R/wireless/rescue-card.sh" "$@" > "$T/out" 2>&1 || rc=$?; }
card "$K"; ok '[ $rc = 1 ] && grep -q arrows "$K/mod/custom.sh"' "rescue card: not an M.I.B. card, refused"
: > "$K/esd/scripts/custom.sh"
card "$K" undo; ok '[ $rc = 1 ] && grep -q arrows "$K/mod/custom.sh"' "... undo on another card: refused"
card "$K"; ok '[ $rc = 0 ] && cmp "$R/wireless/rescue/custom.sh" "$K/mod/custom.sh" && grep -q arrows "$K/mod/custom.sh.before-rescue"' "... made, the old custom.sh is kept"
card "$K"; ok '[ $rc = 0 ] && grep -q arrows "$K/mod/custom.sh.before-rescue"' "... made again: the old one is still kept"
card "$K" undo; ok '[ $rc = 0 ] && grep -q arrows "$K/mod/custom.sh" && [ "$(/bin/ls -A "$K/mod" | tr "\n" " ")" = "cpnav custom.sh " ]' "... undo: as before"

# the update card, on the same folder
up() { rc=0; sh "$R/wireless/update-card.sh" "$@" > "$T/out" 2>&1 || rc=$?; }
up "$T"; ok '[ $rc = 1 ] && grep -q "not an M.I.B. card" "$T/out"' "update card: not an M.I.B. card, refused"
up "$K" undo; ok '[ $rc = 1 ] && grep -q arrows "$K/mod/custom.sh"' "... undo on another card: refused"
: > "$K/mod/cpnav/UNINSTALL"; up "$K"; ok '[ $rc = 1 ] && grep -q arrows "$K/mod/custom.sh"' "... UNINSTALL on the card: refused"; rm "$K/mod/cpnav/UNINSTALL"
up "$K"; ok '[ $rc = 0 ] && cmp "$R/wireless/update/custom.sh" "$K/mod/custom.sh" && diff -r "$R/build/wireless/package" "$K/mod/wlcp-update/pkg" && cmp "$R/build/package/mod/cpnav/bin/libcpnav.so" "$K/mod/cpnav/bin/libcpnav.so" && grep -q arrows "$K/mod/custom.sh.before-update"' "... made, both parts are on it, the old custom.sh is kept"
up "$K"; ok '[ $rc = 0 ] && grep -q arrows "$K/mod/custom.sh.before-update"' "... made again: the old one is still kept"
if [ -f "$R/build/doom/doom" ]; then ok 'cmp "$R/build/doom/doom" "$K/mod/wlcp-update/doom/doom" && cmp "$R/doom/unit/run.sh" "$K/mod/wlcp-update/doom/run.sh" && [ "$(/bin/ls "$K/doom" | tr "\n" " ")" = "COPYING.txt CREDITS.txt freedoom1.wad from-update-card " ]' "... with Doom and its data"; fi
up "$K" undo; ok '[ $rc = 0 ] && grep -q arrows "$K/mod/custom.sh" && [ ! -e "$K/mod/wlcp-update" ] && [ ! -e "$K/doom" ]' "... undo: the old custom.sh is back"
echo "$n checks, $fails failed"
[ $fails = 0 ]
