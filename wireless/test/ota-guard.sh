#!/bin/sh
# SPDX-License-Identifier: GPL-3.0-or-later
# the guard's g_ota (port/card.py) from the built guard, in the shell given: the menus' request starts ota.sh apply once, as a
# program of its own without the Bluetooth library, and goes; no store on the unit: nothing. As doom/test/script.sh does g_doom.
set -u
SH=${1:-ksh}
R=/tmp/r; rm -rf $R /tmp/st; mkdir -p $R /tmp/st
n=0 fails=0
ok() { n=$((n + 1)); if eval "$1"; then :; else fails=$((fails + 1)); echo "FAIL $2 ($SH)"; fi; }
printf '%s\n' 'echo "$*|${LD_PRELOAD:-}|${WLCP_BTHOOK:-}" >> /tmp/st/started' > /tmp/st/ota.sh
{ echo "R=$R; glog() { echo \"\$*\" >> /tmp/st/glog; }"; sed -n '/^g_ota() {/,/^}/p' /guard; } > /tmp/g.sh
grep -q 'g_ota() {' /tmp/g.sh || { echo "FAIL: no g_ota in the guard"; exit 1; }
: > $R/ota.request
LD_PRELOAD=/lib/bt.so WLCP_BTHOOK=bridge $SH -c ". /tmp/g.sh; OTA_SH=/tmp/st/ota.sh; g_ota; wait" 2>/dev/null
sleep 1
ok '[ "$(cat /tmp/st/started)" = "apply||" ] && [ ! -e $R/ota.request ]' "the request starts apply once, without the library, and goes"
ok 'grep -q "the pack store" /tmp/st/glog' "a line in the guard's log"
rm -f /tmp/st/started; : > $R/ota.request
$SH -c ". /tmp/g.sh; OTA_SH=/tmp/st/none.sh; g_ota; wait"
ok '[ ! -e /tmp/st/started ] && [ ! -e $R/ota.request ]' "no store on the unit: the request goes, nothing starts"
ok '[ "$(grep -c "test -e \$R/ota.request && g_ota" /guard)" = 1 ]' "the guard's loop looks for it"
ok '[ "$(grep -c "^OTA_SH=/mnt/ota/wlcp/ota.sh" /guard)" = 1 ]' "the store's ota.sh on the unit"
echo "the guard's g_ota, $SH: $n checks, $fails failed"; [ $fails = 0 ]
