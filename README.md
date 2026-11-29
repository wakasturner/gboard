# wakasturner Gboard Patches

Patches for Gboard, for use with [Morphe](https://morphe.software). They make the Japanese romaji
QWERTY keyboard line up with English QWERTY, so switching between the two no longer causes typos.

On the stock keyboard, the Japanese middle row is `a s d f g h j k l ー`: ten keys across the full
width, which pushes every letter about half a key to the left of where it is on English.
With these patches:

- The middle row is `a s d f g h j k l`, built the same way as on English, so every letter is in
  the same place on both keyboards.
- `ー` is where the left Shift key was. It is Gboard's own `ー` key, so it types and converts
  exactly as before.
- English and all other keyboards are not changed. Only the phone layout of Japanese QWERTY is;
  the split keyboard and tablet layouts stay as they are.

### How to use these patches

In Morphe Manager, add this repository as a patch source:
https://github.com/wakasturner/gboard

<a href="https://morphe.software/add-source?github=wakasturner/gboard">
  <img src=".github/assets/add-to-morphe.svg" alt="Add to Morphe" height="48">
</a>

Then patch Gboard **18.5.4.993608717 (arm64-v8a, APK)** from APKMirror. Morphe Manager checks that
the APK is signed by Google before patching it.

## 🩹 Patches list

<!-- PATCHES_START -->

The patch list is generated here by the first release.

<!-- PATCHES_END -->

## What each patch changes

| Patch | Changes |
|---|---|
| Japanese QWERTY ー to Shift Position | Two resource files used only by the Japanese QWERTY keyboard: its phone grid gets its own copy of the letter rows with the middle row built like English, and its key bindings put the `ー` key on the Shift slot in phone mode. Files shared with other keyboards are only read, never written. |
| Package Rename | The package name and the 15 manifest values derived from it (provider authorities, permissions, a deep link host), and the app name. Lets the patched app install next to the official Gboard. |
| *(always included)* | Gboard refuses to start when it is not signed by Google. Every patched APK is re-signed, so the result of that one startup check is forced to pass. The signature check itself is not changed. |

## 🛠️ Building locally

Building needs JDK 21 and a GitHub token that can read packages, because Morphe's Gradle plugin is
published on GitHub Packages. With the [GitHub CLI](https://cli.github.com):

```sh
gh auth refresh --scopes read:packages
GITHUB_ACTOR=$(gh api user --jq .login) GITHUB_TOKEN=$(gh auth token) ./gradlew test buildAndroid
```

The patch bundle is written to `patches/build/libs/patches-*.mpp`. Apply it with
[Morphe Desktop](https://github.com/MorpheApp/morphe-desktop):

```sh
java -jar morphe-desktop-*-all.jar patch -p patches/build/libs/patches-*.mpp gboard.apk
```

Releases are made by GitHub Actions with semantic-release: `feat:` and `fix:` commits on `dev`
publish a pre-release, and merging `dev` into `main` publishes a release.

## 📜 License

GNU General Public License v3.0, see [LICENSE](LICENSE). Built from the
[Morphe patches template](https://github.com/MorpheApp/morphe-patches-template). How Gboard builds
its keyboards and what its package name is used for was worked out with help from
[jasonwu1994/Gboard-patches](https://github.com/jasonwu1994/Gboard-patches); no code is taken from it.
Not affiliated with Google or the Morphe project.
