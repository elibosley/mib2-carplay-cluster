#!/bin/sh
# ota/ota.sh, the unit's end of the phone courier and the pack store, in the shell given (ksh, mksh): status, logs, want,
# receive and apply, with the unit's folders in a temporary tree, sha1sum standing in for the RCC's and a stand-in for wlcp-unpack
set -u
SH=${1:-ksh}
T=$(mktemp -d); cd "$T"
mkdir -p card persist ram
export OTA_ROOT=$T/ota OTA_CARD=$T/card OTA_PERSIST=$T/persist OTA_RAM=$T/ram OTA_SHA1=sha1sum OTA_PARKED_WAIT=1 \
    OTA_UNPACK="python3 -I /test/unpack-standin.py"
O="$SH /ota/ota.sh"
IN=$T/ota/inbox
n=0 bad=0
ok() { n=$((n + 1)); if [ "$2" = "$3" ]; then :; else bad=1; echo "FAIL $1 ($SH): got <$2> want <$3>"; fi; }
st() { $O status | grep -E "^($1)=" | tr '\n' ' '; }

ok "status, nothing there" "$($O status | grep -v '^time=' | tr '\n' ' ')" "v=2 package=none level=none pending= parked=unknown restart=no "
echo "abc  x" > card/SHA1SUMS; printf bridge > persist/BT_LEVEL
ok "status, a package and a level" "$(st 'package|level')" "package=$(sha1sum card/SHA1SUMS | cut -d' ' -f1) level=bridge "

# ---- the courier's transfer
head -c 300000 /dev/urandom > pkg.tar
S=$(wc -c < pkg.tar | tr -d ' '); H=$(sha1sum pkg.tar | cut -d' ' -f1)
M=$(printf 'name=mib2-1.tar\nsize=%s\nsha1=%s' "$S" "$H")     # no line end at the end, as a shortcut may send it
ok "want, inbox empty: the name" "$(echo "$M" | $O want)" mib2-1.tar
ok "receive" "$($O receive mib2-1.tar "$S" "$H" < pkg.tar)" ok
ok "the bundle kept" "$(cmp pkg.tar $IN/mib2-1.tar && echo same)" same
ok "want, now there" "$(echo "$M" | $O want)" have
ok "status: waiting" "$(st pending)" "pending=mib2-1.tar "
ok "a short transfer" "$(head -c 1000 pkg.tar | $O receive mib2-2.tar "$S" "$H")" "err size differs"
ok "nothing half kept" "$(ls $IN | tr '\n' ' ')" ""
ok "wrong sha1" "$($O receive mib2-3.tar "$S" 0000000000000000000000000000000000000000 < pkg.tar)" "err sha1 differs"
ok "nothing kept" "$(ls $IN | tr '\n' ' ')" ""
ok "a name with a path" "$($O receive ../x.tar "$S" "$H" < pkg.tar)" "err name"
ok "a dot name" "$($O receive .hidden "$S" "$H" < pkg.tar)" "err name"
ok "a size that is no number" "$($O receive a.tar 12x "$H" < pkg.tar)" "err size"
ok "too big" "$($O receive a.tar 99999999999 "$H" < pkg.tar)" "err too big"
ok "a sha1 too short" "$($O receive a.tar "$S" abc < pkg.tar)" "err sha1"
ok "want for a name with a path" "$(printf 'name=../x\nsize=1\nsha1=%s\n' "$H" | $O want)" none
ok "want with no manifest (the server had nothing to do)" "$(echo 'nothing to do' | $O want)" none
$O receive mib2-1.tar "$S" "$H" < pkg.tar > /dev/null
ok "want, the kept file changed" "$(echo x >> $IN/mib2-1.tar; echo "$M" | $O want)" mib2-1.tar
ok "receive with what want kept" "$($O receive < pkg.tar)" ok
ok "kept and checked" "$(cmp pkg.tar $IN/mib2-1.tar && test -e $IN/mib2-1.tar.ok && test ! -e $IN/.want && echo yes)" yes
ok "receive with nothing kept" "$($O receive < pkg.tar)" "err name"
rm -f $IN/*

# ---- packs and bundles, as the relay makes them
mkpack() {  # ID VERSION INSTALL REMOVE [more pack.txt]
    python3 -I - "$@" <<'P'
import io, sys, tarfile
pid, ver, inst, rem = sys.argv[1:5]
extra = sys.argv[5] if len(sys.argv) > 5 else ''
t = tarfile.open('%s-%s.tar' % (pid, ver), 'w', format=tarfile.USTAR_FORMAT)
def f(n, d):
    m = tarfile.TarInfo(n); m.size = len(d); t.addfile(m, io.BytesIO(d))
f('pack.txt', ('id=%s\nversion=%s\nname=%s\n%s' % (pid, ver, pid, extra)).encode())
f('install.sh', inst.encode()); f('files/value', ('%s %s\n' % (pid, ver)).encode())
if rem != '-': f('remove.sh', rem.encode())
t.close()
P
}
mkbundle() {  # NAME then plan lines; every packs/X.tar the plan names must be here
    python3 -I - "$@" <<'P'
import io, sys, tarfile
name, lines = sys.argv[1], sys.argv[2:]
t = tarfile.open(name, 'w', format=tarfile.USTAR_FORMAT)
def f(n, d):
    m = tarfile.TarInfo(n); m.size = len(d); t.addfile(m, io.BytesIO(d))
f('plan.txt', ('# request 1\n' + ''.join(l + '\n' for l in lines)).encode())
for l in lines:
    w = l.split()
    if w[0] == 'install': f(w[3], open(w[3][6:], 'rb').read())
t.close()
P
}
deliver() {  # NAME: as want and receive put it in the inbox
    s=$(wc -c < $1 | tr -d ' '); h=$(sha1sum $1 | cut -d' ' -f1)
    printf 'name=%s\nsize=%s\nsha1=%s\n' $1 $s $h | $O want > /dev/null
    $O receive < $1
}
# the menus' file: n counts up while they run
menus() { i=0; while [ -e $T/menus-on ]; do i=$((i + 1)); printf 'n=%s\nparked=%s\n' $i "$1" > ram/car.new; mv ram/car.new ram/car; sleep 0.3; done; }

mkpack look 1 'cat files/value > $PERSIST/STYLE; echo "$PACK" > $PERSIST/where' 'rm -f $PERSIST/STYLE'
mkpack look 2 'cat files/value > $PERSIST/STYLE' 'rm -f $PERSIST/STYLE'
mkpack broken 1 'echo half > $PERSIST/broken; exit 3' 'true'
mkpack big 1 ': > $PERSIST/big' '-' 'restart=yes
removable=no'
# a pack script that reads its stdin must not take the plan's next lines
mkpack greedy 1 'cat > /dev/null; : > $PERSIST/greedy' 'true'
mkbundle b1.tar "install greedy 1 packs/greedy-1.tar" "install look 1 packs/look-1.tar"

ok "apply with nothing waiting" "$($O apply)" none
ok "delivered" "$(deliver b1.tar)" ok
ok "apply, the menus not running: wait" "$($O apply)" "waiting: parked=unknown"
printf 'n=5\nparked=yes\n' > ram/car
ok "apply, an old file of the menus: wait" "$($O apply)" "waiting: parked=unknown"
: > $T/menus-on; menus no & sleep 0.5
ok "apply, driving: wait" "$($O apply)" "waiting: parked=no"
ok "status: driving, waiting" "$(st 'pending|parked')" "pending=b1.tar parked=no "
rm -f $T/menus-on; wait
: > $T/menus-on; menus yes & sleep 0.5
ok "parked" "$($O parked)" yes
ok "apply, parked" "$($O apply | tr '\n' ' ')" "apply=b1.tar result.greedy=ok result.look=ok "
rm -f $T/menus-on; wait
ok "install.sh ran in the pack's folder with its files" "$(cat persist/STYLE; cat persist/where)" "look 1
$T/ota/work/p/look"
ok "the next line after a script that reads stdin" "$(test -e persist/greedy && echo yes)" yes
ok "status: the packs, the results, nothing waiting" "$(st 'pack\.[a-z-]*|apply|result\.[a-z-]*|pending|restart')" \
    "pack.greedy=1 pack.look=1 apply=b1.tar result.greedy=ok result.look=ok pending= restart=no "
ok "inbox and work folder empty" "$(ls $IN; ls $T/ota | grep -c work)" "0"
ok "want for the bundle just applied: have" "$(printf 'name=b1.tar\nsize=1\nsha1=%s\n' $H | $O want)" have

mkbundle b2.tar "install look 2 packs/look-2.tar" "install broken 1 packs/broken-1.tar" "install bad_id 1 packs/look-2.tar" \
    "install other 1 packs/look-2.tar" "frobnicate x"
deliver b2.tar > /dev/null
ok "apply now: an update, a failing pack, a bad id, a pack under another id" "$($O apply now | tr '\n' ' ')" \
    "apply=b2.tar result.look=ok result.broken=err install.sh failed result.bad_id=err id result.other=err pack.txt is not other "
ok "the update in place" "$(cat persist/STYLE; cat ota/packs/look/pack.txt | grep version)" "look 2
version=2"
ok "a failed pack is not kept" "$(test -d ota/packs/broken || echo gone)" gone
ok "its script's output in the log" "$(grep -c 'install broken: err install.sh failed' ota/logs/ota.log)" 1

mkbundle b3.tar "install big 1 packs/big-1.tar"
deliver b3.tar > /dev/null
ok "a pack that wants a restart" "$($O apply now | tail -1 | tr '\n' ' '; st restart)" "result.big=ok restart=yes "
mkbundle b4.tar "remove look" "remove big" "remove never-there"
deliver b4.tar > /dev/null
ok "remove: done, refused for a built-in one, nothing to do" "$($O apply now | tr '\n' ' ')" \
    "apply=b4.tar result.look=ok result.big=err not removable result.never-there=ok "
ok "remove.sh ran and the pack is gone" "$(test -e persist/STYLE || test -d ota/packs/look || echo gone)" gone
printf 'not a tar' > b5.tar; deliver b5.tar > /dev/null
ok "a bundle that is no tar" "$($O apply now | tail -1 | cut -c1-25)" "result.bundle=err unpack:"
deliver b1.tar > /dev/null; mkdir -p ota/apply.lock; : > ram/ota-applying
ok "one apply at a time" "$($O apply now)" busy
rm -f ram/ota-applying
ok "a lock left by a cut apply (before this start of the unit)" "$($O apply now | head -1)" "apply=b1.tar"
ok "the lock gone afterwards" "$(test -e ota/apply.lock || test -e ram/ota-applying || echo gone)" gone
ok "a usage line" "$($O nonsense 2>&1 | tr -d '\n'; $O nonsense > /dev/null 2>&1; echo " $?")" \
    "usage: ota.sh status|logs|want|receive [NAME SIZE SHA1]|apply [now]|parked 2"

[ $bad = 0 ] && echo "OTA_OK $n ($SH)"
rm -rf "$T"
exit $bad
