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

Dokumen C–H yang ada adalah rekonstruksi/konsolidasi spesifikasi fisik dari materi pembahasan, bukan transkripsi verbatim semua pesan atau enam file SQL siap eksekusi. Banyak definisi berupa daftar kolom, relasi, aturan constraint, dan potongan DDL; bukan CREATE TABLE lengkap untuk seluruh tabel. Statusnya: dokumen backup tersedia, tetapi detailnya tetap perlu dicocokkan ke sumber sebelum menjadi spesifikasi implementasi final.

## Pekerjaan teknis yang masih perlu
1. Rekonsiliasi jumlah tabel dan batas lokal/server. Konflik terperinci sudah dicatat di [Audit Konflik Inventaris 171/172](AUDIT_KONFLIK_INVENTARIS_171_172.md); temuan mencakup tiga tabel pengaturan yang muncul pada A dan G serta perbedaan 8 vs 6 tabel lokal Domain H.
2. Cocokkan setiap tabel terhadap ERD, Data Dictionary, Physical Specification, dan Business Rules.
3. Audit PK/FK/composite FK/unique/index/CHECK/default/nullability/delete policy serta relasi polimorfik.
4. Cocokkan tabel lokal dengan entity/DAO/schema Room aktual; desain server tetap terpisah.
5. Selesaikan konflik terbuka pada settlement/alokasi pembayaran, ledger, konversi satuan/stok, referensi polimorfik, dan migrasi.
6. Buat migration hanya setelah kontrak tabel disetujui; uji fresh install, upgrade, rollback/restore, dan integritas data.
7. Turunkan test case aktual dari DOC-012 dan tutup risiko P1 sebelum milestone terkait.

Ekstraksi final menemukan 76 blok SQL literal dari 36 percakapan. Seluruh blok sudah disimpan dalam tiga file: [indeks](sql/seluruh-fragmen-sql-literal-dari-transkrip.md), [blok 01–25](sql/fragmen-sql-transkrip-01.md), [blok 26–50](sql/fragmen-sql-transkrip-02.md), dan [blok 51–76](sql/fragmen-sql-transkrip-03.md). Blok berulang dan fragmen constraint dipertahankan. Arsip ini bukan migration tunggal.

## Batas klaim
Pemulihan dokumen bukan audit teknis penuh. DDL arsip bukan migration. Test case yang didaftarkan bukan bukti telah dijalankan. Build/CI hanya dinyatakan lulus dengan hasil workflow aktual. Dokumen yang belum final tidak boleh menghambat fitur yang dependensinya sudah jelas, tetapi konflik yang menyentuh integritas data wajib ditutup sebelum implementasi terkait.


## Status backup dokumen — 10 Desember 2026

**Status penyimpanan dokumen hasil pemulihan: SELESAI.** Dokumen DOC-001–DOC-015, arsip Domain A–H, audit, peta sumber 36 percakapan, serta 76 fragmen SQL sudah tersedia di repository pada branch `main`.

**Batas yang tidak boleh disalahartikan:**
- File ZIP ekspor percakapan mentah (25 MB) tetap menjadi file sumber yang diunggah pada percakapan; file ZIP tersebut tidak disalin ke repository.
- Peta sumber adalah indeks, bukan salinan seluruh pesan mentah.
- Domain C–H merupakan rekonstruksi/konsolidasi, bukan pemulihan verbatim setiap pesan.
- Dokumen DOC-003/004/008/010/011/012/013/014/015 tetap berstatus rekonstruksi/konsolidasi dan memiliki rincian terbuka yang disebutkan pada tabel status.
- Rekonsiliasi inventaris 171/172 tabel dan konflik kepemilikan tabel masih terbuka. Ini tidak menghalangi penyimpanan backup, tetapi harus diselesaikan sebelum DDL/migration final.

Jadi, **backup dokumen hasil pemulihan di GitHub sudah selesai; validasi dan finalisasi teknis isi dokumen belum selesai.** Tidak ada CI/workflow yang dijalankan dalam pekerjaan backup ini.


## Pembaruan audit 2026-12-10 — rekonsiliasi inventaris dan arsip SQL

Audit ulang terhadap ZIP transkrip mentah dan dokumen ERD/Data Dictionary menemukan bahwa angka 172 dapat direkonstruksi dari gabungan 172 nama tabel unik pada kedua dokumen, tetapi daftar masing-masing dokumen belum konsisten. Data Dictionary memiliki 169 nama unik; daftar terperinci ERD memiliki 165 nama unik. Tujuh nama hanya ditemukan pada Data Dictionary dan tiga nama hanya ditemukan pada ERD. Rincian lengkap dan daftar nama tercatat pada [Audit Rekonsiliasi Inventaris Database A–H](AUDIT_KONFLIK_INVENTARIS_171_172.md). Status tetap OPEN; belum ada tabel yang ditambah, dihapus, atau dipindahkan.

Pemindaian ulang 36 percakapan menemukan 77 blok kode berlabel `sql`: 76 statement/constraint/fragmen SQL telah diarsipkan, sedangkan satu blok berisi perintah diagnostik SQLite PRAGMA dan tidak dihitung sebagai fragmen DDL. Indeks arsip dan peta pemulihan DDL telah diperjelas.

Batas pekerjaan: hasil ini belum menjadi persetujuan final atas pemilik domain, belum menjadi DDL final, dan tidak boleh digunakan untuk membuat migration. Pemeriksaan Room aktif dan keputusan implementasi tetap dilakukan terpisah.

## Pembaruan 2026-12-10 — Master Table Inventory

Master Table Inventory telah dibuat di `docs/MASTER_TABLE_INVENTORY.md` sebagai daftar kerja berdasarkan identitas fisik `(database, table_name)`. Ekstraksi terkoreksi menghasilkan 173 identitas fisik sementara (141 LOCAL +32 SERVER) dan 172 nama berbeda. ERD rinci memiliki 165 identitas fisik; Data Dictionary memiliki 170 identitas fisik setelah tiga duplikasi A/G pada database lokal digabung. Data Dictionary memuat 181 kemunculan entri bernomor dan 173 ID unik. `partner_program_rules` E12 LOCAL cache dan H34 SERVER authoritative source adalah dua tabel fisik berbeda.

Master memuat satu baris per nama unik, ID/domain DD, kandidat lokasi database, keberadaan di ERD/DD, status kelengkapan definisi, status audit relasi, sumber arsip domain, persetujuan, dan status OPEN. Kolom sumber transkrip spesifik per pesan masih perlu ditautkan; tidak ada persetujuan yang diasumsikan dari pesan assistant atau jawaban “Lanjut”.

Tiga konflik settings A/G, `partner_program_rules` E/H, `central_approval_request_queue` E/H, `supplier_payments` D/F, dan selisih Domain H 8+30 vs 6+32 tetap OPEN. Master ini belum membekukan inventaris final dan tidak boleh digunakan untuk membuat DDL/migration. Tidak ada tabel yang ditambah, dihapus, atau dipindahkan.


## Pembaruan 2026-12-10 — triase verifikasi dokumen

Dibuat `docs/VERIFICATION_MATRIX_AND_PLAN.md` untuk mengurutkan verifikasi DOC-001–DOC-015 dan dokumen pendukung. Prioritas P0: Decision Register, ERD/Physical Specification, Data Dictionary, Master Table Inventory, Business Rules, Functional Specification, dan MVP Scope. Prioritas P1: Product/Baseline, Roadmap, System Architecture, Security/Backup, UI/UX, Test Strategy, Risk Register, dan Change Log. API/Sync Contract serta arsip/indeks diverifikasi sesuai kebutuhan milestone dan provenance sumber.

Temuan awal yang langsung diperbaiki: DEC-059 dan R-DB-03 diperbarui agar tidak lagi menyebut angka ERD sebagai 172; angka hasil ekstraksi adalah ERD rinci 165 nama unik, Data Dictionary 169, dan union sementara 172. Kesalahan format Markdown pada heading Decision Register, baris R-DB-08/R-DB-09, serta heading indeks arsip juga diperbaiki. Perbaikan ini tidak menetapkan pemilik tabel atau mengubah keputusan bisnis.

Catatan penting: roadmap menyatakan M0–M6 belum dimulai, sedangkan README dan repository menunjukkan fondasi Android/onboarding sudah ada. Status milestone harus dicocokkan dengan commit dan bukti implementasi sebelum roadmap dinyatakan akurat. Belum ada workflow/build/test yang dijalankan dalam pekerjaan verifikasi dokumen ini.


## Pembaruan 2026-12-10 — verifikasi sumber keputusan keuangan MVP

Transkrip `Rancang Aplikasi Laundry (7)` tanggal 7 Desember 2026 telah diperiksa untuk rangkaian keputusan keuangan. Keputusan eksplisit pengguna dicatat sebagai DEC-068–DEC-071: metode pembayaran custom dan campuran; pembayaran lintas order/customer dan pihak ketiga; piutang; deposit dan saldo titipan; refund; multi-akun; pengeluaran; transfer; setoran/penarikan; serta koreksi dengan alasan dan audit.

Koreksi sinkronisasi telah diterapkan pada `PRODUCT_SPECIFICATION.md`, `MVP_SCOPE_AND_ACCEPTANCE.md`, `FUNCTIONAL_SPECIFICATION_A-H.md`, `BUSINESS_RULES.md`, `DATA_DICTIONARY_FINAL.md`, `DATABASE_ERD.md`, `DATABASE_PHYSICAL_SPECIFICATION.md`, dan `IMPLEMENTATION_ROADMAP.md`. Tabel D5, D6, D13–D19, dan D21 sekarang diklasifikasikan MVP Inti; D20 pembayaran pemasok tetap MVP Lanjutan karena mengikuti inventory/purchasing.

Verifikasi teknis belum lulus. Gap yang tersisa: grouping satu proses pembayaran campuran, payer terstruktur, transfer saldo titipan/customer credit antar pelanggan, sumber ledger untuk koreksi akun, dan nama kolom yang hilang pada D21 `account_transfers`. Risk Register memuat R-FIN-01/02/03/05. Tidak ada tabel baru yang ditambahkan atau dihapus. Tidak ada build/test/workflow yang dijalankan.


## Pembaruan 2026-12-10 — acceptance dan physical schema Domain D

Matriks pengujian diperluas dengan skenario M5 untuk pembayaran multi-metode/lintas pelanggan, payer pihak ketiga, kelebihan pembayaran, deposit/saldo titipan, piutang, refund, multi-akun, transfer, dan koreksi. Aturan piutang 7/14/30 hari, limit per pelanggan, reminder, dan write-off juga diperinci di Product Specification, MVP Scope, Functional Specification, dan Business Rules.

Audit Data Dictionary Domain D menemukan gap fisik yang harus ditutup sebelum DDL: grouping payment campuran, payer customer reference, transfer saldo titipan/customer credit, account adjustment source, credit limit per customer, serta tiga nama kolom yang hilang pada `account_transfers`. D5/D6/D13–D19 dan D21 ditandai MVP Inti; D20 supplier payments tetap MVP Lanjutan mengikuti inventory/purchasing. Tidak ada tabel baru ditambahkan.


## Pembaruan 2026-12-10 — koreksi identitas fisik inventaris

Audit ulang memakai kunci `(database, table_name)` menemukan bahwa 172 adalah jumlah nama berbeda, bukan jumlah tabel fisik. `partner_program_rules` memiliki dua identitas fisik yang sah: E12 cache LOCAL dan H34 authoritative SERVER. Hasil sementara: ERD 165 identitas fisik; Data Dictionary 170 identitas fisik setelah tiga duplikasi A/G digabung; union 173 identitas fisik (141 LOCAL +32 SERVER) dengan 172 nama berbeda. Master Table Inventory diperbarui menjadi 173 baris.

Tiga tabel pengaturan A/G tetap konflik karena berada pada database lokal yang sama. `central_approval_request_queue` E/H dan `supplier_payments` D/F tetap konflik. Cache lokal `partner_program_rules` belum tercantum di ERD. Semua ini masih OPEN; tidak ada perubahan schema fisik atau migration.


## Pembaruan 2026-12-10 — koreksi klasifikasi CRM sederhana

`customer_notes` (B2), `customer_preferences` (B3), dan `customer_follow_ups` (B4) diselaraskan menjadi MVP Inti sesuai keputusan CRM sederhana yang sudah disetujui. Arsip audit Domain B dan Data Dictionary diperbarui; matriks test menambahkan validasi tenant, preferensi tidak otomatis diterapkan ke order baru, dan reminder follow-up tanpa duplikasi. `customer_consents` serta work group tidak otomatis berubah klasifikasinya.


## Pembaruan 2026-12-10 — verifikasi Data Dictionary Domain A

Perbandingan A1–A10 antara `DATA_DICTIONARY_GROUP_A.md` dan bagian A pada `DATA_DICTIONARY_FINAL.md` menunjukkan nama kolom dan tipe data sama untuk seluruh 10 tabel. Pemeriksaan aturan/constraint yang tercantum juga cocok; perbedaan yang ditemukan hanya format Markdown. `DATA_DICTIONARY_GROUP_A.md` diberi status mirror, sedangkan `DATA_DICTIONARY_FINAL.md` menjadi satu-satunya acuan kanonis untuk Domain A agar tidak terjadi drift.


## Pembaruan 2026-12-10 — rincian perbedaan Domain H

Perbandingan qualified table antara arsip blueprint H8+30 dan Data Dictionary H6+32 menemukan: dua cache/queue pengumuman berpindah owner domain G/H tetapi tetap lokal; blueprint server memakai `central_announcement_acknowledgements` sedangkan DD memakai `announcement_acknowledgements`; DD memuat `partner_program_rules` dan `central_partner_rewards` sebagai tabel server tambahan. Kandidat `central_announcement_acknowledgements` tidak dihitung dalam 173 identitas master karena belum jelas apakah rename atau tabel berbeda. Semua perubahan ownership/nama tetap OPEN karena blueprint yang ditemukan merupakan pesan assistant, bukan persetujuan eksplisit pengguna.


## Pembaruan 2026-12-10 — keputusan pengguna untuk menutup rekonsiliasi V2

Decision Register menambahkan DEC-OPEN-13 sampai DEC-OPEN-15 untuk tiga kelompok keputusan yang tidak dapat disahkan dari rekomendasi assistant: owner tabel pengaturan A/G, owner approval queue dan koreksi supplier payment/inventory allocation, serta baseline Domain H dan nama acknowledgement server. Risk Register menambahkan R-DB-11. Semua tetap OPEN menunggu keputusan eksplisit pengguna.
