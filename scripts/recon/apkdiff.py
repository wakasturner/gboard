"""Compare two APKs file by file, and show decoded diffs of changed XML.

    python3 -I -B scripts/recon/apkdiff.py stock.apk patched.apk [--xml]

Prints the entries that were added, removed or changed. With --xml, also prints a unified diff
of every changed compiled XML file (layouts, keyboards, the manifest), decoded to text.
For the stock vs patched check of this repo, the only changed entries should be the files
listed in docs/DEVELOPMENT.md; run arscdiff.py for resources.arsc.
"""
import difflib
import hashlib
import os
import sys
import zipfile

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from apkx import dump_bytes  # noqa: E402


def digest(z, name):
    return hashlib.sha256(z.read(name)).hexdigest()


def main(a_path, b_path, show_xml):
    a, b = zipfile.ZipFile(a_path), zipfile.ZipFile(b_path)
    na, nb = set(a.namelist()), set(b.namelist())
    changed = sorted(n for n in na & nb if digest(a, n) != digest(b, n))
    print("entries: %d -> %d" % (len(na), len(nb)))
    print("removed:", sorted(na - nb))
    print("added:  ", sorted(nb - na))
    print("changed:", changed)
    if not show_xml:
        return
    for name in changed:
        if not name.endswith(".xml"):
            continue
        x = dump_bytes(a.read(name)).replace("com.google.android.libraries.inputmethod.widgets.", "")
        y = dump_bytes(b.read(name)).replace("com.google.android.libraries.inputmethod.widgets.", "")
        print("\n####", name)
        for line in difflib.unified_diff(x.splitlines(), y.splitlines(), lineterm="", n=1):
            print(line[:240])


if __name__ == "__main__":
    args = [x for x in sys.argv[1:] if x != "--xml"]
    if len(args) != 2:
        sys.exit(__doc__)
    main(args[0], args[1], "--xml" in sys.argv)
