package com.nizamkhadijah.laundrymanagement.data.local.database

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.domain.order.OrderStatus
import com.nizamkhadijah.laundrymanagement.domain.production.CanonicalMediumStage
import com.nizamkhadijah.laundrymanagement.domain.production.OrderHandoverStatus
import com.nizamkhadijah.laundrymanagement.domain.production.OrderItemStageStatus
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionStageEventType
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionWorkflowStatus
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionWorkflowType
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class M4Migration10To11Test {

    private data class ColumnSpec(
        val name: String,
        val type: String,
        val notNull: Int,
        val defaultValue: String?,
        val primaryKeyOrder: Int
    )

    private data class ForeignKeySpec(
        val table: String,
        val fromColumns: List<String>,
        val toColumns: List<String>,
        val onUpdate: String,
        val onDelete: String
    )

    private data class IndexSpec(
        val name: String,
        val unique: Int,
        val columns: List<String>
    )

    private val baseUtcMillis = 1_743_000_000_000L
    private val validSha256Hex = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
    private val validSha256Hex2 = "fedcba9876543210fedcba9876543210fedcba9876543210fedcba9876543210"

    private val c16TriggerNames = listOf(
        "trg_c16_order_handover_cancellations_validate_insert",
        "trg_c16_order_handover_cancellations_no_update",
        "trg_c16_order_handover_cancellations_no_delete"
    )

    private fun isolatedDbName(prefix: String): String = "${prefix}_${UUID.randomUUID()}.db"

    private fun deleteDbFiles(context: Context, dbName: String) {
        val dbFile = context.getDatabasePath(dbName)
        dbFile.delete()
        File("${dbFile.absolutePath}-wal").delete()
        File("${dbFile.absolutePath}-shm").delete()
    }

    private fun resolveSchemaFile(version: Int): File {
        val dbFqn = AppDatabase::class.java.name
        return listOf(
            File("schemas/$dbFqn/$version.json"),
            File("app/schemas/$dbFqn/$version.json")
        ).firstOrNull { it.exists() }
            ?: error("Exported Room schema $version.json not found")
    }

    private fun readExportedSchemaJson(version: Int): JSONObject {
        return JSONObject(resolveSchemaFile(version).readText(Charsets.UTF_8)).getJSONObject("database")
    }

    private fun createVersionDatabaseFromSchema(
        context: Context,
        version: Int,
        dbName: String,
        installTriggersAndPartialIndexes: Boolean = true,
        seedBlock: (SupportSQLiteDatabase) -> Unit
    ) {
        val schemaNode = readExportedSchemaJson(version)
        val entities = schemaNode.getJSONArray("entities")
        val setupQueries = schemaNode.getJSONArray("setupQueries")

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(version) {
                    override fun onConfigure(db: SupportSQLiteDatabase) {
                        db.setForeignKeyConstraintsEnabled(true)
                    }

                    override fun onCreate(db: SupportSQLiteDatabase) {
                        for (i in 0 until entities.length()) {
                            val entityObj = entities.getJSONObject(i)
                            val tableName = entityObj.getString("tableName")
                            db.execSQL(
                                entityObj.getString("createSql")
                                    .replace("\${TABLE_NAME}", tableName)
                            )
                            val indices = entityObj.optJSONArray("indices")
                            if (indices != null) {
                                for (j in 0 until indices.length()) {
                                    db.execSQL(
                                        indices.getJSONObject(j)
                                            .getString("createSql")
                                            .replace("\${TABLE_NAME}", tableName)
                                    )
                                }
                            }
                        }
                        for (i in 0 until setupQueries.length()) {
                            db.execSQL(setupQueries.getString(i))
                        }
                        if (installTriggersAndPartialIndexes) {
                            AppDatabase.installCanonicalPartialIndexes(db)
                            AppDatabase.installConstraintTriggers(db)
                        }
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        try {
            helper.writableDatabase.use { db ->
                db.setForeignKeyConstraintsEnabled(true)
                assertEquals(version, db.version)
                seedBlock(db)
            }
        } finally {
            helper.close()
        }
    }

    private fun seedV10TenantWithHandover(
        db: SupportSQLiteDatabase,
        bizId: String,
        businessName: String,
        ownerId: String,
        custId: String,
        catId: String,
        svcId: String,
        workflowId: String,
        stageId: String,
        orderId: String,
        orderItemId: String,
        itemStageId: String,
        handoverId: String,
        handoverItemId: String,
        handoverStatus: String = OrderHandoverStatus.COMPLETED.name
    ) {
        val hash = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000)
            .hashPin("123456")
        val now = baseUtcMillis

        db.execSQL(
            """
            INSERT INTO businesses (
                id, central_business_id, business_name, owner_name, owner_phone,
                business_address, business_status, registration_status, identity_verified_at,
                business_timezone, created_at, updated_at
            ) VALUES (?, NULL, ?, 'Owner', '0811111111', 'Jl. Zamira', 'ACTIVE', 'LOCAL_ONLY', NULL, 'Asia/Jakarta', ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(bizId, businessName, now - 100_000L, now - 100_000L)
        )
        db.execSQL(
            """
            INSERT INTO users (
                id, business_id, display_name, phone, pin_hash, pin_salt,
                role, status, created_at, last_login_at, must_change_pin
            ) VALUES (?, ?, 'Owner C16', '0811111111', ?, ?, 'OWNER', 'ACTIVE', ?, NULL, 0)
            """.trimIndent(),
            arrayOf<Any?>(ownerId, bizId, hash.pinHash, hash.pinSalt, now - 90_000L)
        )
        db.execSQL(
            """
            INSERT INTO customers (
                id, business_id, customer_number, name, normalized_name,
                phone, normalized_phone, address, notes, status, credit_limit_amount, created_at, updated_at
            ) VALUES (?, ?, 'PEL-C16', 'Dewi', 'dewi', '08123456789', '08123456789', 'Jl. Melati', NULL, 'ACTIVE', 0, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(custId, bizId, now - 80_000L, now - 80_000L)
        )
        db.execSQL(
            """
            INSERT INTO service_categories (
                id, business_id, name, code, description, sort_order, status, created_at, updated_at
            ) VALUES (?, ?, 'Satuan', 'SATUAN', NULL, 1, 'ACTIVE', ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(catId, bizId, now - 75_000L, now - 75_000L)
        )
        db.execSQL(
            """
            INSERT INTO services (
                id, business_id, category_id, service_code, name, unit_code, pricing_mode,
                base_price, estimated_duration_minutes, description, status, created_at, updated_at
            ) VALUES (?, ?, ?, 'PCS_JAKET', 'Jaket', 'PCS', 'PER_UNIT', 15000, 1440, NULL, 'ACTIVE', ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(svcId, bizId, catId, now - 70_000L, now - 70_000L)
        )
        db.execSQL(
            """
            INSERT INTO production_workflows (
                id, business_id, name, workflow_type, description, is_default, status, version_number, created_at, updated_at
            ) VALUES (?, ?, ?, ?, NULL, 1, ?, 1, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(
                workflowId,
                bizId,
                CanonicalMediumStage.DEFAULT_MEDIUM_WORKFLOW_NAME,
                ProductionWorkflowType.MEDIUM.name,
                ProductionWorkflowStatus.ACTIVE.name,
                now - 65_000L,
                now - 65_000L
            )
        )
        db.execSQL(
            """
            INSERT INTO production_stages (
                id, business_id, workflow_id, stage_code, stage_name, sequence_number, is_required, is_active, created_at
            ) VALUES (?, ?, ?, ?, ?, ?, 1, 1, ?)
            """.trimIndent(),
            arrayOf<Any?>(
                stageId,
                bizId,
                workflowId,
                CanonicalMediumStage.HANDED_OVER.name,
                CanonicalMediumStage.HANDED_OVER.defaultIndonesianName,
                CanonicalMediumStage.HANDED_OVER.sequenceNumber.toLong(),
                now - 65_000L
            )
        )
        val orderStatus = if (handoverStatus == OrderHandoverStatus.COMPLETED.name) {
            OrderStatus.HANDED_OVER.name
        } else {
            OrderStatus.READY_FOR_HANDOVER.name
        }
        val handedOverAt = if (orderStatus == OrderStatus.HANDED_OVER.name) now - 5_000L else null
        db.execSQL(
            """
            INSERT INTO orders (
                id, business_id, customer_id, order_number, idempotency_key, payload_hash,
                order_status, payment_status, subtotal, discount_total, additional_fee_total, grand_total,
                estimated_completion_at, actual_completed_at, handed_over_at, notes,
                created_by_user_id, created_at, updated_at
            ) VALUES (?, ?, ?, ?, ?, ?, ?, 'PAID', 30000, 0, 0, 30000, NULL, ?, ?, 'V10 order', ?, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(
                orderId,
                bizId,
                custId,
                "ORD-202612-${bizId.takeLast(4)}",
                "idem-ord-$orderId",
                validSha256Hex,
                orderStatus,
                now - 10_000L,
                handedOverAt,
                ownerId,
                now - 30_000L,
                now - 5_000L
            )
        )
        db.execSQL(
            """
            INSERT INTO order_items (
                id, business_id, order_id, service_id, service_name_snapshot, service_code_snapshot,
                unit_code_snapshot, variant_id, variant_name_snapshot, quantity,
                actual_weight_grams, billable_weight_grams, unit_price, base_price_snapshot,
                pricing_formula_snapshot, line_subtotal, line_discount, line_additional_fee, line_total, created_at
            ) VALUES (?, ?, ?, ?, 'Jaket', 'PCS_JAKET', 'PCS', NULL, NULL, 2, NULL, NULL, 15000, 15000, '{"mode":"PER_UNIT"}', 30000, 0, 0, 30000, ?)
            """.trimIndent(),
            arrayOf<Any?>(orderItemId, bizId, orderId, svcId, now - 30_000L)
        )
        val stageStatus = if (handoverStatus == OrderHandoverStatus.COMPLETED.name) {
            OrderItemStageStatus.COMPLETED.name
        } else {
            OrderItemStageStatus.IN_PROGRESS.name
        }
        val stageCompletedAt = if (stageStatus == OrderItemStageStatus.COMPLETED.name) now - 5_000L else null
        db.execSQL(
            """
            INSERT INTO order_item_production_stages (
                id, business_id, order_id, order_item_id, production_stage_id, workflow_id,
                workflow_version, stage_code_snapshot, stage_name_snapshot, sequence_number,
                is_required_snapshot, status, started_at, completed_at, updated_at
            ) VALUES (?, ?, ?, ?, ?, ?, 1, ?, ?, ?, 1, ?, ?, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(
                itemStageId,
                bizId,
                orderId,
                orderItemId,
                stageId,
                workflowId,
                CanonicalMediumStage.HANDED_OVER.name,
                CanonicalMediumStage.HANDED_OVER.defaultIndonesianName,
                CanonicalMediumStage.HANDED_OVER.sequenceNumber.toLong(),
                stageStatus,
                now - 8_000L,
                stageCompletedAt,
                now - 5_000L
            )
        )
        db.execSQL(
            """
            INSERT INTO production_stage_events (
                id, business_id, order_id, order_item_id, order_item_production_stage_id,
                event_type, previous_status, new_status, performed_by_user_id, notes, created_at
            ) VALUES (?, ?, ?, ?, ?, ?, 'PENDING', 'IN_PROGRESS', ?, 'Start handover', ?)
            """.trimIndent(),
            arrayOf<Any?>(
                "ev-$itemStageId",
                bizId,
                orderId,
                orderItemId,
                itemStageId,
                ProductionStageEventType.STARTED.name,
                ownerId,
                now - 8_000L
            )
        )
        db.execSQL(
            """
            INSERT INTO order_handovers (
                id, business_id, order_id, handover_number, idempotency_key, payload_hash,
                handover_status, recipient_name, recipient_relation, payment_override_used,
                override_reason, handed_over_by_user_id, handed_over_at, notes, created_at
            ) VALUES (?, ?, ?, 1, ?, ?, 'COMPLETED', 'Dewi', 'PEMILIK', 0, NULL, ?, ?, 'Handover v10', ?)
            """.trimIndent(),
            arrayOf<Any?>(
                handoverId,
                bizId,
                orderId,
                "idem-ho-$handoverId",
                validSha256Hex2,
                ownerId,
                now - 5_000L,
                now - 5_000L
            )
        )
        db.execSQL(
            """
            INSERT INTO order_handover_items (
                id, business_id, order_id, handover_id, order_item_id, quantity_handed_over, created_at
            ) VALUES (?, ?, ?, ?, ?, 2, ?)
            """.trimIndent(),
            arrayOf<Any?>(handoverItemId, bizId, orderId, handoverId, orderItemId, now - 5_000L)
        )
        if (handoverStatus != OrderHandoverStatus.COMPLETED.name) {
            db.execSQL(
                "UPDATE order_handovers SET handover_status = ? WHERE id = ?",
                arrayOf<Any?>(handoverStatus, handoverId)
            )
        }
        db.execSQL(
            """
            INSERT INTO audit_logs (
                id, business_id, actor_user_id, actor_type, action, entity_type, entity_id,
                before_data, after_data, reason, device_id, correlation_id, created_at
            ) VALUES (?, ?, ?, 'USER', 'HANDOVER_EXECUTED', 'ORDER_HANDOVER', ?, NULL, '{"schema_version":1}', NULL, NULL, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>("aud-$handoverId", bizId, ownerId, handoverId, "idem-ho-$handoverId", now - 5_000L)
        )
    }

    private fun assertZeroC16Artifacts(rawDb: SQLiteDatabase, contextLabel: String) {
        val triggerPlaceholders = c16TriggerNames.joinToString(", ") { "'$it'" }
        rawDb.rawQuery(
            """
            SELECT name, type FROM sqlite_master
            WHERE name = 'order_handover_cancellations'
               OR name IN ($triggerPlaceholders)
               OR name LIKE 'ux_c16_%'
               OR name LIKE 'idx_c16_%'
               OR name LIKE 'trg_c16_%'
            """.trimIndent(),
            null
        ).use { c ->
            val found = mutableListOf<String>()
            while (c.moveToNext()) {
                found += "${c.getString(1)}:${c.getString(0)}"
            }
            assertTrue(
                "$contextLabel must leave 0 C16 artifacts in sqlite_master, found: $found",
                found.isEmpty()
            )
        }
    }

    @Test
    fun `C16-01 empty v10 database migrates cleanly to v11 with C16 table empty`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("c16_mig_empty_10_11")

        try {
            createVersionDatabaseFromSchema(context, 10, dbName) { _ -> }

            val upgraded = Room.databaseBuilder(context, HistoricalV11AppDatabase::class.java, dbName)
                .addMigrations(AppDatabase.MIGRATION_10_11)
                .allowMainThreadQueries()
                .build()
            try {
                val sqlite = upgraded.openHelper.writableDatabase
                assertEquals(11, sqlite.version)
                assertTrue(listDomainTables(sqlite).contains("order_handover_cancellations"))
                assertEquals(0, queryCount(sqlite, "order_handover_cancellations"))
                assertFalse(sqlite.query("PRAGMA foreign_key_check").use { it.moveToNext() })
                assertEquals(listOf("ok"), readIntegrityCheck(sqlite))
            } finally {
                upgraded.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }

    @Test
    fun `C16-02 populated v10 database preserves all A, B, C1-C15 rows and creates empty C16 table`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("c16_mig_populated_10_11")

        try {
            createVersionDatabaseFromSchema(context, 10, dbName) { db10 ->
                seedV10TenantWithHandover(
                    db = db10,
                    bizId = "biz-c16-a",
                    businessName = "Zamira A",
                    ownerId = "usr-c16-a",
                    custId = "cust-c16-a",
                    catId = "cat-c16-a",
                    svcId = "svc-c16-a",
                    workflowId = "wf-c16-a",
                    stageId = "stg-c16-a",
                    orderId = "ord-c16-a",
                    orderItemId = "oi-c16-a",
                    itemStageId = "ois-c16-a",
                    handoverId = "ho-c16-a",
                    handoverItemId = "hoi-c16-a",
                    handoverStatus = OrderHandoverStatus.COMPLETED.name
                )
                seedV10TenantWithHandover(
                    db = db10,
                    bizId = "biz-c16-b",
                    businessName = "Zamira B",
                    ownerId = "usr-c16-b",
                    custId = "cust-c16-b",
                    catId = "cat-c16-b",
                    svcId = "svc-c16-b",
                    workflowId = "wf-c16-b",
                    stageId = "stg-c16-b",
                    orderId = "ord-c16-b",
                    orderItemId = "oi-c16-b",
                    itemStageId = "ois-c16-b",
                    handoverId = "ho-c16-b",
                    handoverItemId = "hoi-c16-b",
                    handoverStatus = OrderHandoverStatus.CANCELLED.name
                )
            }

            val upgraded = Room.databaseBuilder(context, HistoricalV11AppDatabase::class.java, dbName)
                .addMigrations(AppDatabase.MIGRATION_10_11)
                .allowMainThreadQueries()
                .build()
            try {
                val sqlite = upgraded.openHelper.writableDatabase
                assertEquals(11, sqlite.version)
                assertEquals(2, upgraded.businessDao().count())
                assertEquals(2, upgraded.userDao().countAll())
                assertEquals(2, upgraded.orderReferenceDao().countAllOrders())
                assertEquals(2, queryCount(sqlite, "order_handovers"))
                assertEquals(2, queryCount(sqlite, "order_handover_items"))
                assertEquals(2, queryCount(sqlite, "production_stage_events"))
                assertEquals(2, upgraded.auditLogDao().countAll())

                val hoA = upgraded.orderHandoverDao().getByIdSync("biz-c16-a", "ho-c16-a")!!
                val hoB = upgraded.orderHandoverDao().getByIdSync("biz-c16-b", "ho-c16-b")!!
                assertEquals(OrderHandoverStatus.COMPLETED.name, hoA.handoverStatus)
                assertEquals(OrderHandoverStatus.CANCELLED.name, hoB.handoverStatus)

                // No synthetic C16 rows inserted during migration
                assertEquals(0, upgraded.orderHandoverCancellationDao().countByBusinessSync("biz-c16-a"))
                assertEquals(0, upgraded.orderHandoverCancellationDao().countByBusinessSync("biz-c16-b"))
                assertFalse(sqlite.query("PRAGMA foreign_key_check").use { it.moveToNext() })
            } finally {
                upgraded.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }

    @Test
    fun `C16-03 opening v10 database without MIGRATION_10_11 fails cleanly and keeps v10`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("c16_missing_mig")

        try {
            createVersionDatabaseFromSchema(context, 10, dbName) { db10 ->
                seedV10TenantWithHandover(
                    db = db10,
                    bizId = "biz-nomig",
                    businessName = "Zamira NoMig",
                    ownerId = "usr-nomig",
                    custId = "cust-nomig",
                    catId = "cat-nomig",
                    svcId = "svc-nomig",
                    workflowId = "wf-nomig",
                    stageId = "stg-nomig",
                    orderId = "ord-nomig",
                    orderItemId = "oi-nomig",
                    itemStageId = "ois-nomig",
                    handoverId = "ho-nomig",
                    handoverItemId = "hoi-nomig"
                )
            }

            val withoutMigration = Room.databaseBuilder(context, HistoricalV11AppDatabase::class.java, dbName)
                .allowMainThreadQueries()
                .build()
            var threw = false
            try {
                withoutMigration.openHelper.writableDatabase
            } catch (_: IllegalStateException) {
                threw = true
            } finally {
                withoutMigration.close()
            }
            assertTrue("Opening v10 DB on v11 AppDatabase without MIGRATION_10_11 must throw", threw)

            val ro = SQLiteDatabase.openDatabase(
                context.getDatabasePath(dbName).absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY
            )
            try {
                assertEquals(10, ro.version)
                assertZeroC16Artifacts(ro, "Missing MIGRATION_10_11 failure")
            } finally {
                ro.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }

    @Test
    fun `C16-04 MIGRATION_10_11 does not mask unexpected existing C16 table and mid-migration failure rolls back cleanly`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val preExistingC16Db = isolatedDbName("c16_unexpected_table")
        val midHookFailDb = isolatedDbName("c16_mid_hook_fail")
        val postTriggerFailDb = isolatedDbName("c16_post_trg_fail")

        try {
            // 4a. Strict CREATE TABLE (no IF NOT EXISTS): pre-existing C16 table causes migration failure
            createVersionDatabaseFromSchema(context, 10, preExistingC16Db) { db10 ->
                db10.execSQL("CREATE TABLE `order_handover_cancellations` (`id` TEXT PRIMARY KEY NOT NULL)")
            }
            val collisionDb = Room.databaseBuilder(context, HistoricalV11AppDatabase::class.java, preExistingC16Db)
                .addMigrations(AppDatabase.MIGRATION_10_11)
                .allowMainThreadQueries()
                .build()
            var failedOnExistingTable = false
            try {
                collisionDb.openHelper.writableDatabase
            } catch (_: SQLiteException) {
                failedOnExistingTable = true
            } finally {
                collisionDb.close()
            }
            assertTrue("MIGRATION_10_11 must fail rather than mask pre-existing C16 table", failedOnExistingTable)

            // 4b. Mid-migration exception after DDL creation rolls back C16 table cleanly
            createVersionDatabaseFromSchema(context, 10, midHookFailDb) { db10 ->
                seedV10TenantWithHandover(
                    db = db10,
                    bizId = "biz-rb-1",
                    businessName = "Zamira RB 1",
                    ownerId = "usr-rb-1",
                    custId = "cust-rb-1",
                    catId = "cat-rb-1",
                    svcId = "svc-rb-1",
                    workflowId = "wf-rb-1",
                    stageId = "stg-rb-1",
                    orderId = "ord-rb-1",
                    orderItemId = "oi-rb-1",
                    itemStageId = "ois-rb-1",
                    handoverId = "ho-rb-1",
                    handoverItemId = "hoi-rb-1"
                )
            }
            val midHookMigration = object : Migration(10, 11) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    AppDatabase.migrate10To11(db) { afterCreateDb ->
                        assertTrue(listDomainTables(afterCreateDb).contains("order_handover_cancellations"))
                        throw IllegalStateException("Injected v10->v11 mid-migration failure")
                    }
                }
            }
            val dbMidFail = Room.databaseBuilder(context, HistoricalV11AppDatabase::class.java, midHookFailDb)
                .addMigrations(midHookMigration)
                .allowMainThreadQueries()
                .build()
            var midFailed = false
            try {
                dbMidFail.openHelper.writableDatabase
            } catch (e: IllegalStateException) {
                midFailed = e.message.orEmpty().contains("Injected v10->v11 mid-migration failure")
            } finally {
                dbMidFail.close()
            }
            assertTrue(midFailed)

            val roMid = SQLiteDatabase.openDatabase(
                context.getDatabasePath(midHookFailDb).absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY
            )
            try {
                assertEquals(10, roMid.version)
                assertZeroC16Artifacts(roMid, "Mid-migration rollback")
            } finally {
                roMid.close()
            }
            val reopenedV10Mid = Room.databaseBuilder(context, HistoricalV10AppDatabase::class.java, midHookFailDb)
                .allowMainThreadQueries()
                .build()
            try {
                assertEquals(10, reopenedV10Mid.openHelper.writableDatabase.version)
                assertNotNull(reopenedV10Mid.orderHandoverDao().getByIdSync("biz-rb-1", "ho-rb-1"))
            } finally {
                reopenedV10Mid.close()
            }

            // 4c. Trigger abort inside same transaction after MIGRATION_10_11 rolls back C16 DDL + triggers
            createVersionDatabaseFromSchema(context, 10, postTriggerFailDb) { db10 ->
                seedV10TenantWithHandover(
                    db = db10,
                    bizId = "biz-rb-2",
                    businessName = "Zamira RB 2",
                    ownerId = "usr-rb-2",
                    custId = "cust-rb-2",
                    catId = "cat-rb-2",
                    svcId = "svc-rb-2",
                    workflowId = "wf-rb-2",
                    stageId = "stg-rb-2",
                    orderId = "ord-rb-2",
                    orderItemId = "oi-rb-2",
                    itemStageId = "ois-rb-2",
                    handoverId = "ho-rb-2",
                    handoverItemId = "hoi-rb-2"
                )
            }
            val postTriggerFailMigration = object : Migration(10, 11) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    AppDatabase.MIGRATION_10_11.migrate(db)
                    // Invalid payload_hash fires C16 BEFORE INSERT trigger inside same transaction
                    db.execSQL(
                        """
                        INSERT INTO `order_handover_cancellations` (
                            `id`, `business_id`, `handover_id`, `idempotency_key`,
                            `payload_hash`, `reason`, `cancelled_by_user_id`, `created_at`
                        ) VALUES ('bad-c16', 'biz-rb-2', 'ho-rb-2', 'idem-rb-2', 'bad-hash', 'Batal', 'usr-rb-2', 1000)
                        """.trimIndent()
                    )
                }
            }
            val dbPostFail = Room.databaseBuilder(context, HistoricalV11AppDatabase::class.java, postTriggerFailDb)
                .addMigrations(postTriggerFailMigration)
                .allowMainThreadQueries()
                .build()
            var trgAborted = false
            try {
                dbPostFail.openHelper.writableDatabase
            } catch (_: SQLiteConstraintException) {
                trgAborted = true
            } finally {
                dbPostFail.close()
            }
            assertTrue(trgAborted)

            val roPost = SQLiteDatabase.openDatabase(
                context.getDatabasePath(postTriggerFailDb).absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY
            )
            try {
                assertEquals(10, roPost.version)
                assertZeroC16Artifacts(roPost, "Post-trigger abort rollback")
            } finally {
                roPost.close()
            }
        } finally {
            deleteDbFiles(context, preExistingC16Db)
            deleteDbFiles(context, midHookFailDb)
            deleteDbFiles(context, postTriggerFailDb)
        }
    }

    @Test
    fun `C16-05 migrated v11 enforces tenant-aware FKs, ON DELETE RESTRICT, validation triggers, unique constraints, and append-only`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("c16_constraints_11")

        try {
            createVersionDatabaseFromSchema(context, 10, dbName) { db10 ->
                seedV10TenantWithHandover(
                    db = db10,
                    bizId = "biz-a",
                    businessName = "Zamira A",
                    ownerId = "usr-a",
                    custId = "cust-a",
                    catId = "cat-a",
                    svcId = "svc-a",
                    workflowId = "wf-a",
                    stageId = "stg-a",
                    orderId = "ord-a",
                    orderItemId = "oi-a",
                    itemStageId = "ois-a",
                    handoverId = "ho-a",
                    handoverItemId = "hoi-a"
                )
                seedV10TenantWithHandover(
                    db = db10,
                    bizId = "biz-b",
                    businessName = "Zamira B",
                    ownerId = "usr-b",
                    custId = "cust-b",
                    catId = "cat-b",
                    svcId = "svc-b",
                    workflowId = "wf-b",
                    stageId = "stg-b",
                    orderId = "ord-b",
                    orderItemId = "oi-b",
                    itemStageId = "ois-b",
                    handoverId = "ho-b",
                    handoverItemId = "hoi-b"
                )
                // Second handover under biz-a to test unique(business_id, idempotency_key) across different handovers
                db10.execSQL(
                    """
                    INSERT INTO order_handovers (
                        id, business_id, order_id, handover_number, idempotency_key, payload_hash,
                        handover_status, recipient_name, recipient_relation, payment_override_used,
                        override_reason, handed_over_by_user_id, handed_over_at, notes, created_at
                    ) VALUES ('ho-a-2', 'biz-a', 'ord-a', 2, 'idem-ho-a2', ?, 'COMPLETED', 'Dewi', NULL, 0, NULL, 'usr-a', ?, NULL, ?)
                    """.trimIndent(),
                    arrayOf<Any?>(validSha256Hex2, baseUtcMillis - 4_000L, baseUtcMillis - 4_000L)
                )
            }

            val migratedDb = Room.databaseBuilder(context, HistoricalV11AppDatabase::class.java, dbName)
                .addMigrations(AppDatabase.MIGRATION_10_11)
                .addCallback(AppDatabase.constraintCallback)
                .allowMainThreadQueries()
                .build()
            try {
                val sqlite = migratedDb.openHelper.writableDatabase
                assertEquals(11, sqlite.version)

                // Helper to assert SQLiteConstraintException on bad inserts
                fun assertConstraintFails(sql: String, args: Array<Any?>, msg: String) {
                    var failed = false
                    try {
                        sqlite.execSQL(sql, args)
                    } catch (_: SQLiteConstraintException) {
                        failed = true
                    }
                    assertTrue(msg, failed)
                }

                val insertSql = """
                    INSERT INTO order_handover_cancellations (
                        id, business_id, handover_id, idempotency_key, payload_hash, reason, cancelled_by_user_id, created_at
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """.trimIndent()

                // 1. Blank / whitespace / tab / CR / LF rejected
                assertConstraintFails(
                    insertSql,
                    arrayOf(" \t\n", "biz-a", "ho-a", "idem-1", validSha256Hex, "Salah input", "usr-a", baseUtcMillis),
                    "Blank id must be rejected"
                )
                assertConstraintFails(
                    insertSql,
                    arrayOf("c16-blank-key", "biz-a", "ho-a", "\t\r\n ", validSha256Hex, "Salah input", "usr-a", baseUtcMillis),
                    "Blank idempotency_key must be rejected"
                )
                assertConstraintFails(
                    insertSql,
                    arrayOf("c16-blank-reason", "biz-a", "ho-a", "idem-1", validSha256Hex, "   \t", "usr-a", baseUtcMillis),
                    "Blank reason must be rejected"
                )

                // 2. Payload hash validation (64-hex lowercase only)
                assertConstraintFails(
                    insertSql,
                    arrayOf("c16-short-hash", "biz-a", "ho-a", "idem-1", validSha256Hex.dropLast(1), "Batal", "usr-a", baseUtcMillis),
                    "63-char hash must be rejected"
                )
                assertConstraintFails(
                    insertSql,
                    arrayOf("c16-upper-hash", "biz-a", "ho-a", "idem-1", validSha256Hex.uppercase(), "Batal", "usr-a", baseUtcMillis),
                    "Uppercase hex hash must be rejected"
                )
                assertConstraintFails(
                    insertSql,
                    arrayOf("c16-nonhex-hash", "biz-a", "ho-a", "idem-1", "g" + validSha256Hex.drop(1), "Batal", "usr-a", baseUtcMillis),
                    "Non-hex char in hash must be rejected"
                )

                // 3. Negative created_at rejected
                assertConstraintFails(
                    insertSql,
                    arrayOf("c16-neg-ts", "biz-a", "ho-a", "idem-1", validSha256Hex, "Batal", "usr-a", -1L),
                    "Negative created_at must be rejected"
                )

                // 4. Tenant-aware composite FK checks
                assertConstraintFails(
                    insertSql,
                    arrayOf("c16-bad-biz", "biz-missing", "ho-a", "idem-1", validSha256Hex, "Batal", "usr-a", baseUtcMillis),
                    "Unknown business_id must fail FK"
                )
                assertConstraintFails(
                    insertSql,
                    arrayOf("c16-cross-ho", "biz-a", "ho-b", "idem-1", validSha256Hex, "Batal", "usr-a", baseUtcMillis),
                    "Cross-business handover_id must fail composite FK"
                )
                assertConstraintFails(
                    insertSql,
                    arrayOf("c16-cross-usr", "biz-a", "ho-a", "idem-1", validSha256Hex, "Batal", "usr-b", baseUtcMillis),
                    "Cross-business cancelled_by_user_id must fail composite FK"
                )

                // 5. Valid inserts in biz-a and biz-b with SAME idempotency_key ("shared-cancel-key") succeed cleanly
                sqlite.execSQL(
                    insertSql,
                    arrayOf("c16-a-1", "biz-a", "ho-a", "shared-cancel-key", validSha256Hex, "Salah item", "usr-a", baseUtcMillis)
                )
                sqlite.execSQL(
                    insertSql,
                    arrayOf("c16-b-1", "biz-b", "ho-b", "shared-cancel-key", validSha256Hex2, "Salah item B", "usr-b", baseUtcMillis)
                )
                assertEquals(1, migratedDb.orderHandoverCancellationDao().countByBusinessSync("biz-a"))
                assertEquals(1, migratedDb.orderHandoverCancellationDao().countByBusinessSync("biz-b"))

                // 6. UNIQUE(business_id, idempotency_key) & UNIQUE(business_id, handover_id)
                assertConstraintFails(
                    insertSql,
                    arrayOf("c16-dup-key", "biz-a", "ho-a-2", "shared-cancel-key", validSha256Hex, "Batal lagi", "usr-a", baseUtcMillis),
                    "Duplicate (business_id, idempotency_key) must fail UNIQUE"
                )
                assertConstraintFails(
                    insertSql,
                    arrayOf("c16-dup-ho", "biz-a", "ho-a", "another-key", validSha256Hex, "Batal lagi", "usr-a", baseUtcMillis),
                    "Duplicate (business_id, handover_id) must fail UNIQUE"
                )

                // 7. ON DELETE RESTRICT on parent order_handovers & users
                assertConstraintFails(
                    "DELETE FROM order_handovers WHERE id = 'ho-a'",
                    emptyArray(),
                    "Deleting handover referenced by C16 must fail ON DELETE RESTRICT"
                )
                assertConstraintFails(
                    "DELETE FROM users WHERE id = 'usr-a'",
                    emptyArray(),
                    "Deleting user referenced by C16 must fail ON DELETE RESTRICT"
                )

                // 8. Append-only: UPDATE & DELETE on C16 rejected
                assertConstraintFails(
                    "UPDATE order_handover_cancellations SET reason = 'Diubah' WHERE id = 'c16-a-1'",
                    emptyArray(),
                    "UPDATE on C16 must be rejected by append-only trigger"
                )
                assertConstraintFails(
                    "DELETE FROM order_handover_cancellations WHERE id = 'c16-a-1'",
                    emptyArray(),
                    "DELETE on C16 must be rejected by append-only trigger"
                )
            } finally {
                migratedDb.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }

    @Test
    fun `C16-06 migrated v11 matches fresh AppDatabase v11 schema, identity hash, triggers, partial indexes, and clean PRAGMAs`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val migratedDbName = isolatedDbName("c16_parity_mig")
        val freshDbName = isolatedDbName("c16_parity_fresh")

        try {
            createVersionDatabaseFromSchema(context, 10, migratedDbName) { db10 ->
                seedV10TenantWithHandover(
                    db = db10,
                    bizId = "biz-par-11",
                    businessName = "Zamira Parity 11",
                    ownerId = "usr-par-11",
                    custId = "cust-par-11",
                    catId = "cat-par-11",
                    svcId = "svc-par-11",
                    workflowId = "wf-par-11",
                    stageId = "stg-par-11",
                    orderId = "ord-par-11",
                    orderItemId = "oi-par-11",
                    itemStageId = "ois-par-11",
                    handoverId = "ho-par-11",
                    handoverItemId = "hoi-par-11"
                )
            }

            // Open WITHOUT constraintCallback to prove MIGRATION_10_11 installs all C16 triggers itself
            val migratedDb = Room.databaseBuilder(context, HistoricalV11AppDatabase::class.java, migratedDbName)
                .addMigrations(AppDatabase.MIGRATION_10_11)
                .allowMainThreadQueries()
                .build()
            val freshDb = Room.databaseBuilder(context, HistoricalV11AppDatabase::class.java, freshDbName)
                .addCallback(AppDatabase.constraintCallback)
                .allowMainThreadQueries()
                .build()

            try {
                val migSql = migratedDb.openHelper.writableDatabase
                val freshSql = freshDb.openHelper.writableDatabase

                assertEquals(11, migSql.version)
                assertEquals(11, freshSql.version)

                val freshTables = listDomainTables(freshSql)
                val migratedTables = listDomainTables(migSql)
                assertEquals(41, freshTables.size)
                assertEquals(freshTables, migratedTables)
                assertTrue(migratedTables.contains("order_handover_cancellations"))

                // Out-of-scope Domain D / G future tables must not exist
                assertFalse(migratedTables.contains("payments"))
                assertFalse(migratedTables.contains("invoices"))
                assertFalse(migratedTables.contains("production_batches"))

                val expectedV11Hash = readExportedSchemaJson(11).getString("identityHash")
                assertEquals(expectedV11Hash, readIdentityHash(migSql))
                assertEquals(expectedV11Hash, readIdentityHash(freshSql))

                for (table in freshTables) {
                    assertEquals(
                        "CREATE TABLE SQL mismatch on `$table`",
                        normalizeTableSql(readTableCreateSql(freshSql, table)),
                        normalizeTableSql(readTableCreateSql(migSql, table))
                    )
                    assertEquals("Column mismatch on `$table`", readColumns(freshSql, table), readColumns(migSql, table))
                    assertEquals("FK mismatch on `$table`", readForeignKeys(freshSql, table), readForeignKeys(migSql, table))
                    assertEquals("Index mismatch on `$table`", readIndices(freshSql, table), readIndices(migSql, table))
                }

                AppDatabase.verifyManagedPartialIndexesStrict(migSql)
                AppDatabase.verifyManagedPartialIndexesStrict(freshSql)
                AppDatabase.verifyManagedTriggersStrict(migSql)
                AppDatabase.verifyManagedTriggersStrict(freshSql)

                val migPartials = readPartialIndices(migSql)
                val freshPartials = readPartialIndices(freshSql)
                assertEquals(HistoricalV11AppDatabase.canonicalPartialIndexSpecsV11().size, migPartials.size)
                assertEquals(freshPartials, migPartials)

                val migTriggers = readTriggers(migSql)
                val freshTriggers = readTriggers(freshSql)
                assertEquals(HistoricalV11AppDatabase.canonicalTriggerSpecsV11().size, migTriggers.size)
                assertEquals(freshTriggers, migTriggers)
                c16TriggerNames.forEach { triggerName ->
                    assertTrue("Missing C16 trigger `$triggerName`", migTriggers.containsKey(triggerName))
                }

                assertEquals(listOf("ok"), readIntegrityCheck(migSql))
                migSql.query("PRAGMA foreign_key_check").use { c -> assertEquals(0, c.count) }
            } finally {
                migratedDb.close()
                freshDb.close()
            }

            // Reopen with production constraintCallback to verify PRAGMA foreign_keys = 1
            val prodOpened = Room.databaseBuilder(context, HistoricalV11AppDatabase::class.java, migratedDbName)
                .addMigrations(AppDatabase.MIGRATION_10_11)
                .addCallback(AppDatabase.constraintCallback)
                .allowMainThreadQueries()
                .build()
            try {
                val sqlite = prodOpened.openHelper.writableDatabase
                val fkEnabled = sqlite.query("PRAGMA foreign_keys").use { c ->
                    assertTrue(c.moveToFirst())
                    c.getInt(0)
                }
                assertEquals(1, fkEnabled)
                sqlite.query("PRAGMA foreign_key_check").use { c -> assertEquals(0, c.count) }
            } finally {
                prodOpened.close()
            }
        } finally {
            deleteDbFiles(context, migratedDbName)
            deleteDbFiles(context, freshDbName)
        }
    }

    @Test
    fun `C16-07 full migration chain v1 through v11 upgrades cleanly with zero FK errors and matches v11 schema`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val chainDbName = isolatedDbName("c16_chain_1_11")
        val bizId = "biz-chain-1-11"

        try {
            createVersionDatabaseFromSchema(context, 1, chainDbName, installTriggersAndPartialIndexes = false) { db1 ->
                db1.execSQL(
                    """
                    INSERT INTO businesses (
                        id, central_business_id, business_name, owner_name, owner_phone,
                        business_address, business_status, registration_status, identity_verified_at,
                        business_timezone, created_at, updated_at
                    ) VALUES (?, NULL, 'Zamira Chain', 'Owner Chain', '0811111111', 'Jl. Rantai', 'ACTIVE', 'LOCAL_ONLY', NULL, 'Asia/Jakarta', ?, ?)
                    """.trimIndent(),
                    arrayOf<Any?>(bizId, baseUtcMillis - 100_000L, baseUtcMillis - 100_000L)
                )
            }

            val upgradedDb = Room.databaseBuilder(context, HistoricalV11AppDatabase::class.java, chainDbName)
                .addMigrations(
                    AppDatabase.MIGRATION_1_2,
                    AppDatabase.MIGRATION_2_3,
                    AppDatabase.MIGRATION_3_4,
                    AppDatabase.MIGRATION_4_5,
                    AppDatabase.MIGRATION_5_6,
                    AppDatabase.MIGRATION_6_7,
                    AppDatabase.MIGRATION_7_8,
                    AppDatabase.MIGRATION_8_9,
                    AppDatabase.MIGRATION_9_10,
                    AppDatabase.MIGRATION_10_11
                )
                .addCallback(AppDatabase.constraintCallback)
                .allowMainThreadQueries()
                .build()
            try {
                val sqlite = upgradedDb.openHelper.writableDatabase
                assertEquals(11, sqlite.version)
                assertEquals("Zamira Chain", upgradedDb.businessDao().getBusinessByIdSync(bizId)!!.businessName)
                assertEquals(1, queryCountForBusiness(sqlite, "production_workflows", bizId))
                assertEquals(8, queryCountForBusiness(sqlite, "production_stages", bizId))
                assertEquals(0, upgradedDb.orderHandoverCancellationDao().countByBusinessSync(bizId))
                assertEquals(readExportedSchemaJson(11).getString("identityHash"), readIdentityHash(sqlite))
                AppDatabase.verifyManagedPartialIndexesStrict(sqlite)
                AppDatabase.verifyManagedTriggersStrict(sqlite)
                sqlite.query("PRAGMA foreign_key_check").use { c -> assertEquals(0, c.count) }
                assertEquals(listOf("ok"), readIntegrityCheck(sqlite))
            } finally {
                upgradedDb.close()
            }
        } finally {
            deleteDbFiles(context, chainDbName)
        }
    }

    private fun queryCount(db: SupportSQLiteDatabase, table: String): Int {
        return db.query("SELECT COUNT(*) FROM `$table`").use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }
    }

    private fun queryCountForBusiness(db: SupportSQLiteDatabase, table: String, businessId: String): Int {
        return db.query("SELECT COUNT(*) FROM `$table` WHERE business_id = ?", arrayOf(businessId)).use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }
    }

    private fun listDomainTables(db: SupportSQLiteDatabase): List<String> {
        val out = mutableListOf<String>()
        db.query(
            """
            SELECT name FROM sqlite_master
            WHERE type = 'table'
              AND name NOT LIKE 'sqlite_%'
              AND name != 'android_metadata'
              AND name != 'room_master_table'
            ORDER BY name
            """.trimIndent()
        ).use { c ->
            while (c.moveToNext()) out.add(c.getString(0))
        }
        return out
    }

    private fun readIdentityHash(db: SupportSQLiteDatabase): String =
        db.query("SELECT identity_hash FROM room_master_table WHERE id = 42 LIMIT 1").use { c ->
            assertTrue(c.moveToFirst())
            c.getString(0)
        }

    private fun readTableCreateSql(db: SupportSQLiteDatabase, table: String): String =
        db.query("SELECT sql FROM sqlite_master WHERE type = 'table' AND name = ?", arrayOf(table)).use { c ->
            assertTrue("Missing table `$table` in sqlite_master", c.moveToFirst())
            c.getString(0)
        }

    private fun readColumns(db: SupportSQLiteDatabase, table: String): List<ColumnSpec> {
        val out = mutableListOf<ColumnSpec>()
        db.query("PRAGMA table_info(`$table`)").use { c ->
            while (c.moveToNext()) {
                out.add(
                    ColumnSpec(
                        name = c.getString(c.getColumnIndexOrThrow("name")),
                        type = c.getString(c.getColumnIndexOrThrow("type")),
                        notNull = c.getInt(c.getColumnIndexOrThrow("notnull")),
                        defaultValue = c.getString(c.getColumnIndexOrThrow("dflt_value")),
                        primaryKeyOrder = c.getInt(c.getColumnIndexOrThrow("pk"))
                    )
                )
            }
        }
        return out
    }

    private fun readForeignKeys(db: SupportSQLiteDatabase, table: String): List<ForeignKeySpec> {
        val grouped = linkedMapOf<Int, MutableList<Pair<Int, ForeignKeySpec>>>()
        db.query("PRAGMA foreign_key_list(`$table`)").use { c ->
            while (c.moveToNext()) {
                val id = c.getInt(c.getColumnIndexOrThrow("id"))
                val seq = c.getInt(c.getColumnIndexOrThrow("seq"))
                grouped.getOrPut(id) { mutableListOf() }.add(
                    seq to ForeignKeySpec(
                        table = c.getString(c.getColumnIndexOrThrow("table")),
                        fromColumns = listOf(c.getString(c.getColumnIndexOrThrow("from"))),
                        toColumns = listOf(c.getString(c.getColumnIndexOrThrow("to"))),
                        onUpdate = c.getString(c.getColumnIndexOrThrow("on_update")),
                        onDelete = c.getString(c.getColumnIndexOrThrow("on_delete"))
                    )
                )
            }
        }
        return grouped.values.map { parts ->
            val sorted = parts.sortedBy { it.first }
            ForeignKeySpec(
                table = sorted.first().second.table,
                fromColumns = sorted.flatMap { it.second.fromColumns },
                toColumns = sorted.flatMap { it.second.toColumns },
                onUpdate = sorted.first().second.onUpdate,
                onDelete = sorted.first().second.onDelete
            )
        }.sortedWith(compareBy({ it.table }, { it.fromColumns.joinToString(",") }))
    }

    private fun readIndices(db: SupportSQLiteDatabase, table: String): List<IndexSpec> {
        val out = mutableListOf<IndexSpec>()
        db.query("PRAGMA index_list(`$table`)").use { c ->
            while (c.moveToNext()) {
                val name = c.getString(c.getColumnIndexOrThrow("name"))
                val unique = c.getInt(c.getColumnIndexOrThrow("unique"))
                val cols = mutableListOf<Pair<Int, String>>()
                db.query("PRAGMA index_info(`$name`)").use { ic ->
                    while (ic.moveToNext()) {
                        cols.add(
                            ic.getInt(ic.getColumnIndexOrThrow("seqno")) to
                                ic.getString(ic.getColumnIndexOrThrow("name"))
                        )
                    }
                }
                out.add(IndexSpec(name, unique, cols.sortedBy { it.first }.map { it.second }))
            }
        }
        return out.sortedBy { it.name }
    }

    private fun readPartialIndices(db: SupportSQLiteDatabase): Map<String, Pair<String, String>> {
        val out = linkedMapOf<String, Pair<String, String>>()
        db.query("SELECT name, tbl_name, sql FROM sqlite_master WHERE type = 'index' AND sql LIKE '%WHERE%' ORDER BY name").use { c ->
            while (c.moveToNext()) {
                out[c.getString(0)] = c.getString(1) to AppDatabase.normalizeTriggerSql(c.getString(2) ?: "")
            }
        }
        return out
    }

    private fun readTriggers(db: SupportSQLiteDatabase): Map<String, String> {
        val out = linkedMapOf<String, String>()
        db.query("SELECT name, sql FROM sqlite_master WHERE type = 'trigger' ORDER BY name").use { c ->
            while (c.moveToNext()) {
                out[c.getString(0)] = AppDatabase.normalizeTriggerSql(c.getString(1) ?: "")
            }
        }
        return out
    }

    private fun readIntegrityCheck(db: SupportSQLiteDatabase): List<String> {
        val out = mutableListOf<String>()
        db.query("PRAGMA integrity_check").use { c ->
            while (c.moveToNext()) out.add(c.getString(0))
        }
        return out
    }

    private fun normalizeTableSql(sql: String): String {
        val collapsed = StringBuilder(sql.length)
        var i = 0
        var pendingSpace = false

        fun appendQuoted(closingChar: Char) {
            if (pendingSpace && collapsed.isNotEmpty()) {
                collapsed.append(' ')
            }
            pendingSpace = false
            collapsed.append(sql[i++])
            while (i < sql.length) {
                val ch = sql[i++]
                collapsed.append(ch)
                if (ch == closingChar) {
                    if (closingChar != ']' && i < sql.length && sql[i] == closingChar) {
                        collapsed.append(sql[i++])
                    } else {
                        break
                    }
                }
            }
        }

        while (i < sql.length) {
            val ch = sql[i]
            when {
                ch == '\'' || ch == '`' || ch == '"' -> appendQuoted(ch)
                ch == '[' -> appendQuoted(']')
                ch.isWhitespace() -> {
                    pendingSpace = true
                    i++
                }
                else -> {
                    if (pendingSpace && collapsed.isNotEmpty()) {
                        collapsed.append(' ')
                    }
                    pendingSpace = false
                    collapsed.append(ch)
                    i++
                }
            }
        }

        val normalized = StringBuilder(collapsed.length)
        var j = 0
        while (j < collapsed.length) {
            val ch = collapsed[j]
            if (ch == '\'' || ch == '`' || ch == '"' || ch == '[') {
                val closingChar = if (ch == '[') ']' else ch
                normalized.append(collapsed[j++])
                while (j < collapsed.length) {
                    val inner = collapsed[j++]
                    normalized.append(inner)
                    if (inner == closingChar) {
                        if (closingChar != ']' && j < collapsed.length && collapsed[j] == closingChar) {
                            normalized.append(collapsed[j++])
                        } else {
                            break
                        }
                    }
                }
                continue
            }

            if (ch == ' ' && j + 1 < collapsed.length && collapsed[j + 1] in charArrayOf('(', ')', ',', ';')) {
                j++
                continue
            }

            normalized.append(ch)
            if (ch == '(' && j + 1 < collapsed.length && collapsed[j + 1] == ' ') {
                j += 2
                continue
            }
            if (ch == ',' && j + 1 < collapsed.length && collapsed[j + 1] != ' ' && collapsed[j + 1] != ')') {
                normalized.append(' ')
            }
            j++
        }

        var result = normalized.toString().trim()
        if (result.endsWith(";")) {
            result = result.dropLast(1).trimEnd()
        }
        if (result.startsWith("CREATE TABLE IF NOT EXISTS ")) {
            result = "CREATE TABLE " + result.removePrefix("CREATE TABLE IF NOT EXISTS ")
        }
        return result
    }
}
