package cpnav;

/** The combined jar as the unit loads it: the hook in the unit's phone menu starts the arrows over Wi-Fi, once. */
public final class JarCheck {
    static int threads(String name) {
        Thread[] t = new Thread[200];
        int n = Thread.enumerate(t), c = 0;
        for (int i = 0; i < n; i++) if (t[i].getName().equals(name)) c++;
        return c;
    }
    public static void main(String[] a) throws Exception {
        Class<?> target = Class.forName("de.vw.mib.asl.internal.smartphoneintegration.target.HsmTarget", false, null);
        boolean boot = target.getClassLoader() == null && target.getResource("/com/wlcp/hmi/WlHook.class").toString().contains("wireless");
        Class.forName("com.wlcp.hmi.WlHook").getMethod("attach", Object.class).invoke(null, new Object[] {null});
        Class.forName("com.wlcp.hmi.WlHook").getMethod("attach", Object.class).invoke(null, new Object[] {null});
        Thread.sleep(1200);
        int n = threads("cpnav-wireless");
        boolean ok = boot && n == 1;
        System.out.println((ok ? "JarCheck: passed" : "JarCheck: FAILED") + " (from the combined jar: " + boot + ", converter threads: " + n + ")");
        System.exit(ok ? 0 : 1);
    }
}
