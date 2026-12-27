"""play.py NAME PROGRAM...: plays Doom through the messages the menus send, and checks what comes of it. The pictures go to
/out/NAME-*.ppm. All plays use the same port, so each needs its own network (container)."""
import sys, os, math, time, socket, subprocess, glob, shutil, threading
name, prog = sys.argv[1], sys.argv[2:]
W, H = 800, 480
n = bad = 0
def ok(c, what):
    global n, bad
    n += 1
    if not c: bad += 1; print('FAIL', name, what)
s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
def send(t): s.sendto(t.encode(), ('127.0.0.1', 47321))
work = '/tmp/play'; frames = work + '/frames'
wl = []                 # what the game tells the menus' audio port: lower the car's audio, and back
def listen_wl():
    r = socket.socket(socket.AF_INET, socket.SOCK_DGRAM); r.bind(('127.0.0.1', 57345))
    while True: wl.append(r.recv(200).decode())
threading.Thread(target=listen_wl, daemon=True).start()
def nva(): return open(work + '/nva.log').read().splitlines() if os.path.exists(work + '/nva.log') else []
def heard_since(k): return any(l.split()[0] != 'open' and int(l.split()[-1]) > 0 for l in nva()[k:])
def start(wad='/wad/freedoom1.wad', *more):
    shutil.rmtree(frames, ignore_errors=True); os.makedirs(frames, exist_ok=True)
    if os.path.exists(work + '/ready'): os.remove(work + '/ready')
    log = open(work + '/log', 'w')
    p = subprocess.Popen(prog + [work + '/ready', '-iwad', wad, '-config', work + '/doom.cfg', *more], stdout=log, stderr=log, cwd=work,
                         env=dict(os.environ, FRAMES=frames + ' 5', FAKE_NVA_LOG=work + '/nva.log', UBSAN_OPTIONS='halt_on_error=1:print_stacktrace=1', ASAN_OPTIONS='detect_leaks=0'))
    t = time.time()
    while time.time() - t < 60 and p.poll() is None and not os.path.exists(work + '/ready'): send('P'); time.sleep(.1)
    return p
def beat(sec):
    t = time.time() + sec
    while time.time() < t: send('P'); time.sleep(min(.2, max(0, t - time.time())))
def tap(x, y): send('D %d %d' % (x, y)); beat(.15); send('U %d %d' % (x, y)); beat(.4)
def drag(x, y, dx, dy, sec): 
    send('D %d %d' % (x, y)); beat(.1)
    for i in range(1, 6): send('M %d %d' % (x + dx * i // 5, y + dy * i // 5)); time.sleep(.03)
    beat(sec); send('U %d %d' % (x + dx, y + dy)); beat(.2)
def shot(what):          # two kept pictures later, so that everything sent before is in it
    old = len(glob.glob(frames + '/*.ppm')); t = time.time()
    beat(.4)
    while len(glob.glob(frames + '/*.ppm')) < old + 3 and time.time() - t < 20: beat(.1)
    l = sorted(glob.glob(frames + '/*.ppm'))
    if len(l) < 2: print('no pictures; the log:', log()[-1500:]); sys.exit(1)
    shutil.copy(l[-2], '/out/%s-%s.ppm' % (name, what)); return open(l[-2], 'rb').read()[-W * H * 3:]
def differ(a, b): return sum(a[i] != b[i] for i in range(0, len(a), 997)) / (len(a) / 997)
def ammo(a): return b''.join(a[(y * W + 82) * 3:(y * W + 184) * 3] for y in range(412, 456))    # the number on the status bar
def view(a):        # the game's own pixels (each is two on the screen); edges: how much each differs from the one to its right
    rows = []
    for y in range(60, 380, 2):
        r = a[y * W * 3 + 80 * 3:y * W * 3 + 720 * 3:6], a[y * W * 3 + 80 * 3 + 1:y * W * 3 + 720 * 3:6], a[y * W * 3 + 80 * 3 + 2:y * W * 3 + 720 * 3:6]
        g = [r[0][i] + r[1][i] + r[2][i] for i in range(320)]
        rows.append([abs(g[x + 1] - g[x]) for x in range(319)])
    return rows
def turned(a, b):   # degrees to the right; the picture is 90 degrees wide, 160 of the game's pixels from the middle to the edge
    a, b = view(a), view(b); best = {}
    for d in range(-40, 41):
        at = [(x, round(160 + 160 * math.tan(math.atan((x - 160) / 160) - math.radians(d)))) for x in range(319)]
        at = [(x, y) for x, y in at if 0 <= y < 319]
        best[d] = sum(abs(p[x] - q[y]) for p, q in zip(a, b) for x, y in at) / len(at)
    return min(best, key=best.get)
def log(): return open(work + '/log').read()
def ended(p, sec):
    try: return p.wait(sec)
    except subprocess.TimeoutExpired: p.kill(); p.wait(); return None

shutil.rmtree(work, ignore_errors=True); os.makedirs(work)
if name == 'demos':         # the game's own recorded games on several levels, as fast as they go
    for d in sys.argv[3:]:
        prog = sys.argv[2:3]
        p = start('/wad/freedoom1.wad', '-timedemo', d)
        t = time.time()
        while p.poll() is None and time.time() - t < 50: send('P'); time.sleep(.3)
        ok('timed' in log() and 'ERROR' not in log() and 'runtime error' not in log(), d + ': ' + log()[-700:])
        ended(p, 1)
    print('%s: %d checks, %d failed' % (name, n, bad)); sys.exit(bad != 0)
p = start()
ok(p.poll() is None, 'starts')
if bad: print(log()[-1500:]); sys.exit(1)
title = shot('1-title')
tap(400, 240); menu = shot('2-menu'); ok(differ(title, menu) > .01, 'a tap opens the menu')
sound = os.environ.get('DOOM_SOUND_LIBRARY')
ok(not sound or not nva(), 'silent so far: %s' % nva()[:1])
for i in range(3): tap(400, 240)            # new game, first episode, the skill it offers
beat(1.5); a = shot('3-game'); ok(differ(menu, a) > .2, 'three taps start a game')
if sound:
    ok(nva()[:1] == ['open ANN3 writes 0 loud 0'] and heard_since(1), 'the choices in the menu click in the car: %s' % nva()[:3])
    ok(wl[:1] and wl[0].startswith('WLAUDIO 1 ') and wl[0].endswith(' duck 3000 -'), "the car's audio is lowered first: %s" % wl[:2])
send('R 1'); beat(.6); r1 = shot('3-right'); send('R -1'); beat(.6); r2 = shot('3-back'); d = turned(a, r1), turned(a, r2)
ok(4 <= d[0] <= 6 and -1 <= d[1] <= 1, 'a click of the knob turns right by 5 degrees, one back turns back: %s' % (d,))
for i in range(2): send('R 1'); time.sleep(.03)
beat(.6); r3 = shot('3-spun'); d = turned(a, r3); ok(15 <= d <= 23, 'turned fast, the second click turns more than the first (10 or 16 degrees): %s' % d)
ok(ammo(a) == ammo(r3), 'the weapon stays the same')
send('V 2'); beat(1); w1 = shot('3-forward'); ok(differ(r3, w1) > .05, 'two clicks of the volume knob walk')
beat(1); w2 = shot('3-stood'); beat(1); w2b = shot('3-still'); ok(differ(w2, w2b) < .02, 'and it stops by itself: %.3f' % differ(w2, w2b))
send('V -2'); beat(1); w3 = shot('3-backward'); ok(differ(w2, w3) > .05, 'turned the other way: walks back')
ok(abs(turned(w1, w3)) <= 1, 'walking does not turn: %s' % turned(w1, w3))
drag(400, 240, 0, -100, 1.5); b = shot('4-walked'); ok(differ(a, b) > .1, 'pulled up: walks')
drag(400, 240, 100, 0, .6); c = shot('5-turned'); ok(differ(b, c) > .1, 'pulled right: turns')
c = shot('5-turned')        # standing still again
if sound: ok(nva()[-1].startswith('close') and wl[-1].endswith(' unduck 500'), "quiet for a while (turned and walked): the car's audio is back: %s %s" % (nva()[-1:], wl[-1:]))
k = len(nva()); n_wl = len(wl); send('K 1'); beat(.25); send('K 0'); beat(.5); f1 = shot('6-fired'); ok(ammo(c) != ammo(f1), 'the knob fires: the ammo goes down')
if sound: ok(heard_since(k) and len(wl) > n_wl and wl[n_wl].endswith(' duck 3000 -'), 'the shots are heard, the audio lowered again: %s %s' % (nva()[k:k + 3], wl[n_wl:n_wl + 1]))
beat(.5); ok(ammo(shot('6-stopped')) == ammo(f1), 'the knob let go: stops firing')
f1 = shot('6-stopped'); tap(400, 240); beat(.4); f2 = shot('6-tapped'); ok(ammo(f1) != ammo(f2), 'a tap on the picture fires')
send('D 760 400'); beat(.1); g = shot('7-fire-button'); send('U 760 400'); beat(.6)
ok(g[(400 * W + 725) * 3] == 110 and c[(400 * W + 725) * 3] == 45, 'the button on the screen lights up')
tap(40, 240); m = shot('8-map'); ok(differ(c, m) > .2, 'the map'); tap(40, 240)
tap(760, 60); r = ended(p, 5)
ok(r == 0 and 'the button on the screen' in log(), 'EXIT ends it: %s %s' % (r, log()[-300:]))
ok('fake: closed' in log(), 'the window is closed: ' + log()[-600:])
if sound: ok(nva()[-1].startswith('close') and wl[-1].endswith(' unduck 500'), "at the end the car's audio is back at once: %s %s" % (nva()[-1:], wl[-1:]))
saves = glob.glob(work + '/.savegame/*') + glob.glob(work + '/*.dsg')
ok(len(saves) == 1, 'the game is kept: %s' % saves)

p = start('/wad/freedoom1.wad', '-loadgame', '5'); beat(1); shot('9-again'); ok(p.poll() is None, 'the kept game loads: ' + log()[-200:])

t = time.time(); send('Q'); r = ended(p, 3); ok(r == 0 and time.time() - t < 1, 'the menus end it at once: %s, %.1f s' % (r, time.time() - t))
p = start(); beat(.5); t = time.time(); r = ended(p, 6); d = time.time() - t
ok(r == 0 and 2 < d < 4, 'without the menus it ends by itself: %s, %.1f s' % (r, d))
p = start(); os.kill(p.pid, 0); beat(.3)
r = ended(subprocess.Popen(prog + ['/nowhere', '-iwad', '/wad/freedoom1.wad'], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, cwd=work), 5)
ok(r == 2, 'a second one refuses: %s' % r); send('Q'); ended(p, 3)
open(work + '/broken.wad', 'wb').write(b'IWAD' + b'\xff' * 64)
r = ended(subprocess.Popen(prog + [work + '/ready2', '-iwad', work + '/broken.wad'], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, cwd=work), 8)
ok(r not in (None, 0) and not os.path.exists(work + '/ready2'), 'a damaged game file: ends, never ready: %s' % r)
bads = [l for l in log().splitlines() if 'BAD CALL' in l or 'runtime error' in l or 'NOT FOUND' in l]
ok(not bads, str(bads[:3]))
print('%s: %d checks, %d failed' % (name, n, bad)); sys.exit(bad != 0)
