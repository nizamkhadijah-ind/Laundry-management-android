# M3 — Test Strategy & Acceptance Matrix

**Status:** TEST SPECIFICATION READY; test source/execution and physical-device evidence OPEN.  
**Normative:** DOC-012, DOC-045, M1-08 contract, M3 functional/physical/calculation contracts.

## 1. Test layers

1. Pure unit tests: input parsing, weight rounding, variant pricing, fees, discounts, overflow, canonical payload/hash, total reconciliation.
2. Room DAO/integration tests: tenant FKs, unique keys, CHECK/trigger behavior, order transaction, G3, E13–E15, append-only revisions.
3. Migration tests: fresh schema and upgrade chain v7→v8→v9; preserve all v7 rows; exact schema parity.
4. Concurrency/idempotency tests: same key/same payload, same key/different payload, simultaneous identical submissions, repeated revision ID.
5. Failure injection: fail after sequence update, header, item, adjustment, credit lot update, ledger, allocation, and audit; every case must rollback all writes.
6. Physical Android test on target tablet: offline, force-close, restart, repeated taps, storage pressure and app backgrounding.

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

## 3. Physical-device checklist

On Lenovo Idea Tab TB336FU (Android target):
- Fresh install and upgrade from current v7 database fixture.
- Create 2,5 kg order and count-based order.
- Multi-item order with variant, fee, discount and override.
- Disable network and create valid local order in both unlimited and partner-credit mode with current cache.
- Repeat Save rapidly; verify one order/number/credit debit.
- Force-stop while saving; reopen and query by idempotency key.
- Fill storage near low-space condition; verify clear error and no partial commit.
- Rotate/recreate activity or background/foreground during save; prevent duplicate submission.
- Verify order detail still shows original snapshots after catalog changes.
- Confirm no payment, production, QC or handover side effects were created by M3.

## 4. Evidence required per test

Record test ID, commit SHA, test source path, command/workflow run, expected vs actual, logs/artifacts, device model/Android version, date, and PASS/FAIL. CI/Robolectric and physical-device evidence are separate columns.

**Exit:** all P0/P1 tests pass; no critical/high defect; physical-device tests pass; M1-08 and E11–E15 migrations pass. A successful APK build alone is insufficient.
