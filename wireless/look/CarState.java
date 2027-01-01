/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.wlcp.look;

import de.vw.mib.asl.framework.internal.framework.ServiceManager;
import de.vw.mib.asl.framework.internal.framework.dsi.util.Constants;
import de.vw.mib.asl.framework.internal.framework.dsi.util.Utils;
import de.vw.mib.reflection.InvocationHandler;
import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Method;
import org.dsi.ifc.base.DSIBase;
import org.dsi.ifc.base.DSIListener;

/** The pack store's word from the menus (wireless/ota/README.md): is the car parked? Only while a bundle waits in the store's
 *  inbox (ota.sh receive put it there): then it asks the car for the parking brake and the standstill (DSIGeneralVehicleStates,
 *  with the unit's own listener object, as CarFeed), writes /ramdisk/wlcp/car every second (n= counting up, parked= yes or no,
 *  which ota.sh apply reads) and, once the car has been parked for SETTLE_MS, leaves ota.request for the guard, which runs ota.sh
 *  apply (port/card.py, g_ota). Asked again after AGAIN_MS while the bundle still waits. Nothing waiting: the attributes are
 *  given back and nothing is written.
 *
 *  Parked = parking brake on and standing still, both said by the car since it was asked; a red light is not parked. Started
 *  once by the menu package (port/hmi.py, WlHook); nothing here throws. Java 1.2 only. */
public final class CarState implements Runnable {
    public static String inbox = "/mnt/ota/wlcp/inbox", ram = "/ramdisk/wlcp";
    public static long every = 1000L;
    static final long SETTLE_MS = 5000L, AGAIN_MS = 60000L;
    /** DSIGeneralVehicleStates.ATTR_VEHICLESTANDSTILL, ATTR_PARKINGBRAKE */
    static final int[] ATTRIBUTES = {22, 28};
    static final String SERVICE = "org.dsi.ifc.generalvehiclestates.DSIGeneralVehicleStates";
    /** org.dsi.ifc.global's valid state of a value, as Car reads the speed's */
    static final int VALID = 1;

    static volatile boolean brake, still, brakeKnown, stillKnown;
    private static DSIBase using;
    private static DSIListener listener;
    private static Thread thread;
    private static long n, parkedSince, asked;

    private CarState() {
    }

    /** Once; again does nothing. */
    public static synchronized void start() {
        if (thread != null) {
            return;
        }
        thread = new Thread(new CarState(), "wlcp-carstate");
        thread.setDaemon(true);
        thread.start();
    }

    public void run() {
        for (;;) {
            try {
                step(System.currentTimeMillis());
            } catch (Throwable t) {
                // never out of here
            }
            try {
                Thread.sleep(every);
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    /** one round: the checks call it with their own clock */
    public static synchronized void step(long now) {
        if (!waiting()) {
            stop();
            parkedSince = 0;
            return;
        }
        listen();
        boolean parked = parked();
        n++;
        write("car", "n=".concat(String.valueOf(n)).concat("\nparked=").concat(parked ? "yes" : "no")
                .concat("\nbrake=").concat(brakeKnown ? (brake ? "on" : "off") : "unknown")
                .concat("\nstill=").concat(stillKnown ? (still ? "yes" : "no") : "unknown").concat("\n"));
        if (!parked) {
            parkedSince = 0;
            return;
        }
        if (parkedSince == 0) {
            parkedSince = now;
        }
        if (now - parkedSince >= SETTLE_MS && (asked == 0 || now - asked >= AGAIN_MS)) {
            write("ota.request", "at=".concat(String.valueOf(now)).concat("\n"));
            asked = now;
            HomeScreen.log("CAR_STATE parked with a bundle waiting: the guard is asked to apply it");
        }
    }

    public static boolean parked() {
        return brakeKnown && stillKnown && brake && still;
    }

    /** a bundle in the inbox that receive finished (NAME and NAME.ok) */
    static boolean waiting() {
        String[] names = new File(inbox).list();
        if (names == null) {
            return false;
        }
        for (int i = 0; i < names.length; i++) {
            String s = names[i];
            if (s.endsWith(".ok") && new File(inbox, s.substring(0, s.length() - 3)).isFile()) {
                return true;
            }
        }
        return false;
    }

    private static void listen() {
        if (using != null) {
            return;
        }
        try {
            Class service = Class.forName(SERVICE);
            DSIBase s = CarFeed.services.get(service);
            if (s == null) {
                return;
            }
            if (listener == null) {
                listener = ServiceManager.reflectionFactory.newListenersProxy(
                        Utils.getTypeIndex(Class.forName(SERVICE.concat("Listener"))), Constants.PROXY_OAP, new Updates());
            }
            brakeKnown = stillKnown = false;
            s.setNotification(ATTRIBUTES, listener);
            using = s;
        } catch (Throwable t) {
            HomeScreen.log("CAR_STATE ".concat(String.valueOf(t)));
        }
    }

    static void stop() {
        if (using == null) {
            return;
        }
        try {
            using.clearNotification(ATTRIBUTES, listener);
        } catch (Throwable t) {
            HomeScreen.log("CAR_STATE_STOP ".concat(String.valueOf(t)));
        }
        using = null;
        brakeKnown = stillKnown = false;
    }

    /** NAME in the ram folder: written beside and renamed, so a reader never sees half of it */
    private static void write(String name, String text) {
        File dir = new File(ram), f = new File(dir, name), tmp = new File(dir, name.concat(".new"));
        FileOutputStream o = null;
        try {
            dir.mkdirs();
            o = new FileOutputStream(tmp);
            o.write(text.getBytes());
            o.close();
            o = null;
            if (!tmp.renameTo(f)) {
                f.delete();
                tmp.renameTo(f);
            }
        } catch (Throwable t) {
            // the next round tries again
        } finally {
            try {
                if (o != null) {
                    o.close();
                }
            } catch (Throwable t) {
                // nothing more to do
            }
        }
    }

    /** the handler of the listener object: updateParkingBrake(boolean, int), updateVehicleStandstill(boolean, int) */
    static final class Updates extends InvocationHandler {
        public Object invoke(Object proxy, Method m, int index, Object[] args) {
            try {
                if (m == null || args == null || args.length < 2 || !(args[0] instanceof Boolean) || !(args[1] instanceof Integer)) {
                    return null;
                }
                // the second is the car's word on the value: VALID (1), or not known now
                boolean valid = ((Integer) args[1]).intValue() == VALID;
                boolean on = valid && ((Boolean) args[0]).booleanValue();
                String name = m.getName();
                if (name.equals("updateParkingBrake")) {
                    brake = on;
                    brakeKnown = valid;
                } else if (name.equals("updateVehicleStandstill")) {
                    still = on;
                    stillKnown = valid;
                }
            } catch (Throwable t) {
                // never back into the car's thread
            }
            return null;
        }
    }
}
