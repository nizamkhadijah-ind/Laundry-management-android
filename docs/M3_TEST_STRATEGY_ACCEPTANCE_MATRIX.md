# M3 — Test Strategy & Acceptance Matrix

**Status:** AUTOMATED M3 ACCEPTANCE GATES PASS on CI run #489 for commit `e0c3cd44d297fabc234befcabfb044b82cae3585`; TARGET-DEVICE PHYSICAL ACCEPTANCE PENDING (M3-B8). CI PASS does not imply device/release acceptance.  
**Normative:** DOC-012, DOC-045, M1-08 contract, DEC-132–145, M3 functional/physical/calculation contracts.

## 1. Test layers

1. Pure unit tests: input parsing, weight rounding, variant pricing, fees, discounts, overflow, canonical payload/hash, total reconciliation.
2. Room DAO/integration tests: tenant FKs, unique keys, CHECK/trigger behavior, order transaction, G3, E13–E15, append-only revisions.
3. Migration tests: fresh schema and upgrade chain v7→v8→v9; preserve all legacy v7 rows across the full chain and preserve every existing Room v8 row plus G3 sequence state during v8→v9; exact schema parity. G3 v7→v8 automated migration/trigger/allocator tests already have successful current-main CI evidence; M3 v8→v9 tests remain to be implemented and executed.
4. Concurrency/idempotency tests: same key/same payload, same key/different payload, simultaneous identical submissions, repeated revision ID.
5. Failure injection: fail after sequence update, header, item, adjustment, credit lot update, ledger, allocation, and audit; every case must rollback all writes.
6. Physical Android test on target tablet (4 GB RAM class): offline, force-close, restart, repeated taps, storage pressure and app backgrounding.

## 2. Acceptance matrix

| ID | Scenario | Expected result |
|---|---|---|
| M3-001 | Create KG order 2,5 kg | 2,500 g actual; billable per policy; correct total |
| M3-002 | Create PCS/PAIR/ITEM order | integer count; weight fields NULL |
| M3-003 | Multi-service order | one B10, >=2 B11, totals reconcile |
| M3-004 | Variant changes price | effective price snapshot; historical total stable |
| M3-005 | Master price changed after order | old order unchanged |
| M3-006 | Manual price override without permission/reason | reject |
| M3-007 | Discount exceeds eligible amount | reject |
| M3-008 | Item and order-level fees | basis and rounding match contract |
| M3-009 | Negative amount/quantity/weight | reject before commit and by DB guards |
| M3-010 | Half-up rounding boundary | exact golden values |
| M3-011 | Duplicate tap same idempotency key | one order, one number, one credit debit |
| M3-012 | Same key, changed payload | conflict; no writes |
| M3-013 | Failure after G3 increment | sequence/order/credit/audit all rollback |
| M3-014 | Failure after header before item | no partial order |
| M3-015 | Failure during credit allocation | no order and no consumed credit |
| M3-016 | Partner mode with one valid credit | exactly one FEFO credit consumed |
| M3-017 | Partner mode no valid credit | order blocked; no sequence consumed |
| M3-018 | Unlimited mode | order succeeds without partner credit ledger |
| M3-019 | Offline with valid cached partner rule and lot | local order succeeds atomically |
| M3-020 | Offline with stale/missing rule cache | fail closed with recoverable message |
| M3-021 | Expired lot | not consumed |
| M3-022 | Revision edit | before/after, reason, actor, time, audit; one revision |
| M3-023 | Retry same revision UUID and same payload | existing revision returned |
| M3-024 | Retry same revision UUID, different payload | conflict |
| M3-025 | Cancel committed order | history and number retained; no hard delete |
| M3-026 | Change service master price/name | saved snapshot unchanged |
| M3-027 | Force-close during save, reopen | all committed or none; same-key retry safe |
| M3-028 | Tenant-crossing customer/service/variant | FK/use case rejects |
| M3-029 | Invalid business timezone | no order/number/credit write |
| M3-030 | G3 month boundary | period follows business timezone |
| M3-031 | Revision without reason/approval where required | reject |
| M3-032 | B13 update/delete | database rejects |
| M3-033 | Query plan | required indexes used; no table scan on agreed MVP paths |
| M3-034 | Migration v7→v8→v9 | data preserved; schema and FK checks pass |
| M3-035 | H2 cache missing or signature invalid/unknown signing_key_id | order rejected; no G3/order/credit/audit writes |
| M3-036 | H2 business/license_version mismatch or version rollback | order rejected; no writes |
| M3-037 | Entitlement disabled, missing or unknown mode | order rejected; backup/export remain available |
| M3-038 | H2 offline validation within 30-day window and before valid_until | order may proceed if other local prerequisites pass |
| M3-039 | H2 offline window exceeds 30 days or valid_until is earlier and expired | new order rejected; data remains accessible |
| M3-040 | UNLIMITED entitlement | order succeeds without E13/E14/E15 debit |
| M3-041 | PARTNER_CREDIT entitlement with multiple eligible lots | exactly one whole credit from first FEFO lot; one E14 and one E15 |
| M3-042 | No single eligible E13 lot with one whole credit | order rejected; no G3 increment |
| M3-043 | E12 rule missing/expired in PARTNER_CREDIT mode | order rejected; no writes |
| M3-044 | Offline create with valid H2, E12 and unexpired E13 lot | order commits locally; no network call |
| M3-045 | Approval-required credit reversal requested offline | queue request only; must not alter order-create or credit balance |
| M3-046 | Order revision attempts to change order_number, business_id, idempotency_key or original payload identity | reject; UUID/order number/idempotency identity remain immutable |
| M3-047 | Failure after B10/B11/B12 update but before B13/A6 audit insert | entire revision transaction rolls back to before snapshot |
| M3-048 | Order use case reads customer/service/variant/fee through M2 repositories | only ACTIVE records from same business accepted; snapshots remain stable after master edits; cross-business/inactive references rejected |

| M3-049 | E11 invalid lifecycle transition, direct local activation, or invalid timestamp combination | reject; no active-profile state corruption |
| M3-050 | E12 overlapping effective windows, version rollback, zero or multiple effective CREDIT rules | reject/cache conflict; order fails closed |
| M3-051 | E13 invalid signature, unknown grant key, JCS claim/column mismatch, or malformed claims | grant rejected; no lot/credit accepted |
| M3-052 | Duplicate E13 grant with identical reference and claims | idempotent no-op; one lot only |
| M3-053 | Same E13 grant_reference_id with different claims | conflict; existing lot unchanged |
| M3-054 | E13 12-calendar-month expiry at month-end/leap-year boundary | exact UTC clamp result; expired lot excluded |
| M3-055 | FEFO tie on expires_at and granted_at | deterministic id ASC tie-break; one lot debited |
| M3-056 | E14 M3 write with type other than USE, direction other than OUT, credits other than 1, or missing lot/order | database/use case rejects |
| M3-057 | Duplicate E14 USE for same business/order; attempt UPDATE/DELETE | unique constraint/trigger rejects |
| M3-058 | E15 references mismatched business, partner, lot, order, or E14 transaction | composite FK/trigger rejects |
| M3-059 | E14 USE without exactly one E15 before transaction commit | repository pre-commit invariant rejects and rolls back |
| M3-060 | Attempt second E15 for same order or E14 transaction | unique constraint rejects |
| M3-061 | Two concurrent orders compete for final eligible credit | exactly one commits; other rolls back without consuming G3 number |
| M3-062 | Failure injection after E13 debit, E14 insert, E15 insert, and A6 insert | all order/sequence/credit/ledger/allocation/audit writes roll back |

## 3. Physical-device checklist

On Lenovo Idea Tab TB336FU (Android target):
- Fresh install and upgrade from current v7 database fixture.
- Create 2,5 kg order and count-based order.
- Multi-item order with variant, fee, discount and override.
- Disable network and create valid local order in both UNLIMITED and PARTNER_CREDIT modes using valid H2 signature/window; partner mode also requires current E12 rule and unexpired E13 lot.
- Test H2 signature mismatch, unknown key, business/version mismatch, disabled/unknown entitlement and 30-day/valid_until expiry boundaries.
- Create with two eligible E13 lots; verify exactly one credit is consumed from the first FEFO lot and only one E14/E15 row is created. Use a deterministic test grant signed by a dedicated fixture key; never embed a production private key in app/test source.
- Repeat Save rapidly; verify one order/number/credit debit.
- Force-stop while saving; reopen and query by idempotency key.
- Fill storage near low-space condition; verify clear error and no partial commit.
- Rotate/recreate activity or background/foreground during save; prevent duplicate submission.
- Verify order detail still shows original snapshots after catalog changes.
- Attempt to mutate order_number and idempotency identity during revision; verify rejection and immutable identity.
- Inject revision failure after current order/item/adjustment mutation but before B13/A6 commit; verify complete rollback.
- Confirm no payment, production, QC or handover side effects were created by M3.

## 4. Evidence required per test

Record test ID, commit SHA, test source path, command/workflow run, expected vs actual, logs/artifacts, device model/Android version, date, and PASS/FAIL. CI/Robolectric and physical-device evidence are separate columns.

**Exit:** all P0/P1 tests pass; no critical/high defect; physical-device tests pass; M1-08 and E11–E15 migrations pass. A successful APK build alone is insufficient.


## 5. Automated implementation evidence — 14 December 2026

- Candidate commit: `e0c3cd44d297fabc234befcabfb044b82cae3585`.
- GitHub Actions: [run #489 — success](https://github.com/nizamkhadijah-ind/Laundry-management-android/actions/runs/49207097788); run head SHA matches the candidate commit.
- The run completed the automated test, debug build, Room schema export/verification, and artifact gates recorded for this CI workflow.
- M3-B7 added M2 integration/business validation, Room end-to-end tests, concurrency/failure-injection tests, and migration regression tests.
- **Physical-device evidence:** NOT YET RECORDED. M3-B8 remains PENDING on Lenovo Idea Tab TB336FU.
- Do not change physical acceptance rows to PASS based on CI. Record device model, Android version, app commit/build, test IDs, expected/actual results, and evidence after the user performs the test.
