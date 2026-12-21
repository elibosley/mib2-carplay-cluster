package cpnav;

import de.adi961.miblogger.MIBLogger;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.RandomAccessFile;

/**
 * Turn arrows while CarPlay runs over Wi-Fi.
 *
 * Over the cable libcpnav (inside mm-ipod) publishes the current turn at /ramdisk/pps/cpnav/rg and
 * CarPlayRoute draws it. Over Wi-Fi the iPhone talks to wlcpd instead, which passes the same two
 * messages on (0x5201 route, 0x5202 turn, 0x5204 lanes). This class turns them into the same
 * object, so everything behind it stays as it is. The decoding is libcpnav's on_rg_update,
 * on_maneuver and on_lanes.
 *
 * wlcpd writes two files:
 *   rg-sample.txt  one line for every message, with its bytes in hex. It is taken away (renamed,
 *                  read one round later, deleted), so none is missed and it never fills up.
 *   latest.bin     rewritten every half second while the iPhone's session lives. Only its head is
 *                  read: bytes 12..15 change with every write, bytes 24..31 with every session.
 *                  It does hold the last messages, but only 16, and an iPhone sends more at once.
 *
 * Plain Java 1.2, like the rest of the cluster add-on. A fault here ends this thread and costs
 * the arrows over Wi-Fi, nothing else.
 */
public final class WirelessRoute implements Runnable {
    private static final int IDLE_MS = 500;
    private static final int BUSY_MS = 100;
    /** wlcpd has stopped when latest.bin does not change for this long. */
    private static final int DEAD_MS = 3000;
    private static final int MAX_ERRORS = 20;
    private static final int MAX_LINES_BYTES = 1024 * 1024;
    private static final int NO_ANGLE = 1000;
    // libcpnav's LANE_SETS, LANE_TEXT, LANE_MAX, LANE_ANGLES
    private static final int LANE_SETS = 6;
    private static final int LANE_TEXT = 320;
    private static final int LANE_MAX = 16;
    private static final int LANE_ANGLES = 8;

    private static boolean started;

    private final File mailbox;
    private final File lines;
    private final File taken;
    private final File object;

    private final byte[] head = new byte[32];
    private byte[] last = new byte[32];
    private int quietMs;
    private int waits;
    private long lastTime = -1;
    private long seq = System.currentTimeMillis() & 0x3fffffffL;
    private boolean shown;
    private int logged;

    // libcpnav's g_rg and g_man
    private int state = -1;
    private long distNext;
    private long distDest;
    private long timeDest;
    private long eta;
    private int curIndex = -1;
    private int thenIndex = -1;
    private int distIndex = -1;
    private boolean haveNext;
    private boolean haveDest;
    private boolean haveTime;
    private byte[] road = new byte[0];
    private byte[] source = new byte[0];
    private final Turn[] turns = new Turn[16];
    // libcpnav's g_lane, g_lane_serial, g_lane_sel, g_lane_show
    private final int[] laneIndex = new int[LANE_SETS];
    private final long[] laneAge = new long[LANE_SETS];
    private final String[] laneText = new String[LANE_SETS];
    private long laneSerial;
    private int laneSel = -1;
    private boolean laneShow;

    private static final class Turn {
        int index;
        int type;
        int side = -1;
        int angle = NO_ANGLE;
        byte[] road = new byte[0];
        byte[] exit = new byte[0];
    }

    WirelessRoute(File mailbox, File lines, File object) {
        this.mailbox = mailbox;
        this.lines = lines;
        this.taken = new File(lines.getPath() + ".taken");
        this.object = object;
    }

    /** Called when the wireless menu package starts (WlHook.attach); more calls do nothing. */
    public static synchronized void start() {
        if (started) {
            return;
        }
        started = true;
        Thread t = new Thread(new WirelessRoute(new File("/ramdisk/pmcp-wl-rg/latest.bin"),
                new File("/ramdisk/wlcp/rg-sample.txt"), new File("/ramdisk/pps/cpnav/rg")), "cpnav-wireless");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    public void run() {
        log("wireless route: started");
        int errors = 0;
        int wait = IDLE_MS;
        while (errors < MAX_ERRORS) {
            try {
                Thread.sleep(wait);
                wait = this.poll(wait);
                errors = 0;
            } catch (Throwable t) {
                wait = IDLE_MS;
                if (++errors == 1) {
                    this.note("wireless route: " + t);
                }
            }
        }
        try {
            this.over();
        } catch (Throwable t) {
            // the cluster drops a route that is no longer updated
        }
        log("wireless route: " + errors + " failures in a row, switched off");
    }

    /** One round, elapsedMs after the one before. Returns the time to the next. */
    int poll(int elapsedMs) throws IOException {
        if (!this.alive(elapsedMs)) {
            this.over();
            this.lines.delete();
            this.taken.delete();
            return IDLE_MS;
        }
        this.take();
        return BUSY_MS;
    }

    private boolean alive(int elapsedMs) throws IOException {
        if (!this.mailbox.exists() || read(this.mailbox, this.head) < 32 || this.head[0] != 'R'
                || this.head[1] != 'G' || this.head[2] != 'M' || this.head[3] != '1') {
            return false;
        }
        boolean session = same(this.head, this.last, 24, 32);
        if (session && same(this.head, this.last, 12, 16)) {
            this.quietMs += elapsedMs;
            return this.quietMs < DEAD_MS;
        }
        if (!session) {
            this.note("wireless route: the iPhone's session has started");
            this.over();
            this.forget();
        }
        System.arraycopy(this.head, 0, this.last, 0, 32);
        this.quietMs = 0;
        return true;
    }

    /** The route is over for the cluster; what is known stays, in case wlcpd only paused. */
    private void over() throws IOException {
        if (this.shown) {
            this.publish(0);
            this.note("wireless route: ended");
        }
    }

    private void forget() {
        this.state = -1;
        this.distNext = this.distDest = this.timeDest = this.eta = 0;
        this.road = this.source = new byte[0];
        this.forgetRoute();
        this.forgetTurns();
        this.forgetLanes();
        this.lastTime = -1;
    }

    private void forgetLanes() {
        for (int i = 0; i < LANE_SETS; i++) {
            this.laneText[i] = null;
            this.laneIndex[i] = 0;
            this.laneAge[i] = 0;
        }
        this.laneSerial = 0;
        this.laneSel = -1;
        this.laneShow = false;
    }

    private String lanesShown() {
        if (!this.laneShow || this.laneSel < 0) {
            return "";
        }
        for (int i = 0; i < LANE_SETS; i++) {
            if (this.laneText[i] != null && this.laneIndex[i] == this.laneSel) {
                return this.laneText[i];
            }
        }
        return "";
    }

    private void forgetRoute() {
        this.curIndex = this.thenIndex = this.distIndex = -1;
        this.haveNext = this.haveDest = this.haveTime = false;
    }

    private void forgetTurns() {
        for (int i = 0; i < this.turns.length; i++) {
            this.turns[i] = null;
        }
    }

    private void take() throws IOException {
        boolean changed = false;
        if (this.taken.exists()) {
            long size = this.taken.length();
            byte[] b = new byte[size > MAX_LINES_BYTES ? MAX_LINES_BYTES : (int) size];
            int n = read(this.taken, b);
            // wlcpd may still be writing the last line: wait for its end, but not for ever
            if (n > 0 && b[n - 1] != '\n' && ++this.waits < 5) {
                return;
            }
            this.waits = 0;
            if (!this.taken.delete()) {
                throw new IOException("cannot delete " + this.taken);
            }
            changed = this.feed(b, n);
        }
        if (this.lines.exists() && !this.lines.renameTo(this.taken)) {
            throw new IOException("cannot rename " + this.lines);
        }
        if (changed || (!this.shown && active(this.state))) {
            this.publish(this.state);
        }
    }

    /** "t=MS ID len=N | fields | hex BYTES" per line; the fields can hold any text, the hex is last. */
    private boolean feed(byte[] b, int n) {
        boolean changed = false;
        int from = 0;
        while (from < n) {
            int to = from;
            while (to < n && b[to] != '\n') {
                to++;
            }
            int hex = to;
            while (hex > from && digit(b[hex - 1]) >= 0) {
                hex--;
            }
            int[] at = {from};
            long time = expect(b, at, to, "t=") ? number(b, at, to) : -1;
            if (time >= 0) {
                int id = expect(b, at, to, " 520") && at[0] < to ? b[at[0]++] - '0' : -1;
                long len = expect(b, at, to, " len=") ? number(b, at, to) : -1;
                if (time < this.lastTime) {
                    this.forget(); // a new session
                }
                this.lastTime = time;
                if ((id == 1 || id == 2 || id == 4) && len > 0 && to - hex == 2 * len && hex - from > 6
                        && b[hex - 1] == ' ' && b[hex - 2] == 'x') {
                    byte[] p = new byte[(int) len];
                    for (int i = 0; i < p.length; i++) {
                        p[i] = (byte) (digit(b[hex + 2 * i]) << 4 | digit(b[hex + 2 * i + 1]));
                    }
                    if (id == 1) {
                        this.route(p);
                        changed = true;
                    } else if (id == 2 ? this.turn(p) : this.lanes(p)) {
                        changed = true;
                    }
                } else if (id == 1 || id == 2 || id == 4) {
                    this.note("wireless route: a message came damaged");
                }
            }
            from = to + 1;
        }
        return changed;
    }

    private void route(byte[] p) {
        int was = this.state;
        boolean newDist = false;
        for (int at = 0; at + 4 <= p.length;) {
            int size = u16(p, at);
            int id = u16(p, at + 2);
            int v = at + 4;
            if (size < 4 || at + size > p.length) {
                break;
            }
            int n = size - 4;
            switch (id) {
                case 0x01: if (n >= 1) this.state = p[v] & 0xff; break;
                case 0x03: this.road = text(p, v, n, 96); break;
                case 0x05: if (n >= 8) this.eta = u64(p, v); break;
                case 0x06: if (n >= 8) { this.timeDest = u64(p, v); this.haveTime = true; } break;
                case 0x07: if (n >= 4) { this.distDest = u32(p, v); this.haveDest = true; } break;
                case 0x0a: if (n >= 4) { this.distNext = u32(p, v); this.haveNext = newDist = true; } break;
                case 0x0d:
                    this.curIndex = n >= 2 ? u16(p, v) : -1;
                    this.thenIndex = n >= 4 ? u16(p, v + 2) : -1;
                    break;
                case 0x10: this.laneSel = n >= 2 ? u16(p, v) : -1; break;
                case 0x12: if (n >= 1) this.laneShow = p[v] != 0; break;
                case 0x13: this.source = text(p, v, n, 64); break;
                default: break;
            }
            at += size;
        }
        if (this.curIndex >= 0) {
            // the distance to the turn just passed says nothing about the next one
            if (this.distIndex >= 0 && this.curIndex != this.distIndex && !newDist) {
                this.haveNext = false;
            }
            this.distIndex = this.curIndex;
        }
        if (this.state == 0 || this.state == 2) {
            this.forgetRoute();
            if (was != 0 && was != 2) {
                this.forgetTurns();
                this.forgetLanes();
            }
        }
        if (this.state != was) {
            this.note("wireless route: state " + this.state);
        }
    }

    private boolean turn(byte[] p) {
        Turn t = new Turn();
        boolean haveIndex = false;
        boolean haveType = false;
        for (int at = 0; at + 4 <= p.length;) {
            int size = u16(p, at);
            int id = u16(p, at + 2);
            int v = at + 4;
            if (size < 4 || at + size > p.length) {
                break;
            }
            int n = size - 4;
            switch (id) {
                case 0x01: if (n >= 2) { t.index = u16(p, v); haveIndex = true; } break;
                case 0x03: if (n >= 1) { t.type = p[v] & 0xff; haveType = true; } break;
                case 0x04: t.road = text(p, v, n, 96); break;
                case 0x08: if (n >= 1) t.side = p[v] & 0xff; break;
                case 0x0b:
                    if (n >= 2) {
                        int a = (short) u16(p, v);
                        if (a >= -180 && a <= 180) {
                            t.angle = a; // 1000 and -1000 mean none
                        }
                    }
                    break;
                case 0x0d: t.exit = text(p, v, n, 32); break;
                default: break;
            }
            at += size;
        }
        if (!haveIndex || !haveType) {
            return false;
        }
        this.turns[t.index & 15] = t;
        return true;
    }

    /** One lane (a group inside 0x5204 parameter 2) appended to t; false if it has no position or t is full. */
    private static boolean laneText(StringBuffer t, byte[] p, int from, int len) {
        int pos = -1;
        int status = 0;
        int hl = NO_ANGLE;
        int[] ang = new int[LANE_ANGLES];
        int nang = 0;
        for (int at = from; at + 4 <= from + len;) {
            int size = u16(p, at);
            int id = u16(p, at + 2);
            int v = at + 4;
            if (size < 4 || at + size > from + len) {
                break;
            }
            int n = size - 4;
            if (id == 0 && n >= 2) {
                pos = u16(p, v);
            } else if (id == 1 && n >= 1) {
                status = p[v] & 0xff;
            } else if (id == 2 && n >= 2 && nang < LANE_ANGLES) {
                ang[nang++] = (short) u16(p, v);
            } else if (id == 3 && n >= 2) {
                hl = (short) u16(p, v);
            }
            at += size;
        }
        if (pos < 0) {
            return false;
        }
        StringBuffer l = new StringBuffer();
        l.append(t.length() > 0 ? ";" : "").append(pos).append(',').append(status).append(',').append(hl).append(',');
        for (int i = 0; i < nang; i++) {
            l.append(i > 0 ? "/" : "").append(ang[i]);
        }
        if (t.length() + l.length() >= LANE_TEXT) {
            return false;
        }
        t.append(l.toString());
        return true;
    }

    private boolean lanes(byte[] p) {
        int index = -1;
        int count = 0;
        boolean ok = true;
        StringBuffer t = new StringBuffer();
        for (int at = 0; at + 4 <= p.length;) {
            int size = u16(p, at);
            int id = u16(p, at + 2);
            int v = at + 4;
            if (size < 4 || at + size > p.length) {
                break;
            }
            int n = size - 4;
            if (id == 1 && n >= 2) {
                index = u16(p, v);
            } else if (id == 2 && ok && (++count > LANE_MAX || !laneText(t, p, v, n))) {
                ok = false;
            }
            at += size;
        }
        if (index < 0) {
            return false;
        }
        int slot = -1;
        for (int i = 0; i < LANE_SETS && slot < 0; i++) {
            if (this.laneText[i] != null && this.laneIndex[i] == index) {
                slot = i;
            }
        }
        for (int i = 0; i < LANE_SETS && slot < 0; i++) {
            if (this.laneText[i] == null) {
                slot = i;
            }
        }
        if (slot < 0) {
            long oldest = Long.MAX_VALUE;
            for (int i = 0; i < LANE_SETS; i++) {
                if (this.laneIndex[i] != this.laneSel && this.laneAge[i] < oldest) {
                    oldest = this.laneAge[i];
                    slot = i;
                }
            }
        }
        if (slot < 0) {
            return false;
        }
        this.laneIndex[slot] = index;
        this.laneAge[slot] = ++this.laneSerial;
        this.laneText[slot] = ok ? t.toString() : "";
        return true;
    }

    private static boolean active(int state) {
        return state == 1 || state >= 3;
    }

    /** libcpnav's find_man. */
    private Turn find(int index) {
        Turn t = index < 0 ? null : this.turns[index & 15];
        return t != null && t.index == index ? t : null;
    }

    private void publish(int state) throws IOException {
        Turn t = this.find(this.curIndex);
        Turn then = this.find(this.thenIndex);
        ByteArrayOutputStream o = new ByteArrayOutputStream(512);
        this.seq++;
        // pid 0: no process to watch, this class says itself when the session is over
        put(o, "seq:n:" + this.seq + "\npid:n:0\nstate:n:" + state + "\nactive:n:" + (active(state) ? 1 : 0)
                + "\nman_index:n:" + this.curIndex + "\nman_type:n:" + (t == null ? -1 : t.type)
                + "\nside:n:" + (t == null ? -1 : t.side) + "\nangle:n:" + (t == null ? NO_ANGLE : t.angle)
                + "\ndist_next:n:" + (this.haveNext ? this.distNext : -1)
                + "\ndist_dest:n:" + (this.haveDest ? this.distDest : -1)
                + "\ntime_dest:n:" + (this.haveTime ? this.timeDest : -1) + "\neta:n:" + this.eta
                + "\nthen_type:n:" + (then == null ? -1 : then.type) + "\nthen_angle:n:" + (then == null ? NO_ANGLE : then.angle)
                + "\nroad::");
        o.write(this.road, 0, this.road.length);
        put(o, "\nnext_road::");
        if (t != null) {
            o.write(t.road, 0, t.road.length);
        }
        put(o, "\nexit::");
        if (t != null) {
            o.write(t.exit, 0, t.exit.length);
        }
        put(o, "\nsource::");
        o.write(this.source, 0, this.source.length);
        put(o, "\nlanes::" + this.lanesShown() + "\n");
        File dir = this.object.getParentFile();
        if (!dir.exists()) {
            dir.mkdir();
        }
        // not FileOutputStream: libcpnav opens the object without emptying it, so this does too
        RandomAccessFile f = new RandomAccessFile(this.object, "rw");
        try {
            f.write(o.toByteArray());
        } finally {
            f.close();
        }
        this.shown = active(state);
    }

    /** At most cap - 1 bytes of UTF-8, up to a NUL; controls become spaces; never half a character. */
    private static byte[] text(byte[] p, int from, int n, int cap) {
        byte[] d = new byte[cap];
        int i = 0;
        while (i < n && i + 1 < cap && p[from + i] != 0) {
            int c = p[from + i] & 0xff;
            d[i++] = c < 0x20 || c == 0x7f ? (byte) ' ' : (byte) c;
        }
        if (i < n && p[from + i] != 0 && i > 0) {
            int k = i - 1;
            while (k > 0 && (d[k] & 0xc0) == 0x80) {
                k--;
            }
            int lead = d[k] & 0xff;
            if (i - k < (lead >= 0xf0 ? 4 : lead >= 0xe0 ? 3 : lead >= 0xc0 ? 2 : 1)) {
                i = k;
            }
        }
        byte[] r = new byte[i];
        System.arraycopy(d, 0, r, 0, i);
        return r;
    }

    private static int u16(byte[] p, int at) {
        return (p[at] & 0xff) << 8 | (p[at + 1] & 0xff);
    }

    private static long u32(byte[] p, int at) {
        return (long) u16(p, at) << 16 | u16(p, at + 2);
    }

    private static long u64(byte[] p, int at) {
        return u32(p, at) << 32 | u32(p, at + 4);
    }

    private static int digit(byte c) {
        return c >= '0' && c <= '9' ? c - '0' : c >= 'a' && c <= 'f' ? c - 'a' + 10 : -1;
    }

    private static boolean expect(byte[] b, int[] at, int to, String s) {
        if (at[0] + s.length() > to) {
            return false;
        }
        for (int i = 0; i < s.length(); i++) {
            if (b[at[0] + i] != s.charAt(i)) {
                return false;
            }
        }
        at[0] += s.length();
        return true;
    }

    private static long number(byte[] b, int[] at, int to) {
        long n = 0;
        int from = at[0];
        while (at[0] < to && at[0] - from < 18 && b[at[0]] >= '0' && b[at[0]] <= '9') {
            n = n * 10 + b[at[0]++] - '0';
        }
        return at[0] == from ? -1 : n;
    }

    private static boolean same(byte[] a, byte[] b, int from, int to) {
        for (int i = from; i < to; i++) {
            if (a[i] != b[i]) {
                return false;
            }
        }
        return true;
    }

    private static int read(File f, byte[] b) throws IOException {
        FileInputStream in = new FileInputStream(f);
        try {
            int n = 0;
            while (n < b.length) {
                int r = in.read(b, n, b.length - n);
                if (r <= 0) {
                    break;
                }
                n += r;
            }
            return n;
        } finally {
            in.close();
        }
    }

    private static void put(ByteArrayOutputStream o, String s) {
        for (int i = 0; i < s.length(); i++) {
            o.write(s.charAt(i));
        }
    }

    /** Log lines that can repeat with every route: enough of them to see what happened. */
    private void note(String message) {
        if (++this.logged <= 200) {
            log(message);
        }
    }

    private static void log(String message) {
        try {
            MIBLogger.getInstance().info(message);
        } catch (Throwable t) {
            // no log
        }
    }
}
