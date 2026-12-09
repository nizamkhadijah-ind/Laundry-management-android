# Arsip fragmen SQL literal — blok 26–50

Sumber: 36 percakapan Laundry pada ekspor pengguna. Urutan kronologis. Arsip ini bukan DDL siap migrasi.

## Blok 26 — Rancang Aplikasi Laundry (26)
- Sumber: assistant; 2026-12-07 22:38 UTC.
```sql
CREATE UNIQUE INDEX uq_active_subscription_per_business
ON business_subscriptions(business_id)
WHERE subscription_status = 'ACTIVE';
```

## Blok 27 — Rancang Aplikasi Laundry (26)
- Sumber: assistant; 2026-12-07 22:39 UTC.
```sql
CREATE TABLE customers (
    id TEXT NOT NULL PRIMARY KEY,
    business_id TEXT NOT NULL,
    customer_number TEXT NOT NULL,
    customer_name TEXT NOT NULL,
    phone_number TEXT,
    address TEXT,
    notes TEXT,
    customer_status TEXT NOT NULL DEFAULT 'ACTIVE',
    created_at INTEGER NOT NULL,
    created_by TEXT,
    updated_at INTEGER NOT NULL,
    updated_by TEXT,
    UNIQUE (business_id, id),
    UNIQUE (business_id, customer_number),
    CHECK (customer_status IN ('ACTIVE', 'ARCHIVED')),
    FOREIGN KEY (business_id) REFERENCES businesses(id) ON DELETE RESTRICT
);
CREATE INDEX idx_customers_business_name ON customers(business_id, customer_name);
CREATE INDEX idx_customers_business_phone ON customers(business_id, phone_number);
```

## Blok 28 — Rancang Aplikasi Laundry (26)
- Sumber: assistant; 2026-12-07 22:39 UTC.
```sql
CREATE INDEX idx_customer_followups_due
ON customer_follow_ups(business_id, follow_up_status, scheduled_at);
```

## Blok 29 — Rancang Aplikasi Laundry (26)
- Sumber: assistant; 2026-12-07 22:39 UTC.
```sql
CREATE TABLE services (
    id TEXT NOT NULL PRIMARY KEY,
    business_id TEXT NOT NULL,
    category_id TEXT,
    service_code TEXT,
    service_name TEXT NOT NULL,
    unit_type TEXT NOT NULL,
    base_price INTEGER NOT NULL,
    estimated_duration_minutes INTEGER,
    service_instructions TEXT,
    service_status TEXT NOT NULL DEFAULT 'ACTIVE',
    created_at INTEGER NOT NULL,
    updated_at INTEGER NOT NULL,
    UNIQUE (business_id, id),
    CHECK (base_price >= 0),
    CHECK (unit_type IN ('KG', 'PCS', 'UNIT')),
    CHECK (service_status IN ('ACTIVE', 'ARCHIVED')),
    CHECK (estimated_duration_minutes IS NULL OR estimated_duration_minutes > 0),
    FOREIGN KEY (business_id, category_id)
        REFERENCES service_categories(business_id, id)
        ON DELETE RESTRICT
);
CREATE UNIQUE INDEX uq_services_business_code
ON services(business_id, service_code)
WHERE service_code IS NOT NULL;
CREATE INDEX idx_services_business_status
ON services(business_id, service_status);
```

## Blok 30 — Rancang Aplikasi Laundry (26)
- Sumber: assistant; 2026-12-07 22:40 UTC.
```sql
CREATE TABLE orders (
    id TEXT NOT NULL PRIMARY KEY,
    business_id TEXT NOT NULL,
    customer_id TEXT NOT NULL,
    order_number TEXT NOT NULL,
    idempotency_key TEXT NOT NULL,
    order_status TEXT NOT NULL,
    payment_status TEXT NOT NULL,
    received_at INTEGER NOT NULL,
    estimated_finish_at INTEGER,
    completed_at INTEGER,
    handed_over_at INTEGER,
    subtotal INTEGER NOT NULL DEFAULT 0,
    discount_total INTEGER NOT NULL DEFAULT 0,
    additional_fee_total INTEGER NOT NULL DEFAULT 0,
    grand_total INTEGER NOT NULL DEFAULT 0,
    paid_total_snapshot INTEGER NOT NULL DEFAULT 0,
    customer_notes_snapshot TEXT,
    service_policy_snapshot TEXT,
    created_at INTEGER NOT NULL,
    created_by TEXT,
    updated_at INTEGER NOT NULL,
    updated_by TEXT,
    UNIQUE (business_id, id),
    UNIQUE (business_id, order_number),
    UNIQUE (business_id, idempotency_key),
    CHECK (subtotal >= 0),
    CHECK (discount_total >= 0),
    CHECK (additional_fee_total >= 0),
    CHECK (grand_total >= 0),
    CHECK (paid_total_snapshot >= 0),
    CHECK (order_status IN ('RECEIVED','PROCESSING','WAITING_QC','READY','PARTIALLY_HANDED_OVER','HANDED_OVER','CANCELLED')),
    CHECK (payment_status IN ('UNPAID','PARTIAL','PAID','REFUND_PENDING','REFUNDED')),
    CHECK (estimated_finish_at IS NULL OR estimated_finish_at >= received_at),
    FOREIGN KEY (business_id, customer_id)
        REFERENCES customers(business_id, id) ON DELETE RESTRICT
);
CREATE INDEX idx_orders_business_created ON orders(business_id, created_at);
CREATE INDEX idx_orders_business_status ON orders(business_id, order_status, created_at);
CREATE INDEX idx_orders_business_customer ON orders(business_id, customer_id, created_at);
CREATE INDEX idx_orders_business_estimated_finish ON orders(business_id, order_status, estimated_finish_at);
```

## Blok 31 — Rancang Aplikasi Laundry (26)
- Sumber: assistant; 2026-12-07 22:40 UTC.
```sql
CREATE TABLE order_items (
    id TEXT NOT NULL PRIMARY KEY,
    business_id TEXT NOT NULL,
    order_id TEXT NOT NULL,
    service_id TEXT NOT NULL,
    service_variant_id TEXT,
    item_name_snapshot TEXT NOT NULL,
    unit_type_snapshot TEXT NOT NULL,
    quantity INTEGER NOT NULL,
    actual_weight_grams INTEGER,
    billable_weight_grams INTEGER,
    unit_price INTEGER NOT NULL,
    line_subtotal INTEGER NOT NULL,
    line_discount_total INTEGER NOT NULL DEFAULT 0,
    line_additional_fee_total INTEGER NOT NULL DEFAULT 0,
    line_total INTEGER NOT NULL,
    pricing_snapshot TEXT NOT NULL,
    item_instructions TEXT,
    item_status TEXT NOT NULL,
    created_at INTEGER NOT NULL,
    UNIQUE (business_id, id),
    CHECK (quantity > 0),
    CHECK (unit_price >= 0),
    CHECK (line_subtotal >= 0),
    CHECK (line_discount_total >= 0),
    CHECK (line_additional_fee_total >= 0),
    CHECK (line_total >= 0),
    CHECK (actual_weight_grams IS NULL OR actual_weight_grams > 0),
    CHECK (billable_weight_grams IS NULL OR billable_weight_grams > 0),
    CHECK (unit_type_snapshot IN ('KG', 'PCS', 'UNIT')),
    FOREIGN KEY (business_id, order_id) REFERENCES orders(business_id, id) ON DELETE RESTRICT,
    FOREIGN KEY (business_id, service_id) REFERENCES services(business_id, id) ON DELETE RESTRICT
);
CREATE INDEX idx_order_items_order ON order_items(business_id, order_id);
```

## Blok 32 — Rancang Aplikasi Laundry (26)
- Sumber: assistant; 2026-12-07 22:40 UTC.
```sql
UNIQUE (order_id, revision_number)
```

## Blok 33 — Rancang Aplikasi Laundry (26)
- Sumber: assistant; 2026-12-07 22:43 UTC.
```sql
CREATE TABLE financial_accounts (
    id TEXT NOT NULL PRIMARY KEY,
    business_id TEXT NOT NULL,
    account_code TEXT NOT NULL,
    account_name TEXT NOT NULL,
    account_type TEXT NOT NULL,
    opening_balance INTEGER NOT NULL DEFAULT 0,
    opening_balance_at INTEGER NOT NULL,
    account_status TEXT NOT NULL DEFAULT 'ACTIVE',
    created_at INTEGER NOT NULL,
    created_by TEXT,
    UNIQUE (business_id, id),
    UNIQUE (business_id, account_code),
    CHECK (account_type IN ('CASH', 'BANK', 'EWALLET', 'OTHER')),
    CHECK (account_status IN ('ACTIVE', 'ARCHIVED')),
    FOREIGN KEY (business_id) REFERENCES businesses(id) ON DELETE RESTRICT
);
```

## Blok 34 — Rancang Aplikasi Laundry (26)
- Sumber: assistant; 2026-12-07 22:43 UTC.
```sql
CREATE TABLE payments (
    id TEXT NOT NULL PRIMARY KEY,
    business_id TEXT NOT NULL,
    payment_number TEXT NOT NULL,
    idempotency_key TEXT NOT NULL,
    payment_method_id TEXT NOT NULL,
    financial_account_id TEXT NOT NULL,
    payer_customer_id TEXT,
    payer_name_snapshot TEXT,
    payment_amount INTEGER NOT NULL,
    received_amount INTEGER NOT NULL,
    change_amount INTEGER NOT NULL DEFAULT 0,
    payment_status TEXT NOT NULL,
    payment_reference TEXT,
    received_at INTEGER NOT NULL,
    confirmed_at INTEGER,
    created_at INTEGER NOT NULL,
    created_by TEXT,
    UNIQUE (business_id, id),
    UNIQUE (business_id, payment_number),
    UNIQUE (business_id, idempotency_key),
    CHECK (payment_amount > 0),
    CHECK (received_amount >= payment_amount),
    CHECK (change_amount >= 0),
    CHECK (received_amount - payment_amount = change_amount),
    CHECK (payment_status IN ('PENDING_CONFIRMATION','CONFIRMED','REJECTED','REVERSED')),
    FOREIGN KEY (business_id, financial_account_id)
        REFERENCES financial_accounts(business_id, id) ON DELETE RESTRICT
);
```

## Blok 35 — Rancang Aplikasi Laundry (26)
- Sumber: assistant; 2026-12-07 22:43 UTC.
```sql
CHECK (
    (payment_id IS NOT NULL) +
    (expense_payment_allocation_id IS NOT NULL) +
    (refund_id IS NOT NULL) +
    (supplier_payment_id IS NOT NULL) +
    (account_transfer_id IS NOT NULL) = 1
)
```

## Blok 36 — Rancang Aplikasi Laundry (26)
- Sumber: assistant; 2026-12-07 22:44 UTC.
```sql
CREATE UNIQUE INDEX uq_customer_point_lot_order
ON customer_point_lots(business_id, program_id, source_order_id)
WHERE source_order_id IS NOT NULL;
```

## Blok 37 — Rancang Aplikasi Laundry (26)
- Sumber: assistant; 2026-12-07 22:44 UTC.
```sql
CREATE UNIQUE INDEX uq_partner_credit_order_usage
ON partner_credit_transactions(business_id, source_order_id)
WHERE transaction_type = 'ORDER_USAGE' AND source_order_id IS NOT NULL;
```

## Blok 38 — Rancang Aplikasi Laundry (26)
- Sumber: assistant; 2026-12-07 22:44 UTC.
```sql
CREATE UNIQUE INDEX uq_partner_point_order
ON partner_point_lots(business_id, source_order_id)
WHERE source_order_id IS NOT NULL;
```

## Blok 39 — Rancang Aplikasi Laundry (26)
- Sumber: assistant; 2026-12-07 22:46 UTC.
```sql
CHECK (
    (CASE WHEN source_receipt_item_id IS NOT NULL THEN 1 ELSE 0 END) +
    (CASE WHEN source_usage_item_id IS NOT NULL THEN 1 ELSE 0 END) +
    (CASE WHEN source_stocktake_item_id IS NOT NULL THEN 1 ELSE 0 END) +
    (CASE WHEN source_adjustment_item_id IS NOT NULL THEN 1 ELSE 0 END) = 1
)
```

## Blok 40 — Rancang Aplikasi Laundry (27)
- Sumber: assistant; 2026-12-07 22:46 UTC. Fragmen berulang.
```sql
CHECK (
    (CASE WHEN source_receipt_item_id IS NOT NULL THEN 1 ELSE 0 END) +
    (CASE WHEN source_usage_item_id IS NOT NULL THEN 1 ELSE 0 END) +
    (CASE WHEN source_stocktake_item_id IS NOT NULL THEN 1 ELSE 0 END) +
    (CASE WHEN source_adjustment_item_id IS NOT NULL THEN 1 ELSE 0 END) = 1
)
```

## Blok 41 — Rancang Aplikasi Laundry (27)
- Sumber: assistant; 2026-12-07 22:51 UTC.
```sql
FOREIGN KEY (customer_id) REFERENCES customers(id)
```

## Blok 42 — Rancang Aplikasi Laundry (27)
- Sumber: assistant; 2026-12-07 22:51 UTC.
```sql
FOREIGN KEY (business_id, customer_id) REFERENCES customers(business_id, id)
```

## Blok 43 — Rancang Aplikasi Laundry (27)
- Sumber: assistant; 2026-12-07 22:51 UTC.
```sql
UNIQUE (business_id, id)
```

## Blok 44 — Rancang Aplikasi Laundry (27)
- Sumber: assistant; 2026-12-07 22:51 UTC.
```sql
CHECK (
    (CASE WHEN payment_id IS NOT NULL THEN 1 ELSE 0 END) +
    (CASE WHEN expense_payment_allocation_id IS NOT NULL THEN 1 ELSE 0 END) +
    (CASE WHEN refund_id IS NOT NULL THEN 1 ELSE 0 END) +
    (CASE WHEN supplier_payment_id IS NOT NULL THEN 1 ELSE 0 END) +
    (CASE WHEN account_transfer_id IS NOT NULL THEN 1 ELSE 0 END) = 1
)
```

## Blok 45 — Rancang Aplikasi Laundry (27)
- Sumber: assistant; 2026-12-07 22:57 UTC.
```sql
CHECK (
  (CASE WHEN payment_id IS NOT NULL THEN 1 ELSE 0 END) +
  (CASE WHEN expense_payment_allocation_id IS NOT NULL THEN 1 ELSE 0 END) +
  (CASE WHEN refund_id IS NOT NULL THEN 1 ELSE 0 END) +
  (CASE WHEN supplier_payment_id IS NOT NULL THEN 1 ELSE 0 END) +
  (CASE WHEN account_transfer_id IS NOT NULL THEN 1 ELSE 0 END) = 1
)
```

## Blok 46 — Rancang Aplikasi Laundry (27)
- Sumber: assistant; 2026-12-07 23:02 UTC.
```sql
CHECK (
    (CASE WHEN source_receipt_item_id IS NOT NULL THEN 1 ELSE 0 END) +
    (CASE WHEN source_usage_item_id IS NOT NULL THEN 1 ELSE 0 END) +
    (CASE WHEN source_stocktake_item_id IS NOT NULL THEN 1 ELSE 0 END) +
    (CASE WHEN source_adjustment_item_id IS NOT NULL THEN 1 ELSE 0 END) = 1
)
```

## Blok 47 — Rancang Aplikasi Laundry (28)
- Sumber: assistant; 2026-12-07 23:12 UTC.
```sql
UNIQUE (business_id, id);
FOREIGN KEY (business_id, customer_id) REFERENCES customers (business_id, id);
```

## Blok 48 — Rancang Aplikasi Laundry (28)
- Sumber: assistant; 2026-12-07 23:12 UTC.
```sql
CREATE INDEX idx_orders_business_status
ON orders (business_id, order_status);
```

## Blok 49 — Rancang Aplikasi Laundry (28)
- Sumber: assistant; 2026-12-07 23:12 UTC.
```sql
CREATE UNIQUE INDEX idx_active_binding_unique
ON device_license_bindings (business_id, device_id)
WHERE binding_status = 'ACTIVE';
```

## Blok 50 — Rancang Aplikasi Laundry (28)
- Sumber: assistant; 2026-12-07 23:12 UTC.
```sql
CHECK (amount >= 0)
```
