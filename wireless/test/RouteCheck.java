package cpnav;

import java.io.*;
import java.nio.file.*;
import java.util.*;

/** WirelessRoute against libcpnav's decoder (rgfeed.c), and its own rules about sessions. */
public final class RouteCheck {
    static int checks, failed;
    static File box, lines, object;

    static void eq(Object got, Object want, String what) {
        checks++;
        if (!got.equals(want) && failed++ < 10) System.out.println("FAIL " + what + "\n  got  " + got + "\n  want " + want);
    }
    static byte[] get(File f) throws IOException { return f.exists() ? Files.readAllBytes(f.toPath()) : new byte[0]; }
    static void set(File f, byte[] b) throws IOException { Files.write(f.toPath(), b); }
    static void add(File f, byte[] b) throws IOException { Files.write(f.toPath(), b, StandardOpenOption.CREATE, StandardOpenOption.APPEND); }
    /** The object without its counter and process id, as a plain string of its bytes; "" if there is none. */
    static String rg(byte[] b) { return new String(b, java.nio.charset.StandardCharsets.ISO_8859_1).replaceFirst("^seq:n:\\d+\npid:n:\\d+\n", ""); }
    static WirelessRoute fresh(File dir) throws IOException {
        for (File f : new File[] {box, lines, object, new File(lines + ".taken")}) f.delete();
        return new WirelessRoute(box, lines, object);
    }
    static int serial;
    static byte[] beat(byte[] h) { h = h.clone(); h[12] = (byte) ++serial; h[13] = (byte) (serial >> 8); h[14] = 77; return h; }

    public static void main(String[] a) throws Exception {
        File in = new File(a[0]), dir = Files.createTempDirectory("route").toFile();
        box = new File(dir, "latest.bin"); lines = new File(dir, "rg-sample.txt"); object = new File(dir, "cpnav/rg");
        List<Integer> ends = new ArrayList<Integer>();
        for (String l : Files.readAllLines(Paths.get(a[1]))) ends.add(Integer.valueOf(l.substring(l.lastIndexOf(' ') + 1)));

        // each message by itself: the same object as over the cable
        WirelessRoute w = fresh(dir);
        int compared = 0, step = 1, withLanes = 0;
        for (int end : ends) {
            for (; step <= end; step++) {
                // wlcpd leaves a damaged message out of latest.bin: then only its next heartbeat comes
                byte[] b = get(new File(in, step + ".bin"));
                set(box, b.length > 0 ? b : beat(get(box)));
                add(lines, get(new File(in, step + ".lines")));
                object.delete();
                w.poll(100);
                w.poll(100);
                byte[] want = get(new File(in, step + ".rg"));
                if (want.length > 0) { eq(rg(get(object)), rg(want), "message " + step); compared++; if (!rg(want).contains("\nlanes::\n")) withLanes++; }
                RgState s = RgParser.parse(get(object), (int) object.length());
                if (want.length > 0) eq(Integer.valueOf(s.pid), Integer.valueOf(0), "pid");
            }
            boolean active = rg(get(object)).contains("active:n:1");
            box.delete();
            w.poll(500);
            eq(Boolean.valueOf(active && !rg(get(object)).startsWith("state:n:0\nactive:n:0\n")), Boolean.FALSE, "route over with the session at " + step);
        }

        // a whole session in one go, also right behind the session before it
        for (int skip = 0; skip < ends.size() - 1; skip++) {
            w = fresh(dir);
            int from = skip == 0 ? 1 : ends.get(skip - 1) + 1, to = ends.get(skip + 1);
            String want = "";
            for (int i = from; i <= to; i++) {
                add(lines, get(new File(in, i + ".lines")));
                if (new File(in, i + ".rg").exists()) want = rg(get(new File(in, i + ".rg")));
            }
            set(box, beat(get(new File(in, from + ".bin"))));
            w.poll(100);
            w.poll(100);
            eq(rg(get(object)), want, "sessions " + skip + " and " + (skip + 1) + " at once");
        }

        // half a line waits for its end; wlcpd stopping, pausing and coming back
        byte[] head = get(new File(in, "1.bin"));
        String route = "t=5 5201 len=5 | 1=1 | hex 0005000101\n", turn = "t=9 5202 len=11 | 1=3 3=2 | hex 00060001000300050003" + "02\n";
        w = fresh(dir);
        set(box, beat(head));
        add(lines, route.substring(0, 20).getBytes());
        w.poll(100);
        w.poll(100);
        eq(Boolean.valueOf(object.exists()), Boolean.FALSE, "half a line");
        add(new File(lines + ".taken"), route.substring(20).getBytes());
        set(box, beat(head));
        w.poll(100);
        eq(rg(get(object)).substring(0, 19), "state:n:1\nactive:n:", "the rest of the line");
        for (int t = 0; t < 2900; t += 100) w.poll(100);
        eq(rg(get(object)).substring(0, 20), "state:n:1\nactive:n:1", "quiet for less than 3 s");
        w.poll(100);
        eq(rg(get(object)).substring(0, 20), "state:n:0\nactive:n:0", "quiet for 3 s");
        long seq = RgParser.parse(get(object), (int) object.length()).seq;
        for (int t = 0; t < 2000; t += 500) w.poll(500);
        eq(Long.valueOf(RgParser.parse(get(object), (int) object.length()).seq), Long.valueOf(seq), "and says so once");
        set(box, beat(head));
        w.poll(500);
        eq(rg(get(object)).substring(0, 20), "state:n:1\nactive:n:1", "wlcpd is back");
        // a message with a wrong length is left out, and so is anything that is no message
        add(lines, ("t=7 5201 len=6 | 1=0 | hex 0005000100\nrubbish\n\nt= 5201\nt=8 5209 len=1 | hex 00\n" + turn).getBytes());
        w.poll(100);
        w.poll(100);
        eq(rg(get(object)).substring(0, 20), "state:n:1\nactive:n:1", "damaged lines");
        // nothing there at all: nothing written
        w = fresh(dir);
        eq(Integer.valueOf(w.poll(500)), Integer.valueOf(500), "idle");
        add(lines, route.getBytes());
        w.poll(500);
        eq(Boolean.valueOf(object.exists() || lines.exists()), Boolean.FALSE, "lines without a session");

        if (compared < 1500) eq(Integer.valueOf(compared), "at least 1500", "messages compared");
        if (withLanes < 50) eq(Integer.valueOf(withLanes), "at least 50", "objects with lanes shown");
        System.out.println((failed == 0 ? "ROUTE_CHECK_OK " : "ROUTE_CHECK_FAILED ") + checks + " checks, " + compared + " messages as over the cable, " + withLanes + " with lanes");
        System.exit(failed == 0 ? 0 : 1);
    }
}
