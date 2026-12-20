"""constants.py <retargeted.so> <fresh compile.so> [allowed difference...]: compare the sets of address constants"""
import re,subprocess,sys
def consts(f):
    out=subprocess.run(['arm-linux-gnueabi-objdump','-d','-M','reg-names-raw',f],capture_output=True,text=True).stdout
    low={}; vals=set(); lows={}
    for l in out.splitlines():
        m=re.match(r'^\s*([0-9a-f]+):\s+([0-9a-f]{8})\s+(\S+)\s*(.*)$',l)
        if not m: 
            if re.match(r'^[0-9a-f]+ <',l): low={}
            continue
        w,mn,ops=int(m[2],16),m[3],m[4]; rd=ops.split(',')[0].strip()
        if mn=='.word' : 
            v=w
            vals.add(v)
            continue
        if mn.startswith('movt'):
            hi=(w>>4&0xf000)|(w&0xfff)
            if low.get(rd) is not None: vals.add(hi<<16|low[rd])
            continue
        if mn.startswith('movw'): low[rd]=(w>>4&0xf000)|(w&0xfff)
        elif re.match(r'^mov[a-z]*$',mn) and '#' in ops:
            i=w&0xff;r=(w>>8&15)*2;v=((i>>r)|(i<<(32-r)))&0xffffffff if r else i; low[rd]=v if v<65536 else None
            if v>=65536: vals.add(v)
    return {v for v in vals if 0x110000<=v<0x500000 or v in (0x27f44885,0x82bfaa18,0x183ddbc8,0x735070d6)}
a, b = consts(sys.argv[1]), consts(sys.argv[2])
allowed = {int(x, 16) for x in sys.argv[3:]}
bad = (a ^ b) - allowed
print(sys.argv[1].split('/')[-1], len(a & b), 'constants the same; unexplained:', [hex(x) for x in sorted(bad)])
sys.exit(1 if bad or not a & b else 0)
