/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.wlcp.look;

import java.io.File;
import java.io.FileInputStream;

/** The live data of the home screen (docs/look.md), read when the screen asks, on the HMI thread; cheap enough for once a
 *  second. Nothing here can throw: what can't be read is shown as unknown.
 *
 *  The next turn comes from the same file as the arrows between the dials: /ramdisk/pps/cpnav/rg, written by libcpnav for a
 *  phone on the cable and by WirelessRoute for one over Wi-Fi (the format is in cluster/overlay/src/cpnav/RgParser.java,
 *  read here again so this package needs nothing from the cluster jar). Now playing is the factory's own current track, the
 *  one its media screen shows; while CarPlay is connected over Wi-Fi the phone's own, from /ramdisk/wlcp/nowplaying (written by
 *  wireless/np in wlcpd: the factory then only knows "Apple CarPlay"). Java 1.2 only. */
public final class Live {
    static String rgFile = "/ramdisk/pps/cpnav/rg", npFile = "/ramdisk/wlcp/nowplaying";
    /** the route, the song, CarPlay and the clock are read at most this often (ms); the car's values at every call */
    public static long slowEvery = 500L;
    /** an older file is a route that ended without saying so (as RouteTracker.STALE_MS) */
    static final long STALE_MS = 30000L;

    private Live() {
    }

    /** Fills d with the next turn and now playing; true when something changed since the last call with the same d. */
    public static boolean read(Home.Data d) {
        String before = key(d);
        long now = System.currentTimeMillis();
        if (now - d.slowAt >= slowEvery || now < d.slowAt) {
            d.slowAt = now;
            route(d, now);
            d.carPlay = CarPlay.connected();
            track(d);
            d.clock = clock();
            status(d);
        }
        d.car = CarFeed.CAR.copy();
        return !before.equals(key(d));
    }

    private static String key(Home.Data d) {
        return new StringBuffer().append(d.turnKnown).append('|').append(d.turnAngle).append('|').append(d.turnDistance)
                .append('|').append(d.turnStreet).append('|').append(d.arrival).append('|').append(d.title).append('|')
                .append(d.artist).append('|').append(d.carPlay).append('|').append(d.car.any()).append('|').append(d.car.speedText())
                .append('|').append(d.car.gearText()).append('|').append(d.car.rangeText()).append('|')
                .append(d.car.temperatureText(d.car.outside)).append('|').append(d.car.open).append('|').append(d.signal).append(texts(d)).toString();
    }

    /** the car's clock as the factory keeps it, "14:05"; "" when it can't be read (the desk) */
    static String clock() {
        try {
            de.vw.mib.asl.api.system.clock.Time t =
                    de.vw.mib.asl.internal.impl.system.SystemServicesProvider.getSystemServices().getDateTimeService().getTime();
            if (t == null) {
                return "";
            }
            int h = t.getHours(), m = t.getMinutes();
            return String.valueOf(h).concat(m < 10 ? ":0" : ":").concat(String.valueOf(m));
        } catch (Throwable e) {
            return "";
        }
    }

    /** the factory's status line values (generated ASL*PropertyManager ids), read from the HMI's datapool: what its own status
     *  line would show. The desk has none: nothing is shown */
    static final int WLAN_HOTSPOT_ACTIVE = 210012, WLAN_HOTSPOT_CLIENTS = 210018, BLUETOOTH_CONNECTED = 5110002,
            PHONE_SIGNAL = 1087, PHONE_SIGNAL_AVAILABLE = 1097;
    /** the checks give their own (an ASLDatapool, or null for none) */
    public static Object pool;

    static void status(Home.Data d) {
        d.wifiClients = -1;
        d.signal = -1;
        d.bluetooth = false;
        try {
            de.vw.mib.datapool.ASLDatapool p = (de.vw.mib.datapool.ASLDatapool) datapool();
            if (p == null) {
                return;
            }
            if (p.getBoolean(WLAN_HOTSPOT_ACTIVE, false)) {
                int n = p.getInteger(WLAN_HOTSPOT_CLIENTS, 0);
                d.wifiClients = n < 0 ? 0 : n > 99 ? 99 : n;
            }
            d.bluetooth = p.getBoolean(BLUETOOTH_CONNECTED, false);
            if (p.getBoolean(PHONE_SIGNAL_AVAILABLE, false)) {
                int s = p.getInteger(PHONE_SIGNAL, 0);
                d.signal = s < 0 ? 0 : s > Home.SIGNAL_BARS ? Home.SIGNAL_BARS : s;
            }
        } catch (Throwable e) {
            d.wifiClients = -1;
            d.signal = -1;
            d.bluetooth = false;
        }
    }

    /** the HMI's ASLDatapool, an OSGi service of the factory (generated.de.vw.mib.hmi.internal.Activator registers it) */
    private static synchronized Object datapool() {
        if (pool != null) {
            return pool;
        }
        try {
            org.osgi.framework.BundleContext c = de.vw.mib.asl.framework.internal.framework.ServiceManager.bundleContext;
            org.osgi.framework.ServiceReference r = c == null ? null : c.getServiceReference("de.vw.mib.datapool.ASLDatapool");
            pool = r == null ? null : c.getService(r);
        } catch (Throwable e) {
            pool = null;
        }
        return pool;
    }

    /** every line the layout shows (its gauges' values among them) */
    private static String texts(Home.Data d) {
        StringBuffer b = new StringBuffer();
        Home.Text[] t = Home.texts(d);
        for (int i = 0; i < t.length; i++) {
            b.append('|').append(t[i].text);
        }
        return b.toString();
    }

    static void route(Home.Data d, long now) {
        d.turnKnown = false;
        d.turnDistance = d.turnStreet = d.arrival = "";
        File f = new File(rgFile);
        if (!f.exists() || now - f.lastModified() > STALE_MS) {
            return;
        }
        byte[] b = read(f, 4096);
        if (b == null) {
            return;
        }
        String text = utf8(b);
        int state = (int) number(value(text, "state"), -1);
        if (state != 1 && state < 3) {
            return;
        }
        long next = number(value(text, "dist_next"), -1), dest = number(value(text, "dist_dest"), -1),
                seconds = number(value(text, "time_dest"), -1);
        int angle = (int) number(value(text, "angle"), 1000), type = (int) number(value(text, "man_type"), -1);
        d.turnKnown = true;
        d.turnAngle = angle >= -180 && angle <= 180 ? angle : type == 1 ? -90 : type == 2 ? 90 : type == 4 ? 180 : 0;
        d.turnDistance = next >= 0 ? distance(next) : "";
        String road = value(text, "next_road");
        d.turnStreet = road != null && road.length() > 0 ? road : nonNull(value(text, "road"));
        StringBuffer a = new StringBuffer();
        if (dest >= 0) {
            a.append(distance(dest));
        }
        if (seconds >= 0) {
            a.append(a.length() > 0 ? "  -  " : "").append(minutes(seconds));
        }
        d.arrival = a.toString();
    }

    /** "80 m", "300 m", "1.2 km", "12 km" */
    static String distance(long meters) {
        long m = meters < 100 ? (meters + 5) / 10 * 10 : (meters + 25) / 50 * 50;
        if (m < 1000) {
            return String.valueOf(m).concat(" m");
        }
        if (meters < 10000) {
            long tenths = (meters + 50) / 100;
            return new StringBuffer().append(tenths / 10).append('.').append(tenths % 10).append(" km").toString();
        }
        return String.valueOf((meters + 500) / 1000).concat(" km");
    }

    /** "5 min", "1 h 05 min" */
    static String minutes(long seconds) {
        long m = (seconds + 30) / 60;
        if (m < 60) {
            return String.valueOf(m).concat(" min");
        }
        long rest = m % 60;
        return new StringBuffer().append(m / 60).append(" h ").append(rest < 10 ? "0" : "").append(rest).append(" min")
                .toString();
    }

    /** The factory's current track (de.vw.mib.asl.internal.media.clients.player.TrackInfo), or nothing. */
    static void track(Home.Data d) {
        String title = "", artist = "";
        try {
            generated.de.vw.mib.asl.internal.avdc.audio.transformer.AVDCAudioCurrentTrackInfoCollector[] info =
                    de.vw.mib.asl.internal.media.clients.player.TrackInfo.mMetaInfos;
            if (info != null && info.length > 0 && info[0] != null) {
                title = nonNull(info[0].avdc_audio_current_track_info__title).trim();
                artist = nonNull(info[0].avdc_audio_current_track_info__artist).trim();
            }
        } catch (Throwable t) {
            // not there (the desk) or not ready: nothing playing
        }
        if (d.carPlay) {
            String np = file(npFile);
            String t = np == null ? null : line(np, "title=");
            if (t != null && t.length() > 0) {
                title = t;
                String a = line(np, "artist=");
                artist = a == null ? "" : a;
            }
        }
        d.title = title;
        d.artist = artist;
    }

    /** a whole small file as UTF-8 text; null when it can't be read */
    static String file(String path) {
        FileInputStream in = null;
        try {
            File f = new File(path);
            long n = f.length();
            if (n <= 0 || n > 4096) {
                return null;
            }
            in = new FileInputStream(f);
            byte[] b = new byte[(int) n];
            int got = 0;
            while (got < b.length) {
                int r = in.read(b, got, b.length - got);
                if (r < 0) {
                    break;
                }
                got += r;
            }
            return new String(b, 0, got, "UTF8");
        } catch (Throwable t) {
            return null;
        } finally {
            try {
                if (in != null) {
                    in.close();
                }
            } catch (Throwable t) {
                // nothing to do
            }
        }
    }

    /** the rest of the line that starts with key ("title="), trimmed; null when there is none */
    static String line(String text, String key) {
        int at = text.startsWith(key) ? 0 : text.indexOf("\n".concat(key));
        if (at < 0) {
            return null;
        }
        at = at == 0 && text.startsWith(key) ? key.length() : at + 1 + key.length();
        int end = text.indexOf('\n', at);
        return (end < 0 ? text.substring(at) : text.substring(at, end)).trim();
    }

    /** the value of attribute name ("name:encoding:value" lines), the first one; null if none */
    static String value(String text, String name) {
        int at = 0;
        while (at < text.length()) {
            int end = text.indexOf('\n', at);
            if (end < 0) {
                end = text.length();
            }
            int p = at;
            if (p < end && text.charAt(p) == '[') {
                int close = text.indexOf(']', p);
                p = close < 0 || close > end ? end : close + 1;
            }
            if (text.startsWith(name, p) && p + name.length() < end && text.charAt(p + name.length()) == ':') {
                int c2 = text.indexOf(':', p + name.length() + 1);
                if (c2 >= 0 && c2 < end) {
                    String v = text.substring(c2 + 1, end);
                    return v.endsWith("\r") ? v.substring(0, v.length() - 1) : v;
                }
            }
            at = end + 1;
        }
        return null;
    }

    static long number(String s, long otherwise) {
        if (s == null || s.length() == 0) {
            return otherwise;
        }
        try {
            return Long.parseLong(s.trim());
        } catch (NumberFormatException e) {
            return otherwise;
        }
    }

    private static String nonNull(String s) {
        return s == null ? "" : s;
    }

    /** UTF-8 to a String, by hand (the unit's J9 has the charset, but this stays free of surprises) */
    static String utf8(byte[] b) {
        StringBuffer s = new StringBuffer(b.length);
        for (int i = 0; i < b.length; i++) {
            int c = b[i] & 0xff;
            if (c >= 0xc0 && c < 0xe0 && i + 1 < b.length) {
                c = ((c & 0x1f) << 6) | (b[++i] & 0x3f);
            } else if (c >= 0xe0 && c < 0xf0 && i + 2 < b.length) {
                c = ((c & 0x0f) << 12) | ((b[i + 1] & 0x3f) << 6) | (b[i + 2] & 0x3f);
                i += 2;
            }
            s.append((char) c);
        }
        return s.toString();
    }

    private static byte[] read(File f, int most) {
        FileInputStream in = null;
        try {
            in = new FileInputStream(f);
            byte[] b = new byte[most];
            int n = 0, r;
            while (n < most && (r = in.read(b, n, most - n)) > 0) {
                n += r;
            }
            byte[] out = new byte[n];
            System.arraycopy(b, 0, out, 0, n);
            return out;
        } catch (Throwable t) {
            return null;
        } finally {
            try {
                if (in != null) {
                    in.close();
                }
            } catch (Throwable t) {
                // nothing to do
            }
        }
    }
}
