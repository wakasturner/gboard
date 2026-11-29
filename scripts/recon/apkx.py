"""Read a Gboard APK's compiled XML and resource table straight from the zip.

Never unzip a Gboard APK onto a case-insensitive disk (the macOS default): hundreds of its file
names differ only by case, and extracting overwrites some files with others.

    from apkx import Apk
    apk = Apk("gboard.apk")
    apk.dump("res/bU_.xml")          # compiled XML as indented text
    apk.path("0x7f1706ed")           # resource id -> file in the APK
    apk.patcher_path("0x7f1706ed")   # -> res/xml/xml_0x7f1706ed.xml, as Morphe names it
    apk.patcher_ref("@0x7f0b0024")   # -> @id/C01
"""
import re
import struct
import zipfile

OBFUSCATED_NAME = "0_resource_name_obfuscated"


def read_string_pool(buf, off):
    _type, hsize, size, count, _styles, flags, str_start, _sty = struct.unpack_from("<HHIIIIII", buf, off)
    utf8 = bool(flags & 0x100)
    offsets = struct.unpack_from("<%dI" % count, buf, off + hsize)
    base, out = off + str_start, []
    for o in offsets:
        p = base + o
        if utf8:
            n = buf[p]
            p += 2 if n & 0x80 else 1
            ln = buf[p]
            p += 1
            if ln & 0x80:
                ln = ((ln & 0x7F) << 8) | buf[p]
                p += 1
            out.append(buf[p:p + ln].decode("utf-8", "replace"))
        else:
            ln = struct.unpack_from("<H", buf, p)[0]
            p += 2
            if ln & 0x8000:
                ln = ((ln & 0x7FFF) << 16) | struct.unpack_from("<H", buf, p)[0]
                p += 2
            out.append(buf[p:p + ln * 2].decode("utf-16-le", "replace"))
    return out, off + size


def fmt_value(strings, raw, dtype, data):
    if raw != 0xFFFFFFFF:
        return strings[raw]
    if dtype == 0x01:
        return "@0x%08x" % data
    if dtype == 0x02:
        return "?0x%08x" % data
    if dtype == 0x03:
        return strings[data]
    if dtype == 0x12:
        return "true" if data else "false"
    if dtype == 0x11:
        return "0x%x" % data
    if dtype == 0x10:
        return str(struct.unpack("<i", struct.pack("<I", data))[0])
    if dtype == 0x04:
        return str(struct.unpack("<f", struct.pack("<I", data))[0])
    return "(type%#x)%#x" % (dtype, data)


def dump_bytes(buf):
    """Compiled Android XML as indented text, one element per line."""
    off, strings, depth, lines = 8, [], 0, []
    while off < len(buf):
        ctype, _hsize, csize = struct.unpack_from("<HHI", buf, off)
        if ctype == 0x0001:
            strings, _ = read_string_pool(buf, off)
        elif ctype == 0x0102:
            _ns, name, aoff, asize, acount = struct.unpack_from("<IIHHH", buf, off + 16)
            attrs, p = [], off + 16 + aoff
            for _ in range(acount):
                _ans, aname, raw, _vs, _r, dtype, data = struct.unpack_from("<IIIHBBI", buf, p)
                attrs.append('%s="%s"' % (strings[aname], fmt_value(strings, raw, dtype, data)))
                p += asize
            lines.append("  " * depth + "<" + strings[name] + (" " + " ".join(attrs) if attrs else "") + ">")
            depth += 1
        elif ctype == 0x0103:
            depth -= 1
        off += csize
    return "\n".join(lines)


def _entry_offsets(buf, p, th, flags, count):
    base = p + th
    if flags & 0x01:  # sparse
        return [(i, o * 4) for i, o in (struct.unpack_from("<HH", buf, base + k * 4) for k in range(count))]
    if flags & 0x02:  # 16-bit offsets
        return [(k, o * 4) for k in range(count)
                for o in [struct.unpack_from("<H", buf, base + k * 2)[0]] if o != 0xFFFF]
    return [(k, o) for k in range(count)
            for o in [struct.unpack_from("<I", buf, base + k * 4)[0]] if o != 0xFFFFFFFF]


def parse_arsc(buf):
    """Return (names, files): names[id] = (type, entry name); files[id] = [(config hex, path), ...]."""
    names, files = {}, {}
    _t, hsize, _size, _pkgs = struct.unpack_from("<HHII", buf, 0)
    off, gstrings = hsize, None
    while off < len(buf):
        ctype, chsize, csize = struct.unpack_from("<HHI", buf, off)
        if ctype == 0x0001 and gstrings is None:
            gstrings, _ = read_string_pool(buf, off)
        elif ctype == 0x0200:
            pkg_id = struct.unpack_from("<I", buf, off + 8)[0]
            type_names, _ = read_string_pool(buf, off + struct.unpack_from("<I", buf, off + 268)[0])
            key_names, _ = read_string_pool(buf, off + struct.unpack_from("<I", buf, off + 276)[0])
            p, end = off + chsize, off + csize
            while p < end:
                t, th, ts = struct.unpack_from("<HHI", buf, p)
                if t == 0x0201:
                    tid, flags = buf[p + 8], buf[p + 9]
                    count, estart = struct.unpack_from("<II", buf, p + 12)
                    cfg_size = struct.unpack_from("<I", buf, p + 20)[0]
                    cfg = buf[p + 24:p + 20 + cfg_size].rstrip(b"\x00").hex()
                    for idx, o in _entry_offsets(buf, p, th, flags, count):
                        rid = "0x%08x" % ((pkg_id << 24) | (tid << 16) | idx)
                        e = p + estart + o
                        esize, eflags = struct.unpack_from("<HH", buf, e)
                        if eflags & 0x0008:  # compact entry
                            key, dtype, data = esize, eflags >> 8, struct.unpack_from("<I", buf, e + 4)[0]
                        else:
                            key = struct.unpack_from("<I", buf, e + 4)[0]
                            dtype = data = None
                            if not eflags & 0x0001:
                                _vs, _r, dtype, data = struct.unpack_from("<HBBI", buf, e + 8)
                        names.setdefault(rid, (type_names[tid - 1], key_names[key]))
                        if dtype == 0x03 and gstrings[data].startswith("res/"):
                            files.setdefault(rid, []).append((cfg, gstrings[data]))
                p += ts
        off += csize
    return names, files


class Apk:
    def __init__(self, path):
        self.zip = zipfile.ZipFile(path)
        self.names, self.files = parse_arsc(self.zip.read("resources.arsc"))
        self.path2id = {f[1]: rid for rid, fs in self.files.items() for f in fs}
        self._cache = {}

    def dump(self, path):
        if path not in self._cache:
            self._cache[path] = dump_bytes(self.zip.read(path))
        return self._cache[path]

    def xml_paths(self):
        return [n for n in self.zip.namelist() if n.startswith("res/") and n.endswith(".xml")]

    def path(self, rid):
        """The file of the default configuration of a file resource."""
        configs = self.files[rid]
        default = [p for cfg, p in configs if cfg == ""]
        return (default or [configs[0][1]])[0]

    def configs(self, rid):
        return self.files.get(rid, [])

    def patcher_name(self, rid):
        """Entry name as Morphe decodes it: the real name, or <type>_0x<id> for obfuscated names."""
        rtype, name = self.names[rid]
        return "%s_%s" % (rtype, rid) if name == OBFUSCATED_NAME else name

    def patcher_path(self, rid):
        return "res/%s/%s.xml" % (self.names[rid][0], self.patcher_name(rid))

    def patcher_ref(self, ref):
        """'@0x7f0b0024' -> '@id/C01', as Morphe's resourceXml() reads references."""
        rid = ref.lstrip("@")
        return "@%s/%s" % (self.names[rid][0], self.patcher_name(rid))

    def refs(self, path, attrs=("href", "main_def", "lang_def", "layout")):
        pat = r'(?:%s)="@(0x[0-9a-f]+)"' % "|".join(attrs)
        return [self.path(i) for i in re.findall(pat, self.dump(path)) if i in self.files]

    def closure(self, path, attrs=("href", "main_def", "lang_def", "layout")):
        seen, stack = [], [path]
        while stack:
            n = stack.pop()
            if n in seen:
                continue
            seen.append(n)
            stack.extend(self.refs(n, attrs))
        return seen

    def users(self, rid):
        """Files whose XML mentions @rid anywhere."""
        needle = "@" + rid + '"'
        return [p for p in self.xml_paths() if needle in self.dump(p)]


class Node:
    """An element of a dumped XML file: tag, attributes, children."""

    def __init__(self, tag, attrs, line):
        self.tag, self.attrs, self.line, self.children = tag, attrs, line, []

    def __repr__(self):
        return self.line.strip()


def tree(text):
    """Parse the output of dump_bytes() into a Node tree; returns the root."""
    root, stack = None, []
    for line in text.splitlines():
        depth = (len(line) - len(line.lstrip())) // 2
        m = re.match(r"\s*<([^\s>]+)\s?(.*)>$", line)
        if m is None:  # the rest of an attribute value that holds a line break
            continue
        node = Node(m.group(1), dict(re.findall(r'([\w:]+)="([^"]*)"', m.group(2))), line)
        del stack[depth:]
        if stack:
            stack[-1].children.append(node)
        else:
            root = node
        stack.append(node)
    return root


def default_body_layout(node):
    """The body layout a keyboard uses on a phone: taking the <else> of every branch chain, so not
    the physical keyboard simulator, not a tablet, not split. None if the node picks no layout."""
    chain_else = None
    for child in node.children:
        if child.tag == "view" and child.attrs.get("type") == "body" and "layout" in child.attrs:
            return child.attrs["layout"]
        if child.tag == "else":
            chain_else = child
    return default_body_layout(chain_else) if chain_else else None
