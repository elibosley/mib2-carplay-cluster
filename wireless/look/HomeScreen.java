/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.wlcp.look;

import de.vw.mib.graphics.Color;
import de.vw.mib.graphics.Color4b;
import de.vw.mib.graphics.font.FontAttribs;
import de.vw.mib.timer.Timer;
import de.vw.mib.view.internal.AbstractViewHandler;
import de.vw.mib.widgets.models.AbstractButtonModel;
import de.vw.mib.widgets.models.AbstractTextModel;
import de.vw.mib.widgets.models.ContainerModel;
import de.vw.mib.widgets.models.ViewModel;
import de.vw.mib.widgets.models.WidgetListModel;
import de.vw.mib.widgets.models.WidgetModel;
import java.io.File;
import java.io.FileOutputStream;
import java.util.Hashtable;

/** The home screen of the new look on the unit (step 2 of docs/look.md): the factory's MENU grid (view SimpleGridMenu)
 *  laid out as Home says, while `wireless/unit.sh style home on` is set.
 *
 *  Called from the settings page's hooks in the factory AbstractViewHandler (port/ui.py, MenuHook), for every view:
 *    attach   start of init: for our view, the changes below, before the factory View.init, so it builds its touch areas
 *             over them as over its own
 *    refresh  end of activate: the live data at once, then once a second while the view is the one on the screen
 *    detach   end of deinit and destroy: everything back as it was
 *  The changes: a container of ours behind the grid (BackdropUI: the background, the turn and media cards, and labels
 *  copied from the factory's tile label), the grid moved right into three columns, each tile a card of ours behind its own
 *  icon and name (the factory's tile image hidden). Touch, knob, paging and every tile's action stay the factory's.
 *
 *  Safety as the settings page: a mark in flash while the view opens (HOME_TRY); if the menus end before the view has been
 *  shown for five seconds, the next start leaves the view as the factory has it until `style home on` again. Nothing
 *  thrown here reaches the factory (and the hooks are wrapped again by the patcher). Java 1.2 only. */
public final class HomeScreen implements Runnable {
    static final String VIEW = "SimpleGridMenu";
    static String trying = "/mnt/persist/wlcp/HOME_TRY";
    static String kill = "/mnt/persist/wlcp/HMI_DISABLED";
    static String offSwitch = "/ramdisk/pmcp-ui-off";
    static long shownFor = 5000L;
    static long every = 1000L;
    private static final Hashtable SCREENS = new Hashtable();
    private static boolean failed;
    private static int tries;

    private final AbstractViewHandler handler;
    private final ContainerModel gridMenu, list, buttonsHolder;
    private final WidgetModel dots;
    private final WidgetModel[] gridMenuKids;
    private final int listX, listY, listW, spacing, dotsX, dotsY;
    private final BackdropUI backdropUi = new BackdropUI();
    private final ContainerModel backdrop;
    private final AbstractTextModel[] labels = new AbstractTextModel[Home.TEXTS];
    private final FontAttribs font;
    private ContainerModel[] buttons = new ContainerModel[0];
    private WidgetModel[][] buttonKids = new WidgetModel[0][];
    private WidgetModel[] hidden = new WidgetModel[0];
    private final Home.Data data = new Home.Data();
    private Timer timer;
    private boolean shownOnce;

    private HomeScreen(AbstractViewHandler handler, ViewModel view) throws Exception {
        this.handler = handler;
        gridMenu = (ContainerModel) need(view, "GridMenu");
        list = (ContainerModel) need(view, "WidgetList");
        if (!(list instanceof WidgetListModel)) {
            throw new IllegalStateException("WidgetList is a ".concat(list.getClass().getName()));
        }
        buttonsHolder = list;
        dots = Widgets.find(view, "ScrollbarContainer");
        gridMenuKids = Widgets.children(gridMenu);
        WidgetModel listW0 = (WidgetModel) list;
        listX = listW0.get_x();
        listY = listW0.get_y();
        listW = listW0.get_width();
        spacing = ((WidgetListModel) list).get_spacingHorizontal();
        dotsX = dots == null ? 0 : dots.get_x();
        dotsY = dots == null ? 0 : dots.get_y();
        WidgetModel donor = need((WidgetModel) list, "TextArea");
        if (!(donor instanceof AbstractTextModel)) {
            throw new IllegalStateException("no tile label to copy");
        }
        font = (FontAttribs) ((AbstractTextModel) donor).get_font().clone();
        backdrop = Widgets.container("WLCP_HOME", backdropUi, 0, 0, Home.WIDTH, Home.HEIGHT);
        WidgetModel[] kids = new WidgetModel[Home.TEXTS];
        for (int i = 0; i < kids.length; i++) {
            labels[i] = (AbstractTextModel) Widgets.copy(donor);
            ((WidgetModel) labels[i]).set_name("WLCP_HOME_TEXT");
            kids[i] = (WidgetModel) labels[i];
        }
        backdrop.setChildren(kids);
    }

    private static WidgetModel need(WidgetModel in, String name) {
        WidgetModel w = Widgets.find(in, name);
        if (w == null) {
            throw new IllegalStateException("no ".concat(name));
        }
        return w;
    }

    // ---- the hooks

    public static void attach(AbstractViewHandler handler) {
        try {
            ViewModel view = handler.getView();
            if (view == null || !VIEW.equals(view.get_name()) || SCREENS.containsKey(handler) || failed) {
                return;
            }
            if (!Look.on("home") || new File(kill).exists() || new File(offSwitch).exists() || !mark()) {
                return;
            }
            HomeScreen s = new HomeScreen(handler, view);
            s.change();
            SCREENS.put(handler, s);
            log("HOME_ATTACHED");
        } catch (Throwable t) {
            failed = true;
            log("HOME_ATTACH_FAILED view stays factory: ".concat(String.valueOf(t)));
        }
    }

    public static void refresh(AbstractViewHandler handler) {
        if (SCREENS.isEmpty()) {
            return;
        }
        try {
            HomeScreen s = (HomeScreen) SCREENS.get(handler);
            if (s != null) {
                s.activated();
            }
        } catch (Throwable t) {
            log("HOME_REFRESH_FAILED ".concat(String.valueOf(t)));
        }
    }

    public static void detach(AbstractViewHandler handler) {
        if (SCREENS.isEmpty()) {
            return;
        }
        try {
            HomeScreen s = (HomeScreen) SCREENS.remove(handler);
            if (s != null) {
                s.undo();
                passed();
                log("HOME_DETACHED");
            }
        } catch (Throwable t) {
            log("HOME_DETACH_FAILED ".concat(String.valueOf(t)));
        }
    }

    /** A lifecycle error in our view: factory again from the next init, the mark stays (as the settings page). */
    public static void failure(AbstractViewHandler handler) {
        if (SCREENS.containsKey(handler)) {
            failed = true;
            log("HOME_VIEW_FAILURE home off until restart");
        }
    }

    /** For the checks: our screen in handler, or null. */
    static HomeScreen of(AbstractViewHandler handler) {
        return (HomeScreen) SCREENS.get(handler);
    }

    // ---- the changes

    private void change() throws Exception {
        boolean done = false;
        try {
            int at = Widgets.indexOf(gridMenuKids, Widgets.find(gridMenu, "Background"));
            gridMenu.setChildren(Widgets.insert(gridMenuKids, at < 0 ? 0 : at + 1, backdrop));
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
            update(true);
            done = true;
        } finally {
            if (!done) {
                undo();
            }
        }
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
        WidgetModel[] items = Widgets.children((WidgetModel) buttonsHolder);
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
    private void undo() {
        stop();
        try {
            gridMenu.setChildren(gridMenuKids);
        } catch (Throwable t) {
            log("HOME_UNDO grid ".concat(String.valueOf(t)));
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
            log("HOME_UNDO list ".concat(String.valueOf(t)));
        }
        for (int i = 0; i < buttons.length; i++) {
            try {
                if (buttons[i] != null && buttonKids[i] != null) {
                    buttons[i].setChildren(buttonKids[i]);
                }
            } catch (Throwable t) {
                log("HOME_UNDO tile ".concat(String.valueOf(t)));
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

    // ---- live data

    private void activated() {
        for (int i = 0; i < hidden.length; i++) {
            hidden[i].set_visible(false);       // the factory's scripts may show them again
        }
        update(true);
        if (!shownOnce) {
            shownOnce = true;
            new Shown(tries).start();
        }
        start();
    }

    private void start() {
        try {
            if (timer == null) {
                timer = de.vw.mib.widgets.internal.ServiceManager.timerManager.createTimer("wlcp-home", every, true, this,
                        de.vw.mib.widgets.internal.ServiceManager.eventDispatcher);
            }
            if (!timer.isRunning()) {
                timer.start();
            }
        } catch (Throwable t) {
            log("HOME_TIMER ".concat(String.valueOf(t)));
        }
    }

    private void stop() {
        try {
            if (timer != null) {
                timer.stop();
            }
        } catch (Throwable t) {
            // nothing to do
        }
    }

    /** The timer, on the HMI thread: the data again while our view is on the screen. */
    public void run() {
        try {
            if (!handler.isActivated()) {
                stop();
                return;
            }
            update(false);
        } catch (Throwable t) {
            log("HOME_TICK ".concat(String.valueOf(t)));
            stop();
        }
    }

    /** The data, and if it changed (or always), our shapes and labels from it. */
    void update(boolean always) {
        if (!Live.read(data) && !always) {
            return;
        }
        Home.build(backdropUi.scene(), data);
        Home.Text[] t = Home.texts(data);
        for (int i = 0; i < t.length; i++) {
            label(labels[i], t[i]);
        }
        ((WidgetModel) backdrop).repaint();
    }

    private void label(AbstractTextModel l, Home.Text t) {
        WidgetModel w = (WidgetModel) l;
        Widgets.geometry(w, t.x, t.y, t.w, t.h);
        w.set_visible(t.text.length() > 0);
        FontAttribs f = new FontAttribs(font.getName(), t.size, font.getStyle());
        if (!f.equals(l.get_font())) {
            l.set_font(f);
        }
        l.set_lineSpacing(t.h);
        l.set_baselineOffset(0);
        l.set_colorForeground(new Color(new Color4b(t.color)));
        l.set_alignmentHorizontal(t.align == Scene.CENTER ? AbstractTextModel.ALIGNMENTHORIZONTAL_CENTER
                : t.align == Scene.RIGHT ? AbstractTextModel.ALIGNMENTHORIZONTAL_RIGHT : AbstractTextModel.ALIGNMENTHORIZONTAL_LEFT);
        if (!t.text.equals(l.get_text())) {
            l.set_text(t.text);
        }
    }

    // ---- the mark

    private static synchronized boolean mark() throws java.io.IOException {
        File f = new File(trying);
        if (tries == 0 && f.exists()) {
            log("HOME_STAYS_OFF the last time did not end well: wireless/unit.sh style home on tries again");
            failed = true;
            return false;
        }
        tries++;
        FileOutputStream out = new FileOutputStream(f);
        try {
            out.write('1');
            out.getFD().sync();
        } finally {
            out.close();
        }
        return true;
    }

    static synchronized void passed() {
        if (!failed) {
            new File(trying).delete();
        }
    }

    private static synchronized void shown(int which) {
        if (which == tries) {
            passed();
        }
    }

    private static final class Shown extends Thread {
        private final int mine;

        Shown(int which) {
            super("wlcp-home-shown");
            setDaemon(true);
            mine = which;
        }

        public void run() {
            try {
                Thread.sleep(shownFor);
                shown(mine);
            } catch (Throwable t) {
                // the mark stays: off at the next start
            }
        }
    }

    /** Where the log lines go: the settings page's log (MenuHook sets it), none until then. */
    public interface Log {
        void line(String line);
    }

    public static Log out;

    static void log(String line) {
        try {
            if (out != null) {
                out.line(line);
            }
        } catch (Throwable t) {
            // diagnostics only
        }
    }
}
