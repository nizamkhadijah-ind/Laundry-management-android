# M3 — Migration & Compatibility Plan

**Status:** SPECIFICATION READY; migrations not implemented.  
**Baseline:** Room v7, existing migration history v1→v7.  
**Normative:** DEC-127, DOC-038 migration plan, M1-08 G3 contract, DOC-045, Domain E physical specification.

## 1. Version sequence revised before implementation

The previous planned order put C and D before G3, forcing M3 to wait for unrelated production and finance schema. No migration v7→v8 or later has been implemented. To keep milestone dependencies aligned and avoid inserting migrations after release, use:

| Room migration | Scope | Owning milestone |
|---|---|---|
| v7→v8 | G3 document_number_sequences only | M1-08 |
| v8→v9 | E11–E15 minimal partner-credit transaction slice | M3 prerequisite |
| v9→v10 | Domain C production/QC/handover schema | M4 |
| v10→v11 | Domain D finance schema | M5 |
| v11→v12 | G1/G2 business settings and versions | M1-07, if still required |

This supersedes only the version ordering in DEC-116/DEC-125 and prior DOC-038 roadmap/migration references. It does not change table ownership, table fields, milestone business scope, or the M1-07/M1-08 functional contracts. The reorder is safe only because current repository is Room v7 and no v7→v8 or later migration has been committed. Never rewrite v1–v7 history.

## 2. Migration v7→v8 — G3

Create only G3 with constraints/indexes/triggers from M1_08_DOCUMENT_NUMBER_SEQUENCE_CONTRACT.md. No G4–G25, no G1/G2. Fresh-v8 and upgraded-v7 G3 definitions must match.

## 3. Migration v8→v9 — E11–E15 credit slice

Create only:
- E11 perfume_partner_profiles
- E12 partner_program_rules (LOCAL cache)
- E13 partner_credit_lots
- E14 partner_credit_transactions
- E15 partner_credit_usage_allocations

These tables are required because BUSINESS_RULES §9 requires one partner credit per successful order. E14/E15 must reference B10 with tenant-aware FK. E12 central_rule_id and E14 central_approval_id are opaque server identifiers, not cross-database FKs. Do not create E1–E10 or E16–E28 in this migration.

## 4. M3 transaction compatibility

The single order transaction must atomically include B10–B12, G3, conditional E13–E15, and A6 audit. If partner-credit mode is not active and the business has a valid unlimited entitlement, skip E13–E15. If entitlement mode cannot be resolved safely, fail closed. No remote network request inside the transaction.

## 5. Preservation and rollback

- Preserve all existing v7 rows byte-for-byte.
- No synthetic customers, orders, service rows, partner profiles, credit lots, or fake central rules.
- Foreign keys ON; PRAGMA foreign_key_check returns zero rows.
- Migration failure rolls back fully.
- No fallbackToDestructiveMigration.
- Fresh-v9 and upgraded-v7→v8→v9 must match for the complete G3/E11–E15 slice.
- Do not migrate server PostgreSQL in this local Room plan.

## 6. Release gates

Before M3 order runtime:
1. v7→v8 G3 migration and G3 allocation tests PASS.
2. v8→v9 E11–E15 migration, tenant isolation, FEFO, ledger append-only and atomicity tests PASS.
3. M2 customer/catalog physical-device acceptance PASS.
4. M3 transaction/calculation/idempotency tests pass in CI and on target Android device.

C/D/G1/G2 migrations are not prerequisites for M3 after this approved reorder.
