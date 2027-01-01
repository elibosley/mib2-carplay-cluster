"""hmi.py <source tree>: the menu package against the MU1427 classes: four renamed methods and the firmware pins. Run once on a clean tree."""
import sys, os, re
root = sys.argv[1]+'/hmi/'
def ed(f, *rs):
    p = root+f; t = open(p).read()
    for a,b in rs:
        n = t.count(a)
        if n == 0: raise SystemExit('not found in %s: %s' % (f,a))
        t = t.replace(a,b)
    open(p,'w').write(t)
names = [('getLastConnectionMethod','getLastconnectionmode'),('setLastConnectionMethod','setLastconnectionmode'),('setBlacklisted','setIsblacklisted'),('isBlacklisted','isIsblacklisted')]
for f in ('src/com/wlcp/hmi/ConsentList.java','src/com/wlcp/hmi/FactorySi.java','test/com/wlcp/hmi/TestWl.java'):
    p = root+f; t = open(p).read()
    for a,b in names: t = re.sub(r'\b%s\b' % a, b, t)
    open(p,'w').write(t)
ed('src/com/wlcp/hmi/Identity.java',('cacbcf7a38b189d3','3980ad4e7a8bc6bf'))
t = open(root+'patcher/PatchSiHook.java').read()
old = re.search(r'79d33982[0-9a-f]{56}', t).group(0)
ed('patcher/PatchSiHook.java',(old,'9337cdd7db749f132fd05b67cb40accb86f813329858aae8117b91d633f49cf9'),('79d33982','9337cdd7'))
ed('build.sh',(old,'9337cdd7db749f132fd05b67cb40accb86f813329858aae8117b91d633f49cf9'),
   ('"a0cc737ce40cf0ef95127fd9bf6d3c21a8ca2edeffe815a5d1adbbd2ae0f2599\n573b603a0b79b6c150d6c4363d5db2f9a1b644b21f81ab4a2329d5cdda0f1576"','"cf3895d8ce1f2524eba1aa07666449d3afd3b91e58e128bb4ccf34a89fe7c448"'),
   ('MHI2_ER_VWG13_P4512_1; FW_MU=1161','MHI2_ER_VWG11_K3342_1; FW_MU=1427'),
   ('# MU1161 (MHI2_ER_VWG13_P4512, MU 1161): the converted lsd.jxe images pinned by the sister project\'s\n# scripts/profile.py (lsd_jar_sha256 of profile MU1161, commit 91d7f2c). The patcher also pins the one class it reads.',
    '# MU1427 (MHI2_ER_VWG11_K3342, MU 1427): the converted lsd.jxe of that firmware. The patcher also pins the one class it reads.'))
ed('test/com/wlcp/hmi/TestWl.java',('        boolean loggerSet = false;\n','        // MU1427: DeviceASLExtended.setLastconnectionmode goes through the global property accessor; one without a target is enough here\n        Class<?> gp = de.vw.mib.asl.internal.smartphoneintegration.common.SmartPhoneIntegrationGlobalProperyAccessor.class;\n        java.lang.reflect.Field gi = gp.getDeclaredField("instance");\n        gi.setAccessible(true);\n        gi.set(null, unsafe.allocateInstance(gp));\n        boolean loggerSet = false;\n'))
# the turn arrows over Wi-Fi start with the menu package; by name, so that each builds without the other
ed('src/com/wlcp/hmi/WlHook.java',("""            WlRuntime.instance().attach();
        } catch (Throwable t) {
            // nothing may reach the HMI
        }
""","""            WlRuntime.instance().attach();
        } catch (Throwable t) {
            // nothing may reach the HMI
        }
        try {
            Class.forName("cpnav.WirelessRoute").getMethod("start", new Class[0]).invoke(null, new Object[0]);
        } catch (Throwable t) {
            // not in this jar, or failed: no arrows over Wi-Fi
        }
        try {
            Class.forName("com.wlcp.look.CarState").getMethod("start", new Class[0]).invoke(null, new Object[0]);
        } catch (Throwable t) {
            // not in this jar, or failed: the pack store waits for a parked car that it can't see
        }
"""))
# Two iPhones in one car (port to MU1427, 2026-12-20): the "default" phone of bt-trusted (empty upstream: default=-) is now
# the phone that should have wireless CarPlay, chosen live: the phone of a running session (no take-over by the other), else
# the phone whose hands-free (HFP) link is up, the first to connect when several are; none = "-" (every phone, as before).
# wlcpd holds CarPlayStartSession for any other phone while settings has phones=default (wl.sh phones default).
ed('src/com/wlcp/hmi/WlRuntime.java',
   ('        btStep(now);\n', '        btStep(now, held);\n'),
   ('    private void btStep(long now) {', '    private void btStep(long now, Session held) {'),
   ('        if (btPub != null) btPub.poll(list);\n', '        if (btPub != null) btPub.poll(list, held == null ? null : held.address);\n'))
CHOOSE = """    void poll(String[][] raw) {
        poll(raw, null);
    }

    /** The phone that should have wireless CarPlay: the session's (when it is in the list), else the first with HFP up, else "-". */
    String choose(String[][] raw, String[] cur, String session) {
        String s = session == null ? null : Session.normalizeAddress(session);
        if (s != null) for (int i = 0; i < cur.length; i++) if (cur[i].equals(s)) return s;
        String[] up = new String[raw.length];
        int n = 0;
        for (int i = 0; i < raw.length; i++) {
            if (raw[i] == null || raw[i].length < 2 || !"1".equals(raw[i][1])) continue;
            String a = Session.normalizeAddress(raw[i][0]);
            if (a != null) up[n++] = a;
        }
        String[] order = new String[hfpOrder.length + n];
        int m = 0;
        for (int i = 0; i < hfpOrder.length; i++)      // the ones still up keep their place
            for (int j = 0; j < n; j++) if (up[j].equals(hfpOrder[i])) { order[m++] = hfpOrder[i]; break; }
        for (int j = 0; j < n; j++) {                   // newly up: at the end
            boolean known = false;
            for (int i = 0; i < m; i++) if (order[i].equals(up[j])) known = true;
            if (!known) order[m++] = up[j];
        }
        hfpOrder = new String[m];
        System.arraycopy(order, 0, hfpOrder, 0, m);
        return m > 0 ? hfpOrder[0] : "-";
    }

    /** One read of the poll thread: raw = BtPort.trusted() (null: not readable now), session = the address of the running
     *  wireless session (null: none). Never throws. */
    void poll(String[][] raw, String session) {
"""
ed('src/com/wlcp/hmi/BtTrustedPublisher.java',
   (' * - RAM file, addresses only, never a name; the factory default telephone is not read yet: default=-;\n',
    ' * - RAM file, addresses only, never a name; default= is the phone that should have wireless CarPlay (port to MU1427):\n'
    ' *   the phone of the running session, else the one whose HFP link is up (the first to connect when several are), else -;\n'),
   ('    private boolean loggedBad;\n',
    '    private boolean loggedBad;\n'
    '    private String[] hfpOrder = new String[0];   // phones with HFP up, in the order they came up\n'
    '    private String publishedDefault;              // default= of the file written last\n'),
   ('    /** One read of the poll thread: raw = BtPort.trusted() (null: not readable now). Never throws. */\n    void poll(String[][] raw) {\n', CHOOSE),
   ('            if (published != null && same(cur, published)) return;\n',
    '            String def = choose(raw, cur, session);\n'
    '            if (published != null && same(cur, published) && def.equals(publishedDefault)) return;\n'),
   ('.append("\\ncomplete=1\\ndefault=-\\nn=")', '.append("\\ncomplete=1\\ndefault=").append(def).append("\\nn=")'),
   ('                published = cur;\n                removed = false;\n',
    '                if (!def.equals(publishedDefault))\n'
    '                    log("wireless CarPlay phone: ".concat(def.length() == 17 ? def.substring(0, 6).concat("..:..:..:").concat(def.substring(15)) : def));\n'
    '                published = cur;\n                publishedDefault = def;\n                removed = false;\n'),
   ('    void clear() {\n        last = null;\n        published = null;\n',
    '    void clear() {\n        last = null;\n        published = null;\n        publishedDefault = null;\n'))
TEST = """    /** Port to MU1427: default= is the phone that should have wireless CarPlay. */
    static void activePhone() throws Exception {
        Env e = new Env(false);
        e.phones(A, B);
        e.steps(3);
        check(e.read(e.trusted).contains("default=-\\n"), "no HFP link: default=- (every phone)");
        e.bt.hfp(1, true);                       // B's hands-free link comes up
        e.steps(3);
        check(e.read(e.trusted).contains("default=" + BN + "\\n"), "the phone with HFP up: " + e.read(e.trusted));
        e.bt.hfp(0, true);                       // A comes up too: B was first and stays
        e.steps(3);
        check(e.read(e.trusted).contains("default=" + BN + "\\n"), "two with HFP up: the first one stays");
        e.w.writeSession(TestWl.UP);             // A has the wireless session (TestWl.UP is A's address)
        e.steps(3);
        check(e.read(e.trusted).contains("default=" + AN + "\\n"), "the session phone, whatever HFP says: " + e.read(e.trusted));
        e.bt.hfp(0, false);                      // its HFP drops during the session: still the session phone
        e.steps(3);
        check(e.read(e.trusted).contains("default=" + AN + "\\n"), "the session phone keeps it");
        e.w.session.delete();                    // session over: back to HFP, B
        e.steps(6);
        check(e.read(e.trusted).contains("default=" + BN + "\\n"), "session over: the HFP phone again: " + e.read(e.trusted));
        e.bt.hfp(1, false);
        e.bt.hfp(0, true);                       // B leaves, A is up
        e.steps(3);
        check(e.read(e.trusted).contains("default=" + AN + "\\n"), "the other phone once it is the only one up");
        e.bt.hfp(0, false);
        e.steps(3);
        check(e.read(e.trusted).contains("default=-\\n"), "nobody up: every phone again");
        int seq = e.pub.seq();
        e.steps(6);
        check(e.pub.seq() == seq, "nothing new: not written again");
        e.w.writeSession(TestWl.UP.replace("A1:B2:C3:D4:E5:F6", "02:00:00:00:00:09"));
        e.steps(3);
        check(e.read(e.trusted).contains("default=-\\n"), "a session phone outside the list: not named");
        check(e.w.read(e.w.log).contains("wireless CarPlay phone: 00:11:..:..:..:55"), "the log masks the address");
    }

    static void publisher() throws Exception {
"""
ed('test/com/wlcp/hmi/TestBt.java',
   ('        publisher();\n        readDelay();\n', '        publisher();\n        activePhone();\n        readDelay();\n'),
   ('    static void publisher() throws Exception {\n', TEST))
for d,_,fs in os.walk(root):
    for f in fs:
        if f.endswith(('.java','.sh')):
            p = os.path.join(d,f); t = open(p).read(); n = t.replace('lsd-mu1161.jar','lsd.jar').replace('MU1161','MU1427')
            if n != t: open(p,'w').write(n)

# now playing over Wi-Fi (wireless/np): the phone's song, from the file libwlcp_np writes in wlcpd, to the HMI as the cable's
# DSICarplay gives it (updateNowPlayingData, updatePlaybackState): the cluster's media line (CarPlayNowPlaying of the dial
# arrows' jar subscribes to it) and the factory's own CarPlay media. Read on the poll thread at most once a second; sent when it
# changed; an empty song when the file went (the session ended). No song text is logged.
ed('src/com/wlcp/hmi/CpPort.java',
   ('    void unduckAudio(DSIListener given, int durationMs) throws Exception;\n',
    '''    void unduckAudio(DSIListener given, int durationMs) throws Exception;

    /** DSICarplayListener.updateNowPlayingData(TrackData, 1) and updatePlaybackState(PlaybackInfo, 1), same path: the phone's
     *  song over Wi-Fi (wireless/np); status as DSICarplay.PLAYBACKSTATE_* (the iAP2 values are the same) */
    void nowPlaying(DSIListener given, String title, String artist, String album, int durationMs, int status, String app) throws Exception;
'''))
ed('src/com/wlcp/hmi/FactoryCp.java',
   ('''    public void unduckAudio(DSIListener given, int durationMs) throws Exception {
        notifier(given).unduckAudio(durationMs);
    }
''', '''    public void unduckAudio(DSIListener given, int durationMs) throws Exception {
        notifier(given).unduckAudio(durationMs);
    }

    public void nowPlaying(DSIListener given, String title, String artist, String album, int durationMs, int status, String app)
            throws Exception {
        DSICarplayListener n = notifier(given);
        n.updateNowPlayingData(new org.dsi.ifc.carplay.TrackData(title, durationMs, album, artist, "", ""), 1);
        n.updatePlaybackState(new org.dsi.ifc.carplay.PlaybackInfo(status, 0, 0, app), 1);
    }
'''))
ed('src/com/wlcp/hmi/CpRuntime.java',
   ('''                duck(now);
            } else {
                audioIdle();''', '''                duck(now);
                nowPlaying(now);
            } else {
                audioIdle();'''),
   ('''    /** why null: airplayd's unduck; else wl's own (safety).''', '''    // ---- now playing over Wi-Fi (wireless/np)
    static String npFile = "/ramdisk/wlcp/nowplaying";
    static long npEvery = 1000L;
    private long npAt = Long.MIN_VALUE / 2;
    private String npSent = "";
    private boolean npFailed;

    private void nowPlaying(long now) {
        if (now - npAt < npEvery && now >= npAt) return;
        npAt = now;
        boolean st;
        DSIListener l;
        synchronized (lock) {
            st = started;
            l = listener;
        }
        if (!st) return;
        String text = npRead(npFile);
        if (text.equals(npSent)) return;
        npSent = text;
        String title = npValue(text, "title=");
        int status = npNumber(npValue(text, "status="));
        try {
            port.nowPlaying(l, title, npValue(text, "artist="), npValue(text, "album="), npNumber(npValue(text, "duration=")),
                    status < 0 || status > 4 ? 0 : status, npValue(text, "app="));
            npFailed = false;
            log("nowPlaying: ".concat(title.length() > 0 ? "a song" : "none").concat(", status ").concat(String.valueOf(status)));
        } catch (Throwable t) {
            if (!npFailed) log("nowPlaying failed: ".concat(String.valueOf(t)));
            npFailed = true;
        }
    }

    /** the file as UTF-8, "" when it is not there or not readable */
    static String npRead(String path) {
        java.io.FileInputStream in = null;
        try {
            java.io.File f = new java.io.File(path);
            long n = f.length();
            if (n <= 0 || n > 4096) return "";
            in = new java.io.FileInputStream(f);
            byte[] b = new byte[(int) n];
            int got = 0;
            while (got < b.length) {
                int r = in.read(b, got, b.length - got);
                if (r < 0) break;
                got += r;
            }
            return new String(b, 0, got, "UTF8");
        } catch (Throwable t) {
            return "";
        } finally {
            try {
                if (in != null) in.close();
            } catch (Throwable t) {
                // nothing to do
            }
        }
    }

    /** the rest of the line key starts ("title="), "" when there is none */
    static String npValue(String text, String key) {
        int at = text.startsWith(key) ? 0 : text.indexOf("\\n".concat(key));
        if (at < 0) return "";
        at = at == 0 && text.startsWith(key) ? key.length() : at + 1 + key.length();
        int end = text.indexOf('\\n', at);
        return (end < 0 ? text.substring(at) : text.substring(at, end)).trim();
    }

    static int npNumber(String s) {
        try {
            return s.length() == 0 ? 0 : Integer.parseInt(s);
        } catch (Throwable t) {
            return 0;
        }
    }

    /** why null: airplayd's unduck; else wl's own (safety).'''))
ed('test/com/wlcp/hmi/TestCp.java',
   ('''        public void oemAppSelected(DSIListener given) {''', '''        public void nowPlaying(DSIListener given, String title, String artist, String album, int durationMs, int status, String app) {
            ev.add("cp nowPlaying " + title + "|" + artist + "|" + album + "|" + durationMs + "|" + status + "|" + app + (given == GIVEN ? " (given)" : ""));
        }

        public void oemAppSelected(DSIListener given) {'''),
   ('''        duckingSafety();
''', '''        duckingSafety();
        nowPlayingOverWifi();
'''),
   ('''    static void ducking() throws Exception {''', '''    static void nowPlayingOverWifi() throws Exception {
        java.io.File f = java.io.File.createTempFile("nowplaying", "");
        f.delete();
        CpRuntime.npFile = f.getPath();
        CpRuntime.npEvery = 0;
        Env e = new Env();
        e.rt.attach(false);
        e.write(UP_B);
        e.step();
        e.ev();
        java.nio.file.Files.write(f.toPath(), "v=1\\ntitle=Caf\\u00e9\\nartist=Bj\\u00f6rk\\nalbum=A\\napp=Music\\nstatus=1\\nduration=200000\\n".getBytes("UTF-8"));
        e.step();
        check(!e.ev().contains("cp nowPlaying"), "before startService: no song");
        e.start();
        String got = e.ev();
        e.cmds();
        e.step();
        got = got.concat(e.ev());
        check(got.contains("cp nowPlaying Caf\\u00e9|Bj\\u00f6rk|A|200000|1|Music (given)"), "the song to the HMI on the given listener: " + got);
        check(!e.logText().contains("Caf"), "no song text in the log");
        e.step();
        check(!e.ev().contains("cp nowPlaying"), "unchanged: not again");
        java.nio.file.Files.write(f.toPath(), "v=1\\ntitle=Caf\\u00e9\\nartist=Bj\\u00f6rk\\nalbum=A\\napp=Music\\nstatus=2\\nduration=200000\\n".getBytes("UTF-8"));
        e.step();
        check(e.ev().contains("cp nowPlaying Caf\\u00e9|Bj\\u00f6rk|A|200000|2|Music (given)"), "paused: sent again");
        f.delete();
        e.step();
        check(e.ev().contains("cp nowPlaying |||0|0| (given)"), "the file gone (session over): an empty song");
        java.nio.file.Files.write(f.toPath(), "title=x\\nstatus=9\\nduration=z\\n".getBytes("UTF-8"));
        e.step();
        check(e.ev().contains("cp nowPlaying x|||0|0| (given)"), "odd values: status and duration 0");
        f.delete();
        CpRuntime.npEvery = 1000L;
    }

    static void ducking() throws Exception {'''))
