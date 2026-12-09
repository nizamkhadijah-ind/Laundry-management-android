# Indeks arsip fragmen SQL dari transkrip

## Hasil ekstraksi final

Dari 36 percakapan Laundry, ditemukan **77 blok kode berlabel `sql`**. Sebanyak **76 blok** memuat statement, constraint, atau fragmen SQL dan seluruhnya disimpan dalam tiga berkas arsip berurutan. Satu blok lainnya berisi perintah validasi SQLite `PRAGMA integrity_check` dan `PRAGMA foreign_key_check`; blok diagnostik tersebut tidak dihitung sebagai fragmen DDL. Urutan kronologis dipertahankan dan pengulangan tidak dihapus.

## Arsip lengkap

- [Blok 01–25](fragmen-sql-transkrip-01.md)
- [Blok 26–50](fragmen-sql-transkrip-02.md)
- [Blok 51–76](fragmen-sql-transkrip-03.md)

## DDL historis per domain

- [Kandidat DDL Domain A](domain-a-chat32-candidate-historical.sql) — kandidat historis, bukan migration.
- [Blueprint SQL Domain B](domain-b-chat26-blueprint-historical.sql) — hanya empat CREATE TABLE historis dan beberapa fragmen relasi; bukan keseluruhan 15 tabel.

## Batas penggunaan

- Arsip berisi blok kode sebagaimana ditemukan pada pesan, termasuk fragmen constraint yang tidak dapat dijalankan sendiri.
- Beberapa blok adalah revisi/pengulangan. Pengulangan sengaja dipertahankan sebagai jejak diskusi.
- Tidak satu pun arsip historis otomatis menjadi DDL final atau migration.
- Periksa tipe data, nullability, PK/FK komposit, tenant isolation, CHECK, UNIQUE, index, ON DELETE, idempotensi, serta kompatibilitas SQLite/Room atau PostgreSQL sebelum implementasi.
- DDL final harus diturunkan dari inventaris kanonis yang sudah direkonsiliasi, bukan dengan menggabungkan semua fragmen historis.