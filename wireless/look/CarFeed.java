/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.wlcp.look;

import de.vw.mib.asl.framework.internal.framework.ServiceManager;
import de.vw.mib.asl.framework.internal.framework.dsi.util.Constants;
import de.vw.mib.asl.framework.internal.framework.dsi.util.Utils;
import de.vw.mib.reflection.InvocationHandler;
import java.lang.reflect.Method;
import org.dsi.ifc.base.DSIBase;
import org.dsi.ifc.base.DSIListener;

/** The car's updates into one Car while a screen of ours wants them (docs/look.md): the home screen starts it when it is
 *  shown and stops it when it goes. Only the attributes the screens use are asked for, each service with the unit's own
 *  listener object (ServiceManager.reflectionFactory.newListenersProxy, as the factory's menus and CarRecorder), and given
 *  back at stop(). Every update is copied into the Car on the car's thread; nothing else happens there.
 *
 *  Nothing here throws: a service the car hasn't is left out (and counted in missing()). Java 1.2 only. */
public final class CarFeed {
    /** the services, in org.dsi.ifc, and their attributes (DSICarVehicleStates.ATTR_..., DSICarKombi..., DSICarComfort...) */
    static final String[] SERVICES = {"carvehiclestates.DSICarVehicleStates", "carkombi.DSICarKombi", "carcomfort.DSICarComfort"};
    static final int[][] ATTRIBUTES = {
        {14, 15},                   // DynamicVehicleInfoHighFrequent, MidFrequent
        {8, 63, 64, 65, 69},        // BCCurrentRange1, BCCoolantTemperature, BCOilTemperatureValue, BCOutsideTemperature, BCTotalCurrentRange
        {7}};                       // DoorLockingLockStatus

    /** where the services come from: the unit's DSI proxy, or the checks' stand-ins */
    public interface Services {
        DSIBase get(Class service) throws Exception;
    }

    public static Services services = new Services() {
        public DSIBase get(Class service) throws Exception {
            return de.vw.mib.asl.internal.impl.system.SystemServicesProvider.getSystemServices().getDsiProxy().getService(null, service);
        }
    };

    public static final Car CAR = new Car();
    private static final DSIBase[] using = new DSIBase[SERVICES.length];
    private static final DSIListener[] listeners = new DSIListener[SERVICES.length];
    private static int missing;

    private CarFeed() {
    }

    /** Asks the car for the values, once; again after stop(). */
    public static synchronized void start() {
        missing = 0;
        for (int i = 0; i < SERVICES.length; i++) {
            if (using[i] != null) {
                continue;
            }
            try {
                Class service = Class.forName("org.dsi.ifc.".concat(SERVICES[i]));
                DSIBase s = services.get(service);
                if (s == null) {
                    missing++;
                    continue;
                }
                if (listeners[i] == null) {
                    listeners[i] = ServiceManager.reflectionFactory.newListenersProxy(
                            Utils.getTypeIndex(Class.forName("org.dsi.ifc.".concat(SERVICES[i]).concat("Listener"))),
                            Constants.PROXY_OAP, new Copy());
                }
                s.setNotification(ATTRIBUTES[i], listeners[i]);
                using[i] = s;
            } catch (Throwable t) {
                missing++;
                HomeScreen.log("CAR_FEED ".concat(SERVICES[i]).concat(" ").concat(String.valueOf(t)));
            }
        }
    }

    /** Gives every attribute back. */
    public static synchronized void stop() {
        for (int i = 0; i < SERVICES.length; i++) {
            try {
                if (using[i] != null) {
                    using[i].clearNotification(ATTRIBUTES[i], listeners[i]);
                }
            } catch (Throwable t) {
                HomeScreen.log("CAR_FEED_STOP ".concat(String.valueOf(t)));
            }
            using[i] = null;
        }
    }

    public static synchronized boolean running() {
        for (int i = 0; i < using.length; i++) {
            if (using[i] != null) {
                return true;
            }
        }
        return false;
    }

    static synchronized int missing() {
        return missing;
    }

    /** the handler of the listener objects: every update into CAR */
    static final class Copy extends InvocationHandler {
        public Object invoke(Object proxy, Method m, int index, Object[] args) {
            try {
                if (m != null) {
                    CAR.update(m.getName(), args, System.currentTimeMillis());
                }
            } catch (Throwable t) {
                // never back into the car's thread
            }
            return null;
        }
    }
}
