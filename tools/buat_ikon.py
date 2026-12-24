import zlib, struct

N = 512
garis = [
    ((170,176),(96,256),(60,220,255)), ((96,256),(170,336),(60,220,255)),
    ((296,150),(216,362),(255,90,170)),
    ((342,176),(416,256),(60,220,255)), ((416,256),(342,336),(60,220,255)),
]

def jarak(x, y, a, b):
    dx, dy = b[0]-a[0], b[1]-a[1]
    t = max(0, min(1, ((x-a[0])*dx + (y-a[1])*dy) / (dx*dx + dy*dy)))
    return ((x-a[0]-t*dx)**2 + (y-a[1]-t*dy)**2) ** 0.5

data = bytearray()
for y in range(N):
    data.append(0)
    for x in range(N):
        qx = max(abs(x-255.5) - 146, 0)
        qy = max(abs(y-255.5) - 146, 0)
        alpha = max(0, min(1, 110.5 - (qx*qx + qy*qy) ** 0.5))
        t = (x + y) / 1022
        c = [24 + 40*t, 28 + 2*t, 52 + 44*t]
        for a, b, w in garis:
            k = max(0, min(1, 22.5 - jarak(x, y, a, b)))
            if k:
                c = [c[i]*(1-k) + w[i]*k for i in range(3)]
        data += bytes([int(c[0]), int(c[1]), int(c[2]), int(255*alpha)])

def blok(n, d):
    return struct.pack(">I", len(d)) + n + d + struct.pack(">I", zlib.crc32(n + d))

png = (b"\x89PNG\r\n\x1a\n" + blok(b"IHDR", struct.pack(">IIBBBBB", N, N, 8, 6, 0, 0, 0))
       + blok(b"IDAT", zlib.compress(bytes(data), 9)) + blok(b"IEND", b""))
open("res/drawable/icon.png", "wb").write(png)
print("IKON OK")
