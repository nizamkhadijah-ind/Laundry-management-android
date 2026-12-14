# M3 — Migration & Compatibility Plan

**Status:** SPECIFICATION READY; G3 v7→v8 IMPLEMENTED; M3 H2 + E11–E15 v8→v9 IMPLEMENTED; automated migration/schema CI PASS (run #489); physical-device acceptance PENDING.  
**Current baseline (14 Dec 2026):** Room v9; migration history v1→v9 is implemented and automated schema/migration gates passed in CI #489. Sections 1–6 below preserve the original v8 planning snapshot and are superseded by Section 7 wherever they describe current status.  
**Normative:** DEC-127, DEC-130, DEC-132–145, DOC-038 migration plan, M1-08 G3 contract, DOC-045, Domain E/H physical specifications.

## 1. Version sequence and current baseline

The previous planned order put C and D before G3, forcing M3 to wait for unrelated production and finance schema. G3 v7→v8 and H2/E11–E15 v8→v9 are now implemented; Room v9 is the current baseline as recorded in Section 7. M3 must continue from v8; do not recreate or modify the completed G3 migration. To keep milestone dependencies aligned, use:

| Room migration | Scope | Owning milestone |
|---|---|---|
| v7→v8 | G3 document_number_sequences only | M1-08 |
| v8→v9 | H2 signed license_cache + E11–E15 minimal partner-credit transaction slice | M3 prerequisite |
| v9→v10 | Domain C production/QC/handover schema | M4 |
| v10→v11 | Domain D finance schema | M5 |
| v11→v12 | G1/G2 business settings and versions | M1-07, if still required |

This supersedes only the version ordering in DEC-116/DEC-125 and prior DOC-038 roadmap/migration references. It does not change table ownership, table fields, milestone business scope, or the M1-07/M1-08 functional contracts. The v7→v8 migration is already committed and forms part of the current Room v8 baseline. Never rewrite v1–v8 history.

## 2. Migration v7→v8 — G3 (COMPLETED; historical contract)

G3 is implemented in commit `52bf8ff001068a98e6efbc7e8a1dc82c83eb0b94` and is part of the current Room v8 baseline. The repository contains `MIGRATION_7_8`, G3 Entity/DAO/allocator, Room schema export v8, and migration/trigger/allocator test sources. The current `main` CI run `49057886962` completed successfully and includes `:app:testDebugUnitTest` and `:app:assembleDebug`. This confirms automated test/build evidence for the current main snapshot; it does not constitute physical-device acceptance. The G3 SQL reconstruction and locked contract remain unchanged.

The completed migration creates only G3 `document_number_sequences` with Room-native PK/FK/UNIQUE/indexes and the shared G3 trigger installer specified by M1_08_DOCUMENT_NUMBER_SEQUENCE_CONTRACT.md (DEC-135). The only SQL column default is `next_number=1`; `padding_length` and `reset_policy` have no SQL defaults, and the ORDER allocator supplies its effective prefix/padding/reset explicitly. The trigger must reject first allocation when any other period row for the same business/document type has a mismatched configuration, even if that row is still unused. Install identical trigger definitions on fresh database creation and migration. No H2, E11–E15, G1/G2, or G4–G25. No seed rows. Fresh-v8 and upgraded-v7 Room schema, indexes, FK, trigger SQL and behavior must match. Never rewrite v1–v8.

## 3. Migration v8→v9 — H2 entitlement + E11–E15 credit slice (M3 scope)

Starting from the current Room v8 baseline, add only these six LOCAL tables:
- H2 license_cache (signed order entitlement cache; DEC-132)
- E11 perfume_partner_profiles
- E12 partner_program_rules (LOCAL cache)
- E13 partner_credit_lots
- E14 partner_credit_transactions
- E15 partner_credit_usage_allocations

H2 is required to authorize order_create offline from a signed, versioned entitlement snapshot: ACTIVE license, valid ECDSA P-256/SHA-256 signature and pinned signing_key_id, matching business/license version, order_create.enabled=true, and mode UNLIMITED/PARTNER_CREDIT. Offline validity is bounded by valid_until (if present) and last_validated_at + 30 days. E11–E15 are required because BUSINESS_RULES §9 requires one partner credit per successful order in PARTNER_CREDIT mode. E14/E15 reference B10 with tenant-aware FK. E12 central_rule_id and H2.central_license_id are opaque server identifiers, not cross-database FKs. Do not create E1–E10 or E16–E28 in this migration.

## 4. M3 transaction compatibility

The single new-order transaction must atomically include B10–B12, G3 allocation, H2 entitlement read/validation, conditional E13–E15, and A6 audit. Validate current actor/session, tenant, and create permission first; then check idempotency key + canonical payload hash BEFORE entitlement expiry and credit availability. Same key+same hash returns the existing order subject to current access authorization; same key+different hash conflicts. Only a new key proceeds to H2 and credit checks. If H2 mode is UNLIMITED, skip E13–E15. If mode is PARTNER_CREDIT, require E11 ACTIVE, exactly one effective validated E12 CREDIT rule, then select the first eligible E13 lot by FEFO (multiple eligible lots are allowed); decrement one credit and create one E14 USE + one E15 allocation. If H2/entitlement cannot be verified for a new request, fail closed. No remote network request inside the transaction. The G3 allocator is called inside this transaction; it must never commit independently.

## 5. Preservation and rollback

- Preserve all existing Room v8 rows and G3 sequence state; do not recreate, reset, or rewrite G3.
- No synthetic customers, orders, service rows, partner profiles, credit lots, or fake central rules.
- Foreign keys ON; PRAGMA foreign_key_check returns zero rows.
- Migration failure rolls back fully.
- No fallbackToDestructiveMigration.
- Fresh-v9 and upgraded-v7→v8→v9 must match for the complete G3/H2/E11–E15 slice.
- Do not migrate server PostgreSQL in this local Room plan.

## 6. Release gates

Before M3 order runtime:
1. G3 v7→v8 implementation and automated tests have repository/CI evidence; physical-device acceptance remains a separate release check.
2. v8→v9 H2 + E11–E15 migration, signature/entitlement schema, tenant isolation, FEFO, ledger append-only and atomicity tests must PASS before M3 order runtime.
3. M2 customer/catalog API/schema and automated integration acceptance PASS before M3 integration; M2 physical-device acceptance is required before M3 release, not before starting M3 coding.
4. M3 transaction/calculation/idempotency tests pass in CI and on target Android device.

C/D/G1/G2 migrations are not prerequisites for M3 after this approved reorder. Customer member-number changes under DEC-139 require a separately designed migration and are excluded from the G3 v7→v8 and H2/E11–E15 v8→v9 prerequisite slices. Do not change this migration order or add customer-table work to G3.


## 7. Implementation verification update — 14 December 2026

- Current candidate commit: `e0c3cd44d297fabc234befcabfb044b82cae3585`.
- CI run: [#489 — success](https://github.com/nizamkhadijah-ind/Laundry-management-android/actions/runs/49207097788); the run head SHA matches the candidate commit.
- Automated migration regression coverage includes the supported v7→v9 chain. The Room v9 schema export/verification and automated test/build gates passed in this run.
- The v8→v9 migration is implemented; it is no longer a planned prerequisite.
- Physical upgrade/acceptance on Lenovo Idea Tab TB336FU remains **PENDING**. Automated migration tests do not replace the device test.
- Migration history v1→v9 must remain immutable; subsequent schema work belongs to its separately assigned milestone/version.


**Current-state precedence:** The historical release-gate wording in Section 6 describes the pre-implementation plan. For actual status, use Section 7 and the current Verification Matrix. M3 v8→v9 migration is implemented; the next schema slot is v9→v10 for M4 only.
