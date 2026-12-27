/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.wlcp.look;

import de.vw.mib.graphics.Graphics3D;
import de.vw.mib.graphics.Rectangle;
import de.vw.mib.widgets.AbstractButton;
import de.vw.mib.widgets.models.ViewModel;
import de.vw.mib.widgets.models.WidgetModel;
import de.vw.mib.widgets.ui.ContainerUI;

/** Paints the background of one list row in the new look: a card with a gap above and below it, lighter while the row's
 *  button is pressed. On a container of our own, the first child of the row's button, in place of the factory's grey bar
 *  (hidden), so the row keeps its size, touch area, texts and arrow; never set on a factory widget, whose code may expect
 *  its own UI class. */
public final class CardUI extends ContainerUI {
    private final ScenePainter painter = new ScenePainter();
    private final Scene scene = new Scene();
    private boolean whole;

    /** The card over the whole widget, without the gap between list rows (the home screen's tiles). */
    public CardUI whole() {
        whole = true;
        return this;
    }

    public void paint(Graphics3D g, ViewModel view, WidgetModel widget, Rectangle a, Rectangle b, float alpha) {
        WidgetModel w = widget != null ? widget : getWidget();
        if (w == null) {
            return;
        }
        try {
            if (whole) {
                scene.clear().card(0, 0, w.get_width(), w.get_height(), pressed(w));
            } else {
                scene.clear().row(w.get_width(), w.get_height(), pressed(w));
            }
            painter.paint(g, scene, alpha);
        } catch (Throwable t) {
            // a card not drawn is better than a screen that ends
        }
        super.paint(g, view, widget, a, b, alpha);
    }

    /** Whether the button holding w (w itself, or a widget above it) is pressed. */
    static boolean pressed(WidgetModel w) {
        for (int i = 0; w != null && i < 4; i++, w = w.getParent()) {
            if (w instanceof AbstractButton) {
                return ((AbstractButton) w).isPressed();
            }
        }
        return false;
    }

    public void deInit() {
        painter.dispose();
        super.deInit();
    }
}
