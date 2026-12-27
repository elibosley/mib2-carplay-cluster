#!/bin/sh
# run.sh and the guard's g_doom on a simulated unit, with stand-ins for the game and VW's dmdt. Argument: the shell that plays /bin/ksh.
X=$(command -v $1); [ -e /bin/ksh ] && [ "$(readlink -f /bin/ksh)" = "$(readlink -f $X)" ] || ln -sf $X /bin/ksh
D=/mnt/persist/wlcp/doom; R=/ramdisk/wlcp; SD=/fs/sda0/doom; n=0; fails=0
mkdir -p $D $R $SD /eso/bin/apps
ok() { n=$((n + 1)); eval "$1" || { echo "FAIL ($X) $2   [$1]"; cat $R/doom.log /tmp/calls 2>/dev/null | tail -8; fails=$((fails + 1)); }; }
# only this name is an alias problem on the unit
ok '! grep -n -E "^[[:space:]]*(autoload|command|functions|hash|history|integer|nohup|r|stop|suspend|type|local|login|newgrp)[[:space:]]*\(\)" /d/unit/run.sh' "no function named like one of the unit's ksh aliases"
ok '! grep -v "^#" /d/unit/run.sh | grep -w -e awk -e cmp' "nothing the unit lacks"
printf '#!/bin/sh\necho "dmdt $* [$(cat %s/doom.state)] $IPL_CONFIG_DIR" >> /tmp/calls\n' $R > /eso/bin/apps/dmdt; chmod +x /eso/bin/apps/dmdt
game() { printf '#!/bin/sh\n[ $# = 0 ] && exit 2\necho "game $* in $PWD, $LD_LIBRARY_PATH" >> /tmp/calls\n%s\n' "$1" > $D/doom; chmod +x $D/doom; }
play() { rm -f /tmp/calls; $X $D/run.sh > /tmp/screen 2>&1; rc=$?; }
s() { cat $R/doom.state; }
cp /d/unit/run.sh $D/

game 'touch $1; sleep 2; echo "$(cat /ramdisk/wlcp/doom.state) while playing" >> /tmp/calls'
play; ok '[ "$(s)" = nogame ] && [ ! -e /tmp/calls ]' "no card: says so, starts nothing"
: > $SD/freedoom1.wad; play
printf 'game %s/doom.ready -iwad %s/freedoom1.wad -config %s/doom.cfg in %s, /eso/lib:/armle/lib:/root/lib-target:/armle/lib/dll:/mnt/app/armle/usr/lib\ndmdt sc 0 -9 [starting] /etc/eso/production\nrunning while playing\ndmdt sb 0 [running] /etc/eso/production\n' $R $SD $D $D > /tmp/want
ok 'sort /tmp/want > /tmp/a; sort /tmp/calls | diff - /tmp/a && [ "$(tail -1 /tmp/calls)" = "$(tail -1 /tmp/want)" ] && [ "$(s)" = ended ] && [ ! -s /tmp/screen ]' "plays: the window to the front, then the menus back"
: > $SD/DOOM.WAD; play; ok 'grep -q "iwad $SD/DOOM.WAD" /tmp/calls' "your own game goes first"; rm $SD/DOOM.WAD
rm $SD/*; : > $D/doom1.wad; play; ok 'grep -q "iwad $D/doom1.wad" /tmp/calls' "game data on the unit"; rm $D/doom1.wad; : > $SD/freedoom1.wad
game 'exit 1'; play; ok '[ "$(s)" = failed ] && ! grep -q dmdt /tmp/calls' "it ends before its first picture: the menus were never covered"
game 'touch $1; kill -9 $$'; play; ok '[ "$(s)" = ended ] && [ "$(tail -1 /tmp/calls | cut -c1-9)" = "dmdt sb 0" ]' "it crashes: the menus come back"
game 'touch $1; exec sleep 30'; $X $D/run.sh > /dev/null 2>&1 & w=$!
i=0; while [ "$(s)" != running ] && [ $i -lt 50 ]; do sleep .1; i=$((i + 1)); done
$X $D/run.sh; ok '[ "$(s)" = running ] && [ "$(grep -c game /tmp/calls)" = 2 ]' "asked twice: one game"
kill $w; wait $w; ok '[ "$(s)" = ended ] && [ "$(tail -1 /tmp/calls | cut -c1-9)" = "dmdt sb 0" ]  && ! pidof sleep' "the script is ended: so is the game, and the menus come back"
ok '[ "$($X $D/run.sh check)" = "the program starts here" ]' "check: good"
printf '#!/bin/sh\nexit 127\n' > $D/doom; ok '! $X $D/run.sh check > /tmp/a && grep -q "does not start here (127)" /tmp/a' "check: a library is missing"

# the guard: starts it once for each request, without the library that Bluetooth is started with
{ echo "P=/mnt/persist/wlcp R=$R; glog() { echo \"\$*\" >> /tmp/glog; }"; sed -n '/^g_doom() {/,/^}/p' /guard; echo 'g_doom'; } > /tmp/g.sh
grep -c "g_doom" /tmp/g.sh > /dev/null
printf 'echo "$LD_PRELOAD|$WLCP_BTHOOK" >> /tmp/started\n' > $D/run.sh
: > $R/doom.request; LD_PRELOAD= WLCP_BTHOOK=bridge $X /tmp/g.sh; sleep .5
ok '[ "$(cat /tmp/started)" = "|" ] && [ ! -e $R/doom.request ]' "the guard starts it once and takes the request away"
rm $D/run.sh /tmp/started; : > $R/doom.request; $X /tmp/g.sh; sleep .3; ok '[ ! -e /tmp/started ] && [ ! -e $R/doom.request ]' "not installed: the request is dropped"
ok '[ "$(grep -c "test -e \$R/doom.request && g_doom" /guard)" = 1 ]' "the guard looks for it"
echo "run.sh and the guard, $1: $n checks, $fails failed"; [ $fails = 0 ]
