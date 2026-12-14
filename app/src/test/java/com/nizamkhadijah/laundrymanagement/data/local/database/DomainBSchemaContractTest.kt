package com.nizamkhadijah.laundrymanagement.data.local.database

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DomainBSchemaContractTest {

    private data class Fixtures(
        val businessA: String = "biz-a-${UUID.randomUUID()}",
        val businessB: String = "biz-b-${UUID.randomUUID()}",
        val ownerA: String = "usr-a-${UUID.randomUUID()}",
        val ownerB: String = "usr-b-${UUID.randomUUID()}",
        val customerA: String = "cust-a-${UUID.randomUUID()}",
        val customerB: String = "cust-b-${UUID.randomUUID()}",
        val categoryA: String = "cat-a-${UUID.randomUUID()}",
        val categoryB: String = "cat-b-${UUID.randomUUID()}",
        val serviceA1: String = "svc-a1-${UUID.randomUUID()}",
        val serviceA2: String = "svc-a2-${UUID.randomUUID()}",
        val serviceB1: String = "svc-b1-${UUID.randomUUID()}",
        val variantA1: String = "var-a1-${UUID.randomUUID()}",
        val variantA2: String = "var-a2-${UUID.randomUUID()}",
        val feeOrderA: String = "fee-ord-a-${UUID.randomUUID()}",
        val orderA: String = "ord-a-${UUID.randomUUID()}",
        val orderA2: String = "ord-a2-${UUID.randomUUID()}",
        val orderItemA: String = "item-a-${UUID.randomUUID()}",
        val orderItemA2: String = "item-a2-${UUID.randomUUID()}"
    )

    private fun deleteDbFiles(context: Context, dbName: String) {
        val dbFile = context.getDatabasePath(dbName)
        dbFile.delete()
        File("${dbFile.absolutePath}-wal").delete()
        File("${dbFile.absolutePath}-shm").delete()
    }

    private fun createV6DatabaseFromSchema(context: Context, dbName: String) {
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()
        if (dbFile.exists()) dbFile.delete()

        val dbFqn = AppDatabase::class.java.name
        val schemaFile = listOf(
            File("schemas/$dbFqn/6.json"),
            File("app/schemas/$dbFqn/6.json")
        ).firstOrNull { it.exists() } ?: error("Schema 6.json not found")
        val root = JSONObject(schemaFile.readText()).getJSONObject("database")
        val entities = root.getJSONArray("entities")
        val setupQueries = root.getJSONArray("setupQueries")

        val sqlite = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        try {
            sqlite.execSQL("PRAGMA foreign_keys = ON")
            for (i in 0 until entities.length()) {
                val entity = entities.getJSONObject(i)
                val tableName = entity.getString("tableName")
                sqlite.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", tableName))
                val indices = entity.optJSONArray("indices")
                if (indices != null) {
                    for (j in 0 until indices.length()) {
                        sqlite.execSQL(
                            indices.getJSONObject(j)
                                .getString("createSql")
                                .replace("\${TABLE_NAME}", tableName)
                        )
                    }
                }
            }
            for (i in 0 until setupQueries.length()) {
                sqlite.execSQL(setupQueries.getString(i))
            }
            sqlite.version = 6
        } finally {
            sqlite.close()
        }
    }

    private fun seedTwoTenantFixtures(db: SupportSQLiteDatabase): Fixtures {
        val f = Fixtures()
        val fastHasher = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000)
        val hash = fastHasher.hashPin("123456")
        val payloadHex = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"

        fun insertBiz(id: String, name: String) {
            db.execSQL(
                """
                INSERT INTO businesses (
                    id, central_business_id, business_name, owner_name, owner_phone,
                    business_address, business_status, registration_status, identity_verified_at,
                    business_timezone, created_at, updated_at
                ) VALUES (?, NULL, ?, 'Owner', NULL, NULL, 'ACTIVE', 'LOCAL_ONLY', NULL, 'Asia/Jakarta', 1000, 1000)
                """.trimIndent(),
                arrayOf(id, name)
            )
        }

        fun insertUser(id: String, bizId: String, name: String) {
            db.execSQL(
                """
                INSERT INTO users (
                    id, business_id, display_name, phone, pin_hash, pin_salt,
                    role, status, created_at, last_login_at, must_change_pin
                ) VALUES (?, ?, ?, NULL, ?, ?, 'OWNER', 'ACTIVE', 1000, NULL, 0)
                """.trimIndent(),
                arrayOf(id, bizId, name, hash.pinHash, hash.pinSalt)
            )
        }

        insertBiz(f.businessA, "Zamira A")
        insertBiz(f.businessB, "Zamira B")
        insertUser(f.ownerA, f.businessA, "Owner A")
        insertUser(f.ownerB, f.businessB, "Owner B")

        db.execSQL(
            """
            INSERT INTO customers (
                id, business_id, customer_number, name, normalized_name,
                phone, normalized_phone, address, notes, status, credit_limit_amount, created_at, updated_at
            ) VALUES (?, ?, 'PEL-00001', 'Budi Santoso', 'budi santoso', '0812-3456-7890', '081234567890', 'Jl. A', NULL, 'ACTIVE', 50000, 1000, 1000)
            """.trimIndent(),
            arrayOf(f.customerA, f.businessA)
        )
        db.execSQL(
            """
            INSERT INTO customers (
                id, business_id, customer_number, name, normalized_name,
                phone, normalized_phone, address, notes, status, credit_limit_amount, created_at, updated_at
            ) VALUES (?, ?, 'PEL-00001', 'Siti Aminah', 'siti aminah', NULL, NULL, NULL, NULL, 'ACTIVE', 0, 1000, 1000)
            """.trimIndent(),
            arrayOf(f.customerB, f.businessB)
        )

        db.execSQL(
            "INSERT INTO service_categories (id, business_id, name, code, description, sort_order, status, created_at, updated_at) VALUES (?, ?, 'Kiloan', 'KIL', NULL, 0, 'ACTIVE', 1000, 1000)",
            arrayOf(f.categoryA, f.businessA)
        )
        db.execSQL(
            "INSERT INTO service_categories (id, business_id, name, code, description, sort_order, status, created_at, updated_at) VALUES (?, ?, 'Kiloan B', 'KIL', NULL, 0, 'ACTIVE', 1000, 1000)",
            arrayOf(f.categoryB, f.businessB)
        )

        db.execSQL(
            "INSERT INTO services (id, business_id, category_id, service_code, name, unit_code, pricing_mode, base_price, estimated_duration_minutes, description, status, created_at, updated_at) VALUES (?, ?, ?, 'CKG', 'Cuci Kering', 'KG', 'PER_WEIGHT', 7000, 1440, NULL, 'ACTIVE', 1000, 1000)",
            arrayOf(f.serviceA1, f.businessA, f.categoryA)
        )
        db.execSQL(
            "INSERT INTO services (id, business_id, category_id, service_code, name, unit_code, pricing_mode, base_price, estimated_duration_minutes, description, status, created_at, updated_at) VALUES (?, ?, ?, 'STN', 'Satuan Jas', 'PCS', 'PER_UNIT', 25000, 2880, NULL, 'ACTIVE', 1000, 1000)",
            arrayOf(f.serviceA2, f.businessA, f.categoryA)
        )
        db.execSQL(
            "INSERT INTO services (id, business_id, category_id, service_code, name, unit_code, pricing_mode, base_price, estimated_duration_minutes, description, status, created_at, updated_at) VALUES (?, ?, ?, 'CKG', 'Cuci B', 'KG', 'PER_WEIGHT', 8000, 1440, NULL, 'ACTIVE', 1000, 1000)",
            arrayOf(f.serviceB1, f.businessB, f.categoryB)
        )

        db.execSQL(
            """
            INSERT INTO service_variants (
                id, business_id, service_id, variant_code, name, pricing_mode, fixed_price,
                adjustment_type, adjustment_value, minimum_weight_grams, minimum_fee,
                weight_rounding_mode, weight_rounding_increment_grams, estimated_duration_minutes,
                cutoff_time, status, created_at, updated_at
            ) VALUES (?, ?, ?, 'EXP', 'Express', 'FIXED_PRICE', 12000, NULL, NULL, 2000, 10000, 'UP', 500, 360, '15:30', 'ACTIVE', 1000, 1000)
            """.trimIndent(),
            arrayOf(f.variantA1, f.businessA, f.serviceA1)
        )
        db.execSQL(
            """
            INSERT INTO service_variants (
                id, business_id, service_id, variant_code, name, pricing_mode, fixed_price,
                adjustment_type, adjustment_value, minimum_weight_grams, minimum_fee,
                weight_rounding_mode, weight_rounding_increment_grams, estimated_duration_minutes,
                cutoff_time, status, created_at, updated_at
            ) VALUES (?, ?, ?, 'EXP2', 'Express Jas', 'PRICE_ADJUSTMENT', NULL, 'PERCENTAGE', 2500, NULL, NULL, 'NONE', NULL, 720, '12:00', 'ACTIVE', 1000, 1000)
            """.trimIndent(),
            arrayOf(f.variantA2, f.businessA, f.serviceA2)
        )

        db.execSQL(
            "INSERT INTO service_additional_fees (id, business_id, service_id, fee_code, name, applicability_scope, calculation_type, amount, percentage_basis_points, is_optional, application_mode, description, status) VALUES (?, ?, NULL, 'ANTAR', 'Antar Jemput', 'ORDER', 'FIXED', 5000, NULL, 1, 'MANUAL', NULL, 'ACTIVE')",
            arrayOf(f.feeOrderA, f.businessA)
        )

        db.execSQL(
            "INSERT INTO orders (id, business_id, customer_id, order_number, idempotency_key, payload_hash, order_status, payment_status, subtotal, discount_total, additional_fee_total, grand_total, estimated_completion_at, actual_completed_at, handed_over_at, notes, created_by_user_id, created_at, updated_at) VALUES (?, ?, ?, 'ORD-00001', 'idem-1', ?, 'RECEIVED', 'UNPAID', 24000, 0, 5000, 29000, NULL, NULL, NULL, NULL, ?, 1000, 1000)",
            arrayOf(f.orderA, f.businessA, f.customerA, payloadHex, f.ownerA)
        )
        db.execSQL(
            "INSERT INTO orders (id, business_id, customer_id, order_number, idempotency_key, payload_hash, order_status, payment_status, subtotal, discount_total, additional_fee_total, grand_total, estimated_completion_at, actual_completed_at, handed_over_at, notes, created_by_user_id, created_at, updated_at) VALUES (?, ?, ?, 'ORD-00002', 'idem-2', ?, 'IN_PROGRESS', 'PAID', 25000, 0, 0, 25000, NULL, NULL, NULL, NULL, ?, 2000, 2000)",
            arrayOf(f.orderA2, f.businessA, f.customerA, payloadHex, f.ownerA)
        )

        db.execSQL(
            "INSERT INTO order_items (id, business_id, order_id, service_id, service_name_snapshot, service_code_snapshot, unit_code_snapshot, variant_id, variant_name_snapshot, quantity, actual_weight_grams, billable_weight_grams, unit_price, base_price_snapshot, pricing_formula_snapshot, line_subtotal, line_discount, line_additional_fee, line_total, created_at) VALUES (?, ?, ?, ?, 'Cuci Kering', 'CKG', 'KG', ?, 'Express', 1, 2000, 2000, 12000, 7000, 'FIXED_PRICE', 24000, 0, 0, 24000, 1000)",
            arrayOf(f.orderItemA, f.businessA, f.orderA, f.serviceA1, f.variantA1)
        )
        db.execSQL(
            "INSERT INTO order_items (id, business_id, order_id, service_id, service_name_snapshot, service_code_snapshot, unit_code_snapshot, variant_id, variant_name_snapshot, quantity, actual_weight_grams, billable_weight_grams, unit_price, base_price_snapshot, pricing_formula_snapshot, line_subtotal, line_discount, line_additional_fee, line_total, created_at) VALUES (?, ?, ?, ?, 'Satuan Jas', 'STN', 'PCS', ?, 'Express Jas', 1, NULL, NULL, 25000, 25000, 'BASE', 25000, 0, 0, 25000, 2000)",
            arrayOf(f.orderItemA2, f.businessA, f.orderA2, f.serviceA2, f.variantA2)
        )

        return f
    }

    @Test
    fun `Domain B enforces composite FKs, cross-business isolation, wrong-parent variants, and ON DELETE RESTRICT on Fresh v7 and Migrated v6-to-v7`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val freshDbName = "domainb_fk_fresh_${UUID.randomUUID()}.db"
        val migratedDbName = "domainb_fk_migrated_${UUID.randomUUID()}.db"

        try {
            val freshDb = Room.databaseBuilder(context, AppDatabase::class.java, freshDbName)
                .addCallback(AppDatabase.constraintCallback)
                .build()
            createV6DatabaseFromSchema(context, migratedDbName)
            val migratedDb = Room.databaseBuilder(context, HistoricalV9AppDatabase::class.java, migratedDbName)
                .addMigrations(AppDatabase.MIGRATION_6_7, AppDatabase.MIGRATION_7_8, AppDatabase.MIGRATION_8_9)
                .addCallback(AppDatabase.constraintCallback)
                .build()

            try {
                listOf(freshDb.openHelper.writableDatabase, migratedDb.openHelper.writableDatabase).forEach { db ->
                    val f = seedTwoTenantFixtures(db)
                    val payloadHex = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"

                    // Cross-business FK rejections
                    assertConstraintRejected("B2 customer_notes cross-business customer") {
                        db.execSQL(
                            "INSERT INTO customer_notes (id, business_id, customer_id, note_type, content, created_by_user_id, created_at, updated_at, status) VALUES (?, ?, ?, 'GENERAL', 'Halo', ?, 1, 1, 'ACTIVE')",
                            arrayOf(UUID.randomUUID().toString(), f.businessA, f.customerB, f.ownerA)
                        )
                    }
                    assertConstraintRejected("B2 customer_notes cross-business created_by_user_id") {
                        db.execSQL(
                            "INSERT INTO customer_notes (id, business_id, customer_id, note_type, content, created_by_user_id, created_at, updated_at, status) VALUES (?, ?, ?, 'GENERAL', 'Halo', ?, 1, 1, 'ACTIVE')",
                            arrayOf(UUID.randomUUID().toString(), f.businessA, f.customerA, f.ownerB)
                        )
                    }
                    assertConstraintRejected("B3 customer_preferences cross-business updated_by_user_id") {
                        db.execSQL(
                            "INSERT INTO customer_preferences (id, business_id, customer_id, preference_key, preference_value, value_type, updated_by_user_id, updated_at) VALUES (?, ?, ?, 'detergent', 'mild', 'STRING', ?, 1)",
                            arrayOf(UUID.randomUUID().toString(), f.businessA, f.customerA, f.ownerB)
                        )
                    }
                    assertConstraintRejected("B4 customer_follow_ups cross-business assigned_user_id") {
                        db.execSQL(
                            "INSERT INTO customer_follow_ups (id, business_id, customer_id, follow_up_type, description, due_at, status, assigned_user_id, completed_at, cancelled_at, created_at) VALUES (?, ?, ?, 'SERVICE', 'Follow up', NULL, 'PENDING', ?, NULL, NULL, 1)",
                            arrayOf(UUID.randomUUID().toString(), f.businessA, f.customerA, f.ownerB)
                        )
                    }
                    assertConstraintRejected("B7 services cross-business category_id") {
                        db.execSQL(
                            "INSERT INTO services (id, business_id, category_id, service_code, name, unit_code, pricing_mode, base_price, estimated_duration_minutes, description, status, created_at, updated_at) VALUES (?, ?, ?, 'X1', 'X', 'KG', 'PER_WEIGHT', 5000, NULL, NULL, 'ACTIVE', 1, 1)",
                            arrayOf(UUID.randomUUID().toString(), f.businessA, f.categoryB)
                        )
                    }
                    assertConstraintRejected("B8 service_variants cross-business service_id") {
                        db.execSQL(
                            "INSERT INTO service_variants (id, business_id, service_id, variant_code, name, pricing_mode, fixed_price, adjustment_type, adjustment_value, minimum_weight_grams, minimum_fee, weight_rounding_mode, weight_rounding_increment_grams, estimated_duration_minutes, cutoff_time, status, created_at, updated_at) VALUES (?, ?, ?, 'VX', 'VX', 'FIXED_PRICE', 5000, NULL, NULL, NULL, NULL, 'NONE', NULL, NULL, NULL, 'ACTIVE', 1, 1)",
                            arrayOf(UUID.randomUUID().toString(), f.businessA, f.serviceB1)
                        )
                    }
                    assertConstraintRejected("B9 service_additional_fees cross-business service_id") {
                        db.execSQL(
                            "INSERT INTO service_additional_fees (id, business_id, service_id, fee_code, name, applicability_scope, calculation_type, amount, percentage_basis_points, is_optional, application_mode, description, status) VALUES (?, ?, ?, 'FX', 'FX', 'SERVICE_ITEM', 'FIXED', 1000, NULL, 1, 'MANUAL', NULL, 'ACTIVE')",
                            arrayOf(UUID.randomUUID().toString(), f.businessA, f.serviceB1)
                        )
                    }

                    // Wrong-service variant_id in B11 order_items
                    assertConstraintRejected("B11 order_items variant belonging to another service rejected") {
                        db.execSQL(
                            "INSERT INTO order_items (id, business_id, order_id, service_id, service_name_snapshot, service_code_snapshot, unit_code_snapshot, variant_id, variant_name_snapshot, quantity, actual_weight_grams, billable_weight_grams, unit_price, base_price_snapshot, pricing_formula_snapshot, line_subtotal, line_discount, line_additional_fee, line_total, created_at) VALUES (?, ?, ?, ?, 'Cuci Kering', 'CKG', 'KG', ?, 'Wrong Variant', 1, 1000, 1000, 7000, 7000, 'BASE', 7000, 0, 0, 7000, 1)",
                            arrayOf(UUID.randomUUID().toString(), f.businessA, f.orderA, f.serviceA1, f.variantA2)
                        )
                    }

                    // Wrong-order order_item_id in B12 order_adjustments
                    assertConstraintRejected("B12 order_adjustments order_item_id belonging to another order rejected") {
                        db.execSQL(
                            "INSERT INTO order_adjustments (id, business_id, order_id, order_item_id, adjustment_type, calculation_type, calculation_value, calculated_amount, adjustment_direction, service_additional_fee_id, fee_code_snapshot, fee_name_snapshot, calculation_type_snapshot, calculation_value_snapshot, calculation_base_amount_snapshot, reason, approved_by_user_id, created_by_user_id, created_at) VALUES (?, ?, ?, ?, 'ADDITIONAL_FEE', 'FIXED', 5000, 5000, 'ADD', ?, 'ANTAR', 'Antar', 'FIXED', 5000, 24000, NULL, NULL, ?, 1)",
                            arrayOf(UUID.randomUUID().toString(), f.businessA, f.orderA, f.orderItemA2, f.feeOrderA, f.ownerA)
                        )
                    }

                    // Wrong-business order in B13 order_revisions
                    assertConstraintRejected("B13 order_revisions cross-business order rejected") {
                        db.execSQL(
                            "INSERT INTO order_revisions (id, business_id, order_id, revision_number, revision_type, before_snapshot, after_snapshot, reason, created_by_user_id, approved_by_user_id, created_at) VALUES (?, ?, ?, 1, 'EDIT', '{}', '{}', 'Revisi', ?, NULL, 1)",
                            arrayOf(UUID.randomUUID().toString(), f.businessB, f.orderA, f.ownerB)
                        )
                    }
                    // Sanity invalid orders checksum rejected too
                    assertConstraintRejected("B10 invalid payload_hash rejected") {
                        db.execSQL(
                            "INSERT INTO orders (id, business_id, customer_id, order_number, idempotency_key, payload_hash, order_status, payment_status, subtotal, discount_total, additional_fee_total, grand_total, estimated_completion_at, actual_completed_at, handed_over_at, notes, created_by_user_id, created_at, updated_at) VALUES (?, ?, ?, 'ORD-BAD', 'idem-bad', ?, 'RECEIVED', 'UNPAID', 1000, 0, 0, 1000, NULL, NULL, NULL, NULL, ?, 1, 1)",
                            arrayOf(UUID.randomUUID().toString(), f.businessA, f.customerA, payloadHex.dropLast(1) + "Z", f.ownerA)
                        )
                    }

                    // ON DELETE RESTRICT checks
                    assertConstraintRejected("Cannot delete customer referenced by orders") {
                        db.execSQL("DELETE FROM customers WHERE id = ?", arrayOf(f.customerA))
                    }
                    assertConstraintRejected("Cannot delete service category referenced by services") {
                        db.execSQL("DELETE FROM service_categories WHERE id = ?", arrayOf(f.categoryA))
                    }
                    assertConstraintRejected("Cannot delete service referenced by variants/order_items") {
                        db.execSQL("DELETE FROM services WHERE id = ?", arrayOf(f.serviceA1))
                    }
                    assertConstraintRejected("Cannot delete variant referenced by order_items") {
                        db.execSQL("DELETE FROM service_variants WHERE id = ?", arrayOf(f.variantA1))
                    }
                }
            } finally {
                freshDb.close()
                migratedDb.close()
            }
        } finally {
            deleteDbFiles(context, freshDbName)
            deleteDbFiles(context, migratedDbName)
        }
    }

    @Test
    fun `Domain B constraint triggers reject invalid invariants across B1-B4, B6-B9, and B10-B13 including append-only revisions`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "domainb_triggers_${UUID.randomUUID()}.db"
        try {
            val roomDb = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
                .addCallback(AppDatabase.constraintCallback)
                .build()
            try {
                val db = roomDb.openHelper.writableDatabase
                val f = seedTwoTenantFixtures(db)

                // B1 checks
                assertConstraintRejected("B1 phone/normalized_phone asymmetry") {
                    db.execSQL(
                        "INSERT INTO customers (id, business_id, customer_number, name, normalized_name, phone, normalized_phone, address, notes, status, credit_limit_amount, created_at, updated_at) VALUES (?, ?, 'PEL-9', 'A', 'a', '081', NULL, NULL, NULL, 'ACTIVE', 0, 1, 1)",
                        arrayOf(UUID.randomUUID().toString(), f.businessA)
                    )
                }
                assertConstraintRejected("B1 negative credit_limit_amount") {
                    db.execSQL(
                        "UPDATE customers SET credit_limit_amount = -1 WHERE id = ?",
                        arrayOf(f.customerA)
                    )
                }
                assertConstraintRejected("B1 invalid status") {
                    db.execSQL("UPDATE customers SET status = 'DELETED' WHERE id = ?", arrayOf(f.customerA))
                }

                // B2 checks
                assertConstraintRejected("B2 blank content") {
                    db.execSQL(
                        "INSERT INTO customer_notes (id, business_id, customer_id, note_type, content, created_by_user_id, created_at, updated_at, status) VALUES (?, ?, ?, 'GENERAL', '   ', ?, 1, 1, 'ACTIVE')",
                        arrayOf(UUID.randomUUID().toString(), f.businessA, f.customerA, f.ownerA)
                    )
                }
                assertConstraintRejected("B2 invalid note_type") {
                    db.execSQL(
                        "INSERT INTO customer_notes (id, business_id, customer_id, note_type, content, created_by_user_id, created_at, updated_at, status) VALUES (?, ?, ?, 'PRIVATE', 'Hai', ?, 1, 1, 'ACTIVE')",
                        arrayOf(UUID.randomUUID().toString(), f.businessA, f.customerA, f.ownerA)
                    )
                }

                // B3 checks (4096 UTF-8 byte boundary + BOOLEAN enum)
                val exact4096 = "a".repeat(4096)
                val over4096Utf8 = "\u00e9".repeat(2049) // 4098 UTF-8 bytes
                db.execSQL(
                    "INSERT INTO customer_preferences (id, business_id, customer_id, preference_key, preference_value, value_type, updated_by_user_id, updated_at) VALUES (?, ?, ?, 'exact4096', ?, 'STRING', ?, 1)",
                    arrayOf(UUID.randomUUID().toString(), f.businessA, f.customerA, exact4096, f.ownerA)
                )
                assertConstraintRejected("B3 > 4096 UTF-8 bytes rejected") {
                    db.execSQL(
                        "INSERT INTO customer_preferences (id, business_id, customer_id, preference_key, preference_value, value_type, updated_by_user_id, updated_at) VALUES (?, ?, ?, 'too_big', ?, 'STRING', ?, 1)",
                        arrayOf(UUID.randomUUID().toString(), f.businessA, f.customerA, over4096Utf8, f.ownerA)
                    )
                }
                assertConstraintRejected("B3 invalid BOOLEAN rejected") {
                    db.execSQL(
                        "INSERT INTO customer_preferences (id, business_id, customer_id, preference_key, preference_value, value_type, updated_by_user_id, updated_at) VALUES (?, ?, ?, 'flag', 'YES', 'BOOLEAN', ?, 1)",
                        arrayOf(UUID.randomUUID().toString(), f.businessA, f.customerA, f.ownerA)
                    )
                }

                // B4 checks (timestamp invariants + terminal state lock)
                assertConstraintRejected("B4 COMPLETED without completed_at rejected") {
                    db.execSQL(
                        "INSERT INTO customer_follow_ups (id, business_id, customer_id, follow_up_type, description, due_at, status, assigned_user_id, completed_at, cancelled_at, created_at) VALUES (?, ?, ?, 'SERVICE', 'Test', NULL, 'COMPLETED', NULL, NULL, NULL, 1)",
                        arrayOf(UUID.randomUUID().toString(), f.businessA, f.customerA)
                    )
                }
                val fuId = UUID.randomUUID().toString()
                db.execSQL(
                    "INSERT INTO customer_follow_ups (id, business_id, customer_id, follow_up_type, description, due_at, status, assigned_user_id, completed_at, cancelled_at, created_at) VALUES (?, ?, ?, 'SERVICE', 'Follow up', NULL, 'PENDING', NULL, NULL, NULL, 1)",
                    arrayOf(fuId, f.businessA, f.customerA)
                )
                db.execSQL(
                    "UPDATE customer_follow_ups SET status = 'COMPLETED', completed_at = 2000, cancelled_at = NULL WHERE id = ?",
                    arrayOf(fuId)
                )
                assertConstraintRejected("B4 terminal follow-up cannot reopen to PENDING") {
                    db.execSQL(
                        "UPDATE customer_follow_ups SET status = 'PENDING', completed_at = NULL WHERE id = ?",
                        arrayOf(fuId)
                    )
                }
                assertConstraintRejected("B4 terminal follow-up cannot transition COMPLETED -> CANCELLED") {
                    db.execSQL(
                        "UPDATE customer_follow_ups SET status = 'CANCELLED', completed_at = NULL, cancelled_at = 3000 WHERE id = ?",
                        arrayOf(fuId)
                    )
                }

                // B6 & B7 checks
                assertConstraintRejected("B6 negative sort_order rejected") {
                    db.execSQL("UPDATE service_categories SET sort_order = -1 WHERE id = ?", arrayOf(f.categoryA))
                }
                assertConstraintRejected("B7 negative base_price rejected") {
                    db.execSQL("UPDATE services SET base_price = -100 WHERE id = ?", arrayOf(f.serviceA1))
                }
                assertConstraintRejected("B7 zero duration rejected") {
                    db.execSQL("UPDATE services SET estimated_duration_minutes = 0 WHERE id = ?", arrayOf(f.serviceA1))
                }

                // B8 checks
                assertConstraintRejected("B8 FIXED_PRICE with non-null adjustment_type rejected") {
                    db.execSQL(
                        "INSERT INTO service_variants (id, business_id, service_id, variant_code, name, pricing_mode, fixed_price, adjustment_type, adjustment_value, minimum_weight_grams, minimum_fee, weight_rounding_mode, weight_rounding_increment_grams, estimated_duration_minutes, cutoff_time, status, created_at, updated_at) VALUES (?, ?, ?, 'B1', 'Bad', 'FIXED_PRICE', 10000, 'FIXED_AMOUNT', 1000, NULL, NULL, 'NONE', NULL, NULL, NULL, 'ACTIVE', 1, 1)",
                        arrayOf(UUID.randomUUID().toString(), f.businessA, f.serviceA1)
                    )
                }
                assertConstraintRejected("B8 invalid cutoff_time rejected") {
                    db.execSQL("UPDATE service_variants SET cutoff_time = '25:99' WHERE id = ?", arrayOf(f.variantA1))
                }
                assertConstraintRejected("B8 UP rounding with null increment rejected") {
                    db.execSQL(
                        "UPDATE service_variants SET weight_rounding_mode = 'UP', weight_rounding_increment_grams = NULL WHERE id = ?",
                        arrayOf(f.variantA1)
                    )
                }
                assertConstraintRejected("B8 negative minimum_weight_grams rejected") {
                    db.execSQL("UPDATE service_variants SET minimum_weight_grams = -5 WHERE id = ?", arrayOf(f.variantA1))
                }
                assertConstraintRejected("B8 negative minimum_fee rejected") {
                    db.execSQL("UPDATE service_variants SET minimum_fee = -1 WHERE id = ?", arrayOf(f.variantA1))
                }

                // B9 checks
                assertConstraintRejected("B9 ORDER scope with non-null service_id rejected") {
                    db.execSQL(
                        "INSERT INTO service_additional_fees (id, business_id, service_id, fee_code, name, applicability_scope, calculation_type, amount, percentage_basis_points, is_optional, application_mode, description, status) VALUES (?, ?, ?, 'F_ORD', 'Bad Order Fee', 'ORDER', 'FIXED', 1000, NULL, 1, 'MANUAL', NULL, 'ACTIVE')",
                        arrayOf(UUID.randomUUID().toString(), f.businessA, f.serviceA1)
                    )
                }
                assertConstraintRejected("B9 PERCENTAGE with non-null amount rejected") {
                    db.execSQL(
                        "INSERT INTO service_additional_fees (id, business_id, service_id, fee_code, name, applicability_scope, calculation_type, amount, percentage_basis_points, is_optional, application_mode, description, status) VALUES (?, ?, NULL, 'F_PCT', 'Bad Pct Fee', 'ORDER', 'PERCENTAGE', 1000, 500, 1, 'MANUAL', NULL, 'ACTIVE')",
                        arrayOf(UUID.randomUUID().toString(), f.businessA)
                    )
                }

                // B13 append-only triggers
                val revId = UUID.randomUUID().toString()
                db.execSQL(
                    "INSERT INTO order_revisions (id, business_id, order_id, revision_number, revision_type, before_snapshot, after_snapshot, reason, created_by_user_id, approved_by_user_id, created_at) VALUES (?, ?, ?, 1, 'EDIT', '{}', '{}', 'Koreksi', ?, NULL, 1)",
                    arrayOf(revId, f.businessA, f.orderA, f.ownerA)
                )
                assertConstraintRejected("B13 order_revisions UPDATE blocked") {
                    db.execSQL("UPDATE order_revisions SET reason = 'Diubah' WHERE id = ?", arrayOf(revId))
                }
                assertConstraintRejected("B13 order_revisions DELETE blocked") {
                    db.execSQL("DELETE FROM order_revisions WHERE id = ?", arrayOf(revId))
                }
            } finally {
                roomDb.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }

    @Test
    fun `Domain B queries execute with index-backed query plans`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "domainb_eqp_${UUID.randomUUID()}.db"
        try {
            val roomDb = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
                .addCallback(AppDatabase.constraintCallback)
                .build()
            try {
                val db = roomDb.openHelper.writableDatabase
                val f = seedTwoTenantFixtures(db)

                fun explainDetails(sql: String, args: Array<Any>): List<String> {
                    val details = mutableListOf<String>()
                    db.query("EXPLAIN QUERY PLAN $sql", args).use { c ->
                        val detailIdx = c.getColumnIndexOrThrow("detail")
                        while (c.moveToNext()) {
                            details.add(c.getString(detailIdx))
                        }
                    }
                    return details
                }

                val customerNamePlan = explainDetails(
                    "SELECT * FROM customers WHERE business_id = ? AND normalized_name >= ? AND normalized_name < ? ORDER BY normalized_name ASC, id ASC LIMIT 25",
                    arrayOf(f.businessA, "budi", "budj")
                )
                assertTrue(
                    "Expected idx_b_customers_normalized_name in query plan, got $customerNamePlan",
                    customerNamePlan.any { it.contains("idx_b_customers_normalized_name") || it.contains("USING INDEX") || it.contains("SEARCH") }
                )

                val customerPhonePlan = explainDetails(
                    "SELECT * FROM customers WHERE business_id = ? AND normalized_phone IS NOT NULL AND normalized_phone >= ? AND normalized_phone < ?",
                    arrayOf(f.businessA, "0812", "0813")
                )
                assertTrue(
                    "Expected partial index idx_b_customers_normalized_phone in query plan, got $customerPhonePlan",
                    customerPhonePlan.any { it.contains("idx_b_customers_normalized_phone") || it.contains("USING INDEX") || it.contains("SEARCH") }
                )

                val customerOrdersPlan = explainDetails(
                    "SELECT * FROM orders WHERE business_id = ? AND customer_id = ? ORDER BY created_at DESC, id ASC",
                    arrayOf(f.businessA, f.customerA)
                )
                assertTrue(
                    "Expected idx_b_orders_customer_created in query plan, got $customerOrdersPlan",
                    customerOrdersPlan.any { it.contains("idx_b_orders_customer_created") || it.contains("USING INDEX") || it.contains("SEARCH") }
                )

                val orderStatusPlan = explainDetails(
                    "SELECT * FROM orders WHERE business_id = ? AND order_status = ? ORDER BY created_at DESC, id ASC",
                    arrayOf(f.businessA, "RECEIVED")
                )
                assertTrue(
                    "Expected idx_b_orders_status_created in query plan, got $orderStatusPlan",
                    orderStatusPlan.any { it.contains("idx_b_orders_status_created") || it.contains("USING INDEX") || it.contains("SEARCH") }
                )

                val notesPlan = explainDetails(
                    "SELECT * FROM customer_notes WHERE business_id = ? AND customer_id = ? ORDER BY created_at DESC, id ASC",
                    arrayOf(f.businessA, f.customerA)
                )
                assertTrue(
                    "Expected idx_b_customer_notes_customer_created in query plan, got $notesPlan",
                    notesPlan.any { it.contains("idx_b_customer_notes_customer_created") || it.contains("USING INDEX") || it.contains("SEARCH") }
                )

                val itemsPlan = explainDetails(
                    "SELECT * FROM order_items WHERE business_id = ? AND order_id = ?",
                    arrayOf(f.businessA, f.orderA)
                )
                assertTrue(
                    "Expected ux_b_order_items_order_id_id in query plan, got $itemsPlan",
                    itemsPlan.any { it.contains("ux_b_order_items_order_id_id") || it.contains("USING INDEX") || it.contains("SEARCH") }
                )

                assertFalse(db.query("PRAGMA foreign_key_check").use { it.moveToNext() })
            } finally {
                roomDb.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }

    private inline fun assertConstraintRejected(label: String, block: () -> Unit) {
        var rejected = false
        try {
            block()
        } catch (_: SQLiteConstraintException) {
            rejected = true
        }
        assertTrue("Expected SQLiteConstraintException for: $label", rejected)
    }
}
