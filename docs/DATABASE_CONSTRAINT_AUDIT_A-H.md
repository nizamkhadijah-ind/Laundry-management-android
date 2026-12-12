# Database Constraint Audit A–H — Zamira Wash

Tanggal: 2026-12-10
Branch: `main`
Status: **BASELINE RECOVERED — NOT TECHNICALLY VERIFIED**

## 1. Tujuan dan batas

Dokumen ini menjadi register kanonis untuk audit integritas database Domain A–H. Dokumen menggabungkan temuan audit lintas dokumen yang sudah tersimpan dan constraint historis yang dipulihkan dari arsip proyek.

Status ini tidak menyatakan seluruh constraint sudah final atau diterapkan. Constraint yang tertulis pada spesifikasi/arsip adalah persyaratan desain sampai dibuktikan melalui DDL, schema Room/server, dan pengujian integritas.

Tidak ada DDL, migration, nama kolom baru, atau keputusan bisnis baru yang dibuat melalui audit ini.

## 2. Standar audit

Setiap tabel harus diperiksa terhadap:
1. Primary key, stabilitas identitas, dan keunikan.
2. Foreign key dan composite FK tenant-aware; parent-child harus berada pada tenant yang sama.
3. UNIQUE termasuk business-scoped key, idempotency key, dan source-posting key.
4. CHECK untuk status, nominal/kuantitas non-negatif, rentang, dan aturan nilai.
5. NOT NULL, default, serta konsistensi tipe dan satuan.
6. Index berdasarkan FK dan query operasional yang benar-benar digunakan.
7. ON DELETE/ON UPDATE yang eksplisit; RESTRICT/penanganan eksplisit sebagai default, bukan CASCADE global.
8. Aturan lintas baris/agregat melalui transaksi atomik, locking, atau mekanisme setara; CHECK saja tidak cukup.
9. Tenant isolation dan batas LOCAL/SERVER; tidak ada FK lintas database.
10. Idempotency, append-only ledger, snapshot, audit trail, dan retensi sesuai domain.

## 3. Status audit per domain

| Domain | Cakupan identitas aktif | Yang telah diperiksa | Status constraint |
|---|---:|---|---|
| A | 8 LOCAL (A1–A7 + A11) | Kandidat DDL historis hanya menguji A1–A7: 7 tabel dan 6 index terbentuk pada SQLite in-memory; `foreign_key_check` kosong pada DB kosong. A11 sudah terdaftar dan ada pada Room v4, tetapi tidak termasuk uji kandidat DDL 7 tabel tersebut. A8–A10 adalah legacy pointer ke G1–G3, bukan tabel A. | PARTIAL — hasil sintaks historis terbatas pada A1–A7; belum membuktikan tenant-negative tests, SQLite Android minimum, Room schema validation, migration aktual A11, atau DDL final seluruh 8 tabel |
| B | 15 LOCAL | Identitas/ID cocok 15/15; klasifikasi CRM dikoreksi. Varian field historis dan empat CREATE TABLE parsial telah dicatat. | OPEN — composite FK, UNIQUE/CHECK, index, delete/update, DDL SQLite belum diuji |
| C | 15 LOCAL | Identitas/ID cocok 15/15; aturan snapshot workflow, QC/rework, handover atomik, incident, dan poin dicatat. | OPEN — field/relasi/index/constraint dan DDL SQLite belum dibuktikan |
| D | 26 LOCAL | Identitas/ownership cocok 26/26; D21 13 kolom direkonsiliasi; DEC-079–084 menetapkan settlement, transfer deposit/kredit, account adjustment, tujuh FK sumber, credit limit, D22 owner funding, dan D23 cash count. | OPEN/PARTIAL — keputusan konseptual R-FIN-07 selesai; constraint fisik, composite FK, UNIQUE/CHECK, index, atomic posting, idempotency, dan migration belum TECH-VERIFIED. |
| E | 28 fisik (26 LOCAL + 2 SERVER) | Ownership, cache vs server-authoritative, dan database boundary cocok. | OPEN — field/relasi/index/constraint DDL lokal dan server belum TECH-VERIFIED |
| F | 23 LOCAL | Ownership D/F, inventory purchase allocation, stock ledger, receipt, stocktake dan anti-double-posting dicatat. | OPEN — field/relasi/index/constraint dan DDL belum TECH-VERIFIED |
| G | 25 LOCAL | Ownership G1–G3, snapshot nota, file metadata, backup manifest dan restore preflight dicatat. | OPEN — FK/index/constraint/migration serta uji backup-restore belum TECH-VERIFIED |
| H | 38 fisik (8 LOCAL + 30 SERVER) | Ownership dan boundary LOCAL/SERVER cocok; arsip fisik Domain H memuat daftar constraint minimum dan acceptance criteria. H-L07/H-L08 kini specification-resolved. | SOURCE-RECOVERED / TECH OPEN — constraint belum dibuktikan pada DDL/schema aktual |

**Kesimpulan:** audit inventaris dan cross-document per domain tidak sama dengan audit constraint fisik. Belum ada domain A–H yang boleh dinyatakan TECH-VERIFIED secara menyeluruh.

## 4. Domain H — constraint yang dipulihkan dari sumber lama

Sumber primer: `docs/arsip-chat-lama/domain-h-server-pusat-ddl-dan-spesifikasi.md`, bagian “Constraint minimum yang tercatat”, “Sinkronisasi offline”, “Relasi utama”, dan “Kriteria penerimaan”.

### 4.1 Database lokal Android — 8 tabel

| Tabel | Constraint/aturan historis yang tercatat | Status |
|---|---|---|
| `business_registration_requests` (H-L01) | Request/idempotency harus unik; retry registrasi offline tidak boleh membuat bisnis ganda. | SOURCE-RECOVERED; kolom dan DDL belum diuji |
| `license_cache` (H-L02) | Unik business + license; cache tidak menjadi sumber otoritas lisensi; signature harus dapat diverifikasi. | SOURCE-RECOVERED; implementasi signature/DDL belum diuji |
| `central_approval_request_queue` (H-L03) | Unik request; retry tidak membuat permintaan/keputusan ganda; antrean lokal bukan approval final. | SOURCE-RECOVERED; DDL belum diuji |
| `sync_operations` (H-L04) | `operation_id` unik dan stabil; idempotency key unik; retry exponential backoff + jitter; operasi dicatat dalam transaksi lokal bersama perubahan data. | SOURCE-RECOVERED; payload hash, status transition, dan DDL belum diuji |
| `sync_cursors` (H-L05) | Unik business + scope; cursor tidak maju jika sinkronisasi gagal. | SOURCE-RECOVERED; aturan atomik dan DDL belum diuji |
| `sync_conflicts` (H-L06) | Konflik lokal/server dicatat untuk resolusi; konflik ekonomi tidak memakai last-write-wins. | SOURCE-RECOVERED; uniqueness dan lifecycle resolusi belum dipastikan |
| `central_announcement_cache` (H-L07) | UNIQUE `(announcement_id, announcement_version)`; snapshot konten/target; versi lama tidak boleh menimpa identitas versi baru; soft withdrawal sesuai rancangan yang disetujui. | SPECIFICATION-RESOLVED; DDL/index/retensi/signature verification belum diuji |
| `announcement_acknowledgement_queue` (H-L08) | UNIQUE `(announcement_id, announcement_version, user_id)`; UNIQUE `idempotency_key`; ACK resmi hanya setelah konfirmasi server; retry dikelola H-L04. | SPECIFICATION-RESOLVED; DDL/index/user mapping/retensi belum diuji |

### 4.2 Server pusat — 30 tabel

Constraint dan indeks minimum historis:
- Registrasi: registration number dan request ID unik; layanan registrasi unik per registration + service.
- Identitas usaha dan katalog: business code, package code, feature code unik.
- Paket: package-feature assignment unik per package + feature + effective date.
- Subscription: history diindeks berdasarkan subscription + effective date; add-on, entitlement, manual grant, dan trial diindeks menurut business/status/feature.
- Invoice/payment: invoice number dan payment reference unik; invoice item menyimpan snapshot harga; pembayaran invoice tidak boleh dikonfirmasi dua kali.
- License/device: license code, device code, dan claim reference unik; aktivasi hanya setelah verifikasi pusat; perangkat dicabut tidak dapat mengaktifkan ulang tanpa otorisasi.
- Super Admin: username/email unik; session token hash unik; audit log diindeks admin + waktu.
- Approval: approval request ID unik; retry tidak membuat keputusan ganda.
- Sync: `sync_events.operation_id` unik; operation ID sama dengan payload sama dideduplikasi; operation ID sama dengan payload berbeda ditolak.
- Announcement: announcement code unik; target terikat pada announcement; acknowledgement unik per announcement + version + user.

Catatan: daftar tersebut adalah constraint/index minimum dari arsip sumber, bukan definisi final setiap FK, tipe kolom, nullable/default, atau ON DELETE.

### 4.3 Invarian sinkronisasi H

1. Perubahan lokal dan pencatatan outbox dilakukan atomik.
2. Server memvalidasi autentikasi, tenant, payload, dan idempotency.
3. Retry tidak menggandakan registrasi, approval, atau transaksi.
4. Payload berbeda dengan operation ID sama harus ditolak sebagai konflik.
5. Cursor hanya maju setelah sinkronisasi berhasil.
6. Data ekonomi, kredit, poin, lisensi, dan approval tidak memakai last-write-wins.
7. Tidak ada FK lintas database; relasi lokal-server melalui ID stabil dan API.
8. ACK pengumuman versi lama tidak memenuhi kewajiban versi baru; pengumuman kedaluwarsa tidak ditampilkan aktif.

## 5. Aturan integritas lintas domain yang wajib diturunkan ke constraint/test

- Tenant-aware composite FK untuk relasi parent-child dalam usaha yang sama.
- Unique business-scoped nomor dokumen/pesanan.
- FK dan composite FK diindeks sesuai query.
- Nilai uang/kuantitas tidak negatif; status dan rentang divalidasi.
- Alokasi pembayaran/deposit/kredit tidak melebihi sumbernya.
- Refund kumulatif tidak melebihi penerimaan aktual.
- Total handover kumulatif tidak melebihi kuantitas order.
- Setiap transaksi source-discriminator memiliki tepat satu sumber valid.
- Satu kejadian uang tidak menghasilkan posting akun ganda.
- Ledger dan movement append-only; koreksi melalui reversal/adjustment.
- Rework harus memiliki pemicu incident atau QC.
- Purchase document tidak menambah stok; accepted receipt yang mem-post inventory movement.
- Snapshot transaksi menjaga histori meskipun master berubah.

Aturan lintas baris/agregat harus diuji dengan transaksi atomik, locking, unique key, atau mekanisme server setara; tidak boleh dianggap terlindungi hanya oleh CHECK.

## 6. Temuan dan gap yang masih terbuka

1. Belum ada paket DDL final yang membuktikan constraint lokal Room/SQLite dan server.
2. FK/composite FK serta pasangan kolom parent UNIQUE belum diperiksa satu per satu.
3. ON DELETE/ON UPDATE belum dipetakan per relasi.
4. Index belum direkonsiliasi dengan seluruh FK dan query aktual.
5. NOT NULL/default/CHECK belum diperiksa terhadap setiap kolom.
6. Constraint lintas baris dan atomic posting memerlukan test konkurensi/idempotency.
7. Domain D masih memiliki desain fisik terbuka untuk settlement multi-metode, payer terstruktur, alokasi lintas pelanggan, transfer saldo titipan/kredit pelanggan, credit limit, sumber koreksi akun, dan ledger transaksi pemilik (modal/prive/pinjaman). R-FIN-05 telah ditutup hanya untuk pemulihan definisi kolom D21.
8. Domain H masih memerlukan pembuktian signature, pemetaan identitas pengguna/perangkat ke identitas server, lifecycle retry/status, dan kebijakan retensi.
9. Domain E/H memerlukan pengujian boundary cache/outbox vs server-authoritative.
10. Migration Room dan server belum dibangun/dijalankan; nomor versi tidak boleh ditebak.

## 7. Rencana audit teknis berikutnya

Urutan:
1. Bekukan daftar identitas dan ownership dari Master Table Inventory.
2. Buat matriks per tabel: kolom → PK → FK/composite FK → UNIQUE → CHECK → index → nullability/default → ON DELETE/UPDATE → tenant → source of truth.
3. Cocokkan setiap relasi dengan ERD dan Data Dictionary; jangan mengubah relasi konseptual menjadi FK tanpa bukti pasangan kolom dan keputusan.
4. Periksa arsip SQL sebagai bahan sumber saja; bukan DDL final.
5. Catat setiap temuan sebagai PASS, FAIL, atau OPEN beserta bukti file/baris/DDL.
6. Setelah spesifikasi seluruh tabel MVP konsisten, baru turunkan DDL dan migration; uji fresh install, upgrade, rollback/recovery bila didukung, integritas data, concurrency, dan idempotency.

### Gerbang kelulusan

- **SOURCE-RECOVERED:** aturan ditemukan di transkrip/arsip.
- **SPECIFICATION-RESOLVED:** kolom/aturan telah diputuskan dan diselaraskan antar dokumen.
- **CROSS-VERIFIED:** ERD, Data Dictionary, Inventory, Business Rules dan Architecture konsisten.
- **TECH-VERIFIED:** DDL/schema aktual dan test integritas membuktikan aturan bekerja.
- **FINAL:** semua gerbang yang relevan lulus; tidak ada OPEN blocker untuk cakupan yang dinyatakan final.

Dokumen ini tidak mengubah status domain menjadi TECH-VERIFIED. Setiap perubahan keputusan harus dicatat pada Decision Register dan Change Log.


## 8. Pemulihan audit DDL/constraint dari percakapan lama dan bukti repository

Penelusuran ulang ekspor percakapan pengguna menemukan bahwa audit blueprint DDL memang pernah dilakukan. Koreksi status: audit tersebut bukan sekadar rencana, tetapi cakupannya parsial dan level pembuktiannya berbeda per domain.

### 8.1 Artefak historis yang sudah tersimpan di GitHub

Semua file berikut sudah ada pada branch `main`; tidak dibuat ulang agar jejak historis tetap terjaga:

- [Audit pemulihan DDL dan konflik](arsip-chat-lama/AUDIT_PEMULIHAN_DDL_DAN_KONFLIK.md)
- [Audit Domain B dan DDL](arsip-chat-lama/AUDIT_DOMAIN_B_DAN_DDL.md)
- [Pemulihan DDL dari transkrip](arsip-chat-lama/PEMULIHAN_DDL_DARI_TRANSKRIP.md)
- [Kandidat DDL Domain A — Chat 32](arsip-chat-lama/sql/domain-a-chat32-candidate-historical.sql)
- [Blueprint DDL Domain B — Chat 26](arsip-chat-lama/sql/domain-b-chat26-blueprint-historical.sql)
- [Fragmen SQL 01–25](arsip-chat-lama/sql/fragmen-sql-transkrip-01.md)
- [Fragmen SQL 26–50](arsip-chat-lama/sql/fragmen-sql-transkrip-02.md)
- [Fragmen SQL 51–76](arsip-chat-lama/sql/fragmen-sql-transkrip-03.md)
- [Indeks seluruh fragmen SQL](arsip-chat-lama/sql/seluruh-fragmen-sql-literal-dari-transkrip.md)

Indeks arsip mencatat 77 blok kode berlabel SQL: 76 memuat statement/constraint/fragmen SQL, satu blok berisi diagnostik PRAGMA. Fragmen historis dipertahankan termasuk pengulangan dan revisi; tidak boleh digabung mentah menjadi migration.

### 8.2 Hasil yang benar-benar pernah diuji

**Domain A — kandidat DDL Chat 32**
- Seluruh CREATE TABLE dan CREATE INDEX kandidat berhasil dieksekusi pada SQLite in-memory di lingkungan audit yang dicatat dalam arsip.
- Terbentuk 7 tabel dan 6 index eksplisit.
- `PRAGMA foreign_key_check` tidak menemukan pelanggaran pada database kosong.
- Status bukti: **SQLITE SYNTAX TEST PASS untuk kandidat historis saja**.

Batas:
- Belum membuktikan integritas data nyata atau tenant isolation dengan insert lintas business.
- Belum diuji pada versi SQLite minimum Android.
- Belum dibandingkan penuh dengan Room schema validation.
- Belum diuji sebagai migration dari Room v2.
- Kandidat Chat 32 masih DRAFT/NOT FROZEN; timestamp TEXT bertentangan dengan blueprint Chat 26 dan Room aktif yang menggunakan INTEGER/Long.

**Domain B — blueprint Chat 26**
- Empat CREATE TABLE historis ditemukan: `customers`, `services`, `orders`, `order_items`.
- Composite FK, CHECK, UNIQUE, dan index pada empat blok telah ditelaah secara konseptual dan dibandingkan dengan ERD/Data Dictionary.
- Dependensi `service_categories` tidak tersedia dalam paket SQL yang sama; 11 tabel lain hanya mempunyai spesifikasi kolom/relasi atau snippet, bukan CREATE TABLE lengkap.
- Konflik nama kolom dan aturan pada Data Dictionary vs audit ERD telah didaftar sebagai B-01 sampai B-14.
- Status: **BLUEPRINT REVIEWED / NOT EXECUTED AS A COMPLETE DOMAIN SCRIPT**. Tidak ada bukti skrip Domain B lengkap dijalankan pada SQLite/Room.

### 8.3 Audit standar lintas domain yang dipulihkan

Percakapan 31–32 memuat penetapan/penelaahan standar:
- CHECK untuk nominal, berat, persentase basis points, status, rentang waktu; kecuali kolom yang secara semantik memang signed.
- UNIQUE untuk nomor dokumen, operasi idempotent, dan sumber posting.
- Composite FK `(business_id, parent_id)` ke `(business_id, id)` untuk relasi tenant-aware.
- Indeks komposit mengikuti query operasional.
- Alokasi, saldo, refund, transfer, handover, dan stok lintas baris memerlukan transaksi atomik/mekanisme konsistensi; CHECK satu baris tidak cukup.
- SQLite dan PostgreSQL memerlukan DDL terpisah.

Standar ini adalah hasil audit/review desain. Itu tidak berarti seluruh 177 identitas fisik (145 LOCAL+32 SERVER; 176 nama berbeda) sudah mempunyai constraint final satu per satu atau seluruh aturan sudah lulus pengujian.

### 8.4 Status koreksi per domain

| Domain | Bukti historis yang ditemukan | Status yang tepat |
|---|---|---|
| A | Kandidat 7-table DDL; syntax test SQLite in-memory tercatat PASS; rekonsiliasi terhadap Room v2 juga dilakukan | PARTIAL — kandidat lolos syntax test, bukan final/Room verified |
| B | Empat CREATE TABLE + review tenant/constraint dan 14 keputusan terbuka | PARTIAL — blueprint reviewed, belum test script lengkap |
| C | Spesifikasi fisik dan relasi historis; belum ditemukan bukti paket CREATE TABLE lengkap atau test runtime | SOURCE/CONCEPTUAL REVIEW |
| D | Spesifikasi keuangan dan constraint ledger; D21 direkonsiliasi; keputusan desain settlement, transfer deposit/kredit, adjustment, tujuh sumber posting, credit limit, kas kecil, dan owner funding telah disahkan pada DEC-079–084 | SPECIFICATION-RESOLVED untuk keputusan tersebut; constraint DDL, atomicity/idempotency, dan migration tetap OPEN |
| E | Spesifikasi membership/loyalty dan unique/idempotency/index rules | SOURCE/CONCEPTUAL REVIEW; DDL/server test OPEN |
| F | Spesifikasi inventory ledger, receipt, batch dan constraint source | SOURCE/CONCEPTUAL REVIEW; DDL/test OPEN |
| G | Spesifikasi snapshot, sequence, attachment dan backup integrity | SOURCE/CONCEPTUAL REVIEW; DDL/restore test OPEN |
| H | Spesifikasi server/local, unique keys, sync dedupe dan acceptance criteria; H-L07/H-L08 kemudian diputuskan | SOURCE/CONCEPTUAL REVIEW; PostgreSQL/Room DDL dan sync test OPEN |

Jangan menyebut audit Domain C–H sebagai pengujian fisik runtime tanpa bukti eksekusi yang spesifik.

### 8.5 Tindakan lanjutan tanpa mengulang audit

1. Pertahankan seluruh artefak historis di atas; jangan menimpa atau menghapusnya.
2. Rekonsiliasi kandidat Domain A dengan Room aktif dan migration yang sekarang ada, bukan dengan menganggap kandidat Chat 32 sebagai schema kanonis.
3. Selesaikan B-01–B-14 dari audit Domain B sebelum membuat DDL MVP Domain B.
4. Untuk C–H, ekstrak aturan/fragmen historis ke matriks per tabel dan tandai yang benar-benar memiliki bukti SQL.
5. Pengujian teknis lanjutan harus dijalankan terhadap DDL final dan versi SQLite/PostgreSQL target, dengan data positif/negatif, FK tenant, idempotency, atomicity, dan migration.
## 9. Pembaruan audit Domain D — 10 Desember 2026

### 9.1 Keputusan yang telah disahkan
- DEC-068–071: pembayaran multi-metode/bertahap, payer, deposit/kredit/piutang, refund, beberapa akun, pengeluaran, transfer, dan koreksi.
- DEC-077/078: kas kecil dan lima kejadian modal/pemilik termasuk MVP.
- DEC-079–082: settlement/payer, transfer deposit/kredit, account adjustment, credit limit.
- DEC-083: kas kecil menggunakan akun PETTY_CASH; top-up melalui account_transfers; pengeluaran melalui expenses/expense_payment_allocations; pemeriksaan fisik disimpan pada D23 cash_counts; selisih yang disetujui owner memakai account_adjustments.
- DEC-084: lima tipe transaksi pemilik menggunakan D22 owner_funding_transactions; hanya POSTED menghasilkan financial_transactions melalui FK ketujuh owner_funding_transaction_id dan satu account_transactions. Ekuitas/kewajiban dipisahkan dari pendapatan/biaya.
- D20 supplier_payments tetap MVP Lanjutan; inventory_purchase_payments tetap milik Domain F.

### 9.2 Sumber financial_transactions — whitelist final
Tepat satu dari tujuh FK berikut wajib terisi pada setiap financial_transactions: payment_id, expense_payment_allocation_id, refund_id, supplier_payment_id, account_transfer_id, account_adjustment_id, atau owner_funding_transaction_id. Setiap FK sumber harus memiliki unique source posting. D23 cash_counts bukan sumber finansial dan tidak menambah FK kedelapan. Pernyataan whitelist enam sumber pada audit historis sebelum DEC-084 telah disupersede.

### 9.3 Gap teknis yang masih OPEN
- DDL/Room Entity dan migration untuk D22/D23 serta tujuh source FK belum dibuat atau diuji.
- Composite FK tenant-aware, parent unique keys, FK/index, CHECK/UNIQUE, nullability/default, dan ON DELETE/UPDATE untuk seluruh relasi belum TECH-VERIFIED.
- D22: enum/status, amount>0, approval owner sebelum POSTED, arah IN/OUT, larangan saldo negatif, batas repayment terhadap pinjaman outstanding, batas capital return terhadap modal bersih, audit, reversal, atomic posting/idempotency.
- D23: snapshot ledger konsisten, variance dihitung sistem, zero variance tanpa posting, satu adjustment maksimum untuk variance nonzero yang disetujui, `adjustment_category=CASH_VARIANCE`, rejection tanpa posting, append-only, audit, idempotency.
- Semua sumber finansial: tepat satu FK terisi, unique source posting, tepat satu account posting untuk event yang memengaruhi satu akun; transfer tetap dua posting OUT/IN dari satu sumber transfer.
- Bukti pengujian positif/negatif, retry/concurrency, rollback parsial, rekonstruksi saldo ledger, dan migration belum tersedia.

### 9.4 Batas audit
R-FIN-07 berstatus SPECIFICATION-RESOLVED / TECHNICAL VERIFICATION OPEN. Ini bukan TECH-VERIFIED. Audit ini menyelaraskan keputusan dan persyaratan teknis; tidak menyatakan DDL, Room migration, build, atau pengujian telah dijalankan.


## 10. Hasil pemeriksaan kesiapan teknis Domain D dan H — 10 Desember 2026

### 10.1 Bukti artefak yang tersedia
- Domain D: arsip `domain-d-keuangan-ddl-dan-spesifikasi.md` adalah rekonstruksi spesifikasi fisik/naratif, bukan paket CREATE TABLE atau migration lengkap. Spesifikasi D22/D23 dan DEC-079–084 tersedia pada dokumen aktif, tetapi bukan implementasi.
- Domain H: arsip `domain-h-server-pusat-ddl-dan-spesifikasi.md` adalah rekonstruksi spesifikasi; tidak memuat 38 definisi CREATE TABLE lengkap. README arsip secara eksplisit menyatakan dokumen C–H bukan file DDL lengkap.
- README repository menyatakan DDL historis A/B masih bahan pemulihan dan seluruh tabel lokal harus direkonsiliasi dengan Room aktual. DDL final belum boleh diasumsikan dari ERD/Data Dictionary.
- Pencarian kode repository untuk signature tabel/Room yang menjadi target D dan H tidak menghasilkan artefak skema yang dapat diaudit. Karena itu tidak ada dasar untuk mengklaim schema aktual, migration, atau runtime telah diperiksa.

### 10.2 Putusan audit teknis
| Domain | Pemeriksaan yang dapat diselesaikan | Putusan |
|---|---|---|
| D (26 LOCAL) | Persyaratan desain, ownership, dan daftar constraint dapat diturunkan dari DEC-079–084, ERD, Data Dictionary, Physical Specification, serta arsip Domain D. | **BLOCKED — NO EXECUTABLE SCHEMA EVIDENCE**. Tidak dapat menguji PK/FK, composite FK, CHECK/UNIQUE, index, delete/update, posting atomik, idempotency, concurrency, atau migration tanpa DDL/Room schema aktual. |
| H (8 LOCAL + 30 SERVER) | Boundary LOCAL/SERVER, ownership, unique-key minimum, outbox, dedupe, cursor, approval, lisensi, dan acceptance criteria dapat diturunkan dari spesifikasi H. | **BLOCKED — NO EXECUTABLE SCHEMA EVIDENCE**. Tidak dapat menguji Room/SQLite lokal, PostgreSQL/server DDL, RLS/tenant authorization, FK, unique/index, transaksi sync, signature, maupun migration tanpa schema aktual dan test harness. |

### 10.3 Artefak wajib sebelum audit dilanjutkan
- Domain D: Room Entity/DAO/Database + seluruh migration yang berlaku untuk tabel D; schema JSON hasil export Room; DDL final jika ada komponen server; test database/integration untuk ledger, tujuh source FK, D22/D23, atomicity, idempotency, rollback, dan concurrency.
- Domain H: Room Entity/DAO/Database + migration untuk H-L01–H-L08; migration/schema PostgreSQL untuk H-S01–H-S30; definisi index/constraint/RLS atau mekanisme tenant authorization; integration tests untuk registration, licensing, approval, outbox, dedupe, cursor, conflict, dan announcement ACK.
- Setiap artefak harus diambil dari branch/commit implementasi yang dinyatakan sebagai target audit. Jangan membuat DDL baru untuk mengisi kekosongan bukti dan jangan menaikkan status hanya berdasarkan dokumen desain.

**Status akhir Domain D dan H: SPECIFICATION-RESOLVED/BASELINE-RECOVERED; TECHNICAL VERIFICATION BLOCKED menunggu schema dan migration aktual. Tidak ada SQL, migration, kode, build, atau test yang dibuat/dijalankan dalam pemeriksaan ini.**


### 10.4 Bukti implementasi Room aktual pada branch `main`
Audit repository dilakukan pada HEAD `6d25de9792482b24c09cccee51771a6903f5ab91`.

- `AppDatabase.kt` menetapkan Room database version 4 dan hanya mendaftarkan enam entity: `BusinessEntity`, `UserEntity`, `UserPermissionEntity`, `RegisteredDeviceEntity`, `UserSessionEntity`, dan `BusinessSecuritySettingsEntity`.
- Export schema `app/schemas/.../1.json` sampai `4.json` konsisten menunjukkan evolusi tabel: v1 `businesses`; v2 tambah `users`; v3 tambah `user_permissions`; v4 tambah `registered_devices`, `user_sessions`, dan `business_security_settings`.
- Tidak ada satu pun tabel Domain D dalam schema v1–v4. Tidak ada pula H-L01–H-L08. Dengan demikian, jumlah entity Domain D yang terimplementasi di Room = **0/26** dan H lokal = **0/8** pada commit yang diaudit.
- `AppDatabase.kt` hanya menyediakan migration 1→2, 2→3, dan 3→4. Tidak ada migration Domain D/H.
- `AppDatabaseMigrationTest.kt` menguji jalur migrasi core v1–v4, preservasi data bisnis/pengguna, FK, index, dan constraint core. Tidak ditemukan test suite Domain D atau H pada tree test.
- `FinanceScreen.kt` masih menampilkan placeholder nilai kas (`placeholder_currency_dash`) dan empty state; layar ini bukan bukti ledger keuangan sudah terhubung ke Room.
- `businesses.central_business_id` dan `registration_status` memang ada, tetapi hanya field pemetaan/status lokal. Keduanya tidak menggantikan antrean registrasi, cache lisensi, approval queue, transactional outbox, cursor, conflict, atau announcement queue Domain H.
- Root repository pada commit tersebut tidak memiliki direktori backend/server/PostgreSQL, migration server, atau schema SQL server yang executable. Artefak Domain H yang ditemukan berada di dokumentasi/arsip historis.

### 10.5 Audit provenance DDL historis terhadap keputusan final
- Arsip transkrip bagian `20.11.7.5 — DDL Blueprint Room: Keuangan dan Pembayaran` memuat hanya dua statement `CREATE TABLE` lengkap untuk Domain D: `financial_accounts` dan `payments`. Tabel D lain dijelaskan secara naratif; ini bukan DDL Domain D lengkap.
- Blueprint itu mendahului keputusan DEC-079–084. Source CHECK `financial_transactions` di dalamnya hanya memuat lima sumber lama dan tidak mencakup `account_adjustment_id` serta `owner_funding_transaction_id`. Blueprint tersebut juga tidak mendefinisikan D22 `owner_funding_transactions` atau D23 `cash_counts`.
- DDL historis `financial_accounts` membatasi `account_type` ke CASH/BANK/EWALLET/OTHER sehingga tidak memuat tipe PETTY_CASH yang diwajibkan DEC-083. DDL historis `payments` belum memiliki `settlement_id` wajib; FK `payment_method_id` dan `payer_customer_id` hanya disebut sebagai pekerjaan lanjutan, tidak benar-benar didefinisikan di statement tersebut. Bentuk payer snapshot juga belum sama dengan kontrak final `payer_name` + `payer_type`.
- Karena itu, dua statement tersebut hanya bukti blueprint historis parsial dan **tidak boleh** diperlakukan sebagai DDL final atau dijalankan sebagai migration. Keduanya harus direkonsiliasi ulang dari Data Dictionary/ERD/DEC-079–084 sebelum implementasi.
- Blueprint PostgreSQL awal pada arsip hanya memuat lima statement `CREATE TABLE`: `business_registrations`, `central_businesses`, `subscription_packages`, `package_features`, dan `package_feature_assignments`. Tidak ada DDL lengkap untuk 30 tabel H-S atau delapan tabel H-L. Ini tidak memenuhi spesifikasi fisik Domain H.

### 10.6 Temuan tambahan di luar ruang lingkup D/H
Schema Room v4 memuat `business_security_settings`, tetapi nama tersebut tidak ditemukan pada `MASTER_TABLE_INVENTORY.md` dan tidak tercantum sebagai salah satu identitas fisik baseline 177. Jangan mengubah hitungan atau ownership secara otomatis. Catat sebagai implementation-to-inventory reconciliation item terpisah sebelum inventaris dibekukan untuk implementasi.

### 10.7 Putusan audit setelah bukti implementasi ditemukan
| Domain | Bukti implementasi aktual | Putusan teknis |
|---|---|---|
| D | 0/26 entity Room; tidak ada D migration atau D test. DDL historis hanya dua tabel dan sudah tertinggal dari keputusan final. | **NOT IMPLEMENTED IN AUDITED MAIN / TECHNICAL VERIFICATION NOT APPLICABLE YET**. Siapkan schema dari kontrak final; jangan mengadaptasi blueprint lama tanpa rekonsiliasi. |
| H | 0/8 entity lokal; tidak ada server schema/migration atau test harness di repository. Blueprint awal hanya lima dari 30 tabel server dan tidak lengkap. | **NOT IMPLEMENTED IN AUDITED MAIN / TECHNICAL VERIFICATION NOT APPLICABLE YET**. Backend/schema H belum menjadi artefak repository yang dapat diuji. |

Tidak ada build, migration, unit test, integration test, atau uji perangkat yang dijalankan pada audit ini. Bukti test yang disebut di atas adalah isi source test, bukan hasil eksekusi pada commit audit.


### 10.8 Pemeriksaan seluruh 76 fragmen SQL historis
Penelusuran dilanjutkan ke tiga berkas fragmen SQL literal hasil ekstraksi transkrip, bukan hanya blueprint naratif:

- Fragmen Domain D yang relevan tetap terbatas pada dua CREATE TABLE (`financial_accounts`, `payments`), CHECK lima-source lama untuk `financial_transactions` (muncul berulang dengan variasi CASE), dan satu index `payment_order_allocations(business_id, order_id)`. Tidak ditemukan definisi tabel lengkap untuk settlement, allocation, account posting, expense, refund, receivable, deposit/credit ledger, account adjustment, owner funding, atau cash count.
- Fragmen Domain H menambah satu partial unique index historis `device_license_bindings(business_id, device_id) WHERE binding_status='ACTIVE'`. Ini hanya index tanpa definisi tabel/constraint induk; tidak membuktikan tabel H-S20 dapat dibuat atau diuji. DDL tabel server H tetap hanya lima CREATE TABLE pada blueprint awal.
- Fragmen CHECK finansial lima-source dan variasi tiga-source adalah potongan historis yang tidak konsisten satu sama lain serta telah disupersede oleh kontrak final tujuh-source DEC-081/084. Fragmen tidak boleh digabungkan secara mekanis menjadi migration.
- Fragmen SQL lainnya terutama untuk Domain A–C/E/F dan indeks generik; tidak menutup kekosongan DDL Domain D/H.

Kesimpulan provenance tidak berubah: arsip SQL menyediakan bukti desain parsial dan beberapa constraint/index terisolasi, bukan schema executable lengkap untuk D/H.


## 11. Audit implementasi aktual Domain A, B, C, E, F, dan G (2026-12-10)

**Cakupan:** branch `main`, HEAD sebelum dokumentasi audit ini `1abf3e0777e851f8804f8f5a7773a1a41e84d818`. Domain D dan H dikecualikan karena telah diaudit pada Bagian 10. Audit ini membandingkan Master Table Inventory dan ERD/Data Dictionary dengan seluruh source tree aplikasi, registrasi entity Room, schema export v1–v4, repository/DAO, layar UI, dan test source.

### 11.1 Bukti fisik yang ditemukan

- `AppDatabase.kt` mendaftarkan enam entity: `BusinessEntity`, `UserEntity`, `UserPermissionEntity`, `RegisteredDeviceEntity`, `UserSessionEntity`, dan `BusinessSecuritySettingsEntity`. Room berada pada version 4 dengan migration 1→2, 2→3, dan 3→4.
- Lima entity pertama adalah implementasi yang dapat dipetakan ke Domain A: `businesses`, `users`, `user_permissions`, `registered_devices`, dan `user_sessions`.
- Dua tabel Domain A lainnya, `audit_logs` dan `onboarding_progress`, tidak ditemukan sebagai Room entity/DAO/repository pada source tree yang diaudit.
- `business_security_settings` adalah entity keenam yang benar-benar terdaftar di Room, tetapi tidak mempunyai identitas dalam Master Table Inventory 177. Temuan ini tidak boleh diam-diam dimasukkan ke Domain A atau mengubah baseline inventaris; ownership dan identitas fisiknya perlu diputuskan melalui rekonsiliasi terpisah.
- Tidak ditemukan entity, DAO, repository, migration, atau schema implementasi untuk Domain B (15 LOCAL), C (15 LOCAL), G (25 LOCAL), F (23 LOCAL), maupun E (26 LOCAL + 2 SERVER).
- Tidak ditemukan backend/server schema untuk E SERVER pada source tree repository. Artefak Domain E yang mungkin berupa model UI atau dokumen tidak membuktikan implementasi tabel authoritative server.
- `CustomersScreen.kt` dan `OrdersScreen.kt` masih menampilkan empty state; tidak terhubung ke penyimpanan pelanggan atau pesanan. `FinanceScreen.kt` tetap placeholder dan bukan bukti Domain D.
- Test source yang ada berfokus pada onboarding, business/user/device/session/permission, keamanan PIN, navigasi, dan UI. Tidak ditemukan suite persistensi/migration untuk Domain B, C, E, F, atau G; Domain A hanya mendapat cakupan pada entitas core yang memang sudah ada.
- Export schema Room v1–v4 tidak memuat tabel B/C/E/F/G. Tidak ada bukti schema/migration server E pada repository.

### 11.2 Matriks putusan domain

| Domain | Inventaris fisik | Implementasi terpetakan pada `main` | Putusan |
|---|---:|---:|---|
| A | 7 LOCAL | 5/7 entity terpetakan; 2 belum ada; 1 entity tambahan `business_security_settings` di luar inventaris | **PARTIALLY IMPLEMENTED — TECHNICAL VERIFICATION PARTIAL** |
| B | 15 LOCAL | 0/15 | **NOT IMPLEMENTED IN AUDITED MAIN** |
| C | 15 LOCAL | 0/15 | **NOT IMPLEMENTED IN AUDITED MAIN** |
| E | 26 LOCAL + 2 SERVER | 0/28 | **NOT IMPLEMENTED IN AUDITED MAIN** |
| F | 23 LOCAL | 0/23 | **NOT IMPLEMENTED IN AUDITED MAIN** |
| G | 25 LOCAL | 0/25 | **NOT IMPLEMENTED IN AUDITED MAIN** |

Angka di atas menghitung identitas tabel inventaris, bukan jumlah fitur atau kelas model. “Terpetakan” berarti entity Room yang didaftarkan dan dapat ditautkan ke identitas tabel inventaris; keberadaan file UI, model, atau dokumen saja tidak dihitung sebagai implementasi database.

### 11.3 Batas verifikasi dan kesimpulan

- Audit source ini bukan eksekusi build, test, migration, atau pengujian perangkat. Tidak ada hasil PASS yang dapat dinyatakan.
- Untuk lima entity A yang ada, verifikasi lanjutan tetap perlu memeriksa seluruh kolom, composite tenant FK, UNIQUE/CHECK/index, referential actions, dan perilaku migration terhadap kontrak final; keberadaan entity bukan bukti seluruh constraint benar.
- Domain B, C, E, F, dan G belum memiliki artefak fisik yang dapat diverifikasi pada `main`; technical verification untuk domain tersebut **belum applicable sebelum implementasi tersedia**.
- Domain A tidak boleh dinyatakan selesai: dua tabel belum ada dan entity tambahan `business_security_settings` belum direkonsiliasi terhadap inventory.
- Baseline 177 (145 LOCAL + 32 SERVER) dipertahankan. Tidak ada tabel yang ditambahkan/dihapus dari inventory dalam audit ini.

 
## 12. Audit historis konflik identitas Domain A — SUPERSEDED oleh DEC-085

### 12.1 Konflik identitas A5a (status historis, telah ditutup)

- `DATA_DICTIONARY_FINAL.md` memiliki definisi A5a `business_security_settings`.
- `AppDatabase.kt` Room v4 mendaftarkan `BusinessSecuritySettingsEntity`; schema export v4 juga memuat tabel tersebut.
- `ERD_INDUK_FINAL.md` bagian 2.1 Kelompok A hanya mencantumkan tujuh identitas A1–A7 dan tidak mencantumkan A5a.
- `MASTER_TABLE_INVENTORY.md` baseline tetap 177 (145 LOCAL+32 SERVER) dan tidak memiliki baris `business_security_settings`.
- Tidak ditemukan keputusan register yang secara eksplisit mengesahkan penambahan identitas fisik A5a ke baseline.

**Putusan historis:** konflik ini telah ditutup melalui DEC-085. `business_security_settings` menjadi A11 Domain A/LOCAL dan baseline aktif menjadi 178 (146 LOCAL + 32 SERVER; 177 nama berbeda). Catatan OPEN di bawah merupakan keadaan sebelum DEC-085 dan tidak berlaku lagi.

### 12.2 Audit tenant-aware FK pada lima entity Domain A yang terpetakan

| Entity/tabel | FK aktual pada source | Kontrak Data Dictionary | Hasil |
|---|---|---|---|
| `businesses` | Tidak memiliki FK tenant parent | Root tenant | Tidak ada FK tenant yang diperiksa pada tabel root |
| `users` | `business_id` → `businesses(id)` (single-column); tersedia UNIQUE `(business_id,id)` | FK ke root tenant `businesses(id)` dan UNIQUE `(business_id,id)` sebagai parent key untuk child | Sesuai untuk relasi ke root tenant; bukan composite child-to-child FK |
| `user_permissions` | `(business_id,user_id)` → `users(business_id,id)` | Composite FK yang sama | Sesuai pada deklarasi entity |
| `registered_devices` | `business_id` → `businesses(id)` (single-column); tersedia UNIQUE `(business_id,id)` | FK ke root tenant `businesses(id)` dan UNIQUE `(business_id,id)` sebagai parent key untuk child | Sesuai untuk relasi ke root tenant; bukan composite child-to-child FK |
| `user_sessions` | `(business_id,user_id)` → `users(business_id,id)` dan `(business_id,device_id)` → `registered_devices(business_id,id)` | Relasi tenant-aware ke user dan device | Sesuai pada deklarasi entity |

Catatan: `businesses` adalah root tenant dengan PK `id`; FK satu kolom `business_id` → `businesses.id` adalah bentuk yang tepat untuk mengikat row ke root tenant. Composite FK diperlukan pada relasi antarentitas anak yang sama-sama membawa `business_id`, seperti `user_permissions` → `users` dan `user_sessions` → `users/registered_devices`. Unique index `(business_id,id)` pada `users` dan `registered_devices` menyediakan parent key untuk relasi anak tersebut.

### 12.3 Implementasi A6/A7

`audit_logs` dan `onboarding_progress` tetap tercatat sebagai identitas desain Domain A pada ERD, Inventory, dan Data Dictionary, tetapi tidak ditemukan sebagai Room entity/DAO/repository dalam source tree yang diperiksa. `business_security_settings` (A11) sudah terdaftar pada Room v4 dan dipertahankan. Ini adalah gap implementasi, bukan konflik identitas desain.

### 12.4 Batas verifikasi

Audit ini adalah inspeksi source dan dokumen. Tidak menjalankan build, unit test, schema migration, SQL integrity test, atau uji perangkat. Status teknis Domain A tetap **PARTIALLY IMPLEMENTED / NOT TECH-VERIFIED**; rekonsiliasi identitas A11 bukan bukti kelulusan constraint/runtime. Tidak ada DDL, Entity, DAO, atau migration yang dibuat/diubah.


## 13. Penutupan rekonsiliasi identitas A11 — 2026-12-10

`business_security_settings` disahkan melalui DEC-085 sebagai identitas fisik A11 Domain A / LOCAL / MVP Inti. Room v4 yang telah mendaftarkan entity, DAO, dan repository dipertahankan. A8–A10 tetap legacy pointer untuk G1–G3 dan tidak dipakai ulang. Baseline identitas berubah dari 177 menjadi 178 (146 LOCAL + 32 SERVER; 177 nama berbeda). Penutupan ini hanya menyelesaikan identitas/ownership dan konsistensi daftar; tipe, nullability/default, PK/FK, CHECK/UNIQUE, index, referential action, migration, serta runtime behavior tetap belum TECH-VERIFIED. Tidak ada DDL, Entity, DAO, atau migration yang dibuat/diubah.


### 12.5 Klarifikasi baseline A setelah DEC-085

Jumlah fisik Domain A adalah **8 tabel LOCAL**: A1–A7 dan A11. A8–A10 adalah pointer legacy menuju G1–G3 dan tidak boleh dihitung atau dibuat sebagai tabel A. Uji kandidat DDL historis 7 tabel hanya mencakup A1–A7; A11 tidak otomatis ikut teruji hanya karena entity-nya telah ada pada Room v4.

## 12. Keputusan teknis finalisasi — DOC-036 (11 Desember 2026)

DOC-036 `TECHNICAL_FINALIZATION_DECISIONS_A-H.md` adalah otoritas addendum terbaru untuk penyelesaian desain fisik. DEC-107–115 menyelesaikan rekomendasi candidate key Domain C, source mapping D16/D19, redemption lifecycle E, stocktake watermark F, G3/G6/G14, serta kontrak H LOCAL dan kebutuhan H34–H36. DEC-132 selanjutnya menyelesaikan kebijakan H2 signed entitlement cache khusus order M3; DDL/migration dan uji signature masih OPEN.

Audit ini tetap membedakan SOURCE-RECOVERED, SPECIFICATION-RESOLVED, dan TECH-VERIFIED. Keputusan desain yang telah ditutup tidak membuktikan bahwa constraint telah dibuat di SQLite/Room/PostgreSQL. DDL, migration, schema export, tenant-negative, concurrency, atomicity, idempotency, ledger reconstruction, dan uji perangkat tetap wajib sebelum TECH-VERIFY PASS.

DEC-OPEN-04/05, DEC-OPEN-08/09, DEC-058/OPEN-06/07 tetap OPEN/DEFERRED pada ruang lingkup masing-masing; tidak boleh dipaksa menjadi keputusan schema.

Residual H22: invoice item snapshot nama/jenis paket atau add-on, quantity, tax/discount basis, dan rekonsiliasi line_total belum ditetapkan. H22 tetap OPEN; jangan menurunkan DDL server dari field asumsi.
