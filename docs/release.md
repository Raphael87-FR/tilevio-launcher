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

Install the signed APK on the validation TV and complete every item in the [real-TV validation checklist](real-tv-validation.md). Do not publish the release if any item fails.

## Publish v0.4.0

After validation passes and the user explicitly approves public publication, replace `<validated-commit-full-SHA>` below with the full 40-character SHA of the validated commit. The command creates the `v0.4.0` tag at that explicit target and publishes only the signed APK with installation notes:

```bash
cp app/build/outputs/apk/release/app-release.apk app/build/outputs/apk/release/tilevio-0.4.0.apk
gh release create v0.4.0 \
  app/build/outputs/apk/release/tilevio-0.4.0.apk \
  --target "<validated-commit-full-SHA>" \
  --title "Tilevio Launcher v0.4.0" \
  --notes "Install on Android TV or Google TV running Android 10 or later. Download the APK, allow your file manager to install unknown Apps when Android prompts you, and open the APK. After installation, open Tilevio, use the settings button to choose a Wallpaper and App visibility, and select Tilevio as your default HOME. If no HOME chooser appears, use the TV manufacturer's home-screen settings. See the README for details."
```

Confirm that the release contains the intended signed APK and installation notes. Publishing a release does not by itself change repository visibility; do not change visibility as part of this process.
