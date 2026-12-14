# M3 — Physical Database Specification

**Status:** SPECIFICATION IMPLEMENTED; Room v9 migration/schema and M3 automated verification PASS on CI run #489; physical-device acceptance PENDING.  
**Database:** Local SQLite/Room only. No cross-database foreign keys.  
**Normative:** DOC-045, DOC-033, Domain E Physical Database Specification, Data Dictionary Final, ERD Induk Final, DEC-098–101, DEC-104, DEC-127–145.

## 1. Schema scope

M3 reuses existing B10–B13 tables carried forward unchanged from Room v7; do not recreate them. G3 was added by the completed v7→v8 migration. The M3 v8→v9 migration adds H2 license_cache and the minimum partner-credit slice E11–E15. The current automated CI evidence verifies the Room v9 schema/migration path; physical-device acceptance remains separate. E1–E10, E16–E28, G4–G25, and all server tables remain outside this migration unless separately approved.

| Table | Role | State |
|---|---|---|
| B10 orders | Current order header; retained from v7 | Existing; preserved through Room v9 |
| B11 order_items | Service lines and immutable snapshots; retained from v7 | Existing; preserved through Room v9 |
| B12 order_adjustments | Item/order adjustments; retained from v7 | Existing; preserved through Room v9 |
| B13 order_revisions | Append-only revision history; retained from v7 | Existing; preserved through Room v9 |
| G3 document_number_sequences | Atomic display-number sequence | Implemented in Room v8; preserved in v9 |
| H2 license_cache | Signed local order entitlement cache | Implemented in Room v9 (v8→v9) |
| E11 perfume_partner_profiles | Partner mode and status | Implemented in Room v9 (v8→v9) |
| E12 partner_program_rules LOCAL cache | Versioned local CREDIT rule cache | Implemented in Room v9 (v8→v9) |
| E13 partner_credit_lots | Grant lots and remaining credits | Implemented in Room v9 (v8→v9) |
| E14 partner_credit_transactions | Append-only credit ledger | Implemented in Room v9 (v8→v9) |
| E15 partner_credit_usage_allocations | Order-to-credit lot allocations | Implemented in Room v9 (v8→v9) |

## 2. Existing B10–B13 physical contract

Use exact field/affinity/PK/FK/index definitions from current Room schema v9, Entity classes, DOC-045 and Data Dictionary Final. B10–B13 were introduced before v8 and are reused unchanged; do not rename columns or change their locked contract in this milestone.

Required integrity:
- Every business-owned row includes business_id and tenant-aware composite FKs.
- B10 unique (business_id,id), (business_id,order_number), (business_id,idempotency_key); B11 unique (business_id,id) and (business_id,order_id,id); B13 unique (business_id,order_id,revision_number).
- B12 item reference uses composite (business_id,order_id,order_item_id) to B11(business_id,order_id,id).
- RESTRICT historical references; no cascade deletion of order or child history.
- B13 append-only and protected by no-UPDATE/no-DELETE triggers. B10/B11/B12 mutation is permitted only through the internal order-revision repository transaction, which writes before/after snapshots, reason, actor, approval and A6 audit atomically. SQLite v7 triggers validate row shape/amounts but do not prove that an A6 event exists for every B10/B11/B12 update; therefore keep write DAOs internal, expose no direct UI/master-data mutation path, and test rollback if B13/A6 insert fails. This is an application transaction invariant, not a claim that the current schema enforces it by itself.
- B10 totals reconcile to B11/B12; trigger guards validate shape and nonnegative amounts, while application transaction verifies aggregate invariants.
- Minimum-one-item is enforced by order-creation use case transaction and acceptance tests; it cannot be proven by a simple row CHECK on B10.

## 3. G3, H2 and E11–E15 physical requirements

G3 exact field, constraints, period format, allocation and acceptance are defined in M1_08_DOCUMENT_NUMBER_SEQUENCE_CONTRACT.md. H2 is defined canonically in DOMAIN_H_PHYSICAL_DATABASE_SPECIFICATION.md and Data Dictionary Final under DEC-132. E11–E15 field definitions and invariants remain canonical in DOMAIN_E_PHYSICAL_DATABASE_SPECIFICATION.md. This document narrows their M3 usage:

- H2 must be ACTIVE, signature-valid (ECDSA P-256/SHA-256), pinned signing_key_id recognized, business/license version consistent, and last_validated_at present. Snapshot schema v1 must contain order_create.enabled=true and mode exactly UNLIMITED or PARTNER_CREDIT. Offline validity is bounded by min(valid_until when present, last_validated_at + 30 days); invalid/missing/disabled/unknown entitlement fails closed. H24/H17 remain server-authoritative; no cross-database FK.
- E11 one ACTIVE partner profile maximum per business.
- E12 cache must identify central_rule_id, rule_version, rule_type=CREDIT, effective interval, and sync freshness; no cross-database FK.
- E13 grant_reference_id unique per business; signed JCS grant claims must match lot columns and pinned grant key; credits_granted>0; credits_remaining between 0 and granted; expires_at is 12 calendar months after granted_at with UTC month-end clamp; lot state reconciles to balance.
- E14 transaction type USE, direction OUT, credits=1, source_order_id unique per business for USE; append-only.
- E15 exactly one allocation per partner-credit order, credits_used=1; FK to E14, E13 and B10 tenant-aware; unique business/order. Trigger BEFORE INSERT validates that E15 matches its E14 USE, E13 lot, and B10 order. Exactly-one allocation is a pre-commit invariant checked by the order repository/use case inside the same Room transaction; SQLite has no general deferred assertion, so an immediate trigger must not be claimed to enforce the existence of a future E15 row.
- FEFO order: expires_at ASC, then granted_at ASC, then id ASC. Only ACTIVE, unexpired lots with remaining>=1 qualify. Consume one whole credit from the first eligible lot and create one E14 USE + one E15 allocation (DEC-133); no multi-lot split.
- E14/E15 and E13 remaining update commit atomically with order. Reversal is not a direct balance edit.

## 4. Required indexes

Keep existing Room v8 B10–B13 indexes unchanged. New indexes must be declared in Entity/schema export and validated against DAO query plans:
- G3 unique (business_id,document_type,period_key); unique (business_id,id).
- H2 unique (business_id,id), (business_id,central_license_id); no index or FK to server IDs.
- E11 unique (business_id,id), (business_id,partner_code), partial unique active profile by business.
- E12 unique (business_id,id), (business_id,central_rule_id,rule_version), lookup by rule_type/effective interval.
- E13 unique (business_id,id), (business_id,grant_reference_id), FEFO lookup (business_id,partner_profile_id,status,expires_at,granted_at,id), matching E13 eligible-lot filtering and deterministic FEFO order.
- E14 unique (business_id,id), partial unique (business_id,source_order_id) WHERE transaction_type='USE'; append-only triggers.
- E15 unique (business_id,id), unique (business_id,order_id), and unique (business_id,credit_transaction_id); tenant-aware FKs to E14/E13/B10.

Do not add broad indexes without query evidence. Validate EXPLAIN QUERY PLAN for G3 allocation, eligible FEFO lot lookup, order list, order detail, and revision history.

## 5. Atomic transaction boundary

One Room transaction includes:
1. Idempotency lookup.
2. Validate customer/service/variant/price/adjustment snapshots and user permission.
3. Read and validate H2 signed license/entitlement snapshot inside the transaction; require ACTIVE, valid signature/key/business/version, enabled order_create mode and unexpired offline window.
4. If PARTNER_CREDIT, validate E11/E12 and one eligible E13 lot; if UNLIMITED, skip E13–E15.
5. Allocate G3 number.
6. Insert B10 header.
7. Insert one or more B11 items and B12 adjustments.
8. If partner mode: decrement exactly one E13 lot and insert one E14 USE + one E15 allocation.
9. Insert A6 audit event.
10. Verify totals and transaction invariants, then commit.

No network calls, file I/O, printing, WhatsApp, or coroutine suspension awaiting remote work inside this transaction. G3, order, credit and audit are all-or-nothing. Same-key retry does not repeat any side effect.

## 6. Migration compatibility

Per DEC-127/132/134, v7→v8 created G3 only and is implemented; v8→v9 creates H2 + E11–E15 (limited M3 Core slices) from the current Room v8 baseline. Preserve all existing Room v8 rows and G3 sequence state. Use the canonical installer on fresh creation and migration. Do not modify applicationId, namespace, or migrations v1–v8. C and D schemas are moved to later version slots and do not block M3.

Acceptance requires fresh/upgraded schema parity, FK checks, tenant-negative tests, partial-index/trigger parity, append-only tests, FEFO atomicity, rollback, idempotency and Android SQLite query-plan tests.


## 7. Implementation verification update — 14 December 2026

Room v8→v9, H2 + E11–E15, and M3 order runtime are implemented in the current source. CI run #489 on commit `e0c3cd44d297fabc234befcabfb044b82cae3585` completed successfully, including Room schema v9 verification and automated test/build gates ([workflow evidence](https://github.com/nizamkhadijah-ind/Laundry-management-android/actions/runs/49207097788)). This closes the automated implementation verification represented by this document. It does **not** close physical-device acceptance: M3-B8 remains PENDING until the target tablet test is performed and recorded.
