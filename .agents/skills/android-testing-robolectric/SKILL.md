---
name: android-testing-robolectric
description: Testing playbook for the Teldrive native app - JUnit4 unit tests, MockWebServer integration tests, Robolectric startup/DI/Room verification, and createComposeRule UI tests across the five tabs. Use when writing or fixing any test or test infrastructure.
---

# Android Testing — Teldrive Native

## Test pyramid (CI executes all layers)

1. **Pure unit tests** (`testDebugUnitTest`, plain JUnit4): parsers (`ConfigToml`,
   Bencode, RFC 5987 Content-Disposition), Aria2 JSON-RPC encoding, PagingSource logic,
   coordinator mutex logic with fake process control. No Android framework classes.
2. **MockWebServer integration tests**: `TeldriveApiClient` auth/file flows,
   `ContentDispositionResolver` (redirects + `filename*=`), `Aria2RpcClient` against a
   scripted JSON-RPC server. Always `server.shutdown()` in `@After`.
3. **Robolectric** (`@RunWith(RobolectricTestRunner::class)`, `@Config(sdk = [33])`):
   - App boot: Koin graph resolves (`checkModules` or resolve key singles), Room DB
     creates + migrations run on `ApplicationProvider.getApplicationContext()`.
   - `FileProvider` authority == `"$applicationId.fileprovider"`.
   - `WorkManager` initializes (via `WorkManagerTestInitHelper` where needed).
4. **Compose UI tests** (`createComposeRule()` under Robolectric with
   `@GraphicsMode(MODE.NATIVE)`, or instrumented when a device is available):
   render each of the 5 tabs from fake state, click through the account switcher sheet,
   assert the login screen renders phone/OTP/2FA steps **without any WebView**,
   exercise the Aria2 download modal and Transfers filter tabs.

## Rules

- Deterministic only: inject `DispatcherProvider` (test dispatchers), fake clocks where
  timing matters. No `Thread.sleep`; use coroutine test utilities / `awaitIdle`.
- One behavior per test; name `subject_condition_expectedResult`.
- For HTTP tests bind MockWebServer to loopback; never hit real Neon or Telegram.
- Secrets in tests are obviously fake (`test-api-hash`, `123456:ABC…`) and clearly marked.
- New bug fix = first a failing test reproducing the root cause, then the fix
  (see `tdd-and-systematic-debugging`).

## Robolectric + Koin pattern

```kotlin
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = TestApp::class)
class WorkspaceProfileTest {
  @Before fun setUp() { startKoin { modules(testModules) } }
  @After fun tearDown() { stopKoin() }
}
```

Use a `TestApp` that starts Koin with Room in-memory + fakes so Robolectric startup is
fast and hermetic.

## CI wiring

`./gradlew :app:testDebugUnitTest` runs layers 1–4 (Robolectric and Robolectric-Compose
tests ship in the same unit-test source set with the needed test options). Lint runs
separately: `./gradlew :app:lintDebug`.
