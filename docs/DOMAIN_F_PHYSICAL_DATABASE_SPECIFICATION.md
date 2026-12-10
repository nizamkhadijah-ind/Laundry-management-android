# DOC-032 — Spesifikasi Fisik Database Domain F

**Tanggal:** 10 Desember 2026  
**Status:** SPECIFICATION-RESOLVED FOR REVIEW (ownership/ledger boundaries); TECH-VERIFY OPEN.  
**Cakupan:** 23 tabel LOCAL F1–F23. Semua F berada pada MVP Lanjutan menurut audit Master Table Inventory. Konflik klasifikasi lama pada bagian 8.32 Data Dictionary dicatat di bagian 9.

## 1. Prinsip domain

- Domain F mengelola master barang, stok, pembelian, penerimaan, batch, stocktake, pemasok, aset, dan perawatan.
- Stok hanya berubah melalui ledger F3 inventory_movements. Tidak ada edit saldo stok langsung.
- Purchase order F7/F8 bukan penerimaan stok. Hanya accepted receipt F9/F10 menghasilkan movement IN.
- Penggunaan F4/F5 mengurangi stok melalui F3 OUT dalam transaksi atomik; order B10 dibuat tidak otomatis mengonsumsi chemical.
- Stok dihitung dari movement ledger; cache quantity/average cost harus dapat direkonstruksi.
- Satuan dasar integer stabil. DEC-OPEN-05 konversi unit masih OPEN; DEC-OPEN-04 FIFO vs weighted average masih OPEN. Jangan mengunci valuation/costing yang belum diputuskan.
- Batch FEFO hanya dipakai jika item track_batch/track_expiry aktif; lot kedaluwarsa/blocked tidak boleh dipakai.
- D20 supplier_payments milik D; F11 hanya mengalokasikan payment ke purchase, bukan cash posting.
- Biaya maintenance F23 yang sudah terhubung ke D10 expenses tidak boleh diposting dua kali.
- Foto/dokumen aset disimpan melalui G attachments; jangan simpan file besar sebagai BLOB SQLite.

## 2. Inventaris dan klasifikasi

| ID | Tabel | DB | Status |
|---|---|---|---|
| F1 | inventory_categories | LOCAL | MVP Lanjutan |
| F2 | inventory_items | LOCAL | MVP Lanjutan |
| F3 | inventory_movements | LOCAL | MVP Lanjutan |
| F4 | inventory_usages | LOCAL | MVP Lanjutan |
| F5 | inventory_usage_items | LOCAL | MVP Lanjutan |
| F6 | suppliers | LOCAL | MVP Lanjutan |
| F7 | inventory_purchases | LOCAL | MVP Lanjutan |
| F8 | inventory_purchase_items | LOCAL | MVP Lanjutan |
| F9 | inventory_purchase_receipts | LOCAL | MVP Lanjutan |
| F10 | inventory_purchase_receipt_items | LOCAL | MVP Lanjutan |
| F11 | inventory_purchase_payments | LOCAL | MVP Lanjutan |
| F12 | stocktakes | LOCAL | MVP Lanjutan |
| F13 | stocktake_items | LOCAL | MVP Lanjutan |
| F14 | inventory_adjustments | LOCAL | MVP Lanjutan |
| F15 | inventory_adjustment_items | LOCAL | MVP Lanjutan |
| F16 | inventory_stock_batches | LOCAL | MVP Lanjutan |
| F17 | inventory_batch_allocations | LOCAL | MVP Lanjutan |
| F18 | asset_categories | LOCAL | MVP Lanjutan |
| F19 | business_assets | LOCAL | MVP Lanjutan |
| F20 | asset_incidents | LOCAL | MVP Lanjutan |
| F21 | asset_maintenance_schedules | LOCAL | MVP Lanjutan |
| F22 | asset_maintenance_records | LOCAL | MVP Lanjutan |
| F23 | asset_maintenance_costs | LOCAL | MVP Lanjutan |

## 3. Konvensi fisik umum

Semua tabel memiliki PK id TEXT UUID dan business_id TEXT NOT NULL, candidate key UNIQUE(business_id,id), serta tenant-aware composite FK. FK transaksi/histori RESTRICT. CHECK semua kuantitas >0 untuk movement/allocation/usage; quantity_difference boleh negatif pada adjustment detail. Harga/biaya Rupiah INTEGER nonnegative. Status dan flag dibatasi CHECK. Indeks semua FK child wajib; finalisasi tambahan mengikuti DAO/query.

## 4. Kontrak fisik per tabel

### F1 inventory_categories
Kolom: id, business_id, category_code, category_name, description?, status, created_at, updated_at. UNIQUE business/id dan business/category_code. CHECK status ACTIVE/INACTIVE; code/name tidak kosong. Kategori yang telah direferensikan tidak dihapus.

### F2 inventory_items
Kolom: id, business_id, category_id, item_code, item_name, base_unit_code, minimum_stock, track_expiry, track_batch, status, created_at, updated_at. UNIQUE business/id dan business/item_code. FK nullable/required category sesuai DD ke F1 tenant-aware. CHECK minimum_stock>=0; track_expiry/track_batch 0/1; status ACTIVE/INACTIVE. base_unit_code tidak boleh diubah setelah ada movement; unit conversion factor belum dikunci (DEC-OPEN-05).

### F3 inventory_movements
Kolom: id, business_id, inventory_item_id, movement_type, quantity, direction, source_purchase_receipt_item_id?, source_inventory_usage_item_id?, source_stocktake_item_id?, source_adjustment_item_id?, unit_cost_snapshot?, created_by_user_id, created_at. UNIQUE business/id. FK item F2, nullable sources F10/F5/F13/F15, actor A2; semua tenant-aware. CHECK quantity>0; movement_type IN/OUT/ADJUSTMENT; direction IN/OUT; source harus tepat satu dari empat FK. CHECK konsistensi source/type/direction: accepted receipt=IN, usage=OUT, stocktake/adjustment arah sesuai delta. Partial UNIQUE per source FK ketika non-NULL memastikan satu source hanya membuat satu movement. Append-only. Perubahan stok dan movement dibuat atomik; saldo negatif ditolak.

### F4 inventory_usages
Kolom: id, business_id, usage_number, usage_type, order_id?, maintenance_record_id?, usage_date, notes?, created_by_user_id, created_at. UNIQUE business/id dan business/usage_number. FK B10 order nullable, F22 maintenance nullable, A2 actor. CHECK usage_type OPERATIONAL/PRODUCTION/MAINTENANCE; OPERATIONAL: kedua target NULL; PRODUCTION: order_id wajib, maintenance NULL; MAINTENANCE: maintenance_record_id wajib, order NULL. Target tenant-aware.

### F5 inventory_usage_items
Kolom: id, business_id, usage_id, inventory_item_id, quantity, unit_cost_snapshot?, total_cost_snapshot?, created_at. UNIQUE business/id. FK F4/F2 tenant-aware. CHECK quantity>0; unit_cost_snapshot/total_cost_snapshot >=0 bila ada; total cost konsisten dengan quantity × snapshot cost menurut aturan rounding integer. Simpan detail dan F3 OUT movement atomik; semua item gagal berarti seluruh usage rollback.

### F6 suppliers
Kolom: id, business_id, supplier_code, supplier_name, phone?, address?, notes?, status, created_at, updated_at. UNIQUE business/id dan business/supplier_code. CHECK status ACTIVE/INACTIVE; supplier yang direferensikan dinonaktifkan.

### F7 inventory_purchases
Kolom: id, business_id, purchase_number, supplier_id, purchase_date, total_amount, received_status, payment_status, notes?, created_by_user_id, created_at, updated_at. UNIQUE business/id dan business/purchase_number. FK F6 supplier dan A2 actor tenant-aware. CHECK total_amount>=0; received_status NOT_RECEIVED/PARTIAL/COMPLETE; payment_status UNPAID/PARTIAL/PAID. Status derived from F10 receipt quantities and D20/F11 allocations; not freely edited. Purchase tidak menambah stok.

### F8 inventory_purchase_items
Kolom: id, business_id, purchase_id, inventory_item_id, item_name_snapshot, ordered_quantity, base_unit_quantity, unit_cost, line_total, package_conversion_snapshot?, created_at. UNIQUE business/id; FK F7/F2 tenant-aware. CHECK ordered_quantity>0, base_unit_quantity>0, unit_cost>=0, line_total>=0. Snapshot item/unit/conversion and price immutable after receipt; conversion formula still depends DEC-OPEN-05.

### F9 inventory_purchase_receipts
Kolom: id, business_id, receipt_number, purchase_id, received_at, received_by_user_id, notes?, created_at. UNIQUE business/id and business/receipt_number. FK F7/A2 tenant-aware. One purchase can have multiple receipts. Receipt header only; stock is not increased until accepted F10 items and F3 movements post.

### F10 inventory_purchase_receipt_items
Kolom: id, business_id, receipt_id, purchase_item_id, received_quantity, unit_cost_snapshot, condition_status, batch_reference?, expiry_date?, created_at. UNIQUE business/id and UNIQUE(business_id,receipt_id,purchase_item_id). FK F9/F8 tenant-aware. CHECK received_quantity>0; unit_cost_snapshot>=0; condition_status ACCEPTED/REJECTED/PARTIAL. Accepted quantity only creates F3 IN. Rejected quantity creates no available stock. Cumulative accepted+rejected receipt quantity cannot exceed ordered quantity without an explicit approved over-delivery exception. Batch/expiry required when parent F2 track flags enabled.

### F11 inventory_purchase_payments
Kolom: id, business_id, purchase_id, supplier_payment_id, allocated_amount, created_at. UNIQUE business/id. FK F7 purchase and D20 supplier_payments tenant-aware. CHECK allocated_amount>0. One supplier payment may allocate across purchases; aggregate allocation <= D20 payment amount; purchase payment status derived from allocations. Does not create D7/D8 posting.

### F12 stocktakes
Kolom: id, business_id, stocktake_number, status, started_at, completed_at?, created_by_user_id, approved_by_user_id?, notes?, created_at. UNIQUE business/id and business/stocktake_number. FK A2 actors. CHECK status DRAFT/COUNTING/REVIEW/COMPLETED/CANCELLED; completed_at required for COMPLETED. Stocktake has stable cutoff/snapshot reference; cannot overwrite movement history.

### F13 stocktake_items
Kolom: id, business_id, stocktake_id, inventory_item_id, system_quantity_snapshot, physical_quantity?, difference_quantity?, counted_by_user_id?, counted_at?, notes?. UNIQUE business/id and UNIQUE(business_id,stocktake_id,inventory_item_id). FK F12/F2/A2 tenant-aware. CHECK snapshot>=0; physical>=0 when set; difference=physical-snapshot. Current DD does not expose an explicit snapshot_at or movement watermark on F12/F13; add a stable snapshot cutoff field or define equivalent immutable sequence watermark before DDL. Final delta must account for movements posted after that cutoff before adjustment. Count values are immutable after stocktake finalization; correction via new stocktake/adjustment.

### F14 inventory_adjustments
Kolom: id, business_id, adjustment_number, adjustment_type, reason, status, created_by_user_id, approved_by_user_id?, created_at, approved_at?. UNIQUE business/id and business/adjustment_number. FK A2 actors. CHECK type CORRECTION/DAMAGE/LOSS/FOUND/OTHER; status DRAFT/APPROVED/REJECTED. Approval required before F15/F3 movement posts. Approved adjustment immutable; correction via new adjustment.

### F15 inventory_adjustment_items
Kolom: id, business_id, adjustment_id, inventory_item_id, quantity_difference, unit_cost_snapshot?, created_at. UNIQUE business/id; FK F14/F2 tenant-aware. CHECK quantity_difference !=0; cost snapshot>=0. Approved delta creates one F3 ADJUSTMENT movement; source unique prevents duplicate posting. Total stock never negative.

### F16 inventory_stock_batches
Kolom: id, business_id, inventory_item_id, batch_number, manufactured_at?, received_at, expiry_date?, initial_quantity, unit_cost_snapshot?, status, created_at. UNIQUE business/id and UNIQUE(business_id,inventory_item_id,batch_number). FK F2 tenant-aware. CHECK initial_quantity>0; status ACTIVE/EXPIRED/DEPLETED/BLOCKED; expiry>received when both known. Batch remaining derived from F17 allocations/movements, not manually edited.

### F17 inventory_batch_allocations
Kolom: id, business_id, inventory_movement_id, stock_batch_id, allocated_quantity, created_at. UNIQUE business/id. FK F3/F16 tenant-aware. UNIQUE(business_id,inventory_movement_id,stock_batch_id) to prevent duplicate movement/batch rows. CHECK allocated_quantity>0. Aggregate allocation for a movement equals absolute movement quantity when batch tracking is enabled; cannot exceed remaining batch stock. FEFO ordering, no expired/blocked batch, atomic decrement. This table is owned by F (DEC-OPEN-14).

### F18 asset_categories
Kolom: id, business_id, category_code, category_name, description?, status, created_at. UNIQUE business/id and business/category_code. CHECK status ACTIVE/INACTIVE.

### F19 business_assets
Kolom: id, business_id, asset_category_id, asset_code, asset_name, brand?, model?, serial_number?, purchase_date?, purchase_cost?, warranty_until?, asset_status, location_description?, created_at, updated_at. UNIQUE business/id and business/asset_code; serial uniqueness only if business policy explicitly requires it. FK F18 tenant-aware. CHECK purchase_cost>=0; asset_status ACTIVE/DAMAGED/MAINTENANCE/DISPOSED. Asset history not deleted.

### F20 asset_incidents
Kolom: id, business_id, asset_id, incident_type, description, severity, status, reported_by_user_id, reported_at, resolved_at?, created_at. UNIQUE business/id. FK F19/A2 tenant-aware. CHECK incident_type DAMAGE/FAILURE/LOST/OTHER; severity LOW/MEDIUM/HIGH/CRITICAL; status OPEN/IN_PROGRESS/RESOLVED/CLOSED. resolved_at required for RESOLVED/CLOSED. Foto melalui G attachments.

### F21 asset_maintenance_schedules
Kolom: id, business_id, asset_id, schedule_name, maintenance_interval_type, interval_value, next_due_at?, last_completed_at?, is_enabled, created_at, updated_at. UNIQUE business/id. FK F19 tenant-aware. CHECK type DAYS/WEEKS/MONTHS/USAGE_BASED; interval_value>0; is_enabled 0/1. USAGE_BASED membutuhkan meter/counter yang belum didefinisikan; fitur itu tetap deferred.

### F22 asset_maintenance_records
Kolom: id, business_id, asset_id, schedule_id?, incident_id?, maintenance_type, description, performed_by?, started_at?, completed_at?, status, created_by_user_id, created_at. UNIQUE business/id. FK F19, F21 nullable, F20 nullable, A2 actor; tenant-aware. CHECK maintenance_type PREVENTIVE/CORRECTIVE/INSPECTION; status PLANNED/IN_PROGRESS/COMPLETED/CANCELLED; completed_at>=started_at bila keduanya ada.

### F23 asset_maintenance_costs
Kolom: id, business_id, maintenance_record_id, expense_id?, cost_type, description, amount, created_at. UNIQUE business/id. FK F22 dan D10 expenses nullable tenant-aware. CHECK cost_type PARTS/LABOR/SERVICE/OTHER; amount>=0. Bila expense_id terisi, F23 hanya referensi rincian biaya yang telah dicatat D10; jangan buat D7/D8 posting kedua.

## 5. Transaksi lintas-domain

1. Accepted receipt: F10 accepted item + F3 IN movement + optional F16 batch + F17 allocation dalam satu transaksi. Purchase status F7 dihitung ulang.
2. Usage: F4/F5 + F3 OUT + F17 batch allocations satu transaksi; saldo negatif rollback seluruh penggunaan.
3. Stocktake: F12/F13 snapshot, hitung movement setelah cutoff, F14/F15 approval, F3 delta movement atomik.
4. Supplier payment: D20 mencatat cash outflow dan D7/D8; F11 hanya mengalokasikan pembayaran ke F7. Tidak ada posting kedua.
5. Maintenance expense: D10/D11/D7/D8 mencatat pengeluaran; F23 optional link ke D10, tidak mem-post ulang.
6. Order B10 tidak otomatis mengurangi stok. Pemakaian production harus dicatat terpisah dan dapat ditautkan ke order.

## 6. Index minimum kandidat

F1 category_code; F2 item_code/category/status; F3 item/time and four source partial unique indexes; F4 usage_number/type/date; F5 usage/item; F6 supplier_code; F7 purchase_number/supplier/date/status; F8 purchase/item; F9 receipt_number/purchase/date; F10 receipt/purchase_item unique; F11 purchase/supplier_payment; F12 stocktake_number/status; F13 stocktake/item unique; F14 adjustment_number/status; F15 adjustment/item; F16 item/batch unique and expiry/status; F17 movement/batch unique as required; F18 category_code; F19 asset_code/status; F20 asset/status/reported_at; F21 asset/next_due; F22 asset/status/completed_at; F23 maintenance_record/expense_id. Verify via DAO and EXPLAIN QUERY PLAN.

## 7. Temuan audit

| ID | Temuan | Status |
|---|---|---|
| F-SCOPE-01 | Ringkasan Master Table Inventory menyatakan F1–F23 seluruhnya MVP Lanjutan; bagian 8.32 Data Dictionary lama menyebut kategori/master/mutasi stok sebagai MVP Inti | DOCUMENT CONFLICT — use current inventory classification pending formal correction |
| F-UNIT-02 | DEC-OPEN-05 unit conversion remains OPEN; do not assume conversion factors/rounding | OPEN |
| F-COST-03 | DEC-OPEN-04 FIFO vs weighted average remains OPEN; do not freeze valuation algorithm | OPEN |
| F-MOVE-04 | F3 exact-one-of-four source and unique posting needs executable constraints/tests | TECH-VERIFY OPEN |
| F-RECEIPT-05 | Partial receipts, rejected quantity, and over-delivery approval need aggregate atomic tests | REQUIREMENT |
| F-STOCKTAKE-06 | F12/F13 do not currently define an explicit snapshot timestamp or movement sequence watermark; add a deterministic cutoff before DDL | OPEN — schema gap |
| F-BATCH-07 | FEFO allocations must sum to movement and prevent expired/blocked/negative stock | REQUIREMENT |
| F-FINANCE-08 | D20 supplier payment/F11 allocations and F23/D10 expense linkage must not double-post | CROSS-DOMAIN REQUIREMENT |
| F-ASSET-09 | USAGE_BASED maintenance schedule lacks meter/counter data definition | OPEN — defer usage-based mode |

**Klasifikasi:** bagian 8.32 Data Dictionary bertentangan dengan ringkasan audit inventory yang lebih baru. Jangan mengubah klasifikasi MVP berdasarkan catatan lama tanpa memperbarui sumber kanonis dan roadmap secara bersamaan.

## 8. Acceptance TECH-VERIFY

Uji tenant-negative FK, exact-one-source F3, unique source movement, stock nonnegative, receipt partial/reject/over-delivery, unit snapshots, usage rollback, stocktake cutoff/reconciliation, adjustment approval, batch FEFO, expired/blocked rejection, asset maintenance, duplicate supplier payment posting, D10/F23 no-double-expense, migration preservation, schema export, and physical device performance. Tidak ada TECH-VERIFIED sebelum executable schema dan test evidence tersedia.

**Putusan:** kontrak fisik kandidat Domain F tersedia untuk review. DEC-OPEN-04/05 tetap terbuka; tidak ada DDL, Room, migration, build, atau test yang dibuat/dijalankan.

## Addendum finalisasi teknis — DOC-036 (11 Desember 2026)

DOC-036 `docs/TECHNICAL_FINALIZATION_DECISIONS_A-H.md` dan DEC-107–115 pada Decision Register adalah keputusan teknis terbaru dan mengesampingkan status residual yang lebih lama pada dokumen ini bila berbeda.

**Status:** Movement sequence dan stocktake watermark ditetapkan; costing/unit conversion tetap OPEN dan seluruh F MVP Lanjutan; TECH-VERIFY OPEN. Spesifikasi keputusan tidak sama dengan DDL/migration/runtime TECH-VERIFY. Tidak ada implementasi atau pengujian yang diklaim dari addendum dokumentasi ini.
