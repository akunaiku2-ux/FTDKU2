# FINDINGS — temuan audit

Baseline `effa0c1` · AGRESIVITAS **S** · Bukti = perintah yang dijalankan pada commit itu.
Keyakinan: **A** = terbukti tak terpakai/berlebihan (alat + pencarian referensi), **B** = besar kemungkinan,
**C** = butuh keputusan domain/pengguna.

Angka & perintah pengukuran: lihat `METRICS.md`. Status akhir & bukti CI: `LAPORAN-AKHIR.md` §4.

**Status ringkas (setelah PR #2–#6):** semua A (A-1..A-15) **tertutup** · B-1, B-3, B-5 **tertutup** ·
B-4 **sebagian** (folder/URL/torrent hidup, unggah belum) · B-2, B-6 **terbuka** (menunggu keputusan) ·
C-1 dipertahankan · C-2, D-1, D-2, D-3 terbuka.

## A. Kode mati & impor tak terpakai (keyakinan A — mekanis)

| ID | Lokasi | Kategori | Bukti | Tindakan | Manfaat |
|---|---|---|---|---|---|
| A-1 ✅ | `android/.../ui/files/FilesScreen.kt:22` | impor tak terpakai | `grep -rn '\bDropdownMenu\b'` → hanya baris impor (yang dipakai `DropdownMenuItem`) | hapus impor | 1 baris |
| A-2 ✅ | `android/.../ui/MainActivity.kt:5` | impor tak terpakai | `\bComponentActivity\b` → 1 (impor saja); kelas mewarisi `FragmentActivity` | hapus | 1 |
| A-3 ✅ | `android/.../ui/gallery/GalleryScreen.kt:6` | impor tak terpakai | `\bColumn\b` → 1 | hapus | 1 |
| A-4 ✅ | `android/.../ui/viewer/Viewers.kt:24,37` | impor tak terpakai | `mutableStateOf`, `MimeTypes` → masing-masing 1 | hapus | 2 |
| A-5 ✅ | `android/.../data/aria2/Aria2RpcClient.kt:14` | impor tak terpakai | `longOrNull` → 1 | hapus | 1 |
| A-6 ✅ | `android/app/src/test/.../ui/FiveTabsTest.kt:3,6` | impor tak terpakai | `MaterialTheme`, `onAllNodesWithTag` → 1 | hapus | 2 |
| A-7 ✅ | `android/.../data/repo/WorkspaceRepository.kt:66` | fungsi privat mati | `updateLastUsed` hanya dideklarasikan; `touch()` sudah melakukan hal sama & dipakai | hapus duplikat | 2 |
| A-8 ✅ | `android/.../data/config/WorkspaceModels.kt:53` | helper spekulatif | `newId()` → 1 rujukan (deklarasinya); id dibuat di tempat lain | hapus | 3 |
| A-9 ✅ | `android/.../ui/MainActivity.kt:193` | pembungkus kosong | `ShowLogin()` hanya memanggil `LoginScreen()`; tak ada pemanggil | hapus (lihat B-2 untuk penyambungan login) | 4 |
| A-10 ↩️ | `android/.../ui/files/FilesViewModel.kt:134` | API tak terpakai | `clearSelection()` → 1; seleksi dikosongkan inline di `toggleSelection`/`deleteSelection` | hapus | 4 |
| A-11 ✅ | `android/.../ui/theme/Color.kt:56-57` | konstanta tema mati | `TransferGreen`, `TransferAmber` → 1 (deklarasi) | hapus | 2 |
| A-12 ✅ | `android/.../ui/transfers/TransfersViewModel.kt:37` | field state mati | `refreshing` tak pernah dibaca UI | hapus | 1 |
| A-13 ✅ | `android/gradle/libs.versions.toml` | alias dependensi tak terpakai | alias tidak dirujuk `build.gradle.kts`: `kotlinx-coroutines-core`, `koin-core`, `androidx-work-testing`, `androidx-espresso-core` | hapus alias (+versi yang jadi yatim) | 4–8 baris |
| A-14 ✅ | `android/.../di/AppModule.kt:86` | API tak terpakai | `updateBaseUrl()` → 1; port engine dialirkan lewat `SessionHolder` | hapus | 4 |
| A-15 ✅ | `android/.../data/local/Daos.kt:67,73` | DAO tanpa pemakai | `listForProfile`, `upsertAll` → 1 (deklarasi) | hapus (bot toko memakai DAO lain) | 4 |

## B. Fitur yang dideklarasikan tetapi tidak tersambung (keyakinan A untuk "tidak tersambung"; keputusan produk → DECISIONS_NEEDED)

| ID | Lokasi | Temuan | Bukti | Dampak |
|---|---|---|---|---|
| B-1 ✅ | `ui/files/FilesViewModel.kt:138` | `openWith()` **tidak melakukan apa pun** (hanya `Aria2Runtime.notifyActivity()`), komentar menyatakan "deep-link ke viewer ditangani navigasi" padahal tidak ada navigasi | kelima composable viewer (`PlayerScreen`, `ImageViewerScreen`, `PdfViewerScreen`, `TextViewerScreen`, `ZipViewerScreen`) punya 1 rujukan = deklarasinya sendiri | tombol Preview/Stream mati; fitur viewer (yang diminta) tak bisa dipakai |
| B-2 ⏳ | `ui/MainActivity.kt` | `LoginScreen()` tidak pernah ditampilkan; satu-satunya rujukan lewat `ShowLogin()` yang juga mati | `grep -rn '\bLoginScreen\b'` → MainActivity:32 (impor), :194 (via ShowLogin), LoginScreen.kt:39 | pengguna tidak bisa login/onboarding dari UI; workspace hanya bisa dibuat di kode |
| B-3 ✅ | `ui/MainActivity.kt:161` | `BiometricGate` hanya menampilkan tombol "Unlock" yang langsung memanggil `onUnlocked`; `promptBiometric()` (BiometricPrompt asli) tak pernah dipanggil | `grep -rn '\bpromptBiometric\b'` → 1 (deklarasi) | "biometric lock" bersifat kosmetik → risiko keamanan yang dilaporkan (bukan dihapus diam-diam) |
| B-4 🟡 | `ui/files/FilesScreen.kt:141-145` | SpeedDial "New Folder", "Upload", "Download URL" hanya menutup sheet | handler = `{ speedDialOpen = false }` | 3 dari 4 aksi FAB tidak berfungsi |
| B-5 ✅ | `ui/files/FilesScreen.kt:152-157` | Action sheet "delete" memanggil `viewModel.deleteSelection()` yang menghapus **seluruh seleksi**, bukan entri yang dipilih; bila seleksi kosong tidak terjadi apa pun | `deleteSelection` memakai `_ui.value.selection` | bug fungsional (hapus salah sasaran / no-op) |
| B-6 ⏳ | `data/net/TeldriveApi.kt` | metode klien tanpa pemanggil: `createFolder`, `categoryStatistics`, `createShare`, `listBots`, `createBots` | masing-masing 1 rujukan | API siap tetapi fitur (folder baru, share, sinkron bot) belum disambungkan |

## C. Duplikasi & desain (butuh keputusan, bukan penghapusan)

| ID | Lokasi | Temuan | Analisis | Keputusan |
|---|---|---|---|---|
| C-1 ✅ | `.github/workflows/android-arm64.yml` | potongan "fold log ke satu annotation" diulang 4× (varian Gradle) | memenuhi aturan tiga | diekstrak ke `scripts/ci/annotate_failure.sh` (varian Go tetap, format annotation-nya berbeda per-baris) |
| C-2 | `data/local/Entities.kt:34` ↔ `data/config/WorkspaceModels.kt:19` | 8+ baris field identik | ini **batas yang disengaja**: entity menyimpan blob tersegel, model domain menyimpan plaintext; menggabungkannya akan mencampur boundary keamanan | **tidak diubah** (dijelaskan di DECISIONS_NEEDED C-1) |
| C-3 ✅ | `SecretsVault.sealUrl/openUrl` | dua metode hanya meneruskan ke `sealSecret/openSecret`; rujukan hanya di deklarasinya + fake test | **dihapus** (interface, impl, fake) — 10 baris, nol perilaku berubah | — |

## D. Konfigurasi, CI, dokumentasi

| ID | Lokasi | Temuan | Bukti | Tindakan |
|---|---|---|---|---|
| D-1 ✅ | `.github/workflows/*.yml` | semua `uses:` memakai tag (`@v7`), bukan SHA penuh | 17 pemakaian di 3 workflow | **dipin ke commit SHA** + komentar versi (`# v7`); SHA diverifikasi lewat `git ls-remote refs/tags/vX^{}` dan API commit | tag tidak bisa digeser diam-diam |
| D-2 ✅ | `.github/workflows/android-arm64.yml` | 4 blok pelaporan kegagalan Gradle identik (grep → fold → satu annotation) | 4 salinan, 10 baris masing-masing | dipindah ke `scripts/ci/annotate_failure.sh`; workflow −40 baris, keluaran annotation identik (diuji dengan log palsu) | satu sumber kebenaran |
| D-3 | tidak ada | `detekt`/`ktlint`/`staticcheck`/`govulncheck` belum dipasang | `command -v` di sandbox & isi workflow | usulan pagar tambahan → DECISIONS_NEEDED D-3 |
| D-4 | `docs/teldrive-native.md` | klaim "multi-account workspaces … login native" benar di kode, tetapi **tidak dapat dicapai** dari UI (B-2) | bukti B-2 | perbaiki kode (B-2), bukan menghapus dokumen |

## E. Hal yang sengaja TIDAK disentuh (dan alasannya)

1. **Kode upstream teldrive** (`internal/**` selain androidmode/android_*, `db/`, `ui/`, `openapi/`, `typespec/`): vendored. Merapikannya = fork besar, di luar mandat audit ini (dan bertentangan dengan §7).
2. **Generated code** (`sqlcgen`, `api/gen`, `schema.ts`): 123 dari 150 klon jscpd ada di sini; diedit manual = akan tertimpa generator.
3. **Kripto/secret** (`KeystoreManager`, `SecretsVault`, proguard keep-rules): dibaca, dilaporkan, tidak diubah.
4. **`db/migrations/**`**: sudah berjalan di Neon (ada guard non-destruktif di CI).
5. **Lockfile & `gradle-wrapper.jar`**: tidak diperbarui (aturan 5.7).
6. **`ui/` & `docs/content/`**: vendored.
7. **Test yang ada**: tidak ada yang dihapus/dilonggarkan; justru ditambah saat menyambungkan fitur (B-1..B-5).

## G. Cacat yang ditemukan saat mengerjakan tema 4 (dicatat agar tidak hilang)

| ID | Lokasi | Temuan | Dampak |
|---|---|---|---|
| G-1 | `ui/transfers/*` | Tombol/aksi transfer (pause, hapus, buka folder hasil) belum semuanya tersambung ke `Aria2RpcClient` | transfer bisa dipantau tetapi tidak sepenuhnya dikendalikan dari UI |
| G-2 | `ui/gallery/GalleryScreen.kt` | Galeri menampilkan daftar, tetapi tap belum membuka viewer foto | belum ada aksi per-entri |
| G-3 | `ui/settings/BotPoolViewModel.kt` | "Verify All" tersedia, tetapi sinkronisasi daftar bot dari server (`createBots`/`listBots`) belum dipanggil | bot pool hanya bisa diisi manual |

Ketiganya adalah fitur (bukan kode mati); masuk `DECISIONS_NEEDED.md` dan tidak dikerjakan dalam PR perampingan.

## F. Bug/kerentanan yang dilaporkan terpisah

- **B-3 (biometric kosmetik)** — bukan "temuan yang dirapikan diam-diam": dilaporkan di sini dan di PR, lalu diperbaiki
  sebagai perubahan perilaku pada PR tema tersendiri (bukan PR perampingan).
- **B-5 (hapus salah sasaran)** — bug fungsional; tes regresi ditambahkan saat perbaikan.
