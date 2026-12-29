# Contributing to HiAi-Check

For a bug, include the client version, platform, steps, expected result and actual result. Use synthetic media. Follow [SECURITY.md](SECURITY.md) for private reports. For a change to the archive format or external interfaces, describe compatibility with existing clients in an issue before writing the patch.

## Local checks

Run the following in `portable/` with Bun 1.4.5, FFmpeg and ffprobe installed.

```sh
bun install --frozen-lockfile
bun run build
bun run typecheck
bun test
```

For native changes, follow the [Android setup](android/README.md) and run these tasks in `android/` with JDK 17, Android SDK 36 and Gradle 8.14.3.

```sh
gradle verifyReleaseLicenses testDebugUnitTest assembleDebug
```

Use a clean emulator and your own debug build. Check the changed screen offline, including Back and large text. For changes to import or export, move a complete `check/1` ZIP between clients. Verify order, original file hashes, cover, language and alt text. Confirm private notes stay local and malformed archives fail safely.

## Pull requests

- Keep changes focused. Explain the behavior, include regression tests and list the checks you ran. Mention any untested platforms.
- Keep the app useful offline. Test generic destinations with local fakes. A review decision must never publish media. Keep private service adapters, credentials, internal endpoints and real user data out of this project and its history.
- Review license terms and preserve upstream notices for new or changed dependencies. The portable build generates `THIRD-PARTY.txt`. Android keeps the reviewed runtime list and full texts in [assets/licenses](android/app/src/main/assets/licenses).
- Leave release signing and checksums to the release process. Keep generated builds, local configuration and keys outside commits.

Submit only contributions you have the right to share under the [MIT license](LICENSE). Third-party work retains its own terms. See the [branding guide](TRADEMARKS.md) for distributing a fork.
