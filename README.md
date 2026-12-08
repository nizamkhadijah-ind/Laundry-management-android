# Laundry Management Android

Aplikasi manajemen operasional laundry berbasis Android dengan pendekatan offline-first.

## Status proyek

**Tahap: dokumentasi produk, aturan bisnis, ERD, dan konsolidasi spesifikasi database.** Repository ini belum berisi aplikasi Android maupun DDL database final. Implementasi mengikuti roadmap M0–M6; seluruh rancangan produk tidak berarti semua fitur dibangun dalam MVP.

## Prinsip produk dan teknis

- MVP dibangun bertahap dan diuji pada perangkat Android fisik.
- Operasional inti harus tetap dapat berjalan saat offline.
- Data transaksi dan histori harus dapat ditelusuri.
- Perubahan yang berdampak pada uang, kredit, poin, atau stok harus melalui transaksi/ledger; saldo tidak boleh diedit langsung.
- Dokumen dan file lampiran disimpan terpisah dari database relasional.
- Fitur lanjutan tidak boleh menghambat penyelesaian MVP.
- Dokumen ini adalah sumber acuan; keputusan yang belum final harus tetap ditandai terbuka, bukan ditebak.

## Dokumentasi induk

### Produk dan bisnis
- [Spesifikasi produk](docs/PRODUCT_SPECIFICATION.md)
- [Aturan bisnis dan invariants transaksi](docs/BUSINESS_RULES.md)
- [Baseline proyek dan keputusan produk](docs/PROJECT_BASELINE.md)

### Database
- [Inventaris 171 tabel Domain A–H](docs/DATABASE_INVENTORY.md)
- [ERD Induk Domain A–H](docs/DATABASE_ERD.md)
- [Standar spesifikasi fisik database](docs/DATABASE_PHYSICAL_SPECIFICATION.md)

### Arsitektur dan pelaksanaan
- [Arsitektur sistem](docs/SYSTEM_ARCHITECTURE.md)
- [Roadmap implementasi M0–M6](docs/IMPLEMENTATION_ROADMAP.md)

## Status kelengkapan database

ERD dan inventaris bukan DDL final. Spesifikasi fisik global dan invariants telah didokumentasikan, tetapi data dictionary per kolom untuk seluruh 171 tabel, DDL lokal/server, serta migration executable belum lengkap dan belum boleh dianggap siap implementasi. Setiap tabel harus direkonsiliasi dengan ERD, tenant isolation, constraints, indexes, source-of-truth, dan aturan bisnis sebelum dibuat di Room atau server.

## Teknologi sasaran

Kotlin, Jetpack Compose, Material 3, Room/SQLite, MVVM, dan WorkManager. Backend pusat merupakan komponen terpisah yang dibangun sesuai milestone. Pilihan teknis yang belum diputuskan ditandai terbuka dalam dokumentasi.

## Kontribusi dan perubahan

Perubahan spesifikasi, database, dan implementasi harus mengikuti keputusan produk yang telah disepakati. Jangan menghapus atau mengubah perilaku historis tanpa migrasi dan aturan kompatibilitas yang jelas. Perubahan pada keputusan yang telah disepakati harus dicatat sebagai revisi eksplisit.
