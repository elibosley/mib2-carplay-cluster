package cpnav;

import de.vw.mib.asl.api.system.ASLSystemAPI;
import de.vw.mib.asl.api.system.ASLSystemFactory;
import de.vw.mib.asl.api.system.clock.DateTimeService;
import de.vw.mib.asl.api.system.clock.Time;
import de.vw.mib.asl.api.navbap.ASLNavBAPAPI;
import de.vw.mib.asl.api.navbap.ASLNavBAPFactory;
import de.vw.mib.asl.internal.androidauto.target.ManeuverDescriptorSender;
import de.vw.mib.asl.internal.androidauto.target.NavTurn;
import de.vw.mib.asl.internal.androidauto.target.NavigationHandler;
import de.vw.mib.asl.internal.list.ASLListFactory;
import de.vw.mib.asl.internal.navbap.api.impl.ASLNavBAPAPIImpl;
import de.vw.mib.asl.internal.registry.ASLDeviceRegistry;
import de.vw.mib.asl.internal.registry.impl.ASLDeviceRegistryImpl;
import de.vw.mib.bap.mqbab2.common.api.APIFactory;
import de.vw.mib.bap.mqbab2.common.api.APIFactoryInterface;
import de.vw.mib.bap.mqbab2.common.api.navigation.NavigationASLDataAdapter;
import de.vw.mib.bap.mqbab2.common.api.stages.BAPStageContext;
import de.vw.mib.bap.mqbab2.common.api.stages.Function;
import de.vw.mib.bap.mqbab2.generated.navsd.serializer.DistanceToDestination_Status;
import de.vw.mib.bap.mqbab2.generated.navsd.serializer.DistanceToNextManeuver_Status;
import de.vw.mib.bap.mqbab2.generated.navsd.serializer.TimeToDestination_Status;
import de.vw.mib.datapool.ASLDatapool;
import de.vw.mib.format.internal.FixFormatImpl;
import de.vw.mib.log4mib.ClassifiedLogger;
import generated.de.vw.mib.asl.internal.StartUpUtil;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import org.dsi.ifc.navigation.BapManeuverDescriptor;

/**
 * The cluster jar in front of the unit's own lsd.jar, as in the car: the route object libcpnav
 * writes goes in, and what comes out is read from the unit's cluster functions, at the point
 * where they send a status to the cluster. The unit's distance formatter, lists and navigation
 * data adapter are the real ones; its logger and settings are stand-ins.
 */
public final class ClusterCheck {
    private static int checks;
    private static int failures;

    /** The unit's settings and route state by datapool id. */
    private static final Map pool = new HashMap();
    private static int distanceUnit;
    /** The car's clock: null while the unit does not know the time. */
    private static Time clock;
    private static int timeFormat = 1;
    private static final Map sent = new HashMap();
    /** how many statuses each function sent */
    private static final Map counts = new HashMap();

    private static Object route;
    /** The unit's LaneGuidance function, and how often it told the cluster its lanes changed. */
    private static Function laneFn;
    private static int laneReports;
    private static Method tick;
    private static int seq = 1;

    static void check(boolean ok, String what) {
        checks++;
        if (!ok) {
            failures++;
            System.out.println("FAIL: " + what);
        }
    }

    static void eq(String want, String got, String what) {
        check(want.equals(got), what + ": want <" + want + "> got <" + got + ">");
    }

    // ---------------------------------------------------------------- stand-ins

    /**
     * An object for any of the unit's interfaces. A method in answers gives that answer; the
     * others give 0, false, null, or another such object.
     */
    static Object fake(Class type, final Map answers) {
        return Proxy.newProxyInstance(ClusterCheck.class.getClassLoader(), new Class[] { type }, new InvocationHandler() {
            public Object invoke(Object self, Method m, Object[] args) throws Throwable {
                Object a = answers == null ? null : answers.get(m.getName());
                if (a instanceof InvocationHandler) {
                    return ((InvocationHandler) a).invoke(self, m, args);
                }
                if (a != null) {
                    return a;
                }
                if (m.getName().equals("hashCode")) {
                    return Integer.valueOf(System.identityHashCode(self));
                }
                if (m.getName().equals("equals")) {
                    return Boolean.valueOf(self == args[0]);
                }
                Class r = m.getReturnType();
                return r == boolean.class ? Boolean.FALSE : r == int.class ? (Object) Integer.valueOf(0)
                        : r == long.class ? (Object) Long.valueOf(0) : r.isInterface() ? fake(r, null) : null;
            }
        });
    }

    static void setStatic(Class c, String field, Object value) throws Exception {
        Field f = c.getDeclaredField(field);
        f.setAccessible(true);
        f.set(null, value);
    }

    /** Fills the empty interface fields of one of the unit's service tables. */
    static void fillServices(String table) throws Exception {
        Field[] f = Class.forName(table).getDeclaredFields();
        for (int i = 0; i < f.length; i++) {
            if (Modifier.isStatic(f[i].getModifiers()) && f[i].getType().isInterface()) {
                f[i].setAccessible(true);
                if (f[i].get(null) == null) {
                    f[i].set(null, fake(f[i].getType(), null));
                }
            }
        }
    }

    static void setUp() throws Exception {
        fillServices("de.vw.mib.format.internal.ServiceManager");
        fillServices("de.vw.mib.asl.framework.internal.framework.ServiceManager");
        fillServices("de.vw.mib.asl.api.navigation.ASLNavigationFactory");
        // the unit's own registry with all its lists, the way its start-up fills it
        Constructor lists = Class.forName("de.vw.mib.asl.internal.list.impl.ASLListFactoryImpl").getDeclaredConstructors()[0];
        lists.setAccessible(true);
        ASLDeviceRegistry registry = new ASLDeviceRegistryImpl((ASLListFactory) lists.newInstance(
                new Object[] { fake(lists.getParameterTypes()[0], null) }));
        setStatic(StartUpUtil.class, "cloader", ClassLoader.getSystemClassLoader());
        setStatic(StartUpUtil.class, "clogger", fake(ClassifiedLogger.class, null));
        setStatic(StartUpUtil.class, "deviceRegistry", registry);
        Method m = StartUpUtil.class.getDeclaredMethod("registerDevices", new Class[] { ASLDeviceRegistry.class });
        m.setAccessible(true);
        m.invoke(null, new Object[] { registry });

        InvocationHandler fromPool = new InvocationHandler() {
            public Object invoke(Object self, Method m, Object[] args) {
                Object v = pool.get(args[0]);
                return v == null ? args[1] : v;
            }
        };
        Map p = new HashMap();
        p.put("getInteger", fromPool);
        p.put("getBoolean", fromPool);
        ASLDatapool datapool = (ASLDatapool) fake(ASLDatapool.class, p);

        Map sys = new HashMap();
        sys.put("getCurrentDistanceUnit", new InvocationHandler() {
            public Object invoke(Object self, Method m, Object[] args) {
                return Integer.valueOf(distanceUnit);
            }
        });
        sys.put("getSystemTimeFormat", new InvocationHandler() {
            public Object invoke(Object self, Method m, Object[] args) {
                return Integer.valueOf(timeFormat);
            }
        });
        final Map clocks = new HashMap();
        clocks.put("getTime", new InvocationHandler() {
            public Object invoke(Object self, Method m, Object[] args) {
                return clock == null ? new Time() : clock;
            }
        });
        Map system = new HashMap();
        system.put("isTimeDateValid", new InvocationHandler() {
            public Object invoke(Object self, Method m, Object[] args) {
                return Boolean.valueOf(clock != null);
            }
        });
        system.put("getDateTimeService", fake(DateTimeService.class, clocks));
        setStatic(ASLSystemFactory.class, "systemApiInstance", fake(ASLSystemAPI.class, system));
        Map api = new HashMap();
        Method[] getters = APIFactoryInterface.class.getMethods();
        for (int i = 0; i < getters.length; i++) {
            Class r = getters[i].getReturnType();
            if (r.isInterface()) {
                api.put(getters[i].getName(), fake(r, getters[i].getName().equals("getSystemService") ? sys : null));
            }
        }
        api.put("getFixFormatter", new FixFormatImpl());
        APIFactoryInterface factory = (APIFactoryInterface) fake(APIFactoryInterface.class, api);
        setStatic(APIFactory.class, "INSTANCE", factory);
        api.put("getNavigationService", new NavigationASLDataAdapter(factory, datapool));

        setStatic(ASLNavBAPFactory.class, "apiInstance", new ASLNavBAPAPIImpl());

        start("RGStatus");
        start("ManeuverDescriptor");
        start("DistanceToNextManeuver");
        start("DistanceToDestination");
        start("TimeToDestination");
        start("TurnToInfo");
        laneFn = start("LaneGuidance");

        Constructor c = CarPlayRoute.class.getDeclaredConstructors()[0];
        c.setAccessible(true);
        route = c.newInstance(new Object[] { null, new NavigationHandler(), Boolean.TRUE });
        tick = CarPlayRoute.class.getDeclaredMethod("onTick", new Class[0]);
        tick.setAccessible(true);
    }

    /** One of the unit's cluster functions; every status it sends goes into sent under its name. */
    static Function start(final String name) throws Exception {
        Function f = (Function) Class.forName("de.vw.mib.bap.mqbab2.navsd.functions." + name).newInstance();
        final Map listener = new HashMap();
        listener.put("statusProperty", new InvocationHandler() {
            public Object invoke(Object self, Method m, Object[] args) {
                sent.put(name, args[0]);
                counts.put(name, Integer.valueOf(sends(name) + 1));
                return Boolean.TRUE;
            }
        });
        Map context = new HashMap();
        context.put("dequeueBAPEntity", new InvocationHandler() {
            public Object invoke(Object self, Method m, Object[] args) throws Exception {
                return ((Class) args[1]).newInstance();
            }
        });
        context.put("getPropertyListener", new InvocationHandler() {
            public Object invoke(Object self, Method m, Object[] args) {
                return fake(m.getReturnType(), listener);
            }
        });
        final Map arrays = new HashMap();
        arrays.put("changedArray", new InvocationHandler() {
            public Object invoke(Object self, Method m, Object[] args) {
                laneReports++;
                return null;
            }
        });
        context.put("getArrayListener", new InvocationHandler() {
            public Object invoke(Object self, Method m, Object[] args) {
                return fake(m.getReturnType(), arrays);
            }
        });
        f.setDelegate((BAPStageContext) fake(BAPStageContext.class, context));
        f.init(null);
        return f;
    }

    // ---------------------------------------------------------------- one reading, and the cluster after it

    /** What libcpnav publishes; pid 1 is always there. */
    static void reading(String fields) throws Exception {
        object(("@rg\nseq:n:" + ++seq + "\npid:n:1\n" + fields).getBytes("UTF-8"));
        tick();
    }

    static void object(byte[] content) throws Exception {
        new File("/ramdisk/pps/cpnav").mkdirs();
        FileOutputStream out = new FileOutputStream("/ramdisk/pps/cpnav/rg");
        out.write(content);
        out.close();
    }

    /** Half a second in the car. */
    static void tick() throws Exception {
        tick.invoke(route, new Object[0]);
    }

    static void finish(String name) {
        System.out.println(name + ": " + checks + " checks, " + failures + " failed");
        System.exit(failures == 0 ? 0 : 1);
    }

    static int sends(String name) {
        Integer n = (Integer) counts.get(name);
        return n == null ? 0 : n.intValue();
    }

    static void settings(File f, String text, long stamp) throws Exception {
        FileOutputStream out = new FileOutputStream(f);
        out.write(text.getBytes("UTF-8"));
        out.close();
        f.setLastModified(stamp);
    }

    /** The car's speed, as the car sends it to the sport screen. */
    static void car(float value, int unit, int state) {
        org.dsi.ifc.global.CarBCSpeed s = new org.dsi.ifc.global.CarBCSpeed();
        s.speedValue = value;
        s.speedUnit = unit;
        s.speedValueState = state;
        ClusterSpeed.speed(s, 1);
    }

    /** The road's current sign, as the maps send it: a limit, its unit (1 mph), its type (2 recommended), valid or not. */
    static void sign(int limit, int unit, int type, int valid) {
        org.dsi.ifc.trafficregulation.TrafficSignInformation t = new org.dsi.ifc.trafficregulation.TrafficSignInformation();
        t.highestPrioritySpeedLimit = new org.dsi.ifc.trafficregulation.SpeedLimitInfo(limit, type, unit);
        ClusterSpeed.sign(t, valid);
    }

    /** The speed on the street line (wireless CarPlay settings page: Cluster > Speed on the cluster). */
    static void speed() throws Exception {
        String on = "state:n:1\nactive:n:1\nside:n:1\ndist_dest:n:47000\ntime_dest:n:2520\n";
        String off = "state:n:0\nactive:n:0\nman_index:n:-1\nman_type:n:-1\nside:n:-1\nangle:n:1000\ndist_next:n:-1\n";
        String turn = "man_index:n:1\nman_type:n:2\nangle:n:90\ndist_next:n:3000\nnext_road::N11\n";
        File f = File.createTempFile("settings", "");
        ClusterSpeed.settingsPath = f.getPath();
        settings(f, "v=1\nseq=1\nnav_button=car\n", 1000000L);
        reading(on + turn);
        car(52.4f, 0, 1);
        tick();
        eq("N11", turnTo(), "no setting: the street alone, whatever the car says");
        settings(f, "v=1\nseq=2\nnav_button=car\ncluster_speed=front\n", 2000000L);
        tick();
        car(52.4f, 0, 1);
        tick();
        eq("52 \u00b7 N11", turnTo(), "the speed before the street");
        String arrowWas = arrow();
        int arrows = sends("ManeuverDescriptor"), streets = sends("TurnToInfo");
        car(80.6f, 0, 1);
        tick();
        eq("81 \u00b7 N11", turnTo(), "a new speed: the street line again");
        check(sends("TurnToInfo") == streets + 1 && sends("ManeuverDescriptor") == arrows && arrow().equals(arrowWas),
                "a new speed: only the street line goes out, the arrow stays: " + (sends("TurnToInfo") - streets) + " "
                        + (sends("ManeuverDescriptor") - arrows));
        car(80.6f, 0, 1);
        tick();
        check(sends("TurnToInfo") == streets + 1, "the same speed: nothing goes out");
        reading(on + turn.replace("N11", "M50"));
        car(80.6f, 0, 1);
        tick();
        eq("81 \u00b7 M50", turnTo(), "the next street, with the speed");
        settings(f, "v=1\nseq=3\ncluster_speed=instead\n", 3000000L);
        car(50f, 1, 1);
        tick();
        eq("50", turnTo(), "instead of the street, no unit");
        car(50f, 1, 0);
        tick();
        eq("M50", turnTo(), "a speed the car marks invalid: the street again");
        car(50f, 1, 1);
        tick();
        eq("50", turnTo(), "valid again");
        for (int i = 0; i < 8; i++) {
            tick();
        }
        eq("M50", turnTo(), "the car stopped sending: the street again after 3 s");
        car(0f, 0, 1);
        tick();
        for (int i = 0; i < 8; i++) {
            tick();
        }
        eq("0", turnTo(), "standing still: 0 is kept, the car need not send it again");
        ClusterSpeed.Updates u = new ClusterSpeed.Updates();
        org.dsi.ifc.carvehiclestates.DynamicVehicleInfoHighFrequent hf = new org.dsi.ifc.carvehiclestates.DynamicVehicleInfoHighFrequent();
        hf.vehicleSpeed = new org.dsi.ifc.global.CarBCSpeed();
        hf.vehicleSpeed.speedValue = 33f;
        hf.vehicleSpeed.speedUnit = 1;
        hf.vehicleSpeed.speedValueState = 1;
        u.invoke(null, org.dsi.ifc.carvehiclestates.DSICarVehicleStatesListener.class.getMethod("updateDynamicVehicleInfoHighFrequent",
                new Class[] {org.dsi.ifc.carvehiclestates.DynamicVehicleInfoHighFrequent.class, int.class}), 1, new Object[] {hf, new Integer(1)});
        tick();
        eq("33", turnTo(), "through the unit's listener object");
        car(30f, 0, 1);
        tick();
        eq("30", turnTo(), "no limit from the maps: the speed alone");
        sign(80, 0, 1, 1);
        tick();
        eq("30 (80)", turnTo(), "the road's limit from the maps, next to the speed");
        settings(f, "v=1\nseq=5\ncluster_speed=front\n", 5000000L);
        tick();
        eq("30 (80) \u00b7 M50", turnTo(), "speed and limit before the street");
        sign(60, 0, 2, 1);
        tick();
        eq("30 \u00b7 M50", turnTo(), "a recommended speed is not a limit");
        sign(50, 1, 1, 1);
        tick();
        eq("30 (80) \u00b7 M50", turnTo(), "a limit in mph, shown in the car's km/h");
        car(30f, 1, 1);
        tick();
        eq("30 (50) \u00b7 M50", turnTo(), "and in mph when the car is in mph");
        sign(50, 1, 1, 0);
        tick();
        eq("30 \u00b7 M50", turnTo(), "a sign the maps mark invalid: no limit");
        sign(0, 0, 1, 1);
        tick();
        eq("30 \u00b7 M50", turnTo(), "no value: no limit");
        ClusterSpeed.Updates su = new ClusterSpeed.Updates();
        org.dsi.ifc.trafficregulation.TrafficSignInformation ti = new org.dsi.ifc.trafficregulation.TrafficSignInformation();
        ti.highestPrioritySpeedLimit = new org.dsi.ifc.trafficregulation.SpeedLimitInfo(100, 1, 0);
        su.invoke(null, org.dsi.ifc.trafficregulation.DSITrafficRegulationListener.class.getMethod("updateCurrentTrafficSign",
                new Class[] {org.dsi.ifc.trafficregulation.TrafficSignInformation.class, int.class}), 1, new Object[] {ti, new Integer(1)});
        car(30f, 0, 1);
        tick();
        eq("30 (100) \u00b7 M50", turnTo(), "the sign through the unit's listener object");
        for (int i = 0; i < 8; i++) {
            car(30f, 0, 1);
            tick();
        }
        car(30f, 0, 1);
        for (int i = 0; i < 8; i++) {
            tick();
        }
        eq("(100) \u00b7 M50", turnTo(), "the car stopped sending: the limit alone");
        car(30f, 0, 1);
        tick();
        settings(f, "v=1\nseq=4\ncluster_speed=off\n", 4000000L);
        tick();
        eq("M50", turnTo(), "off again: the street alone");
        reading(off);
        f.delete();
    }

    /** The cluster functions sent something since the start. */
    static boolean sentAny() {
        return !sent.isEmpty();
    }

    static String arrow() throws Exception {
        return arrow(1);
    }

    /** The unit's n-th arrow; 0/0 if there is none. */
    static String arrow(int n) throws Exception {
        Object s = sent.get("ManeuverDescriptor");
        Object m = s.getClass().getField("maneuver_" + n).get(s);
        return m.getClass().getField("mainElement").getInt(m) + "/" + m.getClass().getField("direction").getInt(m);
    }

    static String next() {
        DistanceToNextManeuver_Status s = (DistanceToNextManeuver_Status) sent.get("DistanceToNextManeuver");
        return !s.validityInformation.distanceToNextManeuverValid ? "none"
                : s.distanceToNextManeuver.distance + " unit " + s.distanceToNextManeuver.unit
                        + (s.bargraphInfo.bargraphOnOff == 0 ? "" : " bar " + s.bargraphInfo.bargraph);
    }

    static String left() {
        DistanceToDestination_Status d = (DistanceToDestination_Status) sent.get("DistanceToDestination");
        TimeToDestination_Status t = (TimeToDestination_Status) sent.get("TimeToDestination");
        return (d.validityInformation.distanceToDestinationValid
                ? d.distanceToDestination.distance + " unit " + d.distanceToDestination.unit : "none") + ", "
                + (t.validityInformation.timeInfo_HourIsValid && t.validityInformation.timeInfo_MinuteIsValid
                ? t.timeInfo.hour + ":" + (t.timeInfo.minute < 10 ? "0" : "") + t.timeInfo.minute
                        + " type " + t.timeInfo.timeInfoType + (t.timeInfo.navigationTimeFormat == 0 ? "" : " 12 h") : "none");
    }

    /** The street line under the arrow ("turn to"), or "none" before the unit sent one. */
    static String turnTo() throws Exception {
        Object s = sent.get("TurnToInfo");
        return s == null ? "none" : String.valueOf(s.getClass().getField("turnToInfo").get(s));
    }

    /** The exit on the signs, next to the street. */
    static String signPost() throws Exception {
        Object s = sent.get("TurnToInfo");
        return s == null ? "none" : String.valueOf(s.getClass().getField("signPost").get(s));
    }

    static String guidance() throws Exception {
        Object s = sent.get("RGStatus");
        return String.valueOf(s.getClass().getField("rg_Status").getInt(s));
    }

    static void drive() throws Exception {
        String on = "state:n:1\nactive:n:1\n";
        String off = "state:n:0\nactive:n:0\nman_index:n:-1\nman_type:n:-1\nside:n:-1\nangle:n:1000\ndist_next:n:-1\n";
        reading(off);
        reading(on + "man_index:n:1\nman_type:n:2\nside:n:1\nangle:n:90\ndist_next:n:30000\ndist_dest:n:47000\ntime_dest:n:2520\nnext_road::N11\n");
        eq("1", guidance(), "route guidance on");
        eq("13/192", arrow(), "right turn, already 30 km before it");
        eq("300 unit 1", next(), "30.0 km to the turn: the unit's own limit is 20");
        eq("470 unit 1, 0:42 type 0", left(), "47.0 km and 42 min to go");
        eq("N11", turnTo(), "the road after the turn on the street line");
        reading(on + "man_index:n:2\nman_type:n:29\nside:n:1\nangle:n:0\ndist_next:n:150\ndist_dest:n:9400\ntime_dest:n:601\n");
        eq("22/0", arrow(), "roundabout, straight on");
        eq("2000 unit 0 bar 75", next(), "150 m to the turn, rounded the way the unit does, with the bar");
        eq("94 unit 1, 0:11 type 0", left(), "9.4 km; 601 s are 11 minutes");
        distanceUnit = 1;
        reading(on + "man_index:n:2\nman_type:n:29\nside:n:1\nangle:n:0\ndist_next:n:30000\ndist_dest:n:47000\ntime_dest:n:601\n");
        eq("190 unit 4", next(), "30 km are 19 miles: the unit's own limit is 12.5");
        eq("290 unit 4, 0:11 type 0", left(), "47 km are 29 miles");
        distanceUnit = 0;
        reading(on + "man_index:n:3\nman_type:n:30\nside:n:1\nangle:n:90\ndist_next:n:-1\ndist_dest:n:9300\ntime_dest:n:-1\n");
        eq("22/192", arrow(), "roundabout to the right, distance not sent yet");
        eq("none", next(), "no distance to it yet");
        eq("93 unit 1, none", left(), "no time sent");
        reading(on + "man_index:n:4\nman_type:n:5\nside:n:1\nangle:n:1000\ndist_next:n:2500\ndist_dest:n:9300\ntime_dest:n:500\n");
        eq("11/0", arrow(), "follow the road");
        reading(off);
        eq("0", guidance(), "route over");
        eq("none, none", left(), "nothing left of the route");
        eq("none", next(), "no distance after the route");
    }

    /** Exit numbers, the turn after the next one, and the time of arrival. */
    static void exitThenArrival() throws Exception {
        String on = "state:n:1\nactive:n:1\nside:n:1\ndist_dest:n:47000\ntime_dest:n:2520\n";
        String off = "state:n:0\nactive:n:0\nman_index:n:-1\nman_type:n:-1\nside:n:-1\nangle:n:1000\ndist_next:n:-1\n";
        String ramp = "man_index:n:1\nman_type:n:22\nangle:n:1000\ndist_next:n:1500\nnext_road::M50\n";
        reading(on + ramp);
        eq("16/64 0/0 0/0", arrow(1) + " " + arrow(2) + " " + arrow(3), "one turn: one arrow");
        eq("M50/", turnTo() + "/" + signPost(), "no exit");
        reading(on + ramp + "exit::14\n");
        eq("M50/14", turnTo() + "/" + signPost(), "exit 14, for the road already shown");
        reading(on + ramp + "exit::14\nthen_type:n:29\nthen_angle:n:90\n");
        eq("16/64 22/192 0/0", arrow(1) + " " + arrow(2) + " " + arrow(3), "then a roundabout, to the right");
        reading(on + ramp + "exit::14\nthen_type:n:29\nthen_angle:n:0\n");
        eq("16/64 22/0", arrow(1) + " " + arrow(2), "only the second one changed");
        reading(on + ramp + "exit::\n");
        eq("16/64 0/0", arrow(1) + " " + arrow(2), "the second one is gone");
        eq("M50/", turnTo() + "/" + signPost(), "and so is the exit");
        // 31 bytes is what the message holds
        reading(on + ramp + "exit::Sr\u00e1id 1234567890123456789012\n");
        eq("Sr\u00e1id 1234567890123456789012", signPost(), "a long name");
        reading(on + "man_index:n:2\nman_type:n:5\nangle:n:1000\ndist_next:n:9000\nexit::15\nthen_type:n:1\n");
        eq("11/0 0/0", arrow(1) + " " + arrow(2), "following the road: no second arrow");
        reading(on + ramp + "exit::14\nthen_type:n:1\n");
        eq("16/64 13/64", arrow(1) + " " + arrow(2), "two again");
        reading(off);
        eq("0/0 0/0 /", arrow(1) + " " + arrow(2) + " " + turnTo() + "/" + signPost(), "nothing left after the route");

        // "time of arrival" in the car's navigation settings, 10:00:20 on its clock
        Integer choice = Integer.valueOf(1110059);
        pool.put(choice, Integer.valueOf(1));
        reading(on + ramp);
        eq("470 unit 1, 0:42 type 0", left(), "the car does not know the time yet: travel time");
        clock = new Time((byte) 10, (byte) 0, (byte) 20);
        reading(on + ramp + "eta:n:0\ndist_dest:n:46900\n");
        timeFormat = 0;
        reading(off);
        reading(on + ramp);
        eq("470 unit 1, 10:42 type 1 12 h", left(), "arrival, on a 12-hour clock");
        timeFormat = 1;
        reading(on.replaceAll("2520", "2460") + ramp);
        eq("470 unit 1, 10:41 type 1", left(), "arrival, 24 hours");
        // 1800052500 is 22:35:00 UTC
        clock = new Time((byte) 0, (byte) 3, (byte) 50);
        reading(on.replaceAll("2520", "1920") + ramp + "eta:n:1800052500\n");
        eq("470 unit 1, 0:35 type 1", left(), "the iPhone's time, in the car's zone (UTC+2), after midnight");
        pool.put(choice, Integer.valueOf(0));
        reading(on + ramp + "eta:n:1800052500\n");
        eq("470 unit 1, 0:42 type 0", left(), "travel time chosen again");
        reading(off);
        pool.remove(choice);
        clock = null;

        final int h = 3600;
        eq("642", "" + Arrival.arrival(10 * h, 42 * 60, 0), "without the iPhone's time");
        eq("1", "" + Arrival.arrival(23 * h + 59 * 60, 120, 0), "past midnight");
        long eta = 1800052500L; // 22:35:00 UTC
        for (int zone = -48; zone <= 56; zone++) {
            int at = (int) ((eta + zone * 900 + 86400) % 86400);
            for (int slip = -299; slip <= 299; slip += 23) {
                int now = (at - 600 + slip + 86400) % 86400;
                eq("" + at / 60, "" + Arrival.arrival(now, 600, eta), "zone " + zone + ", " + slip + " s off");
            }
            int now = (at - 600 + 420 + 86400) % 86400;
            eq("" + (at + 420) % 86400 / 60, "" + Arrival.arrival(now, 600, eta), "zone " + zone + ", clock 7 minutes fast: left as it is");
        }
    }

    /** The lane list LaneGuidance would send now: "on"/"off", then direction:guidance(+side streets) per lane. */
    static String laneList() throws Exception {
        Class c = Class.forName("de.vw.mib.bap.mqbab2.generated.navsd.serializer.LaneGuidance_ChangedArray");
        Object a = c.newInstance();
        Method m = laneFn.getClass().getDeclaredMethod("computeFullLaneGuidanceList", new Class[] { c });
        m.setAccessible(true);
        m.invoke(laneFn, new Object[] { a });
        StringBuffer b = new StringBuffer(c.getField("laneGuidanceOnOff").getInt(a) == 1 ? "on" : "off");
        de.vw.mib.bap.datatypes.BAPArrayData d = (de.vw.mib.bap.datatypes.BAPArrayData) c.getMethod("getArrayData", new Class[0]).invoke(a, new Object[0]);
        for (int i = 0; i < d.size(); i++) {
            Object e = d.get(i);
            Class ec = e.getClass();
            b.append(' ').append(ec.getField("laneDirection").getInt(e)).append(':').append(ec.getField("guidanceInfo").getInt(e));
            String sides = String.valueOf(ec.getField("laneSidestreets").get(e));
            for (int k = 0; k < sides.length(); k++) {
                b.append(k == 0 ? "+" : ",").append((int) sides.charAt(k));
            }
        }
        return b.toString();
    }

    /** The "lane guidance" setting of the car's navigation. */
    static void laneSetting(boolean on) {
        pool.put(Integer.valueOf(731), Boolean.valueOf(on));
    }

    /** The cluster acknowledges LaneGuidance's last report; until then it sends no other. */
    static void ack() throws Exception {
        laneFn.getClass().getMethod("requestAcknowledge", new Class[0]).invoke(laneFn, new Object[0]);
    }

    /** CarPlay lanes through the unit's own LaneGuidance. */
    static void lanes() throws Exception {
        String on = "state:n:1\nactive:n:1\nman_index:n:1\nman_type:n:2\nside:n:1\nangle:n:90\ndist_next:n:500\n";
        String off = "state:n:0\nactive:n:0\nman_index:n:-1\nman_type:n:-1\nside:n:-1\nangle:n:1000\ndist_next:n:-1\n";
        pool.put(Integer.valueOf(731), Boolean.TRUE); // lane guidance on in the car's settings
        eq("off", laneList(), "no route: the car's own lanes, none");
        int told = laneReports;
        reading(on + "lanes::0,0,1000,-90;1,0,1000,0;2,2,90,0\n");
        eq("on 64:0 0:0 192:2+0", laneList(), "Apple Maps' three lanes, the right one best, also good for ahead");
        check(laneReports > told, "the cluster was told the lanes changed");
        pool.put(Integer.valueOf(731), Boolean.FALSE);
        eq("off 64:0 0:0 192:2+0", laneList(), "lane guidance off in the car's settings: not shown");
        pool.put(Integer.valueOf(731), Boolean.TRUE);
        ack();
        told = laneReports;
        reading(on + "lanes::\n");
        eq("off", laneList(), "the iPhone shows no lanes now");
        check(laneReports > told, "the cluster was told they are gone");
        reading(on + "lanes::0,1,1000,0;1,1,1000,0;2,0,1000,90;3,0,1000,90;4,0,1000,90;5,0,1000,90;6,1,1000,0;7,0,1000,90\n");
        eq("on 0:1 0:1 192:0 192:0 192:0 192:0", laneList(), "eight lanes: the unit shows six, as for its own route");
        reading(off);
        eq("off", laneList(), "route over: the car's own again");
        pool.remove(Integer.valueOf(731));
    }

    /** The car's own navigation starts while a CarPlay route is shown. */
    static void carTakesOver() throws Exception {
        ASLNavBAPAPI car = ASLNavBAPFactory.getNavBAPApi();
        String carplay = "state:n:1\nactive:n:1\nman_index:n:1\nman_type:n:2\nside:n:1\nangle:n:90\ndist_next:n:500\n"
                + "dist_dest:n:47000\ntime_dest:n:2520\n";
        reading(carplay);
        eq("13/192", arrow(), "CarPlay's right turn");
        // what the car's navigation sends at the start of its route: a left turn in 4 km
        pool.put(Integer.valueOf(732), Integer.valueOf(1));
        new ManeuverDescriptorSender().send(new BapManeuverDescriptor(13, 64, 0, new byte[0]));
        car.updateBapDistanceToNextManeuver(4000, 1, false, 0);
        car.updateBapDistanceToDestination(12000, 255, false);
        reading(carplay);
        check(!CarPlayRoute.guiding(), "the car's route comes first");
        eq("1", guidance(), "still guiding: the car's route");
        eq("13/64", arrow(), "the car's arrow is kept");
        eq("40 unit 1", next(), "the car's distance is kept");
        check(left().startsWith("120 unit 1, "), "the car's remaining distance, as the unit has it: " + left());
        reading(carplay);
        eq("13/64", arrow(), "nothing of CarPlay's while the car guides");
        pool.put(Integer.valueOf(732), Integer.valueOf(0));
        reading(carplay);
        eq("13/192", arrow(), "the car's route is over: CarPlay's again");
        eq("470 unit 1, 0:42 type 0", left(), "with its arrival");
    }

    /** Every exit angle, both driving sides: the arrow points within half a step of it. */
    static void roundabouts() {
        for (int side = 0; side < 2; side++) {
            for (int a = -180; a <= 180; a++) {
                TurnMap.Turn t = TurnMap.map(30, side == 1, a);
                BapManeuverDescriptor d = new NavTurn(t.side, t.event, t.angle, t.number).toManeuverDescriptor();
                // the cluster counts 256 steps anticlockwise from straight on, in sixteens
                double off = Math.abs(d.getDirection() - ((-a * 256.0 / 360 + 256) % 256));
                off = Math.min(off, 256 - off);
                check(off <= 8.4 && d.getDirection() % 16 == 0 && d.getMainElement() == (side == 1 ? 22 : 21),
                        "roundabout, " + (side == 1 ? "left" : "right") + "-hand traffic, " + a + " degrees: "
                                + d.getMainElement() + "/" + d.getDirection());
            }
        }
    }

    /** No maneuver type the iPhone has ends in an empty arrow by accident. */
    static void everyType() {
        for (int type = 0; type <= 53; type++) {
            for (int angle = 1000; angle >= 90; angle -= 910) {
                TurnMap.Turn t = TurnMap.map(type, true, angle);
                int main = new NavTurn(t.side, t.event, t.angle, t.number).toManeuverDescriptor().getMainElement();
                boolean follow = t.event == TurnMap.FOLLOW_ROAD; // NavigationHandler draws that one
                check(follow || (main == 0) == (type == 16 && angle == 1000), "type " + type + ", angle " + angle + ": " + main);
            }
        }
    }

    public static void main(String[] args) throws Exception {
        setUp();
        drive();
        exitThenArrival();
        lanes();
        carTakesOver();
        roundabouts();
        everyType();
        speed();
        finish("cluster");
    }
}
