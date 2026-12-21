#!/usr/bin/env python3
"""When the parts of the HMI were ready after power on, from the system logs of tools/unit-ssh.sh logs.

usage: tools/start-times.py [build/logs/<time> ...]     default: every folder in build/logs

Seconds on the unit's clock, which starts at 0 with the unit; a log taken long after the start may
have lost its beginning.
"""
import glob, os, re, sys

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'build', 'logs')
PARTS = [('TV tuner', 'tvtuner.DSITVTuner'), ('navigation', 'online.DSIOnlineTraffic'),
         ('speech', 'speechrec.DSISpeechRec'), ('CarPlay', 'carplay.DSICarplay')]
LINE = re.compile(r'00:(\d\d):(\d\d)\.(\d{3}) hmi BENCH_Startup \d+ \d+ DSIAdapter\.(\w+)\(org\.dsi\.ifc\.([\w.]+),0')

print('%-18s' % 'asked for/ready' + ''.join('%16s' % p[0] for p in PARTS))
for d in sys.argv[1:] or sorted(glob.glob(os.path.join(ROOT, '*'))):
    asked, ready = {}, {}
    for f in glob.glob(os.path.join(d, '*mmx-sloginfo.txt')) + glob.glob(os.path.join(d, '*mmx*sloginfo*')):
        for l in open(f, errors='replace'):
            m = LINE.search(l)
            if m:
                t = int(m[1]) * 60 + int(m[2]) + int(m[3]) / 1000
                (asked if m[4] == 'startService' else ready).setdefault(m[5], t)
    if asked:
        print('%-18s' % os.path.basename(d.rstrip('/')) + ''.join(
            '%16s' % ('%s/%s' % tuple('%.1f' % x[n] if n in x else '-' for x in (asked, ready))) for _, n in PARTS))
