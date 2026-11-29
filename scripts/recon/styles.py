"""Print style resources: parent and attribute values. Usage: styles.py <apk> <0xid>..."""
import struct
import sys
import zipfile
import os

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from apkx import read_string_pool  # noqa: E402

buf = zipfile.ZipFile(sys.argv[1]).read("resources.arsc")
want = {int(x, 16) for x in sys.argv[2:]}
bags = {}
_t, hsize, _s, _p = struct.unpack_from("<HHII", buf, 0)
off, g = hsize, None
while off < len(buf):
    ct, ch, cs = struct.unpack_from("<HHI", buf, off)
    if ct == 0x0001 and g is None:
        g, _ = read_string_pool(buf, off)
    elif ct == 0x0200:
        pkg = struct.unpack_from("<I", buf, off + 8)[0]
        p, end = off + ch, off + cs
        while p < end:
            t, th, ts = struct.unpack_from("<HHI", buf, p)
            if t == 0x0201:
                tid, flags = buf[p + 8], buf[p + 9]
                count, estart = struct.unpack_from("<II", buf, p + 12)
                cfg_size = struct.unpack_from("<I", buf, p + 20)[0]
                cfg = buf[p + 20:p + 20 + cfg_size]
                base = p + th
                pairs = []
                if flags & 0x01:
                    pairs = [struct.unpack_from("<HH", buf, base + i * 4) for i in range(count)]
                    pairs = [(i, o * 4) for i, o in pairs]
                elif flags & 0x02:
                    pairs = [(i, o * 4) for i in range(count) for o in [struct.unpack_from("<H", buf, base + i * 2)[0]] if o != 0xFFFF]
                else:
                    pairs = [(i, o) for i in range(count) for o in [struct.unpack_from("<I", buf, base + i * 4)[0]] if o != 0xFFFFFFFF]
                for idx, o in pairs:
                    rid = (pkg << 24) | (tid << 16) | idx
                    if rid not in want:
                        continue
                    e = p + estart + o
                    esize, eflags = struct.unpack_from("<HH", buf, e)
                    if not eflags & 0x0001:
                        continue
                    parent, n = struct.unpack_from("<II", buf, e + 8)
                    q = e + esize
                    items = []
                    for _ in range(n):
                        name, _vs, _r, dt, data = struct.unpack_from("<IHBBI", buf, q)
                        val = g[data] if dt == 0x03 else ("@0x%08x" % data if dt == 0x01 else "t%x:%#x" % (dt, data))
                        items.append("%08x=%s" % (name, val))
                        q += 12
                    default_cfg = all(b == 0 for b in cfg[4:])
                    bags.setdefault(rid, []).append(("default" if default_cfg else cfg[4:].hex()[:24], "parent=@0x%08x" % parent, items))
            p += ts
    off += cs
for rid in sorted(want):
    for cfg, parent, items in bags.get(rid, []):
        print("0x%08x [%s] %s" % (rid, cfg, parent))
        for it in items:
            print("    ", it)
