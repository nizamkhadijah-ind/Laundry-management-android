20.11.9.22 — Spesifikasi Fisik Domain E: Membership, Loyalitas Pelanggan, Program Mitra Parfum, Kredit, Poin, Reward, dan Promosi

## Ruang lingkup dan prinsip

27 tabel. Domain E mengelola dua sistem loyalitas yang berbeda dan satu program kemitraan komersial. Saldo, sumber perolehan, hak penukaran, dan reward ketiganya tidak boleh dicampur.

- Membership dan poin pelanggan laundry adalah program milik usaha.
- Kredit transaksi mitra parfum adalah hak transaksi terpisah, diberikan per lot, memiliki masa berlaku per lot, dan dipakai saat order berhasil disimpan.
- Poin mitra parfum berbeda dari kredit transaksi; poin diberikan setelah seluruh pesanan diserahkan.
- Pengembalian kredit memerlukan otorisasi pusat.
- Reward dan promosi menggunakan snapshot agar perubahan aturan tidak mengubah histori.
- Promosi wajib menghormati consent; membuka WhatsApp tidak membuktikan pesan terkirim.
- Data pusat yang menjadi otoritas tetap divalidasi server; lokal menyimpan cache/antrean.

## Inventaris tabel (27)

| ID | Tabel | Fungsi dan kolom utama |
|---|---|---|
| E-01 | membership_programs | Program membership: id, business_id, program_name, program_description, is_enabled, effective_from, effective_until, created_at, updated_at |
| E-02 | membership_tiers | Tingkat membership: id, business_id, program_id, tier_code, tier_name, tier_description, minimum_criteria_value, tier_benefits_snapshot, sort_order, is_active, created_at |
| E-03 | customer_memberships | Keanggotaan pelanggan: id, business_id, customer_id, program_id, current_tier_id, membership_number, membership_status, joined_at, ended_at, created_at, updated_at |
| E-04 | membership_tier_history | Histori tier: id, business_id, membership_id, previous_tier_id, new_tier_id, change_reason, effective_at, changed_by, created_at |
| E-05 | customer_loyalty_programs | Aturan poin pelanggan: id, business_id, program_name, is_enabled, earning_rule_type, earning_rate, minimum_eligible_amount, maximum_points_per_order, expiry_policy, expiry_duration_days, effective_from, effective_until, created_at, updated_at |
| E-06 | customer_point_lots | Lot poin laundry: id, business_id, customer_id, program_id, source_order_id, source_transaction_id, earned_points, remaining_points, earned_at, expires_at, lot_status, created_at |
| E-07 | customer_point_transactions | Ledger poin pelanggan: id, business_id, point_lot_id, transaction_type, direction, points, source_type, source_id, idempotency_key, created_at |
| E-08 | customer_rewards | Katalog reward pelanggan: id, business_id, reward_code, reward_name, reward_type, point_cost, reward_snapshot, is_active, created_at |
| E-09 | customer_reward_redemptions | Penukaran reward pelanggan: id, business_id, customer_id, reward_id, redemption_number, points_required, reward_snapshot, redemption_status, requested_at, approved_at, completed_at |
| E-10 | customer_point_redemption_allocations | Alokasi lot poin untuk redemption: id, business_id, redemption_id, point_lot_id, point_transaction_id, allocated_points, created_at |
| E-11 | perfume_partner_profiles | Profil mitra: id, business_id, central_partner_id, partner_code, partner_status, program_version, last_validated_at, created_at, updated_at |
| E-12 | partner_program_rules | Aturan kredit/poin mitra: id, rule_code, rule_name, credit_calculation_type, credit_rate, credit_expiry_months, point_calculation_type, point_rate, minimum_eligible_order_value, maximum_points_per_order, effective_from, effective_until, rule_status, created_at |
| E-13 | partner_credit_lots | Lot kredit mitra: id, business_id, partner_id, source_purchase_id, source_grant_id, granted_credits, remaining_credits, granted_at, expires_at, lot_status, rule_version, created_at |
| E-14 | partner_credit_transactions | Ledger kredit mitra: id, business_id, partner_id, credit_lot_id, transaction_type, direction, credit_amount, source_type, source_id, idempotency_key, created_at |
| E-15 | partner_credit_usage_allocations | Alokasi kredit ke order: id, business_id, credit_lot_id, credit_transaction_id, order_id, allocated_credits, created_at |
| E-16 | partner_point_lots | Lot poin mitra: id, business_id, partner_id, source_order_id, source_transaction_id, earned_points, remaining_points, earned_at, expires_at, lot_status, rule_version, created_at |
| E-17 | partner_point_transactions | Ledger poin mitra: id, business_id, partner_id, point_lot_id, transaction_type, direction, points, source_type, source_id, idempotency_key, created_at |
| E-18 | partner_credit_exchange_requests | Permintaan tukar kredit berlebih menjadi parfum: id, business_id, partner_id, request_number, requested_credit_amount, exchange_rule_version, exchange_snapshot, request_status, requested_at, approved_by, approved_at, rejection_reason, completed_at |
| E-19 | partner_credit_exchange_allocations | Alokasi lot kredit untuk exchange: id, business_id, exchange_request_id, credit_lot_id, credit_transaction_id, allocated_credits, created_at |
| E-20 | partner_rewards | Cache katalog reward mitra: id, central_reward_id, reward_code, reward_name, reward_type, point_cost, reward_snapshot, valid_from, valid_until, quota_available, is_active, central_version, synced_at |
| E-21 | central_partner_rewards | Katalog reward pusat: id, reward_code, reward_name, reward_type, point_cost, reward_description, reward_conditions, valid_from, valid_until, quota_total, reward_status, version, created_at, updated_at |
| E-22 | partner_reward_redemptions | Permintaan penukaran reward mitra: id, business_id, partner_id, central_reward_id, redemption_number, points_required, reward_snapshot, request_status, central_request_id, requested_at, approved_at, completed_at, created_at |
| E-23 | partner_point_redemption_allocations | Alokasi lot poin untuk redemption mitra: id, business_id, redemption_id, point_lot_id, point_transaction_id, allocated_points, created_at |
| E-24 | promotions | Kampanye promosi: id, business_id, promotion_code, promotion_name, promotion_description, promotion_type, promotion_snapshot, start_at, end_at, promotion_status, budget_limit, created_by, created_at, updated_at |
| E-25 | promotion_audiences | Snapshot target promosi: id, business_id, promotion_id, customer_id, segment_id, eligibility_snapshot, consent_status_snapshot, audience_status, created_at |
| E-26 | customer_segments | Segmentasi pelanggan: id, business_id, segment_code, segment_name, segment_description, criteria_definition, is_system_segment, is_active, created_at, updated_at |
| E-27 | promotion_communications | Histori komunikasi promosi: id, business_id, promotion_id, customer_id, communication_channel, message_template_id, message_snapshot, communication_status, prepared_by, opened_at, confirmed_sent_at, created_at |

## Relasi utama

- membership_tiers → membership_programs; customer_memberships → customers dan membership_programs; membership_tier_history → customer_memberships.
- customer_point_lots → customers, customer_loyalty_programs, orders; customer_point_transactions → customer_point_lots.
- customer_rewards → businesses; customer_reward_redemptions → customers dan customer_rewards; customer_point_redemption_allocations → redemption dan point lots.
- perfume_partner_profiles → business dan identitas partner pusat.
- partner_credit_lots → perfume_partner_profiles; partner_credit_transactions → credit lots; partner_credit_usage_allocations → orders dan credit lots.
- partner_point_lots → orders dan partner profiles; partner_point_transactions → point lots.
- partner_credit_exchange_requests → partner profiles; exchange_allocations → exchange request dan credit lots.
- partner_rewards adalah cache dari central_partner_rewards; partner_reward_redemptions mengacu pada central reward; partner_point_redemption_allocations mengacu pada redemption dan point lots.
- promotion_audiences → promotions, customers, customer_segments; promotion_communications → promotions dan customers.
- Hubungan database lokal-pusat memakai ID global dan API, bukan foreign key lintas database.

## Aturan ekonomi dan integritas

1. Kredit transaksi mitra dan poin mitra tidak boleh digabung.
2. Kredit dipotong ketika pesanan berhasil disimpan; satu order hanya boleh menggunakan satu pemotongan kredit yang idempotent. Retry tidak boleh memotong dua kali.
3. Lot kredit mengikuti masa berlaku masing-masing dan konsumsi harus mengikuti FEFO (lot terdekat kedaluwarsa lebih dahulu).
4. Kredit yang habis hanya menghalangi pembuatan order baru sesuai kebijakan; tidak boleh menghilangkan akses ke data lama.
5. Pembatalan order tidak otomatis mengembalikan kredit; koreksi/pengembalian mengikuti persetujuan pusat dan ledger reversal.
6. Poin mitra diberikan setelah seluruh pesanan diserahkan, satu kali per order, bukan saat order dibuat atau saat serah terima sebagian.
7. Refund kredit memerlukan otorisasi pusat; operasi offline masuk antrean approval.
8. Penukaran kredit menjadi parfum memerlukan persetujuan dan snapshot aturan.
9. Reward harus memakai snapshot syarat, harga poin, dan versi katalog.
10. Reward pending tidak langsung memotong poin; penolakan tidak mengurangi saldo.
11. Poin pelanggan laundry terpisah dari poin mitra; poin kedaluwarsa tidak dapat digunakan.
12. Promosi tidak boleh memasukkan pelanggan tanpa consent yang sesuai. Siap/buka WhatsApp tidak sama dengan terkirim.

## Constraint minimum

- Membership number unik per usaha; tier code unik per program.
- Customer point lot unik terhadap sumber order/program; transaksi poin memiliki idempotency key unik.
- Reward code unik per usaha; redemption number unik.
- Partner profile unik untuk relasi business dan central partner.
- Partner credit lot unik terhadap grant pusat; partner credit transaction idempotent.
- Satu order tidak boleh mempunyai lebih dari satu penggunaan kredit aktif.
- Partner point lot unik per sumber order/mitra; transaksi poin idempotent.
- Exchange request dan reward redemption memiliki nomor unik.
- Cache reward unik berdasarkan central_reward_id.
- Promotion code unik per usaha; promotion audience unik per promosi/pelanggan.
- Segment code unik per usaha; komunikasi diindeks menurut promosi, pelanggan, status.
- Setiap tabel diindeks untuk business_id dan kolom relasi yang sering dipakai.

## Klasifikasi dan pengujian penerimaan

- Pelanggan nonanggota tetap dapat membuat pesanan.
- Membership dinonaktifkan tanpa menghapus histori; perubahan tier mempertahankan history.
- Poin pelanggan dan poin mitra tidak tercampur.
- Order belum diserahkan tidak menghasilkan poin; order yang telah diserahkan menghasilkan poin sekali; order batal tidak menghasilkan poin.
- Poin kedaluwarsa tidak dapat digunakan; reward pending tidak langsung memotong poin.
- Lot kredit dari beberapa pembelian memiliki masa kedaluwarsa masing-masing.
- Retry simpan order tidak memotong kredit dua kali.
- Pengembalian kredit offline masuk antrean persetujuan.
- Reward mitra ditolak tidak mengurangi poin.
- Exchange kredit ke parfum tidak terjadi tanpa persetujuan.
- Pelanggan tanpa izin promosi tidak masuk audience.
- Membuka WhatsApp tidak dianggap pesan terkirim.
- Perubahan aturan promosi tidak mengubah histori kampanye.

## Status arsip

Spesifikasi fisik Domain E dipulihkan dari transkrip. Ini bukan DDL final atau migration. Audit sumber juga menandai pemeriksaan tiga hal sebelum DDL final: pemisahan saldo/ledger, kewenangan server pada kredit dan reward, serta histori komunikasi dan consent.