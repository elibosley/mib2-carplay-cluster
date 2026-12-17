import sys,struct,lzo
d=open(sys.argv[1],'rb').read()
start=int(sys.argv[3],0) if len(sys.argv)>3 else 0
sig,ver,f1,f2,hsz,mach,sva,pb,ip,rp,rs,ss,sts,ifp,ifs=struct.unpack_from('<IHBBHHIIIIIIIII',d,start)
p=start+ss; out=bytearray()
while True:
    n=struct.unpack_from('>H',d,p)[0]; p+=2
    if n==0: break
    out+=lzo.decompress(d[p:p+n],False,0x20000); p+=n
open(sys.argv[2],'wb').write(out)
print("decompressed",len(out),"expected",ifs,"imagefs at",out.find(b'imagefs'))
