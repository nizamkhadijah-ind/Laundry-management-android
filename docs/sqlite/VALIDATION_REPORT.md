# Laporan Validasi DDL SQLite Rekonstruksi A/B/C/D/G

**Tanggal:** 11 Desember 2026  
**Status:** DESKTOP SQLITE STRUCTURAL + FOCUSED NEGATIVE TESTS — PASS  
**Cakupan:** file DDL rekonstruksi pada branch `docs/reconstruct-sql-ddl-a-b-c-d-g`.

## Bukti eksekusi

GitHub Actions workflow **Reconstructed SQLite schema validation**, run #13:  
https://github.com/nizamkhadijah-ind/Laundry-management-android/actions/runs/48675865987

Commit yang diuji: `a0caf4aea56fe1ad91b983c6332287547d622349`  
SQLite runtime pada runner: `3.46.1`.

## Hasil

| Pemeriksaan | Hasil |
|---|---:|
| Domain A | 8 tabel — PASS |
| Domain B | 15 tabel — PASS |
| Domain C | 15 tabel — PASS |
| Domain D | 25 tabel — PASS |
| Domain G | 23 tabel — PASS |
| Total tabel | 86 — PASS |
| FK constraints | 201 |
| FK column components | 395 |
| CHECK constraints | 282 |
| Explicit indexes | 45 |
| Triggers | 72 |
| FK parent candidate-key audit | PASS |
| `PRAGMA foreign_key_check` | 0 violation |
| Focused negative tests | PASS |

Negative tests membuktikan penolakan enum/flag A2, FK tenant A3/B1, status SKIPPED tanpa timestamp A7, deaktivasi OWNER aktif terakhir, task target C5 yang tidak eksklusif, rework C15 tanpa tepat satu sumber, posting D7 tanpa tepat satu sumber, transfer D21 dari/ke akun sama, SAF URI pada G14, dan backup ATTACHMENT tanpa attachment_id pada G22.

## Batas bukti

PASS ini hanya membuktikan DDL dapat dieksekusi oleh SQLite 3.46.1, parent key FK terdefinisi, foreign_key_check kosong pada database kosong, serta kasus negatif yang tercantum di atas.

Belum dibuktikan:
1. Room Entity/schema export dan migration v5→v10; Room schema v5.json otoritatif masih prasyarat.
2. Kompatibilitas dengan versi SQLite Android minimum perangkat target.
3. Konkurensi nyata dua transaksi/perangkat dan process death.
4. Seluruh aggregate business rules/ledger/reversal, termasuk skenario lintas-row yang belum tercakup test fixture.
5. File I/O attachment, backup, restore, checksum aktual, enkripsi, key recovery, dan rollback filesystem.
6. Query plan/efisiensi seluruh DAO dan indeks; 45 indeks eksplisit adalah baseline, belum hasil EXPLAIN QUERY PLAN.
7. Pengujian database pada perangkat Android fisik.

D20, G18/G19, dan relasi G13→E26 tetap deferred sesuai keputusan domain. Kolom D7 supplier_payment_id tetap reserved dan ditolak untuk MVP sampai parent F6/D20 tersedia.

**Putusan:** validator desktop lulus. DDL tetap berstatus rekonstruksi dan belum boleh dijadikan sumber migration Room, produksi, atau schema freeze.
