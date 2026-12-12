# STATUS — memori lintas sesi

Baca file ini lebih dulu, lalu `FINDINGS.md`, `DECISIONS_NEEDED.md`, `METRICS.md`.

## Ringkas

| Fase | Isi | Status |
|---|---|---|
| A. Orientasi | `ORIENTATION.md` (arsitektur, alat, jangan-sentuh, area berisiko) | ✅ selesai |
| B. Baseline | Baseline hijau run [48908158268](https://github.com/akunaiku2-ux/FTDKU2/actions/runs/48908158268) @ `effa0c1`; metrik diukur (`METRICS.md`) | ✅ selesai |
| C. Deteksi | `scripts/audit/audit_scan.py` (stdlib) + `pygount`/`lizard`/`jscpd`; hasil di `FINDINGS.md` | ✅ selesai |
| D. Triase | `FINDINGS.md` (A/B/C/D) + `DECISIONS_NEEDED.md` | ✅ selesai |
| E. Eksekusi | 9 PR tema: dokumentasi, perampingan mekanis, pagar ratchet, fitur disambungkan, biometrik, kripto, pin SHA, dedupe CI | ✅ selesai (PR #2–#10) |
| F. Verifikasi & pagar | `code-audit.yml` + baseline ratchet + `PANDUAN.md` + laporan akhir | ✅ selesai |

## Parameter yang berlaku

- AGRESIVITAS **S** (seimbang), izin ubah API publik: **tidak**, batas PR ±400 baris berubah.
- Lingkup: kode milik proyek saja (lihat `ORIENTATION.md` §1, §6).

## PR per tema (diperbarui setiap tema selesai)

| # | Tema | Status |
|---|---|---|
| 1 | dokumentasi baseline + `scripts/audit/audit_scan.py` | **merged** PR #2 → `ad0d006` |
| 2 | hapus kode & impor mati (A-1..A-15) | **merged** PR #3 → `4974324` |
| 3 | `fix: sambungkan viewer, login, biometric, SpeedDial, hapus per-entri (B-1..B-5)` | belum |
| 3 | pagar ratchet + aturan Kode Ramping | **merged** PR #4 → `a7d6d31` |
| 4 | viewer, folder baru, unduh URL, hapus per-entri (B-1, B-4, B-5) | **merged** PR #5 → `d4ffab1` |
| 5 | biometrik nyata (B-3) | **merged** PR #6 → `1853049` |
| 6 | laporan akhir + pembaruan dokumen | **merged** PR #7 → `dd6236b` |
| 7 | hapus pass-through kripto (C-2/C-3) | **merged** PR #8 → `c7485a5` |
| 8 | pin Action ke SHA (D-1) | **merged** PR #9 → `093c540` |
| 9 | satukan pelaporan kegagalan Gradle (C-1/D-2) | **merged** PR #10 → `0df3682` |
| 10 | sinkronisasi dokumen akhir | sedang dibuka |

## Catatan lingkungan

- Sandbox audit hanya punya Python 3.11 + Node; **tidak ada** Go/JDK/Gradle. Semua verifikasi kompilasi dilakukan
  lewat GitHub Actions (satu-satunya sumber kebenaran "hijau").
- Artefak CI tidak dapat diunduh dari sandbox; ukuran artefak dibaca dari API GitHub.
- Angka "sesudah" di `METRICS.md` diisi ulang setiap tema digabung (jangan menebak).
