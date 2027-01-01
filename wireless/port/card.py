"""card.py <source tree> <btstack of MU1427> <folder with the retargeted libraries>: the installer, its pins and the
settings for this unit. Run once on a clean tree, after bthook.py and hmi.py."""
import sys, os, re, shutil, hashlib
root, bt, lib = sys.argv[1:4]
def ed(f, *rs):
    p = os.path.join(root, f); t = open(p, encoding='utf-8').read()
    for a, b in rs:
        if t.count(a) != 1: raise SystemExit('card.py: %d times instead of once in %s: %s' % (t.count(a), f, a))
        t = t.replace(a, b)
    open(p, 'w', encoding='utf-8').write(t)
h = lambda n, p: hashlib.new(n, open(p, 'rb').read()).hexdigest()
OLD256, OLD1 = '77d99b88b924f1776ec78b14ef447cc01b03b894dd4b39f0f15c38dafbbfa708', '871072f44ad793a2110bb50cd41e001723b46d0e'
if h('sha256', bt) != '011908cd4fdee3ace308ec5583efdccac7d2355dca35c2c95cdd35caac736a07': raise SystemExit('card.py: not the btstack of MU1427')

# the retargeted libraries in place of the project's, with their checksums
sums = open(root + '/prebuilt/SHA256SUMS').read()
for n in ('libwlcp_bthook.so', 'libwlcp_bthook_probe.so', 'libwlcp_bthook_reg.so', 'libwlcp_bthook_bridge.so'):
    old = h('sha256', root + '/prebuilt/' + n)
    if sums.count(old) != 1: raise SystemExit('card.py: %s is not in SHA256SUMS' % n)
    shutil.copyfile(lib + '/' + n, root + '/prebuilt/' + n)
    sums = sums.replace(old, h('sha256', lib + '/' + n))
open(root + '/prebuilt/SHA256SUMS', 'w').write(sums)
bridge = root + '/prebuilt/libwlcp_bthook_bridge.so'
ed('card/wlcp_card.py', ('"%s"' % OLD256, '"%s"' % h('sha256', bt)), ('"%s"' % OLD1, '"%s"' % h('sha1', bt)),
   ('STOCK_BT_SIZE = 1846500', 'STOCK_BT_SIZE = %d' % os.path.getsize(bt)),
   ('"672139f566078500182e9d000be2d4a0b769f2cdc025c9f21b04316a956a1249", 62826', '"%s", %d' % (h('sha256', bridge), os.path.getsize(bridge))))
for f in ('card/wlcp_card.py', 'card/wlcp.sh.in', 'card/build_card.py', 'card/gen_wlcp.py', 'card/build_service_card.py', 'card/service/wlcp-service.sh', 'test/test_wlcp.sh'):
    p = root + '/' + f; t = open(p, encoding='utf-8').read()
    t = t.replace('MU1161', 'MU1427').replace('1846500', str(os.path.getsize(bt))).replace(OLD256, h('sha256', bt)).replace('77d99b88', h('sha256', bt)[:8])
    open(p, 'w', encoding='utf-8').write(t)

# the screen of this unit (8 inch, 800x480), no map between the dials, and every route message kept for WirelessRoute: the
# "flag file" that switches that on is one that always exists
ed('card/templates/airplayd.conf', ('main_width = 1264', 'main_width = 800'), ('main_height = 640', 'main_height = 480'),
   ('main_width_mm = 210', 'main_width_mm = 174'), ('main_height_mm = 106', 'main_height_mm = 104'),
   ('main_fps = 30\n', 'main_fps = 30\nalt_enable = no\ncluster_enable = no\n'))
# right-hand drive: the car this port is for is Irish (car 2026-12-20: CarPlay put its dock on the left)
ed('card/templates/airplayd.conf', ('main_fps = 30\n', 'main_fps = 30\nright_hand_drive = yes\n'))
ed('card/templates/wlcpd.conf', ('ident_route_guidance = yes\n', 'ident_route_guidance = yes\nrg_sample_flag = /mnt/app/wlcp/bt/wlcpd.conf\n'))

# bring-up in steps: while /mnt/persist/wlcp/BT_LEVEL names one, the wrapper loads that library and starts no daemon
ed('unit/btstack.wrapper.sh',
   ('if test ! -d $R; then mkdir -p $R 2>/dev/null; fi\n',
    '''# BT_LEVEL (port to MU1427): log, probe, arm or register = that earlier level of the library, from /mnt/app/wlcp/level, and no
# guard; bridge or no file = everything; anything else = the factory btstack
LV=bridge
if test -e $P/BT_LEVEL; then
    LV=
    read LV < $P/BT_LEVEL
    case "$LV" in
        log) LIB=${BT%/*}/level/libwlcp_bthook.so ;;
        probe) LIB=${BT%/*}/level/libwlcp_bthook_probe.so ;;
        arm|register) LIB=${BT%/*}/level/libwlcp_bthook_reg.so ;;
        bridge) ;;
        *) exec "$REAL" "$@" ;;
    esac
fi
if test ! -d $R; then mkdir -p $R 2>/dev/null; fi
'''),
   ('    if test ! -r $GD; then\n', '    if test $LV != bridge; then\n        logline "wlcp-bt: level $LV: btstack starts with ${LIB##*/}, no guard and no daemons"\n    elif test ! -r $GD; then\n'),
   ('        export WLCP_BTHOOK=bridge\n', '        export WLCP_BTHOOK=$LV\n'))

# the look of the car in CarPlay, chosen on the settings page (port/page.py) or with wl.sh look: added to airplayd's settings at each
# start, where the last value of a key counts. The files must be small: airplayd's answer to the phone has room for 8 KB of icon
ed('unit/wlcp-guard.sh',
   ('# g_compose C: run/<name>.conf =', '''# g_look: drive=, icon= and icon_name= of the settings file as lines for airplayd; only the words below, so nothing else gets into
# its settings. No key: the unit's own Volkswagen picture, its name, and the side in the template. No usable picture: the template's
LOOK_VW=/etc/eso/media/carplay_oemicon.png
g_look() {
    _k_d=; _k_i=$LOOK_VW; _k_n=Volkswagen
    if test -r $SETF; then
        while IFS= read -r _k_l || test -n "$_k_l"; do
            case "$_k_l" in
                drive=right) _k_d=yes ;;
                drive=left) _k_d=no ;;
                icon=vw) _k_i=$LOOK_VW ;;
                icon=car) _k_i= ;;
                icon=own) _k_i=$P/icon.png ;;
                icon_name=Volkswagen|icon_name=VW|icon_name=Golf|icon_name=GTI|icon_name=Car) _k_n=${_k_l#icon_name=} ;;
            esac
        done < $SETF
    fi
    echo
    test -n "$_k_d" && echo "right_hand_drive = $_k_d"
    echo "oem_icon_label = $_k_n"
    if test -n "$_k_i" && test -f $_k_i && test -r $_k_i; then
        set -- `ls -lnL $_k_i 2>/dev/null`
        case "$5" in ""|*[!0-9]*) ;; *) test $5 -gt 0 && test $5 -le 8192 && echo "oem_icon_file = $_k_i" ;; esac
    fi
    return 0
}
# g_compose C: run/<name>.conf ='''),
   ('( umask 077; cat $_c_t $IDD/$_c_n.conf > $_c_r.new )', '( umask 077; cat $_c_t $IDD/$_c_n.conf > $_c_r.new && { test $1 != ap || g_look >> $_c_r.new; } && { test $1 != wd || ! g_np || { echo; echo "send_subscriptions = yes"; } >> $_c_r.new; } )'))

# now playing over Wi-Fi (wireless/np): wlcpd asks the phone for the update subscriptions (now playing among them) and runs with
# libwlcp_np.so, which reads the song text out of the session link into /ramdisk/wlcp/nowplaying for the menus. Both only while the
# library is installed and NOW_PLAYING_OFF does not exist, read at each start of wlcpd
ed('unit/wlcp-guard.sh',
   ('# g_compose C: run/<name>.conf =', """# g_np: true when wlcpd is to run with now playing (wireless/np)
NP_LIB=/mnt/app/wlcp/level/libwlcp_np.so
g_np() { test -r $NP_LIB && test ! -e $P/NOW_PLAYING_OFF; }
# g_compose C: run/<name>.conf ="""),
   ('    ( LD_PRELOAD=; unset LD_PRELOAD WLCP_BTHOOK; IPL_CONFIG_DIR=${IPL_CONFIG_DIR:-/etc/eso/production}; export IPL_CONFIG_DIR; exec "$_s_b" -c "$_s_c" $_s_x ) </dev/null >/dev/null 2>&1 &',
    '    _s_l=; test "$1" = wd && g_np && _s_l=$NP_LIB\n    ( LD_PRELOAD=; unset LD_PRELOAD WLCP_BTHOOK; test -z "$_s_l" || { LD_PRELOAD=$_s_l; export LD_PRELOAD; }; IPL_CONFIG_DIR=${IPL_CONFIG_DIR:-/etc/eso/production}; export IPL_CONFIG_DIR; exec "$_s_b" -c "$_s_c" $_s_x ) </dev/null >/dev/null 2>&1 &'))

# Doom (doom/ in the repository, wireless/hmi/Doom.java): the menus ask for it with a file, like for a restart of the receiver. Not
# there, or not installed: nothing happens
ed('unit/wlcp-guard.sh',
   ('# g_orphan: run by the orphan watch', '''# g_doom: doom.request starts the game, once, as a program of its own that this guard then forgets
g_doom() {
    rm -f $R/doom.request 2>/dev/null
    test -e $R/doom.request && return 0
    test -r $P/doom/run.sh || return 0
    glog "Doom is asked for by the menus"
    ( LD_PRELOAD=; unset LD_PRELOAD WLCP_BTHOOK; exec /bin/ksh $P/doom/run.sh ) </dev/null >/dev/null 2>&1 &
}

# g_orphan: run by the orphan watch'''),
   ('    test -e $RESETF && g_reset\n', '    test -e $RESETF && g_reset\n    test -e $R/doom.request && g_doom\n'))

# the right knob in CarPlay (wireless/hmi/Knob.java): airplayd's knob, off in the template, is announced to the phone (with the
# display's knob feature bit, 0x0a = knobs + high-fidelity touch) only while knob_press= or knob_turn= is carplay; the other
# choices go to the phone as media buttons, Siri and requestUI
ed('unit/wlcp-guard.sh',
   ('    _k_d=; _k_i=$LOOK_VW; _k_n=Volkswagen', '    _k_d=; _k_k=; _k_i=$LOOK_VW; _k_n=Volkswagen'),
   ('                drive=left) _k_d=no ;;\n', '                drive=left) _k_d=no ;;\n                knob_press=carplay|knob_turn=carplay) _k_k=yes ;;\n'),
   ('    echo "oem_icon_label = $_k_n"\n', '    echo "oem_icon_label = $_k_n"\n    test -z "$_k_k" || { echo "hid_knob = yes"; echo "main_features = 10"; }\n'))

# the pack store (wireless/ota): ota.request, left by the menus (com.wlcp.look.CarState) when a bundle waits in the store's inbox
# and the car is parked, runs ota.sh apply as a program of its own, as Doom. Not there, or no store on the unit: nothing happens
ed('unit/wlcp-guard.sh',
   ('# g_orphan: run by the orphan watch', '''# g_ota: ota.request runs the store's apply once; it checks the car again itself and does one bundle at a time
OTA_SH=/mnt/ota/wlcp/ota.sh
g_ota() {
    rm -f $R/ota.request 2>/dev/null
    test -e $R/ota.request && return 0
    test -r $OTA_SH || return 0
    glog "the pack store: a bundle waits and the car is parked, ota.sh apply"
    ( LD_PRELOAD=; unset LD_PRELOAD WLCP_BTHOOK; exec /bin/ksh $OTA_SH apply ) </dev/null >/dev/null 2>&1 &
}

# g_orphan: run by the orphan watch'''),
   ('    test -e $R/doom.request && g_doom\n', '    test -e $R/doom.request && g_doom\n    test -e $R/ota.request && g_ota\n'))
