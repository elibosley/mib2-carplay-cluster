#!/bin/sh
# The update card on a simulated unit that has an older version of both parts, with the real arrows installer and
# the real package. Argument: the shell that plays /bin/ksh and /bin/sh.
. /test/simunit.sh
C=$U/mnt/ota/wlcp-card; SD=$U/fs/sda0; K=$SD/mod/wlcp-update; M=$U/mnt/app
fails=0; n=0
ok() { n=$((n + 1)); if eval "$1"; then echo "  ok   $2"; else echo "  FAIL $2   [$1]"; sed 's/^/       | /' /tmp/out.txt | tail -25; fails=$((fails + 1)); fi; }
A="autoload|command|functions|hash|history|integer|nohup|r|stop|suspend|type|local|login|newgrp"
ok '! grep -n -E "^[[:space:]]*($A)[[:space:]]*\(\)" /update/custom.sh /rescue/custom.sh' "no function named like one of the unit's ksh aliases"
# what the arrows installer looks at
mkdir -p $M/armle/lib/dll $M/armle/usr/sbin $M/eso/hmi/lsd $M/eso/hmi/engdefs/scripts/ssh/usr/sbin $U/mnt/system/etc $U/dev/shmem $U/tmp
cp /fw/bin/ipod-drvr-iap2.so $M/armle/lib/dll/; cp /fw/bin/mm-ipod $M/armle/usr/sbin/; cp /fw/lsd.sh.stock $M/eso/hmi/lsd/lsd.sh
ln -s $M/eso /eso; ln -s /bin/date /net/rcc/usr/bin/date
: > $M/eso/hmi/engdefs/scripts/ssh/usr/sbin/sshd; echo "ssh start_sshd" > $U/mnt/system/etc/inetd.conf; echo "iap2 line" > $U/dev/shmem/iap2.log
printf '#!/bin/sh\nexit 0\n' > /usr/bin/sloginfo; chmod +x /usr/bin/sloginfo
ln -sf $X /bin/sh
card() { rm -rf $SD; mkdir -p $K; cp -R /mod/. $SD/mod/; cp -R /pkg $K/pkg; cp /rescue/custom.sh $K/rescue.sh; cp /update/custom.sh $SD/mod/custom.sh; chmod +x $SD/mod/custom.sh; }
run() { $SD/mod/custom.sh > /tmp/out.txt 2>&1; rc=$?; cat /tmp/out.txt >> /tmp/all.txt; }
tree() { (cd $U/mnt && find app persist ota -type f ! -path "*/wlcp/logs/*" ! -name gem.log -exec sha1sum {} + | sort -k2); }
wl() { $X $C/wl.sh "$@" > /tmp/out.txt 2>&1; rc=$?; }
restart() { rm -rf $U/ramdisk/wlcp; mkdir -p $U/ramdisk/wlcp; echo 1 > $U/ramdisk/wlcp/bt-count; }
card
cp -R $U/mnt /tmp/bare

echo "[$1] a unit without our parts"
rm -f $JAR; tree > /tmp/before.txt; run; tree | diff /tmp/before.txt - > /tmp/diff.txt
ok '[ $rc = 1 ] && grep -q "already has the arrows" /tmp/out.txt && [ ! -s /tmp/diff.txt ]' "refused, nothing changed"

# the unit as it is in the car: arrows, level bridge, the same libraries, an older receiver and older jars
sh $SD/mod/cpnav/cpnav.sh > /tmp/out.txt 2>&1
cp -R /pkg $C; restart; wl install; restart
echo "[9] level 2b done: x" > $U/ramdisk/wlcp/bthook.log; wl level bridge
ok '[ $rc = 0 ] && [ "$(cat $P/BT_LEVEL)" = bridge ]' "(the older version is at level bridge)"
rm $U/ramdisk/wlcp/bthook.log
echo old >> $JAR; sha1sum $JAR | cut -d" " -f1 > $P/WL_JAR; cp $JAR $C/cpnav-cluster-wireless.jar
echo old >> $M/wlcp/bt/airplayd; echo old >> $M/cpnav/libcpnav.so; echo old >> $C/wl.sh; echo old >> $C/SHA1SUMS; : > $C/old-file
echo "phones=default" > $P/settings; echo keep > $P/pairing-test
restart
rm -rf /tmp/unit; cp -R $U/mnt /tmp/unit
car() { rm -rf $U/mnt/app $U/mnt/ota $U/mnt/persist; cp -R /tmp/unit/. $U/mnt/; card; restart; }

for how in "on the MMX" "on the RCC"; do
    car; [ "$how" = "on the RCC" ] && mv /ifs/lsd.jxe /ifs/away
    echo "[$1] first run, $how"
    run
    ok '[ $rc = 0 ] && grep -q "OK: everything is installed, at level bridge" /tmp/out.txt && grep -q "Now restart" /tmp/out.txt && ! grep -q -e "^STOP" -e "^FAILED" -e "^WLCP_FAIL" /tmp/out.txt' "installed, at level bridge at once"
    ok '[ "$(grep -n "NOT finished yet" /tmp/out.txt | cut -d: -f1)" -gt "$(grep -n "^Installed. Restart the unit" /tmp/out.txt | cut -d: -f1)" ]' "... and it says to wait after the arrows installer asked for a restart"
    ok 'cmp $JAR /pkg/cpnav-cluster-wireless.jar && cmp $M/cpnav/libcpnav.so /mod/cpnav/bin/libcpnav.so && cmp $M/wlcp/bt/airplayd /pkg/wlcp/payload/bt/airplayd' "... jar, library and receiver are the new ones"
    ok 'diff -r /pkg $C && [ ! -e $C.new ] && [ ! -e $C.old ]' "... the package too, nothing left over"
    ok 'grep -qx phones=default $P/settings && [ -e $P/pairing-test ] && [ ! -e $P/SETTINGS_PAGE ]' "... settings and pairing stay, the page is still off"
    ok 'tail -1 /tmp/mounts | grep -q -v "uw /mnt/app"; grep /mnt/app /tmp/mounts | tail -1 | grep -q -- "-ur"' "... /mnt/app is read-only again"
    ok '[ -s $SD/rescue-logs/1/now-state.txt ] && [ -s $SD/rescue-logs/1/now-iap2.log ] && [ -z "$(find $SD/rescue-logs -name "*.conf" -o -name "*ident*" -o -name "*pair*")" ]' "... logs on the card, no pairing files"
    ok '[ ! -e $P/BT_DISABLED ] && [ ! -e $P/HMI_DISABLED ]' "... saving the logs did not switch it off"
    tree > /tmp/before.txt; run; tree | diff /tmp/before.txt - > /tmp/diff.txt
    ok '[ $rc = 0 ] && grep -q "next restart" /tmp/out.txt && [ ! -s /tmp/diff.txt ]' "again without a restart: says so, changes nothing"
    [ "$how" = "on the RCC" ] && mv /ifs/away /ifs/lsd.jxe
done

echo "[$1] after the restart"
restart; : > $U/ramdisk/wlcp/bt-pending; run; ok '[ $rc = 0 ] && grep -q "Wait two minutes" /tmp/out.txt && [ ! -e $P/SETTINGS_PAGE ]' "too early: wait"
rm $U/ramdisk/wlcp/bt-pending; run; ok '[ $rc = 0 ] && [ -e $P/SETTINGS_PAGE ] && grep -q "restart once more" /tmp/out.txt' "it runs well: the settings page is on"
restart; tree > /tmp/before.txt; run; tree | diff /tmp/before.txt - > /tmp/diff.txt
ok '[ $rc = 0 ] && grep -q "nothing left to do" /tmp/out.txt && [ ! -s /tmp/diff.txt ] && grep -q "Logs are on the card" /tmp/out.txt' "after that: only the logs"
echo 2 > $U/ramdisk/wlcp/bt-count; run; ok '[ $rc = 0 ] && [ -e $P/BT_DISABLED ] && [ -e $P/HMI_DISABLED ] && grep -q "is OFF from the next restart" /tmp/out.txt' "Bluetooth started twice: switched off"
restart; run; ok '[ $rc = 0 ] && [ ! -e $P/BT_DISABLED ] && [ ! -e $P/HMI_DISABLED ] && grep -q "ON again" /tmp/out.txt' "the next run: on again"

echo "[$1] with Doom on the card"
game() { mkdir -p $K/doom; printf '#!/bin/sh\n# %s\nexit %s\n' "$1" $2 > $K/doom/doom; cp /doom/unit/run.sh $K/doom/; }
there() { cmp $K/doom/doom $P/doom/doom && cmp $K/doom/run.sh $P/doom/run.sh && [ -x $P/doom/doom ]; }
car; game one 2; run; ok '[ $rc = 0 ] && there && grep -q "Doom is on the unit" /tmp/out.txt && tail -4 /tmp/out.txt | grep -q "OK: everything"' "the first run puts it on the unit too"
restart; echo keep > $P/doom/doom.cfg; game two 2; run; ok '[ $rc = 0 ] && there && [ -e $P/doom/doom.cfg ] && grep -q "program starts here" /tmp/out.txt' "a newer one with a later run, saved games stay"
run; ok '[ $rc = 0 ] && there && ! grep -q "program starts here" /tmp/out.txt' "the same again: left alone"
game three 127; run; ok '[ $rc = 0 ] && [ ! -e $P/doom/run.sh ] && [ ! -e $P/doom/doom ] && [ ! -e $P/doom/run.new ] && grep -q "NOTE: Doom could not" /tmp/out.txt && ! grep -q "^FAILED" /tmp/out.txt' "one that does not start there: taken away, CarPlay goes on"

echo "[$1] when something is wrong"
refused() { tree > /tmp/before.txt; run; tree | diff /tmp/before.txt - > /tmp/diff.txt; ok '[ $rc = 1 ] && grep -q "Nothing on the unit was changed" /tmp/out.txt && [ ! -s /tmp/diff.txt ]' "$1"; }
car; echo x >> $K/pkg/wlcp/payload/bt/wlcpd; refused "a damaged file on the card: refused, nothing changed"
car; rm $K/pkg/level/libwlcp_bthook.so; refused "a missing file: refused"
car; echo x >> $SD/mod/cpnav/bin/cpnav-cluster-full.jar; refused "two parts of different builds: refused"
car; : > $SD/mod/cpnav/UNINSTALL; refused "UNINSTALL on the card: refused"
car; echo x >> $SD/mod/cpnav/bin/libcpnav.so; run; ok '[ $rc = 1 ] && grep -q "arrows part did not go in" /tmp/out.txt && cmp $JAR /tmp/unit/app/cpnav/cpnav-cluster.jar && cmp $M/wlcp/bt/airplayd /tmp/unit/app/wlcp/bt/airplayd' "the arrows are damaged: stops, the unit runs what it had"
cp /mod/cpnav/bin/libcpnav.so $SD/mod/cpnav/bin/; run; ok '[ $rc = 0 ] && grep -q "OK: everything" /tmp/out.txt' "... and a good card then goes through"
car; echo x >> $M/wlcp/bt/real/btstack; run; ok '[ $rc = 1 ] && grep -q "FAILED: wireless CarPlay did not go in" /tmp/out.txt && ! grep -q "OK: everything" /tmp/out.txt' "the kept Bluetooth program is not the factory one: says FAILED"
ok '! grep -i -e "not found" -e "syntax" -e "bad sub" -e "unexpected" /tmp/all.txt' "no shell errors on the screen"
echo "$n checks, $fails failed"
[ $fails = 0 ]
