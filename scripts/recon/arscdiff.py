"""Compare the resource tables of two APKs value by value.

    python3 -I -B scripts/recon/arscdiff.py stock.apk patched.apk

The patcher re-encodes resources.arsc, so the file always differs. What must not differ is any
value: this prints the package names, and every entry whose value changed. Morphe replaces the
placeholder name Gboard gives most resources, 0_resource_name_obfuscated, with <type>_0x<id>;
that is reported separately and is expected.
"""
import os
import struct
import sys
import zipfile

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from apkx import OBFUSCATED_NAME, _entry_offsets, read_string_pool  # noqa: E402


def entries(buf):
    """Package names, and {(id, config): (entry name, value)} for every entry."""
    out, packages = {}, []
    _t, hsize, _s, _p = struct.unpack_from("<HHII", buf, 0)
    off, strings = hsize, None
    while off < len(buf):
        ct, ch, cs = struct.unpack_from("<HHI", buf, off)
        if ct == 0x0001 and strings is None:
            strings, _ = read_string_pool(buf, off)
        elif ct == 0x0200:
            pkg = struct.unpack_from("<I", buf, off + 8)[0]
            packages.append(buf[off + 12:off + 268].decode("utf-16-le").rstrip("\x00"))
            keys, _ = read_string_pool(buf, off + struct.unpack_from("<I", buf, off + 276)[0])
            p, end = off + ch, off + cs
            while p < end:
                t, th, ts = struct.unpack_from("<HHI", buf, p)
                if t == 0x0201:
                    tid, flags = buf[p + 8], buf[p + 9]
                    count, estart = struct.unpack_from("<II", buf, p + 12)
                    cfg_size = struct.unpack_from("<I", buf, p + 20)[0]
                    cfg = buf[p + 24:p + 20 + cfg_size].rstrip(b"\x00").hex()

                    def value(dtype, data):
                        return ("string", strings[data]) if dtype == 0x03 else (dtype, data)

                    for idx, o in _entry_offsets(buf, p, th, flags, count):
                        rid = (pkg << 24) | (tid << 16) | idx
                        e = p + estart + o
                        esize, eflags = struct.unpack_from("<HH", buf, e)
                        if eflags & 0x0008:  # compact
                            name, v = keys[esize], value(eflags >> 8, struct.unpack_from("<I", buf, e + 4)[0])
                        elif eflags & 0x0001:  # map, such as a style
                            parent, n = struct.unpack_from("<II", buf, e + 8)
                            q, items = e + esize, []
                            for _ in range(n):
                                attr, _vs, _r, dtype, data = struct.unpack_from("<IHBBI", buf, q)
                                items.append((attr, value(dtype, data)))
                                q += 12
                            name, v = keys[struct.unpack_from("<I", buf, e + 4)[0]], (parent, tuple(items))
                        else:
                            _vs, _r, dtype, data = struct.unpack_from("<HBBI", buf, e + 8)
                            name, v = keys[struct.unpack_from("<I", buf, e + 4)[0]], value(dtype, data)
                        out[(rid, cfg)] = (name, v)
                p += ts
        off += cs
    return packages, out


def main(a_path, b_path):
    pa, ea = entries(zipfile.ZipFile(a_path).read("resources.arsc"))
    pb, eb = entries(zipfile.ZipFile(b_path).read("resources.arsc"))
    print("packages:", pa, "->", pb)
    print("entries: %d -> %d (only in first: %d, only in second: %d)"
          % (len(ea), len(eb), len(set(ea) - set(eb)), len(set(eb) - set(ea))))
    common = set(ea) & set(eb)
    values = sorted(k for k in common if ea[k][1] != eb[k][1])
    renamed = [k for k in common if ea[k][0] != eb[k][0]]
    real_renamed = [k for k in renamed if ea[k][0] != OBFUSCATED_NAME]
    print("changed values:", len(values))
    for k in values[:20]:
        print("  0x%08x [%s] %s -> %s" % (k[0], k[1], str(ea[k])[:110], str(eb[k])[:110]))
    print("placeholder names replaced: %d (expected)" % (len(renamed) - len(real_renamed)))
    print("real names changed:", len(real_renamed), [(hex(k[0]), ea[k][0], eb[k][0]) for k in real_renamed[:5]])


if __name__ == "__main__":
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    main(sys.argv[1], sys.argv[2])
