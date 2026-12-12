# DOC-031 — Spesifikasi Fisik Database Domain E

**Tanggal:** 10 Desember 2026  
**Status:** SPECIFICATION-RESOLVED FOR REVIEW (ownership/boundary); field-level constraints kandidat; TECH-VERIFY OPEN.  
**Cakupan:** 26 tabel LOCAL E1–E26 dan 2 tabel SERVER E27–E28. E11–E15 LOCAL adalah MVP Inti terbatas khusus mode PARTNER_CREDIT M3 sesuai DEC-130/134; E1–E10, E16–E26 LOCAL dan E27/E28 SERVER tetap MVP Lanjutan.

## 1. Prinsip dan batas database

Domain E memisahkan tiga sistem ekonomi: poin pelanggan laundry, kredit transaksi mitra parfum, dan poin mitra parfum. Ketiganya tidak boleh memakai satu saldo atau satu ledger.

- Membership/loyalty pelanggan dimiliki usaha lokal.
- Kredit transaksi mitra diberikan pusat per lot, kedaluwarsa 12 bulan per lot, digunakan FEFO saat order berhasil disimpan.
- Poin pelanggan dan poin mitra diberikan hanya setelah full handover; satu order hanya boleh menghasilkan grant satu kali.
- Poin mitra tidak dapat dikonversi menjadi kredit transaksi.
- Pengembalian kredit dan keputusan ekonomi tertentu memerlukan persetujuan pusat.
- Reward/aturan server adalah authoritative; tabel lokal hanya cache. Tidak ada FK lintas database.
- Perubahan konfigurasi tidak boleh mengubah histori; simpan snapshot aturan/reward yang berlaku.
- Promosi wajib menghormati consent B5; WhatsApp opened bukan bukti sent (G13/DEC-089).

## 2. Inventaris

| ID | Tabel | DB | Fungsi |
|---|---|---|---|
| E1 | membership_programs | LOCAL | Program membership pelanggan |
| E2 | membership_tiers | LOCAL | Tier membership |
| E3 | customer_memberships | LOCAL | Keanggotaan pelanggan |
| E4 | membership_tier_history | LOCAL | Histori tier |
| E5 | customer_loyalty_programs | LOCAL | Aturan poin pelanggan |
| E6 | customer_point_lots | LOCAL | Lot poin pelanggan |
| E7 | customer_point_transactions | LOCAL | Ledger poin pelanggan |
| E8 | customer_rewards | LOCAL | Katalog reward pelanggan |
| E9 | customer_reward_redemptions | LOCAL | Penukaran reward pelanggan |
| E10 | customer_point_redemption_allocations | LOCAL | Alokasi lot poin pelanggan |
| E11 | perfume_partner_profiles | LOCAL | Profil mitra usaha |
| E12 | partner_program_rules | LOCAL | Cache aturan pusat |
| E13 | partner_credit_lots | LOCAL | Lot kredit mitra |
| E14 | partner_credit_transactions | LOCAL | Ledger kredit mitra |
| E15 | partner_credit_usage_allocations | LOCAL | Alokasi kredit ke order |
| E16 | partner_point_lots | LOCAL | Lot poin mitra |
| E17 | partner_point_transactions | LOCAL | Ledger poin mitra |
| E18 | partner_credit_exchange_requests | LOCAL | Permintaan tukar kredit |
| E19 | partner_credit_exchange_allocations | LOCAL | Alokasi lot kredit tukar |
| E20 | partner_rewards | LOCAL | Cache katalog reward pusat |
| E21 | partner_reward_redemptions | LOCAL | Penukaran poin mitra |
| E22 | partner_point_redemption_allocations | LOCAL | Alokasi lot poin mitra |
| E23 | promotions | LOCAL | Program promosi |
| E24 | promotion_audiences | LOCAL | Target promosi |
| E25 | customer_segments | LOCAL | Segmentasi pelanggan |
| E26 | promotion_communications | LOCAL | Komunikasi promosi |
| E27 | partner_program_rules | SERVER | Aturan pusat authoritative |
| E28 | central_partner_rewards | SERVER | Katalog reward pusat authoritative |

E27 mempunyai nama tabel sama dengan E12 tetapi berada pada database berbeda dan merupakan identitas fisik terpisah. E12 tidak boleh diperlakukan sebagai authoritative.

## Addendum M3 — minimum partner-credit slice (DEC-127/DEC-130/DEC-134)

Untuk M3 order intake, E11–E15 LOCAL adalah MVP Inti terbatas (DEC-134) dan menjadi prerequisite local Room slice dan dijadwalkan pada migration v8→v9 setelah G3 v7→v8. E11 profile, E12 versioned rule cache, E13 credit lots, E14 append-only usage ledger, dan E15 order allocation wajib konsisten dengan tabel B10 serta diproses dalam satu transaksi order. E1–E10 dan E16–E28 tidak ikut migration M3 dan tetap MVP Lanjutan. E12 central_rule_id dan E14 central_approval_id tetap opaque IDs; tidak ada FK lintas database. Definisi rinci M3 usage, FEFO, idempotency, offline cache, dan acceptance ada pada `M3_PHYSICAL_DATABASE_SPECIFICATION.md` dan `M3_BUSINESS_RULES_FUNCTIONAL_SPECIFICATION.md`.

## 3. Konvensi fisik umum

- Semua tabel LOCAL tenant-scoped memiliki PK id TEXT UUID dan business_id TEXT NOT NULL; parent candidate key minimum UNIQUE(business_id,id).
- FK lokal tenant-aware memakai business_id; RESTRICT untuk histori/ledger. Master dinonaktifkan, bukan dihapus.
- Poin/kredit/kuantitas menggunakan INTEGER; CHECK jumlah > 0 untuk transaksi dan alokasi; cache remaining tidak boleh negatif atau melebihi granted.
- Enum dan flag dibatasi CHECK; tanggal memakai Unix milliseconds.
- Ledger E7/E14/E17 append-only. Koreksi melalui reversal/adjustment dengan referensi transaksi asal.
- Alokasi FEFO harus mengunci/validasi sisa lot atomik; tidak cukup hanya mengurutkan di UI.
- E27/E28 memakai FK server-side ke admin pusat sesuai server schema; tidak mempunyai FK ke tabel lokal Android.

## 4. Kontrak fisik per tabel LOCAL

### E1 membership_programs
Kolom: id, business_id, program_name, is_enabled, enrollment_mode, created_at, updated_at. UNIQUE business/id. CHECK is_enabled 0/1; enrollment_mode OPTIONAL/AUTOMATIC. Program dinonaktifkan tanpa menghapus histori.

### E2 membership_tiers
Kolom: id, business_id, program_id, tier_code, tier_name, tier_level, minimum_eligible_value?, minimum_transaction_count?, benefit_config, status, created_at, updated_at. UNIQUE business/id, business/program/tier_code, business/program/tier_level. FK business/program ke E1. CHECK tier_level>0; thresholds nonnegative; status ACTIVE/INACTIVE. benefit_config JSON harus memiliki schema_version dan divalidasi; perubahan manfaat tidak mengubah histori redemption.

### E3 customer_memberships
Kolom: id, business_id, customer_id, program_id, current_tier_id?, membership_number, status, joined_at, ended_at?. UNIQUE business/id, business/membership_number. FK B1 customer, E1 program, nullable E2 tier tenant-aware. CHECK status ACTIVE/INACTIVE/EXPIRED; ended_at>=joined_at. Partial UNIQUE (business_id,customer_id,program_id) WHERE status='ACTIVE' mencegah keanggotaan aktif ganda.

### E4 membership_tier_history
Kolom: id, business_id, membership_id, previous_tier_id?, new_tier_id, change_reason, effective_at, created_at. UNIQUE business/id. FK E3 membership, nullable previous tier dan required new tier E2. Append-only; histori tier tidak diupdate.

### E5 customer_loyalty_programs
Kolom: id, business_id, program_name, is_enabled, earning_rate, minimum_eligible_amount, maximum_points_per_order?, expiry_mode, expiry_days?, created_at, updated_at. UNIQUE business/id; satu program aktif/default per business perlu partial unique bila kebijakan satu-program dikonfirmasi. CHECK is_enabled 0/1; earning_rate>=0; minimum amount>=0; max points positive jika terisi; expiry_mode NEVER/PERIOD; PERIOD mewajibkan expiry_days>0 dan NEVER mengharuskan expiry_days NULL.

### E6 customer_point_lots
Kolom: id, business_id, customer_id, program_id, source_order_id?, points_granted, points_remaining, earned_at, expires_at?, status. UNIQUE business/id; FK B1, E5, B10 tenant-aware. CHECK points_granted>0; remaining BETWEEN 0 AND granted; status ACTIVE/EXPIRED/DEPLETED. Partial UNIQUE (business_id,source_order_id) WHERE source_order_id IS NOT NULL mencegah grant order ganda. Grant hanya setelah C full handover.

### E7 customer_point_transactions
Kolom: id, business_id, customer_id, point_lot_id?, transaction_type, direction, points, source_order_id?, reference_transaction_id?, reason?, created_at. UNIQUE business/id. FK B1, nullable E6, nullable B10, self-reference E7 tenant-aware. CHECK type EARN/REDEEM/EXPIRE/REVERSAL/ADJUSTMENT; direction IN/OUT; points>0. Partial UNIQUE (business_id,source_order_id) WHERE transaction_type='EARN' mencegah earn ganda per order. Ledger append-only; mutasi lot E6 dan ledger E7 atomik; redemption mengalokasikan lot FEFO melalui E10.

### E8 customer_rewards
Kolom: id, business_id, reward_code, reward_name, reward_type, points_required, reward_terms, valid_from?, valid_until?, quota?, status, created_at. UNIQUE business/id, business/reward_code. CHECK reward_type DISCOUNT/FREE_SERVICE/PRODUCT/OTHER; points_required>0; quota>0 bila terisi; status ACTIVE/INACTIVE; valid_until>valid_from bila keduanya terisi. Snapshot reward disimpan pada E9.

### E9 customer_reward_redemptions
Kolom: id, business_id, customer_id, reward_id, reward_name_snapshot, points_required_snapshot, status, requested_by_user_id?, approved_by_user_id?, requested_at, fulfilled_at?. UNIQUE business/id. FK B1/E8/A2 tenant-aware. CHECK status PENDING/APPROVED/REJECTED/FULFILLED/CANCELLED; points_required_snapshot>0. PENDING/REJECTED tidak memotong poin; pemotongan dilakukan hanya saat approval/fulfillment sesuai aturan yang dipilih dan atomik dengan E10/E7. Pembatalan setelah debit wajib reversal.

### E10 customer_point_redemption_allocations
Kolom: id, business_id, redemption_id, point_lot_id, points_used, created_at. UNIQUE business/id; FK E9 dan E6 tenant-aware. CHECK points_used>0. Partial/aggregate allocation total harus sama dengan points_required_snapshot pada redemption yang dipenuhi; alokasi FEFO, saldo lot tidak negatif, transaksi atomik.

### E11 perfume_partner_profiles
Kolom: id, business_id, partner_code, partner_status, joined_at?, activated_at?, terminated_at?, created_at, updated_at. UNIQUE business/id, business/partner_code. FK business ke A1. CHECK status PENDING/ACTIVE/SUSPENDED/TERMINATED. Partial UNIQUE(business_id) WHERE partner_status='ACTIVE' membatasi satu profil mitra aktif per usaha. Server tetap authoritative untuk identitas/aktivasi.

### E12 partner_program_rules (LOCAL cache)
Kolom: id, business_id, central_rule_id, rule_version, rule_type, rule_config, effective_from, effective_until?, synced_at?, created_at. UNIQUE business/id dan UNIQUE(business_id,central_rule_id,rule_version). FK hanya business ke A1; central_rule_id adalah opaque server ID, bukan FK lintas DB. CHECK rule_version>0; rule_type CREDIT/POINT/EXCHANGE/REWARD; effective_until>effective_from bila ada. Cache menyimpan versi; transaksi lama memakai snapshot.

### E13 partner_credit_lots
Kolom: id, business_id, partner_profile_id, grant_reference_id, credits_granted, credits_remaining, granted_at, expires_at, status. UNIQUE business/id; UNIQUE(business_id,grant_reference_id) untuk idempotent grant. FK E11 tenant-aware. CHECK credits_granted>0; remaining BETWEEN 0 AND granted; expires_at>granted_at; status ACTIVE/EXPIRED/DEPLETED. Expiry 12 bulan dari granted_at per lot; FEFO.

### E14 partner_credit_transactions
Kolom: id, business_id, partner_profile_id, credit_lot_id?, transaction_type, direction, credits, source_order_id?, reference_transaction_id?, central_approval_id?, created_at. UNIQUE business/id. FK E11, nullable E13, nullable B10, self-reference E14. central_approval_id opaque server reference, not local FK. CHECK type GRANT/USE/EXPIRE/RESTORE/EXCHANGE/REVERSAL; direction IN/OUT; credits>0. Partial UNIQUE(business_id,source_order_id) WHERE transaction_type='USE' mencegah satu order memakai kredit lebih dari sekali. Return/restore requires central approval according to policy. Append-only; lot and ledger update atomically.

### E15 partner_credit_usage_allocations
Kolom: id, business_id, credit_transaction_id, credit_lot_id, order_id, credits_used, created_at. UNIQUE business/id; UNIQUE(business_id,order_id) (satu order satu kredit sesuai DEC-065). FK E14, E13, B10 tenant-aware. CHECK credits_used>0. Alokasi harus dari partner_profile yang sama, <= remaining lot; order save, E14 USE, E15 allocations, and B10 save atomic. If multiple lots used in future, uniqueness must be revisited only by explicit decision.

### E16 partner_point_lots
Kolom: id, business_id, partner_profile_id, source_order_id?, points_granted, points_remaining, earned_at, expires_at?, status. UNIQUE business/id. FK E11 and B10. CHECK granted>0; remaining BETWEEN 0 AND granted; status ACTIVE/EXPIRED/DEPLETED. Partial UNIQUE(business_id,source_order_id) WHERE source_order_id IS NOT NULL prevents duplicate full-handover points.

### E17 partner_point_transactions
Kolom: id, business_id, partner_profile_id, point_lot_id?, transaction_type, direction, points, source_order_id?, reference_transaction_id?, central_approval_id?, created_at. UNIQUE business/id. FK E11, nullable E16, B10, self-reference E17; central approval ID opaque. CHECK type EARN/REDEEM/EXPIRE/REVERSAL/ADJUSTMENT; direction IN/OUT; points>0. Partial UNIQUE(business_id,source_order_id) WHERE transaction_type='EARN'. Ledger append-only; no conversion into partner credits.

### E18 partner_credit_exchange_requests
Kolom: id, business_id, partner_profile_id, request_number, product_reference_id, product_name_snapshot, quantity, credits_required, status, requested_at, approved_at?, fulfilled_at?. UNIQUE business/id and business/request_number. FK E11. product_reference_id opaque central catalog ID. CHECK quantity>0, credits_required>0; status PENDING/APPROVED/REJECTED/FULFILLED/CANCELLED. Debit only after approval and according to central rules; rejection never debits.

### E19 partner_credit_exchange_allocations
Kolom: id, business_id, exchange_request_id, credit_lot_id, credits_used, created_at. UNIQUE business/id; FK E18/E13 tenant-aware. CHECK credits_used>0. Aggregate allocation equals request credits_required on fulfillment; same partner; FEFO; no debit on pending/rejected.

### E20 partner_rewards (LOCAL cache)
Kolom: id, business_id, central_reward_id, reward_version, reward_name, reward_type, points_required, reward_terms, valid_from?, valid_until?, status, synced_at?. UNIQUE business/id and UNIQUE(business_id,central_reward_id,reward_version). FK business to A1; central_reward_id opaque. CHECK reward_type PRODUCT/DISCOUNT/OTHER; points_required>0; status ACTIVE/INACTIVE. Server E28 is authoritative; E21 stores snapshots.

### E21 partner_reward_redemptions
Kolom: id, business_id, partner_profile_id, reward_id, reward_name_snapshot, points_required_snapshot, status, requested_at, approved_at?, fulfilled_at?. UNIQUE business/id. FK E11/E20 tenant-aware. CHECK status PENDING/APPROVED/REJECTED/FULFILLED/CANCELLED; points_required_snapshot>0. Snapshot preserved; debit only when approved/fulfilled as defined; cancellation after debit requires reversal.

### E22 partner_point_redemption_allocations
Kolom: id, business_id, redemption_id, point_lot_id, points_used, created_at. UNIQUE business/id; FK E21/E16. CHECK points_used>0; aggregate allocation equals snapshot points cost; FEFO and partner ownership; atomic.

### E23 promotions
Kolom: id, business_id, promotion_code, promotion_name, promotion_type, promotion_config, start_at, end_at, status, created_at, updated_at. UNIQUE business/id, business/promotion_code. CHECK type DISCOUNT/REWARD/OTHER; end_at>start_at; status DRAFT/SCHEDULED/ACTIVE/ENDED/CANCELLED. Any applied benefit needs transaction/order snapshot; never recalculate old order from changed promotion.

### E24 promotion_audiences
Kolom: id, business_id, promotion_id, audience_type, segment_id?, customer_id?, created_at. UNIQUE business/id. FK E23, nullable E25, nullable B1. CHECK audience_type ALL/SEGMENT/SELECTED_CUSTOMERS with exclusive target rules: ALL => segment/customer NULL; SEGMENT => segment_id set/customer NULL; SELECTED_CUSTOMERS => customer_id set/segment NULL. If multiple selected customers are intended, use one row per customer.

### E25 customer_segments
Kolom: id, business_id, segment_code, segment_name, criteria_config, is_system_segment, status, created_at, updated_at. UNIQUE business/id, business/segment_code. CHECK is_system_segment 0/1; status ACTIVE/INACTIVE. criteria_config JSON versioned and validated; changes affect future audience evaluation, not sent campaign history.

### E26 promotion_communications
Kolom: id, business_id, promotion_id, customer_id, status, prepared_at, opened_at?, confirmed_sent_at?, created_by_user_id?. UNIQUE business/id. FK E23/B1/A2 tenant-aware. CHECK status PREPARED/OPENED/CONFIRMED_SENT/CANCELLED; OPENED requires opened_at; CONFIRMED_SENT requires confirmed_sent_at. Consent B5 checked at preparation/send. WhatsApp open does not mean sent. E26 has no FK back to G13; G13 communication_logs.promotion_communication_id is the sole nullable link (DEC-089).

## 5. Server-authoritative tables

### E27 partner_program_rules (SERVER)
Kolom: id, rule_code, version_number, rule_snapshot JSON, effective_from, effective_until?, status, created_by_admin_id, created_at. PK id; UNIQUE(rule_code,version_number). FK created_by_admin_id to H central_admin_users. CHECK version_number>0; status DRAFT/ACTIVE/INACTIVE; effective_until>effective_from. Version immutable; create new version rather than overwrite. No FK to E12 LOCAL.

### E28 central_partner_rewards (SERVER)
Kolom: id, reward_code, reward_name, description?, reward_type, point_cost?, credit_cost?, reward_snapshot JSON, status, effective_from, effective_until?, created_at, updated_at. PK id; UNIQUE reward_code. CHECK reward_type PRODUCT/VOUCHER/OTHER; point_cost/credit_cost nullable but if set >0; status ACTIVE/INACTIVE; effective window valid. Server is authoritative; E20 is local cache. No FK to E20.

## 6. Cross-domain transactions and idempotency

1. **Customer points:** C full handover → E6 lot + E7 EARN exactly once. Partial handover and cancelled order do not earn points. E8–E10 redemption consumes lot FEFO and ledger atomically.
2. **Partner credit:** E13 lot grant is accepted only from validated server grant_reference_id; one B10 order consumes one credit under DEC-065. B10 save + E14 USE + E15 allocations atomically; failed order save must not consume credit.
3. **Partner points:** full handover from C triggers E16/E17 EARN once. Not on order creation, partial handover, or rework.
4. **Partner returns:** E14 RESTORE/REVERSAL only after required central approval; local offline request is not final approval.
5. **Reward redemption/exchange:** snapshot E9/E21/E18 before fulfillment; pending/rejected does not debit; approved fulfillment and lot allocations atomically debit.
6. **Promotion:** E23/E24 audience snapshot and E26 communication are tenant-scoped; check B5 consent. G13 references E26 only in one direction.
7. **Sync:** server grants/rules/rewards carry stable IDs and version; local cache records synced_at and never overwrites a newer server version with stale data.

## 7. Index minimum kandidat

- E1 business/status; E2 program/level and tier_code unique.
- E3 customer/program/status; membership_number unique; partial active unique.
- E4 membership/effective_at.
- E5 business/enabled.
- E6 customer/earned_at/status; source_order partial unique.
- E7 customer/created_at; source_order earn partial unique; point_lot_id.
- E8 reward_code/status; E9 customer/status/requested_at; E10 redemption/lot.
- E11 partner_code/status; partial active unique.
- E12 central_rule_id/version unique; effective range.
- E13 grant_reference unique; partner/expires/status FEFO.
- E14 partner/created_at; source_order USE partial unique; lot FK.
- E15 order unique; credit_transaction/lot.
- E16 partner/expires/status; source_order partial unique.
- E17 partner/created_at; source_order EARN partial unique; lot FK.
- E18 request_number/status; E19 exchange_request/lot.
- E20 central_reward/version unique; E21 partner/status/requested_at; E22 redemption/lot.
- E23 promotion_code/status/effective window; E24 promotion/audience; E25 segment_code/status; E26 promotion/customer/status.
- E27 rule_code/version; status/effective window. E28 reward_code/status/effective window.
Finalisasi index berdasarkan DAO/query dan EXPLAIN QUERY PLAN.

## 8. Open items dan acceptance

| ID | Temuan | Status |
|---|---|---|
| E-REDEMPTION-01 | Pemotongan poin pada APPROVED atau FULFILLED harus satu lifecycle konsisten untuk E9/E21 | OPEN — perlu konsolidasi keputusan |
| E-POINT-02 | Definisi nilai transaksi eligible untuk customer points dan rounding/rate boundary perlu konsisten dengan B/D | OPEN |
| E-CREDIT-03 | Central grant/restore approval payload, signature, expiry and revocation contract perlu ditutup bersama H | OPEN |
| E-SYNC-04 | Conflict/version rollback untuk cache E12/E20 harus mengikuti H sync contract | REQUIREMENT |
| E-SOURCE-05 | Unique partial source-order key harus diuji terhadap reversal dan multiple program rules | TECH-VERIFY OPEN |
| E-DB-06 | E27/E28 PostgreSQL schema, server FK, admin authorization/RLS, migrations and audit remain open | TECH-VERIFY OPEN |

Acceptance: tenant-negative FK tests; duplicate earn/use/grant rejection; FEFO lot depletion; nonnegative remaining balances; no cross-program/partner/customer allocation; pending/rejected no debit; cancellation reversal; consent enforcement; versioned snapshot immutability; offline queue/retry idempotency; server authorization and signature tests; local/server no-cross-FK; fresh/migration/schema validation. No TECH-VERIFIED until executable schema and tests exist.

**Putusan:** ownership dan local/server boundary Domain E konsisten. Spesifikasi fisik kandidat tersedia untuk review; tidak ada DDL, Room, server migration, build, atau test yang dibuat/dijalankan.

## Addendum finalisasi teknis — DOC-036 (11 Desember 2026)

DOC-036 `docs/TECHNICAL_FINALIZATION_DECISIONS_A-H.md` dan DEC-107–115 pada Decision Register adalah keputusan teknis terbaru dan mengesampingkan status residual yang lebih lama pada dokumen ini bila berbeda.

**Status:** Redemption debit point ditetapkan hanya pada FULFILLED; earning setelah full handover; formula poin dan server DDL tetap deferred; TECH-VERIFY OPEN. Spesifikasi keputusan tidak sama dengan DDL/migration/runtime TECH-VERIFY. Tidak ada implementasi atau pengujian yang diklaim dari addendum dokumentasi ini.
