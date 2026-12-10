-- RECONSTRUCTED BASELINE — C
-- Source: DATA_DICTIONARY_FINAL.md + domain physical specification.
-- NOT the lost original DDL; constraints not represented below remain documented gaps.
PRAGMA foreign_keys = ON;

-- C1: production_workflows
CREATE TABLE `production_workflows` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `name` TEXT NOT NULL,
  `workflow_type` TEXT NOT NULL,
  `description` TEXT,
  `is_default` INTEGER NOT NULL,
  `status` TEXT NOT NULL,
  `version_number` INTEGER NOT NULL,
  `created_at` INTEGER NOT NULL,
  `updated_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
);

-- C2: production_stages
CREATE TABLE `production_stages` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `workflow_id` TEXT NOT NULL,
  `stage_code` TEXT NOT NULL,
  `stage_name` TEXT NOT NULL,
  `sequence_number` INTEGER NOT NULL,
  `is_required` INTEGER NOT NULL,
  `is_active` INTEGER NOT NULL,
  `created_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
);

-- C3: order_item_production_stages
CREATE TABLE `order_item_production_stages` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `order_id` TEXT NOT NULL,
  `order_item_id` TEXT NOT NULL,
  `production_stage_id` TEXT NOT NULL,
  `workflow_id` TEXT NOT NULL,
  `workflow_version` INTEGER NOT NULL,
  `stage_code_snapshot` TEXT NOT NULL,
  `stage_name_snapshot` TEXT NOT NULL,
  `sequence_number` INTEGER NOT NULL,
  `is_required_snapshot` INTEGER NOT NULL,
  `status` TEXT NOT NULL,
  `started_at` INTEGER,
  `completed_at` INTEGER,
  `updated_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
);

-- C4: production_stage_events
CREATE TABLE `production_stage_events` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `order_id` TEXT NOT NULL,
  `order_item_id` TEXT NOT NULL,
  `order_item_production_stage_id` TEXT NOT NULL,
  `event_type` TEXT NOT NULL,
  `previous_status` TEXT,
  `new_status` TEXT NOT NULL,
  `performed_by_user_id` TEXT,
  `notes` TEXT,
  `created_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
);

-- C5: tasks
CREATE TABLE `tasks` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `task_code` TEXT NOT NULL,
  `title` TEXT NOT NULL,
  `description` TEXT,
  `task_type` TEXT NOT NULL,
  `task_scope` TEXT NOT NULL,
  `order_id` TEXT,
  `order_item_id` TEXT,
  `order_item_production_stage_id` TEXT,
  `incident_id` TEXT,
  `priority` TEXT NOT NULL,
  `status` TEXT NOT NULL,
  `due_at` INTEGER,
  `created_by_user_id` TEXT,
  `completed_at` INTEGER,
  `created_at` INTEGER NOT NULL,
  `updated_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
);

-- C6: task_assignees
CREATE TABLE `task_assignees` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `task_id` TEXT NOT NULL,
  `user_id` TEXT NOT NULL,
  `assigned_by_user_id` TEXT,
  `assigned_at` INTEGER NOT NULL,
  `unassigned_at` INTEGER,
  `status` TEXT NOT NULL,
  UNIQUE (`business_id`, `id`)
);

-- C7: quality_checks
CREATE TABLE `quality_checks` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `order_id` TEXT NOT NULL,
  `order_item_id` TEXT NOT NULL,
  `attempt_number` INTEGER NOT NULL,
  `check_status` TEXT NOT NULL,
  `checked_by_user_id` TEXT NOT NULL,
  `checked_at` INTEGER NOT NULL,
  `notes` TEXT,
  `created_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
);

-- C8: quality_check_findings
CREATE TABLE `quality_check_findings` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `quality_check_id` TEXT NOT NULL,
  `finding_code` TEXT NOT NULL,
  `finding_type` TEXT NOT NULL,
  `description` TEXT NOT NULL,
  `severity` TEXT NOT NULL,
  `resolution_status` TEXT NOT NULL,
  `resolution_notes` TEXT,
  `resolved_by_user_id` TEXT,
  `resolved_at` INTEGER,
  `created_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
);

-- C9: storage_locations
CREATE TABLE `storage_locations` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `location_code` TEXT NOT NULL,
  `location_name` TEXT NOT NULL,
  `description` TEXT,
  `status` TEXT NOT NULL,
  `created_at` INTEGER NOT NULL,
  `updated_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
);

-- C10: order_item_storage
CREATE TABLE `order_item_storage` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `order_id` TEXT NOT NULL,
  `order_item_id` TEXT NOT NULL,
  `storage_location_id` TEXT NOT NULL,
  `quantity` INTEGER NOT NULL,
  `stored_at` INTEGER NOT NULL,
  `removed_at` INTEGER,
  `stored_by_user_id` TEXT,
  `removed_by_user_id` TEXT,
  `notes` TEXT,
  UNIQUE (`business_id`, `id`)
);

-- C11: order_handovers
CREATE TABLE `order_handovers` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `order_id` TEXT NOT NULL,
  `handover_number` INTEGER NOT NULL,
  `recipient_name` TEXT,
  `recipient_relation` TEXT,
  `handover_status` TEXT NOT NULL,
  `payment_override_used` INTEGER NOT NULL,
  `override_reason` TEXT,
  `handed_over_by_user_id` TEXT NOT NULL,
  `handed_over_at` INTEGER NOT NULL,
  `notes` TEXT,
  `created_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
);

-- C12: order_handover_items
CREATE TABLE `order_handover_items` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `handover_id` TEXT NOT NULL,
  `order_id` TEXT NOT NULL,
  `order_item_id` TEXT NOT NULL,
  `quantity_handed_over` INTEGER NOT NULL,
  `notes` TEXT,
  `created_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
);

-- C13: incidents
CREATE TABLE `incidents` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `order_id` TEXT NOT NULL,
  `order_item_id` TEXT,
  `incident_number` TEXT NOT NULL,
  `incident_type` TEXT NOT NULL,
  `severity` TEXT NOT NULL,
  `description` TEXT NOT NULL,
  `reported_by_user_id` TEXT NOT NULL,
  `assigned_to_user_id` TEXT,
  `status` TEXT NOT NULL,
  `resolution_summary` TEXT,
  `resolved_by_user_id` TEXT,
  `resolved_at` INTEGER,
  `created_at` INTEGER NOT NULL,
  `updated_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
);

-- C14: incident_events
CREATE TABLE `incident_events` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `incident_id` TEXT NOT NULL,
  `event_type` TEXT NOT NULL,
  `previous_status` TEXT,
  `new_status` TEXT,
  `description` TEXT,
  `decision_type` TEXT,
  `performed_by_user_id` TEXT,
  `created_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
);

-- C15: rework_jobs
CREATE TABLE `rework_jobs` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `order_id` TEXT NOT NULL,
  `order_item_id` TEXT NOT NULL,
  `incident_id` TEXT,
  `source_quality_check_id` TEXT,
  `rework_type` TEXT NOT NULL,
  `description` TEXT NOT NULL,
  `status` TEXT NOT NULL,
  `assigned_to_user_id` TEXT,
  `created_by_user_id` TEXT NOT NULL,
  `completed_at` INTEGER,
  UNIQUE (`business_id`, `id`)
);
