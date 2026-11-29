# CLAUDE.md

Morphe patches that make Gboard's Japanese romaji QWERTY keyboard line up with English QWERTY.
Procedures (setup, build, patch, verify, update to a new Gboard version, release) are in
[docs/DEVELOPMENT.md](docs/DEVELOPMENT.md); how Gboard builds keyboards is explained there too.

## Goal and rules that do not change

- **Middle row:** drop `ー` and build `a`–`l` exactly like English: the a and l slots are 1.5 keys
  wide around a 1-key keycap. Do this for both phone grids, without and with the number row.
- **`ー` key:** Gboard's own `ー` key, bound to the left Shift slot in phone mode. It keeps the
  same key definition, so it behaves the same.
- **English and every other keyboard stay byte-identical.**
  - Only files used by the Japanese QWERTY keyboard alone are written.
  - Shared files are read, never edited.
  - Split, tablet and physical keyboard modes stay stock.
  - After any change, `scripts/recon/apkdiff.py` and `arscdiff.py` must show the expected result
    listed in docs/DEVELOPMENT.md.
- **Target:** Gboard `18.5.4.993608717-release-arm64-v8a`, a single APK. Resource ids change with
  every version: rerun `scripts/recon/recon.py`, never guess.
- **Public patch names:** `Japanese QWERTY ー to Shift Position` and `Package Rename`. The
  startup signature bypass stays a hidden dependency. It only forces the result of the startup
  self-check; `SignatureUtils` itself is not changed.
- **No code from jasonwu1994/Gboard-patches.** It was a reference for how Gboard works, nothing more.

## Layout

- `patches/src/main/kotlin/io/github/wakasturner/gboard/patches/`:
  - `layout/JapaneseQwertyLayout.kt`: the XML edits, as plain functions that are unit-tested.
  - `layout/JapaneseQwertyLayoutPatch.kt`: the per-version resource constants and the patch.
  - `packagename/`: the manifest rename and the app name option.
  - `signature/`: the startup self-check bypass.
  - `shared/Constants.kt`: target version and signing certificates.
- `patches/src/test/`: tests that run the edits on hand-written XML.
- `scripts/recon/`: Python scripts that read layouts straight from an APK zip.
- **Release machinery** comes from MorpheApp/morphe-patches-template: `.github/`, `.releaserc`,
  `package*.json`, and `patches-*.json`, which are generated, so never edit them by hand.

## Working here

- Agree on the approach before larger changes. Ask before every push, and before creating a
  release or changing repository settings.
- Commits use semantic types:
  - `feat:` and `fix:` publish a release once releases are set up.
  - `bump:` is for a new Gboard version.
  - Use `chore:` for anything that must not release.
- Gradle needs JDK 21 and `GITHUB_ACTOR`/`GITHUB_TOKEN` (or `gpr.user`/`gpr.key`) with `read:packages`.
