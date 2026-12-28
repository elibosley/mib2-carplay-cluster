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
want "$A/eso/hmi/lsd/res/configurationmanager.res" 86f8bf8648e1274a06c65cf7f8f7e84427feffe8 "$FW/configurationmanager.res"
want "$A/eso/hmi/lsd/res/widgetfactory.res" 7dd3597d26bfbc6bc1b040e8178dabffb56caad3 "$FW/widgetfactory.res"
want "$A/eso/hmi/lsd/Resources/skin1/viewhandler.zip" b57760b7ac1320febecbde7fa7427a9daac49120 "$FW/viewhandler.zip"
want "$A/armle/usr/sbin/mm-ipod" 04d4c2884e2aa294d38c216f8b8ebe2526505f09 "$FW/bin/mm-ipod"
want "$A/armle/lib/dll/ipod-drvr-iap2.so" 50b85c875c2b7d97dad8bbeba075c15e42f49e50 "$FW/bin/ipod-drvr-iap2.so"
want "$A/armle/lib/dll/ipod-transport-usbdevice.so" 191bfd4e15bbd067e08965ff0edb0d301159c3ea "$FW/bin/ipod-transport-usbdevice.so"
# the skin's images and fonts, for the desk screenshots of the wireless checks only (make -C wireless shots); VW's, never committed
K=$A/eso/hmi/lsd/Resources/skin1
mkdir -p "$FW/skin/Fonts"
want "$K/images.mcf" 6d8ad2ae5573730c6a1a69f2ce29d7fe83fe9a67 "$FW/skin/images.mcf"
want "$K/images.res" 65edaab15ae7c1778d420986e68db0276c2d4964 "$FW/skin/images.res"
for f in "$K"/Fonts/*.ttf; do cp "$f" "$FW/skin/Fonts/" && chmod u+rw "$FW/skin/Fonts/${f##*/}"; done
# /etc/mm/iap2.cfg is in the MMX flash image, as plain text at a fixed place in this build
python3 -I -c 'import sys
f = open(sys.argv[1], "rb"); f.seek(0x362ce80); open(sys.argv[2], "wb").write(f.read(5905))' \
    "$B/MU1427-MMX_fs0.bin" "$FW/iap2.cfg.new"
want "$FW/iap2.cfg.new" c02a85a133c04a1e7ad48c9e3830b9364fa28933 "$FW/iap2.cfg"
rm -f "$FW/iap2.cfg.new"
echo "import-firmware: lsd.jxe, lsd.sh, the HMI start-up list, mm-ipod, the iAP2 driver, transport and settings, the skin's images and fonts copied to $FW"
J=$R/third_party/jxe2jar
[ -f "$J/src/jxe2jar.py" ] || git -C "$R" submodule update --init third_party/jxe2jar
if [ ! -f "$FW/lsd.jar" ]; then
    echo "import-firmware: converting lsd.jxe to lsd.jar (takes a few minutes)"
    # -s, not -I: jxe2jar imports its own modules from its folder; the input is in another one
    docker run --rm --network none -v "$J:/t:ro" -v "$FW:/w" "${IMAGE:-mibdev}" \
        python3 -s /t/src/jxe2jar.py /w/lsd.jxe /w/lsd.jar
fi
# the App-Connect settings view, for the check of the settings page (wireless/): two of the views in viewhandler.zip
docker run --rm --network none -v "$J:/t:ro" -v "$FW:/w" "${IMAGE:-mibdev}" sh -ec '
    mkdir /tmp/v; cd /tmp/v; mkdir c
    python3 -I -c "import zipfile; z = zipfile.ZipFile(\"/w/viewhandler.zip\"); [z.extract(n) for n in (\"Ssm_5458.jxe\", \"CommonClasses.jxe\")]"
    for n in Ssm_5458 CommonClasses; do python3 -s /t/src/jxe2jar.py /tmp/v/$n.jxe /tmp/v/$n.jar > /dev/null; (cd c; jar xf ../$n.jar); done
    rm -rf c/META-INF; jar cf /w/setupview.jar -C c generated'
# the MENU screen in its two forms (grid and flow), for the check of the new home screen (docs/look.md)
docker run --rm --network none -v "$J:/t:ro" -v "$FW:/w" "${IMAGE:-mibdev}" sh -ec '
    mkdir /tmp/v; cd /tmp/v; mkdir c
    python3 -I -c "import zipfile; z = zipfile.ZipFile(\"/w/viewhandler.zip\"); [z.extract(n) for n in (\"Sgm.jxe\", \"Fd.jxe\")]"
    for n in Sgm Fd; do python3 -s /t/src/jxe2jar.py /tmp/v/$n.jxe /tmp/v/$n.jar > /dev/null; (cd c; jar xf ../$n.jar); done
    rm -rf c/META-INF; jar cf /w/homeview.jar -C c generated'
rm -f "$FW/viewhandler.zip"
ls -l "$FW" "$FW/bin"
