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
  ,UNIQUE (business_id,setting_key)
  ,CHECK (length(trim(setting_key))>0)
  ,CHECK (value_type IN ('STRING','NUMBER','BOOLEAN','JSON'))
  ,FOREIGN KEY (business_id) REFERENCES businesses (id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,updated_by_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
);

-- G2: business_setting_versions
CREATE TABLE `business_setting_versions` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `setting_key` TEXT NOT NULL,
  `version_number` INTEGER NOT NULL,
  `setting_value_snapshot` TEXT NOT NULL,
  `effective_from` INTEGER NOT NULL,
  `changed_by_user_id` TEXT,
  `change_reason` TEXT,
  `created_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
  ,UNIQUE (business_id,setting_key,version_number)
  ,CHECK (version_number>0)
  ,FOREIGN KEY (business_id) REFERENCES businesses (id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,changed_by_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
);

-- G2 is strictly append-only; version end time is derived from the next effective_from.
CREATE TRIGGER trg_g2_no_update BEFORE UPDATE ON business_setting_versions
BEGIN SELECT RAISE(ABORT,'business setting versions are append-only'); END;
CREATE TRIGGER trg_g2_no_delete BEFORE DELETE ON business_setting_versions
BEGIN SELECT RAISE(ABORT,'business setting versions are append-only'); END;

-- G3: document_number_sequences
-- Room Entity/schema export owns columns, native PK/FK/UNIQUE/indexes.
-- Cross-field, lifecycle, and cross-period invariants are installed by the G3 trigger installer.
CREATE TABLE `document_number_sequences` (
  `id` TEXT NOT NULL,
  `business_id` TEXT NOT NULL,
  `document_type` TEXT NOT NULL,
  `period_key` TEXT NOT NULL,
  `prefix` TEXT,
  `next_number` INTEGER NOT NULL DEFAULT 1,
  `padding_length` INTEGER NOT NULL,
  `reset_policy` TEXT NOT NULL,
  `updated_at` INTEGER NOT NULL,
  PRIMARY KEY (`id`),
  FOREIGN KEY (`business_id`) REFERENCES businesses (`id`) ON DELETE RESTRICT ON UPDATE NO ACTION
);

CREATE UNIQUE INDEX `ux_g3_sequences_business_id_id`
  ON `document_number_sequences` (`business_id`, `id`);
CREATE UNIQUE INDEX `ux_g3_sequences_business_type_period`
  ON `document_number_sequences` (`business_id`, `document_type`, `period_key`);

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
  ,CHECK (document_type IN ('ORDER_RECEIPT','PAYMENT_RECEIPT'))
  ,CHECK (is_default IN (0,1))
  ,CHECK (status IN ('ACTIVE','INACTIVE'))
  ,FOREIGN KEY (business_id) REFERENCES businesses (id) ON DELETE RESTRICT ON UPDATE NO ACTION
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
  ,UNIQUE (business_id,template_id,version_number)
  ,CHECK (version_number>0)
  ,CHECK (effective_until IS NULL OR effective_until>effective_from)
  ,FOREIGN KEY (business_id,template_id) REFERENCES receipt_templates (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,created_by_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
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
  ,UNIQUE (business_id,document_number)
  ,CHECK (document_type IN ('ORDER_RECEIPT','PAYMENT_RECEIPT'))
  ,CHECK ((document_type='ORDER_RECEIPT' AND order_id IS NOT NULL AND payment_id IS NULL) OR (document_type='PAYMENT_RECEIPT' AND payment_id IS NOT NULL AND order_id IS NULL))
  ,FOREIGN KEY (business_id,template_version_id) REFERENCES receipt_template_versions (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,order_id) REFERENCES orders (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,payment_id) REFERENCES payments (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,file_attachment_id) REFERENCES attachments (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,created_by_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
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
  ,UNIQUE (business_id,rule_code)
  ,CHECK (target_type IN ('ORDER','PAYMENT','PICKUP','DELIVERY','OTHER'))
  ,CHECK (trigger_type IN ('BEFORE_DUE','AFTER_DUE','STATUS_BASED','SCHEDULED'))
  ,CHECK (delay_minutes>=0)
  ,CHECK (repeat_interval_minutes IS NULL OR repeat_interval_minutes>0)
  ,CHECK (maximum_repeats IS NULL OR maximum_repeats>0)
  ,CHECK (is_enabled IN (0,1))
  ,FOREIGN KEY (business_id) REFERENCES businesses (id) ON DELETE RESTRICT ON UPDATE NO ACTION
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
  ,CHECK (status IN ('PENDING','SHOWN','DISMISSED','COMPLETED','CANCELLED'))
  ,CHECK (repeat_number>=0)
  ,CHECK ((target_entity_type IS NULL AND target_entity_id IS NULL) OR (target_entity_type IS NOT NULL AND target_entity_id IS NOT NULL))
  ,FOREIGN KEY (business_id,reminder_rule_id) REFERENCES reminder_rules (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,target_order_id) REFERENCES orders (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,target_payment_id) REFERENCES payments (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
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
  ,CHECK (delivery_channel IN ('IN_APP','WHATSAPP_INTENT','OTHER'))
  ,CHECK (attempt_status IN ('SUCCESS','FAILED','OPENED','UNKNOWN'))
  ,FOREIGN KEY (business_id,reminder_instance_id) REFERENCES reminder_instances (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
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
  ,CHECK (notification_type IN ('ORDER','PAYMENT','REMINDER','SYSTEM','OTHER'))
  ,CHECK (priority IN ('LOW','NORMAL','HIGH','CRITICAL'))
  ,CHECK (is_read IN (0,1))
  ,CHECK ((is_read=1 AND read_at IS NOT NULL) OR is_read=0)
  ,FOREIGN KEY (business_id) REFERENCES businesses (id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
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
  ,CHECK (channel IN ('IN_APP','ANDROID_LOCAL','OTHER'))
  ,CHECK (delivery_status IN ('PENDING','DELIVERED','FAILED','UNKNOWN'))
  ,CHECK ((delivery_status='DELIVERED' AND delivered_at IS NOT NULL) OR delivery_status<>'DELIVERED')
  ,FOREIGN KEY (business_id,notification_id) REFERENCES notifications (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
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
  ,UNIQUE (business_id,template_code)
  ,CHECK (message_category IN ('OPERATIONAL','PROMOTIONAL'))
  ,CHECK (status IN ('ACTIVE','INACTIVE'))
  ,FOREIGN KEY (business_id) REFERENCES businesses (id) ON DELETE RESTRICT ON UPDATE NO ACTION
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
  ,CHECK (channel IN ('WHATSAPP','SMS','OTHER'))
  ,CHECK (message_category IN ('OPERATIONAL','PROMOTIONAL'))
  ,CHECK (status IN ('PREPARED','OPENED','CONFIRMED_SENT','CANCELLED'))
  ,CHECK (promotion_communication_id IS NULL)
  ,CHECK ((status='OPENED' AND opened_at IS NOT NULL) OR status<>'OPENED')
  ,CHECK ((status='CONFIRMED_SENT' AND confirmed_sent_at IS NOT NULL) OR status<>'CONFIRMED_SENT')
  ,FOREIGN KEY (business_id,customer_id) REFERENCES customers (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,message_template_id) REFERENCES message_templates (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,prepared_by_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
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
  ,CHECK (file_size_bytes>=0)
  ,CHECK (length(checksum_sha256)=64)
  ,CHECK (attachment_type IN ('PHOTO','PAYMENT_PROOF','DOCUMENT','OTHER'))
  ,CHECK (status IN ('ACTIVE','MISSING','DELETED'))
  ,CHECK (storage_path NOT LIKE 'content://%' AND storage_path NOT LIKE '/%' AND storage_path NOT LIKE '../%' AND storage_path NOT LIKE '%/../%' AND storage_path NOT LIKE '%/..')
  ,FOREIGN KEY (business_id) REFERENCES businesses (id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,created_by_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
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
  ,CHECK (attachment_purpose IN ('CONDITION','OTHER'))
  ,FOREIGN KEY (business_id,order_id) REFERENCES orders (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,attachment_id) REFERENCES attachments (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
);

-- G16: incident_attachments
CREATE TABLE `incident_attachments` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `incident_id` TEXT NOT NULL,
  `attachment_id` TEXT NOT NULL,
  `created_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
  ,FOREIGN KEY (business_id,incident_id) REFERENCES incidents (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,attachment_id) REFERENCES attachments (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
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
  ,CHECK (attachment_purpose IN ('PROOF','OTHER'))
  ,FOREIGN KEY (business_id,payment_id) REFERENCES payments (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,attachment_id) REFERENCES attachments (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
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
  ,CHECK (revision_action IN ('REPLACE','DELETE','RESTORE'))
  ,CHECK (length(trim(reason))>0)
  ,FOREIGN KEY (business_id,attachment_id) REFERENCES attachments (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,changed_by_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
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
  ,CHECK (backup_type IN ('MANUAL','AUTOMATIC'))
  ,CHECK (backup_scope IN ('FULL','SELECTIVE'))
  ,CHECK (status IN ('QUEUED','RUNNING','COMPLETED','FAILED'))
  ,CHECK (total_size_bytes IS NULL OR total_size_bytes>=0)
  ,CHECK ((status='COMPLETED' AND completed_at IS NOT NULL AND manifest_checksum IS NOT NULL) OR status<>'COMPLETED')
  ,FOREIGN KEY (business_id) REFERENCES businesses (id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,created_by_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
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
  ,UNIQUE (business_id,backup_job_id,file_category,attachment_id)
  ,CHECK (file_category IN ('DATABASE','ATTACHMENT','MANIFEST','SYNC_QUEUE'))
  ,CHECK (file_size_bytes>=0)
  ,CHECK (length(checksum_sha256)=64)
  ,CHECK (encryption_version>0)
  ,CHECK ((file_category='ATTACHMENT' AND attachment_id IS NOT NULL) OR (file_category<>'ATTACHMENT' AND attachment_id IS NULL))
  ,FOREIGN KEY (business_id,backup_job_id) REFERENCES backup_jobs (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,attachment_id) REFERENCES attachments (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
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
  ,CHECK (status IN ('PREFLIGHT','VALIDATED','CONFIRMED','RUNNING','COMPLETED','FAILED','ROLLED_BACK'))
  ,CHECK ((status IN ('RUNNING','COMPLETED') AND started_at IS NOT NULL) OR status NOT IN ('RUNNING','COMPLETED'))
  ,CHECK ((status='COMPLETED' AND completed_at IS NOT NULL) OR status<>'COMPLETED')
  ,FOREIGN KEY (business_id,backup_job_id) REFERENCES backup_jobs (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,initiated_by_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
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
  ,CHECK (export_type IN ('CUSTOMERS','ORDERS','PAYMENTS','INVENTORY','REPORT','FULL_DATA'))
  ,CHECK (file_format IN ('CSV','XLSX','PDF'))
  ,CHECK (status IN ('QUEUED','RUNNING','COMPLETED','FAILED'))
  ,FOREIGN KEY (business_id) REFERENCES businesses (id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,requested_by_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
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
  ,CHECK (file_size_bytes>=0)
  ,CHECK (length(checksum_sha256)=64)
  ,CHECK (expires_at IS NULL OR expires_at>created_at)
  ,FOREIGN KEY (business_id,export_job_id) REFERENCES export_jobs (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
);

-- Indexes and DB-enforced invariants derived from the domain contracts.
CREATE UNIQUE INDEX ux_receipt_template_default_active ON receipt_templates(business_id,document_type) WHERE is_default=1 AND status='ACTIVE';
CREATE INDEX ix_reminder_instances_due ON reminder_instances(business_id,status,scheduled_at);
CREATE INDEX ix_notifications_user_read_time ON notifications(business_id,user_id,is_read,created_at);
CREATE INDEX ix_communication_customer_time ON communication_logs(business_id,customer_id,prepared_at);
CREATE INDEX ix_attachments_checksum_status ON attachments(business_id,checksum_sha256,status);
CREATE INDEX ix_backup_jobs_status_time ON backup_jobs(business_id,status,created_at);
CREATE INDEX ix_backup_files_job_category ON backup_files(business_id,backup_job_id,file_category);
CREATE INDEX ix_export_jobs_status_time ON export_jobs(business_id,status,created_at);
CREATE TRIGGER trg_setting_versions_no_update BEFORE UPDATE ON business_setting_versions BEGIN SELECT RAISE(ABORT,'business_setting_versions is append-only'); END;
CREATE TRIGGER trg_setting_versions_no_delete BEFORE DELETE ON business_setting_versions BEGIN SELECT RAISE(ABORT,'business_setting_versions is append-only'); END;
CREATE TRIGGER trg_receipt_documents_no_update BEFORE UPDATE ON receipt_documents BEGIN SELECT RAISE(ABORT,'receipt_documents is immutable'); END;
CREATE TRIGGER trg_receipt_documents_no_delete BEFORE DELETE ON receipt_documents BEGIN SELECT RAISE(ABORT,'receipt_documents is immutable'); END;
CREATE TRIGGER trg_communication_logs_snapshot_immutable BEFORE UPDATE OF message_snapshot ON communication_logs BEGIN SELECT RAISE(ABORT,'communication snapshot is immutable'); END;
CREATE TRIGGER trg_attachment_revisions_no_update BEFORE UPDATE ON attachment_revisions BEGIN SELECT RAISE(ABORT,'attachment_revisions is append-only'); END;
CREATE TRIGGER trg_attachment_revisions_no_delete BEFORE DELETE ON attachment_revisions BEGIN SELECT RAISE(ABORT,'attachment_revisions is append-only'); END;

CREATE UNIQUE INDEX ux_g15_order_attachment ON order_attachments(business_id,order_id,attachment_id);
CREATE UNIQUE INDEX ux_g16_incident_attachment ON incident_attachments(business_id,incident_id,attachment_id);
CREATE UNIQUE INDEX ux_g17_payment_attachment ON payment_attachments(business_id,payment_id,attachment_id);
CREATE UNIQUE INDEX ux_g22_non_attachment_category ON backup_files(business_id,backup_job_id,file_category) WHERE attachment_id IS NULL;
CREATE TRIGGER trg_g21_full_backup_completeness BEFORE UPDATE OF status ON backup_jobs
WHEN NEW.status='COMPLETED' AND NEW.backup_scope='FULL'
BEGIN
 SELECT CASE WHEN NOT EXISTS (SELECT 1 FROM backup_files WHERE business_id=NEW.business_id AND backup_job_id=NEW.id AND file_category='DATABASE')
   OR NOT EXISTS (SELECT 1 FROM backup_files WHERE business_id=NEW.business_id AND backup_job_id=NEW.id AND file_category='MANIFEST')
   OR EXISTS (SELECT 1 FROM attachments a WHERE a.business_id=NEW.business_id AND a.status='ACTIVE'
     AND NOT EXISTS (SELECT 1 FROM backup_files bf WHERE bf.business_id=a.business_id AND bf.backup_job_id=NEW.id AND bf.file_category='ATTACHMENT' AND bf.attachment_id=a.id))
 THEN RAISE(ABORT,'FULL backup missing database, manifest, or ACTIVE attachment') END;
END;
CREATE TRIGGER trg_g24_export_file_required BEFORE UPDATE OF status ON export_jobs
WHEN NEW.status='COMPLETED'
BEGIN
 SELECT CASE WHEN NOT EXISTS (SELECT 1 FROM data_export_files WHERE business_id=NEW.business_id AND export_job_id=NEW.id)
 THEN RAISE(ABORT,'completed export requires output file') END;
END;
CREATE TRIGGER trg_g23_restore_state BEFORE UPDATE OF status ON restore_jobs
WHEN NOT (
 (OLD.status='PREFLIGHT' AND NEW.status IN ('VALIDATED','FAILED')) OR
 (OLD.status='VALIDATED' AND NEW.status IN ('CONFIRMED','FAILED')) OR
 (OLD.status='CONFIRMED' AND NEW.status IN ('RUNNING','FAILED')) OR
 (OLD.status='RUNNING' AND NEW.status IN ('COMPLETED','FAILED','ROLLED_BACK'))
)
BEGIN SELECT RAISE(ABORT,'invalid restore state transition'); END;

CREATE TRIGGER trg_g13_promotional_consent BEFORE INSERT ON communication_logs
WHEN NEW.message_category='PROMOTIONAL'
BEGIN
 SELECT CASE WHEN NEW.customer_id IS NULL OR COALESCE((SELECT consent_status FROM customer_consents
   WHERE business_id=NEW.business_id AND customer_id=NEW.customer_id AND consent_type='MARKETING'
   ORDER BY created_at DESC,id DESC LIMIT 1),'REVOKED')<>'GRANTED'
 THEN RAISE(ABORT,'promotional communication requires current MARKETING consent') END;
END;
CREATE TRIGGER trg_g22_attachment_active BEFORE INSERT ON backup_files
WHEN NEW.file_category='ATTACHMENT'
BEGIN
 SELECT CASE WHEN (SELECT status FROM attachments WHERE business_id=NEW.business_id AND id=NEW.attachment_id)<>'ACTIVE'
 THEN RAISE(ABORT,'backup attachment must reference ACTIVE attachment') END;
END;
CREATE TRIGGER trg_g21_full_backup_no_missing BEFORE UPDATE OF status ON backup_jobs
WHEN NEW.status='COMPLETED' AND NEW.backup_scope='FULL'
BEGIN
 SELECT CASE WHEN EXISTS (SELECT 1 FROM attachments WHERE business_id=NEW.business_id AND status='MISSING')
 THEN RAISE(ABORT,'FULL backup cannot complete while an attachment is MISSING') END;
END;

CREATE TRIGGER trg_g8_target_shape_insert BEFORE INSERT ON reminder_instances
BEGIN
 SELECT CASE WHEN
   ((SELECT target_type FROM reminder_rules WHERE business_id=NEW.business_id AND id=NEW.reminder_rule_id)='ORDER'
      AND NOT (NEW.target_order_id IS NOT NULL AND NEW.target_payment_id IS NULL AND NEW.target_entity_type IS NULL AND NEW.target_entity_id IS NULL))
   OR ((SELECT target_type FROM reminder_rules WHERE business_id=NEW.business_id AND id=NEW.reminder_rule_id)='PAYMENT'
      AND NOT (NEW.target_payment_id IS NOT NULL AND NEW.target_order_id IS NULL AND NEW.target_entity_type IS NULL AND NEW.target_entity_id IS NULL))
   OR ((SELECT target_type FROM reminder_rules WHERE business_id=NEW.business_id AND id=NEW.reminder_rule_id) IN ('PICKUP','DELIVERY','OTHER')
      AND NOT (NEW.target_order_id IS NULL AND NEW.target_payment_id IS NULL))
 THEN RAISE(ABORT,'reminder instance target does not match reminder rule target_type') END;
END;
CREATE TRIGGER trg_g8_target_shape_update BEFORE UPDATE OF reminder_rule_id,target_order_id,target_payment_id,target_entity_type,target_entity_id ON reminder_instances
BEGIN
 SELECT CASE WHEN
   ((SELECT target_type FROM reminder_rules WHERE business_id=NEW.business_id AND id=NEW.reminder_rule_id)='ORDER'
      AND NOT (NEW.target_order_id IS NOT NULL AND NEW.target_payment_id IS NULL AND NEW.target_entity_type IS NULL AND NEW.target_entity_id IS NULL))
   OR ((SELECT target_type FROM reminder_rules WHERE business_id=NEW.business_id AND id=NEW.reminder_rule_id)='PAYMENT'
      AND NOT (NEW.target_payment_id IS NOT NULL AND NEW.target_order_id IS NULL AND NEW.target_entity_type IS NULL AND NEW.target_entity_id IS NULL))
   OR ((SELECT target_type FROM reminder_rules WHERE business_id=NEW.business_id AND id=NEW.reminder_rule_id) IN ('PICKUP','DELIVERY','OTHER')
      AND NOT (NEW.target_order_id IS NULL AND NEW.target_payment_id IS NULL))
 THEN RAISE(ABORT,'reminder instance target does not match reminder rule target_type') END;
END;
CREATE TRIGGER trg_g13_promotional_consent_before_send BEFORE UPDATE OF business_id,customer_id,message_category,status ON communication_logs
WHEN NEW.status='CONFIRMED_SENT' AND NEW.message_category='PROMOTIONAL'
BEGIN
 SELECT CASE WHEN NEW.customer_id IS NULL OR COALESCE((SELECT consent_status FROM customer_consents
   WHERE business_id=NEW.business_id AND customer_id=NEW.customer_id AND consent_type='MARKETING'
   ORDER BY created_at DESC,id DESC LIMIT 1),'REVOKED')<>'GRANTED'
 THEN RAISE(ABORT,'promotional send requires current MARKETING consent') END;
END;

CREATE TRIGGER trg_g21_full_backup_file_missing BEFORE UPDATE OF status ON backup_jobs
WHEN NEW.status='COMPLETED' AND NEW.backup_scope='FULL'
BEGIN
 SELECT CASE WHEN EXISTS (SELECT 1 FROM backup_files WHERE business_id=NEW.business_id AND backup_job_id=NEW.id AND file_path='')
 THEN RAISE(ABORT,'FULL backup contains empty file path') END;
END;

CREATE TRIGGER trg_g21_backup_no_direct_completed BEFORE INSERT ON backup_jobs
WHEN NEW.status='COMPLETED'
BEGIN SELECT RAISE(ABORT,'backup job must be completed through validated status transition'); END;
CREATE TRIGGER trg_g24_export_no_direct_completed BEFORE INSERT ON export_jobs
WHEN NEW.status='COMPLETED'
BEGIN SELECT RAISE(ABORT,'export job must be completed through validated status transition'); END;
CREATE TRIGGER trg_g23_restore_initial_state BEFORE INSERT ON restore_jobs
WHEN NEW.status<>'PREFLIGHT'
BEGIN SELECT RAISE(ABORT,'restore job must start in PREFLIGHT'); END;








CREATE TRIGGER trg_g21_full_backup_completeness_insert_guard BEFORE INSERT ON backup_jobs
WHEN NEW.status='COMPLETED' AND NEW.backup_scope='FULL'
BEGIN SELECT RAISE(ABORT,'FULL backup must pass completion validation'); END;
CREATE TRIGGER trg_g24_export_file_insert_guard BEFORE INSERT ON export_jobs
WHEN NEW.status='COMPLETED'
BEGIN SELECT RAISE(ABORT,'export must pass completion validation'); END;

CREATE TRIGGER trg_g21_backup_initial_state BEFORE INSERT ON backup_jobs
WHEN NEW.status<>'QUEUED'
BEGIN SELECT RAISE(ABORT,'backup job must start in QUEUED'); END;
CREATE TRIGGER trg_g21_backup_state_transition BEFORE UPDATE OF status ON backup_jobs
WHEN NOT ((OLD.status='QUEUED' AND NEW.status IN ('RUNNING','FAILED')) OR
          (OLD.status='RUNNING' AND NEW.status IN ('COMPLETED','FAILED')))
BEGIN SELECT RAISE(ABORT,'invalid backup job state transition'); END;
CREATE TRIGGER trg_g24_export_initial_state BEFORE INSERT ON export_jobs
WHEN NEW.status<>'QUEUED'
BEGIN SELECT RAISE(ABORT,'export job must start in QUEUED'); END;
CREATE TRIGGER trg_g24_export_state_transition BEFORE UPDATE OF status ON export_jobs
WHEN NOT ((OLD.status='QUEUED' AND NEW.status IN ('RUNNING','FAILED')) OR
          (OLD.status='RUNNING' AND NEW.status IN ('COMPLETED','FAILED')))
BEGIN SELECT RAISE(ABORT,'invalid export job state transition'); END;
CREATE TRIGGER trg_g22_attachment_active_update BEFORE UPDATE OF business_id,attachment_id,file_category ON backup_files
WHEN NEW.file_category='ATTACHMENT'
BEGIN
 SELECT CASE WHEN (SELECT status FROM attachments WHERE business_id=NEW.business_id AND id=NEW.attachment_id)<>'ACTIVE'
 THEN RAISE(ABORT,'backup attachment must reference ACTIVE attachment') END;
END;


-- G3 trigger contract. This reconstruction shows the current allowlist after DEC-157.
-- Migration v7->v8 remains immutable; v13->v14 updates the installed trigger SQL.
-- Do not use IF NOT EXISTS as a substitute for verifying the installed trigger SQL.
CREATE TRIGGER trg_g3_validate_insert BEFORE INSERT ON document_number_sequences
BEGIN
  SELECT CASE WHEN NEW.document_type NOT IN ('ORDER','RECEIPT','PAYMENT','EXPENSE','SETTLEMENT','REFUND','RECEIVABLE','DEPOSIT_TRANSFER','CREDIT_TRANSFER','ACCOUNT_TRANSFER','ACCOUNT_ADJUSTMENT','OWNER_FUNDING','CASH_COUNT','SUPPLIER_PAYMENT','OTHER')
    THEN RAISE(ABORT,'G3 invalid document_type') END;
  SELECT CASE WHEN NEW.document_type='OTHER'
    THEN RAISE(ABORT,'G3 OTHER is disabled until source whitelist approval') END;
  SELECT CASE WHEN NEW.reset_policy NOT IN ('NEVER','YEARLY','MONTHLY')
    THEN RAISE(ABORT,'G3 invalid reset_policy') END;
  SELECT CASE WHEN typeof(NEW.next_number)<>'integer' OR NEW.next_number<1
    THEN RAISE(ABORT,'G3 next_number must be positive signed INTEGER') END;
  SELECT CASE WHEN typeof(NEW.padding_length)<>'integer' OR NEW.padding_length NOT BETWEEN 1 AND 12
    THEN RAISE(ABORT,'G3 padding_length must be 1..12') END;
  SELECT CASE WHEN NEW.prefix IS NOT NULL AND
    (length(NEW.prefix) NOT BETWEEN 1 AND 10 OR NEW.prefix<>trim(NEW.prefix) OR NEW.prefix GLOB '*[^A-Z0-9]*')
    THEN RAISE(ABORT,'G3 prefix must be trimmed uppercase ASCII alphanumeric, length 1..10') END;
  SELECT CASE WHEN NOT (
    (NEW.reset_policy='NEVER' AND NEW.period_key='') OR
    (NEW.reset_policy='YEARLY' AND length(NEW.period_key)=4 AND NEW.period_key GLOB '[0-9][0-9][0-9][0-9]' AND CAST(NEW.period_key AS INTEGER) BETWEEN 1 AND 9999) OR
    (NEW.reset_policy='MONTHLY' AND length(NEW.period_key)=7
      AND substr(NEW.period_key,1,4) GLOB '[0-9][0-9][0-9][0-9]'
      AND CAST(substr(NEW.period_key,1,4) AS INTEGER) BETWEEN 1 AND 9999
      AND substr(NEW.period_key,5,1)='-'
      AND substr(NEW.period_key,6,2) GLOB '[0-9][0-9]'
      AND CAST(substr(NEW.period_key,6,2) AS INTEGER) BETWEEN 1 AND 12)
  ) THEN RAISE(ABORT,'G3 period_key does not match reset_policy') END;
  SELECT CASE WHEN typeof(NEW.updated_at)<>'integer' OR NEW.updated_at<0
    THEN RAISE(ABORT,'G3 updated_at must be non-negative INTEGER') END;
  SELECT CASE WHEN EXISTS (
    SELECT 1 FROM document_number_sequences s
    WHERE s.business_id=NEW.business_id AND s.document_type=NEW.document_type
      AND s.next_number>1
      AND (
        COALESCE(s.prefix,CASE WHEN s.document_type='ORDER' THEN 'ORD' ELSE '' END)
          <> COALESCE(NEW.prefix,CASE WHEN NEW.document_type='ORDER' THEN 'ORD' ELSE '' END)
        OR s.padding_length<>NEW.padding_length OR s.reset_policy<>NEW.reset_policy
      )
  ) THEN RAISE(ABORT,'G3 configuration frozen across periods') END;
END;

CREATE TRIGGER trg_g3_validate_update BEFORE UPDATE ON document_number_sequences
BEGIN
  SELECT CASE WHEN NEW.id<>OLD.id OR NEW.business_id<>OLD.business_id
    OR NEW.document_type<>OLD.document_type OR NEW.period_key<>OLD.period_key
    THEN RAISE(ABORT,'G3 sequence identity is immutable') END;
  SELECT CASE WHEN NEW.document_type NOT IN ('ORDER','RECEIPT','PAYMENT','EXPENSE','SETTLEMENT','REFUND','RECEIVABLE','DEPOSIT_TRANSFER','CREDIT_TRANSFER','ACCOUNT_TRANSFER','ACCOUNT_ADJUSTMENT','OWNER_FUNDING','CASH_COUNT','SUPPLIER_PAYMENT','OTHER')
    THEN RAISE(ABORT,'G3 invalid document_type') END;
  SELECT CASE WHEN NEW.document_type='OTHER'
    THEN RAISE(ABORT,'G3 OTHER is disabled until source whitelist approval') END;
  SELECT CASE WHEN NEW.reset_policy NOT IN ('NEVER','YEARLY','MONTHLY')
    THEN RAISE(ABORT,'G3 invalid reset_policy') END;
  SELECT CASE WHEN typeof(NEW.next_number)<>'integer' OR NEW.next_number<1
    THEN RAISE(ABORT,'G3 next_number must be positive signed INTEGER') END;
  SELECT CASE WHEN typeof(NEW.padding_length)<>'integer' OR NEW.padding_length NOT BETWEEN 1 AND 12
    THEN RAISE(ABORT,'G3 padding_length must be 1..12') END;
  SELECT CASE WHEN NEW.prefix IS NOT NULL AND
    (length(NEW.prefix) NOT BETWEEN 1 AND 10 OR NEW.prefix<>trim(NEW.prefix) OR NEW.prefix GLOB '*[^A-Z0-9]*')
    THEN RAISE(ABORT,'G3 prefix must be trimmed uppercase ASCII alphanumeric, length 1..10') END;
  SELECT CASE WHEN NOT (
    (NEW.reset_policy='NEVER' AND NEW.period_key='') OR
    (NEW.reset_policy='YEARLY' AND length(NEW.period_key)=4 AND NEW.period_key GLOB '[0-9][0-9][0-9][0-9]' AND CAST(NEW.period_key AS INTEGER) BETWEEN 1 AND 9999) OR
    (NEW.reset_policy='MONTHLY' AND length(NEW.period_key)=7
      AND substr(NEW.period_key,1,4) GLOB '[0-9][0-9][0-9][0-9]'
      AND CAST(substr(NEW.period_key,1,4) AS INTEGER) BETWEEN 1 AND 9999
      AND substr(NEW.period_key,5,1)='-'
      AND substr(NEW.period_key,6,2) GLOB '[0-9][0-9]'
      AND CAST(substr(NEW.period_key,6,2) AS INTEGER) BETWEEN 1 AND 12)
  ) THEN RAISE(ABORT,'G3 period_key does not match reset_policy') END;
  SELECT CASE WHEN typeof(NEW.updated_at)<>'integer' OR NEW.updated_at<0
    THEN RAISE(ABORT,'G3 updated_at must be non-negative INTEGER') END;
  SELECT CASE WHEN (
      COALESCE(NEW.prefix,CASE WHEN NEW.document_type='ORDER' THEN 'ORD' ELSE '' END)
        IS NOT COALESCE(OLD.prefix,CASE WHEN OLD.document_type='ORDER' THEN 'ORD' ELSE '' END)
      OR NEW.padding_length<>OLD.padding_length OR NEW.reset_policy<>OLD.reset_policy
    ) AND EXISTS (
      SELECT 1 FROM document_number_sequences s
      WHERE s.business_id=OLD.business_id AND s.document_type=OLD.document_type AND s.next_number>1
    ) THEN RAISE(ABORT,'G3 configuration frozen after first committed allocation') END;
  SELECT CASE WHEN NEW.next_number>OLD.next_number AND EXISTS (
    SELECT 1 FROM document_number_sequences s
    WHERE s.business_id=OLD.business_id AND s.document_type=OLD.document_type
      AND s.id<>OLD.id
      AND (
        COALESCE(s.prefix,CASE WHEN s.document_type='ORDER' THEN 'ORD' ELSE '' END)
          <> COALESCE(NEW.prefix,CASE WHEN NEW.document_type='ORDER' THEN 'ORD' ELSE '' END)
        OR s.padding_length<>NEW.padding_length OR s.reset_policy<>NEW.reset_policy
      )
  ) THEN RAISE(ABORT,'G3 first allocation requires consistent configuration across all periods') END;
  SELECT CASE WHEN NEW.next_number<>OLD.next_number AND
    (OLD.next_number>=9223372036854775807 OR NEW.next_number<=OLD.next_number)
    THEN RAISE(ABORT,'G3 next_number must increase monotonically without overflow') END;
END;

CREATE TRIGGER trg_g3_no_delete BEFORE DELETE ON document_number_sequences
BEGIN SELECT RAISE(ABORT,'G3 sequence rows cannot be deleted or reset'); END;


-- G1/G2 correction pack: DOC-044 / DEC-125 / DEC-127.
CREATE TRIGGER trg_g1_key_allowlist_insert BEFORE INSERT ON business_settings
WHEN NEW.setting_key<>'business.operating_hours' OR NEW.value_type<>'JSON'
BEGIN SELECT RAISE(ABORT,'M1-07 only allows business.operating_hours JSON'); END;
CREATE TRIGGER trg_g1_key_allowlist_update BEFORE UPDATE OF setting_key,value_type ON business_settings
WHEN NEW.setting_key<>'business.operating_hours' OR NEW.value_type<>'JSON'
BEGIN SELECT RAISE(ABORT,'M1-07 only allows business.operating_hours JSON'); END;
CREATE TRIGGER trg_g2_key_allowlist_insert BEFORE INSERT ON business_setting_versions
WHEN NEW.setting_key<>'business.operating_hours'
BEGIN SELECT RAISE(ABORT,'M1-07 G2 only versions business.operating_hours'); END;
-- JSON schema/canonicalization is validated by the managed Room validator; this SQL
-- deliberately avoids JSON1 dependency because the Android SQLite baseline is not pinned.
CREATE TRIGGER trg_g1_setting_key_immutable BEFORE UPDATE OF business_id,setting_key ON business_settings
WHEN NEW.business_id<>OLD.business_id OR NEW.setting_key<>OLD.setting_key
BEGIN SELECT RAISE(ABORT,'G1 setting identity is immutable'); END;
CREATE TRIGGER trg_g1_owner_update BEFORE UPDATE ON business_settings
WHEN NEW.updated_by_user_id IS NULL
 OR (SELECT role FROM users WHERE business_id=NEW.business_id AND id=NEW.updated_by_user_id)<>'OWNER'
 OR (SELECT status FROM users WHERE business_id=NEW.business_id AND id=NEW.updated_by_user_id)<>'ACTIVE'
BEGIN SELECT RAISE(ABORT,'G1 update requires ACTIVE OWNER in the same business'); END;
CREATE TRIGGER trg_g1_insert_actor BEFORE INSERT ON business_settings
WHEN NEW.updated_by_user_id IS NOT NULL
 AND ((SELECT role FROM users WHERE business_id=NEW.business_id AND id=NEW.updated_by_user_id)<>'OWNER'
   OR (SELECT status FROM users WHERE business_id=NEW.business_id AND id=NEW.updated_by_user_id)<>'ACTIVE')
BEGIN SELECT RAISE(ABORT,'G1 insert actor must be ACTIVE OWNER'); END;
CREATE TRIGGER trg_g1_current_matches_latest_version AFTER UPDATE ON business_settings
BEGIN
 SELECT CASE WHEN NOT EXISTS (
   SELECT 1 FROM business_setting_versions v
   WHERE v.business_id=NEW.business_id AND v.setting_key=NEW.setting_key
     AND v.version_number=(SELECT MAX(x.version_number) FROM business_setting_versions x
       WHERE x.business_id=NEW.business_id AND x.setting_key=NEW.setting_key)
     AND v.setting_value_snapshot=NEW.setting_value
     AND v.changed_by_user_id=NEW.updated_by_user_id
     AND v.effective_from=NEW.updated_at
 ) THEN RAISE(ABORT,'G1 current value must match latest G2 version in the same transaction') END;
END;
CREATE TRIGGER trg_g2_version_sequence BEFORE INSERT ON business_setting_versions
BEGIN
 SELECT CASE WHEN NEW.version_number<>COALESCE((
   SELECT MAX(version_number)+1 FROM business_setting_versions
   WHERE business_id=NEW.business_id AND setting_key=NEW.setting_key
 ),1) THEN RAISE(ABORT,'G2 version_number must be next consecutive version') END;
 SELECT CASE WHEN NEW.effective_from<=COALESCE((
   SELECT MAX(effective_from) FROM business_setting_versions
   WHERE business_id=NEW.business_id AND setting_key=NEW.setting_key
 ),-1) THEN RAISE(ABORT,'G2 effective_from must be strictly increasing') END;
 SELECT CASE WHEN NEW.version_number=1 AND NEW.changed_by_user_id IS NULL THEN 0
   WHEN NEW.changed_by_user_id IS NULL
     OR (SELECT role FROM users WHERE business_id=NEW.business_id AND id=NEW.changed_by_user_id)<>'OWNER'
     OR (SELECT status FROM users WHERE business_id=NEW.business_id AND id=NEW.changed_by_user_id)<>'ACTIVE'
   THEN RAISE(ABORT,'G2 change actor must be ACTIVE OWNER except seed version 1') END;
END;

-- G4/G5/G6 correction pack: DEC-157/158.
CREATE TRIGGER trg_g5_no_delete BEFORE DELETE ON receipt_template_versions
BEGIN SELECT RAISE(ABORT,'G5 template versions are immutable'); END;
CREATE TRIGGER trg_g5_version_sequence BEFORE INSERT ON receipt_template_versions
BEGIN
 SELECT CASE WHEN NEW.version_number<>COALESCE((
   SELECT MAX(version_number)+1 FROM receipt_template_versions
   WHERE business_id=NEW.business_id AND template_id=NEW.template_id
 ),1) THEN RAISE(ABORT,'G5 version_number must be next consecutive version') END;
 SELECT CASE WHEN NEW.effective_from<=COALESCE((
   SELECT MAX(effective_from) FROM receipt_template_versions
   WHERE business_id=NEW.business_id AND template_id=NEW.template_id
 ),-1) THEN RAISE(ABORT,'G5 effective_from must be strictly increasing') END;
END;
CREATE TRIGGER trg_g5_effective_until_once BEFORE UPDATE ON receipt_template_versions
WHEN NEW.id<>OLD.id OR NEW.business_id<>OLD.business_id OR NEW.template_id<>OLD.template_id
 OR NEW.version_number<>OLD.version_number OR NEW.template_config<>OLD.template_config
 OR NEW.effective_from<>OLD.effective_from OR NEW.created_by_user_id IS NOT OLD.created_by_user_id
 OR NEW.created_at<>OLD.created_at
 OR NOT (OLD.effective_until IS NULL AND NEW.effective_until IS NOT NULL
   AND EXISTS (SELECT 1 FROM receipt_template_versions n
     WHERE n.business_id=OLD.business_id AND n.template_id=OLD.template_id
       AND n.version_number=OLD.version_number+1
       AND n.effective_from=NEW.effective_until))
BEGIN SELECT RAISE(ABORT,'G5 version is immutable; effective_until may be set once to next version start'); END;
CREATE TRIGGER trg_g6_template_source_validate BEFORE INSERT ON receipt_documents
BEGIN
 SELECT CASE WHEN NOT EXISTS (
   SELECT 1 FROM receipt_template_versions v
   JOIN receipt_templates t ON t.business_id=v.business_id AND t.id=v.template_id
   WHERE v.business_id=NEW.business_id AND v.id=NEW.template_version_id
     AND t.document_type=NEW.document_type AND t.status='ACTIVE'
     AND v.effective_from<=NEW.issued_at
     AND (v.effective_until IS NULL OR NEW.issued_at<v.effective_until)
 ) THEN RAISE(ABORT,'G6 template version must match document type and issued_at interval') END;
 SELECT CASE WHEN NEW.document_type='PAYMENT_RECEIPT'
   AND (SELECT payment_status FROM payments WHERE business_id=NEW.business_id AND id=NEW.payment_id)<>'CONFIRMED'
 THEN RAISE(ABORT,'G6 PAYMENT_RECEIPT requires CONFIRMED D3 payment') END;
 SELECT CASE WHEN length(trim(NEW.document_snapshot))=0
 THEN RAISE(ABORT,'G6 document_snapshot cannot be empty') END;
END;

-- G14 path/hash structural checks; actual copy + checksum verification is filesystem
-- responsibility and must complete before the application marks metadata ACTIVE.
CREATE TRIGGER trg_g14_checksum_lowercase BEFORE INSERT ON attachments
WHEN length(NEW.checksum_sha256)<>64 OR NEW.checksum_sha256 GLOB '*[^0-9a-f]*'
 OR length(trim(NEW.storage_path))=0
BEGIN SELECT RAISE(ABORT,'G14 requires lowercase SHA-256 and non-empty relative app-private path'); END;
CREATE TRIGGER trg_g14_checksum_lowercase_update BEFORE UPDATE OF checksum_sha256,storage_path ON attachments
WHEN length(NEW.checksum_sha256)<>64 OR NEW.checksum_sha256 GLOB '*[^0-9a-f]*'
 OR length(trim(NEW.storage_path))=0
BEGIN SELECT RAISE(ABORT,'G14 requires lowercase SHA-256 and non-empty relative app-private path'); END;

CREATE TRIGGER trg_g14_reject_dot_paths BEFORE INSERT ON attachments
WHEN NEW.storage_path IN ('.','..') OR NEW.storage_path<>trim(NEW.storage_path)
 OR NEW.storage_path LIKE './%' OR instr('/'||NEW.storage_path||'/','/./')>0
 OR instr(NEW.storage_path,char(92))>0 OR instr(NEW.storage_path,':')>0
 OR instr(NEW.storage_path,'//')>0
BEGIN SELECT RAISE(ABORT,'G14 storage_path must be a normalized relative app-private path'); END;
CREATE TRIGGER trg_g14_reject_dot_paths_update BEFORE UPDATE OF storage_path ON attachments
WHEN NEW.storage_path IN ('.','..') OR NEW.storage_path<>trim(NEW.storage_path)
 OR NEW.storage_path LIKE './%' OR instr('/'||NEW.storage_path||'/','/./')>0
 OR instr(NEW.storage_path,char(92))>0 OR instr(NEW.storage_path,':')>0
 OR instr(NEW.storage_path,'//')>0
BEGIN SELECT RAISE(ABORT,'G14 storage_path must be a normalized relative app-private path'); END;

-- Deferred security/product boundaries: G21-G25 schema rows do not prove encryption,
-- key recovery, retention, safe live-database swap, or outbox/cursor reconciliation.
