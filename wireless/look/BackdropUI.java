/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.wlcp.look;

import de.vw.mib.graphics.Graphics3D;
import de.vw.mib.graphics.Rectangle;
import de.vw.mib.widgets.models.ViewModel;
import de.vw.mib.widgets.models.WidgetModel;
import de.vw.mib.widgets.ui.ContainerUI;

/** A container of the new look: its Scene (by default the flat background over its whole size), then its children as the
 *  factory's ContainerUI paints them. A screen of the new look puts its own shapes in scene(). */
public final class BackdropUI extends ContainerUI {
    private final ScenePainter painter = new ScenePainter();
    private final Scene scene = new Scene();
    private boolean own;
    /** asked before each paint: false and nothing of ours is drawn (HomeScreen: its view is not the one on the screen) */
    public interface Gate {
        boolean paint();
    }

    public Gate gate;

    /** The shapes drawn under the children; once a screen has added to it, it is no longer the plain background. */
    public Scene scene() {
        own = true;
        return scene;
    }

    public void paint(Graphics3D g, ViewModel view, WidgetModel widget, Rectangle a, Rectangle b, float alpha) {
        try {
            if (gate != null && !gate.paint()) {
                return;
            }
        } catch (Throwable t) {
            // paint as before
        }
        WidgetModel w = widget != null ? widget : getWidget();
        if (w != null && !own) {
            scene.clear().rect(0, 0, w.get_width(), w.get_height(), Look.BACKGROUND);
        }
        try {
            painter.paint(g, scene, alpha);
        } catch (Throwable t) {
            // as CardUI: never end the screen
        }
        super.paint(g, view, widget, a, b, alpha);
    }

    public void deInit() {
        painter.dispose();
        super.deInit();
    }
}
