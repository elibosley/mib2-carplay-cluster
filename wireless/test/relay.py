# SPDX-License-Identifier: GPL-3.0-or-later
"""ota/relay.py, the car's mailbox and pack store, on a free port with a temporary data folder: every call the courier, the store
page and the Mac make."""
import hashlib, io, json, os, socket, subprocess, sys, tarfile, tempfile, time, urllib.error, urllib.request

HERE = os.path.dirname(os.path.abspath(__file__))
d = tempfile.mkdtemp()
with open(os.path.join(d, 'token'), 'w') as f:
    f.write('t0ken\n')
s = socket.socket(); s.bind(('127.0.0.1', 0)); port = s.getsockname()[1]; s.close()
p = subprocess.Popen([sys.executable, os.path.join(HERE, '..', 'ota', 'relay.py')], stderr=subprocess.DEVNULL,
                     env=dict(os.environ, RELAY_DATA=d, RELAY_PORT=str(port)))
B = 'http://127.0.0.1:%d' % port
DIRECT = urllib.request.build_opener(urllib.request.ProxyHandler({}))     # never through a proxy of the environment
n = bad = 0


def call(method, path, body=None, token='t0ken'):
    r = urllib.request.Request(B + path, data=body, method=method)
    if token:
        r.add_header('Authorization', 'Bearer ' + token)
    try:
        with DIRECT.open(r, timeout=5) as x:
            return x.status, x.read()
    except urllib.error.HTTPError as e:
        return e.code, e.read()
    except urllib.error.URLError:
        return 0, b''       # the server answered and closed before the whole body was sent


def ok(what, cond):
    global n, bad
    n += 1
    if not cond:
        bad += 1
        print('FAIL relay: ' + what)


def tar(files):
    buf = io.BytesIO()
    with tarfile.open(fileobj=buf, mode='w', format=tarfile.USTAR_FORMAT) as t:
        for name, data in files.items():
            m = tarfile.TarInfo(name); m.size = len(data)
            t.addfile(m, io.BytesIO(data))
    return buf.getvalue()


def pack(pid, version, extra='', remove=True, payload=b''):
    f = {'pack.txt': ('id=%s\nversion=%s\nname=The %s\nabout=For the checks\n%s' % (pid, version, pid, extra)).encode(),
         'install.sh': b'echo installed\n', 'files/data': payload}
    if remove:
        f['remove.sh'] = b'echo removed\n'
    return tar(f)


def report(text):
    return call('POST', '/v1/report?kind=status', text.encode())


def latest():
    c, b = call('GET', '/v1/latest')
    return c, dict(l.split('=', 1) for l in b.decode().splitlines() if '=' in l)


def plan_of(manifest):
    c, data = call('GET', '/v1/pkg/' + manifest['name'])
    t = tarfile.open(fileobj=io.BytesIO(data))
    return data, t.extractfile('plan.txt').read().decode(), t


def store():
    return json.loads(call('GET', '/v1/store')[1])


try:
    for _ in range(100):        # until the server listens
        if call('GET', '/health', token=None)[0] == 200:
            break
        time.sleep(0.1)
    ok('health without a token', call('GET', '/health', token=None) == (200, b'ok\n'))
    ok('no token: refused', call('GET', '/v1/reports', token=None)[0] == 401)
    ok('a wrong token: refused', call('GET', '/v1/latest', token='t0ke')[0] == 401)
    c, page = call('GET', '/store', token=None)
    ok('the store page without a token, and without the token in it', c == 200 and b'<title>Car packs</title>' in page and b't0ken' not in page)
    ok('the store without a token: refused', call('GET', '/v1/store', token=None)[0] == 401
       and call('PUT', '/v1/store/x', b'install', token=None)[0] == 401 and call('PUT', '/v1/packs', b'x', token=None)[0] == 401)
    ok('nothing to do yet', call('GET', '/v1/latest')[0] == 404)

    # reports, as before
    c, name = report('v=1\npackage=none\n')
    ok('a status report kept', c == 200 and name.strip().endswith(b'-status.txt'))
    ok('another kind refused', call('POST', '/v1/report?kind=x', b'x')[0] == 400)
    ok('a report too big refused', call('POST', '/v1/report?kind=logs', b'x' * ((8 << 20) + 1))[0] in (413, 0)
       and len(call('GET', '/v1/reports')[1].split()) == 1)
    ok('the report listed and read back', call('GET', '/v1/reports')[1].strip() == name.strip()
       and call('GET', '/v1/reports/' + name.strip().decode())[1] == b'v=1\npackage=none\n')

    # publishing packs
    ok('not a tar: refused', call('PUT', '/v1/packs', b'hello')[0] == 400)
    ok('no pack.txt: refused', call('PUT', '/v1/packs', tar({'install.sh': b'x'}))[0] == 400)
    ok('a bad id: refused', call('PUT', '/v1/packs', pack('Bad_Id', '1'))[0] == 400)
    ok('removable without remove.sh: refused', call('PUT', '/v1/packs', pack('look', '1', remove=False))[0] == 400)
    ok('a path out of the pack: refused', call('PUT', '/v1/packs', tar({'pack.txt': b'id=x\nversion=1\nremovable=no\n', 'install.sh': b'',
                                                                      '../evil': b'x'}))[0] == 400)
    c, info = call('PUT', '/v1/packs', pack('look', '1'))
    ok('a pack published', c == 200 and json.loads(info)['id'] == 'look')
    call('PUT', '/v1/packs', pack('release', 'abc', 'restart=yes\nremovable=no\n', remove=False, payload=os.urandom(50000)))
    st = store()
    ok('the store lists both, nothing chosen, nothing on the car', sorted(x['id'] for x in st['packs']) == ['look', 'release']
       and all(x['choice'] == 'none' and x['installed'] is None for x in st['packs']) and st['bundle'] is None)
    ok('restart and removable read from pack.txt', [x for x in st['packs'] if x['id'] == 'release'][0]['restart'] == 'yes'
       and [x for x in st['packs'] if x['id'] == 'release'][0]['removable'] == 'no')

    # choosing
    ok('a bad choice refused', call('PUT', '/v1/store/look', b'maybe')[0] == 400)
    ok('a built-in pack cannot be removed', call('PUT', '/v1/store/release', b'remove')[0] == 400)
    ok('install chosen', call('PUT', '/v1/store/look', b'install') == (200, b'install\n'))
    c, m = latest()
    data, plan, t = plan_of(m)
    ok('the bundle: name, size and sha1', c == 200 and m['name'].startswith('bundle-') and int(m['size']) == len(data)
       and m['sha1'] == hashlib.sha1(data).hexdigest())
    ok('the plan installs look 1, with its tar in the bundle', plan.splitlines()[1:] == ['install look 1 packs/look-1.tar']
       and t.extractfile('packs/look-1.tar').read() == pack('look', '1'))
    ok('the same plan, the same bundle', latest()[1]['name'] == m['name'] and len(os.listdir(os.path.join(d, 'bundles'))) == 1)
    report('v=1\npack.look=1\n')
    ok('the car has it: nothing to do', call('GET', '/v1/latest')[0] == 404 and store()['bundle'] is None)
    call('PUT', '/v1/packs', pack('look', '2'))
    c, m2 = latest()
    ok('a new version goes on by itself', c == 200 and plan_of(m2)[1].splitlines()[1:] == ['install look 2 packs/look-2.tar'])
    st = [x for x in store()['packs'] if x['id'] == 'look'][0]
    ok('the store shows both versions', st['version'] == '2' and st['installed'] == '1' and st['versions'] == ['2', '1'])
    report('v=1\npack.look=2\npack.release=abc\nresult.look=err install.sh failed\nparked=yes\nrestart=yes\n')
    car = store()['car']
    ok('the car seen: parked, restart, results', car['parked'] == 'yes' and car['restart'] is True
       and car['results'] == {'look': 'err install.sh failed'} and car['seen'])
    ok('remove chosen', call('PUT', '/v1/store/look', b'remove')[0] == 200)
    c, m3 = latest()
    ok('the plan removes it, with no pack tar', plan_of(m3)[1].splitlines()[1:] == ['remove look'] and plan_of(m3)[2].getnames() == ['plan.txt'])
    call('PUT', '/v1/store/look', b'none'); call('PUT', '/v1/store/look', b'remove')
    ok('asking again makes a new bundle (a failed one is not tried again by itself)', latest()[1]['name'] != m3['name'])
    report('v=1\npack.release=abc\n')
    ok('gone from the car: nothing to do', call('GET', '/v1/latest')[0] == 404)
    ok('only the newest bundles kept', len(os.listdir(os.path.join(d, 'bundles'))) <= 3)
    for v in ('3', '4', '5'):
        call('PUT', '/v1/packs', pack('look', v))
    ok('only the newest three versions kept', sorted(x for x in os.listdir(os.path.join(d, 'packs', 'look')) if x.endswith('.tar')) == ['3.tar', '4.tar', '5.tar'])
    report('v=1\npack.release=abc\npack.old=7\n')
    ok('a pack on the car that is no longer published still shows', [x for x in store()['packs'] if x['id'] == 'old'][0]['installed'] == '7')

    ok('a path out of the folder', call('GET', '/v1/pkg/..%2Ftoken')[0] == 404 and call('GET', '/v1/reports/../token')[0] in (400, 404))
    ok('the token never served', b't0ken' not in call('GET', '/v1/reports/token')[1] and b't0ken' not in call('GET', '/v1/pkg/token')[1])
finally:
    p.terminate()
print('RELAY_OK %d' % n if not bad else 'RELAY FAILED %d of %d' % (bad, n))
sys.exit(1 if bad else 0)
