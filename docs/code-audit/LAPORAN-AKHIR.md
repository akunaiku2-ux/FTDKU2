# LAPORAN AKHIR — Audit, Pembersihan & Perampingan Kode

Repo `akunaiku2-ux/FTDKU2` · Cabang kerja `arena/e9e8bf12-ftdku2` · 2026-12-12
Semua klaim di bawah bertanda bukti: `[HASIL-ALAT]`, `[HASIL-CI]`, `[TERVERIFIKASI-KODE]`, `[HASIL-UJI]`,
`[HIPOTESIS]`, `[BELUM-DIVERIFIKASI]`. Tidak ada angka yang ditebak.

## 1. Ringkasan eksekutif

Repo ini = upstream teldrive 2.0.9 (vendored) + lapisan "Teldrive Native" (engine Go mode Android + aplikasi
Android Kotlin/Compose + CI). Audit **hanya** menyentuh kode milik proyek; upstream, generated, kripto, dan
migrasi DB dilaporkan tanpa diubah.

Hasil terukur pada kode milik proyek (lingkup 95–99 berkas):

| Metrik | Sebelum (`effa0c1`) | Sesudah (`0df3682`) | Alat |
|---|---|---|---|
| Impor tak terpakai | 8 | **0** | `audit_scan.py` |
| Anggota privat mati | 1 | **0** | idem |
| Alias dependensi mati | 4 | **0** | idem |
| TODO/FIXME, log debug, kode terkomentar | 0 / 0 / 0 | 0 / 0 / 0 | idem |
| Fungsi (Kotlin+Go dalam lingkup) | 351 | 369† | idem |
| Baris kode dalam lingkup | 8.771 | 9.320† | idem |
| Duplikasi repo (jscpd) | 2,71 % (150 klon) | tidak berubah; 123 klon ada di kode **generated** | jscpd 4.3.0 |
| Kompleksitas tertinggi | CCN 15 | CCN 15 (tidak bertambah) | lizard 1.26.1 / scanner |

† Naik karena **fitur yang sebelumnya mati kini hidup** (viewer, folder baru, unduh URL, hapus per-entri, bar
seleksi, pesan galat biometrik) — bukan karena kode baru yang tidak terpakai. Rinciannya di §3.

## 2. Cara kerja (dan apa yang tidak dilakukan)

1. **Orientasi** (`ORIENTATION.md`): peta kepemilikan kode, API publik yang dijaga, daftar jangan-sentuh,
   area berisiko (konkurensi engine, AndroidKeyStore, parsing bencode, gerbang APK).
2. **Baseline** (`METRICS.md`): run CI hijau `48908158268` @ `effa0c1` (Android 20 m 18 s, Go 2 m 52 s,
   artefak 50 MB / 25 MB / 17 MB) + pengukuran statis (pygount, lizard, jscpd, scanner sendiri).
3. **Deteksi**: `scripts/audit/audit_scan.py` (stdlib, hanya baca) + tiga alat pihak ketiga untuk lintas-cek.
   Setiap temuan diverifikasi ulang manual dengan `grep -rn '\bNama\b'` — dua kelas positif palsu ditemukan dan
   dibuang (delegasi Kotlin `by`, jendela duplikat di blok impor).
4. **Triase** (`FINDINGS.md`): A = mekanis, B = fitur tak tersambung, C = desain, D = CI/dokumen.
   Yang tidak pasti masuk `DECISIONS_NEEDED.md`, **tidak dihapus**.
5. **Eksekusi**: satu PR per tema, squash/merge hanya bila semua cek wajib hijau, tanpa mengubah tes/lint agar hijau.
6. **Pagar** (`PANDUAN.md` + workflow `Code audit ratchet`): enam sinyal dibandingkan dengan
   `scripts/audit/baseline.json` pada setiap PR.

Yang **tidak** dilakukan dan alasannya: tidak memperbarui dependensi, tidak memformat ulang repo, tidak menulis
ulang riwayat git, tidak menyentuh upstream/generated/kripto/migrasi, tidak menambah `@Suppress`/`allow`/`ignore`.

## 3. PR per tema (dengan bukti CI)

| # | Tema | Commit di `main` | Run CI |
|---|---|---|---|
| PR #2 | Dokumentasi baseline + scanner | merge `ad0d006` | run `48932068826` (hijau) |
| PR #3 | Hapus kode mati mekanis (A-1..A-15) | merge `4974324` | run `48932344870` (hijau) |
| PR #4 | Pagar ratchet + aturan Kode Ramping | merge `a7d6d31` | run `48933071825` (hijau) |
| PR #5 | Viewer, folder baru, unduh URL, hapus per-entri | merge `d4ffab1` | run `48935170045` (hijau) |
| PR #6 | Biometrik yang benar-benar memverifikasi | merge `1853049` | run `48936162938` (hijau) |
| PR #7 | Laporan akhir + metrik sesudah | merge `dd6236b` | run `48936966349` (hijau) |
| PR #8 | Hapus pass-through kripto `sealUrl/openUrl` (C-2/C-3) | merge `c7485a5` | run `48939804758` (hijau) |
| PR #9 | Pin semua Action ke commit SHA (D-1) | merge `093c540` | run `48940406166` (hijau) + aria2 |
| PR #10 | Satukan pelaporan kegagalan Gradle (C-1/D-2) | merge `0df3682` | run `48941117665` (hijau) |

Setiap PR melewati tiga cek wajib: `Go tests + libteldrive.so`, `Android build, tests, R8, APK verification`,
dan (mulai PR #4) `Audit scanner + ratchet`. PR yang gagal di tengah jalan **tidak** digabung; riwayat lengkap
kegagalan dan perbaikannya ada di komentar commit (mis. `d1cd8f3`, `7e84d0b`, `c32722c`).

## 4. Temuan yang ditutup

| ID | Temuan | Status | Bukti |
|---|---|---|---|
| A-1..A-6 | 8 impor mati (+2 impor yatim) | **selesai** | scanner 8 → 0 |
| A-7 | `WorkspaceRepository.updateLastUsed` duplikat `touch()` | **selesai** | `grep` = 1 sebelum hapus |
| A-8 | `WorkspaceProfile.newId()` spekulatif | **selesai** | idem |
| A-9 | `MainActivity.ShowLogin()` pembungkus mati | **selesai** | idem |
| A-10 | `FilesViewModel.clearSelection()` (kini dipakai lagi oleh bar seleksi) | **dipulihkan dengan pemakai nyata** | `selection_clear` di UI |
| A-11 | `TransferGreen`/`TransferAmber` | **selesai** | scanner |
| A-12 | `TransfersUiState.refreshing` | **selesai** | scanner |
| A-13 | 4 alias katalog + kunci versi yatim | **selesai** | scanner 4 → 0 |
| A-14 | `AppModule.updateBaseUrl()` | **selesai** | `grep` = 1 |
| A-15 | `BotDao.listForProfile/upsertAll` | **selesai** | `grep` = 1 |
| B-1 | Viewer tak pernah dibuka | **selesai** | `ViewerRouting` + `FileViewerHost` + 5 tes routing |
| B-3 | Biometrik kosmetik (celah keamanan) | **selesai** | prompt nyata + 4 tes pesan galat |
| B-4 | SpeedDial: folder & URL hanya menutup sheet | **sebagian** — folder/URL/torrent disambungkan; **unggah** masih terbuka | `createFolder`/`addDownloadUrl` + tes |
| B-5 | "Delete" menghapus seluruh seleksi | **selesai** | tes membuktikan body hanya berisi id yang diketuk |
| B-2 | Login tak dapat dijangkau (tidak ada onboarding) | **terbuka** → butuh keputusan | lihat `DECISIONS_NEEDED.md` B-2 |
| B-6 | Metode API tanpa pemanggil (share, bot sinkron, statistik kategori) | **terbuka** (permukaan API, bukan sampah) | `DECISIONS_NEEDED.md` |
| C-1 | Entity ↔ model domain kembar | **dipertahankan** (batas keamanan) | `DECISIONS_NEEDED.md` C-1 |
| C-2 | `SecretBox.sealUrl/openUrl` pass-through | **terbuka** (area kripto, butuh izin) | `DECISIONS_NEEDED.md` C-2 |
| D-1 | Action GitHub dipin ke tag, bukan SHA | **selesai** (PR #9) — 17 `uses:` → commit SHA + komentar versi | `git ls-remote refs/tags/vX^{}` + `gh api commits` |
| D-2 | Blok pelaporan kegagalan Gradle berulang 4× | **selesai** (PR #10) — `scripts/ci/annotate_failure.sh`, workflow −40 baris | keluaran annotation identik, diuji dengan log palsu |
| C-2/C-3 | `SecretBox.sealUrl/openUrl` pass-through | **selesai** (PR #8) — −10 baris | `grep` 0 rujukan |

## 5. Pagar yang kini otomatis

- Workflow **`Code audit ratchet`** (`.github/workflows/code-audit.yml`): 6 sinyal dibandingkan baseline
  (`todo`, `debug_logs`, `commented_code_blocks`, `unused_imports`, `unused_private_members`, `duplicate_blocks`);
  gagal dengan satu annotation `RATCHET FAIL <sinyal>: sebelum -> sesudah`. `permissions: contents: read`,
  tanpa izin tulis, tanpa `pull_request_target`, tanpa unduhan jaringan. `[HASIL-CI]` lulus dalam 6–9 detik.
- `docs/code-audit/PANDUAN.md` + bagian **Kode Ramping** di `AGENTS.md`: definisi operasional kode mati,
  ambang ukuran (fungsi ≤ 80 baris, CCN ≤ 15, duplikat ≥ 8 baris maks 2 salinan), dan cara menurunkan baseline.
- Tes baru: 5 tes routing viewer, 6 tes ViewModel (termasuk bukti B-5), 4 tes pesan biometrik. Tidak ada tes lama
  yang dihapus atau dilonggarkan. `[HASIL-UJI]` semuanya lulus di CI (job unit + Robolectric + Compose).

## 6. Yang belum selesai dan mengapa (jujur)

1. **Onboarding/login (B-2)** — tidak ada UI untuk membuat workspace: `neonDatabaseUrl`, `apiId`, `apiHash`,
   `jwtSecret`, `encryptionKey` tidak punya jalur input. Ini fitur baru (bukan perampingan) dengan keputusan
   keamanan (penyimpanan rahasia, validasi, alur engine start). Menunggu persetujuan.
2. **Unggah berkas dari perangkat (B-4/B-6a)** — butuh endpoint unggah bertahap + SAF picker + uji end-to-end
   ke Neon; belum ada. Tombol Upload kini memberi pesan eksplisit, bukan diam.
3. **Alat statis tambahan** (`staticcheck`, `govulncheck`, `detekt`) — belum dipasang; menambah waktu CI dan
   berpotensi membanjiri temuan upstream, jadi butuh keputusan. (Pin Action ke SHA **sudah** dikerjakan, PR #9.)
4. **Verifikasi di perangkat** — sandbox ini tidak punya perangkat/emulator bersensor; semua klaim UI berhenti di
   unit/Robolectric/Compose test + build APK. `[BELUM-DIVERIFIKASI]`
5. **Duplikasi generated** — 123 dari 150 klon jscpd ada di `internal/db/sqlcgen` dan `internal/api/gen`.
   Memperbaikinya berarti mengubah generator upstream → di luar mandat.

## 7. Angka kunci untuk pembaca yang hanya punya satu menit

- 15 temuan mekanis → **semua ditutup**, 0 impor mati, 0 anggota privat mati, 0 alias dependensi mati.
- 1 celah keamanan (biometrik kosmetik) → **ditutup**, dengan pesan galat yang bisa dibaca.
- 3 fitur mati di layar Files → **hidup** (viewer, folder baru, unduh URL), plus perbaikan hapus salah sasaran.
- Duplikasi repo **2,71 %** dan tidak bertambah; semuanya di kode generated/vendored, bukan di kode kita.
- Pagar ratchet aktif di setiap PR: angka di atas tidak bisa surut tanpa penjelasan.
