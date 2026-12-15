> **STATUS: DOKUMEN HISTORIS / SUDAH DIGANTIKAN.** Gunakan [Master Table Inventory](./MASTER_TABLE_INVENTORY.md) sebagai otoritas identitas, ownership, klasifikasi LOCAL/SERVER dan baseline terkini: 178 identitas fisik pada baseline historis (146 LOCAL + 32 SERVER; 177 nama berbeda); lihat addendum DEC-156 untuk spesifikasi C16 yang belum diimplementasikan. ERD konseptual terkini ada pada [ERD Induk Final](./ERD_INDUK_FINAL.md). Daftar 171 tabel pada file ini adalah snapshot historis lama; jangan gunakan untuk menentukan cakupan implementasi atau membuat tabel baru.

# Inventaris Database A–H

**Status:** inventaris kerja hasil rekonsiliasi pembahasan; bukan DDL final.  
**Total:** 171 tabel — 139 lokal Android dan 32 server pusat.  
**Catatan:** klasifikasi MVP per tabel belum dibekukan. Jumlah tabel bukan berarti seluruhnya dibangun pada MVP.

## Domain A — Identitas dan pengguna (7 lokal)

1. `businesses`
2. `users`
3. `user_permissions`
4. `user_sessions`
5. `registered_devices`
6. `audit_logs`
7. `onboarding_progress`

## Domain B — Pelanggan, CRM, layanan, pesanan (15 lokal)

1. `customers`
2. `customer_notes`
3. `customer_preferences`
4. `customer_follow_ups`
5. `customer_consents`
6. `service_categories`
7. `services`
8. `service_variants`
9. `service_additional_fees`
10. `orders`
11. `order_items`
12. `order_adjustments`
13. `order_revisions`
14. `order_work_groups`
15. `order_work_group_items`

## Domain C — Produksi, QC, serah terima, insiden (15 lokal)

1. `production_workflows`
2. `production_stages`
3. `order_item_production_stages`
4. `production_stage_events`
5. `tasks`
6. `task_assignees`
7. `quality_checks`
8. `quality_check_findings`
9. `order_handovers`
10. `order_handover_items`
11. `incidents`
12. `incident_events`
13. `storage_locations`
14. `order_item_storage`
15. `rework_jobs`

## Domain D — Keuangan (21 lokal)

1. `financial_accounts`
2. `payment_methods`
3. `payments`
4. `payment_order_allocations`
5. `payment_deposit_allocations`
6. `payment_credit_allocations`
7. `financial_transactions`
8. `account_transactions`
9. `expense_categories`
10. `expenses`
11. `expense_payment_allocations`
12. `refunds`
13. `receivables`
14. `receivable_write_offs`
15. `customer_deposits`
16. `customer_deposit_transactions`
17. `customer_deposit_transfers`
18. `customer_credits`
19. `customer_credit_transactions`
20. `supplier_payments`
21. `account_transfers`

**Catatan rekonsiliasi:** penggunaan deposit/kredit untuk pelunasan bukan penerimaan kas baru. Nama dan relasi dua tabel alokasi deposit/kredit di atas masih perlu dicocokkan dengan keputusan settlement terakhir sebelum DDL dibekukan. Pembayaran pemasok harus terhubung dengan alokasi pembelian tanpa menggandakan pergerakan kas.

## Domain E — Membership, loyalitas, mitra parfum, promosi (27: 25 lokal, 2 server)

### Lokal (25)

1. `membership_programs`
2. `membership_tiers`
3. `customer_memberships`
4. `membership_tier_history`
5. `customer_loyalty_programs`
6. `customer_point_lots`
7. `customer_point_transactions`
8. `customer_rewards`
9. `customer_reward_redemptions`
10. `customer_point_redemption_allocations`
11. `perfume_partner_profiles`
12. `partner_credit_lots`
13. `partner_credit_transactions`
14. `partner_credit_usage_allocations`
15. `partner_point_lots`
16. `partner_point_transactions`
17. `partner_credit_exchange_requests`
18. `partner_credit_exchange_allocations`
19. `partner_rewards` (cache lokal)
20. `partner_reward_redemptions`
21. `partner_point_redemption_allocations`
22. `promotions`
23. `promotion_audiences`
24. `customer_segments`
25. `promotion_communications`

### Server pusat (2)

1. `partner_program_rules`
2. `central_partner_rewards`

**Catatan:** sumber kebenaran program mitra dan ledger kredit/poin berada di server pusat. Cache lokal tidak boleh menjadi otoritas saldo. `partner_rewards` merupakan cache dari `central_partner_rewards`.

## Domain F — Persediaan, pembelian, pemasok, aset (23 lokal)

1. `inventory_categories`
2. `inventory_items`
3. `inventory_movements`
4. `inventory_usages`
5. `inventory_usage_items`
6. `suppliers`
7. `inventory_purchases`
8. `inventory_purchase_items`
9. `inventory_purchase_receipts`
10. `inventory_purchase_receipt_items`
11. `inventory_purchase_payments`
12. `stocktakes`
13. `stocktake_items`
14. `inventory_adjustments`
15. `inventory_adjustment_items`
16. `inventory_stock_batches`
17. `inventory_batch_allocations`
18. `asset_categories`
19. `business_assets`
20. `asset_incidents`
21. `asset_maintenance_schedules`
22. `asset_maintenance_records`
23. `asset_maintenance_costs`

**Catatan:** `inventory_movements` adalah sumber kebenaran pergerakan stok. Penerimaan barang yang disetujui menambah stok; dokumen pembelian saja tidak. Relasi `supplier_payments` dan `inventory_purchase_payments` harus mencegah pencatatan kas ganda.

## Domain G — Pengaturan, dokumen, pengingat, lampiran, backup (25 lokal)

1. `business_settings`
2. `business_setting_versions`
3. `document_number_sequences`
4. `receipt_templates`
5. `receipt_template_versions`
6. `receipt_documents`
7. `reminder_rules`
8. `reminder_instances`
9. `reminder_delivery_attempts`
10. `notifications`
11. `notification_delivery_logs`
12. `message_templates`
13. `communication_logs`
14. `attachments`
15. `order_attachments`
16. `incident_attachments`
17. `payment_attachments`
18. `asset_attachments`
19. `maintenance_attachments`
20. `attachment_revisions`
21. `backup_jobs`
22. `backup_files`
23. `restore_jobs`
24. `export_jobs`
25. `data_export_files`

**Catatan:** `communication_logs` adalah catatan komunikasi utama. `promotion_communications` menghubungkan promosi ke komunikasi, bukan menduplikasi isi/status pesan. File lampiran berada di luar database; database menyimpan metadata dan relasi.

## Domain H — Registrasi, paket, lisensi, admin, persetujuan, sinkronisasi (38: 8 lokal, 30 server)

### Lokal Android (8)

1. `business_registration_requests`
2. `license_cache`
3. `central_approval_request_queue`
4. `sync_operations`
5. `sync_cursors`
6. `sync_conflicts`
7. `central_announcement_cache`
8. `announcement_acknowledgement_queue`

### Server pusat (30)

1. `business_registrations`
2. `business_registration_services`
3. `central_businesses`
4. `subscription_packages`
5. `package_features`
6. `package_feature_assignments`
7. `business_subscriptions`
8. `subscription_history`
9. `package_addons`
10. `business_addon_subscriptions`
11. `business_feature_entitlements`
12. `manual_feature_grants`
13. `trial_policies`
14. `business_trials`
15. `subscription_invoices`
16. `subscription_invoice_items`
17. `subscription_payments`
18. `business_licenses`
19. `central_devices`
20. `device_license_bindings`
21. `license_claims`
22. `central_admin_users`
23. `central_admin_sessions`
24. `central_admin_audit_logs`
25. `central_approval_requests`
26. `central_approval_decisions`
27. `sync_events`
28. `central_announcements`
29. `announcement_targets`
30. `central_announcement_acknowledgements`

**Catatan:** data pusat menjadi sumber kebenaran untuk registrasi, paket, langganan, lisensi, persetujuan, sinkronisasi, dan pengumuman. Tabel lokal merupakan cache, antrean, atau outbox; status lokal pending tidak sama dengan persetujuan server.

## Ringkasan jumlah

| Domain | Lokal | Server | Total |
|---|---:|---:|---:|
| A | 7 | 0 | 7 |
| B | 15 | 0 | 15 |
| C | 15 | 0 | 15 |
| D | 21 | 0 | 21 |
| E | 25 | 2 | 27 |
| F | 23 | 0 | 23 |
| G | 25 | 0 | 25 |
| H | 8 | 30 | 38 |
| **Total** | **139** | **32** | **171** |

## Status dan batas penggunaan

1. Daftar ini adalah inventaris nama tabel, bukan definisi kolom atau DDL.
2. Tidak semua 171 tabel masuk MVP inti.
3. Klasifikasi per tabel masih memerlukan rekonsiliasi; jangan menurunkan keputusan implementasi hanya dari jumlah tabel.
4. Perubahan nama tabel harus dicatat dan ditelusuri ke ERD, spesifikasi fisik, migration, dan kode.
5. Jangan menambah atau menghapus tabel hanya untuk menutupi konflik relasi sebelum memeriksa model yang telah ada.

## Addendum baseline setelah DEC-156 — 15 Desember 2026

Master Table Inventory mencatat 178 identitas implementasi terdahulu. Dengan spesifikasi C16 order_handover_cancellations, rencana baseline menjadi 179 identitas (147 LOCAL + 32 SERVER; 178 nama berbeda). Domain C menjadi 16 identitas. C16 adalah specification-only dan belum boleh dianggap ada pada database aktif sampai migration v10→v11 diimplementasikan serta diverifikasi.


**Koreksi status 15 Desember 2026:** C16 telah menjadi tabel Room v11 pada commit `06ca833698151a295256113654a1daaa6d8a6e4a`; CI #710 SUCCESS. Ini tidak menggantikan uji upgrade database v10 nyata pada tablet.