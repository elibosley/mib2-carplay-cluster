/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.wlcp.hmi;

import de.vw.mib.asl.api.carplay.ASLCarplayServices;
import de.vw.mib.asl.framework.internal.framework.ServiceManager;
import de.vw.mib.asl.internal.carplay.common.CarPlayGlobalProperies;
import java.lang.reflect.Field;
import org.dsi.ifc.carplay.DSICarplay;

/** CarPlay for the rest of the add-on: is a phone connected, open one of its apps, send it a media button. The car's NAV, PHONE and
 *  MEDIA buttons (Button) and the new look's home screen (com.wlcp.look.CarPlay, by name: the look may not name this package) use it.
 *  Buttons tells it when CarPlay comes and goes. Java 1.2 only. */
public final class CarPlayApps {
    /** the app the phone shows last; the phone's own */
    public static final int LAST = -1;

    private static ASLCarplayServices services;
    private static volatile boolean on;

    private CarPlayApps() {
    }

    static void set(ASLCarplayServices s, boolean connected) {
        services = s;
        on = connected;
    }

    /** a phone is connected over the cable or Wi-Fi */
    public static boolean connected() {
        return on && services != null;
    }

    /** CarPlay on the screen with app ui (DSICarplay.UI_NAVIGATION, UI_MEDIA_NOWPLAYING, ...); false when no phone is connected */
    public static boolean open(int ui) throws Exception {
        if (!connected()) return false;
        show(services, ui);
        return true;
    }

    /** One press and release of a media button on the phone (DSICarplay.BUTTON_PLAY_PAUSE, BUTTON_SKIP_FORWARD, ...). */
    public static boolean press(int button) throws Exception {
        if (!connected()) return false;
        DSICarplay d = (DSICarplay) get(get(get(services, "properties"), "target"), "dsiCarplay");
        d.postButtonEvent(button, DSICarplay.BUTTONSTATE_PRESSED);
        d.postButtonEvent(button, DSICarplay.BUTTONSTATE_RELEASED);
        return true;
    }

    /** With CarPlay already on the screen the phone is asked for the app at once; else the menus go to App-Connect (event 2110065, the
     *  SMARTPHONE button other cars have), which asks for the phone's screen, and UiOnce makes that one request name the app. */
    static void show(ASLCarplayServices s, int ui) throws Exception {
        CarPlayGlobalProperies p = (CarPlayGlobalProperies) get(s, "properties");
        boolean shown = p.isCanvasVisible();
        if (ui != LAST) {
            Object target = get(p, "target");
            if (shown || p.getCurrentScreenSource() == DSICarplay.RESOURCEOWNER_DEVICE) {
                ((DSICarplay) get(target, "dsiCarplay")).requestUI(ui);
            } else {
                UiOnce.arm(target, ui);
            }
        }
        if (!shown) ServiceManager.eventDispatcher.createAndSubmitHardkeyEvent(Button.EV_SMARTPHONE);
    }

    static Object get(Object owner, String field) throws Exception {
        Field f = owner.getClass().getDeclaredField(field);
        f.setAccessible(true);
        return f.get(owner);
    }
}
