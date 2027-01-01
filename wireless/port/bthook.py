"""bthook.py <source tree>: move the fixed addresses of bthook/ from the MU1161 btstack to the MU1427 one. Run once on a clean tree."""
import re, sys, os
root = sys.argv[1]
SPECIAL = {0x494adc:0x4a4c6c, 0x2c2ffc:0x2d30cc, 0x2d5914:0x2e5aa4, 0x2d5918:0x2e5aa8, 0x2d5c74:0x2e5e04,
           0x116e44:0x118e60, 0x1175b8:0x119730, 0x2c1308:0x2d1264, 0x2c1584:0x2d1554, 0x1b981c:0x1c952c, 0x2ba81c:0x2ca52c,
           0x11ed00:0x120e00}
RANGES = [(0x11e600,0x11e7ff,0x2160),(0x11ec00,0x11ef00,0x21ec),(0x1cf000,0x1d0fff,0x4c24),(0x1d3000,0x20bfff,0x4c0c),
          (0x277000,0x277fff,-0x3549c)]
KEEP = {0x24ae5c,0x24b578,0x246eb0}
seen = {}
def m(v):
    if v in SPECIAL: return SPECIAL[v]
    for a,b,d in RANGES:
        if a <= v <= b: return v+d
    return None
def sub(t):
    def f(x):
        v = int(x.group(1),16); n = m(v)
        if n is None: 
            if 0x110000 < v < 0x4fffff and v not in KEEP: seen.setdefault('left',set()).add(hex(v))
            return x.group(0)
        seen[hex(v)] = hex(n); return '0x%06x%s' % (n, x.group(2))
    return re.sub(r'0x([0-9a-f]{6})(?![0-9a-fA-F])(u?)', f, t)
files = ['gen_ids.py','wlcp_bthook.c','logcv_thunk.h','check_thunk.py','test/bthook_probe_test.c','test/bthook_reg_test.c','test/bthook_test.c',
         'test/run_test.sh','test/thunk_arm_harness.c','test/thunk_arm_test.sh']
for f in files:
    p = os.path.join(root,'bthook',f); t = open(p).read(); t = sub(t)
    t = t.replace('11ed10 11edac 11ee10','120efc 120f98 120ffc')
    if f == 'gen_ids.py':
        t = t.replace('77d99b88b924f1776ec78b14ef447cc01b03b894dd4b39f0f15c38dafbbfa708','011908cd4fdee3ace308ec5583efdccac7d2355dca35c2c95cdd35caac736a07')
    t = t.replace('0x735070d6183ddbc8','0x82bfaa1827f44885')
    t = t.replace('77d99b88...','011908cd...').replace('MU1161','MU1427')
    t = t.replace('0x24ae5c/0x24b578 and HF 0x246eb0','and HF, MU1161 addresses 0x24ae5c/0x24b578 and 0x246eb0')
    if f in ('logcv_thunk.h','check_thunk.py'):
        # shift 0x120e00, not 0x120f00: the word stored for a site is the shifted lr and must not be 0
        t = t.replace('#0xed00','#0xe00').replace('#0x110000','#0x120000')
        t = re.sub(r'#0x114\b','#0x200',t); t = re.sub(r'#0xb0\b','#0x19c',t); t = re.sub(r'#0x14\b','#0x100',t)
        t = t.replace('0x14 / 0xb0 / 0x114','0x100 / 0x19c / 0x200').replace('0x14, 0xb0, 0x114','0x100, 0x19c, 0x200')
    open(p,'w').write(t)
for k in sorted(x for x in seen if x!='left'): print(k,'->',seen[k])
print('left alone:', sorted(seen.get('left',[])))

# Any RFCOMM server channel, as upstream 4fa189a: the stack gives the lowest free one, 4 after a normal start,
# but 5 in the car on 2027-01-01 (and upstream's on 2026-12-23), and the check for 4 left wireless CarPlay off.
# The SDP record already carries the channel the stack gave.
def edit(f, pairs):
    p = os.path.join(root, 'bthook', f); t = open(p).read()
    for a, b in pairs:
        assert t.count(a) == 1, (f, a)
        t = t.replace(a, b)
    open(p, 'w').write(t)
edit('wlcp_bthook.c', [
    ('#define EXPECT_CHANNEL 4u\n',
     '#define RF_CHANNEL_MIN 1u                /* RFCOMM server channels; the stack picks the lowest free one: 4 after a unit start, */\n'
     '#define RF_CHANNEL_MAX 30u               /* 5 seen in the car (2027-01-01). The SDP record carries the real one. */\n'),
    ('    if (id != EXPECT_CHANNEL) {\n        blog("channel %u is not the expected %u, undoing", id, EXPECT_CHANNEL);\n',
     '    if (id < RF_CHANNEL_MIN || id > RF_CHANNEL_MAX) {\n        blog("channel %u is not a server channel (%u to %u), undoing", id, RF_CHANNEL_MIN, RF_CHANNEL_MAX);\n'),
])
edit('test/bthook_reg_test.c', [
    ('''        wait_log("RF_DeregisterServerChannel rc=0");
        wait_log("is not the expected 4");
        msleep(50);
        CHECK(calls_eq(2, "reg", "dereg"));
        CHECK(!exists(P_GUARD) && !log_has("registered:"));
''',
     '''        wait_log("registered: RFCOMM channel 5");       /* the stack gave 5 in the car (2027-01-01): used, and told to the phone */
        CHECK(calls_eq(3, "reg", "sdp_add", "sdp_add") && !exists(P_GUARD));
        CHECK(g_sdp[0].val[1][13] == 5 && wlcp_test_svc_mem()[0] == 5);
    } else if (!strcmp(c, "id_bad")) {
        id_ret = 31;
        start(); trigger();
        wait_log("RF_DeregisterServerChannel rc=0");
        wait_log("is not a server channel");
        msleep(50);
        CHECK(calls_eq(2, "reg", "dereg"));
        CHECK(!exists(P_GUARD) && !log_has("registered:"));
'''),
])
edit('test/bthook_reg_test.c', [('        id_ret = 6; rc_dereg = 0xb;\n', '        id_ret = 31; rc_dereg = 0xb;\n')])
edit('test/run_test.sh', [(' happy id5 reg_fail ', ' happy id5 id_bad reg_fail ')])
