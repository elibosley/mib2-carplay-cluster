#!/bin/sh
# Log in to the head unit (MMX) from a Mac.
#
#   tools/unit-ssh.sh setup /Volumes/<card>   make ~/.ssh/mib2_rsa if missing and put its public
#                                             key where M.I.B.'s Install SSHD looks for it
#                                             (Custom/id_rsa.pub on the card)
#   tools/unit-ssh.sh usb                     telnet to 172.16.250.248: USB network adapter in
#                                             the car. The unit's firewall lets only telnet in on
#                                             that link, not SSH. Log in as root with the root
#                                             password (M.I.B. -> CONFIG -> Set root password).
#                                             Needs telnet: brew install telnet
#   tools/unit-ssh.sh wifi [command]          SSH to 10.173.189.1: the car's own hotspot, the only
#                                             Wi-Fi link M.I.B.'s Install SSHD opens
#   tools/unit-ssh.sh <address> [command]     SSH to any other address
#   tools/unit-ssh.sh push [address]          put the library and the full cluster jar on the unit
#                                             (make package builds them), each checked with the
#                                             RCC's sha1sum before either is replaced. Restart the
#                                             unit afterwards. Only for a unit that has the add-on
#   tools/unit-ssh.sh logs [address]          copy the cpnav logs, and the system logs and process
#                                             start times of both processors (the start-up
#                                             timeline), over SSH (default address: the hotspot)
#                                             into build/logs/<time>/
#   tools/unit-ssh.sh fast-start try|try2|on|off|status [address]
#                                             CarPlay before the car's navigation at the start of the
#                                             unit. try: only the next start, as a trial (try2: also
#                                             the TV tuner later); on: every start, once a trial has
#                                             passed. See README.md, "Faster start"
#
# The unit's firewall drops every incoming connection when the unit has joined another
# network (for example an iPhone hotspot), so neither works that way.
#
# SSH uses the options the unit's OpenSSH 5.2 needs, without the warning that it has no
# post-quantum key exchange; its host key is kept apart from your other hosts, in
# ~/.ssh/known_hosts_mib2.
set -eu
KEY=$HOME/.ssh/mib2_rsa
case "${1:-}" in
    setup)
        CARD=${2:?usage: unit-ssh.sh setup /Volumes/<card>}
        [ -d "$CARD/mod/sshd" ] || { echo "unit-ssh: $CARD has no mod/sshd (not the M.I.B. card?)" >&2; exit 1; }
        if [ ! -f "$KEY" ]; then
            mkdir -p "$HOME/.ssh"
            # RSA: the unit's OpenSSH 5.2 knows no newer key type
            ssh-keygen -q -t rsa -b 3072 -N '' -C mib2-head-unit -f "$KEY"
            echo "unit-ssh: made $KEY"
        fi
        mkdir -p "$CARD/Custom"
        COPYFILE_DISABLE=1 cp -X "$KEY.pub" "$CARD/Custom/id_rsa.pub"
        rm -f "$CARD/Custom/._id_rsa.pub"
        echo "unit-ssh: public key on the card as Custom/id_rsa.pub"
        exit 0 ;;
    usb)
        command -v telnet > /dev/null || { echo "unit-ssh: no telnet; run: brew install telnet" >&2; exit 1; }
        exec telnet 172.16.250.248 ;;
    wifi) HOST=10.173.189.1 ;;
    logs|push) HOST=${2:-10.173.189.1} ;;
    fast-start)
        case "${2:-}" in try|try2|on|off|status) ;; *) echo "usage: unit-ssh.sh fast-start try|try2|on|off|status [address]" >&2; exit 1 ;; esac
        HOST=${3:-10.173.189.1} ;;
    ''|-h|--help) sed -n '2,34p' "$0"; exit 0 ;;
    *) HOST=$1 ;;
esac
[ -f "$KEY" ] || { echo "unit-ssh: no $KEY; run: tools/unit-ssh.sh setup /Volumes/<card>" >&2; exit 1; }
# LogLevel=ERROR: no login banner at the top of every file
# one connection for all commands: a burst of new connections makes the car's hotspot drop
# (car 2026-12-20); ControlPersist closes it a minute after the last command
SHARE="-o ControlMaster=auto -o ControlPath=$HOME/.ssh/mib2-%C -o ControlPersist=60"
to_unit() {
    ssh $SHARE -o LogLevel=ERROR -i "$KEY" -o IdentitiesOnly=yes \
        -o HostKeyAlgorithms=+ssh-rsa -o PubkeyAcceptedAlgorithms=+ssh-rsa -o WarnWeakCrypto=no \
        -o UserKnownHostsFile="$HOME/.ssh/known_hosts_mib2" -o ConnectTimeout=10 \
        root@"$HOST" "$@"
}
# the list of logs below is on stdin, and ssh would pass it to the unit
unit() { to_unit "$@" < /dev/null; }
if [ "$1" = fast-start ]; then
    { echo "D=/mnt/ota/cpnav; set -- $2"; cat "$(dirname "$0")/fast-start.sh"; } | to_unit /bin/ksh
    exit $?
fi
if [ "$1" = push ]; then
    R=$(cd "$(dirname "$0")/.." && pwd)
    D=/mnt/app/cpnav
    LIB=$R/libcpnav/build/libcpnav.so
    JAR=$R/build/cluster/cpnav-cluster-full.jar
    for f in "$LIB" "$JAR"; do
        [ -f "$f" ] || { echo "unit-ssh: no $f; run: make package" >&2; exit 1; }
    done
    unit "[ -f $D/libcpnav.so ] && [ -f $D/cpnav-cluster.jar ]" || {
        echo "unit-ssh: the add-on is not on the unit (or no connection); install it from the card first" >&2; exit 1; }
    drop() {
        echo "unit-ssh: $1; nothing changed" >&2
        unit "rm -f $D/libcpnav.so.new $D/cpnav-cluster.jar.new; mount -ur /mnt/app"
        exit 1
    }
    unit "mount -uw /mnt/app"
    copy() {
        want=$(shasum "$1" | cut -d' ' -f1)
        echo "unit-ssh: copying $2 ($want)"
        to_unit "cat > $D/$2.new" < "$1" || drop "copying $2 failed"
        got=$(unit "on -f rcc /usr/bin/sha1sum /net/mmx$D/$2.new" | cut -d' ' -f1)
        [ "$got" = "$want" ] || drop "the copy of $2 does not match ($got)"
    }
    copy "$LIB" libcpnav.so
    copy "$JAR" cpnav-cluster.jar
    # both are good; the running programs keep the old files. The library's mark of failed
    # connections and the jar's count of failed starts belong to the old build
    unit "chmod 755 $D/libcpnav.so.new && mv -f $D/libcpnav.so.new $D/libcpnav.so && mv -f $D/cpnav-cluster.jar.new $D/cpnav-cluster.jar; r=\$?; mount -ur /mnt/app; rm -f /dev/shmem/cpnav.hook-unproven; echo 0 > /mnt/ota/cpnav/hmi_starts; ls -l $D; exit \$r" ||
        { echo "unit-ssh: replacing the files failed; see the list above" >&2; exit 1; }
    echo "unit-ssh: both installed and checked. Restart the unit: hold the power button about 10 seconds."
    exit 0
fi
if [ "$1" = logs ]; then
    OUT=$(cd "$(dirname "$0")/.." && pwd)/build/logs/$(date +%Y%m%d-%H%M%S)
    mkdir -p "$OUT"
    # name|command on the unit (absolute paths: a command over SSH does not read .profile)
    while IFS='|' read -r name cmd; do
        printf '%s ... ' "$name"
        if unit "$cmd" > "$OUT/$name" 2>&1; then echo ok; else echo "failed (kept what came back)"; fi
    done <<'LIST'
cluster.log|cat /tmp/VCAndroidAuto.log
lsd-decision.txt|cat /mnt/ota/cpnav/lsd.log
hmi-starts.txt|cat /mnt/ota/cpnav/hmi_starts
fast-start.txt|cat /mnt/ota/cpnav/fast_start
pps-cpnav-rg.txt|cat /ramdisk/pps/cpnav/rg
shmem-logs.txt|for f in /dev/shmem/*.log; do echo "=== $f"; cat $f; done
installed-files.txt|ls -l /mnt/app/eso/bin/apps/mm-ipod /mnt/app/cpnav /mnt/ota/cpnav
rcc-now.txt|on -f rcc /usr/bin/date
mmx-sloginfo.txt|/bin/sloginfo
mmx-pidin-info.txt|/bin/pidin info
mmx-pidin-times.txt|/bin/pidin times
mmx-pidin.txt|/bin/pidin
mmx-tmp-list.txt|/bin/ls -l /tmp /dev/shmem /ramdisk/pps
rcc-sloginfo.txt|on -f rcc /bin/sloginfo
rcc-pidin-info.txt|on -f rcc /bin/pidin info
rcc-pidin-times.txt|on -f rcc /bin/pidin times
rcc-pidin.txt|on -f rcc /bin/pidin
LIST
    echo "unit-ssh: logs in $OUT"
    exit 0
fi
shift
exec ssh -i "$KEY" -o IdentitiesOnly=yes \
    -o HostKeyAlgorithms=+ssh-rsa -o PubkeyAcceptedAlgorithms=+ssh-rsa -o WarnWeakCrypto=no \
    -o UserKnownHostsFile="$HOME/.ssh/known_hosts_mib2" -o ConnectTimeout=10 \
    root@"$HOST" "$@"
