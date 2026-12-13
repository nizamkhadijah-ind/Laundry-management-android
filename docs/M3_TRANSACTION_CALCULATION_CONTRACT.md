# M3 — Transaction Calculation Contract

**Status:** SPECIFICATION RESOLVED FOR IMPLEMENTATION.  
**Normative:** BUSINESS_RULES.md §§2–4; Data Dictionary Final B7–B12; DOC-045 §§4–6; DEC-098–101, DEC-099, DEC-130, DEC-143–145; M3 Business Rules & Functional Specification.

## 1. Numeric rules

- Money: signed 64-bit INTEGER Rupiah; persisted values must be nonnegative except explicitly signed ledger/reversal types outside M3.
- Weight: INTEGER grams.
- Count quantity: positive INTEGER.
- Percentage: INTEGER basis points (10,000 bps = 100%).
- No Float, Double, SQLite REAL, or binary floating-point in conversion/calculation.
- Every multiplication/addition is overflow-checked. Overflow rejects the entire transaction.
- Half-up rounding to whole Rupiah: quotient/remainder integer method; exact ties round away from zero (inputs are nonnegative).

## 2. Input conversion

KG UI input uses Indonesian decimal comma or dot as display/input convention, but parser normalizes one decimal separator and parses exact decimal digits. Accept 1–3 fractional kg digits. Convert:
`grams = whole_kg × 1000 + fractional_digits_scaled_to_3_places`.
Examples: 2,5 kg = 2500 g; 0,075 kg = 75 g; 2,500 kg = 2500 g. Reject more than three fractional digits, signs, grouping ambiguity, zero, negatives, NaN/Infinity, and values beyond supported INTEGER range. Never silently round input.
PCS/PAIR/ITEM accepts positive whole-number count only.

## 3. Billable weight

For KG:
1. actual_weight_grams is the measured weight and is immutable in ordinary create flow.
2. Apply variant/service minimum weight: `basis = max(actual_weight_grams, minimum_weight_grams)` when minimum exists.
3. Apply snapshotted rounding policy:
   - NONE: basis.
   - UP: ceil(basis / increment) × increment.
   - DOWN: floor(basis / increment) × increment; if result is zero, reject the configuration/order rather than store zero.
   - NEAREST: nearest increment; exact half increments round UP.
4. Require increment >0 for UP/DOWN/NEAREST and NULL for NONE. For DOWN, configuration must ensure the minimum/billable result cannot be zero.
5. Billable weight is stored separately; never overwrite actual weight.
6. Minimum fee, when configured, is a floor on the base service line amount, not a replacement for weight.

## 4. Effective unit price

- PER_WEIGHT only with KG; price unit is Rupiah/kg.
- PER_UNIT only with PCS/PAIR/ITEM; price unit is Rupiah per count.
- FIXED is a flat amount per line; quantity must equal 1.
- Variant FIXED_PRICE replaces base price.
- Variant PRICE_ADJUSTMENT adds a nonnegative fixed Rupiah amount or half-up percentage of base price using basis points.
- Manual override stores original master price, override price, actor, reason, permission/approval and timestamp in the snapshot/audit.

## 5. Base line calculation

- KG: `base = half_up(billable_weight_grams × effective_price_per_kg / 1000)`.
- PER_UNIT: `base = quantity × effective_price_per_unit`.
- FIXED: `base = effective_fixed_line_amount`.
- If minimum_fee exists: `line_subtotal = max(base, minimum_fee)`; otherwise line_subtotal=base.
- Each multiplication, division, and rounding is performed in checked 64-bit integer arithmetic. Do not round intermediate weights or unit prices.

## 6. Additional fees and discounts

- FIXED fee: configured Rupiah amount once per scope.
- PER_UNIT fee: configured amount × count quantity; for KG use billable_weight_grams / 1000 as exact rational and half-up to Rupiah.
- PERCENTAGE fee: half_up(eligible_base × bps / 10,000).
- Service-item fee basis follows DOC-045/DEC-099: line subtotal after variant pricing, before order-level adjustments. Order-scope percentage basis is aggregate line subtotal after item discounts and before order-level adjustments.
- Fee calculations do not compound. A fee cannot become the basis for another fee unless a later explicit decision changes DEC-099.
- Item/order discounts use FIXED or PERCENTAGE; percentage uses the recorded calculation_base_amount_snapshot. Discount result cannot exceed its eligible base.
- PRICE_CORRECTION uses explicit ADD/DEDUCT and reason; it is not silently folded into the base price.

## 7. Order total reconciliation

For each item:
`line_total = line_subtotal - line_discount + line_additional_fee`.

For order:
`subtotal = Σ line_subtotal`  
`discount_total = Σ item_discount + Σ order_level_deductions`  
`additional_fee_total = Σ item_fee + Σ order_level_additions`  
`grand_total = subtotal - discount_total + additional_fee_total`.

Price-correction DEDUCT contributes to discount_total; ADD contributes to additional_fee_total. Reject if any amount is negative, any discount exceeds its eligible base, or grand_total < 0. Reconcile B10/B11/B12 rows before commit.

## 8. Determinism and snapshots

- Calculation engine is a pure deterministic function over validated inputs and explicit master snapshots.
- Snapshot schema_version and calculation_contract_version are mandatory.
- Store all source values, derived bases, rounding policy, calculated line amounts, and final totals. Historical order display reads snapshots, not current catalog prices.
- Recalculation after a revision uses the original order's stored master snapshot unless the revision explicitly selects a new price and records reason/approval.
- Use the same canonical JSON normalization for payload hash and revision snapshots.

## 9. Golden calculation tests

| Case | Input | Expected |
|---|---|---|
| KG basic | 2,5 kg × Rp8.000/kg | Rp20.000 |
| KG fractional | 0,075 kg × Rp8.000/kg | Rp600 |
| KG min weight | 1.200 g, min 2.000 g, Rp8.000/kg | Rp16.000 |
| KG rounding UP | 2.120 g, increment 500 g, Rp8.000/kg | 2.500 g → Rp20.000 |
| KG rounding DOWN | 2.120 g, increment 500 g, Rp8.000/kg | 2.000 g → Rp16.000 |
| KG nearest tie | 2.250 g, increment 500 g, Rp8.000/kg | 2.500 g → Rp20.000 |
| PCS | 3 pcs × Rp5.000 | Rp15.000 |
| Fixed line | one line, fixed Rp12.500 | Rp12.500 |
| 12.5% fee | base Rp20.000, 1.250 bps | Rp2.500 |
| Half-up tie | base Rp1, 5.000 bps | Rp1 |
| Discount cap | base Rp10.000, discount Rp12.000 | reject |
| Overflow | multiplication exceeds Int64 | reject and rollback |

The examples are normative regression tests. Any implementation result differing from these values fails M3.
