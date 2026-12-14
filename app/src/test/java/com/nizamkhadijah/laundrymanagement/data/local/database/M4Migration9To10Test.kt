package com.nizamkhadijah.laundrymanagement.data.local.database

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.domain.order.OrderStatus
import com.nizamkhadijah.laundrymanagement.domain.production.CanonicalMediumStage
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionWorkflowStatus
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionWorkflowType
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class M4Migration9To10Test {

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

    private val baseUtcMillis = 1_742_000_000_000L
    private val payloadHex = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"

    private val domainCTables = listOf(
        "production_workflows",
        "production_stages",
        "order_item_production_stages",
        "production_stage_events",
        "tasks",
        "task_assignees",
        "quality_checks",
        "quality_check_findings",
        "order_handovers",
        "order_handover_items",
        "incidents",
        "incident_events",
        "rework_jobs"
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

    private fun createV9DatabaseFromSchema(
        context: Context,
        dbName: String,
        seedBlock: (SupportSQLiteDatabase) -> Unit
    ) {
        val v9Node = readExportedSchemaJson(9)
        val entities = v9Node.getJSONArray("entities")
        val setupQueries = v9Node.getJSONArray("setupQueries")

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(9) {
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
                        AppDatabase.installCanonicalPartialIndexes(db)
                        AppDatabase.installConstraintTriggers(db)
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        try {
            helper.writableDatabase.use { db ->
                db.setForeignKeyConstraintsEnabled(true)
                assertEquals(9, db.version)
                seedBlock(db)
            }
        } finally {
            helper.close()
        }
    }

    private fun seedMinimalBusinessTree(
        db: SupportSQLiteDatabase,
        bizId: String,
        businessName: String,
        ownerId: String,
        custId: String,
        catId: String,
        svcId: String
    ) {
        val hash = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000)
            .hashPin("123456")

        db.execSQL(
            """
            INSERT INTO businesses (
                id, central_business_id, business_name, owner_name, owner_phone,
                business_address, business_status, registration_status, identity_verified_at,
                business_timezone, created_at, updated_at
            ) VALUES (?, NULL, ?, 'Owner', '0811111111', 'Jl. M4', 'ACTIVE', 'LOCAL_ONLY', NULL, 'Asia/Jakarta', ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(bizId, businessName, baseUtcMillis - 100_000L, baseUtcMillis - 100_000L)
        )
        db.execSQL(
            """
            INSERT INTO users (
                id, business_id, display_name, phone, pin_hash, pin_salt,
                role, status, created_at, last_login_at, must_change_pin
            ) VALUES (?, ?, 'Owner M4', '0811111111', ?, ?, 'OWNER', 'ACTIVE', ?, NULL, 0)
            """.trimIndent(),
            arrayOf<Any?>(ownerId, bizId, hash.pinHash, hash.pinSalt, baseUtcMillis - 90_000L)
        )
        db.execSQL(
            """
            INSERT INTO customers (
                id, business_id, customer_number, name, normalized_name,
                phone, normalized_phone, address, notes, status, credit_limit_amount, created_at, updated_at
            ) VALUES (?, ?, 'PEL-001', 'Siti', 'siti', '08123456789', '08123456789', 'Jl. Mawar', NULL, 'ACTIVE', 0, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(custId, bizId, baseUtcMillis - 80_000L, baseUtcMillis - 80_000L)
        )
        db.execSQL(
            """
            INSERT INTO service_categories (
                id, business_id, name, code, description, sort_order, status, created_at, updated_at
            ) VALUES (?, ?, 'Kiloan', 'KILOAN', NULL, 1, 'ACTIVE', ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(catId, bizId, baseUtcMillis - 75_000L, baseUtcMillis - 75_000L)
        )
        db.execSQL(
            """
            INSERT INTO services (
                id, business_id, category_id, service_code, name, unit_code, pricing_mode,
                base_price, estimated_duration_minutes, description, status, created_at, updated_at
            ) VALUES (?, ?, ?, 'KG_REG', 'Cuci Reguler', 'KG', 'PER_WEIGHT', 7000, 1440, NULL, 'ACTIVE', ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(svcId, bizId, catId, baseUtcMillis - 70_000L, baseUtcMillis - 70_000L)
        )
    }

    private fun insertLegacyOrder(
        db: SupportSQLiteDatabase,
        orderId: String,
        orderItemId: String,
        bizId: String,
        custId: String,
        ownerId: String,
        svcId: String,
        orderNumber: String,
        idempotencyKey: String,
        orderStatus: String,
        paymentStatus: String = "PAID"
    ) {
        val handedOverAt = if (orderStatus == "HANDED_OVER") baseUtcMillis - 5_000L else null
        val completedAt = if (orderStatus in setOf("READY_FOR_HANDOVER", "PARTIALLY_HANDED_OVER", "HANDED_OVER")) {
            baseUtcMillis - 10_000L
        } else {
            null
        }
        db.execSQL(
            """
            INSERT INTO orders (
                id, business_id, customer_id, order_number, idempotency_key, payload_hash,
                order_status, payment_status, subtotal, discount_total, additional_fee_total, grand_total,
                estimated_completion_at, actual_completed_at, handed_over_at, notes,
                created_by_user_id, created_at, updated_at
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, 14000, 0, 0, 14000, NULL, ?, ?, 'Hist', ?, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(
                orderId,
                bizId,
                custId,
                orderNumber,
                idempotencyKey,
                payloadHex,
                orderStatus,
                paymentStatus,
                completedAt,
                handedOverAt,
                ownerId,
                baseUtcMillis - 30_000L,
                baseUtcMillis - 5_000L
            )
        )
        db.execSQL(
            """
            INSERT INTO order_items (
                id, business_id, order_id, service_id, service_name_snapshot, service_code_snapshot,
                unit_code_snapshot, variant_id, variant_name_snapshot, quantity,
                actual_weight_grams, billable_weight_grams, unit_price, base_price_snapshot,
                pricing_formula_snapshot, line_subtotal, line_discount, line_additional_fee, line_total, created_at
            ) VALUES (?, ?, ?, ?, 'Cuci Reguler', 'KG_REG', 'KG', NULL, NULL, 1, 2000, 2000, 7000, 7000, '{"mode":"PER_WEIGHT"}', 14000, 0, 0, 14000, ?)
            """.trimIndent(),
            arrayOf<Any?>(orderItemId, bizId, orderId, svcId, baseUtcMillis - 30_000L)
        )
    }

    private fun assertZeroDomainCArtifacts(rawDb: SQLiteDatabase, contextLabel: String) {
        val tablePlaceholders = domainCTables.joinToString(", ") { "'$it'" }
        val domainCPartialIndexNames = DomainCDatabaseContract.canonicalPartialIndexSpecs
            .joinToString(", ") { "'${it.name}'" }
        val domainCTriggerNames = DomainCDatabaseContract.canonicalTriggerSpecs
            .joinToString(", ") { "'${it.name}'" }

        rawDb.rawQuery(
            """
            SELECT name, type FROM sqlite_master
            WHERE name IN ($tablePlaceholders)
               OR name IN ($domainCPartialIndexNames)
               OR name IN ($domainCTriggerNames)
               OR name LIKE 'ux_c%'
               OR name LIKE 'idx_c%'
               OR name LIKE 'trg_c%'
            """.trimIndent(),
            null
        ).use { c ->
            val found = mutableListOf<String>()
            while (c.moveToNext()) {
                found += "${c.getString(1)}:${c.getString(0)}"
            }
            assertTrue(
                "$contextLabel must leave 0 Domain C objects in sqlite_master, found: $found",
                found.isEmpty()
            )
        }
    }

    @Test
    fun `M4-3 case 1 - v9 database without orders migrates cleanly to v10`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("m4_3_zero_orders")
        val bizId = "biz-zero"

        try {
            createV9DatabaseFromSchema(context, dbName) { db9 ->
                seedMinimalBusinessTree(
                    db = db9,
                    bizId = bizId,
                    businessName = "Zamira Tanpa Order",
                    ownerId = "usr-zero",
                    custId = "cust-zero",
                    catId = "cat-zero",
                    svcId = "svc-zero"
                )
            }

            val migratedDb = Room.databaseBuilder(context, HistoricalV10AppDatabase::class.java, dbName)
                .addMigrations(AppDatabase.MIGRATION_9_10)
                .allowMainThreadQueries()
                .build()
            try {
                val sqlite = migratedDb.openHelper.writableDatabase
                assertEquals(10, sqlite.version)
                assertEquals(0, migratedDb.orderReferenceDao().countAllOrders())
                domainCTables.forEach { table ->
                    assertTrue("Missing Domain C table `$table`", listDomainTables(sqlite).contains(table))
                }
                assertEquals(1, queryCountForBusiness(sqlite, "production_workflows", bizId))
                val wf = migratedDb.productionWorkflowDao().getActiveDefaultSync(bizId)!!
                assertEquals(ProductionWorkflowType.MEDIUM.name, wf.workflowType)
                assertEquals(8, migratedDb.productionStageDao().listByWorkflowSync(bizId, wf.id).size)
                assertEquals(0, queryCount(sqlite, "order_item_production_stages"))
                assertEquals(0, queryCount(sqlite, "production_stage_events"))
                assertFalse(sqlite.query("PRAGMA foreign_key_check").use { it.moveToNext() })
            } finally {
                migratedDb.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }

    @Test
    fun `M4-3 case 2 - v9 database with terminal-only orders migrates cleanly and writes no synthetic C3 or C4`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("m4_3_terminal_only")
        val bizId = "biz-term"

        try {
            createV9DatabaseFromSchema(context, dbName) { db9 ->
                seedMinimalBusinessTree(
                    db = db9,
                    bizId = bizId,
                    businessName = "Zamira Terminal",
                    ownerId = "usr-term",
                    custId = "cust-term",
                    catId = "cat-term",
                    svcId = "svc-term"
                )
                insertLegacyOrder(
                    db = db9,
                    orderId = "ord-handed",
                    orderItemId = "oi-handed",
                    bizId = bizId,
                    custId = "cust-term",
                    ownerId = "usr-term",
                    svcId = "svc-term",
                    orderNumber = "ORD-202611-000001",
                    idempotencyKey = "idem-handed",
                    orderStatus = OrderStatus.HANDED_OVER.name,
                    paymentStatus = "PAID"
                )
                insertLegacyOrder(
                    db = db9,
                    orderId = "ord-cancel",
                    orderItemId = "oi-cancel",
                    bizId = bizId,
                    custId = "cust-term",
                    ownerId = "usr-term",
                    svcId = "svc-term",
                    orderNumber = "ORD-202611-000002",
                    idempotencyKey = "idem-cancel",
                    orderStatus = OrderStatus.CANCELLED.name,
                    paymentStatus = "UNPAID"
                )
            }

            val migratedDb = Room.databaseBuilder(context, HistoricalV10AppDatabase::class.java, dbName)
                .addMigrations(AppDatabase.MIGRATION_9_10)
                .allowMainThreadQueries()
                .build()
            try {
                val sqlite = migratedDb.openHelper.writableDatabase
                assertEquals(10, sqlite.version)
                assertEquals(2, migratedDb.orderReferenceDao().countAllOrders())
                assertEquals(OrderStatus.HANDED_OVER.name, migratedDb.orderDao().getByIdInBusinessSync(bizId, "ord-handed")!!.orderStatus)
                assertEquals(OrderStatus.CANCELLED.name, migratedDb.orderDao().getByIdInBusinessSync(bizId, "ord-cancel")!!.orderStatus)
                assertEquals(0, queryCount(sqlite, "order_item_production_stages"))
                assertEquals(0, queryCount(sqlite, "production_stage_events"))
                assertEquals(0, migratedDb.orderItemProductionStageDao().listByOrderSync(bizId, "ord-handed").size)
                assertEquals(0, migratedDb.orderItemProductionStageDao().listByOrderSync(bizId, "ord-cancel").size)
                assertFalse(sqlite.query("PRAGMA foreign_key_check").use { it.moveToNext() })
            } finally {
                migratedDb.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }

    @Test
    fun `M4-3 cases 3, 5, 6 - every nonterminal order status aborts migration, leaves zero Domain C objects, and reopens in HistoricalV9AppDatabase`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val nonTerminalStatuses = OrderStatus.entries.filter {
            it != OrderStatus.HANDED_OVER && it != OrderStatus.CANCELLED
        }
        assertEquals(
            setOf(
                OrderStatus.RECEIVED,
                OrderStatus.IN_PROGRESS,
                OrderStatus.READY_FOR_HANDOVER,
                OrderStatus.PARTIALLY_HANDED_OVER
            ),
            nonTerminalStatuses.toSet()
        )

        for (status in nonTerminalStatuses) {
            val dbName = isolatedDbName("m4_3_nonterm_${status.name.lowercase()}")
            val bizId = "biz-${status.name.lowercase()}"
            val orderId = "ord-${status.name.lowercase()}"

            try {
                createV9DatabaseFromSchema(context, dbName) { db9 ->
                    seedMinimalBusinessTree(
                        db = db9,
                        bizId = bizId,
                        businessName = "Zamira ${status.name}",
                        ownerId = "usr-${status.name}",
                        custId = "cust-${status.name}",
                        catId = "cat-${status.name}",
                        svcId = "svc-${status.name}"
                    )
                    insertLegacyOrder(
                        db = db9,
                        orderId = orderId,
                        orderItemId = "oi-${status.name}",
                        bizId = bizId,
                        custId = "cust-${status.name}",
                        ownerId = "usr-${status.name}",
                        svcId = "svc-${status.name}",
                        orderNumber = "ORD-202612-000001",
                        idempotencyKey = "idem-${status.name}",
                        orderStatus = status.name,
                        paymentStatus = "UNPAID"
                    )
                }

                val failingDb = Room.databaseBuilder(context, HistoricalV10AppDatabase::class.java, dbName)
                    .addMigrations(AppDatabase.MIGRATION_9_10)
                    .allowMainThreadQueries()
                    .build()
                var caughtError: Throwable? = null
                try {
                    failingDb.openHelper.writableDatabase
                } catch (e: IllegalStateException) {
                    caughtError = e
                } finally {
                    failingDb.close()
                }
                assertNotNull("Nonterminal status ${status.name} must abort migration", caughtError)
                assertTrue(
                    "Exception must mention DEC-154 and ${status.name}: ${caughtError?.message}",
                    caughtError!!.message.orEmpty().contains("DEC-154") &&
                        caughtError.message.orEmpty().contains(status.name)
                )

                val ro = SQLiteDatabase.openDatabase(
                    context.getDatabasePath(dbName).absolutePath,
                    null,
                    SQLiteDatabase.OPEN_READONLY
                )
                try {
                    assertEquals(9, ro.version)
                    assertZeroDomainCArtifacts(ro, "DEC-154 reject ${status.name}")
                    ro.rawQuery("SELECT order_status FROM orders WHERE id = ?", arrayOf(orderId)).use { c ->
                        assertTrue(c.moveToFirst())
                        assertEquals(status.name, c.getString(0))
                    }
                } finally {
                    ro.close()
                }

                val v9Reopened = Room.databaseBuilder(context, HistoricalV9AppDatabase::class.java, dbName)
                    .allowMainThreadQueries()
                    .build()
                try {
                    val v9Sqlite = v9Reopened.openHelper.writableDatabase
                    assertEquals(9, v9Sqlite.version)
                    val reloadedOrder = v9Reopened.orderDao().getByIdInBusinessSync(bizId, orderId)!!
                    assertEquals(status.name, reloadedOrder.orderStatus)
                    assertEquals(1, v9Reopened.orderDao().listItemsByOrderSync(bizId, orderId).size)
                } finally {
                    v9Reopened.close()
                }
            } finally {
                deleteDbFiles(context, dbName)
            }
        }
    }

    @Test
    fun `M4-3 cases 4, 5, 6 - mixed terminal and nonterminal orders aborts migration, leaves zero Domain C objects, and reopens in HistoricalV9AppDatabase`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("m4_3_mixed_orders")
        val bizId = "biz-mixed"

        try {
            createV9DatabaseFromSchema(context, dbName) { db9 ->
                seedMinimalBusinessTree(
                    db = db9,
                    bizId = bizId,
                    businessName = "Zamira Campur",
                    ownerId = "usr-mix",
                    custId = "cust-mix",
                    catId = "cat-mix",
                    svcId = "svc-mix"
                )
                insertLegacyOrder(
                    db = db9,
                    orderId = "ord-mix-done",
                    orderItemId = "oi-mix-done",
                    bizId = bizId,
                    custId = "cust-mix",
                    ownerId = "usr-mix",
                    svcId = "svc-mix",
                    orderNumber = "ORD-202612-000001",
                    idempotencyKey = "idem-mix-1",
                    orderStatus = OrderStatus.HANDED_OVER.name,
                    paymentStatus = "PAID"
                )
                insertLegacyOrder(
                    db = db9,
                    orderId = "ord-mix-cancel",
                    orderItemId = "oi-mix-cancel",
                    bizId = bizId,
                    custId = "cust-mix",
                    ownerId = "usr-mix",
                    svcId = "svc-mix",
                    orderNumber = "ORD-202612-000002",
                    idempotencyKey = "idem-mix-2",
                    orderStatus = OrderStatus.CANCELLED.name,
                    paymentStatus = "UNPAID"
                )
                insertLegacyOrder(
                    db = db9,
                    orderId = "ord-mix-active",
                    orderItemId = "oi-mix-active",
                    bizId = bizId,
                    custId = "cust-mix",
                    ownerId = "usr-mix",
                    svcId = "svc-mix",
                    orderNumber = "ORD-202612-000003",
                    idempotencyKey = "idem-mix-3",
                    orderStatus = OrderStatus.READY_FOR_HANDOVER.name,
                    paymentStatus = "PARTIAL"
                )
            }

            val failingDb = Room.databaseBuilder(context, HistoricalV10AppDatabase::class.java, dbName)
                .addMigrations(AppDatabase.MIGRATION_9_10)
                .allowMainThreadQueries()
                .build()
            var rejected = false
            try {
                failingDb.openHelper.writableDatabase
            } catch (e: IllegalStateException) {
                rejected = e.message.orEmpty().contains("DEC-154") &&
                    e.message.orEmpty().contains("READY_FOR_HANDOVER=1")
            } finally {
                failingDb.close()
            }
            assertTrue("Mixed terminal + nonterminal orders must fail DEC-154", rejected)

            val ro = SQLiteDatabase.openDatabase(
                context.getDatabasePath(dbName).absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY
            )
            try {
                assertEquals(9, ro.version)
                assertZeroDomainCArtifacts(ro, "Mixed terminal + nonterminal orders")
            } finally {
                ro.close()
            }

            val v9Reopened = Room.databaseBuilder(context, HistoricalV9AppDatabase::class.java, dbName)
                .allowMainThreadQueries()
                .build()
            try {
                assertEquals(9, v9Reopened.openHelper.writableDatabase.version)
                assertEquals(3, v9Reopened.orderReferenceDao().countAllOrders())
                assertEquals(OrderStatus.HANDED_OVER.name, v9Reopened.orderDao().getByIdInBusinessSync(bizId, "ord-mix-done")!!.orderStatus)
                assertEquals(OrderStatus.CANCELLED.name, v9Reopened.orderDao().getByIdInBusinessSync(bizId, "ord-mix-cancel")!!.orderStatus)
                assertEquals(OrderStatus.READY_FOR_HANDOVER.name, v9Reopened.orderDao().getByIdInBusinessSync(bizId, "ord-mix-active")!!.orderStatus)
            } finally {
                v9Reopened.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }

    @Test
    fun `M4-3 case 7 - mid-migration failure rollback leaves valid v9 database with zero Domain C objects and reopens in HistoricalV9AppDatabase`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val midDdlDbName = isolatedDbName("m4_3_mid_ddl_fail")
        val triggerAbortDbName = isolatedDbName("m4_3_mid_trg_fail")

        try {
            // 7a. Inject failure mid-way inside migrate9To10 right after Domain C tables are created (before partial indexes/triggers/seed)
            createV9DatabaseFromSchema(context, midDdlDbName) { db9 ->
                seedMinimalBusinessTree(
                    db = db9,
                    bizId = "biz-mid-1",
                    businessName = "Zamira Mid DDL",
                    ownerId = "usr-mid-1",
                    custId = "cust-mid-1",
                    catId = "cat-mid-1",
                    svcId = "svc-mid-1"
                )
                insertLegacyOrder(
                    db = db9,
                    orderId = "ord-mid-1",
                    orderItemId = "oi-mid-1",
                    bizId = "biz-mid-1",
                    custId = "cust-mid-1",
                    ownerId = "usr-mid-1",
                    svcId = "svc-mid-1",
                    orderNumber = "ORD-202610-000001",
                    idempotencyKey = "idem-mid-1",
                    orderStatus = OrderStatus.HANDED_OVER.name
                )
            }

            val midDdlInjectedMigration = object : Migration(9, 10) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    AppDatabase.migrate9To10(db) { afterTablesDb ->
                        assertTrue(listDomainTables(afterTablesDb).contains("production_workflows"))
                        throw IllegalStateException("Injected mid-DDL failure for rollback test")
                    }
                }
            }
            val dbMidDdl = Room.databaseBuilder(context, HistoricalV10AppDatabase::class.java, midDdlDbName)
                .addMigrations(midDdlInjectedMigration)
                .allowMainThreadQueries()
                .build()
            var midDdlFailed = false
            try {
                dbMidDdl.openHelper.writableDatabase
            } catch (e: IllegalStateException) {
                midDdlFailed = e.message.orEmpty().contains("Injected mid-DDL failure")
            } finally {
                dbMidDdl.close()
            }
            assertTrue(midDdlFailed)

            val roMid = SQLiteDatabase.openDatabase(
                context.getDatabasePath(midDdlDbName).absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY
            )
            try {
                assertEquals(9, roMid.version)
                assertZeroDomainCArtifacts(roMid, "Mid-DDL failure injection")
            } finally {
                roMid.close()
            }
            val v9ReopenedMid = Room.databaseBuilder(context, HistoricalV9AppDatabase::class.java, midDdlDbName)
                .allowMainThreadQueries()
                .build()
            try {
                assertEquals(9, v9ReopenedMid.openHelper.writableDatabase.version)
                assertEquals(1, v9ReopenedMid.orderReferenceDao().countAllOrders())
            } finally {
                v9ReopenedMid.close()
            }

            // 7b. Inject constraint abort after full MIGRATION_9_10 DDL + seed (before transaction commit)
            createV9DatabaseFromSchema(context, triggerAbortDbName) { db9 ->
                seedMinimalBusinessTree(
                    db = db9,
                    bizId = "biz-mid-2",
                    businessName = "Zamira Mid Trigger",
                    ownerId = "usr-mid-2",
                    custId = "cust-mid-2",
                    catId = "cat-mid-2",
                    svcId = "svc-mid-2"
                )
            }
            val postSeedTriggerFailMigration = object : Migration(9, 10) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    AppDatabase.MIGRATION_9_10.migrate(db)
                    // Violate C1 trigger inside same migration transaction to force full rollback
                    db.execSQL(
                        """
                        INSERT INTO `production_workflows` (
                            `id`, `business_id`, `name`, `workflow_type`, `description`,
                            `is_default`, `status`, `version_number`, `created_at`, `updated_at`
                        ) VALUES ('bad-wf', 'biz-mid-2', 'Bad', 'INVALID_TYPE', NULL, 0, 'ACTIVE', 2, 1000, 1000)
                        """.trimIndent()
                    )
                }
            }
            val dbTrg = Room.databaseBuilder(context, HistoricalV10AppDatabase::class.java, triggerAbortDbName)
                .addMigrations(postSeedTriggerFailMigration)
                .allowMainThreadQueries()
                .build()
            var trgAborted = false
            try {
                dbTrg.openHelper.writableDatabase
            } catch (_: SQLiteConstraintException) {
                trgAborted = true
            } finally {
                dbTrg.close()
            }
            assertTrue("Mid-migration trigger abort must propagate", trgAborted)

            val roTrg = SQLiteDatabase.openDatabase(
                context.getDatabasePath(triggerAbortDbName).absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY
            )
            try {
                assertEquals(9, roTrg.version)
                assertZeroDomainCArtifacts(roTrg, "Post-seed trigger abort rollback")
            } finally {
                roTrg.close()
            }
            val v9ReopenedTrg = Room.databaseBuilder(context, HistoricalV9AppDatabase::class.java, triggerAbortDbName)
                .allowMainThreadQueries()
                .build()
            try {
                assertEquals(9, v9ReopenedTrg.openHelper.writableDatabase.version)
                assertEquals("Zamira Mid Trigger", v9ReopenedTrg.businessDao().getBusinessByIdSync("biz-mid-2")!!.businessName)
            } finally {
                v9ReopenedTrg.close()
            }
        } finally {
            deleteDbFiles(context, midDdlDbName)
            deleteDbFiles(context, triggerAbortDbName)
        }
    }

    @Test
    fun `M4-3 cases 8, 9 - migration preserves all A, B, G, H, E legacy rows and seeds exact 1 MEDIUM workflow + 8 canonical stages per business`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("m4_3_preserve_and_seed")
        val bizA = "biz-a-preserve"
        val bizB = "biz-b-preserve"
        val ownerA = "usr-a-owner"
        val ownerB = "usr-b-owner"
        val custA = "cust-a-1"
        val catA = "cat-a-1"
        val svcA = "svc-a-1"
        val varA = "var-a-1"
        val feeA = "fee-a-1"
        val ordA = "ord-a-1"
        val oiA = "oi-a-1"
        val oaA = "oa-a-1"
        val revA = "rev-a-1"
        val seqA = "seq-a-1"
        val licA = "lic-a-1"
        val profA = "prof-a-1"
        val ruleA = "rule-a-1"
        val lotA = "lot-a-1"
        val txA = "tx-a-1"
        val allocA = "alloc-a-1"

        try {
            createV9DatabaseFromSchema(context, dbName) { db9 ->
                seedMinimalBusinessTree(
                    db = db9,
                    bizId = bizA,
                    businessName = "Zamira A",
                    ownerId = ownerA,
                    custId = custA,
                    catId = catA,
                    svcId = svcA
                )
                // Second business to prove multi-tenant seeding of 1 workflow + 8 stages per business
                seedMinimalBusinessTree(
                    db = db9,
                    bizId = bizB,
                    businessName = "Zamira B",
                    ownerId = ownerB,
                    custId = "cust-b-1",
                    catId = "cat-b-1",
                    svcId = "svc-b-1"
                )

                // Additional Domain A records
                db9.execSQL(
                    """
                    INSERT INTO registered_devices (
                        id, business_id, device_name, device_type, app_installation_id,
                        central_device_id, is_primary, status, registered_at, last_seen_at
                    ) VALUES ('dev-a-1', ?, 'Tablet A', 'TABLET', 'inst-a-1', NULL, 1, 'ACTIVE', ?, ?)
                    """.trimIndent(),
                    arrayOf<Any?>(bizA, baseUtcMillis - 85_000L, baseUtcMillis - 85_000L)
                )
                db9.execSQL(
                    """
                    INSERT INTO business_security_settings (
                        business_id, idle_timeout, background_timeout, updated_at
                    ) VALUES (?, 'TEN_MINUTES', 'FIVE_MINUTES', ?)
                    """.trimIndent(),
                    arrayOf<Any?>(bizA, baseUtcMillis - 85_000L)
                )
                db9.execSQL(
                    """
                    INSERT INTO onboarding_progress (
                        id, business_id, step_code, status, completed_at, updated_at
                    ) VALUES ('onb-a-1', ?, 'BUSINESS_PROFILE', 'COMPLETED', ?, ?)
                    """.trimIndent(),
                    arrayOf<Any?>(bizA, baseUtcMillis - 85_000L, baseUtcMillis - 85_000L)
                )
                db9.execSQL(
                    """
                    INSERT INTO audit_logs (
                        id, business_id, actor_user_id, actor_type, action, entity_type, entity_id,
                        before_data, after_data, reason, device_id, correlation_id, created_at
                    ) VALUES ('aud-a-1', ?, ?, 'USER', 'ORDER_CREATED', 'ORDER', ?, NULL, '{"schema_version":1}', NULL, 'dev-a-1', NULL, ?)
                    """.trimIndent(),
                    arrayOf<Any?>(bizA, ownerA, ordA, baseUtcMillis - 30_000L)
                )

                // Additional Domain B records
                db9.execSQL(
                    """
                    INSERT INTO customer_notes (
                        id, business_id, customer_id, note_type, content, created_by_user_id, created_at, updated_at, status
                    ) VALUES ('cn-a-1', ?, ?, 'GENERAL', 'Lipat rapi', ?, ?, ?, 'ACTIVE')
                    """.trimIndent(),
                    arrayOf<Any?>(bizA, custA, ownerA, baseUtcMillis - 60_000L, baseUtcMillis - 60_000L)
                )
                db9.execSQL(
                    """
                    INSERT INTO customer_preferences (
                        id, business_id, customer_id, preference_key, preference_value, value_type, updated_by_user_id, updated_at
                    ) VALUES ('cp-a-1', ?, ?, 'fragrance', 'sakura', 'STRING', ?, ?)
                    """.trimIndent(),
                    arrayOf<Any?>(bizA, custA, ownerA, baseUtcMillis - 60_000L)
                )
                db9.execSQL(
                    """
                    INSERT INTO customer_follow_ups (
                        id, business_id, customer_id, follow_up_type, description, due_at, status, assigned_user_id, completed_at, cancelled_at, created_at
                    ) VALUES ('cfu-a-1', ?, ?, 'SERVICE', 'Konfirmasi parfum', ?, 'PENDING', ?, NULL, NULL, ?)
                    """.trimIndent(),
                    arrayOf<Any?>(bizA, custA, baseUtcMillis + 50_000L, ownerA, baseUtcMillis - 60_000L)
                )
                db9.execSQL(
                    """
                    INSERT INTO service_variants (
                        id, business_id, service_id, variant_code, name, pricing_mode,
                        fixed_price, adjustment_type, adjustment_value, minimum_weight_grams,
                        minimum_fee, weight_rounding_mode, weight_rounding_increment_grams,
                        estimated_duration_minutes, cutoff_time, status, created_at, updated_at
                    ) VALUES (?, ?, ?, 'EXP', 'Express', 'FIXED_PRICE', 12000, NULL, NULL, 1000, NULL, 'UP', 500, 360, NULL, 'ACTIVE', ?, ?)
                    """.trimIndent(),
                    arrayOf<Any?>(varA, bizA, svcA, baseUtcMillis - 65_000L, baseUtcMillis - 65_000L)
                )
                db9.execSQL(
                    """
                    INSERT INTO service_additional_fees (
                        id, business_id, service_id, fee_code, name, applicability_scope,
                        calculation_type, amount, percentage_basis_points, is_optional, application_mode, description, status
                    ) VALUES (?, ?, NULL, 'PACK', 'Plastik', 'ORDER', 'FIXED', 2000, NULL, 0, 'AUTOMATIC', NULL, 'ACTIVE')
                    """.trimIndent(),
                    arrayOf<Any?>(feeA, bizA)
                )
                insertLegacyOrder(
                    db = db9,
                    orderId = ordA,
                    orderItemId = oiA,
                    bizId = bizA,
                    custId = custA,
                    ownerId = ownerA,
                    svcId = svcA,
                    orderNumber = "ORD-202611-000010",
                    idempotencyKey = "idem-a-10",
                    orderStatus = OrderStatus.HANDED_OVER.name,
                    paymentStatus = "PAID"
                )
                db9.execSQL(
                    """
                    INSERT INTO order_adjustments (
                        id, business_id, order_id, order_item_id, adjustment_type, calculation_type,
                        calculation_value, calculated_amount, adjustment_direction, service_additional_fee_id,
                        fee_code_snapshot, fee_name_snapshot, calculation_type_snapshot,
                        calculation_value_snapshot, calculation_base_amount_snapshot, reason, approved_by_user_id, created_by_user_id, created_at
                    ) VALUES (?, ?, ?, NULL, 'ADDITIONAL_FEE', 'FIXED', 2000, 2000, 'ADD', ?, 'PACK', 'Plastik', 'FIXED', 2000, 14000, NULL, NULL, ?, ?)
                    """.trimIndent(),
                    arrayOf<Any?>(oaA, bizA, ordA, feeA, ownerA, baseUtcMillis - 30_000L)
                )
                db9.execSQL(
                    """
                    INSERT INTO order_revisions (
                        id, business_id, order_id, revision_number, revision_type,
                        before_snapshot, after_snapshot, reason, created_by_user_id, approved_by_user_id, created_at
                    ) VALUES (?, ?, ?, 1, 'EDIT', '{"total":14000}', '{"total":16000}', 'Catatan lama', ?, NULL, ?)
                    """.trimIndent(),
                    arrayOf<Any?>(revA, bizA, ordA, ownerA, baseUtcMillis - 25_000L)
                )

                // Domain G3
                db9.execSQL(
                    """
                    INSERT INTO document_number_sequences (
                        id, business_id, document_type, period_key, prefix, next_number, padding_length, reset_policy, updated_at
                    ) VALUES (?, ?, 'ORDER', '2026-11', NULL, 11, 6, 'MONTHLY', ?)
                    """.trimIndent(),
                    arrayOf<Any?>(seqA, bizA, baseUtcMillis - 20_000L)
                )

                // Domain H2 & E11-E15
                db9.execSQL(
                    """
                    INSERT INTO license_cache (
                        id, business_id, central_license_id, license_status, package_code,
                        feature_entitlements_snapshot, license_version, issued_at, valid_until,
                        last_validated_at, signature_payload, signature_algorithm, signing_key_id,
                        created_at, updated_at
                    ) VALUES (?, ?, 'cl-a-1', 'ACTIVE', 'PRO', '{"order_create":{"enabled":true,"mode":"PARTNER_CREDIT"}}', 1, ?, ?, ?, 'sig-b64', 'ECDSA_P256_SHA256', 'k1', ?, ?)
                    """.trimIndent(),
                    arrayOf<Any?>(licA, bizA, baseUtcMillis - 90_000L, baseUtcMillis + 86_400_000L, baseUtcMillis - 10_000L, baseUtcMillis - 90_000L, baseUtcMillis - 10_000L)
                )
                db9.execSQL(
                    """
                    INSERT INTO perfume_partner_profiles (
                        id, business_id, partner_code, partner_status, joined_at, activated_at, terminated_at, created_at, updated_at
                    ) VALUES (?, ?, 'MITRA-A', 'ACTIVE', ?, ?, NULL, ?, ?)
                    """.trimIndent(),
                    arrayOf<Any?>(profA, bizA, baseUtcMillis - 90_000L, baseUtcMillis - 85_000L, baseUtcMillis - 90_000L, baseUtcMillis - 85_000L)
                )
                db9.execSQL(
                    """
                    INSERT INTO partner_program_rules (
                        id, business_id, central_rule_id, rule_version, rule_type, rule_config,
                        effective_from, effective_until, synced_at, created_at
                    ) VALUES (?, ?, 'rule-credit-a', 1, 'CREDIT', '{"credits_per_order":1}', ?, NULL, ?, ?)
                    """.trimIndent(),
                    arrayOf<Any?>(ruleA, bizA, baseUtcMillis - 80_000L, baseUtcMillis - 80_000L, baseUtcMillis - 80_000L)
                )
                db9.execSQL(
                    """
                    INSERT INTO partner_credit_lots (
                        id, business_id, partner_profile_id, grant_reference_id, grant_payload_json,
                        grant_signature, grant_signing_key_id, credits_granted, credits_remaining,
                        granted_at, expires_at, status
                    ) VALUES (?, ?, ?, 'grant-a-1', '{"credits":10}', 'sig-grant', 'gk-1', 10, 9, ?, ?, 'ACTIVE')
                    """.trimIndent(),
                    arrayOf<Any?>(lotA, bizA, profA, baseUtcMillis - 70_000L, baseUtcMillis + 86_400_000L)
                )
                db9.execSQL(
                    """
                    INSERT INTO partner_credit_transactions (
                        id, business_id, partner_profile_id, credit_lot_id, transaction_type, direction,
                        credits, source_order_id, reference_transaction_id, central_approval_id, created_at
                    ) VALUES (?, ?, ?, ?, 'USE', 'OUT', 1, ?, NULL, NULL, ?)
                    """.trimIndent(),
                    arrayOf<Any?>(txA, bizA, profA, lotA, ordA, baseUtcMillis - 30_000L)
                )
                db9.execSQL(
                    """
                    INSERT INTO partner_credit_usage_allocations (
                        id, business_id, credit_transaction_id, credit_lot_id, order_id, credits_used, created_at
                    ) VALUES (?, ?, ?, ?, ?, 1, ?)
                    """.trimIndent(),
                    arrayOf<Any?>(allocA, bizA, txA, lotA, ordA, baseUtcMillis - 30_000L)
                )
            }

            val migratedDb = Room.databaseBuilder(context, HistoricalV10AppDatabase::class.java, dbName)
                .addMigrations(AppDatabase.MIGRATION_9_10)
                .allowMainThreadQueries()
                .build()
            try {
                val sqlite = migratedDb.openHelper.writableDatabase
                assertEquals(10, sqlite.version)

                // Verify legacy A/B/G/H/E rows remain intact
                assertEquals("Zamira A", migratedDb.businessDao().getBusinessByIdSync(bizA)!!.businessName)
                assertEquals("Zamira B", migratedDb.businessDao().getBusinessByIdSync(bizB)!!.businessName)
                assertEquals(2, migratedDb.userDao().countAll())
                assertEquals("Tablet A", migratedDb.registeredDeviceDao().getDeviceByIdSync("dev-a-1")!!.deviceName)
                assertEquals("TEN_MINUTES", migratedDb.businessSecuritySettingsDao().getByBusinessIdSync(bizA)!!.idleTimeout)
                assertEquals(1, migratedDb.onboardingProgressDao().countAll())
                assertEquals(1, migratedDb.auditLogDao().countAll())
                assertEquals("Siti", migratedDb.customerDao().getByIdSync(bizA, custA)!!.name)
                assertEquals("Lipat rapi", migratedDb.customerNoteDao().listByCustomerSync(bizA, custA, includeArchived = 1, limit = 10, offset = 0).single().content)
                assertEquals("sakura", migratedDb.customerPreferenceDao().listByCustomerSync(bizA, custA).single().preferenceValue)
                assertEquals(1, migratedDb.customerFollowUpDao().listByCustomerSync(bizA, custA, limit = 10, offset = 0).size)
                assertEquals("Express", migratedDb.serviceVariantDao().getByIdSync(bizA, varA)!!.name)
                assertEquals("Plastik", migratedDb.serviceAdditionalFeeDao().getByIdSync(bizA, feeA)!!.name)
                assertEquals("ORD-202611-000010", migratedDb.orderDao().getByIdInBusinessSync(bizA, ordA)!!.orderNumber)
                assertEquals(1, migratedDb.orderDao().listItemsByOrderSync(bizA, ordA).size)
                assertEquals(1, migratedDb.orderDao().listAdjustmentsByOrderSync(bizA, ordA).size)
                assertEquals(1, migratedDb.orderReferenceDao().countAllOrderRevisions())
                val revReason = sqlite.query(
                    "SELECT reason FROM order_revisions WHERE business_id = ? AND order_id = ?",
                    arrayOf(bizA, ordA)
                ).use { c ->
                    assertTrue(c.moveToFirst())
                    c.getString(0)
                }
                assertEquals("Catatan lama", revReason)
                assertEquals(11L, migratedDb.documentNumberSequenceDao().getByIdSync(seqA)!!.nextNumber)
                assertEquals("cl-a-1", migratedDb.licenseCacheDao().getByIdSync(licA)!!.centralLicenseId)
                assertEquals("MITRA-A", migratedDb.perfumePartnerProfileDao().getByIdInBusinessSync(bizA, profA)!!.partnerCode)
                assertEquals("rule-credit-a", migratedDb.partnerProgramRuleDao().getByIdInBusinessSync(bizA, ruleA)!!.centralRuleId)
                assertEquals(9L, migratedDb.partnerCreditLotDao().getByIdInBusinessSync(bizA, lotA)!!.creditsRemaining)
                assertEquals(1L, migratedDb.partnerCreditTransactionDao().getByIdInBusinessSync(bizA, txA)!!.credits)
                assertEquals(1L, migratedDb.partnerCreditUsageAllocationDao().listByOrderSync(bizA, ordA).single().creditsUsed)

                // Historical order has zero fabricated C3/C4 rows
                assertEquals(0, queryCount(sqlite, "order_item_production_stages"))
                assertEquals(0, queryCount(sqlite, "production_stage_events"))

                // Exactly 1 MEDIUM default ACTIVE workflow and 8 canonical stages per business
                val expectedCodes = CanonicalMediumStage.entries.map { it.name }
                val expectedNames = CanonicalMediumStage.entries.map { it.defaultIndonesianName }
                val expectedSeqs = CanonicalMediumStage.entries.map { it.sequenceNumber.toLong() }

                val wfIds = mutableSetOf<String>()
                for (bizId in listOf(bizA, bizB)) {
                    assertEquals(
                        "Business $bizId must have exactly 1 seeded workflow",
                        1,
                        queryCountForBusiness(sqlite, "production_workflows", bizId)
                    )
                    val wf = migratedDb.productionWorkflowDao().getActiveDefaultSync(bizId)!!
                    assertTrue(wfIds.add(wf.id))
                    assertNotNull(UUID.fromString(wf.id))
                    assertEquals(CanonicalMediumStage.DEFAULT_MEDIUM_WORKFLOW_NAME, wf.name)
                    assertEquals(ProductionWorkflowType.MEDIUM.name, wf.workflowType)
                    assertEquals(ProductionWorkflowStatus.ACTIVE.name, wf.status)
                    assertEquals(1, wf.isDefault)
                    assertEquals(1L, wf.versionNumber)
                    assertNull(wf.description)
                    assertTrue(wf.createdAt > 0L)
                    assertTrue(wf.updatedAt >= wf.createdAt)

                    val stages = migratedDb.productionStageDao().listByWorkflowSync(bizId, wf.id)
                    assertEquals("Business $bizId workflow must have exactly 8 stages", 8, stages.size)
                    assertEquals(expectedCodes, stages.map { it.stageCode })
                    assertEquals(expectedNames, stages.map { it.stageName })
                    assertEquals(expectedSeqs, stages.map { it.sequenceNumber })
                    stages.forEach { stage ->
                        assertNotNull(UUID.fromString(stage.id))
                        assertEquals(1, stage.isRequired)
                        assertEquals(1, stage.isActive)
                        assertEquals(wf.createdAt, stage.createdAt)
                    }
                }
                assertEquals(2, queryCount(sqlite, "production_workflows"))
                assertEquals(16, queryCount(sqlite, "production_stages"))

                // Re-running seed helper must be idempotent and produce zero duplicates
                DomainCDatabaseContract.seedDefaultMediumWorkflows9To10(sqlite)
                assertEquals(2, queryCount(sqlite, "production_workflows"))
                assertEquals(16, queryCount(sqlite, "production_stages"))
            } finally {
                migratedDb.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }

    @Test
    fun `M4-3 cases 10, 11 - migrated v10 matches fresh Room v10 schema, identity hash, triggers, partial indexes, and clean PRAGMA foreign_keys`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val migratedDbName = isolatedDbName("m4_3_parity_migrated")
        val freshDbName = isolatedDbName("m4_3_parity_fresh")

        try {
            createV9DatabaseFromSchema(context, migratedDbName) { db9 ->
                seedMinimalBusinessTree(
                    db = db9,
                    bizId = "biz-parity-v10",
                    businessName = "Zamira Parity v10",
                    ownerId = "usr-parity-v10",
                    custId = "cust-parity-v10",
                    catId = "cat-parity-v10",
                    svcId = "svc-parity-v10"
                )
            }

            // Open WITHOUT constraintCallback to prove MIGRATION_9_10 itself installs all partial indexes and triggers
            val migratedDb = Room.databaseBuilder(context, HistoricalV10AppDatabase::class.java, migratedDbName)
                .addMigrations(AppDatabase.MIGRATION_9_10)
                .allowMainThreadQueries()
                .build()
            val freshDb = Room.databaseBuilder(context, HistoricalV10AppDatabase::class.java, freshDbName)
                .addCallback(AppDatabase.constraintCallback)
                .allowMainThreadQueries()
                .build()

            try {
                val migSql = migratedDb.openHelper.writableDatabase
                val freshSql = freshDb.openHelper.writableDatabase

                assertEquals(10, migSql.version)
                assertEquals(10, freshSql.version)

                // All 40 tables (27 v9 + 13 Domain C) match between migrated v10 and fresh v10
                val freshTables = listDomainTables(freshSql)
                val migratedTables = listDomainTables(migSql)
                assertEquals(40, freshTables.size)
                assertEquals(freshTables, migratedTables)
                assertTrue(migratedTables.containsAll(domainCTables))

                // Out-of-scope C9/C10 tables must NOT exist
                assertFalse(migratedTables.contains("production_batches"))
                assertFalse(migratedTables.contains("production_batch_items"))

                // Exact identity hash parity with 10.json
                val expectedV10Hash = readExportedSchemaJson(10).getString("identityHash")
                assertEquals(expectedV10Hash, readIdentityHash(migSql))
                assertEquals(expectedV10Hash, readIdentityHash(freshSql))

                // Exact CREATE TABLE SQL, columns, FKs, and indices parity on every table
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

                // Canonical partial indexes (24 total: 5 Domain B + 2 Domain E + 17 Domain C) & triggers strictly verified
                AppDatabase.verifyManagedPartialIndexesStrict(migSql)
                AppDatabase.verifyManagedPartialIndexesStrict(freshSql)
                AppDatabase.verifyManagedTriggersStrict(migSql)
                AppDatabase.verifyManagedTriggersStrict(freshSql)

                val migPartials = readPartialIndices(migSql)
                val freshPartials = readPartialIndices(freshSql)
                assertEquals(HistoricalV10AppDatabase.canonicalPartialIndexSpecsV10().size, migPartials.size)
                assertEquals(freshPartials, migPartials)

                val migTriggers = readTriggers(migSql)
                val freshTriggers = readTriggers(freshSql)
                assertEquals(HistoricalV10AppDatabase.canonicalTriggerSpecsV10().size, migTriggers.size)
                assertEquals(freshTriggers, migTriggers)

                assertEquals(listOf("ok"), readIntegrityCheck(migSql))
                migSql.query("PRAGMA foreign_key_check").use { c -> assertEquals(0, c.count) }
            } finally {
                migratedDb.close()
                freshDb.close()
            }

            // Reopen migrated DB with AppDatabase.constraintCallback (production config) to verify PRAGMA foreign_keys = 1 & FK enforcement
            val prodOpenedDb = Room.databaseBuilder(context, HistoricalV10AppDatabase::class.java, migratedDbName)
                .addMigrations(AppDatabase.MIGRATION_9_10)
                .addCallback(AppDatabase.constraintCallback)
                .allowMainThreadQueries()
                .build()
            try {
                val sqlite = prodOpenedDb.openHelper.writableDatabase
                val fkEnabled = sqlite.query("PRAGMA foreign_keys").use { c ->
                    assertTrue(c.moveToFirst())
                    c.getInt(0)
                }
                assertEquals("PRAGMA foreign_keys must be enabled on AppDatabase connection", 1, fkEnabled)
                sqlite.query("PRAGMA foreign_key_check").use { c -> assertEquals(0, c.count) }

                // Verify FK + trigger enforcement on migrated Domain C table
                var fkRejected = false
                try {
                    sqlite.execSQL(
                        """
                        INSERT INTO `production_stages` (
                            `id`, `business_id`, `workflow_id`, `stage_code`, `stage_name`,
                            `sequence_number`, `is_required`, `is_active`, `created_at`
                        ) VALUES ('st-bad-fk', 'biz-parity-v10', 'missing-wf', 'WASHING', 'Cuci', 1, 1, 1, 1000)
                        """.trimIndent()
                    )
                } catch (_: SQLiteConstraintException) {
                    fkRejected = true
                }
                assertTrue("Composite FK on migrated production_stages must reject unknown workflow_id", fkRejected)
                assertNotEquals(0, queryCount(sqlite, "production_workflows"))
            } finally {
                prodOpenedDb.close()
            }
        } finally {
            deleteDbFiles(context, migratedDbName)
            deleteDbFiles(context, freshDbName)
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
