> **STATUS: DOKUMEN HISTORIS / SUDAH DIGANTIKAN.** Gunakan [ERD Induk Final](./ERD_INDUK_FINAL.md) sebagai acuan konseptual terbaru. Dokumen ini dipertahankan untuk jejak pembahasan dan tidak boleh dijadikan sumber jumlah tabel atau instruksi implementasi baru karena inventarisnya masih 171 tabel dan mendahului konsolidasi 172 tabel. Detail fisik tetap harus dicocokkan dengan kamus data dan migration yang disetujui.

# ERD Induk — Laundry Management Android

**Status:** konsolidasi ERD konseptual A–H berdasarkan pembahasan tahap 17–20 (7–8 Desember 2026).  
**Tujuan:** menjadi peta relasi resmi sebelum spesifikasi kolom/DDL dan implementasi database.  
**Inventaris terkait:** [DATABASE_INVENTORY.md](./DATABASE_INVENTORY.md) — 171 tabel (139 lokal Android, 32 server pusat).

> **Penting — batas akurasi:** dokumen ini merekam relasi, alur, dan batasan yang berhasil dipulihkan dari keputusan pembahasan. Ini bukan klaim bahwa seluruh FK kolom, unique index, optionality, dan aturan ON DELETE untuk 171 tabel sudah dibekukan. Relasi yang belum memiliki detail kolom ditandai sebagai konseptual/terbuka. Jangan menebak FK atau membuat migration dari diagram ini saja. Cocokkan dengan kamus data dan DDL sebelum implementasi.

## 1. Prinsip ERD global

1. Database Android lokal (Room/SQLite) dan database server pusat adalah **dua database terpisah**.
2. **Tidak ada foreign key lintas database.** Hubungan lokal-server memakai ID stabil, kontrak API, dan proses sinkronisasi.
3. Tabel operasional yang memiliki data usaha wajib menerapkan isolasi tenant melalui `business_id`. Untuk relasi antartabel dalam satu usaha, gunakan composite FK yang mencakup `business_id` dan ID parent bila sesuai.
4. PK standar adalah UUID v4 yang disimpan sebagai TEXT di SQLite; kandidat tipe UUID native pada PostgreSQL perlu dipetakan konsisten.
5. Ledger keuangan, kredit, poin, dan pergerakan stok bersifat append-only. Saldo/stok adalah hasil proyeksi ledger, bukan nilai yang diedit langsung.
6. Operasi multi-tabel yang memengaruhi nilai ekonomi/stok harus atomik dan idempotent.
7. Snapshot menjaga histori: perubahan master layanan, harga, workflow, template nota, atau aturan tidak boleh mengubah transaksi lama.
8. Penghapusan data historis dibatasi. Default kebijakan referensial adalah mempertahankan histori; aturan RESTRICT/soft-delete harus ditetapkan per tabel. Tidak ada kebijakan cascade global yang disepakati.
9. Diagram di bawah menggambarkan relasi yang telah dibahas. Garis yang tidak dicantumkan bukan bukti bahwa tidak ada relasi; artinya detailnya belum dipastikan dalam sumber yang dipulihkan.

## 2. Peta batas database dan domain

| Domain | Lingkup | Penyimpanan |
|---|---|---|
| A | Identitas usaha, pengguna, izin, sesi, perangkat, audit, onboarding | Lokal Android |
| B | Pelanggan/CRM, katalog layanan, pesanan | Lokal Android |
| C | Produksi, tugas, QC, serah-terima, insiden, penyimpanan, rework | Lokal Android |
| D | Pembayaran, akun, piutang, deposit, kredit, refund, pengeluaran, transfer | Lokal Android |
| E | Membership/loyalitas pelanggan, program mitra parfum, kredit/poin/reward, promosi | 25 lokal + 2 server |
| F | Persediaan, pembelian, penerimaan, pemasok, stocktake, aset | Lokal Android |
| G | Pengaturan, nomor dokumen, nota, pengingat, komunikasi, lampiran, backup/restore/export | Lokal Android |
| H | Registrasi, paket, langganan, lisensi, admin pusat, persetujuan, sinkronisasi, pengumuman | 8 lokal + 30 server |

Domain E dan H memiliki tabel lokal dan server, tetapi tabel-tabel tersebut tetap berada pada database yang berbeda. Untuk E, sumber kebenaran program/ledger mitra berada di server pusat; cache lokal bukan otoritas saldo. Untuk H, cache/outbox/queue lokal bukan keputusan resmi pusat.

## 3. Domain A — Identitas dan pengguna (7 tabel lokal)

### Relasi yang disepakati

- `businesses` menjadi akar konteks tenant.
- Satu business memiliki banyak `users`, `user_permissions`, `user_sessions`, `registered_devices`, `audit_logs`, dan `onboarding_progress` secara konseptual.
- Pengguna adalah aktor untuk catatan audit dan tindakan operasional. Relasi aktor pada setiap tabel harus ditentukan di kamus data.
- Minimal satu owner aktif harus dipertahankan untuk setiap business.
- Asumsi MVP awal: satu perangkat utama per business; `registered_devices` lokal berbeda dari `central_devices` server.

```mermaid
erDiagram
    BUSINESSES ||--o{ USERS : has
    BUSINESSES ||--o{ USER_PERMISSIONS : scopes
    BUSINESSES ||--o{ USER_SESSIONS : owns
    BUSINESSES ||--o{ REGISTERED_DEVICES : registers
    BUSINESSES ||--o{ AUDIT_LOGS : records
    BUSINESSES ||--o{ ONBOARDING_PROGRESS : tracks
    USERS ||--o{ USER_SESSIONS : opens
    USERS ||--o{ AUDIT_LOGS : acts
    USERS ||--o{ USER_PERMISSIONS : receives
```

**Catatan presisi:** diagram memperlihatkan relasi konseptual yang disepakati. FK kolom persis, apakah izin disimpan per-user atau melalui role, dan kardinalitas sesi/perangkat secara rinci harus ditutup pada kamus data. Jangan menyimpulkan struktur role tambahan yang belum disetujui.

## 4. Domain B — Pelanggan, CRM, layanan, dan pesanan (15 tabel lokal)

### Relasi yang disepakati

- `businesses` memiliki pelanggan, kategori layanan, katalog layanan, dan pesanan.
- `customers` berelasi one-to-many dengan `customer_notes`, `customer_preferences`, `customer_follow_ups`, `customer_consents`, dan `orders`.
- Catatan dan tindak lanjut memiliki aktor pengguna; pengguna dapat membuat catatan/menangani follow-up.
- `service_categories` → `services` → `service_variants`; `services` → `service_additional_fees`.
- `orders` memiliki `order_items`, `order_adjustments`, `order_revisions`, dan `order_work_groups`.
- `order_work_group_items` adalah junction antara work group dan item pesanan. Item dapat dikelompokkan ke kelompok kerja tanpa membuat pesanan/credit baru.
- Pesanan yang berhasil disimpan harus memiliki minimal satu item.
- `order_number` unik dalam lingkup business; idempotency key mencegah penyimpanan ganda.
- Item pesanan menyimpan snapshot layanan/harga/kuantitas yang dipakai. Revisi menyimpan before/after, aktor, waktu, dan alasan.
- Nama dan nomor telepon pelanggan bukan unique key; tidak ada auto-merge pelanggan.

```mermaid
erDiagram
    BUSINESSES ||--o{ CUSTOMERS : owns
    CUSTOMERS ||--o{ CUSTOMER_NOTES : has
    CUSTOMERS ||--o{ CUSTOMER_PREFERENCES : has
    CUSTOMERS ||--o{ CUSTOMER_FOLLOW_UPS : has
    CUSTOMERS ||--o{ CUSTOMER_CONSENTS : records
    USERS ||--o{ CUSTOMER_NOTES : authors
    USERS ||--o{ CUSTOMER_FOLLOW_UPS : handles
    BUSINESSES ||--o{ SERVICE_CATEGORIES : configures
    SERVICE_CATEGORIES ||--o{ SERVICES : groups
    SERVICES ||--o{ SERVICE_VARIANTS : offers
    SERVICES ||--o{ SERVICE_ADDITIONAL_FEES : defines
    CUSTOMERS ||--o{ ORDERS : places
    BUSINESSES ||--o{ ORDERS : owns
    ORDERS ||--|{ ORDER_ITEMS : contains
    ORDERS ||--o{ ORDER_ADJUSTMENTS : adjusts
    ORDERS ||--o{ ORDER_REVISIONS : revises
    ORDERS ||--o{ ORDER_WORK_GROUPS : organizes
    ORDER_WORK_GROUPS ||--o{ ORDER_WORK_GROUP_ITEMS : includes
    ORDER_ITEMS ||--o{ ORDER_WORK_GROUP_ITEMS : assigned_to
```

**Belum dibekukan:** FK kolom detail untuk snapshot layanan/varian/biaya tambahan, struktur item adjustment, dan bentuk penyimpanan idempotency. Hubungan `order_items` ke master layanan harus tetap menyimpan snapshot agar master yang diubah/diarsip tidak mengubah transaksi historis.

## 5. Domain C — Produksi, QC, serah-terima, insiden (15 tabel pada baseline v10; 16 tabel pada Room v11)

### Relasi dan aturan yang disepakati

- `production_workflows` → `production_stages`.
- Workflow/stage yang dipakai pesanan di-snapshot ke `order_item_production_stages`; snapshot historis tidak berubah ketika workflow master diedit.
- `order_item_production_stages` memiliki riwayat `production_stage_events` yang append-only.
- `tasks` berelasi dengan `task_assignees`; assignment menghubungkan tugas dan pengguna.
- `quality_checks` harus menunjuk item-stage terkait; `quality_check_findings` menjadi detail temuan QC.
- `orders` → banyak `order_handovers` → `order_handover_items`. Pengambilan parsial diperbolehkan bila kebijakan usaha mengaktifkannya.
- Validasi kuantitas/berat serah-terima dilakukan kumulatif dan atomik; jumlah yang diserahkan tidak boleh melebihi kuantitas pesanan.
- `incidents` → `incident_events`. Insiden tidak otomatis mengubah status pesanan atau keuangan.
- `order_item_storage` menghubungkan item dengan `storage_locations` dan menyimpan riwayat lokasi.
- `rework_jobs` harus terkait dengan insiden atau QC (minimal salah satu sumber pemicu); rework tidak membuat pesanan atau kredit baru.
- Poin pelanggan/mitra hanya dapat dipicu satu kali setelah seluruh pesanan diserahterimakan; pemrosesan harus idempotent.

```mermaid
erDiagram
    PRODUCTION_WORKFLOWS ||--o{ PRODUCTION_STAGES : defines
    ORDER_ITEMS ||--o{ ORDER_ITEM_PRODUCTION_STAGES : snapshots
    ORDER_ITEM_PRODUCTION_STAGES ||--o{ PRODUCTION_STAGE_EVENTS : records
    TASKS ||--o{ TASK_ASSIGNEES : assigns
    USERS ||--o{ TASK_ASSIGNEES : receives
    ORDER_ITEM_PRODUCTION_STAGES ||--o{ QUALITY_CHECKS : checked_at
    QUALITY_CHECKS ||--o{ QUALITY_CHECK_FINDINGS : finds
    ORDERS ||--o{ ORDER_HANDOVERS : handed_over
    ORDER_HANDOVERS ||--o{ ORDER_HANDOVER_ITEMS : contains
    ORDER_ITEMS ||--o{ ORDER_HANDOVER_ITEMS : handed_item
    ORDERS ||--o{ INCIDENTS : has
    INCIDENTS ||--o{ INCIDENT_EVENTS : records
    ORDER_ITEMS ||--o{ ORDER_ITEM_STORAGE : stored_as
    STORAGE_LOCATIONS ||--o{ ORDER_ITEM_STORAGE : contains
    INCIDENTS o|--o{ REWORK_JOBS : triggers
    QUALITY_CHECKS o|--o{ REWORK_JOBS : triggers
```

**Catatan presisi:** `rework_jobs` memiliki aturan pemicu incident atau quality_check; bentuk FK nullable dan CHECK “minimal salah satu” perlu ditetapkan pada spesifikasi fisik. Transisi status/tahap default dan status final workflow belum dibekukan. Kardinalitas tugas terhadap entitas sumber juga belum lengkap.

## 6. Domain D — Keuangan (21 tabel lokal)

### Relasi dan aturan yang disepakati

- `financial_accounts` → banyak `account_transactions`.
- `payments` → `payment_order_allocations`; satu payment dapat dialokasikan ke pesanan sesuai batas nominal yang diterima.
- `payments` dapat memiliki alokasi penggunaan deposit/kredit melalui tabel alokasi khusus. Penggunaan deposit/kredit bukan penerimaan kas baru.
- Satu payment menghasilkan paling banyak satu posting penerimaan ke `financial_transactions`; alokasi tidak boleh menggandakan posting kas.
- `expenses` → `expense_payment_allocations`.
- `receivables` → `receivable_write_offs`.
- `customer_deposits` → `customer_deposit_transactions` dan `customer_deposit_transfers`.
- `customer_credits` → `customer_credit_transactions`.
- `refunds` harus tertaut pada pembayaran asal; refund tidak boleh melebihi nilai yang benar-benar diterima.
- `supplier_payments` adalah arus uang keluar kepada pemasok, bukan penerimaan dan bukan tabel pembayaran pelanggan.
- `account_transfers` menghasilkan satu transaksi finansial sumber transfer dengan dua posting akun yang seimbang (OUT dan IN).
- `financial_transactions` memiliki tepat satu sumber valid dari payment, expense payment allocation, refund, supplier payment, atau account transfer. Implementasi memerlukan whitelist/validasi sumber, CHECK dan unique partial index atau mekanisme setara.
- `financial_transactions` → `account_transactions`; satu transaksi finansial dapat menghasilkan satu atau lebih posting akun sesuai jenis transaksi.
- Ledger append-only; saldo akun, deposit, kredit, dan piutang adalah proyeksi. Koreksi memakai reversal/adjustment tercatat, bukan edit saldo.
- Penyimpanan payment, alokasi, posting ledger, status, dan audit harus atomik.
- Alokasi dan refund dibatasi secara transaksional agar tidak melebihi sumber.

```mermaid
erDiagram
    FINANCIAL_ACCOUNTS ||--o{ ACCOUNT_TRANSACTIONS : posts
    PAYMENTS ||--o{ PAYMENT_ORDER_ALLOCATIONS : allocates
    ORDERS ||--o{ PAYMENT_ORDER_ALLOCATIONS : receives
    PAYMENTS ||--o{ PAYMENT_DEPOSIT_ALLOCATIONS : uses_deposit
    PAYMENTS ||--o{ PAYMENT_CREDIT_ALLOCATIONS : uses_credit
    PAYMENTS ||--o| FINANCIAL_TRANSACTIONS : posts_receipt
    EXPENSES ||--o{ EXPENSE_PAYMENT_ALLOCATIONS : allocates
    EXPENSE_PAYMENT_ALLOCATIONS ||--o| FINANCIAL_TRANSACTIONS : posts
    REFUNDS ||--o| FINANCIAL_TRANSACTIONS : posts
    SUPPLIER_PAYMENTS ||--o| FINANCIAL_TRANSACTIONS : posts
    ACCOUNT_TRANSFERS ||--o| FINANCIAL_TRANSACTIONS : posts
    FINANCIAL_TRANSACTIONS ||--o{ ACCOUNT_TRANSACTIONS : creates_postings
    RECEIVABLES ||--o{ RECEIVABLE_WRITE_OFFS : writes_off
    CUSTOMER_DEPOSITS ||--o{ CUSTOMER_DEPOSIT_TRANSACTIONS : ledger
    CUSTOMER_DEPOSITS ||--o{ CUSTOMER_DEPOSIT_TRANSFERS : transfers
    CUSTOMER_CREDITS ||--o{ CUSTOMER_CREDIT_TRANSACTIONS : ledger
```

**Cakupan bisnis MVP telah disetujui pengguna:** metode custom, multi-metode, pembayaran lintas order/customer, payer pihak ketiga, piutang, deposit, saldo titipan, refund, multi-akun, pengeluaran, transfer, setoran/penarikan, dan koreksi ber-audit. Persetujuan cakupan ini tidak berarti skema fisik sudah lengkap.

**Belum final — gap schema yang wajib ditutup sebelum DDL:**
- Header/group ID untuk mengikat beberapa payment-method records menjadi satu proses settlement.
- Identitas payer terstruktur bila payer adalah customer terdaftar; `payer_name` harus tetap menjadi snapshot.
- Validasi alokasi lintas customer/order dengan tenant-aware composite FK dan transaksi atomik.
- Transfer saldo titipan/customer credit antar pelanggan; tabel saat ini hanya mencatat transfer deposit.
- Sumber ledger/entitas untuk koreksi akun; daftar sumber `financial_transactions` saat ini belum memuat account adjustment.
- Nama kolom lengkap `account_transfers`; beberapa nama kolom hilang dari Data Dictionary.
- Rekonsiliasi dan detail FK untuk alokasi deposit/kredit.
- Ada usulan rename `payment_deposit_allocations`/`payment_credit_allocations` menjadi `order_deposit_allocations`/`order_credit_allocations`; ini **belum keputusan schema**. Jangan mengubah nama tabel tanpa keputusan eksplisit dan pembaruan inventaris/ERD/migration.

## 7. Domain E — Membership, loyalitas, mitra parfum, promosi (27 tabel: 25 lokal, 2 server)

### Relasi dan aturan yang disepakati

**Loyalitas pelanggan laundry**
- `membership_programs` → `membership_tiers`; customer membership menghubungkan pelanggan dengan program/tingkat yang berlaku.
- `customer_memberships` memiliki histori perubahan tingkat pada `membership_tier_history`.
- `customer_loyalty_programs` menghubungkan pelanggan dengan program loyalitas.
- `customer_point_lots` → `customer_point_transactions`; penukaran menggunakan `customer_point_redemption_allocations` dan `customer_reward_redemptions`.
- Poin diberikan satu kali setelah seluruh pesanan diserahkan; aturan dan nilai yang dipakai harus disnapshot.
- Penukaran reward harus melalui status/persetujuan yang sah; poin baru dipotong setelah penukaran disetujui.

**Program mitra parfum**
- `partner_program_rules` dan `central_partner_rewards` berada di server pusat.
- `partner_rewards` di Android adalah cache dari `central_partner_rewards`, bukan sumber kebenaran.
- `partner_credit_lots` → `partner_credit_transactions`.
- `orders` → `partner_credit_usage_allocations` → `partner_credit_lots`.
- Satu pesanan baru yang berhasil disimpan mengonsumsi satu kredit; jika lot FEFO perlu digabung, alokasi dapat terbagi antar-lot tetapi total pemakaian per order tetap satu kredit. Tidak boleh double-consume.
- Lot kredit memiliki masa berlaku 12 bulan. Pengembalian/koreksi memerlukan persetujuan pusat dan transaksi ledger, bukan edit saldo.
- `partner_point_lots` → `partner_point_transactions`; pemberian poin satu kali per order setelah full handover.
- `partner_credit_exchange_requests` → `partner_credit_exchange_allocations`; aturan ekonomi dan anti-double-counting untuk pertukaran kredit menjadi parfum belum final.
- Reward redemption dan alokasi poin harus menyimpan snapshot serta status.

**Promosi**
- `promotions` → `promotion_audiences`; segmen pelanggan dapat menjadi dasar audience.
- `promotion_communications` menghubungkan promosi dengan komunikasi pada `communication_logs` (Domain G); isi/status pesan utama tidak diduplikasi.
- Segmentasi dapat tumpang tindih; perubahan aturan segmen tidak menulis ulang histori audience.

```mermaid
erDiagram
    MEMBERSHIP_PROGRAMS ||--o{ MEMBERSHIP_TIERS : defines
    CUSTOMERS ||--o{ CUSTOMER_MEMBERSHIPS : joins
    MEMBERSHIP_PROGRAMS ||--o{ CUSTOMER_MEMBERSHIPS : enrolls
    MEMBERSHIP_TIERS ||--o{ CUSTOMER_MEMBERSHIPS : current_tier
    CUSTOMER_MEMBERSHIPS ||--o{ MEMBERSHIP_TIER_HISTORY : history
    CUSTOMERS ||--o{ CUSTOMER_LOYALTY_PROGRAMS : participates
    CUSTOMER_POINT_LOTS ||--o{ CUSTOMER_POINT_TRANSACTIONS : ledger
    CUSTOMER_REWARD_REDEMPTIONS ||--o{ CUSTOMER_POINT_REDEMPTION_ALLOCATIONS : consumes
    CUSTOMER_POINT_LOTS ||--o{ CUSTOMER_POINT_REDEMPTION_ALLOCATIONS : allocated_from
    PARTNER_CREDIT_LOTS ||--o{ PARTNER_CREDIT_TRANSACTIONS : ledger
    ORDERS ||--o{ PARTNER_CREDIT_USAGE_ALLOCATIONS : consumes
    PARTNER_CREDIT_LOTS ||--o{ PARTNER_CREDIT_USAGE_ALLOCATIONS : allocated_from
    PARTNER_POINT_LOTS ||--o{ PARTNER_POINT_TRANSACTIONS : ledger
    PARTNER_CREDIT_EXCHANGE_REQUESTS ||--o{ PARTNER_CREDIT_EXCHANGE_ALLOCATIONS : allocates
    PROMOTIONS ||--o{ PROMOTION_AUDIENCES : targets
    CUSTOMER_SEGMENTS ||--o{ PROMOTION_AUDIENCES : selects
    PROMOTIONS ||--o{ PROMOTION_COMMUNICATIONS : communicates
```

**Belum final:** aturan membership aktif/overlap, versi/effective date rules, rasio kredit dan poin, batas reward, aturan pertukaran kredit, serta detail approval pusat. Domain E berisi tabel lokal dan server; diagram konseptual ini tidak boleh ditafsirkan sebagai FK lintas database.

## 8. Domain F — Persediaan, pembelian, pemasok, aset (23 tabel lokal)

### Relasi dan aturan yang disepakati

- `inventory_items` → `inventory_movements`; movement adalah sumber kebenaran stok.
- `inventory_usages` → `inventory_usage_items`; pemakaian stok diposting atomik.
- `inventory_batch_allocations` menghubungkan usage item dengan `inventory_stock_batches`; alokasi kuantitas harus valid terhadap sisa batch dan mengikuti FEFO bila batch/expiry digunakan.
- `inventory_purchases` → `inventory_purchase_items` → `inventory_purchase_receipts` → `inventory_purchase_receipt_items` (penerimaan dapat parsial).
- Dokumen pembelian tidak menambah stok. Stok bertambah saat penerimaan barang yang valid/diterima diposting ke inventory movements.
- `inventory_purchase_payments` mengalokasikan pembayaran ke pembelian; actual supplier cash-out berada pada `supplier_payments` Domain D, jangan membuat dua posting kas untuk pembayaran yang sama.
- `stocktakes` → `stocktake_items`; selisih harus melalui `inventory_adjustments` → `inventory_adjustment_items` dan menghasilkan movement, bukan edit stok langsung.
- Batch dan alokasi batch harus menjaga jejak sumber stok.
- `business_assets` memiliki kategori, insiden, jadwal/peristiwa perawatan, dan biaya perawatan. Biaya terhubung ke pengeluaran Domain D tanpa menduplikasi arus kas.

```mermaid
erDiagram
    INVENTORY_ITEMS ||--o{ INVENTORY_MOVEMENTS : moves
    INVENTORY_USAGES ||--|{ INVENTORY_USAGE_ITEMS : contains
    INVENTORY_USAGE_ITEMS ||--o{ INVENTORY_BATCH_ALLOCATIONS : consumes
    INVENTORY_STOCK_BATCHES ||--o{ INVENTORY_BATCH_ALLOCATIONS : allocated_from
    INVENTORY_PURCHASES ||--|{ INVENTORY_PURCHASE_ITEMS : contains
    INVENTORY_PURCHASES ||--o{ INVENTORY_PURCHASE_RECEIPTS : received_by
    INVENTORY_PURCHASE_RECEIPTS ||--|{ INVENTORY_PURCHASE_RECEIPT_ITEMS : contains
    STOCKTAKES ||--|{ STOCKTAKE_ITEMS : counts
    INVENTORY_ADJUSTMENTS ||--|{ INVENTORY_ADJUSTMENT_ITEMS : details
    ASSET_CATEGORIES ||--o{ BUSINESS_ASSETS : classifies
    BUSINESS_ASSETS ||--o{ ASSET_INCIDENTS : has
    BUSINESS_ASSETS ||--o{ ASSET_MAINTENANCE_SCHEDULES : schedules
    BUSINESS_ASSETS ||--o{ ASSET_MAINTENANCE_RECORDS : records
    ASSET_MAINTENANCE_RECORDS ||--o{ ASSET_MAINTENANCE_COSTS : costs
```

**Belum final:** metode valuasi FIFO vs weighted average; aturan konversi satuan pembelian/pemakaian; sumber FK untuk setiap movement; relasi persis maintenance cost ke expense; dan kebijakan batch untuk barang tanpa tanggal kedaluwarsa. Tidak ada konsumsi otomatis chemical per kilogram sebelum data operasional mendukung.

## 9. Domain G — Pengaturan, dokumen, pengingat, lampiran, backup (25 tabel lokal)

### Relasi yang disepakati

- `business_settings` → `business_setting_versions`.
- G2 menyimpan snapshot immutable; versi lama tidak ditutup dengan UPDATE. Rentang akhir versi diturunkan dari `effective_from` versi berikutnya untuk business/key yang sama.
- Urutan implementasi: M1-07 G1/G2 pada Room 9→10; M1-08 G3 pada Room 10→11. G4/G5 dan tabel G lain mengikuti milestone pemilik fungsinya. Detail M1-07: DOC-044/DEC-125.
- `document_number_sequences` mengatur nomor dokumen dalam lingkup business.
- `receipt_templates` → `receipt_template_versions` → `receipt_documents`. Dokumen nota menyimpan snapshot immutable; perubahan template tidak mengubah nota historis.
- `reminder_rules` → `reminder_instances` → `reminder_delivery_attempts`.
- `notifications` → `notification_delivery_logs`.
- `message_templates` → `communication_logs`.
- `communication_logs` adalah catatan komunikasi utama. `promotion_communications` Domain E hanya menjadi link ke komunikasi.
- `attachments` memiliki revisi pada `attachment_revisions`; tabel link menghubungkan attachment ke order, incident, payment, asset, atau maintenance.
- File fisik berada di luar database; database menyimpan metadata, checksum, status, dan referensi file.
- `backup_jobs` → `backup_files`; `restore_jobs` mencatat proses pemulihan.
- `export_jobs` → `data_export_files`.
- Backup dan export adalah alur berbeda dan tidak boleh digabung sebagai satu job.

```mermaid
erDiagram
    BUSINESS_SETTINGS ||--o{ BUSINESS_SETTING_VERSIONS : versions
    RECEIPT_TEMPLATES ||--o{ RECEIPT_TEMPLATE_VERSIONS : versions
    RECEIPT_TEMPLATE_VERSIONS ||--o{ RECEIPT_DOCUMENTS : renders
    REMINDER_RULES ||--o{ REMINDER_INSTANCES : schedules
    REMINDER_INSTANCES ||--o{ REMINDER_DELIVERY_ATTEMPTS : attempts
    NOTIFICATIONS ||--o{ NOTIFICATION_DELIVERY_LOGS : deliveries
    MESSAGE_TEMPLATES ||--o{ COMMUNICATION_LOGS : prepares
    ATTACHMENTS ||--o{ ATTACHMENT_REVISIONS : revisions
    BACKUP_JOBS ||--o{ BACKUP_FILES : produces
    BACKUP_JOBS ||--o{ RESTORE_JOBS : source_for
    EXPORT_JOBS ||--o{ DATA_EXPORT_FILES : produces
```

**Catatan presisi:** relasi attachment-link tables dan communication/promotion linkage lintas domain harus menggunakan FK lokal yang sesuai dan konsisten; detail polymorphic reference perlu whitelist/source validation atau desain junction bertipe. Jangan mengimplementasikan polymorphic FK tanpa strategi integritas yang jelas.

## 10. Domain H — Registrasi, paket, lisensi, admin, persetujuan, sinkronisasi (38 tabel)

Domain H terbagi menjadi dua kelompok database yang berbeda.

### 10.1 Lokal Android (8 tabel)

- `business_registration_requests`: permintaan registrasi yang dibuat dari aplikasi.
- `license_cache`: cache hak/lisensi pusat, bukan sumber kebenaran.
- `central_approval_request_queue`: antrean permintaan persetujuan saat offline.
- `sync_operations`: outbox operasi yang akan disinkronkan.
- `sync_cursors`: posisi/cursor sinkronisasi.
- `sync_conflicts`: catatan konflik yang perlu resolusi eksplisit.
- `central_announcement_cache`: cache pengumuman pusat.
- `announcement_acknowledgement_queue`: antrean acknowledgement pengumuman.

### 10.2 Server pusat (30 tabel)

- Registrasi: `business_registrations`, `business_registration_services`, `central_businesses`.
- Paket/fitur/langganan: `subscription_packages`, `package_features`, `package_feature_assignments`, `business_subscriptions`, `subscription_history`, `package_addons`, `business_addon_subscriptions`, `business_feature_entitlements`, `manual_feature_grants`, `trial_policies`, `business_trials`, `subscription_invoices`, `subscription_invoice_items`, `subscription_payments`.
- Lisensi/perangkat: `business_licenses`, `central_devices`, `device_license_bindings`, `license_claims`.
- Admin/persetujuan: `central_admin_users`, `central_admin_sessions`, `central_admin_audit_logs`, `central_approval_requests`, `central_approval_decisions`.
- Sinkronisasi/pengumuman: `sync_events`, `central_announcements`, `announcement_targets`, `central_announcement_acknowledgements`.

### Batas dan relasi yang disepakati

- Server pusat adalah sumber kebenaran untuk registrasi resmi, business pusat, paket, langganan, entitlement, lisensi, keputusan persetujuan, sync events, dan pengumuman.
- Lokal hanya menyimpan request, cache, outbox, cursor, konflik, dan antrean acknowledgement. Status pending lokal bukan approval.
- `central_approval_requests` → `central_approval_decisions`; keputusan pusat dicatat, tidak ditimpa status lokal.
- `subscription_packages` memiliki fitur melalui assignment; business memiliki subscription/add-on/trial dan entitlement yang berlaku.
- `subscription_invoices` → `subscription_invoice_items`; pembayaran invoice dicatat pada `subscription_payments`.
- `central_devices` dan `device_license_bindings` adalah registrasi/perikatan perangkat di pusat, berbeda dari `registered_devices` lokal.
- `central_announcements` → `announcement_targets` dan acknowledgement pusat. Cache/queue Android terhubung lewat ID dan API, bukan FK.
- `sync_operations.operation_id` stabil/unik. ID sama dengan payload sama harus dideduplikasi; ID sama dengan payload berbeda harus menjadi konflik.
- Tidak ada FK dari tabel lokal ke tabel server, atau sebaliknya.

```mermaid
erDiagram
    %% Server database only
    BUSINESS_REGISTRATIONS ||--o{ BUSINESS_REGISTRATION_SERVICES : declares
    SUBSCRIPTION_PACKAGES ||--o{ PACKAGE_FEATURE_ASSIGNMENTS : assigns
    PACKAGE_FEATURES ||--o{ PACKAGE_FEATURE_ASSIGNMENTS : included
    CENTRAL_BUSINESSES ||--o{ BUSINESS_SUBSCRIPTIONS : subscribes
    CENTRAL_BUSINESSES ||--o{ BUSINESS_ADDON_SUBSCRIPTIONS : adds
    CENTRAL_BUSINESSES ||--o{ BUSINESS_TRIALS : trials
    CENTRAL_BUSINESSES ||--o{ BUSINESS_LICENSES : licensed
    CENTRAL_BUSINESSES ||--o{ BUSINESS_FEATURE_ENTITLEMENTS : entitled
    SUBSCRIPTION_PACKAGES ||--o{ BUSINESS_SUBSCRIPTIONS : selected
    SUBSCRIPTION_PACKAGES ||--o{ PACKAGE_ADDONS : offers
    BUSINESS_SUBSCRIPTIONS ||--o{ SUBSCRIPTION_HISTORY : history
    SUBSCRIPTION_INVOICES ||--|{ SUBSCRIPTION_INVOICE_ITEMS : contains
    CENTRAL_BUSINESSES ||--o{ SUBSCRIPTION_INVOICES : billed
    CENTRAL_BUSINESSES ||--o{ CENTRAL_DEVICES : owns
    CENTRAL_DEVICES ||--o{ DEVICE_LICENSE_BINDINGS : binds
    BUSINESS_LICENSES ||--o{ DEVICE_LICENSE_BINDINGS : assigned
    CENTRAL_APPROVAL_REQUESTS ||--o{ CENTRAL_APPROVAL_DECISIONS : decided
    CENTRAL_ANNOUNCEMENTS ||--o{ ANNOUNCEMENT_TARGETS : targets
    CENTRAL_ANNOUNCEMENTS ||--o{ CENTRAL_ANNOUNCEMENT_ACKNOWLEDGEMENTS : acknowledged
```

**Catatan:** diagram di atas hanya menggambarkan relasi konseptual dalam database server. Relasi ke antrean/cache lokal melalui API/ID eksternal. Kardinalitas dan FK detail invoice/payment, trial, license claim, admin audit, sync event, serta business registration perlu ditutup di kamus data.

## 11. Relasi lintas-domain dalam database lokal

Relasi berikut menghubungkan domain yang sama-sama berada di database lokal. Ini bukan relasi lintas database:

```mermaid
flowchart LR
    A["A — Business & Users"]
    B["B — Customers, Services & Orders"]
    C["C — Production, QC & Handover"]
    D["D — Finance"]
    E["E — Loyalty & Partner (local portion)"]
    F["F — Inventory & Assets"]
    G["G — Settings, Docs & Files"]

    A --> B
    A --> C
    A --> D
    A --> E
    A --> F
    A --> G
    B --> C
    B --> D
    B --> E
    B --> G
    C --> E
    C --> G
    D --> G
    F --> D
    F --> G
```

Makna relasi utama:

| Alur | Hubungan |
|---|---|
| Identitas | Business/user menjadi konteks dan aktor pada data operasional |
| Pesanan | Customer → order → item → produksi/stage → QC → handover |
| Keuangan pesanan | Order ← payment allocation; pembayaran aktual diposting ke financial/account ledger |
| Loyalitas pelanggan | Full handover → satu kali earn poin pelanggan |
| Mitra parfum | Successful order save → satu kredit; full handover → satu kali earn poin mitra |
| Insiden | Order/item → incident/event; dampak kompensasi/refund diproses terpisah melalui keuangan |
| Persediaan | Usage/receipt/adjustment → inventory movements; pembelian dan penerimaan adalah tahap berbeda |
| Pemasok | Purchase allocation → supplier payment actual cash-out (Domain D), tanpa posting ganda |
| Dokumen | Order/payment/incident/asset → attachment metadata dan dokumen/nota snapshot |
| Pengaturan | Business settings dan versioning mengendalikan transaksi baru; histori lama tetap snapshot |

## 12. Relasi server dan sinkronisasi

Domain E dan H menyimpan data yang berkaitan di dua database. Relasinya bukan FK lintas database:

- Partner program rules/rewards/credit/point ledger pusat disinkronkan berdasarkan ID dan API. Cache Android hanya untuk tampilan/operasi yang diizinkan dan tidak menjadi otoritas saldo.
- Registrasi, lisensi, subscription, approval, dan announcement pusat diakses melalui API.
- Outbox lokal memakai `operation_id` idempotent; server menyimpan event/hasil untuk deduplikasi dan audit.
- Konflik saldo/ledger tidak diselesaikan dengan last-write-wins.
- Approval offline tetap pending sampai keputusan server diterima.
- Restore backup mempertahankan operation IDs dan tidak memutar ulang operasi yang telah diterima server.

## 13. Standar fisik database yang telah dibahas

| Elemen | Standar kerja |
|---|---|
| PK | UUID v4, disimpan sebagai TEXT pada SQLite |
| Tenant | `business_id` pada tabel milik business |
| FK | Composite FK dengan `business_id` untuk menjaga parent-child satu tenant, bila relevan |
| Uang | INTEGER rupiah; jangan gunakan FLOAT/REAL untuk nominal |
| Berat | INTEGER gram pada penyimpanan; input desimal dikonversi dengan aturan presisi |
| Kuantitas | INTEGER unit dasar; konversi unit harus eksplisit |
| Persentase | Basis points/integer, bukan floating point |
| Waktu | UTC Unix milliseconds |
| Zona waktu default UI | `Asia/Jakarta`, dapat ditampilkan sesuai pengaturan |
| Boolean SQLite | INTEGER 0/1 |
| Enum/status | TEXT dengan validasi domain/CHECK |
| Ledger | Append-only; saldo adalah proyeksi |
| Operasi ekonomi | Atomic transaction + idempotency |
| Histori | Snapshot untuk harga, aturan, workflow, template, dan dokumen historis |
| Indeks | FK, tenant scope, pencarian, status/waktu, unique business-scoped keys |
| File | Di luar database; metadata/checksum di database |
| Migration | Eksplisit, berurutan, diuji dari versi sebelumnya; tanpa destructive migration yang menghilangkan data |

## 14. Hal yang belum boleh dianggap final

Daftar berikut tetap terbuka dan tidak boleh diisi dengan tebakan:

1. Seluruh FK kolom, tipe nullable, unique/index, CHECK, dan ON DELETE untuk 171 tabel.
2. Detail final PK/FK untuk beberapa relasi polymorphic seperti `financial_transactions`, `inventory_movements`, dan attachment links; wajib ada whitelist/source validation atau desain junction bertipe.
3. Semantik payment group dan pembayaran campuran.
4. Nama/struktur final alokasi deposit dan customer credit; usulan rename di Domain D belum disahkan.
5. Kebijakan settlement lintas pesanan/pelanggan dan rekonsiliasi.
6. Metode valuasi persediaan FIFO atau weighted average.
7. Rasio kredit/poin mitra, batas reward, dan aturan pertukaran kredit menjadi parfum.
8. Aturan membership aktif/overlap dan versi/effective date.
9. Status/tahap workflow produksi default dan seluruh transisi final.
10. Aturan konversi satuan inventaris dan relasi biaya perawatan ke expense.
11. Kebijakan retensi dan detail backup encryption/KDF.
12. Klasifikasi MVP final per tabel, terutama Domain H dan bagian lanjutan Domain E/F.

## 15. Gerbang sebelum DDL dan implementasi

Sebelum membuat Entity/DAO/DDL atau migration:

1. Cocokkan setiap entitas pada ERD dengan inventaris tabel.
2. Buat kamus data per tabel: kolom, tipe, nullability, default, PK, FK, unique, CHECK, indeks.
3. Pastikan semua FK lokal menjaga `business_id` dan tidak menyeberang tenant.
4. Pastikan diagram server tidak memiliki FK ke tabel lokal.
5. Validasi ledger dan alur transaksi atomik/idempotent.
6. Rekonsiliasi semua isu terbuka pada Bagian 14.
7. Tetapkan versi schema dan migration non-destruktif.
8. Jalankan DAO/integration/migration tests dan uji perangkat fisik Android target RAM 4 GB.

**M0 tidak perlu mengimplementasikan ERD.** Namun dokumen ERD ini adalah bagian dokumentasi induk sejak awal dan wajib dibaca sebagai acuan saat milestone database dimulai.

## Addendum Domain C C16 — 15 Desember 2026

C16 order_handover_cancellations ditambahkan pada ERD konseptual Domain C sebagai tabel LOCAL yang menyimpan satu record pembatalan berhasil untuk satu C11 handover. Relasi tenant-aware ke C11 dan A2, uniqueness, append-only, dan batas bahwa A6 tetap audit log umum mengikuti DEC-156 dan ERD Induk Final. C16 telah ditambahkan melalui migration v10→v11 dan menjadi bagian Room v11; schema v10 tetap immutable sebagai versi historis.


**Status implementasi 15 Desember 2026:** C16 telah hadir pada Room schema v11 melalui commit `06ca833698151a295256113654a1daaa6d8a6e4a`; CI #710 sukses. Uji migrasi pada database v10 nyata dan penerimaan fisik tetap pending.