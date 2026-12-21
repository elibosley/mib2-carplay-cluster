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
 *  - the car's own navigation comes first: while it guides or works out a route, the
 *    CarPlay route is not shown, and one already shown gives way at once;
 *  - a new turn whose details (type) have not arrived yet shows no arrow rather
 *    than the previous turn's.
 *
 * The tracker records a turn, distance or start only once the sink call returned,
 * so a call that throws is made again on the next reading.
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

        /**
         * The next turn changed. road and exit (the exit number or name on the signs) may be "";
         * then is the turn right after it, null if there is none to show.
         */
        void turn(String road, String exit, TurnMap.Turn turn, TurnMap.Turn then);

        /** Metres to the next turn, -1 if not known: on every change, and again after each turn(). */
        void distance(int meters);

        /**
         * Metres and seconds to the destination, each -1 if not known, and the iPhone's time of
         * arrival (seconds since 1970 UTC, 0 not sent), on every change.
         */
        void destination(int meters, int seconds, long eta);

        /** The lanes to show changed (LaneSet text, "" none); also "" after started(). */
        void lanes(String lanes);

        /** The route ended; no more calls until started(). */
        void stopped(String reason);

        /** The car's own navigation took over the cluster; no more calls until started(). */
        void handedOver();

        void log(String line);
    }

    private final Sink sink;
    private boolean guiding;
    private long lastSeq = Long.MIN_VALUE;
    private long lastChangeMs;
    private int knownLht = -1;
    private TurnMap.Turn turn;
    private String turnRoad;
    private String turnExit;
    private TurnMap.Turn turnThen;
    private int turnIndex = -1;
    private int turnType = -1;
    private long emptySinceMs = -1;
    private int sentDistance = -1;
    private boolean distanceDue;
    private int sentDestMeters = -1;
    private int sentDestSeconds = -1;
    private long sentEta;
    private String sentLanes;
    /** Why a route is not shown, without the numbers that change every reading. */
    private String waitCode = "";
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
        if (this.guiding && nativeGuiding) {
            this.guiding = false;
            this.clearTurn();
            this.waitCode = "native";
            this.sink.log("CarPlay route hidden: the car's own navigation is guiding");
            this.sink.handedOver();
            return;
        }
        long quietMs = nowMs - this.lastChangeMs;
        String stop = null;
        String code = null;
        if (s == null) {
            // missing or unreadable for a moment: keep what is shown until it is stale
            if (!this.guiding || quietMs < STALE_MS) {
                return;
            }
            code = "missing";
            stop = "route object gone for " + (quietMs / 1000) + " s";
        } else if (!writerAlive && quietMs >= GONE_GRACE_MS) {
            code = "gone " + s.pid;
            stop = "mm-ipod " + s.pid + " has gone (iPhone unplugged)";
        } else if (s.routeEnded()) {
            code = "ended " + s.state;
            stop = s.state == 2 ? "arrived (state 2)" : "no route (state 0)";
        } else if (!s.routeActive()) {
            code = "state " + s.state;
            stop = code;
        } else if (quietMs >= STALE_MS) {
            code = "stale";
            stop = "no update from the iPhone for " + (quietMs / 1000) + " s";
        } else if (nativeGuiding) {
            code = "native";
            stop = "the car's own navigation is guiding";
        } else if (!this.guiding && s.distNext < 0 && s.manIndex < 0) {
            // some apps only report their name and "guiding", with no turns:
            // the cluster would switch to an empty guidance view
            code = "no turns " + s.source;
            stop = "no turn data from '" + s.source + "' yet";
        }

        if (stop != null) {
            if (this.guiding) {
                this.guiding = false;
                this.clearTurn();
                this.sink.log("CarPlay route ended: " + stop);
                this.sink.stopped(stop);
            } else if (s != null && s.routeActive() && !code.equals(this.waitCode)) {
                this.sink.log("CarPlay route not shown: " + stop);
            }
            this.waitCode = code;
            return;
        }
        this.waitCode = "";

        if (!this.guiding) {
            this.clearTurn();
            this.sink.started();
            this.guiding = true;
            this.sink.log("CarPlay route started: " + s);
        }
        this.follow(s, nowMs);
    }

    private void clearTurn() {
        this.turn = null;
        this.turnRoad = null;
        this.turnExit = null;
        this.turnThen = null;
        this.turnIndex = -1;
        this.turnType = -1;
        this.emptySinceMs = -1;
        this.sentDistance = -1;
        this.distanceDue = false;
        this.sentDestMeters = -1;
        this.sentDestSeconds = -1;
        this.sentEta = 0;
        this.sentLanes = null;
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
            TurnMap.Turn t = TurnMap.map(s.manType, lht, s.angle);
            TurnMap.Turn then = then(s, lht);
            String road = s.displayRoad();
            if (this.turn == null || !t.equals(this.turn) || !road.equals(this.turnRoad)
                    || !s.exit.equals(this.turnExit) || !(then == null ? this.turnThen == null : then.equals(this.turnThen))
                    || s.manIndex != this.turnIndex) {
                boolean newTurn = s.manIndex != this.turnIndex || s.manType != this.turnType;
                this.sink.turn(road, s.exit, t, then);
                this.turn = t;
                this.turnRoad = road;
                this.turnExit = s.exit;
                this.turnThen = then;
                this.turnIndex = s.manIndex;
                this.turnType = s.manType;
                this.distanceDue = true;
                if (newTurn) {
                    this.logTurn("turn " + s.manIndex + ": iAP2 type " + s.manType + " angle " + s.angle + " -> " + t
                            + (then == null ? "" : ", then " + then) + (s.exit.length() == 0 ? "" : ", exit '" + s.exit + "'")
                            + (s.side < 0 ? " (driving side not sent, using " + (lht ? "left" : "right") + ")" : ""));
                }
            }
        } else if (s.manIndex >= 0) {
            // the next turn changed but its details (type) have not arrived yet: the old
            // arrow would point the wrong way, so show none until they come
            this.emptySinceMs = -1;
            if (s.manIndex != this.turnIndex) {
                if (this.turn != null && this.turn.event != TurnMap.EV_UNKNOWN) {
                    TurnMap.Turn none = TurnMap.none();
                    this.sink.turn("", "", none, null);
                    this.turn = none;
                    this.turnRoad = "";
                    this.turnExit = "";
                    this.turnThen = null;
                    this.distanceDue = true;
                    this.logTurn("turn " + s.manIndex + ": details not received yet, arrow hidden");
                }
                this.turnIndex = s.manIndex;
                this.turnType = -1;
            }
        } else if (this.turn != null && this.turn.event != TurnMap.EV_UNKNOWN) {
            // empty list: keep the last turn for a moment (normal every few seconds)
            if (this.emptySinceMs < 0) {
                this.emptySinceMs = nowMs;
            } else if (nowMs - this.emptySinceMs >= EMPTY_HIDE_MS) {
                TurnMap.Turn none = TurnMap.none();
                this.sink.turn("", "", none, null);
                this.turn = none;
                this.turnRoad = "";
                this.turnExit = "";
                this.turnThen = null;
                this.turnIndex = -1;
                this.turnType = -1;
                this.distanceDue = true;
                this.logTurn("no maneuver for " + EMPTY_HIDE_MS / 1000 + " s (rerouting?): turn hidden");
            }
        }

        int meters = known(s.distNext);
        if (this.distanceDue || meters != this.sentDistance) {
            // without a turn yet the cluster shows "follow the road" with the distance
            this.sink.distance(meters);
            this.sentDistance = meters;
            this.distanceDue = false;
        }

        int destMeters = known(s.distDest);
        int destSeconds = known(s.timeDest);
        if (destMeters != this.sentDestMeters || destSeconds != this.sentDestSeconds || s.eta != this.sentEta) {
            this.sink.destination(destMeters, destSeconds, s.eta);
            this.sentEta = s.eta;
            this.sentDestMeters = destMeters;
            this.sentDestSeconds = destSeconds;
        }

        if (!s.lanes.equals(this.sentLanes)) {
            this.sink.lanes(s.lanes);
            this.sentLanes = s.lanes;
        }
    }

    /**
     * The second arrow: the iPhone lists the turn after the next one when the two follow closely.
     * Nothing for "follow the road" and for types without an arrow.
     */
    private static TurnMap.Turn then(RgState s, boolean lht) {
        if (s.thenType < 0) {
            return null;
        }
        TurnMap.Turn t = TurnMap.map(s.thenType, lht, s.thenAngle);
        return t.event == TurnMap.EV_UNKNOWN || t.event == TurnMap.FOLLOW_ROAD ? null : t;
    }

    private static int known(long n) {
        return n < 0 || n > Integer.MAX_VALUE ? -1 : (int) n;
    }

    private void logTurn(String line) {
        // a long drive has hundreds of turns; the first ones are what a log check needs
        if (++this.turnsLogged <= 200) {
            this.sink.log(line);
        }
    }
}
