# 05 — Database Design & Persistence Contract

**Status:** Baseline desain data; spesifikasi fisik terperinci berada di dokumen database pendukung. Dokumen ini tidak menggantikan DDL, dictionary, atau migration contract.

## 1. Baseline Inventaris
Setelah baseline C16: **179 physical identities = 147 LOCAL + 32 SERVER; 178 distinct names**. Angka historis 178 physical identities / 146 LOCAL adalah baseline sebelum C16 dan tidak boleh dipakai sebagai angka aktif.

## 2. Prinsip Data
- UUID primary key.
- Semua tabel yang relevan membawa business/tenant scope dan menerapkan isolasi tenant.
- Tidak ada foreign key lintas database.
- Nilai uang disimpan sebagai INTEGER Rupiah; jangan gunakan REAL/FLOAT/DOUBLE.
- Berat disimpan dalam satuan integer gram atau representasi presisi yang telah ditetapkan; hindari floating point.
- Timestamp disimpan konsisten dan dikonversi untuk tampilan lokal.
- Ledger keuangan, kredit, poin, dan audit bersifat append-only.
- Saldo merupakan hasil rekonstruksi dari opening balance dan posting efektif; cached balance bukan sumber kebenaran.

## 3. Relasi dan Kepemilikan Domain
- Domain A–H membagi tanggung jawab data dan aturan.
- Domain D adalah pemilik transaksi pembayaran dan `B10.payment_status`.
- Domain C hanya membaca payment status.
- Relasi lintas domain dalam satu database menggunakan FK sesuai spesifikasi; relasi antar database hanya menggunakan identifier/contract, bukan FK.
- Supplier payment source D20 ditunda sampai F6; kolom reserved pada D7 harus tetap NULL sampai migrasi yang mengaktifkannya. Jangan membuat placeholder D20.

## 4. Ledger dan Koreksi
- Jangan mengubah saldo langsung.
- Posting yang sah dicatat sebagai transaksi ledger.
- Koreksi dilakukan melalui reversal/adjustment dengan alasan, aktor, waktu, dan audit.
- D3 administrative void bukan refund aktual.
- Refund mengurangi nilai pembayaran efektif hanya setelah status refund PAID.
- D7/D8 menyimpan riwayat; posting D8 terkait payment yang sudah REVERSED dikecualikan dari saldo efektif sesuai spesifikasi Domain D.
- Opening balance merupakan seed immutable; koreksi dilakukan melalui adjustment, bukan posting opening balance kedua.

## 5. Idempotensi dan Atomisitas
- Operasi pembayaran/settlement yang dapat diulang harus menyimpan idempotency key dan payload hash SHA-256 lowercase 64 karakter.
- Kunci sama dan hash sama: replay aman.
- Kunci sama dan hash berbeda: konflik, ditolak.
- Posting payment, allocation, ledger, dan pembaruan status terkait harus atomik.
- Constraint database menjadi lapisan perlindungan terakhir, bukan hanya validasi UI.

## 6. Room Migration Baseline
Urutan yang disepakati:
- Room v11 aktif.
- v11 → v12: skema Domain D (tanpa D20) dan seed satu CASH_MAIN account serta metode CASH per business.
- v12 → v13: Domain G1/G2.
- v13 → v14: G4/G5/G6/G14, perluasan allowlist G3 sesuai DEC-157, dan seed template default ORDER_RECEIPT/PAYMENT_RECEIPT.
- Jangan mengubah migrasi v1–v11, jangan melakukan destructive migration, dan jangan menggabungkan migrasi C16 dengan Domain D.
- D20 dan supplier payment FK baru diaktifkan pada fase F6 melalui migrasi tersendiri.

## 7. Receipt Snapshot
- ORDER_RECEIPT dan PAYMENT_RECEIPT adalah jenis dokumen berbeda.
- G6 hanya menerima dua jenis tersebut pada M5-A.
- Order receipt bukan bukti pembayaran.
- Payment receipt hanya untuk D3 CONFIRMED.
- G6 menyimpan immutable JSON snapshot, snapshot schema version, source ID, dan template version; G14 file attachment bersifat opsional.
- G4/G5/G6/G14 harus dibuat dengan urutan dependency yang benar; G14 tersedia sebelum G6 merujuknya.
- Perubahan template tidak mengubah dokumen historis; reprint menggunakan snapshot yang sama.

## 8. Seed Minimum
- v11→v12: satu akun CASH_MAIN bertipe CASH, opening_balance=0, default, ACTIVE dan satu payment method CASH yang menunjuk akun itu untuk setiap business.
- Onboarding business baru membuat seed yang sama secara atomik.
- v13→v14: template G4/G5 versi 1 untuk ORDER_RECEIPT dan PAYMENT_RECEIPT bagi setiap business. Seed konfigurasi bukan transaksi palsu.

## 9. Spesifikasi Rinci yang Mengikat
- `MASTER_TABLE_INVENTORY.md`
- `ERD_INDUK_FINAL.md`
- `DATA_DICTIONARY_FINAL.md`
- `DATABASE_PHYSICAL_SPECIFICATION.md`
- `DOMAIN_D_PHYSICAL_DATABASE_SPECIFICATION.md`
- `DOMAIN_G_PHYSICAL_DATABASE_SPECIFICATION.md`
- `LOCAL_DATABASE_MIGRATION_PLAN_V5_V10.md`
- `LOCAL_DATABASE_CONSTRAINT_TEST_MATRIX_A_B_C_D.md`
- `CROSS_DOMAIN_PHYSICAL_SPEC_A-H_AUDIT.md`
- `TECHNICAL_FINALIZATION_DECISIONS_A-H.md`

## 10. Status
Dokumentasi fisik telah direkonsiliasi, tetapi belum membuktikan implementasi Room, migrasi, constraint, query plan, concurrency, atau integritas restore. Semua harus diuji pada database nyata dan perangkat sasaran.
