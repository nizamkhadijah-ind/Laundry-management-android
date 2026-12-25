package com.nizamkhadijah.laundrymanagement.data.local.database

import androidx.sqlite.db.SupportSQLiteDatabase

internal data class ManagedPartialIndexSpec(
    val name: String,
    val tableName: String,
    val createSql: String
)

internal data class ManagedTriggerSpec(
    val name: String,
    val tableName: String,
    val createSql: String
)

internal object DomainBDatabaseContract {

    val canonicalPartialIndexSpecs: List<ManagedPartialIndexSpec> = listOf(
        ManagedPartialIndexSpec(
            name = "idx_b_customers_normalized_phone",
            tableName = "customers",
            createSql = "CREATE INDEX `idx_b_customers_normalized_phone` ON `customers` (`business_id`, `normalized_phone`, `id`) WHERE `normalized_phone` IS NOT NULL"
        ),
        ManagedPartialIndexSpec(
            name = "idx_b_customer_follow_ups_pending_due",
            tableName = "customer_follow_ups",
            createSql = "CREATE INDEX `idx_b_customer_follow_ups_pending_due` ON `customer_follow_ups` (`business_id`, `status`, `due_at`, `id`) WHERE `status` = 'PENDING'"
        ),
        ManagedPartialIndexSpec(
            name = "idx_b_customer_follow_ups_assigned_due",
            tableName = "customer_follow_ups",
            createSql = "CREATE INDEX `idx_b_customer_follow_ups_assigned_due` ON `customer_follow_ups` (`business_id`, `assigned_user_id`, `status`, `due_at`) WHERE `assigned_user_id` IS NOT NULL"
        ),
        ManagedPartialIndexSpec(
            name = "idx_b_service_additional_fees_service",
            tableName = "service_additional_fees",
            createSql = "CREATE INDEX `idx_b_service_additional_fees_service` ON `service_additional_fees` (`business_id`, `service_id`) WHERE `service_id` IS NOT NULL"
        ),
        ManagedPartialIndexSpec(
            name = "idx_b_order_adjustments_order_item",
            tableName = "order_adjustments",
            createSql = "CREATE INDEX `idx_b_order_adjustments_order_item` ON `order_adjustments` (`business_id`, `order_id`, `order_item_id`) WHERE `order_item_id` IS NOT NULL"
        )
    )

    val canonicalTriggerSpecs: List<ManagedTriggerSpec> = listOf(
        ManagedTriggerSpec(
            name = "trg_b_customers_insert_guard",
            tableName = "customers",
            createSql = """
                CREATE TRIGGER trg_b_customers_insert_guard BEFORE INSERT ON customers
                WHEN NEW.customer_number IS NULL OR length(trim(NEW.customer_number))=0 OR NEW.name IS NULL OR length(trim(NEW.name))=0 OR NEW.normalized_name IS NULL OR length(trim(NEW.normalized_name))=0 OR NEW.status NOT IN ('ACTIVE','ARCHIVED') OR (NEW.credit_limit_amount IS NOT NULL AND NEW.credit_limit_amount<0) OR ((NEW.phone IS NULL) != (NEW.normalized_phone IS NULL))
                BEGIN SELECT RAISE(ABORT, 'customer invariant'); END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_b_customers_update_guard",
            tableName = "customers",
            createSql = """
                CREATE TRIGGER trg_b_customers_update_guard BEFORE UPDATE ON customers
                WHEN NEW.customer_number IS NULL OR length(trim(NEW.customer_number))=0 OR NEW.name IS NULL OR length(trim(NEW.name))=0 OR NEW.normalized_name IS NULL OR length(trim(NEW.normalized_name))=0 OR NEW.status NOT IN ('ACTIVE','ARCHIVED') OR (NEW.credit_limit_amount IS NOT NULL AND NEW.credit_limit_amount<0) OR ((NEW.phone IS NULL) != (NEW.normalized_phone IS NULL))
                BEGIN SELECT RAISE(ABORT, 'customer invariant'); END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_b_customer_notes_insert_guard",
            tableName = "customer_notes",
            createSql = """
                CREATE TRIGGER trg_b_customer_notes_insert_guard BEFORE INSERT ON customer_notes
                WHEN NEW.note_type NOT IN ('GENERAL','SERVICE','COMPLAINT','OTHER') OR NEW.status NOT IN ('ACTIVE','ARCHIVED') OR length(trim(NEW.content))=0
                BEGIN SELECT RAISE(ABORT, 'customer note invariant'); END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_b_customer_notes_update_guard",
            tableName = "customer_notes",
            createSql = """
                CREATE TRIGGER trg_b_customer_notes_update_guard BEFORE UPDATE ON customer_notes
                WHEN NEW.note_type NOT IN ('GENERAL','SERVICE','COMPLAINT','OTHER') OR NEW.status NOT IN ('ACTIVE','ARCHIVED') OR length(trim(NEW.content))=0
                BEGIN SELECT RAISE(ABORT, 'customer note invariant'); END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_b_customer_preferences_insert_guard",
            tableName = "customer_preferences",
            createSql = """
                CREATE TRIGGER trg_b_customer_preferences_insert_guard BEFORE INSERT ON customer_preferences
                WHEN length(trim(NEW.preference_key))=0 OR NEW.value_type NOT IN ('STRING','INTEGER','BOOLEAN','JSON') OR length(CAST(NEW.preference_value AS BLOB))>4096 OR (NEW.value_type='BOOLEAN' AND NEW.preference_value NOT IN ('true','false'))
                BEGIN SELECT RAISE(ABORT, 'customer preference invariant'); END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_b_customer_preferences_update_guard",
            tableName = "customer_preferences",
            createSql = """
                CREATE TRIGGER trg_b_customer_preferences_update_guard BEFORE UPDATE ON customer_preferences
                WHEN length(trim(NEW.preference_key))=0 OR NEW.value_type NOT IN ('STRING','INTEGER','BOOLEAN','JSON') OR length(CAST(NEW.preference_value AS BLOB))>4096 OR (NEW.value_type='BOOLEAN' AND NEW.preference_value NOT IN ('true','false'))
                BEGIN SELECT RAISE(ABORT, 'customer preference invariant'); END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_b_customer_follow_ups_insert_guard",
            tableName = "customer_follow_ups",
            createSql = """
                CREATE TRIGGER trg_b_customer_follow_ups_insert_guard BEFORE INSERT ON customer_follow_ups
                WHEN NEW.follow_up_type NOT IN ('SERVICE','COMPLAINT','PAYMENT','DELIVERY','OTHER') OR NEW.status NOT IN ('PENDING','COMPLETED','CANCELLED') OR (NEW.status='PENDING' AND (NEW.completed_at IS NOT NULL OR NEW.cancelled_at IS NOT NULL)) OR (NEW.status='COMPLETED' AND (NEW.completed_at IS NULL OR NEW.cancelled_at IS NOT NULL)) OR (NEW.status='CANCELLED' AND (NEW.cancelled_at IS NULL OR NEW.completed_at IS NOT NULL))
                BEGIN SELECT RAISE(ABORT, 'follow-up invariant'); END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_b_customer_follow_ups_update_guard",
            tableName = "customer_follow_ups",
            createSql = """
                CREATE TRIGGER trg_b_customer_follow_ups_update_guard BEFORE UPDATE ON customer_follow_ups
                WHEN NEW.follow_up_type NOT IN ('SERVICE','COMPLAINT','PAYMENT','DELIVERY','OTHER') OR NEW.status NOT IN ('PENDING','COMPLETED','CANCELLED') OR (NEW.status='PENDING' AND (NEW.completed_at IS NOT NULL OR NEW.cancelled_at IS NOT NULL)) OR (NEW.status='COMPLETED' AND (NEW.completed_at IS NULL OR NEW.cancelled_at IS NOT NULL)) OR (NEW.status='CANCELLED' AND (NEW.cancelled_at IS NULL OR NEW.completed_at IS NOT NULL))
                BEGIN SELECT RAISE(ABORT, 'follow-up invariant'); END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_b_service_categories_insert_guard",
            tableName = "service_categories",
            createSql = """
                CREATE TRIGGER trg_b_service_categories_insert_guard BEFORE INSERT ON service_categories
                WHEN length(trim(NEW.name))=0 OR length(trim(NEW.code))=0 OR NEW.sort_order<0 OR NEW.status NOT IN ('ACTIVE','INACTIVE')
                BEGIN SELECT RAISE(ABORT, 'service category invariant'); END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_b_service_categories_update_guard",
            tableName = "service_categories",
            createSql = """
                CREATE TRIGGER trg_b_service_categories_update_guard BEFORE UPDATE ON service_categories
                WHEN length(trim(NEW.name))=0 OR length(trim(NEW.code))=0 OR NEW.sort_order<0 OR NEW.status NOT IN ('ACTIVE','INACTIVE')
                BEGIN SELECT RAISE(ABORT, 'service category invariant'); END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_b_services_insert_guard",
            tableName = "services",
            createSql = """
                CREATE TRIGGER trg_b_services_insert_guard BEFORE INSERT ON services
                WHEN length(trim(NEW.service_code))=0 OR length(trim(NEW.name))=0 OR NEW.unit_code NOT IN ('KG','PCS','PAIR','ITEM') OR NEW.pricing_mode NOT IN ('PER_WEIGHT','PER_UNIT','FIXED') OR NEW.base_price<0 OR (NEW.estimated_duration_minutes IS NOT NULL AND NEW.estimated_duration_minutes<=0) OR NEW.status NOT IN ('ACTIVE','INACTIVE')
                BEGIN SELECT RAISE(ABORT, 'service invariant'); END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_b_services_update_guard",
            tableName = "services",
            createSql = """
                CREATE TRIGGER trg_b_services_update_guard BEFORE UPDATE ON services
                WHEN length(trim(NEW.service_code))=0 OR length(trim(NEW.name))=0 OR NEW.unit_code NOT IN ('KG','PCS','PAIR','ITEM') OR NEW.pricing_mode NOT IN ('PER_WEIGHT','PER_UNIT','FIXED') OR NEW.base_price<0 OR (NEW.estimated_duration_minutes IS NOT NULL AND NEW.estimated_duration_minutes<=0) OR NEW.status NOT IN ('ACTIVE','INACTIVE')
                BEGIN SELECT RAISE(ABORT, 'service invariant'); END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_b_service_variants_insert_guard",
            tableName = "service_variants",
            createSql = """
                CREATE TRIGGER trg_b_service_variants_insert_guard BEFORE INSERT ON service_variants
                WHEN length(trim(NEW.variant_code))=0 OR length(trim(NEW.name))=0 OR NEW.pricing_mode NOT IN ('FIXED_PRICE','PRICE_ADJUSTMENT') OR (NEW.pricing_mode='FIXED_PRICE' AND (NEW.fixed_price IS NULL OR NEW.fixed_price<0 OR NEW.adjustment_type IS NOT NULL OR NEW.adjustment_value IS NOT NULL)) OR (NEW.pricing_mode='PRICE_ADJUSTMENT' AND (NEW.fixed_price IS NOT NULL OR NEW.adjustment_type IS NULL OR NEW.adjustment_type NOT IN ('FIXED_AMOUNT','PERCENTAGE') OR NEW.adjustment_value IS NULL OR NEW.adjustment_value<0)) OR (NEW.minimum_weight_grams IS NOT NULL AND NEW.minimum_weight_grams<0) OR (NEW.minimum_fee IS NOT NULL AND NEW.minimum_fee<0) OR NEW.weight_rounding_mode NOT IN ('NONE','UP','DOWN','NEAREST') OR (NEW.weight_rounding_mode='NONE' AND NEW.weight_rounding_increment_grams IS NOT NULL) OR (NEW.weight_rounding_mode IN ('UP','DOWN','NEAREST') AND (NEW.weight_rounding_increment_grams IS NULL OR NEW.weight_rounding_increment_grams<=0)) OR (NEW.estimated_duration_minutes IS NOT NULL AND NEW.estimated_duration_minutes<=0) OR (NEW.cutoff_time IS NOT NULL AND (length(NEW.cutoff_time)<>5 OR substr(NEW.cutoff_time,3,1)<>':' OR substr(NEW.cutoff_time,1,2) NOT BETWEEN '00' AND '23' OR substr(NEW.cutoff_time,4,2) NOT BETWEEN '00' AND '59')) OR NEW.status NOT IN ('ACTIVE','INACTIVE')
                BEGIN SELECT RAISE(ABORT, 'service variant invariant'); END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_b_service_variants_update_guard",
            tableName = "service_variants",
            createSql = """
                CREATE TRIGGER trg_b_service_variants_update_guard BEFORE UPDATE ON service_variants
                WHEN length(trim(NEW.variant_code))=0 OR length(trim(NEW.name))=0 OR NEW.pricing_mode NOT IN ('FIXED_PRICE','PRICE_ADJUSTMENT') OR (NEW.pricing_mode='FIXED_PRICE' AND (NEW.fixed_price IS NULL OR NEW.fixed_price<0 OR NEW.adjustment_type IS NOT NULL OR NEW.adjustment_value IS NOT NULL)) OR (NEW.pricing_mode='PRICE_ADJUSTMENT' AND (NEW.fixed_price IS NOT NULL OR NEW.adjustment_type IS NULL OR NEW.adjustment_type NOT IN ('FIXED_AMOUNT','PERCENTAGE') OR NEW.adjustment_value IS NULL OR NEW.adjustment_value<0)) OR (NEW.minimum_weight_grams IS NOT NULL AND NEW.minimum_weight_grams<0) OR (NEW.minimum_fee IS NOT NULL AND NEW.minimum_fee<0) OR NEW.weight_rounding_mode NOT IN ('NONE','UP','DOWN','NEAREST') OR (NEW.weight_rounding_mode='NONE' AND NEW.weight_rounding_increment_grams IS NOT NULL) OR (NEW.weight_rounding_mode IN ('UP','DOWN','NEAREST') AND (NEW.weight_rounding_increment_grams IS NULL OR NEW.weight_rounding_increment_grams<=0)) OR (NEW.estimated_duration_minutes IS NOT NULL AND NEW.estimated_duration_minutes<=0) OR (NEW.cutoff_time IS NOT NULL AND (length(NEW.cutoff_time)<>5 OR substr(NEW.cutoff_time,3,1)<>':' OR substr(NEW.cutoff_time,1,2) NOT BETWEEN '00' AND '23' OR substr(NEW.cutoff_time,4,2) NOT BETWEEN '00' AND '59')) OR NEW.status NOT IN ('ACTIVE','INACTIVE')
                BEGIN SELECT RAISE(ABORT, 'service variant invariant'); END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_b_service_additional_fees_insert_guard",
            tableName = "service_additional_fees",
            createSql = """
                CREATE TRIGGER trg_b_service_additional_fees_insert_guard BEFORE INSERT ON service_additional_fees
                WHEN length(trim(NEW.fee_code))=0 OR length(trim(NEW.name))=0 OR NEW.applicability_scope NOT IN ('SERVICE_ITEM','ORDER') OR (NEW.applicability_scope='ORDER' AND NEW.service_id IS NOT NULL) OR NEW.calculation_type NOT IN ('FIXED','PER_UNIT','PERCENTAGE') OR (NEW.calculation_type IN ('FIXED','PER_UNIT') AND (NEW.amount IS NULL OR NEW.amount<0 OR NEW.percentage_basis_points IS NOT NULL)) OR (NEW.calculation_type='PERCENTAGE' AND (NEW.amount IS NOT NULL OR NEW.percentage_basis_points IS NULL OR NEW.percentage_basis_points<0)) OR NEW.is_optional NOT IN (0,1) OR NEW.application_mode NOT IN ('MANUAL','AUTOMATIC') OR NEW.status NOT IN ('ACTIVE','INACTIVE')
                BEGIN SELECT RAISE(ABORT, 'additional fee invariant'); END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_b_service_additional_fees_update_guard",
            tableName = "service_additional_fees",
            createSql = """
                CREATE TRIGGER trg_b_service_additional_fees_update_guard BEFORE UPDATE ON service_additional_fees
                WHEN length(trim(NEW.fee_code))=0 OR length(trim(NEW.name))=0 OR NEW.applicability_scope NOT IN ('SERVICE_ITEM','ORDER') OR (NEW.applicability_scope='ORDER' AND NEW.service_id IS NOT NULL) OR NEW.calculation_type NOT IN ('FIXED','PER_UNIT','PERCENTAGE') OR (NEW.calculation_type IN ('FIXED','PER_UNIT') AND (NEW.amount IS NULL OR NEW.amount<0 OR NEW.percentage_basis_points IS NOT NULL)) OR (NEW.calculation_type='PERCENTAGE' AND (NEW.amount IS NOT NULL OR NEW.percentage_basis_points IS NULL OR NEW.percentage_basis_points<0)) OR NEW.is_optional NOT IN (0,1) OR NEW.application_mode NOT IN ('MANUAL','AUTOMATIC') OR NEW.status NOT IN ('ACTIVE','INACTIVE')
                BEGIN SELECT RAISE(ABORT, 'additional fee invariant'); END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_b_orders_insert_guard",
            tableName = "orders",
            createSql = """
                CREATE TRIGGER trg_b_orders_insert_guard BEFORE INSERT ON orders
                WHEN length(trim(NEW.order_number))=0 OR length(trim(NEW.idempotency_key))=0 OR NEW.order_status NOT IN ('RECEIVED','IN_PROGRESS','READY_FOR_HANDOVER','PARTIALLY_HANDED_OVER','HANDED_OVER','CANCELLED') OR NEW.payment_status NOT IN ('UNPAID','PARTIAL','PAID') OR NEW.subtotal<0 OR NEW.discount_total<0 OR NEW.additional_fee_total<0 OR NEW.grand_total<0 OR (NEW.subtotal-NEW.discount_total+NEW.additional_fee_total)<>NEW.grand_total OR length(NEW.payload_hash)<>64 OR NEW.payload_hash GLOB '*[^0-9A-Fa-f]*'
                BEGIN SELECT RAISE(ABORT, 'order invariant'); END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_b_orders_update_guard",
            tableName = "orders",
            createSql = """
                CREATE TRIGGER trg_b_orders_update_guard BEFORE UPDATE ON orders
                WHEN NEW.order_status NOT IN ('RECEIVED','IN_PROGRESS','READY_FOR_HANDOVER','PARTIALLY_HANDED_OVER','HANDED_OVER','CANCELLED') OR NEW.payment_status NOT IN ('UNPAID','PARTIAL','PAID') OR NEW.subtotal<0 OR NEW.discount_total<0 OR NEW.additional_fee_total<0 OR NEW.grand_total<0 OR (NEW.subtotal-NEW.discount_total+NEW.additional_fee_total)<>NEW.grand_total OR length(NEW.payload_hash)<>64 OR NEW.payload_hash GLOB '*[^0-9A-Fa-f]*'
                BEGIN SELECT RAISE(ABORT, 'order invariant'); END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_b_order_items_insert_guard",
            tableName = "order_items",
            createSql = """
                CREATE TRIGGER trg_b_order_items_insert_guard BEFORE INSERT ON order_items
                WHEN NEW.unit_code_snapshot NOT IN ('KG','PCS','PAIR','ITEM') OR NEW.quantity<=0 OR NEW.unit_price<0 OR NEW.base_price_snapshot<0 OR NEW.line_subtotal<0 OR NEW.line_discount<0 OR NEW.line_additional_fee<0 OR NEW.line_total<0 OR (NEW.unit_code_snapshot='KG' AND ((NEW.actual_weight_grams IS NOT NULL AND NEW.actual_weight_grams<=0) OR (NEW.billable_weight_grams IS NOT NULL AND NEW.billable_weight_grams<=0))) OR (NEW.unit_code_snapshot<>'KG' AND (NEW.actual_weight_grams IS NOT NULL OR NEW.billable_weight_grams IS NOT NULL))
                BEGIN SELECT RAISE(ABORT, 'order item invariant'); END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_b_order_items_update_guard",
            tableName = "order_items",
            createSql = """
                CREATE TRIGGER trg_b_order_items_update_guard BEFORE UPDATE ON order_items
                WHEN NEW.unit_code_snapshot NOT IN ('KG','PCS','PAIR','ITEM') OR NEW.quantity<=0 OR NEW.unit_price<0 OR NEW.base_price_snapshot<0 OR NEW.line_subtotal<0 OR NEW.line_discount<0 OR NEW.line_additional_fee<0 OR NEW.line_total<0 OR (NEW.unit_code_snapshot='KG' AND ((NEW.actual_weight_grams IS NOT NULL AND NEW.actual_weight_grams<=0) OR (NEW.billable_weight_grams IS NOT NULL AND NEW.billable_weight_grams<=0))) OR (NEW.unit_code_snapshot<>'KG' AND (NEW.actual_weight_grams IS NOT NULL OR NEW.billable_weight_grams IS NOT NULL))
                BEGIN SELECT RAISE(ABORT, 'order item invariant'); END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_b_order_adjustments_insert_guard",
            tableName = "order_adjustments",
            createSql = """
                CREATE TRIGGER trg_b_order_adjustments_insert_guard BEFORE INSERT ON order_adjustments
                WHEN NEW.adjustment_type NOT IN ('DISCOUNT','ADDITIONAL_FEE','PRICE_CORRECTION') OR NEW.calculation_type NOT IN ('FIXED','PERCENTAGE') OR NEW.calculation_value<0 OR NEW.calculated_amount<0 OR (NEW.adjustment_type='DISCOUNT' AND NEW.adjustment_direction IS NOT 'DEDUCT') OR (NEW.adjustment_type='ADDITIONAL_FEE' AND NEW.adjustment_direction IS NOT 'ADD') OR (NEW.adjustment_type='PRICE_CORRECTION' AND (NEW.adjustment_direction IS NULL OR NEW.adjustment_direction NOT IN ('ADD','DEDUCT') OR NEW.reason IS NULL OR length(trim(NEW.reason))=0))
                BEGIN SELECT RAISE(ABORT, 'order adjustment invariant'); END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_b_order_adjustments_update_guard",
            tableName = "order_adjustments",
            createSql = """
                CREATE TRIGGER trg_b_order_adjustments_update_guard BEFORE UPDATE ON order_adjustments
                WHEN NEW.adjustment_type NOT IN ('DISCOUNT','ADDITIONAL_FEE','PRICE_CORRECTION') OR NEW.calculation_type NOT IN ('FIXED','PERCENTAGE') OR NEW.calculation_value<0 OR NEW.calculated_amount<0 OR (NEW.adjustment_type='DISCOUNT' AND NEW.adjustment_direction IS NOT 'DEDUCT') OR (NEW.adjustment_type='ADDITIONAL_FEE' AND NEW.adjustment_direction IS NOT 'ADD') OR (NEW.adjustment_type='PRICE_CORRECTION' AND (NEW.adjustment_direction IS NULL OR NEW.adjustment_direction NOT IN ('ADD','DEDUCT') OR NEW.reason IS NULL OR length(trim(NEW.reason))=0))
                BEGIN SELECT RAISE(ABORT, 'order adjustment invariant'); END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_b_order_revisions_insert_guard",
            tableName = "order_revisions",
            createSql = """
                CREATE TRIGGER trg_b_order_revisions_insert_guard BEFORE INSERT ON order_revisions
                WHEN NEW.revision_number<=0 OR NEW.revision_type NOT IN ('EDIT','PRICE_CHANGE','CANCEL','OTHER') OR length(trim(NEW.reason))=0
                BEGIN SELECT RAISE(ABORT, 'order revision invariant'); END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_b_order_revisions_update_guard",
            tableName = "order_revisions",
            createSql = """
                CREATE TRIGGER trg_b_order_revisions_update_guard BEFORE UPDATE ON order_revisions
                WHEN NEW.revision_number<=0 OR NEW.revision_type NOT IN ('EDIT','PRICE_CHANGE','CANCEL','OTHER') OR length(trim(NEW.reason))=0
                BEGIN SELECT RAISE(ABORT, 'order revision invariant'); END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_b_customer_follow_ups_update_transition",
            tableName = "customer_follow_ups",
            createSql = """
                CREATE TRIGGER trg_b_customer_follow_ups_update_transition
                BEFORE UPDATE ON customer_follow_ups
                WHEN OLD.status IN ('COMPLETED','CANCELLED')
                  AND (NEW.status<>OLD.status OR NEW.completed_at IS NOT OLD.completed_at OR NEW.cancelled_at IS NOT OLD.cancelled_at)
                BEGIN SELECT RAISE(ABORT, 'follow-up terminal state cannot be reopened or rewritten'); END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_b_order_revisions_no_update",
            tableName = "order_revisions",
            createSql = """
                CREATE TRIGGER trg_b_order_revisions_no_update
                BEFORE UPDATE ON order_revisions
                BEGIN SELECT RAISE(ABORT, 'B13 append-only'); END
            """.trimIndent()
        ),
        ManagedTriggerSpec(
            name = "trg_b_order_revisions_no_delete",
            tableName = "order_revisions",
            createSql = """
                CREATE TRIGGER trg_b_order_revisions_no_delete
                BEFORE DELETE ON order_revisions
                BEGIN SELECT RAISE(ABORT, 'B13 append-only'); END
            """.trimIndent()
        )
    )

    fun execCreateTablesAndIndexes6To7(db: SupportSQLiteDatabase) {
        // Canonical order per DOC-045 §2:
        // 1. B1 customers
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `customers` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `customer_number` TEXT NOT NULL,
                `name` TEXT NOT NULL,
                `normalized_name` TEXT NOT NULL,
                `phone` TEXT,
                `normalized_phone` TEXT,
                `address` TEXT,
                `notes` TEXT,
                `status` TEXT NOT NULL,
                `credit_limit_amount` INTEGER DEFAULT 0,
                `created_at` INTEGER NOT NULL,
                `updated_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `ux_b_customers_business_id_id` ON `customers` (`business_id`, `id`)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `ux_b_customers_customer_number` ON `customers` (`business_id`, `customer_number`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `idx_b_customers_normalized_name` ON `customers` (`business_id`, `normalized_name`, `id`)")

        // 2. B2 customer_notes, B3 customer_preferences, B4 customer_follow_ups
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `customer_notes` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `customer_id` TEXT NOT NULL,
                `note_type` TEXT NOT NULL,
                `content` TEXT NOT NULL,
                `created_by_user_id` TEXT NOT NULL,
                `created_at` INTEGER NOT NULL,
                `updated_at` INTEGER NOT NULL,
                `status` TEXT NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `customer_id`) REFERENCES `customers`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `created_by_user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `ux_b_customer_notes_business_id_id` ON `customer_notes` (`business_id`, `id`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `idx_b_customer_notes_customer_created` ON `customer_notes` (`business_id` ASC, `customer_id` ASC, `created_at` DESC, `id` ASC)")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `customer_preferences` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `customer_id` TEXT NOT NULL,
                `preference_key` TEXT NOT NULL,
                `preference_value` TEXT NOT NULL,
                `value_type` TEXT NOT NULL,
                `updated_by_user_id` TEXT,
                `updated_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `customer_id`) REFERENCES `customers`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `updated_by_user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `ux_b_customer_preferences_business_id_id` ON `customer_preferences` (`business_id`, `id`)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `ux_b_customer_preferences_customer_key` ON `customer_preferences` (`business_id`, `customer_id`, `preference_key`)")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `customer_follow_ups` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `customer_id` TEXT NOT NULL,
                `follow_up_type` TEXT NOT NULL,
                `description` TEXT NOT NULL,
                `due_at` INTEGER,
                `status` TEXT NOT NULL,
                `assigned_user_id` TEXT,
                `completed_at` INTEGER,
                `cancelled_at` INTEGER,
                `created_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `customer_id`) REFERENCES `customers`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `assigned_user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `ux_b_customer_follow_ups_business_id_id` ON `customer_follow_ups` (`business_id`, `id`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `idx_b_customer_follow_ups_customer_created` ON `customer_follow_ups` (`business_id` ASC, `customer_id` ASC, `created_at` DESC, `id` ASC)")

        // 3. B6 service_categories
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `service_categories` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `name` TEXT NOT NULL,
                `code` TEXT NOT NULL,
                `description` TEXT,
                `sort_order` INTEGER NOT NULL DEFAULT 0,
                `status` TEXT NOT NULL,
                `created_at` INTEGER NOT NULL,
                `updated_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `ux_b_service_categories_business_id_id` ON `service_categories` (`business_id`, `id`)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `ux_b_service_categories_code` ON `service_categories` (`business_id`, `code`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `idx_b_service_categories_status_order` ON `service_categories` (`business_id`, `status`, `sort_order`, `id`)")

        // 4. B7 services
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `services` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `category_id` TEXT NOT NULL,
                `service_code` TEXT NOT NULL,
                `name` TEXT NOT NULL,
                `unit_code` TEXT NOT NULL,
                `pricing_mode` TEXT NOT NULL,
                `base_price` INTEGER NOT NULL,
                `estimated_duration_minutes` INTEGER,
                `description` TEXT,
                `status` TEXT NOT NULL,
                `created_at` INTEGER NOT NULL,
                `updated_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `category_id`) REFERENCES `service_categories`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `ux_b_services_business_id_id` ON `services` (`business_id`, `id`)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `ux_b_services_service_code` ON `services` (`business_id`, `service_code`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `idx_b_services_category` ON `services` (`business_id`, `category_id`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `idx_b_services_status_name` ON `services` (`business_id`, `status`, `name`, `id`)")

        // 5. B8 service_variants, B9 service_additional_fees
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `service_variants` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `service_id` TEXT NOT NULL,
                `variant_code` TEXT NOT NULL,
                `name` TEXT NOT NULL,
                `pricing_mode` TEXT NOT NULL,
                `fixed_price` INTEGER,
                `adjustment_type` TEXT,
                `adjustment_value` INTEGER,
                `minimum_weight_grams` INTEGER,
                `minimum_fee` INTEGER,
                `weight_rounding_mode` TEXT NOT NULL,
                `weight_rounding_increment_grams` INTEGER,
                `estimated_duration_minutes` INTEGER,
                `cutoff_time` TEXT,
                `status` TEXT NOT NULL,
                `created_at` INTEGER NOT NULL,
                `updated_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `service_id`) REFERENCES `services`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `ux_b_service_variants_business_id_id` ON `service_variants` (`business_id`, `id`)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `ux_b_service_variants_business_service_id` ON `service_variants` (`business_id`, `service_id`, `id`)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `ux_b_service_variants_service_code` ON `service_variants` (`business_id`, `service_id`, `variant_code`)")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `service_additional_fees` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `service_id` TEXT,
                `fee_code` TEXT NOT NULL,
                `name` TEXT NOT NULL,
                `applicability_scope` TEXT NOT NULL,
                `calculation_type` TEXT NOT NULL,
                `amount` INTEGER,
                `percentage_basis_points` INTEGER,
                `is_optional` INTEGER NOT NULL,
                `application_mode` TEXT NOT NULL,
                `description` TEXT,
                `status` TEXT NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `service_id`) REFERENCES `services`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `ux_b_service_additional_fees_business_id_id` ON `service_additional_fees` (`business_id`, `id`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `idx_b_service_additional_fees_status_scope_service` ON `service_additional_fees` (`business_id`, `status`, `applicability_scope`, `service_id`)")

        // 6. B10 orders
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `orders` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `customer_id` TEXT NOT NULL,
                `order_number` TEXT NOT NULL,
                `idempotency_key` TEXT NOT NULL,
                `payload_hash` TEXT NOT NULL,
                `order_status` TEXT NOT NULL,
                `payment_status` TEXT NOT NULL,
                `subtotal` INTEGER NOT NULL,
                `discount_total` INTEGER NOT NULL,
                `additional_fee_total` INTEGER NOT NULL,
                `grand_total` INTEGER NOT NULL,
                `estimated_completion_at` INTEGER,
                `actual_completed_at` INTEGER,
                `handed_over_at` INTEGER,
                `notes` TEXT,
                `created_by_user_id` TEXT NOT NULL,
                `created_at` INTEGER NOT NULL,
                `updated_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `customer_id`) REFERENCES `customers`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `created_by_user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `ux_b_orders_business_id_id` ON `orders` (`business_id`, `id`)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `ux_b_orders_order_number` ON `orders` (`business_id`, `order_number`)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `ux_b_orders_idempotency_key` ON `orders` (`business_id`, `idempotency_key`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `idx_b_orders_customer_created` ON `orders` (`business_id` ASC, `customer_id` ASC, `created_at` DESC, `id` ASC)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `idx_b_orders_status_created` ON `orders` (`business_id` ASC, `order_status` ASC, `created_at` DESC, `id` ASC)")

        // 7. B11 order_items
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `order_items` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `order_id` TEXT NOT NULL,
                `service_id` TEXT NOT NULL,
                `service_name_snapshot` TEXT NOT NULL,
                `service_code_snapshot` TEXT NOT NULL,
                `unit_code_snapshot` TEXT NOT NULL,
                `variant_id` TEXT,
                `variant_name_snapshot` TEXT,
                `quantity` INTEGER NOT NULL,
                `actual_weight_grams` INTEGER,
                `billable_weight_grams` INTEGER,
                `unit_price` INTEGER NOT NULL,
                `base_price_snapshot` INTEGER NOT NULL,
                `pricing_formula_snapshot` TEXT NOT NULL,
                `line_subtotal` INTEGER NOT NULL,
                `line_discount` INTEGER NOT NULL,
                `line_additional_fee` INTEGER NOT NULL,
                `line_total` INTEGER NOT NULL,
                `created_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `order_id`) REFERENCES `orders`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `service_id`) REFERENCES `services`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `service_id`, `variant_id`) REFERENCES `service_variants`(`business_id`, `service_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `ux_b_order_items_business_id_id` ON `order_items` (`business_id`, `id`)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `ux_b_order_items_order_id_id` ON `order_items` (`business_id`, `order_id`, `id`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `idx_b_order_items_service` ON `order_items` (`business_id`, `service_id`, `id`)")

        // 8. B12 order_adjustments
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `order_adjustments` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `order_id` TEXT NOT NULL,
                `order_item_id` TEXT,
                `adjustment_type` TEXT NOT NULL,
                `calculation_type` TEXT NOT NULL,
                `calculation_value` INTEGER NOT NULL,
                `calculated_amount` INTEGER NOT NULL,
                `adjustment_direction` TEXT,
                `service_additional_fee_id` TEXT,
                `fee_code_snapshot` TEXT,
                `fee_name_snapshot` TEXT,
                `calculation_type_snapshot` TEXT,
                `calculation_value_snapshot` INTEGER,
                `calculation_base_amount_snapshot` INTEGER,
                `reason` TEXT,
                `approved_by_user_id` TEXT,
                `created_by_user_id` TEXT NOT NULL,
                `created_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `order_id`) REFERENCES `orders`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `order_id`, `order_item_id`) REFERENCES `order_items`(`business_id`, `order_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `service_additional_fee_id`) REFERENCES `service_additional_fees`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `created_by_user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `approved_by_user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `ux_b_order_adjustments_business_id_id` ON `order_adjustments` (`business_id`, `id`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `idx_b_order_adjustments_order_created` ON `order_adjustments` (`business_id`, `order_id`, `created_at`, `id`)")

        // 9. B13 order_revisions
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `order_revisions` (
                `id` TEXT NOT NULL,
                `business_id` TEXT NOT NULL,
                `order_id` TEXT NOT NULL,
                `revision_number` INTEGER NOT NULL,
                `revision_type` TEXT NOT NULL,
                `before_snapshot` TEXT NOT NULL,
                `after_snapshot` TEXT NOT NULL,
                `reason` TEXT NOT NULL,
                `created_by_user_id` TEXT NOT NULL,
                `approved_by_user_id` TEXT,
                `created_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `order_id`) REFERENCES `orders`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `created_by_user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`business_id`, `approved_by_user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `ux_b_order_revisions_business_id_id` ON `order_revisions` (`business_id`, `id`)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `ux_b_order_revisions_order_revision` ON `order_revisions` (`business_id`, `order_id`, `revision_number`)")
    }
}
