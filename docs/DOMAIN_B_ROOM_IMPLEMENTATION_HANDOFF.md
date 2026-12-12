# DOC-046 — Domain B Room Implementation Handoff

**Status:** SCHEMA IMPLEMENTED IN REPOSITORY; MIGRATION/STRUCTURAL CI PASS; PHYSICAL-DEVICE VERIFICATION NOT VERIFIED; M3 ORDER RUNTIME NOT IMPLEMENTED  
**Normative inputs:** DOC-045, DEC-126, Data Dictionary Final (B1–B15), ERD Induk Final, migration plan v5–v11.  
**Scope:** Local Room/SQLite only; migration v6→v7. This handoff does not authorize feature/UI implementation ahead of its milestone.

## 1. Gate and exact scope

Repository saat ini melacak Room schema v7; `AppDatabase.kt` mendeklarasikan `version = 7` dan mendaftarkan `MIGRATION_6_7`. Schema export `7.json` memuat 20 entitas: 8 fondasi A dan 12 tabel Domain B (B1–B4, B6–B13). M1-05 (A6) dan M1-06 (A7) tetap PASS dan tidak dibuka ulang.

Bukti CI terbaru yang diperiksa: commit `34ed8f04f3164988521e7e9807964562eb34fd6c`, GitHub Actions run #282 (`48953175862`) berstatus success pada 12 Desember 2026. Job menjalankan `:app:testDebugUnitTest`, `:app:assembleDebug`, dan verifikasi ekspor Room schema v7. `RoomMigrationV1ToV7IntegrationTest` mencakup migrasi v1→v7, schema parity fresh/migrated, pemeriksaan FK/integrity, dan 51 trigger. Bukti ini adalah CI/Robolectric, bukan uji perangkat Android fisik.

- Jangan mengulang pembuatan Entity, migration 6→7, atau schema export yang sudah ada tanpa temuan baru.
- Lanjutkan audit hanya pada gap teknis yang belum terbukti; M3 order runtime tetap dinonaktifkan sampai M1-08/G3 PASS.
- Do not change applicationId `com.sumberbarokah.zamira`, namespace `com.nizamkhadijah.laundrymanagement`, or existing migrations/schema history v1–v7.
- Do not change the frozen downstream version sequence.

Migration 6→7 creates exactly:
- B1–B4: `customers`, `customer_notes`, `customer_preferences`, `customer_follow_ups`.
- B6–B9: `service_categories`, `services`, `service_variants`, `service_additional_fees`.
- B10–B13: `orders`, `order_items`, `order_adjustments`, `order_revisions`.

Must NOT create B5 `customer_consents`, B14 `order_work_groups`, B15 `order_work_group_items`, placeholders, or dummy rows. M3 order creation remains disabled until M1-08/G3 PASS.

## 2. Required Room deliverables

1. Twelve Room Entity classes matching the column matrix in section 3: B1–B4 (4 entities) and B6–B13 (8 entities). B5, B14, and B15 are explicitly excluded from migration v6→v7.
2. Room schema version 7 export at `app/schemas/com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase/7.json`.
3. `MIGRATION_6_7`, registered after `MIGRATION_5_6`; do not edit historical migrations.
4. DAO interfaces only for actual M2/M3 use cases; do not invent broad CRUD APIs.
5. A single canonical Domain B trigger installer used by fresh-install callback, migration path and database open/verification. Installer must compare/verify managed trigger SQL, not silently trust `IF NOT EXISTS`.
6. Migration/instrumentation tests listed in DOC-045 and Test Strategy Acceptance Matrix.
7. Fresh-v7 and upgraded-v6 schema parity evidence, including trigger definitions and `PRAGMA foreign_key_check`.

Do not add unrelated UI, repository/use-case feature work, seeds, network sync, FTS5, or speculative indexes in this task.

## 3. Entity-to-table column matrix

Use TEXT UUID identifiers, INTEGER epoch-millisecond timestamps, INTEGER Rupiah, INTEGER grams/quantity and TEXT enums. Every table has `id TEXT NOT NULL PRIMARY KEY`, `business_id TEXT NOT NULL`, `UNIQUE(business_id,id)`, and a RESTRICT FK `business_id → businesses(id)`.

| Table | Required columns | Nullable columns / key details |
|---|---|---|
| B1 customers | customer_number, name, normalized_name, status, credit_limit_amount, created_at, updated_at | phone, normalized_phone, address, notes; UNIQUE(business_id,customer_number); credit_limit default 0; NULL limit means unlimited |
| B2 customer_notes | customer_id, note_type, content, created_by_user_id, created_at, updated_at, status | none; actor is required for every new note |
| B3 customer_preferences | customer_id, preference_key, preference_value, value_type, updated_at | updated_by_user_id; UNIQUE(business_id,customer_id,preference_key) |
| B4 customer_follow_ups | customer_id, follow_up_type, description, status, created_at | due_at, assigned_user_id, completed_at, cancelled_at |
| B6 service_categories | name, code, sort_order, status, created_at, updated_at | description; UNIQUE(business_id,code); sort_order default 0 |
| B7 services | category_id, service_code, name, unit_code, pricing_mode, base_price, status, created_at, updated_at | estimated_duration_minutes, description; UNIQUE(business_id,service_code) |
| B8 service_variants | service_id, variant_code, name, pricing_mode, weight_rounding_mode, created_at, updated_at | fixed_price, adjustment_type, adjustment_value, minimum_weight_grams, minimum_fee, weight_rounding_increment_grams, estimated_duration_minutes, cutoff_time; unique service/code and candidate key (business_id,service_id,id) |
| B9 service_additional_fees | fee_code, name, applicability_scope, calculation_type, is_optional, application_mode, status | service_id, amount, percentage_basis_points, description; amount vs basis-points pair is exclusive |
| B10 orders | customer_id, order_number, idempotency_key, payload_hash, order_status, payment_status, subtotal, discount_total, additional_fee_total, grand_total, created_by_user_id, created_at, updated_at | estimated_completion_at, actual_completed_at, handed_over_at, notes; unique order_number and idempotency_key per business |
| B11 order_items | order_id, service_id, service_name_snapshot, service_code_snapshot, unit_code_snapshot, quantity, unit_price, base_price_snapshot, pricing_formula_snapshot, line_subtotal, line_discount, line_additional_fee, line_total, created_at | variant_id, variant_name_snapshot, actual_weight_grams, billable_weight_grams; candidate keys (business_id,id) and (business_id,order_id,id) |
| B12 order_adjustments | order_id, adjustment_type, calculation_type, calculation_value, calculated_amount, created_by_user_id, created_at | order_item_id, adjustment_direction, service_additional_fee_id, fee_code_snapshot, fee_name_snapshot, calculation_type_snapshot, calculation_value_snapshot, calculation_base_amount_snapshot, reason, approved_by_user_id |
| B13 order_revisions | order_id, revision_number, revision_type, before_snapshot, after_snapshot, reason, created_by_user_id, created_at | approved_by_user_id; unique (business_id,order_id,revision_number) |

Do not infer unlisted columns. Preserve exact names and affinities in the SQL contract and DOC-045. Where Room requires an index to represent a candidate key, use an explicit named unique @Index.

## 4. Mandatory composite foreign keys

Every relation below includes `business_id`; do not replace it with a standalone ID FK.

| Child | Child columns | Parent | Parent columns |
|---|---|---|---|
| B2 | business_id, customer_id | B1 | business_id, id |
| B2 | business_id, created_by_user_id | A2 users | business_id, id |
| B3 | business_id, customer_id | B1 | business_id, id |
| B3 | business_id, updated_by_user_id | A2 users | business_id, id |
| B4 | business_id, customer_id | B1 | business_id, id |
| B4 | business_id, assigned_user_id | A2 users | business_id, id |
| B7 | business_id, category_id | B6 | business_id, id |
| B8 | business_id, service_id | B7 | business_id, id |
| B9 | business_id, service_id | B7 | business_id, id (nullable service_id) |
| B10 | business_id, customer_id | B1 | business_id, id |
| B10 | business_id, created_by_user_id | A2 users | business_id, id |
| B11 | business_id, order_id | B10 | business_id, id |
| B11 | business_id, service_id | B7 | business_id, id |
| B11 | business_id, service_id, variant_id | B8 | business_id, service_id, id |
| B12 | business_id, order_id | B10 | business_id, id |
| B12 | business_id, order_id, order_item_id | B11 | business_id, order_id, id |
| B12 | business_id, service_additional_fee_id | B9 | business_id, id |
| B12 | business_id, created_by_user_id / approved_by_user_id | A2 users | business_id, id |
| B13 | business_id, order_id | B10 | business_id, id |
| B13 | business_id, created_by_user_id / approved_by_user_id | A2 users | business_id, id |

Nullable composite FK actor/variant/item/template columns may be NULL; when populated, the entire tenant-aware relationship must validate. Use RESTRICT. Ensure every referenced composite parent key is explicitly unique.

## 5. Constraints and enforcement allocation

Room Entity native schema must express PK, NOT NULL, defaults, FK and named UNIQUE/non-unique indexes. SQLite triggers installed canonically must enforce enum, boolean, numeric, cross-column and append-only invariants that Room annotations cannot express. Multi-row invariants belong in transaction/use-case validation.

- B1: non-empty customer_number/name/normalized_name; status ACTIVE/ARCHIVED; credit_limit_amount NULL or >=0; phone and normalized_phone nullability must match. Unicode normalization is application-layer deterministic (NFKC, trim, collapse whitespace, locale-independent case-fold; preserve punctuation/diacritics). Phone normalization converts Unicode digits to ASCII, strips separators, preserves leading +, never guesses country code. Persist source + normalized values atomically.
- B2: note_type GENERAL/SERVICE/COMPLAINT/OTHER; status ACTIVE/ARCHIVED; content non-empty; actor required.
- B3: non-empty key; value_type STRING/INTEGER/BOOLEAN/JSON; canonical typed value validation in Kotlin; UTF-8 serialized value <=4096 bytes. JSON parse/canonicalization must not assume a SQLite JSON1 extension.
- B4: type SERVICE/COMPLAINT/PAYMENT/OTHER; status PENDING/COMPLETED/CANCELLED; PENDING has neither terminal timestamp; COMPLETED has completed_at only; CANCELLED has cancelled_at only. Only PENDING may transition to either terminal state; no reopen.
- B6: name/code non-empty; sort_order >=0; status ACTIVE/INACTIVE.
- B7: service_code/name non-empty; unit KG/PCS/PAIR/ITEM; pricing PER_WEIGHT/PER_UNIT/FIXED; base_price >=0; duration NULL or >0; status ACTIVE/INACTIVE.
- B8: FIXED_PRICE requires fixed_price >=0 and both adjustment fields NULL. PRICE_ADJUSTMENT requires fixed_price NULL, adjustment_type FIXED_AMOUNT/PERCENTAGE and adjustment_value >=0. Percentage is basis points. Minimum values NULL or >=0. Rounding NONE requires increment NULL; UP/DOWN/NEAREST requires increment >0. cutoff_time is valid HH:mm when present.
- B9: scope SERVICE_ITEM/ORDER; ORDER requires service_id NULL. SERVICE_ITEM may have service_id NULL (all services) or a specific service. Calculation FIXED/PER_UNIT requires amount >=0 and percentage_basis_points NULL; PERCENTAGE requires amount NULL and basis points >=0. application_mode MANUAL/AUTOMATIC; is_optional 0/1; status ACTIVE/INACTIVE. Calculation uses integer 64-bit arithmetic, half-up rounding per line, no compounding; non-deterministic conditions are MANUAL.
- B10: order_status RECEIVED/IN_PROGRESS/READY_FOR_HANDOVER/PARTIALLY_HANDED_OVER/HANDED_OVER/CANCELLED; payment_status UNPAID/PARTIAL/PAID; all totals >=0; payload_hash is 64 hex SHA-256 chars. Same idempotency key+same hash returns existing order; same key+different hash conflicts. At least one B11 item, totals reconciliation, G3 allocation and A6 audit are one transaction. Order creation remains feature-gated on M1-08/G3 PASS. PARTIALLY_HANDED_OVER requires DEC-093 setting enabled.
- B11: unit snapshot KG/PCS/PAIR/ITEM; quantity >0; money fields >=0. KG weights may be NULL until known and must be >0 when present. Non-KG weight columns must both be NULL. Actual and billable weights are never interchangeable.
- B12: adjustment DISCOUNT/ADDITIONAL_FEE/PRICE_CORRECTION; calculation FIXED/PERCENTAGE; values >=0; DISCOUNT=DEDUCT, ADDITIONAL_FEE=ADD, PRICE_CORRECTION=ADD/DEDUCT plus non-empty reason. Template reference must be applicable to service/scope and snapshots remain immutable. Approval is validated atomically against actor permissions.
- B13: revision_number starts at 1 and increments sequentially per order in a transaction; type EDIT/PRICE_CHANGE/CANCEL/OTHER; reason non-empty; snapshots are canonical JSON objects with schema_version. UPDATE and DELETE prohibited by triggers. Revision + order mutation + recalculated totals + A6 audit are atomic; never mutate payment history.

## 6. Indexes

Use the exact logical paths in DOC-045. Avoid duplicate indexes covered by UNIQUE prefixes. Minimum required non-unique indexes:
- B1 normalized_name + id; normalized_phone + id partial where normalized_phone IS NOT NULL. Customer prefix search must use a BINARY range predicate (`normalized_name >= :prefix AND normalized_name < :prefixUpperBound`) with a tested Unicode-code-point upper-bound helper; do not use plain `LIKE 'prefix%'` because it does not constrain the normalized_name range with the current index.
- B2 customer_id + created_at DESC + id.
- B4 customer_id + created_at DESC + id; pending status/due_at partial; assigned_user_id/status/due_at partial.
- B6 status/sort_order/id.
- B7 category_id; status/name/id.
- B9 service_id partial; status/applicability_scope/service_id.
- B10 customer_id/created_at DESC/id; order_status/created_at DESC/id. Matching DAO queries must order by `created_at DESC, id ASC` so the index satisfies the full deterministic ordering without a temporary B-tree.
- B11 service_id/id child-FK lookup. No extra order index: UNIQUE(business_id,order_id,id) covers order/item prefix.
- B12 order_id/created_at/id; order_id/order_item_id partial.
- No extra B3/B8/B13 index beyond their unique keys unless query-plan evidence proves a missing path.

Use deterministic names `idx_b_<table>_<purpose>` and `ux_b_<table>_<purpose>`. For partial indexes, verify Room schema export and SQLite query plans on the Android SQLite version actually targeted.

## 7. Transaction boundaries

- Customer create/update: source + normalized values; credit-limit mutation + A6 audit atomically.
- Customer note/follow-up mutations: actor and audit requirements enforced in same transaction.
- Order creation: idempotency preflight, G3 number allocation, B10 header, >=1 B11 item, B12 adjustments, totals reconciliation and A6 audit in one transaction. Inject failure after each write and prove rollback.
- Order revision: before/after snapshots, B13 append, B10 update, recalculation and A6 audit in one transaction.
- Concurrent duplicate idempotency requests: serialize writes; exactly one order. Different payload for same key is conflict.
- No transaction may claim G3 is available before M1-08 PASS. Schema creation alone must not call G3 or enable M3.

## 8. Test package required before TECH-VERIFY PASS

Implement tests for:
- Fresh v7 vs upgraded v6 parity: table allowlist, columns, affinities, defaults, nullability, PK, unique/indexes, FK actions, triggers.
- Existing v6 rows preserved; no seed rows.
- B5/B14/B15 absent.
- Cross-business FK rejection on every relationship.
- Wrong-service variant and wrong-order item adjustment rejected.
- Every enum/boolean/negative/cross-column validation; normalization pair mismatch.
- Follow-up status/timestamp and terminal transition behavior.
- Idempotency same-hash dedupe and different-hash conflict; empty order rollback.
- Failure injection across order/revision/A6/G3 transaction.
- B13 UPDATE/DELETE rejected.
- EXPLAIN QUERY PLAN for customer prefix, customer order history, order status list and child FK lookup. See `DOMAIN_B_QUERY_PLAN_AUDIT_STAGE_E.md` for canonical SQL and host SQLite evidence; host results do not replace verification on the Android SQLite version actually shipped on the target device.
- Force-close/reopen at transaction boundaries.
- `PRAGMA foreign_key_check` zero rows and exact sqlite_master allowlist.

All scenarios in DOC-045/Test Strategy remain NOT RUN until runner output, commit and artifacts are recorded. APK build alone is insufficient.

## 9. Handoff decision

**Specification and Room handoff: READY.**  
**Permission to implement and test migration 6→7: READY.** Migration v7 must still pass its own schema parity, migration, rollback, tenant isolation, trigger and device acceptance before release.  
**M3 order runtime: separately BLOCKED by M1-08/G3 PASS.**

The implementation owner must implement exactly this contract and DOC-045. Any schema deviation must be raised as a contract change, not silently improvised.


## Status correction — milestone gates

M1-05 (A6 audit_logs) and M1-06 (A7 onboarding_progress) are PASS. M1-06 evidence includes commit `e72e069`, GitHub Actions #214 PASS, and user-confirmed persistence/resume after closing and reopening the app. Do not re-run or re-open these milestones. Domain B v6→v7 is the next implementation slice; its own tests and TECH-VERIFY remain OPEN until executed.

## Addendum DEC-139 — deferred Room implementation delta (12 Desember 2026)

The table summary and executable rules above describe the existing Room v7 baseline and must not be silently rewritten as if already deployed. The approved target delta is: B1 `customer_number` nullable; multiple NULL values allowed under the existing tenant-scoped unique index; blank strings rejected; staff may create/read but not assign/change; active Owner only may assign/change, with tenant-scoped duplicate validation and atomic audit (actor/time/old/new/reason). No automatic allocator/generator remains for customer member numbers. This requires a dedicated Room schema/migration implementation and tests, planned separately from G3. Preserve current v7 schema and its v6→v7 migration; do not add this change to G3 v7→v8 or claim the target is implemented until migration, fresh-schema parity, legacy-data preservation, authorization and audit tests pass.
