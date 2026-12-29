"""page.py <source tree>: what the settings page shows. Fewer rows in plain words, and "CarPlay look": the steering wheel's side,
the car's icon and the name under it, applied by the guard (port/card.py). Run once, after hmi.py."""
import sys, os, shutil
root = sys.argv[1]+'/hmi/'
def ed(f, *rs):
    p = root+f; t = open(p).read()
    for a,b,*n in rs:
        if t.count(a) != (n[0] if n else 1): raise SystemExit('page.py: %d times in %s: %s' % (t.count(a),f,a))
        t = t.replace(a,b)
    open(p,'w').write(t)
S = 'src/com/wlcp/hmi/'
ed(S+'Texts.java',
   ('ROW_PHONES_SET = "Phones"','ROW_PHONES_SET = "Who can connect"'), ('"All phones"','"Any paired phone"'), ('"Default phone only"','"Phone used for calls"'),
   (' is not the default phone.',' is not the phone used for calls.'), ('"No default phone set - all phones allowed."','"No phone is used for calls: any may connect."'),
   ('OTHER_PAIRINGS = "Other CarPlay pairings: "','OTHER_PAIRINGS = "Other phones: "'), ('" more (see GEM status)"','" more"'),
   ('"GPL-3.0-or-later. Based on LIVI by Lasse Heitgres (github.com/f-io/LIVI)"','"GPL-3.0-or-later"'),
   ('    static final String ROW_RESTART =','''    static final String LICENCE_LIVI = "Based on LIVI by Lasse Heitgres (github.com/f-io/LIVI)";
    static final String ROW_LOOK = "CarPlay look", CHANGE = "Change";
    static final String ROW_DRIVE = "Steering wheel", ROW_ICON = "Car icon", ROW_NAME = "Name under the icon";
    static final String[] DRIVES = {"Right", "Left"}, ICONS = {"Volkswagen", "Car", "Own picture"};
    static final String ROW_BUTTONS = "Buttons", ROW_NAV = "NAV opens", ROW_PHONE_B = "PHONE opens", ROW_MEDIA_B = "MEDIA opens";
    static final String ROW_DOOM = "Doom", DOOM_PLAY = "Play", DOOM_STARTING = "Starting...", DOOM_PARK = "Handbrake on first",
            DOOM_NO_CAR = "Car data missing", DOOM_NO_GAME = "Game card not found", DOOM_FAILED = "Could not start";
    static final String[][] OPENS = {{"CarPlay maps", "CarPlay, last app", "Car's own map"},
        {"CarPlay Phone", "CarPlay, last app", "Car's own phone"}, {"CarPlay Music", "CarPlay, last app", "Car's own media"}};
    static final String CONFIRM_LOOK = "CarPlay restarts to show this.";
    static final String SEE_WHY = " - see why";
    static final String P_CONNECTED = "Connected", P_READY = "Ready", P_NO_BT = "Not on Bluetooth", P_BT_ONLY = "Bluetooth only", P_GOING = "Being forgotten";
    static final String ROW_RESTART ='''))
# three more keys; wlcpd and the guard's own parser pass over keys they don't know, and so does this one over values it doesn't
ed(S+'SettingsFile.java',
   ('K_PHONES = 2, K_HOTSPOT = 3;','''K_PHONES = 2, K_HOTSPOT = 3;
    /** Port to MU1427: drive=, icon= and icon_name=, read by the guard (g_look), and nav_button=, phone_button= and media_button=, read by Button. No key: the first value. */
    static final int K_DRIVE = 4, K_ICON = 5, K_NAME = 6, K_NAV = 7, K_PHONE = 8, K_MEDIA = 9, KEYS = 10;
    static final String[] LOOK_KEYS = {"drive", "icon", "icon_name", "nav_button", "phone_button", "media_button"};
    static final String[][] LOOK = {{"right", "left"}, {"vw", "car", "own"}, {"Volkswagen", "VW", "Golf", "GTI", "Car"}, {"carplay", "last", "car"}, {"carplay", "last", "car"}, {"carplay", "last", "car"}};
    final int[] look = {-1, -1, -1, -1, -1, -1};'''),
   ('''            } else if (k.equals("phones")) {''','''            } else if (lookKey(k) >= 0) {
                int j = lookKey(k);
                for (int x = 0; x < LOOK[j].length; x++) if (LOOK[j][x].equals(v)) look[j] = x;
            } else if (k.equals("phones")) {'''),
   ('''    private static int onOff(''','''    private static int lookKey(String k) {
        for (int j = 0; j < LOOK_KEYS.length; j++) if (LOOK_KEYS[j].equals(k)) return j;
        return -1;
    }

    private static int onOff('''),
   ('''    int value(int key, boolean btClientOn) {
''','''    int value(int key, boolean btClientOn) {
        if (key >= K_DRIVE) return look[key - K_DRIVE] < 0 ? 0 : look[key - K_DRIVE];
'''),
   ('''        return b.append('\\n').toString();''','''        for (int j = 0; j < look.length; j++) if (look[j] >= 0) b.append('\\n').append(LOOK_KEYS[j]).append('=').append(LOOK[j][look[j]]);
        return b.append('\\n').toString();'''),
   ('''                case K_PHONES: s.phonesDefault = value == 1; break;
''','''                case K_PHONES: s.phonesDefault = value == 1; break;
                case K_DRIVE: case K_ICON: case K_NAME: case K_NAV: case K_PHONE: case K_MEDIA: s.look[key - K_DRIVE] = value; break;
'''))
ed(S+'AppModel.java',
   ('VIEW_CONFIRM = 3, VIEW_CONSENT = 4;','VIEW_CONFIRM = 3, VIEW_CONSENT = 4, VIEW_LOOK = 5, VIEW_BUTTONS = 6;'),
   ('Q_RESTART = -2, Q_OFF = -3;','Q_RESTART = -2, Q_OFF = -3, Q_LOOK = -4;'),
   ('A_CONSENT = 5, A_CHOICE','A_CONSENT = 5, A_LOOK = 6, A_BUTTONS = 7, A_DOOM = 8, A_CHOICE'),
   ('writeFailed = new long[4];','writeFailed = new long[SettingsFile.KEYS];\n        /** icon.png is there: "Own picture" can be chosen. */\n        boolean ownIcon;\n        /** The game is on the unit (doom/). */\n        boolean doom;'),
   ('final int[] pending = {-1, -1, -1, -1};\n        final long[] pendingId = new long[4];','''final int[] pending = {-1, -1, -1, -1, -1, -1, -1, -1, -1, -1};
        final long[] pendingId = new long[SettingsFile.KEYS];
        /** VIEW_CONFIRM with Q_LOOK: the choice that waits for the answer. */
        int askKey, askValue;'''),
   ('for (int k = 0; k < 4; k++) {','for (int k = 0; k < SettingsFile.KEYS; k++) {'),
   (': view == VIEW_CONSENT ? Texts.TITLE_CONSENT',': view == VIEW_LOOK ? Texts.ROW_LOOK : view == VIEW_BUTTONS ? Texts.ROW_BUTTONS : view == VIEW_CONSENT ? Texts.TITLE_CONSENT'),
   ('''    static String[] choices(int key) {
        return key''','''    static String[] choices(int key, boolean ownIcon) {
        if (key == SettingsFile.K_DRIVE) return Texts.DRIVES;
        if (key == SettingsFile.K_ICON) return ownIcon ? Texts.ICONS : new String[] {Texts.ICONS[0], Texts.ICONS[1]};
        if (key >= SettingsFile.K_NAV) return Texts.OPENS[key - SettingsFile.K_NAV];
        if (key == SettingsFile.K_NAME) return SettingsFile.LOOK[2];
        return key'''),
   ('        return key == SettingsFile.K_PHONES ? value : value','        return key >= SettingsFile.K_DRIVE || key == SettingsFile.K_PHONES ? value : value'),
   ('        return key == SettingsFile.K_PHONES ? (index','        return key >= SettingsFile.K_DRIVE ? index : key == SettingsFile.K_PHONES ? (index'),
   ('        if (ui.view == VIEW_CONFIRM) return','''        if (ui.view == VIEW_LOOK) return new RowSpec[] {choice(s, ui, SettingsFile.K_DRIVE, Texts.ROW_DRIVE),
            choice(s, ui, SettingsFile.K_ICON, Texts.ROW_ICON), choice(s, ui, SettingsFile.K_NAME, Texts.ROW_NAME)};
        if (ui.view == VIEW_BUTTONS) return new RowSpec[] {choice(s, ui, SettingsFile.K_NAV, Texts.ROW_NAV),
            choice(s, ui, SettingsFile.K_PHONE, Texts.ROW_PHONE_B), choice(s, ui, SettingsFile.K_MEDIA, Texts.ROW_MEDIA_B)};
        if (ui.view == VIEW_CONFIRM) return'''),
   ('''        RowSpec[] out = new RowSpec[6];
        out[0] = new RowSpec(BUTTON, Texts.ROW_STATUS, r == null ? st : st.concat(" - ").concat(r), A_STATUS, null, -1);''','''        RowSpec[] out = new RowSpec[s.doom ? 7 : 6];
        if (s.doom) out[6] = new RowSpec(BUTTON, Texts.ROW_DOOM, Doom.text(), A_DOOM, null, -1);
        // half a row wide: the reason itself is on the status page
        String v = r == null || !s.status.present ? st : r == Texts.RESTARTING ? r : st.concat(Texts.SEE_WHY);
        out[0] = new RowSpec(BUTTON, Texts.ROW_STATUS, v, A_STATUS, null, -1);'''),
   ('''        out[2] = choice(s, ui, SettingsFile.K_AUTO, Texts.ROW_AUTO);
        out[3] = choice(s, ui, SettingsFile.K_PHONES, Texts.ROW_PHONES_SET);
        out[4] = choice(s, ui, SettingsFile.K_HOTSPOT, Texts.ROW_HOTSPOT);
        out[5] =''','''        out[2] = choice(s, ui, SettingsFile.K_PHONES, Texts.ROW_PHONES_SET);
        out[3] = new RowSpec(BUTTON, Texts.ROW_LOOK, Texts.CHANGE, A_LOOK, null, -1);
        out[4] = new RowSpec(BUTTON, Texts.ROW_BUTTONS, Texts.CHANGE, A_BUTTONS, null, -1);
        out[5] ='''),
   ('''        String[] items = choices(key);
        int sel = index(key, shown(s, ui, key));''','''        String[] items = choices(key, s.ownIcon);
        int sel = index(key, shown(s, ui, key));
        if (sel >= items.length) sel = 1;       // icon=own and the picture is gone: the guard takes the car'''),
   ('''        String n = s.peers == null ? "?" : String.valueOf(s.peers.length);
        String m = s.trusted == null ? "?" : String.valueOf(s.trusted.length);
        return "CarPlay ".concat(n).concat(", Bluetooth ").concat(m);''','''        return s.peers == null ? "?" : String.valueOf(s.peers.length);'''),
   ('return q == Q_RESTART ? Texts.CONFIRM_RESTART :','return q == Q_LOOK ? Texts.CONFIRM_LOOK : q == Q_RESTART ? Texts.CONFIRM_RESTART :'),
   ('return q == Q_RESTART ? Texts.RESTART :','return q == Q_RESTART || q == Q_LOOK ? Texts.RESTART :'),
   ('''        return new RowSpec[] {
            new RowSpec(TEXT, Texts.ROW_STATE, state(s), A_NONE, null, -1),
            new RowSpec(TEXT, Texts.ROW_PHONE, name, A_NONE, null, -1),
            new RowSpec(TEXT, Texts.ROW_REASON, r == null ? "-" : r, A_NONE, null, -1),
            new RowSpec(TEXT, Texts.ROW_VERSION, ver, A_NONE, null, -1),
            new RowSpec(TEXT, Texts.ROW_LICENCE, Texts.LICENCE_TEXT, A_NONE, null, -1),
            new RowSpec(BUTTON, Texts.ROW_RESTART, "", A_RESTART, null, -1)};
    }
''','''        String[] why = r == null ? new String[0] : wrap(r, 48);
        RowSpec[] out = new RowSpec[6 + why.length];
        int n = 0;
        out[n++] = new RowSpec(TEXT, Texts.ROW_STATE, state(s), A_NONE, null, -1);
        for (int i = 0; i < why.length; i++) out[n++] = new RowSpec(TEXT, why[i], "", A_NONE, null, -1);
        out[n++] = new RowSpec(TEXT, Texts.ROW_PHONE, name, A_NONE, null, -1);
        out[n++] = new RowSpec(BUTTON, Texts.ROW_RESTART, "", A_RESTART, null, -1);
        out[n++] = new RowSpec(TEXT, Texts.ROW_VERSION, ver, A_NONE, null, -1);
        out[n++] = new RowSpec(TEXT, Texts.ROW_LICENCE, Texts.LICENCE_TEXT, A_NONE, null, -1);
        out[n++] = new RowSpec(TEXT, Texts.LICENCE_LIVI, "", A_NONE, null, -1);
        return out;
    }

    /** A long text over rows of at most max characters, broken at blanks. */
    static String[] wrap(String t, int max) {
        java.util.Vector v = new java.util.Vector();
        while (t.length() > max) {
            int i = t.lastIndexOf(' ', max);
            if (i <= 0) i = max;
            v.addElement(t.substring(0, i));
            t = t.substring(i).trim();
        }
        v.addElement(t);
        String[] out = new String[v.size()];
        v.copyInto(out);
        return out;
    }
'''),
   # the car's internal consent list was one tap further: nothing in it to set, and hard to understand
   ('''        RowSpec[] p = phoneList(s, max - 1);
        RowSpec[] out = new RowSpec[p.length + 1];
        System.arraycopy(p, 0, out, 0, p.length);
        out[p.length] = new RowSpec(BUTTON, Texts.ROW_CONSENT, "", A_CONSENT, null, -1);
        return out;''','''        return phoneList(s, max);'''),
   ('''"+K more"
     *  (API 1, max 6: 4 and "+K more"); the last row is always the button to the factory CarPlay consent list (car
     *  2026-12-11). */''','''"+K more". */'''),
   ('more than max-1 rows: max-2','more than max rows: max-1'),
   ('"CP no  BT yes"','Texts.P_BT_ONLY'),
   ('''        String bt = s.trusted == null ? "?" : PhonesFile.listed(s.trusted, p.bt[j]) ? "yes" : "no";
        StringBuffer b = new StringBuffer(40).append("CP ").append(cp ? "yes" : "no").append("  BT ").append(bt);
        String hint = null;
''',''),
   ('            hint = "connected";\n        } else if (p.del[j]) {\n            hint = "forget now";\n        } else if (p.miss[j] > 0 && p.miss[j] < 3) {\n            hint = "forget ".concat(String.valueOf(p.miss[j])).concat("/3");\n        }\n        if (hint != null) b.append("  ").append(hint);\n        return b.toString();',
    '            return Texts.P_CONNECTED;\n        }\n        if (p.del[j] || p.miss[j] > 0 && p.miss[j] < 3) return Texts.P_GOING;\n        if (!cp) return Texts.P_BT_ONLY;\n        return s.trusted != null && !PhonesFile.listed(s.trusted, p.bt[j]) ? Texts.P_NO_BT : Texts.P_READY;'))
ed(S+'AppRuntime.java',
   ('        s.btClientOn = new File(pdir, "BT_CLIENT_ON").exists();\n','        s.btClientOn = new File(pdir, "BT_CLIENT_ON").exists();\n        s.ownIcon = new File(pdir, "icon.png").exists();\n        s.doom = Doom.installed(pdir);\n'),
   ('        s.btClientOn = o.btClientOn;\n','        s.btClientOn = o.btClientOn;\n        s.ownIcon = o.ownIcon;\n        s.doom = o.doom;\n'),
   ('s.writeFailed, 0, 4)','s.writeFailed, 0, SettingsFile.KEYS)'))
ed(S+'AppView.java',
   ('        } else if (action == AppModel.A_CONSENT) {','        } else if (action == AppModel.A_LOOK || action == AppModel.A_BUTTONS) {\n            ui.view = action == AppModel.A_LOOK ? AppModel.VIEW_LOOK : AppModel.VIEW_BUTTONS;\n            show();\n        } else if (action == AppModel.A_DOOM) {\n            Doom.start();\n            show();\n        } else if (action == AppModel.A_CONSENT) {'),
   ('''            long seq = System.currentTimeMillis() % 999999999L + 1;
            ui.restartSeq = seq;
            ui.restartAt = System.currentTimeMillis();
            rt.enqueueRestart(seq);
''','''            restart();
        } else if (action == AppModel.Q_LOOK) {
            setChoice(ui.askKey, ui.askValue);
            restart();
'''),
   ('''    /** An item of a drop-down was tapped. */''','''    private void restart() {
        long seq = System.currentTimeMillis() % 999999999L + 1;
        ui.restartSeq = seq;
        ui.restartAt = System.currentTimeMillis();
        rt.enqueueRestart(seq);
    }

    /** An item of a drop-down was tapped. */'''),
   ('key < 0 || key > 3','key < 0 || key >= SettingsFile.KEYS'),
   ('''        setChoice(key, value);
        show();
''','''        // the phone is told the look when it connects: the receiver starts again, asked first while CarPlay runs
        if (key >= SettingsFile.K_DRIVE && key < SettingsFile.K_NAV && s.status.present) {
            if (s.status.state.equals("connected")) {
                ui.askKey = key;
                ui.askValue = value;
                ask(AppModel.Q_LOOK);
                return;
            }
            setChoice(key, value);
            restart();
            show();
            return;
        }
        setChoice(key, value);
        show();
'''))

# ---- the project's tests with these rows, and the new page
CON = ', "CarPlay consent list (car)="'
ed('test/com/wlcp/hmi/TestApp.java',
   ('"Off - Wireless CarPlay is not running."','"Off"'),
      ('''            check(m[2].label.equals("Connect automatically") && m[2].value.equals("Off"), "auto: no key, no marker = Off");
            check(m[3].value.equals("All phones") && m[4].value.equals("On"), "phones, hotspot defaults");
            check(m[5].label.equals("Paired phones") && m[5].value.equals("CarPlay 0, Bluetooth ?"), "paired row");''',
    '''            check(m[2].label.equals("Who can connect") && m[2].value.equals("Any paired phone"), "phones default");
            check(m[3].label.equals("CarPlay look") && m[3].kind == AppModel.BUTTON, "look row");
            check(m[4].label.equals("Buttons") && m[4].kind == AppModel.BUTTON, "buttons row");
            check(m[5].label.equals("Paired phones") && m[5].value.equals("0"), "paired row");'''),
   ('''            check(st.length == 6 && st[5].kind == AppModel.BUTTON && st[5].label.equals("Restart wireless CarPlay"), "restart row");
            check(st[4].kind == AppModel.TEXT && st[4].label.equals("Licence") && st[4].value.equals("GPL-3.0-or-later. Based on LIVI by Lasse Heitgres (github.com/f-io/LIVI)"), "licence row (LIVI 7(b) notice)");
            check(st[1].value''','''            int w = c[0] == null ? 1 : 0;      // no service: the reason is a row of its own
            check(st.length == 6 + w && st[2 + w].kind == AppModel.BUTTON && st[2 + w].label.equals("Restart wireless CarPlay"), "restart row");
            check(texts(st).subList(4 + w, 6 + w).equals(List.of("Licence=GPL-3.0-or-later", "Based on LIVI by Lasse Heitgres (github.com/f-io/LIVI)=")), "licence rows (LIVI 7(b) notice)");
            check(st[1 + w].value'''),
   ('List.of("No phones known yet="'+CON+')','List.of("No phones known yet=")',2),
   ('"Waiting for phone - Car Wi-Fi hotspot is off."), "error after state");','''"Waiting for phone - see why"), "error after state");
        ui.view = AppModel.VIEW_STATUS;
        check(texts(AppModel.rows(e, ui, now)).get(1).equals("Car Wi-Fi hotspot is off.="), "the reason on the status page");
        ui.view = AppModel.VIEW_MAIN;
        String longest = Texts.error("E_UNKNOWN_PEER", null);
        String[] rows = AppModel.wrap(longest, 48);
        for (String x : rows) check(x.length() > 0 && x.length() <= 48, "wrapped row " + x);
        check(String.join(" ", rows).equals(longest) && AppModel.wrap("x".repeat(50), 48).length == 2, "wrap keeps every word");'''),
   ('Anna is not the default phone.','Anna is not the phone used for calls.'),
   ('        check(AppModel.rows(s, ui, now)[2].value.equals("On"), "auto: marker = On");\n','        check(AppModel.shown(s, ui, SettingsFile.K_AUTO) == 1, "auto: marker = On");\n'),
   ('"Waiting for phone - Settings could not be saved."','"Waiting for phone - see why"'),
   ('List.of("My iPhone=CP yes  BT yes  connected", "Phone ..:BB=CP no  BT no  forget now",\n                "Phone ..:55=CP yes  BT yes  forget 1/3", "Other CarPlay pairings: 1="'+CON+')',
    'List.of("My iPhone=Connected", "Phone ..:BB=Being forgotten",\n                "Phone ..:55=Being forgotten", "Other phones: 1=")'),
   ('        check(AppModel.rows(s, ui, 0)[4].kind == AppModel.BUTTON && AppModel.rows(s, ui, 0)[4].action == AppModel.A_CONSENT, "consent button");\n',''),
   ('AppModel.rows(s, ui, 0)[5].value.equals("CarPlay 3, Bluetooth 2")','AppModel.rows(s, ui, 0)[5].value.equals("3")'),
   ('t.get(4).equals("+7 more (see GEM status)=") && t.get(5).equals("CarPlay consent list (car)=")','t.get(5).equals("+6 more=")'),
   ('t.size() == 12 && t.get(0).startsWith("Phone ..:07=")','t.size() == 11 && t.get(0).startsWith("Phone ..:07=")'),
   ('t.get(10).equals("Other CarPlay pairings: 3=")\n                && t.get(11).equals("CarPlay consent list (car)=")','t.get(10).equals("Other phones: 3=")'),
   ('"Phone ..:10=CP no  BT yes")\n                && t.get(22).equals("+7 more (see GEM status)=") && t.get(23).equals("CarPlay consent list (car)=")','"Phone ..:10=Bluetooth only")\n                && t.get(23).equals("+6 more=")'),
   ('List.of("Phone ..:E3=CP no  BT yes", "Phone ..:00=CP no  BT yes",\n                "Other CarPlay pairings: 3="'+CON+')','List.of("Phone ..:E3=Bluetooth only", "Phone ..:00=Bluetooth only",\n                "Other phones: 3=")'),
   ('List.of("My iPhone=CP yes  BT yes  connected", "Phone ..:56=CP no  BT yes"'+CON+')','List.of("My iPhone=Connected", "Phone ..:56=Bluetooth only")'),
   ('List.of("My iPhone=CP yes  BT ?  connected"'+CON+')','List.of("My iPhone=Connected")'),
   ('''        s.trusted = new String[] {"02:00:00:00:10:E3", "55:44:33:22:11:00"};
        s.peers = null;''','''        s.status = StatusFile.parse("v=1\\nhb=1\\nstate=waiting\\nname=-\\n".getBytes());
        s.trusted = new String[] {"02:00:00:00:10:E3", "55:44:33:22:11:00"};
        check(texts(AppModel.rows(s, ui, 0)).get(0).equals("My iPhone=Ready"), "paired both ways: ready");
        s.trusted = new String[] {"55:44:33:22:11:00"};
        check(texts(AppModel.rows(s, ui, 0)).get(0).equals("My iPhone=Not on Bluetooth"), "gone from the car's Bluetooth");
        s.trusted = new String[] {"02:00:00:00:10:E3", "55:44:33:22:11:00"};
        s.peers = null;'''),
   ('AppModel.rows(s, ui, 0)[5].value.equals("CarPlay ?, Bluetooth 2")','AppModel.rows(s, ui, 0)[5].value.equals("?")'),
   ('t.size() == 9 && t.get(8).equals("CarPlay consent list (car)=")\n                && ','t.size() == 8 && '),
   ('        p.tap(8);\n        check(p.title.equals("CarPlay consent list"), "api 2: consent button is row 8");\n',''),
   ('''        // the consent list: no factory SI on the host -> "Not available yet"; back returns to the phones page
        p.tap(1);
        check(p.title.equals("CarPlay consent list") && p.texts().equals(List.of("Not available yet=")) && p.open, "consent view on the host");
        p.goBack();
        check(p.title.equals("Paired phones"), "back from the consent list to the phones page");
''',''),
   ('        // the phones setting without a question\n        p.tap(3);','        // the phones setting without a question\n        p.tap(2);'),
   ('p.rows.get(3).value.equals("Default phone only")','p.rows.get(2).value.equals("Phone used for calls")'),
   ('        p.tap(4);\n        p.choice = null;','''        p.tap(2);
        p.choice = null;
        // the look: asked while CarPlay runs; a choice is a write and then a restart
        p.tap(3);
        check(p.title.equals("CarPlay look") && p.texts().equals(List.of("Steering wheel=Right", "Car icon=Volkswagen", "Name under the icon=Volkswagen")), "look page " + p.texts());
        p.tap(1);
        check(p.items.length == 2, "no own picture on the unit: not offered");
        p.pick(1);
        check(p.note.equals("CarPlay restarts to show this.") && p.rows.size() <= 4, "asked first");
        p.goBack();
        check(p.title.equals("CarPlay look") && p.rows.get(1).value.equals("Volkswagen") && !new File(d[1], "reset.request").exists(), "not now: nothing changed");
        put(d[0], "icon.png", "x");
        waitFor(() -> rt3.snapshot().ownIcon, "own picture seen");
        h.cb(e::refresh);
        p.tap(1);
        check(p.items.length == 3 && p.items[2].equals("Own picture"), "own picture offered");
        p.pick(2);
        p.okay();
        check(p.title.equals("CarPlay look") && p.rows.get(1).value.equals("Own picture"), "chosen");
        waitFor(() -> new File(d[1], "reset.request").exists() && rt3.snapshot().writeDone == 3, "restart requested");
        check(get(d[0], "settings").endsWith("hotspot_start=on\\nicon=own\\n"), "icon=own saved: " + get(d[0], "settings"));
        p.tap(0);
        p.pick(1);
        p.okay();
        p.tap(2);
        p.pick(3);
        p.okay();
        waitFor(() -> rt3.snapshot().writeDone == 5, "both written");
        check(get(d[0], "settings").contains("phones=default\\n") && get(d[0], "settings").endsWith("drive=left\\nicon=own\\nicon_name=GTI\\n"), "all three, the rest kept");
        SettingsFile odd = SettingsFile.parse("v=1\\ndrive=up\\nicon=\\nicon_name=x\\n".getBytes());
        check(odd.ok && odd.value(SettingsFile.K_DRIVE, false) == 0 && odd.value(SettingsFile.K_NAME, false) == 0, "unknown look values: the defaults, not damaged");
        put(d[1], "reset.result", "v=1\\nseq=" + get(d[1], "reset.request").replaceAll("(?s).*seq=(\\\\d+).*", "$1") + "\\nresult=ok\\n");
        waitFor(() -> rt3.snapshot().resetDone > 0, "answered");
        h.cb(e::refresh);
        new File(d[1], "reset.request").delete();
        p.goBack();'''),
   ('        // restart\n        p.tap(0);\n        p.tap(5);','        // restart\n        p.tap(0);\n        p.tap(2);'),
   ('        p.tap(5);\n        p.goBack();\n        check(p.title.equals("Wireless CarPlay status"), "back','        p.tap(2);\n        p.goBack();\n        check(p.title.equals("Wireless CarPlay status"), "back'),
   ('        p.tap(5);\n        p.okay();\n        check(p.texts().get(2).equals("Reason=Restarting...")','        p.tap(2);\n        p.okay();\n        check(p.texts().get(1).equals("Restarting...=")'),
   ('p.texts().get(2).equals("Reason=-"), "restart answered"','p.texts().get(1).equals("Phone=iPhone"), "restart answered"'),
   ('        // restart\n        p.tap(0);\n','        // the buttons: saved, no restart, no question\n        p.tap(4);\n        check(p.title.equals("Buttons") && p.texts().equals(List.of("NAV opens=CarPlay maps", "PHONE opens=CarPlay Phone", "MEDIA opens=CarPlay Music")), "buttons page " + p.texts());\n        p.tap(0);\n        p.pick(2);\n        check(p.note == null && p.rows.get(0).value.equals("Car\'s own map"), "at once");\n        p.tap(2);\n        check(p.items.length == 3, "three choices");\n        p.pick(1);\n        waitFor(() -> rt3.snapshot().writeDone == 7, "buttons written");\n        check(get(d[0], "settings").endsWith("nav_button=car\\nmedia_button=last\\n") && !new File(d[1], "reset.request").exists(), "saved, no restart");\n        p.goBack();\n        // restart\n        p.tap(0);\n'))

# ---- the car's buttons (wireless/hmi)
for f in ('Doom.java','Buttons.java','Button.java','UiOnce.java','CarPlayApps.java','CarRecorder.java','Knob.java'): shutil.copyfile(os.path.join(os.path.dirname(os.path.abspath(__file__)),'..','hmi',f), root+S+f)
ed(S+'WlHook.java', ("""        try {
            Class.forName("cpnav.WirelessRoute")""", """        try {
            Buttons.start();
        } catch (Throwable t) {
            // the buttons stay the factory's
        }
        try {
            CarRecorder.start();
        } catch (Throwable t) {
            // no car data recordings
        }
        try {
            Class.forName("cpnav.WirelessRoute")"""))
ed(S+'WlRuntime.java', ('    private void log(String text) {','    static void note(String text) {\n        WlRuntime r = instance();\n        r.log(text);\n    }\n\n    private void log(String text) {'))

# ---- "Cluster": the car's speed on the cluster's street line during a CarPlay route (cluster_speed=, read by the cluster
# add-on, cluster/overlay/src/cpnav/ClusterSpeed.java). Saved at once; the cluster add-on reads the file again within a second.
ed(S+'SettingsFile.java',
   ('K_MEDIA = 9, KEYS = 10;','K_MEDIA = 9, K_SPEED = 10, KEYS = 11;'),
   ('"nav_button", "phone_button", "media_button"};','"nav_button", "phone_button", "media_button", "cluster_speed"};'),
   ('{"carplay", "last", "car"}, {"carplay", "last", "car"}};','{"carplay", "last", "car"}, {"carplay", "last", "car"}, {"off", "front", "instead"}};'),
   ('final int[] look = {-1, -1, -1, -1, -1, -1};','final int[] look = {-1, -1, -1, -1, -1, -1, -1};'),
   ('case K_NAV: case K_PHONE: case K_MEDIA: s.look','case K_NAV: case K_PHONE: case K_MEDIA: case K_SPEED: s.look'))
ed(S+'Texts.java',
   ('    static final String ROW_RESTART =','''    static final String ROW_CLUSTER = "Cluster", ROW_SPEED = "Speed on the cluster";
    static final String[] SPEEDS = {"Off", "Before the street name", "Instead of the street name"};
    static final String ROW_RESTART ='''))
ed(S+'AppModel.java',
   ('VIEW_LOOK = 5, VIEW_BUTTONS = 6;','VIEW_LOOK = 5, VIEW_BUTTONS = 6, VIEW_CLUSTER = 7;'),
   ('A_DOOM = 8, A_CHOICE','A_DOOM = 8, A_CLUSTER = 9, A_CHOICE'),
   ('final int[] pending = {-1, -1, -1, -1, -1, -1, -1, -1, -1, -1};','final int[] pending = {-1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1};'),
   (': view == VIEW_BUTTONS ? Texts.ROW_BUTTONS :',': view == VIEW_BUTTONS ? Texts.ROW_BUTTONS : view == VIEW_CLUSTER ? Texts.ROW_CLUSTER :'),
   ('        if (key >= SettingsFile.K_NAV) return Texts.OPENS','        if (key == SettingsFile.K_SPEED) return Texts.SPEEDS;\n        if (key >= SettingsFile.K_NAV) return Texts.OPENS'),
   ('        if (ui.view == VIEW_CONFIRM) return','        if (ui.view == VIEW_CLUSTER) return new RowSpec[] {choice(s, ui, SettingsFile.K_SPEED, Texts.ROW_SPEED)};\n        if (ui.view == VIEW_CONFIRM) return'),
   ('''        RowSpec[] out = new RowSpec[s.doom ? 7 : 6];
        if (s.doom) out[6] = new RowSpec(BUTTON, Texts.ROW_DOOM, Doom.text(), A_DOOM, null, -1);''','''        RowSpec[] out = new RowSpec[s.doom ? 8 : 7];
        out[6] = new RowSpec(BUTTON, Texts.ROW_CLUSTER, Texts.CHANGE, A_CLUSTER, null, -1);
        if (s.doom) out[7] = new RowSpec(BUTTON, Texts.ROW_DOOM, Doom.text(), A_DOOM, null, -1);'''))
ed(S+'AppView.java',
   ('''        } else if (action == AppModel.A_DOOM) {''','''        } else if (action == AppModel.A_CLUSTER) {
            ui.view = AppModel.VIEW_CLUSTER;
            show();
        } else if (action == AppModel.A_DOOM) {'''))
ed('test/com/wlcp/hmi/TestApp.java',
   ('''            check(m[5].label.equals("Paired phones") && m[5].value.equals("0"), "paired row");''','''            check(m[5].label.equals("Paired phones") && m[5].value.equals("0"), "paired row");
            check(m[6].label.equals("Cluster") && m[6].kind == AppModel.BUTTON, "cluster row");'''),
   ('''        check(p.title.equals("Paired phones") && t.size() == 8 && !String.join(",", t).contains("more"), "api 2: all phones on one page " + t);
''','''        check(p.title.equals("Paired phones") && t.size() == 8 && !String.join(",", t).contains("more"), "api 2: all phones on one page " + t);
        // the cluster (on the scrolling page only): the speed before the street name, saved at once, no restart
        p.goBack();
        p.tap(6);
        check(p.title.equals("Cluster") && p.texts().equals(List.of("Speed on the cluster=Off")), "api 2: cluster page " + p.texts());
        p.tap(0);
        check(p.items.length == 3 && p.items[1].equals("Before the street name"), "api 2: three choices for the speed");
        p.pick(1);
        waitFor(() -> rt.snapshot().writeDone == 1, "api 2: speed written");
        check(get(d[0], "settings").endsWith("cluster_speed=front\\n") && !new File(d[1], "reset.request").exists() && p.rows.get(0).value.equals("Before the street name"), "api 2: speed saved, no restart");
'''))
ed('test/com/wlcp/hmi/TestApp.java',
   ('check(m.length == 6 && m[0].value.equals(c[3])','check(m.length == 7 && m[0].value.equals(c[3])'),
   ('check(p.rows.size() == 6, "api 2: main page unchanged");','check(p.rows.size() == 7, "api 2: main page with the Cluster row");'))

# ---- "Home screen": a page of two choices for the new look: Layout (home_gauges=, read when Home is built, so from the
# next restart: Classic, Gauge strip, Gauge dials, Sport) and Theme (theme=, read by the new look's screens within two
# seconds: Night, Sakura, Neon, Daylight, Racing; docs/look.md). Saved at once, no question.
ed(S+'SettingsFile.java',
   ('K_SPEED = 10, KEYS = 11;','K_SPEED = 10, K_HOME = 11, K_THEME = 12, KEYS = 13;'),
   ('"media_button", "cluster_speed"};','"media_button", "cluster_speed", "home_gauges", "theme"};'),
   ('{"off", "front", "instead"}};','{"off", "front", "instead"}, {"classic", "strip", "dials", "sport"}, {"night", "sakura", "neon", "daylight", "racing"}};'),
   ('final int[] look = {-1, -1, -1, -1, -1, -1, -1};','final int[] look = {-1, -1, -1, -1, -1, -1, -1, -1, -1};'),
   ('case K_MEDIA: case K_SPEED: s.look','case K_MEDIA: case K_SPEED: case K_HOME: case K_THEME: s.look'))
ed(S+'Texts.java',
   ('    static final String ROW_RESTART =',
    '    static final String ROW_HOME = "Home screen", ROW_LAYOUT = "Layout", ROW_THEME = "Theme";\n'
    '    static final String[] HOMES = {"Classic", "Gauge strip", "Gauge dials", "Sport"};\n'
    '    static final String[] THEMES = {"Night", "Sakura", "Neon", "Daylight", "Racing"};\n'
    '    static final String ROW_RESTART ='))
ed(S+'AppModel.java',
   ('VIEW_BUTTONS = 6, VIEW_CLUSTER = 7;','VIEW_BUTTONS = 6, VIEW_CLUSTER = 7, VIEW_HOME = 8;'),
   ('A_CLUSTER = 9, A_CHOICE = 10;','A_CLUSTER = 9, A_HOME = 10, A_CHOICE = 11;'),
   ('final int[] pending = {-1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1};','final int[] pending = {-1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1};'),
   (': view == VIEW_CLUSTER ? Texts.ROW_CLUSTER :',': view == VIEW_CLUSTER ? Texts.ROW_CLUSTER : view == VIEW_HOME ? Texts.ROW_HOME :'),
   ('        if (key == SettingsFile.K_SPEED) return Texts.SPEEDS;',
    '        if (key == SettingsFile.K_SPEED) return Texts.SPEEDS;\n'
    '        if (key == SettingsFile.K_HOME) return Texts.HOMES;\n'
    '        if (key == SettingsFile.K_THEME) return Texts.THEMES;'),
   ('        if (ui.view == VIEW_CLUSTER) return',
    '        if (ui.view == VIEW_HOME) return new RowSpec[] {choice(s, ui, SettingsFile.K_HOME, Texts.ROW_LAYOUT),\n'
    '            choice(s, ui, SettingsFile.K_THEME, Texts.ROW_THEME)};\n'
    '        if (ui.view == VIEW_CLUSTER) return'),
   ('        RowSpec[] out = new RowSpec[s.doom ? 8 : 7];\n'
    '        out[6] = new RowSpec(BUTTON, Texts.ROW_CLUSTER, Texts.CHANGE, A_CLUSTER, null, -1);\n'
    '        if (s.doom) out[7] =',
    '        RowSpec[] out = new RowSpec[s.doom ? 9 : 8];\n'
    '        out[6] = new RowSpec(BUTTON, Texts.ROW_CLUSTER, Texts.CHANGE, A_CLUSTER, null, -1);\n'
    '        out[7] = new RowSpec(BUTTON, Texts.ROW_HOME, Texts.CHANGE, A_HOME, null, -1);\n'
    '        if (s.doom) out[8] ='))
ed(S+'AppView.java',
   ('        } else if (action == AppModel.A_CLUSTER) {',
    '        } else if (action == AppModel.A_HOME) {\n'
    '            ui.view = AppModel.VIEW_HOME;\n'
    '            show();\n'
    '        } else if (action == AppModel.A_CLUSTER) {'))
ed('test/com/wlcp/hmi/TestApp.java',
   ('check(m.length == 7 && m[0].value.equals(c[3])','check(m.length == 8 && m[0].value.equals(c[3])'),
   ('check(p.rows.size() == 7, "api 2: main page with the Cluster row");','check(p.rows.size() == 8, "api 2: main page with the Cluster and Home screen rows");'),
   ('"api 2: speed saved, no restart");\n',
    '"api 2: speed saved, no restart");\n'
    '        // the home screen: a page of two choices, layout and theme, saved at once, no question\n'
    '        p.goBack();\n'
    '        check(p.rows.get(7).label.equals("Home screen"), "api 2: home screen row");\n'
    '        p.tap(7);\n'
    '        check(p.title.equals("Home screen") && p.texts().equals(List.of("Layout=Classic", "Theme=Night")), "api 2: home screen page " + p.texts());\n'
    '        p.tap(0);\n'
    '        check(p.items.length == 4 && p.items[3].equals("Sport"), "api 2: four layouts");\n'
    '        p.pick(3);\n'
    '        waitFor(() -> rt.snapshot().writeDone == 2, "api 2: layout written");\n'
    '        p.tap(1);\n'
    '        check(p.items.length == 5 && p.items[1].equals("Sakura"), "api 2: five themes");\n'
    '        p.pick(1);\n'
    '        waitFor(() -> rt.snapshot().writeDone == 3, "api 2: theme written");\n'
    '        check(get(d[0], "settings").endsWith("home_gauges=sport\\ntheme=sakura\\n") && !new File(d[1], "reset.request").exists()\n'
    '            && p.texts().equals(List.of("Layout=Sport", "Theme=Sakura")), "api 2: layout and theme saved, no restart " + p.texts());\n'))

# ---- the right knob in CarPlay (wireless/hmi/Knob.java): knob_press=, knob_hold= and knob_turn=, three more rows on the Buttons
# page. Saved at once; a choice that turns CarPlay's own knob control on or off (carplay) restarts the receiver like the look,
# since the guard (g_look, port/card.py) announces airplayd's knob to the phone only then
ed(S+'SettingsFile.java',
   ('K_THEME = 12, KEYS = 13;','K_THEME = 12, K_KPRESS = 13, K_KHOLD = 14, K_KTURN = 15, KEYS = 16;'),
   ('"home_gauges", "theme"};','"home_gauges", "theme", "knob_press", "knob_hold", "knob_turn"};'),
   ('{"night", "sakura", "neon", "daylight", "racing"}};','{"night", "sakura", "neon", "daylight", "racing"},\n'
    '        {"playpause", "siri", "next", "prev", "nowplaying", "maps", "phone", "carplay", "off"},\n'
    '        {"siri", "playpause", "next", "prev", "nowplaying", "maps", "phone", "off"}, {"tracks", "carplay", "off"}};'),
   ('final int[] look = {-1, -1, -1, -1, -1, -1, -1, -1, -1};','final int[] look = {-1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1};'),
   ('case K_HOME: case K_THEME: s.look','case K_HOME: case K_THEME: case K_KPRESS: case K_KHOLD: case K_KTURN: s.look'))
ed(S+'Texts.java',
   ('    static final String ROW_RESTART =',
    '    static final String ROW_KPRESS = "Right knob press", ROW_KHOLD = "Right knob hold", ROW_KTURN = "Right knob turn";\n'
    '    static final String[] KNOB_PRESS = {"Play / pause", "Siri", "Next track", "Previous track", "Now Playing", "CarPlay maps",\n'
    '        "CarPlay Phone", "Select in CarPlay", "Nothing"};\n'
    '    static final String[] KNOB_HOLD = {"Siri", "Play / pause", "Next track", "Previous track", "Now Playing", "CarPlay maps",\n'
    '        "CarPlay Phone", "Nothing"};\n'
    '    static final String[] KNOB_TURN = {"Next / previous track", "Move in CarPlay", "Nothing"};\n'
    '    static final String ROW_RESTART ='))
ed(S+'AppModel.java',
   ('final int[] pending = {-1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1};','final int[] pending = {-1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1};'),
   ('        if (key == SettingsFile.K_HOME) return Texts.HOMES;',
    '        if (key == SettingsFile.K_KPRESS) return Texts.KNOB_PRESS;\n'
    '        if (key == SettingsFile.K_KHOLD) return Texts.KNOB_HOLD;\n'
    '        if (key == SettingsFile.K_KTURN) return Texts.KNOB_TURN;\n'
    '        if (key == SettingsFile.K_HOME) return Texts.HOMES;'),
   ('            choice(s, ui, SettingsFile.K_PHONE, Texts.ROW_PHONE_B), choice(s, ui, SettingsFile.K_MEDIA, Texts.ROW_MEDIA_B)};',
    '            choice(s, ui, SettingsFile.K_PHONE, Texts.ROW_PHONE_B), choice(s, ui, SettingsFile.K_MEDIA, Texts.ROW_MEDIA_B),\n'
    '            choice(s, ui, SettingsFile.K_KPRESS, Texts.ROW_KPRESS), choice(s, ui, SettingsFile.K_KHOLD, Texts.ROW_KHOLD),\n'
    '            choice(s, ui, SettingsFile.K_KTURN, Texts.ROW_KTURN)};'),
   ('    static int valueOf(int key, int index) {',
    '    /** A knob choice that turns CarPlay\'s own knob control on or off: the phone learns of the knob when it connects. */\n'
    '    static boolean knobRestart(Snapshot s, Ui ui, int key, int value) {\n'
    '        if (key != SettingsFile.K_KPRESS && key != SettingsFile.K_KTURN) return false;\n'
    '        return knobCarPlay(key, value) != knobCarPlay(key, shown(s, ui, key));\n'
    '    }\n'
    '\n'
    '    static boolean knobCarPlay(int key, int value) {\n'
    '        String[] w = SettingsFile.LOOK[key - SettingsFile.K_DRIVE];\n'
    '        return value >= 0 && value < w.length && w[value].equals("carplay");\n'
    '    }\n'
    '\n'
    '    static int valueOf(int key, int index) {'))
ed(S+'AppView.java',
   ('        if (key >= SettingsFile.K_DRIVE && key < SettingsFile.K_NAV && s.status.present) {',
    '        if ((key >= SettingsFile.K_DRIVE && key < SettingsFile.K_NAV || AppModel.knobRestart(s, ui, key, value)) && s.status.present) {'))
ed(S+'StandIn.java',
   ('''            String c = buttonCommand(button, state);
            if (c != null) cmd(c);''','''            if (button == BUTTON_SELECT) {
                // the right knob's press: what the Buttons page says (Knob), on the release
                boolean pressed = state == BUTTONSTATE_PRESSED;
                String k = pressed || state == BUTTONSTATE_RELEASED ? Knob.select(pressed, System.currentTimeMillis()) : null;
                if (k != null && cmd(k)) note("right knob press -> ".concat(k));
                return;
            }
            String c = buttonCommand(button, state);
            if (c != null) cmd(c);'''),
   ('''            int n = steps < -127 ? -127 : steps > 127 ? 127 : steps;
            cmd("knob rotate ".concat(String.valueOf(n)));''','''            String k = Knob.turn(steps, System.currentTimeMillis());
            if (k != null) cmd(k);'''))
ed('test/com/wlcp/hmi/TestCp.java',
   ('''    public static void main(String[] args) throws Exception {
''','''    public static void main(String[] args) throws Exception {
        // the right knob as upstream had it (CarPlay's own knob control); knobChoices tries the others
        java.io.File kd = java.nio.file.Files.createTempDirectory("knob").toFile();
        AppRuntime.persistDir = kd.getPath();
        knobSettings("knob_press=carplay\\nknob_turn=carplay\\n");
'''),
   ('''        nowPlayingOverWifi();
''','''        nowPlayingOverWifi();
        knobChoices();
'''),
   ('"button home; knob down; knob up; siri down; siri up;','"button home; knob press; siri down; siri up;'),
   ('''    static void nowPlayingOverWifi() throws Exception {''','''    static void knobSettings(String lines) throws Exception {
        java.nio.file.Files.write(new java.io.File(AppRuntime.persistDir, "settings").toPath(), ("v=1\\nseq=1\\n" + lines).getBytes("UTF-8"));
        Knob.reset();
    }

    static void knobChoices() throws Exception {
        // no knob keys: press = play / pause, hold = Siri, turn = tracks (one at most every 300 ms)
        knobSettings("");
        check(Knob.select(false, 50) == null, "knob: a release without its press sends nothing");
        check(Knob.select(true, 0) == null && "button playpause".equals(Knob.select(false, 100)), "knob: press = play / pause");
        check(Knob.select(true, 1000) == null && "button siri".equals(Knob.select(false, 1000 + Knob.HOLD_MS)), "knob: hold = Siri");
        check("button next".equals(Knob.turn(1, 5000)) && Knob.turn(3, 5100) == null && "button prev".equals(Knob.turn(-1, 5400)),
                "knob: turn = tracks, one per 300 ms");
        // other choices
        knobSettings("knob_press=maps\\nknob_hold=off\\nknob_turn=off\\n");
        check(Knob.select(true, 0) == null && "showui maps:".equals(Knob.select(false, 10)), "knob: press = maps");
        check(Knob.select(true, 20) == null && Knob.select(false, 2000) == null && Knob.turn(1, 2100) == null, "knob: off = nothing");
        knobSettings("knob_press=nowplaying\\nknob_hold=phone\\nknob_turn=carplay\\n");
        check(Knob.select(true, 0) == null && "showui nowplaying:".equals(Knob.select(false, 1)), "knob: press = Now Playing");
        check(Knob.select(true, 10) == null && "showui mobilephone:".equals(Knob.select(false, 900)), "knob: hold = phone");
        check("knob rotate 127".equals(Knob.turn(400, 1000)) && "knob rotate -2".equals(Knob.turn(-2, 1001)), "knob: turn in CarPlay, clamped");
        check(Knob.command("nonsense") == null && "button prev".equals(Knob.command("prev")) && "button next".equals(Knob.command("next")),
                "knob: action words");
        knobSettings("knob_press=bogus\\n");
        check(Knob.select(true, 0) == null && "button playpause".equals(Knob.select(false, 1)), "knob: a word it does not know = the first");
        // the file is read again at most every 2 s
        Knob.select(true, 0);
        Knob.select(false, 1);
        java.nio.file.Files.write(new java.io.File(AppRuntime.persistDir, "settings").toPath(), "v=1\\nseq=1\\nknob_press=siri\\n".getBytes("UTF-8"));
        check(Knob.select(true, 500) == null && "button playpause".equals(Knob.select(false, 501)), "knob: not read again within 2 s");
        check(Knob.select(true, 2500) == null && "button siri".equals(Knob.select(false, 2501)), "knob: read again after 2 s");
        // through the stand-in: the press goes out on the release and is logged
        knobSettings("knob_press=siri\\nknob_turn=tracks\\n");
        Env e = new Env();
        e.rt.attach(false);
        e.write(UP_B);
        e.step();
        e.start();
        e.ev();
        e.cmds();
        StandIn s = e.standIn();
        s.postButtonEvent(DSICarplay.BUTTON_SELECT, DSICarplay.BUTTONSTATE_PRESSED);
        s.postButtonEvent(DSICarplay.BUTTON_SELECT, DSICarplay.BUTTONSTATE_RELEASED);
        s.postRotaryEvent(2);
        s.postRotaryEvent(0);
        e.step();
        check(e.cmds().equals("button siri; button next"), "knob through the stand-in");
        check(e.logText().contains("right knob press -> button siri"), "knob press logged");
        knobSettings("knob_press=carplay\\nknob_turn=carplay\\n");
    }

    static void nowPlayingOverWifi() throws Exception {'''))
ed('test/com/wlcp/hmi/TestApp.java',
   ('p.texts().equals(List.of("NAV opens=CarPlay maps", "PHONE opens=CarPlay Phone", "MEDIA opens=CarPlay Music")), "buttons page "',
    'p.texts().equals(List.of("NAV opens=CarPlay maps", "PHONE opens=CarPlay Phone", "MEDIA opens=CarPlay Music",\n'
    '            "Right knob press=Play / pause", "Right knob hold=Siri", "Right knob turn=Next / previous track")), "buttons page "'),
   ('''        check(get(d[0], "settings").endsWith("nav_button=car\\nmedia_button=last\\n") && !new File(d[1], "reset.request").exists(), "saved, no restart");
''','''        check(get(d[0], "settings").endsWith("nav_button=car\\nmedia_button=last\\n") && !new File(d[1], "reset.request").exists(), "saved, no restart");
        // the right knob: an action is saved at once, no restart
        p.tap(3);
        check(p.items.length == 9 && p.items[7].equals("Select in CarPlay"), "nine knob press choices");
        p.pick(4);
        p.tap(5);
        check(p.items.length == 3 && p.items[1].equals("Move in CarPlay"), "three knob turn choices");
        p.pick(2);
        waitFor(() -> rt3.snapshot().writeDone == 9, "knob written");
        check(get(d[0], "settings").endsWith("media_button=last\\nknob_press=nowplaying\\nknob_turn=off\\n") && !new File(d[1], "reset.request").exists()
            && p.rows.get(3).value.equals("Now Playing") && p.rows.get(5).value.equals("Nothing"), "knob saved, no restart " + p.texts());
        check(AppModel.knobCarPlay(SettingsFile.K_KTURN, 1) && !AppModel.knobCarPlay(SettingsFile.K_KTURN, 0)
            && AppModel.knobCarPlay(SettingsFile.K_KPRESS, 7) && !AppModel.knobCarPlay(SettingsFile.K_KHOLD, 7), "the knob choices that restart");
'''))
