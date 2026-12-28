/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.wlcp.look;

import de.vw.mib.event.TouchEvent;
import de.vw.mib.widgets.models.ViewModel;
import de.vw.mib.widgets.models.WidgetModel;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;

/**
 * A finger on the desk (docs/tools.md): the unit's own touch event (de.vw.mib.event.internal.TouchEventImpl), handed to the
 * view's own controller as the input manager hands it on the unit. The view finds the widget under the point, with its own
 * hit test and its lists' own layout; the widget's controller does the rest. Nothing is pressed by name.
 */
public final class DeskTouch {
    static int time;

    public static TouchEvent event(int type, int x, int y) throws Exception {
        Class<?> c = Class.forName("de.vw.mib.event.internal.TouchEventImpl");
        Constructor<?> k = c.getDeclaredConstructors()[0];
        k.setAccessible(true);
        Object e = k.newInstance(new Object[] {null});
        set(c, e, "type", type);
        set(c, e, "x", x);
        set(c, e, "y", y);
        set(c, e, "timestamp", time += 40);
        return (TouchEvent) e;
    }

    static void set(Class<?> c, Object o, String name, int v) throws Exception {
        Field f = c.getDeclaredField(name);
        f.setAccessible(true);
        f.setInt(o, v);
    }

    /** one gesture at x, y to the view holding w; true if the view took it */
    public static boolean send(WidgetModel w, int type, int x, int y) throws Exception {
        ViewModel v = w instanceof ViewModel ? (ViewModel) w : w.getView();
        return v.getController().consumeTouchEvent(event(type, x, y));
    }

    /** a tap as the panel sends it: press, then release at the same place */
    public static boolean tap(WidgetModel w, int x, int y) throws Exception {
        boolean a = send(w, TouchEvent.PRESS, x, y);
        boolean b = send(w, TouchEvent.RELEASE, x, y);
        return a && b;
    }

    /** a tap in the middle of widget w, as it lies on the screen */
    public static boolean tap(WidgetModel w) throws Exception {
        return tap(w, w.getAbsX() + w.get_width() / 2, w.getAbsY() + w.get_height() / 2);
    }
}
