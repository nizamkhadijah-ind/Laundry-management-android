# DOC-041 — M4 Migration & Compatibility Plan

**Status:** SPECIFICATION READY; IMPLEMENTATION NOT STARTED  
**Current baseline:** Room v9 (Verification Matrix, 2026-12-14).  
**Target:** Room v10 for Domain C M4 Core.  
**Migration:** v9→v10 only.  
**Normative:** DOC-040, DOC-039, DOC-029, DOC-036, DOC-037, Verification Matrix.

## 1. Version contract

| Transition | Scope | Status |
|---|---|---|
| v1→v7 | Historical schema chain | Preserve exactly |
| v7→v8 | G3 document number sequence | Implemented; preserve |
| v8→v9 | H2 + E11–E15 M3 slice | Implemented; preserve |
| v9→v10 | C1–C8 + C11–C15, Domain C M4 Core | Planned; not implemented |

Do not edit or renumber v1–v9 migrations. Do not include C9/C10 or Domain D/G1/G2.

## 2. Pre-implementation evidence gate

Before writing migration code, verify on current main:
- RoomDatabase version is 9.
- Exported schema v9 exists and matches CI artifact.
- Migration objects v1→v9 are present and registered in order.
- A1/A2/B10/B11 parent entities and candidate keys match DOC-039.
- Existing v9 data fixtures can be created and retained.
- No concurrent schema work changed baseline.

Verification Matrix is planning reference, not substitute for source inspection. If source/schema disagrees, stop and reconcile.

## 3. v9→v10 creation scope

Create exactly these LOCAL tables:
C1 production_workflows; C2 production_stages; C3 order_item_production_stages; C4 production_stage_events; C5 tasks; C6 task_assignees; C7 quality_checks; C8 quality_check_findings; C11 order_handovers; C12 order_handover_items; C13 incidents; C14 incident_events; C15 rework_jobs.

Create candidate UNIQUE keys, composite FKs, CHECK constraints, partial unique indexes, query-driven indexes and approved triggers in DOC-039/DOC-040. No server objects or cross-database FK.

Do not seed mutable workflow defaults in a way that conflicts with onboarding or an existing business. Default workflow creation must be an idempotent business setup operation or deterministic migration seed with explicit test proof.

## 4. Data preservation and compatibility

- All v9 rows in A/B/G/H/E remain logically equivalent after upgrade.
- Do not UPDATE old orders/order items to fabricate production history.
- Existing orders at upgrade need a defined snapshot policy. Do not silently generate C3 rows for historical orders by guessing workflow version or pretending production already completed. M4 snapshots apply to orders created after activation unless an explicit migration policy is approved.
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

**Status:** plan complete as migration contract; implementation and migration tests remain OPEN.
