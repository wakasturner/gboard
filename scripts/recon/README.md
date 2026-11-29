# Recon scripts

Python 3 scripts with no dependencies. They read Gboard's compiled XML and resource table straight
from the APK zip. Run them with `python3 -I -B`, which writes no cache files.

| Script | Use |
|---|---|
| `recon.py <apk>` | Finds what the layout patch edits, checks the chain it relies on, and prints the constants for `JapaneseQwertyLayoutPatch.kt`. |
| `apkdiff.py <stock> <patched> [--xml]` | Lists changed files; with `--xml`, diffs each changed XML decoded to text. |
| `arscdiff.py <stock> <patched>` | Compares `resources.arsc` value by value; it must show 0 changed values. |
| `apkcert.py <apk>` | SHA-256 of the signing certificates, for `Constants.kt`. |
| `styles.py <apk> <0xid>...` | What a style resource contains. |
| `apkx.py` | The shared readers: binary XML, resource table, and the names Morphe gives resources. |

See [docs/DEVELOPMENT.md](../../docs/DEVELOPMENT.md) for when to run them.
