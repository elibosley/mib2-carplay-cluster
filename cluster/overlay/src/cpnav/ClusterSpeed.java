package cpnav;

import de.adi961.miblogger.MIBLogger;
import de.vw.mib.asl.framework.api.dsiproxy.DSIProxy;
import de.vw.mib.asl.framework.internal.framework.ServiceManager;
import de.vw.mib.asl.framework.internal.framework.dsi.util.Constants;
import de.vw.mib.asl.framework.internal.framework.dsi.util.Utils;
import de.vw.mib.asl.internal.impl.system.SystemServicesProvider;
import org.dsi.ifc.base.DSIListener;
import org.dsi.ifc.carvehiclestates.DSICarVehicleStates;
import org.dsi.ifc.carvehiclestates.DSICarVehicleStatesListener;
import org.dsi.ifc.carvehiclestates.DynamicVehicleInfoHighFrequent;
import org.dsi.ifc.carvehiclestates.DynamicVehicleInfoHighFrequentViewOptions;
import org.dsi.ifc.carvehiclestates.DynamicVehicleInfoMidFrequent;
import org.dsi.ifc.carvehiclestates.DynamicVehicleInfoMidFrequentViewOptions;
import org.dsi.ifc.carvehiclestates.DynamicVehicleInfoSCR;
import org.dsi.ifc.carvehiclestates.KeyData;
import org.dsi.ifc.carvehiclestates.OilLevelData;
import org.dsi.ifc.carvehiclestates.SemiStaticDataViewOptions;
import org.dsi.ifc.carvehiclestates.SemiStaticVehicleData;
import org.dsi.ifc.carvehiclestates.VehicleInfoViewOptions;
import org.dsi.ifc.global.CarBCSpeed;
import org.dsi.ifc.global.CarViewOption;
import org.dsi.ifc.trafficregulation.DSITrafficRegulation;
import org.dsi.ifc.trafficregulation.DSITrafficRegulationListener;
import org.dsi.ifc.trafficregulation.RoadClassSpeedInfo;
import org.dsi.ifc.trafficregulation.SpeedLimitInfo;
import org.dsi.ifc.trafficregulation.TrafficSignInformation;
import org.dsi.ifc.trafficregulation.TrafficSignInformationOnRoute;

import de.vw.mib.reflection.InvocationHandler;
import java.io.File;
import java.io.FileInputStream;
import java.lang.reflect.Method;

/**
 * The car's speed on the cluster's street line while a CarPlay route is shown: "52 (80) · Main Street", or
 * "52 (80)" in place of the street. No unit: it is the car's own, as on the speedometer. "(80)" is the speed limit of the road,
 * from the unit's own maps (DSITrafficRegulation's current sign, as the stock nav's sign display has it), in the car's unit;
 * left out while the maps don't know one, and the speed shown alone. Off unless the wireless CarPlay settings page says otherwise (Cluster > Speed on the
 * cluster): cluster_speed=front or cluster_speed=instead in /mnt/persist/wlcp/settings, read again when it changes. Without
 * the wireless add-on there is no such file, and nothing changes.
 *
 * The speed is the one the car's sport screen uses (DSICarVehicleStates, DynamicVehicleInfoHighFrequent.vehicleSpeed,
 * in the car's own unit). It is asked for only once the setting is on. CarPlayRoute sends the street line again when the
 * shown speed changes, at most every half second; the cluster's own NavigationHandler then sends only the street line,
 * since the turn is the same.
 *
 * The car is listened to through the unit's own listener object (ServiceManager.reflectionFactory.newListenersProxy), as
 * the factory's menus, the home screen's CarFeed and CarRecorder do; this object only if that can't be had. The car need not
 * send a speed that stays the same: a standstill (0) is kept until the car says otherwise, a speed above 0 only STALE_MS, so a
 * car that stopped sending never leaves a moving speed on the cluster (car 2026-12-29: the speed came once, 0 km/h, and was
 * gone 2 s into the route). The log says how many updates came in the first minute and when the line first had the speed.
 *
 * Plain Java 1.2. Updates come on the DSI thread and are only stored here; a fault costs the speed, nothing else.
 */
public final class ClusterSpeed implements DSICarVehicleStatesListener, DSITrafficRegulationListener {
    public static final int OFF = 0, FRONT = 1, INSTEAD = 2;
    /** a speed above 0 older than this is not shown: the car stopped sending it */
    static final long STALE_MS = 3000;
    private static final int VALID = 1, KMH = 0;
    private static final int ATTR_HIGH_FREQUENT = 14, ATTR_CURRENT_SIGN = 3;
    private static final int MPH = 1, RECOMMENDED = 2;
    /** between the speed and the street: a middle dot (Latin-1, as street names with accents) */
    static final String SEP = " \u00b7 ";
    /** how many ticks between tries to subscribe when the first try failed */
    private static final int RETRY_TICKS = 20, MAX_TRIES = 5;

    static String settingsPath = "/mnt/persist/wlcp/settings";

    private static int mode = OFF;
    private static long stamp = -2;
    private static boolean subscribed, signsSubscribed;
    private static int tries, wait, signTries;
    private static DSIListener listener, signListener;
    /** the road's speed limit and its unit (MPH or not), -1 when the maps know none */
    private static volatile int limit = -1, limitUnit = KMH;
    private static boolean loggedLimit;

    private static volatile int value = -1, unit = KMH;
    private static volatile long at = -1;
    private static long now;
    private static boolean loggedFirst, loggedNone, loggedCount, loggedShown;
    private static int noneTicks, updates, staleLogs;
    private static long firstAt = -1;
    private static boolean stale;

    private ClusterSpeed() {
    }

    /** Every half second, from CarPlayRoute's tick; now in ms of the timer's clock. */
    static void tick(long nowMs) {
        now = nowMs;
        readSetting();
        if (mode != OFF && (!subscribed && tries < MAX_TRIES || !signsSubscribed && signTries < MAX_TRIES) && --wait <= 0) {
            subscribe();
        }
        if (mode != OFF && subscribed && !loggedNone && !loggedFirst && at < 0 && ++noneTicks == 60) {
            loggedNone = true;
            log("cluster speed: nothing from the car after 30 s");
        }
        if (!loggedCount && firstAt >= 0 && now - firstAt >= 60000) {
            loggedCount = true;
            log("cluster speed: " + updates + " updates from the car in the first minute");
        }
        boolean old = mode != OFF && value > 0 && at >= 0 && now - at > STALE_MS;
        if (old && !stale && staleLogs < 5) {
            staleLogs++;
            log("cluster speed: " + value + " not renewed for " + STALE_MS / 1000 + " s, left off the street line");
        }
        stale = old;
    }

    /** The street line for road: as it is, or with the speed. */
    static String road(String road) {
        String r = road == null ? "" : road;
        String s = text();
        if (s == null) {
            return r;
        }
        if (!loggedShown) {
            loggedShown = true;
            log("cluster speed: first street line with the speed");
        }
        return mode == INSTEAD || r.length() == 0 ? s : s + SEP + r;
    }

    /** "52 (80)", "52" without a known limit, "(80)" without a speed; null when off or neither is known. */
    static String text() {
        if (mode == OFF) {
            return null;
        }
        boolean fresh = value >= 0 && at >= 0 && !(value > 0 && now - at > STALE_MS);
        int l = limit();
        if (!fresh) {
            return l < 0 ? null : "(" + l + ")";
        }
        return l < 0 ? String.valueOf(value) : value + " (" + l + ")";
    }

    /** The limit in the car's unit (the limit's own while the car's is not known), or -1. */
    static int limit() {
        int l = limit, lu = limitUnit, cu = value >= 0 && at >= 0 ? unit : lu;
        if (l < 0 || lu == cu) {
            return l;
        }
        return cu == MPH ? (int) Math.round(l / 1.609344) : (int) Math.round(l * 1.609344);
    }

    /** The road's current sign, from the maps: the highest-priority speed limit, unless it is only a recommended one. */
    static void sign(TrafficSignInformation t, int valid) {
        SpeedLimitInfo s = t == null ? null : t.highestPrioritySpeedLimit;
        if (valid != VALID || s == null || s.speedLimitType == RECOMMENDED || s.speedLimit <= 0 || s.speedLimit > 250) {
            limit = -1;
            return;
        }
        limitUnit = s.speedUnit == MPH ? MPH : KMH;
        limit = s.speedLimit;
        if (!loggedLimit) {
            loggedLimit = true;
            log("cluster speed: first speed limit from the maps");
        }
    }

    static int mode() {
        return mode;
    }

    /** The car's speed, in its own unit; for the checks too. */
    static void speed(CarBCSpeed s, int valid) {
        if (s == null || valid != VALID || s.speedValueState != VALID || s.speedValue < 0) {
            value = -1;
            return;
        }
        value = Math.round(s.speedValue);
        unit = s.speedUnit;
        at = now;
        updates++;
        if (!loggedFirst) {
            loggedFirst = true;
            firstAt = now;
            log("cluster speed: first value " + text());
        }
    }

    // ---- the setting

    private static void readSetting() {
        File f = new File(settingsPath);
        long m = f.exists() ? f.lastModified() : -1;
        if (m == stamp) {
            return;
        }
        stamp = m;
        int was = mode;
        mode = OFF;
        String v = m < 0 ? null : value(read(f), "cluster_speed");
        if ("front".equals(v)) {
            mode = FRONT;
        } else if ("instead".equals(v)) {
            mode = INSTEAD;
        }
        if (mode != was) {
            log("cluster speed: " + (mode == FRONT ? "before the street name" : mode == INSTEAD ? "instead of the street name" : "off"));
        }
    }

    private static String read(File f) {
        FileInputStream in = null;
        try {
            in = new FileInputStream(f);
            byte[] b = new byte[2048];
            int n = 0, r;
            while (n < b.length && (r = in.read(b, n, b.length - n)) > 0) {
                n += r;
            }
            return new String(b, 0, n, "ISO-8859-1");
        } catch (Throwable t) {
            return "";
        } finally {
            try {
                if (in != null) {
                    in.close();
                }
            } catch (Throwable t) {
                // nothing to do
            }
        }
    }

    /** the value of key=value on a line of its own, or null */
    static String value(String text, String key) {
        int from = 0;
        while (from < text.length()) {
            int end = text.indexOf('\n', from);
            if (end < 0) {
                end = text.length();
            }
            String line = text.substring(from, end).trim();
            if (line.startsWith(key + "=")) {
                return line.substring(key.length() + 1);
            }
            from = end + 1;
        }
        return null;
    }

    // ---- the car

    private static void subscribe() {
        wait = RETRY_TICKS;
        if (!signsSubscribed && signTries < MAX_TRIES) {
            subscribeSigns();
        }
        if (subscribed || tries >= MAX_TRIES) {
            return;
        }
        tries++;
        try {
            DSIProxy p = SystemServicesProvider.getSystemServices().getDsiProxy();
            DSICarVehicleStates d = (DSICarVehicleStates) p.getService(null,
                    Class.forName("org.dsi.ifc.carvehiclestates.DSICarVehicleStates"));
            if (listener == null) {
                listener = unitListener();
            }
            d.setNotification(new int[] {ATTR_HIGH_FREQUENT}, listener);
            subscribed = true;
            log("cluster speed: asked the car for its speed" + (listener instanceof ClusterSpeed ? " (own listener)" : ""));
        } catch (Throwable t) {
            log("cluster speed: asking the car failed (" + tries + "): " + t);
        }
    }

    /** The road's speed limit from the unit's maps: the current sign. */
    private static void subscribeSigns() {
        signTries++;
        try {
            DSIProxy p = SystemServicesProvider.getSystemServices().getDsiProxy();
            DSITrafficRegulation d = (DSITrafficRegulation) p.getService(null,
                    Class.forName("org.dsi.ifc.trafficregulation.DSITrafficRegulation"));
            if (signListener == null) {
                signListener = unitListener("org.dsi.ifc.trafficregulation.DSITrafficRegulationListener");
            }
            d.setNotification(new int[] {ATTR_CURRENT_SIGN}, signListener);
            signsSubscribed = true;
            log("cluster speed: asked the maps for the speed limit" + (signListener instanceof ClusterSpeed ? " (own listener)" : ""));
        } catch (Throwable t) {
            log("cluster speed: asking the maps failed (" + signTries + "): " + t);
        }
    }

    private static DSIListener unitListener() {
        return unitListener("org.dsi.ifc.carvehiclestates.DSICarVehicleStatesListener");
    }

    /** The unit's listener object with Updates behind it; this class's own if the unit can't make one. */
    private static DSIListener unitListener(String type) {
        try {
            return ServiceManager.reflectionFactory.newListenersProxy(Utils.getTypeIndex(Class.forName(type)), Constants.PROXY_OAP,
                    new Updates());
        } catch (Throwable t) {
            log("cluster speed: the unit's listener object failed, using our own: " + t);
            return new ClusterSpeed();
        }
    }

    /** Behind the unit's listener object: the speed into speed(), the current sign into sign(), everything else ignored. */
    static final class Updates extends InvocationHandler {
        public Object invoke(Object proxy, Method m, int index, Object[] args) {
            String n = m == null ? "" : m.getName();
            if (args == null || args.length < 2) {
                return null;
            }
            if ("updateDynamicVehicleInfoHighFrequent".equals(n)) {
                try {
                    DynamicVehicleInfoHighFrequent d = (DynamicVehicleInfoHighFrequent) args[0];
                    speed(d == null ? null : d.vehicleSpeed, ((Integer) args[1]).intValue());
                } catch (Throwable t) {
                    value = -1;
                }
            } else if ("updateCurrentTrafficSign".equals(n)) {
                try {
                    sign((TrafficSignInformation) args[0], ((Integer) args[1]).intValue());
                } catch (Throwable t) {
                    limit = -1;
                }
            }
            return null;
        }
    }

    public void updateCurrentTrafficSign(TrafficSignInformation t, int valid) {
        try {
            sign(t, valid);
        } catch (Throwable t2) {
            limit = -1;
        }
    }

    public void updateCountrySpeedInformation(RoadClassSpeedInfo[] i, int valid) {
    }

    public void updateTrafficSignOnRoute(TrafficSignInformationOnRoute[] i, int valid) {
    }

    public void requestRoadClassSpeedInfoForCountryResult(RoadClassSpeedInfo[] i, int result) {
    }

    public void updateTrailerStatus(int status, int valid) {
    }

    public void updateDynamicVehicleInfoHighFrequent(DynamicVehicleInfoHighFrequent d, int valid) {
        try {
            speed(d == null ? null : d.vehicleSpeed, valid);
        } catch (Throwable t) {
            value = -1;
        }
    }

    public void updateDynamicVehicleInfoHighFrequentViewOptions(DynamicVehicleInfoHighFrequentViewOptions o, int valid) {
    }

    public void updateOilLevelViewOption(CarViewOption o, int valid) {
    }

    public void updateOilLevelData(OilLevelData d, int valid) {
    }

    public void updateVINViewOption(CarViewOption o, int valid) {
    }

    public void updateVINData(String vin, int valid) {
    }

    public void updateKeyViewOption(CarViewOption o, int valid) {
    }

    public void updateKeyData(KeyData d, int valid) {
    }

    public void updateDrvSchoolSystem(boolean on, int valid) {
    }

    public void updateVehicleInfoViewOptions(VehicleInfoViewOptions o, int valid) {
    }

    public void updateDynamicVehicleInfoMidFrequentViewOptions(DynamicVehicleInfoMidFrequentViewOptions o, int valid) {
    }

    public void updateDynamicVehicleInfoMidFrequent(DynamicVehicleInfoMidFrequent d, int valid) {
    }

    public void updateSemiStaticVehicleDataViewOptions(SemiStaticDataViewOptions o, int valid) {
    }

    public void updateSemiStaticVehicleData(SemiStaticVehicleData d, int valid) {
    }

    public void updateDynamicVehicleInfoSCR(DynamicVehicleInfoSCR d, int valid) {
    }

    public void asyncException(int code, String text, int request) {
    }

    private static void log(String line) {
        try {
            MIBLogger.getInstance().info(line);
        } catch (Throwable t) {
            // logging must never break the target
        }
    }
}
