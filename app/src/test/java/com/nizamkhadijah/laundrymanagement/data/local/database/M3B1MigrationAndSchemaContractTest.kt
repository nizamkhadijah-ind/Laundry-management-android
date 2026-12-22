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
import com.nizamkhadijah.laundrymanagement.data.local.entity.LicenseCacheEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.PartnerCreditLotEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.PartnerCreditTransactionEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.PartnerCreditUsageAllocationEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.PartnerProgramRuleEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.PerfumePartnerProfileEntity
import com.nizamkhadijah.laundrymanagement.domain.partner.E13TestSigningFixture
import com.nizamkhadijah.laundrymanagement.domain.partner.E14E15TestSqlFixture
import com.nizamkhadijah.laundrymanagement.data.repository.RoomPartnerProgramRuleRepository
import com.nizamkhadijah.laundrymanagement.domain.license.Rfc8785JcsCanonicalizer
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerProgramRuleConfigValidator
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerRuleFailure
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerRuleResult
import com.nizamkhadijah.laundrymanagement.domain.partner.UntrustedPartnerProgramRuleDraft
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
class M3B1MigrationAndSchemaContractTest {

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

    private data class TenantSeed(
        val bizA: String = "biz-a-${UUID.randomUUID()}",
        val bizB: String = "biz-b-${UUID.randomUUID()}",
        val ownerA: String = "usr-a-${UUID.randomUUID()}",
        val ownerB: String = "usr-b-${UUID.randomUUID()}",
        val custA: String = "cust-a-${UUID.randomUUID()}",
        val custB: String = "cust-b-${UUID.randomUUID()}",
        val orderA1: String = "ord-a1-${UUID.randomUUID()}",
        val orderA2: String = "ord-a2-${UUID.randomUUID()}",
        val orderA3: String = "ord-a3-${UUID.randomUUID()}",
        val orderB1: String = "ord-b1-${UUID.randomUUID()}"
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

    private fun createV8DatabaseFromSchema(
        context: Context,
        dbName: String,
        seedBlock: (SupportSQLiteDatabase) -> Unit
    ) {
        val v8Node = readExportedSchemaJson(8)
        val entities = v8Node.getJSONArray("entities")
        val setupQueries = v8Node.getJSONArray("setupQueries")

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(8) {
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
                assertEquals(8, db.version)
                seedBlock(db)
            }
        } finally {
            helper.close()
        }
    }

    private fun seedTwoBusinessesWithOrders(db: SupportSQLiteDatabase): TenantSeed {
        val f = TenantSeed()
        val hash = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000)
            .hashPin("123456")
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

        fun insertOwner(id: String, bizId: String) {
            db.execSQL(
                """
                INSERT INTO users (
                    id, business_id, display_name, phone, pin_hash, pin_salt,
                    role, status, created_at, last_login_at, must_change_pin
                ) VALUES (?, ?, 'Owner', NULL, ?, ?, 'OWNER', 'ACTIVE', 1000, NULL, 0)
                """.trimIndent(),
                arrayOf(id, bizId, hash.pinHash, hash.pinSalt)
            )
        }

        fun insertCustomer(id: String, bizId: String, num: String) {
            db.execSQL(
                """
                INSERT INTO customers (
                    id, business_id, customer_number, name, normalized_name,
                    phone, normalized_phone, address, notes, status, credit_limit_amount, created_at, updated_at
                ) VALUES (?, ?, ?, 'Pelanggan', 'pelanggan', NULL, NULL, NULL, NULL, 'ACTIVE', 0, 1000, 1000)
                """.trimIndent(),
                arrayOf(id, bizId, num)
            )
        }

        fun insertOrder(id: String, bizId: String, custId: String, ownerId: String, number: String, idem: String) {
            db.execSQL(
                """
                INSERT INTO orders (
                    id, business_id, customer_id, order_number, idempotency_key, payload_hash,
                    order_status, payment_status, subtotal, discount_total, additional_fee_total, grand_total,
                    estimated_completion_at, actual_completed_at, handed_over_at, notes,
                    created_by_user_id, created_at, updated_at
                ) VALUES (?, ?, ?, ?, ?, ?, 'RECEIVED', 'UNPAID', 10000, 0, 0, 10000, NULL, NULL, NULL, NULL, ?, 1000, 1000)
                """.trimIndent(),
                arrayOf(id, bizId, custId, number, idem, payloadHex, ownerId)
            )
        }

        insertBiz(f.bizA, "Zamira Tenant A")
        insertBiz(f.bizB, "Zamira Tenant B")
        insertOwner(f.ownerA, f.bizA)
        insertOwner(f.ownerB, f.bizB)
        insertCustomer(f.custA, f.bizA, "PEL-A1")
        insertCustomer(f.custB, f.bizB, "PEL-B1")
        insertOrder(f.orderA1, f.bizA, f.custA, f.ownerA, "ORD-202612-000001", "idem-a1")
        insertOrder(f.orderA2, f.bizA, f.custA, f.ownerA, "ORD-202612-000002", "idem-a2")
        insertOrder(f.orderA3, f.bizA, f.custA, f.ownerA, "ORD-202612-000003", "idem-a3")
        insertOrder(f.orderB1, f.bizB, f.custB, f.ownerB, "ORD-202612-000001", "idem-b1")
        return f
    }

    @Test
    fun `M3-B1 migrate v8 to v9 preserves v8 and G3 data, creates 6 tables empty, matches 9json and fresh v9 parity`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val migratedDbName = isolatedDbName("m3b1_mig_v8_v9")
        val freshDbName = isolatedDbName("m3b1_fresh_v9")
        lateinit var seed: TenantSeed
        val seqId = "seq-v8-1"

        try {
            createV8DatabaseFromSchema(context, migratedDbName) { db8 ->
                seed = seedTwoBusinessesWithOrders(db8)
                db8.execSQL(
                    """
                    INSERT INTO document_number_sequences (
                        id, business_id, document_type, period_key, prefix, next_number, padding_length, reset_policy, updated_at
                    ) VALUES (?, ?, 'ORDER', '2026-12', NULL, 4, 6, 'MONTHLY', 1735689600000)
                    """.trimIndent(),
                    arrayOf(seqId, seed.bizA)
                )
            }

            // Opening v8 without MIGRATION_8_9 must fail cleanly rather than wiping data
            val withoutMigration = Room.databaseBuilder(context, HistoricalV9AppDatabase::class.java, migratedDbName).build()
            var missingMigrationFailed = false
            try {
                withoutMigration.businessDao().getPrimaryBusiness()
            } catch (_: IllegalStateException) {
                missingMigrationFailed = true
            } finally {
                withoutMigration.close()
            }
            assertTrue("Opening v8 without MIGRATION_8_9 must fail", missingMigrationFailed)

            // Open migrated DB WITHOUT constraintCallback to prove MIGRATION_8_9 itself installs partial indexes & triggers
            val migratedDb = Room.databaseBuilder(context, HistoricalV9AppDatabase::class.java, migratedDbName)
                .addMigrations(AppDatabase.MIGRATION_8_9)
                .allowMainThreadQueries()
                .build()
            val freshDb = Room.databaseBuilder(context, HistoricalV9AppDatabase::class.java, freshDbName)
                .addCallback(AppDatabase.constraintCallback)
                .allowMainThreadQueries()
                .build()

            try {
                val migratedSqlite = migratedDb.openHelper.writableDatabase
                val freshSqlite = freshDb.openHelper.writableDatabase
                migratedSqlite.setForeignKeyConstraintsEnabled(true)
                freshSqlite.setForeignKeyConstraintsEnabled(true)

                assertEquals(9, migratedSqlite.version)
                assertEquals(9, freshSqlite.version)

                // Existing v8 + G3 rows preserved byte-for-byte
                assertEquals("Zamira Tenant A", migratedDb.businessDao().getBusinessByIdSync(seed.bizA)!!.businessName)
                assertEquals(2, migratedDb.userDao().countAll())
                assertEquals(2, migratedDb.customerDao().countAll())
                assertEquals(4, migratedDb.orderReferenceDao().countAllOrders())
                val g3Seq = migratedDb.documentNumberSequenceDao().getByIdSync(seqId)!!
                assertEquals(4L, g3Seq.nextNumber)
                assertEquals("ORDER", g3Seq.documentType)
                assertEquals("2026-12", g3Seq.periodKey)

                // All 6 M3-B1 tables exist and start with 0 synthetic rows
                val m3Tables = listOf(
                    "license_cache",
                    "perfume_partner_profiles",
                    "partner_program_rules",
                    "partner_credit_lots",
                    "partner_credit_transactions",
                    "partner_credit_usage_allocations"
                )
                assertEquals(0, migratedDb.licenseCacheDao().countAll())
                assertEquals(0, migratedDb.perfumePartnerProfileDao().countAll())
                assertEquals(0, migratedDb.partnerProgramRuleDao().countAll())
                assertEquals(0, migratedDb.partnerCreditLotDao().countAll())
                assertEquals(0, migratedDb.partnerCreditTransactionDao().countAll())
                assertEquals(0, migratedDb.partnerCreditUsageAllocationDao().countAll())
                m3Tables.forEach { table ->
                    assertEquals(0, queryCount(freshSqlite, table))
                    assertEquals(0, queryCount(migratedSqlite, table))
                }

                val migratedTables = listDomainTables(migratedSqlite)
                val freshTables = listDomainTables(freshSqlite)
                assertEquals(27, migratedTables.size)
                assertEquals(freshTables, migratedTables)
                assertTrue(migratedTables.containsAll(m3Tables))

                // Out-of-scope tables must NOT exist
                listOf(
                    "order_discounts",
                    "order_payments",
                    "partner_credit_redemptions",
                    "business_settings",
                    "receipt_templates",
                    "customer_consents"
                ).forEach { forbidden ->
                    assertFalse("Forbidden out-of-scope table $forbidden must not exist", migratedTables.contains(forbidden))
                    assertFalse("Forbidden out-of-scope table $forbidden must not exist", freshTables.contains(forbidden))
                }

                // Exact identity hash parity with 9.json
                val expectedHash = readExportedSchemaJson(9).getString("identityHash")
                assertEquals(expectedHash, readIdentityHash(migratedSqlite))
                assertEquals(expectedHash, readIdentityHash(freshSqlite))

                // Exact table SQL, column, FK, and index parity for all 6 new tables
                m3Tables.forEach { table ->
                    assertEquals(
                        "CREATE TABLE SQL mismatch on `$table`",
                        normalizeTableSql(readTableCreateSql(freshSqlite, table)),
                        normalizeTableSql(readTableCreateSql(migratedSqlite, table))
                    )
                    assertEquals("Column mismatch on `$table`", readColumns(freshSqlite, table), readColumns(migratedSqlite, table))
                    assertEquals("FK mismatch on `$table`", readForeignKeys(freshSqlite, table), readForeignKeys(migratedSqlite, table))
                    assertEquals("Index mismatch on `$table`", readIndices(freshSqlite, table), readIndices(migratedSqlite, table))
                }

                // Partial indexes & triggers strictly verified and identical between fresh and migrated DBs
                AppDatabase.verifyManagedPartialIndexesStrict(migratedSqlite)
                AppDatabase.verifyManagedPartialIndexesStrict(freshSqlite)
                AppDatabase.verifyManagedTriggersStrict(migratedSqlite)
                AppDatabase.verifyManagedTriggersStrict(freshSqlite)

                val migratedPartial = readPartialIndices(migratedSqlite)
                val freshPartial = readPartialIndices(freshSqlite)
                assertEquals(7, migratedPartial.size)
                assertEquals(freshPartial, migratedPartial)
                assertTrue(migratedPartial.containsKey("ux_e11_partner_profiles_active_business"))
                assertTrue(migratedPartial.containsKey("ux_e14_credit_transactions_use_source_order"))

                val migratedTriggers = readTriggers(migratedSqlite)
                val freshTriggers = readTriggers(freshSqlite)
                assertEquals(69, migratedTriggers.size)
                assertEquals(freshTriggers, migratedTriggers)

                assertFalse(migratedSqlite.query("PRAGMA foreign_key_check").use { it.moveToNext() })
                assertEquals(listOf("ok"), readIntegrityCheck(migratedSqlite))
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
    fun `M3-B1 mid-migration failure during v8 to v9 rolls back all 6 tables, indexes, and triggers preserving v8 intact`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("m3b1_mig_rollback")
        lateinit var seed: TenantSeed

        try {
            createV8DatabaseFromSchema(context, dbName) { db8 ->
                seed = seedTwoBusinessesWithOrders(db8)
            }

            val failingMigration8To9 = object : Migration(8, 9) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    AppDatabase.MIGRATION_8_9.migrate(db)
                    // Trigger E11 constraint abort inside migration transaction
                    db.execSQL(
                        """
                        INSERT INTO perfume_partner_profiles (
                            id, business_id, partner_code, partner_status, joined_at, activated_at, terminated_at, created_at, updated_at
                        ) VALUES ('bad-prof', '${seed.bizA}', 'P-01', 'INVALID_STATUS', 1, NULL, NULL, 1, 1)
                        """.trimIndent()
                    )
                }
            }

            val db = Room.databaseBuilder(context, HistoricalV9AppDatabase::class.java, dbName)
                .addMigrations(failingMigration8To9)
                .build()
            var aborted = false
            try {
                db.openHelper.writableDatabase
            } catch (_: SQLiteConstraintException) {
                aborted = true
            } finally {
                db.close()
            }
            assertTrue("Mid-migration trigger abort must propagate", aborted)

            val ro = SQLiteDatabase.openDatabase(
                context.getDatabasePath(dbName).absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY
            )
            try {
                assertEquals(8, ro.version)
                ro.rawQuery(
                    """
                    SELECT COUNT(*) FROM sqlite_master
                    WHERE name IN (
                        'license_cache',
                        'perfume_partner_profiles',
                        'partner_program_rules',
                        'partner_credit_lots',
                        'partner_credit_transactions',
                        'partner_credit_usage_allocations'
                    )
                    OR name LIKE 'trg_h2_%'
                    OR name LIKE 'trg_e1%'
                    OR name LIKE 'ux_h2_%'
                    OR name LIKE 'ux_e1%'
                    OR name LIKE 'idx_e1%'
                    """.trimIndent(),
                    null
                ).use { c ->
                    assertTrue(c.moveToFirst())
                    assertEquals("All M3-B1 tables, indexes, and triggers must roll back atomically", 0, c.getInt(0))
                }
                ro.rawQuery("SELECT COUNT(*) FROM orders WHERE business_id = ?", arrayOf(seed.bizA)).use { c ->
                    assertTrue(c.moveToFirst())
                    assertEquals(3, c.getInt(0))
                }
            } finally {
                ro.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }

    @Test
    fun `M3-B1 drifted or missing partial indexes and triggers fail read-only open and auto-repair on writable open`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("m3b1_partial_idx_drift")

        try {
            val db1 = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
                .addCallback(AppDatabase.constraintCallback)
                .build()
            try {
                val sqlite = db1.openHelper.writableDatabase
                // Drop and recreate E11 partial unique index without WHERE predicate (simulate schema drift)
                sqlite.execSQL("DROP INDEX `ux_e11_partner_profiles_active_business`")
                sqlite.execSQL("CREATE UNIQUE INDEX `ux_e11_partner_profiles_active_business` ON `perfume_partner_profiles` (`business_id`)")
                sqlite.execSQL("DROP TRIGGER `trg_e14_credit_transactions_no_delete`")
            } finally {
                db1.close()
            }

            val roSqlite = SQLiteDatabase.openDatabase(
                context.getDatabasePath(dbName).absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY
            )
            try {
                val roSupport = java.lang.reflect.Proxy.newProxyInstance(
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
                            roSqlite.rawQuery(sql, bindArgs)
                        }
                        else -> throw UnsupportedOperationException("Unexpected method ${method.name}")
                    }
                } as SupportSQLiteDatabase

                var failedPartial = false
                try {
                    AppDatabase.constraintCallback.onOpen(roSupport)
                } catch (e: IllegalStateException) {
                    failedPartial = e.message.orEmpty().contains("ux_e11_partner_profiles_active_business")
                }
                assertTrue("Read-only verification must fail on drifted E11 partial unique index", failedPartial)
            } finally {
                roSqlite.close()
            }

            // Reopen writable -> repairs partial index WHERE predicate & restores missing trigger
            val db2 = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
                .addCallback(AppDatabase.constraintCallback)
                .build()
            try {
                val writable = db2.openHelper.writableDatabase
                AppDatabase.verifyManagedPartialIndexesStrict(writable)
                AppDatabase.verifyManagedTriggersStrict(writable)
                val partials = readPartialIndices(writable)
                assertTrue(partials.containsKey("ux_e11_partner_profiles_active_business"))
                assertTrue(partials.getValue("ux_e11_partner_profiles_active_business").second.contains("WHERE `partner_status` = 'ACTIVE'"))
            } finally {
                db2.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }

    @Test
    fun `M3-B1 enforces complete H2 and E11-E15 constraints, FKs, partial indexes, transitions, FEFO plan, and append-only on Fresh v9 and Migrated v8-to-v9`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val freshDbName = isolatedDbName("m3b1_matrix_fresh")
        val migratedDbName = isolatedDbName("m3b1_matrix_migrated")

        try {
            val freshDb = Room.databaseBuilder(context, HistoricalV9AppDatabase::class.java, freshDbName)
                .addCallback(AppDatabase.constraintCallback)
                .allowMainThreadQueries()
                .build()
            lateinit var freshSeed: TenantSeed
            val freshSqlite = freshDb.openHelper.writableDatabase
            freshSqlite.setForeignKeyConstraintsEnabled(true)
            freshSeed = seedTwoBusinessesWithOrders(freshSqlite)

            createV8DatabaseFromSchema(context, migratedDbName) { db8 ->
                seedTwoBusinessesWithOrders(db8)
            }
            val migratedDb = Room.databaseBuilder(context, HistoricalV9AppDatabase::class.java, migratedDbName)
                .addMigrations(AppDatabase.MIGRATION_8_9)
                .allowMainThreadQueries()
                .build()
            val migratedSqlite = migratedDb.openHelper.writableDatabase
            migratedSqlite.setForeignKeyConstraintsEnabled(true)

            try {
                // Re-read TenantSeed IDs from migrated DB
                val migratedBizA = migratedSqlite.query("SELECT id FROM businesses WHERE business_name = 'Zamira Tenant A'").use { c ->
                    assertTrue(c.moveToFirst()); c.getString(0)
                }
                val migratedBizB = migratedSqlite.query("SELECT id FROM businesses WHERE business_name = 'Zamira Tenant B'").use { c ->
                    assertTrue(c.moveToFirst()); c.getString(0)
                }
                val migratedOrdersA = mutableListOf<String>()
                migratedSqlite.query("SELECT id FROM orders WHERE business_id = ? ORDER BY order_number ASC", arrayOf(migratedBizA)).use { c ->
                    while (c.moveToNext()) migratedOrdersA.add(c.getString(0))
                }
                val migratedOrderB = migratedSqlite.query("SELECT id FROM orders WHERE business_id = ? LIMIT 1", arrayOf(migratedBizB)).use { c ->
                    assertTrue(c.moveToFirst()); c.getString(0)
                }
                val migratedSeed = TenantSeed(
                    bizA = migratedBizA,
                    bizB = migratedBizB,
                    orderA1 = migratedOrdersA[0],
                    orderA2 = migratedOrdersA[1],
                    orderA3 = migratedOrdersA[2],
                    orderB1 = migratedOrderB
                )

                listOf(
                    Triple(freshDb, freshSqlite, freshSeed),
                    Triple(migratedDb, migratedSqlite, migratedSeed)
                ).forEach { (roomDb, db, f) ->
                    assertH2Matrix(roomDb, db, f)
                    assertE11Matrix(roomDb, db, f)
                    assertE12Matrix(roomDb, db, f)
                    assertE13E14E15Matrix(roomDb, db, f)
                    assertFalse(db.query("PRAGMA foreign_key_check").use { it.moveToNext() })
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

    private suspend fun assertH2Matrix(roomDb: AppDatabase, db: SupportSQLiteDatabase, f: TenantSeed) {
        val licDao = roomDb.licenseCacheDao()
        val keyPairGen = java.security.KeyPairGenerator.getInstance("EC").apply {
            initialize(java.security.spec.ECGenParameterSpec("secp256r1"))
        }
        val keyPair = keyPairGen.generateKeyPair()
        val keyId = "test-key-m3b1"
        val jcs = com.nizamkhadijah.laundrymanagement.domain.license.Rfc8785JcsCanonicalizer()
        val parser = com.nizamkhadijah.laundrymanagement.domain.license.StrictJsonH2ClaimsParser(jcs)
        val registry = com.nizamkhadijah.laundrymanagement.domain.license.AppPinnedPublicKeyRegistry(
            listOf(
                com.nizamkhadijah.laundrymanagement.domain.license.P256PublicKeyValidator.validatePublicKey(
                    keyId,
                    keyPair.public
                )
            )
        )
        var clockNow = 1_100L
        val service = com.nizamkhadijah.laundrymanagement.domain.license.DefaultH2LicenseVerificationService(
            strictClaimsParser = parser,
            jcsCanonicalizer = jcs,
            signatureVerifier = com.nizamkhadijah.laundrymanagement.domain.license.EcdsaP256Sha256SignatureVerifier(registry),
            claimsValidator = com.nizamkhadijah.laundrymanagement.domain.license.DefaultH2ClaimsValidator(parser),
            offlineValidityEvaluator = com.nizamkhadijah.laundrymanagement.domain.license.DefaultH2OfflineValidityEvaluator(),
            persistenceBoundary = com.nizamkhadijah.laundrymanagement.data.repository.RoomH2LicensePersistenceBoundary(
                database = roomDb,
                jcsCanonicalizer = jcs,
                databaseOperationCoordinator = com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator(isMainThread = { false })
            ),
            clock = com.nizamkhadijah.laundrymanagement.domain.license.H2Clock { clockNow }
        )

        fun signClaims(claimsJson: String): String {
            val canonical = (jcs.canonicalize(claimsJson) as com.nizamkhadijah.laundrymanagement.domain.license.H2VerificationResult.Verified).value
            val sig = java.security.Signature.getInstance("SHA256withECDSA").apply {
                initSign(keyPair.private)
                update(canonical)
            }.sign()
            return java.util.Base64.getEncoder().encodeToString(sig)
        }

        val licId1 = UUID.randomUUID().toString()
        val claimsV1 = """{"schema_version":1,"business_id":"${f.bizA}","central_license_id":"cl-a-1","license_status":"ACTIVE","package_code":"PRO","license_version":1,"issued_at":1000,"valid_until":5000,"last_validated_at":1100,"feature_entitlements_snapshot":{"schema_version":1,"order_create":{"enabled":true,"mode":"UNLIMITED"}}}"""
        val v1Result = service.verifyAndPersist(
            com.nizamkhadijah.laundrymanagement.domain.license.H2LicenseWriteRequest(
                businessId = f.bizA,
                centralLicenseId = "cl-a-1",
                rawClaimsJson = claimsV1,
                signaturePayload = signClaims(claimsV1),
                signatureAlgorithm = "ECDSA_P256_SHA256",
                signingKeyId = keyId,
                rowIdForInsert = licId1
            )
        )
        assertTrue(v1Result is com.nizamkhadijah.laundrymanagement.domain.license.H2VerificationResult.Verified)
        assertNotNull(licDao.getByCentralLicenseIdSync(f.bizA, "cl-a-1"))
        assertTrue(
            service.getVerifiedEntitlement(f.bizA, "cl-a-1")
                is com.nizamkhadijah.laundrymanagement.domain.license.H2VerificationResult.Verified
        )

        // Positive monotonic update via verification service
        clockNow = 2_000L
        val claimsV2 = """{"schema_version":1,"business_id":"${f.bizA}","central_license_id":"cl-a-1","license_status":"ACTIVE","package_code":"PRO","license_version":2,"issued_at":1000,"valid_until":5000,"last_validated_at":2000,"feature_entitlements_snapshot":{"schema_version":1,"order_create":{"enabled":true,"mode":"PARTNER_CREDIT"}}}"""
        val v2Result = service.verifyAndPersist(
            com.nizamkhadijah.laundrymanagement.domain.license.H2LicenseWriteRequest(
                businessId = f.bizA,
                centralLicenseId = "cl-a-1",
                rawClaimsJson = claimsV2,
                signaturePayload = signClaims(claimsV2),
                signatureAlgorithm = "ECDSA_P256_SHA256",
                signingKeyId = keyId
            )
        )
        assertTrue(v2Result is com.nizamkhadijah.laundrymanagement.domain.license.H2VerificationResult.Verified)
        assertEquals(2L, licDao.getByIdSync(licId1)!!.licenseVersion)

        // Same central_license_id allowed in different business; duplicate in same business rejected by SQLite unique index
        clockNow = 1_100L
        val claimsBizB = """{"schema_version":1,"business_id":"${f.bizB}","central_license_id":"cl-a-1","license_status":"ACTIVE","package_code":"PRO","license_version":1,"issued_at":1000,"valid_until":5000,"last_validated_at":1100,"feature_entitlements_snapshot":{"schema_version":1,"order_create":{"enabled":true,"mode":"UNLIMITED"}}}"""
        val bizBResult = service.verifyAndPersist(
            com.nizamkhadijah.laundrymanagement.domain.license.H2LicenseWriteRequest(
                businessId = f.bizB,
                centralLicenseId = "cl-a-1",
                rawClaimsJson = claimsBizB,
                signaturePayload = signClaims(claimsBizB),
                signatureAlgorithm = "ECDSA_P256_SHA256",
                signingKeyId = keyId
            )
        )
        assertTrue(bizBResult is com.nizamkhadijah.laundrymanagement.domain.license.H2VerificationResult.Verified)

        fun insertRawSql(
            id: String = UUID.randomUUID().toString(),
            businessId: String = f.bizA,
            centralLicenseId: String = "cl-a-1",
            licenseStatus: String = "ACTIVE",
            packageCode: String? = "PRO",
            snapshot: String = """{"order_create":{"enabled":true,"mode":"UNLIMITED"}}""",
            licenseVersion: Long = 1L,
            issuedAt: Long = 1_000L,
            validUntil: Long? = 5_000L,
            lastValidatedAt: Long = 1_100L,
            signaturePayload: String = "sig-payload-base64",
            signatureAlgorithm: String = "ECDSA_P256_SHA256",
            signingKeyId: String = keyId
        ) {
            db.execSQL(
                """
                INSERT INTO license_cache (
                    id, business_id, central_license_id, license_status, package_code,
                    feature_entitlements_snapshot, license_version, issued_at, valid_until,
                    last_validated_at, signature_payload, signature_algorithm, signing_key_id,
                    created_at, updated_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 1000, 1100)
                """.trimIndent(),
                arrayOf<Any?>(
                    id,
                    businessId,
                    centralLicenseId,
                    licenseStatus,
                    packageCode,
                    snapshot,
                    licenseVersion,
                    issuedAt,
                    validUntil,
                    lastValidatedAt,
                    signaturePayload,
                    signatureAlgorithm,
                    signingKeyId
                )
            )
        }

        assertConstraintRejected("H2 duplicate central_license_id in same business") {
            insertRawSql(centralLicenseId = "cl-a-1")
        }

        // Reject invalid status, version <= 0, version rollback, bad algorithm, invalid timestamps, blank fields, bad JSON at SQLite trigger level
        assertConstraintRejected("H2 invalid license_status") {
            insertRawSql(centralLicenseId = "cl-bad-1", licenseStatus = "TRIAL")
        }
        assertConstraintRejected("H2 version <= 0") {
            insertRawSql(centralLicenseId = "cl-bad-2", licenseVersion = 0L)
        }
        assertConstraintRejected("H2 version rollback 2 -> 1") {
            db.execSQL("UPDATE license_cache SET license_version = 1, updated_at = 7000 WHERE id = ?", arrayOf(licId1))
        }
        assertConstraintRejected("H2 wrong signature_algorithm") {
            insertRawSql(centralLicenseId = "cl-bad-3", signatureAlgorithm = "HS256")
        }
        assertConstraintRejected("H2 valid_until <= issued_at") {
            insertRawSql(centralLicenseId = "cl-bad-4", validUntil = 1_000L)
        }
        assertConstraintRejected("H2 blank signing_key_id") {
            insertRawSql(centralLicenseId = "cl-bad-5", signingKeyId = "  ")
        }
        assertConstraintRejected("H2 non-object JSON snapshot") {
            insertRawSql(centralLicenseId = "cl-bad-6", snapshot = "[]")
        }
        assertConstraintRejected("H2 immutable central_license_id") {
            db.execSQL("UPDATE license_cache SET central_license_id = 'cl-other' WHERE id = ?", arrayOf(licId1))
        }
        assertConstraintRejected("H2 ON DELETE RESTRICT businesses") {
            db.execSQL("DELETE FROM businesses WHERE id = ?", arrayOf(f.bizA))
        }
    }

    private suspend fun assertE11Matrix(roomDb: AppDatabase, db: SupportSQLiteDatabase, f: TenantSeed) {
        val dao = roomDb.perfumePartnerProfileDao()

        // First profile: PENDING -> TERMINATED (valid per DEC-141)
        val termId = UUID.randomUUID().toString()
        val pending1 = PerfumePartnerProfileEntity(
            id = termId,
            businessId = f.bizA,
            partnerCode = "MITRA-A0",
            partnerStatus = "PENDING",
            joinedAt = 100L,
            activatedAt = null,
            terminatedAt = null,
            createdAt = 100L,
            updatedAt = 100L
        )
        E11E12TestSqlFixture.insertProfileSql(db, pending1)
        assertEquals(1, E11E12TestSqlFixture.updateProfileSql(db, pending1.copy(partnerStatus = "TERMINATED", terminatedAt = 200L, updatedAt = 200L)))

        // TERMINATED cannot transition to ACTIVE or SUSPENDED
        assertConstraintRejected("E11 TERMINATED -> ACTIVE forbidden") {
            db.execSQL(
                "UPDATE perfume_partner_profiles SET partner_status = 'ACTIVE', activated_at = 300, terminated_at = NULL WHERE id = ?",
                arrayOf(termId)
            )
        }

        // Second profile for bizA: PENDING -> ACTIVE -> SUSPENDED -> ACTIVE
        val activeIdA = UUID.randomUUID().toString()
        val p2 = PerfumePartnerProfileEntity(
            id = activeIdA,
            businessId = f.bizA,
            partnerCode = "MITRA-A1",
            partnerStatus = "PENDING",
            joinedAt = 300L,
            activatedAt = null,
            terminatedAt = null,
            createdAt = 300L,
            updatedAt = 300L
        )
        E11E12TestSqlFixture.insertProfileSql(db, p2)

        // PENDING -> SUSPENDED forbidden by DEC-141
        assertConstraintRejected("E11 PENDING -> SUSPENDED forbidden") {
            E11E12TestSqlFixture.updateProfileSql(db, p2.copy(partnerStatus = "SUSPENDED", activatedAt = 350L, updatedAt = 350L))
        }

        assertEquals(1, E11E12TestSqlFixture.updateProfileSql(db, p2.copy(partnerStatus = "ACTIVE", activatedAt = 400L, updatedAt = 400L)))
        assertNotNull(dao.getActiveByBusinessSync(f.bizA))

        // Second ACTIVE profile in same business blocked by partial unique index ux_e11_partner_profiles_active_business
        assertConstraintRejected("E11 second ACTIVE profile for same business rejected") {
            E11E12TestSqlFixture.insertProfileSql(
                db,
                PerfumePartnerProfileEntity(
                    id = UUID.randomUUID().toString(),
                    businessId = f.bizA,
                    partnerCode = "MITRA-A2",
                    partnerStatus = "ACTIVE",
                    joinedAt = 450L,
                    activatedAt = 450L,
                    terminatedAt = null,
                    createdAt = 450L,
                    updatedAt = 450L
                )
            )
        }

        // Tenant B CAN have its own ACTIVE profile (same partner_code also allowed across tenants)
        E11E12TestSqlFixture.insertProfileSql(
            db,
            PerfumePartnerProfileEntity(
                id = UUID.randomUUID().toString(),
                businessId = f.bizB,
                partnerCode = "MITRA-A1",
                partnerStatus = "ACTIVE",
                joinedAt = 450L,
                activatedAt = 450L,
                terminatedAt = null,
                createdAt = 450L,
                updatedAt = 450L
            )
        )

        // Duplicate partner_code in same business rejected; immutable partner_code rejected; ACTIVE->PENDING rejected
        assertConstraintRejected("E11 duplicate partner_code in same business") {
            E11E12TestSqlFixture.insertProfileSql(db, pending1.copy(id = UUID.randomUUID().toString(), partnerCode = "MITRA-A1"))
        }
        assertConstraintRejected("E11 immutable partner_code") {
            db.execSQL("UPDATE perfume_partner_profiles SET partner_code = 'MUTATED' WHERE id = ?", arrayOf(activeIdA))
        }
        assertConstraintRejected("E11 ACTIVE -> PENDING forbidden") {
            db.execSQL("UPDATE perfume_partner_profiles SET partner_status = 'PENDING', activated_at = NULL WHERE id = ?", arrayOf(activeIdA))
        }
        assertConstraintRejected("E11 ACTIVE without activated_at") {
            E11E12TestSqlFixture.insertProfileSql(db, pending1.copy(id = UUID.randomUUID().toString(), partnerCode = "MITRA-BAD1", partnerStatus = "ACTIVE", activatedAt = null))
        }

        // Valid cycle ACTIVE -> SUSPENDED -> ACTIVE leaves bizA with ACTIVE profile
        assertEquals(1, E11E12TestSqlFixture.updateProfileSql(db, p2.copy(partnerStatus = "SUSPENDED", activatedAt = 400L, updatedAt = 500L)))
        assertConstraintRejected("E11 SUSPENDED -> PENDING forbidden") {
            db.execSQL("UPDATE perfume_partner_profiles SET partner_status = 'PENDING', activated_at = NULL WHERE id = ?", arrayOf(activeIdA))
        }
        assertEquals(1, E11E12TestSqlFixture.updateProfileSql(db, p2.copy(partnerStatus = "ACTIVE", activatedAt = 400L, updatedAt = 600L)))
    }

    private suspend fun assertE12Matrix(roomDb: AppDatabase, db: SupportSQLiteDatabase, f: TenantSeed) {
        val dao = roomDb.partnerProgramRuleDao()
        val r1Id = UUID.randomUUID().toString()
        val r1 = PartnerProgramRuleEntity(
            id = r1Id,
            businessId = f.bizA,
            centralRuleId = "rule-credit",
            ruleVersion = 1L,
            ruleType = "CREDIT",
            ruleConfig = """{"credits_per_order":1}""",
            effectiveFrom = 1_000L,
            effectiveUntil = 2_000L,
            syncedAt = 1_000L,
            createdAt = 1_000L
        )
        E11E12TestSqlFixture.insertRuleSql(db, r1)

        // Adjacent interval [2000, 3000) for same central_rule_id succeeds; different rule_type overlapping [1500, 2500) succeeds
        val r2Id = UUID.randomUUID().toString()
        E11E12TestSqlFixture.insertRuleSql(
            db,
            r1.copy(
                id = r2Id,
                ruleVersion = 2L,
                effectiveFrom = 2_000L,
                effectiveUntil = 3_000L
            )
        )
        E11E12TestSqlFixture.insertRuleSql(
            db,
            r1.copy(
                id = UUID.randomUUID().toString(),
                centralRuleId = "rule-point",
                ruleVersion = 1L,
                ruleType = "POINT",
                effectiveFrom = 1_500L,
                effectiveUntil = 2_500L
            )
        )
        assertEquals(listOf(r1Id), dao.listEffectiveRulesAtSync(f.bizA, "CREDIT", 1_500L).map { it.id })

        // Overlapping interval for same central_rule_id rejected, version rollback rejected, version <= 0 rejected, effective_until <= effective_from rejected
        assertConstraintRejected("E12 overlapping interval for same central_rule_id") {
            E11E12TestSqlFixture.insertRuleSql(
                db,
                r1.copy(
                    id = UUID.randomUUID().toString(),
                    ruleVersion = 3L,
                    effectiveFrom = 2_500L,
                    effectiveUntil = 4_000L
                )
            )
        }
        assertConstraintRejected("E12 rule_version rollback") {
            E11E12TestSqlFixture.insertRuleSql(
                db,
                r1.copy(
                    id = UUID.randomUUID().toString(),
                    ruleVersion = 2L,
                    effectiveFrom = 3_000L,
                    effectiveUntil = 4_000L
                )
            )
        }
        assertConstraintRejected("E12 rule_version <= 0") {
            E11E12TestSqlFixture.insertRuleSql(
                db,
                r1.copy(
                    id = UUID.randomUUID().toString(),
                    centralRuleId = "rule-zero",
                    ruleVersion = 0L,
                    effectiveFrom = 5_000L,
                    effectiveUntil = null
                )
            )
        }
        assertConstraintRejected("E12 effective_until <= effective_from") {
            E11E12TestSqlFixture.insertRuleSql(
                db,
                r1.copy(
                    id = UUID.randomUUID().toString(),
                    centralRuleId = "rule-bad-int",
                    ruleVersion = 1L,
                    effectiveFrom = 5_000L,
                    effectiveUntil = 5_000L
                )
            )
        }
        assertConstraintRejected("E12 invalid rule_type") {
            E11E12TestSqlFixture.insertRuleSql(
                db,
                r1.copy(
                    id = UUID.randomUUID().toString(),
                    centralRuleId = "rule-bad-type",
                    ruleVersion = 1L,
                    ruleType = "DISCOUNT",
                    effectiveFrom = 5_000L,
                    effectiveUntil = null
                )
            )
        }
        assertValidationRejected("E12 non-JSON rule_config via application validator") {
            PartnerProgramRuleConfigValidator.requireValidRuleConfigObject("plain")
        }
        assertValidationRejected("E12 malformed JSON wrapped in braces via application validator") {
            PartnerProgramRuleConfigValidator.requireValidRuleConfigObject("{not_json}")
        }
        assertConstraintRejected("E12 SQLite trigger rejects non-object rule_config") {
            db.execSQL(
                """
                INSERT INTO partner_program_rules (
                    id, business_id, central_rule_id, rule_version, rule_type,
                    rule_config, effective_from, effective_until, synced_at, created_at
                ) VALUES (?, ?, 'rule-bad-sql-trigger', 1, 'CREDIT', 'plain', 5000, NULL, NULL, 1000)
                """.trimIndent(),
                arrayOf<Any>(UUID.randomUUID().toString(), f.bizA)
            )
        }
        assertConstraintRejected("E12 immutable rule_config") {
            db.execSQL("UPDATE partner_program_rules SET rule_config = '{}' WHERE id = ?", arrayOf(r1Id))
        }
    }

    @Test
    fun `FIX-M3-B1-02 E12 enforces central_rule_id interval overlap, SQLite JSON object validation, ambiguity preservation, and fresh-migrated parity`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val freshDbName = isolatedDbName("m3b1_e12_fresh")
        val migratedDbName = isolatedDbName("m3b1_e12_mig")

        try {
            val freshDb = Room.databaseBuilder(context, HistoricalV9AppDatabase::class.java, freshDbName)
                .addCallback(AppDatabase.constraintCallback)
                .allowMainThreadQueries()
                .build()
            val freshSqlite = freshDb.openHelper.writableDatabase
            freshSqlite.setForeignKeyConstraintsEnabled(true)
            val freshSeed = seedTwoBusinessesWithOrders(freshSqlite)

            createV8DatabaseFromSchema(context, migratedDbName) { db8 ->
                seedTwoBusinessesWithOrders(db8)
            }
            val migratedDb = Room.databaseBuilder(context, HistoricalV9AppDatabase::class.java, migratedDbName)
                .addMigrations(AppDatabase.MIGRATION_8_9)
                .allowMainThreadQueries()
                .build()
            val migratedSqlite = migratedDb.openHelper.writableDatabase
            migratedSqlite.setForeignKeyConstraintsEnabled(true)

            try {
                // Trigger parity specifically for E12 triggers on fresh vs migrated DB, and verify zero SQLite JSON1 calls
                val freshTriggers = readTriggers(freshSqlite).filterKeys { it.startsWith("trg_e12_") }
                val migratedTriggers = readTriggers(migratedSqlite).filterKeys { it.startsWith("trg_e12_") }
                assertEquals(
                    setOf("trg_e12_program_rules_validate_insert", "trg_e12_program_rules_validate_update"),
                    freshTriggers.keys
                )
                assertEquals(freshTriggers, migratedTriggers)
                freshTriggers.values.forEach { (_, triggerSql) ->
                    val lower = triggerSql.lowercase()
                    assertFalse("E12 trigger must not depend on json_valid: $triggerSql", lower.contains("json_valid"))
                    assertFalse("E12 trigger must not depend on json_type: $triggerSql", lower.contains("json_type"))
                    assertFalse("E12 trigger must not depend on JSON1 functions: $triggerSql", lower.contains("json_"))
                }

                val migratedBizA = migratedSqlite.query("SELECT id FROM businesses WHERE business_name = 'Zamira Tenant A'").use { c ->
                    assertTrue(c.moveToFirst()); c.getString(0)
                }
                val migratedBizB = migratedSqlite.query("SELECT id FROM businesses WHERE business_name = 'Zamira Tenant B'").use { c ->
                    assertTrue(c.moveToFirst()); c.getString(0)
                }

                listOf(
                    Triple(freshDb, freshSqlite, freshSeed.bizA to freshSeed.bizB),
                    Triple(migratedDb, migratedSqlite, migratedBizA to migratedBizB)
                ).forEach { (roomDb, db, tenants) ->
                    val (bizA, bizB) = tenants
                    val dao = roomDb.partnerProgramRuleDao()

                    // Verify 0 candidates initially (fail-closed signal)
                    assertTrue(dao.listEffectiveRulesAtSync(bizA, "CREDIT", 1_500L).isEmpty())

                    // A. Positive version & adjacent interval [1000, 2000) then [2000, 3000) for centralRuleA
                    val v1Id = "e12-a-v1-${UUID.randomUUID()}"
                    val v2Id = "e12-a-v2-${UUID.randomUUID()}"
                    val v1 = PartnerProgramRuleEntity(
                        id = v1Id,
                        businessId = bizA,
                        centralRuleId = "central-credit-a",
                        ruleVersion = 1L,
                        ruleType = "CREDIT",
                        ruleConfig = """ { "schema_version": 1 } """,
                        effectiveFrom = 1_000L,
                        effectiveUntil = 2_000L,
                        syncedAt = 1_000L,
                        createdAt = 1_000L
                    )
                    E11E12TestSqlFixture.insertRuleSql(db, v1)
                    val v2 = v1.copy(
                        id = v2Id,
                        ruleVersion = 2L,
                        effectiveFrom = 2_000L,
                        effectiveUntil = 3_000L,
                        syncedAt = 2_000L,
                        createdAt = 2_000L
                    )
                    E11E12TestSqlFixture.insertRuleSql(db, v2)

                    // Zero, negative, and lower version rejected
                    assertConstraintRejected("E12 zero rule_version") {
                        E11E12TestSqlFixture.insertRuleSql(db, v1.copy(id = UUID.randomUUID().toString(), centralRuleId = "central-zero", ruleVersion = 0L, effectiveFrom = 10_000L, effectiveUntil = null))
                    }
                    assertConstraintRejected("E12 negative rule_version") {
                        E11E12TestSqlFixture.insertRuleSql(db, v1.copy(id = UUID.randomUUID().toString(), centralRuleId = "central-neg", ruleVersion = -1L, effectiveFrom = 10_000L, effectiveUntil = null))
                    }
                    assertConstraintRejected("E12 lower version 1 after 2") {
                        E11E12TestSqlFixture.insertRuleSql(db, v1.copy(id = UUID.randomUUID().toString(), ruleVersion = 1L, effectiveFrom = 3_000L, effectiveUntil = 4_000L))
                    }

                    // Overlap for same central_rule_id rejected (both bounded and open-ended)
                    assertConstraintRejected("E12 overlap same central_rule_id [2500, 4000)") {
                        E11E12TestSqlFixture.insertRuleSql(db, v1.copy(id = UUID.randomUUID().toString(), ruleVersion = 3L, effectiveFrom = 2_500L, effectiveUntil = 4_000L))
                    }
                    assertConstraintRejected("E12 overlap same central_rule_id [2500, NULL)") {
                        E11E12TestSqlFixture.insertRuleSql(db, v1.copy(id = UUID.randomUUID().toString(), ruleVersion = 3L, effectiveFrom = 2_500L, effectiveUntil = null))
                    }

                    // Update effective_until checks: extending v1 into v2 [2000, 3000) or to NULL rejected; setting <= effective_from rejected; valid shortening accepted
                    assertConstraintRejected("E12 update effective_until causing overlap on same central_rule_id") {
                        E11E12TestSqlFixture.updateRuleEffectiveUntilSql(db, bizA, v1Id, 2_500L, 2_500L)
                    }
                    assertConstraintRejected("E12 update effective_until to NULL causing overlap on same central_rule_id") {
                        E11E12TestSqlFixture.updateRuleEffectiveUntilSql(db, bizA, v1Id, null, 2_500L)
                    }
                    assertConstraintRejected("E12 update effective_until <= effective_from") {
                        E11E12TestSqlFixture.updateRuleEffectiveUntilSql(db, bizA, v1Id, 1_000L, 2_500L)
                    }
                    assertEquals(1, E11E12TestSqlFixture.updateRuleEffectiveUntilSql(db, bizA, v1Id, 1_800L, 2_600L))
                    assertEquals(1_800L, dao.getByIdSync(v1Id)!!.effectiveUntil)
                    // Gap [1800, 2000) now yields 0 candidates at t=1800 (half-open interval)
                    assertTrue(dao.listEffectiveRulesAtSync(bizA, "CREDIT", 1_800L).isEmpty())
                    // Re-closing back to [1000, 2000) succeeds (adjacent to v2)
                    assertEquals(1, E11E12TestSqlFixture.updateRuleEffectiveUntilSql(db, bizA, v1Id, 2_000L, 2_700L))

                    // B. Strict application-layer JSON object validation via repository & validator (before DB write) + legacy-SQLite trigger structural checks
                    val repo = RoomPartnerProgramRuleRepository(roomDb, Rfc8785JcsCanonicalizer())
                    val countBeforeBadJson = dao.countByBusinessSync(bizA)
                    listOf(
                        "empty" to "",
                        "whitespace" to "   ",
                        "malformed braces" to "{bad:json}",
                        "not json" to "{not_json}",
                        "trailing comma" to """{"a":1,}""",
                        "single quotes" to "{'a':1}",
                        "trailing garbage" to """{"a":1} extra""",
                        "array empty" to "[]",
                        "array values" to """[1, 2, "x"]""",
                        "scalar string" to "\"hello\"",
                        "scalar number" to "123",
                        "scalar boolean" to "true",
                        "scalar false" to "false",
                        "scalar null" to "null"
                    ).forEach { (label, badJson) ->
                        assertValidationRejected("E12 validator rejects invalid JSON [$label]") {
                            PartnerProgramRuleConfigValidator.requireValidRuleConfigObject(badJson)
                        }
                        val repoRes = repo.stageUnverifiedRule(
                            UntrustedPartnerProgramRuleDraft(
                                businessId = bizA,
                                centralRuleId = "central-json-$label",
                                ruleVersion = 1L,
                                ruleType = "CREDIT",
                                ruleConfig = badJson,
                                effectiveFrom = 10_000L,
                                effectiveUntil = null
                            )
                        )
                        assertTrue(
                            "Repository must reject invalid JSON [$label]",
                            repoRes is PartnerRuleResult.Rejected && repoRes.failure is PartnerRuleFailure.InvalidRuleConfigJson
                        )
                    }
                    assertEquals(countBeforeBadJson, dao.countByBusinessSync(bizA))

                    listOf(
                        "empty" to "",
                        "whitespace" to "   ",
                        "whitespace tabs/newlines" to " \n\t\r ",
                        "single brace" to "{",
                        "unclosed" to "{bad",
                        "array empty" to "[]",
                        "array values" to """[1, 2, "x"]""",
                        "scalar string" to "\"hello\"",
                        "scalar number" to "123",
                        "scalar boolean" to "true",
                        "scalar null" to "null"
                    ).forEach { (label, badShape) ->
                        assertConstraintRejected("E12 SQLite trigger rejects non-object shape [$label]") {
                            db.execSQL(
                                """
                                INSERT INTO partner_program_rules (
                                    id, business_id, central_rule_id, rule_version, rule_type,
                                    rule_config, effective_from, effective_until, synced_at, created_at
                                ) VALUES (?, ?, ?, 1, 'CREDIT', ?, 10000, NULL, NULL, 10000)
                                """.trimIndent(),
                                arrayOf<Any>(UUID.randomUUID().toString(), bizA, "sql-shape-$label", badShape)
                            )
                        }
                    }

                    // C. Different central_rule_id overlapping on same rule_type='CREDIT' is allowed in DB and surfaces ambiguity (no silent LIMIT 1 selection)
                    val otherCentralId = "e12-b-v1-${UUID.randomUUID()}"
                    E11E12TestSqlFixture.insertRuleSql(
                        db,
                        v1.copy(
                            id = otherCentralId,
                            centralRuleId = "central-credit-b",
                            ruleVersion = 5L,
                            ruleType = "CREDIT",
                            effectiveFrom = 2_200L,
                            effectiveUntil = 2_800L
                        )
                    )
                    // Different business does not pollute bizA
                    E11E12TestSqlFixture.insertRuleSql(
                        db,
                        v1.copy(
                            id = UUID.randomUUID().toString(),
                            businessId = bizB,
                            centralRuleId = "central-credit-a",
                            ruleVersion = 1L,
                            effectiveFrom = 1_000L,
                            effectiveUntil = null
                        )
                    )

                    // t=500 and half-open end t=3000 -> 0 candidates
                    assertEquals(0, dao.listEffectiveRulesAtSync(bizA, "CREDIT", 500L).size)
                    assertEquals(0, dao.listEffectiveRulesAtSync(bizA, "CREDIT", 3_000L).size)

                    // t=2000 (start of v2, before central-credit-b) -> exactly 1 candidate
                    val singleCandidates = dao.listEffectiveRulesAtSync(bizA, "CREDIT", 2_000L)
                    assertEquals(1, singleCandidates.size)
                    assertEquals(v2Id, singleCandidates.single().id)

                    // t=2200 -> 2 effective CREDIT candidates returned without silently picking one by version/recency
                    val ambiguousCandidates = dao.listEffectiveRulesAtSync(bizA, "CREDIT", 2_200L)
                    assertEquals(2, ambiguousCandidates.size)
                    assertEquals(setOf(v2Id, otherCentralId), ambiguousCandidates.map { it.id }.toSet())

                    // Verify index idx_e12_program_rules_lookup is used
                    val rulePlan = buildList {
                        db.query(
                            "EXPLAIN QUERY PLAN SELECT * FROM partner_program_rules WHERE business_id = ? AND rule_type = 'CREDIT' AND effective_from <= ? AND (effective_until IS NULL OR effective_until > ?) ORDER BY id ASC",
                            arrayOf<Any>(bizA, 2_200L, 2_200L)
                        ).use { c ->
                            val detailIdx = c.getColumnIndexOrThrow("detail")
                            while (c.moveToNext()) add(c.getString(detailIdx))
                        }
                    }.joinToString(" | ")
                    assertTrue("E12 lookup query must use idx_e12_program_rules_lookup: $rulePlan", rulePlan.contains("idx_e12_program_rules_lookup"))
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

    private suspend fun assertE13E14E15Matrix(roomDb: AppDatabase, db: SupportSQLiteDatabase, f: TenantSeed) {
        val profileDao = roomDb.perfumePartnerProfileDao()
        val lotDao = roomDb.partnerCreditLotDao()
        val txDao = roomDb.partnerCreditTransactionDao()
        val allocDao = roomDb.partnerCreditUsageAllocationDao()

        val activeProfileA = profileDao.getActiveByBusinessSync(f.bizA)!!
        val activeProfileB = profileDao.getActiveByBusinessSync(f.bizB)!!

        // Insert 2 ACTIVE lots + 1 EXPIRED lot for FEFO testing
        val lotEarlierId = UUID.randomUUID().toString()
        val lotLaterId = UUID.randomUUID().toString()
        val lotExpiredId = UUID.randomUUID().toString()
        val lotA1 = PartnerCreditLotEntity(
            id = lotEarlierId,
            businessId = f.bizA,
            partnerProfileId = activeProfileA.id,
            grantReferenceId = "grant-ref-1",
            grantPayloadJson = """{"grant_reference_id":"grant-ref-1","credits":2}""",
            grantSignature = "sig-ecdsa-1",
            grantSigningKeyId = "key-grant-2026",
            creditsGranted = 2L,
            creditsRemaining = 2L,
            grantedAt = 1_000L,
            expiresAt = 5_000L,
            status = "ACTIVE"
        )
        val lotA2 = lotA1.copy(
            id = lotLaterId,
            grantReferenceId = "grant-ref-2",
            grantPayloadJson = """{"grant_reference_id":"grant-ref-2","credits":5}""",
            creditsGranted = 5L,
            creditsRemaining = 5L,
            grantedAt = 1_100L,
            expiresAt = 9_000L
        )
        val lotExpired = lotA1.copy(
            id = lotExpiredId,
            grantReferenceId = "grant-ref-exp",
            grantPayloadJson = """{"grant_reference_id":"grant-ref-exp","credits":3}""",
            creditsGranted = 3L,
            creditsRemaining = 3L,
            grantedAt = 500L,
            expiresAt = 900L,
            status = "EXPIRED"
        )
        E13TestSigningFixture.insertCreditLotSql(db, lotA2)
        E13TestSigningFixture.insertCreditLotSql(db, lotA1)
        E13TestSigningFixture.insertCreditLotSql(db, lotExpired)

        // FEFO order picks lotEarlierId before lotLaterId and excludes EXPIRED
        val nextFefoLot = lotDao.findNextEligibleFefoLotSync(f.bizA, activeProfileA.id, 2_000L)
        assertEquals(lotEarlierId, nextFefoLot?.id)

        // Verify EXPLAIN QUERY PLAN uses idx_e13_credit_lots_fefo without TEMP B-TREE
        val fefoPlan = buildList {
            db.query(
                "EXPLAIN QUERY PLAN SELECT * FROM partner_credit_lots WHERE business_id = ? AND status = 'ACTIVE' ORDER BY expires_at ASC, granted_at ASC, id ASC",
                arrayOf(f.bizA)
            ).use { c ->
                val detailIdx = c.getColumnIndexOrThrow("detail")
                while (c.moveToNext()) add(c.getString(detailIdx))
            }
        }.joinToString(" | ")
        assertTrue("FEFO query must use idx_e13_credit_lots_fefo: $fefoPlan", fefoPlan.contains("idx_e13_credit_lots_fefo"))
        assertFalse("FEFO query must not use TEMP B-TREE: $fefoPlan", fefoPlan.contains("TEMP B-TREE"))

        // E13 negative invariants
        assertConstraintRejected("E13 cross-business partner_profile_id") {
            E13TestSigningFixture.insertCreditLotSql(db, lotA1.copy(id = UUID.randomUUID().toString(), grantReferenceId = "bad-fk", partnerProfileId = activeProfileB.id))
        }
        assertConstraintRejected("E13 duplicate grant_reference_id in same business") {
            E13TestSigningFixture.insertCreditLotSql(db, lotA1.copy(id = UUID.randomUUID().toString()))
        }
        assertConstraintRejected("E13 credits_granted <= 0") {
            E13TestSigningFixture.insertCreditLotSql(db, lotA1.copy(id = UUID.randomUUID().toString(), grantReferenceId = "bad-cg", creditsGranted = 0L, creditsRemaining = 0L, status = "DEPLETED"))
        }
        assertConstraintRejected("E13 credits_remaining > credits_granted") {
            E13TestSigningFixture.insertCreditLotSql(db, lotA1.copy(id = UUID.randomUUID().toString(), grantReferenceId = "bad-cr", creditsGranted = 2L, creditsRemaining = 3L))
        }
        assertConstraintRejected("E13 expires_at <= granted_at") {
            E13TestSigningFixture.insertCreditLotSql(db, lotA1.copy(id = UUID.randomUUID().toString(), grantReferenceId = "bad-exp", grantedAt = 2_000L, expiresAt = 2_000L))
        }
        assertConstraintRejected("E13 credits_remaining = 0 with ACTIVE status") {
            E13TestSigningFixture.insertCreditLotSql(db, lotA1.copy(id = UUID.randomUUID().toString(), grantReferenceId = "bad-st1", creditsRemaining = 0L, status = "ACTIVE"))
        }
        assertConstraintRejected("E13 credits_remaining > 0 with DEPLETED status") {
            E13TestSigningFixture.insertCreditLotSql(db, lotA1.copy(id = UUID.randomUUID().toString(), grantReferenceId = "bad-st2", creditsRemaining = 1L, status = "DEPLETED"))
        }
        assertConstraintRejected("E13 blank grant_signature") {
            E13TestSigningFixture.insertCreditLotSql(db, lotA1.copy(id = UUID.randomUUID().toString(), grantReferenceId = "bad-sig", grantSignature = ""))
        }
        assertConstraintRejected("E13 delete forbidden") {
            db.execSQL("DELETE FROM partner_credit_lots WHERE id = ?", arrayOf(lotEarlierId))
        }
        assertConstraintRejected("E13 silent balance increase rejected") {
            db.execSQL("UPDATE partner_credit_lots SET credits_remaining = 3 WHERE id = ?", arrayOf(lotEarlierId))
        }

        // E14 + E15 positive USE cycle on lotA1 (2 credits -> orderA1 and orderA2 -> lot DEPLETED)
        val tx1Id = UUID.randomUUID().toString()
        val tx1 = PartnerCreditTransactionEntity(
            id = tx1Id,
            businessId = f.bizA,
            partnerProfileId = activeProfileA.id,
            creditLotId = lotEarlierId,
            transactionType = "USE",
            direction = "OUT",
            credits = 1L,
            sourceOrderId = f.orderA1,
            referenceTransactionId = null,
            centralApprovalId = null,
            createdAt = 2_000L
        )
        E14E15TestSqlFixture.insertCreditTransactionSql(db, tx1)
        assertEquals(tx1Id, txDao.getByIdInBusinessSync(f.bizA, tx1Id)!!.id)
        val alloc1Id = UUID.randomUUID().toString()
        E14E15TestSqlFixture.insertCreditUsageAllocationSql(
            db,
            PartnerCreditUsageAllocationEntity(
                id = alloc1Id,
                businessId = f.bizA,
                creditTransactionId = tx1Id,
                creditLotId = lotEarlierId,
                orderId = f.orderA1,
                creditsUsed = 1L,
                createdAt = 2_000L
            )
        )
        assertEquals(alloc1Id, allocDao.getByIdInBusinessSync(f.bizA, alloc1Id)!!.id)
        assertEquals(
            1,
            com.nizamkhadijah.laundrymanagement.domain.partner.E13TestSigningFixture.consumeOneCreditSql(
                db, f.bizA, lotEarlierId, activeProfileA.id, 2_000L
            )
        )
        assertEquals(1L, lotDao.getByIdSync(lotEarlierId)!!.creditsRemaining)
        assertEquals("ACTIVE", lotDao.getByIdSync(lotEarlierId)!!.status)

        // Second credit from lotA1 -> depletes lotA1 automatically
        val tx2Id = UUID.randomUUID().toString()
        E14E15TestSqlFixture.insertCreditTransactionSql(
            db,
            tx1.copy(id = tx2Id, sourceOrderId = f.orderA2, createdAt = 2_100L)
        )
        E14E15TestSqlFixture.insertCreditUsageAllocationSql(
            db,
            PartnerCreditUsageAllocationEntity(
                id = UUID.randomUUID().toString(),
                businessId = f.bizA,
                creditTransactionId = tx2Id,
                creditLotId = lotEarlierId,
                orderId = f.orderA2,
                creditsUsed = 1L,
                createdAt = 2_100L
            )
        )
        assertEquals(
            1,
            com.nizamkhadijah.laundrymanagement.domain.partner.E13TestSigningFixture.consumeOneCreditSql(
                db, f.bizA, lotEarlierId, activeProfileA.id, 2_100L
            )
        )
        assertEquals(0L, lotDao.getByIdSync(lotEarlierId)!!.creditsRemaining)
        assertEquals("DEPLETED", lotDao.getByIdSync(lotEarlierId)!!.status)
        assertEquals(2L, allocDao.sumAllocatedCreditsForLotSync(f.bizA, lotEarlierId))
        // Next FEFO lot now switches to lotLaterId
        assertEquals(lotLaterId, lotDao.findNextEligibleFefoLotSync(f.bizA, activeProfileA.id, 2_150L)?.id)

        // Cannot revive DEPLETED or EXPIRED lot back to ACTIVE
        assertConstraintRejected("E13 reviving DEPLETED lot forbidden") {
            db.execSQL("UPDATE partner_credit_lots SET status = 'ACTIVE' WHERE id = ?", arrayOf(lotEarlierId))
        }
        assertConstraintRejected("E13 deducting EXPIRED lot forbidden") {
            db.execSQL("UPDATE partner_credit_lots SET credits_remaining = 2 WHERE id = ?", arrayOf(lotExpiredId))
        }

        // E14 negative checks
        assertConstraintRejected("E14 duplicate USE for same source_order_id rejected") {
            E14E15TestSqlFixture.insertCreditTransactionSql(db, tx1.copy(id = UUID.randomUUID().toString(), creditLotId = lotLaterId))
        }
        assertConstraintRejected("E14 transaction_type GRANT rejected in M3-B1") {
            E14E15TestSqlFixture.insertCreditTransactionSql(db, tx1.copy(id = UUID.randomUUID().toString(), transactionType = "GRANT", direction = "IN", sourceOrderId = null))
        }
        assertConstraintRejected("E14 credits != 1 rejected") {
            E14E15TestSqlFixture.insertCreditTransactionSql(db, tx1.copy(id = UUID.randomUUID().toString(), creditLotId = lotLaterId, sourceOrderId = f.orderA3, credits = 2L))
        }
        assertConstraintRejected("E14 EXPIRED lot rejected") {
            E14E15TestSqlFixture.insertCreditTransactionSql(db, tx1.copy(id = UUID.randomUUID().toString(), creditLotId = lotExpiredId, sourceOrderId = f.orderA3))
        }
        assertConstraintRejected("E14 cross-business source_order_id rejected") {
            E14E15TestSqlFixture.insertCreditTransactionSql(db, tx1.copy(id = UUID.randomUUID().toString(), creditLotId = lotLaterId, sourceOrderId = f.orderB1))
        }
        assertConstraintRejected("E14 append-only UPDATE blocked") {
            db.execSQL("UPDATE partner_credit_transactions SET credits = 2 WHERE id = ?", arrayOf(tx1Id))
        }
        assertConstraintRejected("E14 append-only DELETE blocked") {
            db.execSQL("DELETE FROM partner_credit_transactions WHERE id = ?", arrayOf(tx1Id))
        }

        // E15 negative checks: over-allocation > credits_granted rejected, mismatched tx/order/lot rejected, append-only
        val tx3Id = UUID.randomUUID().toString()
        E14E15TestSqlFixture.insertCreditTransactionSql(db, tx1.copy(id = tx3Id, creditLotId = lotLaterId, sourceOrderId = f.orderA3, createdAt = 2_200L))
        assertConstraintRejected("E15 over-allocating depleted lotA1 beyond credits_granted=2 rejected") {
            E14E15TestSqlFixture.insertCreditUsageAllocationSql(
                db,
                PartnerCreditUsageAllocationEntity(
                    id = UUID.randomUUID().toString(),
                    businessId = f.bizA,
                    creditTransactionId = tx3Id,
                    creditLotId = lotEarlierId,
                    orderId = f.orderA3,
                    creditsUsed = 1L,
                    createdAt = 2_200L
                )
            )
        }
        assertConstraintRejected("E15 duplicate order_id allocation rejected") {
            E14E15TestSqlFixture.insertCreditUsageAllocationSql(
                db,
                PartnerCreditUsageAllocationEntity(
                    id = UUID.randomUUID().toString(),
                    businessId = f.bizA,
                    creditTransactionId = tx3Id,
                    creditLotId = lotLaterId,
                    orderId = f.orderA1,
                    creditsUsed = 1L,
                    createdAt = 2_200L
                )
            )
        }
        assertConstraintRejected("E15 duplicate credit_transaction_id allocation rejected") {
            E14E15TestSqlFixture.insertCreditUsageAllocationSql(
                db,
                PartnerCreditUsageAllocationEntity(
                    id = UUID.randomUUID().toString(),
                    businessId = f.bizA,
                    creditTransactionId = tx1Id,
                    creditLotId = lotLaterId,
                    orderId = f.orderA3,
                    creditsUsed = 1L,
                    createdAt = 2_200L
                )
            )
        }
        assertConstraintRejected("E15 credits_used != 1 rejected") {
            E14E15TestSqlFixture.insertCreditUsageAllocationSql(
                db,
                PartnerCreditUsageAllocationEntity(
                    id = UUID.randomUUID().toString(),
                    businessId = f.bizA,
                    creditTransactionId = tx3Id,
                    creditLotId = lotLaterId,
                    orderId = f.orderA3,
                    creditsUsed = 2L,
                    createdAt = 2_200L
                )
            )
        }
        // Valid allocation on tx3 + lotLaterId succeeds
        E14E15TestSqlFixture.insertCreditUsageAllocationSql(
            db,
            PartnerCreditUsageAllocationEntity(
                id = UUID.randomUUID().toString(),
                businessId = f.bizA,
                creditTransactionId = tx3Id,
                creditLotId = lotLaterId,
                orderId = f.orderA3,
                creditsUsed = 1L,
                createdAt = 2_200L
            )
        )
        assertConstraintRejected("E15 append-only UPDATE blocked") {
            db.execSQL("UPDATE partner_credit_usage_allocations SET credits_used = 2 WHERE id = ?", arrayOf(alloc1Id))
        }
        assertConstraintRejected("E15 append-only DELETE blocked") {
            db.execSQL("DELETE FROM partner_credit_usage_allocations WHERE id = ?", arrayOf(alloc1Id))
        }
    }

    private inline fun assertConstraintRejected(label: String, block: () -> Unit) {
        var rejected = false
        try {
            block()
        } catch (_: SQLiteConstraintException) {
            rejected = true
        }
        assertTrue("Expected SQLiteConstraintException for [$label]", rejected)
    }

    private inline fun assertValidationRejected(label: String, block: () -> Unit) {
        var rejected = false
        try {
            block()
        } catch (_: IllegalArgumentException) {
            rejected = true
        }
        assertTrue("Expected IllegalArgumentException for [$label]", rejected)
    }

    private fun queryCount(db: SupportSQLiteDatabase, table: String): Int {
        return db.query("SELECT COUNT(*) FROM `$table`").use { c ->
            assertTrue(c.moveToFirst())
            c.getInt(0)
        }
    }

    private fun listDomainTables(db: SupportSQLiteDatabase): Set<String> {
        val out = mutableSetOf<String>()
        db.query("SELECT name FROM sqlite_master WHERE type = 'table'").use { c ->
            while (c.moveToNext()) {
                val name = c.getString(0)
                if (!name.startsWith("sqlite_") && name != "android_metadata" && name != "room_master_table") {
                    out.add(name)
                }
            }
        }
        return out
    }

    private fun readIdentityHash(db: SupportSQLiteDatabase): String {
        return db.query("SELECT identity_hash FROM room_master_table WHERE id = 42 LIMIT 1").use { c ->
            assertTrue(c.moveToFirst())
            c.getString(0)
        }
    }

    private fun readTableCreateSql(db: SupportSQLiteDatabase, table: String): String {
        return db.query(
            "SELECT sql FROM sqlite_master WHERE type = 'table' AND name = ? LIMIT 1",
            arrayOf(table)
        ).use { c ->
            assertTrue(c.moveToFirst())
            c.getString(0)
        }
    }

    private fun normalizeTableSql(sql: String): String =
        AppDatabase.normalizeTriggerSql(sql)
            .replace(" (", "(")
            .replace("( ", "(")
            .replace(" )", ")")
            .replace(" ,", ",")
            .replace(",", ", ")
            .replace("  ", " ")
            .trim()
            .let {
                if (it.startsWith("CREATE TABLE IF NOT EXISTS ")) {
                    "CREATE TABLE " + it.removePrefix("CREATE TABLE IF NOT EXISTS ")
                } else {
                    it
                }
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
                val refTable = c.getString(c.getColumnIndexOrThrow("table"))
                val from = c.getString(c.getColumnIndexOrThrow("from"))
                val to = c.getString(c.getColumnIndexOrThrow("to"))
                val onUpdate = c.getString(c.getColumnIndexOrThrow("on_update"))
                val onDelete = c.getString(c.getColumnIndexOrThrow("on_delete"))
                grouped.getOrPut(id) { mutableListOf() }.add(
                    seq to ForeignKeySpec(refTable, listOf(from), listOf(to), onUpdate, onDelete)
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
        }.sortedWith(
            compareBy({ it.table }, { it.fromColumns.joinToString(",") }, { it.toColumns.joinToString(",") })
        )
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
        db.query(
            "SELECT name, tbl_name, sql FROM sqlite_master WHERE type = 'index' AND sql LIKE '%WHERE%' ORDER BY name"
        ).use { c ->
            while (c.moveToNext()) {
                out[c.getString(0)] = c.getString(1) to AppDatabase.normalizeTriggerSql(c.getString(2) ?: "")
            }
        }
        return out
    }

    private fun readTriggers(db: SupportSQLiteDatabase): Map<String, Pair<String, String>> {
        val out = linkedMapOf<String, Pair<String, String>>()
        db.query(
            "SELECT name, tbl_name, sql FROM sqlite_master WHERE type = 'trigger' ORDER BY name"
        ).use { c ->
            while (c.moveToNext()) {
                out[c.getString(0)] = c.getString(1) to AppDatabase.normalizeTriggerSql(c.getString(2) ?: "")
            }
        }
        return out
    }

    private fun readIntegrityCheck(db: SupportSQLiteDatabase): List<String> {
        val results = mutableListOf<String>()
        db.query("PRAGMA integrity_check").use { c ->
            while (c.moveToNext()) results.add(c.getString(0))
        }
        return results
    }
}
