# Arsip fragmen SQL literal — blok 01–25

Sumber: 36 percakapan Laundry pada ekspor pengguna. Urutan kronologis. Arsip ini bukan DDL siap migrasi.

## Blok 01 — Rancang Aplikasi Laundry (10)

- Sumber: assistant; 2026-12-07 09:09 UTC.
- Label sumber: sql. Isi dipertahankan apa adanya; pengulangan dipertahankan.

```sql
CREATE TABLE customers (
    id TEXT NOT NULL,
    business_id TEXT NOT NULL,
    customer_name TEXT NOT NULL,

    PRIMARY KEY (id),
    UNIQUE (business_id, id),

    FOREIGN KEY (business_id)
        REFERENCES businesses(id)
);

CREATE TABLE orders (
    id TEXT NOT NULL,
    business_id TEXT NOT NULL,
    customer_id TEXT NOT NULL,

    PRIMARY KEY (id),

    FOREIGN KEY (business_id, customer_id)
        REFERENCES customers(business_id, id)
);
```

## Blok 02 — Rancang Aplikasi Laundry (12)

- Sumber: assistant; 2026-12-07 10:43 UTC.

```sql
CHECK (
  (payment_id IS NOT NULL) +
  (expense_id IS NOT NULL) +
  (refund_id IS NOT NULL) +
  (supplier_payment_id IS NOT NULL) +
  (transfer_id IS NOT NULL) = 1
)
```

## Blok 03 — Rancang Aplikasi Laundry (12)

- Sumber: assistant; 2026-12-07 10:54 UTC.

```sql
UNIQUE (business_id, id)

FOREIGN KEY (business_id, customer_id)
REFERENCES customers (business_id, id)
```

## Blok 04 — Rancang Aplikasi Laundry (16)

- Sumber: assistant; 2026-12-07 12:54 UTC.

```sql
UPDATE partner_credit_lots
SET credits_remaining = credits_remaining - 1
WHERE id = :lotId
  AND business_id = :businessId
  AND credits_remaining >= 1
  AND expires_at > :now;
```

## Blok 05 — Rancang Aplikasi Laundry (17)

- Sumber: assistant; 2026-12-07 13:23 UTC.

```sql
CREATE UNIQUE INDEX idx_receipt_default_active
ON receipt_templates(business_id, template_type)
WHERE is_default = 1 AND is_active = 1;
```

## Blok 06 — Rancang Aplikasi Laundry (17)

- Sumber: assistant; 2026-12-07 13:23 UTC.

```sql
CREATE UNIQUE INDEX idx_active_subscription
ON business_subscriptions(business_id)
WHERE subscription_status IN ('TRIAL', 'ACTIVE', 'PAST_DUE');
```

## Blok 07 — Rancang Aplikasi Laundry (17)

- Sumber: assistant; 2026-12-07 13:23 UTC.

```sql
CHECK (amount > 0)
CHECK (quantity > 0)
CHECK (file_size_bytes >= 0)
CHECK (expires_at IS NULL OR expires_at >= issued_at)
CHECK (points_remaining >= 0)
CHECK (credits_remaining >= 0)
```

## Blok 08 — Rancang Aplikasi Laundry (17)

- Sumber: assistant; 2026-12-07 13:23 UTC.

```sql
CHECK (
    (payment_id IS NOT NULL) +
    (expense_payment_allocation_id IS NOT NULL) +
    (refund_id IS NOT NULL) +
    (supplier_payment_id IS NOT NULL) +
    (account_transfer_id IS NOT NULL) = 1
)
```

## Blok 09 — Rancang Aplikasi Laundry (17)

- Sumber: assistant; 2026-12-07 13:23 UTC.

```sql
UPDATE partner_credit_lots
SET credits_remaining = credits_remaining - 1
WHERE id = :lotId
  AND business_id = :businessId
  AND credits_remaining >= 1;
```

## Blok 10 — Rancang Aplikasi Laundry (18)

- Sumber: assistant; 2026-12-07 13:37 UTC.

```sql
UNIQUE (business_id, id)
```

## Blok 11 — Rancang Aplikasi Laundry (18)

- Sumber: assistant; 2026-12-07 13:37 UTC.

```sql
FOREIGN KEY (business_id, customer_id)
REFERENCES customers (business_id, id)
```

## Blok 12 — Rancang Aplikasi Laundry (19)

- Sumber: assistant; 2026-12-07 13:46 UTC.

```sql
FOREIGN KEY (business_id, customer_id)
REFERENCES customers (business_id, id)
```

## Blok 13 — Rancang Aplikasi Laundry (19)

- Sumber: assistant; 2026-12-07 13:46 UTC.

```sql
UNIQUE (business_id, id)
```

## Blok 14 — Rancang Aplikasi Laundry (21)

- Sumber: assistant; 2026-12-07 14:35 UTC.

```sql
FOREIGN KEY (business_id, customer_id)
REFERENCES customers (business_id, id)
```

## Blok 15 — Rancang Aplikasi Laundry (21)

- Sumber: assistant; 2026-12-07 14:35 UTC.

```sql
UNIQUE (business_id, id)
```

## Blok 16 — Rancang Aplikasi Laundry (21)

- Sumber: assistant; 2026-12-07 14:35 UTC.

```sql
CHECK (
    (payment_id IS NOT NULL) +
    (expense_payment_allocation_id IS NOT NULL) +
    (refund_id IS NOT NULL) +
    (supplier_payment_id IS NOT NULL) +
    (account_transfer_id IS NOT NULL) = 1
)
```

## Blok 17 — Rancang Aplikasi Laundry (26)

- Sumber: assistant; 2026-12-07 22:34 UTC.

```sql
UNIQUE (business_id, id)
```

## Blok 18 — Rancang Aplikasi Laundry (26)

- Sumber: assistant; 2026-12-07 22:34 UTC.

```sql
FOREIGN KEY (business_id, customer_id)
REFERENCES customers (business_id, id)
```

## Blok 19 — Rancang Aplikasi Laundry (26)

- Sumber: assistant; 2026-12-07 22:35 UTC.

```sql
UNIQUE (business_id, id)
```

## Blok 20 — Rancang Aplikasi Laundry (26)

- Sumber: assistant; 2026-12-07 22:35 UTC.

```sql
FOREIGN KEY (business_id, customer_id)
REFERENCES customers (business_id, id)
```

## Blok 21 — Rancang Aplikasi Laundry (26)

- Sumber: assistant; 2026-12-07 22:35 UTC.

```sql
CHECK (
    (payment_id IS NOT NULL) +
    (expense_payment_allocation_id IS NOT NULL) +
    (refund_id IS NOT NULL) +
    (supplier_payment_id IS NOT NULL) +
    (account_transfer_id IS NOT NULL)
    = 1
)
```

## Blok 22 — Rancang Aplikasi Laundry (26)

- Sumber: assistant; 2026-12-07 22:38 UTC.

```sql
CREATE TABLE businesses (
    id TEXT NOT NULL PRIMARY KEY,
    business_name TEXT NOT NULL,
    business_type TEXT NOT NULL,
    application_code TEXT NOT NULL,
    owner_user_id TEXT,
    business_status TEXT NOT NULL,
    created_at INTEGER NOT NULL,
    updated_at INTEGER NOT NULL
);

CREATE TABLE users (
    id TEXT NOT NULL PRIMARY KEY,
    business_id TEXT NOT NULL,
    display_name TEXT NOT NULL,
    phone_number TEXT,
    user_status TEXT NOT NULL,
    created_at INTEGER NOT NULL,
    updated_at INTEGER NOT NULL,

    UNIQUE (business_id, id),

    FOREIGN KEY (business_id)
        REFERENCES businesses(id)
        ON DELETE RESTRICT
);

CREATE TABLE user_permissions (
    id TEXT NOT NULL PRIMARY KEY,
    business_id TEXT NOT NULL,
    user_id TEXT NOT NULL,
    permission_code TEXT NOT NULL,
    granted_at INTEGER NOT NULL,
    granted_by TEXT,

    UNIQUE (business_id, user_id, permission_code),

    FOREIGN KEY (business_id, user_id)
        REFERENCES users(business_id, id)
        ON DELETE RESTRICT
);
```

## Blok 23 — Rancang Aplikasi Laundry (26)

- Sumber: assistant; 2026-12-07 22:38 UTC.

```sql
CREATE TABLE registered_devices (
    id TEXT NOT NULL PRIMARY KEY,
    business_id TEXT NOT NULL,
    device_name TEXT NOT NULL,
    installation_id TEXT NOT NULL,
    device_status TEXT NOT NULL,
    registered_at INTEGER NOT NULL,
    last_seen_at INTEGER,

    UNIQUE (business_id, id),
    UNIQUE (business_id, installation_id),

    FOREIGN KEY (business_id)
        REFERENCES businesses(id)
        ON DELETE RESTRICT
);

CREATE TABLE audit_logs (
    id TEXT NOT NULL PRIMARY KEY,
    business_id TEXT NOT NULL,
    actor_user_id TEXT,
    action_code TEXT NOT NULL,
    entity_type TEXT NOT NULL,
    entity_id TEXT NOT NULL,
    before_snapshot TEXT,
    after_snapshot TEXT,
    reason TEXT,
    created_at INTEGER NOT NULL,

    FOREIGN KEY (business_id)
        REFERENCES businesses(id)
        ON DELETE RESTRICT
);

CREATE INDEX idx_audit_business_time
ON audit_logs(business_id, created_at);
```

## Blok 24 — Rancang Aplikasi Laundry (26)

- Sumber: assistant; 2026-12-07 22:38 UTC.

```sql
CREATE TABLE business_registrations (
    id UUID PRIMARY KEY,
    registration_status VARCHAR(30) NOT NULL,
    submitted_at TIMESTAMPTZ NOT NULL,
    reviewed_at TIMESTAMPTZ,
    rejection_reason TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE central_businesses (
    id UUID PRIMARY KEY,
    business_registration_id UUID UNIQUE,
    business_name VARCHAR(200) NOT NULL,
    business_type VARCHAR(50) NOT NULL,
    application_code VARCHAR(50) NOT NULL,
    business_status VARCHAR(30) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    FOREIGN KEY (business_registration_id)
        REFERENCES business_registrations(id)
        ON DELETE RESTRICT
);

CREATE INDEX idx_central_business_status
ON central_businesses(business_status);
```

## Blok 25 — Rancang Aplikasi Laundry (26)

- Sumber: assistant; 2026-12-07 22:38 UTC.

```sql
CREATE TABLE subscription_packages (
    id UUID PRIMARY KEY,
    package_code VARCHAR(50) NOT NULL UNIQUE,
    package_name VARCHAR(120) NOT NULL,
    package_status VARCHAR(30) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE package_features (
    id UUID PRIMARY KEY,
    feature_code VARCHAR(80) NOT NULL UNIQUE,
    feature_name VARCHAR(150) NOT NULL,
    feature_status VARCHAR(30) NOT NULL
);

CREATE TABLE package_feature_assignments (
    id UUID PRIMARY KEY,
    package_id UUID NOT NULL,
    feature_id UUID NOT NULL,
    feature_enabled BOOLEAN NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    UNIQUE (package_id, feature_id),

    FOREIGN KEY (package_id)
        REFERENCES subscription_packages(id)
        ON DELETE RESTRICT,

    FOREIGN KEY (feature_id)
        REFERENCES package_features(id)
        ON DELETE RESTRICT
);
```
