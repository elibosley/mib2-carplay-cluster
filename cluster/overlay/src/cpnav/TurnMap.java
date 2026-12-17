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
    public static final int EV_FERRY_BOAT = 16;
    public static final int EV_DESTINATION = 19;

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

    /**
     * @param type iAP2 maneuver type
     * @param leftHandTraffic true where cars drive on the left (Ireland, UK)
     */
    public static Turn map(int type, boolean leftHandTraffic) {
        int near = leftHandTraffic ? SIDE_LEFT : SIDE_RIGHT; // the kerb side: exits, roundabout direction
        int far = leftHandTraffic ? SIDE_RIGHT : SIDE_LEFT;  // U-turns go across the traffic
        if (type >= 28 && type <= 46) {
            // RoundaboutExit1..19: exit number = type - 27, no angle
            return new Turn(near, EV_ROUNDABOUT_ENTER_AND_EXIT, 0, type - 27);
        }
        switch (type) {
            case 1: case 20: return new Turn(SIDE_LEFT, EV_TURN, 0, 0);       // LeftTurn, LeftTurnAtEnd
            case 2: case 21: return new Turn(SIDE_RIGHT, EV_TURN, 0, 0);      // RightTurn, RightTurnAtEnd
            case 3: case 5: case 51: return new Turn(SIDE_UNSPECIFIED, EV_STRAIGHT, 0, 0); // Straight, FollowRoad, ChangeHighway
            case 4: case 18: case 19: case 26: return new Turn(far, EV_U_TURN, 0, 0);    // U-turns
            case 6: return new Turn(near, EV_ROUNDABOUT_ENTER, 0, 0);          // EnterRoundabout
            case 7: return new Turn(near, EV_ROUNDABOUT_EXIT, 0, 0);           // ExitRoundabout
            case 8: return new Turn(near, EV_OFF_RAMP, 0, 0);                  // OffRamp: exits are on the kerb side
            case 9: return new Turn(SIDE_UNSPECIFIED, EV_ON_RAMP, 0, 0);       // OnRamp
            case 10: case 12: case 27: return new Turn(SIDE_UNSPECIFIED, EV_DESTINATION, 0, 0); // arrive
            case 11: return new Turn(SIDE_UNSPECIFIED, EV_DEPART, 0, 0);       // StartRoute
            case 13: case 49: case 52: return new Turn(SIDE_LEFT, EV_SLIGHT_TURN, 0, 0);  // KeepLeft, SlightLeft, ChangeHighwayLeft
            case 14: case 50: case 53: return new Turn(SIDE_RIGHT, EV_SLIGHT_TURN, 0, 0); // KeepRight, SlightRight, ChangeHighwayRight
            case 15: case 16: case 17: return new Turn(SIDE_UNSPECIFIED, EV_FERRY_BOAT, 0, 0); // ferries
            case 22: return new Turn(SIDE_LEFT, EV_OFF_RAMP, 0, 0);            // HighwayOffRampLeft
            case 23: return new Turn(SIDE_RIGHT, EV_OFF_RAMP, 0, 0);           // HighwayOffRampRight
            case 24: return new Turn(SIDE_LEFT, EV_DESTINATION, 0, 0);         // ArriveAtDestinationLeft
            case 25: return new Turn(SIDE_RIGHT, EV_DESTINATION, 0, 0);        // ArriveAtDestinationRight
            case 47: return new Turn(SIDE_LEFT, EV_SHARP_TURN, 0, 0);          // SharpLeftTurn
            case 48: return new Turn(SIDE_RIGHT, EV_SHARP_TURN, 0, 0);         // SharpRightTurn
            default: return new Turn(SIDE_UNSPECIFIED, EV_UNKNOWN, 0, 0);      // 0 NoTurn, unknown types
        }
    }
}
