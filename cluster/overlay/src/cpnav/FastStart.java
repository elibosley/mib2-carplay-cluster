package cpnav;

import de.adi961.miblogger.MIBLogger;
import de.vw.mib.asl.framework.internal.startupv7r.model.AbstractWorkUnit;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.util.StringTokenizer;

/**
 * CarPlay earlier after a start of the unit. Off unless tools/unit-ssh.sh fast-start turns it on.
 *
 * The HMI starts its parts one after the other, from a list of 76. CarPlay (47) comes after the
 * car's navigation (38..42, about 12 s) and speech (43..46, about 5 s), although it uses neither
 * to start; it is then up about 39 s after power on. Level 1 moves CarPlay's part in front of the
 * navigation. Level 2 also moves the TV tuner (22), which this unit waits 3 to 5 s for, behind
 * speech. No part is left out, and each still comes after the part it names as its condition.
 *
 * The build adds the call to order() where the unit has just read its list. Order and names are
 * checked first: a list that is not MU1427's stays as it is.
 *
 * /mnt/ota/cpnav/fast_start holds "state level count":
 *   try       the next start is a trial, once: "tried" is written before anything is moved, so
 *             the start after it is the factory's whatever happens
 *   finished  the trial got to the end of the list; starts are the factory's until "on"
 *   on        every start; count is the starts in a row that did not get to the end of the
 *             list. After 3 it says "gaveup" and starts are the factory's.
 *   refused   the list was not the one expected
 */
public final class FastStart {
    private static final String STATE_PATH = "/mnt/ota/cpnav/fast_start";
    private static final int MAX_UNFINISHED = 3;
    private static final int UNITS = 76;
    // numbers in the unit's list, which starts at 1
    private static final int RECORDER = 21;
    private static final int TV = 22;
    private static final int BAP = 23;
    private static final int TESTMODE = 37;
    private static final int NAV_FIRST = 38;
    private static final int SPEECH = 46;
    private static final int CARPLAY = 47;
    private static final int SPEECH_CONTEXTS = 48;

    /** The level this start runs with, 0 for the factory's order. */
    private static volatile int level;
    private static volatile boolean keepOn;
    private static volatile String note;

    private FastStart() {
    }

    /** Called with the unit's list, complete and linked, before the first part starts. Returns it. */
    public static AbstractWorkUnit[] order(AbstractWorkUnit[] units) {
        try {
            begin(units);
        } catch (Throwable t) {
            note = "fast start: " + t;
        }
        return units;
    }

    private static void begin(AbstractWorkUnit[] units) throws Exception {
        String line = read();
        if (line == null) {
            return;
        }
        StringTokenizer t = new StringTokenizer(line);
        String state = t.hasMoreTokens() ? t.nextToken() : "";
        boolean on = state.equals("on");
        if (!on && !state.equals("try")) {
            return;
        }
        int wanted = Integer.parseInt(t.nextToken());
        int unfinished = Integer.parseInt(t.nextToken());
        if (wanted != 1 && wanted != 2) {
            return;
        }
        if (on && unfinished >= MAX_UNFINISHED) {
            write("gaveup " + wanted + " " + unfinished);
            note = "fast start: off, " + unfinished + " starts in a row did not finish";
            return;
        }
        if (!stock(units)) {
            write("refused " + wanted + " 0");
            note = "fast start: not the list expected, order unchanged";
            return;
        }
        String next = on ? "on " + wanted + " " + (unfinished + 1) : "tried " + wanted + " 0";
        write(next);
        if (!next.equals(read())) {
            note = "fast start: cannot write " + STATE_PATH + ", order unchanged";
            return;
        }
        move(units, wanted);
        keepOn = on;
        level = wanted;
        note = "fast start: level " + wanted + (on ? "" : ", trial");
    }

    /** The names and links this class relies on are the factory's. */
    static boolean stock(AbstractWorkUnit[] u) {
        if (u == null || u.length != UNITS) {
            return false;
        }
        for (int i = 0; i < UNITS; i++) {
            if (u[i] == null || u[i].getNextWorkUnitInStandardOrder() != (i + 1 < UNITS ? u[i + 1] : null)) {
                return false;
            }
        }
        return named(u, RECORDER, "WORKUNIT_MEDIA_RECORDER__HIGH_ESO") && named(u, TV, "WORKUNIT_TVTUNER__HIGH_GENERIC")
                && named(u, BAP, "WORKUNIT_BAP__GENERIC") && named(u, TESTMODE, "WORKUNIT_TESTMODE__GENERIC")
                && named(u, NAV_FIRST, "WORKUNIT_SPEECH_TTS_DOMAIN_AND_NAV_DOMAIN_BEFORE_NAV__HIGH_ESO")
                && named(u, SPEECH, "WORKUNIT_SPEECH_ALL__HIGH_ESO")
                && named(u, CARPLAY, "WORKUNIT_SMARTPHONE_INTEGRATION_HIGH")
                && named(u, SPEECH_CONTEXTS, "WORKUNIT_SPEECH_COMMON_CONTEXTS")
                && u[CARPLAY - 1].getNecessaryPreconditionWorkUnit() == u[SPEECH - 1];
    }

    private static boolean named(AbstractWorkUnit[] u, int number, String name) {
        return name.equals(u[number - 1].getContextNameForDebugPurposes());
    }

    /** Links only: the array keeps its order, which the unit's own tables refer to. */
    static void move(AbstractWorkUnit[] u, int wanted) {
        u[TESTMODE - 1].setNextWorkUnitInStandardOrder(u[CARPLAY - 1]);
        u[CARPLAY - 1].setNextWorkUnitInStandardOrder(u[NAV_FIRST - 1]);
        u[CARPLAY - 1].setNecessaryPreconditionWorkUnit(u[TESTMODE - 1]);
        if (wanted == 2) {
            u[RECORDER - 1].setNextWorkUnitInStandardOrder(u[BAP - 1]);
            u[SPEECH - 1].setNextWorkUnitInStandardOrder(u[TV - 1]);
            u[TV - 1].setNextWorkUnitInStandardOrder(u[SPEECH_CONTEXTS - 1]);
        } else {
            u[SPEECH - 1].setNextWorkUnitInStandardOrder(u[SPEECH_CONTEXTS - 1]);
        }
    }

    /** Every 2 s from CarPlayRoute's timer: writes down that the start got to the end of the list. */
    static void tick() {
        String n = note;
        if (n != null) {
            // not logged from order(): the log is not up that early
            note = null;
            log(n);
        }
        int l = level;
        if (l == 0) {
            return;
        }
        try {
            if (startupDone()) {
                level = 0;
                write((keepOn ? "on " : "finished ") + l + " 0");
                log("fast start: the start is complete");
            }
        } catch (Throwable t) {
            level = 0;
            log("fast start: cannot tell whether the start is complete: " + t);
        }
    }

    private static boolean startupDone() throws Exception {
        Field f = Class.forName("de.vw.mib.asl.framework.internal.startupv7r.StartupServiceManager")
                .getDeclaredField("startupDone");
        f.setAccessible(true);
        return f.getBoolean(null);
    }

    /** The first line of the file, null if there is none. */
    private static String read() throws Exception {
        File f = new File(STATE_PATH);
        if (!f.exists()) {
            return null;
        }
        FileInputStream in = new FileInputStream(f);
        try {
            byte[] b = new byte[64];
            int n = in.read(b);
            int end = 0;
            while (end < n && b[end] != '\n' && b[end] != '\r') {
                end++;
            }
            return new String(b, 0, end);
        } finally {
            in.close();
        }
    }

    private static void write(String line) throws Exception {
        FileOutputStream out = new FileOutputStream(STATE_PATH);
        try {
            out.write((line + "\n").getBytes());
            out.getFD().sync();
        } finally {
            out.close();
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
