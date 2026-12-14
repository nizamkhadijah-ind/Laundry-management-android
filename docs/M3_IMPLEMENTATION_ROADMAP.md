# M3 Implementation Roadmap — Component B: Order & Credit Integration

Status: **M3-B0–B7 IMPLEMENTATION COMPLETE; M3-B8 PHYSICAL ACCEPTANCE PENDING; PRODUCTION ACTIVATION BLOCKED**  
Repository: `nizamkhadijah-ind/Laundry-management-android`  
Branch: `main`  
Baseline HEAD at roadmap creation: `1bb099e0d6764f7f9efeb915e92dacb58dfd28b5`  
Application ID: `com.sumberbarokah.zamira` (**must not change**)  
Namespace: `com.nizamkhadijah.laundrymanagement` (**must not change**)  
Historical starting baseline: **Room v8**  
Implemented target: **Room v9 (migration 8 → 9)**

This roadmap is an implementation sequence and acceptance checklist. It does not supersede the locked M3 specifications or DEC-140 through DEC-145.

## 1. Scope and invariants

M3 Component B integrates order creation with partner-credit consumption.

### Existing components to reuse

- G3 document-number sequence allocator, its Room v8 schema, migration v7→v8, managed triggers, and tests.
- Existing order tables B10–B13. M3 order creation uses the contractually required B10–B12 components; do not recreate these tables.
- Existing A6 audit log entity/DAO.
- Existing M2 customer and service-catalog repositories/DAOs.
- Existing Room database and migration chain v1→v8.

### New database scope for Room v9

Add only the six local tables defined by the M3 contracts:

1. H2 license cache.
2. E11 perfume partner profiles.
3. E12 partner program rules.
4. E13 partner credit lots.
5. E14 partner credit transactions.
6. E15 partner credit usage allocations.

The exact physical names, columns, keys, indexes, checks, triggers, and SQL behavior must be taken from the current approved M3 physical database specification and Domain H specification. Do not infer or redesign them from this roadmap.

### Non-negotiable invariants

- Preserve all Room v8 data and G3 sequence state.
- Do not rewrite or modify migrations v1→v8.
- Do not change applicationId, namespace, or locked business/architecture decisions.
- DEC-140 through DEC-145 remain binding.
- No network call inside a Room transaction.
- A PARTNER_CREDIT order is one atomic transaction covering G3 number allocation, B10–B12, E13 debit, E14 USE/OUT, E15 allocation, and A6 audit event as specified by the contracts.
- One eligible order consumes exactly one credit from exactly one eligible lot, selected by deterministic FEFO.
- UNLIMITED mode must not debit E13 and must not create E14/E15 records.
- Production runtime activation remains blocked until all automated and physical acceptance gates pass.
- Never place production private signing keys in the Android application. Test keys/fixtures are test-only.

## 2. Milestone overview

| Milestone | Name | Main output | Exit gate |
|---|---|---|---|
| M3-B0 | Baseline and schema CI guard | Room v8 baseline protected; schema workflow corrected | CI validates schema v8, not only v7 |
| M3-B1 | Room v8→v9 database foundation | Six new tables, migration, schema export, constraints | Migration and schema parity tests pass |
| M3-B2 | H2 license-cache verification | Strict parsing, JCS, signature and claims validation | H2 positive/negative security tests pass |
| M3-B3 | E11/E12 partner profile and rule domain | Profile lifecycle and effective-rule validation | Lifecycle and rule-window tests pass |
| M3-B4 | E13 credit lots and grant verification | Immutable lots, verified grant proof, expiry and FEFO | Grant, eligibility, expiry and FEFO tests pass |
| M3-B5 | E14/E15 ledger and allocation | Append-only USE ledger and exact allocation | Constraint, cardinality and idempotency tests pass |
| M3-B6 | Atomic order-credit orchestration | Order use case/repository integrating G3, B10–B12, E13–E15 and A6 | Full rollback/atomicity tests pass |
| M3-B7 | Integration and hardening | M2 integration, concurrency, failure injection and regression | Full automated suite and build pass |
| M3-B8 | Physical acceptance and activation gate | Tablet/offline acceptance evidence and release decision | All gates pass; explicit activation approval |

Milestones are sequential. A milestone may be split into the small steps below, but its exit gate must pass before dependent work proceeds.

---

## 3. Detailed milestone steps

## M3-B0 — Baseline and schema CI guard

**Purpose:** correct the schema-validation baseline before adding Room v9.

### Small steps

1. Re-read current `main` HEAD and confirm Room version 8.
2. Inspect the existing schema-export workflow and identify every hard-coded v7 assumption.
3. Update the workflow's current-schema validation to validate Room v8 and the exported `8.json`.
4. Preserve historical migration/schema checks where they are intentionally used; do not delete migration coverage merely to make the workflow green.
5. Verify the workflow fails if the current Room version and expected exported schema version disagree.
6. Review the workflow diff to ensure no unrelated workflow behavior changes.

### Tests and evidence

- Workflow/static validation confirms Room v8 is the current schema target.
- Existing unit tests and build remain unaffected.
- Record the workflow run generated by the normal repository event; do not manually dispatch a workflow unless separately authorized.

### Exit gate

The repository's current-schema guard validates v8. This milestone does not implement Room v9 and does not modify application database migrations.

---

## M3-B1 — Room v8→v9 database foundation

**Purpose:** introduce the six approved tables without damaging existing data.

### Small steps

1. Map each approved physical table definition to its Room Entity.
2. Implement H2 Entity and E11–E15 Entities using exact contract column names and types.
3. Implement required primary keys, foreign keys, tenant-aware relationships, unique constraints, CHECK constraints, partial indexes, and indexes.
4. Implement managed triggers using the established Domain B/G contract pattern where appropriate; do not assume that Room annotations alone can express every required invariant.
5. Add the v8→v9 migration only. Do not rewrite migrations v1→v8.
6. Register the six entities and the new migration in AppDatabase.
7. Export schema v9 and confirm its identity hash and schema contents.
8. Update the schema workflow to validate v9 as the current schema after the v9 code is merged into the working tree.
9. Add migration tests from a real v8 database fixture, including preservation of existing records and G3 sequence state.
10. Compare fresh-v9 schema with migrated-v8-to-v9 schema, including indexes, triggers, foreign keys, and constraints.

### Tests and evidence

- v8→v9 migration succeeds.
- Existing v8 data remains unchanged.
- G3 sequence rows/configuration/state remain unchanged.
- Fresh v9 and migrated v9 have schema parity.
- Foreign-key check passes.
- Injected migration failure rolls back without leaving a partially upgraded database.
- Negative tests prove that required database constraints reject invalid rows.

### Exit gate

Migration, schema export, schema parity, and constraint tests pass. No order-credit runtime integration is activated in this milestone.

---

## M3-B2 — H2 license-cache verification

**Purpose:** implement the local license-cache trust boundary according to DEC-140.

### Small steps

1. Define a narrow verification interface separating parsing, canonicalization, signature verification, claims validation, and persistence.
2. Implement strict JSON parsing, including rejection of duplicate object keys and malformed/unsupported structures as required by the contract.
3. Implement RFC 8785 JSON Canonicalization Scheme (JCS); do not substitute ordinary JSON serialization.
4. Implement ECDSA P-256 with SHA-256 verification and the required Base64 DER signature handling.
5. Bind every signed claim to the expected business/profile/license context as specified by the approved contract.
6. Pin trusted public keys and implement key identifier/key lifecycle handling without embedding any production private key in the app.
7. Enforce monotonic version rules and offline validity/expiry rules.
8. Keep clock rollback residual risk explicit; do not claim the device clock is tamper-proof.
9. Persist only a verified cache state through the approved H2 DAO/repository boundary.
10. Use test-only signing keys and fixtures for automated tests.

### Tests and evidence

- Valid signature and valid claims are accepted.
- Invalid signature, tampered payload, unknown key, malformed Base64/DER, malformed JSON, duplicate keys, and unsupported claims are rejected.
- Version rollback is rejected.
- Offline expiry and boundary behavior are deterministic under an injected clock.
- Invalid cache input cannot overwrite a previously valid state unless the contract explicitly permits it.

### Exit gate

H2 verification tests pass. Production key provisioning and server key lifecycle remain external integration dependencies.

---

## M3-B3 — E11/E12 partner profile and rule domain

**Purpose:** enforce partner profile lifecycle and effective credit-rule selection.

### Small steps

1. Implement E11 repository/DAO operations for the lifecycle transitions allowed by DEC-141.
2. Enforce immutable identity fields and at most one ACTIVE profile per business using the approved database constraints.
3. Ensure activation can only follow validated server-synchronized state; local UI actions must not fabricate activation.
4. Implement E12 rule persistence and validation according to DEC-142.
5. Enforce positive/monotonic versions and non-overlapping effective windows.
6. Implement deterministic selection of exactly one effective CREDIT rule at the order's creation instant.
7. Reject zero or multiple effective CREDIT rules; do not silently choose the newest or most convenient rule.
8. Keep policy evaluation independent from UI and network calls.

### Tests and evidence

- Allowed and forbidden E11 lifecycle transitions.
- Immutable identity update rejection.
- Duplicate ACTIVE profile rejection.
- E12 positive-version and monotonic-version cases.
- Overlapping-window rejection.
- No effective rule and multiple effective rules both fail closed.
- Effective-window boundary tests use an injected clock/time source.

### Exit gate

E11/E12 repository and validation tests pass. Profile activation still requires a validated server sync path.

### Audit remediation notes (2026-12-13)

- **E12 trust boundary:** local staging (`stageUnverifiedRule` -> `synced_at = NULL`) is strictly separated from centrally authenticated sync (`syncCentralRule` -> `PartnerProgramRuleSyncAuthenticator` -> `VerifiedPartnerProgramRuleSync`). `AppContainer` fails closed (`UnprovisionedPartnerProgramRuleSyncAuthenticator` -> `UntrustedSyncChannel`) until the server E12 sync authentication protocol is frozen.
- **E11 replay protection:** consumed `sync_id`, `issued_at`, and canonical `claims_sha256` are recorded and checked atomically inside `audit_logs` (`action = 'E11_PARTNER_ACTIVATION_SYNC'`) within the activation transaction, blocking `sync_id` replay after `SUSPENDED`/`TERMINATED`, cross-profile `sync_id` reuse, and non-monotonic `issued_at` (`StaleActivationProof`). Freshness TTL window, monotonic `sync_sequence`, and server-clock trust remain open server contract gaps.
- **E12 `CREDIT` operational schema gate:** strict JSON object validation only yields `SYNTAX_ONLY_UNVALIDATED`; `selectOperationalCreditRule` fails closed via `UncontractedCreditRuleBusinessValidator` (`CreditBusinessSchemaUncontracted`) until `CREDIT` `rule_config` business fields are formally contracted.
- **DAO access:** raw `@Insert`/`@Update`/`UPDATE` and internal `@Transaction` `execute*RawSync` primitives are `protected`, and all B1 compatibility write bridges (`insertSync`, `updateSync`, `updateEffectiveUntilSync`) have been completely deleted from `PerfumePartnerProfileDao` and `PartnerProgramRuleDao`. Production writes require `@OptIn(RepositoryOnlyPartnerDaoWrite::class)` (`RequiresOptIn.Level.ERROR`) and package-sealed witnesses (`E11PartnerProfileDaoWriteAccess` / `E12PartnerRuleDaoWriteAccess`) held privately (`private object RepoWriteAccess`) and checked via `===` inside `RoomPerfumePartnerProfileRepository` and `RoomPartnerProgramRuleRepository` (without splitting `:app` into separate Gradle modules due to locked `AppDatabase` + CI schema path constraints), backed by `E11E12DaoWriteAccessEnforcementTest` scanning all compiled `src/main` classfiles, entity-free `persistNonActiveTransitionSync`, and `AND synced_at IS NULL` SQL guard on rule promotion. M3-B1 SQLite trigger/schema tests seed rows via test-only `E11E12TestSqlFixture` under `app/src/test`.

---

## M3-B4 — E13 credit lots and grant verification

**Purpose:** implement credit-lot persistence and eligibility without inventing server behavior.

### Small steps

1. Implement E13 immutable credit-lot Entity/DAO/repository according to DEC-143.
2. Define the grant-proof verification interface and the exact signed fields required by the approved contract.
3. Implement local verification against the pinned public-key trust model; do not create a fake production grant API.
4. Make grant ingestion idempotent using the contract's unique reference and proof fields.
5. Store credits as integers; do not use floating-point balances.
6. Implement 12-calendar-month expiry with month-end clamp.
7. Implement lot eligibility evaluation at a supplied transaction instant.
8. Implement deterministic FEFO ordering, including the specified deterministic tie-breaker.
9. Keep grant creation server-authoritative. Test fixtures may simulate signed server grants but must remain test-only.

### Tests and evidence

- Valid signed grant accepted; invalid/tampered/unknown-key grant rejected.
- Duplicate grant reference is idempotent and does not duplicate balance.
- Lot immutability and integer-only credit rules are enforced.
- Month-end expiry clamp tests (including leap-year cases).
- Expired, exhausted, revoked/ineligible, and not-yet-valid lots are excluded according to contract.
- FEFO chooses the earliest eligible expiry and deterministic tie-breaker.
- No eligible lot produces a controlled failure without mutation.

### Exit gate

E13 grant, expiry, eligibility, idempotency, and FEFO tests pass. Production grant API, signing service, restore/reversal, and revocation remain server integration blockers.

---

## M3-B5 — E14/E15 ledger and allocation

**Purpose:** implement append-only credit consumption and exact allocation evidence.

### Small steps

1. Implement E14 DAO/repository operations restricted to the M3-supported USE/OUT/1 behavior.
2. Enforce one USE per order, required order/lot references, and append-only behavior.
3. Implement correction handling as an approval-queue request; do not edit or delete ledger history.
4. Implement E15 allocation persistence with exactly one allocation for each E14 USE.
5. Enforce `credits_used = 1`.
6. Enforce tenant-aware matching between E14, E13, and B10 order identity.
7. Add a pre-commit cardinality check proving exactly one E15 allocation exists for the E14 USE.
8. Ensure all DAO methods participate in the caller-owned Room transaction.

### Tests and evidence

- Valid USE/OUT/1 accepted.
- Unsupported transaction types/directions/quantities rejected.
- Duplicate USE for one order rejected.
- Missing or mismatched lot/order/tenant references rejected.
- E14 update/delete rejected.
- Missing, duplicate, or mismatched E15 allocation prevents commit.
- Approval queue requests do not mutate the append-only ledger.

### Exit gate

E14/E15 constraints, cardinality, append-only, and negative tests pass.

---

## M3-B6 — Atomic order-credit orchestration

**Purpose:** create the single application transaction that binds order and credit.

### Small steps

1. Define the order-creation input and validated command boundary, including an idempotency key and canonical payload hash as required by B10.
2. Validate customer and service/catalog references through existing M2 repositories/DAOs without changing their contracts unnecessarily.
3. Resolve the applicable partner/profile and exactly one effective CREDIT rule at order creation time.
4. Verify the applicable H2 license/cache state before entering the database transaction; recheck persisted state inside the transaction if the contract requires it.
5. Start one Room transaction.
6. Allocate the G3 document number using the existing allocator inside that transaction.
7. Insert B10 order and its required B11/B12 components using the existing approved schema.
8. For PARTNER_CREDIT mode, select one eligible E13 lot by FEFO and debit exactly one credit.
9. Insert E14 USE/OUT and exactly one E15 allocation.
10. Insert the A6 audit event in the same transaction.
11. Execute the required pre-commit cardinality and consistency checks.
12. Commit only after every required component succeeds.
13. For UNLIMITED mode, omit E13 debit and E14/E15 creation.
14. Implement idempotent replay: the same idempotency key and same payload must return the original logical result; same key with a different payload must fail according to B10 contract.
15. Ensure all failures roll back order rows, credit balance/ledger/allocation, audit event, and G3 sequence allocation.
16. Keep network requests, signing service calls, and server synchronization outside the Room transaction.

### Tests and evidence

- Successful PARTNER_CREDIT transaction creates all required rows exactly once.
- Successful UNLIMITED transaction creates no E13 debit and no E14/E15 rows.
- Failure injection after each write step leaves no partial state.
- A6 insertion failure rolls back the entire transaction.
- G3 allocation failure or order insert failure leaves no credit debit.
- Same idempotency key/same payload does not duplicate order or credit usage.
- Same idempotency key/different payload is rejected.
- Competing orders for the last available credit cannot both succeed.
- Pre-commit E14/E15 cardinality failure rolls back all transaction effects.

### Exit gate

Atomicity, rollback, idempotency, and transaction orchestration tests pass. This milestone still does not authorize production activation.

---

## M3-B7 — M2 integration and automated hardening

**Purpose:** prove that the complete order flow correctly consumes existing customer/catalog capabilities.

### Small steps

1. Integrate existing M2 customer lookup/selection without duplicating customer records.
2. Integrate existing service and variant catalog selection and price snapshot behavior according to the M3 order contract.
3. Validate decimal weight and money calculations using the exact integer/scale rules in the transaction calculation contract.
4. Verify customer optionality and all supported order-entry edge cases from the business specification.
5. Add end-to-end repository/use-case tests using the actual Room database and M2 dependencies.
6. Add concurrency tests for competing credit consumption and idempotent retries.
7. Add migration regression tests for the full supported migration chain to v9.
8. Run the full unit-test suite and debug build.
9. Inspect the complete diff for unintended changes to G3, M2, app identity, or earlier migrations.

### Tests and evidence

- Customer and catalog references resolve correctly.
- Price/weight calculations match contract examples and boundary cases.
- Customer/catalog data are not mutated by failed order creation.
- Full migration suite passes.
- Full unit tests pass.
- Debug APK assembles successfully.
- CI evidence is attached to the exact commit under review.

### Exit gate

All automated M3 and regression tests pass and the debug build succeeds on the exact candidate commit.

---

## M3-B8 — Physical acceptance and activation gate

**Purpose:** verify behavior on the target Android device and make an explicit release decision.

### Small steps

1. Install/update the candidate APK on Lenovo Idea Tab TB336FU (4 GB RAM).
2. Verify clean launch, database upgrade, and preservation of pre-existing data.
3. Test order creation with a valid customer and catalog selection.
4. Test PARTNER_CREDIT success and confirm one credit is consumed from exactly one FEFO lot.
5. Test UNLIMITED mode and confirm no credit ledger/allocation is created.
6. Test offline order creation using only locally available validated state.
7. Force-close during/around order creation and verify there is no partial order/credit state after restart.
8. Test low-storage and process-recreation behavior where practical.
9. Confirm UI remains responsive and memory use is acceptable for the 4 GB device.
10. Capture test evidence and record defects.
11. Review all open production-server dependencies and define the release limitation.
12. Make a separate explicit activation decision; passing tests alone must not silently enable production mode.

### Exit gate

Physical acceptance passes and all automated gates remain green. Production activation is still prohibited until required production server APIs, key lifecycle, grant, restore/reversal, and revocation paths are available and approved.

---

## 4. Cross-cutting quality gates

Every milestone must include:

- Exact files changed and reason for each change.
- Automated tests added/updated and their observed results.
- Build result where applicable.
- Migration/schema impact statement.
- Security and offline behavior review.
- No unrelated refactor.
- No changes to applicationId or namespace.
- No edits to locked decisions.
- No claim of test/build/CI success without exact evidence.

For every milestone, review the diff against the current `main` HEAD before accepting it. Work directly on `main`; do not create a branch or PR unless explicitly requested. Do not manually dispatch GitHub Actions without permission.

## 5. Production integration blockers

The Android implementation must not fabricate production server behavior for:

- Signed credit-grant issuance.
- License provisioning and signing-key lifecycle.
- Credit restore/reversal.
- Credit revocation.
- Server-authoritative profile activation and synchronization.

Use interfaces and test-only fixtures where appropriate. Clearly mark production adapters as pending until the server contract and service are available.

## 6. Current implementation status — 14 December 2026

**Implementation status:** M3-B0 through M3-B7 are complete. M3-B8 physical acceptance has not yet been performed and remains PENDING. This distinction is intentional: successful automated CI does not replace target-device acceptance.

**Evidence for M3-B7:** commit `e0c3cd44d297fabc234befcabfb044b82cae3585` on `main` adds the M2 integration/business validation and automated E2E, concurrency/failure-injection, and v7→v9 migration regression tests. GitHub Actions run #489 (`49207097788`) completed with conclusion `success` on the exact commit. The workflow verified the automated test/build/schema gates. See [CI run #489](https://github.com/nizamkhadijah-ind/Laundry-management-android/actions/runs/49207097788).

| Area | Current status | Evidence / boundary |
|---|---|---|
| M3-B0–B6 | IMPLEMENTED; automated gates completed in the M3 sequence | Existing implementation and preceding milestone evidence on `main`; do not reimplement. |
| M3-B7 | **COMPLETE — AUTOMATED CI PASS** | Commit `e0c3cd44d297fabc234befcabfb044b82cae3585`; CI run #489 success on exact HEAD. |
| M2 customer/catalog integration used by M3 | IMPLEMENTED AND AUTOMATED-INTEGRATION TESTED | M3-B7 tests exercise existing M2 repositories; physical-device acceptance remains a separate release gate. |
| Room v9 / H2 + E11–E15 | IMPLEMENTED; schema/migration CI gate PASS | Migration v8→v9 and Room schema v9 are included in the current implementation and CI verification. |
| Order creation and order-credit orchestration | IMPLEMENTED; automated transaction/regression gates PASS | Runtime code and tests exist; physical-device behavior is not yet accepted. |
| M3-B8 physical acceptance | **PENDING** | User has not yet run the target-device checklist on Lenovo Idea Tab TB336FU. |
| Production server integration | PENDING / CONTRACT-DEPENDENT | Signed grant issuance, license provisioning/key lifecycle, restore/reversal, revocation, and authoritative profile/rule synchronization are not fabricated by the Android client. |
| M3 production activation | **BLOCKED** | Requires physical acceptance, closure of relevant server integration dependencies, and a separate explicit activation decision. |

### M3-B8 — remaining physical acceptance

Run the device checklist in section 3 on Lenovo Idea Tab TB336FU. Record actual result, date, app build/commit, Android version, test IDs, and evidence. Until then, do not mark M3 physical acceptance, release acceptance, or production activation as PASS.

## 7. Historical first implementation task (superseded)

The following instructions describe the initial roadmap state and are retained for audit history. They are superseded by the current status in section 6: M3-B0 through M3-B7 are complete.

Before editing:
1. Re-check the latest `main` HEAD.
2. Inspect the exact workflow file and current schema-export checks.
3. Prepare a minimal workflow-only diff.
4. Verify the diff does not touch app code, migrations, or locked documents.
5. Do not manually run the workflow.

This historical sequencing note is no longer an active instruction; do not restart M3-B0 or M3-B1.
