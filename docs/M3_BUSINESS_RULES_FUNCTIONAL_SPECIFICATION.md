# M3 — Business Rules & Functional Specification

**Status:** READY FOR IMPLEMENTATION after prerequisite schema gates M1-08/G3 and M3 credit slice (E11–E15) pass.  
**Normative sources:** BUSINESS_RULES.md §§2–4, 9; PRODUCT_SPECIFICATION.md; IMPLEMENTATION_ROADMAP.md; DOC-045; DEC-093, DEC-098–101, DEC-127–130; M1-08 G3 contract.

## 1. Scope

M3 delivers order intake and deterministic order totals. It includes:
- Create one order with one or more service lines.
- KG and count-based services (PCS/PAIR/ITEM).
- Actual and billable weight kept separately.
- Service/variant/fee/discount snapshots.
- Unique G3 order number.
- Create idempotency and duplicate prevention.
- Audited order revision/correction and cancellation.
- Conditional partner credit consumption, exactly one credit per successful order where partner-credit mode applies.

Explicitly excluded: production stages, QC, incident workflows, handover, payment collection/allocation, refunds, receipt template/rendering, supplier/inventory, customer loyalty earning (earned after full handover), server sync implementation, multi-device and multi-branch.

## 2. Actors and authorization

- OWNER may create and revise orders.
- CASHIER/EMPLOYEE permissions follow the existing permission matrix; deny by default if the required order-create or order-discount permission is absent.
- The UI is not the security boundary. Validate tenant, active user/session, customer, service, variant, adjustment permission and approval in the use case/repository transaction.
- Manual price override, discount, and price correction require a reason; owner approval is required when the configured permission/threshold demands it.
- Every committed create/revision/cancel writes actor, UTC timestamp, reason where applicable, and A6 audit atomically.

## 3. Order creation contract

1. Customer must be an active B1 customer in the same business. Walk-in customers remain B1 records; membership and phone are not prerequisites.
2. At least one order item is required.
3. Only active service/category/variant/fee master data can be selected for a new order.
4. A line snapshots service code/name/unit, variant identity/name, effective unit price, pricing formula, minimum/rounding policy, fee definition, and applicable values. Later master changes never recalculate historical orders.
5. A committed order receives one UUIDv4 and one G3 display number. The display number is immutable.
6. Initial `order_status=RECEIVED`, `payment_status=UNPAID`. M3 does not accept payment or set PAID; M5 owns payment transitions.
7. Header, items, adjustments, G3 allocation, conditional credit debit and allocation, and audit event commit or rollback together.
8. No network request is awaited inside the transaction.

## 4. Quantity and weight

- KG line: `quantity=1` (one weighed service batch/line); `actual_weight_grams` is required and >0 at M3 order creation; `billable_weight_grams` is calculated and >0. If multiple separate weighed batches are needed, create separate lines. This removes ambiguity between generic quantity and gram fields.
- PCS/PAIR/ITEM: `quantity` is a positive integer count; both weight fields must be NULL.
- UI may display kilograms with Indonesian decimal comma (e.g. 2,5 kg). Parse exact decimal text to integer grams. Accept up to three fractional kg digits (1 gram precision); reject more than three digits instead of silently rounding.
- Do not use Float/Double for input conversion or calculation.
- Actual weight is never changed by billing minimum/rounding. The actual and billable values remain distinct.

## 5. Pricing and adjustment

- PER_WEIGHT is valid only for KG; PER_UNIT is valid for PCS/PAIR/ITEM; FIXED is a flat per-line amount and requires quantity=1.
- KG base line = half-up(billable_weight_grams × unit_price_per_kg / 1000).
- PER_UNIT line = quantity × effective_unit_price.
- FIXED line = effective fixed amount once.
- Variant FIXED_PRICE replaces the service base price. PRICE_ADJUSTMENT adds a nonnegative fixed amount or a percentage basis-point adjustment to base price. Snapshot the resulting effective price and formula.
- Service item fee: FIXED applies once; PER_UNIT multiplies the unit quantity (for KG, billable grams / 1000); PERCENTAGE uses the DOC-045 service-item basis. Order-scope fee uses aggregate line subtotal after item discounts and before order-level adjustments.
- All percentage calculations use integer basis points: amount × bps / 10,000, rounded half-up to whole Rupiah. Fee percentages have no global 100% cap (DEC-099).
- Item/order DISCOUNT always deducts; ADDITIONAL_FEE always adds; PRICE_CORRECTION requires explicit ADD/DEDUCT and reason.
- A discount may not exceed its eligible base. Final totals must not be negative. Negative unit price, quantity, fee, discount amount, or adjustment input is rejected.
- Apply adjustments in a deterministic order and persist each calculated amount and calculation-base snapshot.

## 6. Totals invariant

- B10.subtotal = sum(B11.line_subtotal).
- B10.discount_total = sum(item-level line discounts) + order-level deductions.
- B10.additional_fee_total = sum(item-level line additional fees) + order-level additions.
- B10.grand_total = subtotal − discount_total + additional_fee_total.
- B11.line_total = line_subtotal − line_discount + line_additional_fee.
- PRICE_CORRECTION DEDUCT contributes to discount_total; ADD contributes to additional_fee_total.
- Persisted amounts must reconcile exactly to B11/B12 rows. Use checked 64-bit integer arithmetic; overflow is a validation failure, not wraparound.

## 7. Idempotency and revisions

- Creation idempotency key is generated once per user submission and retained across retry. Same key+same canonical payload SHA-256 returns the original order; same key+different hash is conflict.
- Canonical payload includes business/customer, ordered line identities and inputs, explicit price overrides, adjustment inputs/reasons, and relevant snapshot version identifiers. Normalize JSON deterministically; exclude volatile UI state and generated UUID/order number/timestamps.
- Revision B13 is append-only. A revision request supplies a stable UUIDv4 revision ID reused on retry (DEC-131); same ID+same before/after/reason/actor/approval returns the existing revision; same ID with different content conflicts. Check ID before allocating revision_number. Revision number is allocated atomically as max+1 under the order transaction.
- Every edit/correction writes before/after canonical snapshots, reason, actor, UTC time, optional approver, updated current order/items/adjustments and A6 audit in one transaction.
- Cancellation is a revision; do not delete B10/B11/B12 or reuse order number. Payment/credit reversal belongs to its own approved ledger process; M3 does not invent financial postings.

## 8. Partner credit gate

Business rules require exactly one partner credit per successfully saved order for active perfume-partner mode (FEFO, 12-month lot expiry, DEC-065). Unlimited-subscription mode does not consume partner credit.

- Resolve mode from the current authorized license/partner state. Unknown, stale, or contradictory mode fails closed.
- In partner mode, require an ACTIVE E11 profile and a valid current E12 CREDIT rule cache; consume exactly one credit FEFO from eligible E13 lots, create one E14 USE ledger row and one E15 allocation, and update lot remaining in the same transaction as B10/B11/B12/G3/A6.
- E14/E15 unique order references prevent double debit. Same idempotency retry returns the original order and does not debit again.
- No eligible credit or expired-only lots blocks new order creation. Existing data, backup/export and non-order functions remain accessible.
- Offline operation may consume already-synced, unexpired local lots and current cached rule. Do not call server inside the SQLite transaction. If E12 cache is missing, has no successful sync timestamp, is outside its effective interval, or a newer revocation is already known, fail closed and show a recoverable sync message. No arbitrary cache TTL is imposed by M3; offline cannot detect a remote revocation that has not yet synchronized. Apply it after reconnect. Entitlement mode must come from the existing authorized license/partner state; unresolved mode fails closed.
- Credit restoration/reversal requires the separately authorized central approval and append-only E14 reversal/adjustment; never edit balances directly.

## 9. Failure behavior

- Validation errors: no writes and field-specific message.
- Idempotency conflict: no writes; require a new intentional submission after user review.
- Insufficient/expired credit: no order and no G3 increment.
- DB constraint/transaction failure: rollback all order, sequence, credit and audit writes; retain form draft for retry with the same idempotency key and payload.
- App process death: after reopen, query by idempotency key; show committed result or allow same-key retry.
- Offline: local order remains available when local prerequisites (customer/catalog/sequence/credit cache) are valid; no remote dependency inside transaction.

## 10. Acceptance exit criteria

M3 may enter implementation only after M2 device acceptance, M1-08/G3 migration/runtime acceptance, and E11–E15 credit-slice migration/schema acceptance. M3 may be marked functionally complete only after all M3 tests and physical-device scenarios pass.
