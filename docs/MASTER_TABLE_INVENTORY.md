# Master Table Inventory — Zamira Wash

**Baseline aktif: 172 identitas fisik (140 LOCAL+32 SERVER), 171 nama berbeda.** Satu kandidat `app_update_records` dicatat terpisah dan tidak dihitung karena belum ada sumber persetujuan pengguna atau definisi DD.

**Status: OPEN — master kerja berdasarkan identitas fisik database, belum inventaris final yang disetujui.**  
**Kunci identitas:** `(database, table_name)`, bukan nama tabel saja. Nama yang sama pada database lokal dan server dapat mewakili dua tabel fisik berbeda jika fungsi dan database-nya berbeda.

## 1. Aturan pencatatan
- Satu baris mewakili satu identitas tabel fisik yang memenuhi pasangan `database + nama_tabel`.
- Nama yang sama pada LOCAL dan SERVER dicatat sebagai dua baris jika memang dua database dan dua fungsi berbeda. Contoh: `partner_program_rules` lokal adalah cache; `partner_program_rules` server adalah sumber aturan resmi.
- Nama yang sama pada database yang sama tidak otomatis menjadi dua tabel. Konflik ownership A/G, E/H, dan D/F telah diputuskan pada 2026-12-10; sisa pekerjaan adalah menyelaraskan daftar rinci dan definisi kolom.
- Domain kandidat dan ID DD ditampilkan sesuai sumber. Domain lebih dari satu pada database yang sama menandakan konflik ownership.
- Keberadaan definisi di Data Dictionary tidak berarti kolom, PK/FK, index, constraint, dan migration sudah lengkap.
- Persetujuan pengguna tidak disimpulkan dari pesan assistant atau jawaban singkat “Lanjut”.
- Dokumen ini bukan DDL dan tidak boleh langsung digunakan untuk membuat Room schema, SQL migration, atau database server.

## 2. Ringkasan hasil ekstraksi

| Ukuran | Hasil |
|---|---:|
| Identitas fisik pada ERD rinci setelah rekonsiliasi daftar | 172 (140 LOCAL +32 SERVER) |
| Identitas fisik Data Dictionary setelah duplikasi A8–A10 digabung | 172 (140 LOCAL +32 SERVER) |
| ID tabel/legacy unik pada Data Dictionary | 175 (termasuk A8–A10 legacy) |
| Identitas fisik yang ada pada kedua dokumen | 172 |
| Hanya ada pada ERD (database-qualified) | 0 |
| Hanya ada pada Data Dictionary (database-qualified) | 0 |
| **Baseline identitas fisik yang didukung kedua dokumen** | **172 (140 LOCAL +32 SERVER)** |
| Nama tabel berbeda tanpa membedakan database | 171 |
| Kandidat belum disahkan (tidak dihitung) | 1 (`app_update_records`) |

**Koreksi hitungan:** `partner_program_rules` memiliki dua identitas fisik karena cache E12 berada di LOCAL dan sumber E27 berada di SERVER. Setelah menggabungkan A8–A10 sebagai legacy alias, ERD dan Data Dictionary sama-sama memuat 172 identitas fisik. `app_update_records` dikeluarkan karena hanya muncul pada rancangan assistant dan belum mendapat persetujuan pengguna.

## 3. Master inventory — 172 identitas fisik +1 kandidat

**Ownership disahkan 2026-12-10:** tiga tabel pengaturan→G; approval queue, announcement cache dan acknowledgement queue→H LOCAL; `supplier_payments`→D; `inventory_batch_allocations`→F; `partner_program_rules` (cache LOCAL dan sumber SERVER) serta `central_partner_rewards` SERVER→E. Baseline H=8 LOCAL+30 SERVER; E=26 LOCAL+2 SERVER. Total global tetap 141 LOCAL+32 SERVER. Definisi/ID ERD dan Data Dictionary masih perlu direlokasi dan diverifikasi.

| No. | Nama tabel | Domain kandidat | Database | ERD rinci | Data Dictionary ID | Definisi kolom | Relasi/constraint | Sumber transkrip | Persetujuan pengguna | Status |
|---:|---|---|---|---|---|---|---|---|---|---|
| 1 | `audit_logs` | A | LOCAL | Ya | A6 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain A; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 2 | `business_setting_versions` | G | LOCAL | Koreksi A→G | G2 (A9 duplikat historis) | G2 kanonis; diff kolom masih perlu | Belum diaudit | Ownership G disahkan 2026-12-10 | APPROVED-USER | OPEN — audit detail dan pensiunkan A9 |
| 3 | `business_settings` | G | LOCAL | Koreksi A→G | G1 (A8 duplikat historis) | G1 kanonis; diff kolom masih perlu | Belum diaudit | Ownership G disahkan 2026-12-10 | APPROVED-USER | OPEN — audit detail dan pensiunkan A8 |
| 4 | `businesses` | A | LOCAL | Ya | A1 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain A; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 5 | `document_number_sequences` | G | LOCAL | Koreksi A→G | G3 (A10 duplikat historis) | G3 kanonis; diff kolom masih perlu | Belum diaudit | Ownership G disahkan 2026-12-10 | APPROVED-USER | OPEN — audit detail dan pensiunkan A10 |
| 6 | `onboarding_progress` | A | LOCAL | Ya | A7 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain A; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 7 | `registered_devices` | A | LOCAL | Ya | A5 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain A; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 8 | `user_permissions` | A | LOCAL | Ya | A3 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain A; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 9 | `user_sessions` | A | LOCAL | Ya | A4 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain A; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 10 | `users` | A | LOCAL | Ya | A2 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain A; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 11 | `customer_consents` | B | LOCAL | Ya | B5 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain B; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 12 | `customer_follow_ups` | B | LOCAL | Ya | B4 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain B; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 13 | `customer_notes` | B | LOCAL | Ya | B2 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain B; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 14 | `customer_preferences` | B | LOCAL | Ya | B3 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain B; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 15 | `customers` | B | LOCAL | Ya | B1 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain B; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 16 | `order_adjustments` | B | LOCAL | Ya | B12 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain B; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 17 | `order_items` | B | LOCAL | Ya | B11 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain B; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 18 | `order_revisions` | B | LOCAL | Ya | B13 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain B; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 19 | `order_work_group_items` | B | LOCAL | Ya | B15 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain B; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 20 | `order_work_groups` | B | LOCAL | Ya | B14 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain B; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 21 | `orders` | B | LOCAL | Ya | B10 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain B; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 22 | `service_additional_fees` | B | LOCAL | Ya | B9 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain B; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 23 | `service_categories` | B | LOCAL | Ya | B6 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain B; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 24 | `service_variants` | B | LOCAL | Ya | B8 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain B; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 25 | `services` | B | LOCAL | Ya | B7 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain B; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 26 | `incident_events` | C | LOCAL | Ya | C14 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain C; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 27 | `incidents` | C | LOCAL | Ya | C13 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain C; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 28 | `order_handover_items` | C | LOCAL | Ya | C12 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain C; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 29 | `order_handovers` | C | LOCAL | Ya | C11 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain C; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 30 | `order_item_production_stages` | C | LOCAL | Ya | C3 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain C; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 31 | `order_item_storage` | C | LOCAL | Ya | C10 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain C; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 32 | `production_stage_events` | C | LOCAL | Ya | C4 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain C; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 33 | `production_stages` | C | LOCAL | Ya | C2 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain C; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 34 | `production_workflows` | C | LOCAL | Ya | C1 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain C; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 35 | `quality_check_findings` | C | LOCAL | Ya | C8 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain C; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 36 | `quality_checks` | C | LOCAL | Ya | C7 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain C; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 37 | `rework_jobs` | C | LOCAL | Ya | C15 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain C; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 38 | `storage_locations` | C | LOCAL | Ya | C9 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain C; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 39 | `task_assignees` | C | LOCAL | Ya | C6 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain C; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 40 | `tasks` | C | LOCAL | Ya | C5 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain C; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 41 | `account_transactions` | D | LOCAL | Ya | D8 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain D; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 42 | `account_transfers` | D | LOCAL | Ya | D21 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain D; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — definisi kolom belum lengkap |
| 43 | `customer_credit_transactions` | D | LOCAL | Ya | D19 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain D; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 44 | `customer_credits` | D | LOCAL | Ya | D18 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain D; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 45 | `customer_deposit_transactions` | D | LOCAL | Ya | D16 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain D; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 46 | `customer_deposit_transfers` | D | LOCAL | Ya | D17 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain D; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 47 | `customer_deposits` | D | LOCAL | Ya | D15 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain D; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 48 | `expense_categories` | D | LOCAL | Ya | D9 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain D; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 49 | `expense_payment_allocations` | D | LOCAL | Ya | D11 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain D; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 50 | `expenses` | D | LOCAL | Ya | D10 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain D; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 51 | `financial_accounts` | D | LOCAL | Ya | D1 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain D; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 52 | `financial_transactions` | D | LOCAL | Ya | D7 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain D; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 53 | `payment_credit_allocations` | D | LOCAL | Ya | D6 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain D; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 54 | `payment_deposit_allocations` | D | LOCAL | Ya | D5 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain D; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 55 | `payment_methods` | D | LOCAL | Ya | D2 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain D; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 56 | `payment_order_allocations` | D | LOCAL | Ya | D4 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain D; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 57 | `payments` | D | LOCAL | Ya | D3 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain D; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 58 | `receivable_write_offs` | D | LOCAL | Ya | D14 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain D; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 59 | `receivables` | D | LOCAL | Ya | D13 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain D; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 60 | `refunds` | D | LOCAL | Ya | D12 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain D; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 61 | `supplier_payments` | D | LOCAL | Hapus duplikat F dari ERD | D20 | D20 kanonis | Relasi pembelian perlu audit | Domain D; dibedakan dari alokasi pembelian | APPROVED-USER | OPEN — audit detail D20 dan koreksi ERD F |
| 62 | `customer_loyalty_programs` | E | LOCAL | Ya | E5 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain E; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 63 | `customer_memberships` | E | LOCAL | Ya | E3 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain E; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 64 | `customer_point_lots` | E | LOCAL | Ya | E6 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain E; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 65 | `customer_point_redemption_allocations` | E | LOCAL | Ya | E10 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain E; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 66 | `customer_point_transactions` | E | LOCAL | Ya | E7 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain E; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 67 | `customer_reward_redemptions` | E | LOCAL | Ya | E9 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain E; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 68 | `customer_rewards` | E | LOCAL | Ya | E8 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain E; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 69 | `customer_segments` | E | LOCAL | Ya | E25 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain E; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 70 | `membership_programs` | E | LOCAL | Ya | E1 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain E; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 71 | `membership_tier_history` | E | LOCAL | Ya | E4 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain E; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 72 | `membership_tiers` | E | LOCAL | Ya | E2 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain E; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 73 | `partner_credit_exchange_allocations` | E | LOCAL | Ya | E19 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain E; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 74 | `partner_credit_exchange_requests` | E | LOCAL | Ya | E18 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain E; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 75 | `partner_credit_lots` | E | LOCAL | Ya | E13 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain E; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 76 | `partner_credit_transactions` | E | LOCAL | Ya | E14 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain E; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 77 | `partner_credit_usage_allocations` | E | LOCAL | Ya | E15 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain E; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 78 | `partner_point_lots` | E | LOCAL | Ya | E16 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain E; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 79 | `partner_point_redemption_allocations` | E | LOCAL | Ya | E22 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain E; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 80 | `partner_point_transactions` | E | LOCAL | Ya | E17 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain E; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 81 | `partner_program_rules` | E | LOCAL | Tambahkan ke ERD E | E12 | Cache lokal; server sumber aturan resmi | Sinkronisasi/API, tanpa FK lintas DB | Domain E cache lokal | APPROVED-USER | OPEN — audit detail dan ERD cache |
| 82 | `partner_reward_redemptions` | E | LOCAL | Ya | E21 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain E; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 83 | `partner_rewards` | E | LOCAL | Ya | E20 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain E; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 84 | `perfume_partner_profiles` | E | LOCAL | Ya | E11 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain E; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 85 | `promotion_audiences` | E | LOCAL | Ya | E24 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain E; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 86 | `promotion_communications` | E | LOCAL | Ya | E26 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain E; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 87 | `promotions` | E | LOCAL | Ya | E23 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain E; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 88 | `asset_categories` | F | LOCAL | Ya | F18 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain F; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 89 | `asset_incidents` | F | LOCAL | Ya | F20 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain F; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 90 | `asset_maintenance_costs` | F | LOCAL | Ya | F23 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain F; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 91 | `asset_maintenance_records` | F | LOCAL | Ya | F22 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain F; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 92 | `asset_maintenance_schedules` | F | LOCAL | Ya | F21 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain F; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 93 | `business_assets` | F | LOCAL | Ya | F19 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain F; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 94 | `inventory_adjustment_items` | F | LOCAL | Ya | F15 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain F; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 95 | `inventory_adjustments` | F | LOCAL | Ya | F14 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain F; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 96 | `inventory_batch_allocations` | F | LOCAL | Tambahkan ke ERD F | F17 | Definisi F17 acuan | Relasi batch/pemakaian perlu audit | Domain F, sumber transkrip 2026-12-07 | APPROVED-USER | OPEN — audit detail dan ERD F |
| 97 | `inventory_categories` | F | LOCAL | Ya | F1 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain F; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 98 | `inventory_items` | F | LOCAL | Ya | F2 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain F; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 99 | `inventory_movements` | F | LOCAL | Ya | F3 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain F; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 100 | `inventory_purchase_items` | F | LOCAL | Ya | F8 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain F; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 101 | `inventory_purchase_payments` | F | LOCAL | Ya | F11 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain F; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 102 | `inventory_purchase_receipt_items` | F | LOCAL | Ya | F10 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain F; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 103 | `inventory_purchase_receipts` | F | LOCAL | Ya | F9 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain F; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 104 | `inventory_purchases` | F | LOCAL | Ya | F7 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain F; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 105 | `inventory_stock_batches` | F | LOCAL | Ya | F16 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain F; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 106 | `inventory_usage_items` | F | LOCAL | Ya | F5 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain F; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 107 | `inventory_usages` | F | LOCAL | Ya | F4 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain F; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 108 | `stocktake_items` | F | LOCAL | Ya | F13 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain F; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 109 | `stocktakes` | F | LOCAL | Ya | F12 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain F; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 110 | `suppliers` | F | LOCAL | Ya | F6 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain F; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 111 | `asset_attachments` | G | LOCAL | Ya | G18 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain G; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 112 | `attachment_revisions` | G | LOCAL | Ya | G20 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain G; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 113 | `attachments` | G | LOCAL | Ya | G14 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain G; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 114 | `backup_files` | G | LOCAL | Ya | G22 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain G; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 115 | `backup_jobs` | G | LOCAL | Ya | G21 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain G; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 116 | `communication_logs` | G | LOCAL | Ya | G13 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain G; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 117 | `data_export_files` | G | LOCAL | Ya | G25 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain G; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 118 | `export_jobs` | G | LOCAL | Ya | G24 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain G; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 119 | `incident_attachments` | G | LOCAL | Ya | G16 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain G; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 120 | `maintenance_attachments` | G | LOCAL | Ya | G19 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain G; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 121 | `message_templates` | G | LOCAL | Ya | G12 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain G; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 122 | `notification_delivery_logs` | G | LOCAL | Ya | G11 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain G; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 123 | `notifications` | G | LOCAL | Ya | G10 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain G; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 124 | `order_attachments` | G | LOCAL | Ya | G15 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain G; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 125 | `payment_attachments` | G | LOCAL | Ya | G17 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain G; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 126 | `receipt_documents` | G | LOCAL | Ya | G6 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain G; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 127 | `receipt_template_versions` | G | LOCAL | Ya | G5 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain G; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 128 | `receipt_templates` | G | LOCAL | Ya | G4 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain G; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 129 | `reminder_delivery_attempts` | G | LOCAL | Ya | G9 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain G; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 130 | `reminder_instances` | G | LOCAL | Ya | G8 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain G; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 131 | `reminder_rules` | G | LOCAL | Ya | G7 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain G; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 132 | `restore_jobs` | G | LOCAL | Ya | G23 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain G; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 133 | `business_registration_requests` | H | LOCAL | Ya | H1 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — belum ada pada ERD rinci |
| 134 | `central_approval_request_queue` | H | LOCAL | Koreksi E→H | H3 | Definisi H3 kanonis | Tanpa FK lintas DB | Domain H, antrean integrasi pusat | APPROVED-USER | OPEN — audit detail dan koreksi ERD |
| 135 | `license_cache` | H | LOCAL | Ya | H2 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — belum ada pada ERD rinci |
| 136 | `sync_conflicts` | H | LOCAL | Ya | H6 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — belum ada pada ERD rinci |
| 137 | `sync_cursors` | H | LOCAL | Ya | H5 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — belum ada pada ERD rinci |
| 138 | `sync_operations` | H | LOCAL | Ya | H4 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — belum ada pada ERD rinci |
| 139 | `announcement_acknowledgement_queue` | H | LOCAL | Ya | H-L08 | Fungsi ada; field belum terverifikasi | Outbox acknowledgement; idempotency perlu audit | Rancang Aplikasi Laundry (17), assistant blueprint | APPROVED-USER untuk owner; schema OPEN | OPEN — definisi kolom dan constraints |
| 140 | `app_update_records` | — | — | Tidak — kandidat | — | Tidak ada definisi DD | Tidak ada relasi yang disahkan | Rancang Aplikasi Laundry (11), assistant output saja | NOT APPROVED | DEFERRED — tidak dihitung dalam 172 identitas fisik |
| 141 | `central_announcement_cache` | H | LOCAL | Ya | H-L07 | Fungsi ada; field belum terverifikasi | Cache lokal; bukan sumber resmi | Rancang Aplikasi Laundry (17), assistant blueprint | APPROVED-USER untuk owner; schema OPEN | OPEN — definisi kolom dan constraints |
| 142 | `announcement_acknowledgements` | H | SERVER | Ya | H36 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 143 | `announcement_targets` | H | SERVER | Ya | H35 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 144 | `business_addon_subscriptions` | H | SERVER | Ya | H16 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 145 | `business_feature_entitlements` | H | SERVER | Ya | H17 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 146 | `business_licenses` | H | SERVER | Ya | H24 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 147 | `business_registration_services` | H | SERVER | Ya | H9 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 148 | `business_registrations` | H | SERVER | Ya | H8 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 149 | `business_subscriptions` | H | SERVER | Ya | H13 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 150 | `business_trials` | H | SERVER | Ya | H20 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 151 | `central_admin_audit_logs` | H | SERVER | Ya | H30 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 152 | `central_admin_sessions` | H | SERVER | Ya | H29 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 153 | `central_admin_users` | H | SERVER | Ya | H28 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 154 | `central_announcements` | H | SERVER | Ya | H35 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 155 | `central_approval_decisions` | H | SERVER | Ya | H32 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 156 | `central_approval_requests` | H | SERVER | Ya | H31 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 157 | `central_businesses` | H | SERVER | Ya | H7 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 158 | `central_devices` | H | SERVER | Ya | H25 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 159 | `central_partner_rewards` | E | SERVER | Relokasi H→E | E28 (ID H38 lama; reindex pending) | Definisi H38 perlu dipindah | Katalog hadiah pusat | Domain E, 26 LOCAL+2 SERVER | APPROVED-USER | OPEN — relokasi definisi/ERD E |
| 160 | `device_license_bindings` | H | SERVER | Ya | H26 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 161 | `license_claims` | H | SERVER | Ya | H27 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 162 | `manual_feature_grants` | H | SERVER | Ya | H18 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 163 | `package_addons` | H | SERVER | Ya | H15 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 164 | `package_feature_assignments` | H | SERVER | Ya | H12 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 165 | `package_features` | H | SERVER | Ya | H11 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 166 | `partner_program_rules` | E | SERVER | Relokasi H→E | E27 (ID H34 lama; reindex pending) | Definisi H34 perlu dipindah | Authoritative rules; cache E12 lokal | Domain E, 26 LOCAL+2 SERVER | APPROVED-USER | OPEN — relokasi definisi/ERD E |
| 167 | `subscription_history` | H | SERVER | Ya | H14 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 168 | `subscription_invoice_items` | H | SERVER | Ya | H22 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 169 | `subscription_invoices` | H | SERVER | Ya | H21 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 170 | `subscription_packages` | H | SERVER | Ya | H10 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 171 | `subscription_payments` | H | SERVER | Ya | H23 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 172 | `sync_events` | H | SERVER | Ya | H33 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |
| 173 | `trial_policies` | H | SERVER | Ya | H19 | Ada entri; kelengkapan belum diverifikasi | Belum diaudit | Domain H; pesan spesifik belum ditautkan | Belum diverifikasi | OPEN — audit detail |

## 4. Selisih dan konflik yang wajib ditutup

### 4.1 Database-qualified identities hanya pada Data Dictionary
- `partner_program_rules` — LOCAL; ID E12.
- `inventory_batch_allocations` — LOCAL; ID F17.
- `business_registration_requests` — LOCAL; ID H1.
- `license_cache` — LOCAL; ID H2.
- `sync_operations` — LOCAL; ID H4.
- `sync_cursors` — LOCAL; ID H5.
- `sync_conflicts` — LOCAL; ID H6.
- `central_partner_rewards` — SERVER; ID H38.

### 4.2 Database-qualified identities hanya pada ERD
- `central_announcement_cache` — LOCAL; belum memiliki entri DD.
- `announcement_acknowledgement_queue` — LOCAL; belum memiliki entri DD.
- `app_update_records` — LOCAL; belum memiliki entri DD.

### 4.3 Konflik pemilik dalam database yang sama
- `business_settings`: A8/G1, satu database LOCAL; tetapkan satu domain owner dan satu definisi.
- `business_setting_versions`: A9/G2, satu database LOCAL; tetapkan satu domain owner dan satu definisi.
- `document_number_sequences`: A10/G3, satu database LOCAL; tetapkan satu domain owner dan satu definisi.
- `central_approval_request_queue`: ERD Domain E vs DD H3, sama-sama LOCAL; tentukan satu pemilik.
- `supplier_payments`: ERD mencantumkan di D dan F, DD D20; hapus duplikasi dari daftar domain setelah sumber dikonfirmasi.

### 4.4 Nama sama pada dua database — bukan duplikasi fisik
- `partner_program_rules` LOCAL (E12): cache/salinan aturan pusat untuk penggunaan offline.
- `partner_program_rules` SERVER (H34): sumber resmi kebijakan program mitra.
- Keduanya adalah dua identitas fisik berbeda karena database dan fungsi berbeda. ERD rinci sudah memuat versi server, tetapi belum memuat cache lokal E12. Pertahankan dua baris dalam master sampai nama atau pemetaan cache disetujui.

### 4.5 Konflik Domain H
- Blueprint Domain H menyebut server `central_announcement_acknowledgements`; Data Dictionary memakai `announcement_acknowledgements`. Ini kandidat rename, belum dipastikan sebagai entitas yang sama.
- Data Dictionary H34 `partner_program_rules` dan H38 `central_partner_rewards` adalah dua server tables yang tidak ada dalam daftar server blueprint H8+30.
- Blueprint assistant pada percakapan 27/28 menyebut 8 LOCAL +30 SERVER.
- Data Dictionary saat ini H1–H6 LOCAL + H7–H38 SERVER (6 LOCAL +32 SERVER).
- Pesan blueprint tersebut adalah pesan assistant, bukan persetujuan eksplisit pengguna. Tetap OPEN sampai pemilik menyetujui pemetaan lokal/server dan owner domain.
- `central_announcement_cache` dan `announcement_acknowledgement_queue` muncul di ERD lokal Domain G serta blueprint H; harus diberi satu owner dan dihitung sekali per database.
- `app_update_records` ada di ERD G tetapi belum ada definisi DD.

### 4.6 Kandidat yang hanya muncul pada arsip Domain H
- `central_announcement_acknowledgements` SERVER — muncul pada arsip blueprint Domain H, tetapi tidak ada pada ERD/DD aktif; Data Dictionary memakai `announcement_acknowledgements`. Kandidat ini tidak dihitung dalam union 173 sampai diputuskan apakah hanya rename atau tabel berbeda.
 
## 5. Kriteria penyelesaian setiap baris
Baris baru boleh menjadi VERIFIED setelah:
1. Nama dan domain pemilik cocok dengan sumber pembahasan yang relevan.
2. Database LOCAL/SERVER jelas; tidak ada FK langsung lintas database.
3. Definisi kolom lengkap: tipe, nullability, default, PK, FK, composite FK, UNIQUE, CHECK, indeks, dan aturan delete/update.
4. Indeks sesuai pola query dan constraint.
5. Hubungan induk-anak dan aturan integritas sudah diperiksa.
6. Persetujuan eksplisit pengguna atas perubahan rancangan telah ditemukan atau diperoleh.

Status `APPROVED-USER` hanya untuk keputusan yang benar-benar disetujui pengguna. Status `VERIFIED` berarti pemeriksaan sumber/teknis selesai; keduanya tidak saling menggantikan.

## 6. Urutan penyelesaian dokumen
1. Audit perbedaan kolom A8–A10 versus G1–G3 dan putuskan definisi fisik final setelah sumber ditelusuri.
2. Audit E12 cache LOCAL versus E27 authoritative SERVER; pastikan sinkronisasi tidak membuat FK lintas database.
3. Audit H-L07/H-L08, terutama idempotency acknowledgement, retensi cache, dan status konfirmasi server.
4. Pertahankan `app_update_records` di luar baseline sampai ada kebutuhan dan persetujuan eksplisit.
5. Audit seluruh PK/FK/composite FK/UNIQUE/CHECK/default/nullability/index/delete policy dan relasi lintas domain.
6. Sinkronkan ringkasan, README, status, Decision Register, dan Change Log.
7. Bekukan spesifikasi sebelum membuat DDL/migration.

## 7. Batas dan catatan
- Sumber transkrip spesifik per tabel belum ditautkan sampai tingkat pesan; kolom sumber masih menunjukkan arsip domain.
- Definisi kolom dan relasi belum diaudit penuh untuk 172 identitas fisik.
- Keputusan ownership tidak menambah atau menghapus identitas fisik; perpindahan pemilik domain sudah dicatat dan daftar ERD/DD mulai diselaraskan.
- Tidak ada DDL, migration, build, test, atau workflow yang dijalankan.

## 8. Keputusan ownership yang telah disahkan

| Keputusan | Pemilik | Database | Tindakan dokumentasi |
|---|---|---|---|
| Tiga tabel pengaturan | G | LOCAL | Satu tabel per nama; A8–A10 duplikasi historis dari G1–G3, perlu diff lalu pensiunkan. |
| `central_approval_request_queue` | H | LOCAL | Bukan tabel Domain E. |
| `supplier_payments` | D | LOCAL | `inventory_purchase_payments` tetap penghubung pembayaran ke pembelian. |
| `inventory_batch_allocations` | F | LOCAL | Tambahkan ke ERD rinci. |
| Cache pengumuman dan acknowledgement queue | H | LOCAL | Nama/fungsi dipulihkan; definisi kolom H-L07/H-L08 belum terverifikasi dan bukan DDL. |
| `partner_program_rules` LOCAL+SERVER dan `central_partner_rewards` SERVER | E | LOCAL/SERVER | E terdiri dari 26 LOCAL+2 SERVER; ID server E27/E28. |
| Domain H | H | 8 LOCAL+30 SERVER | Server acknowledgement memakai `announcement_acknowledgements`. |

Ownership telah disahkan; kolom, PK/FK, index, constraint, dan relasi belum otomatis VERIFIED. Jangan membuat DDL/migration dari keputusan ownership saja.
