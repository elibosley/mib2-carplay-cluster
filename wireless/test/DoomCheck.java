package com.wlcp.hmi;

import de.vw.mib.asl.framework.internal.framework.ServiceManager;
import de.vw.mib.asl.internal.impl.system.SystemServicesProvider;
import de.vw.mib.asl.internal.system.input.TouchInputDeviceImpl;
import de.vw.mib.asl.internal.system.keypanel.lock.KeyLockManager;
import de.vw.mib.input.internal.InputManagerImpl;
import java.io.File;
import java.lang.reflect.*;
import java.net.DatagramPacket; import java.net.DatagramSocket; import java.net.InetAddress;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import org.dsi.ifc.generalvehiclestates.*;
import org.dsi.ifc.keypanel.*;

/** The menu's side of Doom with the unit's own touch panel, input manager and key lock; the car, the guard and the game are played here. */
public final class DoomCheck {
    static int n, bad;
    static final List<String> menus = Collections.synchronizedList(new ArrayList<>());      // touches that reached the menus
    static final BlockingQueue<String> game = new LinkedBlockingQueue<>();                   // what the game was sent
    static DSIGeneralVehicleStatesListener car;
    static final List<DSIKeyPanelListener> panel = new ArrayList<>();
    static final File ram = new File("/ramdisk/wlcp");

    static void ok(boolean good, String what) { n++; if (!good) { bad++; System.out.println("FAIL " + what); } }
    interface Call { Object of(Method m, Object[] a); }
    static Object stub(Class<?> t, Call c) {
        return Proxy.newProxyInstance(ClassLoader.getSystemClassLoader(), new Class<?>[] {t}, (p, m, a) -> {
            if (m.getName().equals("hashCode")) return 1;
            if (m.getName().equals("equals")) return p == a[0];
            Object o = c.of(m, a); Class<?> r = m.getReturnType();
            return o != null ? o : r == boolean.class ? Boolean.FALSE : r == int.class ? (Object) 0 : r.isInterface() ? stub(r, c) : null;
        });
    }
    static void set(Class<?> c, String name, Object v) throws Exception { Field f = c.getDeclaredField(name); f.setAccessible(true); f.set(null, v); }
    static Object get(Class<?> c, String name, Object o) throws Exception { Field f = c.getDeclaredField(name); f.setAccessible(true); return f.get(o); }
    /** As the unit's AslTargetSystemKeyPanelHandling.processTouchEvent hands a touch of the panel on (MU1427): to the framework's dispatcher. */
    static void touch(int gesture, int x, int y) {
        de.vw.mib.event.dispatcher.SystemEventDispatcher d = ServiceManager.eventDispatcher;
        if (gesture == 4) d.createAndSubmitTouchEventPress(x, y, 7);
        else if (gesture == 5) d.createAndSubmitTouchEventDrag(x, y, 0, 0, 7);
        else if (gesture == 3) d.createAndSubmitTouchEventRelease(x, y, 7);
        else if (gesture == 1) d.createAndSubmitTouchEventClick(x, y, 0, 7);
        else d.createAndSubmitTouchEventRotation(x, 7);
    }
    static void key(int key, int state) { for (DSIKeyPanelListener l : new ArrayList<>(panel)) l.updateKey2(13, key, state, 0, 1); }
    static void turn(int steps) { turn(16, steps); }
    static void turn(int key, int steps) { for (DSIKeyPanelListener l : new ArrayList<>(panel)) l.updateEncoder2(13, key, steps, 0, 1); }
    static void state(String s) throws Exception { Files.write(Paths.get(ram + "/new"), (s + "\n").getBytes()); Files.move(Paths.get(ram + "/new"), Paths.get(ram + "/doom.state"), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
    interface Is { boolean now() throws Exception; }
    static boolean within(int ms, Is c) throws Exception { long t = System.currentTimeMillis(); while (!c.now()) { if (System.currentTimeMillis() - t > ms) return false; Thread.sleep(10); } return true; }
    static boolean text(String want) throws Exception { return within(4000, () -> Doom.text().equals(want)); }
    /** the next message that isn't a "P" */
    static String sent() throws Exception { long end = System.currentTimeMillis() + 1500; for (;;) { String s = game.poll(Math.max(1, end - System.currentTimeMillis()), TimeUnit.MILLISECONDS); if (s == null || !s.equals("P")) return String.valueOf(s); } }
    static boolean silent() throws Exception { game.clear(); return game.poll(1200, TimeUnit.MILLISECONDS) == null; }
    static File request = new File(ram, "doom.request");
    static boolean asked(int ms) throws Exception { boolean b = within(ms, request::exists); request.delete(); return b; }
    static void play(String what) throws Exception {
        within(2000, () -> !Doom.text().equals(Texts.DOOM_STARTING)); Thread.sleep(50);
        Doom.start(); ok(asked(3000), what + ": the guard is asked"); state("starting"); state("running");
        Thread.sleep(600); game.clear();
    }

    public static void main(String[] a) throws Exception {
        ram.mkdirs(); new File("/mnt/persist/wlcp/doom").mkdirs();
        DatagramSocket s = new DatagramSocket(Doom.PORT, InetAddress.getByName("127.0.0.1"));
        Thread t = new Thread(() -> { try { for (;;) { DatagramPacket p = new DatagramPacket(new byte[64], 64); s.receive(p); game.add(new String(p.getData(), 0, p.getLength())); } } catch (Exception e) { } }); t.setDaemon(true); t.start();
        Call quiet = (m, x) -> null;
        for (Class<?> c : new Class<?>[] {ServiceManager.class, de.vw.mib.input.internal.ServiceManager.class}) for (Field f : c.getDeclaredFields())
            if (Modifier.isStatic(f.getModifiers()) && !Modifier.isFinal(f.getModifiers()) && f.getType().isInterface()) { f.setAccessible(true); if (f.get(null) == null) f.set(null, stub(f.getType(), quiet)); }
        // the menus' dispatcher, written down as the input manager's event types: press 11, drag 3, release 0, tap 2; others not
        set(ServiceManager.class, "eventDispatcher", stub(de.vw.mib.event.dispatcher.SystemEventDispatcher.class, (m, x) -> { String n = m.getName();
            if (n.equals("createAndSubmitTouchEventPress")) menus.add("11:" + x[0] + "," + x[1]); else if (n.equals("createAndSubmitTouchEventDrag")) menus.add("3:" + x[0] + "," + x[1]);
            else if (n.equals("createAndSubmitTouchEventRelease")) menus.add("0:" + x[0] + "," + x[1]); else if (n.equals("createAndSubmitTouchEventClick")) menus.add("2:" + x[0] + "," + x[1]);
            else if (n.startsWith("createAndSubmitTouch")) menus.add(n); return null; }));
        final boolean[] silentCar = {true};
        final int[][] wanted = new int[1][];
        Object vehicle = stub(DSIGeneralVehicleStates.class, (m, x) -> { if (m.getName().equals("setNotification")) { car = (DSIGeneralVehicleStatesListener) x[1]; wanted[0] = (int[]) x[0]; } return null; });
        Object keys = stub(DSIKeyPanel.class, (m, x) -> { if (m.getName().equals("setNotification")) panel.add((DSIKeyPanelListener) x[1]); return null; });
        Object proxy = stub(de.vw.mib.asl.framework.api.dsiproxy.DSIProxy.class, (m, x) -> !m.getName().equals("getService") ? null : x[1] == DSIKeyPanel.class ? keys : x[1] == DSIGeneralVehicleStates.class ? vehicle : null);
        KeyLockManager lock = new KeyLockManager((de.vw.mib.log4mib.Logger) stub(de.vw.mib.log4mib.Logger.class, quiet));
        SystemServicesProvider.setSystemServices((de.vw.mib.asl.internal.system.SystemServices) stub(de.vw.mib.asl.internal.system.SystemServices.class,
            (m, x) -> m.getName().equals("getDsiProxy") ? proxy : m.getName().equals("getKeyLockManager") ? lock : null));
        InputManagerImpl input = new InputManagerImpl();
        input.registerInputDevice(new TouchInputDeviceImpl((de.vw.mib.asl.framework.api.dsiproxy.DSIProxy) proxy));
        Object bundles = stub(ServiceManager.class.getDeclaredField("bundleContext").getType(), (m, x) -> { if (m.getName().equals("getService") && x[0] == null) throw new NullPointerException(); return null; });   // as on the unit: the registry finds nothing
        set(ServiceManager.class, "bundleContext", bundles);

        ok(!Doom.installed("/mnt/persist/wlcp"), "not installed");
        Files.write(Paths.get("/mnt/persist/wlcp/doom/run.sh"), new byte[1]); Files.write(Paths.get("/mnt/persist/wlcp/doom/doom"), new byte[1]);
        ok(Doom.installed("/mnt/persist/wlcp") && Doom.text().equals("Play"), "installed");
        touch(4, 10, 20); touch(1, 10, 20); ok(menus.toString().equals("[11:10,20, 2:10,20]") && panel.size() == 1, "before the first game: touches as always, nothing set up " + menus); menus.clear();

        Doom.start(); ok(text("Car data missing") && !request.exists(), "the car says nothing: no game");
        ok(Arrays.equals(wanted[0], new int[] {22, 28, 20}), "standstill, handbrake and reverse are asked for");
        Doom.start(); car.updateVehicleStandstill(false, 1); ok(text("Handbrake on first") && !request.exists(), "moving: no game");
        car.updateVehicleStandstill(true, 1); car.updateParkingBrake(false, 1); Doom.start(); Thread.sleep(200); ok(text("Handbrake on first") && !request.exists(), "handbrake off: no game");
        car.updateVehicleStandstill(true, 0); car.updateParkingBrake(true, 1); Doom.start(); ok(text("Car data missing") && !request.exists(), "standstill not valid: no game");
        car.updateVehicleStandstill(true, 1); car.updateReverseGear(true, 1); Doom.start(); Thread.sleep(200); ok(text("Handbrake on first") && !request.exists(), "in reverse: no game");
        car.updateReverseGear(false, 1);
        ok(menus.isEmpty() && panel.size() == 2, "keys are listened to beside the factory");
        touch(4, 1, 2); touch(5, 3, 4); touch(3, 5, 6); ok(menus.toString().equals("[11:1,2, 3:3,4, 0:5,6]"), "touches go to the menus while nothing runs " + menus); menus.clear();

        Thread.sleep(100); game.clear();
        Doom.start(); ok(Doom.text().equals("Starting...") && asked(1000), "parked: the guard is asked"); state("starting");
        ok("P".equals(game.poll(1, TimeUnit.SECONDS)), "it's told that the car is parked");
        touch(4, 1, 2); ok(menus.size() == 1 && !lock.isLocked(13, 16) && !lock.isLocked(13, 17), "not on the screen yet: the menus' touch and knobs");
        turn(17, 2); ok("null".equals(sent()), "not on the screen yet: the volume knob is the menus'");
        state("running"); Thread.sleep(600); game.clear();
        touch(3, 1, 2); ok(menus.size() == 2, "a touch that began in the menus ends there"); menus.clear();
        touch(4, 400, 240); ok("D 400 240".equals(sent()), "press"); touch(5, 400, 200); ok("M 400 200".equals(sent()), "drag"); touch(3, 400, 190); ok("U 400 190".equals(sent()), "release");
        touch(4, 760, 300); sent(); touch(6, 1, 1); touch(1, 760, 300); ok("U 760 300".equals(sent()), "tap");
        ok(menus.isEmpty(), "the menus behind see none of it");
        key(16, 1); ok("K 1 0".equals(sent()), "knob pressed"); key(16, 3); key(16, 0); ok("K 0 0".equals(sent()), "knob released");
        turn(2); ok("R 2 0".equals(sent()), "knob turned right, two clicks at once"); turn(99); ok("R 8 0".equals(sent()), "never more than 8"); turn(-1); ok("R -1 0".equals(sent()), "knob turned left"); turn(0);
        turn(17, 3); ok("V 3 0".equals(sent()), "volume knob turned up: walks"); turn(17, -40); ok("V -8 0".equals(sent()), "volume knob down: walks back, never more than 8");
        ok(lock.isLocked(13, 16) && lock.isLocked(13, 17) && !lock.isLocked(13, 4) && !lock.isLocked(13, 42), "both knobs, and only those, are taken from the menus");
        for (int k : new int[] {17, 42, 43}) { key(k, 1); key(k, 0); } ok("null".equals(sent()), "volume keys don't end it");
        Doom.start(); ok(!request.exists(), "tapped again while it runs: nothing");
        int beats = 0; game.clear(); long until = System.currentTimeMillis() + 2000; while (System.currentTimeMillis() < until) if ("P".equals(game.poll(100, TimeUnit.MILLISECONDS))) beats++;
        ok(beats >= 4 && beats <= 6, "told about twice a second: " + beats);

        car.updateReverseGear(true, 1); ok("Q".equals(sent()), "reverse: ends at once"); ok(text("Handbrake on first") && silent(), "... and says no more");
        touch(4, 7, 7); touch(3, 7, 7); ok(menus.size() == 2 && !lock.isLocked(13, 16) && !lock.isLocked(13, 17), "... the menus have touch and knobs again"); menus.clear();
        car.updateReverseGear(false, 1);
        play("moving"); touch(4, 1, 1); sent(); car.updateVehicleStandstill(false, 1); ok("Q".equals(sent()), "the car moves: ends at once"); text("Handbrake on first");
        touch(3, 1, 1); ok(menus.isEmpty(), "a touch that began in the game doesn't end in the menus"); car.updateVehicleStandstill(true, 1);
        play("handbrake"); car.updateParkingBrake(false, 1); ok("Q".equals(sent()), "handbrake released: ends at once"); text("Handbrake on first"); car.updateParkingBrake(true, 1);
        play("no more data"); car.updateVehicleStandstill(true, 0); ok("Q".equals(sent()), "standstill not valid any more: ends at once"); text("Handbrake on first"); car.updateVehicleStandstill(true, 1);
        for (int k : new int[] {4, 3, 1, 5, 6, 78}) { play("button " + k); key(k, 1); ok("Q".equals(sent()), "button " + k + ": ends at once"); ok(text("Play"), "... and can be played again"); }
        play("over"); state("ended"); ok(text("Play") && silent(), "ended by itself");
        Thread.sleep(50); Doom.start(); asked(1000); state("nogame"); ok(text("Game card not found"), "no game data");
        Thread.sleep(50); Doom.start(); asked(1000); state("failed"); ok(text("Could not start"), "did not start");
        ok(panel.size() == 2, "set up only once");
        System.out.println("DoomCheck: " + n + " checks, " + bad + " failed");
        System.exit(bad == 0 ? 0 : 1);
    }
}
