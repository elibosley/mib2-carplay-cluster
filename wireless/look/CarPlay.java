/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.wlcp.look;

import java.lang.reflect.Method;

/** The home screen's way to CarPlay: com.wlcp.hmi.CarPlayApps, found by name (the look is checked against the factory's classes
 *  only, so it may not name the add-on's others). Without it, or when it fails, CarPlay is "not connected" and the cards do the
 *  car's own things. The numbers are DSICarplay's. Java 1.2 only. */
final class CarPlay {
    static final int UI_NAVIGATION = 3, UI_MEDIA_NOWPLAYING = 5;
    static final int SKIP_FORWARD = 9, SKIP_BACKWARD = 10, PLAY_PAUSE = 15;
    /** the class; the checks put a stand-in here */
    static String name = "com.wlcp.hmi.CarPlayApps";

    private static String loaded;
    private static Method connected, open, press;

    private CarPlay() {
    }

    private static synchronized boolean load() {
        if (name.equals(loaded)) {
            return connected != null;
        }
        loaded = name;
        connected = null;
        try {
            Class c = Class.forName(name);
            Class[] number = new Class[] {Integer.TYPE};
            open = c.getMethod("open", number);
            press = c.getMethod("press", number);
            connected = c.getMethod("connected", new Class[0]);
        } catch (Throwable t) {
            HomeScreen.log("HOME_CARPLAY none: ".concat(String.valueOf(t)));
        }
        return connected != null;
    }

    static boolean connected() {
        try {
            return load() && ((Boolean) connected.invoke(null, new Object[0])).booleanValue();
        } catch (Throwable t) {
            return false;
        }
    }

    /** CarPlay on the screen with app ui; false when that didn't happen */
    static boolean open(int ui) {
        return call(open, ui);
    }

    /** a media button on the phone; false when that didn't happen */
    static boolean press(int button) {
        return call(press, button);
    }

    private static boolean call(Method m, int value) {
        try {
            return load() && ((Boolean) m.invoke(null, new Object[] {new Integer(value)})).booleanValue();
        } catch (Throwable t) {
            HomeScreen.log("HOME_CARPLAY ".concat(String.valueOf(t)));
            return false;
        }
    }
}
