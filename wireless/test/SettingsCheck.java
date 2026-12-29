package com.pmcp.ui;

import de.vw.mib.view.internal.*;
import de.vw.mib.widgets.models.*;
import de.vw.mib.widgets.Scrollbar;
import java.io.File;
import java.lang.reflect.*;
import java.nio.*;
import java.nio.file.*;
import java.util.*;

/** The settings page in the unit's own App-Connect settings view (Ssm_5458), built by the unit's own code from its own
 *  widgetfactory.res; only the services behind it (texts, fonts, drawing) are stand-ins. Argument: widgetfactory.res */
public final class SettingsCheck {
    static final String P = "/mnt/persist/wlcp/";
    static int n, bad;
    static ByteBuffer b;

    static void ok(boolean c, String what) { n++; if (!c) { bad++; System.out.println("FAIL " + what); } }

    static Object none(Class<?> r) {
        if (r == boolean.class) return Boolean.FALSE;
        if (r == int.class) return 0; if (r == long.class) return 0L; if (r == short.class) return (short) 0;
        if (r == byte.class) return (byte) 0; if (r == float.class) return 0f; if (r == double.class) return 0d; if (r == char.class) return (char) 0;
        return r.isInterface() ? stub(r) : null;
    }
    static Object proxy(Class<?> t, InvocationHandler h) {
        return Proxy.newProxyInstance(ClassLoader.getSystemClassLoader(), new Class<?>[] {t}, (p, m, a) ->
            m.getName().equals("hashCode") ? (Object) System.identityHashCode(p) : m.getName().equals("equals") ? (Object) (p == a[0])
                : m.getName().equals("toString") ? "stub " + t.getName() : h.invoke(p, m, a));
    }
    static Object stub(Class<?> t) { return proxy(t, (p, m, a) -> none(m.getReturnType())); }

    // widgetfactory.res: an array of strings and arrays
    static String str() { char[] c = new char[b.getInt()]; for (int i = 0; i < c.length; i++) c[i] = b.getChar(); return new String(c); }
    static Object item() {
        int t = b.getInt(); if (t == 0) return str();
        int n = b.getInt();
        switch (t) {
            case 9: return null;
            case 1: { String[] r = new String[n]; for (int i = 0; i < n; i++) if (b.getInt() == 0) r[i] = str(); else b.getInt(); return r; }
            case 2: { byte[] r = new byte[n]; b.get(r); return r; }
            case 3: { char[] r = new char[n]; for (int i = 0; i < n; i++) r[i] = b.getChar(); return r; }
            case 4: { short[] r = new short[n]; for (int i = 0; i < n; i++) r[i] = b.getShort(); return r; }
            case 5: { int[] r = new int[n]; for (int i = 0; i < n; i++) r[i] = b.getInt(); return r; }
            case 6: { long[] r = new long[n]; for (int i = 0; i < n; i++) r[i] = b.getLong(); return r; }
            default: throw new IllegalStateException("type " + t);
        }
    }

    static Object services(Object builder) throws Exception {
        Map<String, Object> made = new HashMap<>();
        Constructor<?> cc = Class.forName("de.vw.mib.view.internal.ListControlCache").getDeclaredConstructors()[0]; cc.setAccessible(true);
        Object[] ca = new Object[cc.getParameterCount()]; for (int i = 0; i < ca.length; i++) ca[i] = none(cc.getParameterTypes()[i]);
        made.put("getWidgetTreeBuilder", builder); made.put("getListControlCache", cc.newInstance(ca));
        return proxy(ViewHandlerServices.class, (p, m, a) -> {
            Object o = made.get(m.getName()); if (o != null || made.containsKey(m.getName())) return o;
            if (m.getName().equals("getSkinImagePool") && com.wlcp.look.DeskShot.on()) { made.put(m.getName(), com.wlcp.look.DeskShot.pool()); return made.get(m.getName()); }
            Class<?> r = m.getReturnType(); boolean texts = m.getName().equals("getI18nDatapool");
            o = !r.isInterface() ? null : proxy(r, (p2, m2, a2) -> {
                Class<?> q = m2.getReturnType();
                if (texts && m2.getName().equals("getString")) return "text " + a2[0];
                if (texts && m2.getName().equals("getStrings")) { String[] x = new String[12]; Arrays.fill(x, "option"); return x; }
                if (q.isArray()) return Array.newInstance(q.getComponentType(), 0);
                if (q.getName().endsWith(".Image")) return null;
                return q == boolean.class ? Boolean.TRUE : none(q);
            });
            made.put(m.getName(), o); return o;
        });
    }
    static void widgetServices() throws Exception {
        for (String p : "widgets animation graphics graphics.font graphics.image graphics.display repaint timer event datapool input format configuration sound speller".split(" "))
            for (Field f : Class.forName("de.vw.mib." + p + ".internal.ServiceManager").getDeclaredFields())
                if (f.getType().isInterface() && Modifier.isStatic(f.getModifiers()) && !Modifier.isFinal(f.getModifiers())) {
                    f.setAccessible(true); if (f.get(null) == null) f.set(null, stub(f.getType()));
                }
    }
    static AbstractViewHandler view(String res) throws Exception { return view(res, "Ssm_5458"); }
    /** A view of viewhandler.zip by its class name, built with the unit's own tree builder. */
    static AbstractViewHandler view(String res, String name) throws Exception {
        b = ByteBuffer.wrap(Files.readAllBytes(Paths.get(res))).order(ByteOrder.LITTLE_ENDIAN);
        Object[] all = new Object[b.getInt()]; for (int i = 0; i < all.length; i++) all[i] = item();
        String t = "de.vw.mib.view.internal.treebuilder.", g = "generated.de.vw.mib.view.internal.";
        Object data = Class.forName(t + "WidgetTreeBuilderResDataAccess").getConstructors()[0].newInstance((Object) all);
        Constructor<?> k = Class.forName(t + "WidgetTreeBuilderImpl").getConstructors()[0];
        Object builder = k.newInstance(data, Class.forName(g + "WidgetFactoryImpl").newInstance(), Class.forName(g + "ControllerFactoryImpl").newInstance(),
            Class.forName(g + "UIFactoryImpl").newInstance(), stub(k.getParameterTypes()[4]));
        AbstractViewHandler h = (AbstractViewHandler) Class.forName(g + name).newInstance();
        h.postConstructor((ViewHandlerServices) services(builder), (ViewHandlerAppServices) stub(ViewHandlerAppServices.class));
        h.create();
        return h;
    }

    static WidgetModel[] kids(WidgetModel w) { WidgetModel[] c = w instanceof ContainerModel ? ((ContainerModel) w).getChildren() : null; return c == null ? new WidgetModel[0] : c; }
    static int count(WidgetModel w) { int c = 1; for (WidgetModel k : kids(w)) c += count(k); return c; }
    static java.util.List<WidgetModel> all(WidgetModel w) { java.util.List<WidgetModel> l = new java.util.ArrayList<>(); l.add(w); for (WidgetModel k : kids(w)) l.addAll(all(k)); return l; }
    static WidgetModel list(AbstractViewHandler h) { return SettingsPage.findId(h.getView(), SettingsPage.ID_SETUP_LIST); }
    /** Everything drawn lies on the 800x480 screen, at its place in the list. */
    static void inside(WidgetModel w, String what) {
        if (!w.is_visible()) return;
        int x = w.getAbsX(), y = w.getAbsY();
        ok(x >= 0 && y >= 0 && x + w.get_width() <= 800 && y + w.get_height() <= 480, what + ": " + w.get_name() + " at " + x + "," + y + " " + w.get_width() + "x" + w.get_height());
    }
    static void drawn(SettingsPage p, String r) {
        WidgetModel l = p.rowList();
        for (WidgetModel w : kids(l)) if (w.is_visible()) { inside(w, r + "row"); for (WidgetModel k : kids(w)) for (WidgetModel t : kids(k)) if (t.get_width() > 0) inside(t, r + "in a row"); }
        inside(l, r + "list");
    }
    static boolean there(String f) { return new File(P + f).exists(); }
    static void touch(String f) throws Exception { Files.write(Paths.get(P + f), new byte[0]); }
    static void rm(String f) { new File(P + f).delete(); }
    static String settings() throws Exception { return new String(Files.readAllBytes(Paths.get(P + "settings"))); }
    static long used() { long u = 0; for (int i = 0; i < 4; i++) { System.gc(); u = Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory(); } return u; }

    /** The view opens and closes and has nothing of ours in it. */
    static void plain(AbstractViewHandler h, int widgets, String what) {
        h.init(false);
        ok(MenuHook.pageOf(h) == null && count(h.getView()) == widgets, what + ": the unit's own view");
        h.activate(); h.deactivate(); h.deinit();
    }

    static String doomText() throws Exception { Method m = Class.forName("com.wlcp.hmi.Doom").getDeclaredMethod("text"); m.setAccessible(true); return (String) m.invoke(null); }

    /** More rows than fit: the list scrolls to the last one, the scroll bar follows, and in the new look each card stays on
     *  its row (it is the row's own first child, so it moves and is cut off with it) and the scroll bar stays in front. */
    static void scrolls(SettingsPage p, int count, boolean styled, String r) throws Exception {
        de.vw.mib.widgets.WidgetList list = p.rowList();
        int range = count * SettingsPage.ROW_PITCH - list.get_height();
        ok(list.get_itemCount() == count && range > 0 && list.getMaximum() == range, r + count + " rows scroll: range " + list.getMaximum() + " of " + range);
        ScrollbarModel bar = p.scrollbar();
        ok(bar != null && ((Scrollbar) bar).get_adjustableWidgetRef() == list && ((WidgetModel) bar).getParent().is_visible(), r + "the scroll bar is shown, bound to the list");
        for (int i = 0; i < count; i++) ok(p.rotary("selectNext"), r + "knob step " + i);
        ok(list.get_selectedIndex() == count - 1 && list.getViewport().y == list.getMaximum() && list.getLastFullyVisibleIndex() == count - 1,
                r + "the knob reaches the last row, fully in view: y " + list.getViewport().y);
        ok(((Scrollbar) bar).getValue() == list.getValue(), r + "the scroll bar follows");
        WidgetModel[] items = kids((WidgetModel) list);
        if (styled) {
            int onRow = 0;
            for (int i = 0; i < count; i++) {
                WidgetModel row = kids(items[i])[0], card = kids(row)[0];
                if ("WLCP_LOOK_CARD".equals(card.get_name()) && card.getAbsY() == row.getAbsY() && card.get_width() == row.get_width()
                        && card.get_height() == row.get_height()) onRow++;
            }
            ok(onRow == count, r + "scrolled: every card on its row: " + onRow + " of " + count);
            WidgetModel back = null, box = ((WidgetModel) bar).getParent();
            for (WidgetModel w : all(box.getParent())) if ("WLCP_LOOK_BACKDROP".equals(w.get_name())) back = w;
            WidgetModel[] page = kids(box.getParent());
            ok(back != null && Arrays.asList(page).indexOf(back) >= 0 && Arrays.asList(page).indexOf(back) < Arrays.asList(page).indexOf(box)
                    && Arrays.asList(page).indexOf(back) < Arrays.asList(page).indexOf(((WidgetModel) list).getParent()), r + "the backdrop is behind the rows and the scroll bar");
        }
        for (int i = 0; i < count; i++) p.rotary("selectPrevious");
        ok(list.getViewport().y == 0, r + "back at the top");
    }

    public static void main(String[] a) throws Exception {
        for (String d : new String[] {P, "/ramdisk/wlcp", "/mnt/ota/wlcp/logs"}) new File(d).mkdirs();
        Files.write(Paths.get(P + "settings"), "v=1\nseq=4\nphones=default\n".getBytes());
        MenuHook.shownFor = 300;
        widgetServices();
        AbstractViewHandler h = view(a[0]);
        h.init(false); int widgets = count(h.getView()); WidgetModel[] entries = kids(list(h)); h.activate(); h.deactivate(); h.deinit();
        ok(widgets > 60 && entries.length > 8, "the unit's view has its widgets: " + widgets);
        plain(h, widgets, "switched off (as installed)");
        ok(!there("SETTINGS_PAGE_TRY"), "switched off: no mark");
        touch("SETTINGS_PAGE");
        touch("HMI_DISABLED"); plain(h, widgets, "wl.sh off"); rm("HMI_DISABLED");

        long before = used();
        for (int round = 1; round <= 4; round++) {
            String r = "round " + round + ": ";
            boolean doom = round == 2;              // the game is on the unit
            boolean styled = round >= 3;            // wireless/unit.sh style settings on; round 4 in the light Sakura theme
            boolean sakura = round == 4;
            if (styled) Files.write(Paths.get(P + "STYLE"), (sakura ? "settings\n" : "settings blue\n").getBytes()); else rm("STYLE");
            if (sakura) { String old = new File(P + "settings").exists() ? settings() : "v=1\n"; Files.write(Paths.get(P + "settings"), (old + "theme=sakura\n").getBytes()); }
            com.wlcp.look.Look.reset();
            File game = new File("/mnt/persist/wlcp/doom"); game.mkdirs();
            for (String f : new String[] {"run.sh", "doom"}) if (doom) new File(game, f).createNewFile(); else new File(game, f).delete();
            h.init(false);
            SettingsPage p = MenuHook.pageOf(h);
            ok(p != null && there("SETTINGS_PAGE_TRY"), r + "the page is in, and marked as tried");
            if (p == null) break;
            WidgetModel[] now = kids(list(h));
            ok(now.length == entries.length + 1 && now[now.length - 1] == p.extEntry() && Arrays.equals(Arrays.copyOf(now, entries.length), entries), r + "one entry more, the unit's own unchanged");
            h.activate();
            ok(there("SETTINGS_PAGE_TRY"), r + "just shown: still marked");
            Thread.sleep(800);
            ok(!there("SETTINGS_PAGE_TRY"), r + "shown for a while: the mark is gone");
            if (round == 1) System.out.println("memory for the page: " + (used() - before) / 1024 + " KB");
            Thread.sleep(1500);         // the page's data comes from a thread
            p.action(SettingsPage.ACTION_EXT_OPEN);
            String[] rows = {"Status", "Wireless CarPlay", "Who can connect", "CarPlay look", "Buttons", "Paired phones", "Cluster"};
            ok(p.isPageVisible() && "Wireless CarPlay".equals(p.titleText()), r + "opens");
            if (round != 2) com.wlcp.look.DeskShot.take(h.getView(), "settings-" + (sakura ? "sakura" : styled ? "new" : "factory") + "-main");
            {
                // the rows' texts: the factory's dark on its silver bars, light on the new look's dark cards (the button's state colours too)
                int light = 0, dark = 0;
                for (WidgetModel w : all(h.getView())) {
                    if (!w.is_visible() || !(w instanceof AbstractTextModel) || w.getParent() == null || !"DropDownButton".equals(w.getParent().get_name())
                        || w.getParent().getParent() == null || !"PMCP_ROW_ITEM".equals(w.getParent().getParent().get_name())) continue;
                    if (((AbstractTextModel) w).get_text() == null || ((AbstractTextModel) w).get_text().isEmpty()) continue;
                    if (((AbstractTextModel) w).get_colorForeground().getCurrentColor().getRed() > 0xC0) light++; else dark++;
                }
                ok(styled && !sakura ? light >= 12 && dark == 0 : dark >= 12 && light == 0, r + "row texts " + (styled && !sakura ? "light on the dark cards" : "dark on light") + ": " + light + " light, " + dark + " dark");
            }
            {
                int cards = 0, bars = 0, separators = 0, backdrops = 0, items = 0;
                for (WidgetModel w : all(h.getView())) {
                    String nm = w.get_name() == null ? "" : w.get_name();
                    if (nm.equals("WLCP_LOOK_CARD")) cards++;
                    if (nm.equals("WLCP_LOOK_BACKDROP")) backdrops++;
                    if (nm.equals("PMCP_ROW_ITEM")) items++;
                    if (w.is_visible() && nm.equals("ScaleImage") && w.getParent() != null && w.getParent().getParent() != null && "PMCP_ROW_ITEM".equals(w.getParent().getParent().get_name())) bars++;
                    if (w.is_visible() && nm.equals("Separator") && w.getParent() != null && w.getParent().getParent() != null && "PMCP_ROW_ITEM".equals(w.getParent().getParent().get_name())) separators++;
                }
                ok(styled ? cards == items && items >= 6 && backdrops == 1 && bars == 0 && separators == 0 : cards == 0 && backdrops == 0 && bars > 0,
                        r + (styled ? "new look: a card in every row, the grey bars and separators hidden, one backdrop" : "factory look: none of ours") + ": cards " + cards + " backdrops " + backdrops + " bars " + bars + " separators " + separators + " rows " + items);
            }
            ok(p.rowSlots() >= rows.length, r + "room for the rows: " + p.rowSlots());
            for (int i = 0; i < rows.length && i < p.rowSlots(); i++) ok(p.rowVisible(i) && rows[i].equals(p.rowName(i)), r + "row " + i + " is " + p.rowName(i));
            ok("Home screen".equals(p.rowName(7)) && p.rowVisible(8) == doom && !p.rowVisible(9) && (!doom || "Doom".equals(p.rowName(8))), r + (doom ? "nine rows, Home screen, the last is Doom" : "eight rows, the last is Home screen"));
            drawn(p, r + "main ");
            scrolls(p, doom ? 9 : 8, styled, r);
            if (doom) {
                p.action(SettingsPage.ACTION_ROW + 8); Thread.sleep(300);
                ok(p.isPageVisible() && "Wireless CarPlay".equals(p.titleText()) && doomText().equals("Could not start"), r + "Doom tapped without a car around: " + doomText());
            }
            String want = round % 2 == 1 ? "all" : "default";
            p.action(SettingsPage.ACTION_ROW + 2);
            ok(p.isPopupVisible() && p.choiceText(0) != null && p.choiceText(1) != null && p.choiceText(2) == null, r + "phones: two choices");
            inside(p.choiceList(), r + "choices");
            p.action(SettingsPage.ACTION_CHOICE + (round % 2 == 1 ? 0 : 1));
            for (int i = 0; i < 40 && !settings().contains("phones=" + want + "\n"); i++) Thread.sleep(100);
            ok(settings().contains("phones=" + want + "\n"), r + "phones=" + want + " is in the settings file");
            // the cluster: one row on a page of its own, its choice saved at once
            p.action(SettingsPage.ACTION_ROW + 6);
            ok("Cluster".equals(p.titleText()) && p.rowVisible(0) && "Speed on the cluster".equals(p.rowName(0)) && !p.rowVisible(1), r + "cluster page");
            drawn(p, r + "cluster ");
            if (round != 2 && !sakura) com.wlcp.look.DeskShot.take(h.getView(), "settings-" + (styled ? "new" : "factory") + "-cluster");
            p.action(SettingsPage.ACTION_ROW);
            ok(p.isPopupVisible() && "Before the street name".equals(p.choiceText(1)) && p.choiceText(2) != null && p.choiceText(3) == null, r + "three speed choices");
            if (round != 2 && !sakura) com.wlcp.look.DeskShot.take(h.getView(), "settings-" + (styled ? "new" : "factory") + "-cluster-choices");
            p.action(SettingsPage.ACTION_CHOICE + (round % 2 == 1 ? 1 : 2));
            String speed = "cluster_speed=" + (round % 2 == 1 ? "front" : "instead") + "\n";
            for (int i = 0; i < 40 && !settings().contains(speed); i++) Thread.sleep(100);
            ok(settings().contains(speed), r + speed.trim() + " is in the settings file");
            p.action(SettingsPage.ACTION_BACK);
            // the look: one more page, a choice there is saved; opened by a finger on its row, through the list's own layout
            {
                WidgetModel l = (WidgetModel) p.rowList();
                ok(com.wlcp.look.DeskTouch.tap(l, l.getAbsX() + 200, l.getAbsY() + 3 * SettingsPage.ROW_PITCH + SettingsPage.ROW_PITCH / 2), r + "a finger on the fourth row: the view takes it");
            }
            String[] look = {"Steering wheel", "Car icon", "Name under the icon"};
            ok("CarPlay look".equals(p.titleText()) && !p.rowVisible(3), r + "look page");
            for (int i = 0; i < look.length; i++) ok(p.rowVisible(i) && look[i].equals(p.rowName(i)), r + "look row " + i + " is " + p.rowName(i));
            drawn(p, r + "look ");
            p.action(SettingsPage.ACTION_ROW + 2);
            ok(p.isPopupVisible() && "GTI".equals(p.choiceText(3)) && p.choiceText(4) != null && p.choiceText(5) == null, r + "five names");
            inside(p.choiceList(), r + "names");
            p.action(SettingsPage.ACTION_CHOICE + round);
            String name = "icon_name=" + new String[] {"", "VW", "Golf", "GTI", "Car"}[round] + "\n";
            for (int i = 0; i < 40 && !settings().contains(name); i++) Thread.sleep(100);
            ok(settings().contains(name) && settings().contains("phones=" + want + "\n"), r + name.trim() + " is in the settings file");
            p.action(SettingsPage.ACTION_BACK);
            // the status page: the reason is a text over the whole width (no service here, so there is one)
            p.action(SettingsPage.ACTION_ROW);
            ok("Wireless CarPlay status".equals(p.titleText()) && "State".equals(p.rowName(0)), r + "status page");
            drawn(p, r + "status ");
            WidgetModel one = SettingsPage.find(kids(p.rowList())[1], "Separator"), two = SettingsPage.find(kids(p.rowList())[0], "Separator");
            ok(one != null && !one.is_visible() && two.is_visible() != styled, r + "the reason has its row to itself (no lines at all in the new look): " + p.rowName(1));
            p.action(SettingsPage.ACTION_BACK);
            ok("Wireless CarPlay".equals(p.titleText()), r + "back to the main page");
            p.action(SettingsPage.ACTION_BACK);
            ok(!p.isPageVisible(), r + "back closes it");
            h.deactivate(); h.deinit();
            ok(MenuHook.pageOf(h) == null && Arrays.equals(kids(list(h)), entries), r + "closed: the unit's own list again");
        }
        ok(!com.pmcp.ui.ext.Pages.request("wlcp"), "a request to jump to the page is refused");

        h.init(false); h.activate(); h.deactivate(); h.deinit();
        ok(!there("SETTINGS_PAGE_TRY"), "closed at once, in order: no mark");
        h.init(false);                      // the menus end here; the next start
        MenuHook.resetForTest(); h = view(a[0]);
        ok(there("SETTINGS_PAGE_TRY"), "ended while opening: marked");
        plain(h, widgets, "the start after that"); plain(h, widgets, "and again");
        MenuHook.resetForTest(); rm("SETTINGS_PAGE_TRY"); new File(MenuHook.offSwitch).delete();     // wl.sh page on, restart
        h.init(false); ok(MenuHook.pageOf(h) != null, "wl.sh page on: it is back");
        Method f = AbstractViewHandler.class.getDeclaredMethod("fatalError", RuntimeException.class); f.setAccessible(true);
        f.invoke(h, new IllegalStateException("test")); h.activate(); Thread.sleep(800); h.deactivate(); h.deinit();
        ok(there("SETTINGS_PAGE_TRY"), "the view failed: the mark stays");
        plain(h, widgets, "after a failure");
        MenuHook.resetForTest(); new File(MenuHook.offSwitch).delete();
        plain(h, widgets, "after a failure and a restart");
        System.out.println("SettingsCheck: " + n + " checks, " + bad + " failed");
        System.exit(bad == 0 ? 0 : 1);
    }
}
