# SPDX-License-Identifier: GPL-3.0-or-later
# The release pack (wireless/packs): what wireless/unit.sh update does from the Mac, here on the unit. QNX ksh, no awk.
# 1. the wireless package beside the one in use, every file checked, then swapped (the old one kept as .old until the end)
# 2. the arrows (as tools/unit-ssh.sh push), the old files kept
# 3. wl.sh install from the new package, and level bridge again when that was the level (new libraries start at log)
# 4. this store's unit part. Any step that fails puts the earlier ones back
F=$PACK/files
A=/mnt/app/cpnav
say() { echo "release: $*"; }
sha() { if test -n "$OTA_SHA1"; then $OTA_SHA1 "$1"; else on -f rcc /usr/bin/sha1sum "/net/mmx$1"; fi 2>/dev/null | { read -r s _; echo "$s"; }; }
before=; test -r $PERSIST/BT_LEVEL && read -r before < $PERSIST/BT_LEVEL
test -n "$before" || { say "wireless CarPlay is not installed on this unit; install it from the Mac first"; exit 1; }

# 1.
test -f $F/wireless/SHA1SUMS || { say "no package in the pack"; exit 1; }
while read -r h f; do
    test "`sha $F/wireless/$f`" = "$h" || { say "$f does not match its SHA1SUMS line"; exit 1; }
done < $F/wireless/SHA1SUMS
rm -rf $CARD.new $CARD.old
mv $F/wireless $CARD.new || { say "the package could not be put beside the old one"; exit 1; }
test ! -d $CARD || mv $CARD $CARD.old || { say "the old package could not be moved aside"; exit 1; }
mv $CARD.new $CARD || { mv $CARD.old $CARD; say "the new package could not be put in place"; exit 1; }

back_package() { rm -rf $CARD; test ! -d $CARD.old || mv $CARD.old $CARD; test ! -d $CARD || /bin/ksh $CARD/wl.sh install; }

# 2.
if test -f $A/libcpnav.so && test -f $A/cpnav-cluster.jar; then
    mount -uw /mnt/app || { back_package; say "/mnt/app could not be made writable"; exit 1; }
    ok=yes
    for f in libcpnav.so cpnav-cluster.jar; do
        cp $A/$f $A/$f.old && cp $F/arrows/$f $A/$f.new && test "`sha $A/$f.new`" = "`sha $F/arrows/$f`" || ok=
    done
    if test -n "$ok"; then
        chmod 755 $A/libcpnav.so.new && mv -f $A/libcpnav.so.new $A/libcpnav.so && mv -f $A/cpnav-cluster.jar.new $A/cpnav-cluster.jar || ok=
    fi
    if test -z "$ok"; then
        for f in libcpnav.so cpnav-cluster.jar; do test ! -f $A/$f.old || mv -f $A/$f.old $A/$f; rm -f $A/$f.new; done
        mount -ur /mnt/app; back_package; say "the arrows did not copy; everything is as before"; exit 1
    fi
    mount -ur /mnt/app
    rm -f /dev/shmem/cpnav.hook-unproven; echo 0 > /mnt/ota/cpnav/hmi_starts
else
    say "the arrows are not on this unit (installed from a card); left out"
fi
back_arrows() {
    test -f $A/libcpnav.so.old || return 0
    mount -uw /mnt/app && { for f in libcpnav.so cpnav-cluster.jar; do mv -f $A/$f.old $A/$f; done; mount -ur /mnt/app; }
}

# 3.
if ! /bin/ksh $CARD/wl.sh install; then back_arrows; back_package; say "wl.sh install failed; the build before is back"; exit 1; fi
if test "$before" = bridge && ! /bin/ksh $CARD/wl.sh level bridge; then
    back_arrows; back_package; say "level bridge failed; the build before is back"; exit 1
fi

# 4. the running ota.sh keeps the file it has open; the new one is used from the next call on
mkdir -p $OTA/bin
cp $F/ota/wlcp-unpack $OTA/bin/wlcp-unpack.new && chmod 755 $OTA/bin/wlcp-unpack.new && mv -f $OTA/bin/wlcp-unpack.new $OTA/bin/wlcp-unpack
cp $F/ota/ota.sh $OTA/ota.sh.new && chmod 755 $OTA/ota.sh.new && mv -f $OTA/ota.sh.new $OTA/ota.sh
rm -rf $CARD.old
test ! -f $A/libcpnav.so.old || { mount -uw /mnt/app && for f in libcpnav.so cpnav-cluster.jar; do rm -f $A/$f.old; done; mount -ur /mnt/app; }
say "installed at level `cat $PERSIST/BT_LEVEL`; restart the unit to use it"
