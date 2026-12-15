# DOC-051 — M4 Migration & Compatibility Plan

**Status:** v9→v10 IMPLEMENTED (CI #701 PASS); v10→v11 C16 IMPLEMENTED in Room v11 (CI #710 PASS); real v10 database upgrade & physical tablet acceptance PENDING.  
**Current baseline:** Room v11 (main commit `06ca833698151a295256113654a1daaa6d8a6e4a` + post-audit C16 cancellation guard fixes).  
**Next target:** Room v12 for Domain D (planned; not implemented).  
**Next migration:** v11→v12 for Domain D (planned per DEC-155); v1→v10 and v10→v11 (C16-only) remain immutable released migrations.  
**Normative:** DOC-050, DOC-049, DOC-029, DOC-036, DOC-037, DEC-124, DEC-146–156, Verification Matrix.

## 1. Version contract

| Transition | Scope | Status |
|---|---|---|
| v1→v7 | Historical schema chain | Preserve exactly (immutable) |
| v7→v8 | G3 document number sequence | Implemented; preserve (immutable) |
| v8→v9 | H2 + E11–E15 M3 slice | Implemented; preserve (immutable) |
| v9→v10 | C1–C8 + C11–C15, Domain C M4 Core | IMPLEMENTED; CI #701 PASS; physical migration acceptance pending |
| v10→v11 | C16 order_handover_cancellations | IMPLEMENTED (Room v11); automated CI #710 PASS; real v10 DB upgrade & physical tablet acceptance PENDING |
| v11→v12 | Domain D | Planned; follows DEC-155 (do not implement in C16 scope) |
| v12→v13 | Domain G1/G2 | Planned; follows DEC-155 (do not implement in C16 scope) |

Do not edit or renumber v1→v10 migrations. Do not include C9/C10 or Domain D/G1/G2.

## 2. Historical pre-implementation evidence gate for v9→v10 (completed)

The following checks record the historical pre-coding baseline; they are not a statement that current main is still Room v9.

Before writing migration code, verify on current main:
- RoomDatabase version is 9.
- Exported schema v9 exists and matches CI artifact.
- Migration objects v1→v9 are present and registered in order.
- A1/A2/B10/B11 parent entities and candidate keys match DOC-049.
- Existing v9 data fixtures can be created and retained.
- No concurrent schema work changed baseline.

Verification Matrix is planning reference, not substitute for source inspection. If source/schema disagrees, stop and reconcile.

## 3. v9→v10 creation scope

Create exactly these LOCAL tables:
C1 production_workflows; C2 production_stages; C3 order_item_production_stages; C4 production_stage_events; C5 tasks; C6 task_assignees; C7 quality_checks; C8 quality_check_findings; C11 order_handovers; C12 order_handover_items; C13 incidents; C14 incident_events; C15 rework_jobs.

Create candidate UNIQUE keys, composite FKs, CHECK constraints, partial unique indexes, query-driven indexes and approved triggers in DOC-049/DOC-050. No server objects or cross-database FK.

Do not seed mutable workflow defaults in a way that conflicts with onboarding or an existing business. Default workflow creation must be an idempotent business setup operation or deterministic migration seed with explicit test proof.

## 4. Data preservation and compatibility

- All v9 rows in A/B/G/H/E remain logically equivalent after upgrade.
- Do not UPDATE old orders/order items to fabricate production history.
- DEC-154 defines a strict upgrade precondition: if any B10 order is not HANDED_OVER or CANCELLED, abort v9→v10 before creating v10 objects. Do not silently generate C3 rows or rewrite B10. The owner must finish/cancel active orders on the v9 app, verify backup, then retry.
- New order creation after M4 activation creates B10/B11 and C3 snapshots atomically. Snapshot failure rolls back order creation.
- Migration requires no network.
- Fresh v10 and upgraded v9→v10 must have identical schema objects and trigger SQL.
- Preserve UUID and business_id. No destructive migration, silent truncation, or unverified table rebuild.

## 5. Failure and rollback

SQLite migration transaction must roll back all v10 schema creation if any table/index/trigger creation fails. Verify database remains valid v9 and app can reopen after failed upgrade. Never use destructive fallback. Downgrade is not required; recovery from v10 uses verified backup/restore or forward-fix migration.

## 6. Required migration tests

- Fresh install creates v10 with all 13 C tables and expected FK/index/trigger inventory.
- v9→v10 preserves all existing parent rows and values.
- Failure injection midway leaves valid v9 with no partial v10 schema.
- Fresh v10 equals upgraded v9→v10 for tables, columns, defaults, PK, FK, UNIQUE, CHECK, indexes, triggers.
- PRAGMA foreign_key_check returns no rows; PRAGMA foreign_keys is enabled on actual connections.
- Existing order/customer/catalog/credit/sequence rows remain intact.
- New order + snapshot transaction passes; snapshot failure rolls back B10/B11.
- Historical orders are not silently assigned guessed snapshots.

## 7. Compatibility and release gate

- Keep M3 order creation/calculation/credit/G3/H2/E11–E15 regression green.
- App startup/navigation work with v10.
- M4 data remains available offline.
- Backup/restore compatibility checked against schema version and file lifecycle; do not claim encrypted backup compatibility while security/backup contract remains open.
- Room v10 is not release PASS. CI and physical tablet acceptance are separate gates.

**Historical pre-v10 plan note:** the checklist above defined the pre-implementation v9→v10 release gate; physical tablet acceptance remains PENDING.


## 8. Source baseline verification — 14 December 2026

Repository main was inspected directly:
- AppDatabase.kt blob SHA: ecb9196eab831f6a9ad4850fbdf9a38aedc60008.
- Room annotation declares version=9 and exportSchema=true.
- MIGRATION_1_2 through MIGRATION_8_9 are defined and all eight transitions are registered in Room.databaseBuilder.addMigrations(...).
- No fallbackToDestructiveMigration call exists in AppDatabase.kt.
- Schema export app/schemas/.../9.json exists; blob SHA 9955280bc43665f659f17bc749f1a1002ba29a3d; its database.version is 9.
- Schema v9 contains A2 users UNIQUE(business_id,id), A6 audit_logs, B10 orders UNIQUE(business_id,id), and B11 order_items UNIQUE(business_id,order_id,id). These parent candidate keys support the planned M4 tenant/order/item composite references.

**Gate result:** Room v9 source baseline and required A2/A6/B10/B11 parent keys are VERIFIED against current main snapshot. This closes the source-baseline prerequisite only. It does not verify M4 child DDL, DAO indexes, migration behavior, runtime foreign-key enforcement, CI, or physical tablet acceptance.


## 9. Workflow seed and legacy-order gate — DEC-092/150

The v9→v10 migration must seed one active default Medium workflow per existing business that lacks one, with these ordered C2 stage codes: RECEIVED, SORTING, WASHING, DRYING, FINISHING, QC, READY_FOR_PICKUP, HANDED_OVER. The migration is atomic; failure rolls back both schema and seed rows. New businesses created after v10 use the same eight-stage seed in their onboarding/business-setup transaction. HANDED_OVER is mandatory and system-managed; it is excluded from pre-handover readiness and advances from actual C11/C12 aggregate quantity.

Only Medium is in M4 under DEC-153; Simple/Detailed are deferred and must not be seeded or exposed. Historical v9 orders receive no guessed snapshots. DEC-154 blocks migration atomically until all existing orders are terminal (HANDED_OVER/CANCELLED). This plan does not claim that the migration or seed has been implemented.


## 10. DEC-154 legacy-order upgrade gate and rollback

The v9→v10 migration must perform the legacy-order precondition check before creating any C table, index, trigger, or seed row:

1. Query B10 for any row whose order_status is not HANDED_OVER or CANCELLED.
2. If found, throw a deterministic migration-blocked exception. The enclosing Room/SQLite migration transaction must roll back completely.
3. Do not modify B10, B11, payment data, order numbers, or historical timestamps. Do not insert C3/C4 snapshots for legacy orders.
4. The previous v9 app must be able to reopen the same database after the failed upgrade. Release instructions require finishing/cancelling active orders in v9 and taking a verified backup before retrying.
5. If no active order exists, continue v10 schema creation and seed exactly one Medium workflow for each existing business that lacks one.

Required cases: zero orders; terminal-only orders; one active order for each nonterminal status; mixed terminal and active orders; injected failure after the precondition but during schema creation; reopen with v9 after every rejected/failed upgrade. Any failed case blocks release.

This policy is deliberately conservative to avoid inventing production history. It is a release precondition, not an instruction to delete or archive business orders.

## 11. Current Room v11 baseline and C16 evidence — DEC-155/156 (15 December 2026)

Room v10 and migration v9→v10 were implemented at commit `95b4f6f` (CI #701 PASS). C16 migration v10→v11 and Room schema v11 were implemented on `main` at commit `06ca833698151a295256113654a1daaa6d8a6e4a`; automated CI run #710 (`49423890813`) succeeded for build, unit tests, schema v11 guard, and artifact upload. Subsequent local M4.2 repository hardening added strict `affectedRows == 1` verification on B10 (`orderDao.updateOrderStatusAndCompletionSync`) and C3 (`orderItemProductionStageDao.updateStageLifecycleSync`) inside the C16 cancellation transaction, verified by automated unit/migration tests. This is automated CI and local JVM/Robolectric test evidence only; upgrade from a real v10 database and acceptance on the physical tablet remain PENDING.

The completed schema change v10→v11 creates only C16 `order_handover_cancellations`. Consistent with DEC-124 and Room `@Entity` schema export (`11.json`), C16 DDL does **not** emit native SQL table-level `CHECK` clauses; instead, C16 database invariants (nonblank `id`, `business_id`, `handover_id`, `idempotency_key`, `reason`, `cancelled_by_user_id`; 64-char lowercase hex `payload_hash`; non-negative integer `created_at`; and append-only `UPDATE`/`DELETE` rejection) are enforced by **managed validation triggers on Room v11** (`trg_c16_order_handover_cancellations_validate_insert`, `trg_c16_order_handover_cancellations_no_update`, `trg_c16_order_handover_cancellations_no_delete`). Candidate keys on A2 and C11 from v10 support the tenant-aware composite FKs, and migration/repository tests cover FK, uniqueness, trigger, and atomic rollback enforcement (see DEC-151/156).

DEC-155 changes only the future migration allocation from the older DEC-127 schedule: C16 v10→v11 (implemented, immutable), Domain D v11→v12 (planned), Domain G1/G2 v12→v13 (planned). Domain D/G contracts remain unchanged. Migrations v1→v10 and v10→v11 must remain immutable. Do not merge C16 with Domain D.

C16 migration acceptance requires v10 data preservation, no synthetic C16 rows for pre-v11 cancellations, tenant-aware composite FK rejection, managed validation trigger & append-only enforcement, failure-injection rollback to reopenable v10, and fresh-v11/migrated-v11 schema parity. Physical testing must use a verified copy/backup of a v10 database.

**Status:** v9→v10 IMPLEMENTED / CI #701 PASS; v10→v11 C16 IMPLEMENTED (Room v11) / CI #710 PASS; real v10 database upgrade and physical tablet acceptance PENDING. Do not claim physical verification from CI.
