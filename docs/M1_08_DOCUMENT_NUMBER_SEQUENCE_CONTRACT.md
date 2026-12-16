# M1-08 — G3 Document Number Sequence Contract

**Status:** **CONTRACT LOCKED (DEC-137); G3 IMPLEMENTATION AND AUTOMATED VERIFICATION PASS; PHYSICAL-DEVICE ACCEPTANCE OPEN.** G3 migration v7→v8 is implemented and is the current Room v8 baseline. Any change to locked schema, keys, defaults, trigger invariants, allocator semantics, or migration scope requires an explicit superseding decision; do not silently diverge.  
**Scope:** Local Room/SQLite; one table G3 `document_number_sequences`; ORDER is the only enabled allocator required by M3, while `DEPOSIT_TRANSFER` (enabled in v14 allowlist per DEC-157) uses its own locked canonical configuration per DEC-163.  
**Normative decisions:** DEC-075, DEC-101, DEC-111, DEC-122, DEC-127, DEC-128, DEC-135, DEC-136, DEC-157, DEC-163.  
**Normative references:** DOC-033 Domain G, DOC-045 Domain B, Data Dictionary Final, Domain G Physical Database Specification.

## 1. Purpose and invariants

### 1.1 Current implementation evidence — 13 December 2026

Repository evidence on `main`:
- G3 implementation commit: `52bf8ff001068a98e6efbc7e8a1dc82c83eb0b94` (ancestor of current `main`).
- Current Room baseline: version 8; exported schema `app/schemas/com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase/8.json`.
- `MIGRATION_7_8`, G3 Entity/DAO, allocator, and shared managed-trigger installer are present.
- Migration/trigger test source covers v7→v8 preservation and fresh-v8 parity, migration rollback, trigger drift detection/repair, and trigger invariants. Allocator tests are present.
- Current `main` CI run `49057886962` completed successfully; `:app:testDebugUnitTest` and `:app:assembleDebug` passed.
- Physical-device upgrade/allocation/force-close acceptance has not been evidenced and remains OPEN.
- CI workflow still labels its explicit schema-export check as Room v7. The migration test/schema v8 evidence exists, but the workflow's standalone schema-export check should be updated separately to verify v8; do not misreport that named CI step as a v8 check.

These evidence statements update implementation status only. They do not modify the locked G3 contract or imply M3 Component B is implemented.

G3 allocates human-readable document numbers. UUIDv4 remains the immutable technical identity. Each committed source document receives one unique number scoped to a business, document type, and period.

- Unique key: `(business_id, document_type, period_key)` identifies one sequence row.
- Monotonic: sequence values strictly increase; a committed number is never reused.
- Gaps are permitted. A transaction that fails before commit rolls back the sequence increment and source insert together.
- A committed document that is later cancelled retains its number permanently.
- Sequence allocation and insertion of the source document MUST share one Room database transaction.
- A number MUST NOT be displayed, printed, or shared before commit.
- No FK crosses SQLite and PostgreSQL.
- G3 migration v7→v8 is independent of H2 and E11–E15.

## 2. Canonical physical table

Table: `document_number_sequences`

| Field | SQLite type | Nullability / rule |
|---|---|---|
| `id` | TEXT | NOT NULL, UUIDv4, PK |
| `business_id` | TEXT | NOT NULL, FK A1 `businesses(id)`, ON DELETE RESTRICT |
| `document_type` | TEXT | NOT NULL; ORDER, RECEIPT, PAYMENT, EXPENSE, OTHER |
| `period_key` | TEXT | NOT NULL; NEVER uses empty string `''` |
| `prefix` | TEXT | Nullable; NULL means default prefix ORD for ORDER |
| `next_number` | INTEGER | NOT NULL DEFAULT 1; next unused candidate, initial value 1 |
| `padding_length` | INTEGER | NOT NULL; ORDER semantic default 6; allowed 1–12 |
| `reset_policy` | TEXT | NOT NULL; NEVER, YEARLY, MONTHLY; ORDER semantic default MONTHLY |
| `updated_at` | INTEGER | NOT NULL; UTC Unix epoch milliseconds |

Required candidate keys / indexes:
- PRIMARY KEY `(id)`.
- UNIQUE index `ux_g3_sequences_business_id_id` on `(business_id,id)` for tenant-aware candidate-key references.
- UNIQUE index `ux_g3_sequences_business_type_period` on `(business_id,document_type,period_key)`.
- FK `business_id → businesses(id)`, ON DELETE RESTRICT, ON UPDATE NO ACTION.
- No other table is allowed to reference a sequence row for M3; B10 stores the final order number snapshot.

Room Entity and exported Room schema define table structure, native PK/FK/UNIQUE/indexes and column defaults. The only SQL column default is `next_number DEFAULT 1`; `padding_length` and `reset_policy` have NO SQL defaults because ORDER defaults are semantic/application defaults, not defaults for every document type. The ORDER allocator MUST explicitly pass `prefix` (NULL for ORD), `padding_length=6`, and `reset_policy='MONTHLY'` unless the owner has configured another supported ORDER format. G3 cross-field, enum, format, monotonicity, immutability, and cross-period configuration rules MUST be enforced by a shared SQLite trigger installer, in line with DEC-124. The exact same trigger definitions must be installed for fresh database creation and migration v7→v8. Do not treat `CREATE TRIGGER IF NOT EXISTS` as verification of an existing trigger definition.

**Required integration with the current codebase:** extend the existing `AppDatabase.kt` `canonicalTriggerSpecs` list using its `ManagedTriggerSpec` pattern. Reuse the existing `installConstraintTriggers(db)` and `verifyManagedTriggersStrict(db)` mechanism; do NOT create a parallel trigger registry or duplicate callback. The existing `constraintCallback.onCreate/onOpen` already invokes the installer for fresh databases and subsequent opens. Migration `MIGRATION_7_8` must invoke the same `installConstraintTriggers(db)` after creating G3 and before the post-migration FK check. Add the three G3 managed specs (`trg_g3_validate_insert`, `trg_g3_validate_update`, `trg_g3_no_delete`) to the canonical list. Their normalized SQL must match the corresponding G3 triggers in `docs/sqlite/domain_g_schema_reconstruction.sql`. Read-only strict verification must detect missing or drifted G3 triggers.

## 3. Database-enforced validation and lifecycle

The trigger installer MUST enforce all of the following on INSERT and relevant UPDATE operations:

1. `document_type` is in the allowlist ORDER/RECEIPT/PAYMENT/EXPENSE/OTHER. OTHER remains disabled for allocation and row creation until its source whitelist/FK contract is approved.
2. `reset_policy` is NEVER/YEARLY/MONTHLY.
3. `next_number` is a signed 64-bit SQLite INTEGER in the inclusive range 1..`9223372036854775807`.
4. `padding_length` is an INTEGER in the range 1..12.
5. A non-NULL `prefix` is 1–10 ASCII uppercase alphanumeric characters only (A–Z, 0–9), already trimmed. For ORDER, NULL and ORD are semantically equivalent.
6. `period_key` must match reset policy exactly:
   - NEVER: empty string `''`.
   - YEARLY: exactly four ASCII digits, YYYY.
   - MONTHLY: exactly seven characters YYYY-MM, with digits in the year/month positions and a hyphen at position 5. Month must be 01–12.
7. `updated_at` is a non-negative INTEGER.
8. Sequence identity columns `id`, `business_id`, `document_type`, and `period_key` are immutable after INSERT.
9. `next_number` may only move strictly forward; it may never stay equal, decrease, or wrap. The application allocator advances it by exactly one.
10. A sequence row may never be deleted. Do not reset or recycle rows to restart numbering.

### 3.1 Configuration freeze across periods

The configuration tuple is `(prefix, padding_length, reset_policy)`. Before the first committed allocation, an unused configuration may be corrected. After any row for the same `business_id + document_type` has been used (`next_number > 1`), the tuple is frozen across ALL period rows.

The database MUST reject both:
- Updating configuration on any row after any period row for that business/document_type has been used.
- Inserting a new period row whose normalized configuration differs from the already-used configuration.

For ORDER, normalize nullable prefix with `COALESCE(prefix,'ORD')` when comparing configurations, so NULL and explicit ORD are equivalent. Do not compare only the active period row; query all rows for the same business/document_type. When the first allocation increments a row, compare its proposed normalized configuration against EVERY other period row for that business/document_type, including unused rows (`next_number=1`). If any row differs, reject the allocation until the unused configurations are reconciled. This prevents the first period chosen for use from silently establishing a configuration while another unused period row already disagrees.

## 4. Period and display format

Period is derived from the source document creation instant converted using `businesses.business_timezone`, never the device timezone.

| reset_policy | period_key | Display period segment |
|---|---|---|
| NEVER | `''` | omitted |
| YEARLY | `YYYY` | `YYYY` |
| MONTHLY | `YYYY-MM` | `YYYYMM` |

ORDER display:
- MONTHLY: `ORD-YYYYMM-000001`, e.g. `ORD-202612-000001`.
- YEARLY: `ORD-YYYY-000001`.
- NEVER: `ORD-000001`.

`DEPOSIT_TRANSFER` display (DEC-163):
- Canonical locked configuration: `prefix = "DTR"`, `padding_length = 6`, `reset_policy = NEVER` (`period_key = ''`), producing e.g. `DTR-000001`.
- Non-ORDER contract: `DEPOSIT_TRANSFER` does NOT inherit `ORDER` defaults (`ORD`/`MONTHLY`), MUST NOT be overridden by request or UI parameters, and freezes via G3 triggers after the first committed allocation.

Left-pad to `padding_length`; never truncate. If the sequence exceeds the configured width, expand naturally. Missing/invalid business timezone is a hard error; never fall back to device timezone. The period must be derived from the order's persisted creation instant, not a later UI clock read.

## 5. Overflow and atomic allocation

SQLite INTEGER is signed 64-bit. `9223372036854775807` (`Long.MAX_VALUE`) is an allowed stored exhausted sentinel, but MUST NEVER be allocated as a document number.

- Table/trigger validation permits `next_number` through and including `Long.MAX_VALUE`.
- The allocator UPDATE predicate MUST be `next_number < 9223372036854775807`.
- The allocator increments first, then reads `next_number - 1`.
- Therefore the largest allocatable value is `Long.MAX_VALUE - 1`. Once `next_number` equals `Long.MAX_VALUE`, the sequence is exhausted and the allocator must fail closed.
- Never allow integer overflow, REAL coercion, negative values, wraparound, reset, or reuse.

The G3 allocator MUST run inside a caller-owned Room transaction. It MUST NOT open a nested manual BEGIN or commit independently. Use a write-first update; do not depend on SQLite RETURNING.

1. Lazily create the period row with `next_number=1` and the frozen configuration using `INSERT OR IGNORE`.
2. Execute the guarded UPDATE: increment by one and update `updated_at`, scoped by business/document_type/period_key, with predicate `next_number < Long.MAX_VALUE`.
3. Require exactly one affected row. Zero rows means exhausted/missing/unexpected state; abort.
4. Read the row in the same transaction. Allocated candidate is `next_number - 1`.
5. Format the number and return it to the caller. The caller MUST insert the source document before committing the same transaction.

No network await is allowed inside the transaction. Do not silently generate a new idempotency key on retry.

## 6. Responsibility boundary: M1-08 vs M3

### Component A — M1-08 G3 database (this implementation slice)

Includes only G3 Entity/DAO, shared trigger installer for fresh creation and migration, Room migration v7→v8, schema export v8, transaction-scoped allocator primitive, and G3 schema/trigger/allocator/migration/rollback/concurrency/parity tests.

Explicitly EXCLUDES H2 `license_cache`, E11–E15 partner-credit tables/debit logic, B10–B12 order creation/use case/pricing/UI, M3 entitlement/credit orchestration, G1/G2, G4–G25, Domain C/D, and server/PostgreSQL changes.

### Component B — M3 order transaction integration (separate slice)

The order repository/use case owns one transaction containing idempotency, entitlement, optional partner-credit consumption, G3 allocation, B10–B12 writes, and A6 audit. It calls the G3 allocator inside that transaction and inserts the order source before commit.

For a new order request, validate current actor/session, tenant, and create permission first. Then compute/verify the canonical payload hash and check `(business_id,idempotency_key)` BEFORE entitlement expiry or credit availability checks:
- Existing key + same hash: return the existing order/number, subject to current authorization to access that order; do not touch G3, entitlement debit, or credit.
- Existing key + different hash: conflict; no writes.
- New key: validate H2 entitlement and, if PARTNER_CREDIT, validate/consume exactly one eligible whole E13 credit according to DEC-133; then allocate G3 and insert order/credit/audit records atomically.
- Any failure before commit rolls back G3 and all other writes.

This ordering allows a legitimate retry of an already committed order after the license expires or partner credit is exhausted, without bypassing current actor authorization.

## 7. Migration v7→v8 — completed migration contract

Per DEC-127, Room v7 migrates to v8 for G3 only. This migration is implemented in the repository and Room v8 is the current baseline. The migration creates only G3, native indexes/FK, and G3 triggers. No H2, E11–E15, G1/G2, G4–G25, Domain C/D, seed rows, or fake business data are included. Do not change applicationId `com.sumberbarokah.zamira` or namespace `com.nizamkhadijah.laundrymanagement`. Never rewrite migrations v1–v8. Fresh-v8 and upgraded-v7 schema/trigger behavior must be equivalent. Existing v7 rows are preserved; migration is atomic and non-destructive. Keep `fallbackToDestructiveMigration` disabled.

## 8. Acceptance matrix

| ID | Scenario | Expected |
|---|---|---|
| G3-01 | First ORDER in MONTHLY period | ORD-YYYYMM-000001 |
| G3-02 | Second ORDER in same period | sequence 000002 |
| G3-03 | Month boundary in business timezone | new period, sequence 000001 |
| G3-04 | YEARLY and NEVER formats | exact period/display format |
| G3-05 | Same idempotency key + same payload retry | original order/number; no increment (Component B) |
| G3-06 | Same key + different payload | conflict; no writes (Component B) |
| G3-07 | Failure after increment before source insert | transaction rollback restores sequence |
| G3-08 | Force-close before commit | after reopen all writes exist or none |
| G3-09 | Concurrent allocations | no duplicate number; strictly increasing |
| G3-10 | Cancel committed source document | number remains unavailable |
| G3-11 | Device timezone differs from business timezone | business timezone determines period |
| G3-12 | Missing/invalid timezone | hard error; no allocation |
| G3-13 | Malformed prefix / padding / reset policy / period key | database rejects |
| G3-14 | Prefix NULL vs explicit ORD for ORDER | treated as equivalent configuration |
| G3-15 | Change configuration after first allocation | database rejects across all periods |
| G3-16 | Insert new period with different frozen configuration | database rejects |
| G3-17 | Lower/reset/delete sequence or allocate at sentinel | database rejects / allocator exhausted |
| G3-18 | Fresh v8 vs upgraded v7 | Room schema, FK, indexes, trigger SQL and behavior parity |
| G3-19 | First allocation while another unused period row has a different normalized configuration | Database rejects allocation until all unused period rows for the business/document type are reconciled |
| G3-20 | SQL defaults and ORDER semantic defaults | Only `next_number` defaults to 1; allocator explicitly supplies ORDER prefix/padding/reset; non-ORDER types receive no implicit ORDER defaults |

**G3 document readiness:** PASS after DEC-127/128/135/136.  
**G3 implementation:** PASS — Entity/DAO/allocator, managed triggers, and MIGRATION_7_8 are present on `main`.  
**G3 migration/automated verification:** PASS — migration/trigger/allocator test sources are included in successful current-main CI run `49057886962`; `:app:testDebugUnitTest` and `:app:assembleDebug` passed.  
**G3 physical-device acceptance:** OPEN — must still verify upgrade from v7 data, allocation, force-close/reopen, and no duplicate/lost numbers on target tablet.  
**CI workflow maintenance note:** its explicit schema-export validation step still names Room v7; update that check to v8 separately. This does not negate the v8 schema export and migration parity test evidence, but the v8 standalone workflow check is not yet established.  
**M3 order transaction integration:** separate implementation slice; not implied by G3 PASS.
