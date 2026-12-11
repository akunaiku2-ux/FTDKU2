---
name: go-android-embedded-engine
description: Rules for the Go teldrive engine embedded on Android as libteldrive.so - CGO-free pure-Go DNS resolver, embedded CA roots, sandbox path discipline, loopback binding, /health readiness, SIGTERM graceful shutdown with orphan cleanup, bot-admin verification, and zero Neon schema mutations. Use for any Go engine or bot/upload work.
---

# Go-on-Android Embedded Engine (`libteldrive.so`) — Teldrive Native

## Build & packaging

- `scripts/build_teldrive_android.sh`:
  `CGO_ENABLED=0 GOOS=android GOARCH=arm64 go build -trimpath -ldflags="-s -w" -o
  android/app/src/main/jniLibs/arm64-v8a/libteldrive.so ./cmd/teldrive`
  (fallback: `GOOS=linux -buildmode=pie`). The result is a static PIE aarch64 ELF the
  app exec()s from `nativeLibraryDir`. **Never commit the `.so`** — CI builds and caches it.
- All Android behavior is behind `TELDRIVE_ANDROID_MODE=1`; default desktop/server
  behavior is unchanged.

## Android-mode patches (`internal/androidmode`, stdlib-only, unit-tested)

1. **Pure-Go DNS resolver** (`net.DefaultResolver.PreferGo = true`): read server IPs
   from `TELDRIVE_DNS_SERVERS` (Kotlin passes `ConnectivityManager` DNS), fall back
   UDP→TCP to `1.1.1.1:53`, `8.8.8.8:53`, `9.9.9.9:53`. Android lacks `/etc/resolv.conf`.
2. **Embedded root CAs**: import `golang.org/x/crypto/x509roots/fallback`, then layer
   `/system/etc/security/cacerts` when readable, so `sslmode=require` to `*.neon.tech`
   verifies.
3. **Sandbox paths**: never `/tmp`, `/etc`, or relative paths. Config, sessions, logs
   and caches live under `filesDir/profiles/<profileId>/` and `cacheDir` as generated in
   `config.toml`.
4. **Loopback by default**: bind `127.0.0.1:<port>`; `0.0.0.0` only when the user
   enables LAN/WebDAV sharing (surfaced in Settings).
5. **Readiness + shutdown**: `/health/live` + `/health/ready` (`internal/health`) and
   `/api/ping`; `SIGTERM` triggers graceful `App.Shutdown` (HTTP drain, SSE stop,
   Telegram client close) so account switching frees sockets immediately. The Kotlin
   `ProcessController` reaps PID files and kills orphans on startup.

## Bot admin verification & upload rotation

- `POST /api/users/bots/verify` (registered in `internal/app/android_routes.go`,
  outside the ogen spec): validates the token format, resolves the bot identity via the
  gotd-backed store, and checks **channel admin rights** in configured storage channels.
  Response states: `Admin Ready | Not in Channel | Missing Admin Rights | Invalid Token
  | Cooldown`. Core logic lives in `internal/androidmode/botsverify.go` behind small
  interfaces with mockable transports — unit tests never hit Telegram or Neon.
- Verified bots rotate across uploads (`tg.uploads.use-bots` bot pool) respecting the
  2 GB bot message limit; `FLOOD_WAIT`/429 ⇒ `Retry-After` cooldown for that bot and
  seamless fallback to the user session. Records written to Neon are byte-identical to
  laptop/WebDAV/Rclone flows — **no schema changes**.

## Neon 100 TB safety (hard rule)

- `db/migrations/` are additive-only; tests must not run destructive SQL. CI greps for
  `DROP TABLE|TRUNCATE` in migrations and fails.
- Nothing in the Android path rewrites `files`/`parts` schema; uploads append the same
  rows the server always wrote.

## Testing checklist for engine changes

- `go test ./internal/androidmode/...` (pure logic; no network).
- `go test ./...` stays green (upstream suites included).
- Cross-compile check in CI: `scripts/build_teldrive_android.sh` must emit a non-empty
  aarch64 ELF (`readelf -h` shows `AArch64`).
