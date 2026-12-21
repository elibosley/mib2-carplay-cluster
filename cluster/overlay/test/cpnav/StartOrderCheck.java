package cpnav;

import de.vw.mib.asl.framework.api.startupv7r.ASLStartupv7rFactory;
import de.vw.mib.asl.framework.internal.startupv7r.StartupServices;
import de.vw.mib.asl.framework.internal.startupv7r.StartupVariantDefinitionBuilder;
import de.vw.mib.asl.framework.internal.startupv7r.model.AbstractWorkUnit;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * FastStart on the unit's own start-up list: the unit's builder (with our call in it) reads
 * configurationmanager.res, and the parts are walked the way the unit's controllers do it, each
 * after its condition. Argument: configurationmanager.res.
 */
public final class StartOrderCheck {
    private static final File STATE = new File("/mnt/ota/cpnav/fast_start");
    private static String[] names;
    private static int[] list;
    private static int[] last;

    /** An object swapper file: a count, then objects of a type (0 text, 1 texts, 5 ints), little endian. */
    private static void read(String path) throws Exception {
        ByteBuffer b = ByteBuffer.wrap(Files.readAllBytes(new File(path).toPath())).order(ByteOrder.LITTLE_ENDIAN);
        int count = b.getInt();
        for (int i = 0; i < count && i <= 5; i++) {
            int type = b.getInt();
            int n = b.getInt();
            if (type == 1) {
                String[] s = new String[n];
                for (int k = 0; k < n; k++) {
                    boolean text = b.getInt() == 0;
                    int length = b.getInt();
                    if (text) {
                        byte[] c = new byte[2 * length];
                        b.get(c);
                        s[k] = new String(c, StandardCharsets.UTF_16LE);
                    }
                }
                if (i == 1) {
                    names = s;
                }
            } else if (type == 5) {
                int[] v = new int[n];
                for (int k = 0; k < n; k++) {
                    v[k] = b.getInt();
                }
                if (i == 4) {
                    list = v;
                } else if (i == 5) {
                    last = v;
                }
            } else if (type != 9) {
                b.position(b.position() + n * (type == 0 || type == 3 || type == 4 ? 2 : type == 2 ? 1 : type == 7 ? 4 : 8));
            }
        }
    }

    private static StartupVariantDefinitionBuilder builder() {
        Map config = new HashMap();
        config.put("getWorkUnitName", new InvocationHandler() {
            public Object invoke(Object self, Method m, Object[] args) {
                return names[((Integer) args[0]).intValue() - 1];
            }
        });
        config.put("getLumMappings", last);
        Map services = new HashMap();
        Method[] all = StartupServices.class.getMethods();
        for (int i = 0; i < all.length; i++) {
            if (all[i].getReturnType().isInterface()) {
                services.put(all[i].getName(), ClusterCheck.fake(all[i].getReturnType(),
                        all[i].getName().equals("getConfigurationManagerDiag") ? config : null));
            }
        }
        return new StartupVariantDefinitionBuilder((StartupServices) ClusterCheck.fake(StartupServices.class, services));
    }

    /** One start of the HMI: the state file before it, the order of the parts, the state file after it. */
    private static String start(String state) throws Exception {
        set(state);
        Field level = FastStart.class.getDeclaredField("level");
        level.setAccessible(true);
        level.setInt(null, 0);
        done(false);
        AbstractWorkUnit[] u = builder().buildStartupDefinitionFromStream((int[]) list.clone());
        return walk(u);
    }

    private static String walk(AbstractWorkUnit[] u) {
        List order = new ArrayList();
        int steps = 0;
        for (AbstractWorkUnit w = u[0]; w != null && steps++ < 200; w = w.getNextWorkUnitInStandardOrder()) {
            ClusterCheck.check(!order.contains(w), "part started before its turn: " + w.getContextNameForDebugPurposes());
            run(w, order, 0);
        }
        ClusterCheck.check(order.size() == u.length, "every part once: " + order.size() + " of " + u.length);
        StringBuffer b = new StringBuffer();
        for (int i = 0; i < order.size(); i++) {
            for (int k = 0; k < u.length; k++) {
                if (u[k] == order.get(i)) {
                    b.append(k + 1).append(' ');
                }
            }
        }
        return b.toString();
    }

    private static void run(AbstractWorkUnit w, List order, int depth) {
        if (order.contains(w) || depth > 80) {
            return;
        }
        AbstractWorkUnit before = w.getNecessaryPreconditionWorkUnit();
        if (before != null && before != w) {
            run(before, order, depth + 1);
        }
        order.add(w);
    }

    private static void set(String state) throws Exception {
        STATE.delete();
        if (state != null) {
            Files.write(STATE.toPath(), (state + "\n").getBytes("US-ASCII"));
        }
    }

    private static String state() throws Exception {
        return STATE.exists() ? new String(Files.readAllBytes(STATE.toPath()), "US-ASCII").trim() : "none";
    }

    /** The unit's own "start-up is over" flag. */
    private static void done(boolean over) throws Exception {
        Field f = Class.forName("de.vw.mib.asl.framework.internal.startupv7r.StartupServiceManager").getDeclaredField("startupDone");
        f.setAccessible(true);
        f.setBoolean(null, over);
    }

    private static String range(int from, int to) {
        StringBuffer b = new StringBuffer();
        for (int i = from; i <= to; i++) {
            b.append(i).append(' ');
        }
        return b.toString();
    }

    public static void main(String[] args) throws Exception {
        read(args[0]);
        STATE.getParentFile().mkdirs();
        // the parts ask for these when they are made
        Field[] f = ASLStartupv7rFactory.class.getDeclaredFields();
        for (int i = 0; i < f.length; i++) {
            if (f[i].getType().isInterface()) {
                f[i].setAccessible(true);
                f[i].set(null, ClusterCheck.fake(f[i].getType(), null));
            }
        }
        String stock = range(1, 76);
        String one = range(1, 37) + "47 " + range(38, 46) + range(48, 76);
        String two = range(1, 21) + range(23, 37) + "47 " + range(38, 46) + "22 " + range(48, 76);
        String[] none = {null, "", "off", "tried 1 0", "finished 1 0", "gaveup 1 3", "refused 1 0", "on", "on 1", "on 3 0",
            "try x 0", "try 0 0", "nonsense", "\u0000\u0000\u0000"};
        for (int i = 0; i < none.length; i++) {
            ClusterCheck.eq(stock, start(none[i]), "the factory's order with <" + none[i] + ">");
            ClusterCheck.eq(none[i] == null ? "none" : none[i].trim(), state(), "file left alone");
        }

        // a trial: once, and it says whether the start got to the end
        ClusterCheck.eq(one, start("try 1 0"), "level 1");
        ClusterCheck.eq("tried 1 0", state(), "written before the start");
        FastStart.tick();
        ClusterCheck.eq("tried 1 0", state(), "the start is still going");
        done(true);
        FastStart.tick();
        ClusterCheck.eq("finished 1 0", state(), "the start is over");
        FastStart.tick();
        ClusterCheck.eq("finished 1 0", state(), "written once");
        ClusterCheck.eq(two, start("try 2 0"), "level 2");
        ClusterCheck.eq("tried 2 0", state(), "level 2 is kept");

        // on: every start, until three in a row do not finish
        ClusterCheck.eq(two, start("on 2 0"), "on");
        ClusterCheck.eq("on 2 1", state(), "counted");
        done(true);
        FastStart.tick();
        ClusterCheck.eq("on 2 0", state(), "finished: the count is back to 0");
        ClusterCheck.eq(one, start("on 1 2"), "the third in a row");
        ClusterCheck.eq("on 1 3", state(), "counted");
        ClusterCheck.eq(stock, start("on 1 3"), "after three");
        ClusterCheck.eq("gaveup 1 3", state(), "it gives up");

        // no place to write: nothing is moved
        STATE.delete();
        STATE.mkdir();
        AbstractWorkUnit[] u = builder().buildStartupDefinitionFromStream((int[]) list.clone());
        ClusterCheck.eq(stock, walk(u), "the file cannot be read");
        STATE.delete();

        // lists that are not MU1427's: every relevant name and link, and the length
        int[] at = {21, 22, 23, 37, 38, 46, 47, 48};
        for (int i = 0; i < at.length; i++) {
            String was = names[at[i] - 1];
            names[at[i] - 1] = was + "X";
            ClusterCheck.eq(stock, start("on 2 0"), "another name for part " + at[i]);
            ClusterCheck.eq("refused 2 0", state(), "refused");
            names[at[i] - 1] = was;
        }
        set(null);
        u = builder().buildStartupDefinitionFromStream((int[]) list.clone());
        ClusterCheck.check(FastStart.stock(u), "the factory's list");
        ClusterCheck.check(!FastStart.stock(null) && !FastStart.stock(new AbstractWorkUnit[76]), "no list");
        AbstractWorkUnit[] less = new AbstractWorkUnit[75];
        System.arraycopy(u, 0, less, 0, 75);
        ClusterCheck.check(!FastStart.stock(less), "a shorter list");
        FastStart.move(u, 1);
        ClusterCheck.check(!FastStart.stock(u), "a list already changed");

        // the parts that key presses and the last screen start early are found through the array
        AbstractWorkUnit[] table = builder().createLastUserModeTable(u);
        int used = 0;
        for (int i = 0; i < table.length; i++) {
            if (table[i] != null) {
                used++;
                ClusterCheck.check(table[i] != u[46] && table[i] != u[21], "the parts moved are not in this table");
            }
        }
        ClusterCheck.check(used > 5, "the last-screen table is there");
        STATE.delete();
        ClusterCheck.finish("start-up order");
    }
}
