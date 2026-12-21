package com.wlcp.hmi;

import de.vw.mib.asl.framework.internal.framework.ServiceManager;
import de.vw.mib.asl.internal.carplay.common.CarPlayGlobalProperies;
import de.vw.mib.asl.internal.carplay.target.ASLHandler;
import de.vw.mib.asl.internal.carplay.target.HsmTarget;
import de.vw.mib.asl.internal.carplay.api.impl.ASLCarplayServicesImpl;
import de.vw.mib.asl.api.carplay.ASLCarPlayFactory;
import de.vw.mib.asl.internal.system.util.SystemKeyUtil;
import java.io.File;
import java.lang.reflect.*;
import java.nio.*;
import java.nio.file.*;
import java.util.*;
import org.dsi.ifc.carplay.DSICarplay;

/** The NAV, PHONE and MEDIA buttons with the unit's own classes: its key table and key code, its CarPlay state and what it does when CarPlay comes on
 *  the screen; only the event queue, the phone's side and the log are stand-ins. Argument: configurationmanager.res */
public final class ButtonsCheck {
    static int n, bad;
    static final List<String> did = new ArrayList<>();

    static void ok(String want, String what) {
        n++;
        String got = String.join(" ", did); did.clear();
        if (!got.equals(want)) { bad++; System.out.println("FAIL " + what + ": " + got + " instead of " + want); }
    }
    interface Call { Object of(Method m, Object[] a); }
    static Object stub(Class<?> t, Call c) {
        return Proxy.newProxyInstance(ClassLoader.getSystemClassLoader(), new Class<?>[] {t}, (p, m, a) -> {
            if (m.getName().equals("hashCode")) return 1;
            if (m.getName().equals("equals")) return p == a[0];
            Object o = c.of(m, a); Class<?> r = m.getReturnType();
            return o != null ? o : r == boolean.class ? Boolean.FALSE : r == int.class ? (Object) 0 : r.isInterface() ? stub(r, c) : null;
        });
    }
    static Field field(Class<?> c, String name) throws Exception { Field f = c.getDeclaredField(name); f.setAccessible(true); return f; }
    static Object bare(Class<?> c) throws Exception {       // the target's constructor wants the whole system around it
        return ((sun.misc.Unsafe) field(sun.misc.Unsafe.class, "theUnsafe").get(null)).allocateInstance(c);
    }
    static int[] keyTable(String res) throws Exception {
        ByteBuffer b = ByteBuffer.wrap(Files.readAllBytes(Paths.get(res))).order(ByteOrder.LITTLE_ENDIAN);
        int count = b.getInt();
        for (int k = 0; k < count; k++) {
            int t = b.getInt(), len = b.getInt();
            if (k == 24) { int[] r = new int[len]; for (int i = 0; i < len; i++) r[i] = b.getInt(); return r; }
            if (t == 1) for (int i = 0; i < len; i++) { int s = b.getInt(), l = b.getInt(); if (s == 0) b.position(b.position() + 2 * l); }
            else b.position(b.position() + len * new int[] {2, 0, 1, 2, 2, 4, 8, 0, 0, 0}[t]);
        }
        throw new IllegalStateException("no key table");
    }
    static void key(int key, int state) { SystemKeyUtil.getInstance().createAndSubmitHardkeyEvent(13, key, state); }
    static void tap(int k) { key(k, 1); key(k, 0); }
    static void hold(int k) { key(k, 1); key(k, 3); key(k, 100); }
    static void same(Field f, Object target, Object phone, String what) throws Exception { n++; if (f.get(target) != phone) { bad++; System.out.println("FAIL " + what + " the connection wasn't given back"); } }
    static void setting(String s) throws Exception { Files.write(Paths.get("/mnt/persist/wlcp/settings"), ("v=1\nseq=1\n" + s).getBytes()); }

    public static void main(String[] a) throws Exception {
        new File("/mnt/persist/wlcp").mkdirs();
        int[] table = keyTable(a[0]);
        Call quiet = (m, x) -> m.getName().equals("getKeyTimesAndMappingsData") ? table : null;
        for (Field f : ServiceManager.class.getDeclaredFields())
            if (Modifier.isStatic(f.getModifiers()) && !Modifier.isFinal(f.getModifiers()) && f.getType().isInterface()) { f.setAccessible(true); if (f.get(null) == null) f.set(null, stub(f.getType(), quiet)); }
        field(ServiceManager.class, "eventDispatcher").set(null, stub(field(ServiceManager.class, "eventDispatcher").getType(), (m, x) -> { did.add("event" + x[0]); return null; }));
        Class<?> sp = Class.forName("de.vw.mib.asl.internal.impl.system.SystemServicesProvider");
        for (Field f : sp.getDeclaredFields()) if (Modifier.isStatic(f.getModifiers()) && f.getType().isInterface()) { f.setAccessible(true); f.set(null, stub(f.getType(), quiet)); }

        // the CarPlay target with its real state, its real handler of "CarPlay is on the screen" and a phone that notes what it's asked
        HsmTarget target = (HsmTarget) bare(HsmTarget.class);
        for (Class<?> c = HsmTarget.class.getSuperclass(); c != Object.class; c = c.getSuperclass()) for (Field f : c.getDeclaredFields())
            if (!Modifier.isStatic(f.getModifiers()) && f.getType().isInterface()) { f.setAccessible(true); f.set(target, stub(f.getType(), quiet)); }
        DSICarplay phone = (DSICarplay) stub(DSICarplay.class, (m, x) -> { did.add(m.getName() + (x == null ? "" : x[0])); return null; });
        Field conn = field(HsmTarget.class, "dsiCarplay"); conn.set(target, phone);
        CarPlayGlobalProperies p = new CarPlayGlobalProperies(target);
        ASLCarplayServicesImpl services = new ASLCarplayServicesImpl();
        field(HsmTarget.class, "clusterService").set(target, services);
        Field api = field(ASLCarPlayFactory.class, "apiInstance"); api.set(null, stub(api.getType(), (m, x) -> services));
        ASLHandler asl = new ASLHandler(target, p, null, null, null, null);
        Runnable enter = () -> { try { asl.handleAslApiEnterCarPlayCanvas((de.vw.mib.genericevents.EventGeneric) event()); } catch (Exception e) { did.add(e.toString()); } };

        Buttons.start(); Buttons.start();
        services.setGlobalProperties(p);
        // button, app on the phone, the car's events: press, release, held, release after that
        int[][] keys = {{4, 3, 361, 360, 307, 362}, {3, 2, 341, 342, 339, 340}, {1, 4, 326, 325, 328, 327}};
        String[] names = {"nav", "phone", "media"};
        for (int i = 0; i < 3; i++) {
            int[] k = keys[i]; String b = names[i] + ": ", app = "requestUI" + k[1], click = "event" + k[2] + " event" + k[3];
            String held = "event" + k[2] + " event" + k[4] + " event" + k[5];
            setting(""); p.setConnectionState(2); p.setCanvasVisible(false);
            tap(k[0]); ok(click, b + "no phone: the car's");
            hold(k[0]); ok(held, b + "no phone, held");
            p.setConnectionState(3); p.setCurrentScreenSource(1);
            tap(k[0]); ok("event2110065", b + "phone connected: App-Connect");
            enter.run(); ok(app, b + "... and there it asks for the app");
            same(conn, target, phone, b);
            p.setCanvasVisible(false); p.setCurrentScreenSource(1);
            enter.run(); ok("requestUI0", b + "entered another way: as always");
            p.setCanvasVisible(true); p.setCurrentScreenSource(2);
            tap(k[0]); ok(app, b + "CarPlay on the screen: the app");
            hold(k[0]); ok(app + " event" + k[4] + " " + click, b + "held: the car's");
            p.setCanvasVisible(false);
            tap(k[0]); ok(app + " event2110065", b + "the phone has the screen, the menus are elsewhere");
            p.setCurrentScreenSource(1);
            tap(k[0]); tap(k[0]); did.clear(); enter.run(); ok(app, b + "pressed twice");
            same(conn, target, phone, b + "twice");
            p.setCanvasVisible(false);
            setting(names[i] + "_button=last\n"); tap(k[0]); enter.run(); ok("event2110065 requestUI0", b + "last app");
            p.setCanvasVisible(false);
            setting(names[i] + "_button=car\n"); tap(k[0]); ok(click, b + "set to the car's");
            hold(k[0]); ok(held, b + "set to the car's, held");
            int[] o = keys[(i + 1) % 3]; tap(o[0]); enter.run(); ok("event2110065 requestUI" + o[1], b + "the others aren't changed by that");
            p.setCanvasVisible(false);
            setting(names[i] + "_button=other\n"); tap(k[0]); ok("event2110065", b + "a word it doesn't know: CarPlay"); enter.run(); did.clear();
        }
        setting(""); p.setCanvasVisible(false);
        tap(4); tap(1); did.clear(); enter.run(); ok("requestUI4", "two buttons: the last one counts");
        for (int[] k : new int[][] {{5, 263, 264}, {15, 282, 281}, {78, 320, 319}}) { tap(k[0]); ok("event" + k[1] + " event" + k[2], "button " + k[0] + " as always"); }
        p.setCanvasVisible(false);
        tap(4); did.clear(); target.getDSICarPlay().postButtonEvent(3, 0); target.getDSICarPlay().requestNightMode(true); ok("postButtonEvent3 requestNightModetrue", "everything else goes through");
        conn.set(target, null); p.setCanvasVisible(true);
        tap(1); ok("event326 event325", "something is wrong: the car's");
        conn.set(target, phone);
        tap(1); ok("event326 event325", "... and from then on"); tap(4); ok("requestUI3", "... the others still work");
        System.out.println("ButtonsCheck: " + n + " checks, " + bad + " failed");
        System.exit(bad == 0 ? 0 : 1);
    }
    static Object event() throws Exception {
        Constructor<?> c = de.vw.mib.genericevents.EventGeneric.class.getDeclaredConstructor(); c.setAccessible(true);
        de.vw.mib.genericevents.EventGeneric e = (de.vw.mib.genericevents.EventGeneric) c.newInstance(); e.setInt(0, 0); return e;
    }
}
