#!/bin/sh
# Copy the MU1427 firmware files the build and tests need from the M.I.B. backup into
# firmware/ (git-ignored), check them, and convert lsd.jxe to lsd.jar if it is missing.
#
# usage: tools/import-firmware.sh <backup dir> [firmware dir]
#   backup dir: backup/MU1427-MHI2_ER_VWG11_K3342_1-AW7-MON04.11.1600063401 on the M.I.B. card
set -eu
B=${1:?usage: import-firmware.sh <backup dir> [firmware dir]}
R=$(cd "$(dirname "$0")/.." && pwd)
FW=${2:-$R/firmware}
A=$B/advanced/MU1427-appimg
mkdir -p "$FW/bin"
want() { # file, sha1, destination
    s=$(shasum "$1" | cut -d' ' -f1)
    [ "$s" = "$2" ] || { echo "import-firmware: $1 has sha1 $s, expected $2 (not MU1427?)" >&2; exit 1; }
    cp "$1" "$3"
    chmod u+rw "$3"
}
want "$B/MU1427-lsd.jxe" 2ffe011a047784df762fb5999b2dec8eb33ed6c5 "$FW/lsd.jxe"
want "$A/eso/hmi/lsd/lsd.sh" 079c8a3fe53096df6eeb0f3b7ca753d1b21d8c3a "$FW/lsd.sh.stock"
want "$A/armle/usr/sbin/mm-ipod" 04d4c2884e2aa294d38c216f8b8ebe2526505f09 "$FW/bin/mm-ipod"
want "$A/armle/lib/dll/ipod-drvr-iap2.so" 50b85c875c2b7d97dad8bbeba075c15e42f49e50 "$FW/bin/ipod-drvr-iap2.so"
echo "import-firmware: lsd.jxe, lsd.sh, mm-ipod and ipod-drvr-iap2.so copied to $FW"
if [ ! -f "$FW/lsd.jar" ]; then
    J=$R/third_party/jxe2jar
    [ -f "$J/src/jxe2jar.py" ] || git -C "$R" submodule update --init third_party/jxe2jar
    echo "import-firmware: converting lsd.jxe to lsd.jar (takes a few minutes)"
    # -s, not -I: jxe2jar imports its own modules from its folder; the input is in another one
    docker run --rm --network none -v "$J:/t:ro" -v "$FW:/w" "${IMAGE:-mibdev}" \
        python3 -s /t/src/jxe2jar.py /w/lsd.jxe /w/lsd.jar
fi
ls -l "$FW" "$FW/bin"
