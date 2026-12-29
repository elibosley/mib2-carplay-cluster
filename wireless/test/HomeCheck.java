package com.pmcp.ui;

import de.vw.mib.view.internal.AbstractViewHandler;
import de.vw.mib.widgets.models.*;
import java.io.File;
import java.lang.reflect.Proxy;
import java.nio.file.*;
import java.util.*;
import de.vw.mib.widgets.controller.DefaultPushButtonController;

/** The home screen of the new look (wireless/look/HomeScreen.java) in the unit's own MENU grid view (SimpleGridMenu, from
 *  viewhandler.zip), built by the unit's own code from widgetfactory.res, with the settings page's stand-ins (SettingsCheck).
 *  Arguments: widgetfactory.res */
public final class HomeCheck {
    static final String P = "/mnt/persist/wlcp/", RG = "/ramdisk/pps/cpnav/rg";
    static int n, bad;
    static Runnable tick, perfTick;

    // ---- the car: stand-ins for its three services, which keep the unit's own listener objects CarFeed gives them
    static final Map<String, Object> listening = new HashMap<>();
    static final List<String> carCalls = new ArrayList<>();
    static void fakeCar() {
        try { de.vw.mib.asl.framework.internal.framework.reflection.util.StartupUtil.initialize(); }      // as the unit at its start
        catch (Exception e) { throw new RuntimeException(e); }
        com.wlcp.look.CarFeed.services = c -> (org.dsi.ifc.base.DSIBase) Proxy.newProxyInstance(ClassLoader.getSystemClassLoader(), new Class<?>[] {c}, (p, m, a) -> {
            String n = c.getSimpleName();
            if (m.getName().equals("hashCode")) return System.identityHashCode(p);
            if (m.getName().equals("equals")) return p == a[0];
            if (m.getName().equals("setNotification") && a != null && a.length == 2) { listening.put(n, a[1]); carCalls.add("set " + n + " " + Arrays.toString((int[]) a[0])); }
            if (m.getName().equals("clearNotification") && a != null && a.length == 2) { listening.remove(n); carCalls.add("clear " + n); }
            return null;
        });
    }
    /** the car sends: 52 km/h in D3, 3200 rpm, 1.85 bar, 150 kW, 320 Nm, 0.3 g sideways and 2 m/s2 forward, 7.5 degrees outside */
    static void drive(boolean bootOpen) {
        org.dsi.ifc.carvehiclestates.DSICarVehicleStatesListener vs = (org.dsi.ifc.carvehiclestates.DSICarVehicleStatesListener) listening.get("DSICarVehicleStates");
        org.dsi.ifc.carvehiclestates.DynamicVehicleInfoHighFrequent hi = new org.dsi.ifc.carvehiclestates.DynamicVehicleInfoHighFrequent();
        hi.vehicleSpeed = new org.dsi.ifc.global.CarBCSpeed(1, 52f, 0);
        hi.engineSpeed = 3200; hi.absChargingAirPressure = 1.85f; hi.currentOutputPower = 150f; hi.currentTorque = 320;
        hi.lateralAcceleration = 0.3f; hi.longitudinalAcceleration = 2.0f; hi.acceleratorPosition = (byte) 64; hi.brakePressure = 0f;
        vs.updateDynamicVehicleInfoHighFrequent(hi, 1);
        org.dsi.ifc.carvehiclestates.DynamicVehicleInfoMidFrequent mid = new org.dsi.ifc.carvehiclestates.DynamicVehicleInfoMidFrequent();
        mid.currentGear = 3; mid.automaticGearShiftTransMode = 4; mid.batteryVoltage = 14.1f;
        vs.updateDynamicVehicleInfoMidFrequent(mid, 1);
        org.dsi.ifc.carkombi.DSICarKombiListener k = (org.dsi.ifc.carkombi.DSICarKombiListener) listening.get("DSICarKombi");
        k.updateBCOutsideTemperature(new org.dsi.ifc.global.CarBCTemperature(1, 7.5f, 0), 1);
        k.updateBCOilTemperatureValue(new org.dsi.ifc.global.CarBCTemperature(1, 96f, 0), 1);
        k.updateBCCoolantTemperature(new org.dsi.ifc.global.CarBCTemperature(1, 90f, 0), 1);
        k.updateBCTotalCurrentRange(new org.dsi.ifc.global.CarBCDistance(1, 420.0, 0), 1);
        org.dsi.ifc.carcomfort.DoorLockingLockStatus d = new org.dsi.ifc.carcomfort.DoorLockingLockStatus();
        d.bootlid = bootOpen ? 1 : 0;
        ((org.dsi.ifc.carcomfort.DSICarComfortListener) listening.get("DSICarComfort")).updateDoorLockingLockStatus(d, 1);
    }
    static String perfTexts(WidgetModel root) {
        StringBuilder b = new StringBuilder();
        for (WidgetModel w : named(root, "WLCP_PERF_TEXT")) if (w.is_visible()) b.append(((AbstractTextModel) w).get_text()).append('|');
        return b.toString();
    }
    /** The car strip and the performance panel in view v, just activated: the car asked, the strip from its values, a finger
     *  on the strip opens the panel, its numbers, a finger on the panel closes it, an open boot. shot: the desk shots' name. */
    static void carParts(WidgetModel v, String r, String shot) throws Exception {
        ok(com.wlcp.look.CarFeed.running() && carCalls.contains("set DSICarVehicleStates [14, 15]") && carCalls.contains("set DSICarKombi [8, 63, 64, 65, 69]")
            && carCalls.contains("set DSICarComfort [7]"), r + "shown: the car asked for its values, with the unit's listener objects: " + carCalls);
        ok(texts(v).endsWith("|Car|"), r + "nothing from the car yet: the strip says Car: " + texts(v));
        drive(false); tick.run();
        boolean wide = shot.contains("carousel");
        ok(texts(v).endsWith(wide ? "Nothing playing|52 km/h|D3|420 km|Oil 96\u00b0C|Coolant 90\u00b0C|8\u00b0C|" : "Nothing playing|52 km/h|D3|420 km|8\u00b0C|"),
            r + "the strip: speed, gear, range" + (wide ? ", oil, coolant" : "") + "; the outside temperature only in the top bar: " + texts(v));
        // the top bar's indicators, from the factory's status line values in the HMI's datapool
        final java.util.Map<Integer, Object> status = new java.util.HashMap<>();
        status.put(210012, true); status.put(210018, 2); status.put(5110002, true); status.put(1097, true); status.put(1087, 3);
        com.wlcp.look.Live.pool = java.lang.reflect.Proxy.newProxyInstance(HomeCheck.class.getClassLoader(), new Class<?>[] {de.vw.mib.datapool.ASLDatapool.class},
            (self, m, args) -> { Object x = status.get(args[0]); return x == null ? args[1] : x; });
        tick.run();
        ok(texts(v).endsWith("|8\u00b0C|BT|Wi-Fi 2|"), r + "the top bar: Bluetooth and the hotspot's two clients: " + texts(v));
        com.wlcp.look.DeskShot.take(v, shot + "-status");
        status.put(210012, false); status.put(5110002, false);
        tick.run();
        ok(texts(v).endsWith("|8\u00b0C|"), r + "hotspot off, no Bluetooth: nothing beside the temperature: " + texts(v));
        com.wlcp.look.Live.pool = null;
        tick.run();
        WidgetModel strip = find(v, "WLCP_HOME_STRIP"), perf = find(v, "WLCP_PERF");
        ok(strip != null && perf != null && strip.is_visible() && !perf.is_visible() && strip.getAbsY() == com.wlcp.look.Home.STRIP_Y
            && strip.get_width() == (wide ? 768 : com.wlcp.look.Home.LEFT_W), r + "the strip's button, " + (wide ? "margin to margin" : "the left column's width") + "; the panel hidden");
        com.wlcp.look.DeskShot.take(v, shot + "-strip");
        ok(com.wlcp.look.DeskTouch.tap(strip) && perf.is_visible(), r + "a finger on the strip: the performance panel");
        ok(perfTick != null, r + "the panel's own timer");
        perfTick.run();
        String pt = perfTexts(v);
        for (String want : new String[] {"1.85 bar", "150 kW", "320 Nm", "max 1.85 bar", "3200", "D3", "0.36 g", "64 %", "96\u00b0C", "90\u00b0C", "8\u00b0C", "14.1 V", "rpm  -  52 km/h"})
            ok(pt.contains("|" + want + "|"), r + "the panel shows " + want + ": " + pt);
        for (WidgetModel w : named(v, "WLCP_PERF_TEXT")) if (w.is_visible())
            ok(w.getAbsX() >= 16 && w.getAbsX() + w.get_width() <= 784 && w.getAbsY() >= 76 && w.getAbsY() + w.get_height() <= 470, r + "panel text on the screen: " + ((AbstractTextModel) w).get_text() + " " + w.getAbsX() + "," + w.getAbsY() + " " + w.get_width() + "x" + w.get_height());
        com.wlcp.look.DeskShot.take(v, shot + "-perf");
        ok(com.wlcp.look.DeskTouch.tap(v, 400, 300) && !perf.is_visible(), r + "a finger on the panel: closed");
        drive(true); tick.run();
        ok(texts(v).endsWith("Nothing playing|Boot open|8\u00b0C|"), r + "the boot open: the strip says so: " + texts(v));
        drive(false); tick.run();
    }
    static final List<Integer> sent = new ArrayList<>();

    static void ok(boolean c, String what) { n++; if (!c) { bad++; System.out.println("FAIL " + what); } }

    static List<WidgetModel> named(WidgetModel root, String name) {
        List<WidgetModel> l = new ArrayList<>(); for (WidgetModel w : SettingsCheck.all(root)) if (name.equals(w.get_name())) l.add(w); return l;
    }
    /** what the view looks like: every widget's name, place, size and visibility, in order */
    static String shape(WidgetModel root) {
        StringBuilder b = new StringBuilder();
        for (WidgetModel w : SettingsCheck.all(root)) b.append(w.get_name()).append(' ').append(w.get_x()).append(',').append(w.get_y()).append(' ')
            .append(w.get_width()).append('x').append(w.get_height()).append(w.is_visible() ? "" : " hidden").append('\n');
        if (root instanceof ViewModel && !named(root, "WidgetList").isEmpty()) { WidgetListModel l = (WidgetListModel) named(root, "WidgetList").get(0); b.append(l.get_spacingHorizontal()).append(' ').append(l.get_itemExtent()); }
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

    /** CarPlay for the look (com.wlcp.look.CarPlay.name): connected or not, and what it was asked */
    public static final class FakeCarPlay {
        static boolean on;
        static final List<String> did = new ArrayList<>();
        public static boolean connected() { return on; }
        public static boolean open(int ui) { did.add("open" + ui); return on; }
        public static boolean press(int button) { did.add("press" + button); return on; }
    }
    static void carPlay(String name) throws Exception {
        java.lang.reflect.Field f = Class.forName("com.wlcp.look.CarPlay").getDeclaredField("name"); f.setAccessible(true); f.set(null, name);
    }
    static void tap(WidgetModel b) { DefaultPushButtonController c = (DefaultPushButtonController) b.getController(); c.fire_press(); c.fire_release(); }

    static WidgetModel find(WidgetModel root, String name) { List<WidgetModel> l = named(root, name); return l.isEmpty() ? null : l.get(0); }
    static int event(WidgetModel button) { WidgetModel item = button == null ? null : button.getParent(); return item == null || item.getController() == null ? 0 : item.getController().getOutEventMapping("buttonReleased"); }

    /** The themes (theme= in the settings file): their colours, and their fonts once every skin has them. */
    static void themes(String res) throws Exception {
        Path skins = Files.createTempDirectory("skins3");
        com.wlcp.look.Icons.root = skins.toString();
        for (String k : new String[] {"skin1", "skin2"}) {
            Files.createDirectories(skins.resolve(k + "/Fonts"));
            for (File f : new File("/fonts").listFiles()) if (f.getName().startsWith("wlcp-")) Files.copy(f.toPath(), skins.resolve(k + "/Fonts/" + f.getName()));
        }
        com.wlcp.look.Icons.forget();
        style("home");
        route("state:n:1\nman_type:n:2\nangle:n:90\ndist_next:n:340\ndist_dest:n:12400\ntime_dest:n:1080\nroad::N7\nnext_road::Main Street\n");
        String[][] want = {{"night", null, "wlcp-icons.ttf"}, {"sakura", "wlcp-fredoka.ttf", "wlcp-icons-fill.ttf"}, {"neon", "wlcp-orbitron.ttf", "wlcp-icons.ttf"},
            {"daylight", null, "wlcp-icons.ttf"}, {"racing", null, "wlcp-icons.ttf"}};
        int night = 0;
        for (String[] w : want) {
            for (String layout : new String[] {"sport", "classic"}) {
                String r = "theme " + w[0] + ", " + layout + ": ";
                Files.write(Paths.get(P + "settings"), ("v=1\nseq=3\nhome_gauges=" + layout + "\ntheme=" + w[0] + "\n").getBytes("UTF-8"));
                com.wlcp.look.Look.reset();
                AbstractViewHandler h = SettingsCheck.view(res, "Fd");
                h.init(false);
                WidgetModel v = h.getView();
                h.activate();
                drive(false); tick.run();
                ok(com.wlcp.look.Look.theme().equals(w[0]), r + "the theme in use: " + com.wlcp.look.Look.theme());
                if (w[0].equals("night")) night = com.wlcp.look.Look.BACKGROUND;
                else ok(com.wlcp.look.Look.BACKGROUND != night, r + "its own background");
                boolean font = true, icons = true;
                for (WidgetModel t : named(v, "WLCP_HOME_TEXT")) if (t.is_visible()) font &= w[1] == null ? !((AbstractTextModel) t).get_font().getName().startsWith("wlcp-") : w[1].equals(((AbstractTextModel) t).get_font().getName());
                List<WidgetModel> glyphs = named(v, "WLCP_HOME_GLYPH");
                for (WidgetModel g : glyphs) icons &= w[2].equals(((AbstractTextModel) g).get_font().getName());
                ok(font, r + "the text in " + (w[1] == null ? "the factory's font" : w[1]));
                ok(glyphs.size() == 6 && icons, r + "the icons from " + w[2]);
                com.wlcp.look.DeskShot.take(v, "theme-" + w[0] + "-" + layout);
                h.deactivate(); h.deinit();
            }
        }
        // a theme whose font a skin lacks: the factory's font, the outline icons
        Files.delete(skins.resolve("skin2/Fonts/wlcp-fredoka.ttf"));
        Files.delete(skins.resolve("skin2/Fonts/wlcp-icons-fill.ttf"));
        com.wlcp.look.Icons.forget();
        Files.write(Paths.get(P + "settings"), "v=1\nseq=3\ntheme=sakura\n".getBytes("UTF-8"));
        com.wlcp.look.Look.reset();
        AbstractViewHandler h = SettingsCheck.view(res, "Fd");
        h.init(false); h.activate(); tick.run();
        boolean factory = true;
        for (WidgetModel t : named(h.getView(), "WLCP_HOME_TEXT")) if (t.is_visible()) factory &= !((AbstractTextModel) t).get_font().getName().startsWith("wlcp-");
        for (WidgetModel g : named(h.getView(), "WLCP_HOME_GLYPH")) factory &= "wlcp-icons.ttf".equals(((AbstractTextModel) g).get_font().getName());
        ok(factory && com.wlcp.look.Look.theme().equals("sakura"), "theme sakura without its fonts in every skin: its colours, the factory's font, the outline icons");
        h.deactivate(); h.deinit();
        new File(P + "settings").delete();
        com.wlcp.look.Look.reset(); com.wlcp.look.Look.theme();
        style(null);
    }

    /** The Home layouts (home_gauges= in the settings file): in the carousel each its own; in the grid STRIP is CLASSIC and
     *  SPORT is DIALS. In each: what the gauges say, where the tiles are, a finger on the gauges opens the panel. */
    static void layouts(String res) throws Exception {
        Path skins = Files.createTempDirectory("skins2");
        com.wlcp.look.Icons.root = skins.toString();
        for (String k : new String[] {"skin1", "skin2"}) {
            Files.createDirectories(skins.resolve(k + "/Fonts"));
            Files.copy(Paths.get("/fonts/wlcp-icons.ttf"), skins.resolve(k + "/Fonts/wlcp-icons.ttf"));
        }
        com.wlcp.look.Icons.forget();
        style("home");
        route("state:n:1\nman_type:n:2\nangle:n:90\ndist_next:n:340\ndist_dest:n:12400\ntime_dest:n:1080\nroad::N7\nnext_road::Main Street\n");
        for (String layout : new String[] {"strip", "dials", "sport", "nonsense"}) {
            Files.write(Paths.get(P + "settings"), ("v=1\nseq=3\nhome_gauges=" + layout + "\n").getBytes("UTF-8"));
            for (String form : new String[] {"Fd", "Sgm"}) {
                boolean wide = form.equals("Fd");
                String r = "layout " + layout + (wide ? ", carousel: " : ", grid: ");
                AbstractViewHandler h = SettingsCheck.view(res, form);
                h.init(false);
                WidgetModel v = h.getView();
                h.activate();
                com.wlcp.look.CarFeed.CAR.clear();
                drive(false); tick.run();
                String t = texts(v);
                String shown = layout.equals("nonsense") || !wide && layout.equals("strip") ? "classic" : !wide && layout.equals("sport") ? "dials" : layout;
                WidgetModel gauges = find(v, "WLCP_HOME_GAUGES");
                ok((gauges != null) == (shown.equals("dials") || shown.equals("sport")), r + "shown as " + shown + ": a button over the gauges or none");
                if (shown.equals("strip")) {
                    ok(t.endsWith("Nothing playing|52 km/h|D3|BOOST  bar|0.85|POWER  kW|150|TORQUE  Nm|320|REVS|3200|8\u00b0C|"), r + "speed, gear and four gauges: " + t);
                } else if (shown.equals("dials")) {
                    ok(t.contains("|Main Street|52 km/h|D3|") && !t.contains("Nothing playing") && t.endsWith("|0.85|bar boost|150|kW|8\u00b0C|"), r + "two dials in place of Now Playing: " + t);
                    ok(gauges.getAbsX() == 16 && gauges.getAbsY() == com.wlcp.look.Home.MEDIA_Y, r + "the dials' button on Now Playing's card");
                    if (wide) {
                        boolean none = true;
                        for (WidgetModel w : named(v, "WLCP_HOME_CARD_BUTTON")) if (w.getAbsY() == com.wlcp.look.Home.MEDIA_Y) none &= !w.is_visible();
                        for (WidgetModel w : named(v, "WLCP_HOME_CONTROL")) none &= !w.is_visible();
                        ok(none, r + "no Now Playing button and no controls under the dials");
                    }
                } else if (shown.equals("sport")) {
                    ok(t.endsWith("Nothing playing|150 kW|420 km|Oil 96\u00b0C|Coolant 90\u00b0C|14.1 V|PERFORMANCE|Tap for more|0.85|bar boost|52|km/h   D3|3200|rpm|8\u00b0C|"), r + "the strip and three dials (boost, speed, revs): " + t);
                    List<WidgetModel> tiles = named(v, "WLCP_HOME_TILE");
                    boolean row = tiles.size() == 6;
                    for (int i = 0; i < tiles.size(); i++) row &= tiles.get(i).getAbsY() == 76 && tiles.get(i).getAbsX() == 306 + i * 82 && tiles.get(i).get_width() == 68;
                    ok(row && named(v, "WLCP_HOME_GLYPH").size() == 6 && named(v, "WLCP_HOME_NAME").isEmpty(), r + "six small tiles in one row, icons only");
                    ok(gauges.getAbsX() == 306 && gauges.getAbsY() == 158 && gauges.getAbsY() + gauges.get_height() == 390, r + "the gauge card under the tiles, down to Now Playing's bottom");
                } else {
                    ok(t.contains("|52 km/h|D3|420 km|") && !t.contains("420 km|8\u00b0C|Oil"), r + "the classic strip, the temperature only in the top bar: " + t);
                }
                for (WidgetModel w : named(v, "WLCP_HOME_TEXT")) if (w.is_visible())
                    ok(w.getAbsX() >= 16 && w.getAbsX() + w.get_width() <= 784 && (w.getAbsY() >= 76 || w.getAbsY() + w.get_height() <= 76) && w.getAbsY() >= 0 && w.getAbsY() + w.get_height() <= 464, r + "text on the screen (cards, or the top bar above them): " + ((AbstractTextModel) w).get_text());
                if (gauges != null) {
                    WidgetModel perf = find(v, "WLCP_PERF");
                    ok(com.wlcp.look.DeskTouch.tap(gauges) && perf.is_visible(), r + "a finger on the gauges: the performance panel");
                    com.wlcp.look.DeskTouch.tap(v, 400, 300);
                }
                if (!layout.equals("nonsense")) com.wlcp.look.DeskShot.take(v, "home-" + layout + (wide ? "-carousel" : "-grid"));
                h.deactivate(); h.deinit();
                ok(named(v, "WLCP_HOME").isEmpty() && named(v, "WLCP_HOME_GAUGES").isEmpty(), r + "closed: ours gone");
            }
        }
        new File(P + "settings").delete();
        com.wlcp.look.CarFeed.CAR.clear();
        style(null);
    }

    /** The carousel form of the MENU screen (Fd): buttons of ours that send the factory's events. */
    static void flow(String res) throws Exception {
        AbstractViewHandler h = SettingsCheck.view(res, "Fd");
        style(null);
        h.init(false); h.activate();
        ok("FLOWLISTMENU_DESKTOP".equals(h.getView().get_name()), "the unit's carousel view: " + h.getView().get_name());
        com.wlcp.look.DeskShot.take(h.getView(), "home-factory-carousel");
        String[] buttons = {"ButtonSmartPhoneIntegration", "ButtonTuner", "ButtonPhone", "ButtonCar", "ButtonSetup", null, "ButtonNav", "ButtonMedia"};
        int[] events = new int[buttons.length];
        for (int i = 0; i < buttons.length; i++) events[i] = buttons[i] == null ? 0 : event(find(h.getView(), buttons[i]));
        ok(events[0] == 1234002327 && events[1] == 1234002332 && events[6] == 1234002322 && events[7] == 1234002321, "carousel: each factory item has its event: " + Arrays.toString(events));
        h.deactivate(); h.deinit(); String closed = shape(h.getView());
        ok(named(h.getView(), "WLCP_HOME").isEmpty(), "carousel, no style: the factory's view");

        style("home");
        Path skins = Files.createTempDirectory("skins");
        com.wlcp.look.Icons.root = skins.toString();
        for (int round = 1; round <= 2; round++) {
            String r = "carousel round " + round + ": ";
            // round 1: our icon font in every skin (installed by wl.sh), round 2: in one skin only, so the factory's pictures
            for (String k : new String[] {"skin0", "skin1", "skin2"}) Files.createDirectories(skins.resolve(k + "/Fonts"));
            for (String k : round == 1 ? new String[] {"skin0", "skin1", "skin2"} : new String[] {"skin0"})
                Files.copy(Paths.get("/fonts/wlcp-icons.ttf"), skins.resolve(k + "/Fonts/wlcp-icons.ttf"), StandardCopyOption.REPLACE_EXISTING);
            if (round == 2) Files.deleteIfExists(skins.resolve("skin1/Fonts/wlcp-icons.ttf"));
            if (round == 2) Files.deleteIfExists(skins.resolve("skin2/Fonts/wlcp-icons.ttf"));
            com.wlcp.look.Icons.forget();
            route("state:n:1\nman_type:n:2\nangle:n:90\ndist_next:n:340\ndist_dest:n:12400\ntime_dest:n:1080\nroad::N7\nnext_road::Main Street\n");
            h.init(false);
            WidgetModel v = h.getView();
            WidgetModel home = find(v, "WLCP_HOME"), carousel = find(v, "TransformContainer");
            ok(home != null && home.getParent() == v && home.is_visible() && !carousel.is_visible(), r + "ours in the view, the carousel hidden");
            List<WidgetModel> tiles = named(v, "WLCP_HOME_TILE"), cards = named(v, "WLCP_HOME_CARD_BUTTON");
            ok(tiles.size() == 6 && cards.size() == 2, r + "six tiles and two card buttons: " + tiles.size() + " " + cards.size());
            List<WidgetModel> glyphs = named(v, "WLCP_HOME_GLYPH"), pictures = named(v, "WLCP_HOME_ICON");
            StringBuilder g = new StringBuilder(); boolean font = true;
            for (WidgetModel w : glyphs) { g.append(Integer.toHexString(((AbstractTextModel) w).get_text().charAt(0))).append(' '); font &= "wlcp-icons.ttf".equals(((AbstractTextModel) w).get_font().getName()); }
            if (round == 1) ok(glyphs.size() == 6 && pictures.isEmpty() && font && g.toString().equals("e1e0 e77e e3b8 e112 e270 e464 "), r + "our font in every skin: six icons in it, no factory pictures: " + g);
            else ok(glyphs.isEmpty() && pictures.size() == 6, r + "our font not in every skin: the factory's pictures: " + pictures.size());
            h.activate();
            ok(!carousel.is_visible() && home.is_visible(), r + "opened: still ours");
            if (round == 1) com.wlcp.look.DeskShot.take(v, "home-new-carousel-turn");
            List<WidgetModel> ours = new ArrayList<>(tiles); ours.addAll(cards);
            for (int i = 0; i < ours.size(); i++) {
                WidgetModel b = ours.get(i);
                int[] t = i < 6 ? new int[] {306 + (i % 3) * 164, 76 + (i / 3) * 164} : new int[] {16, i == 6 ? 76 : 240};
                ok(b.getAbsX() == t[0] && b.getAbsY() == t[1], r + "button " + i + " at its place: " + b.getAbsX() + "," + b.getAbsY());
                if (i == 5) continue;
                ok(b.is_visible(), r + "button " + i + " shown: the car has " + buttons[i]);
                sent.clear();
                DefaultPushButtonController c = (DefaultPushButtonController) b.getController();
                c.fire_press(); c.fire_release();
                ok(sent.equals(Collections.singletonList(events[i])), r + "pressed: the car gets the factory's " + buttons[i] + " event: " + sent);
            }
            ok(texts(v).equals("NEXT TURN|12 km  -  18 min|350 m|Main Street|Nothing playing|Car|"), r + "the live cards: " + texts(v));
            if (round == 1) { carParts(v, r, "home-new-carousel"); com.wlcp.look.CarFeed.CAR.clear(); tick.run(); }
            // CarPlay: the add-on's own class is there but no phone; then a stand-in phone
            List<WidgetModel> controls = named(v, "WLCP_HOME_CONTROL");
            boolean hidden = controls.size() == 3; for (WidgetModel w : controls) hidden &= !w.is_visible();
            ok(hidden && cards.get(1).get_height() == 88, r + "no phone: three controls, hidden; the media card's button over its top part");
            carPlay("com.pmcp.ui.HomeCheck$FakeCarPlay"); FakeCarPlay.on = true; FakeCarPlay.did.clear();
            tick.run();
            boolean shown = true; for (WidgetModel w : controls) shown &= w.is_visible();
            ok(shown, r + "a phone: the controls show at the next second");
            if (round == 1) com.wlcp.look.DeskShot.take(v, "home-new-carousel-carplay");
            sent.clear();
            // a finger: the unit's touch events into the view, which finds the card and the controls itself
            boolean took = com.wlcp.look.DeskTouch.tap(cards.get(0)) & com.wlcp.look.DeskTouch.tap(cards.get(1));
            for (WidgetModel w : controls) took &= com.wlcp.look.DeskTouch.tap(w);
            ok(took, r + "a finger on the cards and the controls: the view takes every touch");
            ok(FakeCarPlay.did.equals(Arrays.asList("open3", "open5", "press10", "press15", "press9")) && sent.isEmpty(),
                r + "a phone: Maps and Now Playing open CarPlay's apps, the controls go to the phone, nothing to the car: " + FakeCarPlay.did + " " + sent);
            {   // CarPlay over Home (the view stays, not active): our background must not cover the phone's picture
                com.wlcp.look.BackdropUI ui = (com.wlcp.look.BackdropUI) ((de.vw.mib.widgets.Container) home).getUI();
                ok(ui.gate != null && ui.gate.paint(), r + "active: Home paints");
                h.deactivate();
                ok(!ui.gate.paint(), r + "not active with CarPlay connected: Home does not paint over CarPlay");
                FakeCarPlay.on = false; ok(ui.gate.paint(), r + "not active, no phone: as before"); FakeCarPlay.on = true;
                h.activate();
                ok(ui.gate.paint(), r + "active again: Home paints");
            }
            FakeCarPlay.on = false; FakeCarPlay.did.clear(); sent.clear();
            tap(cards.get(0));
            ok(FakeCarPlay.did.equals(Arrays.asList("open3")) && sent.equals(Collections.singletonList(events[6])), r + "CarPlay gone: Maps is the car's navigation again: " + sent);
            tick.run();
            hidden = true; for (WidgetModel w : controls) hidden &= !w.is_visible();
            ok(hidden, r + "CarPlay gone: the controls hide");
            carPlay("com.wlcp.hmi.CarPlayApps");
            List<String> names = new ArrayList<>(); for (WidgetModel w : named(v, "WLCP_HOME_NAME")) names.add(((AbstractTextModel) w).get_text());
            ok(names.equals(Arrays.asList("CarPlay", "Radio", "Phone", "Car", "Settings", "All apps")), r + "tile names: " + names);
            sent.clear();
            DefaultPushButtonController all = (DefaultPushButtonController) tiles.get(5).getController();
            all.fire_press(); all.fire_release();
            ok(sent.isEmpty() && carousel.is_visible() && !home.is_visible(), r + "All apps: the factory's carousel, nothing sent to the car");
            tick.run();
            ok(carousel.is_visible() && !home.is_visible(), r + "... and it stays");
            h.deactivate(); h.activate();
            ok(!carousel.is_visible() && home.is_visible(), r + "opened again: ours again");
            h.deactivate(); h.deinit();
            String now = shape(v);
            ok(now.equals(closed), r + "closed: as the factory's closed view" + (now.equals(closed) ? "" : diff(closed, now)));
            ok(!new File(P + "HOME_TRY").exists(), r + "closed in order: the mark is gone");
        }
        style(null);
    }

    public static void main(String[] a) throws Exception {
        for (String d : new String[] {P, "/ramdisk/wlcp", "/mnt/ota/wlcp/logs"}) new File(d).mkdirs();
        new File(P + "HOME_TRY").delete(); new File(RG).delete();
        com.wlcp.look.Live.slowEvery = 0;   // every tick reads everything here: the checks change the route between ticks
        // the HMI's timers: the one the home screen asks for is kept, and run by hand below
        de.vw.mib.widgets.internal.ServiceManager.timerManager = (de.vw.mib.timer.TimerManager) Proxy.newProxyInstance(ClassLoader.getSystemClassLoader(),
            new Class<?>[] {de.vw.mib.timer.TimerManager.class}, (p, m, args) -> {
                if (m.getName().equals("createTimer") && args.length == 5) { if ("wlcp-perf".equals(args[0])) perfTick = (Runnable) args[3]; else tick = (Runnable) args[3]; }
                return m.getReturnType().isInterface() ? SettingsCheck.stub(m.getReturnType()) : SettingsCheck.none(m.getReturnType());
            });
        de.vw.mib.widgets.internal.ServiceManager.eventDispatcher = (de.vw.mib.event.dispatcher.ViewEventDispatcher) Proxy.newProxyInstance(ClassLoader.getSystemClassLoader(),
            new Class<?>[] {de.vw.mib.event.dispatcher.ViewEventDispatcher.class}, (p, m, args) -> {
                if (m.getName().startsWith("createAndSubmit")) sent.add((Integer) args[0]);
                return SettingsCheck.none(m.getReturnType());
            });
        SettingsCheck.widgetServices();
        fakeCar();
        AbstractViewHandler h = SettingsCheck.view(a[0], "Sgm");
        style(null);
        h.init(false);
        ok("SimpleGridMenu".equals(h.getView().get_name()), "the unit's grid view: " + h.getView().get_name());
        String factory = shape(h.getView()); h.activate(); com.wlcp.look.DeskShot.take(h.getView(), "home-factory-grid"); h.deactivate(); h.deinit(); String closed = shape(h.getView());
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
            if (round == 1) com.wlcp.look.DeskShot.take(v, "home-new-grid-turn");
            String t = texts(v);
            ok(t.equals("NEXT TURN|12 km  -  18 min|350 m|Main Street|Nothing playing|Car|"), r + "the turn and nothing playing: " + t);
            for (WidgetModel w : named(v, "WLCP_HOME_TEXT")) if (w.is_visible()) {
                ok(w.getAbsX() >= 16 && w.getAbsX() + w.get_width() <= 290 && w.getAbsY() >= 76 && w.getAbsY() + w.get_height() <= 464, r + "text inside the left cards: " + ((AbstractTextModel) w).get_text() + " " + w.getAbsX() + "," + w.getAbsY() + " " + w.get_width() + "x" + w.get_height());
                ok(((AbstractTextModel) w).get_font().getName().equals("VWThesis_MIB_Regular.ttf"), r + "in the factory's font");
            }
            ok(tick != null, r + "a timer for the live data");
            if (round == 1) { carParts(v, r, "home-new-grid"); com.wlcp.look.CarFeed.CAR.clear(); tick.run(); }
            route("state:n:1\nman_type:n:1\nangle:n:-90\ndist_next:n:80\ndist_dest:n:900\ntime_dest:n:100\nroad::Quay\n");
            tick.run();
            ok(texts(v).equals("NEXT TURN|900 m  -  2 min|80 m|Quay|Nothing playing|Car|"), r + "the next second: the new turn: " + texts(v));
            new File(RG).delete();
            tick.run();
            ok(texts(v).equals("MAPS|Start a route on the phone|Nothing playing|Car|"), r + "route gone: " + texts(v));
            carCalls.clear();
            h.deactivate(); tick.run();
            ok(!com.wlcp.look.CarFeed.running() && carCalls.containsAll(Arrays.asList("clear DSICarVehicleStates", "clear DSICarKombi", "clear DSICarComfort")),
                r + "off the screen: every attribute given back to the car: " + carCalls);
            h.deinit();
            String now = shape(v);
            ok(now.equals(closed), r + "closed: as the factory's closed view" + (now.equals(closed) ? "" : diff(closed, now)));
            ok(!new File(P + "HOME_TRY").exists(), r + "closed in order: the mark is gone");
        }
        style(null);
        h.init(false); ok(shape(h.getView()).equals(factory), "style off again: the factory's view"); h.deinit();
        flow(a[0]);
        layouts(a[0]);
        themes(a[0]);
        System.out.println("HomeCheck: " + n + " checks, " + bad + " failed");
        System.exit(bad == 0 ? 0 : 1);
    }
}
