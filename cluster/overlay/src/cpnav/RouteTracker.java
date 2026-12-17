package cpnav;

/**
 * Decides, from successive readings of the route guidance object, when a
 * CarPlay route starts and ends and which turn and distance the cluster
 * should show. No unit classes and no clock of its own: CarPlayRoute feeds it
 * a reading and the time every half second, and the host tests feed it
 * scripted readings.
 *
 * Rules (from DiPlay's car-tested CarPlay cluster code, see the spec notes):
 *  - a route runs while the iPhone reports state 1 or 3..6; states 0 and 2 end it;
 *  - each update is partial, so libcpnav keeps the last value of every field;
 *  - the iPhone briefly sends an empty maneuver list every few seconds and while
 *    rerouting: keep the last turn, and only hide it after EMPTY_HIDE_MS;
 *  - no new message for STALE_MS: the route is treated as over;
 *  - mm-ipod gone (iPhone unplugged): the route is over once no message came for
 *    GONE_GRACE_MS (libcpnav also publishes state 0 when mm-ipod exits normally);
 *  - the first reading after the HMI starts proves nothing about freshness: a route
 *    is only taken up once the object changes;
 *  - a route is not taken over while the car's own navigation is guiding.
 */
public final class RouteTracker {
    public static final long STALE_MS = 30000;
    public static final long EMPTY_HIDE_MS = 3000;
    /** mm-ipod looks gone but messages still arrive: trust the messages this long. */
    public static final long GONE_GRACE_MS = 5000;

    /** Where the decisions go: the cluster in the car, a recorder in the tests. */
    public interface Sink {
        /** A route started; called before any turn or distance. */
        void started();

        /** The next turn changed. road may be "". */
        void turn(String road, TurnMap.Turn turn);

        /** Metres to the next turn: on every change, and again after each turn(). */
        void distance(int meters);

        /** The route ended; no more calls until started(). */
        void stopped(String reason);

        void log(String line);
    }

    private final Sink sink;
    private boolean guiding;
    private long lastSeq = Long.MIN_VALUE;
    private long lastChangeMs;
    private int knownLht = -1;
    private TurnMap.Turn turn;
    private String turnRoad;
    private int turnIndex = -1;
    private int turnType = -1;
    private long emptySinceMs = -1;
    private long sentDistance = -1;
    private boolean distanceDue;
    private String waitReason = "";
    private int turnsLogged;

    public RouteTracker(Sink sink) {
        this.sink = sink;
    }

    public boolean guiding() {
        return this.guiding;
    }

    /**
     * One reading.
     *
     * @param s            the parsed object, or null if it is missing or unreadable
     *                      (a route already shown is kept until STALE_MS)
     * @param writerAlive  mm-ipod (the pid in the object) still runs
     * @param nativeGuiding the car's own navigation is guiding a route
     * @param nowMs        a millisecond clock that does not jump back
     */
    public void update(RgState s, boolean writerAlive, boolean nativeGuiding, long nowMs) {
        if (s != null && s.seq != this.lastSeq) {
            // the first reading may be left over from an mm-ipod that is gone
            this.lastChangeMs = this.lastSeq == Long.MIN_VALUE ? nowMs - STALE_MS : nowMs;
            this.lastSeq = s.seq;
        }
        long quietMs = nowMs - this.lastChangeMs;
        String stop = null;
        if (s == null) {
            // missing or unreadable for a moment: keep what is shown until it is stale
            if (!this.guiding || quietMs < STALE_MS) {
                return;
            }
            stop = "route object gone for " + (quietMs / 1000) + " s";
        } else if (!writerAlive && quietMs >= GONE_GRACE_MS) {
            stop = "mm-ipod " + s.pid + " has gone (iPhone unplugged)";
        } else if (s.routeEnded()) {
            stop = s.state == 2 ? "arrived (state 2)" : "no route (state 0)";
        } else if (!s.routeActive()) {
            stop = "state " + s.state;
        } else if (quietMs >= STALE_MS) {
            stop = "no update from the iPhone for " + (quietMs / 1000) + " s";
        } else if (!this.guiding && nativeGuiding) {
            stop = "the car's own navigation is guiding";
        } else if (!this.guiding && s.distNext < 0 && s.manIndex < 0) {
            // some apps only report their name and "guiding", with no turns:
            // the cluster would switch to an empty guidance view
            stop = "no turn data from '" + s.source + "' yet";
        }

        if (stop != null) {
            if (this.guiding) {
                this.guiding = false;
                this.clearTurn();
                this.sink.stopped(stop);
                this.sink.log("CarPlay route ended: " + stop);
            } else if (s != null && s.routeActive() && !stop.equals(this.waitReason)) {
                this.sink.log("CarPlay route not shown: " + stop);
            }
            this.waitReason = stop;
            return;
        }
        this.waitReason = "";

        if (!this.guiding) {
            this.guiding = true;
            this.clearTurn();
            this.sink.log("CarPlay route started: " + s);
            this.sink.started();
        }
        this.follow(s, nowMs);
    }

    private void clearTurn() {
        this.turn = null;
        this.turnRoad = null;
        this.turnIndex = -1;
        this.turnType = -1;
        this.emptySinceMs = -1;
        this.sentDistance = -1;
        this.distanceDue = false;
    }

    private void follow(RgState s, long nowMs) {
        if (s.side == 1) {
            this.knownLht = 1;
        } else if (s.side == 0) {
            this.knownLht = 0;
        }
        boolean lht = this.knownLht == 1;

        if (s.manIndex >= 0 && s.manType >= 0) {
            this.emptySinceMs = -1;
            TurnMap.Turn t = TurnMap.map(s.manType, lht);
            String road = s.displayRoad();
            if (this.turn == null || !t.equals(this.turn) || !road.equals(this.turnRoad)
                    || s.manIndex != this.turnIndex) {
                this.turn = t;
                this.turnRoad = road;
                if (s.manIndex != this.turnIndex || s.manType != this.turnType) {
                    this.logTurn("turn " + s.manIndex + ": iAP2 type " + s.manType + " -> " + t
                            + (s.side < 0 ? " (driving side not sent, using " + (lht ? "left" : "right") + ")" : ""));
                }
                this.turnIndex = s.manIndex;
                this.turnType = s.manType;
                this.sink.turn(road, t);
                this.distanceDue = true;
            }
        } else if (s.manIndex < 0 && this.turn != null && this.turn.event != TurnMap.EV_UNKNOWN) {
            // empty list: keep the last turn for a moment (normal every few seconds)
            if (this.emptySinceMs < 0) {
                this.emptySinceMs = nowMs;
            } else if (nowMs - this.emptySinceMs >= EMPTY_HIDE_MS) {
                this.turn = TurnMap.map(0, lht);
                this.turnRoad = "";
                this.turnIndex = -1;
                this.turnType = -1;
                this.logTurn("no maneuver for " + EMPTY_HIDE_MS / 1000 + " s (rerouting?): turn hidden");
                this.sink.turn("", this.turn);
                this.distanceDue = true;
            }
        }
        // manIndex set but its details (type) not received yet: keep what is shown

        if (s.distNext >= 0 && (this.distanceDue || s.distNext != this.sentDistance)) {
            // without a turn yet the cluster shows "follow the road" with the distance
            this.sentDistance = s.distNext;
            this.distanceDue = false;
            this.sink.distance(s.distNext > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) s.distNext);
        }
    }

    private void logTurn(String line) {
        // a long drive has hundreds of turns; the first ones are what a log check needs
        if (++this.turnsLogged <= 200) {
            this.sink.log(line);
        }
    }
}
