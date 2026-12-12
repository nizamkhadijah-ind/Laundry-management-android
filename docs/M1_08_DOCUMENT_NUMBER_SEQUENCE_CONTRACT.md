# M1-08 — G3 Document Number Sequence Contract

**Status:** SPECIFICATION RESOLVED FOR IMPLEMENTATION; Room migration/runtime verification OPEN.  
**Scope:** Local Room/SQLite; G3 `document_number_sequences`; ORDER is the only enabled document type required by M3.  
**Normative references:** DEC-075, DEC-101, DEC-111, DEC-122, DEC-127, DEC-128, DEC-132, DEC-133; DOC-033 Domain G; DOC-045 Domain B; Data Dictionary Final.

## 1. Purpose and invariants

G3 allocates human-readable document numbers. UUIDv4 remains the immutable technical identity. For M3, each successfully committed order receives exactly one unique order number scoped to a business.

- Unique: `orders.order_number` is UNIQUE per business.
- Monotonic: allocated sequence values strictly increase within the same (business, document type, period).
- No reuse: a number belonging to a committed order is never reallocated, including after cancellation.
- Gaps are permitted. A failed transaction before commit rolls back both sequence increment and source insert; a later cancellation of a committed order leaves a permanent gap.
- Allocation, order header/items/adjustments, applicable credit consumption, and required audit event are one local database transaction.
- Do not display/share a number until the transaction commits.
- No FK crosses SQLite and PostgreSQL.

## 2. Canonical G3 fields

| Field | Contract |
|---|---|
| id | TEXT UUIDv4 PK |
| business_id | TEXT NOT NULL; FK A1 businesses(id), RESTRICT |
| document_type | ORDER, RECEIPT, PAYMENT, EXPENSE, OTHER |
| period_key | TEXT NOT NULL; NEVER uses empty string |
| prefix | nullable TEXT; ORDER default is `ORD` |
| next_number | INTEGER NOT NULL; next unused sequence value; starts at 1 |
| padding_length | INTEGER NOT NULL; ORDER default 6; allowed 1–12 |
| reset_policy | NEVER, YEARLY, MONTHLY; ORDER default MONTHLY |
| updated_at | UTC epoch milliseconds |

Constraints:
- UNIQUE(business_id,id).
- UNIQUE(business_id,document_type,period_key).
- CHECK next_number >= 1 and next_number < 9223372036854775807 before increment.
- CHECK padding_length BETWEEN 1 AND 12.
- CHECK reset_policy in the allowlist.
- CHECK document_type in the allowlist.
- Prefix, when present, is trimmed uppercase ASCII A–Z/0–9, length 1–10. For ORDER, NULL means `ORD`.
- ORDER configuration (prefix, padding_length, reset_policy) is frozen after the first number has been committed. Do not silently reset or mutate a sequence. Any future format change requires an explicit versioned decision and collision analysis.
- `OTHER` remains disabled until a source whitelist and source FK contract are approved (DEC-111).

## 3. Period key and display format

Period is calculated from the order creation instant converted using `businesses.business_timezone` (A1), never the device timezone.

| reset_policy | period_key | Display period segment |
|---|---|---|
| NEVER | empty string `""` | omitted |
| YEARLY | `YYYY` | `YYYY` |
| MONTHLY | `YYYY-MM` | `YYYYMM` |

ORDER display:
- MONTHLY: `ORD-YYYYMM-000001`, e.g. `ORD-202612-000001`.
- YEARLY: `ORD-YYYY-000001`.
- NEVER: `ORD-000001`.

The sequence number is left-padded with zeroes to padding_length; it is never truncated. If the number exceeds the configured width, expand naturally (do not wrap or reset). A timezone missing/invalid at runtime is a hard validation error; do not fall back to device timezone.

## 4. Atomic allocation algorithm (no SQLite RETURNING)

The implementation MUST run inside the same Room database transaction as order creation.

1. Validate business, active customer, creator permission, all items, pricing snapshots, adjustment permissions, and H2 signed order entitlement. Require ACTIVE license, valid pinned-key signature, matching business/license version, order_create.enabled=true, known UNLIMITED/PARTNER_CREDIT mode, and unexpired offline window. In PARTNER_CREDIT mode, also validate E11/E12 and one eligible whole E13 credit before consuming a number.
2. Check `orders` by (business_id,idempotency_key). If found with the same canonical payload SHA-256, return the existing order and number without touching G3. If the hash differs, return an idempotency conflict.
3. Derive period_key using business timezone and configured reset_policy.
4. `INSERT OR IGNORE` the G3 row with next_number=1 and the frozen ORDER configuration.
5. Perform a write first: `UPDATE document_number_sequences SET next_number = next_number + 1, updated_at = ? WHERE business_id = ? AND document_type = 'ORDER' AND period_key = ? AND next_number < 9223372036854775807`.
6. Require exactly one row changed. If zero, fail safely (overflow, missing row, or unexpected concurrent state); do not fabricate a number.
7. Read the row in the same transaction. Allocated number = `next_number - 1`. This is the pre-increment candidate; initial next_number=1 therefore allocates 1 while leaving next_number=2.
8. Format the display number and insert B10/B11/B12 plus exactly one E14/E15 credit record from one FEFO lot when PARTNER_CREDIT mode applies (DEC-133), and A6 audit in the same transaction. UNLIMITED mode creates no credit debit.
9. Commit. Only after commit may UI, receipt, or WhatsApp share expose the number.

The write obtains SQLite's writer serialization before the value is read. Use Room `withTransaction`/database transaction and DAO statements; do not issue nested manual BEGIN statements. Do not depend on SQLite `RETURNING`. The transaction must not suspend for network access.

## 5. Retry, rollback, and concurrency

- Same idempotency key + same canonical payload hash: return original order; no second sequence increment and no second credit debit.
- Same key + different hash: conflict; no writes.
- Failure after G3 increment but before commit: transaction rollback restores the prior sequence value and removes all order/credit/audit writes.
- Force-close before commit: after reopen, either all writes exist or none.
- Committed order later cancelled: preserve number and order history; no sequence rollback.
- Two concurrent requests: SQLite writer serialization plus unique constraints permits one committed order for the same idempotency key. On unique conflict, reload and compare hash.
- Never retry a transaction by generating a new idempotency key automatically.

## 6. Migration and release gate

Per DEC-127, current Room v7 migrates directly to v8 for G3 only. Do not change applicationId, namespace, existing migrations v1–v7, or create G4–G25. Fresh-v8 and upgraded-v7 schema must match for G3. Migration must preserve all existing v7 rows.

## 7. Acceptance matrix

| ID | Scenario | Expected |
|---|---|---|
| G3-01 | First order in monthly period | `ORD-YYYYMM-000001` |
| G3-02 | Second order same period | sequence 000002 |
| G3-03 | Month boundary in business timezone | new period key, number 000001 |
| G3-04 | Yearly/NEVER policy | exact period/display format above |
| G3-05 | Same key + same payload retry | original order/number; no increment |
| G3-06 | Same key + different payload | conflict; no increment |
| G3-07 | Fail after sequence update before order insert | all writes rollback |
| G3-08 | Force-close during save | all-or-none after reopen |
| G3-09 | Concurrent identical requests | exactly one order and one number |
| G3-10 | Cancel committed order | number remains unavailable |
| G3-11 | Business timezone differs from device timezone | period follows business timezone |
| G3-12 | Invalid timezone / overflow / malformed prefix | fail closed; no order |
| G3-13 | Cross-business lookup or allocation | impossible through tenant-scoped keys/FK |
| G3-14 | Fresh v8 vs upgraded v7 | schema/index/FK parity |

**Status:** documentation contract PASS after DEC-127/128; implementation, migration tests, CI, and physical-device acceptance remain OPEN.
