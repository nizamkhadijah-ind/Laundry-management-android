# Domain B — Query Plan Audit (Tahap E)

**Status:** HOST QUERY-PLAN AUDIT PASS; ANDROID DEVICE VERIFICATION OPEN  
**Scope:** Domain B SQLite indexes and the four required query paths in DOC-046.  
**Source contract:** DOC-045, DOC-046, DOC-047.  
**Execution environment:** SQLite 3.46.0 in an isolated in-memory database. No production/user database was opened or modified.

## 1. Executive result

The existing DOC-047 indexes are sufficient for the four required access paths when SQL follows the canonical predicates and ordering below. No additional index is justified.

Two query-shape requirements:

1. Do not use a plain LIKE prefix predicate for normalized-name search with the current BINARY index. The tested plan used the index only for business_id, not as a range on normalized_name.
2. For customer order-history and order-status indexes, use created_at DESC, id ASC. A tie-break order of id DESC caused SQLite to create a temporary B-tree for the final ORDER BY term.

## 2. Canonical SQL and query-plan results

### E1 — Customer normalized-name prefix

Canonical query:

~~~sql
SELECT id, customer_number, name, normalized_name
FROM customers
WHERE business_id = :businessId
  AND normalized_name >= :prefix
  AND normalized_name < :prefixUpperBound
ORDER BY normalized_name ASC, id ASC
LIMIT :limit;
~~~

Required index: idx_b_customers_normalized_name (business_id, normalized_name, id).

SQLite 3.46.0 plan:

~~~text
SEARCH customers USING INDEX idx_b_customers_normalized_name
(business_id=? AND normalized_name>? AND normalized_name<?)
~~~

Negative control using normalized_name LIKE 'ali%':

~~~text
SEARCH customers USING INDEX idx_b_customers_normalized_name (business_id=?)
~~~

**Finding:** the LIKE form does not constrain the normalized-name range with this BINARY index. The canonical range form does.

Implementation requirement: compute prefixUpperBound in Kotlin using a tested Unicode-code-point successor routine consistent with the persisted normalization contract. Do not use SQL LIKE as a substitute. If no valid upper bound exists for an edge-case prefix, use a correctness-preserving fallback and test it. Test ASCII, Indonesian diacritics, NFKC-equivalent input, supplementary Unicode characters, and the maximum-code-point edge case. Keep normalization deterministic and identical between writes and searches.

### E2 — Customer order history

Canonical query:

~~~sql
SELECT id, order_number, order_status, payment_status, grand_total, created_at
FROM orders
WHERE business_id = :businessId
  AND customer_id = :customerId
ORDER BY created_at DESC, id ASC
LIMIT :limit;
~~~

Required index: idx_b_orders_customer_created (business_id, customer_id, created_at DESC, id).

SQLite 3.46.0 plan:

~~~text
SEARCH orders USING INDEX idx_b_orders_customer_created
(business_id=? AND customer_id=?)
~~~

No temporary ORDER BY B-tree was reported.

### E3 — Order list by status

Canonical query:

~~~sql
SELECT id, order_number, customer_id, order_status, payment_status, grand_total, created_at
FROM orders
WHERE business_id = :businessId
  AND order_status = :status
ORDER BY created_at DESC, id ASC
LIMIT :limit;
~~~

Required index: idx_b_orders_status_created (business_id, order_status, created_at DESC, id).

SQLite 3.46.0 plan:

~~~text
SEARCH orders USING INDEX idx_b_orders_status_created
(business_id=? AND order_status=?)
~~~

No temporary ORDER BY B-tree was reported.

### E4 — Child FK lookup for service

Canonical lookup used by parent-side FK enforcement and service reference checks:

~~~sql
SELECT id
FROM order_items
WHERE business_id = :businessId
  AND service_id = :serviceId;
~~~

Required index: idx_b_order_items_service (business_id, service_id, id).

SQLite 3.46.0 plan:

~~~text
SEARCH order_items USING COVERING INDEX idx_b_order_items_service
(business_id=? AND service_id=?)
~~~

The order-item parent lookup by (business_id, order_id) is already covered by the leftmost prefix of unique index ux_b_order_items_order_id_id (business_id, order_id, id); no duplicate order_id index is needed.

## 3. Negative-control ordering result

For E2 and E3, changing the tie-breaker to ORDER BY created_at DESC, id DESC produced:

~~~text
SEARCH ... USING INDEX ...
USE TEMP B-TREE FOR LAST TERM OF ORDER BY
~~~

Therefore DAO queries must use id ASC as the deterministic tie-breaker unless the index definition is deliberately changed based on measured evidence. This audit does not recommend changing the index.

## 4. Index decision

| Access path | Existing index | Result | Decision |
|---|---|---|---|
| Customer prefix | idx_b_customers_normalized_name | Uses business + normalized_name range with canonical SQL | KEEP |
| Customer order history | idx_b_orders_customer_created | Indexed search and ordering | KEEP |
| Order list by status | idx_b_orders_status_created | Indexed search and ordering | KEEP |
| Service child FK lookup | idx_b_order_items_service | Covering indexed lookup | KEEP |
| Order-item lookup by order | ux_b_order_items_order_id_id | Existing unique prefix covers lookup | NO NEW INDEX |

No new index is added. Avoiding redundant indexes reduces write amplification, database size, and migration cost.

## 5. Verification boundary and remaining acceptance

This run proves SQL/index behavior only for the isolated host SQLite 3.46.0 environment. It does **not** prove the same plans on the Android SQLite library shipped by the user's physical tablet (Android 10 / Lenovo Idea Tab TB336FU). The Domain B DAO implementation is not yet the source of the audited SQL, so the canonical SQL above must be matched against eventual DAO statements.

Before Android-target query-plan verification is closed:
- Run SELECT sqlite_version() on the physical tablet using the app's actual SQLite connection.
- Run EXPLAIN QUERY PLAN for E1–E4 on that same connection and record the complete plan rows.
- Confirm no full scan for the four indexed paths and no temporary ORDER BY B-tree for E2/E3.
- Confirm prefix-bound generation against the Unicode edge cases listed in E1.
- Record device Android version, SQLite version, app build/commit and test output.

Do not trigger GitHub Actions solely for this audit. No CI run is required to establish these host-side findings.

## 6. Final decision

**Logical index design: PASS.** Existing DOC-047 indexes are sufficient; no index addition or DDL migration is required.

**Query contract: PASS after adopting the canonical SQL above.** The LIKE and descending-ID variants are explicitly rejected.

**Android physical SQLite verification: OPEN.** Do not represent the host SQLite 3.46.0 result as a physical-device test or as proof of the Android SQLite query planner.
