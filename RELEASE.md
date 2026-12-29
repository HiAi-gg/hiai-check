# HiAi-Check v0.2.2

This release pairs **web, PWA and CLI 0.2.2** with **native Android 1.0.1**. The GitHub tag follows the portable client version. Both clients read and write a complete `check/1` package.

## Android 1.0.1

Open **Help → Open-source licenses** in the library to read the credits, dependency versions and license texts offline. This build uses the same package and signing certificate as 1.0.0. Install the attached APK over the previous native version without uninstalling. Keep a backup of your projects.

## Highlights

- Review a single image, an ordered carousel or portrait and landscape video without uploading the media.
- Reopen local projects offline and carry a selected version, language, cover, text and alt text between clients.
- Restore now rejects detached media, stale checksums and feedback pointing to missing slides in the portable client.
- Use the local CLI, HTTP or MCP interface for review and handoff. Full video decoding uses locally installed FFmpeg and ffprobe.

## Downloads

| File | Contents |
| --- | --- |
| `HiAi-Check-0.2.2-source.zip` | Ready-to-open offline HTML, portable source, CLI, PWA assets, tests and legacy WebView shell |
| `HiAi-Check-v1.0.1.apk` | Signed native app for Android 10+, package `gg.hiai.check`, version code 6 |
| `HiAi-Check-v1.0.1-android-source.zip` | Native Kotlin and Jetpack Compose project, unit tests and build instructions |
| `SHA256SUMS` | SHA-256 digests of the three named downloads |

GitHub also provides automatic source archives for the whole repository. Use the named portable ZIP to open the app without building it.

## Upgrade and verification

Before upgrading from Android 0.2.1, export each version and language as a full ZIP and save your private notes separately. The native app uses a different library. Open each complete ZIP after updating.

Download all four release assets into one directory. On Linux run `sha256sum -c SHA256SUMS` there. The expected Android signing certificate SHA-256 is `74d322a29619ba8f781444ce144dbf986d627494f458a2c01bf58f1b3ba87736`.

The portable and native builds have separate version numbers. The offline source archive includes generated files. For an independent source and binary check, build the portable app in a clone, set ANDROID_HOME to the SDK with Build Tools 36.0.0 and run `bash scripts/verify-release.sh /path/to/downloads` from the repository root. This checks file hashes, the APK signature and alignment, and source files against the named ZIPs. It does not require the private signing key.

[Web app](https://hiai.gg/check) · [Android APK](https://github.com/HiAi-gg/hiai-check/releases/download/v0.2.2/HiAi-Check-v1.0.1.apk) · [Privacy](https://hiai.gg/check/privacy)
