package com.nizamkhadijah.laundrymanagement.data.local.database

import androidx.sqlite.db.SupportSQLiteDatabase
import com.nizamkhadijah.laundrymanagement.domain.production.CanonicalMediumStage
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionWorkflowStatus
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionWorkflowType
import java.util.UUID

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
        ),

        // C16: order_handover_cancellations
        ManagedTriggerSpec(
            name = "trg_c16_order_handover_cancellations_validate_insert",
            tableName = "order_handover_cancellations",
            createSql = """
                CREATE TRIGGER `trg_c16_order_handover_cancellations_validate_insert`
                BEFORE INSERT ON `order_handover_cancellations`
                BEGIN
                  SELECT CASE WHEN trim(replace(replace(replace(NEW.`id`, char(9), ' '), char(10), ' '), char(13), ' ')) = ''
                    OR trim(replace(replace(replace(NEW.`business_id`, char(9), ' '), char(10), ' '), char(13), ' ')) = ''
                    OR trim(replace(replace(replace(NEW.`handover_id`, char(9), ' '), char(10), ' '), char(13), ' ')) = ''
                    OR trim(replace(replace(replace(NEW.`idempotency_key`, char(9), ' '), char(10), ' '), char(13), ' ')) = ''
                    OR trim(replace(replace(replace(NEW.`reason`, char(9), ' '), char(10), ' '), char(13), ' ')) = ''
                    OR trim(replace(replace(replace(NEW.`cancelled_by_user_id`, char(9), ' '), char(10), ' '), char(13), ' ')) = ''
                    THEN RAISE(ABORT, 'C16 id, business_id, handover_id, idempotency_key, reason, and cancelled_by_user_id must not be blank') END;
                  SELECT CASE WHEN length(NEW.`payload_hash`) <> 64 OR NEW.`payload_hash` GLOB '*[^0-9a-f]*'
                    THEN RAISE(ABORT, 'C16 payload_hash must be 64-char lowercase hex') END;
                  SELECT CASE WHEN typeof(NEW.`created_at`) <> 'integer' OR NEW.`created_at` < 0
                    THEN RAISE(ABORT, 'C16 invalid created_at') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_c16_order_handover_cancellations_no_update",
            tableName = "order_handover_cancellations",
            createSql = """
                CREATE TRIGGER `trg_c16_order_handover_cancellations_no_update`
                BEFORE UPDATE ON `order_handover_cancellations`
                BEGIN
                  SELECT RAISE(ABORT, 'C16 order_handover_cancellations is append-only');
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_c16_order_handover_cancellations_no_delete",
            tableName = "order_handover_cancellations",
            createSql = """
                CREATE TRIGGER `trg_c16_order_handover_cancellations_no_delete`
                BEFORE DELETE ON `order_handover_cancellations`
                BEGIN
                  SELECT RAISE(ABORT, 'C16 order_handover_cancellations is append-only');
                END
            """.trimIndent()
        )
    )

    fun execCreateTablesAndIndexes9To10(db: SupportSQLiteDatabase) {
        // C1: production_workflows (partial unique index ux_c1_workflows_default_active installed by AppDatabase.installCanonicalPartialIndexes)
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `production_workflows` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `name` TEXT NOT NULL,
                `workflow_type` TEXT NOT NULL,
                `description` TEXT,
                `is_default` INTEGER NOT NULL,
                `status` TEXT NOT NULL,
                `version_number` INTEGER NOT NULL,
                `created_at` INTEGER NOT NULL,
                `updated_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `ux_c1_workflows_business_id_id` ON `production_workflows` (`business_id`, `id`)"
        )

        // C2: production_stages
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `production_stages` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `workflow_id` TEXT NOT NULL,
                `stage_code` TEXT NOT NULL,
                `stage_name` TEXT NOT NULL,
                `sequence_number` INTEGER NOT NULL,
                `is_required` INTEGER NOT NULL,
                `is_active` INTEGER NOT NULL,
                `created_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `workflow_id`) REFERENCES `production_workflows`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `ux_c2_stages_business_id_id` ON `production_stages` (`business_id`, `id`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `ux_c2_stages_business_workflow_id` ON `production_stages` (`business_id`, `workflow_id`, `id`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `ux_c2_stages_workflow_stage_code` ON `production_stages` (`business_id`, `workflow_id`, `stage_code`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `ux_c2_stages_workflow_sequence` ON `production_stages` (`business_id`, `workflow_id`, `sequence_number`)"
        )

        // C3: order_item_production_stages
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `order_item_production_stages` (
                `id` TEXT NOT NULL,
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
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `order_id`, `order_item_id`) REFERENCES `order_items`(`business_id`, `order_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `workflow_id`, `production_stage_id`) REFERENCES `production_stages`(`business_id`, `workflow_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `ux_c3_order_item_stages_business_id_id` ON `order_item_production_stages` (`business_id`, `id`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `ux_c3_order_item_stages_order_item_id_id` ON `order_item_production_stages` (`business_id`, `order_id`, `order_item_id`, `id`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `ux_c3_order_item_stages_item_sequence` ON `order_item_production_stages` (`business_id`, `order_item_id`, `sequence_number`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `idx_c3_order_item_stages_workflow_stage` ON `order_item_production_stages` (`business_id`, `workflow_id`, `production_stage_id`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `idx_c3_order_item_stages_status` ON `order_item_production_stages` (`business_id`, `status`, `order_id`, `order_item_id`)"
        )

        // C4: production_stage_events (partial index idx_c4_stage_events_performed_by installed by AppDatabase.installCanonicalPartialIndexes)
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `production_stage_events` (
                `id` TEXT NOT NULL,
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
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `order_id`, `order_item_id`) REFERENCES `order_items`(`business_id`, `order_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `order_id`, `order_item_id`, `order_item_production_stage_id`) REFERENCES `order_item_production_stages`(`business_id`, `order_id`, `order_item_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `performed_by_user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `ux_c4_stage_events_business_id_id` ON `production_stage_events` (`business_id`, `id`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `idx_c4_stage_events_stage_created` ON `production_stage_events` (`business_id`, `order_item_production_stage_id`, `created_at`, `id`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `idx_c4_stage_events_order_item_stage_created` ON `production_stage_events` (`business_id`, `order_id`, `order_item_id`, `order_item_production_stage_id`, `created_at`)"
        )

        // C13: incidents (created before tasks/rework_jobs so parent FKs exist; partial indexes installed by AppDatabase.installCanonicalPartialIndexes)
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `incidents` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `order_id` TEXT NOT NULL,
                `order_item_id` TEXT,
                `incident_number` TEXT NOT NULL,
                `idempotency_key` TEXT NOT NULL,
                `payload_hash` TEXT NOT NULL,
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
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `order_id`) REFERENCES `orders`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `order_id`, `order_item_id`) REFERENCES `order_items`(`business_id`, `order_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `reported_by_user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `assigned_to_user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `resolved_by_user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `ux_c13_incidents_business_id_id` ON `incidents` (`business_id`, `id`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `ux_c13_incidents_order_id_id` ON `incidents` (`business_id`, `order_id`, `id`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `ux_c13_incidents_incident_number` ON `incidents` (`business_id`, `incident_number`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `ux_c13_incidents_idempotency_key` ON `incidents` (`business_id`, `idempotency_key`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `idx_c13_incidents_queue` ON `incidents` (`business_id`, `status`, `severity`, `created_at`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `idx_c13_incidents_order_status` ON `incidents` (`business_id`, `order_id`, `status`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `idx_c13_incidents_reported_by` ON `incidents` (`business_id`, `reported_by_user_id`)"
        )

        // C14: incident_events (partial index idx_c14_incident_events_performed_by installed by AppDatabase.installCanonicalPartialIndexes)
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `incident_events` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `incident_id` TEXT NOT NULL,
                `event_type` TEXT NOT NULL,
                `previous_status` TEXT,
                `new_status` TEXT,
                `description` TEXT,
                `decision_type` TEXT,
                `performed_by_user_id` TEXT,
                `created_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `incident_id`) REFERENCES `incidents`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `performed_by_user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `ux_c14_incident_events_business_id_id` ON `incident_events` (`business_id`, `id`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `idx_c14_incident_events_incident_created` ON `incident_events` (`business_id`, `incident_id`, `created_at`, `id`)"
        )

        // C5: tasks (partial indexes installed by AppDatabase.installCanonicalPartialIndexes)
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `tasks` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `task_code` TEXT NOT NULL,
                `idempotency_key` TEXT NOT NULL,
                `payload_hash` TEXT NOT NULL,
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
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `order_id`) REFERENCES `orders`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `order_item_id`) REFERENCES `order_items`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `order_item_production_stage_id`) REFERENCES `order_item_production_stages`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `incident_id`) REFERENCES `incidents`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `created_by_user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `ux_c5_tasks_business_id_id` ON `tasks` (`business_id`, `id`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `ux_c5_tasks_idempotency_key` ON `tasks` (`business_id`, `idempotency_key`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `idx_c5_tasks_status_due` ON `tasks` (`business_id`, `status`, `due_at`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `idx_c5_tasks_scope_status` ON `tasks` (`business_id`, `task_scope`, `status`)"
        )

        // C6: task_assignees (partial indexes ux_c6_task_assignees_active & idx_c6_task_assignees_assigned_by installed by AppDatabase.installCanonicalPartialIndexes)
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `task_assignees` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `task_id` TEXT NOT NULL,
                `user_id` TEXT NOT NULL,
                `assigned_by_user_id` TEXT,
                `assigned_at` INTEGER NOT NULL,
                `unassigned_at` INTEGER,
                `status` TEXT NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `task_id`) REFERENCES `tasks`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `assigned_by_user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `ux_c6_task_assignees_business_id_id` ON `task_assignees` (`business_id`, `id`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `idx_c6_task_assignees_user_status` ON `task_assignees` (`business_id`, `user_id`, `status`)"
        )

        // C7: quality_checks
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `quality_checks` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `order_id` TEXT NOT NULL,
                `order_item_id` TEXT NOT NULL,
                `attempt_number` INTEGER NOT NULL,
                `check_status` TEXT NOT NULL,
                `checked_by_user_id` TEXT NOT NULL,
                `idempotency_key` TEXT NOT NULL,
                `payload_hash` TEXT NOT NULL,
                `checked_at` INTEGER NOT NULL,
                `notes` TEXT,
                `created_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `order_id`, `order_item_id`) REFERENCES `order_items`(`business_id`, `order_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `checked_by_user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `ux_c7_quality_checks_business_id_id` ON `quality_checks` (`business_id`, `id`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `ux_c7_quality_checks_order_item_id_id` ON `quality_checks` (`business_id`, `order_id`, `order_item_id`, `id`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `ux_c7_quality_checks_item_attempt` ON `quality_checks` (`business_id`, `order_item_id`, `attempt_number`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `ux_c7_quality_checks_idempotency_key` ON `quality_checks` (`business_id`, `idempotency_key`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `idx_c7_quality_checks_item_checked_at` ON `quality_checks` (`business_id`, `order_item_id`, `checked_at`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `idx_c7_quality_checks_checked_by` ON `quality_checks` (`business_id`, `checked_by_user_id`)"
        )

        // C8: quality_check_findings (partial index idx_c8_qc_findings_resolved_by installed by AppDatabase.installCanonicalPartialIndexes)
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `quality_check_findings` (
                `id` TEXT NOT NULL,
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
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `quality_check_id`) REFERENCES `quality_checks`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `resolved_by_user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `ux_c8_qc_findings_business_id_id` ON `quality_check_findings` (`business_id`, `id`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `idx_c8_qc_findings_qc_resolution` ON `quality_check_findings` (`business_id`, `quality_check_id`, `resolution_status`)"
        )

        // C11: order_handovers
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `order_handovers` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `order_id` TEXT NOT NULL,
                `handover_number` INTEGER NOT NULL,
                `idempotency_key` TEXT NOT NULL,
                `payload_hash` TEXT NOT NULL,
                `recipient_name` TEXT,
                `recipient_relation` TEXT,
                `handover_status` TEXT NOT NULL,
                `payment_override_used` INTEGER NOT NULL,
                `override_reason` TEXT,
                `handed_over_by_user_id` TEXT NOT NULL,
                `handed_over_at` INTEGER NOT NULL,
                `notes` TEXT,
                `created_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `order_id`) REFERENCES `orders`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `handed_over_by_user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `ux_c11_order_handovers_business_id_id` ON `order_handovers` (`business_id`, `id`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `ux_c11_order_handovers_order_id_id` ON `order_handovers` (`business_id`, `order_id`, `id`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `ux_c11_order_handovers_order_number` ON `order_handovers` (`business_id`, `order_id`, `handover_number`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `ux_c11_order_handovers_idempotency_key` ON `order_handovers` (`business_id`, `idempotency_key`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `idx_c11_order_handovers_order_status_at` ON `order_handovers` (`business_id`, `order_id`, `handover_status`, `handed_over_at`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `idx_c11_order_handovers_handed_over_by` ON `order_handovers` (`business_id`, `handed_over_by_user_id`)"
        )

        // C12: order_handover_items
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `order_handover_items` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `handover_id` TEXT NOT NULL,
                `order_id` TEXT NOT NULL,
                `order_item_id` TEXT NOT NULL,
                `quantity_handed_over` INTEGER NOT NULL,
                `notes` TEXT,
                `created_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `order_id`, `handover_id`) REFERENCES `order_handovers`(`business_id`, `order_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `order_id`, `order_item_id`) REFERENCES `order_items`(`business_id`, `order_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `ux_c12_handover_items_business_id_id` ON `order_handover_items` (`business_id`, `id`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `ux_c12_handover_items_unique_item_per_handover` ON `order_handover_items` (`business_id`, `order_id`, `handover_id`, `order_item_id`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `idx_c12_handover_items_order_item` ON `order_handover_items` (`business_id`, `order_id`, `order_item_id`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `idx_c12_handover_items_item` ON `order_handover_items` (`business_id`, `order_item_id`)"
        )

        // C15: rework_jobs (partial indexes installed by AppDatabase.installCanonicalPartialIndexes)
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `rework_jobs` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `order_id` TEXT NOT NULL,
                `order_item_id` TEXT NOT NULL,
                `incident_id` TEXT,
                `source_quality_check_id` TEXT,
                `idempotency_key` TEXT NOT NULL,
                `payload_hash` TEXT NOT NULL,
                `rework_type` TEXT NOT NULL,
                `description` TEXT NOT NULL,
                `status` TEXT NOT NULL,
                `assigned_to_user_id` TEXT,
                `created_by_user_id` TEXT NOT NULL,
                `completed_at` INTEGER,
                `created_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `order_id`, `order_item_id`) REFERENCES `order_items`(`business_id`, `order_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `order_id`, `incident_id`) REFERENCES `incidents`(`business_id`, `order_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `order_id`, `order_item_id`, `source_quality_check_id`) REFERENCES `quality_checks`(`business_id`, `order_id`, `order_item_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `assigned_to_user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `created_by_user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `ux_c15_rework_jobs_business_id_id` ON `rework_jobs` (`business_id`, `id`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `ux_c15_rework_jobs_idempotency_key` ON `rework_jobs` (`business_id`, `idempotency_key`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `idx_c15_rework_jobs_item_status` ON `rework_jobs` (`business_id`, `order_item_id`, `status`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `idx_c15_rework_jobs_order_item` ON `rework_jobs` (`business_id`, `order_id`, `order_item_id`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `idx_c15_rework_jobs_created_by` ON `rework_jobs` (`business_id`, `created_by_user_id`)"
        )
    }

    fun seedDefaultMediumWorkflows9To10(
        db: SupportSQLiteDatabase,
        nowUtcMillis: Long = System.currentTimeMillis()
    ) {
        val businesses = mutableListOf<Triple<String, Long, Long>>()
        db.query(
            "SELECT `id`, `created_at`, `updated_at` FROM `businesses` ORDER BY `created_at` ASC, `id` ASC"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                businesses += Triple(
                    cursor.getString(0),
                    cursor.getLong(1),
                    cursor.getLong(2)
                )
            }
        }
        if (businesses.isEmpty()) return

        for ((businessId, bizCreatedAt, bizUpdatedAt) in businesses) {
            val hasDefaultActive = db.query(
                """
                SELECT 1 FROM `production_workflows`
                WHERE `business_id` = ? AND `is_default` = 1 AND `status` = 'ACTIVE'
                LIMIT 1
                """.trimIndent(),
                arrayOf(businessId)
            ).use { cursor -> cursor.moveToFirst() }
            if (hasDefaultActive) continue

            val nextVersion = db.query(
                "SELECT COALESCE(MAX(`version_number`), 0) + 1 FROM `production_workflows` WHERE `business_id` = ?",
                arrayOf(businessId)
            ).use { cursor ->
                if (cursor.moveToFirst()) cursor.getLong(0).coerceAtLeast(1L) else 1L
            }

            val seedTimestamp = maxOf(nowUtcMillis, bizCreatedAt, bizUpdatedAt, 1L)
            val workflowId = UUID.randomUUID().toString()
            db.execSQL(
                """
                INSERT INTO `production_workflows` (
                    `id`, `business_id`, `name`, `workflow_type`, `description`,
                    `is_default`, `status`, `version_number`, `created_at`, `updated_at`
                ) VALUES (?, ?, ?, ?, NULL, 1, ?, ?, ?, ?)
                """.trimIndent(),
                arrayOf<Any?>(
                    workflowId,
                    businessId,
                    CanonicalMediumStage.DEFAULT_MEDIUM_WORKFLOW_NAME,
                    ProductionWorkflowType.MEDIUM.name,
                    ProductionWorkflowStatus.ACTIVE.name,
                    nextVersion,
                    seedTimestamp,
                    seedTimestamp
                )
            )

            for (stage in CanonicalMediumStage.entries) {
                db.execSQL(
                    """
                    INSERT INTO `production_stages` (
                        `id`, `business_id`, `workflow_id`, `stage_code`, `stage_name`,
                        `sequence_number`, `is_required`, `is_active`, `created_at`
                    ) VALUES (?, ?, ?, ?, ?, ?, 1, 1, ?)
                    """.trimIndent(),
                    arrayOf<Any?>(
                        UUID.randomUUID().toString(),
                        businessId,
                        workflowId,
                        stage.name,
                        stage.defaultIndonesianName,
                        stage.sequenceNumber.toLong(),
                        seedTimestamp
                    )
                )
            }
        }
    }

    fun execCreateTablesAndIndexes10To11(db: SupportSQLiteDatabase) {
        // C16: order_handover_cancellations (DEC-155 / DEC-156)
        db.execSQL(
            """
            CREATE TABLE `order_handover_cancellations` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `handover_id` TEXT NOT NULL,
                `idempotency_key` TEXT NOT NULL,
                `payload_hash` TEXT NOT NULL,
                `reason` TEXT NOT NULL,
                `cancelled_by_user_id` TEXT NOT NULL,
                `created_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `handover_id`) REFERENCES `order_handovers`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `cancelled_by_user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_c16_order_handover_cancellations_business_id_id` ON `order_handover_cancellations` (`business_id`, `id`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_c16_order_handover_cancellations_idempotency_key` ON `order_handover_cancellations` (`business_id`, `idempotency_key`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX `ux_c16_order_handover_cancellations_handover` ON `order_handover_cancellations` (`business_id`, `handover_id`)"
        )
        db.execSQL(
            "CREATE INDEX `idx_c16_order_handover_cancellations_cancelled_by` ON `order_handover_cancellations` (`business_id`, `cancelled_by_user_id`)"
        )
    }
}
