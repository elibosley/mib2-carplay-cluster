package cpnav;

import de.adi961.miblogger.MIBLogger;
import de.vw.mib.asl.internal.androidauto.target.NavigationHandler;
import de.vw.mib.bap.mqbab2.common.api.APIFactory;
import de.vw.mib.genericevents.AbstractTarget;
import org.dsi.ifc.androidauto2.Constants;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;

/**
 * CarPlay turn arrows on the cluster.
 *
 * libcpnav (inside mm-ipod) asks the iPhone for route guidance and publishes the
 * current turn at /ramdisk/pps/cpnav/rg. Every half second this class reads it
 * and hands it to the same NavigationHandler that draws Android Auto's turns, so
 * the cluster functions (RG status, arrow, distance) take the CarPlay route as
 * "the phone is guiding" (PhoneGuiding.active).
 *
 * Runs on the Android Auto target's own thread: the timer event arrives through
 * AndroidAutoTarget.gotEvent, like the unit's other target timers. Every call is
 * wrapped; after MAX_ERRORS failures it switches itself off and clears the
 * cluster, so a fault here costs the arrows and nothing else.
 *
 * It also tells lsd.sh that the HMI came up with the add-on: lsd.sh counts HMI
 * starts in /mnt/ota/cpnav/hmi_starts and starts stock after 3 starts in which
 * this never ran. start() resets the count: reaching it means the VM started with
 * the jar and the Android Auto target (a replaced class) loaded and started.
 */
public final class CarPlayRoute implements RouteTracker.Sink {
    /** Timer event id: unused by the Android Auto target's handlers (they switch on others). */
    public static final int TIMER_EVENT = 100090;
    private static final long TICK_MS = 500;
    private static final String RG_PATH = "/ramdisk/pps/cpnav/rg";
    private static final String STARTS_PATH = "/mnt/ota/cpnav/hmi_starts";
    private static final int MAX_ERRORS = 20;

    private static CarPlayRoute instance;
    private static volatile boolean guiding;

    private final AbstractTarget owner;
    private final NavigationHandler handler;
    private final RouteTracker tracker;
    private final byte[] buf = new byte[4096];
    private int ticks;
    private int errors;
    private boolean procCheckWarned;
    private String lastDiag = "";

    private CarPlayRoute(AbstractTarget owner, NavigationHandler handler) {
        this.owner = owner;
        this.handler = handler;
        this.tracker = new RouteTracker(this);
    }

    /** True while a CarPlay route is shown on the cluster; read by PhoneGuiding on other threads. */
    public static boolean guiding() {
        return guiding;
    }

    /** Called once from AndroidAutoTarget.startup(). */
    public static synchronized void start(AbstractTarget owner, NavigationHandler handler) {
        if (instance != null) {
            return;
        }
        markHealthy();
        try {
            String bad = constantsDiffer();
            if (bad != null) {
                log0("CarPlay route: not started, the unit's turn constants differ (" + bad + ")");
                return;
            }
            CarPlayRoute next = new CarPlayRoute(owner, handler);
            owner.startTimer(TIMER_EVENT, TICK_MS, true);
            instance = next;
            log0("CarPlay route: started, reading " + RG_PATH + " every " + TICK_MS + " ms");
        } catch (Throwable t) {
            log0("CarPlay route: start failed " + t);
        }
    }

    /** Called from AndroidAutoTarget.shutdown(). */
    public static synchronized void stop() {
        CarPlayRoute old = instance;
        instance = null;
        if (old == null) {
            return;
        }
        try {
            old.owner.stopTimer(TIMER_EVENT);
        } catch (Throwable t) {
            // the target is going away
        }
        old.end("HMI shutdown");
    }

    /** The timer event, from AndroidAutoTarget.gotEvent. */
    public static void tick() {
        CarPlayRoute me;
        synchronized (CarPlayRoute.class) {
            me = instance;
        }
        if (me != null) {
            try {
                me.onTick();
            } catch (Throwable t) {
                // never into the target's event loop
            }
        }
    }

    private void onTick() {
        if (++this.ticks == 1) {
            log("CarPlay route: timer running");
        }
        try {
            // the timer is the clock: the system clock jumps when the car sets the time
            long now = this.ticks * TICK_MS;
            RgState s = read();
            boolean alive = s == null || s.pid <= 0 || processExists(s.pid);
            if ((this.ticks & 3) == 0) {
                this.diagnostics(s);
            }
            if (s == null && !this.tracker.guiding()) {
                return; // nothing published yet: no CarPlay route since the last boot
            }
            this.tracker.update(s, alive, nativeGuiding(), now);
        } catch (Throwable t) {
            if (++this.errors <= 5) {
                log("CarPlay route: tick failed " + t);
            }
            if (this.errors >= MAX_ERRORS) {
                log("CarPlay route: " + this.errors + " failures, switching off");
                synchronized (CarPlayRoute.class) {
                    if (instance == this) {
                        instance = null;
                    }
                }
                try {
                    this.owner.stopTimer(TIMER_EVENT);
                } catch (Throwable t2) {
                    // nothing more to do
                }
                this.end("switched off after failures");
            }
        }
    }

    /** Ends a shown route without the tracker (shutdown or failures). */
    private void end(String reason) {
        if (!guiding) {
            return;
        }
        try {
            this.stopped(reason);
        } catch (Throwable t) {
            guiding = false;
            log("CarPlay route: clearing the cluster failed " + t);
        }
        log("CarPlay route ended: " + reason);
    }

    // ---- RouteTracker.Sink: the cluster

    public void started() {
        guiding = true; // first, so the cluster functions woken below see it
        this.handler.phoneRouteStarted();
    }

    public void turn(String road, TurnMap.Turn t) {
        this.handler.carPlayTurn(road, t.side, t.event, t.angle, t.number);
    }

    public void distance(int meters) {
        this.handler.handleUpdateNextTurnDistanceEvent(meters, -1);
    }

    public void stopped(String reason) {
        try {
            // while the flag is still on, so the empty arrow and distance go out (fork #70)
            this.handler.clearBeforeNativeFocus();
        } finally {
            guiding = false;
            this.handler.phoneRouteStopped();
        }
    }

    public void log(String line) {
        log0(line);
    }

    // ---- unit access

    private RgState read() {
        File f = new File(RG_PATH);
        if (!f.exists()) {
            return null;
        }
        FileInputStream in = null;
        try {
            in = new FileInputStream(f);
            // one read: PPS hands over the whole object in a single read
            int n = in.read(this.buf, 0, this.buf.length);
            return RgParser.parse(this.buf, n);
        } catch (Throwable t) {
            return null;
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (Throwable t) {
                    // ignore
                }
            }
        }
    }

    private boolean processExists(int pid) {
        if (new File("/proc/" + pid).exists()) {
            return true;
        }
        if (!this.procCheckWarned) {
            this.procCheckWarned = true;
            log("CarPlay route: /proc/" + pid + " not found (mm-ipod gone?)");
        }
        return false;
    }

    private static boolean nativeGuiding() {
        try {
            return APIFactory.getAPIFactory().getNavigationService().getRouteGuidanceState() == 1;
        } catch (Throwable t) {
            return false;
        }
    }

    /** Logs the stock CarPlay flags and the car's own guidance whenever they change. */
    private void diagnostics(RgState s) {
        String d;
        try {
            d = "carplay active " + APIFactory.getAPIFactory().getCarPlayService().isCarPlayActive()
                    + ", stock carplay guidance " + APIFactory.getAPIFactory().getCarPlayService().isCarPlayRouteGuidanceActive()
                    + ", car guidance state " + APIFactory.getAPIFactory().getNavigationService().getRouteGuidanceState()
                    + ", route object " + (s == null ? "none" : "state " + s.state + " pid " + s.pid);
        } catch (Throwable t) {
            d = "flags unreadable: " + t;
        }
        if (!d.equals(this.lastDiag)) {
            this.lastDiag = d;
            log("CarPlay route: " + d);
        }
    }

    /** The HMI runs with the add-on: lsd.sh may load it again next time. */
    private static void markHealthy() {
        FileOutputStream out = null;
        try {
            if (!new File(STARTS_PATH).getParentFile().isDirectory()) {
                return;
            }
            out = new FileOutputStream(STARTS_PATH);
            out.write(new byte[] { '0', '\n' });
            log0("CarPlay route: HMI start counted as good");
        } catch (Throwable t) {
            log0("CarPlay route: could not reset " + STARTS_PATH + ": " + t);
        } finally {
            if (out != null) {
                try {
                    out.close();
                } catch (Throwable t) {
                    // ignore
                }
            }
        }
    }

    /** null if TurnMap's numbers match the unit's Constants, else the first that differs. */
    private static String constantsDiffer() {
        int[][] pairs = new int[][] {
            { TurnMap.SIDE_LEFT, Constants.NAVIGATIONTURNSIDE_LEFT },
            { TurnMap.SIDE_RIGHT, Constants.NAVIGATIONTURNSIDE_RIGHT },
            { TurnMap.SIDE_UNSPECIFIED, Constants.NAVIGATIONTURNSIDE_UNSPECIFIED },
            { TurnMap.EV_UNKNOWN, Constants.NAVIGATIONTURNEVENT_UNKNOWN },
            { TurnMap.EV_DEPART, Constants.NAVIGATIONTURNEVENT_DEPART },
            { TurnMap.EV_SLIGHT_TURN, Constants.NAVIGATIONTURNEVENT_SLIGHT_TURN },
            { TurnMap.EV_TURN, Constants.NAVIGATIONTURNEVENT_TURN },
            { TurnMap.EV_SHARP_TURN, Constants.NAVIGATIONTURNEVENT_SHARP_TURN },
            { TurnMap.EV_U_TURN, Constants.NAVIGATIONTURNEVENT_U_TURN },
            { TurnMap.EV_ON_RAMP, Constants.NAVIGATIONTURNEVENT_ON_RAMP },
            { TurnMap.EV_OFF_RAMP, Constants.NAVIGATIONTURNEVENT_OFF_RAMP },
            { TurnMap.EV_ROUNDABOUT_ENTER, Constants.NAVIGATIONTURNEVENT_ROUNDABOUT_ENTER },
            { TurnMap.EV_ROUNDABOUT_EXIT, Constants.NAVIGATIONTURNEVENT_ROUNDABOUT_EXIT },
            { TurnMap.EV_ROUNDABOUT_ENTER_AND_EXIT, Constants.NAVIGATIONTURNEVENT_ROUNDABOUT_ENTER_AND_EXIT },
            { TurnMap.EV_STRAIGHT, Constants.NAVIGATIONTURNEVENT_STRAIGHT },
            { TurnMap.EV_FERRY_BOAT, Constants.NAVIGATIONTURNEVENT_FERRY_BOAT },
            { TurnMap.EV_DESTINATION, Constants.NAVIGATIONTURNEVENT_DESTINATION },
        };
        for (int i = 0; i < pairs.length; i++) {
            if (pairs[i][0] != pairs[i][1]) {
                return "entry " + i + ": " + pairs[i][0] + " != " + pairs[i][1];
            }
        }
        return null;
    }

    private static void log0(String message) {
        try {
            MIBLogger.getInstance().info(message);
        } catch (Throwable t) {
            // logging must never break the target
        }
    }
}
