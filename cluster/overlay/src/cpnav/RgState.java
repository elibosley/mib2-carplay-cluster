package cpnav;

/**
 * One reading of the route guidance object that libcpnav (stage 1, inside mm-ipod)
 * publishes at /ramdisk/pps/cpnav/rg. Fields the object did not carry keep their
 * "unknown" value (-1 or "").
 *
 * Plain Java 1.2 on purpose: no unit classes, so the host tests can use it.
 */
public final class RgState {
    /** Increases with every message the iPhone sent; -1 if the object had none. */
    public long seq = -1;
    /** mm-ipod's process id, -1 if not published (older libcpnav). */
    public int pid = -1;
    /** iAP2 RouteGuidanceState: 0 no route, 1 active, 2 arrived, 3..6 active variants. */
    public int state = -1;
    /** Index of the current maneuver, -1 while the iPhone's list is empty. */
    public int manIndex = -1;
    /** iAP2 maneuver type of the current maneuver, -1 if not known. */
    public int manType = -1;
    /** Driving side of the current maneuver: 0 right-hand traffic, 1 left-hand, -1 not sent. */
    public int side = -1;
    /** Exit angle of the current maneuver (TurnMap.map), outside -180..180 if not sent. */
    public int angle = 1000;
    /** Metres to the next maneuver, -1 if not known. */
    public long distNext = -1;
    /** Metres to the destination, -1 if not known. */
    public long distDest = -1;
    /** Seconds to the destination, -1 if not known. */
    public long timeDest = -1;
    /** Time of arrival by the iPhone, seconds since 1970 UTC, 0 if not sent. */
    public long eta;
    /** Type and exit angle of the turn right after the current one, -1 if there is none to show. */
    public int thenType = -1;
    public int thenAngle = 1000;
    public String road = "";
    public String nextRoad = "";
    /** Exit number or name on the signs of the current maneuver, "" none. */
    public String exit = "";
    public String source = "";
    /** The lanes to show now (LaneSet text), "" none. */
    public String lanes = "";

    /** True if the iPhone says a route is being guided (states 1, 3, 4, 5, 6). */
    public boolean routeActive() {
        return this.state == 1 || this.state >= 3;
    }

    /** True if the iPhone says the route is over (0 no route set, 2 arrived). */
    public boolean routeEnded() {
        return this.state == 0 || this.state == 2;
    }

    /** The road shown on the cluster: the road after the turn, else the current road. */
    public String displayRoad() {
        return this.nextRoad.length() != 0 ? this.nextRoad : this.road;
    }

    public String toString() {
        StringBuffer b = new StringBuffer();
        b.append("seq=").append(this.seq).append(" pid=").append(this.pid)
                .append(" state=").append(this.state).append(" man=").append(this.manIndex)
                .append(" type=").append(this.manType).append(" side=").append(this.side)
                .append(" angle=").append(this.angle)
                .append(" next=").append(this.distNext).append("m dest=").append(this.distDest)
                .append("m t=").append(this.timeDest).append("s app='").append(this.source)
                .append("' road=").append(this.road.length()).append("ch next_road=")
                .append(this.nextRoad.length()).append("ch exit='").append(this.exit)
                .append("' then=").append(this.thenType);
        return b.toString();
    }
}
