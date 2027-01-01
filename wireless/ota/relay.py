# SPDX-License-Identifier: GPL-3.0-or-later
"""The car's mailbox and pack store (wireless/ota/README.md). The phone's courier shortcut posts the unit's status and logs here
and carries what the unit is missing; the store page (/store, on the phone) says which packs the car should have. Standard
library only; one token for every call but /health and the page itself (Authorization: Bearer <token>).

  GET  /health                      ok, no token
  GET  /store                       the store page (no token: it asks for one and keeps it in the phone's browser)
  POST /v1/report?kind=status|logs  the body (text, at most MAX_REPORT bytes) kept as reports/<UTC time>-<kind>.txt
  GET  /v1/reports                  the names of the kept reports, newest first
  GET  /v1/reports/<name>           one of them
  PUT  /v1/packs                    publish a pack (the Mac): the body is its tar, with pack.txt naming id= and version=
  GET  /v1/store                    JSON: the packs, what the store page asked for, what the car said it has
  PUT  /v1/store/<id>               the body is install, remove or none: what the car should do about that pack
  GET  /v1/latest                   the bundle the car is missing: name=, size=, sha1= lines (404: nothing to do)
  GET  /v1/pkg/<name>               that bundle

A bundle is a tar of plan.txt (a "# request N" line, then "install ID VERSION packs/ID-VERSION.tar" or "remove ID" lines) and those pack tars, made for
what the newest status report says the car has. The unit applies it (ota.sh apply) and its next status says how it went.

Environment: RELAY_DATA (default /data), RELAY_TOKEN_FILE (default $RELAY_DATA/token), RELAY_PORT (default 8080)."""
import hashlib, hmac, io, json, os, re, sys, tarfile, time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlparse, parse_qs

DATA = os.environ.get('RELAY_DATA', '/data')
TOKEN_FILE = os.environ.get('RELAY_TOKEN_FILE', os.path.join(DATA, 'token'))
HERE = os.path.dirname(os.path.abspath(__file__))
MAX_REPORT, MAX_PACK, KEEP_REPORTS, KEEP_VERSIONS, KEEP_BUNDLES = 8 << 20, 32 << 20, 500, 3, 3
# the unit's inbox takes at most this much (ota.sh MAX)
MAX_BUNDLE = 32 << 20
NAME = re.compile(r'^[A-Za-z0-9][A-Za-z0-9._-]{0,99}$')
ID = re.compile(r'^[a-z0-9][a-z0-9-]{0,31}$')
VERSION = re.compile(r'^[A-Za-z0-9][A-Za-z0-9._-]{0,39}$')
KINDS = ('status', 'logs')
CHOICES = ('install', 'remove', 'none')
FIELDS = ('id', 'version', 'name', 'about', 'restart', 'removable')


def token():
    with open(TOKEN_FILE) as f:
        return f.read().strip()


def write(path, data):
    tmp = path + '.tmp'
    with open(tmp, 'wb') as f:
        f.write(data)
    os.replace(tmp, path)


def folder(name):
    return os.path.join(DATA, name)


def key_values(text):
    """key=value lines, the first value of a key"""
    out = {}
    for line in text.splitlines():
        k, sep, v = line.partition('=')
        if sep and k.strip() and k.strip() not in out:
            out[k.strip()] = v.strip()
    return out


def pack_info(data):
    """pack.txt of a pack tar, checked; raises ValueError with the reason"""
    try:
        t = tarfile.open(fileobj=io.BytesIO(data), mode='r:')
    except tarfile.TarError:
        raise ValueError('not a tar')
    names = t.getnames()
    for m in t.getmembers():
        n = m.name
        if n.startswith('/') or '..' in n.split('/') or not (m.isfile() or m.isdir()):
            raise ValueError('bad member %s' % n)
    if 'pack.txt' not in names or 'install.sh' not in names:
        raise ValueError('pack.txt and install.sh are needed')
    info = key_values(t.extractfile('pack.txt').read().decode('utf-8', 'replace'))
    if not ID.match(info.get('id', '')) or not VERSION.match(info.get('version', '')):
        raise ValueError('pack.txt needs id= and version=')
    if info.get('removable', 'yes') == 'yes' and 'remove.sh' not in names:
        raise ValueError('a removable pack needs remove.sh')
    info = dict((k, info.get(k, '')) for k in FIELDS)
    info['restart'] = 'yes' if info['restart'] == 'yes' else 'no'
    info['removable'] = 'no' if info['removable'] == 'no' else 'yes'
    info['name'] = info['name'] or info['id']
    return info


def packs():
    """{id: [info, ...] newest first}"""
    out = {}
    base = folder('packs')
    for pid in sorted(os.listdir(base)):
        d = os.path.join(base, pid)
        if not ID.match(pid) or not os.path.isdir(d):
            continue
        infos = []
        for n in os.listdir(d):
            if n.endswith('.json'):
                with open(os.path.join(d, n)) as f:
                    infos.append(json.load(f))
        infos.sort(key=lambda i: i.get('order', 0), reverse=True)
        if infos:
            out[pid] = infos
    return out


def store_file():
    """{"want": {id: install|remove}, "request": n}: n counts the store's changes, so that asking again makes a new bundle"""
    try:
        with open(os.path.join(DATA, 'store.json')) as f:
            s = json.load(f)
        return {'want': dict(s.get('want', {})), 'request': int(s.get('request', 0))}
    except (OSError, ValueError, TypeError, AttributeError):
        return {'want': {}, 'request': 0}


def wants():
    return store_file()['want']


def car():
    """what the newest status report says: its time and its key=value lines"""
    d = folder('reports')
    names = sorted((n for n in os.listdir(d) if n.endswith('-status.txt')), reverse=True)
    if not names:
        return None, {}
    with open(os.path.join(d, names[0]), encoding='utf-8', errors='replace') as f:
        return names[0][:16], key_values(f.read())


def installed(status):
    return dict((k[5:], v) for k, v in status.items() if k.startswith('pack.') and ID.match(k[5:]))


def plan():
    """[(install, id, info) | (remove, id, None)] for what the car is missing"""
    have, out, all_packs = installed(car()[1]), [], packs()
    for pid, choice in sorted(wants().items()):
        if choice == 'install' and pid in all_packs:
            newest = all_packs[pid][0]
            if have.get(pid) != newest['version']:
                out.append(('install', pid, newest))
        elif choice == 'remove' and pid in have:
            out.append(('remove', pid, None))
    return out


def bundle():
    """(name, data) of the bundle for plan(), made once and kept; None when there is nothing to do"""
    p = plan()
    if not p:
        return None
    lines = '# request %d\n' % store_file()['request'] + ''.join('install %s %s packs/%s-%s.tar\n' % (pid, i['version'], pid, i['version']) if what == 'install'
                    else 'remove %s\n' % pid for what, pid, i in p)
    name = 'bundle-%s.tar' % hashlib.sha1(lines.encode()).hexdigest()[:12]
    path = os.path.join(folder('bundles'), name)
    if not os.path.exists(path):
        buf = io.BytesIO()
        with tarfile.open(fileobj=buf, mode='w', format=tarfile.USTAR_FORMAT) as t:
            def add(arcname, data):
                m = tarfile.TarInfo(arcname)
                m.size, m.mtime, m.mode = len(data), int(time.time()), 0o644
                t.addfile(m, io.BytesIO(data))
            add('plan.txt', lines.encode())
            for what, pid, i in p:
                if what == 'install':
                    with open(os.path.join(folder('packs'), pid, '%s.tar' % i['version']), 'rb') as f:
                        add('packs/%s-%s.tar' % (pid, i['version']), f.read())
        write(path, buf.getvalue())
        old = sorted((os.path.join(folder('bundles'), n) for n in os.listdir(folder('bundles'))), key=os.path.getmtime)
        for f in old[:-KEEP_BUNDLES]:
            os.remove(f)
    with open(path, 'rb') as f:
        return name, f.read()


def store_state():
    when, status = car()
    have, choices = installed(status), wants()
    out = []
    for pid, infos in packs().items():
        i = infos[0]
        out.append(dict(i, versions=[x['version'] for x in infos], installed=have.get(pid), choice=choices.get(pid, 'none')))
    for pid in sorted(set(have) - set(p['id'] for p in out)):     # on the car, no longer published
        out.append(dict(id=pid, name=pid, about='', version=None, versions=[], restart='no', removable='yes',
                        installed=have[pid], choice=choices.get(pid, 'none')))
    b = bundle()
    return {'packs': out, 'bundle': b[0] if b else None, 'bundle_size': len(b[1]) if b else 0,
            'car': {'seen': when, 'parked': status.get('parked'), 'pending': status.get('pending') or None,
                    'restart': status.get('restart') == 'yes', 'last': status.get('apply') or None,
                    'results': dict((k[7:], v) for k, v in status.items() if k.startswith('result.')),
                    'level': status.get('level')}}


class Handler(BaseHTTPRequestHandler):
    server_version = 'car-relay'

    def log_message(self, fmt, *args):
        sys.stderr.write('%s %s\n' % (time.strftime('%Y-%m-%dT%H:%M:%SZ', time.gmtime()), fmt % args))

    def send(self, code, body=b'', ctype='text/plain; charset=utf-8'):
        if isinstance(body, str):
            body = body.encode('utf-8')
        self.send_response(code)
        self.send_header('Content-Type', ctype)
        self.send_header('Content-Length', str(len(body)))
        self.send_header('Cache-Control', 'no-store')
        self.send_header('X-Content-Type-Options', 'nosniff')
        self.end_headers()
        if self.command != 'HEAD':
            self.wfile.write(body)

    def allowed(self):
        given = self.headers.get('Authorization', '')
        want = 'Bearer ' + token()
        if len(want) > 7 and hmac.compare_digest(given.encode(), want.encode()):
            return True
        self.send(401, 'token\n')
        return False

    def body(self, limit):
        n = self.headers.get('Content-Length')
        if n is None or not n.isdigit():
            self.send(411, 'length\n')
            return None
        if int(n) > limit:
            self.send(413, 'too big\n')
            return None
        return self.rfile.read(int(n))

    def do_GET(self):
        p = urlparse(self.path).path
        if p == '/health':
            return self.send(200, 'ok\n')
        if p in ('/store', '/store/'):
            with open(os.path.join(HERE, 'store.html'), 'rb') as f:
                return self.send(200, f.read(), 'text/html; charset=utf-8')
        if not self.allowed():
            return
        if p == '/v1/reports':
            names = sorted((n for n in os.listdir(folder('reports')) if n.endswith('.txt')), reverse=True)
            return self.send(200, ''.join(n + '\n' for n in names))
        if p.startswith('/v1/reports/'):
            return self.file(folder('reports'), p[len('/v1/reports/'):], 'text/plain; charset=utf-8')
        if p == '/v1/store':
            return self.send(200, json.dumps(store_state(), indent=1), 'application/json')
        if p == '/v1/latest':
            b = bundle()
            if not b:
                return self.send(404, 'nothing to do\n')
            if len(b[1]) > MAX_BUNDLE:
                return self.send(507, 'the bundle is bigger than the unit takes; install fewer packs at once\n')
            return self.send(200, 'name=%s\nsize=%d\nsha1=%s\n' % (b[0], len(b[1]), hashlib.sha1(b[1]).hexdigest()))
        if p.startswith('/v1/pkg/'):
            return self.file(folder('bundles'), p[len('/v1/pkg/'):], 'application/octet-stream')
        self.send(404, 'no\n')

    def file(self, where, name, ctype):
        if not NAME.match(name):
            return self.send(404, 'no\n')
        try:
            with open(os.path.join(where, name), 'rb') as f:
                return self.send(200, f.read(), ctype)
        except OSError:
            return self.send(404, 'no\n')

    def do_POST(self):
        u = urlparse(self.path)
        if u.path != '/v1/report':
            return self.send(404, 'no\n')
        if not self.allowed():
            return
        kind = parse_qs(u.query).get('kind', [''])[0]
        if kind not in KINDS:
            return self.send(400, 'kind\n')
        data = self.body(MAX_REPORT)
        if data is None:
            return
        d = folder('reports')
        name = '%s-%s.txt' % (time.strftime('%Y%m%dT%H%M%SZ', time.gmtime()), kind)
        write(os.path.join(d, name), data)
        for n in sorted(n for n in os.listdir(d) if n.endswith('.txt'))[:-KEEP_REPORTS]:
            os.remove(os.path.join(d, n))
        self.send(200, name + '\n')

    def do_PUT(self):
        p = urlparse(self.path).path
        if p == '/v1/packs':
            if not self.allowed():
                return
            data = self.body(MAX_PACK)
            if data is None:
                return
            try:
                info = pack_info(data)
            except ValueError as e:
                return self.send(400, '%s\n' % e)
            d = os.path.join(folder('packs'), info['id'])
            os.makedirs(d, exist_ok=True)
            info.update(size=len(data), sha1=hashlib.sha1(data).hexdigest(), published=time.strftime('%Y-%m-%dT%H:%M:%SZ', time.gmtime()), order=time.time_ns())
            write(os.path.join(d, '%s.tar' % info['version']), data)
            write(os.path.join(d, '%s.json' % info['version']), json.dumps(info).encode())
            for old in [x['version'] for x in packs()[info['id']]][KEEP_VERSIONS:]:
                for ext in ('.tar', '.json'):
                    os.remove(os.path.join(d, old + ext))
            return self.send(200, json.dumps(info) + '\n', 'application/json')
        if p.startswith('/v1/store/'):
            if not self.allowed():
                return
            pid = p[len('/v1/store/'):]
            data = self.body(64)
            if data is None:
                return
            choice = data.decode('ascii', 'replace').strip()
            if not ID.match(pid) or choice not in CHOICES:
                return self.send(400, 'id, and install, remove or none\n')
            if choice == 'remove' and any(i['removable'] == 'no' for i in packs().get(pid, [])[:1]):
                return self.send(400, 'this pack cannot be removed from the store\n')
            s = store_file()
            if choice == 'none':
                s['want'].pop(pid, None)
            else:
                s['want'][pid] = choice
            s['request'] += 1
            write(os.path.join(DATA, 'store.json'), json.dumps(s, indent=1, sort_keys=True).encode())
            return self.send(200, choice + '\n')
        self.send(404, 'no\n')


def main():
    for d in ('reports', 'packs', 'bundles'):
        os.makedirs(folder(d), exist_ok=True)
    token()     # no token file: refuse to start rather than serve everyone
    port = int(os.environ.get('RELAY_PORT', '8080'))
    ThreadingHTTPServer(('', port), Handler).serve_forever()


if __name__ == '__main__':
    main()
