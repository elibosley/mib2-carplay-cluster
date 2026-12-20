package cpnav;

/**
 * iAP2 RouteGuidanceManeuverType (0x5202 parameter 3) to the Android Auto turn
 * event that the cluster code (NavigationHandler / NavTurn) already draws.
 *
 * The numbers below are org.dsi.ifc.androidauto2.Constants' values on MU1427.
 * The build checks them against the stock class in the unit's lsd.jar
 * (test/cpnav/ConstantsCheck.java); the jar's own copy of Constants (from the
 * fork) cannot be trusted for that. They are repeated here so the host tests
 * need no unit classes.
 *
 * Driving side matters for U-turns, plain off-ramps and roundabouts: NavTurn
 * draws a clockwise roundabout (Ireland, UK) for side LEFT and mirrors the exit.
 *
 * Where the iPhone sends the exit angle, it decides: a roundabout then shows the real
 * direction out, not exits spread evenly. What the angle means, and the limits between a
 * slight, a normal and a sharp turn, are from MHI2-Carplay-Maps
 * (github.com/tomasz-twardzicki/MHI2-Carplay-Maps) and mib2q-carplay-rgi
 * (github.com/luka-dev/mib2q-carplay-rgi), which both run in cars.
 */
public final class TurnMap {
    public static final int SIDE_LEFT = 1;
    public static final int SIDE_RIGHT = 2;
    public static final int SIDE_UNSPECIFIED = 3;

    public static final int EV_UNKNOWN = 0;
    public static final int EV_DEPART = 1;
    public static final int EV_SLIGHT_TURN = 3;
    public static final int EV_TURN = 4;
    public static final int EV_SHARP_TURN = 5;
    public static final int EV_U_TURN = 6;
    public static final int EV_ON_RAMP = 7;
    public static final int EV_OFF_RAMP = 8;
    public static final int EV_ROUNDABOUT_ENTER = 11;
    public static final int EV_ROUNDABOUT_EXIT = 12;
    public static final int EV_ROUNDABOUT_ENTER_AND_EXIT = 13;
    public static final int EV_STRAIGHT = 14;
    public static final int EV_DESTINATION = 19;
    /** Not an Android Auto event: NavigationHandler.carPlayTurn draws "follow the road". */
    public static final int FOLLOW_ROAD = 100;

    /** Result of map(): the four arguments of handleNextTurnEvent after the road. */
    public static final class Turn {
        public final int side;
        public final int event;
        public final int angle;
        public final int number;

        Turn(int side, int event, int angle, int number) {
            this.side = side;
            this.event = event;
            this.angle = angle;
            this.number = number;
        }

        public boolean equals(Object o) {
            if (!(o instanceof Turn)) {
                return false;
            }
            Turn t = (Turn) o;
            return t.side == this.side && t.event == this.event && t.angle == this.angle && t.number == this.number;
        }

        public int hashCode() {
            return ((this.side * 31 + this.event) * 31 + this.angle) * 31 + this.number;
        }

        public String toString() {
            return "event " + this.event + " side " + this.side + " angle " + this.angle + " exit " + this.number;
        }
    }

    private TurnMap() {
    }

    /** No arrow at all: the next turn is not known. */
    public static Turn none() {
        return new Turn(SIDE_UNSPECIFIED, EV_UNKNOWN, 0, 0);
    }

    /**
     * @param type iAP2 maneuver type
     * @param leftHandTraffic true where cars drive on the left (Ireland, UK)
     * @param angle the iPhone's exit angle: 0 straight on, 90 right, -90 left, +-180 back;
     *              anything outside -180..180 if it sent none
     */
    public static Turn map(int type, boolean leftHandTraffic, int angle) {
        int near = leftHandTraffic ? SIDE_LEFT : SIDE_RIGHT; // the kerb side: exits, roundabout direction
        int far = leftHandTraffic ? SIDE_RIGHT : SIDE_LEFT;  // U-turns go across the traffic
        boolean angled = angle >= -180 && angle <= 180;
        // the side the angle points to; straight on and straight back point to neither
        int pointed = !angled || angle == 0 || angle == 180 || angle == -180 ? SIDE_UNSPECIFIED
                : angle < 0 ? SIDE_LEFT : SIDE_RIGHT;
        if (type >= 28 && type <= 46) {
            // RoundaboutExit1..19: exit number = type - 27
            return new Turn(near, EV_ROUNDABOUT_ENTER_AND_EXIT, angled ? aroundBy(angle, leftHandTraffic) : 0, type - 27);
        }
        switch (type) {
            case 0: case 5: case 15: case 17: return new Turn(SIDE_UNSPECIFIED, FOLLOW_ROAD, 0, 0); // NoTurn, FollowRoad, Enter/ChangeFerry
            case 1: return new Turn(SIDE_LEFT, EV_TURN, 0, 0);                 // LeftTurn
            case 2: return new Turn(SIDE_RIGHT, EV_TURN, 0, 0);                // RightTurn
            case 20: return pointed == SIDE_LEFT ? bend(angle, false) : new Turn(SIDE_LEFT, EV_TURN, 0, 0);    // LeftTurnAtEnd
            case 21: return pointed == SIDE_RIGHT ? bend(angle, false) : new Turn(SIDE_RIGHT, EV_TURN, 0, 0);  // RightTurnAtEnd
            case 3: return new Turn(SIDE_UNSPECIFIED, EV_STRAIGHT, 0, 0);      // Straight
            case 4: case 18: case 26: return new Turn(pointed == SIDE_UNSPECIFIED ? far : pointed, EV_U_TURN, 0, 0); // U-turns
            case 19: return new Turn(near, EV_ROUNDABOUT_ENTER_AND_EXIT, 360, 0); // UTurnAtRoundabout
            case 6: return new Turn(near, EV_ROUNDABOUT_ENTER, 0, 0);          // EnterRoundabout
            case 7: return new Turn(near, EV_ROUNDABOUT_EXIT, 0, 0);           // ExitRoundabout
            case 8: return new Turn(pointed == SIDE_UNSPECIFIED ? near : pointed, EV_OFF_RAMP, 0, 0); // OffRamp: usually the kerb side
            case 9: return pointed == SIDE_UNSPECIFIED ? new Turn(SIDE_UNSPECIFIED, EV_ON_RAMP, 0, 0)
                    : new Turn(pointed, EV_SLIGHT_TURN, 0, 0);                 // OnRamp
            case 10: case 12: case 27: return new Turn(SIDE_UNSPECIFIED, EV_DESTINATION, 0, 0); // arrive
            case 11: return angled ? bend(angle, true) : new Turn(SIDE_UNSPECIFIED, EV_DEPART, 0, 0);   // StartRoute
            case 16: return angled ? bend(angle, true) : none();               // ExitFerry
            case 51: return angled ? bend(angle, true) : new Turn(SIDE_UNSPECIFIED, EV_STRAIGHT, 0, 0); // ChangeHighway
            case 13: case 49: case 52: return new Turn(SIDE_LEFT, EV_SLIGHT_TURN, 0, 0);  // KeepLeft, SlightLeft, ChangeHighwayLeft
            case 14: case 50: case 53: return new Turn(SIDE_RIGHT, EV_SLIGHT_TURN, 0, 0); // KeepRight, SlightRight, ChangeHighwayRight
            case 22: return new Turn(SIDE_LEFT, EV_OFF_RAMP, 0, 0);            // HighwayOffRampLeft
            case 23: return new Turn(SIDE_RIGHT, EV_OFF_RAMP, 0, 0);           // HighwayOffRampRight
            case 24: return new Turn(SIDE_LEFT, EV_DESTINATION, 0, 0);         // ArriveAtDestinationLeft
            case 25: return new Turn(SIDE_RIGHT, EV_DESTINATION, 0, 0);        // ArriveAtDestinationRight
            case 47: return new Turn(SIDE_LEFT, EV_SHARP_TURN, 0, 0);          // SharpLeftTurn
            case 48: return new Turn(SIDE_RIGHT, EV_SHARP_TURN, 0, 0);         // SharpRightTurn
            default: return none();                                            // types this table does not know
        }
    }

    /** A plain turn drawn as the angle has it. */
    private static Turn bend(int angle, boolean mayBeStraight) {
        int by = angle < 0 ? -angle : angle;
        if (mayBeStraight && by <= 22) {
            return new Turn(SIDE_UNSPECIFIED, EV_STRAIGHT, 0, 0);
        }
        return new Turn(angle < 0 ? SIDE_LEFT : SIDE_RIGHT,
                by <= 67 ? EV_SLIGHT_TURN : by <= 112 ? EV_TURN : EV_SHARP_TURN, 0, 0);
    }

    /**
     * NavTurn's roundabout angle, 1..360: how far round, from the entry in the direction of
     * travel. 180 is straight on and 360 all the way round; the first exit is the kerb side.
     */
    private static int aroundBy(int angle, boolean leftHandTraffic) {
        int by = leftHandTraffic ? 180 + angle : 180 - angle;
        return by == 0 ? 360 : by;
    }
}
