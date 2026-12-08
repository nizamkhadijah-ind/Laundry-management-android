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

## Dokumentasi

- [Baseline proyek dan keputusan produk](docs/PROJECT_BASELINE.md)

## Teknologi sasaran

Kotlin, Jetpack Compose, Material 3, Room/SQLite, MVVM, dan WorkManager. Pilihan teknis yang belum diputuskan akan ditandai sebagai terbuka dalam dokumentasi.

## Kontribusi dan perubahan

Perubahan spesifikasi, database, dan implementasi harus mengikuti keputusan produk yang telah disepakati. Jangan menghapus atau mengubah perilaku historis tanpa migrasi dan aturan kompatibilitas yang jelas.
