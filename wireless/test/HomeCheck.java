package com.pmcp.ui;

import de.vw.mib.view.internal.AbstractViewHandler;
import de.vw.mib.widgets.models.*;
import java.io.File;
import java.lang.reflect.Proxy;
import java.nio.file.*;
import java.util.*;

/** The home screen of the new look (wireless/look/HomeScreen.java) in the unit's own MENU grid view (SimpleGridMenu, from
 *  viewhandler.zip), built by the unit's own code from widgetfactory.res, with the settings page's stand-ins (SettingsCheck).
 *  Arguments: widgetfactory.res */
public final class HomeCheck {
    static final String P = "/mnt/persist/wlcp/", RG = "/ramdisk/pps/cpnav/rg";
    static int n, bad;
    static Runnable tick;

    static void ok(boolean c, String what) { n++; if (!c) { bad++; System.out.println("FAIL " + what); } }

    static List<WidgetModel> named(WidgetModel root, String name) {
        List<WidgetModel> l = new ArrayList<>(); for (WidgetModel w : SettingsCheck.all(root)) if (name.equals(w.get_name())) l.add(w); return l;
    }
    /** what the view looks like: every widget's name, place, size and visibility, in order */
    static String shape(WidgetModel root) {
        StringBuilder b = new StringBuilder();
        for (WidgetModel w : SettingsCheck.all(root)) b.append(w.get_name()).append(' ').append(w.get_x()).append(',').append(w.get_y()).append(' ')
            .append(w.get_width()).append('x').append(w.get_height()).append(w.is_visible() ? "" : " hidden").append('\n');
        if (root instanceof ViewModel) { WidgetListModel l = (WidgetListModel) named(root, "WidgetList").get(0); b.append(l.get_spacingHorizontal()).append(' ').append(l.get_itemExtent()); }
        return b.toString();
    }
    static String texts(WidgetModel root) {
        StringBuilder b = new StringBuilder();
        for (WidgetModel w : named(root, "WLCP_HOME_TEXT")) if (w.is_visible()) b.append(((AbstractTextModel) w).get_text()).append('|');
        return b.toString();
    }
    static String diff(String a, String b) {
        String[] x = a.split("\n"), y = b.split("\n");
        for (int i = 0; i < Math.min(x.length, y.length); i++) if (!x[i].equals(y[i])) return ": line " + i + " was '" + x[i] + "' now '" + y[i] + "'";
        return ": " + x.length + " lines, now " + y.length;
    }
    static void style(String s) throws Exception {
        if (s == null) new File(P + "STYLE").delete(); else Files.write(Paths.get(P + "STYLE"), (s + "\n").getBytes());
        Class.forName("com.wlcp.look.Look").getMethod("reset").invoke(null);
    }
    static void route(String body) throws Exception { new File(RG).getParentFile().mkdirs(); Files.write(Paths.get(RG), ("@rg\nseq:n:1\n" + body).getBytes("UTF-8")); }

    public static void main(String[] a) throws Exception {
        for (String d : new String[] {P, "/ramdisk/wlcp", "/mnt/ota/wlcp/logs"}) new File(d).mkdirs();
        new File(P + "HOME_TRY").delete(); new File(RG).delete();
        // the HMI's timers: the one the home screen asks for is kept, and run by hand below
        de.vw.mib.widgets.internal.ServiceManager.timerManager = (de.vw.mib.timer.TimerManager) Proxy.newProxyInstance(ClassLoader.getSystemClassLoader(),
            new Class<?>[] {de.vw.mib.timer.TimerManager.class}, (p, m, args) -> {
                if (m.getName().equals("createTimer") && args.length == 5) tick = (Runnable) args[3];
                return m.getReturnType().isInterface() ? SettingsCheck.stub(m.getReturnType()) : SettingsCheck.none(m.getReturnType());
            });
        SettingsCheck.widgetServices();
        AbstractViewHandler h = SettingsCheck.view(a[0], "Sgm");
        style(null);
        h.init(false);
        ok("SimpleGridMenu".equals(h.getView().get_name()), "the unit's grid view: " + h.getView().get_name());
        String factory = shape(h.getView()); h.activate(); h.deactivate(); h.deinit(); String closed = shape(h.getView());
        ok(named(h.getView(), "WLCP_HOME").isEmpty() && !new File(P + "HOME_TRY").exists(), "no style: the factory's view, no mark");
        style("settings");
        h.init(false); ok(shape(h.getView()).equals(factory), "style without home: the factory's view"); h.deinit();

        style("home blue");
        for (int round = 1; round <= 2; round++) {
            String r = "round " + round + ": ";
            route("state:n:1\nman_type:n:2\nangle:n:90\ndist_next:n:340\ndist_dest:n:12400\ntime_dest:n:1080\nroad::N7\nnext_road::Main Street\n");
            h.init(false);
            WidgetModel v = h.getView();
            ok(new File(P + "HOME_TRY").exists(), r + "marked while it opens");
            List<WidgetModel> home = named(v, "WLCP_HOME");
            WidgetModel grid = named(v, "GridMenu").get(0);
            ok(home.size() == 1 && home.get(0).getParent() == grid && SettingsCheck.kids(grid)[1] == home.get(0), r + "our container, just above the factory's background");
            WidgetListModel list = (WidgetListModel) named(v, "WidgetList").get(0);
            WidgetModel lw = (WidgetModel) list;
            ok(lw.get_x() == 306 && lw.get_width() == 478 && list.get_spacingHorizontal() == 14 && list.get_itemExtent() == 478,
                r + "the grid moved right, three columns: " + lw.get_x() + " " + lw.get_width() + " " + list.get_spacingHorizontal());
            int tiles = 0, carded = 0, shown = 0;
            for (WidgetModel item : SettingsCheck.kids(lw)) {
                tiles++;
                WidgetModel b = SettingsCheck.kids(item)[0];
                WidgetModel first = SettingsCheck.kids(b)[0];
                if ("WLCP_HOME_CARD".equals(first.get_name()) && first.get_width() == b.get_width() && first.get_height() == b.get_height()) carded++;
                for (WidgetModel w : SettingsCheck.all(b)) if ("Background".equals(w.get_name()) && w.is_visible()) shown++;
            }
            ok(tiles >= 9 && carded == tiles && shown == 0, r + "every tile a card, the factory's tile images hidden: " + carded + " of " + tiles + ", shown " + shown);
            ok(named(v, "Icon").size() >= tiles && named(v, "TextArea").size() >= tiles - 1, r + "the factory's icons and names stay");
            h.activate();
            String t = texts(v);
            ok(t.equals("NEXT TURN|350 m|Main Street|12 km  -  18 min|Nothing playing|"), r + "the turn and nothing playing: " + t);
            for (WidgetModel w : named(v, "WLCP_HOME_TEXT")) if (w.is_visible()) {
                ok(w.getAbsX() >= 16 && w.getAbsX() + w.get_width() <= 290 && w.getAbsY() >= 76 && w.getAbsY() + w.get_height() <= 392, r + "text inside the left cards: " + ((AbstractTextModel) w).get_text() + " " + w.getAbsX() + "," + w.getAbsY() + " " + w.get_width() + "x" + w.get_height());
                ok(((AbstractTextModel) w).get_font().getName().equals("VWThesis_MIB_Regular.ttf"), r + "in the factory's font");
            }
            ok(tick != null, r + "a timer for the live data");
            route("state:n:1\nman_type:n:1\nangle:n:-90\ndist_next:n:80\ndist_dest:n:900\ntime_dest:n:100\nroad::Quay\n");
            tick.run();
            ok(texts(v).equals("NEXT TURN|80 m|Quay|900 m  -  2 min|Nothing playing|"), r + "the next second: the new turn: " + texts(v));
            new File(RG).delete();
            tick.run();
            ok(texts(v).equals("NO ROUTE|Start a route on the phone|Nothing playing|"), r + "route gone: " + texts(v));
            h.deactivate(); h.deinit();
            String now = shape(v);
            ok(now.equals(closed), r + "closed: as the factory's closed view" + (now.equals(closed) ? "" : diff(closed, now)));
            ok(!new File(P + "HOME_TRY").exists(), r + "closed in order: the mark is gone");
        }
        style(null);
        h.init(false); ok(shape(h.getView()).equals(factory), "style off again: the factory's view"); h.deinit();
        System.out.println("HomeCheck: " + n + " checks, " + bad + " failed");
        System.exit(bad == 0 ? 0 : 1);
    }
}
