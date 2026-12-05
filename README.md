# Lumi

**English** · [Русский](README.ru.md)

A Material 3 web browser for Android with a bottom address bar, gestures, tab groups and private tabs, built on GeckoView.

## Install

On an arm64 device with Android 8.0 or later, download the latest DEV APK from
[GitHub Releases](https://github.com/rstrlnkv/Lumi/releases). To verify the download,
compare `shasum -a 256 <downloaded-apk>` with the SHA-256 listed in its release notes.
Open the APK on the device and follow Android's installation prompt.

Lumi uses the system Downloads folder for saved files and only becomes the default
browser if you accept Android's prompt. It does not require a Lumi account.

## Build from source

Use a full Git clone with `origin/dev` and network access. During Gradle
configuration, Lumi fetches `origin` before determining the build number.
If the fetch fails, the command stops before compilation, even with cached dependencies.

Install JDK 21, Node.js (on `PATH`) and Android SDK Platform 37.2. Create
`local.properties` at the repository root with `sdk.dir=<path-to-android-sdk>`.
Gradle comes with the wrapper.

```bash
./gradlew test lint
./gradlew assembleDebug
```

The debug APK is under `app/build/outputs/apk/debug/`.
With a connected device or emulator, run `./gradlew installDebug` to install it.

## Licence

Mozilla Public License 2.0: [LICENSE](LICENSE). See [NOTICE.md](NOTICE.md)
for bundled third-party material.
