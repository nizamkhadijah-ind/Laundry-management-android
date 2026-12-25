package com.nizamkhadijah.laundrymanagement.data.local.database

import androidx.sqlite.db.SupportSQLiteDatabase
import com.nizamkhadijah.laundrymanagement.domain.model.DefaultMessageTemplates
import com.nizamkhadijah.laundrymanagement.domain.model.DefaultReminderRules
import java.util.UUID

/**
 * Canonical Room schema contract for M6-03 tables G7–G13 (migration v15 -> v16).
 * Kept in a dedicated file to respect modularity and keep DomainGDatabaseContract maintainable.
 */
internal object DomainGM603DatabaseContract {

    val canonicalPartialIndexSpecs: List<ManagedPartialIndexSpec> = listOf(
        ManagedPartialIndexSpec(
            name = "ux_g8_reminder_order_repeat",
            tableName = "reminder_instances",
            createSql = "CREATE UNIQUE INDEX `ux_g8_reminder_order_repeat` ON `reminder_instances` (`business_id`, `reminder_rule_id`, `target_order_id`, `repeat_number`) WHERE `target_order_id` IS NOT NULL"
        ),
        ManagedPartialIndexSpec(
            name = "ux_g8_reminder_payment_repeat",
            tableName = "reminder_instances",
            createSql = "CREATE UNIQUE INDEX `ux_g8_reminder_payment_repeat` ON `reminder_instances` (`business_id`, `reminder_rule_id`, `target_payment_id`, `repeat_number`) WHERE `target_payment_id` IS NOT NULL"
        ),
        ManagedPartialIndexSpec(
            name = "ux_g8_reminder_entity_repeat",
            tableName = "reminder_instances",
            createSql = "CREATE UNIQUE INDEX `ux_g8_reminder_entity_repeat` ON `reminder_instances` (`business_id`, `reminder_rule_id`, `target_entity_type`, `target_entity_id`, `repeat_number`) WHERE `target_entity_type` IS NOT NULL AND `target_entity_id` IS NOT NULL"
        )
    )

    val canonicalTriggerSpecs: List<ManagedTriggerSpec> = listOf(
        // G7: reminder_rules
        ManagedTriggerSpec(
            name = "trg_g7_reminder_rules_validate_insert",
            tableName = "reminder_rules",
            createSql = """
                CREATE TRIGGER trg_g7_reminder_rules_validate_insert BEFORE INSERT ON reminder_rules
                BEGIN
                  SELECT CASE WHEN trim(NEW.id)='' OR trim(NEW.rule_code)='' OR trim(NEW.rule_name)=''
                    THEN RAISE(ABORT,'G7 id, rule_code, and rule_name cannot be blank') END;
                  SELECT CASE WHEN NEW.target_type NOT IN ('ORDER','PAYMENT','PICKUP','DELIVERY','OTHER')
                    THEN RAISE(ABORT,'G7 invalid target_type') END;
                  SELECT CASE WHEN NEW.trigger_type NOT IN ('BEFORE_DUE','AFTER_DUE','STATUS_BASED','SCHEDULED')
                    THEN RAISE(ABORT,'G7 invalid trigger_type') END;
                  SELECT CASE WHEN typeof(NEW.delay_minutes)<>'integer' OR NEW.delay_minutes<0
                    THEN RAISE(ABORT,'G7 delay_minutes must be >= 0') END;
                  SELECT CASE WHEN NEW.repeat_interval_minutes IS NOT NULL AND (typeof(NEW.repeat_interval_minutes)<>'integer' OR NEW.repeat_interval_minutes<=0)
                    THEN RAISE(ABORT,'G7 repeat_interval_minutes must be > 0') END;
                  SELECT CASE WHEN NEW.maximum_repeats IS NOT NULL AND (typeof(NEW.maximum_repeats)<>'integer' OR NEW.maximum_repeats<=0)
                    THEN RAISE(ABORT,'G7 maximum_repeats must be > 0') END;
                  SELECT CASE WHEN typeof(NEW.is_enabled)<>'integer' OR NEW.is_enabled NOT IN (0,1)
                    THEN RAISE(ABORT,'G7 is_enabled must be 0 or 1') END;
                  SELECT CASE WHEN typeof(NEW.created_at)<>'integer' OR NEW.created_at<0 OR typeof(NEW.updated_at)<>'integer' OR NEW.updated_at<NEW.created_at
                    THEN RAISE(ABORT,'G7 invalid timestamps') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_g7_reminder_rules_validate_update",
            tableName = "reminder_rules",
            createSql = """
                CREATE TRIGGER trg_g7_reminder_rules_validate_update BEFORE UPDATE ON reminder_rules
                BEGIN
                  SELECT CASE WHEN NEW.id<>OLD.id OR NEW.business_id<>OLD.business_id OR NEW.rule_code<>OLD.rule_code OR NEW.target_type<>OLD.target_type OR NEW.created_at<>OLD.created_at
                    THEN RAISE(ABORT,'G7 rule identity, target_type, and created_at are immutable') END;
                  SELECT CASE WHEN trim(NEW.rule_name)=''
                    THEN RAISE(ABORT,'G7 rule_name cannot be blank') END;
                  SELECT CASE WHEN NEW.trigger_type NOT IN ('BEFORE_DUE','AFTER_DUE','STATUS_BASED','SCHEDULED')
                    THEN RAISE(ABORT,'G7 invalid trigger_type') END;
                  SELECT CASE WHEN typeof(NEW.delay_minutes)<>'integer' OR NEW.delay_minutes<0
                    THEN RAISE(ABORT,'G7 delay_minutes must be >= 0') END;
                  SELECT CASE WHEN NEW.repeat_interval_minutes IS NOT NULL AND (typeof(NEW.repeat_interval_minutes)<>'integer' OR NEW.repeat_interval_minutes<=0)
                    THEN RAISE(ABORT,'G7 repeat_interval_minutes must be > 0') END;
                  SELECT CASE WHEN NEW.maximum_repeats IS NOT NULL AND (typeof(NEW.maximum_repeats)<>'integer' OR NEW.maximum_repeats<=0)
                    THEN RAISE(ABORT,'G7 maximum_repeats must be > 0') END;
                  SELECT CASE WHEN typeof(NEW.is_enabled)<>'integer' OR NEW.is_enabled NOT IN (0,1)
                    THEN RAISE(ABORT,'G7 is_enabled must be 0 or 1') END;
                  SELECT CASE WHEN typeof(NEW.updated_at)<>'integer' OR NEW.updated_at<OLD.created_at
                    THEN RAISE(ABORT,'G7 invalid updated_at') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_g7_reminder_rules_no_delete",
            tableName = "reminder_rules",
            createSql = """
                CREATE TRIGGER trg_g7_reminder_rules_no_delete BEFORE DELETE ON reminder_rules
                BEGIN SELECT RAISE(ABORT,'G7 reminder rules cannot be deleted; disable instead'); END
            """.trimIndent()
        ),

        // G8: reminder_instances
        ManagedTriggerSpec(
            name = "trg_g8_reminder_instances_validate_insert",
            tableName = "reminder_instances",
            createSql = """
                CREATE TRIGGER trg_g8_reminder_instances_validate_insert BEFORE INSERT ON reminder_instances
                BEGIN
                  SELECT CASE WHEN trim(NEW.id)=''
                    THEN RAISE(ABORT,'G8 id cannot be blank') END;
                  SELECT CASE WHEN NEW.status NOT IN ('PENDING','SHOWN','DISMISSED','COMPLETED','CANCELLED')
                    THEN RAISE(ABORT,'G8 invalid status') END;
                  SELECT CASE WHEN typeof(NEW.repeat_number)<>'integer' OR NEW.repeat_number<0
                    THEN RAISE(ABORT,'G8 repeat_number must be >= 0') END;
                  SELECT CASE WHEN NOT ((NEW.target_entity_type IS NULL AND NEW.target_entity_id IS NULL) OR (NEW.target_entity_type IS NOT NULL AND NEW.target_entity_id IS NOT NULL))
                    THEN RAISE(ABORT,'G8 target_entity_type and target_entity_id must both be null or non-null') END;
                  SELECT CASE WHEN typeof(NEW.scheduled_at)<>'integer' OR NEW.scheduled_at<0 OR typeof(NEW.created_at)<>'integer' OR NEW.created_at<0
                    THEN RAISE(ABORT,'G8 invalid timestamps') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_g8_reminder_instances_validate_update",
            tableName = "reminder_instances",
            createSql = """
                CREATE TRIGGER trg_g8_reminder_instances_validate_update BEFORE UPDATE ON reminder_instances
                BEGIN
                  SELECT CASE WHEN NEW.id<>OLD.id OR NEW.business_id<>OLD.business_id OR NEW.created_at<>OLD.created_at
                    THEN RAISE(ABORT,'G8 identity and created_at are immutable') END;
                  SELECT CASE WHEN NEW.status NOT IN ('PENDING','SHOWN','DISMISSED','COMPLETED','CANCELLED')
                    THEN RAISE(ABORT,'G8 invalid status') END;
                  SELECT CASE WHEN typeof(NEW.repeat_number)<>'integer' OR NEW.repeat_number<0
                    THEN RAISE(ABORT,'G8 repeat_number must be >= 0') END;
                  SELECT CASE WHEN NOT ((NEW.target_entity_type IS NULL AND NEW.target_entity_id IS NULL) OR (NEW.target_entity_type IS NOT NULL AND NEW.target_entity_id IS NOT NULL))
                    THEN RAISE(ABORT,'G8 target_entity_type and target_entity_id must both be null or non-null') END;
                  SELECT CASE WHEN OLD.status IN ('DISMISSED','COMPLETED','CANCELLED') AND NEW.status<>OLD.status
                    THEN RAISE(ABORT,'G8 terminal reminder status cannot transition') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_g8_target_shape_insert",
            tableName = "reminder_instances",
            createSql = """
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
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_g8_target_shape_update",
            tableName = "reminder_instances",
            createSql = """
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
                END
            """.trimIndent()
        ),

        // G9: reminder_delivery_attempts (append-only)
        ManagedTriggerSpec(
            name = "trg_g9_validate_insert",
            tableName = "reminder_delivery_attempts",
            createSql = """
                CREATE TRIGGER trg_g9_validate_insert BEFORE INSERT ON reminder_delivery_attempts
                BEGIN
                  SELECT CASE WHEN trim(NEW.id)=''
                    THEN RAISE(ABORT,'G9 id cannot be blank') END;
                  SELECT CASE WHEN NEW.delivery_channel NOT IN ('IN_APP','WHATSAPP_INTENT','OTHER')
                    THEN RAISE(ABORT,'G9 invalid delivery_channel') END;
                  SELECT CASE WHEN NEW.attempt_status NOT IN ('SUCCESS','FAILED','OPENED','UNKNOWN')
                    THEN RAISE(ABORT,'G9 invalid attempt_status') END;
                  SELECT CASE WHEN typeof(NEW.attempted_at)<>'integer' OR NEW.attempted_at<0
                    THEN RAISE(ABORT,'G9 attempted_at must be non-negative INTEGER') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_g9_no_update",
            tableName = "reminder_delivery_attempts",
            createSql = """
                CREATE TRIGGER trg_g9_no_update BEFORE UPDATE ON reminder_delivery_attempts
                BEGIN SELECT RAISE(ABORT,'G9 reminder_delivery_attempts is append-only'); END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_g9_no_delete",
            tableName = "reminder_delivery_attempts",
            createSql = """
                CREATE TRIGGER trg_g9_no_delete BEFORE DELETE ON reminder_delivery_attempts
                BEGIN SELECT RAISE(ABORT,'G9 reminder_delivery_attempts is append-only'); END
            """.trimIndent()
        ),

        // G10: notifications
        ManagedTriggerSpec(
            name = "trg_g10_validate_insert",
            tableName = "notifications",
            createSql = """
                CREATE TRIGGER trg_g10_validate_insert BEFORE INSERT ON notifications
                BEGIN
                  SELECT CASE WHEN trim(NEW.id)='' OR trim(NEW.title)='' OR trim(NEW.message)=''
                    THEN RAISE(ABORT,'G10 id, title, and message cannot be blank') END;
                  SELECT CASE WHEN NEW.notification_type NOT IN ('ORDER','PAYMENT','REMINDER','SYSTEM','OTHER')
                    THEN RAISE(ABORT,'G10 invalid notification_type') END;
                  SELECT CASE WHEN NEW.priority NOT IN ('LOW','NORMAL','HIGH','CRITICAL')
                    THEN RAISE(ABORT,'G10 invalid priority') END;
                  SELECT CASE WHEN typeof(NEW.is_read)<>'integer' OR NEW.is_read NOT IN (0,1)
                    THEN RAISE(ABORT,'G10 is_read must be 0 or 1') END;
                  SELECT CASE WHEN NEW.is_read=1 AND NEW.read_at IS NULL
                    THEN RAISE(ABORT,'G10 read notification requires read_at') END;
                  SELECT CASE WHEN typeof(NEW.created_at)<>'integer' OR NEW.created_at<0
                    THEN RAISE(ABORT,'G10 created_at must be non-negative INTEGER') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_g10_validate_update",
            tableName = "notifications",
            createSql = """
                CREATE TRIGGER trg_g10_validate_update BEFORE UPDATE ON notifications
                BEGIN
                  SELECT CASE WHEN NEW.id<>OLD.id OR NEW.business_id<>OLD.business_id OR NEW.created_at<>OLD.created_at
                    THEN RAISE(ABORT,'G10 identity and created_at are immutable') END;
                  SELECT CASE WHEN NEW.notification_type NOT IN ('ORDER','PAYMENT','REMINDER','SYSTEM','OTHER')
                    THEN RAISE(ABORT,'G10 invalid notification_type') END;
                  SELECT CASE WHEN NEW.priority NOT IN ('LOW','NORMAL','HIGH','CRITICAL')
                    THEN RAISE(ABORT,'G10 invalid priority') END;
                  SELECT CASE WHEN typeof(NEW.is_read)<>'integer' OR NEW.is_read NOT IN (0,1)
                    THEN RAISE(ABORT,'G10 is_read must be 0 or 1') END;
                  SELECT CASE WHEN NEW.is_read=1 AND NEW.read_at IS NULL
                    THEN RAISE(ABORT,'G10 read notification requires read_at') END;
                END
            """.trimIndent()
        ),

        // G11: notification_delivery_logs
        ManagedTriggerSpec(
            name = "trg_g11_validate_insert",
            tableName = "notification_delivery_logs",
            createSql = """
                CREATE TRIGGER trg_g11_validate_insert BEFORE INSERT ON notification_delivery_logs
                BEGIN
                  SELECT CASE WHEN trim(NEW.id)=''
                    THEN RAISE(ABORT,'G11 id cannot be blank') END;
                  SELECT CASE WHEN NEW.channel NOT IN ('IN_APP','ANDROID_LOCAL','OTHER')
                    THEN RAISE(ABORT,'G11 invalid channel') END;
                  SELECT CASE WHEN NEW.delivery_status NOT IN ('PENDING','DELIVERED','FAILED','UNKNOWN')
                    THEN RAISE(ABORT,'G11 invalid delivery_status') END;
                  SELECT CASE WHEN NEW.delivery_status='DELIVERED' AND NEW.delivered_at IS NULL
                    THEN RAISE(ABORT,'G11 DELIVERED status requires delivered_at') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_g11_validate_update",
            tableName = "notification_delivery_logs",
            createSql = """
                CREATE TRIGGER trg_g11_validate_update BEFORE UPDATE ON notification_delivery_logs
                BEGIN
                  SELECT CASE WHEN NEW.id<>OLD.id OR NEW.business_id<>OLD.business_id OR NEW.notification_id<>OLD.notification_id OR NEW.channel<>OLD.channel
                    THEN RAISE(ABORT,'G11 identity and channel are immutable') END;
                  SELECT CASE WHEN NEW.delivery_status NOT IN ('PENDING','DELIVERED','FAILED','UNKNOWN')
                    THEN RAISE(ABORT,'G11 invalid delivery_status') END;
                  SELECT CASE WHEN NEW.delivery_status='DELIVERED' AND NEW.delivered_at IS NULL
                    THEN RAISE(ABORT,'G11 DELIVERED status requires delivered_at') END;
                END
            """.trimIndent()
        ),

        // G12: message_templates
        ManagedTriggerSpec(
            name = "trg_g12_validate_insert",
            tableName = "message_templates",
            createSql = """
                CREATE TRIGGER trg_g12_validate_insert BEFORE INSERT ON message_templates
                BEGIN
                  SELECT CASE WHEN trim(NEW.id)='' OR trim(NEW.template_code)='' OR trim(NEW.template_name)='' OR trim(NEW.message_content)=''
                    THEN RAISE(ABORT,'G12 template fields cannot be blank') END;
                  SELECT CASE WHEN NEW.message_category NOT IN ('OPERATIONAL','PROMOTIONAL')
                    THEN RAISE(ABORT,'G12 invalid message_category') END;
                  SELECT CASE WHEN NEW.status NOT IN ('ACTIVE','INACTIVE')
                    THEN RAISE(ABORT,'G12 invalid status') END;
                  SELECT CASE WHEN typeof(NEW.created_at)<>'integer' OR NEW.created_at<0 OR typeof(NEW.updated_at)<>'integer' OR NEW.updated_at<NEW.created_at
                    THEN RAISE(ABORT,'G12 invalid timestamps') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_g12_validate_update",
            tableName = "message_templates",
            createSql = """
                CREATE TRIGGER trg_g12_validate_update BEFORE UPDATE ON message_templates
                BEGIN
                  SELECT CASE WHEN NEW.id<>OLD.id OR NEW.business_id<>OLD.business_id OR NEW.template_code<>OLD.template_code OR NEW.created_at<>OLD.created_at
                    THEN RAISE(ABORT,'G12 template identity and created_at are immutable') END;
                  SELECT CASE WHEN trim(NEW.template_name)='' OR trim(NEW.message_content)=''
                    THEN RAISE(ABORT,'G12 template_name and message_content cannot be blank') END;
                  SELECT CASE WHEN NEW.message_category NOT IN ('OPERATIONAL','PROMOTIONAL')
                    THEN RAISE(ABORT,'G12 invalid message_category') END;
                  SELECT CASE WHEN NEW.status NOT IN ('ACTIVE','INACTIVE')
                    THEN RAISE(ABORT,'G12 invalid status') END;
                  SELECT CASE WHEN typeof(NEW.updated_at)<>'integer' OR NEW.updated_at<OLD.created_at
                    THEN RAISE(ABORT,'G12 invalid updated_at') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_g12_no_delete",
            tableName = "message_templates",
            createSql = """
                CREATE TRIGGER trg_g12_no_delete BEFORE DELETE ON message_templates
                BEGIN SELECT RAISE(ABORT,'G12 message templates cannot be deleted; deactivate instead'); END
            """.trimIndent()
        ),

        // G13: communication_logs (fail-closed promotional consent until B5 customer_consents exists)
        ManagedTriggerSpec(
            name = "trg_g13_validate_insert",
            tableName = "communication_logs",
            createSql = """
                CREATE TRIGGER trg_g13_validate_insert BEFORE INSERT ON communication_logs
                BEGIN
                  SELECT CASE WHEN trim(NEW.id)='' OR trim(NEW.message_snapshot)=''
                    THEN RAISE(ABORT,'G13 id and message_snapshot cannot be blank') END;
                  SELECT CASE WHEN NEW.channel NOT IN ('WHATSAPP','SMS','OTHER')
                    THEN RAISE(ABORT,'G13 invalid channel') END;
                  SELECT CASE WHEN NEW.message_category NOT IN ('OPERATIONAL','PROMOTIONAL')
                    THEN RAISE(ABORT,'G13 invalid message_category') END;
                  SELECT CASE WHEN NEW.status NOT IN ('PREPARED','OPENED','CONFIRMED_SENT','CANCELLED')
                    THEN RAISE(ABORT,'G13 invalid status') END;
                  SELECT CASE WHEN NEW.promotion_communication_id IS NOT NULL
                    THEN RAISE(ABORT,'G13 promotion_communication_id must remain NULL until E26 exists') END;
                  SELECT CASE WHEN NEW.status='OPENED' AND NEW.opened_at IS NULL
                    THEN RAISE(ABORT,'G13 OPENED requires opened_at') END;
                  SELECT CASE WHEN NEW.status='CONFIRMED_SENT' AND NEW.confirmed_sent_at IS NULL
                    THEN RAISE(ABORT,'G13 CONFIRMED_SENT requires confirmed_sent_at') END;
                  SELECT CASE WHEN NEW.status='CONFIRMED_SENT'
                    THEN RAISE(ABORT,'G13 direct INSERT of CONFIRMED_SENT is forbidden') END;
                  SELECT CASE WHEN typeof(NEW.prepared_at)<>'integer' OR NEW.prepared_at<0
                    THEN RAISE(ABORT,'G13 prepared_at must be non-negative INTEGER') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_g13_validate_update",
            tableName = "communication_logs",
            createSql = """
                CREATE TRIGGER trg_g13_validate_update BEFORE UPDATE ON communication_logs
                BEGIN
                  SELECT CASE WHEN NEW.id<>OLD.id OR NEW.business_id<>OLD.business_id OR NEW.prepared_at<>OLD.prepared_at OR NEW.channel<>OLD.channel OR NEW.message_category<>OLD.message_category
                    THEN RAISE(ABORT,'G13 identity, channel, category, and prepared_at are immutable') END;
                  SELECT CASE WHEN NEW.promotion_communication_id IS NOT NULL
                    THEN RAISE(ABORT,'G13 promotion_communication_id must remain NULL until E26 exists') END;
                  SELECT CASE WHEN NEW.status NOT IN ('PREPARED','OPENED','CONFIRMED_SENT','CANCELLED')
                    THEN RAISE(ABORT,'G13 invalid status') END;
                  SELECT CASE WHEN NEW.status='OPENED' AND NEW.opened_at IS NULL
                    THEN RAISE(ABORT,'G13 OPENED requires opened_at') END;
                  SELECT CASE WHEN NEW.status='CONFIRMED_SENT' AND NEW.confirmed_sent_at IS NULL
                    THEN RAISE(ABORT,'G13 CONFIRMED_SENT requires confirmed_sent_at') END;
                  SELECT CASE WHEN NEW.status<>OLD.status AND NOT (
                    (OLD.status='PREPARED' AND NEW.status IN ('OPENED','CANCELLED')) OR
                    (OLD.status='OPENED' AND NEW.status IN ('CONFIRMED_SENT','CANCELLED'))
                  ) THEN RAISE(ABORT,'G13 invalid communication status transition') END;
                END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_communication_logs_snapshot_immutable",
            tableName = "communication_logs",
            createSql = """
                CREATE TRIGGER trg_communication_logs_snapshot_immutable BEFORE UPDATE OF message_snapshot ON communication_logs
                BEGIN SELECT RAISE(ABORT,'communication snapshot is immutable'); END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_g13_no_delete",
            tableName = "communication_logs",
            createSql = """
                CREATE TRIGGER trg_g13_no_delete BEFORE DELETE ON communication_logs
                BEGIN SELECT RAISE(ABORT,'G13 communication_logs cannot be deleted'); END
            """.trimIndent()
        ),
        // B5 customer_consents is deferred per DEC-126/MASTER_TABLE_INVENTORY; fail closed for PROMOTIONAL.
        ManagedTriggerSpec(
            name = "trg_g13_promotional_consent",
            tableName = "communication_logs",
            createSql = """
                CREATE TRIGGER trg_g13_promotional_consent BEFORE INSERT ON communication_logs
                WHEN NEW.message_category='PROMOTIONAL'
                BEGIN SELECT RAISE(ABORT,'promotional communication requires current MARKETING consent'); END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_g13_promotional_consent_before_send",
            tableName = "communication_logs",
            createSql = """
                CREATE TRIGGER trg_g13_promotional_consent_before_send BEFORE UPDATE OF business_id,customer_id,message_category,status ON communication_logs
                WHEN NEW.status='CONFIRMED_SENT' AND NEW.message_category='PROMOTIONAL'
                BEGIN SELECT RAISE(ABORT,'promotional send requires current MARKETING consent'); END
            """.trimIndent()
        )
    )

    init {
        val dupTriggers = canonicalTriggerSpecs.groupingBy { it.name }.eachCount().filterValues { it > 1 }
        require(dupTriggers.isEmpty()) { "Duplicate G7-G13 triggers: ${dupTriggers.keys}" }
        val dupIndexes = canonicalPartialIndexSpecs.groupingBy { it.name }.eachCount().filterValues { it > 1 }
        require(dupIndexes.isEmpty()) { "Duplicate G7-G13 partial indexes: ${dupIndexes.keys}" }
    }

    fun execCreateTablesAndIndexes15To16(db: SupportSQLiteDatabase) {
        // G7: reminder_rules
        db.execSQL(
            """
            CREATE TABLE `reminder_rules` (
                `id` TEXT NOT NULL,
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
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL("CREATE UNIQUE INDEX `ux_g7_reminder_rules_business_id_id` ON `reminder_rules` (`business_id`, `id`)")
        db.execSQL("CREATE UNIQUE INDEX `ux_g7_reminder_rules_business_code` ON `reminder_rules` (`business_id`, `rule_code`)")
        db.execSQL("CREATE INDEX `idx_g7_reminder_rules_business_enabled` ON `reminder_rules` (`business_id`, `is_enabled`, `target_type`)")

        // G8: reminder_instances
        db.execSQL(
            """
            CREATE TABLE `reminder_instances` (
                `id` TEXT NOT NULL,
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
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`, `reminder_rule_id`) REFERENCES `reminder_rules`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `target_order_id`) REFERENCES `orders`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `target_payment_id`) REFERENCES `payments`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL("CREATE UNIQUE INDEX `ux_g8_reminder_instances_business_id_id` ON `reminder_instances` (`business_id`, `id`)")
        db.execSQL("CREATE INDEX `ix_reminder_instances_due` ON `reminder_instances` (`business_id`, `status`, `scheduled_at`)")
        db.execSQL("CREATE INDEX `idx_g8_reminder_instances_rule` ON `reminder_instances` (`business_id`, `reminder_rule_id`)")
        db.execSQL("CREATE INDEX `idx_g8_reminder_instances_order` ON `reminder_instances` (`business_id`, `target_order_id`)")
        db.execSQL("CREATE INDEX `idx_g8_reminder_instances_payment` ON `reminder_instances` (`business_id`, `target_payment_id`)")
        db.execSQL("CREATE INDEX `idx_g8_reminder_instances_entity` ON `reminder_instances` (`business_id`, `target_entity_type`, `target_entity_id`)")

        // G9: reminder_delivery_attempts
        db.execSQL(
            """
            CREATE TABLE `reminder_delivery_attempts` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `reminder_instance_id` TEXT NOT NULL,
                `delivery_channel` TEXT NOT NULL,
                `attempt_status` TEXT NOT NULL,
                `attempted_at` INTEGER NOT NULL,
                `error_code` TEXT,
                `error_message` TEXT,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`, `reminder_instance_id`) REFERENCES `reminder_instances`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL("CREATE UNIQUE INDEX `ux_g9_reminder_delivery_attempts_business_id_id` ON `reminder_delivery_attempts` (`business_id`, `id`)")
        db.execSQL("CREATE INDEX `idx_g9_reminder_delivery_attempts_instance` ON `reminder_delivery_attempts` (`business_id`, `reminder_instance_id`, `attempted_at`)")

        // G10: notifications
        db.execSQL(
            """
            CREATE TABLE `notifications` (
                `id` TEXT NOT NULL,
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
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL("CREATE UNIQUE INDEX `ux_g10_notifications_business_id_id` ON `notifications` (`business_id`, `id`)")
        db.execSQL("CREATE INDEX `ix_notifications_user_read_time` ON `notifications` (`business_id`, `user_id`, `is_read`, `created_at`)")
        db.execSQL("CREATE INDEX `idx_g10_notifications_reference` ON `notifications` (`business_id`, `reference_type`, `reference_id`)")

        // G11: notification_delivery_logs
        db.execSQL(
            """
            CREATE TABLE `notification_delivery_logs` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `notification_id` TEXT NOT NULL,
                `channel` TEXT NOT NULL,
                `delivery_status` TEXT NOT NULL,
                `attempted_at` INTEGER,
                `delivered_at` INTEGER,
                `error_code` TEXT,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`, `notification_id`) REFERENCES `notifications`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL("CREATE UNIQUE INDEX `ux_g11_notification_delivery_logs_business_id_id` ON `notification_delivery_logs` (`business_id`, `id`)")
        db.execSQL("CREATE INDEX `idx_g11_notification_delivery_logs_notification` ON `notification_delivery_logs` (`business_id`, `notification_id`, `channel`)")

        // G12: message_templates
        db.execSQL(
            """
            CREATE TABLE `message_templates` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `template_code` TEXT NOT NULL,
                `template_name` TEXT NOT NULL,
                `message_category` TEXT NOT NULL,
                `message_content` TEXT NOT NULL,
                `status` TEXT NOT NULL,
                `created_at` INTEGER NOT NULL,
                `updated_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL("CREATE UNIQUE INDEX `ux_g12_message_templates_business_id_id` ON `message_templates` (`business_id`, `id`)")
        db.execSQL("CREATE UNIQUE INDEX `ux_g12_message_templates_business_code` ON `message_templates` (`business_id`, `template_code`)")
        db.execSQL("CREATE INDEX `idx_g12_message_templates_category_status` ON `message_templates` (`business_id`, `message_category`, `status`)")

        // G13: communication_logs
        db.execSQL(
            """
            CREATE TABLE `communication_logs` (
                `id` TEXT NOT NULL,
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
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`, `customer_id`) REFERENCES `customers`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `message_template_id`) REFERENCES `message_templates`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `prepared_by_user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL("CREATE UNIQUE INDEX `ux_g13_communication_logs_business_id_id` ON `communication_logs` (`business_id`, `id`)")
        db.execSQL("CREATE INDEX `ix_communication_customer_time` ON `communication_logs` (`business_id`, `customer_id`, `prepared_at`)")
        db.execSQL("CREATE INDEX `idx_g13_communication_logs_template` ON `communication_logs` (`business_id`, `message_template_id`)")
        db.execSQL("CREATE INDEX `idx_g13_communication_logs_prepared_by` ON `communication_logs` (`business_id`, `prepared_by_user_id`)")
        db.execSQL("CREATE INDEX `idx_g13_communication_logs_status_time` ON `communication_logs` (`business_id`, `status`, `prepared_at`)")
    }

    fun seedDefaultRulesAndTemplates15To16(
        db: SupportSQLiteDatabase,
        nowUtcMillis: Long = System.currentTimeMillis()
    ) {
        val businesses = mutableListOf<Triple<String, Long, Long>>()
        db.query("SELECT `id`, `created_at`, `updated_at` FROM `businesses` ORDER BY `created_at` ASC, `id` ASC").use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0) ?: ""
                if (id.isNotBlank()) {
                    businesses += Triple(id, c.getLong(1), c.getLong(2))
                }
            }
        }
        for ((businessId, bizCreated, bizUpdated) in businesses) {
            val ts = maxOf(nowUtcMillis, bizCreated, bizUpdated, 1L)
            for (rule in DefaultReminderRules.specs) {
                val exists = db.query(
                    "SELECT 1 FROM `reminder_rules` WHERE `business_id` = ? AND `rule_code` = ? LIMIT 1",
                    arrayOf(businessId, rule.ruleCode)
                ).use { it.moveToFirst() }
                if (!exists) {
                    db.execSQL(
                        """
                        INSERT INTO `reminder_rules` (
                            `id`, `business_id`, `rule_code`, `rule_name`, `target_type`, `trigger_type`,
                            `delay_minutes`, `repeat_interval_minutes`, `maximum_repeats`, `is_enabled`,
                            `created_at`, `updated_at`
                        ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 1, ?, ?)
                        """.trimIndent(),
                        arrayOf<Any?>(
                            UUID.randomUUID().toString(),
                            businessId,
                            rule.ruleCode,
                            rule.ruleName,
                            rule.targetType.name,
                            rule.triggerType.name,
                            rule.delayMinutes,
                            rule.repeatIntervalMinutes,
                            rule.maximumRepeats,
                            ts,
                            ts
                        )
                    )
                }
            }
            for (tpl in DefaultMessageTemplates.specs) {
                val exists = db.query(
                    "SELECT 1 FROM `message_templates` WHERE `business_id` = ? AND `template_code` = ? LIMIT 1",
                    arrayOf(businessId, tpl.templateCode)
                ).use { it.moveToFirst() }
                if (!exists) {
                    db.execSQL(
                        """
                        INSERT INTO `message_templates` (
                            `id`, `business_id`, `template_code`, `template_name`, `message_category`,
                            `message_content`, `status`, `created_at`, `updated_at`
                        ) VALUES (?, ?, ?, ?, ?, ?, 'ACTIVE', ?, ?)
                        """.trimIndent(),
                        arrayOf<Any?>(
                            UUID.randomUUID().toString(),
                            businessId,
                            tpl.templateCode,
                            tpl.templateName,
                            tpl.category.name,
                            tpl.content,
                            ts,
                            ts
                        )
                    )
                }
            }
        }
    }
}
