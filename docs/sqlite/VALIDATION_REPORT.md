# Laporan Validasi DDL SQLite Rekonstruksi A/B/C/D/G

**Tanggal:** 11 Desember 2026  
**Status:** DESKTOP SQLITE STRUCTURAL + SELECTED BEHAVIORAL NEGATIVE TESTS — PASS  
**Cakupan:** lima file DDL rekonstruksi dan validator pada branch `docs/reconstruct-sql-ddl-a-b-c-d-g`.

## Bukti eksekusi

GitHub Actions workflow **Reconstructed SQLite schema validation**, run #55:  
https://github.com/nizamkhadijah-ind/Laundry-management-android/actions/runs/48683002656

Commit yang diuji: `3464f319775a1d3991d2e50ceeca2bfe09cfdea0`  
SQLite runtime pada runner: `3.46.1`.

## Hasil

| Pemeriksaan | Hasil |
|---|---:|
| Domain A/B/C/D/G | 8 / 15 / 15 / 25 / 23 tabel — PASS |
| Total tabel | 86 — PASS |
| FK constraints / FK column components | 201 / 395 |
| CHECK constraints | 283 |
| Explicit indexes | 46 |
| Triggers | 100 |
| FK parent candidate-key audit | PASS |
| `PRAGMA foreign_key_check` | 0 violation |
| Exact table inventory + per-table FK count manifest | PASS |
| Duplicate non-partial UNIQUE index signatures | 0 |
| Critical trigger inventory | PASS |
| Selected behavioral negative tests | PASS |

### Kasus perilaku yang benar-benar dieksekusi

- A11: satu pengaturan keamanan per bisnis; default idle/background lima menit.
- A6: aktor USER nonaktif ditolak.
- A2/A3/A7: enum, tenant FK, dan SKIPPED timestamp.
- A: OWNER aktif terakhir tidak dapat dinonaktifkan.
- B1: tenant-aware FK.
- C10: storage aktif tidak boleh melebihi sisa kuantitas setelah handover; completion handover ditolak bila storage masih memakai kuantitas yang akan diserahkan.
- C12: completion handover ditolak jika agregat kuantitas melampaui item.
- C15: incident yang terikat ke item lain ditolak; exact-one-source tetap diuji.
- C5: task target exclusivity.
- D8: posting tanpa D7 berstatus POSTED ditolak; D7 exact-one-source.
- D21: akun asal dan tujuan yang sama ditolak.
- G21/G24: insert langsung berstatus COMPLETED ditolak.
- G23: restore tidak dapat dimulai selain PREFLIGHT.
- G14/G22: SAF URI ditolak sebagai path permanen; kategori ATTACHMENT wajib memiliki attachment_id.

Critical trigger inventory juga memverifikasi keberadaan trigger untuk D5/D6 provenance dan exact amount, D7 source/direction saat insert/update, D11 expense cap, D22 owner caps, serta G lifecycle/completeness. Keberadaan trigger bukan pengganti fixture perilaku untuk seluruh cabang logikanya.

## Batas bukti

PASS ini membuktikan kelima DDL dapat dieksekusi pada SQLite 3.46.1, inventaris 86 tabel tepat, setiap FK mengarah ke parent PK/UNIQUE penuh, `foreign_key_check` kosong, serta kasus negatif di atas lolos.

Belum dibuktikan:
1. Semua cabang trigger D5/D6, D7/D8, D11/D12/D22, transfer pair, ledger/reversal, dan seluruh kombinasi aggregate.
2. Atomicity repository, concurrency dua transaksi/perangkat, retry/idempotency, dan process death.
3. Room Entity/schema export dan migration v5→v10; Room schema v5.json sudah dipulihkan (version 5, enam entitas A1–A5/A11) tetapi migration belum dibuat/diuji.
4. Kompatibilitas versi SQLite Android minimum perangkat target.
5. File I/O attachment, backup, restore, checksum aktual, enkripsi, key recovery, dan rollback filesystem.
6. Query plan/efisiensi seluruh DAO dan indeks; belum ada EXPLAIN QUERY PLAN.
7. Pengujian database pada perangkat Android fisik.

D20, G18/G19, dan FK G13→E26 tetap deferred sesuai keputusan domain. G13 `promotion_communication_id` dipaksa NULL sampai E26 tersedia. D7 `supplier_payment_id` tetap reserved dan ditolak untuk MVP sampai parent F6/D20 tersedia.

**Putusan:** validator desktop lulus untuk cakupan yang disebutkan. DDL tetap berstatus rekonstruksi; belum boleh dijadikan sumber migration Room, produksi, atau schema freeze.


## Addendum M1-07 — G2 append-only (11 Desember 2026)

DOC-044/DEC-125 mengubah kontrak G2 agar benar-benar append-only. Rekonstruksi SQL Domain G dan validator kini:
- Menghapus kolom fisik `effective_until` dari G2.
- Menambahkan trigger `trg_g2_no_update` dan `trg_g2_no_delete`.
- Menambahkan fixture G1/G2 dan negative test untuk UPDATE/DELETE histori G2.
- Rentang akhir versi dihitung dari `effective_from` versi berikutnya.

**Status validasi setelah perubahan:** NOT YET RUN. Hasil GitHub Actions #55 di atas adalah bukti untuk commit historis sebelum perubahan G2 ini dan tidak boleh dianggap memvalidasi addendum. Jalankan ulang workflow validator pada HEAD yang memuat perubahan ini; setelah itu perbarui jumlah trigger dan hasil aktual. Tidak ada klaim PASS baru.
