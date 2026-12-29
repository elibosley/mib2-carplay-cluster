# SPDX-License-Identifier: GPL-3.0-or-later
"""The car's mailbox (wireless/ota/README.md): the phone's courier shortcut posts the unit's status and logs here and fetches
the package published from the Mac. Standard library only; one token for every call (Authorization: Bearer <token>).

  GET  /health                    ok, no token
  POST /v1/report?kind=status|logs  the body (text, at most MAX_REPORT bytes) kept as reports/<UTC time>-<kind>.txt
  GET  /v1/reports                the names of the kept reports, newest first
  GET  /v1/reports/<name>         one of them
  GET  /v1/latest                 the published package: name=, size=, sha1= lines (404: none)
  GET  /v1/pkg/<name>             the package itself
  PUT  /v1/pkg/<name>             publish (the Mac): the body is the package; latest follows it

Environment: RELAY_DATA (default /data), RELAY_TOKEN_FILE (default $RELAY_DATA/token), RELAY_PORT (default 8080)."""
import hashlib, hmac, os, re, sys, time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlparse, parse_qs

DATA = os.environ.get('RELAY_DATA', '/data')
TOKEN_FILE = os.environ.get('RELAY_TOKEN_FILE', os.path.join(DATA, 'token'))
MAX_REPORT, MAX_PKG, KEEP_REPORTS = 8 << 20, 64 << 20, 500
NAME = re.compile(r'^[A-Za-z0-9][A-Za-z0-9._-]{0,99}$')
KINDS = ('status', 'logs')


def token():
    with open(TOKEN_FILE) as f:
        return f.read().strip()


def write(path, data):
    tmp = path + '.tmp'
    with open(tmp, 'wb') as f:
        f.write(data)
    os.replace(tmp, path)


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
        u = urlparse(self.path)
        p = u.path
        if p == '/health':
            return self.send(200, 'ok\n')
        if not self.allowed():
            return
        if p == '/v1/reports':
            names = sorted((n for n in os.listdir(os.path.join(DATA, 'reports')) if n.endswith('.txt')), reverse=True)
            return self.send(200, ''.join(n + '\n' for n in names))
        if p.startswith('/v1/reports/'):
            return self.file(os.path.join(DATA, 'reports'), p[len('/v1/reports/'):], 'text/plain; charset=utf-8')
        if p == '/v1/latest':
            return self.file(os.path.join(DATA, 'packages'), 'latest.txt', 'text/plain; charset=utf-8')
        if p.startswith('/v1/pkg/'):
            return self.file(os.path.join(DATA, 'packages'), p[len('/v1/pkg/'):], 'application/octet-stream')
        self.send(404, 'no\n')

    def file(self, folder, name, ctype):
        if not NAME.match(name):
            return self.send(404, 'no\n')
        try:
            with open(os.path.join(folder, name), 'rb') as f:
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
        folder = os.path.join(DATA, 'reports')
        name = '%s-%s.txt' % (time.strftime('%Y%m%dT%H%M%SZ', time.gmtime()), kind)
        write(os.path.join(folder, name), data)
        old = sorted(n for n in os.listdir(folder) if n.endswith('.txt'))
        for n in old[:-KEEP_REPORTS]:
            os.remove(os.path.join(folder, n))
        self.send(200, name + '\n')

    def do_PUT(self):
        p = urlparse(self.path).path
        if not p.startswith('/v1/pkg/'):
            return self.send(404, 'no\n')
        if not self.allowed():
            return
        name = p[len('/v1/pkg/'):]
        if not NAME.match(name) or name == 'latest.txt':
            return self.send(400, 'name\n')
        data = self.body(MAX_PKG)
        if data is None:
            return
        folder = os.path.join(DATA, 'packages')
        write(os.path.join(folder, name), data)
        latest = 'name=%s\nsize=%d\nsha1=%s\n' % (name, len(data), hashlib.sha1(data).hexdigest())
        write(os.path.join(folder, 'latest.txt'), latest.encode())
        for n in os.listdir(folder):
            if n not in (name, 'latest.txt'):
                os.remove(os.path.join(folder, n))
        self.send(200, latest)


def main():
    for d in ('reports', 'packages'):
        os.makedirs(os.path.join(DATA, d), exist_ok=True)
    token()     # no token file: refuse to start rather than serve everyone
    port = int(os.environ.get('RELAY_PORT', '8080'))
    ThreadingHTTPServer(('', port), Handler).serve_forever()


if __name__ == '__main__':
    main()
