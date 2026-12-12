# METRICS — sebelum/sesudah

Semua angka di bawah **diukur**, bukan diperkirakan. Setiap tabel mencantumkan commit SHA dan perintah persisnya
sehingga bisa diulang. Kolom "sesudah" diisi ulang setiap tema PR digabung.

## Alat dan versi (terverifikasi)

| Alat | Versi | Dipasang dari |
|---|---|---|
| `pygount` | 3.2.0 | PyPI (`python3 -m venv /tmp/auditvenv && pip install pygount`) |
| `lizard` | 1.26.1 | PyPI |
| `jscpd` | 4.3.0 | npm (`npx jscpd@4`) |
| `scripts/audit/audit_scan.py` | repo (`@effa0c1`) | stdlib Python 3.11 (deterministik, dipakai untuk ratchet) |

## 1. Inventori repo (seluruh repo, konteks)

`pygount --format=summary --folders-to-skip=node_modules,.git,build,dist .` @ `effa0c1`

| Metrik | Nilai |
|---|---|
| Berkas dianalisis | 639 |
| Baris kode (semua bahasa) | 68.994 |
| Baris komentar | 2.837 (2,7 %) |
| Go | 242 berkas / 27.429 baris kode |
| TSX + TypeScript (upstream `ui/`) | 104 berkas / 24.197 baris |
| Kotlin (`android/`) | 58 berkas / 4.540 baris kode |

## 2. Kode milik proyek (lingkup audit)

`python3 scripts/audit/audit_scan.py --json report.json` @ `effa0c1`

| Metrik | Sebelum (`effa0c1`) | Sesudah (`0df3682`) | Catatan |
|---|---|---|---|
| Berkas dalam lingkup | 95 | 101 | +scanner, +`annotate_failure.sh`, +`ViewerRouting`, +`FileViewerHost`, +3 berkas tes |
| Baris kode | 8.771 | 9.320 | naik **karena fitur mati disambungkan** (LAPORAN §3); di sisi lain −40 baris workflow, −10 baris kripto, −29 baris kode mati |
| Baris komentar | 682 | 738 | komentar penjelas pada fitur baru + dokumen Kode Ramping |
| Fungsi (Kotlin `fun` + Go `func`) | 351 | 369 | idem |
| Fungsi terpanjang | 108 baris — `ui/files/FilesScreen.kt` | 108 baris — `ui/files/FilesScreen.kt` | tidak bertambah walau ada UI baru |
| Kompleksitas tertinggi (heuristik) | 15 — `data/aria2/TorrentMetadataParser.kt:46` | 15 — idem | tidak bertambah |
| TODO/FIXME | 0 | **0** | ratchet |
| Log debug tersisa | 0 | **0** | ratchet |
| Blok kode terkomentar | 0 | **0** | ratchet |
| Impor tak terpakai | 8 | **0** | ratchet |
| Anggota `private` tak terpakai | 1 | **0** | ratchet |
| Blok duplikat (≥8 baris, owned) | 2 | 2 | analisis: batas entity↔domain (FINDINGS C-1), sengaja dipertahankan |
| Alias Gradle tak terpakai | 4 | **0** | — |

### Riwayat perubahan terukur

| Tema | Commit | Perubahan |
|---|---|---|
| 2 — hapus kode mati mekanis (A-1..A-15) | `d9e67c9` | baris kode 8.771 → 8.742; fungsi 351 → 347; impor mati 8 → 0; anggota privat mati 1 → 0; alias katalog 4 → 0 (14 berkas, +1/−39) |
| 3 — pagar ratchet | `5f69392` | +workflow 46 baris, +baseline JSON, +PANDUAN 60 baris |
| 4 — fitur disambungkan (B-1/B-4/B-5) | `224e751` | +353/−21 di 4 berkas, +145 baris berkas baru, +11 tes |
| 5 — biometrik nyata (B-3) | `9e1a708` | +77/−3 di `MainActivity.kt`, +4 tes |
| 6 — sisa kripto (C-2/C-3) | `63e43fd` | −10 baris (`SecretBox`/`SecretsVault`/fake) |
| 7 — pin Action ke SHA (D-1) | `e72ab5d` | 17 `uses:` di 3 workflow → commit SHA + komentar versi |
| 8 — satukan pelaporan CI (C-1/D-2) | `d89ec7e` | `android-arm64.yml` 259 → 219 baris (−40), +24 baris skrip |

## 3. Duplikasi (jscpd, seluruh repo)

`npx jscpd@4 --min-lines 8 --min-tokens 60 --format kotlin,go,typescript,tsx,shell .` @ `effa0c1`

| Metrik | Nilai |
|---|---|
| Klon | 150 |
| Baris terduplikasi | 2.128 |
| Persentase baris | **2,71 %** dari 78.591 baris |
| Klon di Go | 123 — **hampir seluruhnya di `internal/db/sqlcgen/` & `internal/api/gen/` (generated, jangan disentuh)** |
| Klon di Kotlin | 4 (blok import & header lisensi, bukan logika) |
| Klon di TS/TSX | 21 (upstream `ui/`, vendored) |

Kesimpulan: duplikasi bukan masalah pada kode yang kita miliki; satu-satunya duplikasi nyata ada di **shell/YAML CI**
(potongan anotasi kegagalan yang diulang 6×), dicatat sebagai FINDING D-1.

## 4. Kompleksitas (lizard, lintas-cek heuristik sendiri)

| Lingkup | NLOC | Rata-rata CCN | Fungsi | Peringatan (CCN>15) |
|---|---|---|---|---|
| `android/app/src` (Kotlin) | 5.349 | 1,9 | 295 | 0 |
| `internal/androidmode` + `internal/app` + `cmd/teldrive` (Go, termasuk upstream `internal/app`) | 3.789 | 3,5 | 260 | 4 (semuanya di `internal/app` upstream) |

## 5. Build & tes (dari CI, bukan lokal)

Run [48908158268](https://github.com/akunaiku2-ux/FTDKU2/actions/runs/48908158268) @ `effa0c1` (cache hangat):

| Tahap | Durasi |
|---|---|
| Job `Go tests + libteldrive.so` | 2 m 52 s |
| Job `Android build, tests, R8, APK verification` | 20 m 18 s |
| `testDebugUnitTest` | 3 m 12 s |
| `lintDebug` | 1 m 04 s |
| `assembleDebug` | 1 m 58 s |
| `assembleRelease` | 3 m 28 s |
| `verify_apk.sh` (2 APK) | 8 s |

| Artefak | Ukuran |
|---|---|
| `Teldrive-Native-arm64-v8a-debug` | 50 MB (52.502.339 byte) |
| `Teldrive-Native-arm64-v8a-release` | 25 MB (27.203.202 byte) |
| `libteldrive-so` | 17 MB (18.683.541 byte) |
| `libaria2c-arm64-v8a` | 3,8 MB (3.978.303 byte) |

## 6. Tes

| Metrik | Nilai |
|---|---|
| Berkas tes Kotlin | 9 (`android/app/src/test`) |
| Berkas tes Go (milik proyek) | 3 (`internal/androidmode/*_test.go`) |
| Tingkat lulus | 100 % (CI, tanpa `ignore`/`skip`) |
| Cakupan | **tidak diukur** — tidak ada alat cakupan yang dipasang; bukan target audit ini |

## 7. Yang TIDAK dapat diukur di lingkungan ini (jujur)

- Ukuran biner/APK per perubahan **hanya** dari artefak CI (tidak bisa diunduh dari sandbox; angka di §5 berasal dari API GitHub).
- RAM, baterai, jank UI, performa engine di perangkat nyata → `[BELUM DIVERIFIKASI]`, tidak diklaim.
- `detekt`/`ktlint`/`staticcheck`/`govulncheck` tidak dipasang pada putaran ini (lihat DECISIONS_NEEDED D-3).
