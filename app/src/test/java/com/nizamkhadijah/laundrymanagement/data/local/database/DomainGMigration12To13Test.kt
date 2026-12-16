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
import com.nizamkhadijah.laundrymanagement.domain.order.OrderStatus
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
class DomainGMigration12To13Test {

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

    private val baseUtcMillis = 1_750_000_000_000L
    private val validSha256Hex = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"

    private val domainG12Tables = listOf(
        "business_settings",
        "business_setting_versions"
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

    private fun seedV12Tenant(
        db: SupportSQLiteDatabase,
        bizId: String,
        businessName: String,
        ownerId: String,
        employeeId: String? = null,
        custId: String,
        orderId: String,
        cashAccId: String,
        cashMethodId: String,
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
            ) VALUES (?, ?, 'Owner G', '0811111111', ?, ?, 'OWNER', 'ACTIVE', ?, NULL, 0)
            """.trimIndent(),
            arrayOf<Any?>(ownerId, bizId, hash.pinHash, hash.pinSalt, createdAt + 1_000L)
        )
        if (employeeId != null) {
            db.execSQL(
                """
                INSERT INTO users (
                    id, business_id, display_name, phone, pin_hash, pin_salt,
                    role, status, created_at, last_login_at, must_change_pin
                ) VALUES (?, ?, 'Kasir G', NULL, ?, ?, 'EMPLOYEE', 'ACTIVE', ?, NULL, 0)
                """.trimIndent(),
                arrayOf<Any?>(employeeId, bizId, hash.pinHash, hash.pinSalt, createdAt + 1_500L)
            )
        }
        db.execSQL(
            """
            INSERT INTO customers (
                id, business_id, customer_number, name, normalized_name,
                phone, normalized_phone, address, notes, status, credit_limit_amount, created_at, updated_at
            ) VALUES (?, ?, 'PEL-G1', 'Sari', 'sari', '08123', '08123', NULL, NULL, 'ACTIVE', 0, ?, ?)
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
            ) VALUES (?, ?, ?, ?, ?, ?, ?, 'PAID', 25000, 0, 0, 25000, NULL, ?, ?, 'Legacy v12', ?, ?, ?)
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
            INSERT INTO document_number_sequences (
                id, business_id, document_type, period_key, prefix, next_number, padding_length, reset_policy, updated_at
            ) VALUES (?, ?, 'ORDER', '2026-12', 'ORD', 2, 4, 'MONTHLY', ?)
            """.trimIndent(),
            arrayOf<Any?>(seqId, bizId, createdAt + 7_000L)
        )
    }

    private fun assertZeroDomainG12Artifacts(rawDb: SQLiteDatabase, contextLabel: String) {
        val g12TableSet = domainG12Tables.joinToString(", ") { "'$it'" }
        val g12TriggerNames = DomainGDatabaseContract.canonicalTriggerSpecs
            .filter { it.tableName in domainG12Tables }
            .joinToString(", ") { "'${it.name}'" }

        rawDb.rawQuery(
            """
            SELECT name, type FROM sqlite_master
            WHERE name IN ($g12TableSet)
               OR name IN ($g12TriggerNames)
            """.trimIndent(),
            null
        ).use { c ->
            val found = mutableListOf<String>()
            while (c.moveToNext()) {
                found += "${c.getString(1)}:${c.getString(0)}"
            }
            assertTrue(
                "$contextLabel must leave 0 Domain G1/G2 artifacts in sqlite_master, found: $found",
                found.isEmpty()
            )
        }
    }

    @Test
    fun `M107_02_empty_v12_database_migrates_cleanly_to_v13_with_empty_G1_and_G2`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("g_mig_empty_12_13")

        try {
            createVersionDatabaseFromSchema(context, 12, dbName)

            val upgraded = Room.databaseBuilder(context, HistoricalV13AppDatabase::class.java, dbName)
                .addMigrations(AppDatabase.MIGRATION_12_13)
                .allowMainThreadQueries()
                .build()
            try {
                val sqlite = upgraded.openHelper.writableDatabase
                assertEquals(13, sqlite.version)
                val tables = listDomainTables(sqlite)
                assertEquals(68, tables.size)
                assertTrue(tables.containsAll(domainG12Tables))
                assertEquals(0, queryCount(sqlite, "business_settings"))
                assertEquals(0, queryCount(sqlite, "business_setting_versions"))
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
    fun `M107_02_upgrade_v12_single_business_seeds_G1_and_G2_v1_once_without_fake_history_and_preserves_data`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("g_mig_single_12_13")

        try {
            createVersionDatabaseFromSchema(context, 12, dbName) { db12 ->
                seedV12Tenant(
                    db = db12,
                    bizId = "biz-single-1",
                    businessName = "Zamira Single",
                    ownerId = "usr-single-1",
                    custId = "cust-single-1",
                    orderId = "ord-single-1",
                    cashAccId = "acc-single-1",
                    cashMethodId = "pm-single-1",
                    seqId = "seq-single-1"
                )
            }

            val upgraded = Room.databaseBuilder(context, HistoricalV13AppDatabase::class.java, dbName)
                .addMigrations(AppDatabase.MIGRATION_12_13)
                .addCallback(AppDatabase.constraintCallback)
                .allowMainThreadQueries()
                .build()
            try {
                val sqlite = upgraded.openHelper.writableDatabase
                assertEquals(13, sqlite.version)

                // Existing data preserved
                assertEquals("Zamira Single", upgraded.businessDao().getBusinessByIdSync("biz-single-1")!!.businessName)
                assertEquals(1, upgraded.userDao().countAll())
                assertEquals(1, upgraded.orderReferenceDao().countAllOrders())
                assertEquals(1, queryCount(sqlite, "financial_accounts"))
                assertEquals(1, queryCount(sqlite, "payment_methods"))
                assertEquals(1, queryCount(sqlite, "document_number_sequences"))

                // G1 & G2 v1 seeded once (no fake historical versions)
                assertEquals(1, queryCount(sqlite, "business_settings"))
                assertEquals(1, queryCount(sqlite, "business_setting_versions"))

                val g1 = upgraded.businessSettingDao().getByBusinessAndKeySync(
                    businessId = "biz-single-1",
                    settingKey = BusinessSettingConstants.SETTING_KEY_OPERATING_HOURS
                )!!
                assertEquals(BusinessSettingConstants.DEFAULT_OPERATING_HOURS_JSON, g1.settingValue)
                assertEquals(BusinessSettingConstants.VALUE_TYPE_JSON, g1.valueType)
                assertNull(g1.updatedByUserId)
                assertTrue(g1.updatedAt > 0L)

                val versions = upgraded.businessSettingVersionDao().listHistoryWithDerivedEffectiveUntilSync(
                    businessId = "biz-single-1",
                    settingKey = BusinessSettingConstants.SETTING_KEY_OPERATING_HOURS
                )
                assertEquals(1, versions.size)
                val v1 = versions.single()
                assertEquals(1L, v1.versionNumber)
                assertEquals(BusinessSettingConstants.DEFAULT_OPERATING_HOURS_JSON, v1.settingValueSnapshot)
                assertNull(v1.changedByUserId)
                assertEquals(BusinessSettingConstants.INITIAL_SEED_CHANGE_REASON, v1.changeReason)
                assertEquals(g1.updatedAt, v1.effectiveFrom)
                assertNull(v1.effectiveUntil)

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
    fun `M107_02_upgrade_v12_multi_business_seeds_G1_and_G2_once_per_tenant_and_is_strictly_idempotent`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("g_mig_multi_12_13")

        try {
            createVersionDatabaseFromSchema(context, 12, dbName) { db12 ->
                seedV12Tenant(
                    db = db12,
                    bizId = "biz-multi-a",
                    businessName = "Zamira Multi A",
                    ownerId = "usr-multi-a",
                    custId = "cust-multi-a",
                    orderId = "ord-multi-a",
                    cashAccId = "acc-multi-a",
                    cashMethodId = "pm-multi-a",
                    seqId = "seq-multi-a",
                    createdAt = baseUtcMillis - 300_000L
                )
                seedV12Tenant(
                    db = db12,
                    bizId = "biz-multi-b",
                    businessName = "Zamira Multi B",
                    ownerId = "usr-multi-b",
                    custId = "cust-multi-b",
                    orderId = "ord-multi-b",
                    cashAccId = "acc-multi-b",
                    cashMethodId = "pm-multi-b",
                    seqId = "seq-multi-b",
                    createdAt = baseUtcMillis - 200_000L
                )
                seedV12Tenant(
                    db = db12,
                    bizId = "biz-multi-c",
                    businessName = "Zamira Multi C",
                    ownerId = "usr-multi-c",
                    custId = "cust-multi-c",
                    orderId = "ord-multi-c",
                    cashAccId = "acc-multi-c",
                    cashMethodId = "pm-multi-c",
                    seqId = "seq-multi-c",
                    createdAt = baseUtcMillis - 100_000L
                )
            }

            val upgraded = Room.databaseBuilder(context, HistoricalV13AppDatabase::class.java, dbName)
                .addMigrations(AppDatabase.MIGRATION_12_13)
                .addCallback(AppDatabase.constraintCallback)
                .allowMainThreadQueries()
                .build()
            try {
                val sqlite = upgraded.openHelper.writableDatabase
                assertEquals(13, sqlite.version)
                assertEquals(3, queryCount(sqlite, "businesses"))
                assertEquals(3, queryCount(sqlite, "business_settings"))
                assertEquals(3, queryCount(sqlite, "business_setting_versions"))

                val g1Ids = mutableSetOf<String>()
                val g2Ids = mutableSetOf<String>()
                listOf("biz-multi-a", "biz-multi-b", "biz-multi-c").forEach { bizId ->
                    assertEquals(1, queryCountForBusiness(sqlite, "business_settings", bizId))
                    assertEquals(1, queryCountForBusiness(sqlite, "business_setting_versions", bizId))
                    val g1 = upgraded.businessSettingDao().getByBusinessAndKeySync(
                        businessId = bizId,
                        settingKey = BusinessSettingConstants.SETTING_KEY_OPERATING_HOURS
                    )!!
                    val g2 = upgraded.businessSettingVersionDao().getLatestByBusinessAndKeySync(
                        businessId = bizId,
                        settingKey = BusinessSettingConstants.SETTING_KEY_OPERATING_HOURS
                    )!!
                    g1Ids += g1.id
                    g2Ids += g2.id
                    assertEquals(BusinessSettingConstants.DEFAULT_OPERATING_HOURS_JSON, g1.settingValue)
                    assertEquals(1L, g2.versionNumber)
                    assertEquals(BusinessSettingConstants.DEFAULT_OPERATING_HOURS_JSON, g2.settingValueSnapshot)
                }
                assertEquals(3, g1Ids.size)
                assertEquals(3, g2Ids.size)

                // Re-running seed helper is strictly idempotent: still 3 rows, zero duplicates
                DomainGDatabaseContract.seedDefaultSettings12To13(sqlite)
                assertEquals(3, queryCount(sqlite, "business_settings"))
                assertEquals(3, queryCount(sqlite, "business_setting_versions"))
                assertFalse(sqlite.query("PRAGMA foreign_key_check").use { it.moveToNext() })
            } finally {
                upgraded.close()
            }

            // Reopen again -> still 3/3
            val reopened = Room.databaseBuilder(context, HistoricalV13AppDatabase::class.java, dbName)
                .addMigrations(AppDatabase.MIGRATION_12_13)
                .addCallback(AppDatabase.constraintCallback)
                .allowMainThreadQueries()
                .build()
            try {
                val sqlite = reopened.openHelper.writableDatabase
                assertEquals(3, queryCount(sqlite, "business_settings"))
                assertEquals(3, queryCount(sqlite, "business_setting_versions"))
            } finally {
                reopened.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }

    @Test
    fun `migrated_v13_matches_fresh_AppDatabase_v13_schema_identityHash_FKs_indices_triggers_and_PRAGMAs`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val migratedDbName = isolatedDbName("g_parity_mig")
        val freshDbName = isolatedDbName("g_parity_fresh")

        try {
            createVersionDatabaseFromSchema(context, 12, migratedDbName) { db12 ->
                seedV12Tenant(
                    db = db12,
                    bizId = "biz-par-13",
                    businessName = "Zamira Parity 13",
                    ownerId = "usr-par-13",
                    custId = "cust-par-13",
                    orderId = "ord-par-13",
                    cashAccId = "acc-par-13",
                    cashMethodId = "pm-par-13",
                    seqId = "seq-par-13"
                )
            }

            // Open WITHOUT constraintCallback to prove MIGRATION_12_13 installs triggers and partial indexes itself
            val migratedDb = Room.databaseBuilder(context, HistoricalV13AppDatabase::class.java, migratedDbName)
                .addMigrations(AppDatabase.MIGRATION_12_13)
                .allowMainThreadQueries()
                .build()
            val freshDb = Room.databaseBuilder(context, HistoricalV13AppDatabase::class.java, freshDbName)
                .addCallback(AppDatabase.constraintCallback)
                .allowMainThreadQueries()
                .build()

            try {
                val migSql = migratedDb.openHelper.writableDatabase
                val freshSql = freshDb.openHelper.writableDatabase

                assertEquals(13, migSql.version)
                assertEquals(13, freshSql.version)

                val freshTables = listDomainTables(freshSql)
                val migratedTables = listDomainTables(migSql)
                assertEquals(68, freshTables.size)
                assertEquals(freshTables, migratedTables)
                assertTrue(migratedTables.containsAll(domainG12Tables))

                // Out-of-scope Domain G tables must not exist
                listOf("receipt_templates", "notification_settings", "device_print_profiles", "business_integrations")
                    .forEach { forbidden ->
                        assertFalse("Out-of-scope table $forbidden must not exist", migratedTables.contains(forbidden))
                    }

                val expectedV13Hash = readExportedSchemaJson(13).getString("identityHash")
                assertEquals("b37897e5a28ab50e00c3a5a97d480519", expectedV13Hash)
                assertEquals(expectedV13Hash, readIdentityHash(migSql))
                assertEquals(expectedV13Hash, readIdentityHash(freshSql))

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

                // Physical G2 contract: NO physical effective_until column and NO FK to G1
                val g2Cols = readColumns(migSql, "business_setting_versions").map { it.name }
                assertFalse("G2 must not have physical effective_until column", "effective_until" in g2Cols)
                val g2Fks = readForeignKeys(migSql, "business_setting_versions")
                assertFalse("G2 must not FK to business_settings", g2Fks.any { it.table == "business_settings" })

                AppDatabase.verifyManagedPartialIndexesStrict(migSql)
                AppDatabase.verifyManagedPartialIndexesStrict(freshSql)
                AppDatabase.verifyManagedTriggersStrict(migSql)
                AppDatabase.verifyManagedTriggersStrict(freshSql)

                val migTriggers = readTriggers(migSql)
                val freshTriggers = readTriggers(freshSql)
                assertEquals(HistoricalV13AppDatabase.canonicalTriggerSpecsV13().size, migTriggers.size)
                assertEquals(freshTriggers, migTriggers)
                DomainGDatabaseContract.canonicalTriggerSpecs(useV14G3Allowlist = false)
                    .filter { it.tableName in HistoricalV13AppDatabase.v13TableNames }
                    .forEach { spec ->
                        assertTrue("Missing Domain G trigger `${spec.name}`", migTriggers.containsKey(spec.name))
                    }

                val migPartials = readPartialIndices(migSql)
                val freshPartials = readPartialIndices(freshSql)
                assertEquals(HistoricalV13AppDatabase.canonicalPartialIndexSpecsV13().size, migPartials.size)
                assertEquals(freshPartials, migPartials)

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
    fun `full_migration_chain_v1_through_v13_upgrades_cleanly_with_G1_G2_seed_and_parity`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val chainDbName = isolatedDbName("g_chain_1_13")
        val bizId = "biz-chain-1-13"

        try {
            createVersionDatabaseFromSchema(context, 1, chainDbName, installTriggersAndPartialIndexes = false) { db1 ->
                db1.execSQL(
                    """
                    INSERT INTO businesses (
                        id, central_business_id, business_name, owner_name, owner_phone,
                        business_address, business_status, registration_status, identity_verified_at,
                        business_timezone, created_at, updated_at
                    ) VALUES (?, NULL, 'Zamira Chain 13', 'Owner Chain', '0811111111', 'Jl. Rantai', 'ACTIVE', 'LOCAL_ONLY', NULL, 'Asia/Jakarta', ?, ?)
                    """.trimIndent(),
                    arrayOf<Any?>(bizId, baseUtcMillis - 100_000L, baseUtcMillis - 100_000L)
                )
            }

            val upgradedDb = Room.databaseBuilder(context, HistoricalV13AppDatabase::class.java, chainDbName)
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
                    AppDatabase.MIGRATION_12_13
                )
                .addCallback(AppDatabase.constraintCallback)
                .allowMainThreadQueries()
                .build()
            try {
                val sqlite = upgradedDb.openHelper.writableDatabase
                assertEquals(13, sqlite.version)
                assertEquals("Zamira Chain 13", upgradedDb.businessDao().getBusinessByIdSync(bizId)!!.businessName)
                assertEquals(1, queryCountForBusiness(sqlite, "production_workflows", bizId))
                assertEquals(1, queryCountForBusiness(sqlite, "financial_accounts", bizId))
                assertEquals(1, queryCountForBusiness(sqlite, "payment_methods", bizId))
                assertEquals(1, queryCountForBusiness(sqlite, "business_settings", bizId))
                assertEquals(1, queryCountForBusiness(sqlite, "business_setting_versions", bizId))
                assertEquals(readExportedSchemaJson(13).getString("identityHash"), readIdentityHash(sqlite))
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
    fun `missing_migration_FK_preflight_collision_mid_multi_tenant_seed_failure_and_half_seed_roll_back_cleanly_to_v12`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val noMigDbName = isolatedDbName("g_no_mig")
        val preflightFailDbName = isolatedDbName("g_preflight_fail")
        val collisionDbName = isolatedDbName("g_collision")
        val midSeedFailDbName = isolatedDbName("g_mid_seed_fail")
        val halfSeedFailDbName = isolatedDbName("g_half_seed_fail")

        try {
            // 1. Opening v12 without MIGRATION_12_13 throws and leaves DB at v12
            createVersionDatabaseFromSchema(context, 12, noMigDbName) { db12 ->
                seedV12Tenant(
                    db = db12,
                    bizId = "biz-nomig-13",
                    businessName = "Zamira NoMig 13",
                    ownerId = "usr-nomig-13",
                    custId = "cust-nomig-13",
                    orderId = "ord-nomig-13",
                    cashAccId = "acc-nomig-13",
                    cashMethodId = "pm-nomig-13",
                    seqId = "seq-nomig-13"
                )
            }
            val withoutMig = Room.databaseBuilder(context, HistoricalV13AppDatabase::class.java, noMigDbName)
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
            assertTrue("Opening v12 without MIGRATION_12_13 must fail", threwMissing)
            SQLiteDatabase.openDatabase(
                context.getDatabasePath(noMigDbName).absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY
            ).use { ro ->
                assertEquals(12, ro.version)
                assertZeroDomainG12Artifacts(ro, "Missing MIGRATION_12_13")
            }

            // 2. Preflight PRAGMA foreign_key_check catches orphan row in v12
            createVersionDatabaseFromSchema(context, 12, preflightFailDbName) { db12 ->
                db12.execSQL("PRAGMA foreign_keys = OFF")
                db12.execSQL(
                    """
                    INSERT INTO users (
                        id, business_id, display_name, phone, pin_hash, pin_salt,
                        role, status, created_at, last_login_at, must_change_pin
                    ) VALUES ('usr-orphan-13', 'missing-biz-13', 'Orphan', NULL, 'h', 's', 'OWNER', 'ACTIVE', 1000, NULL, 0)
                    """.trimIndent()
                )
                db12.execSQL("PRAGMA foreign_keys = ON")
            }
            val preflightDb = Room.databaseBuilder(context, HistoricalV13AppDatabase::class.java, preflightFailDbName)
                .addMigrations(AppDatabase.MIGRATION_12_13)
                .allowMainThreadQueries()
                .build()
            var threwPreflight = false
            try {
                preflightDb.openHelper.writableDatabase
            } catch (e: IllegalStateException) {
                threwPreflight = e.message.orEmpty().contains("preflight migrasi v12 -> v13")
            } finally {
                preflightDb.close()
            }
            assertTrue(threwPreflight)
            SQLiteDatabase.openDatabase(
                context.getDatabasePath(preflightFailDbName).absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY
            ).use { ro ->
                assertEquals(12, ro.version)
                assertZeroDomainG12Artifacts(ro, "Preflight FK abort v12->v13")
            }

            // 3. Strict CREATE TABLE (no IF NOT EXISTS) aborts on pre-existing table
            createVersionDatabaseFromSchema(context, 12, collisionDbName) { db12 ->
                db12.execSQL("CREATE TABLE `business_settings` (`id` TEXT PRIMARY KEY NOT NULL)")
            }
            val collisionDb = Room.databaseBuilder(context, HistoricalV13AppDatabase::class.java, collisionDbName)
                .addMigrations(AppDatabase.MIGRATION_12_13)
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

            // 4. Mid-seed failure during multi-business migration rolls back EVERYTHING (both tenants) to v12
            createVersionDatabaseFromSchema(context, 12, midSeedFailDbName) { db12 ->
                seedV12Tenant(
                    db = db12,
                    bizId = "biz-rb-13a",
                    businessName = "Zamira RB A",
                    ownerId = "usr-rb-13a",
                    custId = "cust-rb-13a",
                    orderId = "ord-rb-13a",
                    cashAccId = "acc-rb-13a",
                    cashMethodId = "pm-rb-13a",
                    seqId = "seq-rb-13a",
                    createdAt = baseUtcMillis - 20_000L
                )
                seedV12Tenant(
                    db = db12,
                    bizId = "biz-rb-13b",
                    businessName = "Zamira RB B",
                    ownerId = "usr-rb-13b",
                    custId = "cust-rb-13b",
                    orderId = "ord-rb-13b",
                    cashAccId = "acc-rb-13b",
                    cashMethodId = "pm-rb-13b",
                    seqId = "seq-rb-13b",
                    createdAt = baseUtcMillis - 10_000L
                )
            }
            val seededSoFar = mutableListOf<String>()
            val midSeedFailMigration = object : Migration(12, 13) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    AppDatabase.migrate12To13(
                        db = db,
                        perBusinessSeedHook = { bizId, innerDb ->
                            seededSoFar += bizId
                            if (bizId == "biz-rb-13b") {
                                // First business WAS seeded inside this tx; now fail on second business
                                assertEquals(2, queryCount(innerDb, "business_settings"))
                                throw IllegalStateException("Injected v12->v13 mid-seed failure at $bizId")
                            }
                        }
                    )
                }
            }
            val dbMidFail = Room.databaseBuilder(context, HistoricalV13AppDatabase::class.java, midSeedFailDbName)
                .addMigrations(midSeedFailMigration)
                .allowMainThreadQueries()
                .build()
            var threwMidSeed = false
            try {
                dbMidFail.openHelper.writableDatabase
            } catch (e: IllegalStateException) {
                threwMidSeed = e.message.orEmpty().contains("Injected v12->v13 mid-seed failure")
            } finally {
                dbMidFail.close()
            }
            assertTrue(threwMidSeed)
            assertEquals(listOf("biz-rb-13a", "biz-rb-13b"), seededSoFar.distinct())
            SQLiteDatabase.openDatabase(
                context.getDatabasePath(midSeedFailDbName).absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY
            ).use { ro ->
                assertEquals(12, ro.version)
                assertZeroDomainG12Artifacts(ro, "Mid-multi-tenant seed rollback")
            }
            // Existing v12 data fully intact
            val reopenedV12 = Room.databaseBuilder(context, HistoricalV12AppDatabase::class.java, midSeedFailDbName)
                .allowMainThreadQueries()
                .build()
            try {
                assertEquals(12, reopenedV12.openHelper.writableDatabase.version)
                assertEquals(2, reopenedV12.businessDao().count())
                assertEquals(2, reopenedV12.orderReferenceDao().countAllOrders())
            } finally {
                reopenedV12.close()
            }

            // 5. Half-seeded business (G1 without G2 injected via midMigrationHook) fails migration & rolls back
            createVersionDatabaseFromSchema(context, 12, halfSeedFailDbName) { db12 ->
                seedV12Tenant(
                    db = db12,
                    bizId = "biz-half-13",
                    businessName = "Zamira Half 13",
                    ownerId = "usr-half-13",
                    custId = "cust-half-13",
                    orderId = "ord-half-13",
                    cashAccId = "acc-half-13",
                    cashMethodId = "pm-half-13",
                    seqId = "seq-half-13"
                )
            }
            val halfSeedMigration = object : Migration(12, 13) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    AppDatabase.migrate12To13(
                        db = db,
                        midMigrationHook = { innerDb ->
                            innerDb.execSQL(
                                """
                                INSERT INTO business_settings (
                                    id, business_id, setting_key, setting_value, value_type, updated_by_user_id, updated_at
                                ) VALUES ('g1-orphan', 'biz-half-13', 'business.operating_hours', '{"schema_version":1,"configured":false,"days":{}}', 'JSON', NULL, 1000)
                                """.trimIndent()
                            )
                        }
                    )
                }
            }
            val dbHalfFail = Room.databaseBuilder(context, HistoricalV13AppDatabase::class.java, halfSeedFailDbName)
                .addMigrations(halfSeedMigration)
                .allowMainThreadQueries()
                .build()
            var threwHalfSeed = false
            try {
                dbHalfFail.openHelper.writableDatabase
            } catch (e: IllegalStateException) {
                threwHalfSeed = e.message.orEmpty().contains("memiliki G1 tanpa G2")
            } finally {
                dbHalfFail.close()
            }
            assertTrue("Half-seeded G1 without G2 must abort migration", threwHalfSeed)
            SQLiteDatabase.openDatabase(
                context.getDatabasePath(halfSeedFailDbName).absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY
            ).use { ro ->
                assertEquals(12, ro.version)
                assertZeroDomainG12Artifacts(ro, "Half-seed rollback")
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
    fun `M107_08_M107_16_triggers_enforce_append_only_G2_key_allowlist_owner_actor_and_atomic_G1_G2_match`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("g_triggers_13")

        try {
            createVersionDatabaseFromSchema(context, 12, dbName) { db12 ->
                seedV12Tenant(
                    db = db12,
                    bizId = "biz-trg-a",
                    businessName = "Zamira Trigger A",
                    ownerId = "usr-trg-owner-a",
                    employeeId = "usr-trg-emp-a",
                    custId = "cust-trg-a",
                    orderId = "ord-trg-a",
                    cashAccId = "acc-trg-a",
                    cashMethodId = "pm-trg-a",
                    seqId = "seq-trg-a"
                )
                seedV12Tenant(
                    db = db12,
                    bizId = "biz-trg-b",
                    businessName = "Zamira Trigger B",
                    ownerId = "usr-trg-owner-b",
                    custId = "cust-trg-b",
                    orderId = "ord-trg-b",
                    cashAccId = "acc-trg-b",
                    cashMethodId = "pm-trg-b",
                    seqId = "seq-trg-b"
                )
            }

            val upgraded = Room.databaseBuilder(context, HistoricalV13AppDatabase::class.java, dbName)
                .addMigrations(AppDatabase.MIGRATION_12_13)
                .addCallback(AppDatabase.constraintCallback)
                .allowMainThreadQueries()
                .build()
            try {
                val sqlite = upgraded.openHelper.writableDatabase
                fun assertTriggerBlocks(sql: String, args: Array<Any?>, msg: String) {
                    var failed = false
                    try {
                        sqlite.execSQL(sql, args)
                    } catch (_: SQLiteConstraintException) {
                        failed = true
                    }
                    assertTrue(msg, failed)
                }

                val g2V1 = upgraded.businessSettingVersionDao().getLatestByBusinessAndKeySync(
                    businessId = "biz-trg-a",
                    settingKey = BusinessSettingConstants.SETTING_KEY_OPERATING_HOURS
                )!!

                // G2 append-only: UPDATE & DELETE rejected
                assertTriggerBlocks(
                    "UPDATE business_setting_versions SET setting_value_snapshot = '{}' WHERE id = ?",
                    arrayOf(g2V1.id),
                    "UPDATE on business_setting_versions must be rejected by trigger"
                )
                assertTriggerBlocks(
                    "DELETE FROM business_setting_versions WHERE id = ?",
                    arrayOf(g2V1.id),
                    "DELETE on business_setting_versions must be rejected by trigger"
                )

                // Key allowlist rejected on G1 & G2
                assertTriggerBlocks(
                    """
                    INSERT INTO business_settings (
                        id, business_id, setting_key, setting_value, value_type, updated_by_user_id, updated_at
                    ) VALUES ('g1-bad-key', 'biz-trg-a', 'business.currency', '{"currency":"IDR"}', 'JSON', 'usr-trg-owner-a', ?)
                    """.trimIndent(),
                    arrayOf(baseUtcMillis + 10_000L),
                    "Unknown key on G1 must be rejected"
                )
                assertTriggerBlocks(
                    """
                    INSERT INTO business_setting_versions (
                        id, business_id, setting_key, version_number, setting_value_snapshot,
                        effective_from, changed_by_user_id, change_reason, created_at
                    ) VALUES ('g2-bad-key', 'biz-trg-a', 'business.currency', 1, '{}', ?, 'usr-trg-owner-a', NULL, ?)
                    """.trimIndent(),
                    arrayOf(baseUtcMillis + 10_000L, baseUtcMillis + 10_000L),
                    "Unknown key on G2 must be rejected"
                )

                // G2 skipped version number rejected
                assertTriggerBlocks(
                    """
                    INSERT INTO business_setting_versions (
                        id, business_id, setting_key, version_number, setting_value_snapshot,
                        effective_from, changed_by_user_id, change_reason, created_at
                    ) VALUES ('g2-skip', 'biz-trg-a', 'business.operating_hours', 3, '{}', ?, 'usr-trg-owner-a', NULL, ?)
                    """.trimIndent(),
                    arrayOf(g2V1.effectiveFrom + 1_000L, g2V1.effectiveFrom + 1_000L),
                    "Non-consecutive G2 version_number must be rejected"
                )

                // G2 employee actor rejected
                assertTriggerBlocks(
                    """
                    INSERT INTO business_setting_versions (
                        id, business_id, setting_key, version_number, setting_value_snapshot,
                        effective_from, changed_by_user_id, change_reason, created_at
                    ) VALUES ('g2-emp', 'biz-trg-a', 'business.operating_hours', 2, '{}', ?, 'usr-trg-emp-a', NULL, ?)
                    """.trimIndent(),
                    arrayOf(g2V1.effectiveFrom + 1_000L, g2V1.effectiveFrom + 1_000L),
                    "Employee actor on G2 insert must be rejected"
                )

                // G1 direct update without matching latest G2 version rejected
                assertTriggerBlocks(
                    """
                    UPDATE business_settings
                    SET setting_value = '{"schema_version":1,"configured":false,"days":{}}',
                        updated_by_user_id = 'usr-trg-owner-a',
                        updated_at = ?
                    WHERE business_id = 'biz-trg-a' AND setting_key = 'business.operating_hours'
                    """.trimIndent(),
                    arrayOf(g2V1.effectiveFrom + 5_000L),
                    "G1 update without matching G2 latest snapshot/actor/timestamp must abort"
                )

                // G1 direct update by employee or cross-tenant owner rejected
                assertTriggerBlocks(
                    """
                    UPDATE business_settings
                    SET updated_by_user_id = 'usr-trg-emp-a', updated_at = ?
                    WHERE business_id = 'biz-trg-a'
                    """.trimIndent(),
                    arrayOf(g2V1.effectiveFrom + 5_000L),
                    "G1 update by EMPLOYEE must be rejected"
                )
                assertTriggerBlocks(
                    """
                    UPDATE business_settings
                    SET updated_by_user_id = 'usr-trg-owner-b', updated_at = ?
                    WHERE business_id = 'biz-trg-a'
                    """.trimIndent(),
                    arrayOf(g2V1.effectiveFrom + 5_000L),
                    "G1 update by cross-tenant owner must be rejected"
                )

                // G1 setting_key immutable
                assertTriggerBlocks(
                    """
                    UPDATE business_settings
                    SET setting_key = 'business.other', updated_by_user_id = 'usr-trg-owner-a', updated_at = ?
                    WHERE business_id = 'biz-trg-a'
                    """.trimIndent(),
                    arrayOf(g2V1.effectiveFrom + 5_000L),
                    "G1 setting_key mutation must be rejected"
                )

                // Confirm prior state remained completely intact
                val after = upgraded.businessSettingDao().getByBusinessAndKeySync(
                    "biz-trg-a",
                    BusinessSettingConstants.SETTING_KEY_OPERATING_HOURS
                )!!
                assertEquals(g2V1.settingValueSnapshot, after.settingValue)
                assertEquals(1, queryCountForBusiness(sqlite, "business_setting_versions", "biz-trg-a"))
                assertEquals(0, sqlite.query("PRAGMA foreign_key_check").use { it.count })
            } finally {
                upgraded.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }

    @Test
    fun `audit_finding_A_G1_delete_is_blocked_on_migrated_and_reopened_databases_while_preserving_G1_and_G2`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("g_audit_a_delete")

        try {
            createVersionDatabaseFromSchema(context, 12, dbName) { db12 ->
                seedV12Tenant(
                    db = db12,
                    bizId = "biz-del-1",
                    businessName = "Zamira Delete Guard",
                    ownerId = "usr-del-1",
                    custId = "cust-del-1",
                    orderId = "ord-del-1",
                    cashAccId = "acc-del-1",
                    cashMethodId = "pm-del-1",
                    seqId = "seq-del-1"
                )
            }

            val upgraded = Room.databaseBuilder(context, HistoricalV13AppDatabase::class.java, dbName)
                .addMigrations(AppDatabase.MIGRATION_12_13)
                .addCallback(AppDatabase.constraintCallback)
                .allowMainThreadQueries()
                .build()
            try {
                val sqlite = upgraded.openHelper.writableDatabase
                val triggers = readTriggers(sqlite)
                assertTrue("trg_g1_no_delete must be installed after v12->v13 migration", triggers.containsKey("trg_g1_no_delete"))

                var deleteBlocked = false
                try {
                    sqlite.execSQL("DELETE FROM business_settings WHERE business_id = 'biz-del-1'")
                } catch (e: SQLiteConstraintException) {
                    deleteBlocked = e.message.orEmpty().contains("business settings cannot be deleted")
                }
                assertTrue("Direct SQL DELETE on business_settings must abort via trg_g1_no_delete", deleteBlocked)
                assertEquals(1, queryCountForBusiness(sqlite, "business_settings", "biz-del-1"))
                assertEquals(1, queryCountForBusiness(sqlite, "business_setting_versions", "biz-del-1"))
            } finally {
                upgraded.close()
            }

            val reopened = Room.databaseBuilder(context, HistoricalV13AppDatabase::class.java, dbName)
                .addCallback(AppDatabase.constraintCallback)
                .allowMainThreadQueries()
                .build()
            try {
                val sqlite = reopened.openHelper.writableDatabase
                assertTrue(readTriggers(sqlite).containsKey("trg_g1_no_delete"))
                var deleteBlockedOnReopen = false
                try {
                    sqlite.execSQL("DELETE FROM business_settings")
                } catch (_: SQLiteConstraintException) {
                    deleteBlockedOnReopen = true
                }
                assertTrue("trg_g1_no_delete must remain active after close and reopen", deleteBlockedOnReopen)
                assertEquals(1, queryCountForBusiness(sqlite, "business_settings", "biz-del-1"))
                assertEquals(1, queryCountForBusiness(sqlite, "business_setting_versions", "biz-del-1"))
                assertEquals(0, sqlite.query("PRAGMA foreign_key_check").use { it.count })
                assertEquals(listOf("ok"), readIntegrityCheck(sqlite))
            } finally {
                reopened.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }

    @Test
    fun `audit_finding_A_existing_v13_database_receives_new_canonical_triggers_on_reopen_without_data_loss`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("g_audit_a_existing_v13")

        try {
            // Simulate an already-installed v13 database before this hardening hotfix (missing trg_g1_no_delete & old permissive triggers)
            createVersionDatabaseFromSchema(
                context = context,
                version = 13,
                dbName = dbName,
                installTriggersAndPartialIndexes = true
            ) { db13 ->
                seedV12Tenant(
                    db = db13,
                    bizId = "biz-v13-old",
                    businessName = "Zamira Existing V13",
                    ownerId = "usr-v13-old",
                    custId = "cust-v13-old",
                    orderId = "ord-v13-old",
                    cashAccId = "acc-v13-old",
                    cashMethodId = "pm-v13-old",
                    seqId = "seq-v13-old"
                )
                DomainGDatabaseContract.seedDefaultSettings12To13(db13, nowUtcMillis = baseUtcMillis)

                // Drop trg_g1_no_delete and downgrade trg_g1_insert_actor to pre-hotfix definition
                db13.execSQL("DROP TRIGGER IF EXISTS `trg_g1_no_delete`")
                db13.execSQL("DROP TRIGGER IF EXISTS `trg_g1_insert_actor`")
                db13.execSQL(
                    """
                    CREATE TRIGGER trg_g1_insert_actor BEFORE INSERT ON business_settings
                    WHEN NEW.updated_by_user_id IS NOT NULL
                      AND NOT EXISTS (
                        SELECT 1 FROM users
                        WHERE business_id=NEW.business_id
                          AND id=NEW.updated_by_user_id
                          AND role='OWNER'
                          AND status='ACTIVE'
                      )
                    BEGIN
                      SELECT RAISE(ABORT,'G1 insert actor must be ACTIVE OWNER');
                    END
                    """.trimIndent()
                )
            }

            // Reopening existing v13 DB via AppDatabase + constraintCallback must install trg_g1_no_delete and repair drifted triggers
            val reopened = Room.databaseBuilder(context, HistoricalV13AppDatabase::class.java, dbName)
                .addCallback(AppDatabase.constraintCallback)
                .allowMainThreadQueries()
                .build()
            try {
                val sqlite = reopened.openHelper.writableDatabase
                assertEquals(13, sqlite.version)
                AppDatabase.verifyManagedTriggersStrict(sqlite)
                assertTrue(readTriggers(sqlite).containsKey("trg_g1_no_delete"))

                // Existing business and G1/G2 rows preserved untouched
                assertEquals("Zamira Existing V13", reopened.businessDao().getBusinessByIdSync("biz-v13-old")!!.businessName)
                assertEquals(1, queryCountForBusiness(sqlite, "business_settings", "biz-v13-old"))
                assertEquals(1, queryCountForBusiness(sqlite, "business_setting_versions", "biz-v13-old"))

                var deleteBlocked = false
                try {
                    sqlite.execSQL("DELETE FROM business_settings WHERE business_id = 'biz-v13-old'")
                } catch (_: SQLiteConstraintException) {
                    deleteBlocked = true
                }
                assertTrue("Existing v13 DB must block G1 DELETE after reopen", deleteBlocked)
                assertEquals(0, sqlite.query("PRAGMA foreign_key_check").use { it.count })
                assertEquals(listOf("ok"), readIntegrityCheck(sqlite))
            } finally {
                reopened.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }

    @Test
    fun `audit_finding_A_verifyManagedTriggersStrict_detects_missing_or_drifted_trg_g1_no_delete`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("g_audit_a_verify")

        try {
            val db = Room.databaseBuilder(context, HistoricalV13AppDatabase::class.java, dbName)
                .addCallback(AppDatabase.constraintCallback)
                .allowMainThreadQueries()
                .build()
            try {
                val sqlite = db.openHelper.writableDatabase
                AppDatabase.verifyManagedTriggersStrict(sqlite)

                // Missing trg_g1_no_delete must throw
                sqlite.execSQL("DROP TRIGGER `trg_g1_no_delete`")
                var missingMsg = ""
                try {
                    AppDatabase.verifyManagedTriggersStrict(sqlite)
                } catch (e: IllegalStateException) {
                    missingMsg = e.message.orEmpty()
                }
                assertTrue("Missing trg_g1_no_delete must be reported: $missingMsg", missingMsg.contains("missing trigger `trg_g1_no_delete`"))

                // Drifted trg_g1_no_delete must throw
                sqlite.execSQL("CREATE TRIGGER `trg_g1_no_delete` BEFORE DELETE ON `business_settings` WHEN 0 BEGIN SELECT RAISE(ABORT, 'drifted'); END")
                var driftMsg = ""
                try {
                    AppDatabase.verifyManagedTriggersStrict(sqlite)
                } catch (e: IllegalStateException) {
                    driftMsg = e.message.orEmpty()
                }
                assertTrue("Drifted trg_g1_no_delete must be reported: $driftMsg", driftMsg.contains("trigger `trg_g1_no_delete` SQL drift detected"))

                // Re-installing restores strict parity
                AppDatabase.installConstraintTriggers(sqlite)
                AppDatabase.verifyManagedTriggersStrict(sqlite)
            } finally {
                db.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }

    @Test
    fun `audit_finding_B_G1_and_G2_null_actor_is_rejected_unless_matching_canonical_initial_seed`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("g_audit_b_null_actor")

        try {
            val db = Room.databaseBuilder(context, HistoricalV13AppDatabase::class.java, dbName)
                .addCallback(AppDatabase.constraintCallback)
                .allowMainThreadQueries()
                .build()
            try {
                val sqlite = db.openHelper.writableDatabase
                fun assertTriggerBlocks(sql: String, args: Array<Any?>, msg: String) {
                    var failed = false
                    try {
                        sqlite.execSQL(sql, args)
                    } catch (_: SQLiteConstraintException) {
                        failed = true
                    }
                    assertTrue(msg, failed)
                }

                // Seed two businesses WITHOUT G1/G2 yet (simulating pre-seed tenant)
                seedV12Tenant(
                    db = sqlite,
                    bizId = "biz-null-seed-a",
                    businessName = "Zamira Null A",
                    ownerId = "usr-null-owner-a",
                    employeeId = "usr-null-emp-a",
                    custId = "cust-null-a",
                    orderId = "ord-null-a",
                    cashAccId = "acc-null-a",
                    cashMethodId = "pm-null-a",
                    seqId = "seq-null-a"
                )
                seedV12Tenant(
                    db = sqlite,
                    bizId = "biz-null-seed-b",
                    businessName = "Zamira Null B",
                    ownerId = "usr-null-owner-b",
                    custId = "cust-null-b",
                    orderId = "ord-null-b",
                    cashAccId = "acc-null-b",
                    cashMethodId = "pm-null-b",
                    seqId = "seq-null-b"
                )
                // Add an INACTIVE OWNER to biz-null-seed-a
                val hash = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000)
                    .hashPin("123456")
                sqlite.execSQL(
                    """
                    INSERT INTO users (
                        id, business_id, display_name, phone, pin_hash, pin_salt,
                        role, status, created_at, last_login_at, must_change_pin
                    ) VALUES ('usr-null-owner-inactive', 'biz-null-seed-a', 'Inactive Owner', NULL, ?, ?, 'OWNER', 'INACTIVE', ?, NULL, 0)
                    """.trimIndent(),
                    arrayOf<Any?>(hash.pinHash, hash.pinSalt, baseUtcMillis)
                )

                val canonicalDefault = BusinessSettingConstants.DEFAULT_OPERATING_HOURS_JSON
                val validConfiguredJson = "{\"schema_version\":1,\"configured\":true,\"days\":{\"MONDAY\":{\"is_open\":true,\"open_time\":\"08:00\",\"close_time\":\"20:00\"},\"TUESDAY\":{\"is_open\":true,\"open_time\":\"08:00\",\"close_time\":\"20:00\"},\"WEDNESDAY\":{\"is_open\":true,\"open_time\":\"08:00\",\"close_time\":\"20:00\"},\"THURSDAY\":{\"is_open\":true,\"open_time\":\"08:00\",\"close_time\":\"20:00\"},\"FRIDAY\":{\"is_open\":true,\"open_time\":\"08:00\",\"close_time\":\"20:00\"},\"SATURDAY\":{\"is_open\":true,\"open_time\":\"08:00\",\"close_time\":\"20:00\"},\"SUNDAY\":{\"is_open\":false,\"open_time\":null,\"close_time\":null}}}"

                // 1. G1 INSERT with NULL actor WITHOUT matching G2 v1 seed -> REJECTED
                assertTriggerBlocks(
                    """
                    INSERT INTO business_settings (
                        id, business_id, setting_key, setting_value, value_type, updated_by_user_id, updated_at
                    ) VALUES ('g1-no-g2', 'biz-null-seed-a', 'business.operating_hours', ?, 'JSON', NULL, ?)
                    """.trimIndent(),
                    arrayOf(canonicalDefault, baseUtcMillis),
                    "G1 INSERT with NULL actor without G2 v1 seed must be rejected"
                )

                // 2. G1 INSERT with non-seed actors (EMPLOYEE, INACTIVE OWNER, cross-tenant OWNER) -> REJECTED
                assertTriggerBlocks(
                    """
                    INSERT INTO business_settings (
                        id, business_id, setting_key, setting_value, value_type, updated_by_user_id, updated_at
                    ) VALUES ('g1-emp', 'biz-null-seed-a', 'business.operating_hours', ?, 'JSON', 'usr-null-emp-a', ?)
                    """.trimIndent(),
                    arrayOf(canonicalDefault, baseUtcMillis),
                    "G1 INSERT by EMPLOYEE must be rejected"
                )
                assertTriggerBlocks(
                    """
                    INSERT INTO business_settings (
                        id, business_id, setting_key, setting_value, value_type, updated_by_user_id, updated_at
                    ) VALUES ('g1-inact', 'biz-null-seed-a', 'business.operating_hours', ?, 'JSON', 'usr-null-owner-inactive', ?)
                    """.trimIndent(),
                    arrayOf(canonicalDefault, baseUtcMillis),
                    "G1 INSERT by INACTIVE OWNER must be rejected"
                )
                assertTriggerBlocks(
                    """
                    INSERT INTO business_settings (
                        id, business_id, setting_key, setting_value, value_type, updated_by_user_id, updated_at
                    ) VALUES ('g1-xtenant', 'biz-null-seed-a', 'business.operating_hours', ?, 'JSON', 'usr-null-owner-b', ?)
                    """.trimIndent(),
                    arrayOf(canonicalDefault, baseUtcMillis),
                    "G1 INSERT by cross-tenant OWNER must be rejected"
                )

                // 3. G2 v1 INSERT with NULL actor but non-default JSON or wrong/NULL change_reason -> REJECTED
                assertTriggerBlocks(
                    """
                    INSERT INTO business_setting_versions (
                        id, business_id, setting_key, version_number, setting_value_snapshot,
                        effective_from, changed_by_user_id, change_reason, created_at
                    ) VALUES ('g2-bad-json', 'biz-null-seed-a', 'business.operating_hours', 1, ?, ?, NULL, 'INITIAL_DEFAULT_SEED', ?)
                    """.trimIndent(),
                    arrayOf(validConfiguredJson, baseUtcMillis, baseUtcMillis),
                    "G2 v1 NULL actor with non-default JSON must be rejected"
                )
                assertTriggerBlocks(
                    """
                    INSERT INTO business_setting_versions (
                        id, business_id, setting_key, version_number, setting_value_snapshot,
                        effective_from, changed_by_user_id, change_reason, created_at
                    ) VALUES ('g2-null-reason', 'biz-null-seed-a', 'business.operating_hours', 1, ?, ?, NULL, NULL, ?)
                    """.trimIndent(),
                    arrayOf(canonicalDefault, baseUtcMillis, baseUtcMillis),
                    "G2 v1 NULL actor without INITIAL_DEFAULT_SEED reason must be rejected"
                )
                assertTriggerBlocks(
                    """
                    INSERT INTO business_setting_versions (
                        id, business_id, setting_key, version_number, setting_value_snapshot,
                        effective_from, changed_by_user_id, change_reason, created_at
                    ) VALUES ('g2-bad-reason', 'biz-null-seed-a', 'business.operating_hours', 1, ?, ?, NULL, 'MANUAL_TAMPER', ?)
                    """.trimIndent(),
                    arrayOf(canonicalDefault, baseUtcMillis, baseUtcMillis),
                    "G2 v1 NULL actor with wrong change_reason must be rejected"
                )

                // 4. Legitimate G2 v1 NULL seed succeeds, then G1 NULL insert with wrong value or wrong timestamp is REJECTED
                sqlite.execSQL(
                    """
                    INSERT INTO business_setting_versions (
                        id, business_id, setting_key, version_number, setting_value_snapshot,
                        effective_from, changed_by_user_id, change_reason, created_at
                    ) VALUES ('g2-seed-a-v1', 'biz-null-seed-a', 'business.operating_hours', 1, ?, ?, NULL, 'INITIAL_DEFAULT_SEED', ?)
                    """.trimIndent(),
                    arrayOf(canonicalDefault, baseUtcMillis, baseUtcMillis)
                )
                assertTriggerBlocks(
                    """
                    INSERT INTO business_settings (
                        id, business_id, setting_key, setting_value, value_type, updated_by_user_id, updated_at
                    ) VALUES ('g1-bad-val', 'biz-null-seed-a', 'business.operating_hours', ?, 'JSON', NULL, ?)
                    """.trimIndent(),
                    arrayOf(validConfiguredJson, baseUtcMillis),
                    "G1 NULL actor with non-default JSON must be rejected even when G2 v1 exists"
                )
                assertTriggerBlocks(
                    """
                    INSERT INTO business_settings (
                        id, business_id, setting_key, setting_value, value_type, updated_by_user_id, updated_at
                    ) VALUES ('g1-bad-ts', 'biz-null-seed-a', 'business.operating_hours', ?, 'JSON', NULL, ?)
                    """.trimIndent(),
                    arrayOf(canonicalDefault, baseUtcMillis + 500L),
                    "G1 NULL actor with updated_at != v1.effective_from must be rejected"
                )

                // 5. Legitimate G1 NULL seed with exact matching contract succeeds
                sqlite.execSQL(
                    """
                    INSERT INTO business_settings (
                        id, business_id, setting_key, setting_value, value_type, updated_by_user_id, updated_at
                    ) VALUES ('g1-seed-a', 'biz-null-seed-a', 'business.operating_hours', ?, 'JSON', NULL, ?)
                    """.trimIndent(),
                    arrayOf(canonicalDefault, baseUtcMillis)
                )

                // 6. G2 v2 with NULL actor is REJECTED
                assertTriggerBlocks(
                    """
                    INSERT INTO business_setting_versions (
                        id, business_id, setting_key, version_number, setting_value_snapshot,
                        effective_from, changed_by_user_id, change_reason, created_at
                    ) VALUES ('g2-v2-null', 'biz-null-seed-a', 'business.operating_hours', 2, ?, ?, NULL, 'INITIAL_DEFAULT_SEED', ?)
                    """.trimIndent(),
                    arrayOf(canonicalDefault, baseUtcMillis + 1_000L, baseUtcMillis + 1_000L),
                    "G2 v2+ with NULL actor must always be rejected"
                )

                // 7. On biz-null-seed-b, if G2 v1 was inserted with an ACTIVE OWNER (not NULL), G1 INSERT with NULL actor is REJECTED
                sqlite.execSQL(
                    """
                    INSERT INTO business_setting_versions (
                        id, business_id, setting_key, version_number, setting_value_snapshot,
                        effective_from, changed_by_user_id, change_reason, created_at
                    ) VALUES ('g2-seed-b-owner', 'biz-null-seed-b', 'business.operating_hours', 1, ?, ?, 'usr-null-owner-b', 'INITIAL_DEFAULT_SEED', ?)
                    """.trimIndent(),
                    arrayOf(canonicalDefault, baseUtcMillis, baseUtcMillis)
                )
                assertTriggerBlocks(
                    """
                    INSERT INTO business_settings (
                        id, business_id, setting_key, setting_value, value_type, updated_by_user_id, updated_at
                    ) VALUES ('g1-null-mismatch-actor', 'biz-null-seed-b', 'business.operating_hours', ?, 'JSON', NULL, ?)
                    """.trimIndent(),
                    arrayOf(canonicalDefault, baseUtcMillis),
                    "G1 NULL actor must be rejected when G2 v1 actor is non-NULL"
                )
                assertEquals(0, sqlite.query("PRAGMA foreign_key_check").use { it.count })
            } finally {
                db.close()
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
