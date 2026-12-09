# Arsip fragmen SQL literal — blok 51–76

Sumber: 36 percakapan Laundry pada ekspor pengguna. Urutan kronologis. Arsip ini bukan DDL siap migrasi.

## Blok 51 — Rancang Aplikasi Laundry (28)
- Sumber: assistant; 2026-12-07 23:12 UTC.
```sql
CHECK (quantity > 0)
```

## Blok 52 — Rancang Aplikasi Laundry (28)
- Sumber: assistant; 2026-12-07 23:12 UTC.
```sql
CHECK (is_enabled IN (0, 1))
```

## Blok 53 — Rancang Aplikasi Laundry (28)
- Sumber: assistant; 2026-12-07 23:12 UTC.
```sql
CHECK (
    (CASE WHEN payment_id IS NOT NULL THEN 1 ELSE 0 END) +
    (CASE WHEN refund_id IS NOT NULL THEN 1 ELSE 0 END) +
    (CASE WHEN supplier_payment_id IS NOT NULL THEN 1 ELSE 0 END)
    = 1
)
```

## Blok 54 — Rancang Aplikasi Laundry (28)
- Sumber: assistant; 2026-12-07 23:23 UTC.
```sql
UNIQUE (business_id, id)
```

## Blok 55 — Rancang Aplikasi Laundry (28)
- Sumber: assistant; 2026-12-07 23:23 UTC.
```sql
FOREIGN KEY (business_id, customer_id)
REFERENCES customers (business_id, id)
```

## Blok 56 — Rancang Aplikasi Laundry (28)
- Sumber: assistant; 2026-12-07 23:23 UTC.
```sql
CHECK (quantity_grams >= 0)
```

## Blok 57 — Rancang Aplikasi Laundry (28)
- Sumber: assistant; 2026-12-07 23:23 UTC.
```sql
CHECK (amount >= 0)
```

## Blok 58 — Rancang Aplikasi Laundry (28)
- Sumber: assistant; 2026-12-07 23:23 UTC.
```sql
CHECK (discount_amount >= 0)
```

## Blok 59 — Rancang Aplikasi Laundry (30)
- Sumber: assistant; 2026-12-08 00:19 UTC.
```sql
UNIQUE (business_id, id)
FOREIGN KEY (business_id, customer_id)
REFERENCES customers (business_id, id)
ON DELETE RESTRICT
```

## Blok 60 — Rancang Aplikasi Laundry (30)
- Sumber: assistant; 2026-12-08 00:19 UTC.
```sql
CREATE INDEX idx_orders_business_status_created
ON orders (business_id, status, created_at);
```

## Blok 61 — Rancang Aplikasi Laundry (31)
- Sumber: assistant; 2026-12-08 00:54 UTC.
```sql
UNIQUE (business_id, id)
```

## Blok 62 — Rancang Aplikasi Laundry (31)
- Sumber: assistant; 2026-12-08 00:54 UTC.
```sql
FOREIGN KEY (business_id, parent_id)
REFERENCES parent_table (business_id, id)
```

## Blok 63 — Rancang Aplikasi Laundry (31)
- Sumber: assistant; 2026-12-08 01:18 UTC.
```sql
CHECK (amount >= 0)
CHECK (weight_grams >= 0)
CHECK (percentage_bps BETWEEN 0 AND 10000)
```

## Blok 64 — Rancang Aplikasi Laundry (31)
- Sumber: assistant; 2026-12-08 01:18 UTC.
```sql
UNIQUE (business_id, program_id, source_order_id)
```

## Blok 65 — Rancang Aplikasi Laundry (31)
- Sumber: assistant; 2026-12-08 01:18 UTC.
```sql
UNIQUE (business_id, id)
```

## Blok 66 — Rancang Aplikasi Laundry (31)
- Sumber: assistant; 2026-12-08 01:18 UTC.
```sql
FOREIGN KEY (business_id, parent_id)
REFERENCES parent_table (business_id, id)
```

## Blok 67 — Rancang Aplikasi Laundry (31)
- Sumber: assistant; 2026-12-08 01:18 UTC.
```sql
CREATE INDEX idx_orders_business_status_date
ON orders (business_id, status, created_at);
```

## Blok 68 — Rancang Aplikasi Laundry (31)
- Sumber: assistant; 2026-12-08 01:18 UTC.
```sql
CREATE INDEX idx_payment_allocations_order
ON payment_order_allocations (business_id, order_id);
```

## Blok 69 — Rancang Aplikasi Laundry (31)
- Sumber: assistant; 2026-12-08 01:18 UTC.
```sql
CREATE INDEX idx_inventory_movements_item_date
ON inventory_movements (business_id, inventory_item_id, created_at);
```

## Blok 70 — Rancang Aplikasi Laundry (32)
- Sumber: assistant; 2026-12-08 01:18 UTC.
```sql
CHECK (amount >= 0)
CHECK (weight_grams >= 0)
CHECK (percentage_bps BETWEEN 0 AND 10000)
```

## Blok 71 — Rancang Aplikasi Laundry (32)
- Sumber: assistant; 2026-12-08 01:18 UTC.
```sql
UNIQUE (business_id, program_id, source_order_id)
```

## Blok 72 — Rancang Aplikasi Laundry (32)
- Sumber: assistant; 2026-12-08 01:18 UTC.
```sql
UNIQUE (business_id, id)
```

## Blok 73 — Rancang Aplikasi Laundry (32)
- Sumber: assistant; 2026-12-08 01:18 UTC.
```sql
FOREIGN KEY (business_id, parent_id)
REFERENCES parent_table (business_id, id)
```

## Blok 74 — Rancang Aplikasi Laundry (32)
- Sumber: assistant; 2026-12-08 01:18 UTC.
```sql
CREATE INDEX idx_orders_business_status_date
ON orders (business_id, status, created_at);
```

## Blok 75 — Rancang Aplikasi Laundry (32)
- Sumber: assistant; 2026-12-08 01:18 UTC.
```sql
CREATE INDEX idx_payment_allocations_order
ON payment_order_allocations (business_id, order_id);
```

## Blok 76 — Rancang Aplikasi Laundry (32)
- Sumber: assistant; 2026-12-08 01:18 UTC.
```sql
CREATE INDEX idx_inventory_movements_item_date
ON inventory_movements (business_id, inventory_item_id, created_at);
```
