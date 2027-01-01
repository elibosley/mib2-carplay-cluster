#!/usr/bin/env python3
"""Move a prebuilt bthook library from the MU1161 btstack to the MU1427 one.
usage: retarget.py <in.so> <out.so> <old bthook dir (MU1161 headers)> <new bthook dir (MU1427 headers)>
Only constants change: every instruction keeps its place and size. Fails on anything it cannot explain."""
import re, struct, subprocess, sys
src, dst, old_dir, new_dir = sys.argv[1:5]
d = bytearray(open(src, 'rb').read())
changes = []

def put(off, val, why):
    old, = struct.unpack_from('<I', d, off)
    if old != val:
        struct.pack_into('<I', d, off, val); changes.append((off, old, val, why))

# ---- address map (the same table as port_bthook.py; data addresses by section offset) ----
EXACT = {0x1b981c: 0x1c952c, 0x2b981c: 0x2c952c, 0x2b981b: 0x2c952b, 0x183ddbc8: 0x27f44885, 0x735070d6: 0x82bfaa18}
CODE = [(0x1cf000, 0x1d0fff, 0x4c24), (0x1d3000, 0x20bfff, 0x4c0c), (0x277000, 0x277fff, -0x3549c)]
DATA = [(0x2c2ffc, 0x2c3040, 0x100d0), (0x2d5914, 0x494b0c, 0x10190)]   # channel object (+ its threshold), bt and the server slots
def move(v):
    if v in EXACT: return EXACT[v]
    for a, b, k in CODE + DATA:
        if a <= v <= b: return v + k
    return None
def suspicious(v):
    return 0x110000 <= v < 0x500000

# ---- sections and symbols ----
def run(*a): return subprocess.run(a, capture_output=True, text=True, check=True).stdout
secs = {}
for l in run('arm-linux-gnueabi-readelf', '-SW', src).splitlines():
    m = re.match(r'\s*\[\s*\d+\]\s+(\.\S+)\s+\S+\s+([0-9a-f]{8})\s+([0-9a-f]{6})\s+([0-9a-f]{6})', l)
    if m: secs[m.group(1)] = tuple(int(x, 16) for x in m.group(2, 3, 4))
tv, to, ts = secs['.text']
f_off = lambda va: va - tv + to

# ---- 1. constants built by mov/movw + movt ----
WRITES = re.compile(r'^(ldr|ldrb|ldrh|ldrd|add|sub|rsb|mov|mvn|movw|and|orr|eor|bic|lsl|lsr|asr|uxtb|uxth|sxth|mul|mla|ubfx|rev|clz|umull|adds|subs|adc|sbc)')
fn = None; low = {}; pairs = []
# low half set before a branch, read by hand in the disassembly: movw r3 at 0x52fc, bne at 0x530c to 0x59e4 (both calls: RF_RespondChannel)
ACROSS = {('libwlcp_bthook_bridge.so', 0x59e8): (0x52fc, 0x7354)}
lib = src.split('/')[-1]
for l in run('arm-linux-gnueabi-objdump', '-d', '-j', '.text', '-M', 'reg-names-raw', src).splitlines():
    m = re.match(r'^[0-9a-f]+ <(.*)>:', l)
    if m: fn = m.group(1); low = {}; continue
    m = re.match(r'^\s*([0-9a-f]+):\s+([0-9a-f]{8})\s+(\S+)\s*(.*)$', l)
    if not m: continue
    a, w, mn, ops = int(m.group(1), 16), int(m.group(2), 16), m.group(3), m.group(4)
    rd = ops.split(',')[0].strip()
    if re.match(r'^movt', mn):
        hi = (w >> 4 & 0xf000) | (w & 0xfff)
        if (lib, a) in ACROSS: low[rd] = [ACROSS[(lib, a)]]
        if rd not in low or low[rd] is None: raise SystemExit('%s+%x: movt %s without a known low half' % (fn, a, rd))
        for la, lo in low[rd]: pairs.append((fn, la, a, rd, hi << 16 | lo))
        continue
    if mn.startswith('b') or mn.startswith('cmp') or mn.startswith('tst') or mn.startswith('str') or mn.startswith('push') or mn.startswith('stm'):
        continue
    imm = None
    if mn.startswith('movw'): imm = (w >> 4 & 0xf000) | (w & 0xfff)
    elif re.match(r'^mov(eq|ne|cs|cc|hi|ls|ge|lt|gt|le|mi|pl)?$', mn) and '#' in ops:
        i = w & 0xff; r = (w >> 8 & 15) * 2; imm = ((i >> r) | (i << (32 - r))) & 0xffffffff if r else i
        if imm > 0xffff: imm = None
    cond = w >> 28
    if imm is not None and cond != 14 and low.get(rd): low[rd] = low[rd] + [(a, imm)]     # conditional: both values may reach the movt
    else: low[rd] = [(a, imm)] if imm is not None else None
    if mn.startswith('pop') or mn.startswith('ldm'): low = {}

def enc(old, imm, top):      # movw / movt keeping condition and register
    return (old & 0xf000f000) | (0x03400000 if top else 0x03000000) | (imm & 0xf000) << 4 | imm & 0xfff
want = {}
for fn, la, ha, rd, v in pairs:
    n = move(v)
    if n is None:
        if suspicious(v): raise SystemExit('%s+%x: %s = 0x%x is not in the map' % (fn, ha, rd, v))
        continue
    for at, val, top in ((la, n & 0xffff, 0), (ha, n >> 16, 1)):
        if want.setdefault(at, (val, top)) != (val, top): raise SystemExit('%s+%x: two different new values' % (fn, at))
    print('  %-18s %x/%x %s 0x%x -> 0x%x' % (fn, la, ha, rd, v, n))
for at, (val, top) in sorted(want.items()):
    o = f_off(at); w, = struct.unpack_from('<I', d, o); put(o, enc(w, val, top), 'movt' if top else 'movw')

# ---- 1b. constants in literal pools (the expected hash is loaded as one 64-bit word pair) ----
n_lit = 0
for at in range(to, to + ts - 3, 4):
    w, = struct.unpack_from('<I', d, at)
    if w in EXACT: put(at, EXACT[w], 'literal'); n_lit += 1; print('  literal at 0x%x 0x%x -> 0x%x' % (at - to + tv, w, EXACT[w]))
old_hash = struct.pack('<Q', 0x735070d6183ddbc8)
if old_hash in d: raise SystemExit('the old hash is still in the file')

# ---- 2. the logCV thunk ----
dis = run('arm-linux-gnueabi-objdump', '-d', '-j', '.text', src)
m = re.search(r'^([0-9a-f]+) <_ZN7tracing7Channel5logCVEsPKcz>:', dis, re.M)
if m:
    a = int(m.group(1), 16)
    for k, o, n in ((2, 0xe24ee811, 0xe24ee812), (3, 0xe24eeced, 0xe24eec0e), (4, 0xe35e0014, 0xe35e0c01), (6, 0xe35e00b0, 0xe35e0f67),
                    (8, 0xe35e0f45, 0xe35e0c02), (10, 0xe28eeced, 0xe28eec0e), (11, 0xe28ee811, 0xe28ee812)):
        w, = struct.unpack_from('<I', d, f_off(a) + 4 * k)
        if w != o: raise SystemExit('thunk word %d is %08x' % (k, w))
        put(f_off(a) + 4 * k, n, 'thunk')

# ---- 3. the identity tables ----
def table(p):
    out = []
    for l in open(p):
        m = re.match(r'\{ 0x([0-9a-f]+)u, "(.*)", (\d+), \{ (.*) \} \},', l)
        if m: out.append((int(m.group(1), 16), m.group(2), int(m.group(3)), bytes(int(x, 16) for x in m.group(4).split(','))))
    return out
n_tab = 0
for h in ('bthook_ids.h', 'bthook_ids_reg.h', 'bthook_ids_client.h'):
    o_t, n_t = table(old_dir + '/' + h), table(new_dir + '/' + h); assert len(o_t) == len(n_t) and o_t
    hits = []
    for (ov, on, ol, ob), (nv, nn, nl, nb) in zip(o_t, n_t):
        assert ol == nl
        at = [i for i in range(0, len(d) - 60, 4) if struct.unpack_from('<I', d, i)[0] == ov and ob in d[i:i + 64]]
        if len(at) > 1: raise SystemExit('%s: %d table entries for %s' % (h, len(at), on))
        hits.append(len(at))
        if at:
            b = d.index(ob, at[0]); put(at[0], nv, 'table address'); d[b:b + ol] = nb; n_tab += 1
            changes.append((b, None, None, 'table bytes %s' % nn))
    if len(set(hits)) != 1: raise SystemExit('%s: only part of the table found' % h)
    print('  %s: %s' % (h, '%d entries' % len(hits) if hits[0] else 'not in this library'))

# ---- 4. addresses inside the log texts (same length) ----
for o, n in (('0x11ed10', '0x120efc'), ('0x11edac', '0x120f98'), ('0x11ec54', '0x120e40'), ('0x11ee10', '0x120ffc'), ('0x11e698', '0x1207f8')):
    while o.encode() in d:
        i = d.index(o.encode()); d[i:i + 8] = n.encode(); changes.append((i, None, None, 'text'))
# ---- 5. any RFCOMM server channel up to 30, not only 4 (upstream 4fa189a does the same in its source) ----
# The stack gives the lowest free channel: 4 after a normal start, but 5 in the car on 2027-01-01, and the check
# for 4 then left wireless CarPlay off. The SDP record already carries the channel the stack gave.
# "cmp rN, #4; beq ok" just before the "is not the expected" log becomes "cmp rN, #30; bls ok".
t = d.find(b'channel %u is not the expected %u, undoing\0')
if t >= 0:
    ro_v, ro_o, _ = secs['.rodata']
    t_va = t - ro_o + ro_v
    W = lambda o: struct.unpack_from('<I', d, o)[0]
    sites = []
    for o in range(to, to + ts, 4):
        w = W(o)
        if (w & 0x0f7f0000) != 0x051f0000:          # ldr rd, [pc, #imm]
            continue
        rd, imm = w >> 12 & 15, w & 0xfff
        lit = o + 8 + (imm if w >> 23 & 1 else -imm)
        for k in range(o + 4, o + 40, 4):
            x = W(k)
            if x & 0x0ff00ff0 == 0x00800000 and x >> 16 & 15 == 15 and x >> 12 & 15 == rd and x & 15 == rd:
                if (W(lit) + (k - to + tv) + 8) & 0xffffffff == t_va:
                    sites.append(o)
                break
    if len(sites) != 1:
        raise SystemExit('channel check: %d references to its log text' % len(sites))
    c, b = sites[0] - 8, sites[0] - 4
    if W(c) & 0xfff0ffff != 0xe3500004 or W(b) & 0xff000000 != 0x0a000000:
        raise SystemExit('channel check: not "cmp rN, #4; beq" before its log (%08x %08x)' % (W(c), W(b)))
    put(c, W(c) & 0xfffff000 | 30, 'channel: cmp #30')
    put(b, W(b) & 0x00ffffff | 0x9a000000, 'channel: bls')
    print('  channel check: up to 30 (at 0x%x)' % (c - to + tv))

open(dst, 'wb').write(d)
print('  %d changes, %d table entries' % (len(changes), n_tab))
