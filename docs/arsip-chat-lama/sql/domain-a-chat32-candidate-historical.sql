-- HISTORICAL ARCHIVE — DO NOT APPLY DIRECTLY
-- Source: ChatGPT export, conversation "Rancang Aplikasi Laundry (32)"
-- Date: 2026-12-08
-- Status in source conversation: DRAFT — NOT FROZEN
-- Preserved as discussed; intentionally not normalized or reconciled here.
-- Known issues: timestamps are TEXT here (conflicts with INTEGER/Long Room standard);
-- business owner identity and device/session semantics remain open.

PRAGMA foreign_keys = ON;

-- A1. Identitas usaha
CREATE TABLE businesses (
    id TEXT PRIMARY KEY NOT NULL,
    central_business_id TEXT,
    business_name TEXT NOT NULL,
    owner_name TEXT NOT NULL,
    phone TEXT,
    address TEXT,
    business_type TEXT NOT NULL DEFAULT 'LAUNDRY',
    timezone TEXT NOT NULL DEFAULT 'Asia/Jakarta',
    currency_code TEXT NOT NULL DEFAULT 'IDR',
    status TEXT NOT NULL DEFAULT 'ACTIVE'
        CHECK (status IN ('ACTIVE', 'SUSPENDED', 'ARCHIVED')),
    created_at TEXT NOT NULL,
    updated_at TEXT NOT NULL
);

-- A2. Pengguna
CREATE TABLE users (
    id TEXT PRIMARY KEY NOT NULL,
    business_id TEXT NOT NULL,
    full_name TEXT NOT NULL,
    role TEXT NOT NULL
        CHECK (role IN ('OWNER', 'EMPLOYEE')),
    account_status TEXT NOT NULL DEFAULT 'ACTIVE'
        CHECK (account_status IN ('ACTIVE', 'DISABLED')),
    created_at TEXT NOT NULL,
    updated_at TEXT NOT NULL,

    UNIQUE (business_id, id),
    FOREIGN KEY (business_id)
        REFERENCES businesses(id) ON DELETE RESTRICT
);

-- A3. Izin pengguna
CREATE TABLE user_permissions (
    id TEXT PRIMARY KEY NOT NULL,
    business_id TEXT NOT NULL,
    user_id TEXT NOT NULL,
    permission_code TEXT NOT NULL,
    is_granted INTEGER NOT NULL
        CHECK (is_granted IN (0, 1)),
    updated_at TEXT NOT NULL,

    UNIQUE (business_id, user_id, permission_code),
    FOREIGN KEY (business_id, user_id)
        REFERENCES users(business_id, id) ON DELETE RESTRICT
);

-- A4. Perangkat terdaftar
CREATE TABLE registered_devices (
    id TEXT PRIMARY KEY NOT NULL,
    business_id TEXT NOT NULL,
    device_name TEXT NOT NULL,
    device_fingerprint_hash TEXT NOT NULL,
    is_primary INTEGER NOT NULL DEFAULT 1
        CHECK (is_primary IN (0, 1)),
    device_status TEXT NOT NULL DEFAULT 'ACTIVE'
        CHECK (device_status IN ('ACTIVE', 'REVOKED')),
    registered_at TEXT NOT NULL,
    last_seen_at TEXT,

    UNIQUE (business_id, id),
    UNIQUE (business_id, device_fingerprint_hash),
    FOREIGN KEY (business_id)
        REFERENCES businesses(id) ON DELETE RESTRICT
);

-- A5. Sesi pengguna
CREATE TABLE user_sessions (
    id TEXT PRIMARY KEY NOT NULL,
    business_id TEXT NOT NULL,
    user_id TEXT NOT NULL,
    device_id TEXT NOT NULL,
    issued_at TEXT NOT NULL,
    expires_at TEXT NOT NULL,
    revoked_at TEXT,

    FOREIGN KEY (business_id, user_id)
        REFERENCES users(business_id, id) ON DELETE RESTRICT,
    FOREIGN KEY (business_id, device_id)
        REFERENCES registered_devices(business_id, id)
        ON DELETE RESTRICT
);

-- A6. Audit log
CREATE TABLE audit_logs (
    id TEXT PRIMARY KEY NOT NULL,
    business_id TEXT NOT NULL,
    actor_user_id TEXT,
    action_code TEXT NOT NULL,
    entity_type TEXT NOT NULL,
    entity_id TEXT,
    reason TEXT,
    before_summary TEXT,
    after_summary TEXT,
    operation_id TEXT NOT NULL,
    created_at TEXT NOT NULL,

    UNIQUE (business_id, operation_id),
    FOREIGN KEY (business_id)
        REFERENCES businesses(id) ON DELETE RESTRICT,
    FOREIGN KEY (business_id, actor_user_id)
        REFERENCES users(business_id, id) ON DELETE RESTRICT
);

-- A7. Kemajuan onboarding
CREATE TABLE onboarding_progress (
    id TEXT PRIMARY KEY NOT NULL,
    business_id TEXT NOT NULL UNIQUE,
    current_step TEXT NOT NULL,
    completed_steps_json TEXT NOT NULL DEFAULT '[]',
    is_completed INTEGER NOT NULL DEFAULT 0
        CHECK (is_completed IN (0, 1)),
    started_at TEXT NOT NULL,
    completed_at TEXT,
    updated_at TEXT NOT NULL,

    FOREIGN KEY (business_id)
        REFERENCES businesses(id) ON DELETE RESTRICT
);

-- Indeks akses umum
CREATE INDEX idx_users_business_status
    ON users(business_id, account_status);

CREATE INDEX idx_user_permissions_user
    ON user_permissions(business_id, user_id);

CREATE INDEX idx_sessions_user_expiry
    ON user_sessions(business_id, user_id, expires_at);

CREATE INDEX idx_devices_business_status
    ON registered_devices(business_id, device_status);

CREATE INDEX idx_audit_business_time
    ON audit_logs(business_id, created_at);

CREATE INDEX idx_audit_entity
    ON audit_logs(business_id, entity_type, entity_id);
