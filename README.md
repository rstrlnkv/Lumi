# Lumi

**English** · [Русский](README.ru.md)

A Material 3 web browser for Android with a bottom address bar, gestures, tab groups and private tabs, built on GeckoView.

## Install

On an arm64 device with Android 8.0 or later, download a compatible APK from
[GitHub Releases](https://github.com/rstrlnkv/Lumi/releases). To verify the download,
compare `shasum -a 256 <downloaded-apk>` with the SHA-256 listed in its release notes.
Open the APK on the device and follow Android's installation prompt.

Lumi uses the system Downloads folder for saved files and only becomes the default
browser if you accept Android's prompt. It does not require a Lumi account.

## Updates

In **Settings → Updates**, choose Stable for finished releases, Beta for Beta and
Stable, or Dev for all three channels. Automatic checks and update notifications have
separate switches. **About Lumi → Check now** also works when automatic checks are off.
Changing channel keeps your current build and browsing data. The installed badge
shows Dev or Beta. Stable has no badge.

Lumi checks signed update records on GitHub and offers only newer compatible
builds. Opening the release page and installing an APK are separate choices.
The available channels depend on which builds have been published.

On Android 10+, optional automatic APK downloads use only connections Android
marks as unmetered. In **About Lumi**, you can cancel a download or save
the verified APK to **Downloads** for manual installation through Android.
Saving manually can use metered data if the APK still needs downloading.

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
