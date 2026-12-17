#!/bin/sh
# After variants/k3342.sh and fixups.sh: add the cpnav CarPlay route classes to
# the fork's sources and hook them in at four places. Every edit is checked; any
# edit that does not apply stops the build.
#
#   overlay.sh <sources dir> <overlay src dir>
set -eu
S=$1
O=$2
T=$S/de/vw/mib/asl/internal/androidauto/target
NH=$T/NavigationHandler.java
AAT=$T/AndroidAutoTarget.java
PG=$S/de/macsinspace/vcaa/PhoneGuiding.java

mkdir -p "$S/cpnav"
cp "$O"/cpnav/*.java "$S/cpnav/"

# NavigationHandler: split the turn handling so a CarPlay turn skips Android
# Auto's focus bookkeeping, and add route start/stop entry points.
perl -0777 -pi -e '
  s{(    public void handleNextTurnEvent\(String road, int turnSide, int event, int turnAngle, int turnNumber\) \{\n)(        this\.road = road == null.*?\n        \}\n)(\n        // A new route after the dial was handed back)}{    /** cpnav: a CarPlay turn; like handleNextTurnEvent without Android Auto\x27s focus bookkeeping. */
    public void carPlayTurn(String road, int turnSide, int event, int turnAngle, int turnNumber) {
        applyTurn(road, turnSide, event, turnAngle, turnNumber);
    }

    /**
     * cpnav: a CarPlay route started. CarPlayRoute sets its guiding flag first. The
     * cluster functions are woken even if the reset fails, so they see the flag.
     */
    public void phoneRouteStarted() {
        try {
            navStarted();
        } catch (Throwable t) {
            MIBLogger.getInstance().error("cpnav: route start reset failed: " + t);
        }
        wakeCockpitFunctions();
    }

    /**
     * cpnav: the CarPlay route ended. CarPlayRoute calls clearBeforeNativeFocus()
     * while its flag is still on, then clears the flag, then calls this.
     */
    public void phoneRouteStopped() {
        try {
            navStopped();
        } catch (Throwable t) {
            MIBLogger.getInstance().error("cpnav: route stop reset failed: " + t);
        }
        wakeCockpitFunctions();
    }

    private void applyTurn(String road, int turnSide, int event, int turnAngle, int turnNumber) {
$2    }

$1        applyTurn(road, turnSide, event, turnAngle, turnNumber);
$3}s;
' "$NH"
grep -q "public void carPlayTurn(" "$NH" && grep -q "private void applyTurn(" "$NH" && \
  grep -q "public void phoneRouteStarted()" "$NH" && grep -q "public void phoneRouteStopped()" "$NH" || \
  { echo "overlay: NavigationHandler not patched" >&2; exit 1; }
[ "$(grep -c 'applyTurn(road, turnSide, event, turnAngle, turnNumber);' "$NH")" = 2 ] || \
  { echo "overlay: NavigationHandler applyTurn calls" >&2; exit 1; }

# PhoneGuiding: a CarPlay route counts as the phone guiding.
perl -0777 -pi -e '
  s{return focus != NATIVE && service\.isAndroidAutoRouteGuidanceActive\(\);}{return cpnav.CarPlayRoute.guiding() || (focus != NATIVE \&\& service.isAndroidAutoRouteGuidanceActive());};
  s{(\+ ", focus " \+ \(focus == NATIVE \? "car" : focus == PROJECTED \? "phone" : "not seen"\))}{$1\n                + ", carplay route " + cpnav.CarPlayRoute.guiding()};
' "$PG"
grep -q "return cpnav.CarPlayRoute.guiding() ||" "$PG" && grep -q '", carplay route "' "$PG" || \
  { echo "overlay: PhoneGuiding not patched" >&2; exit 1; }

# AndroidAutoTarget: the timer event, start and stop next to CarPlayNowPlaying. The
# track-text-only jar starts it too: its timer reports the HMI start to lsd.sh.
perl -0777 -pi -e '
  s{(public void gotEvent\(EventGeneric eventGeneric\) throws Exception \{\n)}{$1        if (eventGeneric.getReceiverEventId() == cpnav.CarPlayRoute.TIMER_EVENT) {\n            cpnav.CarPlayRoute.tick();\n            return;\n        }\n};
  s{(\n        CarPlayNowPlaying\.start\(this\);\n)}{$1        cpnav.CarPlayRoute.start(this, this.navigationHandler, !Variant.MUSIC_ONLY);\n};
  s{(\n        CarPlayNowPlaying\.stop\(\);\n)}{$1        cpnav.CarPlayRoute.stop();\n};
  s{(MIBLogger\.getInstance\(\)\.info\("VCAndroidAuto mod available \(MacsInSpace fork 0\.1\.5-beta7")}{$1 + " + cpnav CarPlay route"};
' "$AAT"
grep -q "cpnav.CarPlayRoute.tick();" "$AAT" && grep -q "cpnav.CarPlayRoute.start(this, this.navigationHandler, !Variant.MUSIC_ONLY);" "$AAT" && \
  grep -q "cpnav.CarPlayRoute.stop();" "$AAT" && grep -q '+ " + cpnav CarPlay route"' "$AAT" || \
  { echo "overlay: AndroidAutoTarget not patched" >&2; exit 1; }
echo "overlay: applied"
