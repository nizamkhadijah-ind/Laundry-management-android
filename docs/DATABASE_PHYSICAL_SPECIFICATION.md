# Physical Database Specification — Laundry Management Android

**Status:** baseline inventaris aktif adalah 179 identitas fisik (147 LOCAL + 32 SERVER; 178 nama berbeda), termasuk C16 yang telah masuk Room v11. `app_update_records` tetap kandidat terpisah dan tidak dihitung. Spesifikasi per kolom, PK/FK, index, CHECK/trigger, referential action, migration, dan runtime belum seluruhnya TECH-VERIFIED.  
**Authority:** dibaca bersama `MASTER_TABLE_INVENTORY.md`, `ERD_INDUK_FINAL.md`, `DATA_DICTIONARY_FINAL.md`, dan `BUSINESS_RULES.md`. Jika ada konflik, keputusan pengguna terbaru dan Decision Register menjadi dasar rekonsiliasi. Dokumen ini tidak mengarang definisi kolom yang belum memiliki sumber keputusan.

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
- Untuk `financial_transactions`, jangan memakai satu FK polimorfik bebas. Gunakan tujuh FK sumber nullable yang eksplisit (`payment_id`, `expense_payment_allocation_id`, `refund_id`, `supplier_payment_id`, `account_transfer_id`, `account_adjustment_id`, `owner_funding_transaction_id`) dengan constraint tepat satu sumber terisi dan setiap sumber hanya boleh menghasilkan satu transaksi keuangan sah.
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
- aturan tepat satu sumber valid untuk `financial_transactions`: tepat satu dari tujuh FK sumber yang disetujui terisi, dengan unique source posting;
- aturan minimal satu pemicu rework (incident atau QC);
- aturan total handover kumulatif tidak melebihi quantity order;
- aturan total refund tidak melebihi actual received amount.

CHECK SQL saja tidak cukup untuk aturan lintas baris atau agregat. Aturan tersebut harus dijaga dengan transaksi atomik, unique constraint, locking, atau mekanisme server yang sesuai.

## 8. Aturan tabel khusus yang telah dibahas

### 8.1 Pembayaran, settlement, dan akun
- `payment_settlements` adalah header satu proses penyelesaian pembayaran. **Batas M5-A: satu settlement hanya mencakup satu order dan satu debtor/customer pemilik tagihan.** Settlement boleh memiliki beberapa komponen `payments` untuk metode campuran, tetapi seluruh komponen tersebut tetap terkait ke order/debtor yang sama. Settlement lintas order, lintas debtor/customer, payer pihak ketiga sebagai skenario alokasi lintas customer, dan approval cross-customer adalah scope M5-B; jangan diimplementasikan atau diaktifkan pada M5-A.
- `payments` tetap mencatat komponen uang yang benar-benar diterima. `payments.settlement_id` wajib mengacu ke `payment_settlements`; `payer_customer_id` nullable, sementara `payer_name` dan `payer_type` tetap menjadi snapshot identitas payer.
- Setiap komponen `payments` memiliki status konfirmasi sendiri. Settlement baru COMPLETED setelah seluruh komponen yang diwajibkan terkonfirmasi dan seluruh pemakaian saldo/alokasi berhasil diposting.
- `payment_order_allocations`, `payment_deposit_allocations`, dan `payment_credit_allocations` tetap tiga tabel alokasi terpisah. Jangan menggantinya dengan tabel alokasi generik tanpa keputusan pengguna.
- D16 `customer_deposit_transactions` dan D19 `customer_credit_transactions` dapat mengisi `settlement_id` nullable untuk mencatat pemakaian saldo yang sudah ada. Pemakaian deposit/kredit bukan penerimaan uang baru dan tidak membuat `financial_transactions` baru.
- Pada M5-A, penyelesaian settlement, alokasi pembayaran ke satu order, dan perubahan status kewajiban yang saling bergantung harus atomik/idempotent. Settlement COMPLETED tidak boleh diedit/dihapus; koreksi melalui reversal tertaut. Kemampuan alokasi lintas order/customer dan approval terkait hanya berlaku setelah M5-B diimplementasikan dan diuji.
- `financial_transactions` adalah header kejadian finansial dengan tepat satu sumber dari tujuh FK: `payment_id`, `expense_payment_allocation_id`, `refund_id`, `supplier_payment_id`, `account_transfer_id`, `account_adjustment_id`, atau `owner_funding_transaction_id`. Setiap sumber maksimal menghasilkan satu posting yang sah.
- `account_adjustments` memiliki alur `PENDING → APPROVED → POSTED` atau `REJECTED`; `approved_by_user_id` dan `approved_at` wajib tersedia sebelum POSTED. Hanya adjustment APPROVED yang boleh membuat satu `financial_transactions` melalui `account_adjustment_id` dan satu `account_transactions` pada rekening terkait. Pembuatan adjustment, perubahan status, dan posting harus atomik/idempotent; adjustment POSTED tidak diedit atau dihapus.
- `account_transactions` adalah ledger posting rekening. Saldo merupakan proyeksi, bukan nilai yang diedit langsung.
- `account_adjustments` adalah sumber eksplisit untuk koreksi rekening; wajib memiliki alasan, pemohon, persetujuan pemilik sebelum POSTED, dan jejak audit. Satu adjustment POSTED menghasilkan satu `financial_transactions` melalui `account_adjustment_id` dan posting rekening terkait. Bukan pengganti transaksi penerimaan/pengeluaran normal.
- `customers.credit_limit_amount` adalah INTEGER rupiah dengan semantik: `0` = tidak memiliki fasilitas kredit, nilai positif = batas kredit, `NULL` = tanpa batas. Default adalah `0`. Perubahan wajib dicatat pada `audit_logs` dengan nilai sebelum/sesudah, aktor, waktu, dan alasan. Pelampauan ditolak secara default; pengecualian hanya melalui persetujuan pemilik yang tercatat dan divalidasi secara atomik. Jangan menafsirkan `0` sebagai tanpa batas.
- `account_transfers` adalah perpindahan internal: transfer COMPLETED menghasilkan pasangan OUT/IN pada rekening asal/tujuan dengan nominal transfer sama; biaya transfer dicatat terpisah sebagai expense. Posting harus atomik/idempotent; histori dikoreksi melalui reversal.
- `customer_deposit_transfers` adalah header transfer deposit; `customer_deposit_transactions.deposit_transfer_id` menghubungkan tepat dua mutasi ledger OUT/IN dengan nominal identik. `customer_credit_transfers` menerapkan pola setara melalui `customer_credit_transactions.credit_transfer_id`. Untuk transfer COMPLETED, header dan kedua mutasi ledger harus tersimpan dalam satu transaksi atomik; akun/saldo asal dan tujuan harus berada dalam business yang sama, sumber dan tujuan berbeda, saldo asal tidak boleh negatif, dan retry tidak boleh menggandakan mutasi. Transfer kredit memerlukan persetujuan pemilik sebelum COMPLETED; transfer deposit mencatat `approved_by_user_id` pada header. Koreksi histori menggunakan reversal, bukan edit atau penghapusan.
- `supplier_payments` adalah actual cash-out; `inventory_purchase_payments` adalah alokasi terhadap dokumen pembelian.
- Nama tabel `payment_deposit_allocations` dan `payment_credit_allocations` dipertahankan; jangan mengubahnya tanpa keputusan eksplisit.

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

- Seluruh kolom, tipe, nullable, default, PK/FK, unique/index, CHECK/trigger, dan ON DELETE untuk seluruh 179 identitas fisik pada Master Table Inventory (147 LOCAL+32 SERVER; 178 nama berbeda).
- DDL final lokal dan server.
- Verifikasi teknis settlement: composite FK tenant-aware, UNIQUE/CHECK, index, aturan penyelesaian multi-order/multi-customer, dan atomicity/idempotency.
- Verifikasi teknis transfer deposit/kredit: tepat dua baris ledger OUT/IN berpasangan, nominal identik, larangan saldo negatif, persetujuan, composite FK, atomicity, dan idempotency.
- Verifikasi teknis `account_adjustments`: persetujuan pemilik sebelum POSTED, tepat satu source posting, audit trail, atomicity, dan idempotency.
- Verifikasi teknis `customers.credit_limit_amount`: default 0, nilai positif sebagai limit, NULL tanpa batas, audit perubahan, dan pengecualian over-limit hanya dengan approval pemilik yang tercatat.
- Verifikasi teknis D21 `account_transfers`: composite FK, UNIQUE/CHECK, index, atomicity, idempotency, dan migration. Definisi konseptual 13 kolom telah direkonsiliasi; DDL/runtime belum lulus.
- Verifikasi teknis tiga tabel alokasi pembayaran (`payment_order_allocations`, `payment_deposit_allocations`, `payment_credit_allocations`): FK tenant-aware, batas alokasi terhadap sumber, unique/index, dan atomic posting.
- Audit pola referensi sumber pada tabel selain `financial_transactions`; tujuh FK sumber `financial_transactions` sudah ditetapkan secara eksplisit, tetapi desain tabel lain tidak boleh diasumsikan sama.
- FIFO vs weighted average.
- Tabel/aturan konversi unit.
- Relasi maintenance cost ke expense.
- Retensi data dan parameter backup encryption/KDF.
- Klasifikasi MVP per tabel mengikuti Master Table Inventory dan DOC-003; baseline aktif 87 MVP Inti + 91 MVP Lanjutan. Pengecualian M3: H2 `license_cache` dan E11–E15 LOCAL adalah MVP Inti terbatas berdasarkan DEC-132/134. Angka ini klasifikasi produk, bukan hitungan tabel yang sudah diimplementasikan.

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
- D LOCAL: 26 tabel termasuk `payment_settlements` (D3A), `account_adjustments` (D8A), dan `customer_credit_transfers` (D19A); `supplier_payments` tetap MVP Lanjutan. F LOCAL: `inventory_batch_allocations`.
- Server acknowledgement: `announcement_acknowledgements`.

Ini menetapkan ownership dan baseline inventaris, bukan kelengkapan schema. Catatan ini adalah baseline historis dan telah digantikan oleh baseline aktif 179 identitas fisik (147 LOCAL+32 SERVER), 178 nama berbeda. Domain D=26 LOCAL (25 MVP Inti + 1 MVP Lanjutan). Kolom, PK/FK, unique/check/trigger, index, tenant constraints, atomicity/idempotency, dan migration tetap perlu diuji.


## R-FIN-07 — keputusan konseptual final (10 Desember 2026)

Keputusan DEC-083/084 telah menutup pemetaan konseptual, bukan verifikasi teknis. Kas kecil memakai akun `financial_accounts.account_type=PETTY_CASH`; top-up adalah transfer internal melalui `account_transfers`; pengeluaran memakai `expenses` dan `expense_payment_allocations`; pemeriksaan fisik disimpan di D23 `cash_counts`; selisih yang disetujui owner diposting melalui `account_adjustments`. Lima transaksi pemilik menggunakan D22 `owner_funding_transactions` dengan lima tipe yang ditetapkan. Hanya transaksi POSTED menghasilkan satu `financial_transactions` melalui FK sumber ketujuh `owner_funding_transaction_id` dan satu posting `account_transactions`. Ekuitas dan kewajiban tidak boleh dicatat sebagai pendapatan/biaya.

### D22 — `owner_funding_transactions`
- Tipe: `CAPITAL_CONTRIBUTION`, `CAPITAL_RETURN`, `OWNER_DRAWING`, `OWNER_LOAN_RECEIVED`, `OWNER_LOAN_REPAYMENT`.
- Arah kas: kontribusi modal/pinjaman diterima = IN; pengembalian modal/prive/pembayaran pinjaman = OUT.
- Wajib tenant-aware FK ke business, owner/requester/approver, dan financial account; nomor transaksi serta idempotency key unik per business; amount > 0; enum/status tervalidasi.
- Owner approval wajib sebelum POSTED. Posting D22 + satu financial transaction + satu account transaction harus atomik dan idempotent. Outflow tidak boleh membuat saldo akun negatif; repayment tidak boleh melampaui pinjaman yang masih terutang; capital return tidak boleh melampaui kontribusi modal bersih yang tersedia.
- POSTED bersifat append-only. Koreksi hanya melalui reversal tertaut; seluruh perubahan status/approval menyimpan audit actor/time/reason. D22 bukan sumber pendapatan atau biaya.

### D23 — `cash_counts`
- Satu record dibuat untuk setiap pemeriksaan akun PETTY_CASH, termasuk bila variance nol. Snapshot ledger dan nilai fisik diambil/disimpan konsisten pada waktu hitung; `variance_amount = physical_amount - ledger_balance_snapshot` dihitung sistem.
- Variance nol: RECORDED, tanpa adjustment/posting. Variance nonnol: wajib reason dan approval owner; setelah disetujui, tepat satu `account_adjustments` dibuat atomik dan direferensikan oleh `account_adjustment_id`. Positif = surplus/IN; negatif = shortage/OUT. Penolakan tidak mengubah ledger.
- Wajib tenant-aware FK, UNIQUE (business_id,cash_count_number), UNIQUE nullable pada account_adjustment_id, CHECK physical_amount >= 0 dan konsistensi variance, status transition tervalidasi, append-only, audit, dan idempotency. `account_adjustments.adjustment_category` wajib mengklasifikasikan CASH_VARIANCE secara eksplisit. Cash count bukan sumber financial_transactions langsung; adjustment yang tertaut adalah sumber finansial.

### Batas verifikasi R-FIN-07
Belum ada DDL final, Room Entity/migration, atau bukti uji. TECH-VERIFY wajib membuktikan composite FK dan unique parent keys, tujuh-source exclusivity serta unique source posting, validasi arah IN/OUT per tipe, approval, larangan saldo negatif dan batas repayment/capital return, cash count snapshot/variance, satu adjustment maksimum per count, atomic posting, retry/idempotency, reversal, audit, serta rekonstruksi saldo dari ledger. Jangan menandai TECH-VERIFIED sebelum bukti schema dan pengujian tersedia.


## 13. Consistency gate Domain A — hasil rekonsiliasi 2026-12-10

**Catatan historis — superseded oleh baseline aktif 179 identitas (147 LOCAL+32 SERVER; 178 nama berbeda):** pada saat rekonsiliasi DEC-085 dan hasil Langkah 2/4, konflik identitas `business_security_settings` (A5a) telah diselesaikan dengan penetapan A11 Domain A/LOCAL. Angka 178 (146 LOCAL+32 SERVER; 177 nama berbeda) di bagian ini adalah snapshot historis, bukan baseline aktif. Status ini hanya menutup identitas/ownership; detail fisik dan runtime tetap memerlukan verifikasi teknis.

Audit source Room mengonfirmasi `users.business_id` dan `registered_devices.business_id` memakai FK satu kolom ke root tenant `businesses(id)`. Ini tepat karena `businesses.id` adalah PK root tenant; kedua tabel juga menyediakan UNIQUE `(business_id,id)` sebagai parent key bagi relasi anak. `user_permissions` dan kedua relasi `user_sessions` memakai composite FK untuk menjaga tenant yang sama pada relasi antartabel anak. Tidak ditemukan gap deklarasi tenant FK pada lima entity yang diperiksa. Runtime tetap belum diuji.

`audit_logs` dan `onboarding_progress` tetap terdaftar sebagai desain Domain A tetapi belum memiliki Room entity/DAO/repository pada source tree yang diaudit. Hal tersebut merupakan gap implementasi, bukan konflik identitas dokumen.

Tidak ada DDL, Entity, DAO, atau migration yang dibuat/diubah dalam rekonsiliasi ini.


## 14. Audit fisik per domain — rujukan Tahap 5

DOC-014 `DATABASE_PHYSICAL_AUDIT_STAGE5.md` menjadi catatan audit status per domain dan urutan TECH-VERIFY per slice. Dokumen ini tidak menggantikan kontrak fisik kanonis pada file ini atau definisi atribut pada Data Dictionary. Status identity PASS tidak sama dengan DDL/TECH-VERIFIED. Seluruh kolom, PK/FK, composite FK, UNIQUE/CHECK, index, referential action, migration, dan runtime constraint harus dibuktikan untuk tabel yang termasuk slice aktif. Tidak ada otorisasi global DDL/schema freeze dari audit Tahap 5.


## 15. TECH-VERIFY M1-02 — hasil source/schema crosswalk (DOC-023)

DOC-023 `M1_02_TECH_VERIFY_STAGE5.md` menjadi crosswalk teknis terperinci untuk slice M1-02. Ringkasan: `users` memiliki FK root tenant dan UNIQUE `(business_id,id)`; `user_sessions` memiliki composite FK ke user dan registered device; `registered_devices` memiliki unique key tenant dan index instalasi/primary; `audit_logs` telah didefinisikan di Data Dictionary A6 tetapi belum menjadi Room Entity/DAO. DB belum enforce enum `users.role`, `users.status`, dan boolean `users.must_change_pin`. Rekomendasi trigger dicatat sebagai kandidat, belum diuji/diimplementasikan. Schema export Room v5 ditemukan pada CI artifact `16418826737` (run `48573552508`) namun file `5.json` belum tracked di repository. Jangan membuat migration atau menyatakan TECH-VERIFIED sebelum test fresh/upgrade, negative constraints, audit atomicity, dan schema snapshot lulus.


## 16. Finalisasi spesifikasi fisik Domain A untuk slice M1-02 — DOC-026

DOC-026 `STAGE4_PHYSICAL_DATABASE_FINALIZATION.md` menetapkan crosswalk spesifikasi fisik untuk dependency M1-02: `businesses`, `users`, `registered_devices`, `user_sessions`, `business_security_settings`, dan `audit_logs`. `user_permissions` tetap M1-03; `onboarding_progress` mengikuti M1-06. A8–A10 bukan tabel A. Persyaratan per tabel, constraint, index, referential action, atomicity, dan test wajib dirujuk pada DOC-026.

Status: spesifikasi kandidat M1-02 telah dirinci pada tingkat dokumentasi, tetapi TECH-VERIFY tetap BLOCKED sampai audit_logs, constraint users, edit/reset PIN, schema snapshot v5, migration, dan seluruh negative/migration tests dibuktikan. Tidak ada DDL, Entity, DAO, migration, atau schema version yang diubah pada Tahap 4 ini.


## 9. Spesifikasi fisik Domain A

Kontrak lengkap Domain A A1–A7 dan A11 ditetapkan dalam DOC-027 `DOMAIN_A_PHYSICAL_DATABASE_SPECIFICATION.md`. Dokumen tersebut membedakan constraint yang telah ada pada Room source dari constraint yang wajib ditambahkan, index existing dari index kandidat, dan desain tabel yang belum diimplementasikan. Jangan menyamakan spesifikasi-resolved dengan runtime-verified.


## 10. Spesifikasi fisik Domain B — DOC-028

Domain B B1–B15 dirinci pada DOC-028 `DOMAIN_B_PHYSICAL_DATABASE_SPECIFICATION.md`. Keputusan DEC-094–106 dicatat dalam Decision Register. Spesifikasi-resolved untuk review; source-combination, cross-domain consistency, DDL, migration dan TECH-VERIFY tetap terpisah.

## 11. Spesifikasi fisik Domain C — DOC-029

Domain C C1–C15 dirinci pada DOC-029 `DOMAIN_C_PHYSICAL_DATABASE_SPECIFICATION.md`. Fokus: workflow snapshot, task target FK eksplisit, QC, rework, handover, incident dan event append-only. Candidate keys C3/C7/C11 serta source minimum C15 masih rekomendasi review, belum keputusan pengguna.

## 12. Spesifikasi fisik Domain D — DOC-030

Domain D memiliki 26 identitas LOCAL (25 MVP Inti + D20 MVP Lanjutan), dirinci pada DOC-030 `DOMAIN_D_PHYSICAL_DATABASE_SPECIFICATION.md`. Tujuh source FK D7, combined allocation D4+D5+D6, account posting cardinality, reversal, deposit/credit source combinations, D22 dan D23 adalah kontrol utama. DDL dan TECH-VERIFY belum lulus.

## 13. Spesifikasi fisik Domain E — DOC-031

Domain E memiliki 26 LOCAL + 2 SERVER. DOC-031 `DOMAIN_E_PHYSICAL_DATABASE_SPECIFICATION.md` menetapkan E12/E20 sebagai cache dan E27/E28 sebagai authoritative server; poin pelanggan, poin mitra, dan kredit transaksi mitra tetap terpisah. E11–E15 LOCAL adalah MVP Inti terbatas khusus konsumsi satu kredit/order pada M3 (DEC-130/133/134); E1–E10, E16–E26 LOCAL, dan E27/E28 SERVER tetap MVP Lanjutan. Slice ini tidak mengaktifkan loyalty, reward, redemption, atau program mitra penuh.

## 14. Spesifikasi fisik Domain F — DOC-032

Domain F F1–F23 berada di LOCAL dan diklasifikasikan MVP Lanjutan sesuai Master Table Inventory. DOC-032 `DOMAIN_F_PHYSICAL_DATABASE_SPECIFICATION.md` menetapkan stock ledger, pembelian≠penerimaan, accepted receipt posting, FEFO allocation, stocktake snapshot cutoff, dan batas D20/F11 serta D10/F23. DEC-OPEN-04/05 tetap OPEN.

## 15. Spesifikasi fisik Domain G — DOC-033

Domain G G1–G25 berada di LOCAL. DOC-033 `DOMAIN_G_PHYSICAL_DATABASE_SPECIFICATION.md` menetapkan G1–G3 sebagai owner canonical, G4/G5 template versus G6 receipt snapshot, G14 file metadata, serta backup/restore/export. DEC-OPEN-08/09 dan beberapa sequence/file semantics tetap OPEN.

## 16. Spesifikasi fisik Domain H — DOC-034

Domain H memiliki 8 LOCAL + 30 SERVER. DOC-034 `DOMAIN_H_PHYSICAL_DATABASE_SPECIFICATION.md` memisahkan cache/outbox/cursor/conflict lokal dari authoritative server. Tidak ada FK lintas database. Server DDL belum dapat dibekukan sebelum DEC-058 backend, API, auth, signature, offline license policy dan schema gaps H34/H35/H36 ditutup.

## 17. Audit konsistensi lintas-domain A–H — DOC-035

DOC-035 `CROSS_DOMAIN_PHYSICAL_SPEC_A-H_AUDIT.md` menjadi cross-domain audit rujukan untuk B/C/D/E order-payment-handover-loyalty, D/F double-posting, E/H authority-cache, dan G/H restore/outbox/cursor. Rekomendasi yang belum disahkan tetap ditandai OPEN.

**Status global:** spesifikasi fisik A–H COMPLETE FOR REVIEW, bukan TECH-VERIFIED. Tidak ada global schema freeze. DDL/Room/server migration dan executable tests harus dikerjakan setelah seluruh keputusan yang mempengaruhi schema ditutup.

## 18. Finalisasi teknis keputusan A–H — DOC-036

DOC-036 `TECHNICAL_FINALIZATION_DECISIONS_A-H.md` adalah addendum keputusan teknis terbaru. DEC-107–115 menutup candidate key C3/C7/C11 dan source C15; source mapping D16/D19; redemption lifecycle E; movement sequence/stocktake watermark F; G3 numbering/G6 source whitelist/G14 app-private storage; H LOCAL sync contracts dan kebutuhan field H34–H36.

Status: **SPECIFICATION-RESOLVED WITH EXPLICIT DEFERRED BOUNDARIES.** A–H telah ditutup pada tingkat keputusan yang dapat ditetapkan tanpa mengarang keputusan produk/infrastruktur. DEC-OPEN-04/05 (inventory costing/conversion), DEC-OPEN-08/09 (backup encryption/key recovery/retention), DEC-058/OPEN-06/07 (backend/API/auth) tetap terbuka. TECH-VERIFY per slice belum lulus; tidak ada global schema freeze.

Catatan H SERVER: H34/H35/H36 requirements telah diperinci pada DOC-036, tetapi H22 invoice item snapshot/quantity/tax/discount masih OPEN. Seluruh server DDL tetap deferred sampai backend/API/auth dipilih dan field-level residual ditutup.

## 19. Implementasi database lokal A/B/C/D/G — DOC-037–040 (riwayat dan status)

- DOC-037 LOCAL_DATABASE_IMPLEMENTATION_A_B_C_D_G.md: target 86 tabel lokal, constraint, transaksi, dan dependency boundaries.
- DOC-038 `LOCAL_DATABASE_MIGRATION_PLAN_V5_V10.md` (nama file historis; isi telah diperluas sampai rencana v14): urutan aktif terkini adalah v10→v11 C16 (implemented), v11→v12 Domain D, v12→v13 G1/G2, dan v13→v14 G4/G5/G6/G14 + pembaruan trigger allowlist G3 + seed template nota (planned). Room v11 adalah baseline aktif. Rincian status dan gate ada pada DOC-038.
- DOC-039 LOCAL_DATABASE_CONSTRAINT_TEST_MATRIX_A_B_C_D_G.md: positive/negative, tenant, ledger, concurrency, dan device test matrix.
- DOC-040 SQLITE_SCHEMA_VALIDATION_REPORT_A_B_C_D_G.md: validasi SQLite desktop awal (86 tables, 141 indexes, 181 triggers, FK check 0).

Status historis validasi SQLite desktop: **STRUCTURAL VALIDATION PASS, ROOM/ANDROID TECH-VERIFY OPEN** untuk snapshot saat itu; bukan bukti migration Room terkini. Room v11 adalah baseline aktif. Migration berikutnya v11→v12 (Domain D), v12→v13 (G1/G2), dan v13→v14 (G4/G5/G6/G14, G3 trigger allowlist, seed template) masih planned. D20, G18/G19, dan G13→E26 deferred karena parent belum tersedia. Tidak ada global schema freeze.

## Addendum spesifikasi fisik C16 dan baseline rencana — 15 Desember 2026

DEC-156 menambah C16 `order_handover_cancellations` pada Domain C/LOCAL. C16 menjadi identitas fisik ke-179 (147 LOCAL + 32 SERVER; 178 nama berbeda) dan telah diimplementasikan pada Room v11 melalui migration v10→v11. Kontrak kolom, UNIQUE, composite FK, append-only, dan transaksi mengikuti DEC-156 serta DOC-049, dengan validasi hash/nonblank/timestamp serta append-only ditegakkan melalui **managed validation triggers pada Room v11** (bukan SQL table-level `CHECK` constraint, selaras dengan DEC-124). Migration v10→v11 khusus C16; Domain D bergeser ke v11→v12 dan Domain G ke v12→v13 sesuai DEC-155.


**Koreksi status 15 Desember 2026:** implementasi C16 tersedia pada commit `06ca833698151a295256113654a1daaa6d8a6e4a`; CI #710 SUCCESS. Uji upgrade database v10 nyata dan uji fisik tablet tetap pending.

## Baseline aktif dan urutan migration terkini — 15 Desember 2026

Bagian ini adalah acuan aktif dan menggantikan seluruh pernyataan versi/baseline lama pada bagian historis di atas. Jangan mengikuti nomor migration lama yang tercantum pada catatan historis.

- Inventaris aktif: **179 identitas fisik = 147 LOCAL + 32 SERVER; 178 nama berbeda**. `app_update_records` tetap kandidat terpisah dan tidak dihitung.
- Room aktif: **v11**. Migration v1→v11 yang telah dirilis tidak boleh dinomori ulang atau diubah.
- **v11→v12 — Domain D:** D1–D19A dan D21–D23 sesuai DEC-155/158–162. D7 `supplier_payment_id` hanya nullable reserved; tidak ada FK ke D20 dan DB guard menolak nilai non-NULL sampai D20/F6 tersedia (DEC-161). Migration ini membuat akun CASH_MAIN dan payment method CASH default untuk setiap business existing secara atomik (DEC-162). D20 tidak dibuat.
- **v12→v13 — G1/G2:** hanya pengaturan usaha dan histori versi immutable sesuai kontrak DOC-033/DOC-038.
- **v13→v14 — G4/G5/G6/G14 + G3 trigger update:** membuat template default dan versi G5 v1 untuk ORDER_RECEIPT serta PAYMENT_RECEIPT per business existing; memperbarui installer/allowlist trigger G3 sesuai DEC-157; membuat G14 sesuai scope DOC-033. Seed dilakukan atomik per business. Jangan membuat ulang G3 atau mengubah migration v7→v8. (DEC-157/162)
- DEC-139 menetapkan perubahan Domain B `customer_number` nullable dan Owner-only manual assignment. Dampak schema/migration khusus Domain B **belum dialokasikan ke nomor versi atau slot migration**. Ini tetap OPEN: jangan menyisipkan perubahan tersebut ke v11→v14, jangan menebak nomor migration, dan jangan mengimplementasikan schema customer-number sampai slot/version disepakati serta migration plan diperbarui.
- D20, G18/G19, dan FK G13→E26 tetap deferred sampai parent/milestone tersedia.
- Seluruh migration planned wajib fresh/upgraded parity, `foreign_key_check`, Room schema validation, negative/rollback tests, dan bukti upgrade database nyata. Status planned bukan implemented atau TECH-VERIFIED.

Catatan status: urutan ini mengikat berdasarkan DEC-155, DEC-157, DEC-161, dan DEC-162; setiap perubahan setelah baseline ini wajib memperbarui Decision Register, migration plan, Data Dictionary, dan dokumen ini secara konsisten.