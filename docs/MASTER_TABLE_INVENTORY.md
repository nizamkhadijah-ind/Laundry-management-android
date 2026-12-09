# Master Table Inventory — Zamira Wash

**Status dokumen: DRAFT KANONISASI — OPEN.**
**Tujuan:** satu daftar kerja untuk menuntaskan konsistensi ERD dan Data Dictionary sebelum spesifikasi DDL/migration dibekukan.

## 1. Aturan penggunaan
- Satu baris mewakili satu nama tabel fisik unik. Kemunculan nama yang sama pada beberapa ID/domain dicatat sebagai konflik, bukan dihitung sebagai tabel baru.
- Kolom `Domain kandidat` adalah domain dari Data Dictionary bila tersedia; jika tidak, domain belum ditetapkan dari inventaris sumber.
- `Database kandidat` berasal dari lokasi yang tampak di ERD. Jika tidak ada pada ERD, ditandai perlu konfirmasi.
- `Status persetujuan` tidak disimpulkan dari pesan assistant atau balasan singkat “Lanjut”. Hanya persetujuan eksplisit pengguna yang boleh mengubah status menjadi APPROVED.
- Dokumen ini bukan DDL, bukan migration, dan belum menjadi izin implementasi schema.

## 2. Ringkasan rekonsiliasi
| Metrik | Hasil |
|---|---:|
| Nama unik ERD terperinci | 165 |
| Nama unik Data Dictionary (berdasarkan heading tabel) | 135 |
| Nama unik gabungan | 171 |
| Baris ERD lokal / server | 134 / 31 |
| Definisi ber-ID pada Data Dictionary | 138 |

Catatan: angka ini adalah hasil ekstraksi dokumen saat ini, bukan jumlah tabel yang telah disetujui final. Duplikasi nama lintas domain harus diselesaikan menjadi satu pemilik kanonis.

## 3. Master inventory

| No. | Nama tabel | Domain kandidat | Database kandidat | ERD | Data Dictionary ID | Definisi kolom | Relasi/constraint | Persetujuan pengguna | Status finalisasi |
|---:|---|---|---|---|---|---|---|---|---|
| 1 | `account_transfers` | BELUM DITETAPKAN | LOCAL | Ya | Tidak ada | Belum ada definisi pada DD | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — belum sinkron |
| 2 | `announcement_acknowledgement_queue` | BELUM DITETAPKAN | LOCAL | Ya | Tidak ada | Belum ada definisi pada DD | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — belum sinkron |
| 3 | `app_update_records` | BELUM DITETAPKAN | LOCAL | Ya | Tidak ada | Belum ada definisi pada DD | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — belum sinkron |
| 4 | `asset_maintenance_costs` | BELUM DITETAPKAN | LOCAL | Ya | Tidak ada | Belum ada definisi pada DD | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — belum sinkron |
| 5 | `asset_maintenance_records` | BELUM DITETAPKAN | LOCAL | Ya | Tidak ada | Belum ada definisi pada DD | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — belum sinkron |
| 6 | `asset_maintenance_schedules` | BELUM DITETAPKAN | LOCAL | Ya | Tidak ada | Belum ada definisi pada DD | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — belum sinkron |
| 7 | `audit_logs` | A | LOCAL | Ya | A6 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 8 | `backup_files` | BELUM DITETAPKAN | LOCAL | Ya | Tidak ada | Belum ada definisi pada DD | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — belum sinkron |
| 9 | `business_setting_versions` | A, G | LOCAL | Ya | A9, G2 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — konflik ID/domain |
| 10 | `business_settings` | A, G | LOCAL | Ya | A8, G1 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — konflik ID/domain |
| 11 | `businesses` | A | LOCAL | Ya | A1 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 12 | `central_announcement_cache` | BELUM DITETAPKAN | LOCAL | Ya | Tidak ada | Belum ada definisi pada DD | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — belum sinkron |
| 13 | `customer_segments` | BELUM DITETAPKAN | LOCAL | Ya | Tidak ada | Belum ada definisi pada DD | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — belum sinkron |
| 14 | `data_export_files` | BELUM DITETAPKAN | LOCAL | Ya | Tidak ada | Belum ada definisi pada DD | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — belum sinkron |
| 15 | `document_number_sequences` | A, G | LOCAL | Ya | A10, G3 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — konflik ID/domain |
| 16 | `export_jobs` | BELUM DITETAPKAN | LOCAL | Ya | Tidak ada | Belum ada definisi pada DD | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — belum sinkron |
| 17 | `onboarding_progress` | A | LOCAL | Ya | A7 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 18 | `partner_credit_exchange_allocations` | BELUM DITETAPKAN | LOCAL | Ya | Tidak ada | Belum ada definisi pada DD | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — belum sinkron |
| 19 | `partner_credit_exchange_requests` | BELUM DITETAPKAN | LOCAL | Ya | Tidak ada | Belum ada definisi pada DD | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — belum sinkron |
| 20 | `partner_point_redemption_allocations` | BELUM DITETAPKAN | LOCAL | Ya | Tidak ada | Belum ada definisi pada DD | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — belum sinkron |
| 21 | `partner_reward_redemptions` | BELUM DITETAPKAN | LOCAL | Ya | Tidak ada | Belum ada definisi pada DD | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — belum sinkron |
| 22 | `partner_rewards` | BELUM DITETAPKAN | LOCAL | Ya | Tidak ada | Belum ada definisi pada DD | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — belum sinkron |
| 23 | `promotion_audiences` | BELUM DITETAPKAN | LOCAL | Ya | Tidak ada | Belum ada definisi pada DD | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — belum sinkron |
| 24 | `promotion_communications` | BELUM DITETAPKAN | LOCAL | Ya | Tidak ada | Belum ada definisi pada DD | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — belum sinkron |
| 25 | `promotions` | BELUM DITETAPKAN | LOCAL | Ya | Tidak ada | Belum ada definisi pada DD | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — belum sinkron |
| 26 | `registered_devices` | A | LOCAL | Ya | A5 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 27 | `restore_jobs` | BELUM DITETAPKAN | LOCAL | Ya | Tidak ada | Belum ada definisi pada DD | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — belum sinkron |
| 28 | `supplier_payments` | BELUM DITETAPKAN | LOCAL | Ya | Tidak ada | Belum ada definisi pada DD | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — belum sinkron |
| 29 | `user_permissions` | A | LOCAL | Ya | A3 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 30 | `user_sessions` | A | LOCAL | Ya | A4 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 31 | `users` | A | LOCAL | Ya | A2 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 32 | `customer_consents` | B | LOCAL | Ya | B5 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 33 | `customer_follow_ups` | B | LOCAL | Ya | B4 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 34 | `customer_notes` | B | LOCAL | Ya | B2 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 35 | `customer_preferences` | B | LOCAL | Ya | B3 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 36 | `customers` | B | LOCAL | Ya | B1 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 37 | `order_adjustments` | B | LOCAL | Ya | B12 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 38 | `order_items` | B | LOCAL | Ya | B11 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 39 | `order_revisions` | B | LOCAL | Ya | B13 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 40 | `order_work_group_items` | B | LOCAL | Ya | B15 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 41 | `order_work_groups` | B | LOCAL | Ya | B14 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 42 | `orders` | B | LOCAL | Ya | B10 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 43 | `service_additional_fees` | B | LOCAL | Ya | B9 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 44 | `service_categories` | B | LOCAL | Ya | B6 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 45 | `service_variants` | B | LOCAL | Ya | B8 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 46 | `services` | B | LOCAL | Ya | B7 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 47 | `incident_events` | C | LOCAL | Ya | C14 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 48 | `incidents` | C | LOCAL | Ya | C13 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 49 | `order_handover_items` | C | LOCAL | Ya | C12 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 50 | `order_handovers` | C | LOCAL | Ya | C11 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 51 | `order_item_production_stages` | C | LOCAL | Ya | C3 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 52 | `order_item_storage` | C | LOCAL | Ya | C10 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 53 | `production_stage_events` | C | LOCAL | Ya | C4 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 54 | `production_stages` | C | LOCAL | Ya | C2 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 55 | `production_workflows` | C | LOCAL | Ya | C1 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 56 | `quality_check_findings` | C | LOCAL | Ya | C8 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 57 | `quality_checks` | C | LOCAL | Ya | C7 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 58 | `rework_jobs` | C | LOCAL | Ya | C15 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 59 | `storage_locations` | C | LOCAL | Ya | C9 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 60 | `task_assignees` | C | LOCAL | Ya | C6 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 61 | `tasks` | C | LOCAL | Ya | C5 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 62 | `account_transactions` | D | LOCAL | Ya | D8 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 63 | `customer_credit_transactions` | D | LOCAL | Ya | D19 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 64 | `customer_credits` | D | LOCAL | Ya | D18 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 65 | `customer_deposit_transactions` | D | LOCAL | Ya | D16 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 66 | `customer_deposit_transfers` | D | LOCAL | Ya | D17 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 67 | `customer_deposits` | D | LOCAL | Ya | D15 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 68 | `expense_categories` | D | LOCAL | Ya | D9 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 69 | `expense_payment_allocations` | D | LOCAL | Ya | D11 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 70 | `expenses` | D | LOCAL | Ya | D10 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 71 | `financial_accounts` | D | LOCAL | Ya | D1 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 72 | `financial_transactions` | D | LOCAL | Ya | D7 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 73 | `payment_credit_allocations` | D | LOCAL | Ya | D6 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 74 | `payment_deposit_allocations` | D | LOCAL | Ya | D5 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 75 | `payment_methods` | D | LOCAL | Ya | D2 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 76 | `payment_order_allocations` | D | LOCAL | Ya | D4 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 77 | `payments` | D | LOCAL | Ya | D3 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 78 | `receivable_write_offs` | D | LOCAL | Ya | D14 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 79 | `receivables` | D | LOCAL | Ya | D13 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 80 | `refunds` | D | LOCAL | Ya | D12 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 81 | `customer_loyalty_programs` | E | LOCAL | Ya | E5 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 82 | `customer_memberships` | E | LOCAL | Ya | E3 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 83 | `customer_point_lots` | E | LOCAL | Ya | E6 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 84 | `customer_point_redemption_allocations` | E | LOCAL | Ya | E10 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 85 | `customer_point_transactions` | E | LOCAL | Ya | E7 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 86 | `customer_reward_redemptions` | E | LOCAL | Ya | E9 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 87 | `customer_rewards` | E | LOCAL | Ya | E8 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 88 | `membership_programs` | E | LOCAL | Ya | E1 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 89 | `membership_tier_history` | E | LOCAL | Ya | E4 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 90 | `membership_tiers` | E | LOCAL | Ya | E2 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 91 | `partner_credit_lots` | E | LOCAL | Ya | E13 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 92 | `partner_credit_transactions` | E | LOCAL | Ya | E14 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 93 | `partner_credit_usage_allocations` | E | LOCAL | Ya | E15 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 94 | `partner_point_lots` | E | LOCAL | Ya | E16 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 95 | `partner_point_transactions` | E | LOCAL | Ya | E17 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 96 | `partner_program_rules` | E | SERVER | Ya | E12 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 97 | `perfume_partner_profiles` | E | LOCAL | Ya | E11 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 98 | `asset_categories` | F | LOCAL | Ya | F18 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 99 | `asset_incidents` | F | LOCAL | Ya | F20 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 100 | `business_assets` | F | LOCAL | Ya | F19 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 101 | `inventory_adjustment_items` | F | LOCAL | Ya | F15 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 102 | `inventory_adjustments` | F | LOCAL | Ya | F14 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 103 | `inventory_batch_allocations` | F | BELUM DITETAPKAN | Tidak | F17 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — belum sinkron |
| 104 | `inventory_categories` | F | LOCAL | Ya | F1 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 105 | `inventory_items` | F | LOCAL | Ya | F2 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 106 | `inventory_movements` | F | LOCAL | Ya | F3 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 107 | `inventory_purchase_items` | F | LOCAL | Ya | F8 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 108 | `inventory_purchase_payments` | F | LOCAL | Ya | F11 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 109 | `inventory_purchase_receipt_items` | F | LOCAL | Ya | F10 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 110 | `inventory_purchase_receipts` | F | LOCAL | Ya | F9 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 111 | `inventory_purchases` | F | LOCAL | Ya | F7 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 112 | `inventory_stock_batches` | F | LOCAL | Ya | F16 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 113 | `inventory_usage_items` | F | LOCAL | Ya | F5 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 114 | `inventory_usages` | F | LOCAL | Ya | F4 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 115 | `stocktake_items` | F | LOCAL | Ya | F13 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 116 | `stocktakes` | F | LOCAL | Ya | F12 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 117 | `suppliers` | F | LOCAL | Ya | F6 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 118 | `asset_attachments` | G | LOCAL | Ya | G18 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 119 | `attachment_revisions` | G | LOCAL | Ya | G20 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 120 | `attachments` | G | LOCAL | Ya | G14 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 121 | `backup_jobs` | G | LOCAL | Ya | G21 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 122 | `communication_logs` | G | LOCAL | Ya | G13 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 123 | `incident_attachments` | G | LOCAL | Ya | G16 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 124 | `maintenance_attachments` | G | LOCAL | Ya | G19 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 125 | `message_templates` | G | LOCAL | Ya | G12 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 126 | `notification_delivery_logs` | G | LOCAL | Ya | G11 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 127 | `notifications` | G | LOCAL | Ya | G10 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 128 | `order_attachments` | G | LOCAL | Ya | G15 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 129 | `payment_attachments` | G | LOCAL | Ya | G17 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 130 | `receipt_documents` | G | LOCAL | Ya | G6 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 131 | `receipt_template_versions` | G | LOCAL | Ya | G5 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 132 | `receipt_templates` | G | LOCAL | Ya | G4 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 133 | `reminder_delivery_attempts` | G | LOCAL | Ya | G9 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 134 | `reminder_instances` | G | LOCAL | Ya | G8 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 135 | `reminder_rules` | G | LOCAL | Ya | G7 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 136 | `announcement_acknowledgements` | BELUM DITETAPKAN | SERVER | Ya | Tidak ada | Belum ada definisi pada DD | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — belum sinkron |
| 137 | `announcement_targets` | BELUM DITETAPKAN | SERVER | Ya | Tidak ada | Belum ada definisi pada DD | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — belum sinkron |
| 138 | `business_addon_subscriptions` | H | SERVER | Ya | H16 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 139 | `business_feature_entitlements` | H | SERVER | Ya | H17 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 140 | `business_licenses` | BELUM DITETAPKAN | SERVER | Ya | Tidak ada | Belum ada definisi pada DD | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — belum sinkron |
| 141 | `business_registration_requests` | H | BELUM DITETAPKAN | Tidak | H1 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — belum sinkron |
| 142 | `business_registration_services` | H | SERVER | Ya | H9 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 143 | `business_registrations` | H | SERVER | Ya | H8 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 144 | `business_subscriptions` | H | SERVER | Ya | H13 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 145 | `business_trials` | H | SERVER | Ya | H20 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 146 | `central_admin_audit_logs` | BELUM DITETAPKAN | SERVER | Ya | Tidak ada | Belum ada definisi pada DD | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — belum sinkron |
| 147 | `central_admin_sessions` | BELUM DITETAPKAN | SERVER | Ya | Tidak ada | Belum ada definisi pada DD | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — belum sinkron |
| 148 | `central_admin_users` | BELUM DITETAPKAN | SERVER | Ya | Tidak ada | Belum ada definisi pada DD | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — belum sinkron |
| 149 | `central_announcements` | BELUM DITETAPKAN | SERVER | Ya | Tidak ada | Belum ada definisi pada DD | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — belum sinkron |
| 150 | `central_approval_decisions` | BELUM DITETAPKAN | SERVER | Ya | Tidak ada | Belum ada definisi pada DD | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — belum sinkron |
| 151 | `central_approval_request_queue` | H | LOCAL | Ya | H3 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 152 | `central_approval_requests` | BELUM DITETAPKAN | SERVER | Ya | Tidak ada | Belum ada definisi pada DD | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — belum sinkron |
| 153 | `central_businesses` | H | SERVER | Ya | H7 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 154 | `central_devices` | BELUM DITETAPKAN | SERVER | Ya | Tidak ada | Belum ada definisi pada DD | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — belum sinkron |
| 155 | `device_license_bindings` | BELUM DITETAPKAN | SERVER | Ya | Tidak ada | Belum ada definisi pada DD | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — belum sinkron |
| 156 | `license_cache` | H | BELUM DITETAPKAN | Tidak | H2 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — belum sinkron |
| 157 | `license_claims` | BELUM DITETAPKAN | SERVER | Ya | Tidak ada | Belum ada definisi pada DD | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — belum sinkron |
| 158 | `manual_feature_grants` | H | SERVER | Ya | H18 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 159 | `package_addons` | H | SERVER | Ya | H15 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 160 | `package_feature_assignments` | H | SERVER | Ya | H12 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 161 | `package_features` | H | SERVER | Ya | H11 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 162 | `subscription_history` | H | SERVER | Ya | H14 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 163 | `subscription_invoice_items` | BELUM DITETAPKAN | SERVER | Ya | Tidak ada | Belum ada definisi pada DD | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — belum sinkron |
| 164 | `subscription_invoices` | H | SERVER | Ya | H21 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 165 | `subscription_packages` | H | SERVER | Ya | H10 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |
| 166 | `subscription_payments` | BELUM DITETAPKAN | SERVER | Ya | Tidak ada | Belum ada definisi pada DD | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — belum sinkron |
| 167 | `sync_conflicts` | H | BELUM DITETAPKAN | Tidak | H6 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — belum sinkron |
| 168 | `sync_cursors` | H | BELUM DITETAPKAN | Tidak | H5 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — belum sinkron |
| 169 | `sync_events` | BELUM DITETAPKAN | SERVER | Ya | Tidak ada | Belum ada definisi pada DD | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — belum sinkron |
| 170 | `sync_operations` | H | BELUM DITETAPKAN | Tidak | H4 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — belum sinkron |
| 171 | `trial_policies` | H | SERVER | Ya | H19 | Definisi ada; kelengkapan belum diaudit | Belum diaudit per tabel | Belum ditelusuri sebagai persetujuan eksplisit | OPEN — verifikasi detail |

## 4. Konflik dan selisih yang wajib ditutup

### 4.1 Nama hanya ada di Data Dictionary
- `inventory_batch_allocations` — DD ID F17; perlu diputuskan apakah ditambahkan ke daftar rinci ERD atau dibatalkan berdasarkan bukti sumber.
- `business_registration_requests` — DD ID H1; perlu diputuskan apakah ditambahkan ke daftar rinci ERD atau dibatalkan berdasarkan bukti sumber.
- `license_cache` — DD ID H2; perlu diputuskan apakah ditambahkan ke daftar rinci ERD atau dibatalkan berdasarkan bukti sumber.
- `sync_conflicts` — DD ID H6; perlu diputuskan apakah ditambahkan ke daftar rinci ERD atau dibatalkan berdasarkan bukti sumber.
- `sync_cursors` — DD ID H5; perlu diputuskan apakah ditambahkan ke daftar rinci ERD atau dibatalkan berdasarkan bukti sumber.
- `sync_operations` — DD ID H4; perlu diputuskan apakah ditambahkan ke daftar rinci ERD atau dibatalkan berdasarkan bukti sumber.

### 4.2 Nama hanya ada di ERD
- `account_transfers` — ada di daftar rinci ERD, belum memiliki definisi/ID pada Data Dictionary.
- `announcement_acknowledgement_queue` — ada di daftar rinci ERD, belum memiliki definisi/ID pada Data Dictionary.
- `app_update_records` — ada di daftar rinci ERD, belum memiliki definisi/ID pada Data Dictionary.
- `asset_maintenance_costs` — ada di daftar rinci ERD, belum memiliki definisi/ID pada Data Dictionary.
- `asset_maintenance_records` — ada di daftar rinci ERD, belum memiliki definisi/ID pada Data Dictionary.
- `asset_maintenance_schedules` — ada di daftar rinci ERD, belum memiliki definisi/ID pada Data Dictionary.
- `backup_files` — ada di daftar rinci ERD, belum memiliki definisi/ID pada Data Dictionary.
- `central_announcement_cache` — ada di daftar rinci ERD, belum memiliki definisi/ID pada Data Dictionary.
- `customer_segments` — ada di daftar rinci ERD, belum memiliki definisi/ID pada Data Dictionary.
- `data_export_files` — ada di daftar rinci ERD, belum memiliki definisi/ID pada Data Dictionary.
- `export_jobs` — ada di daftar rinci ERD, belum memiliki definisi/ID pada Data Dictionary.
- `partner_credit_exchange_allocations` — ada di daftar rinci ERD, belum memiliki definisi/ID pada Data Dictionary.
- `partner_credit_exchange_requests` — ada di daftar rinci ERD, belum memiliki definisi/ID pada Data Dictionary.
- `partner_point_redemption_allocations` — ada di daftar rinci ERD, belum memiliki definisi/ID pada Data Dictionary.
- `partner_reward_redemptions` — ada di daftar rinci ERD, belum memiliki definisi/ID pada Data Dictionary.
- `partner_rewards` — ada di daftar rinci ERD, belum memiliki definisi/ID pada Data Dictionary.
- `promotion_audiences` — ada di daftar rinci ERD, belum memiliki definisi/ID pada Data Dictionary.
- `promotion_communications` — ada di daftar rinci ERD, belum memiliki definisi/ID pada Data Dictionary.
- `promotions` — ada di daftar rinci ERD, belum memiliki definisi/ID pada Data Dictionary.
- `restore_jobs` — ada di daftar rinci ERD, belum memiliki definisi/ID pada Data Dictionary.
- `supplier_payments` — ada di daftar rinci ERD, belum memiliki definisi/ID pada Data Dictionary.
- `announcement_acknowledgements` — ada di daftar rinci ERD, belum memiliki definisi/ID pada Data Dictionary.
- `announcement_targets` — ada di daftar rinci ERD, belum memiliki definisi/ID pada Data Dictionary.
- `business_licenses` — ada di daftar rinci ERD, belum memiliki definisi/ID pada Data Dictionary.
- `central_admin_audit_logs` — ada di daftar rinci ERD, belum memiliki definisi/ID pada Data Dictionary.
- `central_admin_sessions` — ada di daftar rinci ERD, belum memiliki definisi/ID pada Data Dictionary.
- `central_admin_users` — ada di daftar rinci ERD, belum memiliki definisi/ID pada Data Dictionary.
- `central_announcements` — ada di daftar rinci ERD, belum memiliki definisi/ID pada Data Dictionary.
- `central_approval_decisions` — ada di daftar rinci ERD, belum memiliki definisi/ID pada Data Dictionary.
- `central_approval_requests` — ada di daftar rinci ERD, belum memiliki definisi/ID pada Data Dictionary.
- `central_devices` — ada di daftar rinci ERD, belum memiliki definisi/ID pada Data Dictionary.
- `device_license_bindings` — ada di daftar rinci ERD, belum memiliki definisi/ID pada Data Dictionary.
- `license_claims` — ada di daftar rinci ERD, belum memiliki definisi/ID pada Data Dictionary.
- `subscription_invoice_items` — ada di daftar rinci ERD, belum memiliki definisi/ID pada Data Dictionary.
- `subscription_payments` — ada di daftar rinci ERD, belum memiliki definisi/ID pada Data Dictionary.
- `sync_events` — ada di daftar rinci ERD, belum memiliki definisi/ID pada Data Dictionary.

### 4.3 Nama dengan ID/domain ganda pada Data Dictionary
- `business_setting_versions` — A9, G2. Tetapkan satu domain pemilik; jangan membuat tabel fisik ganda tanpa alasan arsitektur yang disetujui.
- `business_settings` — A8, G1. Tetapkan satu domain pemilik; jangan membuat tabel fisik ganda tanpa alasan arsitektur yang disetujui.
- `document_number_sequences` — A10, G3. Tetapkan satu domain pemilik; jangan membuat tabel fisik ganda tanpa alasan arsitektur yang disetujui.

### 4.4 Konflik kepemilikan yang sudah teridentifikasi
- `business_settings`, `business_setting_versions`, `document_number_sequences`: A vs G.
- `partner_program_rules`: E vs H (tabel server; satu pemilik kanonis).
- `central_approval_request_queue`: E vs H (tabel lokal; satu pemilik kanonis).
- `supplier_payments`: muncul pada D dan F di ERD; DD hanya D. Verifikasi bahwa F seharusnya `inventory_batch_allocations`.
- Domain H: blueprint transkrip 8 lokal + 30 server berbeda dengan DD saat ini 6 lokal + 32 server. Jangan menganggap salah satunya disetujui tanpa bukti pengguna.

## 5. Urutan penyelesaian dokumen
1. Tutup kepemilikan domain dan lokasi LOCAL/SERVER untuk setiap baris OPEN.
2. Selaraskan daftar tabel rinci ERD dengan master ini; satu nama fisik hanya satu kali.
3. Lengkapi satu entri Data Dictionary kanonis per tabel: kolom, tipe, nullability, default, PK, FK, composite FK, UNIQUE, CHECK, indeks, dan kebijakan delete/update.
4. Audit relasi lintas seluruh tabel dan pastikan tidak ada FK lintas database lokal/server.
5. Hitung ulang subtotal per domain dan LOCAL/SERVER; sinkronkan ERD, Data Dictionary, DATABASE_INVENTORY, README, status dokumen, dan Decision Register.
6. Baru setelah itu tandai dokumen FINAL dan siapkan DDL/migration. Jangan membuat migration dari inventaris OPEN.

## 6. Batas pekerjaan saat ini
- ERD dan Data Dictionary yang dipakai: versi `main` saat inventaris disusun.
- Kolom `Definisi kolom` hanya menunjukkan keberadaan heading/entri DD, bukan bahwa semua kolom sudah lengkap atau benar.
- Kolom `Relasi/constraint` sengaja belum diberi status lulus; perlu audit isi definisi tiap tabel.
- Sumber transkrip spesifik per baris belum dipetakan satu per satu. Arsip Domain A–H dan ZIP transkrip tetap menjadi bahan verifikasi; status approval tetap OPEN sampai pesan pengguna yang eksplisit ditemukan.
- Tidak ada tabel yang dihapus, ditambahkan, atau dipindahkan oleh dokumen ini.
