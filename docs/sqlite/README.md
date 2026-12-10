# Rekonstruksi DDL SQLite — Domain A/B/C/D/G

**Status: RECONSTRUCTED CONSTRAINT BASELINE — DESKTOP SQLITE VALIDATION PASS; FULL TECH-VERIFY OPEN.**  
Sumber: Data Dictionary, spesifikasi fisik domain, ERD, dan DEC-116–122/DOC-037.

## Cakupan
- A: 8 tabel
- B: 15 tabel
- C: 15 tabel
- D: 25 tabel (D20 ditunda; D19A termasuk)
- G: 23 tabel (G18/G19 ditunda)
- Total: 86 tabel.

Lima file SQL sekarang memuat relasi FK tenant-aware, candidate keys untuk composite FK, CHECK enum/flag/nullable-shape, unique/partial indexes, dan trigger untuk histori append-only serta beberapa invariant lintas-row yang dapat ditegakkan SQLite.

## Batas yang tetap berlaku
Ini rekonstruksi baru, bukan salinan identik DDL sementara yang hilang dan bukan Room schema. D20 supplier_payments tidak dibuat karena F6 belum tersedia; kolom supplier_payment_id pada D7 dipertahankan reserved tetapi ditolak untuk MVP. G18/G19 dan FK G13→E26 tetap ditunda. Aggregate rules lintas-row (saldo ledger, over-allocation, over-refund, owner funding cap, transfer pair cardinality, backup FULL completeness), proses file atomik, dan transaksi/locking tetap memerlukan repository transaction + behavioral/integration tests; CHECK/FK saja tidak dapat menjamin semuanya.

## Validator
Jalankan dari root repository:
```sh
python3 docs/sqlite/validate_reconstructed_schema.py
```
Validator menjalankan kelima DDL pada SQLite, menghitung tabel/objek minimum, memeriksa semua FK mengarah ke parent PK/UNIQUE, menjalankan `PRAGMA foreign_key_check`, lalu menguji beberapa penolakan constraint lintas domain.

**PASS validator desktop bukan TECH-VERIFY final.** Belum membuktikan Room migration v5→v10, kecocokan Room Entity/schema JSON, versi SQLite Android minimum, konkurensi/locking, agregat ledger, backup/restore filesystem, atau uji perangkat fisik. Schema export Room v5.json yang otoritatif tetap prasyarat migration.

## Hasil validator terakhir

- GitHub Actions run #13: **PASS** — [lihat log validator](https://github.com/nizamkhadijah-ind/Laundry-management-android/actions/runs/48675865987).
- Runtime SQLite desktop: **3.46.1**.
- Tabel: **86** (A 8, B 15, C 15, D 25, G 23).
- Foreign-key constraints: **201** (395 komponen kolom FK).
- CHECK constraints: **282**.
- Explicit indexes: **45**.
- Triggers: **72**.
- Seluruh FK mengarah ke parent PK/UNIQUE penuh; `PRAGMA foreign_key_check` menghasilkan **0** pelanggaran.
- Focused negative tests: enum A2, tenant FK A3/B1, A7 SKIPPED timestamp, perlindungan OWNER aktif terakhir, C5 target exclusivity, C15 tepat-satu-sumber, D7 tepat-satu-sumber, D21 akun berbeda, G14 path relatif, G22 attachment mapping: **PASS**.

Angka ini adalah hitungan pada file rekonstruksi saat run tersebut, bukan bukti kesetaraan dengan DDL historis yang hilang.
