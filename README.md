# Zamira Wash — Laundry Management Android

Aplikasi manajemen operasional laundry Android dengan pendekatan offline-first.

## Status proyek

Repository berisi implementasi Android awal (termasuk fondasi onboarding/setup) sekaligus dokumen produk, aturan bisnis, arsitektur, ERD, dan spesifikasi database. Implementasi berjalan bertahap mengikuti roadmap M0–M6; rancangan seluruh roadmap bukan berarti semua fitur masuk MVP.

**Status implementasi:** M3-B0 sampai M3-B7 telah selesai pada sisi implementasi dan automated CI. M3-B8 (uji penerimaan fisik pada Lenovo Idea Tab TB336FU) masih PENDING; karena itu M3 belum dinyatakan lulus penerimaan/release dan aktivasi produksi tetap diblokir.

## Prinsip produk dan teknis

- MVP dibangun bertahap dan diuji pada perangkat Android fisik.
- Operasional inti harus tetap dapat berjalan saat offline.
- Data transaksi dan histori harus dapat ditelusuri.
- Perubahan uang, kredit, poin, dan stok menggunakan transaksi/ledger; saldo tidak diedit langsung.
- Perubahan master tidak mengubah snapshot transaksi historis.
- Fitur lanjutan tidak boleh menghambat penyelesaian MVP.
- Keputusan OPEN/DEFERRED tidak boleh diasumsikan final.

## Dokumen utama

### Produk dan pelaksanaan
- [Product Specification](docs/PRODUCT_SPECIFICATION.md)
- [Project Baseline](docs/PROJECT_BASELINE.md)
- [Implementation Roadmap M0–M6](docs/IMPLEMENTATION_ROADMAP.md)
- [MVP Scope & Acceptance Criteria](docs/MVP_SCOPE_AND_ACCEPTANCE.md)
- [Functional Specification A–H](docs/FUNCTIONAL_SPECIFICATION_A-H.md)

### M1-08 dan M3 — kontrak implementasi

- [M1-08 G3 Document Number Sequence Contract](docs/M1_08_DOCUMENT_NUMBER_SEQUENCE_CONTRACT.md) — nomor order, counter, periode, timezone, atomicity, retry dan acceptance.
- [M3 Business Rules & Functional Specification](docs/M3_BUSINESS_RULES_FUNCTIONAL_SPECIFICATION.md)
- [M3 Physical Database Specification](docs/M3_PHYSICAL_DATABASE_SPECIFICATION.md)
- [M3 Data Dictionary — Orders](docs/M3_DATA_DICTIONARY_ORDERS.md)
- [M3 Transaction Calculation Contract](docs/M3_TRANSACTION_CALCULATION_CONTRACT.md)
- [M3 Test Strategy & Acceptance Matrix](docs/M3_TEST_STRATEGY_ACCEPTANCE_MATRIX.md)
- [M3 Migration & Compatibility Plan](docs/M3_MIGRATION_COMPATIBILITY_PLAN.md)
- [M4 Business Rules & Functional Specification (DOC-038)](docs/M4_BUSINESS_RULES_FUNCTIONAL_SPECIFICATION.md)
- [M4 Data Dictionary Finalization (DOC-039)](docs/M4_DATA_DICTIONARY_FINALIZATION.md)
- [M4 Physical Database Finalization (DOC-040)](docs/M4_PHYSICAL_DATABASE_FINALIZATION.md)
- [M4 Migration & Compatibility Plan (DOC-041)](docs/M4_MIGRATION_COMPATIBILITY_PLAN.md)
- [M4 Test Strategy & Acceptance Matrix (DOC-042)](docs/M4_TEST_STRATEGY_ACCEPTANCE_MATRIX.md)

### Database dan arsitektur
- [Database Inventory](docs/DATABASE_INVENTORY.md)
- [ERD Induk](docs/ERD_INDUK_FINAL.md)
- [Database Physical Specification](docs/DATABASE_PHYSICAL_SPECIFICATION.md)
- [Data Dictionary](docs/DATA_DICTIONARY_FINAL.md)
- [System Architecture](docs/SYSTEM_ARCHITECTURE.md)
- [Business Rules](docs/BUSINESS_RULES.md)

### Operasi, keamanan, dan kualitas
- [API & Synchronization Contract](docs/API_SYNC_CONTRACT.md)
- [Security, Privacy & Backup](docs/SECURITY_PRIVACY_BACKUP.md)
- [UI/UX Specification](docs/UI_UX_SPECIFICATION.md)
- [Test Strategy & Acceptance Matrix](docs/TEST_STRATEGY_ACCEPTANCE_MATRIX.md)

### Governance
- [Decision Register](docs/DECISION_REGISTER.md)
- [Change Log](docs/CHANGE_LOG.md)
- [Open Issues & Risk Register](docs/OPEN_ISSUES_RISK_REGISTER.md)
- [Master Table Inventory](docs/MASTER_TABLE_INVENTORY.md) — sumber kanonis identitas/ownership; baseline aktif 178 identitas fisik (146 LOCAL + 32 SERVER), 177 nama berbeda. Verifikasi DDL dan detail fisik tetap terpisah.
- [Verification Matrix & Plan](docs/VERIFICATION_MATRIX_AND_PLAN.md) — urutan dan kriteria verifikasi dokumen.
- [Indeks pemulihan dokumen dari transkrip](docs/arsip-chat-lama/README.md)

## Status database

ERD, inventory, Data Dictionary, dan DDL adalah artefak berbeda. DDL historis Domain A/B masih merupakan bahan pemulihan, bukan migration final. Baseline identitas tabel telah direkonsiliasi pada tingkat spesifikasi: 178 identitas fisik (146 LOCAL + 32 SERVER), 177 nama berbeda. Ini tidak berarti seluruh tabel telah diimplementasikan atau DDL/constraint/migration telah TECH-VERIFIED. Seluruh tabel lokal tetap harus diverifikasi terhadap Room aktual; desain server harus tetap terpisah. Migration hanya dibuat setelah kontrak fisik slice terkait, relasi, constraints, indexes, source of truth, dan aturan bisnis tervalidasi.

## Teknologi

Kotlin, Jetpack Compose, Material 3, Room/SQLite, MVVM. Backend pusat adalah komponen terpisah dan dibangun sesuai milestone. Pilihan teknis yang belum disetujui tetap ditandai terbuka.

## Aturan perubahan

Jangan menghapus atau mengubah perilaku historis tanpa migration dan aturan kompatibilitas yang jelas. Perubahan keputusan produk/arsitektur harus dicatat di Decision Register dan Change Log. Build/test/CI hanya dinyatakan lulus jika bukti aktual tersedia.

- [Screen Inventory & Wireflow (DOC-017)](docs/SCREEN_INVENTORY_AND_WIREFLOW.md) — inventaris layar SCR-001 dst., wireflow WF-01 dst., state layar, responsif, dan kriteria UI/UX.
- [Non-Functional Requirements (DOC-016)](docs/NON_FUNCTIONAL_REQUIREMENTS.md) — persyaratan kualitas lintas milestone dan status baseline/TBD.


- [Audit Spesifikasi Fisik Database per Domain — Tahap 5 (DOC-018)](docs/DATABASE_PHYSICAL_AUDIT_STAGE5.md) — status per domain, gap fisik, urutan TECH-VERIFY, dan exit criteria per slice.

- [Audit Akhir Dokumentasi — Tahap 6 (DOC-019)](docs/FINAL_DOCUMENTATION_AUDIT_STAGE6.md) — hasil audit akhir, registry ID kanonis, dan gap yang masih terbuka.
- [Penetapan Slice M1-02 — Tahap 2 (DOC-020)](docs/M1_02_SLICE_SELECTION_STAGE2.md) — target slice dan batas scope yang diturunkan dari DEC-090.
- [Audit Dependensi Database M1-02 — Tahap 3 (DOC-021)](docs/M1_02_DATABASE_DEPENDENCY_AUDIT_STAGE3.md) — peta tabel/source, migration, temuan, dan blocker sebelum TECH-VERIFY.
- [Penutupan Keputusan M1-02 — Tahap 4 (DOC-022)](docs/M1_02_DECISION_CLOSURE_STAGE4.md) — keputusan edit pegawai, reset PIN, dependency sesi/perangkat, audit event, constraint, dan tindak lanjut TECH-VERIFY.
- [TECH-VERIFY Database M1-02 — Tahap 5 (DOC-023)](docs/M1_02_TECH_VERIFY_STAGE5.md) — bukti source Room, relasi tenant, schema export v5, audit_logs, constraint, transaksi, dan test wajib.

## M4 implementation documents

- [M4 Business Rules & Functional Specification (DOC-048)](docs/M4_BUSINESS_RULES_FUNCTIONAL_SPECIFICATION.md)
- [M4 Data Dictionary Finalization (DOC-049)](docs/M4_DATA_DICTIONARY_FINALIZATION.md)
- [M4 Physical Database Finalization (DOC-050)](docs/M4_PHYSICAL_DATABASE_FINALIZATION.md)
- [M4 Migration & Compatibility Plan (DOC-051)](docs/M4_MIGRATION_COMPATIBILITY_PLAN.md)
- [M4 Test Strategy & Acceptance Matrix (DOC-052)](docs/M4_TEST_STRATEGY_ACCEPTANCE_MATRIX.md)
