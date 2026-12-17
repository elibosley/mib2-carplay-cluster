#!/bin/sh
# After variants/k3342.sh: adapt the fork's sources to an lsd.jar converted with
# luka-dev/jxe2jar, which keeps what the older converter dropped:
#  - nested classes are real nested classes (Outer.Inner in source; the class
#    file still names Outer$Inner, so the compiled jar is the same);
#  - throws clauses: declare exactly what the stock K3342 methods declare.
set -eu
S=$1
MD=$S/de/vw/mib/bap/mqbab2/navsd/functions/ManeuverDescriptor.java
[ -f "$MD" ] && perl -pi -e 's/ManeuverDescriptor_Status\$Maneuver_1/ManeuverDescriptor_Status.Maneuver_1/g' "$MD"
AAT=$S/de/vw/mib/asl/internal/androidauto/target/AndroidAutoTarget.java
perl -0777 -pi -e '
  s/(public AndroidAutoTarget\(GenericEvents genericEvents, int n, String string\)) \{/$1 throws Exception {/;
  s/(public AndroidAutoTarget\(GenericEvents genericEvents, String string\)) \{/$1 throws Exception {/;
  s/(public AndroidAutoTarget\(GenericEvents genericEvents, int n\)) \{/$1 throws Exception {/;
  s/(public void gotEvent\(EventGeneric eventGeneric\)) \{/$1 throws Exception {/;
  s/(public void startup\(\)) \{/$1 throws de.vw.mib.genericevents.GenericEventException, org.osgi.framework.InvalidSyntaxException {/;
' "$AAT"
n=$(grep -c "throws Exception {" "$AAT"); [ "$n" -ge 4 ] || { echo "fixups: throws not applied ($n)" >&2; exit 1; }
grep -q "public void startup() throws" "$AAT" || { echo "fixups: startup throws missing" >&2; exit 1; }
if [ -f "$MD" ] && grep -q 'ManeuverDescriptor_Status\$Maneuver_1' "$MD"; then echo "fixups: nested name left" >&2; exit 1; fi
# ASL listener ids: the fork's values came from a converter that scrambled int
# constants (2910004 = 0x002C6734 became 0x3467....). These are the values in
# this unit's own stock classes (MU1427, K3342), read from its lsd.jxe with
# luka-dev/jxe2jar (round-trip tested). Checked afterwards by arrays.py/consts.sh.
CSI=$S/de/vw/mib/bap/mqbab2/audiosd/functions/CurrentStationInfo.java
perl -pi -e 's/\b533079040\b/2410015/; s/\b516301824\b/2410014/; s/\{ (?:879176704|1114057728) \}/{ 2910004 }/; s/-1995243392\b/-2147478647/' "$CSI"
N=$S/de/vw/mib/bap/mqbab2/navsd/functions
if [ -d "$N" ]; then
    perl -pi -e 's/\b(?:1920216832|895953920)\b/3110002/g' "$N/InfoStates.java" "$N/RGStatus.java"
    perl -pi -e 's/\b1109328000\b/-2147475646/' "$N/InfoStates.java"
    grep -q "{3110002}\|{ 3110002 }" "$N/InfoStates.java" && grep -q "3110002" "$N/RGStatus.java" || { echo "fixups: AA flag id" >&2; exit 1; }
    grep -q "\-2147475646" "$N/InfoStates.java" || { echo "fixups: CarPlay id" >&2; exit 1; }
fi
for v in 2410015 2410014 2910004 -2147478647; do grep -q -- "$v" "$CSI" || { echo "fixups: $v not set" >&2; exit 1; }; done
if grep -n -E "533079040|516301824|879176704|1114057728|1995243392|1920216832|895953920|1109328000" "$CSI" ${N:+$N/*.java} 2>/dev/null; then echo "fixups: scrambled id left" >&2; exit 1; fi
echo "fixups: applied"
