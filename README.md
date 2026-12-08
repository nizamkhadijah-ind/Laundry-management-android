# Laundry Management Android

Aplikasi manajemen operasional laundry berbasis Android dengan pendekatan offline-first.

## Status proyek

**Tahap: dokumentasi dasar dan konsolidasi spesifikasi.** Repository ini belum berisi aplikasi Android maupun skema database final.

## Prinsip produk dan teknis

- MVP dibangun bertahap dan diuji pada perangkat Android fisik.
- Operasional inti harus tetap dapat berjalan saat offline.
- Data transaksi dan histori harus dapat ditelusuri.
- Perubahan yang berdampak pada uang, kredit, atau poin harus melalui transaksi/ledger; saldo tidak boleh diedit langsung.
- Dokumen dan file lampiran disimpan terpisah dari database relasional.
- Fitur lanjutan tidak boleh menghambat penyelesaian MVP.

## Dokumentasi induk

- [Baseline proyek dan keputusan produk](docs/PROJECT_BASELINE.md)
- [Inventaris 171 tabel Domain A–H](docs/DATABASE_INVENTORY.md)
- [ERD Induk Domain A–H](docs/DATABASE_ERD.md)
- [Arsitektur sistem](docs/SYSTEM_ARCHITECTURE.md)
- [Roadmap implementasi M0–M6](docs/IMPLEMENTATION_ROADMAP.md)

**Catatan database:** ERD adalah peta relasi konseptual. ERD dan inventaris bukan DDL final. Sebelum implementasi database, seluruh definisi kolom, PK/FK, constraint, indeks, dan migration harus direkonsiliasi dalam spesifikasi fisik.

## Teknologi sasaran

Kotlin, Jetpack Compose, Material 3, Room/SQLite, MVVM, dan WorkManager. Pilihan teknis yang belum diputuskan akan ditandai sebagai terbuka dalam dokumentasi.

## Kontribusi dan perubahan

Perubahan spesifikasi, database, dan implementasi harus mengikuti keputusan produk yang telah disepakati. Jangan menghapus atau mengubah perilaku historis tanpa migrasi dan aturan kompatibilitas yang jelas.
