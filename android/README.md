# HiAi-Check for Android 1.0.1

Native offline app for Android 10 or later. This source builds the Kotlin and Jetpack Compose app with package ID gg.hiai.check and version code 6. Find the portable client and the signed APK in [GitHub Releases](https://github.com/HiAi-gg/hiai-check/releases).

## Build from source

Use JDK 17, Android SDK Platform 36 with Build Tools 36.0.0, and Gradle 8.14.3. Set ANDROID_HOME to the SDK directory. Open this directory as a Gradle project in Android Studio or use an installed Gradle distribution. The first dependency resolution needs access to Google Maven, Maven Central and the Gradle plugin portal.

```sh
gradle verifyReleaseLicenses testDebugUnitTest assembleDebug
adb install app/build/outputs/apk/debug/app-debug.apk
```

Use a clean emulator or a separate development device. A debug signature cannot upgrade a signed release. For your own release set CHECK_SIGNING_DIR to a protected directory outside this tree containing your own release.p12 with alias check and a password file named password. Run `gradle assembleRelease`. Without signing material Gradle produces an unsigned release. Signing keys are never included in the source archive.

## Moving a project

Before upgrading from WebView 0.2.1, export each version and language you want to keep as a complete check/1 ZIP with originals. Record private notes separately. Verify your backup by opening it in the web app. Android 1.0.1 uses a native library and does not migrate browser storage. Open the ZIP with the file picker after upgrading and verify the slide order, text and cover. Restore is limited to 512 MiB per archive. Keep larger original files separately.

The app works offline without an INTERNET permission. Sharing and saving files use the Android system picker and the destination you choose. ZIPs that include originals retain their metadata. Review their contents before sharing.

## Licenses

HiAi code is distributed under the [MIT license](LICENSE). From the library, tap the **Help** icon and choose **Open-source licenses**. All texts, credits and the list of runtime dependencies are available offline in [assets/licenses](app/src/main/assets/licenses).

The release build runs `verifyReleaseLicenses`. If the runtime graph changes, review the resolved components, their upstream notices and bundled third-party code. Update the sorted list, notices and license texts together. Add any new text to the offline menu in `Dialogs.kt`. Run the check again before distributing the APK.
