#!/bin/sh
# The rescue card on a simulated unit. Argument: the shell that plays /bin/ksh and /bin/sh.
. /test/simunit.sh
C=$U/mnt/ota/wlcp-card
SD=$U/fs/sda0
mkdir -p $SD/mod; cp /rescue/custom.sh $SD/mod/
cp -R /pkg $C
fails=0; n=0
ok() { n=$((n + 1)); if eval "$1"; then echo "  ok   $2"; else echo "  FAIL $2   [$1]"; sed 's/^/       | /' /tmp/out.txt | tail -15; fails=$((fails + 1)); fi; }
# the unit's ksh (car 2026-12-20) expands its built-in aliases, also in scripts: a function named like one
# ("stop() {" became "kill -STOP() {") is a syntax error there, and in none of the shells here
A="autoload|command|functions|hash|history|integer|nohup|r|stop|suspend|type|local|login|newgrp"
ok '! grep -n -E "^[[:space:]]*($A)[[:space:]]*\(\)" /rescue/custom.sh' "no function named like one of the unit's ksh aliases"
wl() { $X $C/wl.sh "$@" > /tmp/out.txt 2>&1; rc=$?; }
rescue() { $X $SD/mod/custom.sh > /tmp/out.txt 2>&1; rc=$?; cat /tmp/out.txt >> /tmp/all.txt; }
tree() { (cd $U/mnt && find app persist ota -type f -exec sha1sum {} + | sort -k2); }
fresh() {    # everything installed and running, at level bridge
    rm -rf $U/ramdisk/wlcp $SD/rescue-logs; mkdir -p $U/ramdisk/wlcp
    cp /fw/btstack $U/mnt/app/wlcp/bt/real/btstack 2> /dev/null
    wl install
    rm -f $U/ramdisk/wlcp/libs-replaced    # as after a restart
    echo 1 > $U/ramdisk/wlcp/bt-count; echo "[9] level 2b done: x" > $U/ramdisk/wlcp/bthook.log
    wl level bridge; [ $rc = 0 ] || return 1
    echo "an old line" > $L/bt-wrapper.log
    printf '#!/bin/sh\necho "preload=$LD_PRELOAD hook=$WLCP_BTHOOK args=$*" > /tmp/seen\n' > $U/mnt/app/wlcp/bt/real/btstack
    printf '#!/bin/sh\necho started > /tmp/guard\n' > $U/mnt/app/wlcp/bt/wlcp-guard.sh
}
start() { rm -rf $U/ramdisk/wlcp /tmp/seen /tmp/guard; $X $BT -x 1 > /tmp/out.txt 2>&1; sleep 1; }
factory() { start; [ "$(cat /tmp/seen)" = "preload= hook= args=-x 1" ] && [ ! -e /tmp/guard ]; }
wireless() { start; [ "$(cat /tmp/seen)" = "preload=/mnt/app/wlcp/bt/libwlcp_bthook_bridge.so hook=bridge args=-x 1" ] && [ -e /tmp/guard ]; }

echo "[$1] the dry run: nothing of wireless CarPlay on the unit"
tree > /tmp/before.txt; rescue; tree | diff /tmp/before.txt - > /tmp/diff.txt
ok '[ $rc = 0 ] && grep -q "is not on this unit. Nothing was changed" /tmp/out.txt && [ ! -s /tmp/diff.txt ] && [ ! -e $P ]' "says so, and changes nothing"
ok '[ -s $SD/rescue-logs/1/now-state.txt ] && grep -q "is not on this unit" $SD/rescue-logs/1/result.txt' "... logs on the card"

echo "[$1] at level bridge"
fresh; ok '[ $rc = 0 ]' "installed"; ok wireless "wireless runs, with the guard"
fresh; tree | grep -v -e ota/wlcp/logs > /tmp/before.txt; rescue
ok '[ $rc = 0 ] && grep -q "is OFF from the next restart" /tmp/out.txt && [ -e $P/HMI_DISABLED ]' "switched off, the menu part too"
tree | grep -v -e ota/wlcp/logs -e _DISABLED | diff /tmp/before.txt - > /tmp/diff.txt; ok '[ ! -s /tmp/diff.txt ]' "... nothing else changed"
ok 'grep -q "2b done" $L/rescue-ram-bthook.log && [ -s $L/rescue-state.txt ]' "... what was in memory is kept on the unit"
D=$SD/rescue-logs/1; ok 'grep -q "an old line" $D/bt-wrapper.log && grep -q "2b done" $D/rescue-ram-bthook.log && grep -q "is OFF" $D/result.txt' "... all logs are on the card"
ok '[ -z "$(find $SD/rescue-logs -name "*.conf" -o -name "*ident*" -o -name "*pair*")" ]' "... no settings or pairing files"
ok factory "... after the restart: the factory Bluetooth program, no guard"
rescue; ok '[ $rc = 0 ] && grep -q "2b done" $L/rescue-ram-bthook.log && [ -d $SD/rescue-logs/2 ] && [ -d $D ]' "a second run: the kept log stays, a folder of its own on the card"
wl on; ok wireless "wl.sh on: wireless again"

echo "[$1] when things are broken"
fresh; mv $C /tmp/gone; rescue; ok '[ $rc = 0 ]' "our package folder is gone: switched off"; ok factory "... factory start"; mv /tmp/gone $C
# a card that cannot be written to: a dangling link refuses new folders
fresh; mv $SD/mod /tmp/mod; rm -rf $SD; ln -s /proc/self/nowhere $SD
$X /tmp/mod/custom.sh > /tmp/out.txt 2>&1; rc=$?
ok '[ $rc = 0 ] && grep -q "is OFF" /tmp/out.txt && grep -q "The logs stay on the unit" /tmp/out.txt && grep -q "2b done" $L/rescue-ram-bthook.log' "the card cannot be written to: switched off, logs on the unit"; ok factory "... factory start"
rm $SD; mkdir -p $SD; mv /tmp/mod $SD/mod
fresh; mv $L /tmp/logs; : > $L; rescue; ok '[ $rc = 0 ] && grep -q "is OFF" /tmp/out.txt' "no place for logs on the unit: switched off"; rm $L; mv /tmp/logs $L; ok factory "... factory start"
# no new file can be made in the switches' folder: dangling links refuse the write, deleting still works
fresh; for s in BT HMI; do rm -f $P/${s}_DISABLED; ln -s /nowhere/x $P/${s}_DISABLED; done
rescue; ok '[ $rc = 0 ] && grep -q "is OFF" /tmp/out.txt && grep -q "menu part could not" /tmp/out.txt && grep -q "unit.sh install" /tmp/out.txt && [ ! -e $P/ENABLED ]' "no room for the switches: ENABLED is removed instead"; ok factory "... factory start"
rm -f $P/BT_DISABLED $P/HMI_DISABLED; rm -f $P/ENABLED; mkdir $P/ENABLED; for s in BT HMI; do ln -s /nowhere/x $P/${s}_DISABLED; done
rescue; ok '[ $rc = 1 ] && grep -q "FAILED: it could not be switched off" /tmp/out.txt && ! grep -q "Now restart" /tmp/out.txt' "neither works: it says FAILED"
ok '! grep -i -e "not found" -e "syntax" -e "bad sub" /tmp/all.txt' "no shell errors on the screen"
echo "$n checks, $fails failed"
[ $fails = 0 ]
