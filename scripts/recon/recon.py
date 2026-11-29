"""Find what the Japanese QWERTY patch edits in a Gboard APK, and print its Kotlin constants.

    python3 -I -B scripts/recon/recon.py gboard.apk

Follows the chain the patch relies on, checks each link, and stops with a message when the APK
is laid out differently. Then the patch logic needs a look, not only new ids:

  ー key (a softkey labelled ー typing "-") -> the Japanese QWERTY keyboard using it
  -> its phone grid, and the phone grid of its number-row variant
  -> the letter rows each grid includes -> the middle row slots and the Shift slot
  -> the include that binds the Shift slot in every mode
  -> English QWERTY (normal and number row) -> its letter rows.
"""
import os
import re
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from apkx import Apk, default_body_layout, tree  # noqa: E402

SKV = "com.google.android.libraries.inputmethod.widgets.SoftKeyView"


def fail(message):
    sys.exit("STOP: " + message)


def walk(node, inside_number_row=False):
    """(node, whether it is inside <if enable_number_row="true">) for every node."""
    yield node, inside_number_row
    here = inside_number_row or (node.tag == "if" and node.attrs.get("enable_number_row") == "true")
    for child in node.children:
        yield from walk(child, here)


def row_slots(apk, path):
    """[[(slot id, weight, style), ...] per row] of a rows layout, without Spaces."""
    root = tree(apk.dump(path))
    return [[(k.attrs.get("id"), k.attrs.get("layout_weight"), k.attrs.get("style"))
             for k in row.children if k.tag == SKV]
            for row in root.children if row.tag == "LinearLayout"]


def phone_grid(apk, keyboard_path):
    keyboard = next((n for n in tree(apk.dump(keyboard_path)).children if n.tag == "keyboard"), None)
    layout = default_body_layout(keyboard) if keyboard else None
    if layout is None:
        fail("%s picks no phone grid" % keyboard_path)
    return layout.lstrip("@")


def rows_of(apk, grid_id):
    includes = re.findall(r'<include layout="@(0x[0-9a-f]+)"', apk.dump(apk.path(grid_id)))
    rows = [i for i in includes if apk.dump(apk.path(i)).count("<" + SKV) >= 25]
    if len(rows) != 1:
        fail("grid %s: expected one included letter-rows layout, found %s" % (apk.path(grid_id), rows))
    return rows[0]


def keyboards_included(apk, path, number_row):
    """Keyboards that [path] includes, inside or outside <if enable_number_row="true">."""
    found = []
    for node, in_number_row in walk(tree(apk.dump(path))):
        rid = node.attrs.get("href", "").lstrip("@")
        if node.tag == "include" and in_number_row == number_row and rid in apk.files:
            included = apk.path(rid)
            text = apk.dump(included)
            if "<keyboard" in text and re.search(r'<view layout="@0x[0-9a-f]+" type="body">', text):
                found.append(included)
    return found


def main(apk_path):
    apk = Apk(apk_path)
    manifest = tree(apk.dump("AndroidManifest.xml")).attrs
    print("APK", manifest.get("package"), manifest.get("versionName"), "code", manifest.get("versionCode"))

    keys = [(p, n.attrs["id"]) for p in apk.xml_paths() for n, _ in walk(tree(apk.dump(p)))
            if n.tag == "softkey" and n.attrs.get("label") == "ー" and n.attrs.get("press_data") == "-"]
    if len(keys) != 1:
        fail("expected one ー softkey (label ー, press_data -), found %s" % keys)
    softkeys_path, choonpu_key = keys[0]
    softkeys_id = apk.path2id[softkeys_path]

    keyboards = [p for p in apk.users(softkeys_id) if "LatinJapanesePrimeKeyboard" in apk.dump(p)]
    if len(keyboards) != 1:
        fail("expected one LatinJapanesePrimeKeyboard using %s, found %s" % (softkeys_path, keyboards))
    keyboard = keyboards[0]
    keyboard_id = apk.path2id[keyboard]
    number_row_keyboards = keyboards_included(apk, keyboard, number_row=True)
    if len(number_row_keyboards) != 1:
        fail("expected one number-row variant of the Japanese keyboard, found %s" % number_row_keyboards)

    jp = {}
    for mode, kb in (("normal", keyboard), ("number row", number_row_keyboards[0])):
        grid_id = phone_grid(apk, kb)
        rows_id = rows_of(apk, grid_id)
        rows = row_slots(apk, apk.path(rows_id))
        if len(rows) != 3 or len(rows[1]) != 10:
            fail("Japanese %s rows: expected 3 rows with 10 middle slots, found %s" % (mode, [len(r) for r in rows]))
        jp[mode] = dict(grid=grid_id, rows=rows_id, middle=rows[1], shift=rows[2][0][0])
    if jp["normal"]["middle"] and [s[0] for s in jp["normal"]["middle"]] != [s[0] for s in jp["number row"]["middle"]]:
        fail("the two Japanese grids use different middle row slots")
    middle = jp["normal"]["middle"]
    slot_a, slot_l, slot_choonpu, slot_shift = middle[0][0], middle[8][0], middle[9][0], jp["normal"]["shift"]

    # The include of the Japanese keyboard that binds the Shift slot in every mode.
    shift_includes = []
    body_views = [n for n in tree(apk.dump(keyboard)).children[0].children if n.tag == "view" and "layout" not in n.attrs]
    for view in body_views:
        for child in view.children:
            rid = child.attrs.get("href", "").lstrip("@")
            if child.tag == "include" and rid in apk.files and ('view_id="%s"' % slot_shift) in apk.dump(apk.path(rid)):
                shift_includes.append(rid)
    if len(shift_includes) != 1:
        fail("expected one unconditional include binding the Shift slot, found %s" % shift_includes)
    shift_mapping_id = shift_includes[0]

    entry = next(((p, m.group(1)) for p in apk.xml_paths() for m in
                  [re.search(r'main_def="@(0x[0-9a-f]+)" pk_language_tag="en" variant="qwerty"', apk.dump(p))] if m), None)
    if entry is None:
        fail("no English QWERTY IME entry")
    english_main = apk.path(entry[1])
    en = {}
    for mode, number_row in (("normal", False), ("number row", True)):
        kbs = keyboards_included(apk, english_main, number_row)
        if len(kbs) != 1:
            fail("expected one English %s keyboard in %s, found %s" % (mode, english_main, kbs))
        rows_id = rows_of(apk, phone_grid(apk, kbs[0]))
        en[mode] = dict(rows=rows_id, middle=row_slots(apk, apk.path(rows_id))[1])

    english_files = set(apk.closure(english_main, ("href", "layout")))
    checks = {
        "Japanese keyboard used only by its IME entry": len(apk.users(keyboard_id)) == 1,
        "Japanese grids used only by Japanese keyboards":
            all(apk.users(jp[m]["grid"]) == [k] for m, k in (("normal", keyboard), ("number row", number_row_keyboards[0]))),
        "English loads no Japanese keyboard or grid":
            not english_files & {keyboard, apk.path(jp["normal"]["grid"]), apk.path(jp["number row"]["grid"])},
        "English middle rows have 9 slots, a..l": all(
            len(en[m]["middle"]) == 9 and en[m]["middle"][0][0] == slot_a and en[m]["middle"][-1][0] == slot_l for m in en),
        "English a/l slots wider than Japanese": all(
            float(en[m]["middle"][0][1]) > float(jp[m]["middle"][0][1]) for m in en),
        "every edited or copied file has one configuration": all(len(apk.configs(i)) == 1 for i in [
            keyboard_id, softkeys_id] + [jp[m][k] for m in jp for k in ("grid", "rows")] + [en[m]["rows"] for m in en]),
    }
    for name, ok in checks.items():
        print("%-4s %s" % ("ok" if ok else "FAIL", name))
    if not all(checks.values()):
        fail("a check failed; read the patch logic before changing only the ids")

    print("\nShared, only read:", ", ".join("%s (%d users)" % (apk.path(i), len(apk.users(i)))
                                         for i in (jp["normal"]["rows"], jp["number row"]["rows"], shift_mapping_id)))
    p, r = apk.patcher_path, apk.patcher_ref
    print("\nConstants for JapaneseQwertyLayoutPatch.kt:\n")
    for name, value in [
        ("JAPANESE_KEYBOARD", p(keyboard_id)),
        ("JAPANESE_GRID", p(jp["normal"]["grid"])),
        ("JAPANESE_GRID_REF", r("@" + jp["normal"]["grid"])),
        ("JAPANESE_ROWS", p(jp["normal"]["rows"])),
        ("JAPANESE_ROWS_REF", r("@" + jp["normal"]["rows"])),
        ("ENGLISH_ROWS", p(en["normal"]["rows"])),
        ("JAPANESE_NUMBER_ROW_GRID", p(jp["number row"]["grid"])),
        ("JAPANESE_NUMBER_ROW_ROWS", p(jp["number row"]["rows"])),
        ("JAPANESE_NUMBER_ROW_ROWS_REF", r("@" + jp["number row"]["rows"])),
        ("ENGLISH_NUMBER_ROW_ROWS", p(en["number row"]["rows"])),
        ("JAPANESE_SOFTKEYS", p(softkeys_id)),
        ("SHIFT_MAPPING_REF", r("@" + shift_mapping_id)),
        ("CHOONPU_KEY", r(choonpu_key)),
        ("SLOT_A", r(slot_a)),
        ("SLOT_L", r(slot_l)),
        ("SLOT_CHOONPU", r(slot_choonpu)),
        ("SLOT_SHIFT", r(slot_shift)),
    ]:
        print('    const val %s = "%s"' % (name, value))


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    main(sys.argv[1])
