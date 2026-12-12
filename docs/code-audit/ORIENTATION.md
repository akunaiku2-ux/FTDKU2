# ORIENTATION — Teldrive Native code audit

Status: **Fase A selesai** · Baseline: `effa0c1` (merge PR #1) · Tanggal: 2026-12-12
Laporan ini adalah memori lintas sesi (lihat juga `STATUS.md`, `FINDINGS.md`, `METRICS.md`, `DECISIONS_NEEDED.md`).

## 1. Apa isi repo ini

Repo `akunaiku2-ux/FTDKU2` = upstream [tgdrive/teldrive](https://github.com/tgdrive/teldrive) 2.0.9
(vendored, tidak dimodifikasi strukturnya) **+ lapisan Teldrive Native** buatan proyek ini:

| Bagian | Isi | Status kepemilikan |
|---|---|---|
| `internal/androidmode/`, `internal/app/android_routes*.go`, `internal/app/android_botcheck.go`, `cmd/teldrive/android.go` | patch engine Go khusus mode Android (DNS Pure-Go, CA roots, sandbox path, PID/health, verifikasi bot + cooldown + rotasi upload) | **milik proyek** |
| `internal/**` lainnya, `db/`, `openapi/`, `ui/`, `typespec/`, `docs/content/` | kode upstream teldrive | **vendored — jangan disentuh** (`§7`) |
| `internal/db/sqlcgen/`, `internal/api/gen/`, `ui/src/api/schema.ts`, `openapi/teldrive.openapi.yaml`, `typespec/` | **generated** | jangan diedit manual |
| `android/` (55 file Kotlin + Gradle + res) | aplikasi Android native 100% Compose, arm64-v8a | **milik proyek** |
| `scripts/build_*.sh`, `verify_apk.sh`, `check_no_destructive_sql.sh`, `gradle_retry.sh`, `scripts/audit/` | build & gerbang CI | **milik proyek** |
| `.github/workflows/`, `.github/actions/`, `.agents/`, `docs/code-audit/`, `docs/teldrive-native.md`, `AGENTS.md` | CI, skill, dokumentasi | **milik proyek** |

## 2. Bahasa, alat, versi (terverifikasi di CI/runner)

- Go (toolchain `setup-go@v6`; modul upstream `go 1.24`), JDK 21 (temurin), Gradle 9.7.0 (wrapper),
  AGP 9.4.1, Kotlin 2.4.20, compileSdk 37 / minSdk 26, NDK (runner image) untuk cross-compile arm64.
- Python 3.11 di sandbox audit: `pygount 3.2.0`, `lizard 1.26.1`, `jscpd 4.3.0` (npm) — dipakai untuk baseline.
- Tidak tersedia di sandbox (dipakai via CI): `go`, `gradle`, `detekt`, `ktlint`, `staticcheck`, `tokei/cloc`.

## 3. Cara build & tes

```bash
# engine Go (butuh NDK)
ANDROID_NDK_HOME=$ANDROID_HOME/ndk/<ver> scripts/build_teldrive_android.sh
ANDROID_NDK_HOME=$ANDROID_HOME/ndk/<ver> scripts/build_aria2_arm64.sh
# app
cd android && ./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleRelease
# gerbang APK
bash scripts/verify_apk.sh <apk>
# audit
python3 scripts/audit/audit_scan.py --json report.json
```

CI: `.github/workflows/android-arm64.yml` (go-engine + android), `.github/workflows/aria2-arm64.yml`
(daemon native). Baseline hijau: run [48908158268](https://github.com/akunaiku2-ux/FTDKU2/actions/runs/48908158268) pada `effa0c1`.

## 4. Titik masuk

- Android: `MainActivity` (single activity, 5 tab) → `AppShell` → screen Compose per tab.
- Proses latar: `Aria2EngineService` (foreground `dataSync`), `AutoBackupWorker` (WorkManager),
  `BootCompletedReceiver`.
- Engine Go: `cmd/teldrive/main.go` → `cmd/teldrive/android.go` saat `TELDRIVE_ANDROID_MODE=1`;
  rute health/bot di `internal/app/android_routes*.go`.
- DI: Koin (`di/AppModule.kt`); DB: Room v1 (`data/local`); secret: `crypto/SecretBox` (AndroidKeyStore).

## 5. API publik yang harus dijaga (TIDAK diubah tanpa persetujuan)

- REST upstream (`openapi/teldrive.openapi.yaml`) — tidak berubah oleh proyek ini.
- Endpoint tambahan: `GET /health`, `POST /api/users/bots/verify` (dipakai aplikasi Android; bentuk respons
  `BotVerifyResult` juga dikonsumsi UI).
- Variabel lingkungan: `TELDRIVE_ANDROID_MODE`, `TELDRIVE_DNS_SERVERS`, `TELDRIVE_PID_FILE`.
- Skema Room v1 (`android/app/schemas/`) dan `applicationId com.custom.teldrive.nativeapp`.
- Artefak CI: nama `Teldrive-Native-arm64-v8a-{debug,release}`, `libteldrive-so`, `libaria2c-arm64-v8a`.

## 6. DAFTAR JANGAN-SENTUH (audit ini)

1. Seluruh kode upstream teldrive di luar `internal/androidmode/` + `android_*` (vendored; perubahan = fork besar, butuh keputusan).
2. Semua **generated**: `internal/db/sqlcgen/`, `internal/api/gen/`, `ui/src/api/schema.ts`, `openapi/`, `typespec/`.
3. `db/migrations/**` (sudah berjalan di Neon), `db/queries/**`, `sqlc.yaml`.
4. Kripto & secret: `android/.../crypto/KeystoreManager.kt`, `SecretsVault.kt` — boleh dibaca/dilaporkan, **tidak diubah** tanpa persetujuan.
5. `android/app/proguard-rules.pro` keep-rules untuk serialisasi/Room/Media3 (jika dirapikan, hanya penambahan komentar).
6. `LICENSES/`, `THIRD_PARTY_NOTICES.md`, header lisensi upstream.
7. `.github/workflows/*` yang menjalankan build produksi: perubahan hanya untuk perampingan/perbaikan yang diverifikasi CI.
8. `ui/`, `docs/content/` (dokumentasi upstream), lockfiles (`go.sum`, `bun.lock`, `gradle-wrapper.jar`).

## 7. Area berisiko

- **Konkurensi**: `TeldriveEngineCoordinator` (mutex + lifecycle proses), `ProcessController` (SIGTERM→SIGKILL),
  `Aria2EngineService` (foreground service + wakelock), `UploadRotationState` (Go, mutex).
- **Keamanan**: AndroidKeyStore, `FLAG_SECURE`, biometric, `network_security_config` (cleartext hanya loopback),
  sanitasi token bot (`sanitizeError`, `maskToken`).
- **I/O batas sistem**: parsing bencode (input tak tepercaya), RFC 5987, JSON API, JNI/JNA tidak dipakai
  (komunikasi Go↔Kotlin lewat HTTP loopback + file PID).
- **Rilis**: `verify_apk.sh` (gate ABI/`extractNativeLibs`/WebView) dan R8 (`proguard-rules.pro`).

## 8. Konfigurasi audit ini

- REPO: `akunaiku2-ux/FTDKU2`; CABANG DASAR: `main`; LINGKUP: kode milik proyek (tabel §1); AGRESIVITAS: **S**.
- IZIN PERUBAHAN API PUBLIK: **tidak**; BATAS PR: ~400 baris (penghapusan mekanis boleh lebih).
- Catatan lingkungan: sesi Arena hanya boleh bekerja pada satu cabang (`arena/e9e8bf12-ftdku2`).
  Alur "satu PR per tema" tetap dipakai: tiap tema dibuat di cabang itu, PR ke `main`, lalu cabang di-`reset --hard origin/main`
  sebelum tema berikutnya — sehingga tiap PR tetap fokus pada satu tema.
