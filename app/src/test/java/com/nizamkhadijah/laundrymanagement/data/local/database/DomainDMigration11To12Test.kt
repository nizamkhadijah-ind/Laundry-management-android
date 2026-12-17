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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DomainDMigration11To12Test {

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

    private val baseUtcMillis = 1_743_500_000_000L
    private val validSha256Hex = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
    private val validSha256Hex2 = "fedcba9876543210fedcba9876543210fedcba9876543210fedcba9876543210"

    private val domainDTables = listOf(
        "financial_accounts",
        "payment_methods",
        "payment_settlements",
        "payments",
        "payment_order_allocations",
        "payment_deposit_allocations",
        "payment_credit_allocations",
        "financial_transactions",
        "account_transactions",
        "account_adjustments",
        "expense_categories",
        "expenses",
        "expense_payment_allocations",
        "refunds",
        "receivables",
        "receivable_write_offs",
        "customer_deposits",
        "customer_deposit_transactions",
        "customer_deposit_transfers",
        "customer_credits",
        "customer_credit_transfers",
        "customer_credit_transactions",
        "account_transfers",
        "owner_funding_transactions",
        "cash_counts"
    )

    private fun isolatedDbName(prefix: String): String = "${prefix}_${UUID.randomUUID()}.db"

    private fun deleteDbFiles(context: Context, dbName: String) {
        val dbFile = context.getDatabasePath(dbName)
        dbFile.delete()
        File("${dbFile.absolutePath}-wal").delete()
        File("${dbFile.absolutePath}-shm").delete()
        File("${dbFile.absolutePath}-journal").delete()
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

    private fun seedV11Tenant(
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
        sequenceId: String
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
            ) VALUES (?, ?, 'Owner D', '0811111111', ?, ?, 'OWNER', 'ACTIVE', ?, NULL, 0)
            """.trimIndent(),
            arrayOf<Any?>(ownerId, bizId, hash.pinHash, hash.pinSalt, now - 90_000L)
        )
        db.execSQL(
            """
            INSERT INTO customers (
                id, business_id, customer_number, name, normalized_name,
                phone, normalized_phone, address, notes, status, credit_limit_amount, created_at, updated_at
            ) VALUES (?, ?, 'PEL-D1', 'Sari', 'sari', '08123456789', '08123456789', 'Jl. Kenanga', NULL, 'ACTIVE', 0, ?, ?)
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
            ) VALUES (?, ?, ?, 'PCS_JAKET', 'Jaket', 'PCS', 'PER_UNIT', 20000, 1440, NULL, 'ACTIVE', ?, ?)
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
        db.execSQL(
            """
            INSERT INTO orders (
                id, business_id, customer_id, order_number, idempotency_key, payload_hash,
                order_status, payment_status, subtotal, discount_total, additional_fee_total, grand_total,
                estimated_completion_at, actual_completed_at, handed_over_at, notes,
                created_by_user_id, created_at, updated_at
            ) VALUES (?, ?, ?, ?, ?, ?, ?, 'PAID', 40000, 0, 0, 40000, NULL, ?, ?, 'V11 order', ?, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(
                orderId,
                bizId,
                custId,
                "ORD-202612-${bizId.takeLast(4)}",
                "idem-ord-$orderId",
                validSha256Hex,
                OrderStatus.HANDED_OVER.name,
                now - 10_000L,
                now - 5_000L,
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
            ) VALUES (?, ?, ?, ?, 'Jaket', 'PCS_JAKET', 'PCS', NULL, NULL, 2, NULL, NULL, 20000, 20000, '{"mode":"PER_UNIT"}', 40000, 0, 0, 40000, ?)
            """.trimIndent(),
            arrayOf<Any?>(orderItemId, bizId, orderId, svcId, now - 30_000L)
        )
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
                OrderItemStageStatus.COMPLETED.name,
                now - 8_000L,
                now - 5_000L,
                now - 5_000L
            )
        )
        db.execSQL(
            """
            INSERT INTO production_stage_events (
                id, business_id, order_id, order_item_id, order_item_production_stage_id,
                event_type, previous_status, new_status, performed_by_user_id, notes, created_at
            ) VALUES (?, ?, ?, ?, ?, ?, 'PENDING', 'IN_PROGRESS', ?, 'Start', ?)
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
            ) VALUES (?, ?, ?, 1, ?, ?, ?, 'Sari', 'PEMILIK', 0, NULL, ?, ?, 'Handover v11', ?)
            """.trimIndent(),
            arrayOf<Any?>(
                handoverId,
                bizId,
                orderId,
                "idem-ho-$handoverId",
                validSha256Hex2,
                OrderHandoverStatus.COMPLETED.name,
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
        db.execSQL(
            """
            INSERT INTO document_number_sequences (
                id, business_id, document_type, period_key, prefix, next_number, padding_length, reset_policy, updated_at
            ) VALUES (?, ?, 'ORDER', '2026-12', 'ORD', 2, 4, 'MONTHLY', ?)
            """.trimIndent(),
            arrayOf<Any?>(sequenceId, bizId, now - 5_000L)
        )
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

    private fun assertZeroDomainDArtifacts(rawDb: SQLiteDatabase, contextLabel: String) {
        val domainDTableSet = domainDTables.joinToString(", ") { "'$it'" }
        val domainDTriggerNames = DomainDDatabaseContract.canonicalTriggerSpecs
            .joinToString(", ") { "'${it.name}'" }
        val domainDPartialNames = DomainDDatabaseContract.canonicalPartialIndexSpecs
            .joinToString(", ") { "'${it.name}'" }

        rawDb.rawQuery(
            """
            SELECT name, type FROM sqlite_master
            WHERE name IN ($domainDTableSet)
               OR name IN ($domainDTriggerNames)
               OR name IN ($domainDPartialNames)
            """.trimIndent(),
            null
        ).use { c ->
            val found = mutableListOf<String>()
            while (c.moveToNext()) {
                found += "${c.getString(1)}:${c.getString(0)}"
            }
            assertTrue(
                "$contextLabel must leave 0 Domain D artifacts in sqlite_master, found: $found",
                found.isEmpty()
            )
        }
    }

    @Test
    fun `D-01 empty v11 database migrates cleanly to v12 with all 25 Domain D tables empty`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("d_mig_empty_11_12")

        try {
            createVersionDatabaseFromSchema(context, 11, dbName) { _ -> }

            val upgraded = Room.databaseBuilder(context, HistoricalV12AppDatabase::class.java, dbName)
                .addMigrations(AppDatabase.MIGRATION_11_12)
                .allowMainThreadQueries()
                .build()
            try {
                val sqlite = upgraded.openHelper.writableDatabase
                assertEquals(12, sqlite.version)
                val tables = listDomainTables(sqlite)
                assertEquals(66, tables.size)
                assertTrue(tables.containsAll(domainDTables))
                assertFalse(tables.contains("supplier_payments"))
                domainDTables.forEach { table ->
                    assertEquals("Empty v11->v12 must leave `$table` empty", 0, queryCount(sqlite, table))
                }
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
    fun `D-02 populated multi-tenant v11 preserves all legacy data and idempotently seeds CASH_MAIN and CASH per business`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("d_mig_populated_11_12")

        try {
            createVersionDatabaseFromSchema(context, 11, dbName) { db11 ->
                seedV11Tenant(
                    db = db11,
                    bizId = "biz-d-a",
                    businessName = "Zamira Alpha",
                    ownerId = "usr-d-a",
                    custId = "cust-d-a",
                    catId = "cat-d-a",
                    svcId = "svc-d-a",
                    workflowId = "wf-d-a",
                    stageId = "stg-d-a",
                    orderId = "ord-d-a",
                    orderItemId = "oi-d-a",
                    itemStageId = "ois-d-a",
                    handoverId = "ho-d-a",
                    handoverItemId = "hoi-d-a",
                    sequenceId = "seq-d-a"
                )
                seedV11Tenant(
                    db = db11,
                    bizId = "biz-d-b",
                    businessName = "Zamira Beta",
                    ownerId = "usr-d-b",
                    custId = "cust-d-b",
                    catId = "cat-d-b",
                    svcId = "svc-d-b",
                    workflowId = "wf-d-b",
                    stageId = "stg-d-b",
                    orderId = "ord-d-b",
                    orderItemId = "oi-d-b",
                    itemStageId = "ois-d-b",
                    handoverId = "ho-d-b",
                    handoverItemId = "hoi-d-b",
                    sequenceId = "seq-d-b"
                )
            }

            val upgraded = Room.databaseBuilder(context, HistoricalV12AppDatabase::class.java, dbName)
                .addMigrations(AppDatabase.MIGRATION_11_12)
                .addCallback(AppDatabase.constraintCallback)
                .allowMainThreadQueries()
                .build()
            try {
                val sqlite = upgraded.openHelper.writableDatabase
                assertEquals(12, sqlite.version)

                // Existing v11 data across Domain A/B/C/G preserved
                assertEquals(2, upgraded.businessDao().count())
                assertEquals(2, upgraded.userDao().countAll())
                assertEquals(2, upgraded.orderReferenceDao().countAllOrders())
                assertEquals(2, queryCount(sqlite, "order_handovers"))
                assertEquals(2, queryCount(sqlite, "order_handover_items"))
                assertEquals(2, queryCount(sqlite, "document_number_sequences"))
                assertEquals(2, upgraded.auditLogDao().countAll())

                // Exactly 1 CASH_MAIN account and 1 CASH payment method seeded per business
                assertEquals(2, queryCount(sqlite, "financial_accounts"))
                assertEquals(2, queryCount(sqlite, "payment_methods"))

                listOf("biz-d-a", "biz-d-b").forEach { bizId ->
                    assertEquals(1, queryCountForBusiness(sqlite, "financial_accounts", bizId))
                    assertEquals(1, queryCountForBusiness(sqlite, "payment_methods", bizId))

                    lateinit var cashAccountId: String
                    sqlite.query(
                        """
                        SELECT id, account_code, account_type, opening_balance, is_default, status
                        FROM financial_accounts WHERE business_id = ?
                        """.trimIndent(),
                        arrayOf(bizId)
                    ).use { c ->
                        assertTrue(c.moveToFirst())
                        cashAccountId = c.getString(0)
                        assertEquals("CASH_MAIN", c.getString(1))
                        assertEquals("CASH", c.getString(2))
                        assertEquals(0L, c.getLong(3))
                        assertEquals(1, c.getInt(4))
                        assertEquals("ACTIVE", c.getString(5))
                    }

                    sqlite.query(
                        """
                        SELECT method_code, method_type, requires_manual_confirmation, default_account_id, status
                        FROM payment_methods WHERE business_id = ?
                        """.trimIndent(),
                        arrayOf(bizId)
                    ).use { c ->
                        assertTrue(c.moveToFirst())
                        assertEquals("CASH", c.getString(0))
                        assertEquals("CASH", c.getString(1))
                        assertEquals(0, c.getInt(2))
                        assertEquals(cashAccountId, c.getString(3))
                        assertEquals("ACTIVE", c.getString(4))
                    }
                }

                // All other 23 Domain D tables remain empty
                domainDTables.filter { it != "financial_accounts" && it != "payment_methods" }.forEach { table ->
                    assertEquals(0, queryCount(sqlite, table))
                }

                // Re-running seed helper is strictly idempotent (zero duplicates)
                DomainDDatabaseContract.seedMinimumAccountsAndMethods11To12(sqlite)
                assertEquals(2, queryCount(sqlite, "financial_accounts"))
                assertEquals(2, queryCount(sqlite, "payment_methods"))

                // Also verify fallback when a business already has another active default account (CASH_MAIN is_default = 0)
                sqlite.execSQL(
                    """
                    INSERT INTO businesses (
                        id, central_business_id, business_name, owner_name, owner_phone,
                        business_address, business_status, registration_status, identity_verified_at,
                        business_timezone, created_at, updated_at
                    ) VALUES ('biz-d-c', NULL, 'Zamira Gamma', 'Owner C', NULL, NULL, 'ACTIVE', 'LOCAL_ONLY', NULL, 'Asia/Jakarta', ?, ?)
                    """.trimIndent(),
                    arrayOf<Any?>(baseUtcMillis, baseUtcMillis)
                )
                sqlite.execSQL(
                    """
                    INSERT INTO financial_accounts (
                        id, business_id, account_code, account_name, account_type,
                        provider_name, account_number_masked, opening_balance, is_default, status, created_at, updated_at
                    ) VALUES ('acc-bank-c', 'biz-d-c', 'BANK_BCA', 'BCA', 'BANK', 'BCA', '1234', 0, 1, 'ACTIVE', ?, ?)
                    """.trimIndent(),
                    arrayOf<Any?>(baseUtcMillis, baseUtcMillis)
                )
                DomainDDatabaseContract.seedMinimumAccountsAndMethods11To12(sqlite)
                sqlite.query(
                    "SELECT is_default, status FROM financial_accounts WHERE business_id = 'biz-d-c' AND account_code = 'CASH_MAIN'"
                ).use { c ->
                    assertTrue(c.moveToFirst())
                    assertEquals(0, c.getInt(0))
                    assertEquals("ACTIVE", c.getString(1))
                }
                assertEquals(1, queryCountForBusiness(sqlite, "payment_methods", "biz-d-c"))

                assertFalse(sqlite.query("PRAGMA foreign_key_check").use { it.moveToNext() })
            } finally {
                upgraded.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }

    @Test
    fun `D-03 migrated v12 matches fresh AppDatabase v12 schema, identity hash, FKs, partial indexes, triggers, and PRAGMAs`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val migratedDbName = isolatedDbName("d_parity_mig")
        val freshDbName = isolatedDbName("d_parity_fresh")

        try {
            createVersionDatabaseFromSchema(context, 11, migratedDbName) { db11 ->
                seedV11Tenant(
                    db = db11,
                    bizId = "biz-par-12",
                    businessName = "Zamira Parity 12",
                    ownerId = "usr-par-12",
                    custId = "cust-par-12",
                    catId = "cat-par-12",
                    svcId = "svc-par-12",
                    workflowId = "wf-par-12",
                    stageId = "stg-par-12",
                    orderId = "ord-par-12",
                    orderItemId = "oi-par-12",
                    itemStageId = "ois-par-12",
                    handoverId = "ho-par-12",
                    handoverItemId = "hoi-par-12",
                    sequenceId = "seq-par-12"
                )
            }

            // Open WITHOUT constraintCallback to prove MIGRATION_11_12 installs all partial indexes + triggers itself
            val migratedDb = Room.databaseBuilder(context, HistoricalV12AppDatabase::class.java, migratedDbName)
                .addMigrations(AppDatabase.MIGRATION_11_12)
                .allowMainThreadQueries()
                .build()
            val freshDb = Room.databaseBuilder(context, HistoricalV12AppDatabase::class.java, freshDbName)
                .addCallback(AppDatabase.constraintCallback)
                .allowMainThreadQueries()
                .build()

            try {
                val migSql = migratedDb.openHelper.writableDatabase
                val freshSql = freshDb.openHelper.writableDatabase

                assertEquals(12, migSql.version)
                assertEquals(12, freshSql.version)

                val freshTables = listDomainTables(freshSql)
                val migratedTables = listDomainTables(migSql)
                assertEquals(66, freshTables.size)
                assertEquals(freshTables, migratedTables)
                assertTrue(migratedTables.containsAll(domainDTables))
                assertFalse(migratedTables.contains("supplier_payments"))

                val expectedV12Hash = readExportedSchemaJson(12).getString("identityHash")
                assertEquals(expectedV12Hash, readIdentityHash(migSql))
                assertEquals(expectedV12Hash, readIdentityHash(freshSql))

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

                // Deferred FK contract on D5 & D6 preserved verbatim in CREATE TABLE SQL
                assertTrue(
                    readTableCreateSql(migSql, "payment_deposit_allocations")
                        .contains("DEFERRABLE INITIALLY DEFERRED")
                )
                assertTrue(
                    readTableCreateSql(migSql, "payment_credit_allocations")
                        .contains("DEFERRABLE INITIALLY DEFERRED")
                )

                AppDatabase.verifyManagedPartialIndexesStrict(migSql)
                AppDatabase.verifyManagedPartialIndexesStrict(freshSql)
                AppDatabase.verifyManagedTriggersStrict(migSql)
                AppDatabase.verifyManagedTriggersStrict(freshSql)

                val migPartials = readPartialIndices(migSql)
                val freshPartials = readPartialIndices(freshSql)
                assertEquals(HistoricalV12AppDatabase.canonicalPartialIndexSpecsV12().size, migPartials.size)
                assertEquals(freshPartials, migPartials)
                DomainDDatabaseContract.canonicalPartialIndexSpecs.forEach { spec ->
                    assertTrue("Missing Domain D partial index `${spec.name}`", migPartials.containsKey(spec.name))
                }

                val migTriggers = readTriggers(migSql)
                val freshTriggers = readTriggers(freshSql)
                assertEquals(HistoricalV12AppDatabase.canonicalTriggerSpecsV12().size, migTriggers.size)
                assertEquals(freshTriggers, migTriggers)
                DomainDDatabaseContract.canonicalTriggerSpecs.forEach { spec ->
                    assertTrue("Missing Domain D trigger `${spec.name}`", migTriggers.containsKey(spec.name))
                }

                assertEquals(listOf("ok"), readIntegrityCheck(migSql))
                migSql.query("PRAGMA foreign_key_check").use { c -> assertEquals(0, c.count) }
            } finally {
                migratedDb.close()
                freshDb.close()
            }

            // Reopen with production constraintCallback to confirm PRAGMA foreign_keys = 1 & zero drift
            val prodOpened = Room.databaseBuilder(context, HistoricalV12AppDatabase::class.java, migratedDbName)
                .addMigrations(AppDatabase.MIGRATION_11_12)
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
    fun `D-04 deferred boundaries D20 supplier_payments absent, D17 ready for G3, and G3 DEPOSIT_TRANSFER still blocked on v12`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("d_deferrals_12")

        try {
            val db = Room.databaseBuilder(context, HistoricalV12AppDatabase::class.java, dbName)
                .addCallback(AppDatabase.constraintCallback)
                .allowMainThreadQueries()
                .build()
            try {
                val sqlite = db.openHelper.writableDatabase

                // 1. D20 supplier_payments must not exist
                assertFalse(listDomainTables(sqlite).contains("supplier_payments"))

                // 2. D7 has nullable supplier_payment_id with NO FK to supplier_payments
                val d7Cols = readColumns(sqlite, "financial_transactions").associateBy { it.name }
                assertNotNull(d7Cols["supplier_payment_id"])
                assertEquals(0, d7Cols.getValue("supplier_payment_id").notNull)
                assertFalse(readForeignKeys(sqlite, "financial_transactions").any { it.table == "supplier_payments" })

                // 3. D17 customer_deposit_transfers has transfer_number NOT NULL + UNIQUE(business_id, transfer_number) & UNIQUE(business_id, idempotency_key)
                val d17Cols = readColumns(sqlite, "customer_deposit_transfers").associateBy { it.name }
                assertNotNull(d17Cols["transfer_number"])
                assertEquals(1, d17Cols.getValue("transfer_number").notNull)
                assertEquals("TEXT", d17Cols.getValue("transfer_number").type)
                val d17Indices = readIndices(sqlite, "customer_deposit_transfers")
                assertTrue(d17Indices.any { it.unique == 1 && it.columns == listOf("business_id", "transfer_number") })
                assertTrue(d17Indices.any { it.unique == 1 && it.columns == listOf("business_id", "idempotency_key") })

                // 4. G3 allowlist must still reject DEPOSIT_TRANSFER on v12 (version-gated to v13->v14)
                sqlite.execSQL(
                    """
                    INSERT INTO businesses (
                        id, central_business_id, business_name, owner_name, owner_phone,
                        business_address, business_status, registration_status, identity_verified_at,
                        business_timezone, created_at, updated_at
                    ) VALUES ('biz-g3-gate', NULL, 'Zamira Gate', 'Owner', NULL, NULL, 'ACTIVE', 'LOCAL_ONLY', NULL, 'Asia/Jakarta', ?, ?)
                    """.trimIndent(),
                    arrayOf<Any?>(baseUtcMillis, baseUtcMillis)
                )
                var rejectedG3DepositTransfer = false
                try {
                    sqlite.execSQL(
                        """
                        INSERT INTO document_number_sequences (
                            id, business_id, document_type, period_key, prefix, next_number, padding_length, reset_policy, updated_at
                        ) VALUES ('seq-dt-1', 'biz-g3-gate', 'DEPOSIT_TRANSFER', '2026-12', 'DPT', 1, 4, 'MONTHLY', ?)
                        """.trimIndent(),
                        arrayOf<Any?>(baseUtcMillis)
                    )
                } catch (_: SQLiteConstraintException) {
                    rejectedG3DepositTransfer = true
                }
                assertTrue("G3 DEPOSIT_TRANSFER must remain disabled in v12", rejectedG3DepositTransfer)
            } finally {
                db.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }

    @Test
    fun `D-05 full migration chain v1 through v12 upgrades cleanly with seeded CASH_MAIN and CASH and v12 schema parity`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val chainDbName = isolatedDbName("d_chain_1_12")
        val bizId = "biz-chain-1-12"

        try {
            createVersionDatabaseFromSchema(context, 1, chainDbName, installTriggersAndPartialIndexes = false) { db1 ->
                db1.execSQL(
                    """
                    INSERT INTO businesses (
                        id, central_business_id, business_name, owner_name, owner_phone,
                        business_address, business_status, registration_status, identity_verified_at,
                        business_timezone, created_at, updated_at
                    ) VALUES (?, NULL, 'Zamira Chain 12', 'Owner Chain', '0811111111', 'Jl. Rantai', 'ACTIVE', 'LOCAL_ONLY', NULL, 'Asia/Jakarta', ?, ?)
                    """.trimIndent(),
                    arrayOf<Any?>(bizId, baseUtcMillis - 100_000L, baseUtcMillis - 100_000L)
                )
            }

            val upgradedDb = Room.databaseBuilder(context, HistoricalV12AppDatabase::class.java, chainDbName)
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
                    AppDatabase.MIGRATION_10_11,
                    AppDatabase.MIGRATION_11_12
                )
                .addCallback(AppDatabase.constraintCallback)
                .allowMainThreadQueries()
                .build()
            try {
                val sqlite = upgradedDb.openHelper.writableDatabase
                assertEquals(12, sqlite.version)
                assertEquals("Zamira Chain 12", upgradedDb.businessDao().getBusinessByIdSync(bizId)!!.businessName)
                assertEquals(1, queryCountForBusiness(sqlite, "production_workflows", bizId))
                assertEquals(8, queryCountForBusiness(sqlite, "production_stages", bizId))
                assertEquals(1, queryCountForBusiness(sqlite, "financial_accounts", bizId))
                assertEquals(1, queryCountForBusiness(sqlite, "payment_methods", bizId))
                assertEquals(readExportedSchemaJson(12).getString("identityHash"), readIdentityHash(sqlite))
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

    @Test
    fun `D-06 missing migration, FK preflight failure, pre-existing Domain D table, and mid-migration or trigger failures roll back cleanly to v11`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val noMigDbName = isolatedDbName("d_no_mig")
        val preflightFailDbName = isolatedDbName("d_preflight_fail")
        val preExistingTableDbName = isolatedDbName("d_preexisting_table")
        val midHookFailDbName = isolatedDbName("d_mid_hook_fail")
        val postTriggerFailDbName = isolatedDbName("d_post_trg_fail")

        try {
            // 6a. Opening v11 without MIGRATION_11_12 fails cleanly
            createVersionDatabaseFromSchema(context, 11, noMigDbName) { db11 ->
                seedV11Tenant(
                    db = db11,
                    bizId = "biz-nomig-12",
                    businessName = "Zamira NoMig",
                    ownerId = "usr-nomig-12",
                    custId = "cust-nomig-12",
                    catId = "cat-nomig-12",
                    svcId = "svc-nomig-12",
                    workflowId = "wf-nomig-12",
                    stageId = "stg-nomig-12",
                    orderId = "ord-nomig-12",
                    orderItemId = "oi-nomig-12",
                    itemStageId = "ois-nomig-12",
                    handoverId = "ho-nomig-12",
                    handoverItemId = "hoi-nomig-12",
                    sequenceId = "seq-nomig-12"
                )
            }
            val withoutMig = Room.databaseBuilder(context, HistoricalV12AppDatabase::class.java, noMigDbName)
                .allowMainThreadQueries()
                .build()
            var threwMissingMig = false
            try {
                withoutMig.openHelper.writableDatabase
            } catch (_: IllegalStateException) {
                threwMissingMig = true
            } finally {
                withoutMig.close()
            }
            assertTrue("Opening v11 DB on v12 AppDatabase without MIGRATION_11_12 must throw", threwMissingMig)
            SQLiteDatabase.openDatabase(
                context.getDatabasePath(noMigDbName).absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY
            ).use { ro ->
                assertEquals(11, ro.version)
                assertZeroDomainDArtifacts(ro, "Missing MIGRATION_11_12")
            }

            // 6b. Preflight PRAGMA foreign_key_check catches corrupt FK row in v11 and aborts cleanly
            createVersionDatabaseFromSchema(context, 11, preflightFailDbName) { db11 ->
                db11.execSQL("PRAGMA foreign_keys = OFF")
                db11.execSQL(
                    """
                    INSERT INTO users (
                        id, business_id, display_name, phone, pin_hash, pin_salt,
                        role, status, created_at, last_login_at, must_change_pin
                    ) VALUES ('usr-orphan', 'missing-biz', 'Orphan', NULL, 'h', 's', 'OWNER', 'ACTIVE', 1000, NULL, 0)
                    """.trimIndent()
                )
                db11.execSQL("PRAGMA foreign_keys = ON")
            }
            val preflightDb = Room.databaseBuilder(context, HistoricalV12AppDatabase::class.java, preflightFailDbName)
                .addMigrations(AppDatabase.MIGRATION_11_12)
                .allowMainThreadQueries()
                .build()
            var threwPreflight = false
            try {
                preflightDb.openHelper.writableDatabase
            } catch (e: IllegalStateException) {
                threwPreflight = e.message.orEmpty().contains("preflight migrasi v11 -> v12")
            } finally {
                preflightDb.close()
            }
            assertTrue("Preflight FK check must reject corrupted v11 DB", threwPreflight)
            SQLiteDatabase.openDatabase(
                context.getDatabasePath(preflightFailDbName).absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY
            ).use { ro ->
                assertEquals(11, ro.version)
                assertZeroDomainDArtifacts(ro, "Preflight FK abort")
            }

            // 6c. Strict CREATE TABLE (no IF NOT EXISTS): pre-existing Domain D table fails instead of masking
            createVersionDatabaseFromSchema(context, 11, preExistingTableDbName) { db11 ->
                db11.execSQL("CREATE TABLE `financial_accounts` (`id` TEXT PRIMARY KEY NOT NULL)")
            }
            val collisionDb = Room.databaseBuilder(context, HistoricalV12AppDatabase::class.java, preExistingTableDbName)
                .addMigrations(AppDatabase.MIGRATION_11_12)
                .allowMainThreadQueries()
                .build()
            var failedCollision = false
            try {
                collisionDb.openHelper.writableDatabase
            } catch (_: SQLiteException) {
                failedCollision = true
            } finally {
                collisionDb.close()
            }
            assertTrue("MIGRATION_11_12 must fail rather than mask pre-existing Domain D table", failedCollision)

            // 6d. Mid-migration exception rolls back all 25 tables, indexes, triggers, seeds cleanly
            createVersionDatabaseFromSchema(context, 11, midHookFailDbName) { db11 ->
                seedV11Tenant(
                    db = db11,
                    bizId = "biz-rb-12a",
                    businessName = "Zamira RB 12a",
                    ownerId = "usr-rb-12a",
                    custId = "cust-rb-12a",
                    catId = "cat-rb-12a",
                    svcId = "svc-rb-12a",
                    workflowId = "wf-rb-12a",
                    stageId = "stg-rb-12a",
                    orderId = "ord-rb-12a",
                    orderItemId = "oi-rb-12a",
                    itemStageId = "ois-rb-12a",
                    handoverId = "ho-rb-12a",
                    handoverItemId = "hoi-rb-12a",
                    sequenceId = "seq-rb-12a"
                )
            }
            val midHookMigration = object : Migration(11, 12) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    AppDatabase.migrate11To12(db) { afterCreateDb ->
                        assertTrue(listDomainTables(afterCreateDb).containsAll(domainDTables))
                        throw IllegalStateException("Injected v11->v12 mid-migration failure")
                    }
                }
            }
            val dbMidFail = Room.databaseBuilder(context, HistoricalV12AppDatabase::class.java, midHookFailDbName)
                .addMigrations(midHookMigration)
                .allowMainThreadQueries()
                .build()
            var midFailed = false
            try {
                dbMidFail.openHelper.writableDatabase
            } catch (e: IllegalStateException) {
                midFailed = e.message.orEmpty().contains("Injected v11->v12 mid-migration failure")
            } finally {
                dbMidFail.close()
            }
            assertTrue(midFailed)
            SQLiteDatabase.openDatabase(
                context.getDatabasePath(midHookFailDbName).absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY
            ).use { ro ->
                assertEquals(11, ro.version)
                assertZeroDomainDArtifacts(ro, "Mid-migration rollback")
            }
            val reopenedV11Mid = Room.databaseBuilder(context, HistoricalV11AppDatabase::class.java, midHookFailDbName)
                .allowMainThreadQueries()
                .build()
            try {
                assertEquals(11, reopenedV11Mid.openHelper.writableDatabase.version)
                assertNotNull(reopenedV11Mid.orderHandoverDao().getByIdSync("biz-rb-12a", "ho-rb-12a"))
            } finally {
                reopenedV11Mid.close()
            }

            // 6e. Post-migration trigger abort inside transaction rolls back cleanly to v11
            createVersionDatabaseFromSchema(context, 11, postTriggerFailDbName) { db11 ->
                seedV11Tenant(
                    db = db11,
                    bizId = "biz-rb-12b",
                    businessName = "Zamira RB 12b",
                    ownerId = "usr-rb-12b",
                    custId = "cust-rb-12b",
                    catId = "cat-rb-12b",
                    svcId = "svc-rb-12b",
                    workflowId = "wf-rb-12b",
                    stageId = "stg-rb-12b",
                    orderId = "ord-rb-12b",
                    orderItemId = "oi-rb-12b",
                    itemStageId = "ois-rb-12b",
                    handoverId = "ho-rb-12b",
                    handoverItemId = "hoi-rb-12b",
                    sequenceId = "seq-rb-12b"
                )
            }
            val postTriggerMigration = object : Migration(11, 12) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    AppDatabase.MIGRATION_11_12.migrate(db)
                    // Triggers D23 trg_d23_petty_cash_only on CASH_MAIN (type = CASH)
                    val cashMainId = db.query(
                        "SELECT id FROM financial_accounts WHERE business_id = 'biz-rb-12b' AND account_code = 'CASH_MAIN'"
                    ).use { c -> assertTrue(c.moveToFirst()); c.getString(0) }
                    db.execSQL(
                        """
                        INSERT INTO cash_counts (
                            id, business_id, cash_count_number, financial_account_id,
                            ledger_balance_snapshot, physical_amount, variance_amount,
                            counted_by_user_id, counted_at, reason, evidence_reference,
                            count_status, approved_by_user_id, approved_at, account_adjustment_id, created_at
                        ) VALUES (
                            'cc-bad', 'biz-rb-12b', 'CC-001', ?,
                            0, 0, 0, 'usr-rb-12b', ?, 'Test', NULL,
                            'RECORDED', NULL, NULL, NULL, ?
                        )
                        """.trimIndent(),
                        arrayOf<Any?>(cashMainId, baseUtcMillis, baseUtcMillis)
                    )
                }
            }
            val dbPostFail = Room.databaseBuilder(context, HistoricalV12AppDatabase::class.java, postTriggerFailDbName)
                .addMigrations(postTriggerMigration)
                .allowMainThreadQueries()
                .build()
            var postAborted = false
            try {
                dbPostFail.openHelper.writableDatabase
            } catch (_: SQLiteConstraintException) {
                postAborted = true
            } finally {
                dbPostFail.close()
            }
            assertTrue(postAborted)
            SQLiteDatabase.openDatabase(
                context.getDatabasePath(postTriggerFailDbName).absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY
            ).use { ro ->
                assertEquals(11, ro.version)
                assertZeroDomainDArtifacts(ro, "Post-trigger abort rollback")
            }
        } finally {
            deleteDbFiles(context, noMigDbName)
            deleteDbFiles(context, preflightFailDbName)
            deleteDbFiles(context, preExistingTableDbName)
            deleteDbFiles(context, midHookFailDbName)
            deleteDbFiles(context, postTriggerFailDbName)
        }
    }

    @Test
    fun `D-07 migrated v12 enforces tenant FKs, ON DELETE RESTRICT, Rupiah checks, posting lifecycle, append-only, and D21-D23 guards`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("d_constraints_12")

        try {
            createVersionDatabaseFromSchema(context, 11, dbName) { db11 ->
                seedV11Tenant(
                    db = db11,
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
                    handoverItemId = "hoi-a",
                    sequenceId = "seq-a"
                )
                seedV11Tenant(
                    db = db11,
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
                    handoverItemId = "hoi-b",
                    sequenceId = "seq-b"
                )
            }

            val migratedDb = Room.databaseBuilder(context, HistoricalV12AppDatabase::class.java, dbName)
                .addMigrations(AppDatabase.MIGRATION_11_12)
                .addCallback(AppDatabase.constraintCallback)
                .allowMainThreadQueries()
                .build()
            try {
                val sqlite = migratedDb.openHelper.writableDatabase

                fun assertConstraintFails(sql: String, args: Array<Any?>, msg: String) {
                    var failed = false
                    try {
                        sqlite.execSQL(sql, args)
                    } catch (_: SQLiteConstraintException) {
                        failed = true
                    }
                    assertTrue(msg, failed)
                }

                val cashAccA = sqlite.query(
                    "SELECT id FROM financial_accounts WHERE business_id = 'biz-a' AND account_code = 'CASH_MAIN'"
                ).use { c -> assertTrue(c.moveToFirst()); c.getString(0) }
                val cashMethodA = sqlite.query(
                    "SELECT id FROM payment_methods WHERE business_id = 'biz-a' AND method_code = 'CASH'"
                ).use { c -> assertTrue(c.moveToFirst()); c.getString(0) }
                val cashAccB = sqlite.query(
                    "SELECT id FROM financial_accounts WHERE business_id = 'biz-b' AND account_code = 'CASH_MAIN'"
                ).use { c -> assertTrue(c.moveToFirst()); c.getString(0) }

                // 1. Validation & Rupiah integer checks on D1
                assertConstraintFails(
                    """
                    INSERT INTO financial_accounts (
                        id, business_id, account_code, account_name, account_type,
                        provider_name, account_number_masked, opening_balance, is_default, status, created_at, updated_at
                    ) VALUES (?, 'biz-a', 'PETTY_1', 'Kas Kecil', 'PETTY_CASH', NULL, NULL, 0, 0, 'ACTIVE', ?, ?)
                    """.trimIndent(),
                    arrayOf<Any?>(" \t\n", baseUtcMillis, baseUtcMillis),
                    "Blank id must be rejected on D1"
                )
                assertConstraintFails(
                    """
                    INSERT INTO financial_accounts (
                        id, business_id, account_code, account_name, account_type,
                        provider_name, account_number_masked, opening_balance, is_default, status, created_at, updated_at
                    ) VALUES ('acc-real', 'biz-a', 'BANK_1', 'Bank', 'BANK', NULL, NULL, 12.5, 0, 'ACTIVE', ?, ?)
                    """.trimIndent(),
                    arrayOf<Any?>(baseUtcMillis, baseUtcMillis),
                    "Non-integer REAL opening_balance must be rejected on D1"
                )
                assertConstraintFails(
                    """
                    INSERT INTO financial_accounts (
                        id, business_id, account_code, account_name, account_type,
                        provider_name, account_number_masked, opening_balance, is_default, status, created_at, updated_at
                    ) VALUES ('acc-neg', 'biz-a', 'BANK_1', 'Bank', 'BANK', NULL, NULL, -100, 0, 'ACTIVE', ?, ?)
                    """.trimIndent(),
                    arrayOf<Any?>(baseUtcMillis, baseUtcMillis),
                    "Negative opening_balance must be rejected on D1"
                )

                // Insert valid petty cash and bank accounts for biz-a
                sqlite.execSQL(
                    """
                    INSERT INTO financial_accounts (
                        id, business_id, account_code, account_name, account_type,
                        provider_name, account_number_masked, opening_balance, is_default, status, created_at, updated_at
                    ) VALUES ('acc-petty-a', 'biz-a', 'PETTY_1', 'Kas Kecil', 'PETTY_CASH', NULL, NULL, 50000, 0, 'ACTIVE', ?, ?)
                    """.trimIndent(),
                    arrayOf<Any?>(baseUtcMillis, baseUtcMillis)
                )

                // Partial index ux_financial_accounts_default_active allows only 1 ACTIVE default per business
                assertConstraintFails(
                    """
                    INSERT INTO financial_accounts (
                        id, business_id, account_code, account_name, account_type,
                        provider_name, account_number_masked, opening_balance, is_default, status, created_at, updated_at
                    ) VALUES ('acc-def-2', 'biz-a', 'BANK_DEF', 'Bank Def', 'BANK', 'BCA', '9999', 0, 1, 'ACTIVE', ?, ?)
                    """.trimIndent(),
                    arrayOf<Any?>(baseUtcMillis, baseUtcMillis),
                    "Duplicate ACTIVE default financial_account per business must fail partial unique index"
                )

                // 2. D3A + D3 + D4 + D7 + D8 happy path & lifecycle guards
                // Cannot insert D3A directly as COMPLETED
                assertConstraintFails(
                    """
                    INSERT INTO payment_settlements (
                        id, business_id, settlement_number, idempotency_key, payload_hash,
                        settlement_status, created_by_user_id, completed_by_user_id, completed_at, notes, created_at
                    ) VALUES ('stl-bad', 'biz-a', 'STL-BAD', 'idem-stl-bad', ?, 'COMPLETED', 'usr-a', 'usr-a', ?, NULL, ?)
                    """.trimIndent(),
                    arrayOf<Any?>(validSha256Hex, baseUtcMillis, baseUtcMillis),
                    "D3A must start OPEN"
                )

                sqlite.execSQL(
                    """
                    INSERT INTO payment_settlements (
                        id, business_id, settlement_number, idempotency_key, payload_hash,
                        settlement_status, created_by_user_id, completed_by_user_id, completed_at, notes, created_at
                    ) VALUES ('stl-a-1', 'biz-a', 'STL-001', 'idem-stl-1', ?, 'OPEN', 'usr-a', NULL, NULL, NULL, ?)
                    """.trimIndent(),
                    arrayOf<Any?>(validSha256Hex, baseUtcMillis)
                )

                // Cross-tenant FK rejected on D3
                assertConstraintFails(
                    """
                    INSERT INTO payments (
                        id, business_id, payment_number, idempotency_key, payload_hash, settlement_id,
                        payer_customer_id, payment_method_id, financial_account_id, payer_name, payer_type,
                        received_amount, change_amount, net_received_amount, payment_status,
                        reference_number, confirmed_by_user_id, confirmed_at, received_by_user_id, received_at, notes
                    ) VALUES (
                        'pay-cross', 'biz-a', 'PAY-X', 'idem-pay-x', ?, 'stl-a-1',
                        'cust-b', ?, ?, 'Sari', 'CUSTOMER',
                        40000, 0, 40000, 'PENDING',
                        NULL, NULL, NULL, 'usr-a', ?, NULL
                    )
                    """.trimIndent(),
                    arrayOf<Any?>(validSha256Hex, cashMethodA, cashAccA, baseUtcMillis),
                    "Cross-tenant customer_id must fail composite FK on D3"
                )

                // Direct CONFIRMED insert rejected on D3
                assertConstraintFails(
                    """
                    INSERT INTO payments (
                        id, business_id, payment_number, idempotency_key, payload_hash, settlement_id,
                        payer_customer_id, payment_method_id, financial_account_id, payer_name, payer_type,
                        received_amount, change_amount, net_received_amount, payment_status,
                        reference_number, confirmed_by_user_id, confirmed_at, received_by_user_id, received_at, notes
                    ) VALUES (
                        'pay-bad-conf', 'biz-a', 'PAY-BAD', 'idem-pay-bad', ?, 'stl-a-1',
                        'cust-a', ?, ?, 'Sari', 'CUSTOMER',
                        40000, 0, 40000, 'CONFIRMED',
                        NULL, 'usr-a', ?, 'usr-a', ?, NULL
                    )
                    """.trimIndent(),
                    arrayOf<Any?>(validSha256Hex, cashMethodA, cashAccA, baseUtcMillis, baseUtcMillis),
                    "D3 must not allow direct insert as CONFIRMED"
                )

                // Valid PENDING payment insert
                sqlite.execSQL(
                    """
                    INSERT INTO payments (
                        id, business_id, payment_number, idempotency_key, payload_hash, settlement_id,
                        payer_customer_id, payment_method_id, financial_account_id, payer_name, payer_type,
                        received_amount, change_amount, net_received_amount, payment_status,
                        reference_number, confirmed_by_user_id, confirmed_at, received_by_user_id, received_at, notes
                    ) VALUES (
                        'pay-a-1', 'biz-a', 'PAY-001', 'idem-pay-1', ?, 'stl-a-1',
                        'cust-a', ?, ?, 'Sari', 'CUSTOMER',
                        50000, 10000, 40000, 'PENDING',
                        NULL, NULL, NULL, 'usr-a', ?, NULL
                    )
                    """.trimIndent(),
                    arrayOf<Any?>(validSha256Hex, cashMethodA, cashAccA, baseUtcMillis)
                )

                // Confirming payment without D7+D8 postings fails trg_d3_confirm_requires_posting
                assertConstraintFails(
                    """
                    UPDATE payments
                    SET payment_status = 'CONFIRMED', confirmed_by_user_id = 'usr-a', confirmed_at = ?
                    WHERE id = 'pay-a-1'
                    """.trimIndent(),
                    arrayOf<Any?>(baseUtcMillis),
                    "Confirming D3 payment without D7+D8 postings must abort"
                )

                // D7 rejects non-null supplier_payment_id (reserved for F6)
                assertConstraintFails(
                    """
                    INSERT INTO financial_transactions (
                        id, business_id, transaction_type, payment_id, expense_payment_allocation_id,
                        refund_id, supplier_payment_id, account_transfer_id, account_adjustment_id,
                        owner_funding_transaction_id, amount, direction, status, idempotency_key, created_at
                    ) VALUES (
                        'ft-bad-d20', 'biz-a', 'PAYMENT', 'pay-a-1', NULL,
                        NULL, 'sp-future', NULL, NULL,
                        NULL, 40000, 'IN', 'POSTED', 'idem-ft-bad', ?
                    )
                    """.trimIndent(),
                    arrayOf<Any?>(baseUtcMillis),
                    "D7 non-null supplier_payment_id must be rejected"
                )

                // D7 amount mismatch against payment net_received_amount fails trg_d7_source_amount
                assertConstraintFails(
                    """
                    INSERT INTO financial_transactions (
                        id, business_id, transaction_type, payment_id, expense_payment_allocation_id,
                        refund_id, supplier_payment_id, account_transfer_id, account_adjustment_id,
                        owner_funding_transaction_id, amount, direction, status, idempotency_key, created_at
                    ) VALUES (
                        'ft-bad-amt', 'biz-a', 'PAYMENT', 'pay-a-1', NULL,
                        NULL, NULL, NULL, NULL,
                        NULL, 39000, 'IN', 'POSTED', 'idem-ft-amt', ?
                    )
                    """.trimIndent(),
                    arrayOf<Any?>(baseUtcMillis),
                    "D7 amount mismatch vs D3 net_received_amount must fail"
                )

                // Post D7 + D8 + D4 allocation -> Confirm D3 -> Complete D3A
                sqlite.execSQL(
                    """
                    INSERT INTO financial_transactions (
                        id, business_id, transaction_type, payment_id, expense_payment_allocation_id,
                        refund_id, supplier_payment_id, account_transfer_id, account_adjustment_id,
                        owner_funding_transaction_id, amount, direction, status, idempotency_key, created_at
                    ) VALUES (
                        'ft-a-1', 'biz-a', 'PAYMENT', 'pay-a-1', NULL,
                        NULL, NULL, NULL, NULL,
                        NULL, 40000, 'IN', 'POSTED', 'idem-ft-1', ?
                    )
                    """.trimIndent(),
                    arrayOf<Any?>(baseUtcMillis)
                )
                sqlite.execSQL(
                    """
                    INSERT INTO account_transactions (
                        id, business_id, financial_transaction_id, financial_account_id,
                        direction, amount, balance_after, created_at
                    ) VALUES ('at-a-1', 'biz-a', 'ft-a-1', ?, 'IN', 40000, 40000, ?)
                    """.trimIndent(),
                    arrayOf<Any?>(cashAccA, baseUtcMillis)
                )
                // D4 must reject allocation while D3 is still PENDING, even if postings exist.
                assertConstraintFails(
                    """
                    INSERT INTO payment_order_allocations (
                        id, business_id, payment_id, order_id, allocated_amount,
                        allocation_status, approval_required, requested_by_user_id,
                        approved_by_user_id, approved_at, approval_reason, reversal_reason, created_at
                    ) VALUES (
                        'poa-pending', 'biz-a', 'pay-a-1', 'ord-a', 40000,
                        'CONFIRMED', 0, 'usr-a',
                        NULL, NULL, NULL, NULL, ?
                    )
                    """.trimIndent(),
                    arrayOf<Any?>(baseUtcMillis),
                    "D4 must reject allocation from PENDING D3"
                )
                sqlite.execSQL(
                    """
                    UPDATE payments
                    SET payment_status = 'CONFIRMED', confirmed_by_user_id = 'usr-a', confirmed_at = ?
                    WHERE id = 'pay-a-1'
                    """.trimIndent(),
                    arrayOf<Any?>(baseUtcMillis)
                )
                sqlite.execSQL(
                    """
                    INSERT INTO payment_order_allocations (
                        id, business_id, payment_id, order_id, allocated_amount,
                        allocation_status, approval_required, requested_by_user_id,
                        approved_by_user_id, approved_at, approval_reason, reversal_reason, created_at
                    ) VALUES (
                        'poa-a-1', 'biz-a', 'pay-a-1', 'ord-a', 40000,
                        'CONFIRMED', 0, 'usr-a',
                        NULL, NULL, NULL, NULL, ?
                    )
                    """.trimIndent(),
                    arrayOf<Any?>(baseUtcMillis)
                )
                sqlite.execSQL(
                    """
                    UPDATE payment_settlements
                    SET settlement_status = 'COMPLETED', completed_by_user_id = 'usr-a', completed_at = ?
                    WHERE id = 'stl-a-1'
                    """.trimIndent(),
                    arrayOf<Any?>(baseUtcMillis)
                )

                // 3. Append-only & ON DELETE RESTRICT enforcement
                assertConstraintFails(
                    "UPDATE account_transactions SET amount = 999 WHERE id = 'at-a-1'",
                    emptyArray(),
                    "D8 account_transactions must be append-only (no UPDATE)"
                )
                assertConstraintFails(
                    "DELETE FROM account_transactions WHERE id = 'at-a-1'",
                    emptyArray(),
                    "D8 account_transactions must be append-only (no DELETE)"
                )
                assertConstraintFails(
                    "DELETE FROM financial_transactions WHERE id = 'ft-a-1'",
                    emptyArray(),
                    "D7 financial_transactions must reject DELETE"
                )
                assertConstraintFails(
                    "UPDATE financial_transactions SET amount = 50000 WHERE id = 'ft-a-1'",
                    emptyArray(),
                    "D7 financial_transactions must reject immutable field UPDATE"
                )
                assertConstraintFails(
                    "DELETE FROM financial_accounts WHERE id = ?",
                    arrayOf(cashAccA),
                    "ON DELETE RESTRICT must block deleting referenced financial_account"
                )
                assertConstraintFails(
                    "DELETE FROM payment_methods WHERE id = ?",
                    arrayOf(cashMethodA),
                    "ON DELETE RESTRICT must block deleting referenced payment_method"
                )
                assertConstraintFails(
                    "DELETE FROM businesses WHERE id = 'biz-a'",
                    emptyArray(),
                    "ON DELETE RESTRICT must block deleting referenced business"
                )

                // 4. D21 account_transfers & D23 cash_counts domain triggers
                assertConstraintFails(
                    """
                    INSERT INTO account_transfers (
                        id, business_id, transfer_number, from_account_id, to_account_id,
                        transfer_amount, transfer_fee, transfer_status, transfer_reference, transfer_reason,
                        transferred_by, completed_at, idempotency_key, created_at
                    ) VALUES (
                        'atr-same', 'biz-a', 'TRF-1', ?, ?,
                        10000, 0, 'PENDING', NULL, 'Same acct',
                        'usr-a', NULL, 'idem-atr-same', ?
                    )
                    """.trimIndent(),
                    arrayOf<Any?>(cashAccA, cashAccA, baseUtcMillis),
                    "D21 same from_account_id and to_account_id must be rejected"
                )
                assertConstraintFails(
                    """
                    INSERT INTO account_transfers (
                        id, business_id, transfer_number, from_account_id, to_account_id,
                        transfer_amount, transfer_fee, transfer_status, transfer_reference, transfer_reason,
                        transferred_by, completed_at, idempotency_key, created_at
                    ) VALUES (
                        'atr-cross', 'biz-a', 'TRF-2', ?, ?,
                        10000, 0, 'PENDING', NULL, 'Cross tenant',
                        'usr-a', NULL, 'idem-atr-cross', ?
                    )
                    """.trimIndent(),
                    arrayOf<Any?>(cashAccA, cashAccB, baseUtcMillis),
                    "D21 cross-tenant to_account_id must fail composite FK"
                )
                sqlite.execSQL(
                    """
                    INSERT INTO account_transfers (
                        id, business_id, transfer_number, from_account_id, to_account_id,
                        transfer_amount, transfer_fee, transfer_status, transfer_reference, transfer_reason,
                        transferred_by, completed_at, idempotency_key, created_at
                    ) VALUES (
                        'atr-ok', 'biz-a', 'TRF-3', ?, 'acc-petty-a',
                        15000, 0, 'PENDING', NULL, 'Topup kas kecil',
                        'usr-a', NULL, 'idem-atr-ok', ?
                    )
                    """.trimIndent(),
                    arrayOf<Any?>(cashAccA, baseUtcMillis)
                )
                assertConstraintFails(
                    "UPDATE account_transfers SET transfer_status = 'COMPLETED', completed_at = ? WHERE id = 'atr-ok'",
                    arrayOf<Any?>(baseUtcMillis),
                    "D21 cannot complete without D7 + two D8 postings"
                )

                // D23 cash_counts: rejects CASH_MAIN (not PETTY_CASH), accepts PETTY_CASH
                assertConstraintFails(
                    """
                    INSERT INTO cash_counts (
                        id, business_id, cash_count_number, financial_account_id,
                        ledger_balance_snapshot, physical_amount, variance_amount,
                        counted_by_user_id, counted_at, reason, evidence_reference,
                        count_status, approved_by_user_id, approved_at, account_adjustment_id, created_at
                    ) VALUES (
                        'cc-non-petty', 'biz-a', 'CC-ERR', ?,
                        40000, 40000, 0,
                        'usr-a', ?, 'Check', NULL,
                        'RECORDED', NULL, NULL, NULL, ?
                    )
                    """.trimIndent(),
                    arrayOf<Any?>(cashAccA, baseUtcMillis, baseUtcMillis),
                    "D23 cash_counts must reject non-PETTY_CASH accounts"
                )
                sqlite.execSQL(
                    """
                    INSERT INTO cash_counts (
                        id, business_id, cash_count_number, financial_account_id,
                        ledger_balance_snapshot, physical_amount, variance_amount,
                        counted_by_user_id, counted_at, reason, evidence_reference,
                        count_status, approved_by_user_id, approved_at, account_adjustment_id, created_at
                    ) VALUES (
                        'cc-petty-ok', 'biz-a', 'CC-001', 'acc-petty-a',
                        50000, 50000, 0,
                        'usr-a', ?, 'Opname harian', NULL,
                        'RECORDED', NULL, NULL, NULL, ?
                    )
                    """.trimIndent(),
                    arrayOf<Any?>(baseUtcMillis, baseUtcMillis)
                )
                assertEquals(1, queryCount(sqlite, "cash_counts"))

                sqlite.query("PRAGMA foreign_key_check").use { c -> assertEquals(0, c.count) }
                assertEquals(listOf("ok"), readIntegrityCheck(sqlite))
            } finally {
                migratedDb.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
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
