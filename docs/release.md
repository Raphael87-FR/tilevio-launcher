# Release a signed APK or Android App Bundle

These instructions are for a maintainer publishing Tilevio Launcher. Never commit a keystore, passwords, or files containing signing credentials. Publication requires explicit approval and must wait until the [real-TV validation checklist](real-tv-validation.md) passes.

## Create a release keystore

Create one dedicated keystore outside the repository if a Tilevio release keystore does not already exist. Keep its backups and passwords in separate secure locations. Losing the keystore prevents publishing updates under the same signing identity.

Run the following command from outside the repository, replacing the path with a private location on your machine:

```bash
mkdir -p "$HOME/.tilevio/signing"
chmod 700 "$HOME/.tilevio/signing"

keytool -genkeypair \
  -keystore "$HOME/.tilevio/signing/tilevio-release.jks" \
  -alias tilevio \
  -keyalg RSA \
  -keysize 4096 \
  -validity 10000
```

Choose strong, unique passwords when prompted. Do not put passwords in the command line, shell history, environment files, source files, issues, or release notes. Do not copy the keystore into the checkout.

## Configure local signing

Create `key.properties` in the repository root with permissions `600`. Use a local editor to fill in the Java properties below. The file contains plaintext credentials and is ignored by Git. Use the existing Tilevio key for updates.

```properties
storeFile=/absolute/path/to/tilevio-release.jks
keyAlias=tilevio
storePassword=<keystore password>
keyPassword=<key password>
```

## Build and verify

Gradle signs release builds automatically when the file is present. Without the file, release artifacts are unsigned and debug builds and tests still work.

```bash
./gradlew test assembleDebug bundleRelease assembleRelease
jarsigner -verify app/build/outputs/bundle/release/app-release.aab
keytool -printcert -jarfile app/build/outputs/bundle/release/app-release.aab
"$ANDROID_SDK/build-tools/VERSION/apksigner" verify --verbose --print-certs \
  app/build/outputs/apk/release/app-release.apk
```

Replace `VERSION` with the installed build-tools version. Check for `jar verified.` and compare the certificate fingerprints with the expected Tilevio signing identity before distribution. Use the AAB for Google Play and the APK for GitHub Releases.

## Native symbols in Google Play

For version 0.4.0 (code 4), the only native library is
`libandroidx.graphics.path.so`, supplied by
`androidx.graphics:graphics-path:1.1.0`. The four files in the release AAB
matched the corresponding AAR entries byte for byte:

| ABI | SHA-256 |
| --- | --- |
| arm64-v8a | `17ee8d0a8f3c2a7b7b2f0b4e1a93c09e4fbdd1c9bfb335fee238c2767c2c03c1` |
| armeabi-v7a | `fb5c883968299dda07f2c8552f506aa69a7fff988f8f56285744e08797c4f7cc` |
| x86 | `eec49b40872d5cde5f5156c22c94eee46beaa2d03f603eafc7700c1e7ab7070c` |
| x86_64 | `c48fe70862aae15ba6fdb173d31a0285b3ae7ae2588f5d724f8d502a2208364c` |

None contained `.symtab` or `.debug_*` sections. The cached Gradle module
metadata lists the AAR, sources and version metadata, but no symbol artifact.
No matching public symbol package was found. Android's
[native symbols guide](https://developer.android.com/build/include-native-symbols)
explains that dependency debug information may already be stripped. Setting
`ndk.debugSymbolLevel` cannot restore it. The
[AndroidX release notes](https://developer.android.com/jetpack/androidx/releases/graphics)
and [source tree](https://android.googlesource.com/platform/frameworks/support/+/refs/heads/androidx-main/graphics/graphics-path/)
are the places to check for a future supported publication. A fresh source build
is not a matching symbol file for the shipped binary.

Recheck when upgrading graphics-path or when AndroidX publishes matching
symbols. Compare each ABI's GNU build ID with the shipped ELF and verify that
the candidate contains symbols before including it or uploading it to Play.
Until then, there is no verified symbol file to upload for this library; the
Play warning may remain. This is independent of R8 mapping.

To repeat the binary check, extract the AAR and AAB entries and use the NDK's
`llvm-readelf -S -n` on each ELF to inspect sections and build IDs. Compare
the files with `shasum -a 256` or `cmp`.

The maintainer handles [real-TV validation](real-tv-validation.md). Their explicit go-ahead to publish confirms this step. Do not request a second checklist or treat an old PR description as the current test status.

## Publish a GitHub release

Use the repository’s [release skill](../.agents/skills/release/SKILL.md) or follow these steps manually. Set `version` to the validated version without the v prefix. Check the remote tag against the validated commit and check for an existing release before creating one. A merged PR or a tag alone does not publish an APK.

For an existing remote tag and a missing release, use the validated APK and set `notes` to the path of a file containing the changes and installation instructions.

```bash
asset="$(mktemp -d)/tilevio-$version.apk"
cp app/build/outputs/apk/release/app-release.apk "$asset"
gh release create "v$version" "$asset" --verify-tag \
  --title "Tilevio Launcher v$version" --notes-file "$notes"
```

If the tag is missing, replace `--verify-tag` with `--target "<validated-commit-full-SHA>"`. Never move an existing tag. Keep the AAB local and leave repository visibility unchanged.

Include these installation instructions in the notes:

> Install on Android TV or Google TV running Android 10 or later. Download the APK, allow your file manager to install unknown apps when Android prompts you, and open the APK. Open Tilevio settings to choose a wallpaper, manage visible apps, and set Tilevio as your default HOME. If no HOME chooser appears, use the TV manufacturer's home-screen settings.

Verify the published release and compare the downloaded APK with the original:

```bash
gh release view "v$version" --json url,isDraft,isPrerelease,assets,body
check="$(mktemp -d)"
gh release download "v$version" -p "tilevio-$version.apk" -D "$check" &&
  cmp "$asset" "$check/tilevio-$version.apk"
```
