# DOC-052 — M4 Test Strategy & Acceptance Matrix

**Status:** M4.1–M4.3 and C16 v11 automated CI evidence PASS (run #710); broader M4.4 acceptance NOT STARTED; physical-device acceptance PENDING.  
**Baseline:** Room v11. **Next schema target:** v12 for Domain D. Physical target: Lenovo Idea Tab TB336FU (4 GB RAM).  
**M4 v10 scope:** 13 Domain C Core tables; C9/C10 excluded. C16 is a separate v10→v11 correction with its own acceptance addendum.

## 1. Test layers

1. Unit: workflow preset selection, stage transitions, permission matrix, QC/rework eligibility, handover validation and remaining quantity.
2. Room DAO/instrumentation: composite FK, CHECK, partial UNIQUE, append-only triggers, query behavior, foreign_keys enabled.
3. Transaction: rollback on event/detail/actor/fact failure; stable idempotency; write-locked aggregate validation.
4. Migration: fresh v10 and upgrade v9→v10 parity; preserve v9 data; failed migration rollback; no destructive migration.
5. Regression: M3 order creation, pricing, credit consumption, G3 numbering, H2/E11–E15 behavior.
6. Physical tablet: offline, force close, process death, rapid taps, background/resume, storage pressure, low memory and restart.

## 2. Acceptance matrix

| ID | Scenario | Expected result |
|---|---|---|
| M4-001 | New order with active Medium workflow | Each order item receives correct immutable C3 snapshot |
| M4-002 | No active/default workflow | Order rejected atomically; no orphan B10/B11 |
| M4-003 | Workflow changed after order save | Existing snapshot unchanged |
| M4-004 | Start then complete stage | C3 status and matching C4 event commit atomically |
| M4-005 | Required stage skip | Rejected; no state/event change |
| M4-006 | Attempt to skip any included Medium stage | Rejected in M4 MVP; no state/event change; SKIPPED remains reserved |
| M4-007 | Reopen completed stage | Only COMPLETED→IN_PROGRESS allowed; privileged action + reason + REOPENED event; SKIPPED remains terminal |
| M4-008 | Task scopes | Exactly matching target columns populated; mismatch rejected |
| M4-009 | Cross-business task target/assignee | Rejected |
| M4-010 | Duplicate active assignment | Rejected |
| M4-011 | QC PASS | New attempt recorded; previous attempts retained |
| M4-012 | QC FAIL with findings | C7/C8 saved; history not overwritten |
| M4-013 | Duplicate QC retry | One logical attempt for same idempotency key |
| M4-014 | Resolve/accept finding | Actor/time/notes recorded; ACCEPTED is not PASS |
| M4-015 | Rework source incident | Exactly one incident source; same order/item rule |
| M4-016 | Rework source QC | Exactly one QC source; same order/item |
| M4-017 | Rework both/neither source | Rejected |
| M4-018 | Rework complete/cancel | Completion time required; history retained |
| M4-019 | Blocking open incident | Packing/ready rejected |
| M4-020 | Active rework or unresolved QC FAIL | Packing/ready rejected |
| M4-021 | Required pre-handover stage incomplete | Packing/ready rejected; HANDED_OVER stage is excluded from readiness gate |
| M4-022 | Ready confirmation | Authorized actor; readiness does not imply payment |
| M4-023 | KG handover | C12 quantity equals integer actual_weight_grams |
| M4-024 | PCS/PAIR/ITEM handover | C12 quantity equals integer B11 quantity |
| M4-025 | Zero/negative/over-remaining handover | Rejected; whole transaction rolled back |
| M4-026 | Partial while DEC-093 OFF | Rejected unless all remaining eligible quantity handed over |
| M4-027 | Partial enabled by Owner | Allowed within remainder; no loyalty grant |
| M4-028 | Concurrent handovers same item | Serialized; aggregate never exceeds ordered quantity |
| M4-029 | C12 detail under non-COMPLETED C11 | Rejected |
| M4-030 | Payment not PAID, no override | Rejected |
| M4-031 | Override by Cashier/Production | Rejected |
| M4-032 | Override by active Owner with reason | Accepted; override and audit persisted |
| M4-033 | Full handover across all items | Canonical B status HANDED_OVER; each item HANDED_OVER C3 stage is COMPLETED with C4 event; durable C11/C12 fact available for E; no C-side E ledger write |
| M4-034 | Partial handover | B partial status per Domain B contract; evaluate HANDED_OVER stage per item: fully handed-over items are COMPLETED, items with partial active quantity are IN_PROGRESS, and untouched items remain PENDING; no points |
| M4-035 | Repeat full-handover processing/reconciliation | C handover state remains consistent; future E consumer must produce at most one grant per business/order using E uniqueness keys |
| M4-036 | Cancel completed handover | OWNER or explicitly permitted employee + non-empty reason; C11/C12/C3/C4/B10/A6 atomic with actor_type=USER and non-NULL actor_user_id; if active quantity falls below full, HANDED_OVER stage reopens with C4 REOPENED; retry creates no duplicate audit/event |
| M4-037 | Incident compensation decision | C records operational decision; D ledger unchanged until D posts |
| M4-038 | Force close during multi-table write | Either all writes commit or none |
| M4-039 | Offline stage/QC/incident | Local write succeeds without network |
| M4-040 | M3 regression after v10 | Order/pricing/credit/G3/H2 tests remain green |
| M4-041 | Fresh v10 vs upgraded v9→v10 | Exact schema object parity |
| M4-042 | Tablet repeated taps/navigation/memory | No duplicate writes, crash, ANR, unbounded memory |
| M4-043 | Ready gate with HANDED_OVER still PENDING | Ready/handover is allowed when all pre-handover gates pass; no deadlock |
| M4-044 | First partial then full handover for one item | PENDING→IN_PROGRESS on first handover; IN_PROGRESS→COMPLETED only when active aggregate reaches full quantity; C4 events atomic |
| M4-045 | Cancel handover after item was fully handed over | If active aggregate drops below full, COMPLETED→IN_PROGRESS with REOPENED event and reason; if aggregate remains full, stage stays COMPLETED; B10 maps to HANDED_OVER/PARTIALLY_HANDED_OVER/READY_FOR_HANDOVER from aggregate state |
| M4-046 | Manual complete/disable/skip HANDED_OVER stage | Rejected; only handover transaction may advance it |
| M4-047 | Duplicate C12 row for same item under one C11 header | UNIQUE rejects duplicate; entire handover transaction rolls back or returns the existing idempotent result |

## 3. Mandatory negative and integrity tests

- Every composite FK: wrong business, order, item, workflow, incident/QC source, or user.
- Every enum/boolean CHECK: invalid values rejected by SQLite, not only UI.
- C4/C14 UPDATE/DELETE rejected; snapshot mutation blocked.
- Handover aggregate uses serialized write transaction; test competing writers and failure after header insert.
- DEC-146: C5/C7/C11/C13/C15 same stable key+same hash returns existing result; same key+different hash conflicts; retries after force-close/offline do not duplicate child records or side effects.
- Migration checks actual schema export and PRAGMA foreign_key_check.

## 4. Physical acceptance on target tablet

Before closing M4:
1. Complete a normal order through all production stages.
2. Force close/reopen after stage, QC, incident and handover writes.
3. Run QC FAIL → rework → recheck PASS.
4. Attempt invalid skip, duplicate assignment, duplicate taps and over-handover.
5. Test KG fractional order and non-KG unit handover.
6. Test partial OFF and Owner-enabled partial behavior.
7. Test offline operation with network disabled.
8. Test Owner/Cashier/Production permissions using separate accounts.
9. Inspect order, stage event, QC, incident/rework and handover history after restart.
10. Observe responsiveness and memory on 4 GB device.

## 5. Exit criteria

Automated acceptance requires unit/DAO/migration/transaction/regression tests pass. Physical acceptance requires relevant tablet cases pass with reproducible evidence. A test plan or generic APK build is not test evidence. Until both gates pass, M4 remains IN PROGRESS.


## 6. Cross-domain permission and payment tests

- A2 role enum accepts only OWNER/EMPLOYEE; Cashier/Production are permission presets, not persisted roles.
- A3 absent/allow/deny precedence is deterministic; inactive user always denied. A3 cannot grant hard OWNER-only actions (payment override, workflow configure, QC accept).
- Employee Cashier/Production preset is verified against Domain A §8; employee-specific extension is checked at use-case boundary.
- C handover reads B10.payment_status only: PAID passes normal gate; UNPAID/PARTIAL require valid active Owner override; unknown state fails closed.
- Owner override creates C11 evidence and A6 audit atomically, without D3/D4/D7/D8 mutation.
- Full handover persists C11/C12 + B10 HANDED_OVER as a durable source fact. M4 does not issue or assert a point grant; future Domain E loyalty must separately approve policy and reconcile eligible historic handovers idempotently.


## 7. DEC-146 idempotency acceptance

- Re-run identical task create, QC attempt + findings, handover + details, incident create + initial event, and rework create using the same key/hash: one parent and one logical side effect only.
- Reuse a key with altered canonical payload: deterministic conflict; no row or state mutation.
- Kill process after commit but before UI receives success, relaunch, retry same key: return prior result.
- Retry before original transaction commits: serialized execution produces one result; loser reads committed record after lock.
- Same command with a new key is a new intentional operation and must still pass current business validations.


## 8. Preset and legacy-order tests

- Existing businesses after v9→v10 receive exactly one active Medium workflow and the eight ordered DEC-150 stages; fresh install and migrated database seed results are equivalent.
- New business setup creates the same Medium seed atomically; repeated setup/retry does not create duplicate default workflows or stages.
- M4 seeds/exposes Medium only; Simple/Detailed are deferred by DEC-153 and must not be seeded or shown in UI.
- DEC-154: upgrade with zero active orders succeeds; any nonterminal B10 order rejects upgrade before v10 object creation; verify rollback and reopen with v9 app; no C3/C4 history is fabricated.


### DEC-151 cancellation acceptance

- Reject cancellation without reason or by actor lacking OWNER/A3 cancellation permission.
- Verify C11 CANCELLED, C12 exclusion from active aggregate, C3/C4 stage recalculation, B10 mapping and A6 audit commit together; inject failure at each write boundary and assert full rollback.
- Retry the same cancellation after commit/process death: return prior result; exactly one A6 cancellation audit and at most one C4 REOPENED event.
- Verify original C11/C12 records remain available and no financial ledger is mutated.


### DEC-152 detail integrity acceptance

- A single C11 header can contain at most one C12 aggregate row per order item; attempt duplicate insert is rejected by SQLite UNIQUE, not only UI validation.
- KG row quantity is total integer grams for that item within the handover; non-KG row quantity is total integer units.
- Retry with same C11 idempotency key/hash returns the original header/details; no duplicate C12 row or quantity side effect.


### DEC-153/154 scope and migration acceptance

- Verify the M4 selector and seed expose exactly one preset: Medium. Simple/Detailed must not be selectable, seeded, or shown as disabled placeholder options.
- Upgrade v9 with no B10 orders: migration proceeds and creates the Medium seed.
- Upgrade v9 with only HANDED_OVER/CANCELLED orders: migration proceeds; terminal order history remains unchanged and receives no C3/C4 snapshot.
- For each nonterminal B10 status (RECEIVED, IN_PROGRESS, READY_FOR_HANDOVER, PARTIALLY_HANDED_OVER), migration aborts before any v10 object is created.
- Mixed terminal and active orders also abort; no terminal rows may be changed.
- After rejection, inspect sqlite_master/schema version, reopen with the v9 application, and verify all original rows remain intact.
- Inject failure during v10 DDL/seed after a valid precondition; assert full rollback and v9 reopenability.
- Release documentation must explain how the owner completes/cancels active orders on v9, verifies backup, and retries upgrade.

## DEC-155/156 — acceptance C16 dan migration v10→v11

Schema/migration:
- Upgrade database v10 kosong dan berisi data; hanya C16 dan objek pendukung dibuat.
- Semua data v10, C11 COMPLETED/CANCELLED, C12, A2, dan A6 tetap identik; migration tidak membuat C16 sintetis untuk histori lama.
- Fresh v11 dan migrated v11 parity pada Room identity hash, CREATE TABLE SQL, kolom, FK, UNIQUE/CHECK, index, trigger, integrity_check, foreign_key_check.
- Failure injection setelah DDL, index, trigger harus rollback total dan aplikasi v10 dapat membuka DB lagi.
- Composite FK C16→C11 dan C16→A2 diuji lintas tenant; cross-business ditolak.
- UNIQUE `business+id`, `business+idempotency_key`, `business+handover_id`, validasi database melalui **managed validation triggers pada Room v11** (`payload_hash` 64 lowercase hex, kolom wajib/reason/key nonblank, `created_at` integer non-negatif), dan append-only `UPDATE`/`DELETE` diuji.

Cancellation runtime:
- Key/hash sama setelah commit/process death menghasilkan IdempotentReplay tanpa menambah C16/C12/C4/A6.
- Key sama/hash berbeda menghasilkan IdempotencyConflict tanpa side effect.
- Key berbeda untuk handover CANCELLED menghasilkan StateConflict.
- Dua request bersamaan untuk handover sama hanya menghasilkan satu cancellation record, satu transisi, satu A6 cancellation audit.
- Actor tidak aktif/tidak berizin atau tenant salah ditolak bahkan ketika key cocok dengan record yang sudah ada.
- Failure injection pada insert C16, update C11, recalc C12, update C3/C4, update B10, dan insert A6 membuktikan rollback total.
- C16 yang berhasil tidak dapat diubah/dihapus; A6 tetap audit trail, bukan idempotency store.

Status acceptance C16: automated migration/repository tests included in CI #710 and CI succeeded. Physical upgrade from a real v10 database and tablet acceptance remain NOT RUN / PENDING.


**Koreksi status 15 Desember 2026:** C16 migration v10→v11 dan automated tests telah dijalankan dalam CI #710 pada commit `06ca833698151a295256113654a1daaa6d8a6e4a`. Jangan menandai physical acceptance lulus sebelum database v10 nyata diuji pada tablet.