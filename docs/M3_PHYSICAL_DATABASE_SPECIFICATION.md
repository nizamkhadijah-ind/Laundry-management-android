# M3 — Physical Database Specification

**Status:** SPECIFICATION RESOLVED FOR IMPLEMENTATION; Room migration and runtime TECH-VERIFY OPEN.  
**Database:** Local SQLite/Room only. No cross-database foreign keys.  
**Normative:** DOC-045, DOC-033, Domain E Physical Database Specification, Data Dictionary Final, ERD Induk Final, DEC-098–101, DEC-104, DEC-127–130.

## 1. Schema scope

M3 reuses existing Room v7 tables B10–B13; do not recreate them. Required new prerequisite tables are G3 and the minimum partner-credit slice E11–E15. E1–E10, E16–E28, G4–G25, and all server tables remain outside this migration unless separately approved.

| Table | Role | State |
|---|---|---|
| B10 orders | Current order header | Room v7 |
| B11 order_items | Service lines and immutable snapshots | Room v7 |
| B12 order_adjustments | Item/order adjustments | Room v7 |
| B13 order_revisions | Append-only revision history | Room v7 |
| G3 document_number_sequences | Atomic display-number sequence | Planned v8 |
| E11 perfume_partner_profiles | Partner mode and status | Planned v9 |
| E12 partner_program_rules LOCAL cache | Versioned local CREDIT rule cache | Planned v9 |
| E13 partner_credit_lots | Grant lots and remaining credits | Planned v9 |
| E14 partner_credit_transactions | Append-only credit ledger | Planned v9 |
| E15 partner_credit_usage_allocations | Order-to-credit lot allocations | Planned v9 |

## 2. Existing B10–B13 physical contract

Use exact field/affinity/PK/FK/index definitions from Room schema v7, Entity classes, DOC-045 and Data Dictionary Final. Do not rename columns or change Room v7 in this milestone.

Required integrity:
- Every business-owned row includes business_id and tenant-aware composite FKs.
- B10 unique (business_id,id), (business_id,order_number), (business_id,idempotency_key); B11 unique (business_id,id) and (business_id,order_id,id); B13 unique (business_id,order_id,revision_number).
- B12 item reference uses composite (business_id,order_id,order_item_id) to B11(business_id,order_id,id).
- RESTRICT historical references; no cascade deletion of order or child history.
- B13 append-only. B10/B11/B12 mutation only through audited revision transaction.
- B10 totals reconcile to B11/B12; trigger guards validate shape and nonnegative amounts, while application transaction verifies aggregate invariants.
- Minimum-one-item is enforced by order-creation use case transaction and acceptance tests; it cannot be proven by a simple row CHECK on B10.

## 3. G3 and E11–E15 physical requirements

G3 exact field, constraints, period format, allocation and acceptance are defined in M1_08_DOCUMENT_NUMBER_SEQUENCE_CONTRACT.md. E11–E15 field definitions and invariants remain canonical in DOMAIN_E_PHYSICAL_DATABASE_SPECIFICATION.md. This document narrows their M3 usage:

- E11 one ACTIVE partner profile maximum per business.
- E12 cache must identify central_rule_id, rule_version, rule_type=CREDIT, effective interval, and sync freshness; no cross-database FK.
- E13 grant_reference_id unique per business; credits_granted>0; credits_remaining between 0 and granted; expiry > grant; lot state reconciles to balance.
- E14 transaction type USE, direction OUT, credits=1, source_order_id unique per business for USE; append-only.
- E15 one allocation per order in MVP, credits_used=1; FK to E14, E13 and B10 tenant-aware; unique business/order.
- FEFO order: expires_at ASC, then granted_at ASC, then id ASC. Only ACTIVE, unexpired lots with remaining>0 qualify. Use one lot for one credit in MVP; if no single lot has one available credit, fail safely. Multi-lot fractional allocation is not applicable to one integer credit.
- E14/E15 and E13 remaining update commit atomically with order. Reversal is not a direct balance edit.

## 4. Required indexes

Keep existing Room v7 B10–B13 indexes. New indexes must be declared in Entity/schema export and validated against DAO query plans:
- G3 unique (business_id,document_type,period_key); unique (business_id,id).
- E11 unique (business_id,id), (business_id,partner_code), partial unique active profile by business.
- E12 unique (business_id,id), (business_id,central_rule_id,rule_version), lookup by rule_type/effective interval.
- E13 unique (business_id,id), (business_id,grant_reference_id), FEFO lookup (business_id,status,expires_at,granted_at,id).
- E14 unique (business_id,id), partial unique (business_id,source_order_id) WHERE transaction_type='USE'; append-only triggers.
- E15 unique (business_id,id), unique (business_id,order_id); tenant-aware FKs to E14/E13/B10.

Do not add broad indexes without query evidence. Validate EXPLAIN QUERY PLAN for G3 allocation, eligible FEFO lot lookup, order list, order detail, and revision history.

## 5. Atomic transaction boundary

One Room transaction includes:
1. Idempotency lookup.
2. Validate customer/service/variant/price/adjustment snapshots and user permission.
3. Validate partner/license mode and eligible credit if partner mode.
4. Allocate G3 number.
5. Insert B10 header.
6. Insert one or more B11 items and B12 adjustments.
7. If partner mode: update E13 lot remaining, insert E14 USE and E15 allocation.
8. Insert A6 audit event.
9. Verify totals and transaction invariants, then commit.

No network calls, file I/O, printing, WhatsApp, or coroutine suspension awaiting remote work inside this transaction. G3, order, credit and audit are all-or-nothing. Same-key retry does not repeat any side effect.

## 6. Migration compatibility

Per DEC-127, v7→v8 creates G3 only; v8→v9 creates E11–E15 only. Both migrations preserve existing rows and use the canonical installer on fresh creation and migration. Do not modify applicationId, namespace, or migrations v1–v7. C and D schemas are moved to later version slots and do not block M3.

Acceptance requires fresh/upgraded schema parity, FK checks, tenant-negative tests, partial-index/trigger parity, append-only tests, FEFO atomicity, rollback, idempotency and Android SQLite query-plan tests.
