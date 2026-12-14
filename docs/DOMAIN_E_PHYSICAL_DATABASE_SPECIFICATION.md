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
Kolom tetap: id, business_id, partner_code, partner_status, joined_at?, activated_at?, terminated_at?, created_at, updated_at. id UUIDv4 TEXT. UNIQUE(business_id,id), UNIQUE(business_id,partner_code); FK business ke A1 ON DELETE RESTRICT. CHECK partner_status PENDING/ACTIVE/SUSPENDED/TERMINATED; partial UNIQUE(business_id) WHERE partner_status='ACTIVE' membatasi satu profil ACTIVE per usaha. business_id dan partner_code immutable. Transisi status hanya PENDING→ACTIVE atau TERMINATED; ACTIVE→SUSPENDED atau TERMINATED; SUSPENDED→ACTIVE atau TERMINATED; TERMINATED terminal. Rejoin wajib membuat profil baru, bukan mengaktifkan kembali profil TERMINATED. Perubahan ke ACTIVE hanya boleh berasal dari server sync terautentikasi dan tervalidasi; UI lokal tidak dapat mengaktifkan profil. Setiap transisi wajib menjaga konsistensi activated_at/terminated_at (ACTIVE memiliki activated_at dan terminated_at NULL; TERMINATED memiliki terminated_at; status lain tidak boleh mengarang timestamp terminal).

### E12 partner_program_rules (LOCAL cache)
Kolom tetap: id, business_id, central_rule_id, rule_version, rule_type, rule_config, effective_from, effective_until?, synced_at?, created_at. UNIQUE(business_id,id), UNIQUE(business_id,central_rule_id,rule_version). FK hanya business ke A1; central_rule_id opaque server ID, bukan FK lintas DB. CHECK rule_version>0; rule_type CREDIT/POINT/EXCHANGE/REWARD; effective_until > effective_from bila terisi. rule_config wajib JSON valid dan divalidasi terhadap schema spesifik rule_type. Untuk M3 hanya rule_type=CREDIT yang boleh dipakai; POINT/EXCHANGE/REWARD tidak aktif dalam M3. Untuk central_rule_id yang sama, effective interval antarversi tidak boleh overlap. Versi lebih rendah tidak boleh menggantikan versi lebih tinggi; konflik sync ditolak/diisolasi, bukan last-write-wins. Saat waktu order harus ditemukan tepat satu aturan CREDIT yang sudah tersinkron/tervalidasi dan sedang efektif; nol atau lebih dari satu kandidat berarti fail-closed. Tidak ada TTL cache arbitrer: offline memakai aturan tervalidasi terakhir hanya selama effective interval. Index lookup: (business_id,rule_type,effective_from,effective_until).

### E13 partner_credit_lots
Kolom: id, business_id, partner_profile_id, grant_reference_id, credits_granted, credits_remaining, granted_at, expires_at, status, grant_payload_json, grant_signature, grant_signing_key_id. UUIDv4 TEXT id; UNIQUE(business_id,id), UNIQUE(business_id,grant_reference_id). FK E11 tenant-aware dengan ON DELETE RESTRICT. Tambahan tiga kolom bukti grant adalah bagian kontrak fisik M3 (DEC-143). grant_payload_json menyimpan exact versioned claims JSON yang diterima; grant_signature menyimpan Base64 DER ECDSA P-256/SHA-256; grant_signing_key_id menunjuk pinned grant-verification key yang dikenal. Grant memakai RFC 8785 JCS dan purpose/context domain-separated dari signature H2. Claims minimum: schema_version, grant_reference_id, business_id, partner_profile_id, credits_granted, granted_at, expires_at. Verifikasi signature dan kecocokan semua claims dengan kolom lot wajib sebelum insert/aktivasi. Tidak ada grant manual dari UI lokal.

grant_reference_id unik per business; sync ulang grant identik adalah idempotent no-op, sedangkan ID sama dengan payload/claims berbeda ditolak sebagai konflik. Identitas dan nilai grant immutable; koreksi melalui reversal/approval, bukan UPDATE lot. credits_granted dan credits_remaining INTEGER unit kredit utuh; CHECK credits_granted>0 dan credits_remaining BETWEEN 0 AND credits_granted. Masa berlaku 12 bulan kalender UTC sejak granted_at; expires_at dihitung dengan mempertahankan tanggal kalender yang sama pada bulan target, atau clamp ke hari terakhir bulan target bila tanggal yang sama tidak tersedia (contoh 29 Februari pada tahun non-kabisat). expires_at harus lebih besar dari granted_at. Lot eligible hanya jika status ACTIVE, credits_remaining>=1, dan expires_at > waktu order. FEFO: expires_at ASC, granted_at ASC, id ASC. Index (business_id,partner_profile_id,expires_at,granted_at,id). Perubahan credits_remaining hanya dalam transaksi atomik dengan E14 USE, E15 allocation, dan order.

### E14 partner_credit_transactions
Kolom tetap: id, business_id, partner_profile_id, credit_lot_id?, transaction_type, direction, credits, source_order_id?, reference_transaction_id?, central_approval_id?, created_at. UUIDv4 TEXT id; UNIQUE(business_id,id). FK tenant-aware ke E11; credit_lot_id ke E13, source_order_id ke B10, dan reference_transaction_id ke E14 dengan business scope yang sama. central_approval_id opaque server reference, bukan FK lintas database. Untuk slice M3 hanya USE yang diimplementasikan: transaction_type=USE, direction=OUT, credits=1, credit_lot_id NOT NULL, source_order_id NOT NULL. USE harus merujuk lot dan order pada business yang sama serta partner_profile_id yang sama dengan E13 lot. Partial UNIQUE(business_id,source_order_id) WHERE transaction_type='USE' memastikan maksimal satu USE per order. USE normal tidak memerlukan central approval. Jenis GRANT/EXPIRE/RESTORE/EXCHANGE/REVERSAL dapat tetap menjadi enum domain penuh tetapi tidak diimplementasikan oleh slice M3; grant dicatat oleh signed E13 lot, bukan E14 GRANT. CHECK credits>0 dan aturan kondisional USE ditegakkan DB-side. Ledger append-only: UPDATE/DELETE ditolak trigger. Koreksi/restore/reversal hanya sebagai baris kompensasi baru dengan reference_transaction_id dan central approval; ketika offline, permintaan koreksi hanya masuk approval queue dan tidak mengubah saldo.

### E15 partner_credit_usage_allocations
Kolom tetap: id, business_id, credit_transaction_id, credit_lot_id, order_id, credits_used, created_at. UUIDv4 TEXT id; UNIQUE(business_id,id), UNIQUE(business_id,order_id), UNIQUE(business_id,credit_transaction_id). FK tenant-aware ke E14, E13, dan B10. CHECK credits_used=1 pada slice M3. E14 USE yang direferensikan harus memiliki transaction_type=USE, direction=OUT, credits=1, credit_lot_id yang sama, source_order_id=order_id yang sama, business_id sama, dan partner_profile_id yang sama dengan E13 lot. B10 order harus berada pada business yang sama. FK composite wajib dipakai sejauh candidate key memungkinkan; trigger BEFORE INSERT/UPDATE dan/atau validasi transaksi harus menegakkan kesamaan relasi lintas tabel yang tidak dapat dinyatakan oleh FK biasa. Satu E14 USE wajib memiliki tepat satu E15 yang cocok; tidak boleh ada allocation orphan. E15 append-only; UPDATE/DELETE ditolak trigger. Satu order memakai satu lot dan satu kredit; multi-lot allocation tidak termasuk M3 dan memerlukan keputusan baru.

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

1. **Customer points:** C full handover is the source fact for E6 lot + E7 EARN exactly once per order. Partial handover and cancelled order do not earn points. E8–E10 redemption consumes lot FEFO and ledger atomically. E5/E6/E7/E8/E9/E10 remain MVP Lanjutan under current classification; this is not automatically available in M4.
2. **Partner credit M3 (DEC-130/133/140–145):** E13 lot is accepted only after validating the signed server grant (JCS + pinned grant key) and matching claims; duplicate identical grant is a no-op. One B10 order consumes exactly one whole credit from one eligible E13 lot by FEFO. E13 debit + E14 USE + E15 allocation + G3 number + B10–B12 + A6 audit are one Room transaction; any failure rolls back all effects. No network call inside the transaction. Idempotency lookup precedes entitlement/credit checks after actor/session/tenant/permission validation (DEC-136).
3. **Partner points:** full handover from C is the source fact for E16/E17 EARN once. Not on order creation, partial handover, or rework. E16/E17 remain MVP Lanjutan under current classification.
4. **Partner returns:** E14 RESTORE/REVERSAL is outside the M3 USE-only implementation slice and requires a validated central approval; offline request only queues approval and never changes E13 balance. The production server grant/restore/revocation API and signed payload contract remain an integration blocker.
5. **Reward redemption/exchange:** snapshot E9/E21/E18 before fulfillment; pending/rejected does not debit; approved fulfillment and lot allocations atomically debit.
6. **Promotion:** E23/E24 audience snapshot and E26 communication are tenant-scoped; check B5 consent. G13 references E26 only in one direction.
7. **Sync:** server grants/rules/rewards carry stable IDs and version; local cache records synced_at and never overwrites a newer server version with stale data.

## 6A. Kontrak fakta full handover dari Domain C — M4

1. Sumber fakta full handover adalah data durable Domain C: satu atau lebih C11/C12 COMPLETED yang secara agregat memenuhi seluruh kuantitas setiap item order, dan B10.order_status telah menjadi HANDED_OVER. Partial handover, rework, ready-for-handover, dan pembatalan tidak memenuhi trigger.
2. Identitas idempotensi bisnis adalah (business_id, source_order_id) untuk satu grant per jenis program. E6/E7 memiliki partial UNIQUE berdasarkan source_order_id; E16/E17 juga wajib menegakkan satu EARN per order. Jangan membuat grant berdasarkan jumlah header C11 karena satu order dapat mempunyai beberapa handover parsial.
3. Domain C hanya menulis C11/C12 dan B10 sesuai kontraknya. Service/use case Domain E yang memiliki hak menulis E6/E7 atau E16/E17. Tidak ada UPDATE saldo/ledger E oleh C.
4. Jika tabel E terkait belum tersedia/aktif pada instalasi M4, C tetap menyimpan fakta full handover. Setelah E loyalty slice diaktifkan, E harus merekonsiliasi fakta C yang belum diberi grant dan membuat grant/ledger secara idempotent. Fakta C11/C12 tidak boleh dihapus atau ditimpa untuk menandai proses poin.
5. Bila E loyalty slice sudah tersedia dalam build gabungan, E dapat dipanggil sebagai bagian dari transaksi Room yang sama agar C11/C12, B10, E lot, dan E ledger commit/rollback bersama. Boundary kepemilikan tetap pada service E; C tidak menjalankan SQL langsung ke tabel E.
6. Grant hanya boleh dibuat bila program/reward rule yang berlaku tersedia, tervalidasi, dan aktif. Nilai poin, basis perhitungan, eligibility minimum, pembulatan, expiry, serta perilaku ketika program tidak aktif harus berasal dari kontrak E5/E12 yang disahkan; M4 tidak mengarang angka atau aturan.
7. Cancellation/reversal setelah grant ditangani E melalui transaksi kompensasi baru dan referensi grant asal. Tidak menghapus E ledger.

Status integrasi: Trigger full handover telah ditetapkan sebagai fakta sumber; perhitungan/grant customer dan partner points belum dapat dinyatakan implementable hanya dari M4 karena E6/E7 dan E16/E17 berada di luar slice M3, dan formula program harus disahkan sebelum tabel E terkait diaktifkan.

## 7. Index minimum kandidat

- E1 business/status; E2 program/level and tier_code unique.
- E3 customer/program/status; membership_number unique; partial active unique.
- E4 membership/effective_at.
- E5 business/enabled.
- E6 customer/earned_at/status; source_order partial unique.
- E7 customer/created_at; source_order earn partial unique; point_lot_id.
- E8 reward_code/status; E9 customer/status/requested_at; E10 redemption/lot.
- E11 partner_code/status; partial active unique; status transition and immutable identity enforcement.
- E12 central_rule_id/version unique; effective range; lookup (business_id,rule_type,effective_from,effective_until).
- E13 grant_reference unique; partner/expires/granted_at/id FEFO; grant signature/key lookup as required by verification.
- E14 partner/created_at; source_order USE partial unique; lot FK; append-only triggers.
- E15 order and credit_transaction unique; composite relationship enforcement to E14/E13/B10; append-only triggers.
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
| E-CREDIT-03 | Local E13 signed-grant verification and M3 USE/E14/E15 rules are resolved by DEC-140–145; production central API contract for grant, restore/reversal, revocation, key lifecycle and sync payload remains unavailable | OPEN — server integration blocker; local M3 contract RESOLVED |
| E-SYNC-04 | E12 version rollback, overlapping effective windows, and conflict handling are specified by DEC-142; E20 cache sync remains governed by later-scope H sync contract | RESOLVED for E12 M3 slice; REQUIREMENT for E20 later scope |
| E-SOURCE-05 | Unique partial source-order key harus diuji terhadap reversal dan multiple program rules | TECH-VERIFY OPEN |
| E-DB-06 | E27/E28 PostgreSQL schema, server FK, admin authorization/RLS, migrations and audit remain open | TECH-VERIFY OPEN |

Acceptance: tenant-negative FK tests; duplicate earn/use/grant rejection; FEFO lot depletion; nonnegative remaining balances; no cross-program/partner/customer allocation; pending/rejected no debit; cancellation reversal; consent enforcement; versioned snapshot immutability; offline queue/retry idempotency; server authorization and signature tests; local/server no-cross-FK; fresh/migration/schema validation. For M3 E11–E15 additionally test every allowed/forbidden E11 status transition and immutable identity; E12 malformed config, lower version, overlapping intervals, zero/multiple effective CREDIT rules, offline effective-window boundary; E13 valid/tampered/unknown-key grant signature, claim-to-column mismatch, duplicate idempotent grant, calendar expiry including leap day/month-end, FEFO tie-breakers and expiry boundary; E14 conditional USE checks, tenant/partner mismatch and UPDATE/DELETE rejection; E15 E14/E13/B10 cross-link mismatch, orphan/duplicate allocation rejection, append-only triggers, failure injection after E13 debit/E14 insert/E15 insert/A6 failure, concurrent orders competing for the final credit, idempotent retry and balance reconciliation. No TECH-VERIFIED until executable schema and tests exist.

**Putusan:** ownership dan local/server boundary Domain E konsisten. Spesifikasi fisik kandidat tersedia untuk review; tidak ada DDL, Room, server migration, build, atau test yang dibuat/dijalankan.

## Addendum finalisasi teknis — DOC-036 (11 Desember 2026)

DOC-036 `docs/TECHNICAL_FINALIZATION_DECISIONS_A-H.md` dan DEC-107–115 pada Decision Register adalah keputusan teknis terbaru dan mengesampingkan status residual yang lebih lama pada dokumen ini bila berbeda.

**Status:** Redemption debit point ditetapkan hanya pada FULFILLED; earning setelah full handover; formula poin dan server DDL tetap deferred; TECH-VERIFY OPEN. Spesifikasi keputusan tidak sama dengan DDL/migration/runtime TECH-VERIFY. Tidak ada implementasi atau pengujian yang diklaim dari addendum dokumentasi ini.


## Addendum M3 — finalisasi fisik E11–E15 berdasarkan DEC-141–145 (13 Desember 2026)

Addendum ini mengikat E11–E15 pada slice M3 LOCAL saja; tidak mengubah scope E1–E10/E16–E28 dan tidak mempromosikan server E27/E28 ke migration lokal.

- **E11:** immutable business_id/partner_code; lifecycle status dan satu profil ACTIVE per business sebagaimana definisi tabel; ACTIVE hanya dari server sync terautentikasi.
- **E12:** cache CREDIT tervalidasi dan effective-dated; versi monotonic, interval satu central_rule_id tidak overlap, tepat satu aturan efektif saat order; tidak ada TTL arbitrer atau last-write-wins.
- **E13:** tiga kolom grant proof ditambahkan; JCS + ECDSA P-256/SHA-256 dengan key/purpose berbeda dari H2; claims wajib cocok dengan row; grant server-only dan immutable; saldo integer; expiry 12 bulan kalender UTC dengan clamp tanggal akhir bulan; FEFO deterministic.
- **E14:** M3 hanya mencatat USE satu kredit OUT per order; ledger append-only; koreksi dan jenis transaksi lain deferred dan tidak boleh memutasi saldo offline.
- **E15:** tepat satu allocation untuk setiap USE; cross-table identity/tenant/lot/order matching wajib ditegakkan dengan composite FK dan/atau trigger; allocation append-only.
- **Atomicity:** debit E13, E14 USE, E15 allocation, G3, B10–B12, dan A6 audit berada dalam satu transaksi Room; seluruhnya rollback bila satu tahap gagal. Tidak ada network call di dalam transaksi.

**Batas integrasi pusat:** signature grant dapat diuji menggunakan signed fixtures lokal, tetapi kontrak produksi API/server untuk grant, restore/reversal, revocation, key lifecycle, dan sync belum tersedia. E-CREDIT-03 tetap OPEN untuk integrasi pusat. DEC-127 migration order tidak berubah: v7→v8 G3 saja; v8→v9 H2+E11–E15 saja.

**Status:** E11–E15 local M3 physical specification resolved for implementation design; DDL/Room entities, migration v8→v9, trigger implementation, server grant API, and automated acceptance remain unimplemented/TECH-VERIFY OPEN. No implementation or test is claimed by this documentation update.

## Addendum koreksi audit M3-B3 — E11 & E12 hardening (13 Desember 2026)

Tanpa mengubah skema tabel, kolom, indeks, trigger, migration v1–v9, `AppDatabase.version = 9`, ataupun DEC-140–145, implementasi lokal M3-B3 (E11–E12) menerapkan batas keamanan berikut:

1. **E12 Trust Boundary (`stageUnverifiedRule` vs `syncCentralRule`):**
   - Pemanggil lokal hanya dapat memanggil `stageUnverifiedRule(UntrustedPartnerProgramRuleDraft)` yang tidak menerima field `syncedAt` dan selalu menyimpan `synced_at = NULL`.
   - Penulisan atau promosi `synced_at != NULL` hanya diizinkan melalui `syncCentralRule(CentralPartnerRuleSyncEnvelope)` yang memvalidasi envelope lewat `PartnerProgramRuleSyncAuthenticator` dan menerbitkan token `VerifiedPartnerProgramRuleSync` (`sealed interface` dengan implementasi `private` di file yang sama, tanpa `mint*` helper).
   - `AppContainer` secara default memasang `UnprovisionedPartnerProgramRuleSyncAuthenticator` (fail-closed -> `PartnerRuleFailure.UntrustedSyncChannel`) karena protokol payload/tanda tangan sync pusat E12 belum dibekukan.
2. **E11 Replay Protection via Ledger Atomik A6 (`audit_logs`):**
   - Di dalam `synchronized(writeLock)` dan `database.runInTransaction`, `RoomPerfumePartnerProfileRepository.activateProfileFromServerSync` membaca dan menulis ledger `audit_logs` (`actor_type = 'SYSTEM'`, `actor_user_id = NULL`, `action = 'E11_PARTNER_ACTIVATION_SYNC'`, `correlation_id = sync_id`, `after_data` menyimpan `sync_id`, `issued_at`, `claims_sha256`).
   - Replay `sync_id` yang pernah dikonsumsi ditolak (`ReplayDetected`) bila profil kini `SUSPENDED`/`TERMINATED`, bila `sync_id` sudah pernah dipakai untuk profil/claims berbeda, atau bila sudah disupersede bukti lebih baru; idempotent no-op hanya diizinkan jika state `ACTIVE` hasil `sync_id` tersebut masih bertahan. `issued_at` yang tidak lebih baru (`<= updatedAt` pada `SUSPENDED` atau `<= maxPriorIssuedAt`) ditolak sebagai `StaleActivationProof`.
   - **Contract gap E11:** kontrak server belum menetapkan jendela freshness TTL `issued_at`, nomor urut monotonik `sync_sequence` dari pusat, ataupun mekanisme anti-clock-rollback perangkat untuk device drift offline.
3. **E12 `CREDIT` Business-Schema Gate (P2):**
   - `PartnerProgramRuleConfigValidator` memvalidasi sintaks objek JSON ketat (RFC 8259/8785 via JCS, menolak duplikat key) dan menghasilkan status `PartnerRuleBusinessConfigStatus.SYNTAX_ONLY_UNVALIDATED`.
   - `selectOperationalCreditRule` menjalankan `PartnerCreditRuleBusinessValidator`; `AppContainer` secara default memasang `UncontractedCreditRuleBusinessValidator` (fail-closed -> `PartnerRuleFailure.CreditBusinessSchemaUncontracted`) tanpa mengarang field bisnis atau default `CREDIT`.
   - **Contract gap E12:** skema field bisnis wajib `rule_config` untuk `rule_type = 'CREDIT'` dan format autentikasi envelope sync pusat E12 masih menunggu pembekuan kontrak server.
4. **DAO Access Audit & Repository-Only Enforcement:**
   - Seluruh primitif Room (`insertRawSync`, `updateRawSync`, `updateEffectiveUntilAndSyncedAtRawSync`, dan `@Transaction` helper `execute*RawSync`) pada `PerfumePartnerProfileDao` dan `PartnerProgramRuleDao` berstatus `protected` (`abstract`/`open`). `updateEffectiveUntilAndSyncedAtRawSync` juga mengunci `WHERE ... AND synced_at IS NULL` sehingga baris tersinkron tidak pernah termutasi ulang. Seluruh bridge kompatibilitas B1 (`insertSync`, `updateSync`, `updateEffectiveUntilSync`) telah dihapus total dari `app/src/main`.
   - Metode tulis DAO (`persistNewPendingProfileSync`, `persistAuthenticatedActivationSync`, `persistNonActiveTransitionSync(access, businessId, profileId, targetStatus, transitionTimestampUtcMillis)`, `stageUnverifiedRuleSync`, dan `persistVerifiedCentralRuleSync`) berstatus `internal` (`final`), bertanda `@RepositoryOnlyPartnerDaoWrite` (`@RequiresOptIn(level = ERROR)`), dan mensyaratkan witness `sealed interface` (`E11PartnerProfileDaoWriteAccess` / `E12PartnerRuleDaoWriteAccess`) yang hanya diimplementasikan oleh `private object RepoWriteAccess` di dalam `final class RoomPerfumePartnerProfileRepository` / `RoomPartnerProgramRuleRepository` dengan verifikasi identitas objek (`===`). Pemisahan submodul Gradle terpisah tidak dilakukan karena kontrak CI (`android-debug.yml`) dan aturan scope mengunci `AppDatabase` serta `app/schemas/.../9.json` di modul `:app`; sebagai gantinya, uji bytecode (`E11E12DaoWriteAccessEnforcementTest`) memeriksa seluruh `.class` produksi `src/main` untuk membuktikan nol bypass, nol proxy/subclass, dan nol SQL mutasi liar. Test kontrak/trigger SQLite M3-B1 memakai fixture test-only `E11E12TestSqlFixture` di `app/src/test`.

