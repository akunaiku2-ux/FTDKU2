# Kode Ramping — aturan yang dijaga otomatis

Dokumen ini adalah **pagar** untuk audit ini: aturannya bukan selera, tapi diperiksa CI pada setiap PR.
Sumber angka: `scripts/audit/audit_scan.py` (stdlib Python, hanya membaca berkas).

## 1. Apa yang dianggap kode mati

Sebuah simbol boleh dihapus **hanya** bila ketiga syarat ini terpenuhi:

1. `grep -rn --include=*.kt '\bNama\b' android/` (atau `--include=*.go internal/`) menunjukkan **satu** rujukan:
   deklarasinya sendiri — atau tidak ada sama sekali.
2. Tidak dipakai lewat refleksi/serialisasi/DI string: bukan nama kelas Room/`@Serializable`/`@Entity`,
   bukan anggota `enum` yang di-`parse`, bukan konstanta `proguard-rules.pro`, bukan nama route/endpoint.
3. Bukan bagian dari daftar jangan-sentuh (`ORIENTATION.md` §6): generated, vendored, kripto, migrasi, lockfile.

Bila salah satu syarat tidak jelas → **jangan hapus**, catat di `DECISIONS_NEEDED.md`.

Yang **tidak** dianggap kode mati: metode yang hanya dipanggil tes, `override` antarmuka, anggota `data class`
yang dipakai lewat `copy()`/destructuring, dan delegasi Kotlin (`getValue`/`setValue`).

## 2. Batas ukuran (dievaluasi saat menyentuh berkas, bukan reformat massal)

| Sinyal | Ambang | Tindakan |
|---|---|---|
| Panjang fungsi | > 80 baris | pecah menjadi composable/helper bernama; perilaku tetap |
| Kompleksitas (CCN heuristik) | > 15 | ekstrak cabang; Go: `switch`/tabel keputusan |
| Fungsi terpanjang di repo | tidak boleh bertambah | ratchet |
| Duplikasi blok ≥ 8 baris | 3 salinan | ekstrak ke satu tempat |

## 3. Ratchet (tidak boleh memburuk)

`--ratchet` membandingkan enam sinyal dengan `scripts/audit/baseline.json` dan **gagal** (exit 1) bila salah
satunya naik: `todo`, `debug_logs`, `commented_code_blocks`, `unused_imports`, `unused_private_members`,
`duplicate_blocks`.

- Memperbaiki angka: jalankan `python3 scripts/audit/audit_scan.py --json scripts/audit/baseline.json`,
  lalu commit baseline baru **di PR yang sama** yang memperbaikinya.
- Menaikkan baseline (mis. fitur baru memang butuh satu TODO yang tertaut issue): harus disebut eksplisit di
  deskripsi PR beserta alasannya. Tidak ada baseline yang dinaikkan hanya agar CI hijau.

## 4. Yang dilarang

- Menambah `@Suppress`, `//noinspection`, `ignore`, `allow`, atau menghapus/melunakkan tes agar hijau.
- Mencampur refactor dengan perbaikan bug atau fitur dalam satu PR.
- Memformat ulang berkas yang tidak terkait (diff harus bisa dijelaskan baris per baris).
- Menyentuh generated/vendored (diff-nya akan hilang pada regenerasi).

## 5. Cara memeriksa lokal

```bash
python3 scripts/audit/audit_scan.py                       # metrik + sinyal
python3 scripts/audit/audit_scan.py --json report.json    # untuk analisis
python3 scripts/audit/audit_scan.py --ratchet scripts/audit/baseline.json
```

Exit code: `0` bersih, `1` regresi ratchet, `2` masalah pemakaian/IO.
