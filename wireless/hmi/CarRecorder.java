/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.wlcp.hmi;

import de.vw.mib.asl.framework.api.dsiproxy.DSIProxy;
import de.vw.mib.asl.framework.internal.framework.ServiceManager;
import de.vw.mib.asl.framework.internal.framework.dsi.util.Constants;
import de.vw.mib.asl.framework.internal.framework.dsi.util.Utils;
import de.vw.mib.asl.internal.impl.system.SystemServicesProvider;
import de.vw.mib.reflection.InvocationHandler;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Hashtable;
import org.dsi.ifc.base.DSIBase;
import org.dsi.ifc.base.DSIListener;

/**
 * What the car tells the menus, recorded on request: `wireless/unit.sh cardata [SECONDS]` (wl.sh cardata) writes the seconds to
 * /ramdisk/wlcp/cardata.request; this thread, which looks for it every two seconds, then listens to every car service in
 * SERVICES for that long and writes what came to /mnt/ota/wlcp/logs/cardata.log (which `unit.sh logs` also takes).
 *
 * The listeners are the unit's own: ServiceManager.reflectionFactory.newListenersProxy, the proxies the factory's targets get
 * from its adapter factory, with a handler of ours (the unit's Java has no java.lang.reflect.Proxy). Each update is one line:
 *   <ms since the start> <service> <method> <argument> <argument> ...
 * an object as its class and public fields, {} around them, so the desk checks can make the same objects again (CarReplay).
 * The same method within RATE_MS of its last line, or with the same arguments, is left out; the file stops at MAX_BYTES.
 *
 * Nothing is asked of the car unless requested, and everything is given back at the end. Java 1.2. A fault ends the recording
 * (the reason is in the file) and nothing else.
 */
public final class CarRecorder implements Runnable {
    /** the services, in org.dsi.ifc: package and name; the listener is the name with "Listener" */
    static final String[] SERVICES = {"carvehiclestates.DSICarVehicleStates", "generalvehiclestates.DSIGeneralVehicleStates",
        "carkombi.DSICarKombi", "carcomfort.DSICarComfort", "carparkingsystem.DSICarParkingSystem",
        "caraircondition.DSICarAirCondition", "careco.DSICarEco", "cardrivingcharacteristics.DSICarDrivingCharacteristics",
        "carlight.DSICarLight", "cardriverassistance.DSICarDriverAssistance", "carseat.DSICarSeat",
        "carstopwatch.DSICarStopWatch", "cartimeunitslanguage.DSICarTimeUnitsLanguage"};
    static final int MAX_SECONDS = 600, DEFAULT_SECONDS = 60, MAX_BYTES = 3 * 1024 * 1024, RATE_MS = 200, DEPTH = 5;
    static String request = "/ramdisk/wlcp/cardata.request";
    static String out = "/mnt/ota/wlcp/logs/cardata.log";
    static long pollMs = 2000L;

    private static Thread thread;

    /** how the listeners are made and given back: the unit's, or the checks' */
    interface Car {
        /** listens to service with handler; returns what stop() needs, or throws */
        Object listen(String service, InvocationHandler handler) throws Exception;

        void stop(Object listening) throws Exception;
    }

    static Car car = new UnitCar();

    private final StringBuffer text = new StringBuffer(64 * 1024);
    private final Hashtable last = new Hashtable();
    private final Hashtable counts = new Hashtable();
    private long started;
    private boolean full;

    private CarRecorder() {
    }

    /** From WlHook.attach, which may run more than once. */
    static synchronized void start() {
        if (thread != null) return;
        thread = new Thread(new CarRecorder(), "wlcp-cardata");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        thread.start();
    }

    public void run() {
        while (true) {
            try {
                Thread.sleep(pollMs);
                File f = new File(request);
                if (!f.exists()) continue;
                int seconds = seconds(read(f));
                f.delete();
                record(seconds);
            } catch (Throwable t) {
                // the next request tries again
            }
        }
    }

    static int seconds(String s) {
        int n = 0;
        boolean any = false;
        for (int i = 0; s != null && i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '0' && c <= '9' && n < 100000) {
                n = n * 10 + (c - '0');
                any = true;
            } else if (any) {
                break;
            }
        }
        return !any || n <= 0 ? DEFAULT_SECONDS : n > MAX_SECONDS ? MAX_SECONDS : n;
    }

    /** One recording: listen to everything for seconds, then write the file. Returns its text (for the checks). */
    String record(int seconds) throws Exception {
        synchronized (text) {
            text.setLength(0);
            last.clear();
            counts.clear();
            full = false;
            started = System.currentTimeMillis();
            text.append("# car data, ").append(seconds).append(" s\n");
        }
        Object[] listening = new Object[SERVICES.length];
        StringBuffer notes = new StringBuffer();
        for (int i = 0; i < SERVICES.length; i++) {
            try {
                listening[i] = car.listen(SERVICES[i], new Tap(this, shortName(SERVICES[i])));
            } catch (Throwable t) {
                notes.append("# ").append(shortName(SERVICES[i])).append(": not listened to: ").append(t).append('\n');
            }
        }
        try {
            Thread.sleep(seconds * 1000L);
        } finally {
            for (int i = 0; i < SERVICES.length; i++) {
                try {
                    if (listening[i] != null) car.stop(listening[i]);
                } catch (Throwable t) {
                    notes.append("# ").append(shortName(SERVICES[i])).append(": not given back: ").append(t).append('\n');
                }
            }
        }
        String all;
        synchronized (text) {
            text.append(notes);
            if (full) text.append("# stopped at ").append(MAX_BYTES).append(" bytes\n");
            text.append("# updates:");
            for (java.util.Enumeration e = counts.keys(); e.hasMoreElements();) {
                Object k = e.nextElement();
                text.append(' ').append(k).append('=').append(counts.get(k));
            }
            text.append('\n');
            all = text.toString();
            text.setLength(0);
        }
        write(out, all);
        return all;
    }

    static String shortName(String service) {
        String n = service.substring(service.indexOf('.') + 1);
        return n.startsWith("DSI") ? n.substring(3) : n;
    }

    /** One update from the car, on the unit's DSI thread: kept as a line unless too soon or the same as before. */
    void update(String service, String method, Object[] args) {
        long now = System.currentTimeMillis();
        String key = service.concat(" ").concat(method);
        StringBuffer b = new StringBuffer(128);
        for (int i = 0; args != null && i < args.length; i++) {
            b.append(' ');
            format(args[i], b, 0);
        }
        String value = b.toString();
        synchronized (text) {
            Integer n = (Integer) counts.get(key);
            counts.put(key, new Integer(n == null ? 1 : n.intValue() + 1));
            Object[] was = (Object[]) last.get(key);
            if (was != null && (now - ((Long) was[0]).longValue() < RATE_MS || value.equals(was[1]))) return;
            if (full) return;
            if (text.length() + key.length() + value.length() + 16 > MAX_BYTES) {
                full = true;
                return;
            }
            last.put(key, new Object[] {new Long(now), value});
            text.append(now - started).append(' ').append(key).append(value).append('\n');
        }
    }

    /** null, numbers, true/false, "text", [items], or class{field=value,...} with the public fields; DEPTH levels at most. */
    static void format(Object o, StringBuffer b, int depth) {
        if (o == null) {
            b.append("null");
        } else if (o instanceof String) {
            String s = (String) o;
            b.append('"');
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                if (c == '"' || c == '\\') b.append('\\').append(c);
                else if (c == '\n') b.append("\\n");
                else if (c < 32 || c > 126) b.append("\\u").append(hex(c));
                else b.append(c);
            }
            b.append('"');
        } else if (o instanceof Number || o instanceof Boolean) {
            b.append(o);
        } else if (o instanceof Character) {
            b.append("'\\u").append(hex(((Character) o).charValue())).append('\'');
        } else if (o.getClass().isArray()) {
            int n = Array.getLength(o);
            b.append('[');
            for (int i = 0; i < n; i++) {
                if (i > 0) b.append(',');
                if (depth >= DEPTH) {
                    b.append("...");
                    break;
                }
                format(Array.get(o, i), b, depth + 1);
            }
            b.append(']');
        } else {
            b.append(o.getClass().getName()).append('{');
            if (depth < DEPTH) {
                Field[] f = o.getClass().getFields();
                boolean first = true;
                for (int i = 0; i < f.length; i++) {
                    if (Modifier.isStatic(f[i].getModifiers())) continue;
                    if (!first) b.append(',');
                    first = false;
                    b.append(f[i].getName()).append('=');
                    try {
                        format(f[i].get(o), b, depth + 1);
                    } catch (Throwable t) {
                        b.append("?");
                    }
                }
            } else {
                b.append("...");
            }
            b.append('}');
        }
    }

    private static String hex(char c) {
        String h = Integer.toHexString(c);
        return "0000".substring(h.length()).concat(h);
    }

    private static String read(File f) {
        try {
            FileInputStream in = new FileInputStream(f);
            try {
                byte[] b = new byte[64];
                int n = in.read(b);
                return n <= 0 ? "" : new String(b, 0, n, "ISO-8859-1");
            } finally {
                in.close();
            }
        } catch (Throwable t) {
            return "";
        }
    }

    private static void write(String path, String s) throws Exception {
        File f = new File(path), tmp = new File(path.concat(".new"));
        FileOutputStream o = new FileOutputStream(tmp);
        try {
            o.write(s.getBytes("ISO-8859-1"));
            o.getFD().sync();
        } finally {
            o.close();
        }
        f.delete();
        if (!tmp.renameTo(f)) throw new java.io.IOException("rename ".concat(path));
    }

    /** the handler of one service's listener */
    static final class Tap extends InvocationHandler {
        private final CarRecorder to;
        private final String service;

        Tap(CarRecorder to, String service) {
            this.to = to;
            this.service = service;
        }

        public Object invoke(Object proxy, Method m, int index, Object[] args) {
            try {
                to.update(service, m != null ? m.getName() : "#".concat(String.valueOf(index)), args);
            } catch (Throwable t) {
                // never back into the car's thread
            }
            return null;
        }
    }

    /** The unit's own listener proxy for a service ("carkombi.DSICarKombi"): every update of it goes to handler. */
    static DSIListener listener(String service, InvocationHandler handler) throws Exception {
        return ServiceManager.reflectionFactory.newListenersProxy(
                Utils.getTypeIndex(Class.forName("org.dsi.ifc.".concat(service).concat("Listener"))), Constants.PROXY_OAP, handler);
    }

    /** The unit: its DSI proxy for the service, and its own listener proxy for every attribute of it. */
    static final class UnitCar implements Car {
        public Object listen(String service, InvocationHandler handler) throws Exception {
            DSIProxy p = SystemServicesProvider.getSystemServices().getDsiProxy();
            DSIBase s = p.getService(null, Class.forName("org.dsi.ifc.".concat(service)));
            if (s == null) throw new IllegalStateException("no service");
            DSIListener l = listener(service, handler);
            s.setNotification(l);
            return new Object[] {s, l};
        }

        public void stop(Object listening) throws Exception {
            Object[] o = (Object[]) listening;
            ((DSIBase) o[0]).clearNotification((DSIListener) o[1]);
        }
    }
}
