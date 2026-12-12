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

Lima file SQL memuat relasi FK tenant-aware, candidate keys composite, CHECK enum/flag/nullable-shape, unique/partial indexes, dan trigger untuk histori append-only serta invariant lintas-row. Temuan audit A/C/D/G telah ditangani pada DDL: A11 dan aktor audit aktif; C10 storage terhadap sisa setelah handover, C12 validasi saat completion dan C15 kecocokan item insiden; D5/D6 provenance + exact amount, D7/D8 posting status/direction, D11 confirmed allocation cap (termasuk larangan menurunkan total expense di bawah pembayaran terkonfirmasi), D22 owner caps; G13 deferred link, lifecycle backup/export/restore, dan FULL backup completeness.

## Batas yang tetap berlaku
Ini rekonstruksi baru, bukan salinan identik DDL sementara yang hilang dan bukan Room schema. D20 supplier_payments tidak dibuat karena F6 belum tersedia; kolom supplier_payment_id pada D7 dipertahankan reserved tetapi ditolak untuk MVP. G18/G19 dan FK G13→E26 tetap ditunda. Aggregate rules yang bergantung pada banyak tabel, reversal, concurrency/idempotency, file I/O atomik, dan transaksi/locking tetap memerlukan repository transaction + behavioral/integration tests; DDL tidak dapat menjamin filesystem atau atomicity aplikasi.

## Validator
Jalankan dari root repository:
```sh
python3 docs/sqlite/validate_reconstructed_schema.py
```
Validator memeriksa inventaris tepat 86 tabel per domain, jumlah FK per tabel terhadap manifest eksplisit, FK parent PK/UNIQUE, `PRAGMA foreign_key_check`, duplikasi UNIQUE index, critical trigger inventory, A11 defaults/PK, aktor audit aktif, C10/C12/C15, D8, dan bypass status G21/G23/G24. Uji DDL masih focused; trigger D5/D6, seluruh jalur D7/D8, ledger, reversal, concurrency, dan filesystem belum seluruhnya dieksekusi sebagai fixture.

**Room schema v5 telah dipulihkan dan diverifikasi.** File `app/schemas/com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase/5.json` tercatat pada commit `57aa1c76fefd5eb590b8f30acc659475e3028534`; berisi Room version 5 dan enam entitas A1–A5/A11. `AppDatabase.kt` juga menetapkan version=5. Lihat [commit pemulihan schema](https://github.com/nizamkhadijah-ind/Laundry-management-android/commit/57aa1c76fefd5eb590b8f30acc659475e3028534) dan [CI run #144](https://github.com/nizamkhadijah-ind/Laundry-management-android/actions/runs/48676945443). Migration v5→v10 belum ditulis atau diuji. Desktop validator juga belum membuktikan kecocokan Entity/DDL target, SQLite Android minimum, konkurensi/locking, agregat ledger, backup/restore filesystem, atau uji perangkat fisik.

## Hasil validator terakhir

- GitHub Actions run #55: **PASS** — [lihat log validator](https://github.com/nizamkhadijah-ind/Laundry-management-android/actions/runs/48683002656).
- Commit yang diuji: `3464f319775a1d3991d2e50ceeca2bfe09cfdea0`.
- Runtime SQLite desktop: **3.46.1**.
- Tabel: **86** (A 8, B 15, C 15, D 25, G 23).
- Foreign-key constraints: **201** (395 komponen kolom FK); FK parent key audit PASS; `foreign_key_check`: 0 violation.
- CHECK constraints: **283**; explicit indexes: **46**; triggers: **100**.
- **Catatan:** angka dan run #55 di atas adalah hasil historis sebelum trigger G3 DEC-135 ditambahkan. Jalankan ulang validator setelah perubahan G3; hasil historis tidak membuktikan trigger G3 baru.
- Behavioral negative tests: A11 single-row/defaults; aktor audit nonaktif; A2/A3/A7; OWNER aktif terakhir; B1 tenant FK; C10 storage capacity terhadap sisa setelah handover; C12 aggregate saat completion; C15 incident-item mismatch + exactly-one-source; C5 target; D8 tanpa D7 POSTED; D7 exactly-one-source; D21 akun sama; G21/G23/G24 direct final-state insert; G14 path; G22 attachment mapping: **PASS**.

PASS ini adalah bukti desktop SQLite dan test fixture terpilih, bukan bukti semua trigger/aturan bisnis telah teruji. DDL tetap rekonstruksi dan belum setara dengan DDL historis yang hilang.
