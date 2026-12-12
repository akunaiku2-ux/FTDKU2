# Repository Guide — Teldrive Native Suite

This repository is **`tgdrive/teldrive` v2.0.x (Go backend) + a 100% native Android client
(`android/`, Kotlin + Jetpack Compose)**, plus a self-testing CI pipeline that builds
`arm64-v8a` APKs entirely on GitHub Actions.

> **Agent skills router:** read the skill that matches your task before writing code.
> Skills live in [`.agents/skills/`](.agents/skills/) (mirrored for Copilot in [`.github/skills/`](.github/skills/)):

| Task | Skill |
| --- | --- |
| App architecture, DI, concurrency, data layer | [`android-clean-architecture`](.agents/skills/android-clean-architecture/SKILL.md) |
| Compose UI, Material 3 Expressive, Paging 3 | [`compose-material3-ui`](.agents/skills/compose-material3-ui/SKILL.md) |
| Unit tests, MockWebServer, Robolectric, Compose UI tests | [`android-testing-robolectric`](.agents/skills/android-testing-robolectric/SKILL.md) |
| Test-first work, debugging CI failures | [`tdd-and-systematic-debugging`](.agents/skills/tdd-and-systematic-debugging/SKILL.md) |
| Keystore, foreground services, R8/ProGuard, network security | [`android-native-security-r8`](.agents/skills/android-native-security-r8/SKILL.md) |
| Go engine embedded on Android (`libteldrive.so`), DNS/CA/paths, bots | [`go-android-embedded-engine`](.agents/skills/go-android-embedded-engine/SKILL.md) |

Skill attributions: [`.agents/skills/SOURCES.md`](.agents/skills/SOURCES.md).

---

## NON-NEGOTIABLE CONSTRAINTS

1. **NEON POSTGRESQL 100 TB+ DATA SAFETY.** The production Neon `teldrive` database holds
   100 TB+ of indexed files. **Never** emit destructive migrations (`DROP TABLE`,
   `TRUNCATE`, destructive `ALTER`) against it. All Android-local state (workspace
   profiles, aria2 tasks, backup schedules, thumbnail cache metadata) lives in an
   **Android-local Room SQLite database + Encrypted DataStore**, fully separate from Neon.
   Schema changes to `db/migrations/` must be additive only.
2. **ZERO WEBVIEW.** No `android.webkit.WebView` anywhere in `android/` — ever. Every
   screen, Telegram auth flow (phone/OTP/2FA/QR), viewer, and player is native Kotlin +
   Jetpack Compose + Material 3 + Media3. CI greps the tree and fails the build on any
   `WebView` reference.
3. **`arm64-v8a` ONLY.** `ndk.abiFilters += "arm64-v8a"`, `universalApk = false`. No
   `armeabi-v7a`, `x86`, or `x86_64` native libraries may ever be packaged. CI asserts
   this with `unzip -l`/`readelf`.
4. **R8 RELEASE MUST NOT CRASH.** `assembleRelease` runs R8 full mode. Every reflection/
   serialization target (OpenAPI DTOs, Aria2 JSON-RPC DTOs, Room entities, Koin modules,
   Media3/FFmpeg JNI classes) keeps `@Keep`/proguard rules in
   `android/app/proguard-rules.pro`. Never strip JNI entry points of `libteldrive.so` /
   `libaria2c.so` wrappers.
5. **NO SECRETS IN GIT.** No Neon URLs, `API_ID`/`API_HASH`, JWT signing keys, bot tokens,
   or `.jks` keystores. CI reads signing config from GitHub Secrets and falls back to
   unsigned release APKs. `libteldrive.so`, `libaria2c.so`, Media3 FFmpeg AARs and other
   compiled binaries are **gitignored** and rebuilt/cached by CI.
6. **CI QUOTA DISCIPLINE.** `.github/workflows/` runs only the Android `arm64-v8a`
   pipeline. Legacy desktop/Windows/macOS/Linux/Docker/docs workflows are disabled.
7. **ZERO `GlobalScope`, ZERO main-thread I/O, ZERO hardcoded secrets** — enforced by CI
   greps and lint.

## Repository Layout

```
cmd/teldrive/            Go CLI entrypoint (run / check / migrate / version)
internal/androidmode/    Go patches for Android embedding (DNS, CA roots, sandbox
                         paths, /health probe, SIGTERM shutdown, bot verify core)
internal/app/            Composition root: migrations, services, HTTP routing,
                         workers, shutdown order. android_routes.go adds the
                         Android-only endpoints (bot verify, /api/ping).
internal/api/            ogen contract adapter (generated in internal/api/gen/)
internal/…               domain packages (catalog, uploads, transfer, fileops,
                         shares, telegramstore, …)
db/migrations|queries    PostgreSQL schema + sqlc queries (additive-only!)
openapi/ + typespec/     HTTP contract sources of truth
ui/                      Optional embedded web UI for desktop browsers (NOT used
                         by the Android app)
android/                 Native Android client (Gradle root = android/)
  android/app/src/main/java/com/custom/teldrive/nativeapp/
    data/                Room + Encrypted DataStore + config.toml + DTOs
    engine/              TeldriveEngineCoordinator, ProcessController, HealthProbe
    service/             Aria2EngineService (dataSync FGS), workers
    ui/                  Compose screens: Home, Files, Gallery, Transfers, Settings
scripts/                 build_teldrive_android.sh, build_aria2_arm64.sh, verify_apk.sh
.github/workflows/       android-arm64.yml (single CI pipeline)
```

## Sources Of Truth (upstream teldrive conventions)

- Use `justfile` for supported backend workflows; it loads a root `.env` automatically.
- TypeSpec files in `typespec/` own the HTTP contract. Do not hand-edit
  `openapi/teldrive.openapi.yaml`, `internal/api/gen/`, or `ui/src/api/schema.ts`; run
  `just generate-api`, `just generate-ui`, or `just generate` as appropriate.
- SQL lives in `db/queries/` and migrations in `db/migrations/`. Do not edit
  `internal/db/sqlcgen/` manually; always run `just generate-db` after SQL changes.
- Go config structs in `internal/config` own generated docs/Nix schema; regenerate with
  `just nix-generate` / `just docs-generate`.
- Preserve `/* TEMPLATE: schema */` markers in SQL.

## Commands

### Go backend
- Backend unit tests: `go test ./...`; focused package: `go test ./internal/androidmode -run '^TestName$'`.
- Integration tests: `scripts/test-postgres.sh go test -tags=integration ./internal/uploads`.
- Android engine binary: `scripts/build_teldrive_android.sh` →
  `android/app/src/main/jniLibs/arm64-v8a/libteldrive.so` (CI does this; do not commit `.so`).

### Android client (from `android/`)
- Unit tests: `./gradlew :app:testDebugUnitTest`
- Lint: `./gradlew :app:lintDebug`
- Debug APK: `./gradlew :app:assembleDebug`; R8 release: `./gradlew :app:assembleRelease`
- APK verification: `scripts/verify_apk.sh <apk>`

### CI
- Single workflow: `.github/workflows/android-arm64.yml` (push, pull_request,
  workflow_dispatch). It runs Go tests, Android unit/Robolectric/Compose tests, lint,
  both APK builds, binary inspection, and uploads artifacts
  `Teldrive-Native-arm64-v8a-debug` / `Teldrive-Native-arm64-v8a-release`.
- **If a CI job fails: read the GitHub Actions log, fix the root cause on the PR branch,
  push, and repeat until 100% green.** Never merge with red checks.

## Android Architecture (summary — details in skills)

- **MVVM + Clean Architecture.** UI (Compose) → ViewModels → repositories/use-cases →
  data sources (Room / OkHttp / engine processes). Structured concurrency only
  (`viewModelScope`, `WorkManager`), never `GlobalScope`.
- **DI is Koin** (pure Kotlin, no kapt/KSP pitfalls) + **Room with KSP** for local state.
- **Multi-account workspaces** (`WorkspaceProfile`): encrypted Room store with
  `profileId`, Neon URL, `apiId`/`apiHash`, JWT secret, `authState`
  (`DRAFT_CONFIG` → `PENDING_TELEGRAM_AUTH` → `READY` / `REAUTH_REQUIRED`), isolated
  `filesDir/profiles/<profileId>/`. Auto-save before any Telegram auth step.
- **`TeldriveEngineCoordinator`**: Mutex-guarded engine lifecycle. Switching accounts
  cancels collectors, SIGTERMs `libteldrive.so` (wait → SIGKILL → PID cleanup), picks a
  free loopback port, regenerates `config.toml`, relaunches, awaits `/health`.
- **Bot pool (anti-flood-wait)**: verify channel-admin bots via
  `POST /api/users/bots/verify`, rotate uploads across bots with `Retry-After` cooldowns
  and user-session fallback.
- **Built-in aria2** (`libaria2c.so`): JSON-RPC on `127.0.0.1` with random secret,
  ForegroundService `dataSync` type, torrent/magnet selective file pickers, Mode A
  (save to `/Download/Teldrive/`) and Mode B (leech → auto-upload via the engine).

## Release stability checklist

1. `go test ./...` green.
2. `:app:testDebugUnitTest`, `:app:lintDebug` green (no Critical/Error issues).
3. `assembleRelease` with R8 green; `scripts/verify_apk.sh` passes (applicationId,
   `extractNativeLibs=true`, `lib/arm64-v8a/libteldrive.so` + `libaria2c.so` valid
   aarch64 ELFs, zero foreign ABIs, zero `WebView`).
4. First user test runs against a **Neon database branch**, never the 100 TB production DB.

---

## Upstream teldrive Repository Guide

### Sources Of Truth

- Use `justfile` for supported workflows; it loads a root `.env` automatically.
- TypeSpec files in `typespec/` own the HTTP contract. Do not hand-edit `openapi/teldrive.openapi.yaml`, `internal/api/gen/`, or `ui/src/api/schema.ts`; run `just generate-api`, `just generate-ui`, or `just generate` as appropriate.
- SQL lives in `db/queries/` and migrations in `db/migrations/`. Do not edit `internal/db/sqlcgen/` manually; always run `just generate-db` after SQL changes. Bare `sqlc generate` omits the required `patchsqlc` step and breaks configurable PostgreSQL schema rewriting.
- Go config structs in `internal/config` own the NixOS/Home Manager option schema. Do not hand-edit `nix/modules/generated-options.nix` or `nix/modules/generated-leaf-maps.nix`; run `just nix-generate`.
- The same Go config structs own `docs/content/docs/configuration/reference.mdx`; do not hand-edit it. Run `just docs-generate`.
- Preserve `/* TEMPLATE: schema */` markers in SQL; the generated DB wrapper replaces them with the configured schema at runtime.

### Commands

- Install pinned JS dependencies: `just install-tools` (uses Bun for `typespec/`, `ui/`, and `docs/`).
- Backend unit tests: `go test ./...`; focused package/test: `go test ./internal/transfer -run '^TestName$'`.
- Integration tests must use the PostgreSQL harness: `scripts/test-postgres.sh go test -tags=integration ./internal/uploads`; use `just test-integration` for all packages. The harness prefers Podman and falls back to Docker only when Podman is not installed.
- Race tests also require the PostgreSQL harness: `just test-race`.
- Full project validation: `just check`.
- UI checks: `just ui-check` (includes browser E2E with mocked API responses).
- Documentation: edit pages in `docs/content/docs/`; use `just docs-dev` to preview or `just docs-build` to generate references and build the site.
- Format only handwritten code with `just format`; generated Go directories are deliberately excluded.

### Architecture

- `cmd/teldrive` is the CLI entrypoint; `internal/app/app.go` is the composition root and owns migrations, services, HTTP routing, workers, and shutdown order.
- `internal/api` adapts the ogen contract; domain behavior belongs in packages such as `catalog`, `uploads`, `transfer`, `fileops`, and `shares`, not generated handlers.
- `internal/telegramstore` is the external storage boundary. Production uses gotd; integration and UI tests can use the filesystem backend.
- `db/migrations` includes application schema; startup also runs River/RiverPro migrations before opening the long-lived pool.
- The UI is a Vite/React app in `ui/`; `ui/ui.go` embeds `ui/dist`, so `just build` builds the UI before compiling the server binary.

### Generated Changes

- API generation intentionally fails if ogen emits an unimplemented-handler fallback or operation counts diverge; implement every generated handler method explicitly.
- Review generated diffs after `just generate`; generation can touch Go API code, SQL query code, OpenAPI, and the UI schema together.

## Kode Ramping (audit guard)

Ringkas dan dapat diperiksa otomatis — aturan lengkap di `docs/code-audit/PANDUAN.md`.

- Hapus kode mati hanya setelah `grep` membuktikan nol pemakai **dan** simbol itu bukan bagian dari Room,
  `@Serializable`, DI string, rute, atau `proguard-rules.pro`.
- Jangan menambah `@Suppress`, `ignore`, `allow`, atau melunakkan tes demi CI hijau (lihat bagian
  NON-NEGOTIABLE CONSTRAINTS).
- Batas praktis: fungsi ≤ 80 baris, kompleksitas ≤ 15, blok duplikat ≥ 8 baris maksimal 2 salinan.
- Gerbang: workflow `Code audit ratchet` menjalankan `python3 scripts/audit/audit_scan.py --ratchet
  scripts/audit/baseline.json`. Baseline hanya boleh diturunkan; menaikkannya wajib dijelaskan di PR.
- Jangan mencampur refactor dengan bugfix/fitur, dan jangan menyentuh kode generated/vendored
  (`internal/db/sqlcgen`, `internal/api/gen`, `ui/`).
