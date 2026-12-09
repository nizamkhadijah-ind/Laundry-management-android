# Master Table Inventory — Zamira Wash

**Status: OPEN — master kerja rekonsiliasi, belum disahkan sebagai inventaris final.**
**Basis pemeriksaan:** `ERD_INDUK_FINAL.md` dan `DATA_DICTIONARY_FINAL.md` pada `main`, serta audit sumber transkrip 36 percakapan.

## 1. Aturan pencatatan
- Satu baris = satu nama tabel fisik unik. ID/domain ganda dicatat dalam satu baris dan wajib diselesaikan; tidak otomatis menjadi dua tabel.
- Domain kandidat dan ID DD ditampilkan persis sesuai entri Data Dictionary. Jika satu nama memiliki beberapa ID, seluruh ID dicantumkan.
- Database kandidat berasal dari ERD; untuk nama yang tidak ada di ERD, lokasi berasal dari kelompok DD (A–G lokal; H1–H6 lokal; H7–H38 server) dan tetap perlu sinkronisasi.
- Keberadaan definisi di DD tidak berarti definisi kolom, PK/FK, indeks, dan constraint sudah lengkap atau lolos audit.
- Status persetujuan tidak disimpulkan dari pesan assistant atau jawaban singkat “Lanjut”. Perlu jejak persetujuan eksplisit pengguna.
- Master ini bukan DDL dan tidak boleh langsung digunakan untuk membuat Room schema, SQL migration, atau database server.

## 2. Ringkasan hasil ekstraksi
| Ukuran | Hasil |
|---|---:|
| Nama unik pada daftar rinci ERD | 165 |
| Nama unik pada Data Dictionary | 169 |
| Nama unik gabungan (master kerja) | 172 |
| Tabel lokal pada ERD (nama unik) | 134 |
| Tabel server pada ERD (nama unik) | 31 |
| ID/entri bernomor yang ditemukan di DD (termasuk pengulangan ID) | 181 |
| ID unik pada DD | 173 |

**Catatan angka:** hasil gabungan yang benar dari ekstraksi saat ini adalah 172 nama unik. Ini adalah union ERD + DD, bukan pernyataan bahwa 172 tabel sudah disetujui final. Angka 171 pada versi awal file ini adalah kesalahan ekstraksi heading DD yang melewatkan entri tanpa format heading Markdown; koreksi ini menggantinya.

## 3. Master inventory — 172 nama unik

| No. | Nama tabel | Domain/ID Data Dictionary | Database kandidat | ERD rinci | DD | Definisi kolom | Relasi & constraint | Sumber transkrip | Persetujuan pengguna | Status |
|---:|---|---|---|---|---|---|---|---|---|---|
| 1 | `audit_logs` | A6 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain A; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 2 | `business_setting_versions` | A9, G2 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain A/G; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — konflik domain/lokasi |
| 3 | `business_settings` | A8, G1 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain A/G; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — konflik domain/lokasi |
| 4 | `businesses` | A1 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain A; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 5 | `document_number_sequences` | A10, G3 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain A/G; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — konflik domain/lokasi |
| 6 | `onboarding_progress` | A7 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain A; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 7 | `registered_devices` | A5 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain A; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 8 | `user_permissions` | A3 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain A; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 9 | `user_sessions` | A4 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain A; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 10 | `users` | A2 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain A; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 11 | `customer_consents` | B5 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain B; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 12 | `customer_follow_ups` | B4 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain B; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 13 | `customer_notes` | B2 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain B; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 14 | `customer_preferences` | B3 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain B; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 15 | `customers` | B1 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain B; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 16 | `order_adjustments` | B12 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain B; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 17 | `order_items` | B11 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain B; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 18 | `order_revisions` | B13 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain B; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 19 | `order_work_group_items` | B15 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain B; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 20 | `order_work_groups` | B14 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain B; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 21 | `orders` | B10 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain B; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 22 | `service_additional_fees` | B9 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain B; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 23 | `service_categories` | B6 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain B; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 24 | `service_variants` | B8 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain B; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 25 | `services` | B7 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain B; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 26 | `incident_events` | C14 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain C; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 27 | `incidents` | C13 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain C; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 28 | `order_handover_items` | C12 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain C; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 29 | `order_handovers` | C11 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain C; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 30 | `order_item_production_stages` | C3 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain C; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 31 | `order_item_storage` | C10 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain C; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 32 | `production_stage_events` | C4 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain C; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 33 | `production_stages` | C2 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain C; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 34 | `production_workflows` | C1 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain C; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 35 | `quality_check_findings` | C8 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain C; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 36 | `quality_checks` | C7 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain C; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 37 | `rework_jobs` | C15 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain C; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 38 | `storage_locations` | C9 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain C; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 39 | `task_assignees` | C6 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain C; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 40 | `tasks` | C5 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain C; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 41 | `account_transactions` | D8 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain D; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 42 | `account_transfers` | D21 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain D; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 43 | `customer_credit_transactions` | D19, D19 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain D; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 44 | `customer_credits` | D18 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain D; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 45 | `customer_deposit_transactions` | D16 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain D; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 46 | `customer_deposit_transfers` | D17 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain D; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 47 | `customer_deposits` | D15 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain D; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 48 | `expense_categories` | D9 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain D; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 49 | `expense_payment_allocations` | D11 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain D; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 50 | `expenses` | D10 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain D; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 51 | `financial_accounts` | D1 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain D; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 52 | `financial_transactions` | D7 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain D; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 53 | `payment_credit_allocations` | D6 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain D; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 54 | `payment_deposit_allocations` | D5 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain D; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 55 | `payment_methods` | D2 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain D; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 56 | `payment_order_allocations` | D4 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain D; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 57 | `payments` | D3 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain D; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 58 | `receivable_write_offs` | D14 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain D; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 59 | `receivables` | D13 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain D; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 60 | `refunds` | D12 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain D; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 61 | `supplier_payments` | D20 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain D; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 62 | `customer_loyalty_programs` | E5 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain E; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 63 | `customer_memberships` | E3 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain E; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 64 | `customer_point_lots` | E6 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain E; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 65 | `customer_point_redemption_allocations` | E10 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain E; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 66 | `customer_point_transactions` | E7 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain E; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 67 | `customer_reward_redemptions` | E9 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain E; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 68 | `customer_rewards` | E8 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain E; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 69 | `customer_segments` | E25 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain E; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 70 | `membership_programs` | E1 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain E; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 71 | `membership_tier_history` | E4 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain E; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 72 | `membership_tiers` | E2 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain E; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 73 | `partner_credit_exchange_allocations` | E19, E19 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain E; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 74 | `partner_credit_exchange_requests` | E18 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain E; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 75 | `partner_credit_lots` | E13 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain E; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 76 | `partner_credit_transactions` | E14 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain E; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 77 | `partner_credit_usage_allocations` | E15 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain E; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 78 | `partner_point_lots` | E16 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain E; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 79 | `partner_point_redemption_allocations` | E22, E22 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain E; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 80 | `partner_point_transactions` | E17 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain E; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 81 | `partner_program_rules` | E12, H34 | SERVER | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain E/H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — konflik domain/lokasi |
| 82 | `partner_reward_redemptions` | E21 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain E; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 83 | `partner_rewards` | E20 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain E; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 84 | `perfume_partner_profiles` | E11 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain E; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 85 | `promotion_audiences` | E24, E24 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain E; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 86 | `promotion_communications` | E26 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain E; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 87 | `promotions` | E23 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain E; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 88 | `asset_categories` | F18 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain F; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 89 | `asset_incidents` | F20 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain F; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 90 | `asset_maintenance_costs` | F23, F23 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain F; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 91 | `asset_maintenance_records` | F22 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain F; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 92 | `asset_maintenance_schedules` | F21, F21 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain F; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 93 | `business_assets` | F19 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain F; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 94 | `inventory_adjustment_items` | F15 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain F; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 95 | `inventory_adjustments` | F14 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain F; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 96 | `inventory_batch_allocations` | F17 | LOCAL | Tidak | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain F; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — belum ada di ERD rinci |
| 97 | `inventory_categories` | F1 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain F; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 98 | `inventory_items` | F2 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain F; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 99 | `inventory_movements` | F3 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain F; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 100 | `inventory_purchase_items` | F8 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain F; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 101 | `inventory_purchase_payments` | F11 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain F; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 102 | `inventory_purchase_receipt_items` | F10 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain F; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 103 | `inventory_purchase_receipts` | F9 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain F; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 104 | `inventory_purchases` | F7 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain F; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 105 | `inventory_stock_batches` | F16 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain F; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 106 | `inventory_usage_items` | F5 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain F; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 107 | `inventory_usages` | F4 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain F; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 108 | `stocktake_items` | F13 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain F; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 109 | `stocktakes` | F12 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain F; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 110 | `suppliers` | F6 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain F; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 111 | `announcement_acknowledgement_queue` | Belum ada | LOCAL | Ya | Tidak | Tidak ada entri DD | Belum diaudit | Transkrip/arsip belum ditautkan | Belum diverifikasi | OPEN — belum ada entri DD |
| 112 | `app_update_records` | Belum ada | LOCAL | Ya | Tidak | Tidak ada entri DD | Belum diaudit | Transkrip/arsip belum ditautkan | Belum diverifikasi | OPEN — belum ada entri DD |
| 113 | `asset_attachments` | G18 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain G; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 114 | `attachment_revisions` | G20 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain G; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 115 | `attachments` | G14 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain G; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 116 | `backup_files` | G22 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain G; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 117 | `backup_jobs` | G21 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain G; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 118 | `central_announcement_cache` | Belum ada | LOCAL | Ya | Tidak | Tidak ada entri DD | Belum diaudit | Transkrip/arsip belum ditautkan | Belum diverifikasi | OPEN — belum ada entri DD |
| 119 | `communication_logs` | G13 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain G; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 120 | `data_export_files` | G25 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain G; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 121 | `export_jobs` | G24 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain G; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 122 | `incident_attachments` | G16 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain G; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 123 | `maintenance_attachments` | G19 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain G; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 124 | `message_templates` | G12 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain G; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 125 | `notification_delivery_logs` | G11 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain G; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 126 | `notifications` | G10 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain G; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 127 | `order_attachments` | G15 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain G; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 128 | `payment_attachments` | G17 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain G; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 129 | `receipt_documents` | G6 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain G; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 130 | `receipt_template_versions` | G5 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain G; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 131 | `receipt_templates` | G4 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain G; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 132 | `reminder_delivery_attempts` | G9 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain G; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 133 | `reminder_instances` | G8 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain G; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 134 | `reminder_rules` | G7 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain G; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 135 | `restore_jobs` | G23 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain G; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 136 | `announcement_acknowledgements` | H37 | SERVER | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 137 | `announcement_targets` | H36 | SERVER | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 138 | `business_addon_subscriptions` | H16 | SERVER | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 139 | `business_feature_entitlements` | H17 | SERVER | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 140 | `business_licenses` | H24 | SERVER | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 141 | `business_registration_requests` | H1 | LOCAL | Tidak | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — belum ada di ERD rinci |
| 142 | `business_registration_services` | H9 | SERVER | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 143 | `business_registrations` | H8 | SERVER | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 144 | `business_subscriptions` | H13 | SERVER | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 145 | `business_trials` | H20 | SERVER | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 146 | `central_admin_audit_logs` | H30 | SERVER | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 147 | `central_admin_sessions` | H29 | SERVER | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 148 | `central_admin_users` | H28 | SERVER | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 149 | `central_announcements` | H35 | SERVER | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 150 | `central_approval_decisions` | H32, H32 | SERVER | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 151 | `central_approval_request_queue` | H3 | LOCAL | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 152 | `central_approval_requests` | H31 | SERVER | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 153 | `central_businesses` | H7 | SERVER | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 154 | `central_devices` | H25 | SERVER | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 155 | `central_partner_rewards` | H38 | SERVER | Tidak | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — belum ada di ERD rinci |
| 156 | `device_license_bindings` | H26 | SERVER | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 157 | `license_cache` | H2 | LOCAL | Tidak | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — belum ada di ERD rinci |
| 158 | `license_claims` | H27 | SERVER | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 159 | `manual_feature_grants` | H18 | SERVER | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 160 | `package_addons` | H15 | SERVER | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 161 | `package_feature_assignments` | H12 | SERVER | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 162 | `package_features` | H11 | SERVER | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 163 | `subscription_history` | H14 | SERVER | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 164 | `subscription_invoice_items` | H22 | SERVER | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 165 | `subscription_invoices` | H21, H21 | SERVER | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 166 | `subscription_packages` | H10 | SERVER | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 167 | `subscription_payments` | H23 | SERVER | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 168 | `sync_conflicts` | H6 | LOCAL | Tidak | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — belum ada di ERD rinci |
| 169 | `sync_cursors` | H5 | LOCAL | Tidak | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — belum ada di ERD rinci |
| 170 | `sync_events` | H33 | SERVER | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 171 | `sync_operations` | H4 | LOCAL | Tidak | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — belum ada di ERD rinci |
| 172 | `trial_policies` | H19 | SERVER | Ya | Ya | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Arsip Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |

## 4. Selisih daftar yang harus ditutup

### 4.1 Ada di Data Dictionary, belum ada di daftar rinci ERD
- `inventory_batch_allocations` — F17.
- `business_registration_requests` — H1.
- `central_partner_rewards` — H38.
- `license_cache` — H2.
- `sync_conflicts` — H6.
- `sync_cursors` — H5.
- `sync_operations` — H4.

### 4.2 Ada di ERD, belum ada entri pada Data Dictionary
- `announcement_acknowledgement_queue` — LOCAL pada ERD.
- `app_update_records` — LOCAL pada ERD.
- `central_announcement_cache` — LOCAL pada ERD.

### 4.3 Nama yang memiliki lebih dari satu ID/domain pada Data Dictionary
- `business_setting_versions` — A9, G2.
- `business_settings` — A8, G1.
- `document_number_sequences` — A10, G3.
- `customer_credit_transactions` — D19, D19.
- `partner_credit_exchange_allocations` — E19, E19.
- `partner_point_redemption_allocations` — E22, E22.
- `partner_program_rules` — E12, H34.
- `promotion_audiences` — E24, E24.
- `asset_maintenance_costs` — F23, F23.
- `asset_maintenance_schedules` — F21, F21.
- `central_approval_decisions` — H32, H32.
- `subscription_invoices` — H21, H21.

### 4.4 Konflik khusus yang sudah terdeteksi
- `business_settings`, `business_setting_versions`, `document_number_sequences`: A dan G.
- `partner_program_rules`: E dan H; satu tabel server, satu pemilik domain kanonis harus dipilih.
- `central_approval_request_queue`: tercantum di ERD kelompok E dan DD H3; perlu putuskan domain pemilik dan pastikan lokasi tetap lokal.
- `supplier_payments`: tercantum dua kali di ERD (D dan F), DD hanya D20. `inventory_batch_allocations` ada di DD F17 tetapi tidak ada pada daftar rinci ERD.
- Domain H: transkrip blueprint 8 lokal + 30 server; DD saat ini mencatat 6 lokal + 32 server. Dua kelompok sumber tidak boleh disatukan tanpa keputusan pemilik.

## 5. Kriteria penyelesaian setiap baris
Baris baru boleh menjadi `VERIFIED` setelah:
1. Nama dan domain pemilik cocok dengan sumber pembahasan yang relevan.
2. Lokasi LOCAL/SERVER jelas dan tidak ada FK langsung lintas database.
3. Definisi kolom lengkap: tipe, nullability, default, PK, FK, composite FK, UNIQUE, CHECK, dan aturan delete/update.
4. Indeks sesuai pola query dan constraint.
5. Hubungan induk-anak dan aturan integritas sudah diperiksa.
6. Persetujuan eksplisit pengguna atas keputusan yang mengubah rancangan telah ditemukan atau diperoleh.

Status `APPROVED` hanya untuk keputusan yang benar-benar disetujui pengguna. Status `VERIFIED` berarti pemeriksaan teknis/sumber selesai; keduanya bukan status yang saling menggantikan.

## 6. Urutan penyelesaian dokumen (ruang lingkup tetap)
1. Tutup konflik kepemilikan dan lokasi tabel yang sudah tercantum pada Bagian 4.
2. Selaraskan daftar tabel rinci ERD dengan master ini; satu nama fisik hanya satu kali.
3. Lengkapi Data Dictionary untuk seluruh tabel yang belum memiliki definisi atau kolomnya belum lengkap.
4. Audit PK/FK/composite FK/UNIQUE/CHECK/default/nullability/index/delete policy dan relasi lintas domain.
5. Hitung ulang subtotal domain dan LOCAL/SERVER; sinkronkan ERD, Data Dictionary, `DATABASE_INVENTORY.md`, README, status dokumen, dan Decision Register.
6. Setelah seluruh baris yang dibutuhkan untuk MVP ditutup, bekukan spesifikasi sebelum membuat DDL/migration.

## 7. Batas dan catatan
- Sumber transkrip per tabel belum ditautkan sampai tingkat pesan. Kolom sumber mencatat arsip domain yang dapat ditelusuri dari ID DD; nama yang tidak memiliki ID DD tetap ditandai belum ditautkan. Ini pekerjaan dokumentasi berikutnya, bukan alasan mengarang sumber.
- Kolom definisi dan relasi adalah status pemeriksaan, bukan penilaian lulus. Belum ada audit penuh 172 definisi kolom/relasi pada dokumen ini.
- Tidak ada tabel yang ditambah, dihapus, atau dipindahkan oleh pembuatan master ini.
- Tidak ada DDL, migration, build, test, atau workflow yang dijalankan.
