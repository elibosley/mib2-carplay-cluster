/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.wlcp.look;

import de.vw.mib.widgets.Container;
import de.vw.mib.widgets.models.ContainerModel;
import de.vw.mib.widgets.models.WidgetModel;
import de.vw.mib.widgets.ui.WidgetUI;
import java.lang.reflect.Method;
import java.util.Hashtable;
import java.util.Vector;

/** Small tools for the factory's widget trees, for the screens of the new look. Java 1.2 only.
 *
 *  A copy of a factory widget is made as the settings page makes its own (port/ui.py, SettingsPage.cloneNode): a new object
 *  of its class, every get_/set_ property copied, a new UI object of the same class, a new targetId. */
public final class Widgets {
    /** targetIds of our widgets: far from the factory's (about 122000) and from the settings page's (1049000000) */
    private static int nextId = 1051000000;
    private static final Hashtable ACCESSORS = new Hashtable();

    private Widgets() {
    }

    static synchronized int id() {
        return nextId++;
    }

    /** The first widget named name under (and including) w, depth first; null if none. */
    public static WidgetModel find(WidgetModel w, String name) {
        if (w == null) {
            return null;
        }
        if (name.equals(w.get_name())) {
            return w;
        }
        WidgetModel[] kids = children(w);
        for (int i = 0; i < kids.length; i++) {
            WidgetModel found = find(kids[i], name);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    public static WidgetModel[] children(WidgetModel w) {
        WidgetModel[] kids = w instanceof ContainerModel ? ((ContainerModel) w).getChildren() : null;
        return kids == null ? new WidgetModel[0] : kids;
    }

    /** A copy of w without children (references to other widgets become null). */
    public static WidgetModel copy(WidgetModel w) throws Exception {
        WidgetModel to = (WidgetModel) w.getClass().newInstance();
        to.disablePropertyChanged();
        Method[] pairs = accessors(w.getClass());
        for (int i = 0; i < pairs.length; i += 2) {
            Object v = pairs[i].invoke(w, new Object[0]);
            if (v instanceof WidgetModel || v instanceof WidgetModel[]) {
                continue;
            }
            pairs[i + 1].invoke(to, new Object[] {v});
        }
        to.set_name(w.get_name());
        to.set_targetId(id());
        if (w.getUI() != null) {
            WidgetUI ui = (WidgetUI) w.getUI().getClass().newInstance();
            to.setUI(ui);
            ui.setWidget(to);
        }
        if (to instanceof ContainerModel) {
            ((ContainerModel) to).setChildren(new WidgetModel[0]);
        }
        to.enablePropertyChanged();
        return to;
    }

    /** A container of ours with ui, at x, y, width x height. */
    public static Container container(String name, WidgetUI ui, int x, int y, int width, int height) {
        Container c = new Container();
        c.setUI(ui);
        ui.setWidget(c);
        c.set_name(name);
        c.set_targetId(id());
        geometry(c, x, y, width, height);
        return c;
    }

    /** Visible, enabled, placed by hand (not by a layout), opaque, at x, y, width x height. */
    public static void geometry(WidgetModel w, int x, int y, int width, int height) {
        w.set_enabled(true);
        w.set_visible(true);
        w.set_availableInVariant(true);
        w.set_layoutable(false);
        w.set_alpha(255);
        place(w, x, y, width, height);
    }

    public static void place(WidgetModel w, int x, int y, int width, int height) {
        w.set_x(x);
        w.set_y(y);
        w.set_width(width);
        w.set_height(height);
    }

    /** a with w put in at index at */
    public static WidgetModel[] insert(WidgetModel[] a, int at, WidgetModel w) {
        WidgetModel[] b = new WidgetModel[a.length + 1];
        System.arraycopy(a, 0, b, 0, at);
        b[at] = w;
        System.arraycopy(a, at, b, at + 1, a.length - at);
        return b;
    }

    public static int indexOf(WidgetModel[] a, WidgetModel w) {
        for (int i = 0; i < a.length; i++) {
            if (a[i] == w) {
                return i;
            }
        }
        return -1;
    }

    /** Per widget class: getter, setter, getter, setter, ... of its properties. Built once per class. */
    private static synchronized Method[] accessors(Class type) {
        Method[] cached = (Method[]) ACCESSORS.get(type);
        if (cached != null) {
            return cached;
        }
        Vector found = new Vector();
        Method[] methods = type.getMethods();
        for (int i = 0; i < methods.length; i++) {
            Method getter = methods[i];
            String name = getter.getName();
            int prefix = name.startsWith("get_") ? 4 : name.startsWith("is_") ? 3 : 0;
            if (prefix == 0 || getter.getParameterTypes().length != 0 || name.equals("is_activated")
                    || name.equals("get_selectedIndex") || name.equals("get_firstItemIndex") || name.equals("get_itemCount")) {
                continue;
            }
            try {
                Method setter = type.getMethod("set_".concat(name.substring(prefix)), new Class[] {getter.getReturnType()});
                found.addElement(getter);
                found.addElement(setter);
            } catch (NoSuchMethodException ignored) {
                // read-only property
            }
        }
        Method[] pairs = new Method[found.size()];
        found.copyInto(pairs);
        ACCESSORS.put(type, pairs);
        return pairs;
    }
}
