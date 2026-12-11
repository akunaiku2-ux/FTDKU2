---
name: android-clean-architecture
description: MVVM + Clean Architecture rules for the Teldrive native Android app - structured concurrency, Koin DI, Room + Encrypted DataStore, repository layering, and zero GlobalScope / zero main-thread I/O enforcement. Use when adding or refactoring data, domain, or engine code.
---

# Android Clean Architecture — Teldrive Native

## Layering (strict)

```
ui/ (Compose + ViewModel)  →  domain/ (use-cases, pure Kotlin)  →  data/ (Room, OkHttp, engine)
```

- **ViewModels** expose immutable `StateFlow<UiState>` (`@Immutable` data classes) and
  accept user intents as methods. They never touch `Context`, `Room`, or `OkHttp`
  directly — only use-cases/repositories.
- **Repositories** are interfaces in `domain/`, implementations in `data/`. This keeps
  ViewModel tests dependency-free.
- **Data sources**: `WorkspaceDao` (Room), `SecretsVault` (Keystore), `TeldriveApiClient`
  (OkHttp + kotlinx.serialization), `Aria2RpcClient`, `TeldriveEngineCoordinator`
  (process control). One owner per data concern.

## Structured concurrency (mandatory)

- Every coroutine lives in a scope with a clear owner and lifecycle:
  `viewModelScope` (UI), `WorkManager` (background), `applicationScope` (app-lifetime,
  created in `TeldriveApp`, cancelled on process death).
- **Never** `GlobalScope`. **Never** `runBlocking` on the main thread. CI greps and fails.
- Use `withContext(Dispatchers.IO)` for Room/OkHttp/file I/O. Inject dispatchers via a
  `DispatcherProvider` interface so tests inject `StandardTestDispatcher`.
- Long-running work = `CoroutineWorker` (auto-backup) or `ForegroundService`
  (`Aria2EngineService`, `dataSync` type) — never bare threads.
- Cancelling work must be explicit: engine switching cancels collectors via
  `SupervisorJob`-scoped children before SIGTERM-ing the engine process.

## Multi-account workspace invariants

- `WorkspaceProfile` rows are the single source of account truth; secrets
  (`apiHash`, `jwtSecret`, `dataKey`) are stored **only** as Keystore-encrypted blobs.
- Persist profile + generated `config.toml` **before** any Telegram auth attempt
  (`DRAFT_CONFIG` → `PENDING_TELEGRAM_AUTH`) so an interrupted login can be resumed.
- Each profile gets an isolated sandbox: `filesDir/profiles/<profileId>/` for config,
  sessions, logs; `cacheDir/profiles/<profileId>/` for transient caches. Never write to
  shared/global paths.

## Engine lifecycle (TeldriveEngineCoordinator)

- One `Mutex` serializes start/stop/switch. Sequence for switching profiles:
  1. cancel active collectors/streams, 2. `SIGTERM` engine (await ≤ 8s, then
  `destroyForcibly`), 3. reap PID files/orphans, 4. allocate a free loopback port,
  5. regenerate `config.toml`, 6. spawn `libteldrive.so`, 7. poll `/health` until ready
  (with timeout), 8. publish new `EngineState`.
- Expose `StateFlow<EngineState>` (`Stopped | Starting | Ready(profile, port) | Error`).
  UI collects with `collectAsStateWithLifecycle()`.

## Room rules

- Entities: `WorkspaceProfileEntity`, `Aria2TaskEntity`, `BotEntity`, `BackupRuleEntity`.
- All schema changes are additive (Migrations never drop). This DB is Android-local only —
  it is NOT the Neon PostgreSQL database and must never be confused with it.
- Indices on `profileId` + lookup keys used by Paging 3.

## Definition of done for any data-layer change

1. Repository interface + implementation, wired in a Koin module.
2. Unit test for the use-case with fakes; MockWebServer for network paths.
3. No secret leaves the `SecretsVault` API; logs must never print tokens/keys.
