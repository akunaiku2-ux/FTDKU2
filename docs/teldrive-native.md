# Teldrive Native (Android)

A 100% native Android client (Kotlin + Jetpack Compose + Material 3) that runs the
Teldrive Go engine **inside the app process** and adds quad-account workspaces,
multi-bot channel administration, and a built-in aria2 download engine.
There is no WebView anywhere in the app.

- Package: `com.custom.teldrive.nativeapp`
- ABI: `arm64-v8a` only (no universal APK)
- Min SDK 26, target/compile SDK 37
- `extractNativeLibs=true` on purpose: the engine and the aria2 daemon are
  `exec()`ed from the app's native library directory

## What ships

| Component | Where |
|---|---|
| Go engine (`libteldrive.so`) | `internal/androidmode/`, `internal/app/android_routes*.go`, `cmd/teldrive/android.go`, built by `scripts/build_teldrive_android.sh` |
| aria2 daemon (`libaria2c.so`) | `scripts/build_aria2_arm64.sh` (aria2 1.37.0 + OpenSSL 3.5.9 + zlib 1.3.2 + expat 2.6.4, every tarball SHA-256 pinned) |
| Native app | `android/app/src/main/java/com/custom/teldrive/nativeapp/` |
| Tests | `android/app/src/test/` (JVM + MockWebServer, Robolectric, Compose), `internal/**/**_test.go` |

## Tabs and features

1. **Home** — engine state, storage statistics, quick actions.
2. **Files** — Paging 3 browser, upload, new folder, rename/move/trash, shares.
3. **Gallery** — image/video grid backed by the same paginated store.
4. **Transfers** — aria2 queue with per-status filters, pause/resume/remove.
5. **Settings** — workspaces, bot pool, biometric lock, `FLAG_SECURE`, LAN/WebDAV,
   upload/download tuning, auto-backup.

Cross-cutting features:

- **Multi-account workspaces** — state machine `DRAFT_CONFIG → PENDING_TELEGRAM_AUTH → READY`,
  secrets sealed with the AndroidKeyStore, auto-save of the draft before the auth
  attempt, native Telegram login (phone/code/2FA **and** QR bitmap), one engine at a
  time behind a mutex coordinator.
- **Channel admin bot pool** — add bot tokens, "Verify All" against
  `POST /api/users/bots/verify`, per-channel status (`Admin Ready`, `Not in Channel`,
  `Missing Admin Rights`, `Invalid Token`, `Cooldown`), upload rotation that skips
  bots in `FLOOD_WAIT` and falls back to the user account.
- **Built-in aria2** — pure-Kotlin bencode parser for `.torrent` metadata, RFC 5987
  `Content-Disposition` handling, Mode A (save straight to Teldrive) and Mode B
  (leech to disk, then auto-upload), disk-space guard, Room persistence.

## Build it yourself

Prerequisites: JDK 21, Android SDK 37, NDK (r27+), Go 1.24+, CMake.

```bash
# 1. Go engine -> android/app/src/main/jniLibs/arm64-v8a/libteldrive.so
ANDROID_NDK_HOME=$ANDROID_HOME/ndk/27.3.13750724 scripts/build_teldrive_android.sh

# 2. aria2 daemon -> android/app/src/main/jniLibs/arm64-v8a/libaria2c.so
ANDROID_NDK_HOME=$ANDROID_HOME/ndk/27.3.13750724 scripts/build_aria2_arm64.sh

# 3. APKs
cd android
./gradlew :app:assembleDebug          # debug APK
./gradlew :app:assembleRelease        # R8-minified release APK
```

Optional FFmpeg decoder (AC-3/E-AC-3/DTS audio inside Media3): run the composite
action in `.github/actions/build-ffmpeg-decoder` (it publishes the AAR to
`mavenLocal`), then build with `-PwithFfmpegDecoder`.

Both native libraries are `.gitignore`d — they are build outputs, never committed.

## Tests and CI

| Workflow | What it proves |
|---|---|
| `.github/workflows/android-arm64.yml` | `go test ./...` + `go vet`, engine build, unit/Robolectric/Compose tests, lint, debug + release APK assembly, and `scripts/verify_apk.sh` on both APKs |
| `.github/workflows/aria2-arm64.yml` | the vendored aria2 daemon cross-compiles for arm64-v8a and is an AArch64 ELF |

`scripts/verify_apk.sh` is the release gate: package name, `extractNativeLibs=true`,
both `libteldrive.so` and `libaria2c.so` present and AArch64, no `armeabi-v7a`/`x86`
libraries, and zero WebView references in app classes (references coming from
third-party AARs are reported for audit instead of failing).

`scripts/check_no_destructive_sql.sh` blocks destructive statements in `up`
migrations (`DROP TABLE/SCHEMA/DATABASE`, `TRUNCATE`, `DELETE`/`UPDATE` without
`WHERE`, `DROP COLUMN`) — goose `Down` sections stay allowed, because that is how
rollbacks work.

Artifacts produced by every green run: `Teldrive-Native-arm64-v8a-debug`,
`Teldrive-Native-arm64-v8a-release`, `libteldrive-so`, `libaria2c-arm64-v8a`.

## Trying it against Neon without touching production

1. In Neon, create a **database branch** off your main branch (for example
   `native-test`) and copy its connection string.
2. Install the debug APK, add a workspace with that branch's `postgres://…` URL plus
   your `API_ID` / `API_HASH`, then complete the native Telegram login until the
   workspace shows `READY`.
3. Open **Settings → Bot Pool**, add a bot token, run **Verify All** (expect
   `Admin Ready`), then upload one small file and download it again. Only after that
   point the workspace at your production database.

The Android client never runs DDL/DML against your database: device state lives in
Room, credentials are sealed with the AndroidKeyStore, and non-secret toggles sit in
DataStore. The engine uses the same REST surface as the web client (`openapi/teldrive.openapi.yaml` is unchanged).

## Server-side notes

The patches live behind `TELDRIVE_ANDROID_MODE=1`; a normal server build behaves
exactly as before. In that mode the engine additionally:

- binds `127.0.0.1` (LAN/WebDAV is opt-in),
- resolves DNS with a Pure-Go resolver (`TELDRIVE_DNS_SERVERS`, falling back to
  UDP/TCP against 1.1.1.1 / 8.8.8.8 / 9.9.9.9),
- embeds CA roots,
- sandboxes paths under `filesDir/profiles/<id>/` and `cacheDir` (`internal/androidmode/pathpolicy.go`),
- writes a PID file (`TELDRIVE_PID_FILE`) and answers `/health` so the app can probe readiness,
- shuts down gracefully on `SIGTERM`.
