# M3 — Data Dictionary: Orders

**Status:** IMPLEMENTED CROSSWALK for the M3 order slice. Automated implementation/schema verification passed on CI #489 for commit `e0c3cd44d297fabc234befcabfb044b82cae3585`; physical-device acceptance remains PENDING (M3-B8). Canonical definitions remain in Data Dictionary Final; this file does not redefine or replace them.

## 1. Canonical tables

| Domain ID | Table | Database | Canonical definition |
|---|---|---|---|
| B10 | orders | LOCAL | Data Dictionary Final §B10; DOC-045 §4 |
| B11 | order_items | LOCAL | Data Dictionary Final §B11; DOC-045 §4 |
| B12 | order_adjustments | LOCAL | Data Dictionary Final §B12; DOC-045 §4 |
| B13 | order_revisions | LOCAL | Data Dictionary Final §B13; DOC-045 §4 |
| G3 | document_number_sequences | LOCAL | Domain G Physical Specification §G3; M1-08 contract |
| H2 | license_cache | LOCAL | Domain H Physical Specification §H-L02; DEC-132; Data Dictionary Final |
| E11–E15 | Partner credit slice | LOCAL | Domain E Physical Specification §§4, 6; DEC-140–145; M3 Physical Database Specification |

## 2. M3 semantic crosswalk

### H2 license_cache (read/verify prerequisite; no order-time mutation)
- Must be ACTIVE and signature-valid with ECDSA P-256/SHA-256 using pinned signing_key_id.
- Verify business_id, license_version and canonical signed claims; reject rollback/unknown key.
- Entitlement snapshot schema v1 requires order_create.enabled=true and order_create.mode=UNLIMITED or PARTNER_CREDIT.
- Offline expiry is the earlier of valid_until (when present) and last_validated_at + 30 days. Missing last_validated_at or expired window blocks new orders only; data/backup/export remain accessible.
- H24/H17 are server authority; H2 is a local cache and has no cross-database FK.


### B10 orders
- `id`: UUIDv4 technical identity; not the display number.
- `order_number`: immutable G3 number, unique within business.
- `idempotency_key`: stable per submission/retry; never regenerate on network/process retry.
- `payload_hash`: SHA-256 of canonical request data; same key/hash deduplicates, same key/different hash conflicts.
- `order_status`: starts RECEIVED. Production state transitions are M4.
- `payment_status`: starts UNPAID. M5 owns payment status updates.
- `subtotal`, `discount_total`, `additional_fee_total`, `grand_total`: INTEGER Rupiah; exact reconciliation is mandatory.
- `customer_id`, `created_by_user_id`: tenant-aware FK; customer must be active for a new order.

### B11 order_items
- `quantity`: KG line is exactly 1 weighed batch; PCS/PAIR/ITEM is positive integer count.
- `actual_weight_grams`: required positive integer for KG at M3 create; NULL for non-KG.
- `billable_weight_grams`: positive integer calculated from snapshotted minimum/rounding policy for KG; NULL for non-KG.
- `unit_price`: effective price snapshot in Rupiah per kg (KG) or per count unit (PCS/PAIR/ITEM); FIXED uses flat line amount.
- `base_price_snapshot`, `pricing_formula_snapshot`: immutable JSON snapshot with schema_version, source service/variant IDs, unit, effective price, pricing mode, minimum weight/fee, rounding mode/increment, fee bases and formula version.
- `line_subtotal`: base service amount before B12 adjustments.
- `line_discount` and `line_additional_fee`: sums of item-level B12 DEDUCT and ADD amounts respectively.
- `line_total`: line_subtotal − line_discount + line_additional_fee.

### B12 order_adjustments
- `order_item_id=NULL`: order-level adjustment; otherwise must refer to an item in the same order via composite FK.
- `calculation_value`: Rupiah for FIXED; basis points for PERCENTAGE.
- `calculation_base_amount_snapshot`: exact eligible base used for percentage.
- `calculated_amount`: final whole-Rupiah amount after half-up rounding.
- DISCOUNT always DEDUCT; ADDITIONAL_FEE always ADD; PRICE_CORRECTION must specify ADD/DEDUCT and nonempty reason.
- Fee template ID and code/name/type/value/base snapshots preserve historical meaning after master changes.

### B13 order_revisions
- `revision_number`: starts at 1; increments atomically per order.
- `before_snapshot` / `after_snapshot`: canonical JSON object with schema_version.
- `id`: stable UUIDv4 reused for retry; duplicate ID with same content returns original revision, different content conflicts.
- Append-only; current B10/B11/B12 state is changed in the same transaction as revision + A6 audit.

### E11–E15 partner-credit slice (M3 only)

- E11 profile lifecycle is server-authorized; enforce one ACTIVE profile per business, immutable business_id/partner_code, and the DEC-141 transition/timestamp invariants.
- E12 is a local cache, not rule authority. Only validated CREDIT rules are usable in M3; rule versions are monotonic, effective windows for one central_rule_id cannot overlap, and exactly one effective rule must exist at order time (DEC-142).
- E13 grants are server-signed and immutable. Require grant_payload_json, grant_signature (Base64 DER ECDSA P-256/SHA-256), and grant_signing_key_id; verify RFC 8785 JCS claims and exact column binding. Identical grant retry is idempotent; same reference with different claims conflicts (DEC-143).
- E13 expires 12 calendar months after granted_at in UTC, clamping to the last day of the target month when needed. Eligible lots use FEFO: expires_at ASC, granted_at ASC, id ASC.
- E14 M3 supports only USE/OUT/credits=1 with one order, one lot, and one partner profile. Grant is represented by the signed E13 lot, not an E14 GRANT row (DEC-144).
- E15 must match E14, E13, and B10 on business, partner profile, lot, and order; credits_used=1. Every E14 USE must have exactly one E15 allocation before commit. Since SQLite has no general deferred assertion, the repository/use case performs a final cardinality check inside the same Room transaction; triggers validate pair consistency on E15 insertion (DEC-145).
- Credit debit, E14/E15 writes, B10–B12 order rows, G3 sequence allocation, and A6 audit are one atomic transaction. No network operation occurs inside it.

## 3. Snapshot requirements

At order creation snapshot at least:
- service ID, service code/name, unit, pricing mode and base price;
- variant ID/code/name and price effect;
- actual and billable weight or quantity;
- effective unit price, minimum weight/fee, rounding mode/increment;
- additional fee IDs and all calculation fields/bases;
- discount/price override input, reason, actor and approval when applicable;
- calculation contract version and deterministic canonical serialization.

Changing B6–B9 master data later must not change any saved order or its displayed historical total.

## 4. Data validation summary

Reject: empty order, inactive/cross-business customer/service/variant, invalid unit/variant pairing, KG without valid weight, non-KG with weight fields, zero/negative quantity, negative price/fee/discount, discount exceeding eligible base, inconsistent adjustment direction, missing reason/approval, overflow, malformed snapshots, duplicate/conflicting idempotency key, and inconsistent totals.

## 5. Authority

This file is a crosswalk for M3 only. If a field-level definition differs, resolve the canonical Data Dictionary and DOC-045 first; do not silently edit the schema from this summary.


## 6. Implementation status note — 14 December 2026

This crosswalk describes the implemented M3 order slice in Room v9. The implementation and automated CI evidence are recorded at [GitHub Actions run #489](https://github.com/nizamkhadijah-ind/Laundry-management-android/actions/runs/49207097788). This does not prove target-device acceptance; M3-B8 remains PENDING until the physical test is completed and recorded.
