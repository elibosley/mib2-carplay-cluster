package cpnav;

import java.util.ArrayList;
import java.util.List;

/** Host tests for the pure cpnav classes (no unit classes, no JUnit). Exit code 1 on failure. */
public final class AllTests {
    private static int failures;
    private static int checks;
    /** The iPhone sent no exit angle. */
    private static final int NONE = 1000;

    public static void main(String[] args) throws Exception {
        parser();
        turnMap();
        turnMapAngles();
        trackerNormalRoute();
        trackerWriterGone();
        trackerStale();
        trackerObjectMissing();
        trackerNativeGuidance();
        trackerTypeNotYetKnown();
        trackerDrivingSideRemembered();
        trackerRestartAndFirstReading();
        trackerNotShownLoggedOnce();
        trackerRetriesFailedCalls();
        trackerDestination();
        trackerAngles();
        laneSets();
        trackerLanes();
        trackerExitThenArrival();
        System.out.println(checks + " checks, " + failures + " failed");
        System.exit(failures == 0 ? 0 : 1);
    }

    static void check(boolean ok, String what) {
        checks++;
        if (!ok) {
            failures++;
            System.out.println("FAIL: " + what);
        }
    }

    static void eq(Object want, Object got, String what) {
        check(want == null ? got == null : want.equals(got), what + ": want <" + want + "> got <" + got + ">");
    }

    static byte[] utf8(String s) throws Exception {
        return s.getBytes("UTF-8");
    }

    static RgState parse(String s) throws Exception {
        byte[] b = utf8(s);
        return RgParser.parse(b, b.length);
    }

    // ---------------------------------------------------------------- parser

    static void parser() throws Exception {
        // exactly what libcpnav's publish() writes, as PPS hands it back
        RgState s = parse("@rg\nseq:n:12\npid:n:4567\nstate:n:1\nactive:n:1\nman_index:n:7\nman_type:n:33\n"
                + "side:n:1\nangle:n:-90\ndist_next:n:350\ndist_dest:n:12000\ntime_dest:n:900\neta:n:1766000000\n"
                + "then_type:n:29\nthen_angle:n:45\nroad::N11\nnext_road::Sr\u00e1id an R\u00ed\nexit::14A\nsource::Maps\n");
        check(s != null, "full object parses");
        eq(Long.valueOf(12), Long.valueOf(s.seq), "seq");
        eq(Integer.valueOf(4567), Integer.valueOf(s.pid), "pid");
        eq(Integer.valueOf(1), Integer.valueOf(s.state), "state");
        eq(Integer.valueOf(7), Integer.valueOf(s.manIndex), "man_index");
        eq(Integer.valueOf(33), Integer.valueOf(s.manType), "man_type");
        eq(Integer.valueOf(1), Integer.valueOf(s.side), "side");
        eq(Integer.valueOf(-90), Integer.valueOf(s.angle), "angle");
        eq(Long.valueOf(350), Long.valueOf(s.distNext), "dist_next");
        eq(Long.valueOf(12000), Long.valueOf(s.distDest), "dist_dest");
        eq(Long.valueOf(900), Long.valueOf(s.timeDest), "time_dest");
        eq("N11", s.road, "road");
        eq("Sr\u00e1id an R\u00ed", s.nextRoad, "next_road with Irish fadas");
        eq("Maps", s.source, "source");
        eq("14A", s.exit, "exit");
        eq(Long.valueOf(1766000000L), Long.valueOf(s.eta), "eta");
        eq("29 45", s.thenType + " " + s.thenAngle, "the turn after it");
        s = parse("seq:n:1\nstate:n:1\n");
        eq("-1 1000 0", s.thenType + " " + s.thenAngle + " " + s.eta + s.exit, "an older libcpnav sends none of them");
        s = parse("seq:n:12\nstate:n:1\nroad::N11\nnext_road::Sr\u00e1id an R\u00ed\n");
        eq("Sr\u00e1id an R\u00ed", s.displayRoad(), "display road prefers next_road");
        check(s.routeActive() && !s.routeEnded(), "state 1 is active");

        check(parse("") == null, "empty is null");
        check(RgParser.parse(new byte[10], 0) == null, "len 0 is null");
        check(RgParser.parse(new byte[10], -1) == null, "len -1 (read at EOF) is null");
        check(parse("@rg\nstate:n:1\n") == null, "no seq is null");
        check(RgParser.parse(null, 5) == null, "null buffer");

        // a shorter new text over a longer old one (plain file, not PPS): new values win
        s = parse("seq:n:9\nstate:n:2\nroad::A\nseq:n:8\nstate:n:1\nroad::Old Long Road\nsource::x");
        eq(Long.valueOf(9), Long.valueOf(s.seq), "first seq wins");
        eq(Integer.valueOf(2), Integer.valueOf(s.state), "first state wins");
        eq("A", s.road, "first road wins");
        check(s.routeEnded(), "state 2 ends");

        // negative numbers, garbage numbers, CRLF, PPS qualifiers and deletions
        s = parse("@rg\r\nseq:n:3\r\nman_index:n:-1\r\nman_type:n:-1\r\nside:n:-1\r\ndist_next:n:abc\r\n"
                + "[n]state:n:4\r\n-road\r\nroad::\r\nnext_road::\r\nweird line\r\n::\r\nsource::Waze");
        eq(Long.valueOf(3), Long.valueOf(s.seq), "CRLF seq");
        eq(Integer.valueOf(-1), Integer.valueOf(s.manIndex), "negative index");
        eq(Integer.valueOf(-1), Integer.valueOf(s.side), "side unknown");
        eq(Integer.valueOf(NONE), Integer.valueOf(s.angle), "an older libcpnav sends no angle");
        eq(Long.valueOf(-1), Long.valueOf(s.distNext), "garbage number stays unknown");
        eq(Integer.valueOf(4), Integer.valueOf(s.state), "[n] qualifier dropped");
        eq("", s.road, "deleted/empty road");
        eq("Waze", s.source, "last line without newline");
        eq("", s.displayRoad(), "no road at all");

        // UTF-8: emoji (surrogate pair), malformed and truncated bytes, control characters
        byte[] b = new byte[] { 's', 'e', 'q', ':', 'n', ':', '1', '\n', 'r', 'o', 'a', 'd', ':', ':',
            (byte) 0xf0, (byte) 0x9f, (byte) 0x9a, (byte) 0x97, ' ', (byte) 0xff, 'A', (byte) 0xc3, '\n',
            's', 'o', 'u', 'r', 'c', 'e', ':', ':', 'a', 0x01, 'b', (byte) 0xe2, (byte) 0x82 };
        s = RgParser.parse(b, b.length);
        eq("\ud83d\ude97 \ufffdA\ufffd", s.road, "emoji, bad byte, truncated sequence");
        eq("a b\ufffd\ufffd", s.source, "control char to space, truncated 3-byte sequence");
        eq("\ufffd", RgParser.utf8(new byte[] { (byte) 0xc0, (byte) 0x80 }, 0, 1), "overlong lead byte");
        eq("\ufffd\ufffd", RgParser.utf8(new byte[] { (byte) 0xe0, (byte) 0x80, (byte) 0x80 }, 0, 2), "truncated");
        eq("\ufffd\ufffd\ufffd", RgParser.utf8(new byte[] { (byte) 0xed, (byte) 0xa0, (byte) 0x80 }, 0, 3), "surrogate code point");
        eq("\u20ac", RgParser.utf8(new byte[] { (byte) 0xe2, (byte) 0x82, (byte) 0xac }, 0, 3), "euro sign");
        check(RgParser.number(utf8(" 42 "), 0, 4) == 42, "spaces around number");
        check(RgParser.number(utf8("-"), 0, 1) == Long.MIN_VALUE, "lone minus");
        check(RgParser.number(utf8("1234567890123456789"), 0, 19) == Long.MIN_VALUE, "too long");

        // len shorter than the buffer: only len bytes count
        b = utf8("seq:n:5\nstate:n:1\nroad::Abc");
        s = RgParser.parse(b, b.length - 2);
        eq("A", s.road, "parse honours len");
    }

    // ---------------------------------------------------------------- turn map

    static void turnMap() {
        TurnMap.Turn t;
        for (int type = 0; type < 70; type++) {
            check(TurnMap.map(type, true, NONE) != null && TurnMap.map(type, false, NONE) != null, "type " + type + " maps");
        }
        t = TurnMap.map(1, true, NONE);
        check(t.event == TurnMap.EV_TURN && t.side == TurnMap.SIDE_LEFT, "1 left turn");
        t = TurnMap.map(2, false, NONE);
        check(t.event == TurnMap.EV_TURN && t.side == TurnMap.SIDE_RIGHT, "2 right turn");
        t = TurnMap.map(28, true, NONE);
        check(t.event == TurnMap.EV_ROUNDABOUT_ENTER_AND_EXIT && t.number == 1 && t.side == TurnMap.SIDE_LEFT && t.angle == 0,
                "28 roundabout exit 1, clockwise in Ireland");
        t = TurnMap.map(46, false, NONE);
        check(t.event == TurnMap.EV_ROUNDABOUT_ENTER_AND_EXIT && t.number == 19 && t.side == TurnMap.SIDE_RIGHT,
                "46 roundabout exit 19, anticlockwise on the right");
        t = TurnMap.map(29, true, NONE);
        check(t.number == 2, "29 is exit 2");
        t = TurnMap.map(4, true, NONE);
        check(t.event == TurnMap.EV_U_TURN && t.side == TurnMap.SIDE_RIGHT, "U-turn crosses to the right in Ireland");
        t = TurnMap.map(4, false, NONE);
        check(t.event == TurnMap.EV_U_TURN && t.side == TurnMap.SIDE_LEFT, "U-turn to the left on the right");
        t = TurnMap.map(8, true, NONE);
        check(t.event == TurnMap.EV_OFF_RAMP && t.side == TurnMap.SIDE_LEFT, "off-ramp on the left in Ireland");
        t = TurnMap.map(22, false, NONE);
        check(t.event == TurnMap.EV_OFF_RAMP && t.side == TurnMap.SIDE_LEFT, "22 highway off-ramp left");
        t = TurnMap.map(23, true, NONE);
        check(t.event == TurnMap.EV_OFF_RAMP && t.side == TurnMap.SIDE_RIGHT, "23 highway off-ramp right");
        t = TurnMap.map(7, true, NONE);
        check(t.event == TurnMap.EV_ROUNDABOUT_EXIT && t.side == TurnMap.SIDE_LEFT, "7 exit roundabout, left in Ireland");
        t = TurnMap.map(6, true, NONE);
        check(t.event == TurnMap.EV_ROUNDABOUT_ENTER, "6 enter roundabout");
        t = TurnMap.map(13, true, NONE);
        check(t.event == TurnMap.EV_SLIGHT_TURN && t.side == TurnMap.SIDE_LEFT, "13 keep left");
        t = TurnMap.map(53, true, NONE);
        check(t.event == TurnMap.EV_SLIGHT_TURN && t.side == TurnMap.SIDE_RIGHT, "53 change highway right");
        t = TurnMap.map(47, true, NONE);
        check(t.event == TurnMap.EV_SHARP_TURN && t.side == TurnMap.SIDE_LEFT, "47 sharp left");
        t = TurnMap.map(25, true, NONE);
        check(t.event == TurnMap.EV_DESTINATION && t.side == TurnMap.SIDE_RIGHT, "25 arrive right");
        t = TurnMap.map(12, true, NONE);
        check(t.event == TurnMap.EV_DESTINATION && t.side == TurnMap.SIDE_UNSPECIFIED, "12 arrive");
        t = TurnMap.map(11, true, NONE);
        check(t.event == TurnMap.EV_DEPART, "11 start route");
        t = TurnMap.map(5, true, NONE);
        check(t.event == TurnMap.FOLLOW_ROAD, "5 follow road");
        t = TurnMap.map(16, true, NONE);
        check(t.event == TurnMap.EV_UNKNOWN, "16 off the ferry, no direction known");
        t = TurnMap.map(0, true, NONE);
        check(t.event == TurnMap.FOLLOW_ROAD, "0 no turn: follow the road");
        t = TurnMap.map(54, true, NONE);
        check(t.event == TurnMap.EV_UNKNOWN, "54 unknown");
        t = TurnMap.map(-1, true, NONE);
        check(t.event == TurnMap.EV_UNKNOWN, "-1 unknown");
        check(TurnMap.map(2, true, NONE).equals(TurnMap.map(2, false, NONE)), "plain turns ignore the driving side");
        check(!TurnMap.map(28, true, NONE).equals(TurnMap.map(28, false, NONE)), "roundabouts depend on the driving side");
    }

    static void angled(int type, boolean lht, int angle, int event, int side, int by) {
        TurnMap.Turn t = TurnMap.map(type, lht, angle);
        check(t.event == event && t.side == side && t.angle == by,
                "type " + type + (lht ? " left" : " right") + "-hand traffic, angle " + angle + ": got " + t);
    }

    static void turnMapAngles() {
        final int l = TurnMap.SIDE_LEFT;
        final int r = TurnMap.SIDE_RIGHT;
        final int u = TurnMap.SIDE_UNSPECIFIED;
        final int ring = TurnMap.EV_ROUNDABOUT_ENTER_AND_EXIT;
        // roundabouts: how far round, from the entry in the direction of travel
        angled(29, true, 0, ring, l, 180);
        angled(29, false, 0, ring, r, 180);
        angled(28, true, -90, ring, l, 90);
        angled(28, false, 90, ring, r, 90);
        angled(30, true, 90, ring, l, 270);
        angled(30, false, -90, ring, r, 270);
        angled(31, true, 180, ring, l, 360);
        angled(31, true, -180, ring, l, 360);
        angled(31, false, 180, ring, r, 360);
        angled(31, false, -180, ring, r, 360);
        angled(29, true, NONE, ring, l, 0);
        angled(29, true, -NONE, ring, l, 0);
        angled(19, true, NONE, ring, l, 360);
        angled(19, false, NONE, ring, r, 360);
        check(TurnMap.map(30, true, 90).number == 3, "the exit number stays");
        // a turn at the end of the road, drawn as it bends; not against its own name
        angled(20, true, -45, TurnMap.EV_SLIGHT_TURN, l, 0);
        angled(20, true, -90, TurnMap.EV_TURN, l, 0);
        angled(20, true, -130, TurnMap.EV_SHARP_TURN, l, 0);
        angled(20, true, 45, TurnMap.EV_TURN, l, 0);
        angled(20, true, 0, TurnMap.EV_TURN, l, 0);
        angled(21, true, 45, TurnMap.EV_SLIGHT_TURN, r, 0);
        angled(21, true, 113, TurnMap.EV_SHARP_TURN, r, 0);
        angled(21, true, -45, TurnMap.EV_TURN, r, 0);
        // start of the route, off the ferry, change of motorway
        angled(11, true, 10, TurnMap.EV_STRAIGHT, u, 0);
        angled(11, true, 22, TurnMap.EV_STRAIGHT, u, 0);
        angled(11, true, 23, TurnMap.EV_SLIGHT_TURN, r, 0);
        angled(16, true, -67, TurnMap.EV_SLIGHT_TURN, l, 0);
        angled(16, true, -68, TurnMap.EV_TURN, l, 0);
        angled(51, true, 112, TurnMap.EV_TURN, r, 0);
        angled(51, true, 180, TurnMap.EV_SHARP_TURN, r, 0);
        angled(51, true, NONE, TurnMap.EV_STRAIGHT, u, 0);
        // the side of ramps and U-turns
        angled(8, true, 20, TurnMap.EV_OFF_RAMP, r, 0);
        angled(8, true, 0, TurnMap.EV_OFF_RAMP, l, 0);
        angled(9, true, -20, TurnMap.EV_SLIGHT_TURN, l, 0);
        angled(9, true, NONE, TurnMap.EV_ON_RAMP, u, 0);
        angled(4, true, -170, TurnMap.EV_U_TURN, l, 0);
        angled(4, true, 180, TurnMap.EV_U_TURN, r, 0);
        angled(4, false, 180, TurnMap.EV_U_TURN, l, 0);
        // turns the iPhone names in full ignore the angle
        check(TurnMap.map(1, true, 90).equals(TurnMap.map(1, true, NONE)), "a left turn stays a left turn");
        check(TurnMap.none().event == TurnMap.EV_UNKNOWN, "no arrow");
    }

    // ---------------------------------------------------------------- tracker

    /** Records sink calls as short strings. */
    static final class Rec implements RouteTracker.Sink {
        final List calls = new ArrayList();
        final List logs = new ArrayList();
        /** "start", "turn", "dist" or "stop": that call throws once, like a failing cluster call. */
        String failNext;

        private void maybeFail(String kind) {
            if (kind.equals(this.failNext)) {
                this.failNext = null;
                throw new RuntimeException("cluster call failed (test)");
            }
        }

        public void started() {
            this.maybeFail("start");
            this.calls.add("start");
        }

        public void turn(String road, String exit, TurnMap.Turn t, TurnMap.Turn then) {
            this.maybeFail("turn");
            this.calls.add("turn " + t.event + "/" + t.side + "/" + t.number
                    + (t.angle == 0 ? "" : "@" + t.angle) + " '" + road + "'"
                    + (exit.length() == 0 ? "" : " exit '" + exit + "'")
                    + (then == null ? "" : " then " + then.event + "/" + then.side));
        }

        public void distance(int meters) {
            this.maybeFail("dist");
            this.calls.add("dist " + meters);
        }

        public void destination(int meters, int seconds, long eta) {
            this.maybeFail("dest");
            this.calls.add("dest " + meters + "m " + seconds + "s" + (eta == 0 ? "" : " at " + eta));
        }

        /** Lane calls go here, not into calls, so the other tests need not list them. */
        final List lanes = new ArrayList();

        public void lanes(String l) {
            this.maybeFail("lanes");
            this.lanes.add("'" + l + "'");
        }

        String takeLanes() {
            String s = this.lanes.toString();
            this.lanes.clear();
            return s;
        }

        public void handedOver() {
            this.calls.add("car");
        }

        public void stopped(String reason) {
            this.maybeFail("stop");
            this.calls.add("stop " + reason);
        }

        public void log(String line) {
            this.logs.add(line);
        }

        String take() {
            StringBuffer b = new StringBuffer();
            for (int i = 0; i < this.calls.size(); i++) {
                if (i > 0) {
                    b.append(" | ");
                }
                b.append(this.calls.get(i));
            }
            this.calls.clear();
            return b.toString();
        }
    }

    // ---------------------------------------------------------------- lanes

    static void laneSets() throws Exception {
        eq(new Integer(0), new Integer(LaneSet.direction(0)), "ahead");
        eq(new Integer(192), new Integer(LaneSet.direction(90)), "right");
        eq(new Integer(64), new Integer(LaneSet.direction(-90)), "left");
        eq(new Integer(128), new Integer(LaneSet.direction(180)), "back, from the right");
        eq(new Integer(128), new Integer(LaneSet.direction(-180)), "back, from the left");
        eq(new Integer(224), new Integer(LaneSet.direction(45)), "half right");
        eq(new Integer(32), new Integer(LaneSet.direction(-50)), "half left, rounded to a step");
        eq(new Integer(255), new Integer(LaneSet.direction(1000)), "not sent");
        eq(new Integer(255), new Integer(LaneSet.direction(-181)), "out of range");
        // the Apple Maps capture in docs/iap2-route-guidance-spec.md: three lanes, the third preferred, turning right
        eq("0:64 1:0 2:192!!+0", LaneSet.parse("0,0,1000,-90;1,0,1000,0;2,2,90,0").toString(), "Apple Maps capture");
        eq("0:64! 1:0! 2:192", LaneSet.parse("2,0,1000,90;0,1,1000,-90;1,1,1000,0").toString(), "sorted by position");
        eq("0:255+64,0 1:0!", LaneSet.parse("0,1,1000,-90/0;1,1,1000,0").toString(),
                "two arrows and none highlighted: no lane arrow, never recommended");
        eq("0:0!+64", LaneSet.parse("0,1,0,-90/0/-90/1000").toString(), "repeated and unknown angles left out");
        eq("4:0", LaneSet.parse("4,7,1000,0").toString(), "unknown status: not recommended");
        eq("", LaneSet.parse("0,1,1000,0;0,1,1000,90").toString(), "repeated position: none");
        eq("", LaneSet.parse("0,1,1000,;1,1,1000,1000").toString(), "nothing known: none");
        eq("", LaneSet.parse("0,1,1000").toString(), "a field missing: none");
        eq("", LaneSet.parse("x,1,1000,0").toString(), "not a number: none");
        eq("", LaneSet.parse("65535,1,1000,0").toString(), "no position: none");
        eq("", LaneSet.parse("").toString(), "no text");
        StringBuffer many = new StringBuffer();
        for (int i = 0; i < 17; i++) {
            many.append(i == 0 ? "" : ";").append(i).append(",1,1000,0");
        }
        eq("", LaneSet.parse(many.toString()).toString(), "17 lanes: none");
        eq(new Integer(16), new Integer(LaneSet.parse(many.toString().substring(0, many.toString().lastIndexOf(';'))).size()), "16 lanes");
        eq("2,2,90,0", parse("seq:n:1\nlanes::2,2,90,0\n").lanes, "lanes read from the object");
        eq("", parse("seq:n:1\n").lanes, "no lanes in the object");
    }

    static void trackerExitThenArrival() {
        Rec r = new Rec();
        RouteTracker t = primed(r);
        RgState s = st(1, 1, 3, 22, 1, 500, "", "M50");
        s.exit = "14";
        t.update(s, true, false, 1000);
        eq("start | turn 8/1/0 'M50' exit '14' | dist 500", r.take(), "exit 14, nothing after it yet");
        s = st(2, 1, 3, 22, 1, 500, "", "M50");
        s.exit = "14";
        s.thenType = 29;
        s.thenAngle = 90;
        t.update(s, true, false, 1500);
        eq("turn 8/1/0 'M50' exit '14' then 13/1 | dist 500", r.take(), "then a roundabout");
        s.seq = 3;
        t.update(s, true, false, 2000);
        eq("", r.take(), "the same again: no call");
        s.seq = 4;
        s.thenAngle = -90;
        t.update(s, true, false, 2500);
        eq("turn 8/1/0 'M50' exit '14' then 13/1 | dist 500", r.take(), "the second turn changed");
        s = st(5, 1, 3, 22, 1, 500, "", "M50");
        s.thenType = 5; // follow the road
        t.update(s, true, false, 3000);
        eq("turn 8/1/0 'M50' | dist 500", r.take(), "exit gone; following the road is no second turn");
        s.seq = 6;
        s.thenType = 99;
        t.update(s, true, false, 3500);
        eq("", r.take(), "nor is a type without an arrow");
        s.seq = 7;
        s.timeDest = 600;
        s.eta = 1800052500L;
        t.update(s, true, false, 4000);
        eq("dest -1m 600s at 1800052500", r.take(), "time of arrival");
        s.seq = 8;
        s.eta += 60;
        t.update(s, true, false, 4500);
        eq("dest -1m 600s at 1800052560", r.take(), "a minute later");
        s = st(9, 1, 4, -1, 1, -1, "", "");
        s.thenType = 1;
        t.update(s, true, false, 5000);
        eq("turn 0/3/0 '' | dist -1 | dest -1m -1s", r.take(), "no details of the next turn: no second one either");
    }

    static void trackerLanes() {
        Rec r = new Rec();
        RouteTracker t = primed(r);
        RgState s = st(1, 1, 3, 2, 1, 500, "", "");
        t.update(s, true, false, 1000);
        eq("['']", r.takeLanes(), "none at the start of a route");
        s = st(2, 1, 3, 2, 1, 400, "", "");
        s.lanes = "0,1,1000,0";
        t.update(s, true, false, 1500);
        eq("['0,1,1000,0']", r.takeLanes(), "lanes");
        s = st(3, 1, 3, 2, 1, 300, "", "");
        s.lanes = "0,1,1000,0";
        t.update(s, true, false, 2000);
        eq("[]", r.takeLanes(), "the same lanes again: no call");
        s = st(4, 1, 3, 2, 1, 200, "", "");
        r.failNext = "lanes";
        try {
            t.update(s, true, false, 2500);
        } catch (RuntimeException e) {
            // CarPlayRoute counts it and ticks again
        }
        t.update(s, true, false, 3000);
        eq("['']", r.takeLanes(), "lanes gone; a failed call is made again");
        t.update(st(5, 0, -1, -1, 1, -1, "", ""), true, false, 3500);
        r.take();
        s = st(6, 1, 1, 2, 1, 900, "", "");
        s.lanes = "0,1,1000,0";
        t.update(s, true, false, 4000);
        eq("['0,1,1000,0']", r.takeLanes(), "a new route sends its lanes even if they are the same");
    }

    static RgState st(long seq, int state, int man, int type, int side, long dist, String road, String next) {
        RgState s = new RgState();
        s.seq = seq;
        s.pid = 100;
        s.state = state;
        s.manIndex = man;
        s.manType = type;
        s.side = side;
        s.distNext = dist;
        s.road = road;
        s.nextRoad = next;
        s.source = "Maps";
        return s;
    }

    /** A tracker that has already taken its first (untrusted) reading. */
    static RouteTracker primed(Rec r) {
        RouteTracker t = new RouteTracker(r);
        t.update(st(0, 0, -1, -1, -1, -1, "", ""), true, false, 0);
        r.take();
        return t;
    }

    static void trackerNormalRoute() {
        Rec r = new Rec();
        RouteTracker t = primed(r);
        t.update(st(2, 1, -1, -1, -1, -1, "", ""), true, false, 500);
        eq("", r.take(), "route without turn data is not shown");
        check(!t.guiding(), "not guiding yet");
        t.update(st(3, 1, 7, 2, 1, 350, "N11", "Main Street"), true, false, 1000);
        eq("start | turn 4/2/0 'Main Street' | dist 350", r.take(), "route starts with turn and distance");
        check(t.guiding(), "guiding");
        t.update(st(4, 1, 7, 2, 1, 300, "N11", "Main Street"), true, false, 1500);
        eq("dist 300", r.take(), "distance change only");
        t.update(st(4, 1, 7, 2, 1, 300, "N11", "Main Street"), true, false, 2000);
        eq("", r.take(), "same reading: nothing");
        t.update(st(5, 1, -1, -1, 1, 280, "N11", ""), true, false, 2500);
        eq("dist 280", r.take(), "empty list: turn kept, distance follows");
        t.update(st(6, 1, -1, -1, 1, 270, "N11", ""), true, false, 4000);
        eq("dist 270", r.take(), "still empty after 1.5 s: turn kept");
        t.update(st(7, 1, -1, -1, 1, 270, "N11", ""), true, false, 5600);
        eq("turn 0/3/0 '' | dist 270", r.take(), "empty for 3 s: turn hidden, distance re-sent");
        t.update(st(8, 1, -1, -1, 1, 260, "N11", ""), true, false, 9000);
        eq("dist 260", r.take(), "hidden turn not hidden again");
        t.update(st(9, 3, 8, 33, 1, 200, "N11", ""), true, false, 9500);
        eq("turn 13/1/6 'N11' | dist 200", r.take(), "roundabout exit 6 clockwise, current road when no next road (state 3 active)");
        t.update(st(10, 1, 9, 33, 1, 150, "N11", ""), true, false, 10000);
        eq("turn 13/1/6 'N11' | dist 150", r.take(), "same turn type at a new index is a new turn");
        t.update(st(11, 1, 9, 33, 1, 150, "N11", "R756"), true, false, 10500);
        eq("turn 13/1/6 'R756' | dist 150", r.take(), "road name change re-sends the turn");
        t.update(st(12, 2, 9, 33, 1, 0, "N11", "R756"), true, false, 11000);
        eq("stop arrived (state 2)", r.take(), "arrived ends the route");
        check(!t.guiding(), "not guiding after arrival");
        t.update(st(13, 2, 9, 33, 1, 0, "N11", "R756"), true, false, 11500);
        eq("", r.take(), "nothing after the end");
        boolean logged = false;
        for (int i = 0; i < r.logs.size(); i++) {
            String l = (String) r.logs.get(i);
            check(l.indexOf("Main Street") < 0 && l.indexOf("R756") < 0, "road names stay out of logs: " + l);
            logged |= l.startsWith("CarPlay route ended: arrived");
        }
        check(logged, "end logged");
    }

    static void trackerWriterGone() {
        Rec r = new Rec();
        RouteTracker t = primed(r);
        t.update(st(1, 1, 1, 1, 1, 500, "", "A"), true, false, 1000);
        r.take();
        t.update(st(2, 1, 1, 1, 1, 490, "", "A"), false, false, 1500);
        eq("dist 490", r.take(), "pid check fails but messages still come: keep going");
        t.update(st(2, 1, 1, 1, 1, 490, "", "A"), false, false, 6400);
        eq("", r.take(), "4.9 s quiet and pid gone: still kept");
        t.update(st(2, 1, 1, 1, 1, 490, "", "A"), false, false, 6500);
        eq("stop mm-ipod 100 has gone (iPhone unplugged)", r.take(), "5 s quiet and pid gone: ended");
        t.update(st(2, 1, 1, 1, 1, 490, "", "A"), false, false, 7000);
        eq("", r.take(), "dead writer's object does not restart the route");
    }

    static void trackerStale() {
        Rec r = new Rec();
        RouteTracker t = primed(r);
        t.update(st(1, 1, 1, 2, 0, 900, "", "B"), true, false, 1000);
        eq("start | turn 4/2/0 'B' | dist 900", r.take(), "start");
        t.update(st(1, 1, 1, 2, 0, 900, "", "B"), true, false, 30999);
        eq("", r.take(), "just under 30 s: kept (stopped at lights)");
        t.update(st(1, 1, 1, 2, 0, 900, "", "B"), true, false, 31000);
        eq("stop no update from the iPhone for 30 s", r.take(), "30 s without a message: ended");
        t.update(st(2, 1, 1, 2, 0, 880, "", "B"), true, false, 31500);
        eq("start | turn 4/2/0 'B' | dist 880", r.take(), "messages again: route back");
    }

    static void trackerObjectMissing() {
        Rec r = new Rec();
        RouteTracker t = primed(r);
        t.update(null, true, false, 100);
        eq("", r.take(), "no object while idle: nothing");
        t.update(st(1, 1, 1, 1, 0, 100, "", "C"), true, false, 1000);
        r.take();
        t.update(null, true, false, 1500);
        eq("", r.take(), "unreadable once: kept");
        t.update(null, true, false, 30999);
        eq("", r.take(), "unreadable under 30 s: kept");
        t.update(null, true, false, 31000);
        eq("stop route object gone for 30 s", r.take(), "unreadable for 30 s: ended");
    }

    static void trackerNativeGuidance() {
        Rec r = new Rec();
        RouteTracker t = primed(r);
        t.update(st(1, 1, 1, 1, 0, 100, "", ""), true, true, 1000);
        eq("", r.take(), "car's own route: CarPlay route not taken over");
        t.update(st(2, 1, 1, 1, 0, 90, "", ""), true, false, 1500);
        eq("start | turn 4/1/0 '' | dist 90", r.take(), "car route over: CarPlay route shown");
        t.update(st(3, 1, 1, 1, 0, 80, "", ""), true, true, 2000);
        eq("car", r.take(), "car route starts: the cluster is the car's, nothing of ours is sent");
        check(!t.guiding(), "handed over");
        t.update(st(4, 1, 1, 1, 0, 70, "", ""), true, true, 2500);
        eq("", r.take(), "car route goes on: nothing");
        t.update(st(5, 1, 1, 1, 0, 60, "", ""), true, false, 3000);
        eq("start | turn 4/1/0 '' | dist 60", r.take(), "car route over, CarPlay still guiding: shown again");
        t.update(null, true, true, 3500);
        eq("car", r.take(), "car route starts while the object cannot be read");
    }

    static void trackerTypeNotYetKnown() {
        Rec r = new Rec();
        RouteTracker t = primed(r);
        t.update(st(1, 1, 5, -1, -1, 700, "", ""), true, false, 1000);
        eq("start | dist 700", r.take(), "index known, details not yet: distance only");
        t.update(st(2, 1, 5, 14, -1, 650, "", "D"), true, false, 1500);
        eq("turn 3/2/0 'D' | dist 650", r.take(), "details arrive: turn");
        t.update(st(3, 1, 6, -1, -1, 600, "", ""), true, false, 2000);
        eq("turn 0/3/0 '' | dist 600", r.take(), "next turn without details: old arrow hidden");
        t.update(st(4, 1, 6, -1, -1, 590, "", ""), true, false, 2500);
        eq("dist 590", r.take(), "still no details: not hidden again");
        t.update(st(5, 1, 6, 2, -1, 580, "", "E"), true, false, 3000);
        eq("turn 4/2/0 'E' | dist 580", r.take(), "details arrive: new arrow");
        t.update(st(6, 1, -1, -1, -1, 570, "", ""), true, false, 3500);
        t.update(st(7, 1, -1, -1, -1, 560, "", ""), true, false, 7000);
        eq("dist 570 | turn 0/3/0 '' | dist 560", r.take(), "empty list hides after 3 s");
        t.update(st(8, 1, 9, -1, -1, 550, "", ""), true, false, 7500);
        eq("dist 550", r.take(), "no arrow shown: nothing to hide for a turn without details");
        t.update(st(9, 1, 9, 1, -1, 540, "", "F"), true, false, 8000);
        eq("turn 4/1/0 'F' | dist 540", r.take(), "its details arrive: arrow");
    }

    static void trackerDrivingSideRemembered() {
        Rec r = new Rec();
        RouteTracker t = primed(r);
        t.update(st(1, 1, 1, 28, 1, 100, "", ""), true, false, 1000);
        eq("start | turn 13/1/1 '' | dist 100", r.take(), "left-hand traffic roundabout");
        t.update(st(2, 1, 2, 29, -1, 90, "", ""), true, false, 1500);
        eq("turn 13/1/2 '' | dist 90", r.take(), "side not sent: last known side kept");
        Rec r2 = new Rec();
        RouteTracker t2 = primed(r2);
        t2.update(st(1, 1, 1, 28, -1, 100, "", ""), true, false, 1000);
        eq("start | turn 13/2/1 '' | dist 100", r2.take(), "side never sent: right-hand traffic");
    }

    static void trackerRestartAndFirstReading() {
        Rec r = new Rec();
        RouteTracker t = new RouteTracker(r);
        t.update(st(40, 1, 1, 1, 1, 100, "", ""), true, false, 1000);
        eq("", r.take(), "first reading after HMI start is not trusted");
        t.update(st(40, 1, 1, 1, 1, 100, "", ""), true, false, 1500);
        eq("", r.take(), "unchanged: still not trusted");
        t.update(st(41, 1, 1, 1, 1, 100, "", ""), true, false, 2000);
        eq("start | turn 4/1/0 '' | dist 100", r.take(), "first change: route shown");
        t.update(st(42, 0, -1, -1, 1, -1, "", ""), true, false, 2500);
        eq("stop no route (state 0)", r.take(), "state 0 ends");
        t.update(st(43, 1, 3, 2, 1, 500, "", "E"), true, false, 3000);
        eq("start | turn 4/2/0 'E' | dist 500", r.take(), "next route starts again");
    }

    static int countLogs(Rec r, String prefix) {
        int n = 0;
        for (int i = 0; i < r.logs.size(); i++) {
            if (((String) r.logs.get(i)).startsWith(prefix)) {
                n++;
            }
        }
        return n;
    }

    static void trackerNotShownLoggedOnce() {
        // an old object (state 1) left after a restart: stale from the first reading on
        Rec r = new Rec();
        RouteTracker t = new RouteTracker(r);
        for (long ms = 1000; ms <= 120000; ms += 500) {
            t.update(st(40, 1, 1, 1, 1, 100, "", ""), true, false, ms);
        }
        eq("", r.take(), "stale object: never shown");
        eq(Integer.valueOf(1), Integer.valueOf(countLogs(r, "CarPlay route not shown")), "stale: logged once, not every second");
        // a different reason is logged again, once
        for (long ms = 120500; ms <= 130000; ms += 500) {
            t.update(st(41 + ms, 1, -1, -1, 1, -1, "", ""), true, false, ms);
        }
        eq(Integer.valueOf(2), Integer.valueOf(countLogs(r, "CarPlay route not shown")), "new reason logged once");
        eq("", r.take(), "no turn data: not shown");
    }

    static void trackerRetriesFailedCalls() {
        Rec r = new Rec();
        RouteTracker t = primed(r);
        r.failNext = "start";
        try {
            t.update(st(1, 1, 1, 2, 1, 400, "", "G"), true, false, 1000);
            check(false, "start failure reaches the caller");
        } catch (RuntimeException e) {
            // CarPlayRoute counts it
        }
        check(!t.guiding(), "failed start: not guiding");
        t.update(st(1, 1, 1, 2, 1, 400, "", "G"), true, false, 1500);
        eq("start | turn 4/2/0 'G' | dist 400", r.take(), "start tried again");

        r.failNext = "turn";
        try {
            t.update(st(2, 1, 2, 1, 1, 300, "", "H"), true, false, 2000);
            check(false, "turn failure reaches the caller");
        } catch (RuntimeException e) {
            // counted
        }
        t.update(st(2, 1, 2, 1, 1, 300, "", "H"), true, false, 2500);
        eq("turn 4/1/0 'H' | dist 300", r.take(), "turn sent again");

        r.failNext = "dist";
        try {
            t.update(st(3, 1, 2, 1, 1, 250, "", "H"), true, false, 3000);
            check(false, "distance failure reaches the caller");
        } catch (RuntimeException e) {
            // counted
        }
        t.update(st(3, 1, 2, 1, 1, 250, "", "H"), true, false, 3500);
        eq("dist 250", r.take(), "distance sent again");

        r.failNext = "stop";
        try {
            t.update(st(4, 0, -1, -1, 1, -1, "", ""), true, false, 4000);
            check(false, "stop failure reaches the caller");
        } catch (RuntimeException e) {
            // CarPlayRoute.stopped clears its flag in a finally
        }
        check(!t.guiding(), "a failed stop still ends the route");
        t.update(st(5, 0, -1, -1, 1, -1, "", ""), true, false, 4500);
        eq("", r.take(), "no second stop");
    }

    static void trackerDestination() {
        Rec r = new Rec();
        RouteTracker t = primed(r);
        RgState s = st(1, 1, 1, 1, 1, 400, "", "");
        s.distDest = 47000;
        t.update(s, true, false, 1000);
        eq("start | turn 4/1/0 '' | dist 400 | dest 47000m -1s", r.take(), "remaining distance, no time yet");
        s = st(2, 1, 1, 1, 1, 400, "", "");
        s.distDest = 47000;
        s.timeDest = 2520;
        r.failNext = "dest";
        try {
            t.update(s, true, false, 1500);
            check(false, "destination failure reaches the caller");
        } catch (RuntimeException e) {
            // counted
        }
        t.update(s, true, false, 2000);
        eq("dest 47000m 2520s", r.take(), "time arrives; sent again after a failure");
        t.update(s, true, false, 2500);
        eq("", r.take(), "no change: nothing");
        s = st(3, 1, 1, 1, 1, 400, "", "");
        s.distDest = 1L << 40;
        s.timeDest = 1L << 40;
        t.update(s, true, false, 3000);
        eq("dest -1m -1s", r.take(), "nonsense numbers: not known");
        t.update(st(4, 2, -1, -1, 1, -1, "", ""), true, false, 3500);
        r.take();
        s = st(5, 1, 1, 1, 1, 400, "", "");
        s.timeDest = 60;
        t.update(s, true, false, 4000);
        eq("start | turn 4/1/0 '' | dist 400 | dest -1m 60s", r.take(), "next route: from the beginning");
    }

    static void trackerAngles() {
        Rec r = new Rec();
        RouteTracker t = primed(r);
        RgState s = st(1, 1, 1, 29, 1, 400, "", "");
        s.angle = 0;
        t.update(s, true, false, 1000);
        eq("start | turn 13/1/2@180 '' | dist 400", r.take(), "second exit, straight on");
        // the next turn is known before its distance is
        s = st(2, 1, 2, 30, 1, -1, "", "");
        s.angle = 90;
        t.update(s, true, false, 1500);
        eq("turn 13/1/3@270 '' | dist -1", r.take(), "third exit: its arrow without the last turn's distance");
        s.seq = 3;
        s.distNext = 900;
        t.update(s, true, false, 2000);
        eq("dist 900", r.take(), "its distance");
        t.update(st(4, 1, 3, 5, 1, 9000, "", ""), true, false, 2500);
        eq("turn 100/3/0 '' | dist 9000", r.take(), "follow the road");
    }
}
