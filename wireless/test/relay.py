# SPDX-License-Identifier: GPL-3.0-or-later
"""ota/relay.py, the car's mailbox, on a free port with a temporary data folder: every call the courier and the Mac make."""
import hashlib, os, socket, subprocess, sys, tempfile, time, urllib.error, urllib.request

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


try:
    for _ in range(100):        # until the server listens
        if call('GET', '/health', token=None)[0] == 200:
            break
        time.sleep(0.1)
    ok('health without a token', call('GET', '/health', token=None) == (200, b'ok\n'))
    ok('no token: refused', call('GET', '/v1/reports', token=None)[0] == 401)
    ok('a wrong token: refused', call('GET', '/v1/latest', token='t0ke')[0] == 401)
    ok('nothing published yet', call('GET', '/v1/latest')[0] == 404)
    c, name = call('POST', '/v1/report?kind=status', b'v=1\npackage=none\n')
    ok('a status report kept', c == 200 and name.strip().endswith(b'-status.txt'))
    ok('another kind refused', call('POST', '/v1/report?kind=x', b'x')[0] == 400)
    ok('a report too big refused', call('POST', '/v1/report?kind=logs', b'x' * ((8 << 20) + 1))[0] in (413, 0)
       and len(call('GET', '/v1/reports')[1].split()) == 1)
    ok('the report listed and read back', call('GET', '/v1/reports')[1].strip() == name.strip()
       and call('GET', '/v1/reports/' + name.strip().decode())[1] == b'v=1\npackage=none\n')
    pkg = os.urandom(200000)
    c, latest = call('PUT', '/v1/pkg/mib2-abc.tar', pkg)
    want = b'name=mib2-abc.tar\nsize=200000\nsha1=' + hashlib.sha1(pkg).hexdigest().encode() + b'\n'
    ok('published: latest follows', c == 200 and latest == want and call('GET', '/v1/latest')[1] == want)
    ok('the package read back', call('GET', '/v1/pkg/mib2-abc.tar')[1] == pkg)
    call('PUT', '/v1/pkg/mib2-def.tar', b'new')
    ok('a new package replaces the old', call('GET', '/v1/pkg/mib2-abc.tar')[0] == 404 and b'mib2-def.tar' in call('GET', '/v1/latest')[1])
    ok('latest.txt is not a package name', call('PUT', '/v1/pkg/latest.txt', b'x')[0] == 400)
    ok('a path out of the folder', call('GET', '/v1/pkg/..%2Ftoken')[0] == 404 and call('GET', '/v1/reports/../token')[0] in (400, 404))
    ok('the token never served', b't0ken' not in call('GET', '/v1/reports/token')[1])
finally:
    p.terminate()
print('RELAY_OK %d' % n if not bad else 'RELAY FAILED %d of %d' % (bad, n))
sys.exit(1 if bad else 0)
