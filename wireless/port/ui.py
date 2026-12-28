"""ui.py <ui folder of the companion project>: its page under App-Connect > Settings, for this unit. Run once on a clean copy.

Only the host for the wireless project's own entry is used; the companion's entry and its settings (map, speed limit) go to the
tests, which still drive the page with them. Every widget number and size below comes from this firmware's setup view (Ssm_5458)."""
import sys, os
root = sys.argv[1] + '/'
def ed(f, *rs):
    p = root+f; t = open(p).read()
    for a,b,*n in rs:                     # n: how many times it must be there (default: once)
        c = t.count(a)
        if c != (n[0] if n else 1): raise SystemExit('%s: %d times, not as expected: %s' % (f,c,a))
        t = t.replace(a,b)
    open(p,'w').write(t)
SRC = 'src/com/pmcp/ui/'; TST = 'test/com/pmcp/ui/'
for f in ('TrialSetting','SpeedLimitSetting','AidMapSetting','RoadNameSetting','AaOutputSetting'):
    os.rename(root+SRC+f+'.java', root+TST+f+'.java')

# ---- the page: widget numbers and sizes of the 800x480 view
ed(SRC+'SettingsPage.java',
   ('47234883','122321'), ('56030257','122324'), ('40267630','122327'), ('4894361;','122323;'),
   ('69892873','122311'), ('19482720','122312'), ('96892073','122372'),
   ('VIEW_WIDTH = 1280','VIEW_WIDTH = 800'), ('VIEW_HEIGHT = 640','VIEW_HEIGHT = 480'), ('ROW_PITCH = 91','ROW_PITCH = 68'),
   ('PANEL_X = 30','PANEL_X = 32'), ('PANEL_Y = 84','PANEL_Y = 63'), ('PANEL_HEIGHT = 549','PANEL_HEIGHT = 411'),
   ('6 * 91 = 546','6 * 68 = 408'), ('PANEL_HEIGHT - 120','PANEL_HEIGHT - 95'), ('NOTE_HEIGHT = 100','NOTE_HEIGHT = 80'),
   ('30, 0, 1139, 94','32, 0, 735, 71',2), ('0, 0, 1139, 94','0, 0, 735, 71',2), ('30, 23, 1024, 47','24, 7, 640, 35',2),
   ('0, 82, VIEW_WIDTH, 16','0, 61, VIEW_WIDTH, 12'), ('1139','735',4), ('normalizeText(note, 100,','normalizeText(note, NOTE_HEIGHT,'),
   ('26, 23, 562, PANEL_HEIGHT','24, 23, 366, PANEL_HEIGHT'), ('0, 0, 562, 94','0, 0, 366, 71'), ('i * ROW_PITCH, 562, 94','i * ROW_PITCH, 366, 71'),
   ('set_x(30)','set_x(24)'), ('set_width(510)','set_width(320)'), ('set_x(600)','set_x(392)'), ('set_width(447)','set_width(272)'),
   ('set_x(1067)','set_x(680)'), ('set_x(569)','set_x(367)'), ('* ROW_PITCH) + 20','* ROW_PITCH) + 12'), ('ROW_PITCH + 20 + NOTE','ROW_PITCH + 12 + NOTE'),
   ('geometry(note, 30, noteY, width - 60','geometry(note, 24, noteY, width - 48'),
   # no rows of our own: no entry of our own either, only the extension's
   ('settings.length < 1 ||','settings.length < 0 ||'),
   ('setChildren(append(originalStockChildren, entryItem));','setChildren(ownEntries());',2),
   ('append(append(originalStockChildren, entryItem), item)','append(ownEntries(), item)'),
   ('    /** Puts back the factory arrays and clone factory;','''    /** The factory entries, and ours when it has rows (port to MU1427: only in the tests). */
    private WidgetModel[] ownEntries() {
        return settings.length == 0 ? originalStockChildren : append(originalStockChildren, entryItem);
    }

    /** Puts back the factory arrays and clone factory;'''),
   ('Error, see /mnt/ota/pmcp/logs/pmcp-ui.log.','Error, see settings-page.log.'))
ed(SRC+'UiLog.java', ('static String path = "/mnt/ota/pmcp/logs/pmcp-ui.log"','static String path = "/mnt/ota/wlcp/logs/settings-page.log"'))
# opening the page from CarPlay's own car icon: the event number is not confirmed on this firmware, so it stays off
ed(SRC+'ViewSwitch.java', ('    static boolean available() {\n        try {\n','    static boolean confirmed;   // set only in the tests\n\n    static boolean available() {\n        if (!confirmed) {\n            return false;\n        }\n        try {\n'),
   ('createAndSubmitHMIEvent(null, null, EV_GOTO_SMI)','createAndSubmitHMIEvent(EV_GOTO_SMI)'))

# ---- the switch and the safety net. Here the factory's init() throws on after a failure (MU1161 only logs it), so a page that
# breaks it could take the menus down each time the view opens. A mark in flash therefore lasts from before the first change until
# the view has been on the screen for five seconds, or was closed in order; a mark that is still there keeps the page off.
ed(SRC+'MenuHook.java',
   ('    private static final Hashtable PAGES = new Hashtable();\n','''    /** Port to MU1427: the page is only there while ON exists and KILL does not (wl.sh page on, wl.sh off); TRY is the mark. */
    static String on = "/mnt/persist/wlcp/SETTINGS_PAGE";
    static String trying = "/mnt/persist/wlcp/SETTINGS_PAGE_TRY";
    static String kill = "/mnt/persist/wlcp/HMI_DISABLED";
    static long shownFor = 5000L;
    private static int tries;
    private static boolean failed;
    private static final Hashtable PAGES = new Hashtable();
'''),
   ('''        return new Setting[] {new TrialSetting(root), new SpeedLimitSetting(root), new AidMapSetting(root),
                new RoadNameSetting(root)};
''','''        return new Setting[0];
'''),
   ('''            long started = System.currentTimeMillis();
''','''            if (!new File(on).exists() || new File(kill).exists()) {
                return;
            }
            if (!mark()) {
                return;
            }
            long started = System.currentTimeMillis();
'''),
   ('''            UiLog.log("ATTACH_FAILED view stays factory:", error);
''','''            failed = true;
            UiLog.log("ATTACH_FAILED view stays factory:", error);
'''),
   ('''                page.activated();
''','''                page.activated();
                new Shown(tries).start();
'''),
   ('''                page.detach();
            }
''','''                page.detach();
                passed();
            }
'''),
   ('''            turnOff();
            StringWriter text''','''            failed = true;
            turnOff();
            StringWriter text'''),
   ('''    static boolean extensionOff(String id) {''','''    /** The mark, before anything is changed. false: it is still there from a time that did not end well, or cannot be written. */
    private static synchronized boolean mark() throws java.io.IOException {
        File f = new File(trying);
        if (failed || tries == 0 && f.exists()) {
            UiLog.log("PAGE_STAYS_OFF the last time did not end well: wl.sh page on tries again");
            disabled = true;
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

    /** The view was closed in order, or has been shown long enough: the mark goes, unless something failed. */
    static synchronized void passed() {
        if (!failed) {
            new File(trying).delete();
        }
    }

    private static synchronized void shown(int which) {
        if (which == tries) {      // a view that was opened again since has its own mark
            passed();
        }
    }

    private static final class Shown extends Thread {
        private final int mine;

        Shown(int which) {
            super("settings-page-shown");
            setDaemon(true);
            mine = which;
        }

        public void run() {
            try {
                Thread.sleep(shownFor);
                shown(mine);
            } catch (Throwable ignored) {
                // the mark stays: the page is off from the next start
            }
        }
    }

    static boolean extensionOff(String id) {'''),
   ('''        disabled = false;
        extensionClass''','''        disabled = false;
        failed = false;
        tries = 0;
        extensionClass'''))

# ---- the patch: attach right before the view's own init, because here init() builds the widget tree itself
OLD, NEW = '7afadc2e226ef2b3444ea0e138e82fda5d839401d58e2beb0bcc00170972ddd6', 'b5e43c49cc57be67d2deab7bbd66d8a382c0b8fa5453a2e132d9f5b8617eb66d'
ed('patcher/PatchMenuHook.java', (OLD,NEW), ('of MU1161 (the same class file as MU1367 K4525, sha256 7afadc2e)','of MU1427 (sha256 b5e43c49)'),
   ('init(Z)V       first                   MenuHook.attach(this)   (before the factory View.init)','init(Z)V       before getView().init() MenuHook.attach(this)   (the widget tree is built)'),
   ("""            method.instructions.insert(call);
            Guard.wrapCall(node.name, method, invoke""","""            method.instructions.insertBefore(beforeGetView(method), call);
            Guard.wrapCall(node.name, method, invoke"""),
   ("""    static ClassNode read(byte[] bytes) {""","""    /** The ALOAD 0 of the only getView() call. */
    static AbstractInsnNode beforeGetView(MethodNode method) {
        AbstractInsnNode at = null;
        for (AbstractInsnNode insn : method.instructions.toArray()) {
            if (insn instanceof MethodInsnNode && ((MethodInsnNode) insn).name.equals("getView")) {
                expect(at == null, "one getView in " + method.name);
                at = insn.getPrevious();
            }
        }
        expect(at instanceof VarInsnNode && at.getOpcode() == Opcodes.ALOAD && ((VarInsnNode) at).var == 0, "ALOAD 0 before getView");
        return at;
    }

    static ClassNode read(byte[] bytes) {"""))
ed('patcher/TestMenuHookPatch.java',
   ("""            check(at < matchPos[0], hook + " before the first factory instruction of " + stock.name);""",
    """            int next = hook.equals("attach") ? a.indexOf(PatchMenuHook.beforeGetView(stock)) : 0;
            check(at < matchPos[next] && (next == 0 || at > matchPos[next - 1]),
                    hook + " right before factory instruction " + next + " of " + stock.name);"""))

# ---- a scrolling page of the extension without a note: the rows get the whole panel (the note line under them is empty, and at
# 800x480 only 4.6 rows showed above it; car 2026-12-27)
ed(SRC+'SettingsPage.java',
   ('        int listHeight = scrolling ? SCROLL_HEIGHT : Math.max(shown, 1) * ROW_PITCH;',
    '        boolean noteWanted = !extMode || ext.note != null && ext.note.length() > 0;\n'
    '        int listHeight = scrolling ? (noteWanted ? SCROLL_HEIGHT : PANEL_HEIGHT) : Math.max(shown, 1) * ROW_PITCH;'),
   ('int noteY = (scrolling ? SCROLL_HEIGHT : shown * ROW_PITCH) + 12;', 'int noteY = (scrolling ? listHeight : shown * ROW_PITCH) + 12;'))

# ---- the project's page tests, on a view of this size, with the companion's rows as the page's own
f = root+TST+'TestUi.java'; t = open(f).read()
for a,b in (('1280, 640','800, 480'), ('Tree small = tree("SMI_SETUP_MAIN", 800, 480','Tree small = tree("SMI_SETUP_MAIN", 1280, 640'), ('800x480 canvas refused','1280x640 canvas refused'),
            ('factoryState(small, "800x480")','factoryState(small, "1280x640")'), ('1139, 80','735, 71'), ('ID_FRAME, 1280, 16','ID_FRAME, 800, 12'), ('getAbsX() == 1240','getAbsX() == 768'),
            ('bar.set_x(1240)','bar.set_x(768)'), ('bar.set_y(84)','bar.set_y(63)'), ('bar.set_width(20)','bar.set_width(9)'), ('bar.set_height(549)','bar.set_height(411)'),
            ('list.set_height(549)','list.set_height(411)'), ('429 px viewport over 12 items of 91 px','316 px viewport over 12 items of 68 px'),
            ('stock template 40267630','stock template 122327'), ('createAndSubmitHMIEvent[null, null, 1234002012]','createAndSubmitHMIEvent[1234002012]'),
            ('            final java.util.List<Runnable> queue','            ViewSwitch.confirmed = true;\n            final java.util.List<Runnable> queue'),
            ('        MenuHook.offSwitch = root.resolve("pmcp-ui-off").toString();\n','''        MenuHook.offSwitch = root.resolve("pmcp-ui-off").toString();
        MenuHook.on = root.resolve("on").toString();
        MenuHook.trying = root.resolve("trying").toString();
        MenuHook.kill = root.resolve("kill").toString();
        Files.write(root.resolve("on"), new byte[0]);
        String r = root.toString();
        MenuHook.settingsForTest = new Setting[] {new TrialSetting(r), new SpeedLimitSetting(r), new AidMapSetting(r), new RoadNameSetting(r)};
''')):
    if a not in t: raise SystemExit('TestUi.java: not found: '+a)
    t = t.replace(a,b)
a = 'list.get_height() == SettingsPage.SCROLL_HEIGHT && list.get_itemCount() == 13, "api 2: 13 rows in a scrolling list")'
assert t.count(a) == 1
t = t.replace(a, 'list.get_height() == SettingsPage.PANEL_HEIGHT && list.get_itemCount() == 13 && !page.noteVisible(), "api 2: 13 rows, no note: scrolling over the whole panel")')
open(f,'w').write(t)
# this firmware has no such service, and no setup(): init() does its work
ed(TST+'HostRuntime.java', ('"speller",\n            "widgets.speller"}','"speller"}'),
   ('    static void call(Object handler, String name) throws Exception {\n','    static void call(Object handler, String name) throws Exception {\n        if (name.equals("setup")) return;\n'),
   ('        life.setInt(handler, value);','        life.setInt(handler, value > 1 ? value - 1 : value);   // no state "set up" either'))
# a text alone in its row gets the whole width (the status page's reasons and the licence)
ed(SRC+'SettingsPage.java',
   ('                separator.set_x(367);\n','''                separator.set_x(367);
                separator.set_visible(!alone(i, shown, extMode));
'''),
   ('            WidgetModel separator = find(rows[i], "Separator");\n','''            if (alone(i, shown, extMode)) names[i].set_width(width - 48);
            WidgetModel separator = find(rows[i], "Separator");
'''),
   ('    private void fill() {\n','''    private boolean alone(int i, int shown, boolean extMode) {
        return extMode && i < shown && ext.kinds[i] == com.pmcp.ui.ext.Page.TEXT && (ext.values[i] == null || ext.values[i].length() == 0);
    }

    private void fill() {
'''))

# ---- the new look (docs/look.md, step 1): wireless/unit.sh style settings on. The classes in wireless/look go in with the page;
# the page reads the switch once when the view is built: a flat background over the factory's (its top bar stays), and each row
# a card of our own (its first child) in place of the factory's grey bar, without the separator. Nothing else changes: touch,
# texts, arrows, popup and the entry in the factory's list stay the factory's.
LOOK = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'look')
os.makedirs(root + 'src/com/wlcp/look', exist_ok=True)
for f in sorted(os.listdir(LOOK)):
    if f.endswith('.java'):
        open(root + 'src/com/wlcp/look/' + f, 'w').write(open(os.path.join(LOOK, f)).read())
ed(SRC+'SettingsPage.java',
   ('    private final Container panel;\n','''    private final Container panel;
    /** the new look (com.wlcp.look): read once, when the view is built */
    private final boolean styled = com.wlcp.look.Look.on("settings");
    private Container[] cards;
'''),
   ('        page.setChildren(new WidgetModel[] {background, pageTouch, frame, (WidgetModel) headline, panel, scrollbarBox});\n',
    '''        if (styled) {
            Container backdrop = new Container();
            com.wlcp.look.BackdropUI backdropUi = new com.wlcp.look.BackdropUI();
            backdrop.setUI(backdropUi);
            backdropUi.setWidget(backdrop);
            backdrop.set_name("WLCP_LOOK_BACKDROP");
            backdrop.set_targetId(nextId++);
            geometry(backdrop, 0, 0, VIEW_WIDTH, VIEW_HEIGHT);
            page.setChildren(new WidgetModel[] {background, backdrop, pageTouch, frame, (WidgetModel) headline, panel, scrollbarBox});
        } else {
            page.setChildren(new WidgetModel[] {background, pageTouch, frame, (WidgetModel) headline, panel, scrollbarBox});
        }
'''),
   ('        rows = new ButtonModel[slots];\n','        rows = new ButtonModel[slots];\n        cards = new Container[slots];\n'),
   ('        geometry(row, 0, 0, 735, stockReference.get_height());\n        push(row, ACTION_ROW + i);\n','''        geometry(row, 0, 0, 735, stockReference.get_height());
        push(row, ACTION_ROW + i);
        if (styled) {
            Container card = new Container();
            com.wlcp.look.CardUI cardUi = new com.wlcp.look.CardUI();
            card.setUI(cardUi);
            cardUi.setWidget(card);
            card.set_name("WLCP_LOOK_CARD");
            card.set_targetId(nextId++);
            geometry(card, 0, 0, 735, stockReference.get_height());
            WidgetModel[] kids = ((ContainerModel) row).getChildren();
            WidgetModel[] withCard = new WidgetModel[kids.length + 1];
            withCard[0] = card;
            System.arraycopy(kids, 0, withCard, 1, kids.length);
            ((ContainerModel) row).setChildren(withCard);
            cards[i] = card;
            // the factory's text colours are made for its silver bars: on the dark cards, the new look's own
            name.set_colorForeground(new de.vw.mib.graphics.Color(new de.vw.mib.graphics.Color4b(com.wlcp.look.Look.TEXT)));
            value.set_colorForeground(new de.vw.mib.graphics.Color(new de.vw.mib.graphics.Color4b(com.wlcp.look.Look.MUTED)));
            // the button gives its label the colour of its state (textColors) as it changes: ours for every state
            de.vw.mib.graphics.Color[] states = row.get_textColors();
            if (states != null) {
                de.vw.mib.graphics.Color[] light = new de.vw.mib.graphics.Color[states.length];
                for (int k = 0; k < light.length; k++) {
                    light[k] = new de.vw.mib.graphics.Color(new de.vw.mib.graphics.Color4b(com.wlcp.look.Look.TEXT));
                }
                row.set_textColors(light);
            }
        }
'''),
   ('            resizeBackground(rows[i]);\n','''            resizeBackground(rows[i]);
            if (styled) {
                WidgetModel bar = find(rows[i], "ScaleImage");
                if (bar != null) {
                    bar.set_visible(false);
                }
                place(cards[i], 0, 0, width, height);
            }
'''),
   ('                separator.set_visible(!alone(i, shown, extMode));\n','                separator.set_visible(!styled && !alone(i, shown, extMode));\n'))
# the patcher copies only com/pmcp/ui into the jar: the new look's package too (one level, nothing under it)
ed('patcher/PatchMenuHook.java',
   ('''        Path root = helpers.resolve("com/pmcp/ui");
        List<Path> files = new ArrayList<Path>();
        try (Stream<Path> paths = Files.walk(root)) {
            paths.filter(path -> path.toString().endsWith(".class"))
                    .sorted(Comparator.comparing(Path::toString)).forEach(files::add);
        }''', '''        List<Path> files = new ArrayList<Path>();
        for (String folder : new String[] {"com/pmcp/ui", LOOK_PACKAGE}) {
            Path root = helpers.resolve(folder);
            if (!Files.isDirectory(root)) {
                continue;
            }
            try (Stream<Path> paths = Files.walk(root)) {
                paths.filter(path -> path.toString().endsWith(".class"))
                        .sorted(Comparator.comparing(Path::toString)).forEach(files::add);
            }
        }'''),
   ('''            String rest = node.name.startsWith(HELPER_PACKAGE) ? node.name.substring(HELPER_PACKAGE.length()) : "/";''',
    '''            String rest = node.name.startsWith(HELPER_PACKAGE) ? node.name.substring(HELPER_PACKAGE.length())
                    : node.name.startsWith(LOOK_PACKAGE) ? node.name.substring(LOOK_PACKAGE.length()) : "/";'''),
   ('''    static final String HELPER_PACKAGE = "com/pmcp/ui/";''',
    '''    static final String HELPER_PACKAGE = "com/pmcp/ui/";
    static final String LOOK_PACKAGE = "com/wlcp/look/";'''))
# ---- the new look, step 2: the home screen (wireless/look/HomeScreen.java) through the same hooks, for every view, first,
# whatever the settings page does; it switches itself on and off (style home on, HMI_DISABLED, pmcp-ui-off, HOME_TRY)
ed(SRC+'MenuHook.java',
   ('''    public static void attach(AbstractViewHandler handler) {
        try {
            if (disabled) {''', '''    public static void attach(AbstractViewHandler handler) {
        if (com.wlcp.look.HomeScreen.out == null) {
            com.wlcp.look.HomeScreen.out = new HomeLog();
        }
        com.wlcp.look.HomeScreen.attach(handler);
        try {
            if (disabled) {'''),
   ('''    public static void refresh(AbstractViewHandler handler) {
        lastActive = handler;
''', '''    public static void refresh(AbstractViewHandler handler) {
        lastActive = handler;
        com.wlcp.look.HomeScreen.refresh(handler);
'''),
   ('''    public static void detach(AbstractViewHandler handler) {
''', '''    public static void detach(AbstractViewHandler handler) {
        com.wlcp.look.HomeScreen.detach(handler);
'''),
   ('''    public static void failure(AbstractViewHandler handler, RuntimeException error) {
''', '''    public static void failure(AbstractViewHandler handler, RuntimeException error) {
        com.wlcp.look.HomeScreen.failure(handler);
'''),
   ('''    private MenuHook() {
    }
''', '''    private MenuHook() {
    }

    /** The home screen's log lines into ours. */
    private static final class HomeLog implements com.wlcp.look.HomeScreen.Log {
        public void line(String line) {
            UiLog.log(line);
        }
    }
'''))
# the new look and more rows (API 2): growSlots makes the rows past the first ones with makeRow, which keeps each row's card in
# cards, so cards grows first (without this the styled page stayed at 6 rows: the 7th row threw, ExtHost kept API 1 limits)
ed(SRC+'SettingsPage.java',
   ('''            for (int i = rows.length; i < rowCount; i++) {
                makeRow(i, items, buttons, nameLabels, valueLabels);''','''            if (cards.length < rowCount) {
                Container[] more = new Container[rowCount];
                System.arraycopy(cards, 0, more, 0, cards.length);
                cards = more;
            }
            for (int i = rows.length; i < rowCount; i++) {
                makeRow(i, items, buttons, nameLabels, valueLabels);'''))
