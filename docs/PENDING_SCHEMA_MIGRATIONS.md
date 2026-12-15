# Pending Database Schema Migrations

Status: Active backlog  
Current verified Room schema version at the time of recording: **7**  
Implementation status: **NOT IMPLEMENTED**  
Branch: `main`

## FIX-M2-CUS-001 — Customer Member Number Workflow

**Decision:** Do not implement this change in the current Room schema (v7). Do not assign it to schema version 8 in advance.

**Migration scheduling rule:** Include this change in the **latest/final schema migration batch that is actually scheduled when the next database schema change becomes necessary**. Determine the target version from the then-current Room schema version. If other schema changes are added before implementation, consolidate them into that same final migration batch where technically compatible.

### Agreed behavior

- Customer records may be created without a member number.
- Member-number assignment is performed through a separate form/workflow.
- Owner and employees may assign the next automatically generated number through that workflow.
- Only Owner may manually change an already assigned member number.
- Member numbers must be unique within each business.
- Number allocation must be concurrency-safe and persisted; do not rely on an unlocked `MAX(number) + 1` calculation.
- Existing assigned member numbers and customer/order relationships must be preserved.
- Every assignment and Owner manual change must be auditable.

### Expected schema work — confirm during implementation planning

- Change `customer_number` from mandatory to nullable, if still required by the agreed workflow.
- Add a persistent per-business counter/allocation structure if the existing schema does not already provide a safe equivalent.
- Preserve the unique business-scoped constraint for non-null member numbers.
- Define safe counter initialization from existing customer numbers and behavior after Owner manual edits.
- Add and verify the Room migration from the schema version immediately preceding implementation to the new target version.

### Explicit exclusions

- No schema change or migration is authorized by this backlog entry.
- Do not implement a partial workaround in v7.
- Do not create a speculative v8 migration solely for this item.
- Do not use destructive migration or delete/renumber existing customer data.
- Keep applicationId `com.sumberbarokah.zamira` and namespace `com.nizamkhadijah.laundrymanagement` unchanged.

### Required acceptance checks when scheduled

1. Existing database migration preserves all customers, member numbers, orders, and foreign-key relationships.
2. Customers can be created without a member number.
3. Concurrent assignment attempts cannot allocate duplicate numbers within one business.
4. Different businesses maintain independent numbering.
5. Employees can assign the next number but cannot manually edit an assigned number.
6. Owner can manually edit a number, with uniqueness validation and audit.
7. Counter state remains correct after manual edits, app restart, and migration.
8. Room migration tests cover every supported upgrade path from the then-current schema.

### Current disposition

**Deferred — NOT IMPLEMENTED — must remain open until implemented, tested, and physically verified.**

## Addendum urutan migration — DEC-155/156 (15 Desember 2026)

| Transition | Scope | Status |
|---|---|---|
| v9→v10 | Domain C M4: C1–C8 dan C11–C15 | Implemented; CI #701 success; physical migration acceptance pending |
| v10→v11 | C16 order_handover_cancellations | Implemented on Room v11; CI #710 success; physical migration acceptance pending |
| v11→v12 | Domain D | Planned; follows DEC-155 |
| v12→v13 | Domain G1/G2 | Planned; follows DEC-155 |

DEC-155 menggantikan alokasi nomor migration Domain D/G pada jadwal lama DEC-127 saja. Migration v1→v10 tidak boleh diubah. C16 telah aktif pada Room v11; schema export dan automated tests tersedia, CI #710 lulus. Upgrade database v10 nyata pada tablet tetap pending.
