#!/bin/ksh
# Doom on the unit's screen. Runs on the MMX from /mnt/persist/wlcp/doom, started by the wireless guard when the menus ask for
# it. The window is brought to the front and taken away the way VW's own showscreen.sh does it.
#   run.sh         play; what happens goes to /ramdisk/wlcp/doom.state: starting, nogame, failed, running, ended
#   run.sh check   can the program be started here at all? Shows nothing on the screen
# The game's data (.wad) is looked for in the folder doom of an SD card, then here. No awk here.
D=/mnt/persist/wlcp/doom
R=/ramdisk/wlcp
L=$R/doom.log
# the last one: the audio library (src/sound.c) and what it needs, as for the wireless receiver
export LD_LIBRARY_PATH=/eso/lib:/armle/lib:/root/lib-target:/armle/lib/dll:/mnt/app/armle/usr/lib
export IPL_CONFIG_DIR=/etc/eso/production
state() { echo "$1" > $R/doom.state.new && mv -f $R/doom.state.new $R/doom.state; }
front() { /eso/bin/apps/dmdt sc 0 -9 >> $L 2>&1; }
menus() { /eso/bin/apps/dmdt sb 0 >> $L 2>&1; }

if [ "$1" = check ]; then
    # without its first argument it says so and ends with 2; a library or a name the unit lacks gives something else
    $D/doom > /dev/null 2>&1
    rc=$?
    [ $rc = 2 ] && echo "the program starts here" || echo "the program does not start here ($rc)"
    [ $rc = 2 ]
    exit $?
fi

old=
[ -f $R/doom.pid ] && read old < $R/doom.pid
[ -n "$old" ] && kill -0 $old 2> /dev/null && exit 0
echo $$ > $R/doom.pid
state starting
rm -f $R/doom.ready
date > $L 2>&1

wad=
for n in doom2 doom doom1 plutonia tnt DOOM2 DOOM DOOM1 PLUTONIA TNT freedoom1 freedoom2; do
    for d in /fs/sda0/doom /fs/sdb0/doom $D; do
        for e in wad WAD; do
            [ -z "$wad" ] && [ -f $d/$n.$e ] && wad=$d/$n.$e
        done
    done
done
[ -n "$wad" ] || { echo "no game data" >> $L; state nogame; exit 1; }

cd $D
p=
trap '[ -n "$p" ] && kill -9 $p; menus; state ended; exit 1' HUP INT TERM
$D/doom $R/doom.ready -iwad $wad -config $D/doom.cfg >> $L 2>&1 &
p=$!
i=0
while [ ! -e $R/doom.ready ] && kill -0 $p 2> /dev/null && [ $i -lt 20 ]; do
    sleep 1
    i=$((i + 1))
done
if [ ! -e $R/doom.ready ]; then
    kill -9 $p 2> /dev/null
    state failed
    exit 1
fi
front
state running
wait $p
echo "ended with $?" >> $L
menus
state ended
