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
);

-- A11: business_security_settings
CREATE TABLE `business_security_settings` (
  `business_id` TEXT NOT NULL,
  `idle_timeout` TEXT NOT NULL,
  `background_timeout` TEXT NOT NULL,
  `updated_at` INTEGER NOT NULL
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
);
