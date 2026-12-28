package cpnav;

import de.adi961.miblogger.MIBLogger;
import de.vw.mib.asl.internal.androidauto.target.NavigationHandler;
import de.vw.mib.bap.mqbab2.common.api.APIFactory;
import de.vw.mib.genericevents.AbstractTarget;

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
 * "the phone is guiding" (PhoneGuiding.active). Remaining distance and travel time
 * go through Arrival.
 *
 * Runs on the Android Auto target's own thread: the timer event arrives through
 * AndroidAutoTarget.gotEvent, like the unit's other target timers. Every call is
 * wrapped; after MAX_ERRORS failures in a row it switches itself off and clears
 * the cluster, so a fault here costs the arrows and nothing else.
 *
 * It also tells lsd.sh that the HMI runs with the add-on: lsd.sh counts HMI
 * starts in /mnt/ota/cpnav/hmi_starts and starts stock after 3 starts that never
 * reported in. The report (the count back to 0) goes out once the timer has run
 * HEALTHY_TICKS times, about 30 s after the Android Auto target started, so an HMI
 * that keeps restarting soon after it comes up is counted. Both jars do this; the
 * track-text-only jar runs the timer for nothing else and stops it after the report.
 */
public final class CarPlayRoute implements RouteTracker.Sink {
    /** Timer event id: unused by the Android Auto target's handlers (they switch on others). */
    public static final int TIMER_EVENT = 100090;
    private static final long TICK_MS = 500;
    private static final String RG_PATH = "/ramdisk/pps/cpnav/rg";
    private static final String STARTS_PATH = "/mnt/ota/cpnav/hmi_starts";
    private static final int MAX_ERRORS = 20;
    /** Timer ticks before the HMI start counts as good: 60 x 500 ms = 30 s. */
    private static final int HEALTHY_TICKS = 60;

    private static CarPlayRoute instance;
    private static volatile boolean guiding;

    private final AbstractTarget owner;
    private final NavigationHandler handler;
    private final boolean routes;
    private final RouteTracker tracker;
    private final byte[] buf = new byte[4096];
    private int ticks;
    private int errorsInRow;
    private int errorsLogged;
    private boolean procCheckWarned;
    private String lastDiag = "";
    /** the last turn sent, for the street line again when the speed on it changes (ClusterSpeed); null: none */
    private String lastRoad, lastExit, lastSent;
    private TurnMap.Turn lastTurn, lastThen;

    private CarPlayRoute(AbstractTarget owner, NavigationHandler handler, boolean routes) {
        this.owner = owner;
        this.handler = handler;
        this.routes = routes;
        this.tracker = new RouteTracker(this);
    }

    /** True while a CarPlay route is shown on the cluster; read by PhoneGuiding on other threads. */
    public static boolean guiding() {
        return guiding;
    }

    /**
     * Called once from AndroidAutoTarget.startup().
     *
     * @param routes false in the track-text-only jar: the timer then only reports
     *               the HMI start as good and stops
     */
    public static synchronized void start(AbstractTarget owner, NavigationHandler handler, boolean routes) {
        if (instance != null) {
            return;
        }
        try {
            CarPlayRoute next = new CarPlayRoute(owner, handler, routes);
            instance = next;
            owner.startTimer(TIMER_EVENT, TICK_MS, true);
            log0("CarPlay route: started" + (routes ? ", reading " + RG_PATH + " every " + TICK_MS + " ms"
                    : " (track text only: reports the HMI start, no arrows)"));
        } catch (Throwable t) {
            instance = null;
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
        if (this.ticks == HEALTHY_TICKS) {
            markHealthy();
            if (!this.routes) {
                this.switchOff(null);
                return;
            }
        }
        if (!this.routes) {
            return;
        }
        if ((this.ticks & 3) == 0) {
            FastStart.tick();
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
            ClusterSpeed.tick(now);
            this.speedOnStreet();
            this.errorsInRow = 0;
        } catch (Throwable t) {
            // the tracker records a cluster call only once it went through, so the next
            // tick tries the same call again
            ++this.errorsInRow;
            if (++this.errorsLogged <= 20) {
                log("CarPlay route: tick failed " + t);
            }
            if (this.errorsInRow >= MAX_ERRORS) {
                log("CarPlay route: " + this.errorsInRow + " failures in a row, switching off");
                this.switchOff("switched off after failures");
            }
        }
    }

    /** Stops the timer for good; ends a shown route with reason (null: none can be shown). */
    private void switchOff(String reason) {
        synchronized (CarPlayRoute.class) {
            if (instance == this) {
                instance = null;
            }
        }
        try {
            this.owner.stopTimer(TIMER_EVENT);
        } catch (Throwable t) {
            // nothing more to do
        }
        if (reason != null) {
            this.end(reason);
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
        this.lastTurn = null;
        Arrival.set(-1, -1, 0);
        guiding = true; // first, so the cluster functions woken below see it
        boolean ok = false;
        try {
            this.handler.phoneRouteStarted();
            ok = true;
        } finally {
            if (!ok) {
                guiding = false; // the tracker tries the start again next tick
            }
        }
    }

    public void turn(String road, String exit, TurnMap.Turn t, TurnMap.Turn then) {
        String shown = ClusterSpeed.road(road);
        this.lastTurn = null;
        this.handler.carPlayTurn(shown, exit, t, then);
        this.lastRoad = road;
        this.lastExit = exit;
        this.lastTurn = t;
        this.lastThen = then;
        this.lastSent = shown;
    }

    /** The same turn again with the street line as ClusterSpeed has it now, when that changed. */
    private void speedOnStreet() {
        if (!guiding || this.lastTurn == null) {
            return;
        }
        String shown = ClusterSpeed.road(this.lastRoad);
        if (!shown.equals(this.lastSent)) {
            this.handler.carPlayTurn(shown, this.lastExit, this.lastTurn, this.lastThen);
            this.lastSent = shown;
        }
    }

    public void distance(int meters) {
        this.handler.carPlayDistance(meters);
    }

    public void destination(int meters, int seconds, long eta) {
        Arrival.set(meters, seconds, eta);
        this.handler.carPlayDestinationChanged();
    }

    public void lanes(String lanes) {
        Lanes.show(lanes);
    }

    public void stopped(String reason) {
        this.lastTurn = null;
        try {
            // while the flag is still on, so the empty arrow and distance go out (fork #70)
            this.handler.clearBeforeNativeFocus();
        } finally {
            guiding = false;
            Lanes.clear();
            this.handler.phoneRouteStopped();
        }
    }

    public void handedOver() {
        this.lastTurn = null;
        guiding = false;
        Lanes.clear(); // the car's own lanes again
        this.handler.carRouteTookOver();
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

    /** The car's own navigation guides a route (1) or works one out (2); nothing of ours sets this. */
    private static boolean nativeGuiding() {
        try {
            int state = APIFactory.getAPIFactory().getNavigationService().getRouteGuidanceState();
            return state == 1 || state == 2;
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

    private static void log0(String message) {
        try {
            MIBLogger.getInstance().info(message);
        } catch (Throwable t) {
            // logging must never break the target
        }
    }
}
