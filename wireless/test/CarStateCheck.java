// SPDX-License-Identifier: GPL-3.0-or-later
package com.wlcp.look;

import java.io.File;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** CarState (the pack store's word on a parked car) from the combined jar, with the unit's own listener object and a stand-in for
 *  its DSIGeneralVehicleStates: asked only while a bundle waits, parked = brake on and standing still, both valid, the request
 *  for the guard after five seconds parked and again after a minute, the attributes given back when nothing waits. */
public final class CarStateCheck {
    static int n, bad;
    static Object listener;
    static final List<String> calls = new ArrayList<>();

    static void ok(String what, boolean cond) {
        n++;
        if (!cond) { bad++; System.out.println("FAIL car state: " + what); }
    }

    static String read(File f) throws Exception { return f.exists() ? new String(Files.readAllBytes(f.toPath())) : null; }

    static void car(String m, boolean on, int valid) throws Exception {
        org.dsi.ifc.generalvehiclestates.DSIGeneralVehicleStatesListener l = (org.dsi.ifc.generalvehiclestates.DSIGeneralVehicleStatesListener) listener;
        if (m.equals("brake")) l.updateParkingBrake(on, valid); else l.updateVehicleStandstill(on, valid);
    }

    public static void main(String[] a) throws Exception {
        de.vw.mib.asl.framework.internal.framework.reflection.util.StartupUtil.initialize();      // as the unit at its start
        CarFeed.services = c -> (org.dsi.ifc.base.DSIBase) Proxy.newProxyInstance(ClassLoader.getSystemClassLoader(), new Class<?>[] {c}, (p, m, x) -> {
            if (m.getName().equals("hashCode")) return System.identityHashCode(p);
            if (m.getName().equals("equals")) return p == x[0];
            if (m.getName().equals("setNotification") && x != null && x.length == 2) { listener = x[1]; calls.add("set " + c.getSimpleName() + " " + Arrays.toString((int[]) x[0])); }
            if (m.getName().equals("clearNotification") && x != null && x.length == 2) calls.add("clear " + c.getSimpleName());
            return null;
        });
        File t = Files.createTempDirectory("carstate").toFile(), in = new File(t, "inbox"), ram = new File(t, "ram");
        CarState.inbox = in.getPath(); CarState.ram = ram.getPath();
        File car = new File(ram, "car"), req = new File(ram, "ota.request");

        CarState.step(1000);
        ok("no inbox: the car is not asked and nothing is written", calls.isEmpty() && !car.exists());
        in.mkdirs(); new File(in, "b.tar.ok").createNewFile();
        CarState.step(2000);
        ok("a mark without its bundle is no bundle", calls.isEmpty() && !car.exists());
        new File(in, "b.tar").createNewFile();
        CarState.step(3000);
        ok("a bundle waits: the car asked for standstill and parking brake", calls.equals(Arrays.asList("set DSIGeneralVehicleStates [22, 28]")));
        ok("the file: n, not parked, nothing known yet", "n=1\nparked=no\nbrake=unknown\nstill=unknown\n".equals(read(car)));
        CarState.step(4000);
        ok("asked once; n counts up", calls.size() == 1 && read(car).startsWith("n=2\n"));
        car("brake", true, 1);
        CarState.step(5000);
        ok("the brake alone is not parked", read(car).contains("parked=no\nbrake=on\nstill=unknown"));
        car("still", true, 0);
        CarState.step(6000);
        ok("a standstill the car does not vouch for is not known", read(car).contains("parked=no\nbrake=on\nstill=unknown"));
        car("still", true, 1);
        CarState.step(10000);
        ok("brake on and standing still: parked", read(car).contains("parked=yes\nbrake=on\nstill=yes") && CarState.parked());
        ok("no request before five seconds", !req.exists());
        CarState.step(14000);
        ok("still not", !req.exists());
        CarState.step(15000);
        ok("parked five seconds: the request for the guard", req.exists() && read(req).equals("at=15000\n"));
        req.delete();
        CarState.step(20000);
        ok("not again within a minute", !req.exists());
        CarState.step(75000);
        ok("again after a minute while the bundle waits", req.exists());
        req.delete();
        car("still", false, 1);
        CarState.step(76000);
        ok("moving again: not parked", read(car).contains("parked=no\nbrake=on\nstill=no") && !CarState.parked());
        car("still", true, 1);
        CarState.step(77000);
        CarState.step(81000);
        ok("parked again: the five seconds count from the new start", !req.exists());
        car("brake", false, 1);
        CarState.step(83000);
        ok("the brake off: not parked (a red light)", read(car).contains("parked=no\nbrake=off\nstill=yes"));
        new File(in, "b.tar").delete(); new File(in, "b.tar.ok").delete();
        CarState.step(90000);
        ok("nothing waits: the attributes given back", calls.get(calls.size() - 1).equals("clear DSIGeneralVehicleStates"));
        String last = read(car);
        CarState.step(91000);
        ok("and nothing written any more", last.equals(read(car)));
        new File(in, "c.tar").createNewFile(); new File(in, "c.tar.ok").createNewFile();
        CarState.step(92000);
        ok("the next bundle: asked again, nothing known from before", calls.get(calls.size() - 1).equals("set DSIGeneralVehicleStates [22, 28]")
           && read(car).contains("parked=no\nbrake=unknown\nstill=unknown"));
        CarFeed.services = c -> { throw new RuntimeException("no such service"); };
        CarState.stop();
        CarState.step(93000);
        ok("a car without the service: no throw, not parked", read(car).contains("parked=no"));
        System.out.println(bad == 0 ? "CarStateCheck: " + n + " checks, 0 failed" : "CarStateCheck: " + bad + " of " + n + " failed");
        System.exit(bad == 0 ? 0 : 1);
    }
}
