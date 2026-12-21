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

/** The NAV button with the unit's own classes: its key table and key code, its CarPlay state and what it does when CarPlay comes on
 *  the screen; only the event queue, the phone's side and the log are stand-ins. Argument: configurationmanager.res */
public final class NavKeyCheck {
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
    static void press(int key) { SystemKeyUtil.getInstance().createAndSubmitHardkeyEvent(13, key, 1); }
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

        NavKey.start(); NavKey.start();
        press(4); ok("event361", "before CarPlay is there: the car's map");
        services.setGlobalProperties(p);
        press(4); ok("event361", "CarPlay ready, no phone");
        p.setConnectionState(3); p.setCurrentScreenSource(1);
        press(4); ok("event2110065", "phone connected: App-Connect");
        enter.run(); ok("requestUI3", "... and there it asks for maps");
        if (conn.get(target) != phone) { bad++; System.out.println("FAIL the connection wasn't given back"); }
        p.setCanvasVisible(false); p.setCurrentScreenSource(1);
        enter.run(); ok("requestUI0", "entered another way: as always");
        p.setCanvasVisible(true); p.setCurrentScreenSource(2);
        press(4); ok("requestUI3", "CarPlay on the screen: its maps");
        SystemKeyUtil.getInstance().createAndSubmitHardkeyEvent(13, 4, 0); did.clear();
        SystemKeyUtil.getInstance().createAndSubmitHardkeyEvent(13, 4, 3); ok("event307 event361", "held: the car's map");
        for (int[] k : new int[][] {{5, 263}, {1, 326}, {3, 341}, {78, 320}}) { press(k[0]); ok("event" + k[1], "button " + k[0] + " as always"); }
        p.setCanvasVisible(false);
        press(4); ok("requestUI3 event2110065", "the phone has the screen, the menus are elsewhere");
        p.setCurrentScreenSource(1);
        press(4); press(4); did.clear(); enter.run(); ok("requestUI3", "pressed twice");
        if (conn.get(target) != phone) { bad++; System.out.println("FAIL the connection wasn't given back after two presses"); }
        p.setCanvasVisible(false);
        setting("nav_button=last\n"); press(4); enter.run(); ok("event2110065 requestUI0", "last app");
        p.setCanvasVisible(false);
        setting("nav_button=car\n"); press(4); ok("event361", "the car's own map");
        setting("nav_button=other\n"); press(4); ok("event2110065", "a word it doesn't know: maps"); enter.run(); did.clear();
        setting("nav_button=maps\n"); p.setCanvasVisible(false);
        press(4); did.clear(); target.getDSICarPlay().postButtonEvent(3, 0); target.getDSICarPlay().requestNightMode(true); ok("postButtonEvent3 requestNightModetrue", "everything else goes through");
        p.setConnectionState(2);
        press(4); ok("event361", "phone gone: the car's map");
        p.setConnectionState(3); conn.set(target, null); p.setCanvasVisible(true);
        press(4); ok("event361", "something is wrong: the car's map");
        press(4); ok("event361", "... and from then on");
        System.out.println("NavKeyCheck: " + n + " checks, " + bad + " failed");
        System.exit(bad == 0 ? 0 : 1);
    }
    static Object event() throws Exception {
        Constructor<?> c = de.vw.mib.genericevents.EventGeneric.class.getDeclaredConstructor(); c.setAccessible(true);
        de.vw.mib.genericevents.EventGeneric e = (de.vw.mib.genericevents.EventGeneric) c.newInstance(); e.setInt(0, 0); return e;
    }
}
