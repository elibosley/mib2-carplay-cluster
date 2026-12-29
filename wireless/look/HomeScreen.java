/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.wlcp.look;

import de.vw.mib.graphics.Color;
import de.vw.mib.graphics.Color4b;
import de.vw.mib.graphics.font.FontAttribs;
import de.vw.mib.timer.Timer;
import de.vw.mib.view.internal.AbstractViewHandler;
import de.vw.mib.widgets.controller.DefaultPushButtonController;
import de.vw.mib.widgets.models.ButtonModel;
import de.vw.mib.widgets.models.AbstractTextModel;
import de.vw.mib.widgets.models.ContainerModel;
import de.vw.mib.widgets.models.ViewModel;
import de.vw.mib.widgets.models.WidgetModel;
import java.io.File;
import java.io.FileOutputStream;
import java.util.Hashtable;

/** The home screen of the new look on the unit (step 2 of docs/look.md), in place of the factory's MENU screen while
 *  `wireless/unit.sh style home on` is set. The MENU screen comes in two forms, by the car's coding: a grid
 *  (view SimpleGridMenu, GridTiles) or a carousel (view FLOWLISTMENU_DESKTOP, FlowTiles). Both get the same left column:
 *  a container of ours (BackdropUI: the background, the turn and media cards, and labels copied from the factory's tile
 *  label, so in its font), with the live data (Live) once a second while the view is on the screen. The tiles on the right
 *  are the form's own business.
 *
 *  Called from the settings page's hooks in the factory AbstractViewHandler (port/ui.py, MenuHook), for every view:
 *    attach   start of init: for a MENU view, the changes, before the factory View.init, so it builds its touch areas
 *             over them as over its own
 *    refresh  end of activate: the live data at once, then once a second while the view is the one on the screen
 *    detach   end of deinit and destroy: everything back as it was
 *
 *  Safety as the settings page: a mark in flash while the view opens (HOME_TRY); if the menus end before the view has been
 *  shown for five seconds, the next start leaves the view as the factory has it until `style home on` again. Nothing
 *  thrown here reaches the factory (and the hooks are wrapped again by the patcher). Java 1.2 only. */
public final class HomeScreen implements Runnable {
    static final String GRID = "SimpleGridMenu", FLOW = "FLOWLISTMENU_DESKTOP";
    static String trying = "/mnt/persist/wlcp/HOME_TRY";
    static String kill = "/mnt/persist/wlcp/HMI_DISABLED";
    static String offSwitch = "/ramdisk/pmcp-ui-off";
    static long shownFor = 5000L;
    static long every = 1000L;
    /** with gauges on Home: four times a second */
    static long gaugeEvery = 100L;
    private static final Hashtable SCREENS = new Hashtable();
    private static boolean failed;
    private static int tries;

    /** What one form of the MENU screen does with its tiles. */
    interface Tiles {
        /** the factory label our lines of text are copied from */
        WidgetModel donor();

        /** a factory button our buttons are copied from (the car strip, the performance panel) */
        WidgetModel button();

        /** puts our container (backdrop) into the view and makes the form's own changes; undo() must work after a throw */
        void change(ContainerModel backdrop) throws Exception;

        void undo();

        /** the view was activated: put right what the factory's scripts may have changed */
        void activated();

        /** once a second while the view is on the screen */
        void tick();
    }

    private final AbstractViewHandler handler;
    private final Tiles tiles;
    private final BackdropUI backdropUi = new BackdropUI();
    private final ContainerModel backdrop;
    private final AbstractTextModel[] labels = new AbstractTextModel[Home.TEXTS];
    private final FontAttribs font;
    private final Home.Data data = new Home.Data();
    private Timer timer;
    private boolean shownOnce;
    // the performance panel (Perf): on top of the whole view, shown from the car strip; refreshed by a timer of its own
    private final BackdropUI perfUi = new BackdropUI();
    private ContainerModel perf;
    private final AbstractTextModel[] perfLabels = new AbstractTextModel[Perf.TEXTS];
    private WidgetModel[] viewKids;
    private DefaultPushButtonController stripTap, perfTap, gaugesTap;
    private Released stripReleased, perfReleased, gaugesReleased;
    private Timer perfTimer;
    static long perfEvery = 100L;

    private HomeScreen(AbstractViewHandler handler, Tiles tiles, int layout, boolean wide) throws Exception {
        this.handler = handler;
        this.tiles = tiles;
        data.layout = layout;
        data.wide = wide;
        WidgetModel donor = tiles.donor();
        if (!(donor instanceof AbstractTextModel)) {
            throw new IllegalStateException("no tile label to copy");
        }
        font = (FontAttribs) ((AbstractTextModel) donor).get_font().clone();
        backdrop = Widgets.container("WLCP_HOME", backdropUi, 0, 0, Home.WIDTH, Home.HEIGHT);
        BackdropUI.Gate gate = new BackdropUI.Gate() {
            public boolean paint() {
                return shown();
            }
        };
        backdropUi.gate = gate;
        perfUi.gate = gate;
        WidgetModel[] kids = new WidgetModel[Home.TEXTS];
        for (int i = 0; i < kids.length; i++) {
            labels[i] = (AbstractTextModel) Widgets.copy(donor);
            ((WidgetModel) labels[i]).set_name("WLCP_HOME_TEXT");
            kids[i] = (WidgetModel) labels[i];
        }
        backdrop.setChildren(kids);
    }

    static WidgetModel need(WidgetModel in, String name) {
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
            String name = view == null ? null : view.get_name();
            if (!GRID.equals(name) && !FLOW.equals(name) || SCREENS.containsKey(handler) || failed) {
                return;
            }
            if (!Look.on("home") || new File(kill).exists() || new File(offSwitch).exists() || !mark()) {
                return;
            }
            boolean wide = FLOW.equals(name);
            int layout = Home.layoutFor(Look.layout(), wide);
            Tiles tiles = wide ? (Tiles) new FlowTiles(view, layout) : new GridTiles(view);
            HomeScreen s = new HomeScreen(handler, tiles, layout, wide);
            s.change();
            SCREENS.put(handler, s);
            log("HOME_ATTACHED ".concat(name).concat(" ").concat(Look.LAYOUTS[layout]));
        } catch (Throwable t) {
            failed = true;
            log("HOME_ATTACH_FAILED view stays factory: ".concat(String.valueOf(t)));
        }
    }

    public static void refresh(AbstractViewHandler handler) {
        if (SCREENS.isEmpty()) {
            return;
        }
        if (viewsSaid < 300) { // which screen came, for the logs: what is over CarPlay when it shows nothing (car 2026-12-29)
            try {
                viewsSaid++;
                log("VIEW ".concat(String.valueOf(handler.getView().get_name())).concat(CarPlay.connected() ? " carplay" : ""));
            } catch (Throwable t) {
                // diagnostics only
            }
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

    // ---- the changes

    private void change() throws Exception {
        boolean done = false;
        try {
            tiles.change(backdrop);
            carParts();
            update(true);
            done = true;
        } finally {
            if (!done) {
                undo();
            }
        }
    }

    private void undo() {
        stop();
        closePerf();
        CarFeed.stop();
        unlisten(stripTap, stripReleased);
        unlisten(perfTap, perfReleased);
        unlisten(gaugesTap, gaugesReleased);
        try {
            if (viewKids != null) {
                handler.getView().setChildren(viewKids);
            }
        } catch (Throwable t) {
            log("HOME_UNDO perf ".concat(String.valueOf(t)));
        }
        try {
            tiles.undo();
        } catch (Throwable t) {
            log("HOME_UNDO ".concat(String.valueOf(t)));
        }
    }

    // ---- the car strip and the performance panel

    /** the strip's button under its labels, and the panel (hidden) as the view's last child */
    private void carParts() throws Exception {
        WidgetModel donorButton = tiles.button();
        if (donorButton == null) {
            throw new IllegalStateException("no button to copy");
        }
        WidgetModel strip = Widgets.copy(donorButton);
        strip.set_name("WLCP_HOME_STRIP");
        int[] at = Home.strip(data);
        Widgets.geometry(strip, at[0], at[1], at[2], at[3]);
        Runnable open = new Runnable() {
            public void run() {
                openPerf();
            }
        };
        stripReleased = new Released(open);
        stripTap = tap(strip, stripReleased);
        backdrop.setChildren(Widgets.insert(Widgets.children((WidgetModel) backdrop), 0, strip));
        int[] g = Home.gauges(data);
        if (g != null) {
            WidgetModel gauges = Widgets.copy(donorButton);
            gauges.set_name("WLCP_HOME_GAUGES");
            Widgets.geometry(gauges, g[0], g[1], g[2], g[3]);
            gaugesReleased = new Released(open);
            gaugesTap = tap(gauges, gaugesReleased);
            backdrop.setChildren(Widgets.insert(Widgets.children((WidgetModel) backdrop), 0, gauges));
        }

        perf = Widgets.container("WLCP_PERF", perfUi, 0, 0, Home.WIDTH, Home.HEIGHT);
        WidgetModel close = Widgets.copy(donorButton);
        close.set_name("WLCP_PERF_CLOSE");
        Widgets.geometry(close, 0, 0, Home.WIDTH, Home.HEIGHT);
        perfReleased = new Released(new Runnable() {
            public void run() {
                closePerf();
            }
        });
        perfTap = tap(close, perfReleased);
        WidgetModel[] kids = new WidgetModel[1 + Perf.TEXTS];
        kids[0] = close;
        for (int i = 0; i < Perf.TEXTS; i++) {
            perfLabels[i] = (AbstractTextModel) Widgets.copy(tiles.donor());
            ((WidgetModel) perfLabels[i]).set_name("WLCP_PERF_TEXT");
            kids[1 + i] = (WidgetModel) perfLabels[i];
        }
        perf.setChildren(kids);
        ((WidgetModel) perf).set_visible(false);
        ViewModel view = handler.getView();
        viewKids = Widgets.children(view);
        view.setChildren(Widgets.insert(viewKids, viewKids.length, (WidgetModel) perf));
    }

    /** a copied factory button that only says when it is released */
    static DefaultPushButtonController tap(WidgetModel w, Released r) {
        ButtonModel b = (ButtonModel) w;
        DefaultPushButtonController c = new DefaultPushButtonController();
        b.setController(c);
        c.setWidget(b);
        b.set_predictiveActivation(false);
        b.set_buttonMode(ButtonModel.BUTTONMODE_DEFAULT);
        b.set_interactive(true);
        c.addOutEventListener(r);
        return c;
    }

    static void unlisten(DefaultPushButtonController c, Released r) {
        try {
            if (c != null && r != null) {
                c.removeOutEventListener(r);
            }
        } catch (Throwable t) {
            // the copy goes with the view
        }
    }

    /** the first factory button in w (the grid's tiles) */
    static WidgetModel firstButton(WidgetModel w) {
        if (w instanceof ButtonModel) {
            return w;
        }
        WidgetModel[] k = Widgets.children(w);
        for (int i = 0; i < k.length; i++) {
            WidgetModel b = firstButton(k[i]);
            if (b != null) {
                return b;
            }
        }
        return null;
    }

    boolean perfOpen() {
        return perf != null && ((WidgetModel) perf).is_visible();
    }

    void openPerf() {
        CarFeed.start();
        updatePerf();
        ((WidgetModel) perf).set_visible(true);
        ((WidgetModel) perf).repaint();
        try {
            if (perfTimer == null) {
                perfTimer = de.vw.mib.widgets.internal.ServiceManager.timerManager.createTimer("wlcp-perf", perfEvery, true,
                        new Runnable() {
                            public void run() {
                                perfTick();
                            }
                        }, de.vw.mib.widgets.internal.ServiceManager.eventDispatcher);
            }
            if (!perfTimer.isRunning()) {
                perfTimer.start();
            }
        } catch (Throwable t) {
            log("HOME_PERF_TIMER ".concat(String.valueOf(t)));
        }
        log("HOME_PERF_OPEN");
    }

    void closePerf() {
        try {
            if (perfTimer != null) {
                perfTimer.stop();
            }
        } catch (Throwable t) {
            // nothing to do
        }
        if (perf != null && ((WidgetModel) perf).is_visible()) {
            ((WidgetModel) perf).set_visible(false);
            ((WidgetModel) handler.getView()).repaint();
        }
    }

    void perfTick() {
        try {
            if (!handler.isActivated()) {
                closePerf();
                return;
            }
            updatePerf();
        } catch (Throwable t) {
            log("HOME_PERF_TICK ".concat(String.valueOf(t)));
            closePerf();
        }
    }

    void updatePerf() {
        long t0 = System.currentTimeMillis();
        Car c = CarFeed.CAR.copy();
        Perf.build(perfUi.scene(), c);
        Home.Text[] t = Perf.texts(c);
        boolean again = Look.theme != perfTheme || !perfOpen();
        perfTheme = Look.theme;
        for (int i = 0; i < t.length; i++) {
            label(perfLabels[i], t[i], font, again ? null : perfShown[i]);
            perfShown[i] = t[i];
        }
        int sum = perfUi.scene().sum();
        if (again || sum != perfSum) {
            perfSum = sum;
            ((WidgetModel) perf).repaint();
        }
        slow("HOME_PERF_SLOW ", t0);
    }

    // ---- live data

    private void activated() {
        tiles.activated();
        closePerf();
        CarFeed.start();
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
                timer = de.vw.mib.widgets.internal.ServiceManager.timerManager.createTimer("wlcp-home",
                        data.layout == Home.CLASSIC ? every : gaugeEvery, true, this,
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
                closePerf();
                CarFeed.stop();
                return;
            }
            tiles.tick();
            update(false);
        } catch (Throwable t) {
            log("HOME_TICK ".concat(String.valueOf(t)));
            stop();
        }
    }

    /** The data, and if it changed (or always), our shapes and labels from it. */
    void update(boolean always) {
        if (perfOpen() && !always) {
            return; // the panel covers it: nothing of Home to show
        }
        long t0 = System.currentTimeMillis();
        if (!Live.read(data) && !always) {
            return;
        }
        Home.build(backdropUi.scene(), data);
        Home.Text[] t = Home.texts(data);
        boolean again = always || Look.theme != shownTheme;
        shownTheme = Look.theme;
        for (int i = 0; i < t.length; i++) {
            label(labels[i], t[i], font, again ? null : homeShown[i]);
            homeShown[i] = t[i];
        }
        int sum = backdropUi.scene().sum();
        if (again || sum != homeSum) {
            homeSum = sum;
            ((WidgetModel) backdrop).repaint();
        }
        slow("HOME_SLOW ", t0);
    }

    /** the first few refreshes that took long, for the logs (the screen feels slow when they are many) */
    private int slowSaid;

    private void slow(String what, long t0) {
        long ms = System.currentTimeMillis() - t0;
        if (ms >= 60 && slowSaid < 30) {
            slowSaid++;
            log(what.concat(String.valueOf(ms)).concat(" ms"));
        }
    }

    private static int viewsSaid;
    private int hiddenSaid;

    /** whether our shapes may be drawn: not while another view has the screen and a phone is connected (CarPlay's picture is
     *  under the HMI's: our opaque background over it was a black, or pink, CarPlay; car 2026-12-29) */
    boolean shown() {
        if (handler.isActivated() || !CarPlay.connected()) {
            return true;
        }
        if (hiddenSaid < 20) {
            hiddenSaid++;
            log("HOME_PAINT_HIDDEN (not active, CarPlay connected): not drawn");
        }
        return false;
    }

    // what the labels and shapes show now, so a refresh only touches what changed
    private final Home.Text[] homeShown = new Home.Text[Home.TEXTS], perfShown = new Home.Text[Perf.TEXTS];
    private int homeSum, perfSum, shownTheme = -1, perfTheme = -1;

    /** a copied factory label as t says, in the factory's font at t's size; with before (what it showed) the same look, only
     *  its text: every set can make the unit lay the label out and draw it again */
    static void label(AbstractTextModel l, Home.Text t, FontAttribs font, Home.Text before) {
        if (t.sameLook(before)) {
            if (!t.text.equals(l.get_text())) {
                l.set_text(t.text);
            }
            boolean shown = t.text.length() > 0;
            if (((WidgetModel) l).is_visible() != shown) {
                ((WidgetModel) l).set_visible(shown);
            }
            return;
        }
        label(l, t, font);
    }

    static void label(AbstractTextModel l, Home.Text t, FontAttribs font) {
        WidgetModel w = (WidgetModel) l;
        Widgets.geometry(w, t.x, t.y, t.w, t.h);
        w.set_visible(t.text.length() > 0);
        FontAttribs f = new FontAttribs(Look.font(font.getName()), Look.fontSize(font.getName(), t.size), font.getStyle());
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
