# Physical Database Specification — Laundry Management Android

**Status:** standar fisik global dan keputusan implementasi yang telah dibahas; spesifikasi per kolom untuk baseline 172 identitas tabel fisik (140 LOCAL+32 SERVER; 171 nama berbeda) pada Master Table Inventory belum seluruhnya diverifikasi; `app_update_records` dikeluarkan sebagai kandidat.  
**Authority:** dibaca bersama `DATABASE_INVENTORY.md`, `DATABASE_ERD.md`, dan `BUSINESS_RULES.md`. Dokumen ini sengaja tidak mengarang definisi kolom yang belum memiliki sumber keputusan.

## 1. Database boundary

- Android lokal: Room/SQLite.
- Server pusat: database server relasional (PostgreSQL kandidat, belum final).
- Keduanya database terpisah; tidak ada FK lintas database.
- Domain E dan H memiliki tabel lokal dan server sesuai inventaris. Sumber kebenaran ditentukan per entitas; cache/outbox lokal tidak menjadi sumber kebenaran pusat.
- Tidak boleh menyatukan seluruh tabel server ke Room atau seluruh tabel lokal ke server hanya demi menyederhanakan implementasi.

## 2. Standar tipe data

| Konsep | Standar |
|---|---|
| Primary key | UUID v4 |
| UUID SQLite | TEXT |
| UUID server | PostgreSQL UUID (jika PostgreSQL dipilih) |
| Uang | INTEGER rupiah; tidak menggunakan FLOAT/REAL |
| Berat | INTEGER gram |
| Volume | INTEGER ml |
| Persentase | INTEGER basis points |
| Kuantitas | INTEGER dalam unit dasar |
| Waktu | UTC Unix milliseconds pada aplikasi lokal |
| Boolean SQLite | INTEGER 0/1 |
| Status/enum | TEXT dengan validasi domain dan CHECK |
| File | Disimpan di luar database; metadata dan checksum di DB |

Konversi nilai input desimal ke unit integer harus memiliki presisi dan aturan pembulatan yang eksplisit. Jangan kehilangan nilai berat aktual karena pembulatan nilai tagihan.

## 3. Tenant isolation dan referential integrity

1. Tabel milik business menyimpan `business_id`.
2. Relasi parent-child dalam tenant yang sama menggunakan composite FK `(business_id, parent_id)` bila sesuai.
3. Unique business-scoped key harus mencakup business scope, misalnya nomor pesanan.
4. Server wajib mengambil tenant context dari autentikasi/otorisasi, bukan mempercayai business_id dari payload klien.
5. PostgreSQL RLS dapat dievaluasi, tetapi tidak menggantikan pemeriksaan otorisasi aplikasi.
6. FK lintas database dilarang; hubungan server-lokal menggunakan ID stabil dan kontrak API/sync.
7. Default referential action adalah RESTRICT/penanganan eksplisit. Jangan memakai ON DELETE CASCADE secara global. Kebijakan per relasi harus ditentukan dalam data dictionary.

## 4. Ledger dan konsistensi transaksi

- `financial_transactions`, `account_transactions`, `inventory_movements`, transaksi deposit/kredit/poin, dan event audit merupakan catatan append-only sesuai domain.
- Saldo akun, piutang, deposit, customer credit, partner credit, poin, dan stok adalah proyeksi dari ledger.
- Tidak ada edit langsung saldo atau stok.
- Koreksi dilakukan melalui reversal/adjustment yang menunjuk sumber transaksi.
- Perubahan yang saling bergantung dilakukan dalam satu DB transaction.
- Operasi yang dapat diulang harus memiliki idempotency key/operation ID.
- Polymorphic source reference wajib memiliki whitelist tipe sumber, validasi sumber, dan unique constraints yang mencegah posting ganda. Bila integritas tidak dapat dijamin, gunakan tabel junction bertipe daripada FK polimorfik bebas.
- Satu kejadian uang tidak boleh menghasilkan dua account postings.

## 5. Snapshot dan histori

Snapshot wajib untuk data transaksi yang dapat berubah pada master:
- nama/jenis layanan, unit, varian, harga, biaya tambahan, diskon, aturan perhitungan;
- workflow dan tahapan produksi;
- aturan poin/kredit/reward yang berlaku;
- template dan isi nota historis;
- data yang diperlukan untuk merekonstruksi kondisi transaksi pada saat terjadi.

Perubahan master tidak mengubah transaksi yang sudah dibuat. Histori perubahan menyimpan aktor, waktu, alasan, dan before/after bila relevan.

## 6. Index dan uniqueness baseline

Setiap spesifikasi tabel harus mengevaluasi:
- index pada seluruh FK dan composite FK;
- index tenant-scoped untuk pencarian utama;
- index status + waktu untuk daftar operasional;
- unique business-scoped order/document number;
- unique idempotency/operation ID;
- unique source posting untuk mencegah duplicate ledger/account posting;
- index untuk FEFO lot selection (business, status, expiry, available quantity/projection);
- index untuk sync cursor/event ordering;
- index pencarian pelanggan sesuai kebutuhan tanpa menjadikan nama/telepon unique.

Index final harus diturunkan dari query/use case dan diuji pada dataset realistis. Jangan menambah index tanpa alasan karena menambah biaya write dan storage.

## 7. Constraint baseline

Spesifikasi tabel harus menetapkan:
- NOT NULL dan default yang jelas;
- CHECK untuk nilai non-negatif, status, persentase/rentang, quantity, dan tipe transaksi;
- composite FK tenant-aware;
- unique constraints untuk nomor/operation/source keys;
- aturan validitas waktu (expiry setelah issue, end >= start);
- batas alokasi tidak melebihi sumber melalui transaksi/locking atau mekanisme konsistensi yang setara;
- aturan tepat satu sumber valid untuk tabel transaksi yang memakai source discriminator;
- aturan minimal satu pemicu rework (incident atau QC);
- aturan total handover kumulatif tidak melebihi quantity order;
- aturan total refund tidak melebihi actual received amount.

CHECK SQL saja tidak cukup untuk aturan lintas baris atau agregat. Aturan tersebut harus dijaga dengan transaksi atomik, unique constraint, locking, atau mekanisme server yang sesuai.

## 8. Aturan tabel khusus yang telah dibahas

### 8.1 Pembayaran dan akun
- `payments` merepresentasikan uang aktual diterima.
- `payment_order_allocations` mengalokasikan penerimaan ke order.
- Deposit/customer credit usage bukan penerimaan kas baru.
- `financial_transactions` merekam kejadian finansial; `account_transactions` merekam posting aktual akun.
- `supplier_payments` adalah actual cash-out; `inventory_purchase_payments` adalah alokasi terhadap dokumen pembelian.
- Usulan rename `payment_deposit_allocations` dan `payment_credit_allocations` menjadi `order_deposit_allocations` dan `order_credit_allocations` belum disetujui. Inventory/ERD tidak boleh diubah atas usulan itu tanpa keputusan.

### 8.2 Inventory
- `inventory_movements` adalah source of truth stok.
- Purchase document tidak menambah stok; accepted receipt yang memposting movement.
- Stocktake/adjustment menghasilkan movement.
- Batch allocation menjaga jejak asal stok.
- Valuasi FIFO vs weighted average belum diputuskan.

### 8.3 Loyalty/partner
- Customer points dan partner points hanya diberikan setelah full handover, sekali per order.
- Partner credit dikonsumsi satu per successful order save, FEFO per lot, expiry 12 bulan.
- Pengembalian credit melalui approval pusat dan ledger reversal, bukan edit saldo.
- Server adalah sumber kebenaran partner credit/point rules dan ledgers; cache Android tidak authoritative.

### 8.4 Dokumen dan lampiran
- `receipt_documents` immutable snapshot.
- `attachments` menyimpan metadata; file fisik eksternal.
- `communication_logs` adalah sumber catatan komunikasi; `promotion_communications` hanya relasi.
- Backup harus mencakup DB, lampiran/file, manifest, checksum, dan metadata pemulihan.

### 8.5 Sync dan restore
- `sync_operations.operation_id` unique dan stabil.
- Same ID + same payload deduplicate; same ID + different payload conflict.
- Restore mempertahankan operation IDs dan tidak mengirim ulang operasi yang sudah diterima server.
- Local pending approval bukan approval final.

## 9. Migration policy

1. Setiap perubahan schema memiliki nomor versi dan migration eksplisit.
2. Migration harus berurutan dan dapat diuji dari setiap versi yang didukung.
3. Dilarang destructive migration yang menghilangkan data tanpa strategi copy/transform/validation dan persetujuan eksplisit.
4. Migration perlu backup/preflight sesuai risiko perubahan.
5. Tambahan kolom harus menetapkan nullability/default/backfill.
6. Rename tabel/kolom dilakukan migration eksplisit dan pembaruan seluruh dokumen.
7. Room schema export disimpan di repository saat implementasi Room dimulai.
8. Server migration dan Android Room migration memiliki versioning terpisah.
9. Uji migration fresh install, upgrade dari versi lama, rollback/recovery bila didukung, dan integritas data setelah migrasi.

## 10. Hal yang belum final — jangan dijadikan asumsi

- Seluruh kolom, tipe, nullable, default, PK/FK, unique/index, CHECK, dan ON DELETE untuk seluruh 172 identitas fisik pada Master Table Inventory (140 LOCAL+32 SERVER; 171 nama berbeda).
- DDL final lokal dan server.
- Struktur payment batch/settlement untuk mengelompokkan beberapa metode dalam satu proses.
- Identitas payer terstruktur dan alokasi lintas order/customer tenant-aware.
- Transfer saldo titipan/customer credit antar pelanggan.
- Entitas/sumber ledger untuk koreksi akun.
- Verifikasi teknis D21 `account_transfers`: composite FK, UNIQUE/CHECK, index, atomicity, idempotency, dan migration. Definisi konseptual 13 kolom telah direkonsiliasi; DDL/runtime belum lulus.
- Nama dan bentuk final alokasi deposit/customer credit.
- Desain referensi sumber polimorfik yang final.
- FIFO vs weighted average.
- Tabel/aturan konversi unit.
- Relasi maintenance cost ke expense.
- Retensi data dan parameter backup encryption/KDF.
- Klasifikasi MVP per tabel, khususnya Domain E/F/H.

## 11. Checklist sebelum tabel boleh diimplementasikan

Untuk setiap tabel, dokumentasikan:
1. Domain dan lokasi DB (local/server).
2. Tujuan dan source of truth.
3. Kolom, tipe, satuan, nullability, default.
4. PK, FK, composite FK, kardinalitas.
5. Unique, CHECK, index, referential action.
6. Tenant scope dan aturan akses.
7. Aturan ledger/snapshot/idempotency jika berlaku.
8. Retensi, soft-delete/archive, dan audit.
9. Migration awal dan strategi perubahan.
10. DAO/query/use case dan pengujian integritas.

Dokumen ini merupakan standar kerja fisik, bukan DDL siap migrasi. DDL harus dibuat setelah Data Dictionary direkonsiliasi dengan Master Table Inventory dan ERD dan keputusan terbuka ditutup.

## Keputusan ownership domain — 2026-12-10

- G: `business_settings`, `business_setting_versions`, `document_number_sequences`.
- H LOCAL: `central_approval_request_queue`, `central_announcement_cache`, `announcement_acknowledgement_queue`; H=8 LOCAL+30 SERVER.
- E SERVER: `partner_program_rules` authoritative dan `central_partner_rewards`; E LOCAL juga memiliki cache `partner_program_rules`.
- D LOCAL: `supplier_payments`; F LOCAL: `inventory_batch_allocations`.
- Server acknowledgement: `announcement_acknowledgements`.

Ini menetapkan ownership, bukan kelengkapan schema. Kolom, PK/FK, unique/check, index, tenant constraints, dan migration tetap perlu diaudit.
