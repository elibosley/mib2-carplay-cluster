/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.wlcp.hmi;

import java.lang.reflect.Field;
import org.dsi.ifc.base.DSIListener;
import org.dsi.ifc.carplay.AppState;
import org.dsi.ifc.carplay.AppStateRequest;
import org.dsi.ifc.carplay.DSICarplay;
import org.dsi.ifc.carplay.Resource;
import org.dsi.ifc.carplay.ResourceRequest;
import org.dsi.ifc.carplay.ServiceConfiguration;
import org.dsi.ifc.carplay.TouchEvent;

/** In front of the CarPlay target's connection to the phone from a press of NAV to the target's next requestUI: when that one
 *  comes within WINDOW_MS and names no app, it asks for maps. Then the target has its own connection back. */
final class NavUi implements DSICarplay {
    static final long WINDOW_MS = 4000L;

    private final DSICarplay to;
    private final Object target;
    private final Field field;
    private final long since = System.currentTimeMillis();

    private NavUi(Object target, Field field, DSICarplay to) {
        this.target = target;
        this.field = field;
        this.to = to;
    }

    static void arm(Object target) throws Exception {
        Field f = target.getClass().getDeclaredField("dsiCarplay");
        f.setAccessible(true);
        DSICarplay d = (DSICarplay) f.get(target);
        if (d instanceof NavUi) d = ((NavUi) d).to;
        if (d != null) f.set(target, new NavUi(target, f, d));
    }

    public void requestUI(int ui) {
        try {
            if (field.get(target) == this) field.set(target, to);
        } catch (Throwable t) {
            // stays in front: passes everything on
        }
        long d = System.currentTimeMillis() - since;
        to.requestUI(ui == UI_UNKNOWN && d >= 0 && d < WINDOW_MS ? UI_NAVIGATION : ui);
    }

    public void startService(ServiceConfiguration c) {
        to.startService(c);
    }

    public void postButtonEvent(int button, int state) {
        to.postButtonEvent(button, state);
    }

    public void postTouchEvent(int source, int state, TouchEvent[] events) {
        to.postTouchEvent(source, state, events);
    }

    public void postRotaryEvent(int steps) {
        to.postRotaryEvent(steps);
    }

    public void postCharacterEvent(int kind, String[] text) {
        to.postCharacterEvent(kind, text);
    }

    public void requestModeChange(ResourceRequest[] r, AppStateRequest[] a, String reason) {
        to.requestModeChange(r, a, reason);
    }

    public void responseUpdateMode(Resource[] r, AppState[] a) {
        to.responseUpdateMode(r, a);
    }

    public void responseBTDeactivation() {
        to.responseBTDeactivation();
    }

    public void requestNightMode(boolean night) {
        to.requestNightMode(night);
    }

    public void requestSIRIAction(int action) {
        to.requestSIRIAction(action);
    }

    public void responseUpdateMainAudioType(int type) {
        to.responseUpdateMainAudioType(type);
    }

    public void setNotification(int[] a, DSIListener l) {
        to.setNotification(a, l);
    }

    public void setNotification(int a, DSIListener l) {
        to.setNotification(a, l);
    }

    public void setNotification(DSIListener l) {
        to.setNotification(l);
    }

    public void clearNotification(int[] a, DSIListener l) {
        to.clearNotification(a, l);
    }

    public void clearNotification(int a, DSIListener l) {
        to.clearNotification(a, l);
    }

    public void clearNotification(DSIListener l) {
        to.clearNotification(l);
    }
}
