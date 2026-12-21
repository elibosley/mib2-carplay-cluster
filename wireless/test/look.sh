#!/bin/sh
# The look of the car, from the settings file to the receiver: the guard's own g_compose writes airplayd's settings, and airplayd's own
# code reads them back. /card is the ported source tree, /bt what goes to the unit.
set -e
T=$(mktemp -d); cd "$T"; mkdir bt P run
cat > r.c <<'C'
#include <stdio.h>
#include "ap_conf.h"
int main(int n, char **a) {
    static ap_conf c; char e[256] = "";
    (void)n; ap_conf_defaults(&c);
    if (ap_conf_load(&c, a[1], e, sizeof e) || ap_conf_validate(&c, e, sizeof e)) { printf("refused: %s\n", e); return 1; }
    printf("%d|%s|%s\n", (int)c.right_hand_drive, c.oem_icon_label, c.oem_icon_file); return 0;
}
C
clang=$(ls /usr/bin/clang /usr/bin/clang-* 2>/dev/null | head -1)
$clang -w -D_GNU_SOURCE -I/card/airplayd/src -o r r.c /card/airplayd/src/ap_conf.c
mkdir P/identity
printf 'name = Golf GTI\nmodel = Golf\nmanufacturer = Volkswagen\ndevice_id = 02:5A:5A:5A:5A:5B\nbt_id = 02:00:00:00:00:01' > P/identity/airplayd.conf    # no line end
cp P/identity/airplayd.conf P/identity/wlcpd.conf
cp /bt/airplayd.conf /bt/wlcpd.conf bt/
{ echo "P=$T/P; SETF=\$P/settings; IDD=\$P/identity; RUND=$T/run; g_idsay() { echo \"\$*\"; }"
  for d in ap:airplayd wd:wlcpd; do echo "${d%:*}_NAME=${d#*:} ${d%:*}_CONF=$T/bt/${d#*:}.conf ${d%:*}_RUN=$T/run/${d#*:}.conf"; done
  sed -n '/^LOOK_VW=/p; /^g_look() {/,/^}/p; /^g_compose() {/,/^}/p' /bt/wlcp-guard.sh
  echo "LOOK_VW=$T/vw.png; g_compose ap && g_compose wd"; } > g.sh
bad=0; n=0
ok() { n=$((n + 1)); for x in ksh mksh; do $x g.sh; got=$(./r run/airplayd.conf) || true; [ "$got" = "$1" ] || { echo "FAIL $2 ($x): $got"; bad=1; }; done; }
CAR=/mnt/app/wlcp/bt/oem-icon.png
ok "1|Volkswagen|$CAR" "no settings, no picture on the unit"
cp /bt/oem-icon.png vw.png; ok "1|Volkswagen|$T/vw.png" "no settings"
printf 'v=1\nseq=3\nphones=default\ndrive=left\nicon=car\nicon_name=GTI\n' > P/settings; ok "0|GTI|$CAR" "left, car, GTI"
printf 'v=1\ndrive=right\nicon=own\nicon_name=VW' > P/settings; ok "1|VW|$CAR" "own picture, not there"
cp /bt/oem-icon.png P/icon.png; ok "1|VW|$T/P/icon.png" "own picture"
printf 'v=1\ndrive=x\nicon=\nicon_name=a = b\nlisten_port = 1\n' > P/settings; ok "1|Volkswagen|$T/vw.png" "words it doesn't know"
if grep -q "oem_icon\|right_hand" run/wlcpd.conf; then echo "FAIL: the look is in wlcpd's settings"; bad=1; fi
[ $bad = 0 ] && echo "LOOK_OK $n settings read back by the receiver's own code"
