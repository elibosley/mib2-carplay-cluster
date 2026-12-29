#!/bin/sh
# ota/ota.sh, the unit's end of the phone courier, in the shell given (ksh, mksh): status, logs, want and receive, with the
# unit's folders in a temporary tree and sha1sum standing in for the RCC's.
set -u
SH=${1:-ksh}
T=$(mktemp -d); cd "$T"
mkdir -p card persist
export OTA_INBOX=$T/inbox OTA_CARD=$T/card OTA_PERSIST=$T/persist OTA_SHA1=sha1sum
O="$SH /ota/ota.sh"
n=0 bad=0
ok() { n=$((n + 1)); if [ "$2" = "$3" ]; then :; else bad=1; echo "FAIL $1 ($SH): got <$2> want <$3>"; fi; }

ok "status, nothing there" "$($O status | grep -v '^time=' | tr '\n' ' ')" "v=1 package=none level=none inbox= "
echo "abc  x" > card/SHA1SUMS; printf bridge > persist/BT_LEVEL
ok "status, a package and a level" "$($O status | grep '^package=\|^level=' | tr '\n' ' ')" "package=$(sha1sum card/SHA1SUMS | cut -d' ' -f1) level=bridge "

head -c 300000 /dev/urandom > pkg.tar
S=$(wc -c < pkg.tar | tr -d ' '); H=$(sha1sum pkg.tar | cut -d' ' -f1)
M=$(printf 'name=mib2-1.tar\nsize=%s\nsha1=%s' "$S" "$H")     # no line end at the end, as a shortcut may send it
ok "want, inbox empty: the name" "$(echo "$M" | $O want)" mib2-1.tar
ok "receive" "$($O receive mib2-1.tar "$S" "$H" < pkg.tar)" ok
ok "the package kept" "$(cmp pkg.tar inbox/mib2-1.tar && echo same)" same
ok "want, now there" "$(echo "$M" | $O want)" have
ok "status lists it" "$($O status | grep '^inbox=')" "inbox=mib2-1.tar"
ok "a short transfer" "$(head -c 1000 pkg.tar | $O receive mib2-2.tar "$S" "$H")" "err size differs"
ok "nothing half kept" "$(ls inbox | tr '\n' ' ')" ""
ok "wrong sha1" "$($O receive mib2-3.tar "$S" 0000000000000000000000000000000000000000 < pkg.tar)" "err sha1 differs"
ok "nothing kept" "$(ls inbox | tr '\n' ' ')" ""
ok "a name with a path" "$($O receive ../x.tar "$S" "$H" < pkg.tar)" "err name"
ok "a dot name" "$($O receive .hidden "$S" "$H" < pkg.tar)" "err name"
ok "a size that is no number" "$($O receive a.tar 12x "$H" < pkg.tar)" "err size"
ok "too big" "$($O receive a.tar 99999999999 "$H" < pkg.tar)" "err too big"
ok "a sha1 too short" "$($O receive a.tar "$S" abc < pkg.tar)" "err sha1"
ok "want for a name with a path" "$(printf 'name=../x\nsize=1\nsha1=%s\n' "$H" | $O want)" none
$O receive mib2-1.tar "$S" "$H" < pkg.tar > /dev/null
ok "want, the kept file changed" "$(echo x >> inbox/mib2-1.tar; echo "$M" | $O want)" mib2-1.tar
ok "receive with what want kept" "$($O receive < pkg.tar)" ok
ok "kept and checked" "$(cmp pkg.tar inbox/mib2-1.tar && test -e inbox/mib2-1.tar.ok && test ! -e inbox/.want && echo yes)" yes
ok "receive with nothing kept" "$($O receive < pkg.tar)" "err name"
ok "a usage line" "$($O nonsense 2>&1 | tr -d '\n'; $O nonsense > /dev/null 2>&1; echo " $?")" "usage: ota.sh status|logs|want|receive [NAME SIZE SHA1] 2"

[ $bad = 0 ] && echo "OTA_OK $n ($SH)"
rm -rf "$T"
exit $bad
