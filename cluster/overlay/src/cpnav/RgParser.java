package cpnav;

/**
 * Parses the text of /ramdisk/pps/cpnav/rg:
 *
 *   @rg
 *   seq:n:12
 *   state:n:1
 *   road::Main Street
 *
 * One attribute per line, "name:encoding:value". Lines starting with '@' (the
 * object name) or '-' (a deleted attribute) are skipped, and a "[flags]" prefix
 * is dropped. The first value of each name wins, so a longer old text left
 * behind a shorter new one (if the folder were ever a plain file system and
 * not PPS) can never override the new values. Lines that do not parse are
 * ignored, and numbers that do not parse stay unknown.
 *
 * Plain Java 1.2 (the unit has no StringBuilder, no String.split, no regex).
 */
public final class RgParser {
    private static final int SEQ = 1;
    private static final int PID = 2;
    private static final int STATE = 4;
    private static final int MAN_INDEX = 8;
    private static final int MAN_TYPE = 16;
    private static final int SIDE = 32;
    private static final int DIST_NEXT = 64;
    private static final int DIST_DEST = 128;
    private static final int TIME_DEST = 256;
    private static final int ROAD = 512;
    private static final int NEXT_ROAD = 1024;
    private static final int SOURCE = 2048;
    private static final int ANGLE = 4096;
    private static final int LANES = 8192;
    private static final int EXIT = 16384;
    private static final int ETA = 32768;
    private static final int THEN_TYPE = 65536;
    private static final int THEN_ANGLE = 131072;

    private RgParser() {
    }

    /** The state in buf[0..len), or null if it holds no seq line (empty or not ours). */
    public static RgState parse(byte[] buf, int len) {
        if (buf == null || len <= 0) {
            return null;
        }
        if (len > buf.length) {
            len = buf.length;
        }
        RgState s = new RgState();
        int seen = 0;
        int start = 0;
        while (start < len) {
            int end = start;
            while (end < len && buf[end] != '\n') {
                end++;
            }
            int next = end + 1;
            if (end > start && buf[end - 1] == '\r') {
                end--;
            }
            int p = start;
            if (p < end && buf[p] == '[') {
                while (p < end && buf[p] != ']') {
                    p++;
                }
                p++;
            }
            if (p < end && buf[p] != '@' && buf[p] != '-') {
                int c1 = indexOf(buf, p, end, (byte) ':');
                int c2 = c1 < 0 ? -1 : indexOf(buf, c1 + 1, end, (byte) ':');
                if (c2 > p) {
                    seen = take(s, seen, ascii(buf, p, c1), buf, c2 + 1, end);
                }
            }
            start = next;
        }
        return (seen & SEQ) != 0 ? s : null;
    }

    private static int take(RgState s, int seen, String name, byte[] b, int from, int to) {
        int bit = bitFor(name);
        if (bit == 0 || (seen & bit) != 0) {
            return seen;
        }
        if (bit == ROAD || bit == NEXT_ROAD || bit == SOURCE || bit == LANES || bit == EXIT) {
            String v = utf8(b, from, to);
            if (bit == ROAD) {
                s.road = v;
            } else if (bit == NEXT_ROAD) {
                s.nextRoad = v;
            } else if (bit == LANES) {
                s.lanes = v;
            } else if (bit == EXIT) {
                s.exit = v;
            } else {
                s.source = v;
            }
            return seen | bit;
        }
        long n = number(b, from, to);
        if (n == Long.MIN_VALUE) {
            return seen;
        }
        switch (bit) {
            case SEQ: s.seq = n; break;
            case PID: s.pid = (int) n; break;
            case STATE: s.state = (int) n; break;
            case MAN_INDEX: s.manIndex = (int) n; break;
            case MAN_TYPE: s.manType = (int) n; break;
            case SIDE: s.side = (int) n; break;
            case ANGLE: s.angle = (int) n; break;
            case DIST_NEXT: s.distNext = n; break;
            case DIST_DEST: s.distDest = n; break;
            case ETA: s.eta = n; break;
            case THEN_TYPE: s.thenType = (int) n; break;
            case THEN_ANGLE: s.thenAngle = (int) n; break;
            default: s.timeDest = n; break;
        }
        return seen | bit;
    }

    private static int bitFor(String name) {
        if (name.equals("seq")) return SEQ;
        if (name.equals("pid")) return PID;
        if (name.equals("state")) return STATE;
        if (name.equals("man_index")) return MAN_INDEX;
        if (name.equals("man_type")) return MAN_TYPE;
        if (name.equals("side")) return SIDE;
        if (name.equals("angle")) return ANGLE;
        if (name.equals("dist_next")) return DIST_NEXT;
        if (name.equals("dist_dest")) return DIST_DEST;
        if (name.equals("time_dest")) return TIME_DEST;
        if (name.equals("road")) return ROAD;
        if (name.equals("next_road")) return NEXT_ROAD;
        if (name.equals("source")) return SOURCE;
        if (name.equals("lanes")) return LANES;
        if (name.equals("exit")) return EXIT;
        if (name.equals("eta")) return ETA;
        if (name.equals("then_type")) return THEN_TYPE;
        if (name.equals("then_angle")) return THEN_ANGLE;
        return 0;
    }

    private static int indexOf(byte[] b, int from, int to, byte c) {
        for (int i = from; i < to; i++) {
            if (b[i] == c) {
                return i;
            }
        }
        return -1;
    }

    private static String ascii(byte[] b, int from, int to) {
        char[] c = new char[to - from];
        for (int i = from; i < to; i++) {
            c[i - from] = (char) (b[i] & 0x7f);
        }
        return new String(c);
    }

    /** Decimal integer with optional '-', spaces around it allowed; Long.MIN_VALUE if not a number. */
    static long number(byte[] b, int from, int to) {
        while (from < to && b[from] == ' ') {
            from++;
        }
        while (to > from && b[to - 1] == ' ') {
            to--;
        }
        boolean neg = false;
        if (from < to && b[from] == '-') {
            neg = true;
            from++;
        }
        if (from >= to || to - from > 18) {
            return Long.MIN_VALUE;
        }
        long n = 0;
        for (int i = from; i < to; i++) {
            int d = b[i] - '0';
            if (d < 0 || d > 9) {
                return Long.MIN_VALUE;
            }
            n = n * 10 + d;
        }
        return neg ? -n : n;
    }

    /** UTF-8 to String by hand; a malformed byte becomes U+FFFD. Control characters become spaces. */
    static String utf8(byte[] b, int from, int to) {
        char[] out = new char[to - from];
        int n = 0;
        int i = from;
        while (i < to) {
            int c = b[i] & 0xff;
            int need;
            int cp;
            if (c < 0x80) {
                need = 0;
                cp = c;
            } else if (c >= 0xc2 && c <= 0xdf) {
                need = 1;
                cp = c & 0x1f;
            } else if (c >= 0xe0 && c <= 0xef) {
                need = 2;
                cp = c & 0x0f;
            } else if (c >= 0xf0 && c <= 0xf4) {
                need = 3;
                cp = c & 0x07;
            } else {
                out[n++] = '\ufffd';
                i++;
                continue;
            }
            if (i + need >= to) {
                // the sequence runs past the end of the value
                out[n++] = '\ufffd';
                i++;
                continue;
            }
            boolean ok = true;
            for (int k = 1; k <= need; k++) {
                int cc = b[i + k] & 0xff;
                if ((cc & 0xc0) != 0x80) {
                    ok = false;
                    break;
                }
                cp = (cp << 6) | (cc & 0x3f);
            }
            if (!ok || (need == 2 && cp < 0x800) || (need == 3 && (cp < 0x10000 || cp > 0x10ffff))
                    || (cp >= 0xd800 && cp <= 0xdfff)) {
                out[n++] = '\ufffd';
                i++;
                continue;
            }
            i += need + 1;
            if (cp < 0x20 || cp == 0x7f) {
                out[n++] = ' ';
            } else if (cp < 0x10000) {
                out[n++] = (char) cp;
            } else {
                // a surrogate pair needs two chars; the array is long enough because
                // a four-byte sequence gave four slots
                cp -= 0x10000;
                out[n++] = (char) (0xd800 + (cp >> 10));
                out[n++] = (char) (0xdc00 + (cp & 0x3ff));
            }
        }
        return new String(out, 0, n);
    }
}
