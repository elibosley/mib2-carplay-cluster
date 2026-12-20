package cpnav;

/**
 * The lanes of one CarPlay lane set, in the values the unit's lane guidance takes.
 *
 * Reads the text libcpnav and WirelessRoute publish as "lanes", lanes separated by ';':
 *   position,status,highlight angle (1000: not sent),exit angles separated by '/'
 * iAP2 status: 0 not on the route, 1 on the route, 2 preferred.
 *
 * The conversion is tomasz-twardzicki's LaneData (MHI2-Carplay-Maps, GPL-3.0-or-later, in use in
 * cars; protocol facts from perkthefox/mst2-cluster-nav docs/LANES.md), rewritten for this text:
 *  - an angle becomes the unit's direction, 1/256 of a turn counted anticlockwise, in steps of
 *    16 (0 ahead, 64 left, 192 right); outside -180..180 it is unknown (255);
 *  - the lane's own arrow is the highlighted angle, else its only angle; its other angles become
 *    the side streets (one character per direction);
 *  - a lane without its own arrow is never recommended;
 *  - lanes are sorted by position; a set with a repeated position, or with nothing known about
 *    any lane, shows no lanes.
 *
 * Plain Java 1.2, no unit classes: the host tests use it.
 */
public final class LaneSet {
    public static final int UNKNOWN = 255;
    /** The unit's own limit is 6 shown; a set holds at most 16 (libcpnav's LANE_MAX). */
    private static final int MAX = 16;

    public static final LaneSet EMPTY = new LaneSet(new int[0], new int[0], new int[0], new String[0]);

    public final int[] position;
    public final int[] direction;
    /** 0 not recommended, 1 recommended, 2 preferred. */
    public final int[] recommendation;
    public final String[] sides;

    private LaneSet(int[] position, int[] direction, int[] recommendation, String[] sides) {
        this.position = position;
        this.direction = direction;
        this.recommendation = recommendation;
        this.sides = sides;
    }

    public int size() {
        return this.position.length;
    }

    public static int direction(int degrees) {
        if (degrees < -180 || degrees > 180) {
            return UNKNOWN;
        }
        int sector = (Math.abs(degrees) * 16 + 180) / 360;
        return (degrees < 0 ? sector * 16 : 256 - sector * 16) & 255;
    }

    /** The set in text, or EMPTY if there is none or it does not parse. */
    public static LaneSet parse(String text) {
        if (text == null || text.length() == 0) {
            return EMPTY;
        }
        try {
            int count = 1;
            for (int i = 0; i < text.length(); i++) {
                if (text.charAt(i) == ';') {
                    count++;
                }
            }
            if (count > MAX) {
                return EMPTY;
            }
            int[] pos = new int[count];
            int[] dir = new int[count];
            int[] rec = new int[count];
            String[] side = new String[count];
            boolean known = false;
            int from = 0;
            for (int n = 0; n < count; n++) {
                int to = text.indexOf(';', from);
                if (to < 0) {
                    to = text.length();
                }
                if (!lane(text.substring(from, to), n, pos, dir, rec, side)) {
                    return EMPTY;
                }
                known |= dir[n] != UNKNOWN || side[n].length() > 0;
                // insertion sort by position
                for (int at = n; at > 0 && pos[at - 1] > pos[at]; at--) {
                    swap(pos, dir, rec, side, at);
                }
                from = to + 1;
            }
            for (int i = 1; i < count; i++) {
                if (pos[i - 1] == pos[i]) {
                    return EMPTY;
                }
            }
            return known ? new LaneSet(pos, dir, rec, side) : EMPTY;
        } catch (RuntimeException e) {
            return EMPTY;
        }
    }

    private static boolean lane(String s, int n, int[] pos, int[] dir, int[] rec, String[] side) {
        int c1 = s.indexOf(',');
        int c2 = c1 < 0 ? -1 : s.indexOf(',', c1 + 1);
        int c3 = c2 < 0 ? -1 : s.indexOf(',', c2 + 1);
        if (c3 < 0) {
            return false;
        }
        int p = Integer.parseInt(s.substring(0, c1));
        int status = Integer.parseInt(s.substring(c1 + 1, c2));
        int highlight = direction(Integer.parseInt(s.substring(c2 + 1, c3)));
        if (p < 0 || p >= 65535) {
            return false;
        }
        int[] plain = new int[16];
        int count = 0;
        int from = c3 + 1;
        while (from < s.length()) {
            int to = s.indexOf('/', from);
            if (to < 0) {
                to = s.length();
            }
            int d = direction(Integer.parseInt(s.substring(from, to)));
            boolean seen = false;
            for (int i = 0; i < count; i++) {
                seen |= plain[i] == d;
            }
            if (d != UNKNOWN && !seen && count < plain.length) {
                plain[count++] = d;
            }
            from = to + 1;
        }
        int main = highlight != UNKNOWN ? highlight : count == 1 ? plain[0] : UNKNOWN;
        int r = status > 2 || status < 0 ? 0 : status;
        if (main == UNKNOWN) {
            r = 0;
        }
        char[] other = new char[count];
        int used = 0;
        for (int i = 0; i < count; i++) {
            if (plain[i] != main) {
                other[used++] = (char) plain[i];
            }
        }
        pos[n] = p;
        dir[n] = main;
        rec[n] = r;
        side[n] = new String(other, 0, used);
        return true;
    }

    private static void swap(int[] pos, int[] dir, int[] rec, String[] side, int at) {
        int t = pos[at];
        pos[at] = pos[at - 1];
        pos[at - 1] = t;
        t = dir[at];
        dir[at] = dir[at - 1];
        dir[at - 1] = t;
        t = rec[at];
        rec[at] = rec[at - 1];
        rec[at - 1] = t;
        String u = side[at];
        side[at] = side[at - 1];
        side[at - 1] = u;
    }

    public String toString() {
        StringBuffer b = new StringBuffer();
        for (int i = 0; i < size(); i++) {
            b.append(i == 0 ? "" : " ").append(this.position[i]).append(':').append(this.direction[i]);
            if (this.recommendation[i] != 0) {
                b.append(this.recommendation[i] == 2 ? "!!" : "!");
            }
            for (int k = 0; k < this.sides[i].length(); k++) {
                b.append(k == 0 ? "+" : ",").append((int) this.sides[i].charAt(k));
            }
        }
        return b.toString();
    }
}
