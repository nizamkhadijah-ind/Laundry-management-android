# Indeks arsip fragmen SQL dari transkrip

## Hasil ekstraksi

Dari 36 percakapan Laundry, ditemukan 76 blok kode berlabel SQL/SQLite/PostgreSQL yang mengandung statement, constraint, atau istilah SQL. Setelah memilah blok yang memuat konstruksi SQL, teridentifikasi 68 blok. Sebagian blok yang berlabel SQL ternyata berisi uraian atau tabel Markdown, sehingga tidak boleh diperlakukan sebagai SQL executable.

## Arsip yang sudah dipindahkan ke repository

- [Fragmen SQL transkrip 01](fragmen-sql-transkrip-01.md): blok sumber awal 1–10 (campuran DDL/constraint dan fragmen kode berlabel SQL).

## Arsip DDL historis per domain

- [Kandidat DDL Domain A](domain-a-chat32-candidate-historical.sql) — kandidat historis, bukan migration.
- [Blueprint SQL Domain B](domain-b-chat26-blueprint-historical.sql) — hanya blok CREATE TABLE yang tersedia; bukan keseluruhan 15 tabel.

## Catatan kelengkapan

**Backup fragmen SQL belum lengkap.** File ini adalah indeks status, bukan salinan 76/68 blok secara keseluruhan. Jangan menganggap semua blok SQL telah diarsipkan hanya berdasarkan angka hasil ekstraksi. Fragmen yang belum dipindahkan harus tetap dianggap belum dibackup. Isi blok berulang dipertahankan dalam hitungan sumber agar jejak revisi tidak hilang.

## Batas penggunaan

- Tidak satu pun file arsip historis ini otomatis menjadi DDL final.
- Jangan jalankan sebagai migration.
- Periksa tipe data, nullability, PK/FK komposit, tenant isolation, CHECK, UNIQUE, index, ON DELETE, idempotensi, dan kompatibilitas SQLite/Room atau PostgreSQL sebelum implementasi.
- Untuk DDL final gunakan daftar kanonis yang sudah direkonsiliasi, bukan sekadar menggabungkan fragmen historis.