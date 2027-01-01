# Tilevio Launcher

[![CI](https://github.com/Raphael87-FR/tilevio-launcher/actions/workflows/ci.yml/badge.svg)](https://github.com/Raphael87-FR/tilevio-launcher/actions/workflows/ci.yml)

A minimalist home screen for Android TV and Google TV, focused on one thing: opening your apps. On the device it appears as **Tilevio**.

## Features

- Icon grid of installed apps, navigable with the remote
- Devices connected by HDMI, such as a console or a set-top box, in the same grid under the name the TV gives them: OK shows them on screen
- Per-profile controls to show and hide Apps and connected devices from settings
- Long press on an App or a connected device to move it or hide it; for an App, Info opens its Android page to uninstall it, stop it or clear its cache
- Can be set as the default TV home screen
- Wallpaper of any solid color, set with three sliders, or from an imported local image

Low resource use is a permanent design rule: no resident services, no background work, no unnecessary animations or dependencies.

## What Tilevio will not do

Tilevio leaves these out on purpose, to stay simple and light with no resident service:

- Folders and categories
- Recommendations
- Weather and widgets
- Search
- Animated wallpapers
- Parental control

## Become a tester

Have an Android TV or Google TV device? Help shape Tilevio by trying it on Google Play before its public release. No technical skills needed.

1. [Join the tester group](https://groups.google.com/g/tilevio-tester) with the Google account you use on your TV.
2. [Accept the test on Google Play](https://play.google.com/apps/testing/dev.tilevio.launcher) with the same account, then install Tilevio on your TV.
3. Use it as your home screen and tell me what works and what doesn't, in the group or on [GitHub Issues](https://github.com/Raphael87-FR/tilevio-launcher/issues).

Any trouble joining? [Email me](mailto:raphael.dev-fr@proton.me?subject=Tilevio%20tester).

## Requirements

- Android TV or Google TV device running Android 10 (API 29) or later
- JDK 17 or later and the Android SDK (compile SDK 37.2) to build from source

## Build and test

```bash
./gradlew assembleDebug   # build the debug APK
./gradlew test            # run the unit tests (JUnit + Robolectric, no emulator needed)
```

The APK is written to `app/build/outputs/apk/debug/`.

Run `./gradlew bundleRelease` for the Play Store bundle or `./gradlew assembleRelease` for the release APK. Gradle signs both automatically when a local `key.properties` file is configured. Without it, release builds are unsigned. See the [release guide](docs/release.md) for setup and verification.

## Install

Download a signed APK from [GitHub Releases](https://github.com/Raphael87-FR/tilevio-launcher/releases) and copy it to the TV. Open it with a file manager and allow that App to install unknown Apps when Android prompts you. Alternatively, with ADB enabled on the TV, run `adb install path/to/tilevio.apk` from a connected computer.

## Select Tilevio as HOME

Open Tilevio, select the settings button in the top-right corner, and activate the default-home option. Accept Tilevio in the Android HOME chooser. Press HOME to confirm that Tilevio opens.

If the chooser does not appear or the selection does not persist, use the default-home action again to open the available settings route. In the TV manufacturer's settings, look for **Home screen**, **Home app**, or **Default apps**, then select Tilevio. The exact name and location vary by manufacturer.

## Configure the Launcher

Open the top-right settings button to:

- set any solid color as the Wallpaper with the Hue, Saturation and Lightness sliders, or import a local image;
- show or hide installed Apps and connected devices for the current Android profile;
- activate Tilevio as the default HOME.

The Launcher previews a color while you adjust it: OK saves it, Back discards it. Other changes apply immediately. The installed version appears at the bottom of settings.

Maintainers must complete the [real-TV validation checklist](docs/real-tv-validation.md) before publishing a release.

## Tech stack

Kotlin and Jetpack Compose for TV. See [ADR 0001](docs/adr/0001-use-compose-for-tv.md) for the reasoning.

## Project docs

- [Google Play listing](store/README.md) with French and English copy and artwork.
- [GLOSSARY.md](GLOSSARY.md): domain vocabulary (Launcher, App, Input, Tile, Wallpaper…)
- [docs/adr/](docs/adr/): architecture decisions
- Issues and specs are tracked in [GitHub Issues](https://github.com/Raphael87-FR/tilevio-launcher/issues)

## License

[MIT](LICENSE)
