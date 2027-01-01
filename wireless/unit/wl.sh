#!/bin/ksh
# Wireless CarPlay on the unit (MU1427). Runs on the head unit, from the package folder that
# wireless/unit.sh copies there (/mnt/ota/wlcp-card), so every step also works without the Mac:
#   ksh /mnt/ota/wlcp-card/wl.sh install      put everything in place, at level "log"
#   ksh /mnt/ota/wlcp-card/wl.sh level NAME   log, probe, arm, register or bridge, from the next restart
#   ksh /mnt/ota/wlcp-card/wl.sh off          factory Bluetooth, and no menu part, from the next restart
#   ksh /mnt/ota/wlcp-card/wl.sh on           back to the level that was set
#   ksh /mnt/ota/wlcp-card/wl.sh remove       everything back as it was (logs and pairing stay)
#   ksh /mnt/ota/wlcp-card/wl.sh status       read-only
#   ksh /mnt/ota/wlcp-card/wl.sh name NAME MAKE [MODEL]   what the iPhone calls the car, from the next restart
#   ksh /mnt/ota/wlcp-card/wl.sh phones default|all   with two iPhones: only the one on the car's Bluetooth for calls
#                                             (or already in a session) gets wireless CarPlay, or every phone; at once
#   ksh /mnt/ota/wlcp-card/wl.sh look drive left|right     the steering wheel's side,
#                      look icon vw|car|own   the car's icon in CarPlay (own: $P/icon.png, see wireless/unit.sh icon),
#                      look name NAME         and the name under it; from the next start of wireless CarPlay
#   ksh /mnt/ota/wlcp-card/wl.sh button nav|phone|media carplay|last|car    what the car's button opens while a phone is
#                                             connected: that app in CarPlay, CarPlay as it was, or the car's own; at once
#   ksh /mnt/ota/wlcp-card/wl.sh page on|off  "Wireless CarPlay" under App-Connect > Settings on the screen (off as
#                                             installed); on also forgets an earlier failure. Needs level bridge
#   ksh /mnt/ota/wlcp-card/wl.sh style settings|home|media on|off   the new look for that screen (docs/look.md; off as
#                      style accent red|blue|white|green             installed), its accent colour, style off for none,
#                      style gauges classic|strip|dials|sport        Home's layout (as the page's Home screen > Layout),
#                      style theme night|sakura|neon|daylight|racing the colours and fonts (Home screen > Theme),
#                      style                                         or what is set; from the next restart
#   ksh /mnt/ota/wlcp-card/wl.sh shot [DISPLAY]    a picture of the screen (VW's dmdt; display 0, the one in the middle,
#                                             as installed) to /ramdisk/wlcp/shot.png; changes nothing
#   ksh /mnt/ota/wlcp-card/wl.sh cardata [SECONDS] the menu part records what the car tells it for SECONDS (60; at most 600)
#                                             to /mnt/ota/wlcp/logs/cardata.log (docs/tools.md). Needs level bridge
#
# The levels are steps of getting it going on this firmware. Up to "register" only the Bluetooth
# program is started with an add-on library that does a little more each time:
#   log       looks and writes a log          probe   also follows the unit's own iPhone service
#   arm       gets ready to add a service     register  adds the wireless CarPlay service
#   bridge    everything: the library, the three background programs, the menu part
# "arm" ends the Bluetooth program at its start if the unit does not work as "probe" checks, so arm,
# register and bridge are only set once the level before has passed: its library says so in its log, and
# the Bluetooth program then ran for 90 seconds and was not started again. That is in memory: go to the
# next level before the unit is restarted. What passed is kept in BT_PROVEN, for these libraries only.
# The menu part is the cluster jar with the wireless classes added, in the place of the cluster jar,
# so lsd.sh and gate.sh stay as they are. The Bluetooth program itself is put in place and taken away
# by the project's own installer, wlcp/wlcp.sh, which keeps and checks the factory file.
#
# No awk here, and every path and command names the processor it means.
PKG=${0%/*}
[ "$PKG" = "$0" ] && PKG=.
N=/net/mmx
APP=$N/mnt/app
P=$N/mnt/persist/wlcp
LEVELS=$APP/wlcp/level
LOGS=$N/mnt/ota/wlcp/logs
CP=$APP/cpnav
JAR=$CP/cpnav-cluster.jar
STARTS=$N/mnt/ota/cpnav/hmi_starts
RAM=$N/ramdisk/wlcp
# the new look's fonts (wireless/look/fonts: tile icons, the themes' text), beside each skin's own fonts, opened by name
SKINS=$APP/eso/hmi/lsd/Resources

say() { echo "$*"; }
die() { say "STOP: $*"; on -f mmx mount -ur /mnt/app > /dev/null 2>&1; exit 1; }
sha() {
    set -- $(on -f rcc /usr/bin/sha1sum "$1" 2>/dev/null)
    echo "$1"
}
flush() { on -f mmx /bin/sync > /dev/null 2>&1; }
# copy $1 to $2 through $2.new: $2 is only replaced by a checked copy
put() {
    want=$(sha "$1")
    rm -f "$2.new"
    if [ -z "$want" ] || ! cp "$1" "$2.new" || [ "$(sha "$2.new")" != "$want" ]; then
        rm -f "$2.new"
        return 1
    fi
    mv -f "$2.new" "$2" && [ "$(sha "$2")" = "$want" ]
}
writable() { on -f mmx mount -uw /mnt/app > /dev/null 2>&1 || die "/mnt/app cannot be made writable"; }
readonly_again() { flush; on -f mmx mount -ur /mnt/app > /dev/null 2>&1; }

# every file of the package against SHA1SUMS, before anything on the unit changes
check_package() {
    count=0
    [ -f $PKG/SHA1SUMS ] || die "SHA1SUMS is missing in the package"
    while read want f; do
        [ -n "$f" ] || continue
        count=$((count + 1))
        [ "$(sha $PKG/$f)" = "$want" ] || die "$f in the package is damaged or missing; nothing was changed"
    done < $PKG/SHA1SUMS
    [ $count -ge 19 ] || die "SHA1SUMS is incomplete; nothing was changed"
}

level_of() {
    L=
    [ -f $P/BT_LEVEL ] && read L < $P/BT_LEVEL
    echo "$L"
}

# which libraries are installed
libs() {
    echo "$(sha $LEVELS/libwlcp_bthook.so).$(sha $LEVELS/libwlcp_bthook_probe.so).$(sha $LEVELS/libwlcp_bthook_reg.so).$(sha $APP/wlcp/bt/libwlcp_bthook_bridge.so)"
}

# the Bluetooth program of this start of the unit: started once with the library, and alive for 90 seconds
steady() {
    c=
    [ -f $RAM/bt-count ] && read c < $RAM/bt-count
    [ "$c" = 1 ] && [ ! -e $RAM/bt-pending ] && [ ! -e $RAM/bt-off ]
}

# the highest level that passed with the installed libraries, now or earlier: 0, 2 probe, 3 arm, 4 register
proven() {
    best=0
    with=
    [ -f $P/BT_PROVEN ] && read best with < $P/BT_PROVEN
    case "$best" in [234]) ;; *) best=0 ;; esac
    [ "$with" = "$(libs)" ] || best=0
    now=0
    if steady && [ ! -e $RAM/libs-replaced ]; then
        [ -e $RAM/bt-probe-ok ] && now=2
        grep "level 2a done" $RAM/bthook.log > /dev/null 2>&1 && now=3
        grep "level 2b done" $RAM/bthook.log > /dev/null 2>&1 && now=4
    fi
    [ $now -gt $best ] && best=$now
    echo $best
}

# the cluster jar with (wireless) or without (cable) the wireless classes; the arrows over the cable are in both
# WL_JAR remembers the jar put in here, so that it is still known as ours when the package has been replaced.
# Status 2: the unit has another cluster jar (another version of the arrows add-on than in the package).
jar() {
    src=$PKG/cpnav-cluster-$1.jar
    now=$(sha $JAR)
    [ "$now" = "$(sha $src)" ] && return 0
    ours=
    [ -f $P/WL_JAR ] && read ours < $P/WL_JAR
    if [ "$now" != "$(sha $PKG/cpnav-cluster-cable.jar)" ] && [ "$now" != "$(sha $PKG/cpnav-cluster-wireless.jar)" ] &&
        { [ -z "$ours" ] || [ "$now" != "$ours" ]; }; then
        [ $1 = cable ] && return 0    # some other version: not ours to change
        [ -f $JAR ] && return 2
        return 1
    fi
    [ -f $JAR ] && [ -f $CP/gate.sh ] || return 1
    if [ $1 = wireless ]; then
        sha $src > $P/WL_JAR
        [ -s $P/WL_JAR ] || return 1
    fi
    put $src $JAR || return 1
    echo 0 > $STARTS
}

set_level() {
    case "$1" in log|probe|arm|register|bridge) ;; *) die "the levels are log, probe, arm, register and bridge" ;; esac
    [ -d $P ] && [ -f $LEVELS/libwlcp_bthook.so ] || die "not installed; run: wl.sh install"
    best=$(proven)
    case "$1" in arm) need=2; before=probe ;; register) need=3; before=arm ;; bridge) need=4; before=register ;; *) need=0 ;; esac
    [ $best -gt 0 ] && echo "$best $(libs)" > $P/BT_PROVEN
    [ $best -ge $need ] || die "level $before has not passed on this unit yet: set it, restart, wait two minutes, then set $1 before the next restart (a Bluetooth program that ended by itself has not passed). The level is unchanged"
    writable
    if [ $1 = bridge ]; then
        jar wireless
        case $? in
            0) ;;
            2) die "the cluster jar on the unit is not the one in this package (another version of the arrows add-on): on the Mac run tools/unit-ssh.sh push, make -C wireless package and wireless/unit.sh copy first. The level is unchanged" ;;
            *) die "the menu part did not go in: is the arrows add-on on the unit? The level is unchanged" ;;
        esac
    else
        jar cable || die "the cluster jar could not be put back. The level is unchanged"
    fi
    echo $1 > $P/BT_LEVEL
    readonly_again
    [ "$(level_of)" = $1 ] || die "the level could not be written"
    say "Level $1 from the next restart (hold the power button about 10 seconds)."
}

# setting KEY VALUE
setting() {
    # the project's settings file, read by wlcpd within a second; its other lines are kept, seq goes up by one
    S=$P/settings
    [ -d $P ] || die "not installed; run: wl.sh install"
    seq=0
    # the page on the screen writes this file too, under this lock; one left behind is taken over after 5 seconds, like there
    for i in 1 2 3 4 5 6; do mkdir $S.lock 2>/dev/null && break; sleep 1; done
    rm -f $S.new
    { echo v=1
      if [ -f $S ]; then
          while IFS= read -r l; do
              case "$l" in v=*|seq=*|"$1="*|"") ;; *) echo "$l" ;; esac
          done < $S
          while IFS= read -r l; do case "$l" in seq=*) seq=${l#seq=} ;; esac; done < $S
      fi
      case "$seq" in ""|*[!0-9]*) seq=0 ;; esac
      echo seq=$((seq + 1))
      echo "$1=$2"
    } > $S.new && [ -s $S.new ] && mv -f $S.new $S || { rm -rf $S.new $S.lock; die "the settings could not be written; they are unchanged"; }
    rm -rf $S.lock
    flush
}

case "$1" in
install)
    check_package
    writable
    mkdir -p $LEVELS $P $LOGS
    before=$(libs)
    had=$(proven)
    for l in libwlcp_bthook libwlcp_bthook_probe libwlcp_bthook_reg; do
        put $PKG/level/$l.so $LEVELS/$l.so || die "$l.so did not copy"
    done
    # now playing over Wi-Fi (wlcp-guard loads it into wlcpd from its next start): without it only the song text is missing
    put $PKG/level/libwlcp_np.so $LEVELS/libwlcp_np.so || say "NOTE: libwlcp_np.so did not copy; wireless CarPlay works without the song text"
    # other libraries than before start again at "log", and what the old ones wrote since the last restart says nothing.
    # Except verified ones: level/VERIFIED names the four libraries the build itself checked (upstream's own build for this
    # firmware, built again from its source and compared byte for byte, and every level run in this unit's real btstack,
    # make -C wireless verified). They keep a level the libraries before them had passed; the crash guard stays as it is.
    new=$(sha $PKG/level/libwlcp_bthook.so).$(sha $PKG/level/libwlcp_bthook_probe.so).$(sha $PKG/level/libwlcp_bthook_reg.so).$(sha $PKG/wlcp/payload/bt/libwlcp_bthook_bridge.so)
    ok=
    [ -f $PKG/level/VERIFIED ] && read ok < $PKG/level/VERIFIED
    if [ "$before" != "$new" ] && [ "$ok" = "$new" ] && [ "$had" -ge 4 ]; then
        echo "$had $new" > $P/BT_PROVEN
        say "New Bluetooth libraries, checked by the build: the level stays $(level_of)."
    elif [ "$before" != "$new" ]; then
        rm -f $P/BT_PROVEN
        [ -d $RAM ] && : > $RAM/libs-replaced
        jar cable || die "the cluster jar could not be put back; the Bluetooth program is unchanged"
        echo log > $P/BT_LEVEL
    fi
    # the fonts: one missing in a skin and the screens use the factory's font or pictures for it (com.wlcp.look.Icons), so
    # nothing stops here
    for f in $SKINS/skin*/Fonts; do
        [ -d "$f" ] || continue
        for t in $PKG/fonts/wlcp-*.ttf; do
            put $t $f/${t##*/} || say "NOTE: ${t##*/} did not copy to ${f#$N}; the new look does without it"
        done
    done
    # the level first: the installer's last step switches the add-on on
    [ -n "$(level_of)" ] || echo log > $P/BT_LEVEL
    [ -n "$(level_of)" ] || die "the level could not be written; the Bluetooth program is unchanged"
    /bin/ksh $PKG/wlcp/wlcp.sh wl-install
    rc=$?
    readonly_again
    [ $rc = 0 ] || { say "STOP: the Bluetooth part was not installed, see above."; exit 1; }
    rm -f $P/HMI_DISABLED    # like BT_DISABLED, which the installer has removed
    say "Installed at level $(level_of). Restart the unit: hold the power button about 10 seconds." ;;
level) set_level "$2" ;;
off)
    mkdir -p $P
    echo off > $P/BT_DISABLED
    echo off > $P/HMI_DISABLED
    [ -e $P/BT_DISABLED ] && [ -e $P/HMI_DISABLED ] || die "the switches could not be written"
    flush
    say "Off from the next restart: the factory Bluetooth program, and no menu part." ;;
on)
    rm -f $P/BT_DISABLED $P/HMI_DISABLED
    [ ! -e $P/BT_DISABLED ] && [ ! -e $P/HMI_DISABLED ] || die "the switches could not be removed"
    flush
    say "On from the next restart, at level $(level_of)." ;;
remove)
    writable
    jar cable || say "NOTE: the cluster jar still has the wireless classes; they do nothing without the rest."
    rm -rf $LEVELS
    rm -f $SKINS/skin*/Fonts/wlcp-*.ttf
    /bin/ksh $PKG/wlcp/wlcp.sh wl-uninstall
    rc=$?
    [ $rc = 0 ] && rm -f $P/BT_LEVEL $P/BT_PROVEN $P/WL_JAR $P/HMI_DISABLED $P/SETTINGS_PAGE $P/SETTINGS_PAGE_TRY $P/STYLE $P/HOME_TRY
    readonly_again
    [ $rc = 0 ] || { say "STOP: the factory Bluetooth program was not put back, see above."; exit 1; }
    say "Removed. Restart the unit: hold the power button about 10 seconds." ;;
name)
    # only name, model and manufacturer of the identity the guard made; its addresses (which the phone's pairing is bound to) stay
    model=${4:-$2}
    [ -n "$2" ] && [ -n "$3" ] || die "usage: wl.sh name NAME MAKE [MODEL]"
    case "$2$3$model" in *[\"\\=#]*) die "no quotes, backslashes, = or # in the names" ;; esac
    I=$P/identity
    [ -f $I/wlcpd.conf ] && [ -f $I/airplayd.conf ] && [ -f $I/wlcp-bonjour.conf ] || die "no identity yet: it is made at the first start at level bridge"
    for f in wlcpd airplayd wlcp-bonjour; do
        rm -f $I/$f.conf.new
        ( umask 077
          while IFS= read -r l; do
              case "$l" in
                  "name ="*|name=*) echo "name = $2" ;;
                  "model ="*|model=*) echo "model = $model" ;;
                  "manufacturer ="*|manufacturer=*) echo "manufacturer = $3" ;;
                  *) echo "$l" ;;
              esac
          done < $I/$f.conf > $I/$f.conf.new ) && [ -s $I/$f.conf.new ] || { rm -f $I/*.conf.new; die "the identity could not be written; it is unchanged"; }
    done
    for f in wlcpd airplayd wlcp-bonjour; do mv -f $I/$f.conf.new $I/$f.conf || die "$f.conf could not be replaced: run this again"; done
    flush
    say "The car is \"$2\" by $3 from the next restart (hold the power button about 10 seconds)." ;;
phones)
    case "$2" in default|all) ;; *) die "usage: wl.sh phones default|all" ;; esac
    setting phones $2
    if [ $2 = default ]; then say "Wireless CarPlay goes to the phone on the car's Bluetooth for calls (or the one already in a session)."
    else say "Wireless CarPlay goes to any paired phone (a second one may take over the session)."; fi ;;
look)
    # read by g_look of the guard (port/card.py), which knows the same words
    case "$2 $3" in
        "drive left"|"drive right"|"icon vw"|"icon car") key=$2 ;;
        "icon own") key=icon; [ -s $P/icon.png ] || die "no picture on the unit yet: on the Mac run wireless/unit.sh icon PICTURE" ;;
        "name Volkswagen"|"name VW"|"name Golf"|"name GTI"|"name Car") key=icon_name ;;
        *) die "usage: wl.sh look drive left|right, look icon vw|car|own, look name Volkswagen|VW|Golf|GTI|Car" ;;
    esac
    setting $key $3
    say "Saved. It shows from the next restart of the unit, or of wireless CarPlay (Status page on the screen)." ;;
button)
    case "$2 $3" in
        "nav carplay"|"nav last"|"nav car"|"phone carplay"|"phone last"|"phone car"|"media carplay"|"media last"|"media car") ;;
        *) die "usage: wl.sh button nav|phone|media carplay|last|car" ;;
    esac
    setting $2_button $3
    say "Saved, from the next press on. Holding the button always opens the car's own." ;;
page)
    # MenuHook (port/ui.py) looks for SETTINGS_PAGE when the view opens, and leaves SETTINGS_PAGE_TRY if that ended badly
    [ -d $P ] || die "not installed; run: wl.sh install"
    case "$2" in
        on)
            [ -f $PKG/cpnav-cluster-wireless.jar ] && [ "$(sha $JAR)" = "$(sha $PKG/cpnav-cluster-wireless.jar)" ] || die "the unit doesn't run this package's menu part: set level bridge first. Nothing was changed"
            rm -f $P/SETTINGS_PAGE_TRY && echo on > $P/SETTINGS_PAGE && [ -s $P/SETTINGS_PAGE ] || die "the switch could not be written"
            flush
            say "\"Wireless CarPlay\" is under App-Connect > Settings on the screen from the next restart (hold the power button about 10 seconds)." ;;
        off)
            rm -f $P/SETTINGS_PAGE $P/SETTINGS_PAGE_TRY
            [ ! -e $P/SETTINGS_PAGE ] || die "the switch could not be removed"
            flush
            say "The page is gone the next time App-Connect > Settings opens." ;;
        *) die "usage: wl.sh page on|off" ;;
    esac ;;
style)
    # one line of words in $P/STYLE, read by com.wlcp.look.Look (wireless/look) when a screen opens
    [ -d $P ] || die "not installed; run: wl.sh install"
    old=$(cat $P/STYLE 2>/dev/null); new=
    case "$2 $3" in
        " ") say "new look: ${old:-off}"; exit 0 ;;
        "off ") rm -f $P/STYLE; [ ! -e $P/STYLE ] || die "the switch could not be removed"
            flush; say "Every screen as the factory has it, from the next restart (hold the power button about 10 seconds)."; exit 0 ;;
        "settings on"|"home on"|"media on") for w in $old; do [ $w = $2 ] || new="$new $w"; done; new="$new $2"
            [ $2 != home ] || rm -f $P/HOME_TRY ;;     # on also forgets an earlier failure, as page on
        "settings off"|"home off"|"media off") for w in $old; do [ $w = $2 ] || new="$new $w"; done ;;
        "gauges classic"|"gauges strip"|"gauges dials"|"gauges sport")
            # the Home layout is a setting (the settings page's "Home screen" row writes it too), read when Home is built
            setting home_gauges $3
            say "Home layout: $3, from the next restart (hold the power button about 10 seconds)."; exit 0 ;;
        "theme night"|"theme sakura"|"theme neon"|"theme daylight"|"theme racing")
            # a setting, as the page's Home screen > Theme; the screens read it within two seconds
            setting theme $3
            say "Theme: $3. It shows on the new look's screens within a few seconds; its fonts and icons from the next restart."; exit 0 ;;
        "accent red"|"accent blue"|"accent white"|"accent green")
            for w in $old; do case $w in red|blue|white|green) ;; *) new="$new $w" ;; esac; done; new="$new $3" ;;
        *) die "usage: wl.sh style settings|home|media on|off, style accent red|blue|white|green, style gauges classic|strip|dials|sport, style theme night|sakura|neon|daylight|racing, style off, style" ;;
    esac
    new=${new# }
    if [ -z "$new" ]; then rm -f $P/STYLE; else echo "$new" > $P/STYLE.new && mv -f $P/STYLE.new $P/STYLE; fi || die "the switch could not be written"
    flush
    case "$2" in media) [ $3 = off ] || say "NOTE: the media screen is not built yet (docs/look.md); this only keeps the switch." ;; esac
    say "new look: ${new:-off}, from the next restart (hold the power button about 10 seconds)." ;;
shot)
    # dmdt asks the display manager (on the MMX) for the picture, which writes it a moment later
    d=${2:-0}
    case "$d" in *[!0-9]*|"") die "usage: wl.sh shot [DISPLAY]" ;; esac
    mkdir -p $RAM; rm -f $RAM/shot.png
    # as doom/unit/run.sh and VW's showscreen.sh start it
    export IPL_CONFIG_DIR=/etc/eso/production LD_LIBRARY_PATH=/eso/lib:/armle/lib:/root/lib-target:/armle/lib/dll
    on -f mmx /eso/bin/apps/dmdt ts $d /ramdisk/wlcp/shot.png > $RAM/shot.log 2>&1 || die "dmdt refused: $(cat $RAM/shot.log)"
    i=0; was=-1
    while [ $i -lt 20 ]; do
        now=$(ls -l $RAM/shot.png 2>/dev/null); now=${now:-none}
        [ "$now" != none ] && [ "$now" = "$was" ] && break
        was=$now; i=$((i + 1)); sleep 1
    done
    [ -s $RAM/shot.png ] || die "no picture came from display $d ($(cat $RAM/shot.log))"
    say "WL_SHOT /ramdisk/wlcp/shot.png" ;;
cardata)
    # com.wlcp.hmi.CarRecorder looks for the request every two seconds and writes the file when it is done
    s=${2:-60}
    case "$s" in *[!0-9]*|"") die "usage: wl.sh cardata [SECONDS]" ;; esac
    [ "$s" -ge 1 ] && [ "$s" -le 600 ] || die "1 to 600 seconds"
    [ "$(sha $JAR)" = "$(sha $PKG/cpnav-cluster-wireless.jar)" ] || die "the unit doesn't run this package's menu part: set level bridge first"
    mkdir -p $RAM; rm -f $LOGS/cardata.log
    echo $s > $RAM/cardata.request.new && mv -f $RAM/cardata.request.new $RAM/cardata.request || die "the request could not be written"
    say "Recording the car's data for $s s; then it is in /mnt/ota/wlcp/logs/cardata.log (wireless/unit.sh logs)." ;;
status)
    say "level: $(level_of)"
    case $(proven) in 2) say "passed: probe" ;; 3) say "passed: probe, arm" ;; 4) say "passed: probe, arm, register" ;; *) say "passed: none yet" ;; esac
    if [ -e $P/BT_DISABLED ]; then say "switched off (wl.sh on)"
    elif steady; then say "since the last restart: the Bluetooth program runs steadily with the library"
    elif [ -e $RAM/bt-count ]; then say "since the last restart: the Bluetooth program has not yet run for 90 seconds, or it ended by itself"; fi
    s=$(sha $JAR)
    if [ "$s" = "$(sha $PKG/cpnav-cluster-wireless.jar)" ]; then say "cluster jar: with the wireless menu part"
    elif [ "$s" = "$(sha $PKG/cpnav-cluster-cable.jar)" ]; then say "cluster jar: arrows over the cable only"
    else say "cluster jar: another version ($s)"; fi
    if [ ! -e $P/SETTINGS_PAGE ]; then say "settings page on the screen: off"
    elif [ -e $P/SETTINGS_PAGE_TRY ]; then say "settings page on the screen: open right now, or it ended badly and stays off (wl.sh page on tries again)"
    else say "settings page on the screen: on"; fi
    say "new look: $(cat $P/STYLE 2>/dev/null || echo off)"
    i=0; k=0
    for f in $SKINS/skin*/Fonts; do
        [ -d "$f" ] || continue; k=$((k + 1)); all=1
        for t in $PKG/fonts/wlcp-*.ttf; do [ "$(sha $f/${t##*/})" = "$(sha $t)" ] || all=0; done
        i=$((i + all))
    done
    say "the new look's fonts: in $i of $k skins"
    if [ -e $P/NOW_PLAYING_OFF ]; then say "now playing over Wi-Fi: off (NOW_PLAYING_OFF exists)"
    elif [ "$(sha $LEVELS/libwlcp_np.so)" = "$(sha $PKG/level/libwlcp_np.so)" ]; then say "now playing over Wi-Fi: on, from wlcpd's next start"
    else say "now playing over Wi-Fi: library not installed"; fi
    [ ! -r $RAM/np.log ] || say "  np.log, last line: $(tail -1 $RAM/np.log)"
    [ ! -e $P/HOME_TRY ] || say "new look home screen: open right now, or it ended badly and stays off (style home on tries again)"
    /bin/ksh $PKG/wlcp/wlcp.sh wl-status ;;
*)
    say "usage: wl.sh install | level NAME | off | on | remove | status | name NAME MAKE [MODEL] | phones default|all | look drive|icon|name VALUE | button nav|phone|media carplay|last|car | page on|off | style SCREEN on|off | shot [DISPLAY] | cardata [SECONDS]"
    exit 1 ;;
esac
