package com.wlcp.hmi;

import de.vw.mib.asl.framework.internal.framework.reflection.util.StartupUtil;
import de.vw.mib.reflection.InvocationHandler;
import java.io.File;
import java.lang.reflect.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.dsi.ifc.base.DSIListener;
import org.dsi.ifc.carvehiclestates.DSICarVehicleStatesListener;
import org.dsi.ifc.carvehiclestates.DynamicVehicleInfoHighFrequent;
import org.dsi.ifc.global.CarBCSpeed;

/**
 * The car-data recorder (CarRecorder) with the unit's own listener proxies (VW's reflection factory, started as the unit
 * starts it), a stand-in for the car's services, and the request file as wl.sh writes it; then the recording back into the
 * car's objects (CarReplay). Only getService and setNotification, which need the car, are not the unit's.
 */
public final class CarDataCheck {
    static int n, bad;

    static void ok(boolean good, String what) { n++; if (!good) { bad++; System.out.println("FAIL " + what); } else System.out.println("  ok   " + what); }

    static final class Seen extends InvocationHandler {
        final List<String> calls = new ArrayList<>();
        Object[] lastArgs;

        public Object invoke(Object proxy, Method m, int index, Object[] args) {
            calls.add(m == null ? "#" + index : m.getName());
            lastArgs = args == null ? null : args.clone();
            return null;
        }
    }

    /** the car as the checks play it: the unit's listener proxies, no services */
    static final class DeskCar implements CarRecorder.Car {
        final Map<String, DSIListener> listening = new LinkedHashMap<>();
        final List<String> stopped = new ArrayList<>();

        public Object listen(String service, InvocationHandler h) throws Exception {
            if (service.startsWith("carseat.")) throw new IllegalStateException("no seat module in this car");
            DSIListener l = CarRecorder.listener(service, h);
            listening.put(service, l);
            return service;
        }

        public void stop(Object o) { stopped.add((String) o); }

        DSICarVehicleStatesListener states() { return (DSICarVehicleStatesListener) listening.get("carvehiclestates.DSICarVehicleStates"); }
    }

    static DynamicVehicleInfoHighFrequent info(float kmh, int rpm, byte pedal) {
        DynamicVehicleInfoHighFrequent i = new DynamicVehicleInfoHighFrequent();
        i.vehicleSpeed = new CarBCSpeed(1, kmh, 0);
        i.engineSpeed = rpm;
        i.acceleratorPosition = pedal;
        i.lateralAcceleration = 0.35f;
        return i;
    }

    static String format(Object o) { StringBuffer b = new StringBuffer(); CarRecorder.format(o, b, 0); return b.toString(); }

    static void waitFor(Path p, int ms) throws InterruptedException { for (int t = 0; t < ms && !Files.exists(p); t += 50) Thread.sleep(50); }

    public static void main(String[] a) throws Exception {
        Path dir = Files.createTempDirectory("cardata");
        CarRecorder.out = dir.resolve("cardata.txt").toString();
        CarRecorder.request = dir.resolve("cardata.request").toString();

        // what wl.sh writes, and what is made of it
        ok(CarRecorder.seconds("30\n") == 30, "the request: 30 s");
        ok(CarRecorder.seconds("") == 60 && CarRecorder.seconds("0") == 60 && CarRecorder.seconds("x") == 60, "an empty, zero or wrong request: a minute");
        ok(CarRecorder.seconds("9999") == 600, "over 600 s: 600");

        // the unit's listener proxies for every service the recorder listens to
        StartupUtil.initialize();
        for (String s : CarRecorder.SERVICES) {
            Seen h = new Seen();
            DSIListener l = null;
            try { l = CarRecorder.listener(s, h); } catch (Throwable t) { System.out.println("       " + s + ": " + t); }
            ok(l != null && Class.forName("org.dsi.ifc." + s + "Listener").isInstance(l), "the unit's listener proxy for " + CarRecorder.shortName(s));
        }
        Seen h = new Seen();
        DSICarVehicleStatesListener l = (DSICarVehicleStatesListener) CarRecorder.listener("carvehiclestates.DSICarVehicleStates", h);
        DynamicVehicleInfoHighFrequent i50 = info(50f, 2100, (byte) 12);
        l.updateDynamicVehicleInfoHighFrequent(i50, 1);
        ok(h.calls.equals(Collections.singletonList("updateDynamicVehicleInfoHighFrequent")), "an update comes to the handler with its method's name: " + h.calls);
        ok(h.lastArgs != null && h.lastArgs.length == 2 && h.lastArgs[0] == i50 && Integer.valueOf(1).equals(h.lastArgs[1]), "... and its arguments");

        // the text of an update
        ok(format(new CarBCSpeed(1, 52.5f, 1)).equals("org.dsi.ifc.global.CarBCSpeed{speedValueState=1,speedValue=52.5,speedUnit=1}"), "an object: its class and public fields");
        ok(format("a \"b\"\n\u00e9").equals("\"a \\\"b\\\"\\n\\u00e9\""), "text: quoted, escaped, ASCII only");
        ok(format(new int[] {1, 2}).equals("[1,2]") && format(null).equals("null"), "arrays and null");

        // a recording: the car's updates while it runs, one service that isn't there, everything given back
        DeskCar car = new DeskCar();
        CarRecorder.car = car;
        Constructor<CarRecorder> c = CarRecorder.class.getDeclaredConstructor();
        c.setAccessible(true);
        CarRecorder r = c.newInstance();
        String[] text = new String[1];
        Thread t = new Thread(() -> { try { text[0] = r.record(2); } catch (Exception e) { text[0] = "THREW " + e; } });
        t.start();
        for (int k = 0; k < 40 && car.listening.size() < CarRecorder.SERVICES.length - 1; k++) Thread.sleep(25);
        DSICarVehicleStatesListener car1 = car.states();
        car1.updateDynamicVehicleInfoHighFrequent(info(50f, 2100, (byte) 12), 1);
        car1.updateDynamicVehicleInfoHighFrequent(info(50.5f, 2150, (byte) 13), 1);   // too soon: left out
        Thread.sleep(250);
        car1.updateDynamicVehicleInfoHighFrequent(info(51f, 2200, (byte) 14), 1);
        Thread.sleep(250);
        car1.updateDynamicVehicleInfoHighFrequent(info(51f, 2200, (byte) 14), 1);      // the same: left out
        car1.updateVINData("WVWZZZAUZ\"X\"", 1);
        t.join(10000);
        String all = text[0];
        System.out.println("       --- the recording\n" + all.replaceAll("(?m)^", "       | "));
        List<String> lines = new ArrayList<>();
        for (String s : all.split("\n")) if (!s.startsWith("#")) lines.add(s);
        ok(all.startsWith("# car data, 2 s\n"), "the heading");
        ok(lines.size() == 3, "three lines: one too soon and one the same left out (" + lines.size() + ")");
        ok(lines.size() > 0 && lines.get(0).matches("\\d+ CarVehicleStates updateDynamicVehicleInfoHighFrequent org\\.dsi\\.ifc\\.carvehiclestates\\.DynamicVehicleInfoHighFrequent\\{.*vehicleSpeed=org\\.dsi\\.ifc\\.global\\.CarBCSpeed\\{speedValueState=1,speedValue=50\\.0,speedUnit=0\\}.* 1"), "the line: time, service, method, the object, the attribute's state");
        ok(all.contains("# CarSeat: not listened to: java.lang.IllegalStateException: no seat module in this car\n"), "a service that isn't there: a note");
        ok(all.contains("CarVehicleStates updateDynamicVehicleInfoHighFrequent=4"), "the count of every update, those left out too");
        ok(car.stopped.size() == CarRecorder.SERVICES.length - 1 && car.stopped.containsAll(car.listening.keySet()), "every service listened to is given back");
        Path file = Paths.get(CarRecorder.out);
        ok(Files.exists(file) && new String(Files.readAllBytes(file), StandardCharsets.ISO_8859_1).equals(all) && !Files.exists(Paths.get(CarRecorder.out + ".new")), "the file is written, whole");

        // back into the car's objects
        CarReplay rp = CarReplay.read(file);
        ok(rp.updates.size() == 3 && rp.notes.size() >= 3, "the recording reads back: " + rp.updates.size() + " updates");
        DynamicVehicleInfoHighFrequent back = (DynamicVehicleInfoHighFrequent) rp.updates.get(1).args[0];
        ok(back.vehicleSpeed.speedValue == 51f && back.engineSpeed == 2200 && back.acceleratorPosition == 14 && back.lateralAcceleration == 0.35f, "... as the same objects");
        ok(format(rp.updates.get(2).args[0]).equals("\"WVWZZZAUZ\\\"X\\\"\""), "... and the same text");
        boolean same = true;
        for (int k = 0; k < rp.updates.size(); k++) {
            StringBuffer b = new StringBuffer();
            for (Object o : rp.updates.get(k).args) { b.append(' '); CarRecorder.format(o, b, 0); }
            same &= lines.get(k).endsWith(rp.updates.get(k).method.getName() + b);
        }
        ok(same, "every update written again is the line it was read from");
        Seen played = new Seen();
        int p = rp.play("CarVehicleStates", CarRecorder.listener("carvehiclestates.DSICarVehicleStates", played));
        ok(p == 3 && played.calls.equals(Arrays.asList("updateDynamicVehicleInfoHighFrequent", "updateDynamicVehicleInfoHighFrequent", "updateVINData")), "played into a listener, in order");

        // the request as wl.sh writes it: the thread finds it, takes it away and records
        Files.delete(file);
        CarRecorder.pollMs = 100;
        CarRecorder.start();
        Files.write(Paths.get(CarRecorder.request), "1\n".getBytes());
        waitFor(file, 8000);
        ok(Files.exists(file) && !Files.exists(Paths.get(CarRecorder.request)), "a request: the thread records and takes the request away");
        ok(Files.exists(file) && new String(Files.readAllBytes(file)).startsWith("# car data, 1 s\n"), "... for the seconds asked");

        System.out.println("car data: " + n + " checks, " + bad + " failed");
        System.exit(bad == 0 ? 0 : 1);
    }
}
