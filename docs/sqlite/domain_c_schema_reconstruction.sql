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
  ,CHECK (workflow_type IN ('SIMPLE','MEDIUM','DETAILED','CUSTOM'))
  ,CHECK (is_default IN (0,1))
  ,CHECK (status IN ('ACTIVE','INACTIVE'))
  ,CHECK (version_number>0)
  ,FOREIGN KEY (business_id) REFERENCES businesses (id) ON DELETE RESTRICT ON UPDATE NO ACTION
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
  ,UNIQUE (business_id,workflow_id,id)
  ,UNIQUE (business_id,workflow_id,stage_code)
  ,UNIQUE (business_id,workflow_id,sequence_number)
  ,CHECK (sequence_number>0)
  ,CHECK (is_required IN (0,1))
  ,CHECK (is_active IN (0,1))
  ,CHECK (length(trim(stage_code))>0 AND length(trim(stage_name))>0)
  ,FOREIGN KEY (business_id,workflow_id) REFERENCES production_workflows (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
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
  ,UNIQUE (business_id,order_id,order_item_id,id)
  ,UNIQUE (business_id,order_item_id,sequence_number)
  ,CHECK (status IN ('PENDING','IN_PROGRESS','COMPLETED','SKIPPED'))
  ,CHECK (is_required_snapshot IN (0,1))
  ,CHECK (sequence_number>0 AND workflow_version>0)
  ,CHECK ((status='PENDING' AND started_at IS NULL AND completed_at IS NULL) OR (status='IN_PROGRESS' AND started_at IS NOT NULL AND completed_at IS NULL) OR (status='COMPLETED' AND completed_at IS NOT NULL) OR status='SKIPPED')
  ,FOREIGN KEY (business_id,order_id,order_item_id) REFERENCES order_items (business_id,order_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,workflow_id,production_stage_id) REFERENCES production_stages (business_id,workflow_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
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
  ,CHECK (event_type IN ('STARTED','COMPLETED','SKIPPED','REOPENED'))
  ,CHECK (new_status IN ('PENDING','IN_PROGRESS','COMPLETED','SKIPPED'))
  ,FOREIGN KEY (business_id,order_id,order_item_id,order_item_production_stage_id) REFERENCES order_item_production_stages (business_id,order_id,order_item_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,performed_by_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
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
  ,CHECK (task_type IN ('PRODUCTION','QC','HANDOVER','FOLLOW_UP','OTHER'))
  ,CHECK (task_scope IN ('GENERAL','ORDER','ORDER_ITEM','PRODUCTION_STAGE','INCIDENT'))
  ,CHECK (priority IN ('LOW','NORMAL','HIGH','URGENT'))
  ,CHECK (status IN ('PENDING','IN_PROGRESS','COMPLETED','CANCELLED'))
  ,CHECK ((task_scope='GENERAL' AND order_id IS NULL AND order_item_id IS NULL AND order_item_production_stage_id IS NULL AND incident_id IS NULL) OR (task_scope='ORDER' AND order_id IS NOT NULL AND order_item_id IS NULL AND order_item_production_stage_id IS NULL AND incident_id IS NULL) OR (task_scope='ORDER_ITEM' AND order_id IS NULL AND order_item_id IS NOT NULL AND order_item_production_stage_id IS NULL AND incident_id IS NULL) OR (task_scope='PRODUCTION_STAGE' AND order_id IS NULL AND order_item_id IS NULL AND order_item_production_stage_id IS NOT NULL AND incident_id IS NULL) OR (task_scope='INCIDENT' AND order_id IS NULL AND order_item_id IS NULL AND order_item_production_stage_id IS NULL AND incident_id IS NOT NULL))
  ,CHECK ((status='COMPLETED' AND completed_at IS NOT NULL) OR (status<>'COMPLETED'))
  ,FOREIGN KEY (business_id,order_id) REFERENCES orders (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,order_item_id) REFERENCES order_items (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,order_item_production_stage_id) REFERENCES order_item_production_stages (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,incident_id) REFERENCES incidents (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,created_by_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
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
  ,CHECK (status IN ('ACTIVE','COMPLETED','REMOVED'))
  ,CHECK (unassigned_at IS NULL OR unassigned_at>=assigned_at)
  ,FOREIGN KEY (business_id,task_id) REFERENCES tasks (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,assigned_by_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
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
  ,UNIQUE (business_id,order_id,order_item_id,id)
  ,UNIQUE (business_id,order_item_id,attempt_number)
  ,CHECK (attempt_number>0)
  ,CHECK (check_status IN ('PASS','FAIL'))
  ,FOREIGN KEY (business_id,order_id,order_item_id) REFERENCES order_items (business_id,order_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,checked_by_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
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
  ,CHECK (finding_type IN ('STAIN','DAMAGE','COLOR','ODOR','OTHER'))
  ,CHECK (severity IN ('LOW','MEDIUM','HIGH'))
  ,CHECK (resolution_status IN ('OPEN','RESOLVED','ACCEPTED'))
  ,CHECK ((resolution_status IN ('RESOLVED','ACCEPTED') AND resolved_at IS NOT NULL AND resolved_by_user_id IS NOT NULL) OR resolution_status='OPEN')
  ,FOREIGN KEY (business_id,quality_check_id) REFERENCES quality_checks (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,resolved_by_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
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
  ,CHECK (status IN ('ACTIVE','INACTIVE'))
  ,CHECK (length(trim(location_code))>0 AND length(trim(location_name))>0)
  ,FOREIGN KEY (business_id) REFERENCES businesses (id) ON DELETE RESTRICT ON UPDATE NO ACTION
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
  ,CHECK (quantity>0)
  ,CHECK (removed_at IS NULL OR removed_at>=stored_at)
  ,FOREIGN KEY (business_id,order_id,order_item_id) REFERENCES order_items (business_id,order_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,storage_location_id) REFERENCES storage_locations (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,stored_by_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,removed_by_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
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
  ,UNIQUE (business_id,order_id,id)
  ,UNIQUE (business_id,order_id,handover_number)
  ,CHECK (handover_status IN ('COMPLETED','CANCELLED'))
  ,CHECK (payment_override_used IN (0,1))
  ,CHECK ((payment_override_used=1 AND length(trim(coalesce(override_reason,'')))>0) OR payment_override_used=0)
  ,FOREIGN KEY (business_id,order_id) REFERENCES orders (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,handed_over_by_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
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
  ,CHECK (quantity_handed_over>0)
  ,FOREIGN KEY (business_id,order_id,handover_id) REFERENCES order_handovers (business_id,order_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,order_id,order_item_id) REFERENCES order_items (business_id,order_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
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
  ,UNIQUE (business_id,order_id,id)
  ,UNIQUE (business_id,incident_number)
  ,CHECK (incident_type IN ('DAMAGE','LOST','STAIN','COLOR_BLEED','MISMATCH','OTHER'))
  ,CHECK (severity IN ('LOW','MEDIUM','HIGH'))
  ,CHECK (status IN ('OPEN','INVESTIGATING','RESOLVED','CLOSED'))
  ,CHECK ((status IN ('RESOLVED','CLOSED') AND resolved_at IS NOT NULL) OR status IN ('OPEN','INVESTIGATING'))
  ,FOREIGN KEY (business_id,order_id) REFERENCES orders (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,order_id,order_item_id) REFERENCES order_items (business_id,order_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,reported_by_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,assigned_to_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,resolved_by_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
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
  ,CHECK (event_type IN ('REPORTED','ASSIGNED','INVESTIGATED','DECISION','RESOLVED','CLOSED','REOPENED'))
  ,FOREIGN KEY (business_id,incident_id) REFERENCES incidents (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,performed_by_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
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
  ,CHECK (rework_type IN ('REWASH','REPROCESS','REPAIR','OTHER'))
  ,CHECK (status IN ('PENDING','IN_PROGRESS','COMPLETED','CANCELLED'))
  ,CHECK ((incident_id IS NOT NULL AND source_quality_check_id IS NULL) OR (incident_id IS NULL AND source_quality_check_id IS NOT NULL))
  ,CHECK ((status='COMPLETED' AND completed_at IS NOT NULL) OR status<>'COMPLETED')
  ,FOREIGN KEY (business_id,order_id,order_item_id) REFERENCES order_items (business_id,order_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,order_id,incident_id) REFERENCES incidents (business_id,order_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,order_id,order_item_id,source_quality_check_id) REFERENCES quality_checks (business_id,order_id,order_item_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,assigned_to_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,created_by_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
);

-- Indexes and DB-enforced invariants derived from the domain contracts.
CREATE UNIQUE INDEX ux_workflow_default_active ON production_workflows(business_id) WHERE is_default=1 AND status='ACTIVE';
CREATE UNIQUE INDEX ux_task_assignee_active ON task_assignees(business_id,task_id,user_id) WHERE status='ACTIVE';
CREATE INDEX ix_tasks_status_due ON tasks(business_id,status,due_at);
CREATE INDEX ix_tasks_scope_status ON tasks(business_id,task_scope,status);
CREATE INDEX ix_quality_checks_item_time ON quality_checks(business_id,order_item_id,checked_at);
CREATE INDEX ix_quality_findings_qc ON quality_check_findings(business_id,quality_check_id);
CREATE INDEX ix_incidents_order_status ON incidents(business_id,order_id,status);
CREATE TRIGGER trg_production_stage_events_no_update BEFORE UPDATE ON production_stage_events BEGIN SELECT RAISE(ABORT,'production_stage_events is append-only'); END;
CREATE TRIGGER trg_production_stage_events_no_delete BEFORE DELETE ON production_stage_events BEGIN SELECT RAISE(ABORT,'production_stage_events is append-only'); END;
CREATE TRIGGER trg_incident_events_no_update BEFORE UPDATE ON incident_events BEGIN SELECT RAISE(ABORT,'incident_events is append-only'); END;
CREATE TRIGGER trg_incident_events_no_delete BEFORE DELETE ON incident_events BEGIN SELECT RAISE(ABORT,'incident_events is append-only'); END;

CREATE TRIGGER trg_c12_handover_quantity_limit BEFORE INSERT ON order_handover_items
WHEN (SELECT handover_status FROM order_handovers WHERE business_id=NEW.business_id AND id=NEW.handover_id)='COMPLETED'
BEGIN
 SELECT CASE WHEN COALESCE((SELECT SUM(hi.quantity_handed_over) FROM order_handover_items hi JOIN order_handovers h ON h.business_id=hi.business_id AND h.id=hi.handover_id WHERE hi.business_id=NEW.business_id AND hi.order_item_id=NEW.order_item_id AND h.handover_status='COMPLETED'),0)+NEW.quantity_handed_over >
   (SELECT (CASE WHEN oi.unit_code_snapshot='KG' THEN COALESCE(oi.actual_weight_grams,0) ELSE oi.quantity END)
   -COALESCE((SELECT SUM(hi.quantity_handed_over) FROM order_handover_items hi
     JOIN order_handovers h ON h.business_id=hi.business_id AND h.id=hi.handover_id
     WHERE hi.business_id=oi.business_id AND hi.order_item_id=oi.id AND h.handover_status='COMPLETED'),0)
   FROM order_items oi WHERE oi.business_id=NEW.business_id AND oi.id=NEW.order_item_id)
 THEN RAISE(ABORT,'handover exceeds ordered item quantity') END;
END;
CREATE TRIGGER trg_c10_storage_quantity_limit BEFORE INSERT ON order_item_storage
BEGIN
 SELECT CASE WHEN NEW.removed_at IS NULL AND COALESCE((SELECT SUM(quantity) FROM order_item_storage WHERE business_id=NEW.business_id AND order_item_id=NEW.order_item_id AND removed_at IS NULL),0)+NEW.quantity >
   (SELECT (CASE WHEN oi.unit_code_snapshot='KG' THEN COALESCE(oi.actual_weight_grams,0) ELSE oi.quantity END)-COALESCE((SELECT SUM(hi.quantity_handed_over) FROM order_handover_items hi JOIN order_handovers h ON h.business_id=hi.business_id AND h.id=hi.handover_id WHERE hi.business_id=oi.business_id AND hi.order_item_id=oi.id AND h.handover_status='COMPLETED'),0) FROM order_items oi WHERE oi.business_id=NEW.business_id AND oi.id=NEW.order_item_id)
 THEN RAISE(ABORT,'storage quantity exceeds remaining item quantity') END;
END;

CREATE TRIGGER trg_c12_handover_quantity_limit_update BEFORE UPDATE OF quantity_handed_over,order_item_id,handover_id ON order_handover_items
WHEN (SELECT handover_status FROM order_handovers WHERE business_id=NEW.business_id AND id=NEW.handover_id)='COMPLETED'
BEGIN
 SELECT CASE WHEN COALESCE((SELECT SUM(hi.quantity_handed_over) FROM order_handover_items hi JOIN order_handovers h ON h.business_id=hi.business_id AND h.id=hi.handover_id WHERE hi.business_id=NEW.business_id AND hi.order_item_id=NEW.order_item_id AND h.handover_status='COMPLETED' AND hi.id<>OLD.id),0)+NEW.quantity_handed_over >
   (SELECT CASE WHEN unit_code_snapshot='KG' THEN COALESCE(actual_weight_grams,0) ELSE quantity END FROM order_items WHERE business_id=NEW.business_id AND id=NEW.order_item_id)
 THEN RAISE(ABORT,'handover exceeds ordered item quantity') END;
END;
CREATE TRIGGER trg_c10_storage_quantity_limit_update BEFORE UPDATE OF business_id,quantity,order_item_id,removed_at ON order_item_storage
WHEN NEW.removed_at IS NULL
BEGIN
 SELECT CASE WHEN COALESCE((SELECT SUM(quantity) FROM order_item_storage WHERE business_id=NEW.business_id AND order_item_id=NEW.order_item_id AND removed_at IS NULL AND id<>OLD.id),0)+NEW.quantity >
   (SELECT (CASE WHEN oi.unit_code_snapshot='KG' THEN COALESCE(oi.actual_weight_grams,0) ELSE oi.quantity END)-COALESCE((SELECT SUM(hi.quantity_handed_over) FROM order_handover_items hi JOIN order_handovers h ON h.business_id=hi.business_id AND h.id=hi.handover_id WHERE hi.business_id=oi.business_id AND hi.order_item_id=oi.id AND h.handover_status='COMPLETED'),0) FROM order_items oi WHERE oi.business_id=NEW.business_id AND oi.id=NEW.order_item_id)
 THEN RAISE(ABORT,'storage quantity exceeds remaining item quantity') END;
END;


CREATE TRIGGER trg_c12_handover_validate_on_complete BEFORE UPDATE OF handover_status ON order_handovers
WHEN NEW.handover_status='COMPLETED' AND OLD.handover_status<>'COMPLETED'
BEGIN
 SELECT CASE WHEN EXISTS (
   SELECT oi.id
   FROM order_items oi
   LEFT JOIN (
     SELECT hi.order_item_id, SUM(hi.quantity_handed_over) AS total_handed_over
     FROM order_handover_items hi
     JOIN order_handovers h ON h.business_id=hi.business_id AND h.id=hi.handover_id
     WHERE hi.business_id=NEW.business_id AND h.order_id=NEW.order_id
       AND (h.handover_status='COMPLETED' OR h.id=NEW.id)
     GROUP BY hi.order_item_id
   ) totals ON totals.order_item_id=oi.id
   WHERE oi.business_id=NEW.business_id AND oi.order_id=NEW.order_id
     AND COALESCE(totals.total_handed_over,0) >
       CASE WHEN oi.unit_code_snapshot='KG' THEN COALESCE(oi.actual_weight_grams,0) ELSE oi.quantity END
 ) THEN RAISE(ABORT,'handover exceeds ordered item quantity') END;
 SELECT CASE WHEN EXISTS (
   SELECT oi.id
   FROM order_items oi
   LEFT JOIN (
     SELECT hi.order_item_id, SUM(hi.quantity_handed_over) AS total_handed_over
     FROM order_handover_items hi
     JOIN order_handovers h ON h.business_id=hi.business_id AND h.id=hi.handover_id
     WHERE hi.business_id=NEW.business_id AND h.order_id=NEW.order_id
       AND (h.handover_status='COMPLETED' OR h.id=NEW.id)
     GROUP BY hi.order_item_id
   ) handed ON handed.order_item_id=oi.id
   LEFT JOIN (
     SELECT order_item_id, SUM(quantity) AS total_stored
     FROM order_item_storage
     WHERE business_id=NEW.business_id AND removed_at IS NULL
     GROUP BY order_item_id
   ) stored ON stored.order_item_id=oi.id
   WHERE oi.business_id=NEW.business_id AND oi.order_id=NEW.order_id
     AND COALESCE(stored.total_stored,0) >
       (CASE WHEN oi.unit_code_snapshot='KG' THEN COALESCE(oi.actual_weight_grams,0) ELSE oi.quantity END)
       -COALESCE(handed.total_handed_over,0)
 ) THEN RAISE(ABORT,'storage quantity exceeds remaining item quantity after handover') END;
END;
CREATE TRIGGER trg_c15_incident_item_insert BEFORE INSERT ON rework_jobs
WHEN NEW.incident_id IS NOT NULL
BEGIN
 SELECT CASE WHEN (SELECT order_item_id FROM incidents WHERE business_id=NEW.business_id AND id=NEW.incident_id) IS NOT NULL
   AND (SELECT order_item_id FROM incidents WHERE business_id=NEW.business_id AND id=NEW.incident_id)<>NEW.order_item_id
 THEN RAISE(ABORT,'rework incident item must match rework item or be order-level') END;
END;
CREATE TRIGGER trg_c15_incident_item_update BEFORE UPDATE OF business_id,order_id,incident_id,order_item_id ON rework_jobs
WHEN NEW.incident_id IS NOT NULL
BEGIN
 SELECT CASE WHEN (SELECT order_item_id FROM incidents WHERE business_id=NEW.business_id AND id=NEW.incident_id) IS NOT NULL
   AND (SELECT order_item_id FROM incidents WHERE business_id=NEW.business_id AND id=NEW.incident_id)<>NEW.order_item_id
 THEN RAISE(ABORT,'rework incident item must match rework item or be order-level') END;
END;
