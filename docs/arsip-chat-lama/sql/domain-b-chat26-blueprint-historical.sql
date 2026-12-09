-- HISTORICAL SOURCE ARCHIVE — NOT FINAL DDL / DO NOT RUN AS A COMPLETE MIGRATION
-- Source: ChatGPT export, conversation "Rancang Aplikasi Laundry (26)"
-- Date context: 7 Dec 2026
-- These are the four CREATE TABLE blocks recovered from the conversation.
-- They are preserved as written; inconsistencies and missing dependencies are documented in
-- ../AUDIT_DOMAIN_B_DAN_DDL.md.
-- The original conversation also contained isolated FK fragments, not full table definitions.

-- [1] CREATE TABLE customers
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

    CHECK (
        customer_status IN ('ACTIVE', 'ARCHIVED')
    ),

    FOREIGN KEY (business_id)
        REFERENCES businesses(id)
        ON DELETE RESTRICT
);

CREATE INDEX idx_customers_business_name
ON customers(business_id, customer_name);

CREATE INDEX idx_customers_business_phone
ON customers(business_id, phone_number);


-- [2] CREATE TABLE services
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

    CHECK (
        unit_type IN ('KG', 'PCS', 'UNIT')
    ),

    CHECK (
        service_status IN ('ACTIVE', 'ARCHIVED')
    ),

    CHECK (
        estimated_duration_minutes IS NULL
        OR estimated_duration_minutes > 0
    ),

    FOREIGN KEY (business_id, category_id)
        REFERENCES service_categories(business_id, id)
        ON DELETE RESTRICT
);

CREATE UNIQUE INDEX uq_services_business_code
ON services(business_id, service_code)
WHERE service_code IS NOT NULL;

CREATE INDEX idx_services_business_status
ON services(business_id, service_status);


-- [3] CREATE TABLE orders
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

    CHECK (
        order_status IN (
            'RECEIVED',
            'PROCESSING',
            'WAITING_QC',
            'READY',
            'PARTIALLY_HANDED_OVER',
            'HANDED_OVER',
            'CANCELLED'
        )
    ),

    CHECK (
        payment_status IN (
            'UNPAID',
            'PARTIAL',
            'PAID',
            'REFUND_PENDING',
            'REFUNDED'
        )
    ),

    CHECK (
        estimated_finish_at IS NULL
        OR estimated_finish_at >= received_at
    ),

    FOREIGN KEY (business_id, customer_id)
        REFERENCES customers(business_id, id)
        ON DELETE RESTRICT
);

CREATE INDEX idx_orders_business_created
ON orders(business_id, created_at);

CREATE INDEX idx_orders_business_status
ON orders(business_id, order_status, created_at);

CREATE INDEX idx_orders_business_customer
ON orders(business_id, customer_id, created_at);

CREATE INDEX idx_orders_business_estimated_finish
ON orders(business_id, order_status, estimated_finish_at);


-- [4] CREATE TABLE order_items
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

    CHECK (
        actual_weight_grams IS NULL
        OR actual_weight_grams > 0
    ),

    CHECK (
        billable_weight_grams IS NULL
        OR billable_weight_grams > 0
    ),

    CHECK (
        unit_type_snapshot IN ('KG', 'PCS', 'UNIT')
    ),

    FOREIGN KEY (business_id, order_id)
        REFERENCES orders(business_id, id)
        ON DELETE RESTRICT,

    FOREIGN KEY (business_id, service_id)
        REFERENCES services(business_id, id)
        ON DELETE RESTRICT
);

CREATE INDEX idx_order_items_order
ON order_items(business_id, order_id);
