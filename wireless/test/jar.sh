#!/bin/sh
# cpnav-cluster-wireless.jar: the four sets of classes, which must not share a single name.
set -e
C=/tmp/classes O=/out/cpnav-cluster-wireless.jar
mkdir -p $C
javac -nowarn -Xlint:-options -source 1.2 -target 1.2 -bootclasspath /fw/lsd.jar -cp /gauge.jar -d $C /route/WirelessRoute.java
for f in $(cd $C && find . -name '*.class'); do
    [ "$(od -An -j6 -N2 -tu1 $C/$f | tr -d ' ')" = 046 ] || { echo "$f is not Java 1.2"; exit 1; }
done
if (cd $C && javap -c -p $(find . -name '*.class')) | grep -E "java/lang/StringBuilder|String\.split|java/util/regex|java/lang/Integer.valueOf:\(I\)"; then
    echo "WirelessRoute uses classes the unit lacks"; exit 1
fi
python3 -I - $C $O /gauge.jar /out/hmi/pmcp-wl.jar /out/ui/pmcp-ui.jar <<'P'
import os, sys, zipfile
classes, out, jars = sys.argv[1], sys.argv[2], sys.argv[3:]
have = {}
def add(name, data, where):
    if name in have: sys.exit('%s is in %s and in %s' % (name, have[name][1], where))
    have[name] = (data, where)
for j in jars:
    z = zipfile.ZipFile(j)
    for n in z.namelist():
        if n.endswith('.class'): add(n, z.read(n), j)
for d, _, fs in os.walk(classes):
    for f in fs:
        p = os.path.join(d, f); add(os.path.relpath(p, classes), open(p, 'rb').read(), 'WirelessRoute')
with zipfile.ZipFile(out, 'w', zipfile.ZIP_DEFLATED) as z:
    for n in sorted(have): z.writestr(zipfile.ZipInfo(n, (2026, 12, 18, 12, 0, 0)), have[n][0], zipfile.ZIP_DEFLATED)
P
rm -rf /out/jartest && mkdir -p /out/jartest
javac -nowarn -Xlint:-options -source 8 -target 8 -cp $O:/fw/lsd.jar -d /out/jartest /test/JarCheck.java /test/SettingsCheck.java /test/ButtonsCheck.java /test/DoomCheck.java /test/LookCheck.java /test/CarStateCheck.java /test/HomeCheck.java /test/CarDataCheck.java /test/CarReplay.java /test/DeskShot.java /test/DeskTouch.java
echo "combined jar: $(python3 -I -c 'import sys, zipfile; print(len(zipfile.ZipFile(sys.argv[1]).namelist()))' $O) classes"
