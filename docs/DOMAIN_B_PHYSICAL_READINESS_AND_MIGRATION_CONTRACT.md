# DOC-045 — Domain B Physical Readiness and Migration Contract

**Status:** SPECIFICATION RESOLVED; ROOM SCHEMA/MIGRATION IMPLEMENTED; STRUCTURAL CI PASS; FULL DOMAIN B TECH-VERIFY PARTIAL; M3 ORDER RUNTIME NOT IMPLEMENTED.  
**Scope:** Local Room/SQLite only. This document is normative for Domain B and supersedes any older instruction to create B1–B15 together.

## 1. Scope decision

Room migration **v6→v7 creates B1–B4 and B6–B13 only**. This is one physical schema release for Domain B MVP Core. Product delivery remains staged:
- M2 uses customer/CRM and service catalogue tables B1–B4 and B6–B9.
- M3 uses order tables B10–B13. Order creation is enabled only after M1-08/G3 (v7→v8) and E11–E15 partner-credit slice (v8→v9) pass their migration and runtime acceptance.
- Creating M3 tables in schema v7 is deliberate. DEC-127 revises only future version ordering: v7→v8 G3; v8→v9 E11–E15 credit slice; C, D and G1/G2 move to later versions. Physical presence does not authorize order runtime before G3 and credit-slice gates pass.

Explicitly excluded from v6→v7:
- B5 `customer_consents`: MVP Lanjutan; no approved MVP dependency requiring it. Membership/customer profile remains usable without this event ledger.
- B14 `order_work_groups` and B15 `order_work_group_items`: MVP Lanjutan; no multi-group production allocation in MVP. They must not be created as empty placeholders.
These identities remain in Master Table Inventory and Data Dictionary. Their future migration version is not assigned until a feature decision/milestone is approved.

## 2. Canonical creation order

1. B1 `customers`.
2. B2 `customer_notes`, B3 `customer_preferences`, B4 `customer_follow_ups`.
3. B6 `service_categories`.
4. B7 `services`.
5. B8 `service_variants`, B9 `service_additional_fees`.
6. B10 `orders`.
7. B11 `order_items`.
8. B12 `order_adjustments`.
9. B13 `order_revisions`.

B5/B14/B15 are not part of this migration. No seed rows are required except data explicitly defined by a separate approved seed contract.

## 3. Global physical rules

- Every table has TEXT UUID primary key `id`, non-null `business_id`, tenant-aware candidate key `UNIQUE(business_id,id)`, and FK `business_id`→A1 `businesses(id)` with RESTRICT. This also prevents orphan business-owned rows.
- Every FK that crosses a business-owned table must include `business_id`; never rely on a standalone child ID FK for tenant isolation.
- A child carrying both `order_id` and `order_item_id` must use one composite FK proving the item belongs to that same order.
- FK enforcement is enabled on every SQLite connection. Use RESTRICT for historical/customer/service/order references unless a specific disposable child relation is explicitly approved. No cross-database FK.
- Amounts are INTEGER Rupiah; percentage rates are INTEGER basis points; quantities/weights are INTEGER in declared base units. No REAL for money/weight.
- Timestamp fields are INTEGER epoch milliseconds consistently across this database. Nullable means genuinely unknown/not applicable; do not encode zero as NULL or vice versa.
- Boolean columns are INTEGER constrained to 0/1. Enumerations use CHECK allowlists. Numeric amounts/quantities are nonnegative unless a rule explicitly states otherwise.
- Master data is archived/deactivated, not hard-deleted after use. Order snapshots preserve historical service/variant/price/formula values.
- All multi-row business mutations and their required audit event are one transaction. No payment ledger row may be overwritten by an order revision.
- Use explicit indexes only for declared uniqueness, FK child lookup, and MVP query paths below. Do not add speculative FTS5 or broad duplicate indexes.

## 4. Table-specific invariant contract

### B1 customers
- Keep UNIQUE(business_id,id) and UNIQUE(business_id,customer_number); name and phone are not unique.
- `customer_number` is non-empty within business. `name` and `normalized_name` are non-empty.
- `status` is ACTIVE/ARCHIVED. `credit_limit_amount` is NULL (unlimited), 0 (no credit facility), or positive (limit); negative is rejected. DEFAULT 0.
- Persist normalized name atomically with name: Unicode NFKC, trim, collapse whitespace, locale-independent lowercase/case-fold; preserve punctuation/diacritics.
- Persist normalized phone atomically with phone: Unicode digits→ASCII, remove separators, preserve leading +; do not infer country code. NULL phone implies NULL normalized_phone.
- No auto-merge. Duplicate detection is advisory. Credit-limit changes require reason, actor, before/after values and A6 audit in the same transaction; over-limit use is denied unless owner approval is verified atomically.

### B2 customer_notes
- FK (business_id,customer_id)→B1; note_type in GENERAL/SERVICE/COMPLAINT/OTHER; status ACTIVE/ARCHIVED; content non-empty.
- `created_by_user_id` is NOT NULL for all newly created notes. Resolve the historical DD nullable contradiction in favor of the explicit rule “catatan harus memiliki pembuat”. Actor FK is tenant-aware to users.
- created_at and updated_at required. Editing a historical note must produce an audit event; no silent rewrite.

### B3 customer_preferences
- FK (business_id,customer_id)→B1; UNIQUE(business_id,customer_id,preference_key); non-empty key.
- value_type in STRING/INTEGER/BOOLEAN/JSON. Validate preference_value against the declared type before write; BOOLEAN accepts canonical true/false, INTEGER canonical signed decimal within 64-bit range, JSON must parse and be canonicalized. Limit serialized value to 4 KiB UTF-8.
- updated_by_user_id may be NULL only for deterministic migration seed; interactive writes require active tenant user. Preference never auto-applies to an order without staff confirmation.

### B4 customer_follow_ups
- FK (business_id,customer_id)→B1; nullable assigned_user_id uses tenant-aware FK to users.
- follow_up_type in SERVICE/COMPLAINT/PAYMENT/OTHER; status in PENDING/COMPLETED/CANCELLED.
- CHECK: PENDING ⇒ completed_at IS NULL AND cancelled_at IS NULL; COMPLETED ⇒ completed_at IS NOT NULL AND cancelled_at IS NULL; CANCELLED ⇒ cancelled_at IS NOT NULL AND completed_at IS NULL. due_at NULL means unscheduled. Only PENDING may transition to COMPLETED/CANCELLED; terminal rows are not reopened.

### B6 service_categories
- UNIQUE(business_id,id), UNIQUE(business_id,code); name/code non-empty; sort_order≥0; status ACTIVE/INACTIVE.
- Used categories are deactivated, not deleted.

### B7 services
- FK (business_id,category_id)→B6; UNIQUE(business_id,id), UNIQUE(business_id,service_code).
- service_code/name non-empty; unit_code allowlist KG/PCS/PAIR/ITEM; pricing_mode PER_WEIGHT/PER_UNIT/FIXED; base_price≥0; estimated_duration_minutes NULL or >0; status ACTIVE/INACTIVE.
- Used services are deactivated, not deleted.

### B8 service_variants
- FK (business_id,service_id)→B7; UNIQUE(business_id,id), UNIQUE(business_id,service_id,id), UNIQUE(business_id,service_id,variant_code). The middle candidate key is required by B11's same-service variant composite FK.
- pricing_mode FIXED_PRICE requires fixed_price≥0 and adjustment_type/adjustment_value NULL. PRICE_ADJUSTMENT requires fixed_price NULL, adjustment_type FIXED_AMOUNT/PERCENTAGE and adjustment_value≥0. PERCENTAGE adjustment_value is basis points.
- minimum_weight_grams/minimum_fee NULL or ≥0. Rounding NONE requires increment NULL; UP/DOWN/NEAREST requires increment>0. cutoff_time, if set, must be valid HH:mm. status ACTIVE/INACTIVE.

### B9 service_additional_fees
- Nullable service_id is tenant-aware FK to B7. ORDER scope requires service_id NULL. SERVICE_ITEM permits service_id NULL (applies to any service item) or non-NULL (restricted to that service).
- applicability_scope SERVICE_ITEM/ORDER; calculation_type FIXED/PER_UNIT/PERCENTAGE; amount≥0 for FIXED/PER_UNIT and percentage_basis_points NULL; percentage_basis_points≥0 for PERCENTAGE and amount NULL.
- application_mode MANUAL/AUTOMATIC; is_optional 0/1; status ACTIVE/INACTIVE; fee_code/name non-empty.
- FIXED applies once per scope; PER_UNIT multiplies base unit quantity; PERCENTAGE uses eligible basis/10000. No compounding; half-up rounding per line using 64-bit integer arithmetic. SERVICE_ITEM basis is line subtotal after variant and before order adjustment. ORDER basis is aggregate line subtotal after item discounts and before order-level discount/fee. Non-deterministic conditions must be MANUAL.

### B10 orders
- UNIQUE(business_id,id), UNIQUE(business_id,order_number), UNIQUE(business_id,idempotency_key); composite FK to B1 and tenant-aware creator user.
- order_status allowlist RECEIVED/IN_PROGRESS/READY_FOR_HANDOVER/PARTIALLY_HANDED_OVER/HANDED_OVER/CANCELLED. payment_status UNPAID/PARTIAL/PAID and is not inferred from operational status.
- All money fields ≥0; subtotal-discount_total+additional_fee_total=grand_total, checked in transaction against B11/B12 rows. PARTIALLY_HANDED_OVER requires the DEC-093 feature setting enabled. Terminal state cannot reopen without a revision/correction path.
- payload_hash is lowercase/uppercase canonical SHA-256 hex (64 hex chars). Same idempotency key + same hash returns the original result; same key + different hash is a conflict. Header, at least one B11 item, G3 number allocation, conditional E13–E15 partner-credit debit and A6 audit are one transaction. This feature transaction is gated on DEC-127 migrations v7→v8 and v8→v9 passing; v6→v7 only creates B schema and does not call G3.

### B11 order_items
- FK (business_id,order_id)→B10; FK (business_id,service_id)→B7; nullable variant must prove it belongs to the same service via composite FK (business_id,service_id,variant_id)→B8 key (business_id,service_id,id).
- UNIQUE(business_id,id), UNIQUE(business_id,order_id,id). Unit snapshot allowlist KG/PCS/PAIR/ITEM.
- quantity>0; money fields≥0. The Room v7 columns actual_weight_grams and billable_weight_grams remain nullable for schema compatibility/future workflows. Under M3 create acceptance (DEC-129), a KG order line MUST have quantity=1 and both actual_weight_grams and calculated billable_weight_grams present and >0 before commit; non-KG units MUST have both weight fields NULL. These M3 create requirements are enforced by the M3 use case and negative tests (not retroactively by changing the v7 table definition). Never substitute billable weight for actual weight. Snapshots are immutable once order is committed except through an audited revision transaction.

### B12 order_adjustments
- FK (business_id,order_id)→B10. Nullable item uses composite FK (business_id,order_id,order_item_id)→B11(business_id,order_id,id); never separate independent FKs.
- adjustment_type DISCOUNT/ADDITIONAL_FEE/PRICE_CORRECTION; calculation_type FIXED/PERCENTAGE; calculation_value≥0; calculated_amount≥0.
- DISCOUNT requires DEDUCT; ADDITIONAL_FEE requires ADD; PRICE_CORRECTION requires explicit ADD or DEDUCT and non-empty reason. Percentage is basis points. Template reference to B9, when present, is tenant-aware and must match applicable service/scope; snapshots preserve code/name/type/value/basis.
- Manual changes outside actor permission require active OWNER approval; approval and adjustment write are atomic. Adjustment rows are immutable after order commit; corrections append new adjustment/revision.

### B13 order_revisions
- FK (business_id,order_id)→B10; tenant-aware created_by_user_id and nullable approved_by_user_id.
- UNIQUE(business_id,order_id,revision_number); revision_number starts at 1 and increments by one per order, atomically. revision_type EDIT/PRICE_CHANGE/CANCEL/OTHER; reason non-empty.
- before_snapshot and after_snapshot must be valid JSON objects with schema_version and deterministic canonical serialization. Append-only: no UPDATE/DELETE triggers. Revision, current order mutation, recalculated totals and A6 audit commit or rollback together. Never mutate/delete payment history.

## 5. Index contract (MVP query paths only)

Required unique indexes are the UNIQUE constraints above. Add these non-unique indexes unless an equivalent left-prefix index already exists:
- B1: (business_id, normalized_name, id); (business_id, normalized_phone, id) partial WHERE normalized_phone IS NOT NULL.
- B2: (business_id, customer_id, created_at DESC, id).
- B3: the unique preference key already supports customer/key lookup; no duplicate index.
- B4: (business_id, customer_id, created_at DESC, id); (business_id, status, due_at, id) partial for PENDING rows; (business_id,assigned_user_id,status,due_at) where assigned_user_id IS NOT NULL.
- B6: (business_id,status,sort_order,id).
- B7: (business_id,category_id); (business_id,status,name,id).
- B8: service_id/variant_code unique index already supports service lookup; no duplicate index.
- B9: (business_id,service_id) partial WHERE service_id IS NOT NULL; (business_id,status,applicability_scope,service_id).
- B10: (business_id,customer_id,created_at DESC,id); (business_id,order_status,created_at DESC,id).
- B11: (business_id,service_id,id) for service FK child lookup; no additional order index because UNIQUE(business_id,order_id,id) already supports order/item lookup.
- B12: (business_id,order_id,created_at,id); (business_id,order_id,order_item_id) partial WHERE order_item_id IS NOT NULL.
- B13: unique (business_id,order_id,revision_number) already supports order/revision lookup; no duplicate index.

Index names must be deterministic `idx_b_<table>_<purpose>` / `ux_b_<table>_<purpose>`. Validate EXPLAIN QUERY PLAN for customer prefix search, customer order history, order list by status, and child FK lookup. Avoid duplicating UNIQUE autoindexes.

## 6. Migration and transaction acceptance

- Fresh v7 and upgraded v6→v7 must have identical table/column affinity/nullability/default, PK, UNIQUE, FK, index, and trigger definitions for the B slice.
- Existing v6 rows are preserved byte-for-byte; no synthetic customer/order/service rows.
- foreign_keys=ON on every connection; PRAGMA foreign_key_check returns zero rows.
- Negative tests: cross-business FK, wrong-service variant, wrong-order item adjustment, invalid enum, negative money/quantity, invalid fee mode pair, invalid follow-up timestamp/status, duplicate tenant key, invalid normalized source pair, idempotency key/hash conflict, empty order, invalid snapshot, revision update/delete.
- Atomicity tests: failure between header/item, item/adjustment, order revision/current-row/A6 audit, and G3 number allocation must rollback all writes. Concurrent identical idempotency requests return one order; conflicting payload is rejected.
- Force-close/reopen test at transaction boundaries must leave either all committed rows or none.
- Migration must not create B5/B14/B15 or any other future table. Verify sqlite_master exact table allowlist.
- CI/instrumentation and physical Android test are mandatory before TECH-VERIFY PASS. No APK build-only result can satisfy this gate.

## 7. Status

Specification-level blockers addressed by this contract. Repository evidence as of 2026-12-12: Room v7 export and migration 6→7 are present; CI run #282 (`48953175862`) passed `:app:testDebugUnitTest`, `:app:assembleDebug`, and schema-v7 export verification. `RoomMigrationV1ToV7IntegrationTest` exercises the full v1→v7 chain, fresh/migrated schema parity, FK/integrity checks, 51 trigger definitions, and selected negative mutations. This proves the tested structural slice on CI/Robolectric only.

Remaining gates: physical Android device migration/force-close/reopen verification; full per-constraint negative coverage for B10–B13; query-plan evidence on the Android SQLite version shipped; M1-08/G3 and E11–E15 migrations; M3 order creation/calculation/revision/idempotency/concurrency runtime implementation and tests. Do not label the entire Domain B/M3 contract PASS based on schema migration CI or APK build.


## Current implementation evidence — 2026-12-12

- `AppDatabase.kt` declares Room version 7 and registers `MIGRATION_6_7`.
- `app/schemas/.../7.json` contains 20 entities, including B10–B13.
- `DomainBDatabaseContract.kt` owns the canonical Domain B table/index/trigger installation for migration 6→7 and fresh database initialization.
- `RoomMigrationV1ToV7IntegrationTest.kt` is included in the successful CI unit-test task at run #282.
- `OrderReferenceDao` is read-only. It protects referenced master data and supports schema checks; it does not create or mutate orders.
- `OrdersScreen` currently renders the empty-state order list. No order-creation repository/use case or transaction calculation engine was found in the current source tree.
- M3 order creation remains feature-gated until M1-08/G3 and E11–E15 credit-slice migrations pass. Schema presence is not authorization to activate M3.

## 8. Room implementation handoff

The implementation handoff and SQLite structural DDL/trigger reference are maintained in [DOC-046 — Domain B Room Implementation Handoff](DOMAIN_B_ROOM_IMPLEMENTATION_HANDOFF.md) and [DOC-047 — Domain B SQLite DDL Contract](DOMAIN_B_SQLITE_DDL_CONTRACT.sql). They refine the implementation mapping without changing this normative contract. M1-05 (A6) and M1-06 (A7) are PASS; neither requires re-testing as a prerequisite for Domain B. Domain B migration v6→v7 is implemented and its structural CI suite passed at run #282; physical-device verification and complete M3 runtime acceptance remain open. M3 order runtime separately waits for M1-08/G3 and E11–E15 credit-slice PASS.


## Status correction — M1 prerequisite gates

M1-05 (A6 `audit_logs`) and M1-06 (A7 `onboarding_progress`) are **PASS**. They are closed and must not be reopened or repeated as prerequisites for Domain B. Domain B v6→v7 schema/migration implementation is present under DOC-046 and DOC-047, and the structural CI suite passed at run #282. Physical-device verification and full M3 order runtime remain open.

## Addendum DEC-139 — Customer number ownership and nullability (12 Desember 2026)

This addendum supersedes the earlier B1 clauses that required a non-empty, automatically allocated `customer_number`. Target contract:
- `customer_number` is nullable. SQL NULL means the customer has not been assigned a member number. Empty/whitespace-only strings are invalid; do not encode “unassigned” as an empty string.
- Staff may create a customer with `customer_number = NULL`; staff may read an assigned number but cannot assign or change it.
- Only an active OWNER in the same business may assign or change a number. The number must be unique within that business. Preserve the existing tenant-scoped unique key/index; SQLite UNIQUE permits multiple NULL values.
- Assignment/change must be authorized in the repository/use-case layer (not UI-only), tenant-scoped, atomic with audit evidence (actor, timestamp, old value, new value, reason). It must not change customer identity or historical order snapshots.
- Remove all customer-number allocators, prefixes, counters, generators, automatic fallback, and automatic fill behavior. This rule applies only to customer member numbers, never to G3 document/order numbering.
- Existing Room v7 schema and migration history are immutable. DEC-139 does not authorize changing v7 DDL/schema export or adding customer-table work to G3 v7→v8. A dedicated customer schema/data migration must be designed and assigned a Room version separately; do not assume or implement v12→v13 until the full migration plan and impact audit are approved.
- Until that dedicated migration is implemented and accepted, do not ship partial runtime behavior that writes NULL against the current NOT NULL schema. G3 remains independently implementable under DEC-137.
