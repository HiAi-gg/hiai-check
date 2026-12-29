# HiAi-Check

Review photos, carousels and videos on your own device. Check framing, jump to video findings, compare revisions and prepare an ordered package with a cover, captions and alt text. The core workflow works offline without an account or API key.

[Open the web app](https://hiai.gg/check) · [Android 1.0.1 APK](https://github.com/HiAi-gg/hiai-check/releases/download/v0.2.2/HiAi-Check-v1.0.1.apk) · [Release guide](RELEASE.md) · [MIT license](LICENSE)

<p>
  <img src="docs/library.png" width="245" alt="Android library with a saved two-photo project">
  <img src="docs/carousel.png" width="245" alt="Android carousel review with slide 02 first and controls for reordering, cropping and exporting">
</p>

## Choose a workflow

| Goal | Start here |
| --- | --- |
| Review media in a browser | Open [HiAi-Check](https://hiai.gg/check), choose files or try the sample carousel. Install the PWA and wait for offline readiness before disconnecting. |
| Work entirely from a file | Extract the [portable ZIP](https://github.com/HiAi-gg/hiai-check/releases/download/v0.2.2/HiAi-Check-0.2.2-source.zip) and open `dist/index.html`. |
| Run a full video decode | Install FFmpeg and ffprobe, then run `bun deep.ts clip.mp4 > full.json` in `portable/`. The browser samples up to 96 frames. |
| Use Android 10 or later | Install the [signed APK](https://github.com/HiAi-gg/hiai-check/releases/download/v0.2.2/HiAi-Check-v1.0.1.apk) or build the [native app](android/README.md) with Android Studio. |
| Connect a local agent | Follow the [CLI, HTTP and MCP examples](portable/README.md#local-agent). Access is read-only by default. |

## Run from a clone

Use Bun 1.4.5 to reproduce the portable release. Install FFmpeg and ffprobe for the media tests and full analysis.

```sh
cd portable
bun install --frozen-lockfile
bun run build
bun run typecheck
bun test
bun run start
```

Open [localhost on port 4180](http://127.0.0.1:4180/check). Build before running the tests so the offline HTML is available. The release ZIP includes that generated HTML. GitHub's automatic source archives require a build.

The GitHub release pairs portable **0.2.2** with native Android **1.0.1**. The portable folder preserves the original 0.2.2 distribution, including its references to Android 1.0.0. Use the signed APK above for the current Android build.

For native Android, use the top-level `android/` directory with JDK 17, Android SDK 36 and Gradle 8.14.3. The older `portable/android/` WebView wrapper is retained for compatibility. See [native build instructions](android/README.md).

## Move a project

1. Select the version and language, set the slide order and review the cover and copy.
2. Export a complete `check/1` ZIP with originals. Open it on the receiving device and confirm the files, order and text. Restore supports up to 100 slides and 512 MiB per archive.
3. Keep the originals and a backup. Browser storage can be evicted. Private notes stay on the original device. Original files may still contain location and other metadata.

**Upgrading from the 0.2.1 Android wrapper?** Export each version and language and save private notes separately before installing the native app. Android can update the package in place, but the native library does not migrate WebView storage.

A review decision never publishes a file. External delivery is optional and requires a separately configured destination and explicit confirmation.

## Contributing and support

Read the [contribution guide](CONTRIBUTING.md) for setup and tests. Report vulnerabilities through the [private reporting channel](SECURITY.md). See the [branding guide](TRADEMARKS.md) for forks.

HiAi code is distributed under the [MIT license](LICENSE). Third-party components retain their own terms. See the [portable notices](portable/THIRD-PARTY.txt) and [Android notices and licenses](android/app/src/main/assets/licenses). In the Android library, select **Help → Open-source licenses** to read them offline.
