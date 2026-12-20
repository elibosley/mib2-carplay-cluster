#!/bin/sh
# btreal.sh <library> <mode> [textflip|old]: one level of a hook library inside the unit's real
# btstack (btreal.c). Runs in mibdev: firmware at /fw, the libraries at /hook, btreal at /out.
mkdir -p /ramdisk/wlcp /mnt/ota/wlcp/logs /mnt/persist/wlcp
timeout 120 qemu-arm /out/btreal /fw/btstack "$@"; rc=$?
echo "--- the library's log"
cat /ramdisk/wlcp/bthook.log /mnt/ota/wlcp/logs/bthook.log 2>/dev/null
exit $rc
