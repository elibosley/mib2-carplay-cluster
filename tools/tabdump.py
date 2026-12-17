import sys,struct
from elftools.elf.elffile import ELFFile
from elftools.elf.relocation import RelocationSection
f=open(sys.argv[1],'rb'); e=ELFFile(f)
syms={}; byname={}
for s in e.get_section_by_name('.dynsym').iter_symbols():
    if s['st_value']: syms.setdefault(s['st_value'],s.name); byname[s.name]=s
st=e.get_section_by_name('.symtab')
if st:
    for s in st.iter_symbols():
        if s['st_value'] and s.name: syms.setdefault(s['st_value']&~1,s.name); byname.setdefault(s.name,s)
rel={}
for sec in e.iter_sections():
    if isinstance(sec,RelocationSection):
        ds=e.get_section(sec['sh_link'])
        for r in sec.iter_relocations():
            sym=ds.get_symbol(r['r_info_sym']).name if r['r_info_sym'] else None
            rel[r['r_offset']]=(r['r_info_type'],sym)
def rd(va,n):
    for seg in e.iter_segments():
        if seg['p_type']=='PT_LOAD' and seg['p_vaddr']<=va<seg['p_vaddr']+seg['p_filesz']:
            return seg.data()[va-seg['p_vaddr']:va-seg['p_vaddr']+n]
def name(v): return syms.get(v&~1, hex(v))
def cstr(va):
    b=rd(va,200); return b[:b.index(b'\0')].decode('latin1') if b and b'\0' in b else None
def dump(sym,stride,count=None):
    s=byname[sym]; va=s['st_value']; size=s['st_size']; n=size//stride if count is None else count
    print(f"== {sym} @{va:#x} size {size} stride {stride}")
    for k in range(n):
        row=[]
        for w in range(stride//4):
            a=va+k*stride+w*4; v=struct.unpack('<I',rd(a,4))[0]
            r=rel.get(a)
            if r and r[1]: row.append(f"&{r[1]}")
            elif r: 
                s2=cstr(v) if v<0xb0000 else None
                row.append(name(v) if v in syms or (v&~1) in syms else (repr(s2) if s2 and len(s2)>2 else hex(v)))
            else: row.append(hex(v))
        print(k, ' '.join(row))
dump(sys.argv[2],int(sys.argv[3]),int(sys.argv[4]) if len(sys.argv)>4 else None)
