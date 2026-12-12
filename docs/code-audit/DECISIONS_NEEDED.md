# DECISIONS NEEDED — butuh keputusan pemilik repo

Setiap butir: konteks → pilihan → konsekuensi → rekomendasi → pertanyaan.
**Tidak ada butir di bawah ini yang dieksekusi sebelum dijawab**, kecuali yang ditandai *sudah dikerjakan karena
merupakan bagian dari mandat produk awal* (fitur yang memang diminta untuk berfungsi).

---

## C-1. Dua model dengan field kembar: `WorkspaceProfileEntity` ↔ `WorkspaceProfile`

- **Konteks**: `data/local/Entities.kt` (Room, menyimpan `apiHashSealed`, `jwtSecretSealed`, `encryptionKeySealed`)
  dan `data/config/WorkspaceModels.kt` (domain, menyimpan plaintext) punya ~10 field identik. jscpd/audit menandai
  duplikasi.
- **Pilihan**: (1) biarkan (rekomendasi), (2) gabungkan jadi satu kelas dengan konverter otomatis, (3) pindahkan
  sealing ke Room `TypeConverter`.
- **Konsekuensi**: (2)/(3) mengurangi ~20 baris tetapi mencampur batas keamanan (plaintext vs blob tersegel) dan
  membuat migrasi Room v2 berisiko untuk data pengguna yang sudah ada.
- **Rekomendasi**: **(1) biarkan**; dokumentasikan sebagai batas yang disengaja.
- **Pertanyaan**: setuju mempertahankan dua model terpisah?

## C-2. ~~`SecretBox.sealUrl/openUrl` tidak dipakai~~ — **sudah dikerjakan (PR #8)**

> Atas instruksi "lanjutkan", opsi (1) dieksekusi: dua pass-through dihapus dari interface, implementasi, dan fake
> test. Nol pemanggil, nol perilaku berubah; revert = `git revert` commit PR #8.

- **Konteks**: `crypto/SecretsVault.kt:10-11,27-29` — dua metode yang hanya meneruskan ke `sealSecret/openSecret`;
  rujukan hanya di file itu sendiri dan di fake test.
- **Pilihan**: (1) hapus dari `SecretBox` + `SecretsVault` + fake test (rekomendasi), (2) biarkan sebagai permukaan
  API untuk fitur share/WebDAV nanti.
- **Konsekuensi**: (1) memangkas 8 baris + 1 override di test; tidak ada perilaku berubah. Area = kripto → sesuai §7
  butuh persetujuan.
- **Pertanyaan**: bolehkah saya menghapus dua metode pass-through ini?

## B-1..B-6. Fitur yang belum tersambung — **sebagian sudah dikerjakan atas mandat produk awal**

> Status: B-1 (viewer), B-4 (folder/URL), B-5 (hapus per-entri), B-3 (biometrik) **sudah dikerjakan** di PR #5
> dan #6 karena jelas bagian dari mandat produk. Yang masih terbuka: **B-2 (onboarding/login)**, **B-4 unggah**,
> **B-6 sisa metode API**. Bila Anda ingin salah satunya dibatalkan, sebutkan nomornya — revert per PR tersedia.

## B-1..B-6. Fitur yang belum tersambung (B-1 viewer, B-2 login, B-3 biometric, B-4 SpeedDial, B-5 hapus salah sasaran, B-6 API klien tanpa pemanggil)

- **Konteks**: lihat `FINDINGS.md` bagian B. Ringkasnya: tombol Preview tidak membuka apa pun, layar login tidak
  pernah tampil, dan tombol Unlock tidak memanggil BiometricPrompt sungguhan.
- **Pilihan**: (1) sambungkan sekarang dalam PR tema khusus (**rekomendasi**, karena fitur ini bagian dari mandat
  produk awal), (2) hapus deklarasi mati agar kode jujur (fitur hilang), (3) tunda + buat issue.
- **Konsekuensi**: (1) mengubah perilaku (bukan refaktor) → PR terpisah dari perampingan, butuh tes; (2) menyusutkan
  kode tapi mencabut fitur yang Anda minta; (3) tidak ada perubahan risiko.
- **Rekomendasi**: **(1)**, dikerjakan sebagai PR fitur terpisah setelah PR perampingan.
- **Pertanyaan**: setuju menyambungkan sekarang? (Bila tidak, saya akan menandai semuanya `[BELUM-SELESAI]`.)

### B-6a. Unggah berkas (upload) — desain perlu keputusan

- **Konteks**: `TeldriveApi` belum punya jalur unggah; tombol "Upload" di SpeedDial belum tersambung. Endpoint
  upstream: `POST /api/v1/uploads` (sesi) + `PUT` bagian (lihat `openapi/teldrive.openapi.yaml`).
- **Pilihan**: (1) SAF picker (`ActivityResultContracts.OpenDocument`) + upload sesi/bagian di klien
  (rekomendasi, ~150–250 baris + tes), (2) serahkan unggah ke aria2 lokal (butuh file di disk dulu), (3) tunda.
- **Konsekuensi**: (1) menambah permukaan kode & tes baru, perlu uji end-to-end ke Neon; (2)/(3) fitur unggah dari
  aplikasi tetap tidak ada.
- **Pertanyaan**: lanjut dengan (1) di putaran berikutnya?

## B-2. Onboarding: tidak ada jalan membuat workspace dari UI (terbuka)

- **Konteks**: `LoginScreen`/`LoginViewModel` sudah lengkap (telepon → OTP → 2FA → QR), tetapi
  `LoginViewModel.begin(profile)` harus dipanggil dengan `WorkspaceProfile` yang berisi `neonDatabaseUrl`, `apiId`,
  `apiHash`, `jwtSecret`, `encryptionKey`. Tidak ada satu pun UI yang membuat objek itu, jadi layar login tidak
  pernah tampil dan aplikasi tidak bisa dipakai pada instalasi baru.
- **Pilihan**: (1) form onboarding minimal (label, Neon URL, API ID, API hash) dengan `jwtSecret`/`encryptionKey`
  dibangkitkan acak dan disegel, lalu lanjut ke login (**rekomendasi**, ±150 baris + tes), (2) impor dari berkas
  `config.toml` yang sudah ada di repo (`data/config/ConfigToml.kt`), (3) keduanya.
- **Konsekuensi**: perubahan perilaku besar (alur pertama kali buka aplikasi), menyentuh kripto (pembangkitan
  rahasia) dan engine start → butuh persetujuan eksplisit sebelum digabung.
- **Pertanyaan**: pilih (1)/(2)/(3)? Bila (1), apakah `jwtSecret`/`encryptionKey` dibangkitkan aplikasi atau
  diminta dari pengguna?

## D-1. ~~Pin semua GitHub Action ke SHA penuh~~ — **sudah dikerjakan (PR #9)**

> Atas instruksi "lanjutkan", opsi (1) dieksekusi: 17 `uses:` dipin ke commit SHA dengan komentar versi.
> Verifikasi: `git ls-remote <repo> refs/tags/<tag>^{}` + `gh api repos/<repo>/commits/<sha>`.

- **Konteks**: `.github/workflows/*.yml` memakai tag (`actions/checkout@v7`, `setup-java@v6`, `setup-go@v6`,
  `setup-gradle@v5`, `cache@v6`, `upload-artifact@v7`, `download-artifact@v7`). Praktik aman = SHA commit penuh.
- **Pilihan**: (1) pin ke SHA (rekomendasi), (2) biarkan tag (lebih mudah dirawat).
- **Konsekuensi**: (1) menyentuh semua workflow (risiko salah SHA → CI merah sampai diperbaiki, terverifikasi CI);
  keuntungan: tag tidak bisa digeser diam-diam.
- **Pertanyaan**: pin sekarang, atau tunggu PR terpisah?

## D-3. Alat pagar tambahan (detekt / ktlint / staticcheck / govulncheck)

- **Konteks**: belum ada analisis statis khusus Kotlin/Go di CI. Android Lint sudah berjalan (`lintDebug`).
- **Pilihan**: (1) tambahkan `staticcheck` + `govulncheck` (Go, cepat, ~1 menit), (2) tambahkan `detekt` (Kotlin,
  butuh unduh plugin dari Maven, +2–3 menit), (3) keduanya, (4) tidak ada.
- **Konsekuensi**: waktu CI bertambah; temuan awal bisa membanjir sehingga perlu baseline ratchet.
- **Rekomendasi**: (1) dulu, (2) menyusul bila diinginkan.
- **Pertanyaan**: pilih 1/2/3/4.

## E-1. Nama cabang & aturan "satu PR per tema"

- **Konteks**: sesi Arena hanya boleh bekerja pada `arena/e9e8bf12-ftdku2`; cabang `audit/*` tidak bisa dibuat.
  Alur yang dipakai: tiap tema → commit di cabang itu → PR ke `main` → merge → `reset --hard origin/main` → tema
  berikutnya (PR terpisah, riwayat tetap satu tema per PR).
- **Pilihan**: (1) lanjutkan alur ini (rekomendasi), (2) tumpuk semua tema pada satu PR besar.
- **Pertanyaan**: setuju dengan alur (1)?
