import sys,struct
d=open(sys.argv[1],'rb').read()
pos=0;out=[]
while True:
    i=d.find(b'\x7fELF\x01\x01\x01',pos)
    if i<0: break
    pos=i+4
    try:
        e_type,e_machine=struct.unpack_from('<HH',d,i+16)
        shoff=struct.unpack_from('<I',d,i+32)[0]; phoff=struct.unpack_from('<I',d,i+28)[0]
        phnum=struct.unpack_from('<H',d,i+44)[0]
        soname=None; dynamic=None
        # find PT_DYNAMIC and PT_LOAD to resolve strtab
        loads=[];dyn=None
        for k in range(phnum):
            p=i+phoff+k*32
            pt,off,va,pa,fsz,msz,fl,al=struct.unpack_from('<8I',d,p)
            if pt==1: loads.append((va,off,fsz))
            if pt==2: dyn=(off,fsz)
        def v2o(va):
            for lva,loff,lfs in loads:
                if lva<=va<lva+lfs: return i+loff+(va-lva)
        if dyn:
            strtab=None;sonidx=None
            for k in range(0,dyn[1],8):
                tag,val=struct.unpack_from('<iI',d,i+dyn[0]+k)
                if tag==5: strtab=val
                if tag==14: sonidx=val
                if tag==0: break
            if strtab is not None and sonidx is not None:
                o=v2o(strtab)
                if o: soname=d[o+sonidx:d.index(b'\0',o+sonidx)].decode('latin1')
        out.append((i,e_type,soname))
    except Exception as ex:
        pass
for i,t,s in out:
    if s or len(sys.argv)>2: print(hex(i),t,s)
