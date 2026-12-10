# Rekonstruksi DDL SQLite — Domain A/B/C/D/G

**Status: RECONSTRUCTED BASELINE / NOT TECH-VERIFIED.**

Lima file SQL di folder ini direkonstruksi pada 11 Desember 2026 dari:
- `docs/DATA_DICTIONARY_FINAL.md`
- `docs/DOMAIN_A_PHYSICAL_DATABASE_SPECIFICATION.md`
- `docs/DOMAIN_B_PHYSICAL_DATABASE_SPECIFICATION.md`
- `docs/DOMAIN_C_PHYSICAL_DATABASE_SPECIFICATION.md`
- `docs/DOMAIN_D_PHYSICAL_DATABASE_SPECIFICATION.md`
- `docs/DOMAIN_G_PHYSICAL_DATABASE_SPECIFICATION.md`
- keputusan DEC-116 sampai DEC-122 yang tercatat pada dokumen implementasi.

File:
- `domain_a_schema_reconstruction.sql` — 8 tabel
- `domain_b_schema_reconstruction.sql` — 15 tabel
- `domain_c_schema_reconstruction.sql` — 15 tabel
- `domain_d_schema_reconstruction.sql` — 25 tabel (D20 ditunda; D19A termasuk)
- `domain_g_schema_reconstruction.sql` — 23 tabel (G18/G19 ditunda)

Total identitas target: **86 tabel**.

## Penting: batas rekonstruksi

Ini **bukan salinan identik** dari DDL sementara yang pernah menghasilkan angka 86 tabel/141 indeks/181 trigger. File sumber asli tidak ditemukan pada repository, arsip percakapan, maupun runtime kerja yang tersedia. DDL ini adalah rekonstruksi awal dari dokumen kanonis.

Versi saat ini hanya mengembalikan definisi kolom dasar dan sebagian CHECK/UNIQUE yang dapat diturunkan secara eksplisit. Ia belum mengimplementasikan seluruh:
- composite/tenant-aware foreign keys;
- seluruh CHECK, partial UNIQUE indexes, dan ordinary indexes;
- trigger invariant dan append-only;
- source/type/cardinality checks untuk ledger D7/D8 dan pasangan transfer;
- validasi aggregate lintas-row, saldo, alokasi, serta transaksi atomik;
- seluruh ketentuan snapshot, backup, dan restore.

Karena itu **jangan gunakan file ini untuk migration Room, produksi, atau schema freeze**. Jangan menganggap `PRAGMA foreign_key_check` kosong sebagai bukti integritas relasi; FK yang belum didefinisikan tidak dapat diuji.

## Urutan kerja berikutnya

1. Jalankan validator sintaks dan jumlah tabel pada SQLite.
2. Rekonsiliasi setiap kolom terhadap Data Dictionary dan domain specification.
3. Tambahkan seluruh FK tenant-aware, CHECK, UNIQUE/partial indexes, dan triggers dari kontrak domain.
4. Buat behavioral test yang menolak skenario negatif dan menguji transaksi/rollback.
5. Baru setelah itu bandingkan hasilnya dengan target historis 141 index/181 trigger. Angka tersebut bukan acceptance target otomatis bila audit menemukan indeks/trigger berlebih atau kurang.
6. Pulihkan Room schema export v5.json yang otoritatif sebelum merancang migration v5→v6.

Tidak ada klaim bahwa Room Entity/DAO, migration v5→v10, build Android, atau pengujian perangkat telah lulus.
