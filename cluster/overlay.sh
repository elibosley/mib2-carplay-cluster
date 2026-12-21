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
    public void carPlayTurn(String road, String exit, cpnav.TurnMap.Turn t, cpnav.TurnMap.Turn then) {
        if (!exit.equals(signPost)) {
            signPost = exit;
            sentRoad = null;
        }
        turnAfter = then == null ? null : new NavTurn(then.side, then.event, then.angle, then.number);
        applyTurn(road, t.side, t.event, t.angle, t.number);
        if (t.event == cpnav.TurnMap.FOLLOW_ROAD) {
            nextTurn = null; // sendManeuver then draws "follow the road"
        }
    }

    /** cpnav: metres to the CarPlay turn, -1 while the iPhone has not sent them. */
    public void carPlayDistance(int distanceMeters) {
        if (distanceMeters >= 0) {
            handleUpdateNextTurnDistanceEvent(distanceMeters, -1);
            return;
        }
        sendManeuver(distanceMeters, -1);
        ASLNavBAPFactory.getNavBAPApi().updateBapDistanceToNextManeuver(-1, 0, false, 0);
    }

    /** cpnav: remaining distance or travel time changed (cpnav.Arrival has them). */
    public void carPlayDestinationChanged() {
        NavigationASLDataAdapter adapter = (NavigationASLDataAdapter) APIFactory.getAPIFactory().getNavigationService();
        adapter.datapoolValueChanged(749); // distance to destination
        adapter.datapoolValueChanged(750); // time to destination
    }

    /**
     * cpnav: the car\x27s own navigation took over; the flag is off already. The arrow and
     * distance lists are shared and may hold the car\x27s first turn, so they stay as they are.
     */
    public void carRouteTookOver() {
        nextTurn = null;
        turnAfter = null;
        signPost = "";
        road = "";
        sentRoad = null;
        maneuverDescriptorSender.reset();
        wakeCockpitFunctions();
    }

    /**
     * cpnav: a CarPlay route started. CarPlayRoute sets its guiding flag first. The
     * cluster functions are woken even if the reset fails, so they see the flag.
     */
    public void phoneRouteStarted() {
        turnAfter = null;
        signPost = "";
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
        turnAfter = null;
        signPost = "";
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
  # the turn\x27s own arrow at every distance, not only in the last 200 m
  s{(    private void sendManeuver\(int distanceMeters, int timeSeconds\) \{\n)}{$1        if (nextTurn != null && cpnav.CarPlayRoute.guiding()) {\n            sendNextManeuverDescriptor();\n            return;\n        }\n\n};
  # the exit on the signs next to the road, and the turn after the next one
  s{(    private NavTurn nextTurn;\n)}{$1    /** cpnav: the turn right after it, null for none, and the exit on the signs. */\n    private NavTurn turnAfter;\n    private String signPost = "";\n};
  s{updateBapTurnToInfo\(want, ""\)}{updateBapTurnToInfo(want, want.equals(this.road) ? signPost : "")};
  s{(maneuverDescriptorSender\.send\(nextTurn\.toManeuverDescriptor\(\))\);}{$1, turnAfter == null ? null : turnAfter.toManeuverDescriptor());};
' "$NH"
grep -q "public void carPlayTurn(" "$NH" && grep -q "private void applyTurn(" "$NH" && \
  grep -q "public void phoneRouteStarted()" "$NH" && grep -q "public void phoneRouteStopped()" "$NH" && \
  grep -q "public void carRouteTookOver()" "$NH" && grep -q "nextTurn != null && cpnav.CarPlayRoute.guiding()" "$NH" || \
  { echo "overlay: NavigationHandler not patched" >&2; exit 1; }
grep -q "private NavTurn turnAfter;" "$NH" && grep -q 'updateBapTurnToInfo(want, want.equals(this.road) ? signPost : "")' "$NH" && \
  grep -q "turnAfter == null ? null : turnAfter.toManeuverDescriptor()" "$NH" || \
  { echo "overlay: NavigationHandler exit and second turn not patched" >&2; exit 1; }
[ "$(grep -c 'applyTurn(road, turnSide, event, turnAngle, turnNumber);' "$NH")" = 1 ] && \
  [ "$(grep -c 'applyTurn(road, t.side, t.event, t.angle, t.number);' "$NH")" = 1 ] || \
  { echo "overlay: NavigationHandler applyTurn calls" >&2; exit 1; }

# ManeuverDescriptorSender: a second row for the turn after the next one. "Same as before"
# then means both rows.
perl -0777 -pi -e '
  s~    public void send\(BapManeuverDescriptor bapManeuverDescriptor\) \{\n        if \(lastManeuverDescriptor != null && ~    private String lastSecond = "null";

    public void send(BapManeuverDescriptor bapManeuverDescriptor) {
        send(bapManeuverDescriptor, null);
    }

    /** cpnav: second is the turn right after it, null for none. */
    public void send(BapManeuverDescriptor bapManeuverDescriptor, BapManeuverDescriptor second) {
        if (lastManeuverDescriptor != null && String.valueOf(second).equals(lastSecond) && ~;
  s~sendBapManeuverDescriptor\(new BapManeuverDescriptor\[\]\{bapManeuverDescriptor\}\);~lastSecond = String.valueOf(second);
        sendBapManeuverDescriptor(second == null ? new BapManeuverDescriptor[]{bapManeuverDescriptor}
                : new BapManeuverDescriptor[]{bapManeuverDescriptor, second});~;
' "$T/ManeuverDescriptorSender.java"
grep -q "send(bapManeuverDescriptor, null);" "$T/ManeuverDescriptorSender.java" && \
  grep -q "String.valueOf(second).equals(lastSecond)" "$T/ManeuverDescriptorSender.java" && \
  grep -q "new BapManeuverDescriptor\[\]{bapManeuverDescriptor, second}" "$T/ManeuverDescriptorSender.java" || \
  { echo "overlay: ManeuverDescriptorSender not patched" >&2; exit 1; }

# DistanceToNextManeuver (full jar only): the unit hides distances over 20 km (12.5 miles).
DN=$S/de/vw/mib/bap/mqbab2/navsd/functions/DistanceToNextManeuver.java
if [ -f "$DN" ]; then
    perl -0777 -pi -e '
      s{bl2 && (distanceToNextManeuver_Status\.distanceToNextManeuver\.distance <= (?:125|200))}{bl2 && (cpnav.CarPlayRoute.guiding() || $1)}g;
' "$DN"
    [ "$(grep -o 'cpnav.CarPlayRoute.guiding() || distanceToNextManeuver_Status' "$DN" | wc -l)" -eq 2 ] || \
      { echo "overlay: DistanceToNextManeuver not patched" >&2; exit 1; }
fi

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
