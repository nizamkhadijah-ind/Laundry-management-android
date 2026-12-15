# DOC-050 — M4 Physical Database Finalization

**Domain:** C / LOCAL SQLite Room  
**Status:** Room schema v11 implemented; CI #710 PASS; comprehensive TECH-VERIFY and physical acceptance OPEN.  
**Riwayat baseline:** Room v9 sebelum M4. Schema v10 M4 telah diimplementasikan; addendum ini menetapkan perubahan terencana berikutnya ke v11 untuk C16.  
**Normative:** DOC-029, DOC-036, DOC-037, DOC-049, DEC-086–088, DEC-092, DEC-093, DEC-107, DEC-146–156.

## 1. Scope

Create only C1–C8 and C11–C15 (13 tables). C9/C10 remain MVP Advanced. Do not alter B10–B13, G3, H2, E11–E15, or migrations v1→v10. Do not create server tables or cross-database FKs.

## 2. Parent prerequisites for historical migration v9→v10

Before the v9→v10 implementation, the parent audit verified that schema v9 exports contained:
- A1 businesses with exact referenced key.
- A2 users with UNIQUE(business_id,id).
- B10 orders with UNIQUE(business_id,id).
- B11 order_items with UNIQUE(business_id,id) and UNIQUE(business_id,order_id,id).
- Actual column names and enum values used by B10/B11 and A2.

If a parent candidate key or referenced column is missing, stop and document the mismatch; do not weaken C FKs to single-column FKs.

## 3. Binding candidate keys

Apply DOC-049 keys. In particular:
- C3 UNIQUE(business_id,order_id,order_item_id,id).
- C7 UNIQUE(business_id,order_id,order_item_id,id).
- C11 UNIQUE(business_id,order_id,id).
- C13 UNIQUE(business_id,order_id,id).
- C12 UNIQUE(business_id,order_id,handover_id,order_item_id) per DEC-152.
- C2 UNIQUE(business_id,workflow_id,id).

These are required for same-tenant and same-parent integrity, not optional performance indexes.

## 4. Required CHECK/UNIQUE and FK enforcement

Implement DOC-049 constraints plus DEC-146 idempotency keys for C5/C7/C11/C13/C15. Same key+same hash returns existing result; same key+different hash conflicts.
- C1 one ACTIVE default workflow per business via partial unique index.
- C5 task_scope/nullable target exact mapping; no polymorphic target_type/target_id.
- C6 one active assignment per task/user.
- C7 next attempt allocated under serialized write transaction; UNIQUE prevents duplicate attempts but does not alone guarantee monotonic sequence under every failure.
- C11 handover_number allocated atomically per order.
- C12 positive quantity and parent header must be COMPLETED. Aggregate quantity limit is transactional.
- C15 exactly one source (incident OR QC). Composite FK incident source binds business+order; QC source binds business+order+item. Incident with NULL order_item_id is order-scoped and may source item rework in same order; item-scoped incident must match exact item via trigger/transaction.
- Use RESTRICT for historical FKs; ON UPDATE NO ACTION.
- PRAGMA foreign_keys=ON for every Room connection and verify in instrumentation tests.

## 5. Transaction contracts

All writes use one Room database transaction per use case. Never split one business operation across independent DAO commits.

| Use case | Atomic write set | Required guards |
|---|---|---|
| Create order + workflow snapshot | Existing B10/B11 insert plus C3 rows | Active default Medium workflow; snapshot read consistently; include mandatory system-managed HANDED_OVER stage; rollback order if snapshot creation fails |
| Stage transition | C3 status + C4 event | Allowed M4 MVP transitions: PENDING→IN_PROGRESS, IN_PROGRESS→COMPLETED, privileged COMPLETED→IN_PROGRESS REOPENED; no stage skip action is exposed. SKIPPED remains a reserved schema status. Permission/reason checks and C3+C4 writes are atomic. |
| QC attempt | C7 + C8 findings + optional C15 + related tasks/assignees | C7 idempotency lookup first; findings/rework commit with parent command |
| Incident lifecycle | C13 state + C14 event | Event and state commit together; close requires resolution summary; no finance ledger write |
| Rework lifecycle | C15 status/assignment + applicable task/stage actions | Exactly-one source; same order/item; no new order/credit/points |
| Packing/ready | Validate required pre-handover C3 stages (exclude HANDED_OVER), C7/C8 findings, C15 active rework, C13 blocking incidents | HANDED_OVER is post-handover and must not block readiness; update canonical B status only via approved B contract |
| Handover | C11 + C12 + B10 status + affected C3 HANDED_OVER stage/C4 events | C11 idempotency lookup before handover number allocation; serialized aggregate quantity check, payment eligibility/Owner override, readiness; stage transition is derived from committed aggregate and atomic with handover |
| Full handover loyalty fact | Durable C11/C12 + B10 fact after full handover | E owns grant/ledger; C never mutates E ledger; E deduplicates by business_id + source_order_id, never by C11 handover header |

### Transaction and concurrency rules

1. Validate current user/session/tenant/permission before mutation.
2. Use Room @Transaction plus explicit serialized write strategy for cross-row aggregates; do not rely on an earlier UI read.
3. For handover, read active completed handover totals and insert header/detail while holding write lock; validate each item independently using canonical measure.
4. KG item uses B11.actual_weight_grams in integer grams. Non-KG uses B11.quantity as integer count. Never compare unlike units.
5. C12 details are accepted only when C11 handover_status='COMPLETED'. Do not insert active detail rows under CANCELLED header.
6. DEC-150: HANDED_OVER is a mandatory system-managed C3 stage, excluded from readiness. First handover transitions it PENDING→IN_PROGRESS with C4 STARTED; full item quantity transitions it to COMPLETED with C4 COMPLETED. If cancellation drops active quantity below full after completion, reopen to IN_PROGRESS with C4 REOPENED and reason. Recalculate C3/C4 and B10 atomically with C11/C12. B10 becomes HANDED_OVER when all items remain full, PARTIALLY_HANDED_OVER when some active quantity remains but is incomplete, or READY_FOR_HANDOVER when no active handover quantity remains. DEC-093 gates new partial handover commands only; disabling it later does not rewrite already committed handover facts.
7. DEC-151: cancellation requires a non-empty reason and OWNER/explicit A3 permission. C11 cancellation, exclusion from active C12 aggregate, C3/C4/B10 recalculation, and A6 actor_type=USER, non-NULL actor_user_id, time, C11 target, action and reason audit commit atomically. If HANDED_OVER reopens, C4 REOPENED carries actor/reason. A retry after CANCELLED is a no-op with no duplicate audit/event.
8. Cancelled handovers excluded from active aggregate totals but retained permanently; cancellation and order-status recalculation are one transaction.
9. DEC-146: C5/C7/C11/C13/C15 persist idempotency_key + payload_hash with UNIQUE(business_id,idempotency_key). Lookup follows actor/session/tenant/permission validation and precedes mutable eligibility checks. Same key+same hash returns existing result; same key+different hash conflicts. The key is created once and reused after process death/offline retry.
10. Failure at any step rolls back all related writes.

## 6. Index strategy

DOC-029 indexes are candidates. Derive final indexes from DAO query inventory and EXPLAIN QUERY PLAN. Required query groups:
- C1 active default lookup.
- C3 stages by business/order/item and sequence.
- C4 history by snapshot and timestamp.
- C5 queue by business/status/priority/due and targets.
- C6 tasks by business/user/status.
- C7 QC attempts by business/order/item/attempt.
- C8 findings by QC and resolution.
- C11/C12 handover history and aggregate by order/item.
- C13 incident queue by business/status/severity/created_at.
- C14 incident event history.
- C15 active rework by order/item/status.
Do not add redundant indexes covered by PK/UNIQUE. Save EXPLAIN output and DAO query-to-index map.

## 7. DDL, triggers and append-only enforcement

- DDL generated from actual Room Entity/schema export, not maintained separately by hand.
- Add triggers only where CHECK/FK/UNIQUE/transaction cannot express invariant (e.g. immutable snapshot columns, append-only event update/delete guard, completed handover parent guard).
- Fresh-install creation and v9→v10 migration must install identical indexes/triggers.
- Trigger names/SQL stable and versioned. Recovery is backup/restore or forward-fix; no destructive downgrade.
- Verify trigger SQL after fresh install and upgrade.

## 8. Migration dependency gate

Before migration code:
1. Inspect current Room v9 schema export.
2. Confirm Room version 9 and complete migration history.
3. Verify referenced A2/B10/B11 columns and candidate keys.
4. Check no competing schema change.
5. Only then implement v9→v10. If source/schema differs from Verification Matrix, reconcile evidence first.

**No destructive migration. No edits to migrations v1–v9.** Preserve all existing rows.

## 9. Definition of done

- DOC-049 and DOC-029 agree on 13 core tables, keys, enums, and source relationships.
- DOC-036/DOC-037 overrides reflected.
- DAO query/index map exists.
- DDL/triggers generated and schema exported from Room.
- Fresh v10 and upgraded v9→v10 schema parity passes.
- Negative tenant/order/item/workflow/source tests pass.
- Rollback, retry/idempotency and concurrency tests pass.

**Current status:** specification baseline ready for implementation planning; no Room DDL, migration, trigger runtime, or TECH-VERIFY PASS claimed.


## 10. Cross-domain integration boundaries

- A2 role remains OWNER/EMPLOYEE; Cashier/Production are permission presets. Use the registry and hard OWNER-only guards in Domain A §8.
- Handover reads B10.payment_status maintained by Domain D. Do not derive payment from D3/D4 in Domain C and do not post D7/D8. Owner override is only a C11 operational exception plus A6 audit.
- Full handover writes C11/C12 and B10 atomically. These records are the durable source fact for Domain E. M4 migration does not include E6/E7/E16/E17; if E loyalty tables are not active, E must later reconcile eligible full handovers idempotently by business/order. If E is included in a future combined build, only E service may write its ledgers.
- No point calculation is implemented in M4. Customer/partner point earning and redemption are deferred beyond the initial MVP by DEC-147; credit-to-perfume exchange point earning is deferred by DEC-148. M4 only preserves the durable full-handover source fact for future Domain E reconciliation.


## 11. Verified parent schema snapshot — 14 December 2026

Current main source evidence:
- AppDatabase.kt SHA: ecb9196eab831f6a9ad4850fbdf9a38aedc60008; Room version 9; migrations 1→9 registered.
- Schema export 9.json SHA: 9955280bc43665f659f17bc749f1a1002ba29a3d.
- A2 users: UNIQUE(business_id,id).
- A6 audit_logs: present, UNIQUE(business_id,id), actor FK tenant-aware.
- B10 orders: UNIQUE(business_id,id).
- B11 order_items: UNIQUE(business_id,id) and UNIQUE(business_id,order_id,id).

Therefore DOC-049 composite references to these parents have a real schema-v9 candidate-key basis. Child C tables and M4 indexes/triggers still require their own DDL/schema export and tests; this parent audit is not a TECH-VERIFY PASS for Domain C.


## 12. Workflow preset and migration boundaries

- Seed the canonical Medium workflow and eight stage definitions from DEC-092/150 for each existing business that lacks an active default during v9→v10 migration, inside the migration transaction. For newly created businesses after upgrade, create the same workflow/stages atomically in business setup.
- The HANDED_OVER stage is always included and system-managed; all other enabled Medium stages are required. No stage skip action is exposed in M4 MVP.
- Only Medium is seeded/exposed in M4 under DEC-153. Do not create Simple/Detailed rows or expose selectors; both are deferred beyond initial MVP.
- Existing orders created before M4 activation receive no guessed C3 snapshots. Under DEC-154, migration aborts atomically if any B10 order is not HANDED_OVER or CANCELLED; owners must close active orders on the v9 app before retrying upgrade.


## 13. Legacy-order migration precondition — DEC-154

Before creating any C table, index, trigger, or workflow seed, v9→v10 must query B10 for an order whose order_status is not HANDED_OVER or CANCELLED. If one exists, abort the migration transaction with a deterministic, actionable error. The migration must not partially create C schema or seed rows. Do not mutate B10 or synthesize historical C3/C4 records. This gate is intentionally conservative; release instructions must tell the owner to finish/cancel active orders on the previous app version, verify a backup, and retry. The previous v9 application must still be able to reopen the unchanged database after a rejected upgrade.

## 14. Addendum schema v11 — C16 (DEC-155/156)

Schema v10 yang berisi C1–C8 dan C11–C15 tetap immutable sebagai hasil M4 awal. C16 `order_handover_cancellations` telah menjadi satu-satunya tambahan Domain C pada migration v10→v11. C16 memiliki UNIQUE `(business_id,id)`, UNIQUE `(business_id,idempotency_key)`, UNIQUE `(business_id,handover_id)`, composite FK ke C11 dan A2, serta validasi database untuk `payload_hash` (64 karakter lowercase hex), kolom wajib nonblank (`id`, `business_id`, `handover_id`, `idempotency_key`, `reason`, `cancelled_by_user_id`), `created_at` integer non-negatif, dan append-only yang ditegakkan melalui **managed validation triggers pada Room v11** (bukan SQL table-level `CHECK` constraint, selaras dengan DEC-124 dan schema Room `11.json`).

Sebelum implementasi, audit schema export v10 memastikan candidate key C11 `(business_id,id)` dan A2 `(business_id,id)` tersedia tanpa melemahkan composite FK. Migration v10→v11 bersifat immutable, mempertahankan seluruh data v10, membuat hanya C16 dan objek pendukung, dan menghasilkan schema parity dengan fresh v11.

C16 insert + C11 status transition + C12 aggregate recalc + C3/C4 lifecycle + B10 status + A6 audit wajib satu transaksi, termasuk pemeriksaan affected rows `== 1` pada update C11, C3, dan B10. Failure injection pada setiap write boundary membuktikan rollback penuh.

Status: DDL/Room Entity/DAO/managed validation triggers/migration dan automated tests telah diimplementasikan; CI #710 PASS. Uji migrasi v10 nyata dan physical acceptance masih OPEN.
