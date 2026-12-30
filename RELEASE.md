# HiAi-Check v0.3.0

This release pairs **web, PWA and CLI 0.3.0** with **native Android 1.1.0** (`versionCode 7`). The GitHub tag follows the portable client version. Both clients read and write a complete `check/1` package.

## What's new

- **Visual multi-file queue:** Collapsible queue panel on both the library and review screens with progress bar, current stage, project badge, Cancel, Open and Clear finished actions.
- **Non-blocking background checks:** Browse the library, open ready reviews, organize projects and queue additional files while video or carousel inspection runs.
- **Custom video & carousel covers:** Add a cover image from disk, capture the current video frame or slide as a cover, or remove it cleanly.
- **Project sorting & grouping:** Create, rename, remove and assign projects; filter by All / Unsorted / project; sort by project, newest, name, status or type.

## Upgrade note

This build uses the same package (`gg.hiai.check`) and signing certificate as `1.0.0` and `1.0.1`. Install the attached APK over the previous native version without uninstalling to keep your local checks.

Before upgrading from Android `0.2.1`, export each version and language as a full ZIP and save your private notes separately. The native app uses a different library and does not migrate WebView storage.

## Downloads

| File | Contents |
| --- | --- |
| `HiAi-Check-0.3.0-source.zip` | Ready-to-open offline HTML, portable source, CLI, PWA assets, tests and legacy WebView shell |
| `HiAi-Check-v1.1.0.apk` | Signed native app for Android 10+, package `gg.hiai.check`, version code 7 |
| `HiAi-Check-v1.1.0-android-source.zip` | Native Kotlin and Jetpack Compose project, unit tests and build instructions |
| `SHA256SUMS` | SHA-256 digests of the three named downloads |

## Verification

Download all four release assets into one directory and run `sha256sum -c SHA256SUMS`. The expected Android signing certificate SHA-256 is `74d322a29619ba8f781444ce144dbf986d627494f458a2c01bf58f1b3ba87736`.

To verify independently from a clone (without the private signing key), set `ANDROID_HOME` to an SDK with Build Tools 36.0.0 and run `bash scripts/verify-release.sh /path/to/downloads`.

[Web app](https://hiai.gg/check) · [Android APK](https://github.com/HiAi-gg/hiai-check/releases/download/v0.3.0/HiAi-Check-v1.1.0.apk) · [Privacy](https://hiai.gg/check/privacy)
