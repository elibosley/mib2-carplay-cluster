/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.wlcp.look;

import de.vw.mib.widgets.models.AbstractButtonModel;
import de.vw.mib.widgets.models.ContainerModel;
import de.vw.mib.widgets.models.ViewModel;
import de.vw.mib.widgets.models.WidgetListModel;
import de.vw.mib.widgets.models.WidgetModel;

/** The home screen in the MENU grid (view SimpleGridMenu): the factory's own tiles moved right into three columns, each on
 *  a card of ours behind its own icon and name (the factory's tile image hidden). Touch, knob, paging and every tile's
 *  action stay the factory's. Java 1.2 only. */
final class GridTiles implements HomeScreen.Tiles {
    private final ContainerModel gridMenu, list;
    private final WidgetModel dots, donor;
    private final WidgetModel[] gridMenuKids;
    private final int listX, listY, listW, spacing, dotsX, dotsY;
    private ContainerModel[] buttons = new ContainerModel[0];
    private WidgetModel[][] buttonKids = new WidgetModel[0][];
    private WidgetModel[] hidden = new WidgetModel[0];

    GridTiles(ViewModel view) {
        gridMenu = (ContainerModel) HomeScreen.need(view, "GridMenu");
        list = (ContainerModel) HomeScreen.need(view, "WidgetList");
        if (!(list instanceof WidgetListModel)) {
            throw new IllegalStateException("WidgetList is a ".concat(list.getClass().getName()));
        }
        dots = Widgets.find(view, "ScrollbarContainer");
        gridMenuKids = Widgets.children(gridMenu);
        WidgetModel l = (WidgetModel) list;
        listX = l.get_x();
        listY = l.get_y();
        listW = l.get_width();
        spacing = ((WidgetListModel) list).get_spacingHorizontal();
        dotsX = dots == null ? 0 : dots.get_x();
        dotsY = dots == null ? 0 : dots.get_y();
        donor = HomeScreen.need(l, "TextArea");
    }

    public WidgetModel donor() {
        return donor;
    }

    public WidgetModel button() {
        return HomeScreen.firstButton((WidgetModel) list);
    }

    public void change(ContainerModel backdrop) throws Exception {
        int at = Widgets.indexOf(gridMenuKids, Widgets.find(gridMenu, "Background"));
        gridMenu.setChildren(Widgets.insert(gridMenuKids, at < 0 ? 0 : at + 1, (WidgetModel) backdrop));
        WidgetModel l = (WidgetModel) list;
        l.set_x(Home.GRID_X);
        l.set_y(Home.GRID_Y);
        l.set_width(Home.GRID_W);        // the factory's init makes its page as wide (itemExtent)
        spacing((WidgetListModel) list, Home.GAP);
        if (dots != null) {
            dots.set_x(Home.GRID_X + (Home.GRID_W - dots.get_width()) / 2);
            dots.set_y(Home.DOTS_Y);
        }
        cards();
    }

    /** The factory's set_spacingHorizontal compares the new value with the vertical spacing, not the horizontal one, so a
     *  value equal to the vertical spacing is dropped: the vertical one is moved out of the way for it. */
    static void spacing(WidgetListModel l, int horizontal) {
        int vertical = l.get_spacingVertical();
        if (vertical == horizontal) {
            l.set_spacingVertical(vertical + 1);
        }
        l.set_spacingHorizontal(horizontal);
        l.set_spacingVertical(vertical);
    }

    /** each tile's button: a card of ours first, its factory images named Background hidden */
    private void cards() throws Exception {
        WidgetModel[] items = Widgets.children((WidgetModel) list);
        buttons = new ContainerModel[items.length];
        buttonKids = new WidgetModel[items.length][];
        hidden = new WidgetModel[items.length * 2];
        int n = 0;
        for (int i = 0; i < items.length; i++) {
            WidgetModel[] inItem = Widgets.children(items[i]);
            for (int k = 0; k < inItem.length && buttons[i] == null; k++) {
                if (inItem[k] instanceof AbstractButtonModel && inItem[k] instanceof ContainerModel) {
                    buttons[i] = (ContainerModel) inItem[k];
                }
            }
            if (buttons[i] == null) {
                continue;
            }
            WidgetModel b = (WidgetModel) buttons[i];
            buttonKids[i] = Widgets.children(b);
            de.vw.mib.widgets.Container card = Widgets.container("WLCP_HOME_CARD", new CardUI().whole(), 0, 0,
                    b.get_width(), b.get_height());
            buttons[i].setChildren(Widgets.insert(buttonKids[i], 0, card));
            for (int k = 0; k < buttonKids[i].length; k++) {
                n = hide(buttonKids[i][k], n);
            }
        }
        WidgetModel[] h = new WidgetModel[n];
        System.arraycopy(hidden, 0, h, 0, n);
        hidden = h;
    }

    private int hide(WidgetModel w, int n) {
        if ("Background".equals(w.get_name())) {
            if (n == hidden.length) {
                WidgetModel[] more = new WidgetModel[n * 2 + 2];
                System.arraycopy(hidden, 0, more, 0, n);
                hidden = more;
            }
            hidden[n++] = w;
            w.set_visible(false);
        }
        WidgetModel[] kids = Widgets.children(w);
        for (int i = 0; i < kids.length; i++) {
            n = hide(kids[i], n);
        }
        return n;
    }

    /** Everything back, each step on its own. */
    public void undo() {
        try {
            gridMenu.setChildren(gridMenuKids);
        } catch (Throwable t) {
            HomeScreen.log("HOME_UNDO grid ".concat(String.valueOf(t)));
        }
        try {
            WidgetModel l = (WidgetModel) list;
            l.set_x(listX);
            l.set_y(listY);
            l.set_width(listW);
            spacing((WidgetListModel) list, spacing);
            if (dots != null) {
                dots.set_x(dotsX);
                dots.set_y(dotsY);
            }
        } catch (Throwable t) {
            HomeScreen.log("HOME_UNDO list ".concat(String.valueOf(t)));
        }
        for (int i = 0; i < buttons.length; i++) {
            try {
                if (buttons[i] != null && buttonKids[i] != null) {
                    buttons[i].setChildren(buttonKids[i]);
                }
            } catch (Throwable t) {
                HomeScreen.log("HOME_UNDO tile ".concat(String.valueOf(t)));
            }
        }
        for (int i = 0; i < hidden.length; i++) {
            try {
                hidden[i].set_visible(true);
            } catch (Throwable t) {
                // the next one still
            }
        }
    }

    public void activated() {
        for (int i = 0; i < hidden.length; i++) {
            hidden[i].set_visible(false);       // the factory's scripts may show them again
        }
    }

    public void tick() {
    }
}
