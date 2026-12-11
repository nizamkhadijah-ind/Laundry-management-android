-- RECONSTRUCTED BASELINE — A
-- Source: DATA_DICTIONARY_FINAL.md + domain physical specification.
-- NOT the lost original DDL; constraints not represented below remain documented gaps.
PRAGMA foreign_keys = ON;

-- A1: businesses
CREATE TABLE `businesses` (
  `id` TEXT PRIMARY KEY,
  `central_business_id` TEXT,
  `business_name` TEXT NOT NULL,
  `owner_name` TEXT NOT NULL,
  `owner_phone` TEXT,
  `business_address` TEXT,
  `business_status` TEXT NOT NULL,
  `registration_status` TEXT NOT NULL,
  `identity_verified_at` INTEGER,
  `business_timezone` TEXT NOT NULL DEFAULT 'Asia/Jakarta',
  `created_at` INTEGER NOT NULL,
  `updated_at` INTEGER NOT NULL
  ,CHECK (business_status IN ('ACTIVE','INACTIVE','SUSPENDED'))
  ,CHECK (registration_status IN ('LOCAL_ONLY','PENDING','VERIFIED','REJECTED'))
);

-- A2: users
CREATE TABLE `users` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `display_name` TEXT NOT NULL,
  `phone` TEXT,
  `pin_hash` TEXT NOT NULL,
  `pin_salt` TEXT NOT NULL,
  `role` TEXT NOT NULL,
  `status` TEXT NOT NULL,
  `created_at` INTEGER NOT NULL,
  `last_login_at` INTEGER,
  `must_change_pin` INTEGER NOT NULL DEFAULT 0,
  UNIQUE (`business_id`, `id`)
  ,CHECK (role IN ('OWNER','EMPLOYEE'))
  ,CHECK (status IN ('ACTIVE','INACTIVE'))
  ,CHECK (must_change_pin IN (0,1))
  ,FOREIGN KEY (business_id) REFERENCES businesses (id) ON DELETE RESTRICT ON UPDATE NO ACTION
);

-- A3: user_permissions
CREATE TABLE `user_permissions` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `user_id` TEXT NOT NULL,
  `permission_code` TEXT NOT NULL,
  `is_allowed` INTEGER NOT NULL DEFAULT 0,
  `created_at` INTEGER NOT NULL,
  `updated_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
  ,UNIQUE (business_id,user_id,permission_code)
  ,CHECK (is_allowed IN (0,1))
  ,FOREIGN KEY (business_id,user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
);

-- A4: user_sessions
CREATE TABLE `user_sessions` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `user_id` TEXT NOT NULL,
  `device_id` TEXT NOT NULL,
  `started_at` INTEGER NOT NULL,
  `last_activity_at` INTEGER NOT NULL,
  `locked_at` INTEGER,
  `ended_at` INTEGER,
  `status` TEXT NOT NULL,
  UNIQUE (`business_id`, `id`)
  ,CHECK (status IN ('ACTIVE','LOCKED','ENDED'))
  ,CHECK ((status='ACTIVE' AND locked_at IS NULL AND ended_at IS NULL) OR (status='LOCKED' AND locked_at IS NOT NULL AND ended_at IS NULL) OR (status='ENDED' AND ended_at IS NOT NULL))
  ,FOREIGN KEY (business_id,user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,device_id) REFERENCES registered_devices (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
);

-- A5: registered_devices
CREATE TABLE `registered_devices` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `device_name` TEXT NOT NULL,
  `device_type` TEXT NOT NULL,
  `app_installation_id` TEXT NOT NULL,
  `central_device_id` TEXT,
  `is_primary` INTEGER NOT NULL DEFAULT 0,
  `status` TEXT NOT NULL,
  `registered_at` INTEGER NOT NULL,
  `last_seen_at` INTEGER,
  UNIQUE (`business_id`, `id`)
  ,UNIQUE (business_id,app_installation_id)
  ,CHECK (device_type IN ('PHONE','TABLET','OTHER'))
  ,CHECK (status IN ('ACTIVE','REVOKED','REPLACED'))
  ,CHECK (is_primary IN (0,1))
  ,FOREIGN KEY (business_id) REFERENCES businesses (id) ON DELETE RESTRICT ON UPDATE NO ACTION
);

-- A11: business_security_settings
CREATE TABLE `business_security_settings` (
  `business_id` TEXT PRIMARY KEY NOT NULL,
  `idle_timeout` TEXT NOT NULL DEFAULT 'FIVE_MINUTES',
  `background_timeout` TEXT NOT NULL DEFAULT 'FIVE_MINUTES',
  `updated_at` INTEGER NOT NULL
  ,CHECK (idle_timeout IN ('FIVE_MINUTES','TEN_MINUTES','NEVER'))
  ,CHECK (background_timeout IN ('FIVE_MINUTES','TEN_MINUTES','NEVER'))
  ,FOREIGN KEY (business_id) REFERENCES businesses (id) ON DELETE RESTRICT ON UPDATE NO ACTION
);

-- A6: audit_logs
CREATE TABLE `audit_logs` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `actor_user_id` TEXT,
  `actor_type` TEXT NOT NULL,
  `action` TEXT NOT NULL,
  `entity_type` TEXT NOT NULL,
  `entity_id` TEXT NOT NULL,
  `before_data` TEXT,
  `after_data` TEXT,
  `reason` TEXT,
  `device_id` TEXT,
  `correlation_id` TEXT,
  `created_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
  ,CHECK (actor_type IN ('USER','SYSTEM','ADMIN'))
  ,CHECK ((actor_type='USER' AND actor_user_id IS NOT NULL) OR (actor_type IN ('SYSTEM','ADMIN') AND actor_user_id IS NULL))
  ,FOREIGN KEY (business_id) REFERENCES businesses (id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,actor_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
);

-- A7: onboarding_progress
CREATE TABLE `onboarding_progress` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `step_code` TEXT NOT NULL,
  `status` TEXT NOT NULL,
  `completed_at` INTEGER,
  `updated_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
  ,UNIQUE (business_id,step_code)
  ,CHECK (status IN ('NOT_STARTED','IN_PROGRESS','COMPLETED','SKIPPED'))
  ,CHECK ((status='COMPLETED' AND completed_at IS NOT NULL) OR (status='SKIPPED' AND completed_at IS NOT NULL) OR (status IN ('NOT_STARTED','IN_PROGRESS') AND completed_at IS NULL))
  ,FOREIGN KEY (business_id) REFERENCES businesses (id) ON DELETE RESTRICT ON UPDATE NO ACTION
);

-- Indexes and DB-enforced invariants derived from the domain contracts.
CREATE UNIQUE INDEX ux_user_sessions_active_device ON user_sessions(business_id,device_id) WHERE status='ACTIVE';
CREATE UNIQUE INDEX ux_registered_devices_primary_active ON registered_devices(business_id) WHERE is_primary=1 AND status='ACTIVE';
CREATE INDEX ix_user_permissions_user ON user_permissions(business_id,user_id);
CREATE INDEX ix_user_sessions_user_status ON user_sessions(business_id,user_id,status);
CREATE INDEX ix_audit_logs_entity_time ON audit_logs(business_id,entity_type,entity_id,created_at);
CREATE INDEX ix_audit_logs_actor_time ON audit_logs(business_id,actor_user_id,created_at);
CREATE TRIGGER trg_audit_logs_actor_active_insert BEFORE INSERT ON audit_logs
WHEN NEW.actor_type='USER'
BEGIN
 SELECT CASE WHEN (SELECT status FROM users WHERE business_id=NEW.business_id AND id=NEW.actor_user_id)<>'ACTIVE'
 THEN RAISE(ABORT,'audit log USER actor must be ACTIVE') END;
END;
CREATE TRIGGER trg_audit_logs_actor_active_update BEFORE UPDATE OF actor_type,actor_user_id,business_id ON audit_logs
WHEN NEW.actor_type='USER'
BEGIN
 SELECT CASE WHEN (SELECT status FROM users WHERE business_id=NEW.business_id AND id=NEW.actor_user_id)<>'ACTIVE'
 THEN RAISE(ABORT,'audit log USER actor must be ACTIVE') END;
END;
CREATE TRIGGER trg_audit_logs_no_update BEFORE UPDATE ON audit_logs BEGIN SELECT RAISE(ABORT,'audit_logs is append-only'); END;
CREATE TRIGGER trg_audit_logs_no_delete BEFORE DELETE ON audit_logs BEGIN SELECT RAISE(ABORT,'audit_logs is append-only'); END;

CREATE TRIGGER trg_users_preserve_active_owner BEFORE UPDATE OF role,status ON users
WHEN OLD.role='OWNER' AND OLD.status='ACTIVE' AND (NEW.role<>'OWNER' OR NEW.status<>'ACTIVE')
BEGIN
 SELECT CASE WHEN (SELECT COUNT(*) FROM users WHERE business_id=OLD.business_id AND role='OWNER' AND status='ACTIVE' AND id<>OLD.id)=0
 THEN RAISE(ABORT,'business must retain at least one ACTIVE OWNER') END;
END;
CREATE TRIGGER trg_users_preserve_active_owner_delete BEFORE DELETE ON users
WHEN OLD.role='OWNER' AND OLD.status='ACTIVE'
BEGIN
 SELECT CASE WHEN (SELECT COUNT(*) FROM users WHERE business_id=OLD.business_id AND role='OWNER' AND status='ACTIVE' AND id<>OLD.id)=0
 THEN RAISE(ABORT,'business must retain at least one ACTIVE OWNER') END;
END;
