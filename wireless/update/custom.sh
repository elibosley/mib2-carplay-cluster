#!/bin/sh
# Update card for CarPlay: goes on an M.I.B. SD card as mod/custom.sh (wireless/update-card.sh), and runs from the
# unit's own menu: M.I.B., Advanced Settings, Run Custom Script. Needs no hotspot, no SSH and no Mac.
# What a run does depends on what it finds:
#
#   other versions on the unit     puts in both parts: the arrows add-on (mod/cpnav/cpnav.sh) and wireless CarPlay
#                                  (wl.sh, at the level the unit had). Then restart the unit
#   installed, started well        switches the settings page on, once
#   installed, page on             only saves the logs
#   installed, Bluetooth failed    switches wireless CarPlay off, like the rescue card
#   installed, switched off        switches it on again
#
# Doom, if it is on the card too (mod/wlcp-update/doom), is copied to the unit in the first two cases; nothing else depends on it.
#
# Logs go to rescue-logs/ on the card every time (rescue.sh). Everything on the card is checked first.
# No awk here, and every path and command names the processor it means.
SD=/net/mmx/fs/sda0
N=/net/mmx
CARD=$SD/mod/wlcp-update
SRC=$CARD/pkg
C=$N/mnt/ota/wlcp-card
P=$N/mnt/persist/wlcp
RAM=$N/ramdisk/wlcp
CP=$N/mnt/app/cpnav
WAIT=$RAM/update-restart    # in memory: gone after a restart

say() { echo "$*"; }
flush() { on -f mmx /bin/sync > /dev/null 2>&1; }
sha() { set -- $(on -f rcc /usr/bin/sha1sum "$1" 2> /dev/null); echo "$1"; }
same() { a=$(sha "$1"); [ -n "$a" ] && [ "$a" = "$(sha "$2")" ]; }
logs() { sh $CARD/rescue.sh logs; }
finish() { say "----------------------------------------"; exit $1; }
nothing() { say "STOP: $*"; say "Nothing on the unit was changed."; finish 1; }
# wl.sh as over SSH: on the MMX, by its /net/mmx path
wl() {
    if [ -s /ifs/lsd.jxe ]; then /bin/ksh $C/wl.sh "$@"
    else on -f mmx /bin/ksh $C/wl.sh "$@"; fi
}
level() { l=; [ -f $P/BT_LEVEL ] && read l < $P/BT_LEVEL; echo "$l"; }

# the package in folder $1 against its SHA1SUMS
whole() {
    count=0
    [ -f $1/SHA1SUMS ] || return 1
    while read want f; do
        [ -n "$f" ] || continue
        count=$((count + 1))
        [ "$(sha "$1/$f")" = "$want" ] || { say "damaged or missing: $f"; return 1; }
    done < $1/SHA1SUMS
    [ $count -ge 19 ]
}

# is what is on this card on the unit? The level says which cluster jar belongs there
installed() {
    kind=cable; [ "$(level)" = bridge ] && kind=wireless
    same $SRC/SHA1SUMS $C/SHA1SUMS && same $SRC/cpnav-cluster-$kind.jar $CP/cpnav-cluster.jar &&
        same $SD/mod/cpnav/bin/libcpnav.so $CP/libcpnav.so &&
        same $SRC/wlcp/payload/bt/airplayd $N/mnt/app/wlcp/bt/airplayd &&
        same $SRC/wlcp/payload/bt/wlcp-guard.sh $N/mnt/app/wlcp/bt/wlcp-guard.sh &&
        { [ -e $P/ENABLED ] || [ -e $P/BT_DISABLED ]; }
}

# the game: a new copy is tried out before it is used, and the unit does without it if anything is wrong
doom() {
    G=$P/doom
    [ -f $CARD/doom/doom ] && [ -f $CARD/doom/run.sh ] || return 0
    if [ ! -f $G/doom ] || [ ! -f $G/run.sh ] || ! same $CARD/doom/doom $G/doom || ! same $CARD/doom/run.sh $G/run.sh; then
        mkdir -p $G 2> /dev/null
        rm -f $G/doom $G/run.sh
        # run.sh last: without it the menus do not show the game
        if cp $CARD/doom/doom $G/doom && chmod 755 $G/doom && cp $CARD/doom/run.sh $G/run.new && same $CARD/doom/doom $G/doom && same $CARD/doom/run.sh $G/run.new &&
            on -f mmx /bin/ksh $G/run.new check; then
            mv -f $G/run.new $G/run.sh
        else
            rm -f $G/doom $G/run.new
        fi
        flush
    fi
    if [ -f $G/run.sh ]; then say "Doom is on the unit. It plays with this card in the slot."
    else say "NOTE: Doom could not be put on the unit. CarPlay is not affected."; fi
}

say "CarPlay update card"
say "----------------------------------------"
[ -f $SRC/wl.sh ] && [ -f $CARD/rescue.sh ] && [ -f $SD/mod/cpnav/cpnav.sh ] || nothing "files are missing on the card"

if ! installed; then
    if [ -e $SD/mod/cpnav/UNINSTALL ] || [ -e $SD/mod/cpnav/MUSIC_ONLY ]; then nothing "mod/cpnav has an UNINSTALL or MUSIC_ONLY file"; fi
    [ -f $CP/cpnav-cluster.jar ] && [ -d $P ] || nothing "this card updates a unit that already has the arrows and wireless CarPlay; this one does not"
    say "This takes a few minutes and ends CarPlay. Do NOT restart, press Back or take the card out"
    say "before the last line says OK or FAILED, whatever the parts say in between."
    say "Checking the card..."
    whole $SRC || nothing "the card's copy is damaged; make the card again"
    # the arrows installer and wl.sh must bring the same cluster jar, or wl.sh refuses it
    same $SRC/cpnav-cluster-cable.jar $SD/mod/cpnav/bin/cpnav-cluster-full.jar || nothing "the two parts on the card are not from the same build"
    before=$(level)
    say "Copying to the unit..."
    rm -rf $C.new
    mkdir -p $C.new && cp -R $SRC/* $C.new/ && whole $C.new || { rm -rf $C.new; nothing "the copy to the unit failed"; }
    # beside the folder in use, and swapped in only when complete: wl.sh in there is also the way back
    rm -rf $C.old
    [ ! -d $C ] || mv $C $C.old || { rm -rf $C.new; nothing "the old package could not be moved away"; }
    mv $C.new $C || { mv $C.old $C; nothing "the new package could not be put in place"; }
    rm -rf $C.old
    flush

    say "1 of 2: the arrows"
    sh $SD/mod/cpnav/cpnav.sh
    if ! same $SD/mod/cpnav/bin/libcpnav.so $CP/libcpnav.so || ! same $SRC/cpnav-cluster-cable.jar $CP/cpnav-cluster.jar; then
        # no wireless on top of it; the unit runs with what it has
        say "FAILED: the arrows part did not go in, see above. Wireless CarPlay was not updated."
        say "Run this again. If it stays like this, take a photo of the screen."
        finish 1
    fi
    say "NOT finished yet: do not restart."
    say "2 of 2: wireless CarPlay"
    wl install
    ok=no
    if same $SRC/wlcp/payload/bt/airplayd $N/mnt/app/wlcp/bt/airplayd && [ -e $P/ENABLED ]; then
        ok=yes
        # the arrows installer has put the jar without the menu part in: "level bridge" adds it again
        if [ "$before" = bridge ]; then
            wl level bridge
            [ "$(level)" = bridge ] && same $SRC/cpnav-cluster-wireless.jar $CP/cpnav-cluster.jar || ok=no
        fi
    fi
    flush
    logs
    if [ $ok = no ]; then
        say "FAILED: wireless CarPlay did not go in completely, see above. The arrows over the cable did."
        say "Run this again. If it stays like this, take a photo of the screen."
        finish 1
    fi
    doom
    mkdir -p $RAM 2> /dev/null; echo wait > $WAIT
    say "OK: everything is installed, at level $(level)."
    say "Now restart: hold the power button about 10 seconds."
    say "Then wait two minutes, try CarPlay, and run this once more for the settings page."
    finish 0
fi

say "This card's version is on the unit."
if [ -e $WAIT ]; then
    say "It starts with the next restart: hold the power button about 10 seconds. Then run this once more."
    finish 0
fi
if [ -e $P/BT_DISABLED ]; then
    wl on
    [ ! -e $P/BT_DISABLED ] || { say "FAILED: it could not be switched on."; finish 1; }
    say "OK: wireless CarPlay was switched off. It is ON again from the next restart."
    say "Now restart: hold the power button about 10 seconds."
    finish 0
fi
starts=
[ -f $RAM/bt-count ] && read starts < $RAM/bt-count
if [ -e $RAM/bt-off ] || { [ -n "$starts" ] && [ "$starts" != 1 ]; }; then
    say "The Bluetooth program failed with it since the last start, so it is switched off:"
    sh $CARD/rescue.sh
    finish $?
fi
if [ -z "$starts" ] || [ -e $RAM/bt-pending ]; then
    say "The unit has not been running long enough to tell if all is well. Wait two minutes and run this again."
    finish 0
fi
say "Bluetooth has been running well since the last start."
doom
logs
if [ "$(level)" = bridge ] && [ ! -e $P/SETTINGS_PAGE ]; then
    wl page on
    [ -e $P/SETTINGS_PAGE ] || { say "FAILED: the settings page could not be switched on."; finish 1; }
    say "OK: restart once more, and \"Wireless CarPlay\" is at the end of App-Connect > Settings."
elif [ -e $P/SETTINGS_PAGE_TRY ]; then
    say "NOTE: the settings page ended badly the last time it opened, and stays off."
else
    say "OK: nothing left to do."
fi
finish 0
