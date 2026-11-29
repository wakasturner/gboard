# Development and maintenance

Everything needed to rebuild, test and update these patches from a fresh clone. Commands are for
macOS; they run from the repo folder unless noted.

## Folder layout

Only `gboard/` is in git. Keep the other two folders next to it and never commit them:

```
gbboard/
  gboard/   this repository
  apks/     original Gboard APKs, and patched test builds in apks/out/
  tools/    morphe-desktop jar, local test keystore and its password
```

## Set up a new machine

1. **Tools.** Recon only needs Python 3, which macOS has. `jadx` is optional, for reading
   Gboard's code.

   ```sh
   brew install openjdk@21 gh jadx
   export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home
   ```

2. **GitHub CLI**, with the scopes the build and pushes need. The build downloads Morphe's Gradle
   plugin from GitHub Packages (`read:packages`); pushing workflow files needs `workflow`.

   ```sh
   gh auth login --hostname github.com --git-protocol https --web --scopes "workflow,read:packages"
   gh auth setup-git
   git clone https://github.com/wakasturner/gboard.git
   ```

   Commits use the GitHub noreply address: `git config user.email <id>+<login>@users.noreply.github.com`.

3. **Morphe Desktop**, the patcher with a command line. Download
   [`morphe-desktop-2.4.0-all.jar`](https://github.com/MorpheApp/morphe-desktop/releases/tag/v2.4.0)
   into `tools/` and check it:

   ```sh
   shasum -a 256 tools/morphe-desktop-2.4.0-all.jar
   # d5f75c05e6c84731dc18faa658810a3ed49ab32d60b756da8503432e78cf1477
   ```

4. **The original APK.** From APKMirror: Gboard **18.5.4.993608717**, variant **arm64-v8a**,
   type **APK** (not BUNDLE), nodpi. Save it into `apks/`. The file used to build and test these
   patches:

   ```
   com.google.android.inputmethod.latin_18.5.4.993608717-release-arm64-v8a-176049702_minAPI26(arm64-v8a)(nodpi)_apkmirror.com.apk
   SHA-256 0bbc448e570f4042692c850f8b5a19458e009d245c5f099bff3c0415574c2402, versionCode 176049702
   ```

   Whatever the source, check that Google signed it:

   ```sh
   python3 -I -B scripts/recon/apkcert.py ../apks/<apk>
   # v2/v3 f0fd6c5b…db83 and v3.1 7ce83c1b…5053, as in patches/.../shared/Constants.kt
   ```

5. **A local test keystore**, which signs the builds you install with adb:

   ```sh
   cd ../tools && umask 077 && openssl rand -hex 16 > local-test.keystore.pass
   keytool -genkeypair -keystore local-test.keystore -storetype PKCS12 -alias Morphe \
     -keyalg RSA -keysize 3072 -validity 10950 -dname "CN=Gboard JP local test" \
     -storepass "$(cat local-test.keystore.pass)" -keypass "$(cat local-test.keystore.pass)"
   ```

   Android only updates an installed app with an APK signed by the same key. With a new keystore,
   uninstall the old test build first. The same applies when switching between test builds and
   Morphe Manager builds.

## Build and test

```sh
GITHUB_ACTOR=$(gh api user --jq .login) GITHUB_TOKEN=$(gh auth token) ./gradlew test buildAndroid
```

This runs the unit tests and writes the bundle to `patches/build/libs/patches-<version>.mpp`.

## Patch an APK and install it

```sh
P=$(cat ../tools/local-test.keystore.pass)
java -jar ../tools/morphe-desktop-2.4.0-all.jar patch -p patches/build/libs/patches-*.mpp \
  --keystore=../tools/local-test.keystore --keystore-password="$P" --keystore-entry-password="$P" \
  -o ../apks/out/gboard-jp.apk ../apks/<original apk>
adb install -r ../apks/out/gboard-jp.apk
```

Then turn on **Gboard JP** in Settings → System → Keyboard → On-screen keyboard.

## Check that only the Japanese keyboard changed

```sh
python3 -I -B scripts/recon/apkdiff.py ../apks/<original apk> ../apks/out/gboard-jp.apk
python3 -I -B scripts/recon/arscdiff.py ../apks/<original apk> ../apks/out/gboard-jp.apk
```

For 18.5.4 the expected result is:

- **Changed:** `AndroidManifest.xml`, `resources.arsc`, `classes.dex`, `assets/dexopt/baseline.prof`
  and `baseline.profm`, and three files of the Japanese keyboard:
  - `res/bU_.xml`, the keyboard
  - `res/tfm.xml`, its phone grid
  - `res/wU-.xml`, its phone grid with the number row
- **Added:** `classes5.dex` and `assets/art-profile/baseline.prof`.
- **Nothing else.** Every other layout, including all English ones, is byte-identical.
- **arscdiff:** the package renamed, `changed values: 0`, `real names changed: 0`.

`apkdiff.py --xml` also prints the decoded changes of each changed XML file.

On the phone:

- The Japanese middle row is `a`–`l`, each key above the same spot as on English. Check with and
  without the number row (Settings → Preferences → Number row).
- The bottom-left key types `ー` as before.
- English is unchanged, including Shift and caps lock.

## Update to a new Gboard version

Resource ids change with every Gboard release, so the layout patch needs new constants.

1. Download the new arm64-v8a APK into `apks/`, and run `apkcert.py` on it. If the certificates
   differ, update `signatures` in `Constants.kt`.
2. Run recon:

   ```sh
   python3 -I -B scripts/recon/recon.py ../apks/<new apk>
   ```

   If every check says `ok`, paste the printed constants into the `Gboard` object of
   `JapaneseQwertyLayoutPatch.kt`. A `STOP` or `FAIL` means Gboard changed how the keyboard is
   built: read the section below before changing the patch.
3. Set `GBOARD_TARGET_VERSION` in `Constants.kt`, and the version in `README.md`.
4. Build, patch, check (above), and test on the phone.
5. Commit as `bump: Support Gboard <version>`, which makes a patch release once releases are set up.

If the patch cannot find a file the constants name, the patcher may have changed how it names
obfuscated resources. Ask it with a throwaway patch, which you must not commit:

```kotlin
val probePatch = patch(name = "zz Probe", default = false) {
    execute {
        println(listDecodableFiles("res/**").filter { "7f0e02c7" in it })
        resourceXml("res/layout/layout_0x7f0e02c7.xml").use { doc ->
            doc.elements().take(20).forEach { e -> println(e.tag + " " + e.attributeNames.associateWith(e::attribute)) }
        }
    }
}
```

Run it with `--exclusive -e "zz Probe"`.

## How Gboard builds the keyboard

What the layout patch relies on, checked on 17.0.10 and 18.5.4:

- **A keyboard XML** (`res/xml`) picks a grid layout for each mode:
  `<if enable_pk_simulator>`, `<else_if tablet>`, `<else_if split>`, `<else>` (phone).
  With the number row on, a variant keyboard XML picks its own grids the same way.
- **A grid** (`res/layout`) includes a **rows layout**. It has one `LinearLayout` per row of
  `SoftKeyView` slots, whose `layout_weight`s share the row's width.
- **`<key_mapping><mapping key_id view_id/>`** binds a key definition (softkey) to a slot. A
  binding to a slot the grid does not have is ignored.
- **Japanese QWERTY:**
  - Its middle row is 10 slots of weight 100, `C01`…`C10`, with `ー` on `C10`.
  - English uses 9 slots, where `a` (`C01`) and `l` (`C09`) weigh 150 and hold a keycap of
    weight 100. That puts each letter half a key in from the edge.
  - Both rows weigh the same in total, so the keys line up.
- **Shared files.** The rows layouts are shared with other keyboards, so the patch copies them into
  the Japanese grids instead of editing them. The Shift binding (`mj1.xml` in 18.5.4) is shared
  with English. The patch puts the Japanese keyboard's include of it inside the mode branches,
  and binds `ー` to `key_pos_shift` in phone mode instead.
- **Never edit a file English or other keyboards load.** That includes the shift key definitions,
  which English loads too. `recon.py` and the patch both check this.
- **APK file names** (`res/bU_.xml`) are obfuscated, and hundreds differ only by case. Read them
  from the zip, as the scripts do; never unzip the APK onto a case-insensitive disk.

## Release through Morphe Manager (not set up yet)

1. Create a `dev` branch. Under Settings → Actions → General → Workflow permissions, allow GitHub
   Actions to create pull requests; the PR workflow from `dev` to `main` needs it.
2. Optionally, sign releases so Morphe Manager rejects a swapped file:
   1. Run `./gradlew generateSigningKey` and commit `morphe-signing.pub`.
   2. Add the private key as the `MORPHE_SIGNING_KEY` Actions secret, keep a backup, and delete
      the file.
3. A `feat:` or `fix:` commit on `dev` publishes a pre-release. Merging `dev` into `main`
   publishes a release, and `patches-bundle.json` then points at it.
4. In Morphe Manager, add the source `github.com/wakasturner/gboard`. Uninstall any test build
   first, because it is signed with a different key.
