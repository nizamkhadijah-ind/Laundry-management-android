package com.nizamkhadijah.laundrymanagement.data.local.database

internal object DomainCDatabaseContract {

    val canonicalPartialIndexSpecs: List<ManagedPartialIndexSpec> = listOf(
        ManagedPartialIndexSpec(
            name = "ux_c1_workflows_default_active",
            tableName = "production_workflows",
            createSql = "CREATE UNIQUE INDEX `ux_c1_workflows_default_active` ON `production_workflows` (`business_id`) WHERE `is_default` = 1 AND `status` = 'ACTIVE'"
        ),
        ManagedPartialIndexSpec(
            name = "idx_c4_stage_events_performed_by",
            tableName = "production_stage_events",
            createSql = "CREATE INDEX `idx_c4_stage_events_performed_by` ON `production_stage_events` (`business_id`, `performed_by_user_id`) WHERE `performed_by_user_id` IS NOT NULL"
        ),
        ManagedPartialIndexSpec(
            name = "idx_c5_tasks_order",
            tableName = "tasks",
            createSql = "CREATE INDEX `idx_c5_tasks_order` ON `tasks` (`business_id`, `order_id`) WHERE `order_id` IS NOT NULL"
        ),
        ManagedPartialIndexSpec(
            name = "idx_c5_tasks_order_item",
            tableName = "tasks",
            createSql = "CREATE INDEX `idx_c5_tasks_order_item` ON `tasks` (`business_id`, `order_item_id`) WHERE `order_item_id` IS NOT NULL"
        ),
        ManagedPartialIndexSpec(
            name = "idx_c5_tasks_stage",
            tableName = "tasks",
            createSql = "CREATE INDEX `idx_c5_tasks_stage` ON `tasks` (`business_id`, `order_item_production_stage_id`) WHERE `order_item_production_stage_id` IS NOT NULL"
        ),
        ManagedPartialIndexSpec(
            name = "idx_c5_tasks_incident",
            tableName = "tasks",
            createSql = "CREATE INDEX `idx_c5_tasks_incident` ON `tasks` (`business_id`, `incident_id`) WHERE `incident_id` IS NOT NULL"
        ),
        ManagedPartialIndexSpec(
            name = "idx_c5_tasks_created_by",
            tableName = "tasks",
            createSql = "CREATE INDEX `idx_c5_tasks_created_by` ON `tasks` (`business_id`, `created_by_user_id`) WHERE `created_by_user_id` IS NOT NULL"
        ),
        ManagedPartialIndexSpec(
            name = "ux_c6_task_assignees_active",
            tableName = "task_assignees",
            createSql = "CREATE UNIQUE INDEX `ux_c6_task_assignees_active` ON `task_assignees` (`business_id`, `task_id`, `user_id`) WHERE `status` = 'ACTIVE'"
        ),
        ManagedPartialIndexSpec(
            name = "idx_c6_task_assignees_assigned_by",
            tableName = "task_assignees",
            createSql = "CREATE INDEX `idx_c6_task_assignees_assigned_by` ON `task_assignees` (`business_id`, `assigned_by_user_id`) WHERE `assigned_by_user_id` IS NOT NULL"
        ),
        ManagedPartialIndexSpec(
            name = "idx_c8_qc_findings_resolved_by",
            tableName = "quality_check_findings",
            createSql = "CREATE INDEX `idx_c8_qc_findings_resolved_by` ON `quality_check_findings` (`business_id`, `resolved_by_user_id`) WHERE `resolved_by_user_id` IS NOT NULL"
        ),
        ManagedPartialIndexSpec(
            name = "idx_c13_incidents_order_item",
            tableName = "incidents",
            createSql = "CREATE INDEX `idx_c13_incidents_order_item` ON `incidents` (`business_id`, `order_id`, `order_item_id`) WHERE `order_item_id` IS NOT NULL"
        ),
        ManagedPartialIndexSpec(
            name = "idx_c13_incidents_assigned_to",
            tableName = "incidents",
            createSql = "CREATE INDEX `idx_c13_incidents_assigned_to` ON `incidents` (`business_id`, `assigned_to_user_id`) WHERE `assigned_to_user_id` IS NOT NULL"
        ),
        ManagedPartialIndexSpec(
            name = "idx_c13_incidents_resolved_by",
            tableName = "incidents",
            createSql = "CREATE INDEX `idx_c13_incidents_resolved_by` ON `incidents` (`business_id`, `resolved_by_user_id`) WHERE `resolved_by_user_id` IS NOT NULL"
        ),
        ManagedPartialIndexSpec(
            name = "idx_c14_incident_events_performed_by",
            tableName = "incident_events",
            createSql = "CREATE INDEX `idx_c14_incident_events_performed_by` ON `incident_events` (`business_id`, `performed_by_user_id`) WHERE `performed_by_user_id` IS NOT NULL"
        ),
        ManagedPartialIndexSpec(
            name = "idx_c15_rework_jobs_incident",
            tableName = "rework_jobs",
            createSql = "CREATE INDEX `idx_c15_rework_jobs_incident` ON `rework_jobs` (`business_id`, `order_id`, `incident_id`) WHERE `incident_id` IS NOT NULL"
        ),
        ManagedPartialIndexSpec(
            name = "idx_c15_rework_jobs_source_qc",
            tableName = "rework_jobs",
            createSql = "CREATE INDEX `idx_c15_rework_jobs_source_qc` ON `rework_jobs` (`business_id`, `order_id`, `order_item_id`, `source_quality_check_id`) WHERE `source_quality_check_id` IS NOT NULL"
        ),
        ManagedPartialIndexSpec(
            name = "idx_c15_rework_jobs_assigned_to",
            tableName = "rework_jobs",
            createSql = "CREATE INDEX `idx_c15_rework_jobs_assigned_to` ON `rework_jobs` (`business_id`, `assigned_to_user_id`) WHERE `assigned_to_user_id` IS NOT NULL"
        )
    )

    val canonicalTriggerSpecs: List<ManagedTriggerSpec> = listOf(
        // C1: production_workflows
        ManagedTriggerSpec(
            name = "trg_c1_workflows_validate_insert",
            tableName = "production_workflows",
            createSql = """
                CREATE TRIGGER `trg_c1_workflows_validate_insert`
                BEFORE INSERT ON `production_workflows`
                BEGIN
                  SELECT CASE WHEN trim(NEW.`id`) = '' OR trim(NEW.`name`) = ''
                    THEN RAISE(ABORT, 'C1 id and name must not be blank') END;
                  SELECT CASE WHEN NEW.`workflow_type` NOT IN ('SIMPLE', 'MEDIUM', 'DETAILED', 'CUSTOM')
                    OR NEW.`is_default` NOT IN (0, 1)
                    OR NEW.`status` NOT IN ('ACTIVE', 'INACTIVE')
                    THEN RAISE(ABORT, 'C1 invalid workflow_type, is_default, or status') END;
                  SELECT CASE WHEN typeof(NEW.`version_number`) <> 'integer' OR NEW.`version_number` <= 0
                    THEN RAISE(ABORT, 'C1 version_number must be positive INTEGER') END;
                  SELECT CASE WHEN typeof(NEW.`created_at`) <> 'integer' OR NEW.`created_at` < 0
                    OR typeof(NEW.`updated_at`) <> 'integer' OR NEW.`updated_at` < NEW.`created_at`
                    THEN RAISE(ABORT, 'C1 invalid workflow timestamps') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_c1_workflows_validate_update",
            tableName = "production_workflows",
            createSql = """
                CREATE TRIGGER `trg_c1_workflows_validate_update`
                BEFORE UPDATE ON `production_workflows`
                BEGIN
                  SELECT CASE WHEN NEW.`id` <> OLD.`id`
                    OR NEW.`business_id` <> OLD.`business_id`
                    OR NEW.`workflow_type` <> OLD.`workflow_type`
                    OR NEW.`version_number` <> OLD.`version_number`
                    OR NEW.`created_at` <> OLD.`created_at`
                    THEN RAISE(ABORT, 'C1 workflow identity, workflow_type, version_number, and created_at are immutable') END;
                  SELECT CASE WHEN NEW.`name` <> OLD.`name` AND EXISTS (
                    SELECT 1 FROM `order_item_production_stages` s
                    WHERE s.`business_id` = OLD.`business_id`
                      AND s.`workflow_id` = OLD.`id`
                  ) THEN RAISE(ABORT, 'C1 referenced workflow name cannot be modified in place') END;
                  SELECT CASE WHEN trim(NEW.`name`) = ''
                    OR NEW.`is_default` NOT IN (0, 1)
                    OR NEW.`status` NOT IN ('ACTIVE', 'INACTIVE')
                    THEN RAISE(ABORT, 'C1 invalid workflow name, is_default, or status') END;
                  SELECT CASE WHEN typeof(NEW.`updated_at`) <> 'integer' OR NEW.`updated_at` < OLD.`created_at`
                    THEN RAISE(ABORT, 'C1 invalid updated_at') END;
                END
            """.trimIndent()
        ),

        // C2: production_stages
        ManagedTriggerSpec(
            name = "trg_c2_stages_validate_insert",
            tableName = "production_stages",
            createSql = """
                CREATE TRIGGER `trg_c2_stages_validate_insert`
                BEFORE INSERT ON `production_stages`
                BEGIN
                  SELECT CASE WHEN trim(NEW.`id`) = ''
                    OR trim(NEW.`stage_code`) = ''
                    OR trim(NEW.`stage_name`) = ''
                    THEN RAISE(ABORT, 'C2 id, stage_code, and stage_name must not be blank') END;
                  SELECT CASE WHEN typeof(NEW.`sequence_number`) <> 'integer' OR NEW.`sequence_number` <= 0
                    OR NEW.`is_required` NOT IN (0, 1)
                    OR NEW.`is_active` NOT IN (0, 1)
                    THEN RAISE(ABORT, 'C2 invalid sequence_number or boolean flags') END;
                  SELECT CASE WHEN NEW.`stage_code` = 'HANDED_OVER'
                    AND (NEW.`is_required` <> 1 OR NEW.`is_active` <> 1)
                    THEN RAISE(ABORT, 'C2 HANDED_OVER stage must be required and active') END;
                  SELECT CASE WHEN typeof(NEW.`created_at`) <> 'integer' OR NEW.`created_at` < 0
                    THEN RAISE(ABORT, 'C2 invalid created_at') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_c2_stages_validate_update",
            tableName = "production_stages",
            createSql = """
                CREATE TRIGGER `trg_c2_stages_validate_update`
                BEFORE UPDATE ON `production_stages`
                BEGIN
                  SELECT CASE WHEN NEW.`id` <> OLD.`id`
                    OR NEW.`business_id` <> OLD.`business_id`
                    OR NEW.`workflow_id` <> OLD.`workflow_id`
                    OR NEW.`stage_code` <> OLD.`stage_code`
                    OR NEW.`created_at` <> OLD.`created_at`
                    THEN RAISE(ABORT, 'C2 stage identity, stage_code, and created_at are immutable') END;
                  SELECT CASE WHEN OLD.`stage_code` = 'HANDED_OVER'
                    AND (NEW.`is_required` <> 1 OR NEW.`is_active` <> 1)
                    THEN RAISE(ABORT, 'C2 HANDED_OVER stage cannot be disabled or optional') END;
                  SELECT CASE WHEN (
                    NEW.`stage_name` <> OLD.`stage_name`
                    OR NEW.`sequence_number` <> OLD.`sequence_number`
                    OR NEW.`is_required` <> OLD.`is_required`
                  ) AND EXISTS (
                    SELECT 1 FROM `order_item_production_stages` s
                    WHERE s.`business_id` = OLD.`business_id`
                      AND s.`workflow_id` = OLD.`workflow_id`
                      AND s.`production_stage_id` = OLD.`id`
                  ) THEN RAISE(ABORT, 'C2 snapshot-referenced stage attributes cannot be modified in place') END;
                  SELECT CASE WHEN trim(NEW.`stage_name`) = ''
                    OR typeof(NEW.`sequence_number`) <> 'integer' OR NEW.`sequence_number` <= 0
                    OR NEW.`is_required` NOT IN (0, 1)
                    OR NEW.`is_active` NOT IN (0, 1)
                    THEN RAISE(ABORT, 'C2 invalid stage_name, sequence_number, or boolean flags') END;
                END
            """.trimIndent()
        ),

        // C3: order_item_production_stages
        ManagedTriggerSpec(
            name = "trg_c3_order_item_stages_validate_insert",
            tableName = "order_item_production_stages",
            createSql = """
                CREATE TRIGGER `trg_c3_order_item_stages_validate_insert`
                BEFORE INSERT ON `order_item_production_stages`
                BEGIN
                  SELECT CASE WHEN trim(NEW.`id`) = ''
                    OR trim(NEW.`stage_code_snapshot`) = ''
                    OR trim(NEW.`stage_name_snapshot`) = ''
                    THEN RAISE(ABORT, 'C3 id and snapshot labels must not be blank') END;
                  SELECT CASE WHEN typeof(NEW.`workflow_version`) <> 'integer' OR NEW.`workflow_version` <= 0
                    OR typeof(NEW.`sequence_number`) <> 'integer' OR NEW.`sequence_number` <= 0
                    OR NEW.`is_required_snapshot` NOT IN (0, 1)
                    THEN RAISE(ABORT, 'C3 invalid workflow_version, sequence_number, or is_required_snapshot') END;
                  SELECT CASE WHEN NEW.`status` NOT IN ('PENDING', 'IN_PROGRESS', 'COMPLETED', 'SKIPPED')
                    THEN RAISE(ABORT, 'C3 invalid stage status') END;
                  SELECT CASE WHEN typeof(NEW.`updated_at`) <> 'integer' OR NEW.`updated_at` < 0
                    THEN RAISE(ABORT, 'C3 invalid updated_at') END;
                  SELECT CASE WHEN (NEW.`status` = 'PENDING' AND (NEW.`started_at` IS NOT NULL OR NEW.`completed_at` IS NOT NULL))
                    OR (NEW.`status` = 'IN_PROGRESS' AND (NEW.`started_at` IS NULL OR typeof(NEW.`started_at`) <> 'integer' OR NEW.`started_at` < 0 OR NEW.`completed_at` IS NOT NULL))
                    OR (NEW.`status` = 'COMPLETED' AND (NEW.`started_at` IS NULL OR typeof(NEW.`started_at`) <> 'integer' OR NEW.`started_at` < 0 OR NEW.`completed_at` IS NULL OR typeof(NEW.`completed_at`) <> 'integer' OR NEW.`completed_at` < NEW.`started_at`))
                    OR (NEW.`status` = 'SKIPPED' AND (NEW.`started_at` IS NOT NULL OR NEW.`completed_at` IS NOT NULL))
                    THEN RAISE(ABORT, 'C3 stage status/timestamp lifecycle invariant violated') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_c3_order_item_stages_validate_update",
            tableName = "order_item_production_stages",
            createSql = """
                CREATE TRIGGER `trg_c3_order_item_stages_validate_update`
                BEFORE UPDATE ON `order_item_production_stages`
                BEGIN
                  SELECT CASE WHEN NEW.`id` <> OLD.`id`
                    OR NEW.`business_id` <> OLD.`business_id`
                    OR NEW.`order_id` <> OLD.`order_id`
                    OR NEW.`order_item_id` <> OLD.`order_item_id`
                    OR NEW.`production_stage_id` <> OLD.`production_stage_id`
                    OR NEW.`workflow_id` <> OLD.`workflow_id`
                    OR NEW.`workflow_version` <> OLD.`workflow_version`
                    OR NEW.`stage_code_snapshot` <> OLD.`stage_code_snapshot`
                    OR NEW.`stage_name_snapshot` <> OLD.`stage_name_snapshot`
                    OR NEW.`sequence_number` <> OLD.`sequence_number`
                    OR NEW.`is_required_snapshot` <> OLD.`is_required_snapshot`
                    THEN RAISE(ABORT, 'C3 snapshot identity, labels, sequence, and required flag are immutable') END;
                  SELECT CASE WHEN NEW.`status` NOT IN ('PENDING', 'IN_PROGRESS', 'COMPLETED', 'SKIPPED')
                    THEN RAISE(ABORT, 'C3 invalid stage status') END;
                  SELECT CASE WHEN NOT (
                    (OLD.`status` = 'PENDING' AND NEW.`status` IN ('PENDING', 'IN_PROGRESS', 'SKIPPED'))
                    OR (OLD.`status` = 'IN_PROGRESS' AND NEW.`status` IN ('IN_PROGRESS', 'COMPLETED'))
                    OR (OLD.`status` = 'COMPLETED' AND NEW.`status` IN ('COMPLETED', 'IN_PROGRESS'))
                    OR (OLD.`status` = 'SKIPPED' AND NEW.`status` = 'SKIPPED')
                  ) THEN RAISE(ABORT, 'C3 forbidden stage status transition') END;
                  SELECT CASE WHEN typeof(NEW.`updated_at`) <> 'integer' OR NEW.`updated_at` < 0
                    THEN RAISE(ABORT, 'C3 invalid updated_at') END;
                  SELECT CASE WHEN (NEW.`status` = 'PENDING' AND (NEW.`started_at` IS NOT NULL OR NEW.`completed_at` IS NOT NULL))
                    OR (NEW.`status` = 'IN_PROGRESS' AND (NEW.`started_at` IS NULL OR typeof(NEW.`started_at`) <> 'integer' OR NEW.`started_at` < 0 OR NEW.`completed_at` IS NOT NULL))
                    OR (NEW.`status` = 'COMPLETED' AND (NEW.`started_at` IS NULL OR typeof(NEW.`started_at`) <> 'integer' OR NEW.`started_at` < 0 OR NEW.`completed_at` IS NULL OR typeof(NEW.`completed_at`) <> 'integer' OR NEW.`completed_at` < NEW.`started_at`))
                    OR (NEW.`status` = 'SKIPPED' AND (NEW.`started_at` IS NOT NULL OR NEW.`completed_at` IS NOT NULL))
                    THEN RAISE(ABORT, 'C3 stage status/timestamp lifecycle invariant violated') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_c3_order_item_stages_no_delete",
            tableName = "order_item_production_stages",
            createSql = """
                CREATE TRIGGER `trg_c3_order_item_stages_no_delete`
                BEFORE DELETE ON `order_item_production_stages`
                BEGIN
                  SELECT RAISE(ABORT, 'C3 order_item_production_stages snapshots cannot be deleted');
                END
            """.trimIndent()
        ),

        // C4: production_stage_events
        ManagedTriggerSpec(
            name = "trg_c4_stage_events_validate_insert",
            tableName = "production_stage_events",
            createSql = """
                CREATE TRIGGER `trg_c4_stage_events_validate_insert`
                BEFORE INSERT ON `production_stage_events`
                BEGIN
                  SELECT CASE WHEN trim(NEW.`id`) = ''
                    THEN RAISE(ABORT, 'C4 id must not be blank') END;
                  SELECT CASE WHEN NEW.`event_type` NOT IN ('STARTED', 'COMPLETED', 'SKIPPED', 'REOPENED')
                    OR NEW.`new_status` NOT IN ('PENDING', 'IN_PROGRESS', 'COMPLETED', 'SKIPPED')
                    OR (NEW.`previous_status` IS NOT NULL AND NEW.`previous_status` NOT IN ('PENDING', 'IN_PROGRESS', 'COMPLETED', 'SKIPPED'))
                    THEN RAISE(ABORT, 'C4 invalid event_type or stage status') END;
                  SELECT CASE WHEN (NEW.`event_type` = 'STARTED' AND (NEW.`new_status` <> 'IN_PROGRESS' OR (NEW.`previous_status` IS NOT NULL AND NEW.`previous_status` <> 'PENDING')))
                    OR (NEW.`event_type` = 'COMPLETED' AND (NEW.`new_status` <> 'COMPLETED' OR (NEW.`previous_status` IS NOT NULL AND NEW.`previous_status` <> 'IN_PROGRESS')))
                    OR (NEW.`event_type` = 'SKIPPED' AND (NEW.`new_status` <> 'SKIPPED' OR (NEW.`previous_status` IS NOT NULL AND NEW.`previous_status` <> 'PENDING')))
                    OR (NEW.`event_type` = 'REOPENED' AND (NEW.`new_status` <> 'IN_PROGRESS' OR NEW.`previous_status` IS NULL OR NEW.`previous_status` <> 'COMPLETED'))
                    THEN RAISE(ABORT, 'C4 event_type inconsistent with previous_status/new_status') END;
                  SELECT CASE WHEN typeof(NEW.`created_at`) <> 'integer' OR NEW.`created_at` < 0
                    THEN RAISE(ABORT, 'C4 invalid created_at') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_c4_stage_events_no_update",
            tableName = "production_stage_events",
            createSql = """
                CREATE TRIGGER `trg_c4_stage_events_no_update`
                BEFORE UPDATE ON `production_stage_events`
                BEGIN
                  SELECT RAISE(ABORT, 'C4 production_stage_events is append-only');
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_c4_stage_events_no_delete",
            tableName = "production_stage_events",
            createSql = """
                CREATE TRIGGER `trg_c4_stage_events_no_delete`
                BEFORE DELETE ON `production_stage_events`
                BEGIN
                  SELECT RAISE(ABORT, 'C4 production_stage_events is append-only');
                END
            """.trimIndent()
        ),

        // C5: tasks
        ManagedTriggerSpec(
            name = "trg_c5_tasks_validate_insert",
            tableName = "tasks",
            createSql = """
                CREATE TRIGGER `trg_c5_tasks_validate_insert`
                BEFORE INSERT ON `tasks`
                BEGIN
                  SELECT CASE WHEN trim(NEW.`id`) = ''
                    OR trim(NEW.`task_code`) = ''
                    OR trim(NEW.`idempotency_key`) = ''
                    OR trim(NEW.`title`) = ''
                    THEN RAISE(ABORT, 'C5 id, task_code, idempotency_key, and title must not be blank') END;
                  SELECT CASE WHEN length(NEW.`payload_hash`) <> 64 OR NEW.`payload_hash` GLOB '*[^0-9a-f]*'
                    THEN RAISE(ABORT, 'C5 payload_hash must be 64-char lowercase hex') END;
                  SELECT CASE WHEN NEW.`task_type` NOT IN ('PRODUCTION', 'QC', 'HANDOVER', 'FOLLOW_UP', 'OTHER')
                    OR NEW.`task_scope` NOT IN ('GENERAL', 'ORDER', 'ORDER_ITEM', 'PRODUCTION_STAGE', 'INCIDENT')
                    OR NEW.`priority` NOT IN ('LOW', 'NORMAL', 'HIGH', 'URGENT')
                    OR NEW.`status` NOT IN ('PENDING', 'IN_PROGRESS', 'COMPLETED', 'CANCELLED')
                    THEN RAISE(ABORT, 'C5 invalid task_type, task_scope, priority, or status') END;
                  SELECT CASE WHEN (NEW.`task_scope` = 'GENERAL' AND (NEW.`order_id` IS NOT NULL OR NEW.`order_item_id` IS NOT NULL OR NEW.`order_item_production_stage_id` IS NOT NULL OR NEW.`incident_id` IS NOT NULL))
                    OR (NEW.`task_scope` = 'ORDER' AND (NEW.`order_id` IS NULL OR NEW.`order_item_id` IS NOT NULL OR NEW.`order_item_production_stage_id` IS NOT NULL OR NEW.`incident_id` IS NOT NULL))
                    OR (NEW.`task_scope` = 'ORDER_ITEM' AND (NEW.`order_id` IS NOT NULL OR NEW.`order_item_id` IS NULL OR NEW.`order_item_production_stage_id` IS NOT NULL OR NEW.`incident_id` IS NOT NULL))
                    OR (NEW.`task_scope` = 'PRODUCTION_STAGE' AND (NEW.`order_id` IS NOT NULL OR NEW.`order_item_id` IS NOT NULL OR NEW.`order_item_production_stage_id` IS NULL OR NEW.`incident_id` IS NOT NULL))
                    OR (NEW.`task_scope` = 'INCIDENT' AND (NEW.`order_id` IS NOT NULL OR NEW.`order_item_id` IS NOT NULL OR NEW.`order_item_production_stage_id` IS NOT NULL OR NEW.`incident_id` IS NULL))
                    THEN RAISE(ABORT, 'C5 task_scope requires exclusive target FK') END;
                  SELECT CASE WHEN typeof(NEW.`created_at`) <> 'integer' OR NEW.`created_at` < 0
                    OR typeof(NEW.`updated_at`) <> 'integer' OR NEW.`updated_at` < NEW.`created_at`
                    OR (NEW.`due_at` IS NOT NULL AND (typeof(NEW.`due_at`) <> 'integer' OR NEW.`due_at` < 0))
                    OR (NEW.`status` = 'COMPLETED' AND (NEW.`completed_at` IS NULL OR typeof(NEW.`completed_at`) <> 'integer' OR NEW.`completed_at` < NEW.`created_at`))
                    OR (NEW.`status` <> 'COMPLETED' AND NEW.`completed_at` IS NOT NULL)
                    THEN RAISE(ABORT, 'C5 invalid task timestamps or completed_at state') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_c5_tasks_validate_update",
            tableName = "tasks",
            createSql = """
                CREATE TRIGGER `trg_c5_tasks_validate_update`
                BEFORE UPDATE ON `tasks`
                BEGIN
                  SELECT CASE WHEN NEW.`id` <> OLD.`id`
                    OR NEW.`business_id` <> OLD.`business_id`
                    OR NEW.`task_code` <> OLD.`task_code`
                    OR NEW.`idempotency_key` <> OLD.`idempotency_key`
                    OR NEW.`payload_hash` <> OLD.`payload_hash`
                    OR NEW.`task_type` <> OLD.`task_type`
                    OR NEW.`task_scope` <> OLD.`task_scope`
                    OR NEW.`order_id` IS NOT OLD.`order_id`
                    OR NEW.`order_item_id` IS NOT OLD.`order_item_id`
                    OR NEW.`order_item_production_stage_id` IS NOT OLD.`order_item_production_stage_id`
                    OR NEW.`incident_id` IS NOT OLD.`incident_id`
                    OR NEW.`created_by_user_id` IS NOT OLD.`created_by_user_id`
                    OR NEW.`created_at` <> OLD.`created_at`
                    THEN RAISE(ABORT, 'C5 task identity, idempotency, target scope, creator, and created_at are immutable') END;
                  SELECT CASE WHEN trim(NEW.`title`) = ''
                    OR NEW.`priority` NOT IN ('LOW', 'NORMAL', 'HIGH', 'URGENT')
                    OR NEW.`status` NOT IN ('PENDING', 'IN_PROGRESS', 'COMPLETED', 'CANCELLED')
                    THEN RAISE(ABORT, 'C5 invalid task title, priority, or status') END;
                  SELECT CASE WHEN OLD.`status` IN ('COMPLETED', 'CANCELLED') AND NEW.`status` <> OLD.`status`
                    THEN RAISE(ABORT, 'C5 terminal task status cannot be reopened') END;
                  SELECT CASE WHEN typeof(NEW.`updated_at`) <> 'integer' OR NEW.`updated_at` < OLD.`created_at`
                    OR (NEW.`due_at` IS NOT NULL AND (typeof(NEW.`due_at`) <> 'integer' OR NEW.`due_at` < 0))
                    OR (NEW.`status` = 'COMPLETED' AND (NEW.`completed_at` IS NULL OR typeof(NEW.`completed_at`) <> 'integer' OR NEW.`completed_at` < OLD.`created_at`))
                    OR (NEW.`status` <> 'COMPLETED' AND NEW.`completed_at` IS NOT NULL)
                    THEN RAISE(ABORT, 'C5 invalid task timestamps or completed_at state') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_c5_tasks_no_delete",
            tableName = "tasks",
            createSql = """
                CREATE TRIGGER `trg_c5_tasks_no_delete`
                BEFORE DELETE ON `tasks`
                BEGIN
                  SELECT RAISE(ABORT, 'C5 tasks cannot be deleted');
                END
            """.trimIndent()
        ),

        // C6: task_assignees
        ManagedTriggerSpec(
            name = "trg_c6_task_assignees_validate_insert",
            tableName = "task_assignees",
            createSql = """
                CREATE TRIGGER `trg_c6_task_assignees_validate_insert`
                BEFORE INSERT ON `task_assignees`
                BEGIN
                  SELECT CASE WHEN trim(NEW.`id`) = ''
                    THEN RAISE(ABORT, 'C6 id must not be blank') END;
                  SELECT CASE WHEN NEW.`status` NOT IN ('ACTIVE', 'COMPLETED', 'REMOVED')
                    THEN RAISE(ABORT, 'C6 invalid assignee status') END;
                  SELECT CASE WHEN typeof(NEW.`assigned_at`) <> 'integer' OR NEW.`assigned_at` < 0
                    OR (NEW.`status` = 'ACTIVE' AND NEW.`unassigned_at` IS NOT NULL)
                    OR (NEW.`status` = 'REMOVED' AND (NEW.`unassigned_at` IS NULL OR typeof(NEW.`unassigned_at`) <> 'integer' OR NEW.`unassigned_at` < NEW.`assigned_at`))
                    OR (NEW.`status` = 'COMPLETED' AND NEW.`unassigned_at` IS NOT NULL AND (typeof(NEW.`unassigned_at`) <> 'integer' OR NEW.`unassigned_at` < NEW.`assigned_at`))
                    THEN RAISE(ABORT, 'C6 invalid assigned_at or unassigned_at invariant') END;
                  SELECT CASE WHEN NEW.`status` = 'ACTIVE' AND NOT EXISTS (
                    SELECT 1 FROM `users` u
                    WHERE u.`business_id` = NEW.`business_id`
                      AND u.`id` = NEW.`user_id`
                      AND u.`status` = 'ACTIVE'
                  ) THEN RAISE(ABORT, 'C6 ACTIVE assignee must be an ACTIVE user in the same business') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_c6_task_assignees_validate_update",
            tableName = "task_assignees",
            createSql = """
                CREATE TRIGGER `trg_c6_task_assignees_validate_update`
                BEFORE UPDATE ON `task_assignees`
                BEGIN
                  SELECT CASE WHEN NEW.`id` <> OLD.`id`
                    OR NEW.`business_id` <> OLD.`business_id`
                    OR NEW.`task_id` <> OLD.`task_id`
                    OR NEW.`user_id` <> OLD.`user_id`
                    OR NEW.`assigned_by_user_id` IS NOT OLD.`assigned_by_user_id`
                    OR NEW.`assigned_at` <> OLD.`assigned_at`
                    THEN RAISE(ABORT, 'C6 task_assignee identity, task_id, user_id, assigned_by, and assigned_at are immutable') END;
                  SELECT CASE WHEN NEW.`status` NOT IN ('ACTIVE', 'COMPLETED', 'REMOVED')
                    THEN RAISE(ABORT, 'C6 invalid assignee status') END;
                  SELECT CASE WHEN OLD.`status` IN ('COMPLETED', 'REMOVED') AND NEW.`status` <> OLD.`status`
                    THEN RAISE(ABORT, 'C6 terminal assignee status cannot revert') END;
                  SELECT CASE WHEN (NEW.`status` = 'ACTIVE' AND NEW.`unassigned_at` IS NOT NULL)
                    OR (NEW.`status` = 'REMOVED' AND (NEW.`unassigned_at` IS NULL OR typeof(NEW.`unassigned_at`) <> 'integer' OR NEW.`unassigned_at` < OLD.`assigned_at`))
                    OR (NEW.`status` = 'COMPLETED' AND NEW.`unassigned_at` IS NOT NULL AND (typeof(NEW.`unassigned_at`) <> 'integer' OR NEW.`unassigned_at` < OLD.`assigned_at`))
                    THEN RAISE(ABORT, 'C6 invalid assigned_at or unassigned_at invariant') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_c6_task_assignees_no_delete",
            tableName = "task_assignees",
            createSql = """
                CREATE TRIGGER `trg_c6_task_assignees_no_delete`
                BEFORE DELETE ON `task_assignees`
                BEGIN
                  SELECT RAISE(ABORT, 'C6 task_assignees history cannot be deleted');
                END
            """.trimIndent()
        ),

        // C7: quality_checks
        ManagedTriggerSpec(
            name = "trg_c7_quality_checks_validate_insert",
            tableName = "quality_checks",
            createSql = """
                CREATE TRIGGER `trg_c7_quality_checks_validate_insert`
                BEFORE INSERT ON `quality_checks`
                BEGIN
                  SELECT CASE WHEN trim(NEW.`id`) = '' OR trim(NEW.`idempotency_key`) = ''
                    THEN RAISE(ABORT, 'C7 id and idempotency_key must not be blank') END;
                  SELECT CASE WHEN length(NEW.`payload_hash`) <> 64 OR NEW.`payload_hash` GLOB '*[^0-9a-f]*'
                    THEN RAISE(ABORT, 'C7 payload_hash must be 64-char lowercase hex') END;
                  SELECT CASE WHEN typeof(NEW.`attempt_number`) <> 'integer' OR NEW.`attempt_number` <= 0
                    OR NEW.`check_status` NOT IN ('PASS', 'FAIL')
                    THEN RAISE(ABORT, 'C7 invalid attempt_number or check_status') END;
                  SELECT CASE WHEN NEW.`attempt_number` <> (
                    SELECT COALESCE(MAX(q.`attempt_number`), 0) + 1
                    FROM `quality_checks` q
                    WHERE q.`business_id` = NEW.`business_id`
                      AND q.`order_item_id` = NEW.`order_item_id`
                  ) THEN RAISE(ABORT, 'C7 attempt_number must advance sequentially from 1 per order item') END;
                  SELECT CASE WHEN typeof(NEW.`checked_at`) <> 'integer' OR NEW.`checked_at` < 0
                    OR typeof(NEW.`created_at`) <> 'integer' OR NEW.`created_at` < 0
                    THEN RAISE(ABORT, 'C7 invalid checked_at or created_at') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_c7_quality_checks_no_update",
            tableName = "quality_checks",
            createSql = """
                CREATE TRIGGER `trg_c7_quality_checks_no_update`
                BEFORE UPDATE ON `quality_checks`
                BEGIN
                  SELECT RAISE(ABORT, 'C7 quality_checks attempts are immutable');
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_c7_quality_checks_no_delete",
            tableName = "quality_checks",
            createSql = """
                CREATE TRIGGER `trg_c7_quality_checks_no_delete`
                BEFORE DELETE ON `quality_checks`
                BEGIN
                  SELECT RAISE(ABORT, 'C7 quality_checks attempts cannot be deleted');
                END
            """.trimIndent()
        ),

        // C8: quality_check_findings
        ManagedTriggerSpec(
            name = "trg_c8_qc_findings_validate_insert",
            tableName = "quality_check_findings",
            createSql = """
                CREATE TRIGGER `trg_c8_qc_findings_validate_insert`
                BEFORE INSERT ON `quality_check_findings`
                BEGIN
                  SELECT CASE WHEN trim(NEW.`id`) = ''
                    OR trim(NEW.`finding_code`) = ''
                    OR trim(NEW.`description`) = ''
                    THEN RAISE(ABORT, 'C8 id, finding_code, and description must not be blank') END;
                  SELECT CASE WHEN NEW.`finding_type` NOT IN ('STAIN', 'DAMAGE', 'COLOR', 'ODOR', 'OTHER')
                    OR NEW.`severity` NOT IN ('LOW', 'MEDIUM', 'HIGH')
                    OR NEW.`resolution_status` NOT IN ('OPEN', 'RESOLVED', 'ACCEPTED')
                    THEN RAISE(ABORT, 'C8 invalid finding_type, severity, or resolution_status') END;
                  SELECT CASE WHEN typeof(NEW.`created_at`) <> 'integer' OR NEW.`created_at` < 0
                    OR (NEW.`resolution_status` = 'OPEN' AND (NEW.`resolved_by_user_id` IS NOT NULL OR NEW.`resolved_at` IS NOT NULL))
                    OR (NEW.`resolution_status` IN ('RESOLVED', 'ACCEPTED') AND (NEW.`resolved_by_user_id` IS NULL OR NEW.`resolved_at` IS NULL OR typeof(NEW.`resolved_at`) <> 'integer' OR NEW.`resolved_at` < NEW.`created_at`))
                    THEN RAISE(ABORT, 'C8 invalid finding timestamps or resolution actor/time invariant') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_c8_qc_findings_validate_update",
            tableName = "quality_check_findings",
            createSql = """
                CREATE TRIGGER `trg_c8_qc_findings_validate_update`
                BEFORE UPDATE ON `quality_check_findings`
                BEGIN
                  SELECT CASE WHEN NEW.`id` <> OLD.`id`
                    OR NEW.`business_id` <> OLD.`business_id`
                    OR NEW.`quality_check_id` <> OLD.`quality_check_id`
                    OR NEW.`finding_code` <> OLD.`finding_code`
                    OR NEW.`finding_type` <> OLD.`finding_type`
                    OR NEW.`description` <> OLD.`description`
                    OR NEW.`severity` <> OLD.`severity`
                    OR NEW.`created_at` <> OLD.`created_at`
                    THEN RAISE(ABORT, 'C8 finding identity, classification, description, severity, and created_at are immutable') END;
                  SELECT CASE WHEN NEW.`resolution_status` NOT IN ('OPEN', 'RESOLVED', 'ACCEPTED')
                    THEN RAISE(ABORT, 'C8 invalid resolution_status') END;
                  SELECT CASE WHEN OLD.`resolution_status` IN ('RESOLVED', 'ACCEPTED') AND NEW.`resolution_status` = 'OPEN'
                    THEN RAISE(ABORT, 'C8 resolved or accepted finding cannot revert to OPEN') END;
                  SELECT CASE WHEN (NEW.`resolution_status` = 'OPEN' AND (NEW.`resolved_by_user_id` IS NOT NULL OR NEW.`resolved_at` IS NOT NULL))
                    OR (NEW.`resolution_status` IN ('RESOLVED', 'ACCEPTED') AND (NEW.`resolved_by_user_id` IS NULL OR NEW.`resolved_at` IS NULL OR typeof(NEW.`resolved_at`) <> 'integer' OR NEW.`resolved_at` < OLD.`created_at`))
                    THEN RAISE(ABORT, 'C8 invalid finding resolution actor/time invariant') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_c8_qc_findings_no_delete",
            tableName = "quality_check_findings",
            createSql = """
                CREATE TRIGGER `trg_c8_qc_findings_no_delete`
                BEFORE DELETE ON `quality_check_findings`
                BEGIN
                  SELECT RAISE(ABORT, 'C8 quality_check_findings cannot be deleted');
                END
            """.trimIndent()
        ),

        // C11: order_handovers
        ManagedTriggerSpec(
            name = "trg_c11_order_handovers_validate_insert",
            tableName = "order_handovers",
            createSql = """
                CREATE TRIGGER `trg_c11_order_handovers_validate_insert`
                BEFORE INSERT ON `order_handovers`
                BEGIN
                  SELECT CASE WHEN trim(NEW.`id`) = '' OR trim(NEW.`idempotency_key`) = ''
                    THEN RAISE(ABORT, 'C11 id and idempotency_key must not be blank') END;
                  SELECT CASE WHEN length(NEW.`payload_hash`) <> 64 OR NEW.`payload_hash` GLOB '*[^0-9a-f]*'
                    THEN RAISE(ABORT, 'C11 payload_hash must be 64-char lowercase hex') END;
                  SELECT CASE WHEN typeof(NEW.`handover_number`) <> 'integer' OR NEW.`handover_number` <= 0
                    OR NEW.`handover_status` NOT IN ('COMPLETED', 'CANCELLED')
                    OR NEW.`payment_override_used` NOT IN (0, 1)
                    THEN RAISE(ABORT, 'C11 invalid handover_number, handover_status, or payment_override_used') END;
                  SELECT CASE WHEN NEW.`handover_number` <> (
                    SELECT COALESCE(MAX(h.`handover_number`), 0) + 1
                    FROM `order_handovers` h
                    WHERE h.`business_id` = NEW.`business_id`
                      AND h.`order_id` = NEW.`order_id`
                  ) THEN RAISE(ABORT, 'C11 handover_number must advance sequentially from 1 per order') END;
                  SELECT CASE WHEN (NEW.`payment_override_used` = 1 AND (NEW.`override_reason` IS NULL OR trim(NEW.`override_reason`) = ''))
                    OR (NEW.`payment_override_used` = 0 AND NEW.`override_reason` IS NOT NULL)
                    THEN RAISE(ABORT, 'C11 payment_override_used and override_reason invariant violated') END;
                  SELECT CASE WHEN NEW.`payment_override_used` = 1 AND NOT EXISTS (
                    SELECT 1 FROM `users` u
                    WHERE u.`business_id` = NEW.`business_id`
                      AND u.`id` = NEW.`handed_over_by_user_id`
                      AND u.`role` = 'OWNER'
                      AND u.`status` = 'ACTIVE'
                  ) THEN RAISE(ABORT, 'C11 payment override requires an ACTIVE OWNER') END;
                  SELECT CASE WHEN NEW.`handover_status` = 'COMPLETED' AND NEW.`payment_override_used` = 0 AND NOT EXISTS (
                    SELECT 1 FROM `orders` o
                    WHERE o.`business_id` = NEW.`business_id`
                      AND o.`id` = NEW.`order_id`
                      AND o.`payment_status` = 'PAID'
                      AND o.`order_status` <> 'CANCELLED'
                  ) THEN RAISE(ABORT, 'C11 handover without override requires PAID non-cancelled order') END;
                  SELECT CASE WHEN NEW.`handover_status` = 'COMPLETED' AND NEW.`payment_override_used` = 1 AND NOT EXISTS (
                    SELECT 1 FROM `orders` o
                    WHERE o.`business_id` = NEW.`business_id`
                      AND o.`id` = NEW.`order_id`
                      AND o.`order_status` <> 'CANCELLED'
                  ) THEN RAISE(ABORT, 'C11 handover cannot complete on a CANCELLED order') END;
                  SELECT CASE WHEN typeof(NEW.`handed_over_at`) <> 'integer' OR NEW.`handed_over_at` < 0
                    OR typeof(NEW.`created_at`) <> 'integer' OR NEW.`created_at` < 0
                    THEN RAISE(ABORT, 'C11 invalid handover timestamps') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_c11_order_handovers_validate_update",
            tableName = "order_handovers",
            createSql = """
                CREATE TRIGGER `trg_c11_order_handovers_validate_update`
                BEFORE UPDATE ON `order_handovers`
                BEGIN
                  SELECT CASE WHEN NEW.`id` <> OLD.`id`
                    OR NEW.`business_id` <> OLD.`business_id`
                    OR NEW.`order_id` <> OLD.`order_id`
                    OR NEW.`handover_number` <> OLD.`handover_number`
                    OR NEW.`idempotency_key` <> OLD.`idempotency_key`
                    OR NEW.`payload_hash` <> OLD.`payload_hash`
                    OR NEW.`recipient_name` IS NOT OLD.`recipient_name`
                    OR NEW.`recipient_relation` IS NOT OLD.`recipient_relation`
                    OR NEW.`payment_override_used` <> OLD.`payment_override_used`
                    OR NEW.`override_reason` IS NOT OLD.`override_reason`
                    OR NEW.`handed_over_by_user_id` <> OLD.`handed_over_by_user_id`
                    OR NEW.`handed_over_at` <> OLD.`handed_over_at`
                    OR NEW.`notes` IS NOT OLD.`notes`
                    OR NEW.`created_at` <> OLD.`created_at`
                    THEN RAISE(ABORT, 'C11 order_handovers metadata cannot be mutated after commit') END;
                  SELECT CASE WHEN NEW.`handover_status` NOT IN ('COMPLETED', 'CANCELLED')
                    OR (OLD.`handover_status` = 'CANCELLED' AND NEW.`handover_status` <> 'CANCELLED')
                    THEN RAISE(ABORT, 'C11 invalid or forbidden handover_status transition') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_c11_order_handovers_no_delete",
            tableName = "order_handovers",
            createSql = """
                CREATE TRIGGER `trg_c11_order_handovers_no_delete`
                BEFORE DELETE ON `order_handovers`
                BEGIN
                  SELECT RAISE(ABORT, 'C11 order_handovers records cannot be deleted');
                END
            """.trimIndent()
        ),

        // C12: order_handover_items
        ManagedTriggerSpec(
            name = "trg_c12_handover_items_validate_insert",
            tableName = "order_handover_items",
            createSql = """
                CREATE TRIGGER `trg_c12_handover_items_validate_insert`
                BEFORE INSERT ON `order_handover_items`
                BEGIN
                  SELECT CASE WHEN trim(NEW.`id`) = ''
                    THEN RAISE(ABORT, 'C12 id must not be blank') END;
                  SELECT CASE WHEN typeof(NEW.`quantity_handed_over`) <> 'integer' OR NEW.`quantity_handed_over` <= 0
                    OR typeof(NEW.`created_at`) <> 'integer' OR NEW.`created_at` < 0
                    THEN RAISE(ABORT, 'C12 quantity_handed_over must be positive INTEGER and created_at valid') END;
                  SELECT CASE WHEN NOT EXISTS (
                    SELECT 1 FROM `order_handovers` h
                    WHERE h.`business_id` = NEW.`business_id`
                      AND h.`order_id` = NEW.`order_id`
                      AND h.`id` = NEW.`handover_id`
                      AND h.`handover_status` = 'COMPLETED'
                  ) THEN RAISE(ABORT, 'C12 handover item requires COMPLETED parent order_handovers header') END;
                  SELECT CASE WHEN (
                    SELECT COALESCE(SUM(hi.`quantity_handed_over`), 0)
                    FROM `order_handover_items` hi
                    INNER JOIN `order_handovers` h
                      ON h.`business_id` = hi.`business_id`
                     AND h.`order_id` = hi.`order_id`
                     AND h.`id` = hi.`handover_id`
                    WHERE hi.`business_id` = NEW.`business_id`
                      AND hi.`order_id` = NEW.`order_id`
                      AND hi.`order_item_id` = NEW.`order_item_id`
                      AND h.`handover_status` = 'COMPLETED'
                  ) + NEW.`quantity_handed_over` > (
                    SELECT CASE
                      WHEN oi.`unit_code_snapshot` = 'KG' THEN COALESCE(oi.`actual_weight_grams`, 0)
                      ELSE oi.`quantity`
                    END
                    FROM `order_items` oi
                    WHERE oi.`business_id` = NEW.`business_id`
                      AND oi.`order_id` = NEW.`order_id`
                      AND oi.`id` = NEW.`order_item_id`
                  ) THEN RAISE(ABORT, 'C12 aggregate quantity_handed_over exceeds ordered item limit') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_c12_handover_items_no_update",
            tableName = "order_handover_items",
            createSql = """
                CREATE TRIGGER `trg_c12_handover_items_no_update`
                BEFORE UPDATE ON `order_handover_items`
                BEGIN
                  SELECT RAISE(ABORT, 'C12 order_handover_items is append-only after commit');
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_c12_handover_items_no_delete",
            tableName = "order_handover_items",
            createSql = """
                CREATE TRIGGER `trg_c12_handover_items_no_delete`
                BEFORE DELETE ON `order_handover_items`
                BEGIN
                  SELECT RAISE(ABORT, 'C12 order_handover_items is append-only after commit');
                END
            """.trimIndent()
        ),

        // C13: incidents
        ManagedTriggerSpec(
            name = "trg_c13_incidents_validate_insert",
            tableName = "incidents",
            createSql = """
                CREATE TRIGGER `trg_c13_incidents_validate_insert`
                BEFORE INSERT ON `incidents`
                BEGIN
                  SELECT CASE WHEN trim(NEW.`id`) = ''
                    OR trim(NEW.`incident_number`) = ''
                    OR trim(NEW.`idempotency_key`) = ''
                    OR trim(NEW.`description`) = ''
                    THEN RAISE(ABORT, 'C13 id, incident_number, idempotency_key, and description must not be blank') END;
                  SELECT CASE WHEN length(NEW.`payload_hash`) <> 64 OR NEW.`payload_hash` GLOB '*[^0-9a-f]*'
                    THEN RAISE(ABORT, 'C13 payload_hash must be 64-char lowercase hex') END;
                  SELECT CASE WHEN NEW.`incident_type` NOT IN ('DAMAGE', 'LOST', 'STAIN', 'COLOR_BLEED', 'MISMATCH', 'OTHER')
                    OR NEW.`severity` NOT IN ('LOW', 'MEDIUM', 'HIGH')
                    OR NEW.`status` NOT IN ('OPEN', 'INVESTIGATING', 'RESOLVED', 'CLOSED')
                    THEN RAISE(ABORT, 'C13 invalid incident_type, severity, or status') END;
                  SELECT CASE WHEN typeof(NEW.`created_at`) <> 'integer' OR NEW.`created_at` < 0
                    OR typeof(NEW.`updated_at`) <> 'integer' OR NEW.`updated_at` < NEW.`created_at`
                    THEN RAISE(ABORT, 'C13 invalid incident timestamps') END;
                  SELECT CASE WHEN (NEW.`status` IN ('OPEN', 'INVESTIGATING') AND (NEW.`resolution_summary` IS NOT NULL OR NEW.`resolved_by_user_id` IS NOT NULL OR NEW.`resolved_at` IS NOT NULL))
                    OR (NEW.`status` IN ('RESOLVED', 'CLOSED') AND (NEW.`resolution_summary` IS NULL OR trim(NEW.`resolution_summary`) = '' OR NEW.`resolved_by_user_id` IS NULL OR NEW.`resolved_at` IS NULL OR typeof(NEW.`resolved_at`) <> 'integer' OR NEW.`resolved_at` < NEW.`created_at`))
                    THEN RAISE(ABORT, 'C13 resolution_summary, resolved_by_user_id, and resolved_at invariant violated') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_c13_incidents_validate_update",
            tableName = "incidents",
            createSql = """
                CREATE TRIGGER `trg_c13_incidents_validate_update`
                BEFORE UPDATE ON `incidents`
                BEGIN
                  SELECT CASE WHEN NEW.`id` <> OLD.`id`
                    OR NEW.`business_id` <> OLD.`business_id`
                    OR NEW.`order_id` <> OLD.`order_id`
                    OR NEW.`order_item_id` IS NOT OLD.`order_item_id`
                    OR NEW.`incident_number` <> OLD.`incident_number`
                    OR NEW.`idempotency_key` <> OLD.`idempotency_key`
                    OR NEW.`payload_hash` <> OLD.`payload_hash`
                    OR NEW.`reported_by_user_id` <> OLD.`reported_by_user_id`
                    OR NEW.`created_at` <> OLD.`created_at`
                    THEN RAISE(ABORT, 'C13 incident identity, target, incident_number, idempotency, reporter, and created_at are immutable') END;
                  SELECT CASE WHEN trim(NEW.`description`) = ''
                    OR NEW.`incident_type` NOT IN ('DAMAGE', 'LOST', 'STAIN', 'COLOR_BLEED', 'MISMATCH', 'OTHER')
                    OR NEW.`severity` NOT IN ('LOW', 'MEDIUM', 'HIGH')
                    OR NEW.`status` NOT IN ('OPEN', 'INVESTIGATING', 'RESOLVED', 'CLOSED')
                    THEN RAISE(ABORT, 'C13 invalid description, incident_type, severity, or status') END;
                  SELECT CASE WHEN typeof(NEW.`updated_at`) <> 'integer' OR NEW.`updated_at` < OLD.`created_at`
                    THEN RAISE(ABORT, 'C13 invalid updated_at') END;
                  SELECT CASE WHEN (NEW.`status` IN ('OPEN', 'INVESTIGATING') AND (NEW.`resolution_summary` IS NOT NULL OR NEW.`resolved_by_user_id` IS NOT NULL OR NEW.`resolved_at` IS NOT NULL))
                    OR (NEW.`status` IN ('RESOLVED', 'CLOSED') AND (NEW.`resolution_summary` IS NULL OR trim(NEW.`resolution_summary`) = '' OR NEW.`resolved_by_user_id` IS NULL OR NEW.`resolved_at` IS NULL OR typeof(NEW.`resolved_at`) <> 'integer' OR NEW.`resolved_at` < OLD.`created_at`))
                    THEN RAISE(ABORT, 'C13 resolution_summary, resolved_by_user_id, and resolved_at invariant violated') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_c13_incidents_no_delete",
            tableName = "incidents",
            createSql = """
                CREATE TRIGGER `trg_c13_incidents_no_delete`
                BEFORE DELETE ON `incidents`
                BEGIN
                  SELECT RAISE(ABORT, 'C13 incidents cannot be deleted');
                END
            """.trimIndent()
        ),

        // C14: incident_events
        ManagedTriggerSpec(
            name = "trg_c14_incident_events_validate_insert",
            tableName = "incident_events",
            createSql = """
                CREATE TRIGGER `trg_c14_incident_events_validate_insert`
                BEFORE INSERT ON `incident_events`
                BEGIN
                  SELECT CASE WHEN trim(NEW.`id`) = ''
                    THEN RAISE(ABORT, 'C14 id must not be blank') END;
                  SELECT CASE WHEN NEW.`event_type` NOT IN ('REPORTED', 'ASSIGNED', 'INVESTIGATED', 'DECISION', 'RESOLVED', 'CLOSED', 'REOPENED')
                    OR (NEW.`previous_status` IS NOT NULL AND NEW.`previous_status` NOT IN ('OPEN', 'INVESTIGATING', 'RESOLVED', 'CLOSED'))
                    OR (NEW.`new_status` IS NOT NULL AND NEW.`new_status` NOT IN ('OPEN', 'INVESTIGATING', 'RESOLVED', 'CLOSED'))
                    THEN RAISE(ABORT, 'C14 invalid event_type or incident status') END;
                  SELECT CASE WHEN typeof(NEW.`created_at`) <> 'integer' OR NEW.`created_at` < 0
                    THEN RAISE(ABORT, 'C14 invalid created_at') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_c14_incident_events_no_update",
            tableName = "incident_events",
            createSql = """
                CREATE TRIGGER `trg_c14_incident_events_no_update`
                BEFORE UPDATE ON `incident_events`
                BEGIN
                  SELECT RAISE(ABORT, 'C14 incident_events is append-only');
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_c14_incident_events_no_delete",
            tableName = "incident_events",
            createSql = """
                CREATE TRIGGER `trg_c14_incident_events_no_delete`
                BEFORE DELETE ON `incident_events`
                BEGIN
                  SELECT RAISE(ABORT, 'C14 incident_events is append-only');
                END
            """.trimIndent()
        ),

        // C15: rework_jobs
        ManagedTriggerSpec(
            name = "trg_c15_rework_jobs_validate_insert",
            tableName = "rework_jobs",
            createSql = """
                CREATE TRIGGER `trg_c15_rework_jobs_validate_insert`
                BEFORE INSERT ON `rework_jobs`
                BEGIN
                  SELECT CASE WHEN trim(NEW.`id`) = ''
                    OR trim(NEW.`idempotency_key`) = ''
                    OR trim(NEW.`description`) = ''
                    THEN RAISE(ABORT, 'C15 id, idempotency_key, and description must not be blank') END;
                  SELECT CASE WHEN length(NEW.`payload_hash`) <> 64 OR NEW.`payload_hash` GLOB '*[^0-9a-f]*'
                    THEN RAISE(ABORT, 'C15 payload_hash must be 64-char lowercase hex') END;
                  SELECT CASE WHEN NEW.`rework_type` NOT IN ('REWASH', 'REPROCESS', 'REPAIR', 'OTHER')
                    OR NEW.`status` NOT IN ('PENDING', 'IN_PROGRESS', 'COMPLETED', 'CANCELLED')
                    THEN RAISE(ABORT, 'C15 invalid rework_type or status') END;
                  SELECT CASE WHEN (NEW.`incident_id` IS NULL) = (NEW.`source_quality_check_id` IS NULL)
                    THEN RAISE(ABORT, 'C15 requires exactly one source: incident_id XOR source_quality_check_id') END;
                  SELECT CASE WHEN NEW.`incident_id` IS NOT NULL AND EXISTS (
                    SELECT 1 FROM `incidents` inc
                    WHERE inc.`business_id` = NEW.`business_id`
                      AND inc.`order_id` = NEW.`order_id`
                      AND inc.`id` = NEW.`incident_id`
                      AND inc.`order_item_id` IS NOT NULL
                      AND inc.`order_item_id` <> NEW.`order_item_id`
                  ) THEN RAISE(ABORT, 'C15 item-scoped incident must match rework order_item_id') END;
                  SELECT CASE WHEN typeof(NEW.`created_at`) <> 'integer' OR NEW.`created_at` < 0
                    OR (NEW.`status` = 'COMPLETED' AND (NEW.`completed_at` IS NULL OR typeof(NEW.`completed_at`) <> 'integer' OR NEW.`completed_at` < NEW.`created_at`))
                    OR (NEW.`status` <> 'COMPLETED' AND NEW.`completed_at` IS NOT NULL)
                    THEN RAISE(ABORT, 'C15 invalid rework timestamps or completed_at state') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_c15_rework_jobs_validate_update",
            tableName = "rework_jobs",
            createSql = """
                CREATE TRIGGER `trg_c15_rework_jobs_validate_update`
                BEFORE UPDATE ON `rework_jobs`
                BEGIN
                  SELECT CASE WHEN NEW.`id` <> OLD.`id`
                    OR NEW.`business_id` <> OLD.`business_id`
                    OR NEW.`order_id` <> OLD.`order_id`
                    OR NEW.`order_item_id` <> OLD.`order_item_id`
                    OR NEW.`incident_id` IS NOT OLD.`incident_id`
                    OR NEW.`source_quality_check_id` IS NOT OLD.`source_quality_check_id`
                    OR NEW.`idempotency_key` <> OLD.`idempotency_key`
                    OR NEW.`payload_hash` <> OLD.`payload_hash`
                    OR NEW.`rework_type` <> OLD.`rework_type`
                    OR NEW.`created_by_user_id` <> OLD.`created_by_user_id`
                    OR NEW.`created_at` <> OLD.`created_at`
                    THEN RAISE(ABORT, 'C15 rework identity, sources, idempotency, rework_type, creator, and created_at are immutable') END;
                  SELECT CASE WHEN trim(NEW.`description`) = ''
                    OR NEW.`status` NOT IN ('PENDING', 'IN_PROGRESS', 'COMPLETED', 'CANCELLED')
                    THEN RAISE(ABORT, 'C15 invalid description or status') END;
                  SELECT CASE WHEN OLD.`status` IN ('COMPLETED', 'CANCELLED') AND NEW.`status` <> OLD.`status`
                    THEN RAISE(ABORT, 'C15 terminal rework status cannot be reopened') END;
                  SELECT CASE WHEN (NEW.`status` = 'COMPLETED' AND (NEW.`completed_at` IS NULL OR typeof(NEW.`completed_at`) <> 'integer' OR NEW.`completed_at` < OLD.`created_at`))
                    OR (NEW.`status` <> 'COMPLETED' AND NEW.`completed_at` IS NOT NULL)
                    THEN RAISE(ABORT, 'C15 invalid completed_at state') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_c15_rework_jobs_no_delete",
            tableName = "rework_jobs",
            createSql = """
                CREATE TRIGGER `trg_c15_rework_jobs_no_delete`
                BEFORE DELETE ON `rework_jobs`
                BEGIN
                  SELECT RAISE(ABORT, 'C15 rework_jobs cannot be deleted');
                END
            """.trimIndent()
        )
    )
}
