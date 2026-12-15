# DOC-049 — M4 Domain C Data Dictionary Finalization

**Milestone:** M4  
**Domain:** C — Production, QC, handover, incidents  
**Status:** FIELD MAPPING RECONCILED AGAINST CANONICAL DATA DICTIONARY; DDL/TECH-VERIFY OPEN  
**Canonical sources:** DATA_DICTIONARY_FINAL.md (Kelompok C), ERD_INDUK_FINAL.md (Domain C), DOMAIN_C_PHYSICAL_DATABASE_SPECIFICATION.md, DOC-036, DOC-037, DEC-086–088, DEC-107, DEC-146–156.

## 1. Scope and identity

M4 Core implements 13 LOCAL tables: C1–C8 and C11–C15. C9 storage_locations and C10 order_item_storage remain MVP Lanjutan and MUST NOT be added to M4 schema.

| ID | Physical table | Product scope |
|---|---|---|
| C1 | production_workflows | MVP Inti |
| C2 | production_stages | MVP Inti |
| C3 | order_item_production_stages | MVP Inti |
| C4 | production_stage_events | MVP Inti |
| C5 | tasks | MVP Inti |
| C6 | task_assignees | MVP Inti |
| C7 | quality_checks | MVP Inti |
| C8 | quality_check_findings | MVP Inti |
| C11 | order_handovers | MVP Inti |
| C12 | order_handover_items | MVP Inti |
| C13 | incidents | MVP Inti |
| C14 | incident_events | MVP Inti |
| C15 | rework_jobs | MVP Inti |

Detailed field names in DATA_DICTIONARY_FINAL.md remain canonical. This document closes M4-specific physical interpretation; it does not silently rename fields.

## 2. SQLite type contract

| Logical value | SQLite storage | Rule |
|---|---|---|
| UUID / FK | TEXT | UUIDv4; tenant-aware composite FK |
| Enum / code / name / description | TEXT | Enum restricted by CHECK; required strings non-empty |
| Count / sequence / attempt / version | INTEGER | Positive where stated; Kotlin Long for aggregate/overflow safety |
| Boolean | INTEGER | Only 0 or 1 |
| Timestamp | INTEGER | UTC Unix milliseconds |
| KG handover amount | INTEGER | Actual grams, never REAL |
| Unit handover amount | INTEGER | Whole service units |
| Structured snapshot | TEXT | Versioned JSON only where explicitly defined |

No REAL/FLOAT/DOUBLE for quantity, money, or time. Domain C contains no direct money ledger.

## 3. Required field semantics by table

| Table | Required / nullable semantics | Key fields and invariants |
|---|---|---|
| C1 production_workflows | name, workflow_type, is_default, status, version_number, created_at, updated_at required; description nullable | SIMPLE/MEDIUM/DETAILED/CUSTOM; flag 0/1; ACTIVE/INACTIVE; version >0 |
| C2 production_stages | business_id, workflow_id, stage_code/name, sequence_number, is_required, is_active, created_at required | flags 0/1; sequence >0; stage code and sequence unique within workflow |
| C3 order_item_production_stages | order/order item/master/workflow refs, snapshot code/name/version/sequence/required/status/updated_at required; started_at/completed_at nullable | Immutable workflow snapshot; PENDING/IN_PROGRESS/COMPLETED/SKIPPED |
| C4 production_stage_events | order_id, order_item_id, order_item_production_stage_id, event_type, new_status, created_at required; previous_status, performed_by_user_id, notes nullable | event_type STARTED/COMPLETED/SKIPPED/REOPENED; append-only |
| C5 tasks | task_code, idempotency_key, payload_hash, title, task_type, task_scope, priority, status, created_at, updated_at required; description, order_id, order_item_id, order_item_production_stage_id, incident_id, due_at, created_by_user_id, completed_at nullable | task_type PRODUCTION/QC/HANDOVER/FOLLOW_UP/OTHER; task_scope GENERAL/ORDER/ORDER_ITEM/PRODUCTION_STAGE/INCIDENT; priority LOW/NORMAL/HIGH/URGENT; status PENDING/IN_PROGRESS/COMPLETED/CANCELLED; target exclusivity per DEC-086 |
| C6 task_assignees | task_id, user_id, assigned_at, status required; assigned_by_user_id, unassigned_at nullable | status ACTIVE/COMPLETED/REMOVED; no duplicate active task/user assignment |
| C7 quality_checks | order_id, order_item_id, attempt_number, idempotency_key, payload_hash, check_status, checked_by_user_id, checked_at, created_at required; notes nullable | attempt >0; PASS/FAIL; attempt unique per business+item |
| C8 quality_check_findings | QC ref/finding_code/type/description/severity/resolution_status/created_at required; resolution fields nullable until resolved/accepted | STAIN/DAMAGE/COLOR/ODOR/OTHER; LOW/MEDIUM/HIGH; OPEN/RESOLVED/ACCEPTED |
| C11 order_handovers | order_id, handover_number, idempotency_key, payload_hash, handover_status, payment_override_used, handed_over_by_user_id, handed_over_at, created_at required; recipient_name, recipient_relation, override_reason, notes nullable | handover_status COMPLETED/CANCELLED; payment_override_used 0/1; override_reason non-empty when override=1 |
| C12 order_handover_items | handover/order/item/quantity/created_at required; notes nullable | quantity >0; grams for KG, count for non-KG |
| C13 incidents | order_id, incident_number, idempotency_key, payload_hash, incident_type, severity, description, reported_by_user_id, status, created_at, updated_at required; order_item_id, assigned_to_user_id, resolution_summary, resolved_by_user_id, resolved_at nullable | type DAMAGE/LOST/STAIN/COLOR_BLEED/MISMATCH/OTHER; severity LOW/MEDIUM/HIGH; status OPEN/INVESTIGATING/RESOLVED/CLOSED; item NULL means order-level |
| C14 incident_events | incident_id, event_type, created_at required; previous_status, new_status, description, decision_type, performed_by_user_id nullable | event_type REPORTED/ASSIGNED/INVESTIGATED/DECISION/RESOLVED/CLOSED/REOPENED; append-only |
| C15 rework_jobs | order_id, order_item_id, idempotency_key, payload_hash, rework_type, description, status, created_by_user_id, created_at required; incident_id, source_quality_check_id, assigned_to_user_id, completed_at nullable | type REWASH/REPROCESS/REPAIR/OTHER; status PENDING/IN_PROGRESS/COMPLETED/CANCELLED; exactly one source FK |

## 4. Common audit and lifecycle rules

1. All 13 tables carry business_id; every child relationship is tenant-aware.
2. Tables whose canonical field list lacks updated_at MUST NOT receive it by convention alone. Append-only records do not need updated_at.
3. Actors are nullable only where canonical DD permits system-originated events; when present, actor must belong to the same business.
4. No hard delete for snapshots, events, QC attempts/findings, incidents, rework, or handovers. Use RESTRICT; corrections are new events or explicit cancellation.
5. Every enum/boolean/range rule is enforced by SQLite CHECK and domain validation.
6. Defaults must be explicit in finalized Room Entity/DDL. Medium workflow and partial handover OFF are product behavior defaults, not permission to invent SQL defaults.

## 5. Candidate keys and composite references

Binding per DEC-086–088, DEC-107 and DOC-037:
- B10 orders: UNIQUE(business_id,id).
- B11 order_items: UNIQUE(business_id,id) and UNIQUE(business_id,order_id,id).
- C1: UNIQUE(business_id,id).
- C2: UNIQUE(business_id,id) and UNIQUE(business_id,workflow_id,id).
- C3: UNIQUE(business_id,id), UNIQUE(business_id,order_id,order_item_id,id).
- C5: UNIQUE(business_id,id), UNIQUE(business_id,idempotency_key).
- C7: UNIQUE(business_id,id), UNIQUE(business_id,order_id,order_item_id,id), UNIQUE(business_id,idempotency_key).
- C11: UNIQUE(business_id,id), UNIQUE(business_id,order_id,id), UNIQUE(business_id,idempotency_key).
- C12: UNIQUE(business_id,order_id,handover_id,order_item_id).
- C13: UNIQUE(business_id,id), UNIQUE(business_id,order_id,id), UNIQUE(business_id,idempotency_key).
- C15: UNIQUE(business_id,id), UNIQUE(business_id,idempotency_key).

Required composite FKs:
- C2 → C1 by (business_id,workflow_id).
- C3 → B11 by (business_id,order_id,order_item_id), and C2 by (business_id,workflow_id,production_stage_id).
- C4 → C3 by (business_id,order_id,order_item_id,order_item_production_stage_id).
- C5 → explicit target FKs and A2 actor/user references; scope CHECK enforces exactly one intended target.
- C6 → C5 and A2 users.
- C7 → B11 by (business_id,order_id,order_item_id), and A2 checker.
- C8 → C7 and A2 resolver.
- C11 → B10 and A2 handover actor.
- C12 → C11 by (business_id,order_id,handover_id), and B11 by (business_id,order_id,order_item_id).
- C13 → B10; nullable item uses (business_id,order_id,order_item_id) → B11.
- C14 → C13 and A2 actor.
- C15 → B11 by (business_id,order_id,order_item_id); incident source → C13 by (business_id,order_id,incident_id); QC source → C7 by (business_id,order_id,order_item_id,source_quality_check_id). Exactly one source: incident must match same order (and item when item-scoped); QC must match same business/order/item. Enforce item match for item-scoped incident in trigger/transaction.

Use ON DELETE RESTRICT and ON UPDATE NO ACTION for historical relationships. No cascade deletion of operational history.

## 6. Explicit constraints

- C1 at most one ACTIVE default workflow per business: partial unique index on business_id where is_default=1 AND status='ACTIVE'.
- C2 unique stage_code and sequence_number within a workflow; sequence_number >0.
- C3 status/timestamp consistency: PENDING has started_at/completed_at NULL; IN_PROGRESS has started_at non-NULL and completed_at NULL; COMPLETED has both non-NULL; SKIPPED is terminal and has no start/completion timestamps (skip time is C4.created_at). Reopen only COMPLETED→IN_PROGRESS, clears current completed_at but preserves prior completion in C4; snapshot identity/labels/sequence/required flag immutable.
- C4/C14 event history append-only.
- C5 task_scope exclusive target CHECK per DEC-086; created_by_user_id nullable; due_at and completed_at nullable; updated_at required.
- C6 assigned_by_user_id nullable; assigned_at required; unassigned_at nullable; status ACTIVE/COMPLETED/REMOVED; partial unique active assignment (business_id,task_id,user_id) WHERE status='ACTIVE'.
- C7 unique (business_id,order_item_id,attempt_number); attempt allocation serialized transactionally.
- C8 RESOLVED/ACCEPTED requires resolved_by_user_id and resolved_at; resolution_notes documents the decision. ACCEPTED is not PASS.
- C11 handed_over_by_user_id and handed_over_at required; recipient_name/recipient_relation/notes nullable; handover_status COMPLETED/CANCELLED; unique (business_id,order_id,handover_number); payment_override_used 0/1; override flag/reason consistency.
- C12 one detail row per item per handover via UNIQUE(business_id,order_id,handover_id,order_item_id); positive quantity and parent header must be COMPLETED; aggregate limit is transactional, not a row CHECK.
- C13 assigned_to_user_id/resolution_summary/resolved_by_user_id/resolved_at nullable at schema level; reported_by_user_id required; status OPEN/INVESTIGATING/RESOLVED/CLOSED; RESOLVED/CLOSED require resolution_summary, resolved_by_user_id and resolved_at; unique (business_id,incident_number); item/order pair integrity.
- C15 idempotency_key/payload_hash and created_by_user_id required; assigned_to_user_id/completed_at nullable; exactly-one-source CHECK; completed_at required when status COMPLETED.

## 7. Index finalization status

DOC-029 indexes are candidates, not automatically final. Before locking DDL, derive indexes from concrete DAO query shapes and inspect EXPLAIN QUERY PLAN. Validate production queue, order/item stage history, task list by assignee/status/due, QC attempts, incident history, active rework, handover history and remaining quantity. Remove indexes already covered by PK/UNIQUE prefixes.

**Status:** logical keys and relationship rules resolved; exact query-driven index set and runtime enforcement remain TECH-VERIFY OPEN.


## 8. Cross-domain handover field contract

- A2 persisted role values remain OWNER/EMPLOYEE. Cashier/Production are permission presets only; see Domain A §8.
- C11.payment_override_used + override_reason + handed_over_by_user_id + handed_over_at are the complete operational override evidence. A6 audit event is written in the same transaction. It does not represent payment receipt or mutate Domain D.
- C11/C12 and B10 HANDED_OVER are the durable full-handover fact. Do not add a C-side points ledger, points balance, E table, or direct E FK.
- B10.payment_status is consumed as maintained by Domain D; C does not recalculate it.


## 9. Idempotency contract — DEC-146

C5/C7/C11/C13/C15 require idempotency_key and payload_hash with UNIQUE(business_id,idempotency_key) per table. Hash is SHA-256 lowercase hex over canonical command payload excluding the key. Same key+same hash returns the existing record; same key+different hash conflicts. C8/C12 children are committed with their parent transaction. C4/C14 retries rely on conditional state transitions plus atomic event insertion; C6 relies on unique active assignment.


## 10. Canonical Medium workflow stage set — DEC-092/150

The default Medium workflow seed contains the following ordered C2 rows. Codes are stable identifiers; labels are snapshotted into C3:

| Sequence | stage_code | Default label | Required | Owner may disable |
|---:|---|---|---|---|
| 1 | RECEIVED | Diterima | Yes | Yes |
| 2 | SORTING | Penyortiran | Yes | Yes |
| 3 | WASHING | Pencucian | Yes | Yes |
| 4 | DRYING | Pengeringan | Yes | Yes |
| 5 | FINISHING | Finishing | Yes | Yes |
| 6 | QC | QC | Yes | Yes |
| 7 | READY_FOR_PICKUP | Siap diambil | Yes | Yes |
| 8 | HANDED_OVER | Diserahkan | Yes | No — system-managed |

HANDED_OVER is always present and required in each new order-item snapshot. Here required means the terminal lifecycle stage must exist and eventually be completed; DEC-150 explicitly exempts it from pre-handover readiness validation. Its C3 status is driven by committed C11/C12 aggregate quantity and paired C4 events, not manual UI action (DEC-150). Other included stages are all required; Owner toggles enable/disable before order creation. SKIPPED remains a reserved status but is not an M4 MVP action. CUSTOM means a Medium-derived enabled-stage configuration; no stage creation or reordering is allowed. Only Medium is in M4 under DEC-153. Simple/Detailed are deferred beyond initial MVP and must not be seeded or exposed.


## 11. C12 detail uniqueness — DEC-152

C12 has one aggregate detail row per order item in each handover header, enforced by UNIQUE `(business_id,order_id,handover_id,order_item_id)`. KG stores the total integer grams for that item in the handover; non-KG stores total integer units. No separately committed duplicate detail rows are permitted.


## 12. Preset scope and legacy compatibility — DEC-153/154

- M4 workflow master seed contains only the canonical Medium preset and its eight stage definitions. No Simple/Detailed workflow rows, placeholder presets, or UI choices are permitted in M4.
- Existing v9 orders are not assigned C3/C4 snapshots. Migration v9→v10 must abort atomically if any B10 row has order_status other than HANDED_OVER or CANCELLED (DEC-154).
- This is a migration precondition, not a data rewrite: no B10 order status, historical order item, or transaction is mutated by the gate.
- M4 acceptance does not pass until the migration test proves rejected upgrades leave the database at a valid, reopenable v9 state.

## 13. Addendum C16 dan idempotensi cancellation — DEC-155/156

C16 `order_handover_cancellations` ditambahkan setelah schema v10, bukan ke 13 tabel C pada migration v9→v10. Kontrak kolom, key, FK, append-only, dan transaksi mengikuti addendum C16 pada DECISION_REGISTER serta DATA_DICTIONARY_FINAL; pada implementasi Room v11 yang bersifat immutable, validasi hash 64-hex lowercase, kolom nonblank (`reason`, `idempotency_key`, dll.), `created_at`, dan append-only ditegakkan melalui **managed validation triggers** (`trg_c16_order_handover_cancellations_validate_insert`, `trg_c16_order_handover_cancellations_no_update`, `trg_c16_order_handover_cancellations_no_delete`), bukan SQL `CHECK` constraint. Idempotency key/hash pembatalan disimpan di C16; jangan menambah field pada C11 atau memodifikasi A6 sebagai storage idempotency.

Hasil command wajib membedakan IdempotentReplay (key/hash sama, tanpa side effect), IdempotencyConflict (key sama/hash berbeda), dan StateConflict (handover telah CANCELLED tetapi key berbeda). Hash mengikuti canonical command payload DEC-146 dan helper yang ada; key dikecualikan dari payload. Replay tetap memvalidasi tenant dan otorisasi actor. Record C16 hanya tercipta untuk transaksi cancellation yang commit. Mutasi C11/C12/C3/C4/B10/A6 dan insert C16 atomik.

Status: C16 diimplementasikan pada Room v11 melalui migration v10→v11; CI #710 SUCCESS. Uji migrasi database v10 nyata dan uji tablet masih pending.


**Koreksi status 15 Desember 2026:** C16 sudah tersedia pada Room v11. Automated CI #710 sukses; status ini tidak menutup physical migration acceptance.