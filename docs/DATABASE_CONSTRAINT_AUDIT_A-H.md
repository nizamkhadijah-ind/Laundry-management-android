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
| A | 7 LOCAL | Selain rekonsiliasi inventaris, kandidat DDL Chat 32 pernah diuji sintaks pada SQLite in-memory: 7 tabel dan 6 index terbentuk; foreign_key_check kosong pada DB kosong. | PARTIAL — sintaks kandidat PASS; belum membuktikan data tenant negatif, SQLite Android minimum, Room schema validation, migration v2, atau DDL final |
| B | 15 LOCAL | Identitas/ID cocok 15/15; klasifikasi CRM dikoreksi. Varian field historis dan empat CREATE TABLE parsial telah dicatat. | OPEN — composite FK, UNIQUE/CHECK, index, delete/update, DDL SQLite belum diuji |
| C | 15 LOCAL | Identitas/ID cocok 15/15; aturan snapshot workflow, QC/rework, handover atomik, incident, dan poin dicatat. | OPEN — field/relasi/index/constraint dan DDL SQLite belum dibuktikan |
| D | 24 LOCAL | Identitas/ownership cocok 24/24; alokasi pembayaran bertipe dipisah; D21 13 kolom direkonsiliasi; keputusan settlement, transfer deposit/kredit, `account_adjustments`, enam FK sumber `financial_transactions`, dan semantik `customers.credit_limit_amount` telah disahkan. | OPEN/PARTIAL — spesifikasi konseptual telah diselaraskan; constraint fisik, composite FK, UNIQUE/CHECK, index, atomic posting, idempotency, dan migration belum TECH-VERIFIED. Pemetaan ledger kas kecil/transaksi pemilik masih perlu rekonsiliasi rinci. |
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

Standar ini adalah hasil audit/review desain. Itu tidak berarti seluruh 175 identitas fisik (143 LOCAL+32 SERVER; 174 nama berbeda) sudah mempunyai constraint final satu per satu atau seluruh aturan sudah lulus pengujian.

### 8.4 Status koreksi per domain

| Domain | Bukti historis yang ditemukan | Status yang tepat |
|---|---|---|
| A | Kandidat 7-table DDL; syntax test SQLite in-memory tercatat PASS; rekonsiliasi terhadap Room v2 juga dilakukan | PARTIAL — kandidat lolos syntax test, bukan final/Room verified |
| B | Empat CREATE TABLE + review tenant/constraint dan 14 keputusan terbuka | PARTIAL — blueprint reviewed, belum test script lengkap |
| C | Spesifikasi fisik dan relasi historis; belum ditemukan bukti paket CREATE TABLE lengkap atau test runtime | SOURCE/CONCEPTUAL REVIEW |
| D | Spesifikasi keuangan dan constraint ledger; D21 direkonsiliasi; keputusan desain settlement, transfer deposit/kredit, adjustment, sumber posting, dan credit limit telah disahkan pada DEC-079–082 | SPECIFICATION-RESOLVED untuk keputusan tersebut; constraint DDL, atomicity/idempotency, dan migration tetap OPEN |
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
## 9. Pembaruan audit Domain D — 2026-12-10

### 9.1 Cakupan yang telah disahkan dan harus dipertahankan
- DEC-068–071 menetapkan pembayaran multi-metode, bertahap, satu/banyak pesanan, satu/banyak pelanggan, payer pihak ketiga, piutang/credit limit, deposit dan saldo titipan terpisah, refund, beberapa akun, pengeluaran, transfer, setoran/penarikan, serta koreksi sebagai cakupan MVP.
- Transkrip Rancang Aplikasi Laundry (7) juga menyetujui kas kecil dan transaksi pemilik: setoran modal, tambahan modal, prive, pengembalian modal, pinjaman pemilik, dan pembayaran kembali pinjaman. Keputusan ini kini dicatat sebagai DEC-077/078.
- Kas kecil dapat direpresentasikan sebagai akun kas tersendiri secara konseptual; belum diputuskan apakah perlu field khusus atau tabel baru. Jangan membuat ledger kas kecil kedua.
- D20 `supplier_payments` tetap MVP Lanjutan sesuai batas purchasing; keputusan utang pemasok tidak masuk MVP tidak boleh dibaca sebagai larangan mencatat pengeluaran tunai pembelian.
- DEC-079–082 telah menetapkan desain konseptual settlement/payer, transfer deposit dan customer credit, `account_adjustments` beserta enam sumber eksklusif `financial_transactions`, serta semantik `customers.credit_limit_amount`. Status ini specification-resolved, bukan TECH-VERIFIED.

### 9.2 Koreksi spesifikasi D21
- R-FIN-05 CLOSED untuk definisi kolom: 13 kolom D21 telah dipulihkan dari transkrip Rancang Aplikasi Laundry (29).
- `financial_transactions` memiliki FK eksplisit `account_transfer_id`; D21 harus menggunakan `transaction_type = ACCOUNT_TRANSFER` dan FK tersebut, bukan `source_type/source_id` polimorfik. Data Dictionary dan ERD telah diselaraskan.
- Penutupan R-FIN-05 tidak menutup uji DDL, composite FK, CHECK/UNIQUE, index, atomic posting, atau idempotency.

### 9.3 Status desain dan gap verifikasi Domain D

**Sudah specification-resolved (DEC-079–082):**
- Settlement: `payment_settlements` sebagai header; `payments.settlement_id` wajib; `payer_customer_id` nullable dengan snapshot payer tetap dipertahankan; alokasi order/deposit/credit menggunakan tiga tabel terpisah.
- Transfer deposit dan customer credit: header transfer masing-masing dan pasangan ledger OUT/IN yang ditautkan; atomicity, approval sesuai jenis transfer, saldo non-negatif, idempotency, dan reversal telah ditetapkan sebagai aturan.
- Koreksi rekening: `account_adjustments` sebagai sumber eksplisit; `financial_transactions` memiliki tepat satu dari enam FK sumber yang disetujui, termasuk `account_adjustment_id`.
- Credit limit: `customers.credit_limit_amount` INTEGER Rupiah; 0 tanpa fasilitas, positif sebagai limit, NULL tanpa batas; default 0 dan perubahan diaudit.

**Masih OPEN untuk TECH-VERIFICATION:**
- Composite FK tenant-aware, pasangan kolom parent UNIQUE, FK/index, UNIQUE/CHECK, nullability/default, dan ON DELETE/UPDATE untuk semua tabel terkait.
- Settlement multi-komponen: konfirmasi per komponen, completion gate, alokasi lintas order/pelanggan, approval cross-customer, atomicity, dan idempotency.
- Transfer deposit/kredit: tepat dua mutasi ledger OUT/IN, nominal sama, same-business, customer berbeda, saldo asal tidak negatif, approval, atomicity, idempotency, dan reversal.
- `account_adjustments`: approval sebelum POSTED, tepat satu financial transaction dan satu posting rekening, audit, atomicity, idempotency, reversal.
- Credit limit: enforcement saat penggunaan kredit, audit perubahan, dan pengecualian over-limit melalui approval owner serta validasi atomik.
- D21 `account_transfers`: spesifikasi 13 kolom telah direkonsiliasi; DDL, composite FK, CHECK/UNIQUE, index, atomic posting, dan idempotency belum lulus.
- Tiga tabel alokasi pembayaran: batas alokasi terhadap sumber dan atomic posting belum dibuktikan.
- **R-FIN-07:** kas kecil dan transaksi pemilik (modal, prive, pengembalian modal, pinjaman, repayment) telah disetujui sebagai MVP (DEC-077/078), tetapi pemetaan rinci ke source entity/ledger, jenis posting, approval, audit, dan reversal harus direkonsiliasi pada Data Dictionary/ERD/Business Rules sebelum DDL.

Whitelist enam sumber `financial_transactions` yang telah disahkan adalah `payment_id`, `expense_payment_allocation_id`, `refund_id`, `supplier_payment_id`, `account_transfer_id`, dan `account_adjustment_id`. Jangan menambahkan sumber owner funding atau sumber lain ke whitelist tanpa keputusan eksplisit dan pembaruan Decision Register serta seluruh dokumen terkait.

**Batas audit:** pembaruan ini menyelaraskan status keputusan dan gap verifikasi; tidak membuat tabel/kolom/DDL/migration baru dan tidak menyatakan constraint TECH-VERIFIED.
