# DOC-048 — M4 Business Rules & Functional Specification

**Project:** ZAMIRA WASH — Laundry Management Android  
**Domain:** C — Production Management  
**Milestone:** M4  
**Status:** SPECIFICATION-RESOLVED FOR M4 MEDIUM-ONLY SCOPE; FIELD-LEVEL DDL/TECH-VERIFY OPEN  
**Scope:** 13 tabel MVP Inti Domain C. C9/C10 tetap MVP Lanjutan.

## 1. Domain ownership

- **B** owns orders, order items, quantities/weights, and main order status.
- **C** owns production workflow snapshots, stages/events, tasks/assignments, QC/findings, incidents/events, rework, and handover records.
- **D** owns payments, receivables, refunds, and financial compensation.
- **E** owns loyalty/point ledgers.
- Domain C MUST NOT directly mutate payment, deposit, customer-credit, or point balances/ledgers.

MVP Core tables: C1–C8 and C11–C15. C9 `storage_locations` and C10 `order_item_storage` are MVP Advanced and excluded from M4 Core implementation.

## 2. Workflow configuration and snapshot

1. Medium is the default and only fully specified preset under DEC-092. Its canonical order is Diterima → Penyortiran → Pencucian → Pengeringan → Finishing → QC → Siap diambil → Diserahkan.
2. Owner may enable/disable available pre-handover stages for new orders. Disabled stages are omitted from that order's snapshot; every included stage is required. Free-form stage creation/reordering is not MVP.
3. M4 exposes only the Medium preset (DEC-153). Simple and Detailed are deferred beyond the initial MVP; do not seed, expose, or allow selecting them in M4. CUSTOM denotes a Medium-derived enabled-stage set, not a free-form editor.
4. HANDED_OVER / Diserahkan is a mandatory, system-managed terminal stage. It cannot be disabled, skipped, or manually completed. It is excluded from the pre-handover readiness gate and is advanced only by committed handover quantity, per DEC-150.
5. When an order is created, the active workflow and stage definitions are snapshotted per order item.
6. Order creation and snapshot creation are one atomic local transaction. Snapshot failure rolls back order creation.
7. Snapshot stores workflow identity/version and stage code, name, sequence, and required flag.
8. Workflow configuration changes affect new orders only. Existing snapshots are immutable; never rewrite their labels/order/required flags from current master data.
9. A referenced workflow/stage is versioned or deactivated, not destructively edited/deleted.

Stage statuses: `PENDING`, `IN_PROGRESS`, `COMPLETED`, `SKIPPED`.

Allowed normal transitions:
- PENDING → IN_PROGRESS
- IN_PROGRESS → COMPLETED
- SKIPPED is reserved in the schema for forward compatibility; M4 MVP does not expose stage skipping because every included Medium stage is required.
- Only COMPLETED may be reopened to IN_PROGRESS as a privileged corrective action requiring reason and a REOPENED event; it must not erase previous events. SKIPPED is terminal and cannot be reactivated; if the work must be repeated, create a separately traceable rework action rather than rewriting the snapshot.
- No included Medium stage can be skipped in M4 MVP. The system-managed HANDED_OVER stage is never manually transitioned.
- Updating C3 and appending C4 must happen in the same transaction.
- Task completion does not automatically complete a production stage; task and stage are separate concepts.

## 3. Tasks and assignment

Task scopes follow DEC-086: `GENERAL`, `ORDER`, `ORDER_ITEM`, `PRODUCTION_STAGE`, `INCIDENT`. Use explicit nullable target FKs; do not use polymorphic `target_type + target_id`.

Task types: `PRODUCTION`, `QC`, `HANDOVER`, `FOLLOW_UP`, `OTHER`. Priorities: `LOW`, `NORMAL`, `HIGH`, `URGENT`. Statuses: `PENDING`, `IN_PROGRESS`, `COMPLETED`, `CANCELLED`.

Rules:
1. A task may have one or more assignees according to C6.
2. The same active task/user assignment cannot be duplicated.
3. Reassignment closes/deactivates the prior assignment and preserves history.
4. Inactive employees cannot receive new assignments.
5. All target references must belong to the same business and satisfy the selected task scope.
6. User/target mismatch, cross-tenant references, or invalid scope-target combinations are rejected by domain validation and database constraints.
7. Completing a task does not implicitly mutate QC, stage, incident, or handover status.

## 4. Quality control

1. QC is performed per order item, not only at order-header level.
2. Each attempt creates a new C7 record; earlier attempts are immutable history.
3. Result is `PASS` or `FAIL`; store inspector, timestamp, and optional notes.
4. Findings are recorded in C8 and linked to the exact QC attempt.
5. Finding types: `STAIN`, `DAMAGE`, `COLOR`, `ODOR`, `OTHER`; severity: `LOW`, `MEDIUM`, `HIGH`; resolution: `OPEN`, `RESOLVED`, `ACCEPTED`.
6. FAIL requires documented follow-up. A rework may be created with this QC attempt as its source.
7. A subsequent QC increments attempt number atomically. PASS after FAIL does not erase prior failure/findings.
8. ACCEPTED requires a documented decision and actor; it is an operational acceptance, not an implicit PASS.
9. QC/recheck must not create a new order, credit, or loyalty points.

## 5. Incidents

Types: `DAMAGE`, `LOST`, `STAIN`, `COLOR_BLEED`, `MISMATCH`, `OTHER`. Severity: `LOW`, `MEDIUM`, `HIGH`. Status: `OPEN`, `INVESTIGATING`, `RESOLVED`, `CLOSED`.

1. An incident may reference an order or one item in that order. Item/order consistency is mandatory.
2. Store incident number, type, severity, description, reporter, and timestamps.
3. Lifecycle changes append C14 events in the same transaction as the C13 status change.
4. Closing requires a documented resolution summary. Reopening appends a new event; old history remains.
5. Incident photos/attachments are excluded from M4 Core. Do not add attachment schema/UI until storage, retention, backup, offline, and file lifecycle contracts are approved.
6. Closing an incident does not mean a refund or compensation has occurred.
7. Any refund, credit, or financial adjustment is executed by Domain D with its own approval/audit contract. C stores only the operational decision/reference.

## 6. Rework

Types: `REWASH`, `REPROCESS`, `REPAIR`, `OTHER`. Statuses: `PENDING`, `IN_PROGRESS`, `COMPLETED`, `CANCELLED`.

1. Rework stays on the original order and order item; it never creates a new order.
2. Rework must have at least one source: QC attempt or incident.
3. Exactly one source is permitted: either `incident_id` OR `source_quality_check_id`, never both and never neither. This is the binding DOC-037 rule. The source must match the same business and original order/item; an order-level incident (C13.order_item_id IS NULL) may source rework for an item in that same order.
4. Rework is not a new credit-consuming order and earns no new points.
5. Assignment follows the task/assignee contract.
6. Completion requires completion timestamp; cancellation preserves history.
7. Rework completion may require a new QC attempt.
8. Rework does not silently change price/order total. Commercial compensation or price changes belong to B/D and require their approval/audit rules.

## 7. Packing and ready for pickup

An order item may be marked ready only when:
1. All required pre-handover stages in its immutable snapshot are complete. The system-managed HANDED_OVER stage is excluded because it can only complete after actual handover.
2. No QC FAIL remains without a documented disposition/follow-up.
3. No active rework remains.
4. No open incident remains that operationally blocks handover.
5. Physical packing/check is confirmed by an authorized user.

Production completion, ready-for-pickup, payment settlement, and main order status are separate concepts. Ready-for-pickup MUST NOT imply paid-in-full. Domain C must not invent a parallel order-status enum; it uses Domain B's canonical status contract.

## 8. Handover

### 8.1 Header/detail
Each handover stores order, handover number, recipient, recipient relationship if known, handing-over employee, timestamp, status, and item quantities. Header and details are committed atomically.

### 8.2 Quantity validation
- Handover is allowed only for ready items.
- Quantity must be positive and cannot exceed remaining unhanded quantity.
- KG services validate `actual_weight_grams` in integer grams; C12 `quantity_handed_over` stores that same integer gram measure for KG items.
- Non-KG services validate integer item quantity; C12 `quantity_handed_over` stores that integer count.
- Do not mix units within one item or compare KG grams with PCS/PAIR/ITEM counts.
- Never compare weight and unit quantity as if they were the same measure.
- Aggregate active handover validation must execute inside a write-locked transaction; UI-only validation is insufficient.

### 8.3 Full/partial
- Partial handover is OFF by default (DEC-093).
- When OFF, a handover must cover all remaining eligible quantity.
- When ON by Owner configuration, partial quantity is allowed.
- Sum of active handovers cannot exceed ordered quantity.
- Cancelled handovers do not count toward active quantity, but remain in history.
- Cancellation/reversal is default OWNER-only (employee requires explicit A3 permission), requires a non-empty reason, and must recalculate active quantity, per-item HANDED_OVER stage, and B10 order status in one transaction. Preserve original C11/C12 records; write A6 audit actor/time/target/reason atomically. Append C4 REOPENED with actor/reason if a completed item stage is no longer fully handed over (DEC-151).

### 8.4 Payment gate
Normal handover requires B10.payment_status=`PAID` under the current DOC-037 implementation contract. `UNPAID` and `PARTIAL` are both not-PAID states. If not PAID, handover is allowed only when `payment_override_used=1`, `override_reason` is non-empty, and the actor is an active OWNER. Unknown/unavailable payment state fails closed; offline is not proof of payment.

Unpaid/partially paid override is Owner-only, requires a reason, and records actor, timestamp, and override flag. Cashier and Production cannot perform this override.

### 8.5 Order status and loyalty
- B10 status is updated in the same local transaction as C11/C12 handover records.
- No handover means no handed-over status.
- Partial handover maps to Domain B B10 order_status PARTIALLY_HANDED_OVER.
- Full completion of all order-item quantities maps to B10 order_status HANDED_OVER; a fully processed but not-yet-handed-over order uses B10 READY_FOR_HANDOVER according to Domain B lifecycle. After handover cancellation, recalculate atomically: HANDED_OVER if every item remains fully handed over; PARTIALLY_HANDED_OVER if active handover remains but aggregate is incomplete; READY_FOR_HANDOVER if no active handover quantity remains. DEC-093 gates new partial handover commands only; disabling it later does not erase already committed partial handovers or rewrite B10 history.
- B10 canonical order_status values are RECEIVED, IN_PROGRESS, READY_FOR_HANDOVER, PARTIALLY_HANDED_OVER, HANDED_OVER, CANCELLED. C must not independently define or duplicate this enum. B10 payment_status remains separate: UNPAID, PARTIAL, PAID.
- Partial handover is not eligible for points.
- Full handover is the durable source fact for a future loyalty award, at most once per business/order, not per C11 header.
- C persists the fact only; Domain E owns any later grant and reversal. Under DEC-147, no point grant is activated in the initial MVP release.
- E6/E7 customer points and E16/E17 partner points remain MVP Lanjutan and are deferred from the initial MVP release under DEC-147. M4 does not create or activate them. When Domain E loyalty is implemented, it must reconcile historic full handovers idempotently.
- Formula, eligibility, expiry, redemption, and activation timing are deferred to the dedicated Domain E loyalty milestone under DEC-147. Credit-to-perfume exchange point earning is also deferred under DEC-148; M4 does not fabricate point grants.

## 9. Roles and permissions

Domain A A2 role enum tetap OWNER/EMPLOYEE. Cashier dan Production adalah preset izin operasional bagi EMPLOYEE, bukan role database baru. A3 user_permissions menjadi override individual atas preset. Permission registry dan default preset normatif berada di DOMAIN_A_PHYSICAL_DATABASE_SPECIFICATION.md §8.

| Action | Owner | Employee Cashier preset | Employee Production preset |
|---|---|---|---|
| View production queue | Yes | Yes | Yes |
| Start/complete stage | Yes | No | Yes |
| Create/assign production task | Yes | No | Grant individually |
| Record QC | Yes | No | Grant individually |
| Accept QC finding | Owner-only | No | No |
| Report incident | Yes | No by default | Yes |
| Manage/close incident | Yes | No | Grant individually |
| Create/complete rework | Yes | No | Yes |
| Confirm packing | Yes | No | Yes |
| Handover | Yes | Yes | No by default; grant individually |
| Cancel handover | Yes | No by default | No by default |
| Payment override | Owner-only | Never | Never |
| Configure workflow | Owner-only | Never | Never |

Authorization must be enforced at use case/repository boundary and revalidated inside the write transaction. Inactive users are always denied. Explicit A3 override can narrow or extend ordinary employee preset permissions, but it cannot override hard OWNER-only guards for payment override, workflow configuration, or QC finding acceptance. Handover cancellation is default-deny and may only be individually granted if the owner enables it. UI visibility is not an authorization control.

## 10. Offline, atomicity, idempotency

1. Production operations are persisted locally and must not require internet to save ordinary production history.
2. Every multi-table operation is atomic; any failed step rolls back the whole operation.
3. Stage status + event, incident status + event, QC + findings + rework, and handover + order-status update must be transactionally consistent.
4. Retriable create commands use persisted idempotency keys per DEC-146; same key/hash returns the original result and same key/different hash conflicts. Stage/incident lifecycle event retries use conditional state transitions; active assignment has a unique key.
5. Aggregate handover checks must be serialized in a write-locked transaction.
6. Database constraints are authoritative; UI validation is supplemental.
7. Force-close during a transaction must leave either the pre-transaction state or the fully committed state, never partial records.
8. Future sync must not silently rewrite committed local history.

## 11. Screen contract

| Screen | Minimum responsibility |
|---|---|
| SCR-026 Production Queue | Queue, stage/status filters, priority, assignee |
| SCR-027 Production Detail | Item, workflow snapshot, stages, tasks, event history |
| SCR-028 Quality Control | QC result, findings, attempt history/recheck |
| SCR-029 Rework/Incident | Incident report/investigation, task, rework, history |
| SCR-030 Packing/Ready | Required-stage/QC/rework/incident gates and ready confirmation |
| SCR-031 Handover | Recipient, item quantities, payment gate/Owner override, full/partial handling |

UI never becomes the source of truth for state transitions. Every action invokes domain validation and persistence transaction.

## 12. Error behavior

| Condition | Required behavior |
|---|---|
| No valid active workflow | Reject order creation; rollback order and snapshots |
| Required stage incomplete | Reject ready/packing transition |
| Unresolved QC failure | Reject ready transition |
| Active rework | Reject ready transition |
| User lacks permission/inactive | Reject action |
| Task scope/target mismatch | Reject write |
| Handover exceeds remaining quantity | Roll back entire handover transaction |
| Partial is disabled but quantity is partial | Reject handover |
| Payment state unknown/not eligible | Reject unless valid Owner override |
| Full-handover fact processed repeatedly | Durable C source remains stable; future E consumer deduplicates by business/order |
| Event insert fails | Roll back associated status mutation |
| Force close | No partial transaction state |

## 13. M4 acceptance criteria

- Medium is default with the DEC-092 stage order. Owner stage toggles affect new orders only. Only Medium is selectable in M4; Simple/Detailed are deferred under DEC-153.
- Existing order snapshots remain unchanged after workflow edits.
- Every included pre-handover stage is required and cannot be skipped. HANDED_OVER is system-managed and excluded from readiness.
- Every stage transition has a matching immutable event.
- Task scope and tenant-aware target relationships are enforced. Task/QC/handover/incident/rework create commands are idempotent per DEC-146.
- QC is per item, attempts are sequential, and prior results/findings remain.
- QC FAIL has traceable disposition/rework.
- Incident lifecycle is event-backed and auditable.
- Rework references its QC/incident source and remains on the original order.
- Packing rejects incomplete required stages, unresolved QC, active rework, and blocking incidents.
- Handover validates readiness and remaining quantity using the correct unit.
- Partial handover is rejected when disabled.
- Payment override is Owner-only, reasoned, and audited.
- Full handover updates B10 and persists a durable fact for E; partial handover is ineligible for points. Actual grant awaits approved/implemented E loyalty slice.
- C never directly mutates D/E ledgers.
- Multi-table failures roll back atomically; retries are idempotent.

## 14. Cross-document closure required

Before DOC-048 can be marked FINAL:
1. Complete field-by-field validation of every C column, nullability, enum, candidate key, FK and CHECK against DOC-049, DOC-029, DOC-036/DOC-037 and the actual Room v9 parent schema.
2. DEC-OPEN-16 is DEFERRED by DEC-147: customer/partner loyalty earning and redemption are outside the initial MVP; M4 preserves only the durable full-handover source fact for future Domain E reconciliation.
3. DEC-OPEN-17 is DEFERRED by DEC-148: credit-to-perfume exchange point earning is outside the initial MVP; its economic and anti-double-counting rules must be decided before the later Domain E loyalty milestone.
4. DEC-OPEN-18 is CLOSED at specification level by DEC-149. Domain D runtime enforcement, DDL and test evidence remain TECH-VERIFY work; Domain C only consumes B10.payment_status.
5. DEC-OPEN-19 remains OPEN for Simple/Detailed preset composition. M4 may implement only the fully specified Medium preset and Owner pre-order stage toggles.
6. DEC-OPEN-20 remains OPEN for orders created before M4 activation; no historical workflow snapshot may be invented.
7. DEC-151 requires reasoned, idempotent, A6-audited handover cancellation in the same transaction as C11/C12/C3/C4/B10 changes.

**Closed in this revision:** (1) Domain B B10 order_status mapping is reconciled against DATA_DICTIONARY_FINAL.md: READY_FOR_HANDOVER, PARTIALLY_HANDED_OVER, HANDED_OVER; payment_status UNPAID/PARTIAL/PAID. (2) Domain A role/permission contract is reconciled: persisted roles remain OWNER/EMPLOYEE; Cashier/Production are employee permission presets; OWNER-only guards cannot be delegated. (3) Domain D payment gate is reconciled: C reads B10.payment_status, whose source is confirmed D3 plus valid D4 allocations; C11 Owner override is operational only and never mutates D ledger. (4) Domain E ownership is reconciled: C persists durable full-handover fact; E alone owns point ledger writes. Point formula and E loyalty activation remain outside M4 and are deferred to the later Domain E milestone under DEC-147; credit-to-perfume exchange earning is deferred under DEC-148. B10 post-refund payment-status semantics are specification-resolved under DEC-149; physical enforcement remains TECH-VERIFY OPEN. Field-by-field physical verification remains open.

**No DDL, implementation, migration, or TECH-VERIFY PASS is implied by this business specification.**


## 15. Binding corrections from DOC-037

The following details override any earlier ambiguous wording in this document:

- C15 has exactly one source: `incident_id` XOR `source_quality_check_id`. Both-null and both-non-null are rejected.
- For KG, handover quantity is `actual_weight_grams` in integer grams; for PCS/PAIR/ITEM it is integer `quantity`. C12 stores the corresponding measure, not a converted decimal.
- C12 detail rows may reference only a C11 header whose `handover_status='COMPLETED'`.
- A not-PAID order requires the explicit Owner override contract; a Cashier or Production role cannot override.
- Candidate keys and composite-FK requirements from DEC-107/DOC-036 and DOC-037 are normative even where older residual text in DOC-029 still labels them recommended.
- The M4 migration starts from actual Room v9 and targets v10, as verified by the current Verification Matrix; do not use the stale v8 baseline in the older M3 migration document.


### Cross-domain reconciliation — Domain B (14 December 2026)

B10 status mapping has been checked against `DATA_DICTIONARY_FINAL.md`: use `READY_FOR_HANDOVER` when ready but not fully handed over; `PARTIALLY_HANDED_OVER` only when DEC-093 enables partial and some eligible quantity remains; `HANDED_OVER` only when all ordered item quantities are handed over. Payment status is independent (`UNPAID`, `PARTIAL`, `PAID`). DOC-037's unpaid override applies to both UNPAID and PARTIAL and remains active-OWNER-only with a non-empty reason.


### Cross-domain closure — Domain A/D/E (14 December 2026)

- A2 role enum is not changed. Permission codes are defined in Domain A §8 and enforced server-side at use-case/transaction boundaries.
- Domain C handover gate uses current B10.payment_status only. D3 PENDING is not paid; D4 confirmed allocation, net of PAID refunds and excluding D3 REVERSED, drives B10 status under DEC-149. Owner override only records an operational exception in C11/A6 and does not settle money.
- Full handover fact is durable in C11/C12 and B10. E6/E7/E16/E17 grant is owned by E and idempotent per business/order, not per C11 header. M4 does not add E tables. If E tables are absent, future E activation must reconcile historic full handovers; this loyalty capability is deferred beyond the initial MVP under DEC-147.
- Domain E point calculation, eligibility and activation are deferred beyond the initial MVP by DEC-147/148. This is a resolved release-scope decision, not an unresolved M4 product decision. M4 must not issue point grants; it preserves the full-handover source fact for future Domain E reconciliation.


## 16. System-managed handover stage — DEC-150

HANDED_OVER is part of the Medium workflow snapshot but is not a precondition for readiness. It is a post-handover projection of C11/C12 aggregate quantity:

- On the first committed handover for an item, transition PENDING→IN_PROGRESS and append C4 STARTED.
- When active completed handover quantity reaches the item's ordered quantity (grams for KG, integer count for non-KG), transition IN_PROGRESS→COMPLETED and append C4 COMPLETED.
- If the first handover already covers the full item, both transitions/events occur in the same transaction.
- Partial handover leaves the stage IN_PROGRESS; it does not mark the item fully handed over.
- If cancellation of a completed handover causes active quantity to fall below the full ordered quantity, transition COMPLETED→IN_PROGRESS and append C4 REOPENED with reason. If remaining active handovers still cover the full quantity, keep COMPLETED.
- C11/C12 remain the quantity source of truth. Update C11/C12, C3/C4, and B10 status atomically. Never infer handover completion from a UI flag or stage alone.

The canonical Medium stage codes are recorded in DEC-150 and DOC-049. Simple/Detailed are explicitly deferred by DEC-153. Legacy-order compatibility is governed by DEC-154: migration is rejected atomically while any nonterminal order remains; no historical workflow snapshot is invented.


## 17. M4 scope closure — DEC-153/154

M4 provides Medium only. Simple and Detailed are deferred and must not appear in the M4 workflow selector, seed data, or onboarding UI. Owner toggles apply only to available pre-handover Medium stages and only to orders created after the setting is saved.

For upgrade compatibility, the v9→v10 migration must inspect B10 before creating v10 objects. If any order has status other than HANDED_OVER or CANCELLED, abort the migration transaction with a clear upgrade-blocked error. The database must remain fully usable at v9 by the previous app version. The owner must finish/cancel active orders, create and verify a backup, then retry the upgrade. Do not generate C3/C4 history for pre-M4 orders or rewrite their B10 lifecycle. See DEC-154 and DOC-051/DOC-052.
