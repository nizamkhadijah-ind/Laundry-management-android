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
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessSettingConstants
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptDocumentType
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptTemplateDefaults
import com.nizamkhadijah.laundrymanagement.domain.order.OrderStatus
import com.nizamkhadijah.laundrymanagement.domain.receipt.ReceiptTemplateConfigJsonCodec
import com.nizamkhadijah.laundrymanagement.domain.receipt.ReceiptTemplateConfigParseResult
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
class DomainGMigration13To14Test {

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

    private val baseUtcMillis = 1_760_000_000_000L
    private val validSha256Hex = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"

    private val domainG14Tables = listOf(
        "attachments",
        "receipt_templates",
        "receipt_template_versions",
        "receipt_documents"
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
        seedBlock: (SupportSQLiteDatabase) -> Unit = {}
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

    private fun seedV13Tenant(
        db: SupportSQLiteDatabase,
        bizId: String,
        businessName: String,
        ownerId: String,
        employeeId: String? = null,
        custId: String,
        orderId: String,
        cashAccId: String,
        cashMethodId: String,
        settlementId: String,
        paymentId: String,
        seqId: String,
        createdAt: Long = baseUtcMillis - 100_000L
    ) {
        val hash = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000)
            .hashPin("123456")

        db.execSQL(
            """
            INSERT INTO businesses (
                id, central_business_id, business_name, owner_name, owner_phone,
                business_address, business_status, registration_status, identity_verified_at,
                business_timezone, created_at, updated_at
            ) VALUES (?, NULL, ?, 'Pemilik Zamira', '0811111111', 'Jl. Melati', 'ACTIVE', 'LOCAL_ONLY', NULL, 'Asia/Jakarta', ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(bizId, businessName, createdAt, createdAt)
        )
        db.execSQL(
            """
            INSERT INTO users (
                id, business_id, display_name, phone, pin_hash, pin_salt,
                role, status, created_at, last_login_at, must_change_pin
            ) VALUES (?, ?, 'Owner V13', '0811111111', ?, ?, 'OWNER', 'ACTIVE', ?, NULL, 0)
            """.trimIndent(),
            arrayOf<Any?>(ownerId, bizId, hash.pinHash, hash.pinSalt, createdAt + 1_000L)
        )
        if (employeeId != null) {
            db.execSQL(
                """
                INSERT INTO users (
                    id, business_id, display_name, phone, pin_hash, pin_salt,
                    role, status, created_at, last_login_at, must_change_pin
                ) VALUES (?, ?, 'Kasir V13', NULL, ?, ?, 'EMPLOYEE', 'ACTIVE', ?, NULL, 0)
                """.trimIndent(),
                arrayOf<Any?>(employeeId, bizId, hash.pinHash, hash.pinSalt, createdAt + 1_500L)
            )
        }
        db.execSQL(
            """
            INSERT INTO customers (
                id, business_id, customer_number, name, normalized_name,
                phone, normalized_phone, address, notes, status, credit_limit_amount, created_at, updated_at
            ) VALUES (?, ?, 'PEL-13', 'Budi', 'budi', '08123', '08123', NULL, NULL, 'ACTIVE', 0, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(custId, bizId, createdAt + 2_000L, createdAt + 2_000L)
        )
        db.execSQL(
            """
            INSERT INTO orders (
                id, business_id, customer_id, order_number, idempotency_key, payload_hash,
                order_status, payment_status, subtotal, discount_total, additional_fee_total, grand_total,
                estimated_completion_at, actual_completed_at, handed_over_at, notes,
                created_by_user_id, created_at, updated_at
            ) VALUES (?, ?, ?, ?, ?, ?, ?, 'PAID', 35000, 0, 0, 35000, NULL, ?, ?, 'Legacy v13 order', ?, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(
                orderId,
                bizId,
                custId,
                "ORD-${bizId.takeLast(4)}",
                "idem-$orderId",
                validSha256Hex,
                OrderStatus.HANDED_OVER.name,
                createdAt + 5_000L,
                createdAt + 6_000L,
                ownerId,
                createdAt + 3_000L,
                createdAt + 6_000L
            )
        )
        db.execSQL(
            """
            INSERT INTO financial_accounts (
                id, business_id, account_code, account_name, account_type,
                provider_name, account_number_masked, opening_balance, is_default, status, created_at, updated_at
            ) VALUES (?, ?, 'CASH_MAIN', 'Kas Utama', 'CASH', NULL, NULL, 0, 1, 'ACTIVE', ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(cashAccId, bizId, createdAt + 7_000L, createdAt + 7_000L)
        )
        db.execSQL(
            """
            INSERT INTO payment_methods (
                id, business_id, method_code, method_name, method_type,
                requires_manual_confirmation, default_account_id, status, created_at, updated_at
            ) VALUES (?, ?, 'CASH', 'Tunai', 'CASH', 0, ?, 'ACTIVE', ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(cashMethodId, bizId, cashAccId, createdAt + 7_000L, createdAt + 7_000L)
        )
        db.execSQL(
            """
            INSERT INTO payment_settlements (
                id, business_id, settlement_number, idempotency_key, payload_hash,
                settlement_status, created_by_user_id, completed_by_user_id, completed_at, notes, created_at
            ) VALUES (?, ?, ?, ?, ?, 'OPEN', ?, NULL, NULL, 'Legacy v13 settlement', ?)
            """.trimIndent(),
            arrayOf<Any?>(
                settlementId,
                bizId,
                "STL-${bizId.takeLast(4)}",
                "idem-$settlementId",
                validSha256Hex,
                ownerId,
                createdAt + 7_500L
            )
        )
        db.execSQL(
            """
            INSERT INTO payments (
                id, business_id, payment_number, idempotency_key, payload_hash,
                settlement_id, payer_customer_id, payment_method_id, financial_account_id,
                payer_name, payer_type, received_amount, change_amount, net_received_amount,
                payment_status, reference_number, confirmed_by_user_id, confirmed_at,
                received_by_user_id, received_at, notes
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'Budi', 'CUSTOMER', 40000, 5000, 35000, 'PENDING', NULL, NULL, NULL, ?, ?, 'Legacy v13 payment')
            """.trimIndent(),
            arrayOf<Any?>(
                paymentId,
                bizId,
                "PAY-${bizId.takeLast(4)}",
                "idem-$paymentId",
                validSha256Hex,
                settlementId,
                custId,
                cashMethodId,
                cashAccId,
                ownerId,
                createdAt + 7_600L
            )
        )
        db.execSQL(
            """
            INSERT INTO financial_transactions (
                id, business_id, transaction_type, payment_id, expense_payment_allocation_id,
                refund_id, supplier_payment_id, account_transfer_id, account_adjustment_id,
                owner_funding_transaction_id, amount, direction, status, idempotency_key, created_at
            ) VALUES (?, ?, 'PAYMENT', ?, NULL, NULL, NULL, NULL, NULL, NULL, 35000, 'IN', 'POSTED', ?, ?)
            """.trimIndent(),
            arrayOf<Any?>("ft-$paymentId", bizId, paymentId, "idem-ft-$paymentId", createdAt + 7_600L)
        )
        db.execSQL(
            """
            INSERT INTO account_transactions (
                id, business_id, financial_transaction_id, financial_account_id,
                direction, amount, balance_after, created_at
            ) VALUES (?, ?, ?, ?, 'IN', 35000, NULL, ?)
            """.trimIndent(),
            arrayOf<Any?>("at-$paymentId", bizId, "ft-$paymentId", cashAccId, createdAt + 7_600L)
        )
        db.execSQL(
            """
            UPDATE payments
            SET payment_status = 'CONFIRMED',
                confirmed_by_user_id = ?,
                confirmed_at = ?
            WHERE id = ?
            """.trimIndent(),
            arrayOf<Any?>(ownerId, createdAt + 7_650L, paymentId)
        )
        db.execSQL(
            """
            INSERT INTO document_number_sequences (
                id, business_id, document_type, period_key, prefix, next_number, padding_length, reset_policy, updated_at
            ) VALUES (?, ?, 'ORDER', '2026-12', 'ORD', 2, 4, 'MONTHLY', ?)
            """.trimIndent(),
            arrayOf<Any?>(seqId, bizId, createdAt + 7_000L)
        )
        db.execSQL(
            """
            INSERT INTO business_setting_versions (
                id, business_id, setting_key, version_number, setting_value_snapshot,
                effective_from, changed_by_user_id, change_reason, created_at
            ) VALUES (?, ?, ?, 1, ?, ?, NULL, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(
                "g2-v13-$bizId",
                bizId,
                BusinessSettingConstants.SETTING_KEY_OPERATING_HOURS,
                BusinessSettingConstants.DEFAULT_OPERATING_HOURS_JSON,
                createdAt + 8_000L,
                BusinessSettingConstants.INITIAL_SEED_CHANGE_REASON,
                createdAt + 8_000L
            )
        )
        db.execSQL(
            """
            INSERT INTO business_settings (
                id, business_id, setting_key, setting_value, value_type, updated_by_user_id, updated_at
            ) VALUES (?, ?, ?, ?, 'JSON', NULL, ?)
            """.trimIndent(),
            arrayOf<Any?>(
                "g1-v13-$bizId",
                bizId,
                BusinessSettingConstants.SETTING_KEY_OPERATING_HOURS,
                BusinessSettingConstants.DEFAULT_OPERATING_HOURS_JSON,
                createdAt + 8_000L
            )
        )
    }

    private fun assertZeroDomainG14Artifacts(rawDb: SQLiteDatabase, contextLabel: String) {
        val g14TableSet = domainG14Tables.joinToString(", ") { "'$it'" }
        val g14TriggerNames = DomainGDatabaseContract.canonicalTriggerSpecs
            .filter { it.tableName in domainG14Tables }
            .joinToString(", ") { "'${it.name}'" }
        val g14IndexNames = DomainGDatabaseContract.canonicalPartialIndexSpecs
            .filter { it.tableName in domainG14Tables }
            .joinToString(", ") { "'${it.name}'" }

        rawDb.rawQuery(
            """
            SELECT name, type FROM sqlite_master
            WHERE name IN ($g14TableSet)
               OR name IN ($g14TriggerNames)
               OR name IN ($g14IndexNames)
            """.trimIndent(),
            null
        ).use { c ->
            val found = mutableListOf<String>()
            while (c.moveToNext()) {
                found += "${c.getString(1)}:${c.getString(0)}"
            }
            assertTrue(
                "$contextLabel must leave 0 Domain G4/G5/G6/G14 artifacts in sqlite_master, found: $found",
                found.isEmpty()
            )
        }
    }

    @Test
    fun `empty_v13_database_migrates_cleanly_to_v14_with_empty_G4_G5_G6_G14`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("g_mig_empty_13_14")

        try {
            createVersionDatabaseFromSchema(context, 13, dbName)

            val upgraded = Room.databaseBuilder(context, HistoricalV14AppDatabase::class.java, dbName)
                .addMigrations(AppDatabase.MIGRATION_13_14)
                .allowMainThreadQueries()
                .build()
            try {
                val sqlite = upgraded.openHelper.writableDatabase
                assertEquals(14, sqlite.version)
                val tables = listDomainTables(sqlite)
                assertEquals(72, tables.size)
                assertTrue(tables.containsAll(domainG14Tables))
                domainG14Tables.forEach { tbl ->
                    assertEquals(0, queryCount(sqlite, tbl))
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
    fun `upgrade_v13_single_business_seeds_DEC162_default_templates_once_and_preserves_v13_data`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("g_mig_single_13_14")

        try {
            createVersionDatabaseFromSchema(context, 13, dbName) { db13 ->
                seedV13Tenant(
                    db = db13,
                    bizId = "biz-v14-single",
                    businessName = "Zamira V14 Single",
                    ownerId = "usr-v14-single",
                    custId = "cust-v14-single",
                    orderId = "ord-v14-single",
                    cashAccId = "acc-v14-single",
                    cashMethodId = "pm-v14-single",
                    settlementId = "stl-v14-single",
                    paymentId = "pay-v14-single",
                    seqId = "seq-v14-single"
                )
            }

            val upgraded = Room.databaseBuilder(context, HistoricalV14AppDatabase::class.java, dbName)
                .addMigrations(AppDatabase.MIGRATION_13_14)
                .addCallback(AppDatabase.constraintCallback)
                .allowMainThreadQueries()
                .build()
            try {
                val sqlite = upgraded.openHelper.writableDatabase
                assertEquals(14, sqlite.version)

                // Preserve existing v1..v13 rows
                assertEquals("Zamira V14 Single", upgraded.businessDao().getBusinessByIdSync("biz-v14-single")!!.businessName)
                assertEquals(1, upgraded.userDao().countAll())
                assertEquals(1, upgraded.orderReferenceDao().countAllOrders())
                assertEquals(1, queryCount(sqlite, "payments"))
                assertEquals(1, queryCount(sqlite, "business_settings"))
                assertEquals(1, queryCount(sqlite, "business_setting_versions"))
                assertEquals(1, queryCount(sqlite, "document_number_sequences"))

                // G4 + G5 seeded defaults (1 ORDER_RECEIPT + 1 PAYMENT_RECEIPT)
                assertEquals(2, queryCountForBusiness(sqlite, "receipt_templates", "biz-v14-single"))
                assertEquals(2, queryCountForBusiness(sqlite, "receipt_template_versions", "biz-v14-single"))
                assertEquals(0, queryCount(sqlite, "receipt_documents"))
                assertEquals(0, queryCount(sqlite, "attachments"))

                val templates = upgraded.receiptTemplateDao().listByBusinessSync("biz-v14-single")
                assertEquals(2, templates.size)
                assertEquals(
                    setOf(ReceiptDocumentType.ORDER_RECEIPT.name, ReceiptDocumentType.PAYMENT_RECEIPT.name),
                    templates.map { it.documentType }.toSet()
                )

                templates.forEach { t ->
                    assertEquals(1, t.isDefault)
                    assertEquals("ACTIVE", t.status)
                    val versions = upgraded.receiptTemplateVersionDao().listByBusinessAndTemplateSync(
                        businessId = "biz-v14-single",
                        templateId = t.id
                    )
                    assertEquals(1, versions.size)
                    val v1 = versions.single()
                    assertEquals(1L, v1.versionNumber)
                    assertNull(v1.createdByUserId)
                    assertNull(v1.effectiveUntil)
                    assertTrue(v1.effectiveFrom >= t.createdAt)
                    val parsed = ReceiptTemplateConfigJsonCodec.validateAndCanonicalize(v1.templateConfig)
                    assertTrue("Seeded template_config must be valid canonical JSON", parsed is ReceiptTemplateConfigParseResult.Valid)
                    assertEquals(
                        ReceiptTemplateDefaults.SCHEMA_VERSION,
                        (parsed as ReceiptTemplateConfigParseResult.Valid).config.schemaVersion
                    )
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
    fun `upgrade_v13_multi_business_seeds_G4_G5_per_tenant_and_is_strictly_idempotent`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("g_mig_multi_13_14")

        try {
            createVersionDatabaseFromSchema(context, 13, dbName) { db13 ->
                listOf("a", "b", "c").forEachIndexed { idx, suffix ->
                    seedV13Tenant(
                        db = db13,
                        bizId = "biz-m14-$suffix",
                        businessName = "Zamira Multi 14 $suffix",
                        ownerId = "usr-m14-$suffix",
                        custId = "cust-m14-$suffix",
                        orderId = "ord-m14-$suffix",
                        cashAccId = "acc-m14-$suffix",
                        cashMethodId = "pm-m14-$suffix",
                        settlementId = "stl-m14-$suffix",
                        paymentId = "pay-m14-$suffix",
                        seqId = "seq-m14-$suffix",
                        createdAt = baseUtcMillis - ((3 - idx) * 100_000L)
                    )
                }
            }

            val upgraded = Room.databaseBuilder(context, HistoricalV14AppDatabase::class.java, dbName)
                .addMigrations(AppDatabase.MIGRATION_13_14)
                .addCallback(AppDatabase.constraintCallback)
                .allowMainThreadQueries()
                .build()
            try {
                val sqlite = upgraded.openHelper.writableDatabase
                assertEquals(14, sqlite.version)
                assertEquals(3, queryCount(sqlite, "businesses"))
                assertEquals(6, queryCount(sqlite, "receipt_templates"))
                assertEquals(6, queryCount(sqlite, "receipt_template_versions"))

                val templateIds = mutableSetOf<String>()
                val versionIds = mutableSetOf<String>()
                listOf("biz-m14-a", "biz-m14-b", "biz-m14-c").forEach { bizId ->
                    assertEquals(2, queryCountForBusiness(sqlite, "receipt_templates", bizId))
                    assertEquals(2, queryCountForBusiness(sqlite, "receipt_template_versions", bizId))
                    val tList = upgraded.receiptTemplateDao().listByBusinessSync(bizId)
                    tList.forEach { t ->
                        templateIds += t.id
                        val v = upgraded.receiptTemplateVersionDao().getLatestByBusinessAndTemplateSync(bizId, t.id)!!
                        versionIds += v.id
                        assertEquals(1L, v.versionNumber)
                    }
                }
                assertEquals(6, templateIds.size)
                assertEquals(6, versionIds.size)

                // Re-running seed helper and reopening are strictly idempotent
                DomainGDatabaseContract.seedDefaultReceiptTemplates13To14(sqlite)
                assertEquals(6, queryCount(sqlite, "receipt_templates"))
                assertEquals(6, queryCount(sqlite, "receipt_template_versions"))
                assertFalse(sqlite.query("PRAGMA foreign_key_check").use { it.moveToNext() })
            } finally {
                upgraded.close()
            }

            val reopened = Room.databaseBuilder(context, HistoricalV14AppDatabase::class.java, dbName)
                .addCallback(AppDatabase.constraintCallback)
                .allowMainThreadQueries()
                .build()
            try {
                val sqlite = reopened.openHelper.writableDatabase
                assertEquals(6, queryCount(sqlite, "receipt_templates"))
                assertEquals(6, queryCount(sqlite, "receipt_template_versions"))
            } finally {
                reopened.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }

    @Test
    fun `migrated_v14_matches_fresh_AppDatabase_v14_schema_identityHash_FKs_indices_triggers_and_PRAGMAs`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val migratedDbName = isolatedDbName("g_parity14_mig")
        val freshDbName = isolatedDbName("g_parity14_fresh")

        try {
            createVersionDatabaseFromSchema(context, 13, migratedDbName) { db13 ->
                seedV13Tenant(
                    db = db13,
                    bizId = "biz-par-14",
                    businessName = "Zamira Parity 14",
                    ownerId = "usr-par-14",
                    custId = "cust-par-14",
                    orderId = "ord-par-14",
                    cashAccId = "acc-par-14",
                    cashMethodId = "pm-par-14",
                    settlementId = "stl-par-14",
                    paymentId = "pay-par-14",
                    seqId = "seq-par-14"
                )
            }

            // Open WITHOUT constraintCallback to prove MIGRATION_13_14 installs partial indexes & triggers itself
            val migratedDb = Room.databaseBuilder(context, HistoricalV14AppDatabase::class.java, migratedDbName)
                .addMigrations(AppDatabase.MIGRATION_13_14)
                .allowMainThreadQueries()
                .build()
            val freshDb = Room.databaseBuilder(context, HistoricalV14AppDatabase::class.java, freshDbName)
                .addCallback(AppDatabase.constraintCallback)
                .allowMainThreadQueries()
                .build()

            try {
                val migSql = migratedDb.openHelper.writableDatabase
                val freshSql = freshDb.openHelper.writableDatabase

                assertEquals(14, migSql.version)
                assertEquals(14, freshSql.version)

                val freshTables = listDomainTables(freshSql)
                val migratedTables = listDomainTables(migSql)
                assertEquals(72, freshTables.size)
                assertEquals(freshTables, migratedTables)
                assertTrue(migratedTables.containsAll(domainG14Tables))

                // Out-of-scope tables must NOT exist
                listOf(
                    "notification_settings",
                    "device_print_profiles",
                    "business_integrations",
                    "supplier_payments",
                    "whatsapp_templates",
                    "cash_drawers"
                ).forEach { forbidden ->
                    assertFalse("Out-of-scope table `$forbidden` must not exist in v14", migratedTables.contains(forbidden))
                }

                val expectedV14Hash = readExportedSchemaJson(14).getString("identityHash")
                assertEquals("c3d71c2c7f0864db2341e5da4a153e92", expectedV14Hash)
                assertEquals(expectedV14Hash, readIdentityHash(migSql))
                assertEquals(expectedV14Hash, readIdentityHash(freshSql))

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

                val migTriggers = readTriggers(migSql)
                val freshTriggers = readTriggers(freshSql)
                assertEquals(HistoricalV14AppDatabase.canonicalTriggerSpecsV14().size, migTriggers.size)
                assertEquals(freshTriggers, migTriggers)
                DomainGDatabaseContract.canonicalTriggerSpecsV14().forEach { spec ->
                    assertTrue("Missing Domain G v14 trigger `${spec.name}`", migTriggers.containsKey(spec.name))
                }

                val migPartials = readPartialIndices(migSql)
                val freshPartials = readPartialIndices(freshSql)
                assertEquals(HistoricalV14AppDatabase.canonicalPartialIndexSpecsV14().size, migPartials.size)
                assertEquals(freshPartials, migPartials)
                assertTrue(migPartials.containsKey("ux_receipt_template_default_active"))

                assertEquals(listOf("ok"), readIntegrityCheck(migSql))
                assertEquals(listOf("ok"), readIntegrityCheck(freshSql))
                migSql.query("PRAGMA foreign_key_check").use { c -> assertEquals(0, c.count) }
                freshSql.query("PRAGMA foreign_key_check").use { c -> assertEquals(0, c.count) }
            } finally {
                migratedDb.close()
                freshDb.close()
            }
        } finally {
            deleteDbFiles(context, migratedDbName)
            deleteDbFiles(context, freshDbName)
        }
    }

    @Test
    fun `full_migration_chain_v1_through_v14_upgrades_cleanly_with_G4_G5_seed_and_parity`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val chainDbName = isolatedDbName("g_chain_1_14")
        val bizId = "biz-chain-1-14"

        try {
            createVersionDatabaseFromSchema(context, 1, chainDbName, installTriggersAndPartialIndexes = false) { db1 ->
                db1.execSQL(
                    """
                    INSERT INTO businesses (
                        id, central_business_id, business_name, owner_name, owner_phone,
                        business_address, business_status, registration_status, identity_verified_at,
                        business_timezone, created_at, updated_at
                    ) VALUES (?, NULL, 'Zamira Chain 14', 'Owner Chain', '0811111111', 'Jl. Rantai', 'ACTIVE', 'LOCAL_ONLY', NULL, 'Asia/Jakarta', ?, ?)
                    """.trimIndent(),
                    arrayOf<Any?>(bizId, baseUtcMillis - 100_000L, baseUtcMillis - 100_000L)
                )
            }

            val upgradedDb = Room.databaseBuilder(context, HistoricalV14AppDatabase::class.java, chainDbName)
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
                    AppDatabase.MIGRATION_11_12,
                    AppDatabase.MIGRATION_12_13,
                    AppDatabase.MIGRATION_13_14
                )
                .addCallback(AppDatabase.constraintCallback)
                .allowMainThreadQueries()
                .build()
            try {
                val sqlite = upgradedDb.openHelper.writableDatabase
                assertEquals(14, sqlite.version)
                assertEquals("Zamira Chain 14", upgradedDb.businessDao().getBusinessByIdSync(bizId)!!.businessName)
                assertEquals(1, queryCountForBusiness(sqlite, "production_workflows", bizId))
                assertEquals(1, queryCountForBusiness(sqlite, "financial_accounts", bizId))
                assertEquals(1, queryCountForBusiness(sqlite, "payment_methods", bizId))
                assertEquals(1, queryCountForBusiness(sqlite, "business_settings", bizId))
                assertEquals(1, queryCountForBusiness(sqlite, "business_setting_versions", bizId))
                assertEquals(2, queryCountForBusiness(sqlite, "receipt_templates", bizId))
                assertEquals(2, queryCountForBusiness(sqlite, "receipt_template_versions", bizId))
                assertEquals(readExportedSchemaJson(14).getString("identityHash"), readIdentityHash(sqlite))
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
    fun `missing_migration_FK_preflight_collision_mid_multi_tenant_seed_failure_and_half_seed_roll_back_cleanly_to_v13`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val noMigDbName = isolatedDbName("g14_no_mig")
        val preflightFailDbName = isolatedDbName("g14_preflight_fail")
        val collisionDbName = isolatedDbName("g14_collision")
        val midSeedFailDbName = isolatedDbName("g14_mid_seed_fail")
        val halfSeedFailDbName = isolatedDbName("g14_half_seed_fail")

        try {
            // 1. Opening v13 without MIGRATION_13_14 fails cleanly and stays v13
            createVersionDatabaseFromSchema(context, 13, noMigDbName) { db13 ->
                seedV13Tenant(
                    db = db13,
                    bizId = "biz-nomig-14",
                    businessName = "Zamira NoMig 14",
                    ownerId = "usr-nomig-14",
                    custId = "cust-nomig-14",
                    orderId = "ord-nomig-14",
                    cashAccId = "acc-nomig-14",
                    cashMethodId = "pm-nomig-14",
                    settlementId = "stl-nomig-14",
                    paymentId = "pay-nomig-14",
                    seqId = "seq-nomig-14"
                )
            }
            val withoutMig = Room.databaseBuilder(context, HistoricalV14AppDatabase::class.java, noMigDbName)
                .allowMainThreadQueries()
                .build()
            var threwMissing = false
            try {
                withoutMig.openHelper.writableDatabase
            } catch (_: IllegalStateException) {
                threwMissing = true
            } finally {
                withoutMig.close()
            }
            assertTrue("Opening v13 without MIGRATION_13_14 must fail", threwMissing)
            SQLiteDatabase.openDatabase(
                context.getDatabasePath(noMigDbName).absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY
            ).use { ro ->
                assertEquals(13, ro.version)
                assertZeroDomainG14Artifacts(ro, "Missing MIGRATION_13_14")
            }

            // 2. Preflight PRAGMA foreign_key_check catches corrupted FK in v13
            createVersionDatabaseFromSchema(context, 13, preflightFailDbName) { db13 ->
                db13.execSQL("PRAGMA foreign_keys = OFF")
                db13.execSQL(
                    """
                    INSERT INTO users (
                        id, business_id, display_name, phone, pin_hash, pin_salt,
                        role, status, created_at, last_login_at, must_change_pin
                    ) VALUES ('usr-orphan-14', 'missing-biz-14', 'Orphan', NULL, 'h', 's', 'OWNER', 'ACTIVE', 1000, NULL, 0)
                    """.trimIndent()
                )
                db13.execSQL("PRAGMA foreign_keys = ON")
            }
            val preflightDb = Room.databaseBuilder(context, HistoricalV14AppDatabase::class.java, preflightFailDbName)
                .addMigrations(AppDatabase.MIGRATION_13_14)
                .allowMainThreadQueries()
                .build()
            var threwPreflight = false
            try {
                preflightDb.openHelper.writableDatabase
            } catch (e: IllegalStateException) {
                threwPreflight = e.message.orEmpty().contains("preflight migrasi v13 -> v14")
            } finally {
                preflightDb.close()
            }
            assertTrue(threwPreflight)
            SQLiteDatabase.openDatabase(
                context.getDatabasePath(preflightFailDbName).absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY
            ).use { ro ->
                assertEquals(13, ro.version)
                assertZeroDomainG14Artifacts(ro, "Preflight FK abort v13->v14")
            }

            // 3. Strict CREATE TABLE (no IF NOT EXISTS) collides safely on pre-existing table
            createVersionDatabaseFromSchema(context, 13, collisionDbName) { db13 ->
                db13.execSQL("CREATE TABLE `receipt_templates` (`id` TEXT PRIMARY KEY NOT NULL)")
            }
            val collisionDb = Room.databaseBuilder(context, HistoricalV14AppDatabase::class.java, collisionDbName)
                .addMigrations(AppDatabase.MIGRATION_13_14)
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
            assertTrue(failedCollision)

            // 4. Mid-seed failure on second tenant rolls back EVERYTHING atomically to v13
            createVersionDatabaseFromSchema(context, 13, midSeedFailDbName) { db13 ->
                seedV13Tenant(
                    db = db13,
                    bizId = "biz-rb-14a",
                    businessName = "Zamira RB 14 A",
                    ownerId = "usr-rb-14a",
                    custId = "cust-rb-14a",
                    orderId = "ord-rb-14a",
                    cashAccId = "acc-rb-14a",
                    cashMethodId = "pm-rb-14a",
                    settlementId = "stl-rb-14a",
                    paymentId = "pay-rb-14a",
                    seqId = "seq-rb-14a",
                    createdAt = baseUtcMillis - 20_000L
                )
                seedV13Tenant(
                    db = db13,
                    bizId = "biz-rb-14b",
                    businessName = "Zamira RB 14 B",
                    ownerId = "usr-rb-14b",
                    custId = "cust-rb-14b",
                    orderId = "ord-rb-14b",
                    cashAccId = "acc-rb-14b",
                    cashMethodId = "pm-rb-14b",
                    settlementId = "stl-rb-14b",
                    paymentId = "pay-rb-14b",
                    seqId = "seq-rb-14b",
                    createdAt = baseUtcMillis - 10_000L
                )
            }
            val seededSoFar = mutableListOf<String>()
            val midSeedFailMigration = object : Migration(13, 14) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    AppDatabase.migrate13To14(
                        db = db,
                        perBusinessSeedHook = { bizId, innerDb ->
                            seededSoFar += bizId
                            if (bizId == "biz-rb-14b") {
                                assertEquals(4, queryCount(innerDb, "receipt_templates"))
                                assertEquals(4, queryCount(innerDb, "receipt_template_versions"))
                                throw IllegalStateException("Injected v13->v14 mid-seed failure at $bizId")
                            }
                        }
                    )
                }
            }
            val dbMidFail = Room.databaseBuilder(context, HistoricalV14AppDatabase::class.java, midSeedFailDbName)
                .addMigrations(midSeedFailMigration)
                .allowMainThreadQueries()
                .build()
            var threwMidSeed = false
            try {
                dbMidFail.openHelper.writableDatabase
            } catch (e: IllegalStateException) {
                threwMidSeed = e.message.orEmpty().contains("Injected v13->v14 mid-seed failure")
            } finally {
                dbMidFail.close()
            }
            assertTrue(threwMidSeed)
            assertEquals(listOf("biz-rb-14a", "biz-rb-14b"), seededSoFar.distinct())
            SQLiteDatabase.openDatabase(
                context.getDatabasePath(midSeedFailDbName).absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY
            ).use { ro ->
                assertEquals(13, ro.version)
                assertZeroDomainG14Artifacts(ro, "Mid-multi-tenant seed rollback v13->v14")
            }
            val reopenedV13 = Room.databaseBuilder(context, HistoricalV13AppDatabase::class.java, midSeedFailDbName)
                .allowMainThreadQueries()
                .build()
            try {
                assertEquals(13, reopenedV13.openHelper.writableDatabase.version)
                assertEquals(2, reopenedV13.businessDao().count())
                assertEquals(2, reopenedV13.orderReferenceDao().countAllOrders())
                assertEquals(2, reopenedV13.businessSettingDao().getByBusinessAndKeySync("biz-rb-14a", BusinessSettingConstants.SETTING_KEY_OPERATING_HOURS)?.let { 1 }?.plus(1) ?: 0)
            } finally {
                reopenedV13.close()
            }

            // 5. Partial G4 template without G5 version injected via midMigrationHook aborts and rolls back cleanly
            createVersionDatabaseFromSchema(context, 13, halfSeedFailDbName) { db13 ->
                seedV13Tenant(
                    db = db13,
                    bizId = "biz-half-14",
                    businessName = "Zamira Half 14",
                    ownerId = "usr-half-14",
                    custId = "cust-half-14",
                    orderId = "ord-half-14",
                    cashAccId = "acc-half-14",
                    cashMethodId = "pm-half-14",
                    settlementId = "stl-half-14",
                    paymentId = "pay-half-14",
                    seqId = "seq-half-14"
                )
            }
            val halfSeedMigration = object : Migration(13, 14) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    AppDatabase.migrate13To14(
                        db = db,
                        midMigrationHook = { innerDb ->
                            innerDb.execSQL(
                                """
                                INSERT INTO receipt_templates (
                                    id, business_id, template_name, document_type, is_default, status, created_at, updated_at
                                ) VALUES ('g4-orphan', 'biz-half-14', 'Orphan Template', 'ORDER_RECEIPT', 1, 'ACTIVE', 1000, 1000)
                                """.trimIndent()
                            )
                        }
                    )
                }
            }
            val dbHalfFail = Room.databaseBuilder(context, HistoricalV14AppDatabase::class.java, halfSeedFailDbName)
                .addMigrations(halfSeedMigration)
                .allowMainThreadQueries()
                .build()
            var threwHalfSeed = false
            try {
                dbHalfFail.openHelper.writableDatabase
            } catch (e: IllegalStateException) {
                threwHalfSeed = e.message.orEmpty().contains("dalam status tidak lengkap")
            } finally {
                dbHalfFail.close()
            }
            assertTrue("Partial G4 template without G5 version must abort migration", threwHalfSeed)
            SQLiteDatabase.openDatabase(
                context.getDatabasePath(halfSeedFailDbName).absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY
            ).use { ro ->
                assertEquals(13, ro.version)
                assertZeroDomainG14Artifacts(ro, "Half-seed rollback v13->v14")
            }
        } finally {
            deleteDbFiles(context, noMigDbName)
            deleteDbFiles(context, preflightFailDbName)
            deleteDbFiles(context, collisionDbName)
            deleteDbFiles(context, midSeedFailDbName)
            deleteDbFiles(context, halfSeedFailDbName)
        }
    }

    @Test
    fun `DEC157_G3_triggers_expand_in_v14_keep_OTHER_disabled_and_do_not_regress_v12_or_v13`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val v14DbName = isolatedDbName("g3_dec157_v14")
        val freshV14DbName = isolatedDbName("g3_dec157_fresh_v14")
        val v13DbName = isolatedDbName("g3_legacy_v13")
        val v12DbName = isolatedDbName("g3_legacy_v12")

        val legacyAllowedTypes = listOf("ORDER", "RECEIPT", "PAYMENT", "EXPENSE")
        val expandedTypes = listOf(
            "SETTLEMENT",
            "REFUND",
            "RECEIVABLE",
            "DEPOSIT_TRANSFER",
            "CREDIT_TRANSFER",
            "ACCOUNT_TRANSFER",
            "ACCOUNT_ADJUSTMENT",
            "OWNER_FUNDING",
            "CASH_COUNT",
            "SUPPLIER_PAYMENT"
        )
        val allDec157AllowedTypes = legacyAllowedTypes + expandedTypes
        val rejectedTypes = listOf(
            "OTHER",
            "NOT_A_TYPE",
            "ORDER_RECEIPT",
            "PAYMENT_RECEIPT",
            "settlement",
            ""
        )

        fun assertG3V14Behavior(sqlite: SupportSQLiteDatabase, bizId: String, existingOrderSeqId: String?) {
            allDec157AllowedTypes.forEach { docType ->
                val seqId = "seq-${docType.lowercase()}-$bizId"
                val prefix = if (docType == "ORDER" && existingOrderSeqId != null) "ORD" else "TST"
                val padding = if (docType == "ORDER" && existingOrderSeqId != null) 4 else 5
                sqlite.execSQL(
                    """
                    INSERT INTO document_number_sequences (
                        id, business_id, document_type, period_key, prefix, next_number, padding_length, reset_policy, updated_at
                    ) VALUES (?, ?, ?, '2026-11', ?, 1, ?, 'MONTHLY', ?)
                    """.trimIndent(),
                    arrayOf<Any?>(seqId, bizId, docType, prefix, padding, baseUtcMillis)
                )
                // Increment monotonically works too (tests trg_g3_validate_update allowlist)
                sqlite.execSQL(
                    "UPDATE document_number_sequences SET next_number = 2, updated_at = ? WHERE id = ?",
                    arrayOf<Any?>(baseUtcMillis + 1_000L, seqId)
                )
            }

            rejectedTypes.forEachIndexed { idx, docType ->
                var blocked = false
                var msg = ""
                try {
                    sqlite.execSQL(
                        """
                        INSERT INTO document_number_sequences (
                            id, business_id, document_type, period_key, prefix, next_number, padding_length, reset_policy, updated_at
                        ) VALUES (?, ?, ?, '2026-12', 'BAD', 1, 5, 'MONTHLY', ?)
                        """.trimIndent(),
                        arrayOf<Any?>("seq-rej-$idx-$bizId", bizId, docType, baseUtcMillis)
                    )
                } catch (e: SQLiteConstraintException) {
                    blocked = true
                    msg = e.message.orEmpty()
                }
                assertTrue("G3 v14 must reject document_type='$docType'", blocked)
                if (docType == "OTHER") {
                    assertTrue("G3 OTHER must fail with disabled message, got: $msg", msg.contains("OTHER is disabled"))
                } else {
                    assertTrue("G3 unknown type '$docType' must fail with invalid document_type, got: $msg", msg.contains("G3 invalid document_type"))
                }
            }

            if (existingOrderSeqId != null) {
                var blockedFrozenUpdate = false
                try {
                    sqlite.execSQL(
                        "UPDATE document_number_sequences SET prefix = 'CHG' WHERE id = ?",
                        arrayOf<Any?>(existingOrderSeqId)
                    )
                } catch (_: SQLiteConstraintException) {
                    blockedFrozenUpdate = true
                }
                assertTrue("Frozen G3 config update must stay blocked", blockedFrozenUpdate)
            }
        }

        try {
            // 1. Migrated v13 -> v14 expands G3 allowlist per DEC-157 while preserving strict validations & OTHER block
            createVersionDatabaseFromSchema(context, 13, v14DbName) { db13 ->
                seedV13Tenant(
                    db = db13,
                    bizId = "biz-g3-v14",
                    businessName = "Zamira G3 V14",
                    ownerId = "usr-g3-v14",
                    custId = "cust-g3-v14",
                    orderId = "ord-g3-v14",
                    cashAccId = "acc-g3-v14",
                    cashMethodId = "pm-g3-v14",
                    settlementId = "stl-g3-v14",
                    paymentId = "pay-g3-v14",
                    seqId = "seq-g3-v14"
                )
            }
            val db14 = Room.databaseBuilder(context, HistoricalV14AppDatabase::class.java, v14DbName)
                .addMigrations(AppDatabase.MIGRATION_13_14)
                .addCallback(AppDatabase.constraintCallback)
                .allowMainThreadQueries()
                .build()
            try {
                assertG3V14Behavior(
                    sqlite = db14.openHelper.writableDatabase,
                    bizId = "biz-g3-v14",
                    existingOrderSeqId = "seq-g3-v14"
                )
            } finally {
                db14.close()
            }

            // 1b. Fresh v14 install has identical G3 DEC-157 behavior
            val freshV14 = Room.databaseBuilder(context, HistoricalV14AppDatabase::class.java, freshV14DbName)
                .addCallback(AppDatabase.constraintCallback)
                .allowMainThreadQueries()
                .build()
            try {
                val freshSql = freshV14.openHelper.writableDatabase
                freshSql.execSQL(
                    """
                    INSERT INTO businesses (
                        id, central_business_id, business_name, owner_name, owner_phone,
                        business_address, business_status, registration_status, identity_verified_at,
                        business_timezone, created_at, updated_at
                    ) VALUES ('biz-g3-fresh14', NULL, 'Zamira Fresh V14', 'Owner', NULL, NULL, 'ACTIVE', 'LOCAL_ONLY', NULL, 'Asia/Jakarta', 1000, 1000)
                    """.trimIndent()
                )
                assertG3V14Behavior(
                    sqlite = freshSql,
                    bizId = "biz-g3-fresh14",
                    existingOrderSeqId = null
                )
            } finally {
                freshV14.close()
            }

            // 2. Regression: pre-v14 v13 database retains v7..v13 G3 trigger allowlist (legacy allowed, OTHER & all 10 DEC-157 types blocked)
            createVersionDatabaseFromSchema(context, 13, v13DbName) { db13 ->
                seedV13Tenant(
                    db = db13,
                    bizId = "biz-g3-v13",
                    businessName = "Zamira G3 V13",
                    ownerId = "usr-g3-v13",
                    custId = "cust-g3-v13",
                    orderId = "ord-g3-v13",
                    cashAccId = "acc-g3-v13",
                    cashMethodId = "pm-g3-v13",
                    settlementId = "stl-g3-v13",
                    paymentId = "pay-g3-v13",
                    seqId = "seq-g3-v13"
                )
            }
            val db13Only = Room.databaseBuilder(context, HistoricalV13AppDatabase::class.java, v13DbName)
                .allowMainThreadQueries()
                .build()
            try {
                val sqlite13 = db13Only.openHelper.writableDatabase
                legacyAllowedTypes.forEach { docType ->
                    val prefix = if (docType == "ORDER") "ORD" else "LEG"
                    val padding = if (docType == "ORDER") 4 else 5
                    sqlite13.execSQL(
                        """
                        INSERT INTO document_number_sequences (
                            id, business_id, document_type, period_key, prefix, next_number, padding_length, reset_policy, updated_at
                        ) VALUES (?, 'biz-g3-v13', ?, '2026-11', ?, 1, ?, 'MONTHLY', ?)
                        """.trimIndent(),
                        arrayOf<Any?>("seq-v13-${docType.lowercase()}", docType, prefix, padding, baseUtcMillis)
                    )
                }
                expandedTypes.forEach { docType ->
                    var blockedInV13 = false
                    try {
                        sqlite13.execSQL(
                            """
                            INSERT INTO document_number_sequences (
                                id, business_id, document_type, period_key, prefix, next_number, padding_length, reset_policy, updated_at
                            ) VALUES (?, 'biz-g3-v13', ?, '2026-12', 'DT', 1, 5, 'MONTHLY', ?)
                            """.trimIndent(),
                            arrayOf<Any?>("seq-v13-exp-${docType.lowercase()}", docType, baseUtcMillis)
                        )
                    } catch (e: SQLiteConstraintException) {
                        blockedInV13 = e.message.orEmpty().contains("G3 invalid document_type")
                    }
                    assertTrue("Legacy v13 DB must reject v14-only document_type '$docType'", blockedInV13)
                }
                var blockedOtherV13 = false
                try {
                    sqlite13.execSQL(
                        """
                        INSERT INTO document_number_sequences (
                            id, business_id, document_type, period_key, prefix, next_number, padding_length, reset_policy, updated_at
                        ) VALUES ('seq-v13-other', 'biz-g3-v13', 'OTHER', '2026-12', 'OTH', 1, 5, 'MONTHLY', ?)
                        """.trimIndent(),
                        arrayOf<Any?>(baseUtcMillis)
                    )
                } catch (e: SQLiteConstraintException) {
                    blockedOtherV13 = e.message.orEmpty().contains("OTHER is disabled")
                }
                assertTrue("Legacy v13 DB must block OTHER", blockedOtherV13)
            } finally {
                db13Only.close()
            }

            // 3. Regression: v12 database retains v7..v13 G3 trigger allowlist
            createVersionDatabaseFromSchema(context, 12, v12DbName)
            val db12Only = Room.databaseBuilder(context, HistoricalV12AppDatabase::class.java, v12DbName)
                .allowMainThreadQueries()
                .build()
            try {
                val sqlite12 = db12Only.openHelper.writableDatabase
                assertTrue(readTriggers(sqlite12).containsKey("trg_g3_validate_insert"))
                sqlite12.execSQL(
                    """
                    INSERT INTO businesses (
                        id, central_business_id, business_name, owner_name, owner_phone,
                        business_address, business_status, registration_status, identity_verified_at,
                        business_timezone, created_at, updated_at
                    ) VALUES ('biz-g3-v12', NULL, 'V12 Biz', 'Owner', NULL, NULL, 'ACTIVE', 'LOCAL_ONLY', NULL, 'Asia/Jakarta', 1000, 1000)
                    """.trimIndent()
                )
                expandedTypes.forEach { docType ->
                    var blockedInV12 = false
                    try {
                        sqlite12.execSQL(
                            """
                            INSERT INTO document_number_sequences (
                                id, business_id, document_type, period_key, prefix, next_number, padding_length, reset_policy, updated_at
                            ) VALUES (?, 'biz-g3-v12', ?, '2026-12', 'DT', 1, 5, 'MONTHLY', 1000)
                            """.trimIndent(),
                            arrayOf<Any?>("seq-v12-${docType.lowercase()}", docType)
                        )
                    } catch (e: SQLiteConstraintException) {
                        blockedInV12 = e.message.orEmpty().contains("G3 invalid document_type")
                    }
                    assertTrue("Legacy v12 DB must reject v14-only document_type '$docType'", blockedInV12)
                }
            } finally {
                db12Only.close()
            }
        } finally {
            deleteDbFiles(context, v14DbName)
            deleteDbFiles(context, freshV14DbName)
            deleteDbFiles(context, v13DbName)
            deleteDbFiles(context, v12DbName)
        }
    }

    @Test
    fun `G4_G5_G6_G14_trigger_and_partial_index_drift_auto_repairs_on_rw_and_fails_fast_on_readonly`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("g14_drift_repair")

        try {
            val fresh = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
                .addCallback(AppDatabase.constraintCallback)
                .allowMainThreadQueries()
                .build()
            try {
                val sqlite = fresh.openHelper.writableDatabase
                AppDatabase.verifyManagedPartialIndexesStrict(sqlite)
                AppDatabase.verifyManagedTriggersStrict(sqlite)

                // Inject drift: drop a G4/G6/G14 trigger & alter partial index to non-partial
                sqlite.execSQL("DROP TRIGGER IF EXISTS `trg_g6_template_source_validate`")
                sqlite.execSQL("DROP TRIGGER IF EXISTS `trg_g14_reject_dot_paths`")
                sqlite.execSQL("DROP INDEX IF EXISTS `ux_receipt_template_default_active`")
                sqlite.execSQL(
                    "CREATE UNIQUE INDEX `ux_receipt_template_default_active` ON `receipt_templates` (`business_id`, `document_type`)"
                )
            } finally {
                fresh.close()
            }

            // Read-only verify fails fast on missing trigger / index drift
            SQLiteDatabase.openDatabase(
                context.getDatabasePath(dbName).absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY
            ).use { rawRo ->
                val roDb = java.lang.reflect.Proxy.newProxyInstance(
                    SupportSQLiteDatabase::class.java.classLoader,
                    arrayOf(SupportSQLiteDatabase::class.java)
                ) { _, method, args ->
                    when (method.name) {
                        "isReadOnly" -> true
                        "inTransaction" -> false
                        "query" -> {
                            val sql = args[0] as String
                            val bindArgs = if (args.size > 1 && args[1] is Array<*>) {
                                (args[1] as Array<*>).map { it?.toString() }.toTypedArray()
                            } else {
                                null
                            }
                            rawRo.rawQuery(sql, bindArgs)
                        }
                        else -> throw UnsupportedOperationException("Unexpected method ${method.name}")
                    }
                } as SupportSQLiteDatabase

                var threwIndexDrift = false
                try {
                    AppDatabase.verifyManagedPartialIndexesStrict(roDb)
                } catch (_: IllegalStateException) {
                    threwIndexDrift = true
                }
                assertTrue("Read-only verification must fail on ux_receipt_template_default_active drift", threwIndexDrift)

                var threwTriggerDrift = false
                try {
                    AppDatabase.verifyManagedTriggersStrict(roDb)
                } catch (_: IllegalStateException) {
                    threwTriggerDrift = true
                }
                assertTrue("Read-only verification must fail on missing G6/G14 triggers", threwTriggerDrift)
            }

            // Reopen read-write with constraintCallback auto-repairs cleanly
            val repaired = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
                .addCallback(AppDatabase.constraintCallback)
                .allowMainThreadQueries()
                .build()
            try {
                val sqlite = repaired.openHelper.writableDatabase
                AppDatabase.verifyManagedPartialIndexesStrict(sqlite)
                AppDatabase.verifyManagedTriggersStrict(sqlite)
                val triggers = readTriggers(sqlite)
                assertTrue(triggers.containsKey("trg_g6_template_source_validate"))
                assertTrue(triggers.containsKey("trg_g14_reject_dot_paths"))
                assertTrue(readPartialIndices(sqlite).containsKey("ux_receipt_template_default_active"))
            } finally {
                repaired.close()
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
