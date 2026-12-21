#!/bin/bash
# The settings page (wireless/port/ui.py): built against the unit's classes like the menu package, then the project's own tests.
# /ui the ported sources, /dl the fetched ones, /out/ui the result (pmcp-ui.jar)
set -euo pipefail
W=/out/ui; J=/fw/lsd.jar; A=/dl/aid; CP=$(echo /dl/asm/asm-9.7.jar /dl/asm/asm-tree-9.7.jar /dl/asm/asm-analysis-9.7.jar | tr ' ' :)
V=de/vw/mib/view/internal/AbstractViewHandler.class
rm -rf $W; mkdir -p $W/{stock,helpers,tools,patched,tests,alone/$(dirname $V)}
python3 -I -c 'import sys, zipfile; zipfile.ZipFile(sys.argv[1]).extract(sys.argv[2], sys.argv[3])' $J $V $W/stock
javac --release 8 -g:none -Xlint:-options -nowarn -cp $J -d $W/helpers $(find /ui/src -name '*.java')
javac -g:none -nowarn -cp $CP -d $W/tools $A/buildtools/{Guard,RefCheck}.java $A/navactiveignore/patcher/Verify.java /ui/patcher/*.java
T=$W/tools:$CP
java -cp $T PatchMenuHook $W/stock $W/helpers $W/patched | tail -1
java -cp $T TestMenuHookPatch $W/stock $W/patched
python3 -I - $W/patched $W/pmcp-ui.jar <<'P'
import os, sys, zipfile
root = sys.argv[1]; names = sorted(os.path.relpath(os.path.join(d, f), root) for d, _, fs in os.walk(root) for f in fs)
with zipfile.ZipFile(sys.argv[2], 'w', zipfile.ZIP_DEFLATED) as z:
    for n in names:
        b = open(os.path.join(root, n), 'rb').read()
        if b[:8] != b'\xca\xfe\xba\xbe\x00\x00\x00\x2e': sys.exit(n + ' is not Java 1.2')
        z.writestr(zipfile.ZipInfo(n, (2026, 12, 18, 12, 0, 0)), b, zipfile.ZIP_DEFLATED)
P
java -cp $T RefCheck $J $W/pmcp-ui.jar
java -cp $T Verify $W/patched $J $(find $W/patched -name '*.class' | sort) > $W/verify.txt || { grep FAIL $W/verify.txt; exit 1; }
javac -g -nowarn -cp $W/pmcp-ui.jar:$J:$CP -d $W/tests /ui/test/com/pmcp/ui/*.java /ui/test/com/wlcp/hmi/*.java
java -Xverify:all -cp $W/tests:$W/pmcp-ui.jar:$J:$CP com.pmcp.ui.TestUi
# the patched class without the page's classes: the unit's own view must go through its whole life
cp $W/patched/$V $W/alone/$V
java -Xverify:all -cp $W/tests:$W/alone:$J:$CP com.pmcp.ui.TestNoHelper
echo UI_BUILD_OK
