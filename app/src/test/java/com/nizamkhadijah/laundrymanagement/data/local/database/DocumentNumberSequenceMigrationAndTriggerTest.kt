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
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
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
class DocumentNumberSequenceMigrationAndTriggerTest {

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

    private fun isolatedDbName(prefix: String): String = "${prefix}_${UUID.randomUUID()}.db"

    private fun deleteDbFiles(context: Context, dbName: String) {
        val dbFile = context.getDatabasePath(dbName)
        dbFile.delete()
        File("${dbFile.absolutePath}-wal").delete()
        File("${dbFile.absolutePath}-shm").delete()
    }

    private fun resolveSchemaFile(version: Int): File {
        val dbFqn = AppDatabase::class.java.name
        val candidates = listOf(
            File("schemas/$dbFqn/$version.json"),
            File("app/schemas/$dbFqn/$version.json")
        )
        return candidates.firstOrNull { it.exists() }
            ?: error("Exported schema $version.json not found")
    }

    private fun readExportedSchemaJson(version: Int): JSONObject {
        val file = resolveSchemaFile(version)
        return JSONObject(file.readText(Charsets.UTF_8)).getJSONObject("database")
    }

    private fun createV7DatabaseFromSchema(
        context: Context,
        dbName: String,
        seedBlock: (SupportSQLiteDatabase) -> Unit
    ) {
        val v7Node = readExportedSchemaJson(7)
        val entities = v7Node.getJSONArray("entities")
        val setupQueries = v7Node.getJSONArray("setupQueries")

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(7) {
                    override fun onConfigure(db: SupportSQLiteDatabase) {
                        db.setForeignKeyConstraintsEnabled(true)
                    }

                    override fun onCreate(db: SupportSQLiteDatabase) {
                        for (i in 0 until entities.length()) {
                            val entityObj = entities.getJSONObject(i)
                            val tableName = entityObj.getString("tableName")
                            val createSql = entityObj.getString("createSql")
                                .replace("\${TABLE_NAME}", tableName)
                            db.execSQL(createSql)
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
                assertEquals(7, db.version)
                seedBlock(db)
            }
        } finally {
            helper.close()
        }
    }

    @Test
    fun `G3-18 G3-20 migrate v7 to v8 preserves v7 data, leaves G3 empty, matches schema 8json and fresh v8 parity`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val migratedDbName = isolatedDbName("g3_mig_v7_v8")
        val freshDbName = isolatedDbName("g3_fresh_v8")
        val bizId = "biz-g3-mig-1"
        val ownerId = "usr-g3-owner-1"
        val custId = "cust-g3-1"
        val hash = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000).hashPin("123456")

        try {
            createV7DatabaseFromSchema(context, migratedDbName) { db7 ->
                db7.execSQL(
                    """
                    INSERT INTO businesses (
                        id, central_business_id, business_name, owner_name, owner_phone,
                        business_address, business_status, registration_status, identity_verified_at,
                        business_timezone, created_at, updated_at
                    ) VALUES (
                        '$bizId', NULL, 'Zamira V7', 'Nizam', '08123456789',
                        'Jl. Mawar 7', 'ACTIVE', 'LOCAL_ONLY', NULL,
                        'Asia/Jakarta', 1735689600000, 1735689600000
                    )
                    """.trimIndent()
                )
                db7.execSQL(
                    """
                    INSERT INTO users (
                        id, business_id, display_name, phone, pin_hash, pin_salt,
                        role, status, created_at, last_login_at, must_change_pin
                    ) VALUES (
                        '$ownerId', '$bizId', 'Nizam', NULL, '${hash.pinHash}', '${hash.pinSalt}',
                        'OWNER', 'ACTIVE', 1735689601000, NULL, 0
                    )
                    """.trimIndent()
                )
                db7.execSQL(
                    """
                    INSERT INTO customers (
                        id, business_id, customer_number, name, normalized_name,
                        phone, normalized_phone, address, notes, status, credit_limit_amount, created_at, updated_at
                    ) VALUES (
                        '$custId', '$bizId', 'CUST-01', 'Budi', 'budi',
                        NULL, NULL, NULL, NULL, 'ACTIVE', 0, 1735689602000, 1735689602000
                    )
                    """.trimIndent()
                )
            }

            // Opening v7 without MIGRATION_7_8 must fail cleanly rather than wiping data
            val withoutMigration = Room.databaseBuilder(context, HistoricalV9AppDatabase::class.java, migratedDbName).build()
            var missingMigrationFailed = false
            try {
                withoutMigration.businessDao().getPrimaryBusiness()
            } catch (_: IllegalStateException) {
                missingMigrationFailed = true
            } finally {
                withoutMigration.close()
            }
            assertTrue("Opening v7 without MIGRATION_7_8 must fail", missingMigrationFailed)

            // Open WITHOUT constraintCallback first to prove MIGRATION_7_8 itself installs G3 triggers
            val migratedDb = Room.databaseBuilder(context, HistoricalV9AppDatabase::class.java, migratedDbName)
                .addMigrations(AppDatabase.MIGRATION_7_8, AppDatabase.MIGRATION_8_9)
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

                // Existing v7 data preserved intact, G3 starts with 0 rows
                assertEquals("Zamira V7", migratedDb.businessDao().getBusinessByIdSync(bizId)!!.businessName)
                assertEquals(1, migratedDb.userDao().countAll())
                assertEquals(1, migratedDb.customerDao().countAll())
                assertEquals(0, migratedDb.documentNumberSequenceDao().countAll())
                assertEquals(0, freshDb.documentNumberSequenceDao().countAll())

                // Out-of-scope tables must NOT exist
                val migratedTables = listDomainTables(migratedSqlite)
                val freshTables = listDomainTables(freshSqlite)
                assertEquals(27, migratedTables.size)
                assertEquals(freshTables, migratedTables)
                listOf(
                    "business_settings",
                    "business_setting_versions",
                    "receipt_templates",
                    "receipt_template_versions",
                    "receipt_documents"
                ).forEach { excluded ->
                    assertFalse("Out-of-scope table $excluded must not exist", migratedTables.contains(excluded))
                    assertFalse("Out-of-scope table $excluded must not exist", freshTables.contains(excluded))
                }

                // Exact Room schema identity hash and G3 DDL/column/FK/index parity
                val expectedHash = readExportedSchemaJson(9).getString("identityHash")
                assertEquals(expectedHash, readIdentityHash(migratedSqlite))
                assertEquals(expectedHash, readIdentityHash(freshSqlite))

                assertEquals(
                    normalizeTableSql(readTableCreateSql(freshSqlite, "document_number_sequences")),
                    normalizeTableSql(readTableCreateSql(migratedSqlite, "document_number_sequences"))
                )
                assertEquals(
                    readColumns(freshSqlite, "document_number_sequences"),
                    readColumns(migratedSqlite, "document_number_sequences")
                )
                assertEquals(
                    readForeignKeys(freshSqlite, "document_number_sequences"),
                    readForeignKeys(migratedSqlite, "document_number_sequences")
                )
                assertEquals(
                    readIndices(freshSqlite, "document_number_sequences"),
                    readIndices(migratedSqlite, "document_number_sequences")
                )

                // G3-20: Verify ONLY next_number has SQL DEFAULT 1; padding_length and reset_policy have NO SQL default
                val colsByName = readColumns(migratedSqlite, "document_number_sequences").associateBy { it.name }
                assertEquals("1", colsByName.getValue("next_number").defaultValue)
                assertNull(colsByName.getValue("padding_length").defaultValue)
                assertNull(colsByName.getValue("reset_policy").defaultValue)
                assertNull(colsByName.getValue("prefix").defaultValue)

                val fks = readForeignKeys(migratedSqlite, "document_number_sequences")
                assertEquals(
                    listOf(
                        ForeignKeySpec(
                            table = "businesses",
                            fromColumns = listOf("business_id"),
                            toColumns = listOf("id"),
                            onUpdate = "NO ACTION",
                            onDelete = "RESTRICT"
                        )
                    ),
                    fks
                )

                val indicesByName = readIndices(migratedSqlite, "document_number_sequences").associateBy { it.name }
                assertEquals(
                    IndexSpec("ux_g3_sequences_business_id_id", 1, listOf("business_id", "id")),
                    indicesByName["ux_g3_sequences_business_id_id"]
                )
                assertEquals(
                    IndexSpec("ux_g3_sequences_business_type_period", 1, listOf("business_id", "document_type", "period_key")),
                    indicesByName["ux_g3_sequences_business_type_period"]
                )

                // Verify G3 triggers match canonical specs on both fresh & upgraded DBs
                AppDatabase.verifyManagedTriggersStrict(migratedSqlite)
                AppDatabase.verifyManagedTriggersStrict(freshSqlite)
                val migratedTriggers = readTriggers(migratedSqlite)
                val freshTriggers = readTriggers(freshSqlite)
                assertEquals(freshTriggers, migratedTriggers)
                listOf("trg_g3_validate_insert", "trg_g3_validate_update", "trg_g3_no_delete").forEach { name ->
                    assertTrue("Missing trigger $name on migrated DB", migratedTriggers.containsKey(name))
                    assertTrue("Missing trigger $name on fresh DB", freshTriggers.containsKey(name))
                }

                // SQL default 1 applied when omitting next_number
                val seqSqlDefaultId = UUID.randomUUID().toString()
                migratedSqlite.execSQL(
                    """
                    INSERT INTO document_number_sequences (
                        id, business_id, document_type, period_key, prefix, padding_length, reset_policy, updated_at
                    ) VALUES (?, ?, 'ORDER', '2026-12', NULL, 6, 'MONTHLY', 1735689610000)
                    """.trimIndent(),
                    arrayOf(seqSqlDefaultId, bizId)
                )
                assertEquals(1L, migratedDb.documentNumberSequenceDao().getByIdSync(seqSqlDefaultId)!!.nextNumber)

                // Omitting padding_length or reset_policy MUST fail at SQLite layer (NOT NULL without DEFAULT)
                assertConstraintRejected("omitting padding_length must fail") {
                    migratedSqlite.execSQL(
                        """
                        INSERT INTO document_number_sequences (
                            id, business_id, document_type, period_key, prefix, next_number, reset_policy, updated_at
                        ) VALUES (?, ?, 'RECEIPT', '2026-12', 'REC', 1, 'MONTHLY', 1735689610000)
                        """.trimIndent(),
                        arrayOf(UUID.randomUUID().toString(), bizId)
                    )
                }
                assertConstraintRejected("omitting reset_policy must fail") {
                    migratedSqlite.execSQL(
                        """
                        INSERT INTO document_number_sequences (
                            id, business_id, document_type, period_key, prefix, next_number, padding_length, updated_at
                        ) VALUES (?, ?, 'RECEIPT', '2026-12', 'REC', 1, 6, 1735689610000)
                        """.trimIndent(),
                        arrayOf(UUID.randomUUID().toString(), bizId)
                    )
                }

                // FK ON DELETE RESTRICT blocks deleting business referenced by sequence row
                assertConstraintRejected("deleting business with sequence row must fail ON DELETE RESTRICT") {
                    migratedSqlite.execSQL("DELETE FROM businesses WHERE id = ?", arrayOf(bizId))
                }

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
    fun `G3-18 mid-migration failure during v7 to v8 rolls back document_number_sequences and preserves v7 intact`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("g3_mig_rollback")
        val bizId = "biz-g3-rb-1"

        try {
            createV7DatabaseFromSchema(context, dbName) { db7 ->
                db7.execSQL(
                    """
                    INSERT INTO businesses (
                        id, central_business_id, business_name, owner_name, owner_phone,
                        business_address, business_status, registration_status, identity_verified_at,
                        business_timezone, created_at, updated_at
                    ) VALUES (
                        '$bizId', NULL, 'Zamira Rollback V7', 'Nizam', NULL,
                        NULL, 'ACTIVE', 'LOCAL_ONLY', NULL,
                        'Asia/Jakarta', 1735689600000, 1735689600000
                    )
                    """.trimIndent()
                )
            }

            val failingMigration7To8 = object : Migration(7, 8) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    AppDatabase.MIGRATION_7_8.migrate(db)
                    // Trigger G3 constraint abort inside migration transaction
                    db.execSQL(
                        """
                        INSERT INTO document_number_sequences (
                            id, business_id, document_type, period_key, prefix, next_number, padding_length, reset_policy, updated_at
                        ) VALUES ('bad-seq', '$bizId', 'OTHER', '2026-12', NULL, 1, 6, 'MONTHLY', 1)
                        """.trimIndent()
                    )
                }
            }

            val db = Room.databaseBuilder(context, HistoricalV9AppDatabase::class.java, dbName)
                .addMigrations(failingMigration7To8, AppDatabase.MIGRATION_8_9)
                .build()
            var aborted = false
            try {
                db.openHelper.writableDatabase
            } catch (_: SQLiteConstraintException) {
                aborted = true
            } finally {
                db.close()
            }
            assertTrue("Mid-migration G3 trigger abort must propagate", aborted)

            val ro = SQLiteDatabase.openDatabase(
                context.getDatabasePath(dbName).absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY
            )
            try {
                assertEquals(7, ro.version)
                ro.rawQuery(
                    "SELECT COUNT(*) FROM sqlite_master WHERE name LIKE '%document_number_sequences%' OR name LIKE 'trg_g3_%'",
                    null
                ).use { c ->
                    assertTrue(c.moveToFirst())
                    assertEquals("All G3 tables, indices, and triggers must roll back completely", 0, c.getInt(0))
                }
                ro.rawQuery("SELECT COUNT(*) FROM businesses WHERE id = ?", arrayOf(bizId)).use { c ->
                    assertTrue(c.moveToFirst())
                    assertEquals(1, c.getInt(0))
                }
            } finally {
                ro.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }

    @Test
    fun `G3-18 drifted or missing G3 trigger is detected on read-only DB and repaired on writable open`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("g3_trigger_drift")

        try {
            val db1 = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
                .addCallback(AppDatabase.constraintCallback)
                .build()
            try {
                val sqlite = db1.openHelper.writableDatabase
                sqlite.execSQL("DROP TRIGGER `trg_g3_no_delete`")
                sqlite.execSQL("DROP TRIGGER `trg_g3_validate_insert`")
                sqlite.execSQL(
                    """
                    CREATE TRIGGER `trg_g3_validate_insert`
                    BEFORE INSERT ON `document_number_sequences`
                    WHEN 0
                    BEGIN
                        SELECT RAISE(ABORT, 'tampered');
                    END
                    """.trimIndent()
                )
            } finally {
                db1.close()
            }

            // Read-only strict verification via constraintCallback.onOpen MUST fail fast on missing/drifted G3 triggers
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

                var strictFailed = false
                var message = ""
                try {
                    AppDatabase.constraintCallback.onOpen(roSupport)
                } catch (e: IllegalStateException) {
                    strictFailed = true
                    message = e.message.orEmpty()
                }
                assertTrue("verifyManagedTriggersStrict must fail on missing/drifted G3 triggers", strictFailed)
                assertTrue(message.contains("trg_g3_no_delete"))
                assertTrue(message.contains("trg_g3_validate_insert"))
                assertTrue(message.contains("readOnly=true"))
            } finally {
                roSqlite.close()
            }

            // Reopen with constraintCallback MUST restore all 3 G3 triggers verbatim
            val repairedDb = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
                .addCallback(AppDatabase.constraintCallback)
                .build()
            try {
                val writable = repairedDb.openHelper.writableDatabase
                AppDatabase.verifyManagedTriggersStrict(writable)
                val triggers = readTriggers(writable)
                assertTrue(triggers.containsKey("trg_g3_validate_insert"))
                assertTrue(triggers.containsKey("trg_g3_validate_update"))
                assertTrue(triggers.containsKey("trg_g3_no_delete"))
            } finally {
                repairedDb.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }

    @Test
    fun `G3-13 G3-14 G3-15 G3-16 G3-17 triggers enforce allowlist, format, immutability, freeze, monotonicity, and no-delete`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("g3_triggers_matrix")
        val bizId = "biz-g3-trg-1"

        try {
            val roomDb = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
                .addCallback(AppDatabase.constraintCallback)
                .build()
            try {
                val db = roomDb.openHelper.writableDatabase
                db.setForeignKeyConstraintsEnabled(true)
                db.execSQL(
                    """
                    INSERT INTO businesses (
                        id, central_business_id, business_name, owner_name, owner_phone,
                        business_address, business_status, registration_status, identity_verified_at,
                        business_timezone, created_at, updated_at
                    ) VALUES (
                        '$bizId', NULL, 'Zamira Trigger G3', 'Nizam', NULL,
                        NULL, 'ACTIVE', 'LOCAL_ONLY', NULL,
                        'Asia/Jakarta', 1735689600000, 1735689600000
                    )
                    """.trimIndent()
                )

                // G3-13: Malformed inserts rejected
                assertConstraintRejected("invalid document_type") {
                    db.execSQL("INSERT INTO document_number_sequences VALUES ('bad1', '$bizId', 'INVOICE', '2026-12', 'INV', 1, 6, 'MONTHLY', 1)")
                }
                assertConstraintRejected("OTHER document_type disabled") {
                    db.execSQL("INSERT INTO document_number_sequences VALUES ('bad2', '$bizId', 'OTHER', '2026-12', NULL, 1, 6, 'MONTHLY', 1)")
                }
                assertConstraintRejected("invalid reset_policy") {
                    db.execSQL("INSERT INTO document_number_sequences VALUES ('bad3', '$bizId', 'ORDER', '2026-12', NULL, 1, 6, 'WEEKLY', 1)")
                }
                assertConstraintRejected("next_number = 0") {
                    db.execSQL("INSERT INTO document_number_sequences VALUES ('bad4', '$bizId', 'ORDER', '2026-12', NULL, 0, 6, 'MONTHLY', 1)")
                }
                assertConstraintRejected("padding_length = 0") {
                    db.execSQL("INSERT INTO document_number_sequences VALUES ('bad5', '$bizId', 'ORDER', '2026-12', NULL, 1, 0, 'MONTHLY', 1)")
                }
                assertConstraintRejected("padding_length = 13") {
                    db.execSQL("INSERT INTO document_number_sequences VALUES ('bad6', '$bizId', 'ORDER', '2026-12', NULL, 1, 13, 'MONTHLY', 1)")
                }
                assertConstraintRejected("lowercase prefix") {
                    db.execSQL("INSERT INTO document_number_sequences VALUES ('bad7', '$bizId', 'ORDER', '2026-12', 'ord', 1, 6, 'MONTHLY', 1)")
                }
                assertConstraintRejected("whitespace prefix") {
                    db.execSQL("INSERT INTO document_number_sequences VALUES ('bad8', '$bizId', 'ORDER', '2026-12', ' ORD', 1, 6, 'MONTHLY', 1)")
                }
                assertConstraintRejected("symbol in prefix") {
                    db.execSQL("INSERT INTO document_number_sequences VALUES ('bad9', '$bizId', 'ORDER', '2026-12', 'ORD-', 1, 6, 'MONTHLY', 1)")
                }
                assertConstraintRejected("prefix length > 10") {
                    db.execSQL("INSERT INTO document_number_sequences VALUES ('bad10', '$bizId', 'ORDER', '2026-12', 'ABCDEFGHIJK', 1, 6, 'MONTHLY', 1)")
                }
                assertConstraintRejected("NEVER with non-empty period_key") {
                    db.execSQL("INSERT INTO document_number_sequences VALUES ('bad11', '$bizId', 'ORDER', '2026', NULL, 1, 6, 'NEVER', 1)")
                }
                assertConstraintRejected("YEARLY with invalid period_key 0000") {
                    db.execSQL("INSERT INTO document_number_sequences VALUES ('bad12', '$bizId', 'ORDER', '0000', NULL, 1, 6, 'YEARLY', 1)")
                }
                assertConstraintRejected("MONTHLY with month 13") {
                    db.execSQL("INSERT INTO document_number_sequences VALUES ('bad13', '$bizId', 'ORDER', '2026-13', NULL, 1, 6, 'MONTHLY', 1)")
                }
                assertConstraintRejected("MONTHLY with month 00") {
                    db.execSQL("INSERT INTO document_number_sequences VALUES ('bad14', '$bizId', 'ORDER', '2026-00', NULL, 1, 6, 'MONTHLY', 1)")
                }
                assertConstraintRejected("negative updated_at") {
                    db.execSQL("INSERT INTO document_number_sequences VALUES ('bad15', '$bizId', 'ORDER', '2026-12', NULL, 1, 6, 'MONTHLY', -1)")
                }

                // G3-15 pre-allocation: while next_number = 1 everywhere, config correction IS permitted
                db.execSQL("INSERT INTO document_number_sequences VALUES ('seq-unused', '$bizId', 'ORDER', '2026-11', NULL, 1, 6, 'MONTHLY', 1)")
                db.execSQL("UPDATE document_number_sequences SET padding_length = 8, updated_at = 2 WHERE id = 'seq-unused'")
                db.execSQL("UPDATE document_number_sequences SET padding_length = 6, updated_at = 3 WHERE id = 'seq-unused'")

                // Perform first allocation on seq-used (next_number moves 1 -> 2)
                db.execSQL("INSERT INTO document_number_sequences VALUES ('seq-used', '$bizId', 'ORDER', '2026-12', NULL, 1, 6, 'MONTHLY', 4)")
                db.execSQL("UPDATE document_number_sequences SET next_number = 2, updated_at = 5 WHERE id = 'seq-used'")

                // G3-14: Inserting new period with explicit 'ORD' is equivalent to NULL for ORDER -> MUST SUCCEED
                db.execSQL("INSERT INTO document_number_sequences VALUES ('seq-ord-equiv', '$bizId', 'ORDER', '2027-01', 'ORD', 1, 6, 'MONTHLY', 6)")

                // G3-16: Inserting new period with different prefix/padding/reset after allocation -> MUST FAIL
                assertConstraintRejected("new period with different padding after freeze") {
                    db.execSQL("INSERT INTO document_number_sequences VALUES ('seq-diff-pad', '$bizId', 'ORDER', '2027-02', NULL, 1, 8, 'MONTHLY', 7)")
                }
                assertConstraintRejected("new period with different prefix after freeze") {
                    db.execSQL("INSERT INTO document_number_sequences VALUES ('seq-diff-pfx', '$bizId', 'ORDER', '2027-02', 'ZMR', 1, 6, 'MONTHLY', 7)")
                }
                assertConstraintRejected("new period with different reset_policy after freeze") {
                    db.execSQL("INSERT INTO document_number_sequences VALUES ('seq-diff-rst', '$bizId', 'ORDER', '2027', NULL, 1, 6, 'YEARLY', 7)")
                }

                // G3-15: Changing config on ANY period row (even unused row!) after first allocation -> MUST FAIL
                assertConstraintRejected("updating config on used row rejected") {
                    db.execSQL("UPDATE document_number_sequences SET padding_length = 8 WHERE id = 'seq-used'")
                }
                assertConstraintRejected("updating config on unused row of same business+type rejected after freeze") {
                    db.execSQL("UPDATE document_number_sequences SET padding_length = 8 WHERE id = 'seq-ord-equiv'")
                }

                // Sequence identity columns are immutable
                assertConstraintRejected("changing id rejected") {
                    db.execSQL("UPDATE document_number_sequences SET id = 'other-id' WHERE id = 'seq-used'")
                }
                assertConstraintRejected("changing period_key rejected") {
                    db.execSQL("UPDATE document_number_sequences SET period_key = '2026-10' WHERE id = 'seq-used'")
                }
                assertConstraintRejected("changing document_type rejected") {
                    db.execSQL("UPDATE document_number_sequences SET document_type = 'RECEIPT' WHERE id = 'seq-used'")
                }

                // G3-17: Lower/reset/delete sequence rejected
                assertConstraintRejected("lowering next_number rejected") {
                    db.execSQL("UPDATE document_number_sequences SET next_number = 1 WHERE id = 'seq-used'")
                }
                assertConstraintRejected("deleting sequence row rejected") {
                    db.execSQL("DELETE FROM document_number_sequences WHERE id = 'seq-used'")
                }

                // G3-17: Updating at Long.MAX_VALUE sentinel cannot advance further
                db.execSQL("INSERT INTO document_number_sequences VALUES ('seq-max', '$bizId', 'RECEIPT', '2026-12', 'REC', 9223372036854775807, 6, 'MONTHLY', 8)")
                assertConstraintRejected("advancing beyond Long.MAX_VALUE rejected") {
                    db.execSQL("UPDATE document_number_sequences SET next_number = 9223372036854775807 + 1 WHERE id = 'seq-max'")
                }
            } finally {
                roomDb.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }

    private fun assertConstraintRejected(label: String, block: () -> Unit) {
        var failed = false
        try {
            block()
        } catch (_: SQLiteConstraintException) {
            failed = true
        }
        assertTrue("Expected SQLiteConstraintException for [$label]", failed)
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
        sql.replace("`", "")
            .replace("\"", "")
            .replace(Regex("\\s+"), " ")
            .replace(" ,", ",")
            .replace("( ", "(")
            .replace(" )", ")")
            .trim()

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
        }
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
        val results = mutableListOf<String>()
        db.query("PRAGMA integrity_check").use { c ->
            while (c.moveToNext()) results.add(c.getString(0))
        }
        return results
    }
}
