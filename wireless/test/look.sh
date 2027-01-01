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
    printf("%d|%s|%s|%d|%u\n", (int)c.right_hand_drive, c.oem_icon_label, c.oem_icon_file, c.hid_knob, c.main.features); return 0;
}
C
clang=$(ls /usr/bin/clang /usr/bin/clang-* 2>/dev/null | head -1)
$clang -w -D_GNU_SOURCE -I/card/airplayd/src -o r r.c /card/airplayd/src/ap_conf.c
# wlcpd's own settings reader, for now playing below
cat > w.c <<'C'
#include <stdio.h>
#include "wlcp_conf.h"
int main(int n, char **a) {
    static wlcp_conf c; char e[256] = "";
    (void)n; wlcp_conf_defaults(&c);
    if (wlcp_conf_load(&c, a[1], e, sizeof e)) { printf("refused: %s\n", e); return 1; }
    printf("%d\n", c.send_subscriptions); return 0;
}
C
W=/card/wlcpd
$clang -w -D_GNU_SOURCE -I$W -I$W/../common -o w w.c $W/../common/wl_file.c $W/wlcp_conf.c $W/wlcp_log.c $W/iap2_carplay.c $W/iap2_msg.c $W/iap2_ident.c $W/iap2_link.c
mkdir P/identity
printf 'name = Golf GTI\nmodel = Golf\nmanufacturer = Volkswagen\ndevice_id = 02:5A:5A:5A:5A:5B\nbt_id = 02:00:00:00:00:01' > P/identity/airplayd.conf    # no line end
cp P/identity/airplayd.conf P/identity/wlcpd.conf
cp /bt/airplayd.conf /bt/wlcpd.conf bt/
{ echo "P=$T/P; SETF=\$P/settings; IDD=\$P/identity; RUND=$T/run; g_idsay() { echo \"\$*\"; }"
  for d in ap:airplayd wd:wlcpd; do echo "${d%:*}_NAME=${d#*:} ${d%:*}_CONF=$T/bt/${d#*:}.conf ${d%:*}_RUN=$T/run/${d#*:}.conf"; done
  sed -n '/^LOOK_VW=/p; /^g_np() /p; /^g_look() {/,/^}/p; /^g_compose() {/,/^}/p' /bt/wlcp-guard.sh
  echo "LOOK_VW=$T/vw.png; NP_LIB=$T/np.so; g_compose ap && g_compose wd"; } > g.sh
bad=0; n=0
ok() { n=$((n + 1)); for x in ksh mksh; do $x g.sh; got=$(./r run/airplayd.conf) || true; [ "$got" = "$1" ] || { echo "FAIL $2 ($x): $got"; bad=1; }; done; }
CAR=/mnt/app/wlcp/bt/oem-icon.png
ok "1|Volkswagen|$CAR|0|8" "no settings, no picture on the unit"
cp /bt/oem-icon.png vw.png; ok "1|Volkswagen|$T/vw.png|0|8" "no settings"
printf 'v=1\nseq=3\nphones=default\ndrive=left\nicon=car\nicon_name=GTI\n' > P/settings; ok "0|GTI|$CAR|0|8" "left, car, GTI"
printf 'v=1\ndrive=right\nicon=own\nicon_name=VW' > P/settings; ok "1|VW|$CAR|0|8" "own picture, not there"
cp /bt/oem-icon.png P/icon.png; ok "1|VW|$T/P/icon.png|0|8" "own picture"
printf 'v=1\ndrive=x\nicon=\nicon_name=a = b\nlisten_port = 1\n' > P/settings; ok "1|Volkswagen|$T/vw.png|0|8" "words it doesn't know"
# the right knob (wireless/hmi/Knob.java): airplayd's knob is announced to the phone only while a choice is CarPlay's own control
printf 'v=1\nknob_press=carplay\n' > P/settings; ok "1|Volkswagen|$T/vw.png|1|10" "knob press in CarPlay"
printf 'v=1\nknob_press=siri\nknob_turn=carplay\n' > P/settings; ok "1|Volkswagen|$T/vw.png|1|10" "knob turn in CarPlay"
printf 'v=1\nknob_press=siri\nknob_hold=carplay\nknob_turn=tracks\n' > P/settings; ok "1|Volkswagen|$T/vw.png|0|8" "knob actions only"
if grep -q "oem_icon\|right_hand\|hid_knob" run/wlcpd.conf; then echo "FAIL: the look is in wlcpd's settings"; bad=1; fi
# now playing over Wi-Fi (wireless/np): wlcpd asks for the subscriptions only with the library there and not switched off
np() { for x in ksh mksh; do $x g.sh > /dev/null; c=$(grep -c "^send_subscriptions = yes$" run/wlcpd.conf || true); [ "$c" = "$1" ] || { echo "FAIL now playing, $2 ($x): $c"; bad=1; }
       grep -q send_subscriptions run/airplayd.conf && { echo "FAIL now playing in airplayd's settings"; bad=1; }; done; n=$((n + 1)); }
printf 'firmware = 1.0\nhardware = MHI2\nbt_addr = 02:00:00:00:00:01\nstart_device_id = 02:5A:5A:5A:5A:5B' > P/identity/wlcpd.conf   # as g_ident writes it, but no line end
np 0 "no library"
: > np.so; np 1 "the library there"
[ "$(./w run/wlcpd.conf)" = 1 ] || { echo "FAIL wlcpd's own reader: $(./w run/wlcpd.conf)"; bad=1; }
: > P/NOW_PLAYING_OFF; np 0 "switched off"
rm -f P/NOW_PLAYING_OFF np.so
grep -q 'test "$1" = wd && g_np && _s_l=$NP_LIB' /bt/wlcp-guard.sh && grep -q 'test -z "$_s_l" || { LD_PRELOAD=$_s_l; export LD_PRELOAD; }' /bt/wlcp-guard.sh \
    || { echo "FAIL the guard does not start wlcpd with the library"; bad=1; }
[ $bad = 0 ] && echo "LOOK_OK $n settings read back by the receiver's own code"
