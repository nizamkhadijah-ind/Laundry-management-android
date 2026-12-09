# Arsip dan Indeks Pemulihan Dokumen Laundry

Folder ini menyimpan hasil ekstraksi materi dari ekspor transkrip. Dokumen konsolidasi aktif berada di folder `docs/` utama. Arsip di bawah mempertahankan isi pesan sumber yang relevan; arsip bukan salinan ekspor percakapan lengkap.

## Peta sumber\n\n- [Peta sumber 36 percakapan](PETA_SUMBER_TRANSKRIP.md) — indeks judul, waktu, heading/topik, dan lokasi konsolidasi. Kata “Lanjut” tidak otomatis dianggap persetujuan atas seluruh rekomendasi sebelumnya.\n\n## 15 dokumen induk

| ID | Dokumen aktif | Status |
|---|---|---|
| DOC-001 | [Product Specification](../PRODUCT_SPECIFICATION.md), [Project Baseline](../PROJECT_BASELINE.md) | Baseline terkonsolidasi |
| DOC-002 | [Implementation Roadmap](../IMPLEMENTATION_ROADMAP.md) | Baseline terkonsolidasi |
| DOC-003 | [MVP Scope & Acceptance](../MVP_SCOPE_AND_ACCEPTANCE.md) | Dipulihkan; acceptance rinci per fitur menyusul |
| DOC-004 | [Functional Specification A–H](../FUNCTIONAL_SPECIFICATION_A-H.md) | Dipulihkan; detail layar/permission menyusul |
| DOC-005 | [Database ERD](../DATABASE_ERD.md), [ERD Induk](../ERD_INDUK_FINAL.md), [Physical Specification](../DATABASE_PHYSICAL_SPECIFICATION.md) | Dokumen ada; DDL dan Room belum final |
| DOC-006 | [Data Dictionary](../DATA_DICTIONARY_FINAL.md) | Dokumen ada; rekonsiliasi tabel/kolom masih perlu |
| DOC-007 | [System Architecture](../SYSTEM_ARCHITECTURE.md) | Baseline terkonsolidasi |
| DOC-008 | [API & Sync Contract](../API_SYNC_CONTRACT.md) | Dipulihkan; endpoint/payload belum dibekukan |
| DOC-009 | [Business Rules](../BUSINESS_RULES.md) | Baseline terkonsolidasi; validasi per domain berlanjut |
| DOC-010 | [Security, Privacy & Backup](../SECURITY_PRIVACY_BACKUP.md) | Dipulihkan; parameter dan kebijakan tertentu terbuka |
| DOC-011 | [UI/UX Specification](../UI_UX_SPECIFICATION.md) | Dipulihkan; wireflow rinci per milestone |
| DOC-012 | [Test Strategy & Acceptance Matrix](../TEST_STRATEGY_ACCEPTANCE_MATRIX.md) | Dipulihkan; test case aktual per milestone |
| DOC-013 | [Decision Register](../DECISION_REGISTER.md) | Dipulihkan; status approval dibedakan |
| DOC-014 | [Change Log](../CHANGE_LOG.md) | Dipulihkan; beberapa tanggal/revisi perlu verifikasi |
| DOC-015 | [Open Issues & Risk Register](../OPEN_ISSUES_RISK_REGISTER.md) | Dipulihkan; owner/target diisi saat isu dijadwalkan |

## Verifikasi dokumen

- [Verification Matrix & Plan](../VERIFICATION_MATRIX_AND_PLAN.md) — prioritas, temuan awal, kriteria, dan urutan verifikasi DOC-001–DOC-015.

## Arsip pemulihan DDL dan spesifikasi fisik

### Fondasi Domain A–B
- [Peta pemulihan DDL](PEMULIHAN_DDL_DARI_TRANSKRIP.md)
- [76 blok SQL literal dari transkrip](sql/seluruh-fragmen-sql-literal-dari-transkrip.md) — urutan historis dipertahankan; mencakup statement lengkap dan fragmen constraint, bukan satu migration.
- [Audit pemulihan DDL dan konflik](AUDIT_PEMULIHAN_DDL_DAN_KONFLIK.md)
- [Audit konflik inventaris 171/172 tabel](AUDIT_KONFLIK_INVENTARIS_171_172.md)
- [Kandidat DDL Domain A](sql/domain-a-chat32-candidate-historical.sql) — draft historis, bukan migration.
- [Audit Domain B dan DDL](AUDIT_DOMAIN_B_DAN_DDL.md)
- [SQL historis Domain B](sql/domain-b-chat26-blueprint-historical.sql) — hanya empat CREATE TABLE historis, parsial.

### Domain C–H — dokumen rekonstruksi spesifikasi fisik\n\nEnam dokumen C–H adalah rekonstruksi/konsolidasi spesifikasi berdasarkan materi proyek dan jejak transkrip, bukan salinan verbatim atau enam file DDL lengkap. Konflik dan rincian yang belum pasti tetap ditandai di dokumen status/audit.
- [Domain C — Produksi, QC, Serah Terima, Insiden, Penyimpanan, Rework](domain-c-produksi-ddl-dan-spesifikasi.md)
- [Domain D — Keuangan, Pembayaran, Pengeluaran, Piutang, Deposit, Kredit, Transfer](domain-d-keuangan-ddl-dan-spesifikasi.md)
- [Domain E — Membership, Loyalitas, Kredit Mitra Parfum, Reward, Promosi](domain-e-membership-loyalitas-ddl-dan-spesifikasi.md)
- [Domain F — Inventaris, Stok, Pembelian, Pemasok, Stocktake, Aset](domain-f-inventaris-ddl-dan-spesifikasi.md)
- [Domain G — Pengaturan, Nota, Pengingat, Notifikasi, Lampiran, Backup, Restore, Ekspor](domain-g-pengaturan-ddl-dan-spesifikasi.md)
- [Domain H — Registrasi Pusat, Paket, Lisensi, Admin, Approval, Sinkronisasi, Pengumuman](domain-h-server-pusat-ddl-dan-spesifikasi.md)

- [Status dokumen dan pembahasan](STATUS_DOKUMEN_DAN_PEMBAHASAN.md)

## Makna status dan batas teknis

“Dipulihkan” berarti pesan sumber yang relevan telah diekstrak dan disimpan agar tidak hilang. Itu **tidak** berarti semua isi merupakan SQL executable. Khusus Domain C–H, arsip menggabungkan spesifikasi fisik dan blueprint DDL naratif yang ditemukan pada tahap terkait; sebagian besar bukan kumpulan CREATE TABLE lengkap. Status OPEN/DEFERRED harus tetap terlihat. Jangan menjalankan arsip sebagai migration dan jangan menaikkan rekomendasi menjadi keputusan pengguna tanpa persetujuan.


## Master inventaris tabel

Gunakan [Master Table Inventory](../MASTER_TABLE_INVENTORY.md) sebagai daftar kerja gabungan nama tabel unik dari ERD dan Data Dictionary. Statusnya masih OPEN; dokumen ini tidak menggantikan persetujuan pengguna, audit definisi kolom/relasi, atau DDL final.
