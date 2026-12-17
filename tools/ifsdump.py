import sys,struct,os
d=open(sys.argv[1],'rb').read()
outdir=sys.argv[2] if len(sys.argv)>2 else None
pos=0
while True:
    h=d.find(b'imagefs',pos)
    if h<0: break
    pos=h+7
    flags=d[h+7]
    image_size,hdr_dir_size,dir_offset=struct.unpack_from('<III',d,h+8)
    print("imagefs at",hex(h),"flags",flags,"size",image_size,"dirsize",hdr_dir_size,"diroff",dir_offset)
    if not (0<dir_offset<0x1000 and 0<image_size<=len(d)): continue
    p=h+dir_offset; n=0
    while p<h+hdr_dir_size and p<len(d):
        size,extoff,ino,mode,gid,uid,mtime=struct.unpack_from('<HHIIIII',d,p)
        if size==0: break
        body=p+24
        typ=mode&0o170000
        if typ==0o100000:
            off,fsz=struct.unpack_from('<II',d,body); name=d[body+8:d.index(b'\0',body+8)].decode('latin1')
            print(f"F {fsz:9d} {name}")
            if outdir:
                fp=os.path.join(outdir,name.lstrip('/'))
                os.makedirs(os.path.dirname(fp) or outdir,exist_ok=True)
                open(fp,'wb').write(d[h+off:h+off+fsz])
        elif typ==0o040000:
            name=d[body:d.index(b'\0',body)].decode('latin1'); print("D",name)
        elif typ==0o120000:
            so,ss=struct.unpack_from('<HH',d,body); name=d[body+4:d.index(b'\0',body+4)].decode('latin1')
            tgt=d[body+4+so:body+4+so+ss].decode('latin1'); print("L",name,"->",tgt)
        else:
            print("?",oct(mode))
        p+=size; n+=1
