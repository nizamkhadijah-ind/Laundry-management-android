# Status Pemulihan Dokumen dan Pembahasan

Tanggal pembaruan: 2026-12-10  
Sumber: ekspor transkrip ChatGPT yang diunggah pengguna, dokumen aktif repository, dan audit arsip DDL.  
Branch: main.

## Arti status
- **TERKONSOLIDASI:** dokumen aktif tersedia dan materi utama sudah dipetakan.
- **DIPULIHKAN — DETAIL TERBUKA:** pesan sumber yang dapat ditelusuri telah diekstrak/disusun; detail tertentu sengaja tetap OPEN/DEFERRED.
- **PERLU VALIDASI TEKNIS:** isi harus dicocokkan dengan Room/DDL/kode/test sebelum implementasi.
Status ini bukan klaim seluruh dokumen siap produksi.

## Daftar 15 dokumen induk

| ID | Dokumen | Dokumen aktif | Status |
|---|---|---|---|
| DOC-001 | Product Vision & Business Model | PRODUCT_SPECIFICATION.md, PROJECT_BASELINE.md | TERKONSOLIDASI |
| DOC-002 | Product Feature Map & Roadmap | IMPLEMENTATION_ROADMAP.md, PRODUCT_SPECIFICATION.md | TERKONSOLIDASI |
| DOC-003 | MVP Scope & Acceptance Criteria | MVP_SCOPE_AND_ACCEPTANCE.md | DIPULIHKAN — acceptance per fitur dilengkapi saat milestone |
| DOC-004 | Functional Specification A–H | FUNCTIONAL_SPECIFICATION_A-H.md | DIPULIHKAN — layar/permission rinci menyusul |
| DOC-005 | Database Architecture & ERD | DATABASE_ERD.md, ERD_INDUK_FINAL.md, DATABASE_PHYSICAL_SPECIFICATION.md | TERKONSOLIDASI — PERLU VALIDASI TEKNIS |
| DOC-006 | Data Dictionary A–H | DATA_DICTIONARY_FINAL.md, DATA_DICTIONARY_GROUP_A.md | TERKONSOLIDASI — PERLU REKONSILIASI |
| DOC-007 | Technical Architecture | SYSTEM_ARCHITECTURE.md, PROJECT_BASELINE.md | TERKONSOLIDASI |
| DOC-008 | API & Synchronization Contract | API_SYNC_CONTRACT.md | DIPULIHKAN — endpoint/payload belum final |
| DOC-009 | Business Rules Catalog | BUSINESS_RULES.md | TERKONSOLIDASI — validasi per domain berlanjut |
| DOC-010 | Security, Privacy & Backup | SECURITY_PRIVACY_BACKUP.md | DIPULIHKAN — parameter/policy terbuka |
| DOC-011 | UI/UX Navigation & Interaction | UI_UX_SPECIFICATION.md | DIPULIHKAN — wireflow rinci per milestone |
| DOC-012 | Test Strategy & Acceptance Matrix | TEST_STRATEGY_ACCEPTANCE_MATRIX.md | DIPULIHKAN — test case aktual per milestone |
| DOC-013 | Decision Register | DECISION_REGISTER.md | DIPULIHKAN — klasifikasi approval perlu dipelihara |
| DOC-014 | Change Log | CHANGE_LOG.md | DIPULIHKAN — tanggal/revisi tertentu perlu verifikasi |
| DOC-015 | Open Issues & Risk Register | OPEN_ISSUES_RISK_REGISTER.md | DIPULIHKAN — owner/target diisi saat isu dijadwalkan |

## DDL dan database

### Domain A
Kandidat DDL dari percakapan (32) sudah diarsipkan sebagai draft historis. Kandidat tersebut bukan schema Room final. Room aktual yang pernah diperiksa menggunakan INTEGER/Long timestamps dan memiliki implementasi PIN yang tidak identik dengan DDL historis. Rekonsiliasi harus dilakukan sebelum migration.

### Domain B
Audit menginventarisasi 15 tabel. Empat blok CREATE TABLE historis ditemukan/direkonstruksi; definisi lain hanya blueprint kolom/relasi. Ada konflik ERD vs Data Dictionary pada customer notes/preferences/follow-ups/consents/services/additional fees. SQL historis bukan DDL final.

### Domain C–H
Materi sumber kini telah dipulihkan menjadi enam arsip terpisah:
- C: produksi, QC, handover, insiden, penyimpanan, rework.
- D: akun keuangan, pembayaran dan alokasi, transaksi/ledger, pengeluaran, piutang/deposit/kredit/transfer.
- E: membership, poin/loyalitas, mitra parfum, kredit, reward, promosi.
- F: inventaris, pergerakan stok, penggunaan, supplier, pembelian/penerimaan, stocktake, aset.
- G: pengaturan, nomor dokumen, template/snapshot nota, reminder, notifikasi, lampiran, backup/restore/ekspor.
- H: database lokal Android dan server PostgreSQL untuk registrasi, bisnis pusat, paket, lisensi, perangkat, admin, approval, sinkronisasi, dan pengumuman.

Setiap arsip memuat dua pesan sumber transkrip: spesifikasi fisik domain (tahap 20.11.9.20–25) dan blueprint DDL (tahap 20.11.7.4–9). **Ini pemulihan isi pembahasan/blueprint, bukan enam file SQL siap eksekusi.** Banyak definisi berupa daftar kolom, relasi, aturan constraint, dan potongan DDL; bukan CREATE TABLE lengkap untuk seluruh tabel.

## Pekerjaan teknis yang masih perlu
1. Rekonsiliasi jumlah tabel dan batas lokal/server. Konflik terperinci sudah dicatat di [Audit Konflik Inventaris 171/172](AUDIT_KONFLIK_INVENTARIS_171_172.md); temuan mencakup tiga tabel pengaturan yang muncul pada A dan G serta perbedaan 8 vs 6 tabel lokal Domain H.
2. Cocokkan setiap tabel terhadap ERD, Data Dictionary, Physical Specification, dan Business Rules.
3. Audit PK/FK/composite FK/unique/index/CHECK/default/nullability/delete policy serta relasi polimorfik.
4. Cocokkan tabel lokal dengan entity/DAO/schema Room aktual; desain server tetap terpisah.
5. Selesaikan konflik terbuka pada settlement/alokasi pembayaran, ledger, konversi satuan/stok, referensi polimorfik, dan migrasi.
6. Buat migration hanya setelah kontrak tabel disetujui; uji fresh install, upgrade, rollback/restore, dan integritas data.
7. Turunkan test case aktual dari DOC-012 dan tutup risiko P1 sebelum milestone terkait.

Ekstraksi 78 blok SQL literal telah dilakukan dan disimpan pada [arsip SQL transkrip](sql/seluruh-fragmen-sql-literal-dari-transkrip.md). Blok berulang dan fragmen constraint sengaja dipertahankan. Arsip ini bukan migration tunggal.

## Batas klaim
Pemulihan dokumen bukan audit teknis penuh. DDL arsip bukan migration. Test case yang didaftarkan bukan bukti telah dijalankan. Build/CI hanya dinyatakan lulus dengan hasil workflow aktual. Dokumen yang belum final tidak boleh menghambat fitur yang dependensinya sudah jelas, tetapi konflik yang menyentuh integritas data wajib ditutup sebelum implementasi terkait.
