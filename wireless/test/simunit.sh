# A simulated unit in a container, for sim.sh and mac.sh: /net/mmx and /net/rcc as on the unit, with the
# unit's real btstack file, the cluster jar in place, and stand-ins for on, mount and pidin.
# $1: the shell that plays /bin/ksh.
U=/net/mmx
mkdir -p $U/mnt/app/eso/bin/apps $U/mnt/app/cpnav $U/mnt/ota/cpnav $U/mnt/persist $U/ramdisk $U/ifs /net/rcc/usr/bin /ifs /mnt
for d in app ota persist; do ln -s $U/mnt/$d /mnt/$d; done
ln -s $U/ramdisk /ramdisk
echo jxe > $U/ifs/lsd.jxe; echo jxe > /ifs/lsd.jxe
ln -s /usr/bin/sha1sum /net/rcc/usr/bin/sha1sum
printf '#!/bin/sh\n[ "$1" = -f ] && shift 2\ncase "$1" in mount) echo "$*" >> /tmp/mounts; exit 0 ;; esac\nexec "$@"\n' > /usr/bin/on
printf '#!/bin/sh\necho "$*" >> /tmp/mounts\n' > /usr/local/bin/mount
cp /usr/local/bin/mount /usr/bin/mount 2>/dev/null
printf '#!/bin/sh\nexit 0\n' > /usr/bin/pidin
chmod +x /usr/bin/on /usr/bin/mount /usr/bin/pidin
X=$(readlink -f "$(command -v $1)") && [ -x "$X" ] || { echo "no shell $1"; exit 99; }
ln -sf $X /bin/ksh
BT=$U/mnt/app/eso/bin/apps/btstack
JAR=$U/mnt/app/cpnav/cpnav-cluster.jar
P=$U/mnt/persist/wlcp
L=$U/mnt/ota/wlcp/logs
FACTORY=44468c5d799c37b1bacb7f6ff62ded98e06d4943
cp /fw/btstack $BT; chmod 755 $BT
# the skins' font folders as on MU1427 (skin0 has only Default.ttf)
for k in 0 1 2 4; do mkdir -p $U/mnt/app/eso/hmi/lsd/Resources/skin$k/Fonts; echo vw > $U/mnt/app/eso/hmi/lsd/Resources/skin$k/Fonts/Default.ttf; done
cp /pkg/cpnav-cluster-cable.jar $JAR; echo gate > $U/mnt/app/cpnav/gate.sh; echo 2 > $U/mnt/ota/cpnav/hmi_starts
