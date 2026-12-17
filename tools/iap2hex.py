import struct
def p(pid, payload=b""): return struct.pack(">HH", 4+len(payload), pid) + payload
def u8(v): return bytes([v])
def u16(v): return struct.pack(">H", v)
def u32(v): return struct.pack(">I", v)
def s(v): return v.encode()+b"\0"
def u16l(vs): return b"".join(u16(x) for x in vs)
def frame(mid, body): return struct.pack(">HHH", 0x4040, 6+len(body), mid) + body
def hx(b): return " ".join(f"{x:02x}" for x in b)

comp = p(0,u16(42))+p(1,s("RouteGuidance"))+p(2,u16(64))+p(4,u16(64))+p(6,u16(8))+p(7,u16(64))+p(8,u16(8))
print("component param 30:", hx(p(30, comp)), "len", len(p(30,comp)))
start = p(0,u16(42))+p(1)+p(2)
print("0x5200 frame:", hx(frame(0x5200, start)))
sent = [0xaa01,0xaa03,0x5000,0x5002,0x5200,0x5203,0xae00,0xae02,0x4157,0x4159,0x4154,0x4156,0xae03,0x4301]
recv = [0xaa00,0xaa02,0xaa04,0xaa05,0xea00,0xea01,0x5001,0x5201,0x5202,0x5204,0xae01,0x4158,0x4155,0x4300]
print("param6 wired:", hx(p(6,u16l(sent))))
print("param7 wired:", hx(p(7,u16l(recv))))
# test-style examples
m = p(1,u16(7))+p(3,u8(2))+p(4,s("Main Street"))
print("0x5202 example:", hx(frame(0x5202, m)))
r = p(1,u8(1))+p(0x0a,u32(350))+p(0x0d,u16l([7]))
print("0x5201 example:", hx(frame(0x5201, r)))
src = p(0x13, s("Google Maps"))
print("0x5201 source-only:", hx(frame(0x5201, p(1,u8(1))+src)))
