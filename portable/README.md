# HiAi-Check 0.2.2

Review a video, a photo or an ordered carousel on your own device. MIT. No sign-in or remote analysis. Open the packaged **dist/index.html** directly in a modern browser. For local PWA testing run the server and open http://127.0.0.1:4180/check. Install from the browser menu. The installed start URL is /check/app. After the first online load, close all Check windows to activate a waiting update. Cache storage holds only the app shell and icons. Browser storage may be reclaimed. Keep originals and export work before clearing it.

## Build and run

Use Bun 1.4 and a current browser. Install FFmpeg and ffprobe separately for trusted local media and agent imports.

```sh
bun install --frozen-lockfile
bun run build
bun run typecheck
bun test
bun run start
```

The server listens on loopback and accepts GET and HEAD only. Static hosts can serve dist/web.html at /check and /check/app, and serve sw.js, manifest.webmanifest and both PNG files under /check/. Use HTTPS off localhost. The public website uses its own canonical URL. Change the build metadata for a fork.

## Review

Select several images together to create one carousel. The first is the lead slide. Reordering, replacing and cropping create a new version. Review the earlier version with Compare. Notes are local to the selected slide and version. Only notes explicitly marked for sharing appear in the separate review file. Recheck timing after edits. Use Copy for language variants, captions, tags, comments and alt text. A review status is not permission to send or publish.

Quick checks sample at most 96 frames. Audio peaks require a supported decoder, a duration up to 90 seconds and a file up to 24 MiB. A dark scene, flash or still may be intentional. Framing presets are editorial examples, not provider validation. Approximate safe zones do not detect text or subjects. Inspect crops manually.

```sh
bun deep.ts clip.mp4 > full.json
```

The CLI probes local containers and decodes all video and audio tracks, then measures the first video and audio streams. It reports black frames, holds, silence, integrated loudness, true peak and frame timing variation. It can fail on corrupt files, unsupported codecs or a timeout. Import the JSON on the matching video's Check tab. Its SHA-256 must match. Legacy sampled JSON can still be downloaded.

A complete check/1 ZIP restores one selected version and locale, ordered files, their alt text and a JPEG cover. The browser checks file hashes and decodes the files again. It does not import acceptance. Restore limit 512 MiB, 100 slides, stored ZIP entries only. Export limit 2 GiB and available memory. Download large files separately. Original media may contain location, camera or other private metadata. The ZIP is not encrypted. Deselect originals for a report-only package. A package is not a full backup of history or private notes.

## Local agent

Run the agent as a separate user with access only to a trusted project directory. Keep the root outside a served directory. CHECK_PROJECT is one local project. Each uses a separate SQLite store, inbox, objects and outbox. The owner places trusted files in the inbox. Only flat filenames are accepted, up to 512 MiB per file. Use a fresh project root for different clients. The browser never connects to this process.

```sh
export CHECK_ROOT="$HOME/check-data" CHECK_PROJECT=demo CHECK_SCOPE=write
bun agent.ts call '{"project":"demo","op":"capabilities"}'
cp pwa/192.png "$CHECK_ROOT/demo/inbox/sample.png"
bun agent.ts call '{"project":"demo","op":"series_create","files":["sample.png"],"requestId":"import1","revision":0}'
bun agent.ts call '{"project":"demo","op":"videos_list"}'
```

Use the returned version ID and current project revision. Every mutation requires a new requestId. Retry exactly the same request and files after a lost response. Changed content conflicts. A stale revision must be refreshed.

| Operation | Additional fields |
| --- | --- |
| capabilities, projects_list, videos_list | none |
| video_get, report_get, review_notes_list | version |
| series_create | files in order |
| version_add, slide_add | version, files |
| check_run, review_submit | version |
| copy_put | version, language, text |
| review_note_add | version, slide (one-based), text |

After review_submit run `bun agent.ts handoff VERSION_ID`. Import the outbox ZIP via Choose files or + Version. Shared agent feedback arrives as Agent notes. No automatic transfer or access to personal notes. check_run is synchronous. Run only on trusted input, under OS resource limits.

- For MCP use command `bun`, arguments `["agent.ts","mcp"]`, working directory here, and the same project environment. Legacy stdio protocol 2025-11-25. Pass the operation as tool name and omit op from arguments.
- For HTTP run `bun agent.ts http` with a separate random CHECK_TOKEN of at least 32 characters supplied by your secret manager. POST the same JSON to http://127.0.0.1:4181/v1 with Authorization Bearer. Browser origins are rejected. Default access is read only. Only CHECK_SCOPE=write enables mutations. Never expose this port or give a remote agent shell access.
- For optional outbound API integration set CHECK_SCOPE=transfer, CHECK_DESTINATION to an exact HTTPS origin and CHECK_CREDENTIAL_FILE to a protected bearer token file. This is a separate interactive command. `bun destination.ts suggest brief.txt` sends only a short text brief. Request titles, cover ideas, alt, hashtags or translations there. `bun destination.ts revise selected-file` or `bun destination.ts draft check.zip` sends the entire selected file including metadata. Review it first. Type SEND only after verifying the recipient, cost and SHA-256. Responses do not overwrite local edits.

An example adapter implements GET /v1/capabilities returns {"actions":["suggest","draft"],"maxBytes":20000000,"cost":"free","receiptLookup":true}. GET /v1/receipts/{key} returns 404 for a new operation. POST /v1/{action} accepts raw bytes with Idempotency-Key and X-Content-SHA256. Verify the bytes and return {"key":"…","sha256":"…","id":"…","status":"draft"} for drafts or status complete with optional suggestions for other operations. Persist the receipt atomically with the operation. Retry with identical bytes. See workflow.test.ts for a lost-response example. No studio or provider credentials are included.

## Android

The android directory here builds the historical WebView shell (versionCode 4) using this offline HTML. The current native Android 1.0.0 app and its Kotlin source are separate downloads at https://hiai.gg/check/apk. Export a full ZIP per version and language and save private notes separately before switching. IndexedDB is not migrated to the native library.


Use JDK 17, Android SDK 36 and build-tools 36.0.0. Set ANDROID_HOME and CHECK_SIGNING_DIR. That private directory must contain release.p12 with alias check and a password file named password. Retain the same key for updates. Forks should change the application ID and Java package as well as the class path in android/build.sh.

```sh
bun run build
bash android/build.sh
```

The Android 10+ WebView shell has no INTERNET permission. Use a current WebView. Android Share supports up to 128 MiB. Save via the system document picker. The signed package gg.hiai.check installs separately from the legacy debug preview. Export before switching apps. Do not expect browser IndexedDB to migrate between apps.

## Source and notices

Derived from the MIT Video Check. The UI swipe action is from HiAi-UI 69afdcd7 and media contract from HiAi-SDK 76ad49cd. The small public source modules and licenses in src/vendor avoid private dependencies. The build generates THIRD-PARTY.txt and embeds the notices in the offline document. FFmpeg is not redistributed.

If the Android renderer exits, the app reopens the local library once. A second failure shows a manual retry button. Unsaved changes and an import in progress may need to be repeated.
