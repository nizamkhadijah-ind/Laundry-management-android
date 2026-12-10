-- RECONSTRUCTED BASELINE — G
-- Source: DATA_DICTIONARY_FINAL.md + domain physical specification.
-- NOT the lost original DDL; constraints not represented below remain documented gaps.
PRAGMA foreign_keys = ON;

-- G1: business_settings
CREATE TABLE `business_settings` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `setting_key` TEXT NOT NULL,
  `setting_value` TEXT NOT NULL,
  `value_type` TEXT NOT NULL,
  `updated_by_user_id` TEXT,
  `updated_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
);

-- G2: business_setting_versions
CREATE TABLE `business_setting_versions` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `setting_key` TEXT NOT NULL,
  `version_number` INTEGER NOT NULL,
  `setting_value_snapshot` TEXT NOT NULL,
  `effective_from` INTEGER NOT NULL,
  `effective_until` INTEGER,
  `changed_by_user_id` TEXT,
  `change_reason` TEXT,
  `created_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
);

-- G3: document_number_sequences
CREATE TABLE `document_number_sequences` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `document_type` TEXT NOT NULL,
  `period_key` TEXT NOT NULL,
  `prefix` TEXT,
  `next_number` INTEGER NOT NULL,
  `padding_length` INTEGER NOT NULL,
  `reset_policy` TEXT NOT NULL,
  `updated_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
);

-- G4: receipt_templates
CREATE TABLE `receipt_templates` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `template_name` TEXT NOT NULL,
  `document_type` TEXT NOT NULL,
  `is_default` INTEGER NOT NULL,
  `status` TEXT NOT NULL,
  `created_at` INTEGER NOT NULL,
  `updated_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
);

-- G5: receipt_template_versions
CREATE TABLE `receipt_template_versions` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `template_id` TEXT NOT NULL,
  `version_number` INTEGER NOT NULL,
  `template_config` TEXT NOT NULL,
  `effective_from` INTEGER NOT NULL,
  `effective_until` INTEGER,
  `created_by_user_id` TEXT,
  `created_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
);

-- G6: receipt_documents
CREATE TABLE `receipt_documents` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `document_number` TEXT NOT NULL,
  `document_type` TEXT NOT NULL,
  `template_version_id` TEXT NOT NULL,
  `order_id` TEXT,
  `payment_id` TEXT,
  `document_snapshot` TEXT NOT NULL,
  `file_attachment_id` TEXT,
  `issued_at` INTEGER NOT NULL,
  `created_by_user_id` TEXT,
  UNIQUE (`business_id`, `id`)
);

-- G7: reminder_rules
CREATE TABLE `reminder_rules` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `rule_code` TEXT NOT NULL,
  `rule_name` TEXT NOT NULL,
  `target_type` TEXT NOT NULL,
  `trigger_type` TEXT NOT NULL,
  `delay_minutes` INTEGER NOT NULL,
  `repeat_interval_minutes` INTEGER,
  `maximum_repeats` INTEGER,
  `is_enabled` INTEGER NOT NULL,
  `created_at` INTEGER NOT NULL,
  `updated_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
);

-- G8: reminder_instances
CREATE TABLE `reminder_instances` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `reminder_rule_id` TEXT NOT NULL,
  `target_order_id` TEXT,
  `target_payment_id` TEXT,
  `target_entity_type` TEXT,
  `target_entity_id` TEXT,
  `scheduled_at` INTEGER NOT NULL,
  `status` TEXT NOT NULL,
  `repeat_number` INTEGER NOT NULL,
  `created_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
);

-- G9: reminder_delivery_attempts
CREATE TABLE `reminder_delivery_attempts` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `reminder_instance_id` TEXT NOT NULL,
  `delivery_channel` TEXT NOT NULL,
  `attempt_status` TEXT NOT NULL,
  `attempted_at` INTEGER NOT NULL,
  `error_code` TEXT,
  `error_message` TEXT,
  UNIQUE (`business_id`, `id`)
);

-- G10: notifications
CREATE TABLE `notifications` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `user_id` TEXT,
  `notification_type` TEXT NOT NULL,
  `title` TEXT NOT NULL,
  `message` TEXT NOT NULL,
  `reference_type` TEXT,
  `reference_id` TEXT,
  `priority` TEXT NOT NULL,
  `is_read` INTEGER NOT NULL,
  `created_at` INTEGER NOT NULL,
  `read_at` INTEGER,
  UNIQUE (`business_id`, `id`)
);

-- G11: notification_delivery_logs
CREATE TABLE `notification_delivery_logs` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `notification_id` TEXT NOT NULL,
  `channel` TEXT NOT NULL,
  `delivery_status` TEXT NOT NULL,
  `attempted_at` INTEGER,
  `delivered_at` INTEGER,
  `error_code` TEXT,
  UNIQUE (`business_id`, `id`)
);

-- G12: message_templates
CREATE TABLE `message_templates` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `template_code` TEXT NOT NULL,
  `template_name` TEXT NOT NULL,
  `message_category` TEXT NOT NULL,
  `message_content` TEXT NOT NULL,
  `status` TEXT NOT NULL,
  `created_at` INTEGER NOT NULL,
  `updated_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
);

-- G13: communication_logs
CREATE TABLE `communication_logs` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `customer_id` TEXT,
  `message_template_id` TEXT,
  `promotion_communication_id` TEXT,
  `channel` TEXT NOT NULL,
  `message_category` TEXT NOT NULL,
  `message_snapshot` TEXT NOT NULL,
  `status` TEXT NOT NULL,
  `prepared_by_user_id` TEXT,
  `prepared_at` INTEGER NOT NULL,
  `opened_at` INTEGER,
  `confirmed_sent_at` INTEGER,
  UNIQUE (`business_id`, `id`)
);

-- G14: attachments
CREATE TABLE `attachments` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `file_name` TEXT NOT NULL,
  `mime_type` TEXT NOT NULL,
  `file_size_bytes` INTEGER NOT NULL,
  `storage_path` TEXT NOT NULL,
  `checksum_sha256` TEXT NOT NULL,
  `attachment_type` TEXT NOT NULL,
  `status` TEXT NOT NULL,
  `created_by_user_id` TEXT,
  `created_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
);

-- G15: order_attachments
CREATE TABLE `order_attachments` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `order_id` TEXT NOT NULL,
  `attachment_id` TEXT NOT NULL,
  `attachment_purpose` TEXT NOT NULL,
  `created_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
);

-- G16: incident_attachments
CREATE TABLE `incident_attachments` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `incident_id` TEXT NOT NULL,
  `attachment_id` TEXT NOT NULL,
  `created_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
);

-- G17: payment_attachments
CREATE TABLE `payment_attachments` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `payment_id` TEXT NOT NULL,
  `attachment_id` TEXT NOT NULL,
  `attachment_purpose` TEXT NOT NULL,
  `created_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
);

-- G20: attachment_revisions
CREATE TABLE `attachment_revisions` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `attachment_id` TEXT NOT NULL,
  `previous_checksum` TEXT,
  `new_checksum` TEXT,
  `revision_action` TEXT NOT NULL,
  `reason` TEXT NOT NULL,
  `changed_by_user_id` TEXT NOT NULL,
  `created_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
);

-- G21: backup_jobs
CREATE TABLE `backup_jobs` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `backup_type` TEXT NOT NULL,
  `backup_scope` TEXT NOT NULL,
  `status` TEXT NOT NULL,
  `started_at` INTEGER,
  `completed_at` INTEGER,
  `total_size_bytes` INTEGER,
  `manifest_checksum` TEXT,
  `error_code` TEXT,
  `created_by_user_id` TEXT,
  `created_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
);

-- G22: backup_files (DEC-119 attachment mapping included)
CREATE TABLE `backup_files` (
  `id` TEXT PRIMARY KEY NOT NULL,
  `business_id` TEXT NOT NULL,
  `backup_job_id` TEXT NOT NULL,
  `attachment_id` TEXT,
  `file_category` TEXT NOT NULL CHECK (`file_category` IN ('DATABASE','ATTACHMENT','MANIFEST','SYNC_QUEUE')),
  `file_path` TEXT NOT NULL,
  `file_size_bytes` INTEGER NOT NULL CHECK (`file_size_bytes` >= 0),
  `checksum_sha256` TEXT NOT NULL,
  `encryption_version` TEXT NOT NULL,
  `created_at` INTEGER NOT NULL,
  UNIQUE (`business_id`,`id`)
);

-- G23: restore_jobs
CREATE TABLE `restore_jobs` (
  `id` TEXT PRIMARY KEY NOT NULL,
  `business_id` TEXT NOT NULL,
  `backup_job_id` TEXT,
  `source_manifest_checksum` TEXT NOT NULL,
  `status` TEXT NOT NULL CHECK (`status` IN ('PREFLIGHT','VALIDATED','CONFIRMED','RUNNING','COMPLETED','FAILED','ROLLED_BACK')),
  `validation_result` TEXT,
  `started_at` INTEGER,
  `completed_at` INTEGER,
  `initiated_by_user_id` TEXT NOT NULL,
  `created_at` INTEGER NOT NULL,
  UNIQUE (`business_id`,`id`)
);

-- G24: export_jobs
CREATE TABLE `export_jobs` (
  `id` TEXT PRIMARY KEY NOT NULL,
  `business_id` TEXT NOT NULL,
  `export_type` TEXT NOT NULL CHECK (`export_type` IN ('CUSTOMERS','ORDERS','PAYMENTS','INVENTORY','REPORT','FULL_DATA')),
  `file_format` TEXT NOT NULL CHECK (`file_format` IN ('CSV','XLSX','PDF')),
  `filter_snapshot` TEXT NOT NULL,
  `status` TEXT NOT NULL CHECK (`status` IN ('QUEUED','RUNNING','COMPLETED','FAILED')),
  `requested_by_user_id` TEXT NOT NULL,
  `started_at` INTEGER,
  `completed_at` INTEGER,
  `created_at` INTEGER NOT NULL,
  UNIQUE (`business_id`,`id`)
);

-- G25: data_export_files
CREATE TABLE `data_export_files` (
  `id` TEXT PRIMARY KEY NOT NULL,
  `business_id` TEXT NOT NULL,
  `export_job_id` TEXT NOT NULL,
  `file_name` TEXT NOT NULL,
  `file_path` TEXT NOT NULL,
  `file_size_bytes` INTEGER NOT NULL CHECK (`file_size_bytes` >= 0),
  `checksum_sha256` TEXT NOT NULL,
  `created_at` INTEGER NOT NULL,
  `expires_at` INTEGER,
  UNIQUE (`business_id`,`id`),
  CHECK (`expires_at` IS NULL OR `expires_at` > `created_at`)
);
