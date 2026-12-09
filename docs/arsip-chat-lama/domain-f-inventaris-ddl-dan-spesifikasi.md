20.11.9.23 — Spesifikasi Fisik Domain F: Inventaris, Stok, Pembelian, Pemasok, Stocktake, dan Aset Usaha

## Ruang lingkup dan prinsip

23 tabel. Domain F mencatat barang, kuantitas, pergerakan stok, pembelian, penerimaan, pemasok, stocktake, dan aset. Domain D mencatat kewajiban/pembayaran/arus uang. Satu kejadian dapat memiliki catatan pada dua domain, tetapi keduanya tidak boleh menggandakan sumber kebenaran.

## Inventaris tabel (23)

| ID | Tabel | Kolom utama |
|---|---|---|
| F-01 | inventory_categories | id, business_id, category_code, category_name, category_description, parent_category_id, category_type, is_active, created_at, updated_at |
| F-02 | inventory_items | id, business_id, category_id, item_code, item_name, item_description, base_unit, purchase_unit, conversion_factor, minimum_stock, maximum_stock, reorder_quantity, average_unit_cost, is_stock_tracked, is_active, created_at, updated_at |
| F-03 | inventory_movements | id, business_id, inventory_item_id, movement_type, direction, quantity_base_unit, unit_cost, total_cost, source_type, source_id, batch_id, idempotency_key, reason, created_by, created_at |
| F-04 | inventory_usages | id, business_id, usage_number, usage_type, order_id, usage_date, usage_status, usage_notes, created_by, posted_at, created_at |
| F-05 | inventory_usage_items | id, business_id, usage_id, inventory_item_id, quantity_base_unit, unit_cost_snapshot, total_cost_snapshot, notes, created_at |
| F-06 | suppliers | id, business_id, supplier_code, supplier_name, contact_person, phone, email, address, tax_identifier, supplier_notes, is_active, created_at, updated_at |
| F-07 | inventory_purchases | id, business_id, purchase_number, supplier_id, supplier_name_snapshot, supplier_invoice_number, purchase_date, expected_delivery_date, purchase_status, subtotal_amount, discount_amount, additional_cost_amount, grand_total_amount, currency_code, payment_terms_snapshot, notes, created_by, created_at, updated_at |
| F-08 | inventory_purchase_items | id, business_id, purchase_id, inventory_item_id, item_name_snapshot, purchase_quantity, purchase_unit_snapshot, conversion_factor_snapshot, ordered_base_quantity, unit_price, discount_amount, line_total, notes, created_at |
| F-09 | inventory_purchase_receipts | id, business_id, purchase_id, receipt_number, receipt_date, supplier_delivery_reference, receipt_status, received_by, notes, posted_at, created_at |
| F-10 | inventory_purchase_receipt_items | id, business_id, receipt_id, purchase_item_id, inventory_item_id, received_quantity_base, accepted_quantity_base, rejected_quantity_base, unit_cost_snapshot, batch_id, quality_notes, created_at |
| F-11 | inventory_purchase_payments | id, business_id, purchase_id, payment_id, allocated_amount, allocation_status, created_at |
| F-12 | stocktakes | id, business_id, stocktake_number, stocktake_date, stocktake_status, scope_snapshot, started_by, reviewed_by, posted_by, notes, created_at, posted_at |
| F-13 | stocktake_items | id, business_id, stocktake_id, inventory_item_id, system_quantity_snapshot, physical_quantity, variance_quantity, variance_reason, counted_by, counted_at, created_at |
| F-14 | inventory_adjustments | id, business_id, adjustment_number, adjustment_type, source_stocktake_id, adjustment_status, adjustment_reason, requested_by, approved_by, posted_at, created_at |
| F-15 | inventory_adjustment_items | id, business_id, adjustment_id, inventory_item_id, previous_quantity, adjusted_quantity, variance_quantity, unit_cost_snapshot, total_value, reason, created_at |
| F-16 | inventory_stock_batches | id, business_id, inventory_item_id, batch_number, supplier_batch_reference, purchase_receipt_item_id, manufactured_at, expires_at, received_quantity, remaining_quantity, unit_cost, batch_status, created_at |
| F-17 | inventory_batch_allocations | id, business_id, batch_id, inventory_item_id, inventory_movement_id, source_type, source_id, allocated_quantity, created_at |
| F-18 | asset_categories | id, business_id, category_code, category_name, category_description, is_active, created_at |
| F-19 | business_assets | id, business_id, asset_category_id, asset_code, asset_name, asset_description, serial_number, brand, model, purchase_date, purchase_cost, warranty_until, asset_location, asset_condition, asset_status, supplier_id, notes, created_at, updated_at |
| F-20 | asset_incidents | id, business_id, asset_id, incident_number, incident_type, incident_description, severity, reported_by, reported_at, incident_status, resolved_at, resolution_notes, created_at |
| F-21 | asset_maintenance_schedules | id, business_id, asset_id, schedule_name, maintenance_type, interval_type, interval_value, last_maintenance_at, next_maintenance_at, reminder_before_days, is_enabled, created_at |
| F-22 | asset_maintenance_records | id, business_id, asset_id, schedule_id, incident_id, maintenance_number, maintenance_type, maintenance_date, maintenance_description, performed_by, maintenance_status, next_due_at, notes, created_at |
| F-23 | asset_maintenance_costs | id, business_id, maintenance_record_id, cost_type, cost_description, quantity, unit_cost, total_cost, expense_id, created_at |

## Relasi utama

- inventory_items → inventory_categories; inventory_movements → inventory_items.
- inventory_usages → orders (opsional); inventory_usage_items → usages dan inventory_items.
- inventory_purchases → suppliers; purchase_items → purchases dan inventory_items.
- purchase_receipts → purchases; receipt_items → receipts dan purchase_items.
- inventory_purchase_payments → purchases dan payments Domain D.
- stocktake_items → stocktakes dan inventory_items; inventory_adjustments → stocktakes; adjustment_items → adjustments dan inventory_items.
- inventory_stock_batches → inventory_items; inventory_batch_allocations → batches dan inventory_movements.
- business_assets → asset_categories dan suppliers; asset_incidents → assets.
- asset_maintenance_schedules → assets; maintenance_records → assets/schedules/incidents; maintenance_costs → maintenance_records dan expenses Domain D.
- Semua relasi lintas domain harus menyertakan business_id untuk tenant isolation.

## Aturan stok, pembelian, dan biaya

1. inventory_movements adalah ledger pergerakan kuantitas; saldo stok merupakan proyeksi dari movement, bukan angka yang boleh diubah tanpa jejak.
2. Satuan dasar ditetapkan per barang. Pembelian dapat memakai satuan berbeda, tetapi conversion_factor_snapshot disimpan pada detail pembelian agar nilai historis tidak berubah jika konfigurasi master diubah.
3. Kuantitas stok disimpan dalam unit dasar; berat/volume menggunakan integer unit terkecil yang disepakati (gram/ml), hindari floating point.
4. Penerimaan dapat parsial dan beberapa kali. Kuantitas diterima harus terurai menjadi diterima layak dan ditolak; barang rusak tidak menambah stok layak.
5. Pembatalan pembelian yang belum diterima tidak membuat movement stok.
6. Pemakaian barang untuk order dan operasional umum harus terdokumentasi. Posting ulang tidak boleh mengurangi stok dua kali.
7. Stok tidak boleh negatif kecuali ada kebijakan eksplisit yang disetujui; baseline aman adalah menolak transaksi yang membuat stok negatif.
8. Batch dapat memiliki tanggal kedaluwarsa dan alokasi harus menghormati kebijakan FEFO bila relevan.
9. Stocktake menyimpan snapshot stok sistem dan hitungan fisik; selisih diproses melalui adjustment yang memiliki alasan dan persetujuan.
10. Pembayaran pemasok dicatat pada Domain D. Domain F menghubungkan pembelian dengan pembayaran melalui inventory_purchase_payments; jangan membuat ledger kas kedua.
11. Biaya perawatan aset dapat mengacu ke expense Domain D, tidak membuat pengeluaran ganda.
12. Idempotency key pada movement/operasi mencegah stok terpotong dua kali ketika retry atau aplikasi offline.

## Constraint dan indeks minimum

- inventory_categories UNIQUE kode kategori per usaha; inventory_items UNIQUE kode barang per usaha.
- inventory_movements UNIQUE idempotency_key.
- inventory_usages UNIQUE usage_number; inventory_usage_items quantity positif.
- suppliers UNIQUE supplier_code; inventory_purchases UNIQUE purchase_number.
- purchase items: kuantitas/harga tidak negatif; receipt UNIQUE receipt_number.
- receipt items: received_quantity_base = accepted_quantity_base + rejected_quantity_base.
- inventory_purchase_payments menjaga keunikan relasi pembelian/pembayaran yang valid.
- stocktakes UNIQUE stocktake_number; stocktake_items UNIQUE barang per stocktake.
- inventory_adjustments UNIQUE adjustment_number; adjustment variance harus konsisten.
- inventory_stock_batches UNIQUE batch per barang jika batch number tersedia; batch allocation tidak melebihi kuantitas sumber.
- asset_categories UNIQUE category_code; business_assets UNIQUE asset_code; asset_incidents UNIQUE incident_number.
- Maintenance interval harus positif; maintenance record UNIQUE maintenance_number; total biaya tidak negatif.
- Indeks tambahan: (business_id, inventory_item_id, created_at) untuk movement; (business_id, supplier_id, purchase_date) untuk purchase; (business_id, purchase_id, purchase_status) untuk purchase/receipt; (business_id, expires_at, batch_status) untuk batch; (business_id, asset_id, maintenance_date) untuk maintenance.

## Kriteria penerimaan

- Membuat kategori/barang dan menambah stok awal.
- Menerima pembelian dalam satu atau beberapa tahap.
- Menolak sebagian barang rusak.
- Membatalkan pembelian yang belum diterima.
- Menggunakan bahan untuk order dan operasional umum.
- Stok tidak negatif dan retry tidak mengurangi stok dua kali.
- Stocktake, persetujuan adjustment, dan histori movement dapat ditelusuri.
- Mencatat aset, kerusakan, jadwal/perawatan, serta biaya tanpa menggandakan expense.
- Menutup aplikasi saat transaksi stok dan memastikan konsistensi setelah dibuka kembali.
- Backup/restore mempertahankan stok dan dokumen pembelian.

## Status arsip

Spesifikasi fisik Domain F dipulihkan dari transkrip. Ini bukan DDL final atau migration. Satuan dasar, konversi, batch/FEFO, relasi pembayaran pemasok, dan strategi ledger stok tetap harus direkonsiliasi sebelum DDL dibekukan.