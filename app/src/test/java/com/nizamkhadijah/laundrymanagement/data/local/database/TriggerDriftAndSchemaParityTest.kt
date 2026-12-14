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
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TriggerDriftAndSchemaParityTest {

    private data class ColumnSignature(
        val name: String,
        val type: String,
        val notNull: Int,
        val defaultValue: String?,
        val primaryKey: Int
    )

    private data class ForeignKeySignature(
        val table: String,
        val from: String,
        val to: String,
        val onUpdate: String,
        val onDelete: String
    )

    private data class IndexSignature(
        val name: String,
        val unique: Int,
        val columns: List<String>
    )

    private data class TableSchemaSnapshot(
        val columns: List<ColumnSignature>,
        val foreignKeys: List<ForeignKeySignature>,
        val indices: List<IndexSignature>
    )

    private fun deleteDbFiles(context: Context, dbName: String) {
        val dbFile = context.getDatabasePath(dbName)
        dbFile.delete()
        File("${dbFile.absolutePath}-wal").delete()
        File("${dbFile.absolutePath}-shm").delete()
    }

    private fun readSchemaFile(version: Int): JSONObject {
        val dbFqn = AppDatabase::class.java.name
        val schemaFile = listOf(
            File("schemas/$dbFqn/$version.json"),
            File("app/schemas/$dbFqn/$version.json")
        ).firstOrNull { it.exists() }
            ?: error("Schema file $version.json not found")
        return JSONObject(schemaFile.readText()).getJSONObject("database")
    }

    private fun createSeededV5Database(context: Context, dbName: String) {
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()
        if (dbFile.exists()) dbFile.delete()

        val root = readSchemaFile(5)
        val entities = root.getJSONArray("entities")
        val fastHasher = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000)
        val ownerHash = fastHasher.hashPin("123456")
        val empHash = fastHasher.hashPin("654321")

        val sqliteDb = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        try {
            sqliteDb.execSQL("PRAGMA foreign_keys = ON")
            for (i in 0 until entities.length()) {
                val entity = entities.getJSONObject(i)
                val tableName = entity.getString("tableName")
                val createSql = entity.getString("createSql").replace("\${TABLE_NAME}", tableName)
                sqliteDb.execSQL(createSql)
                val indices = entity.optJSONArray("indices")
                if (indices != null) {
                    for (j in 0 until indices.length()) {
                        val indexSql = indices.getJSONObject(j)
                            .getString("createSql")
                            .replace("\${TABLE_NAME}", tableName)
                        sqliteDb.execSQL(indexSql)
                    }
                }
            }
            val setupQueries = root.getJSONArray("setupQueries")
            for (i in 0 until setupQueries.length()) {
                sqliteDb.execSQL(setupQueries.getString(i))
            }
            sqliteDb.version = 5

            val businessId = "biz-parity-1"
            val ownerId = "usr-owner-1"
            val empId = "usr-emp-1"
            val deviceId = "dev-primary-1"
            sqliteDb.execSQL(
                """
                INSERT INTO businesses (
                    id, central_business_id, business_name, owner_name, owner_phone,
                    business_address, business_status, registration_status, identity_verified_at,
                    business_timezone, created_at, updated_at
                ) VALUES (
                    '$businessId', NULL, 'Zamira Parity', 'Nizam', '08123456789',
                    'Jl. Anggrek', 'ACTIVE', 'LOCAL_ONLY', NULL,
                    'Asia/Jakarta', 1735689600000, 1735689600000
                )
                """.trimIndent()
            )
            sqliteDb.execSQL(
                """
                INSERT INTO users (
                    id, business_id, display_name, phone, pin_hash, pin_salt,
                    role, status, created_at, last_login_at, must_change_pin
                ) VALUES
                    ('$ownerId', '$businessId', 'Nizam Owner', '08123456789', '${ownerHash.pinHash}', '${ownerHash.pinSalt}', 'OWNER', 'ACTIVE', 1735689601000, NULL, 0),
                    ('$empId', '$businessId', 'Kasir Parity', NULL, '${empHash.pinHash}', '${empHash.pinSalt}', 'EMPLOYEE', 'ACTIVE', 1735689602000, NULL, 1)
                """.trimIndent()
            )
            sqliteDb.execSQL(
                """
                INSERT INTO user_permissions (
                    id, business_id, user_id, permission_code, is_allowed, created_at, updated_at
                ) VALUES (
                    'perm-parity-1', '$businessId', '$empId', 'ORDER_CREATE', 1, 1735689603000, 1735689603000
                )
                """.trimIndent()
            )
            sqliteDb.execSQL(
                """
                INSERT INTO registered_devices (
                    id, business_id, device_name, device_type, app_installation_id,
                    central_device_id, is_primary, status, registered_at, last_seen_at
                ) VALUES (
                    '$deviceId', '$businessId', 'Pixel Parity', 'PHONE', 'inst-parity-1',
                    NULL, 1, 'ACTIVE', 1735689604000, 1735689604000
                )
                """.trimIndent()
            )
            sqliteDb.execSQL(
                """
                INSERT INTO user_sessions (
                    id, business_id, user_id, device_id, started_at, last_activity_at, locked_at, ended_at, status
                ) VALUES (
                    'sess-parity-1', '$businessId', '$ownerId', '$deviceId', 1735689605000, 1735689605000, NULL, NULL, 'ACTIVE'
                )
                """.trimIndent()
            )
            sqliteDb.execSQL(
                """
                INSERT INTO business_security_settings (
                    business_id, idle_timeout, background_timeout, updated_at
                ) VALUES (
                    '$businessId', 'FIVE_MINUTES', 'TEN_MINUTES', 1735689606000
                )
                """.trimIndent()
            )
        } finally {
            sqliteDb.close()
        }
    }

    @Test
    fun `missing managed triggers are installed and canonical triggers preserve unmanaged triggers on open`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "trigger_missing_${UUID.randomUUID()}.db"
        try {
            val db1 = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
                .addCallback(AppDatabase.constraintCallback)
                .build()
            try {
                val sqlite = db1.openHelper.writableDatabase
                // Install an unmanaged custom trigger and drop two canonical triggers
                sqlite.execSQL("DROP TRIGGER `trg_audit_logs_no_update`")
                sqlite.execSQL("DROP TRIGGER `trg_users_preserve_active_owner_delete`")
                sqlite.execSQL(
                    """
                    CREATE TRIGGER `trg_unmanaged_custom_marker`
                    AFTER INSERT ON `businesses`
                    BEGIN
                        SELECT 1;
                    END
                    """.trimIndent()
                )
            } finally {
                db1.close()
            }

            // Reopen: missing canonical triggers must be restored and unmanaged trigger kept untouched
            val db2 = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
                .addCallback(AppDatabase.constraintCallback)
                .build()
            try {
                val sqlite = db2.openHelper.writableDatabase
                AppDatabase.verifyManagedTriggersStrict(sqlite)

                val allTriggers = readAllTriggers(sqlite)
                assertTrue(allTriggers.containsKey("trg_unmanaged_custom_marker"))
                assertTrue(allTriggers["trg_unmanaged_custom_marker"]!!.contains("AFTER INSERT ON `businesses`"))
                assertEquals(AppDatabase.canonicalTriggerSpecs().size + 1, allTriggers.size)

                // Re-running installConstraintTriggers leaves canonical + unmanaged intact cleanly
                AppDatabase.installConstraintTriggers(sqlite)
                assertTrue(readAllTriggers(sqlite).containsKey("trg_unmanaged_custom_marker"))
            } finally {
                db2.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }

    @Test
    fun `drifted managed trigger with wrong SQL is safely replaced and constraint enforcement is restored`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "trigger_drift_${UUID.randomUUID()}.db"
        try {
            val db1 = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
                .addCallback(AppDatabase.constraintCallback)
                .build()
            try {
                val sqlite = db1.openHelper.writableDatabase
                // Seed business + user + audit row
                val fastHasher = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000)
                val hash = fastHasher.hashPin("123456")
                sqlite.execSQL(
                    """
                    INSERT INTO businesses (
                        id, central_business_id, business_name, owner_name, owner_phone,
                        business_address, business_status, registration_status, identity_verified_at,
                        business_timezone, created_at, updated_at
                    ) VALUES ('b1', NULL, 'Zamira', 'Nizam', NULL, NULL, 'ACTIVE', 'LOCAL_ONLY', NULL, 'Asia/Jakarta', 1, 1)
                    """.trimIndent()
                )
                sqlite.execSQL(
                    """
                    INSERT INTO users (
                        id, business_id, display_name, phone, pin_hash, pin_salt,
                        role, status, created_at, last_login_at, must_change_pin
                    ) VALUES ('u1', 'b1', 'Nizam', NULL, '${hash.pinHash}', '${hash.pinSalt}', 'OWNER', 'ACTIVE', 1, NULL, 0)
                    """.trimIndent()
                )
                sqlite.execSQL(
                    """
                    INSERT INTO audit_logs (
                        id, business_id, actor_user_id, actor_type, action, entity_type, entity_id, created_at
                    ) VALUES ('a1', 'b1', 'u1', 'USER', 'TEST', 'USER', 'u1', 1)
                    """.trimIndent()
                )

                // Replace two managed triggers with drifted/broken SQL and add an unmanaged trigger
                sqlite.execSQL("DROP TRIGGER `trg_audit_logs_no_update`")
                sqlite.execSQL(
                    """
                    CREATE TRIGGER `trg_audit_logs_no_update`
                    BEFORE UPDATE ON `audit_logs`
                    WHEN 0
                    BEGIN
                        SELECT RAISE(ABORT, 'tampered no-op');
                    END
                    """.trimIndent()
                )
                sqlite.execSQL("DROP TRIGGER `trg_users_validate_insert`")
                sqlite.execSQL(
                    """
                    CREATE TRIGGER `trg_users_validate_insert`
                    BEFORE INSERT ON `users`
                    WHEN NEW.`role` = 'IMPOSSIBLE_SENTINEL'
                    BEGIN
                        SELECT RAISE(ABORT, 'tampered permissive');
                    END
                    """.trimIndent()
                )
                sqlite.execSQL(
                    """
                    CREATE TRIGGER `trg_unmanaged_audit_observer`
                    AFTER INSERT ON `audit_logs`
                    BEGIN
                        SELECT 1;
                    END
                    """.trimIndent()
                )

                // Verify the drifted trigger genuinely stopped enforcing append-only BEFORE reopen
                sqlite.execSQL("UPDATE audit_logs SET reason = 'drifted-edit' WHERE id = 'a1'")
                sqlite.query("SELECT reason FROM audit_logs WHERE id = 'a1'").use { c ->
                    assertTrue(c.moveToFirst())
                    assertEquals("drifted-edit", c.getString(0))
                }
            } finally {
                db1.close()
            }

            // Reopen via Room + constraintCallback -> must detect drift, replace triggers, and verify canonical SQL
            val db2 = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
                .addCallback(AppDatabase.constraintCallback)
                .build()
            try {
                val sqlite = db2.openHelper.writableDatabase
                val actualTriggers = readAllTriggers(sqlite)

                AppDatabase.canonicalTriggerSpecs().forEach { spec ->
                    val actualSql = actualTriggers[spec.name]
                    assertNotNull("Canonical trigger ${spec.name} missing after drift repair", actualSql)
                    assertEquals(
                        "Trigger ${spec.name} SQL in sqlite_master must match canonical SQL",
                        AppDatabase.normalizeTriggerSql(spec.createSql),
                        AppDatabase.normalizeTriggerSql(actualSql!!)
                    )
                }
                assertTrue("Unmanaged trigger must remain untouched", actualTriggers.containsKey("trg_unmanaged_audit_observer"))

                // Enforcement is restored on both repaired triggers
                var updateBlocked = false
                try {
                    sqlite.execSQL("UPDATE audit_logs SET reason = 'blocked-now' WHERE id = 'a1'")
                } catch (_: SQLiteConstraintException) {
                    updateBlocked = true
                }
                assertTrue("Repaired trg_audit_logs_no_update must abort UPDATE", updateBlocked)

                var invalidUserBlocked = false
                try {
                    sqlite.execSQL(
                        """
                        INSERT INTO users (
                            id, business_id, display_name, phone, pin_hash, pin_salt,
                            role, status, created_at, last_login_at, must_change_pin
                        ) VALUES ('u2', 'b1', 'Bad', NULL, 'h', 's', 'INVALID_ROLE', 'ACTIVE', 1, NULL, 0)
                        """.trimIndent()
                    )
                } catch (_: SQLiteConstraintException) {
                    invalidUserBlocked = true
                }
                assertTrue("Repaired trg_users_validate_insert must abort invalid role", invalidUserBlocked)
            } finally {
                db2.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }

    @Test
    fun `read-only database open with drifted trigger fails fast with diagnostic message`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "trigger_readonly_${UUID.randomUUID()}.db"
        try {
            val db1 = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
                .addCallback(AppDatabase.constraintCallback)
                .build()
            try {
                val sqlite = db1.openHelper.writableDatabase
                sqlite.execSQL("DROP TRIGGER `trg_audit_logs_no_delete`")
                sqlite.execSQL(
                    """
                    CREATE TRIGGER `trg_audit_logs_no_delete`
                    BEFORE DELETE ON `audit_logs`
                    WHEN 0
                    BEGIN
                        SELECT RAISE(ABORT, 'tampered delete');
                    END
                    """.trimIndent()
                )
            } finally {
                db1.close()
            }

            val roDb = SQLiteDatabase.openDatabase(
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
                            roDb.rawQuery(sql, bindArgs)
                        }
                        else -> throw UnsupportedOperationException("Unexpected method ${method.name}")
                    }
                } as SupportSQLiteDatabase

                var failedFast = false
                var message = ""
                try {
                    AppDatabase.constraintCallback.onOpen(roSupport)
                } catch (e: IllegalStateException) {
                    failedFast = true
                    message = e.message.orEmpty()
                }
                assertTrue("Read-only open with drifted trigger must fail fast", failedFast)
                assertTrue(message.contains("trg_audit_logs_no_delete"))
                assertTrue(message.contains("readOnly=true"))
            } finally {
                roDb.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }

    @Test
    fun `fresh v7 database and migrated v5-to-v7 database have full schema, index, partial index, FK, trigger, identity hash, and behavior parity`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val freshDbName = "parity_fresh_${UUID.randomUUID()}.db"
        val migratedDbName = "parity_migrated_${UUID.randomUUID()}.db"

        try {
            val freshDb = Room.databaseBuilder(context, HistoricalV9AppDatabase::class.java, freshDbName)
                .addCallback(AppDatabase.constraintCallback)
                .build()

            createSeededV5Database(context, migratedDbName)
            val migratedDb = Room.databaseBuilder(context, HistoricalV9AppDatabase::class.java, migratedDbName)
                .addMigrations(AppDatabase.MIGRATION_5_6, AppDatabase.MIGRATION_6_7, AppDatabase.MIGRATION_7_8, AppDatabase.MIGRATION_8_9)
                .addCallback(AppDatabase.constraintCallback)
                .build()

            try {
                val freshSqlite = freshDb.openHelper.writableDatabase
                val migratedSqlite = migratedDb.openHelper.writableDatabase

                assertEquals(9, freshSqlite.version)
                assertEquals(9, migratedSqlite.version)

                // A6, A7, and all 12 Domain B tables must be empty (0 rows) after fresh install & after v5 -> v7 migration
                assertEquals(0, freshDb.auditLogDao().countAll())
                assertEquals(0, freshDb.onboardingProgressDao().countAll())
                assertEquals(0, freshDb.customerDao().countAll())
                assertEquals(0, freshDb.serviceCategoryDao().countAll())
                assertEquals(0, migratedDb.auditLogDao().countAll())
                assertEquals(0, migratedDb.onboardingProgressDao().countAll())
                assertEquals(0, migratedDb.customerDao().countAll())
                assertEquals(0, migratedDb.serviceCategoryDao().countAll())

                // Identity hash parity with 9.json
                val expectedHash = readSchemaFile(9).getString("identityHash")
                assertEquals("0e0ddddb700db707513678d44d421b05", expectedHash)
                assertEquals(expectedHash, readIdentityHash(freshSqlite))
                assertEquals(expectedHash, readIdentityHash(migratedSqlite))

                // Table list and sqlite_master CREATE TABLE SQL parity (27 tables: 8 Domain A + 12 Domain B + 1 G3 + 6 M3-B1 H2/E11-E15)
                val expectedTables = setOf(
                    "businesses",
                    "users",
                    "user_permissions",
                    "registered_devices",
                    "user_sessions",
                    "business_security_settings",
                    "audit_logs",
                    "onboarding_progress",
                    "customers",
                    "customer_notes",
                    "customer_preferences",
                    "customer_follow_ups",
                    "service_categories",
                    "services",
                    "service_variants",
                    "service_additional_fees",
                    "orders",
                    "order_items",
                    "order_adjustments",
                    "order_revisions",
                    "document_number_sequences",
                    "license_cache",
                    "perfume_partner_profiles",
                    "partner_program_rules",
                    "partner_credit_lots",
                    "partner_credit_transactions",
                    "partner_credit_usage_allocations"
                )
                val freshTables = listDomainTables(freshSqlite)
                val migratedTables = listDomainTables(migratedSqlite)
                assertEquals(expectedTables, freshTables)
                assertEquals(expectedTables, migratedTables)

                // Guard against out-of-scope tables (B5, B14, B15)
                listOf("customer_consents", "order_work_groups", "order_work_group_items").forEach { forbidden ->
                    assertFalse("Forbidden table $forbidden must not exist", freshTables.contains(forbidden))
                    assertFalse("Forbidden table $forbidden must not exist", migratedTables.contains(forbidden))
                }

                val freshTableSqls = readDomainTableDefinitions(freshSqlite)
                val migratedTableSqls = readDomainTableDefinitions(migratedSqlite)
                assertEquals(expectedTables, freshTableSqls.keys)
                assertEquals(expectedTables, migratedTableSqls.keys)

                // Column affinity, notnull, default, pk, foreign keys, indexes, and sqlite_master table SQL parity per table
                expectedTables.sorted().forEach { table ->
                    val freshRawSql = freshTableSqls[table]
                    val migratedRawSql = migratedTableSqls[table]
                    assertNotNull("Fresh v7 sqlite_master SQL missing for table `$table`", freshRawSql)
                    assertNotNull("Migrated v5->v7 sqlite_master SQL missing for table `$table`", migratedRawSql)
                    assertEquals(
                        "Table definition SQL parity mismatch in sqlite_master for table `$table`",
                        normalizeTableSql(freshRawSql!!),
                        normalizeTableSql(migratedRawSql!!)
                    )

                    val freshSnapshot = captureTableSnapshot(freshSqlite, table)
                    val migratedSnapshot = captureTableSnapshot(migratedSqlite, table)
                    assertEquals("Column parity mismatch on table `$table`", freshSnapshot.columns, migratedSnapshot.columns)
                    assertEquals("ForeignKey parity mismatch on table `$table`", freshSnapshot.foreignKeys, migratedSnapshot.foreignKeys)
                    assertEquals("Index parity mismatch on table `$table`", freshSnapshot.indices, migratedSnapshot.indices)
                }

                // Partial index SQL parity (including WHERE clauses on all 5 canonical partial indexes)
                val freshPartialIndices = readPartialIndexDefinitions(freshSqlite)
                val migratedPartialIndices = readPartialIndexDefinitions(migratedSqlite)
                assertEquals(HistoricalV9AppDatabase.canonicalPartialIndexSpecsV9().size, freshPartialIndices.size)
                assertEquals(freshPartialIndices, migratedPartialIndices)
                HistoricalV9AppDatabase.canonicalPartialIndexSpecsV9().forEach { spec ->
                    val sql = freshPartialIndices[spec.name]
                    assertNotNull("Missing partial index ${spec.name}", sql)
                    assertTrue("Partial index ${spec.name} must contain WHERE predicate", sql!!.contains("WHERE", ignoreCase = true))
                }

                // Trigger parity across all 69 canonical triggers (24 Domain A + 27 Domain B + 3 Domain G3 + 15 M3-B1 H2/E11-E15)
                val freshTriggers = readAllTriggers(freshSqlite).mapValues { AppDatabase.normalizeTriggerSql(it.value) }
                val migratedTriggers = readAllTriggers(migratedSqlite).mapValues { AppDatabase.normalizeTriggerSql(it.value) }
                assertEquals(69, HistoricalV9AppDatabase.canonicalTriggerSpecsV9().size)
                assertEquals(HistoricalV9AppDatabase.canonicalTriggerSpecsV9().size, freshTriggers.size)
                assertEquals(freshTriggers, migratedTriggers)

                // Foreign key integrity check clean on both
                assertFalse(freshSqlite.query("PRAGMA foreign_key_check").use { it.moveToNext() })
                assertFalse(migratedSqlite.query("PRAGMA foreign_key_check").use { it.moveToNext() })

                // Behavioral constraint parity: seed equivalent business on fresh & test invalid ops on both
                seedMinimalBusinessOnFresh(freshSqlite)
                listOf(freshSqlite to "biz-fresh-beh", migratedSqlite to "biz-parity-1").forEach { (sqlite, bizId) ->
                    assertConstraintRejected {
                        sqlite.execSQL("UPDATE businesses SET business_status = 'BROKEN' WHERE id = ?", arrayOf(bizId))
                    }
                    assertConstraintRejected {
                        sqlite.execSQL(
                            "INSERT INTO audit_logs (id, business_id, actor_user_id, actor_type, action, entity_type, entity_id, created_at) VALUES (?, ?, NULL, 'USER', 'A', 'USER', 'u', 1)",
                            arrayOf(UUID.randomUUID().toString(), bizId)
                        )
                    }
                    assertConstraintRejected {
                        sqlite.execSQL(
                            "INSERT INTO onboarding_progress (id, business_id, step_code, status, completed_at, updated_at) VALUES (?, ?, 'STEP_1', 'COMPLETED', NULL, 1)",
                            arrayOf(UUID.randomUUID().toString(), bizId)
                        )
                    }
                    assertConstraintRejected {
                        sqlite.execSQL(
                            """
                            INSERT INTO customers (
                                id, business_id, customer_number, name, normalized_name,
                                phone, normalized_phone, address, notes, status, credit_limit_amount, created_at, updated_at
                            ) VALUES (?, ?, 'PEL-00001', 'Budi', 'budi', '0812', NULL, NULL, NULL, 'ACTIVE', 0, 1, 1)
                            """.trimIndent(),
                            arrayOf(UUID.randomUUID().toString(), bizId)
                        )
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

    private fun readPartialIndexDefinitions(db: SupportSQLiteDatabase): Map<String, String> {
        val out = linkedMapOf<String, String>()
        db.query("SELECT name, sql FROM sqlite_master WHERE type = 'index' AND sql LIKE '%WHERE%' ORDER BY name ASC").use { c ->
            while (c.moveToNext()) {
                out[c.getString(0)] = AppDatabase.normalizeTriggerSql(c.getString(1) ?: "")
            }
        }
        return out
    }

    private fun seedMinimalBusinessOnFresh(sqlite: SupportSQLiteDatabase) {
        sqlite.execSQL(
            """
            INSERT INTO businesses (
                id, central_business_id, business_name, owner_name, owner_phone,
                business_address, business_status, registration_status, identity_verified_at,
                business_timezone, created_at, updated_at
            ) VALUES (
                'biz-fresh-beh', NULL, 'Zamira Fresh', 'Nizam', NULL,
                NULL, 'ACTIVE', 'LOCAL_ONLY', NULL,
                'Asia/Jakarta', 1735689600000, 1735689600000
            )
            """.trimIndent()
        )
    }

    private fun readIdentityHash(db: SupportSQLiteDatabase): String {
        return db.query("SELECT identity_hash FROM room_master_table WHERE id = 42 LIMIT 1").use { c ->
            assertTrue("room_master_table must contain row 42", c.moveToFirst())
            c.getString(0)
        }
    }

    @Test
    fun `normalizeTableSql ignores formatting differences while preserving semantic SQL differences`() {
        val formattedA = """
            CREATE TABLE IF NOT EXISTS `sample_items` (
                `id` TEXT NOT NULL,
                `label` TEXT NOT NULL DEFAULT 'FIVE  MINUTES',
                PRIMARY KEY(`id`),
                FOREIGN KEY (`id`) REFERENCES `businesses` (`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            );
        """.trimIndent()
        val formattedB =
            "CREATE TABLE `sample_items`(`id` TEXT NOT NULL,`label` TEXT NOT NULL DEFAULT 'FIVE  MINUTES',PRIMARY KEY(`id`),FOREIGN KEY(`id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT)"
        assertEquals(normalizeTableSql(formattedA), normalizeTableSql(formattedB))

        val differentDefault = formattedB.replace("'FIVE  MINUTES'", "'FIVE MINUTES'")
        val differentNullability = formattedB.replace("`label` TEXT NOT NULL", "`label` TEXT")
        val differentOnDelete = formattedB.replace("ON DELETE RESTRICT", "ON DELETE CASCADE")
        assertNotEquals(normalizeTableSql(formattedB), normalizeTableSql(differentDefault))
        assertNotEquals(normalizeTableSql(formattedB), normalizeTableSql(differentNullability))
        assertNotEquals(normalizeTableSql(formattedB), normalizeTableSql(differentOnDelete))
    }

    private fun listDomainTables(db: SupportSQLiteDatabase): Set<String> {
        val out = mutableSetOf<String>()
        db.query("SELECT name FROM sqlite_master WHERE type = 'table'").use { c ->
            while (c.moveToNext()) {
                val name = c.getString(0)
                if (isDomainTableName(name)) {
                    out.add(name)
                }
            }
        }
        return out
    }

    private fun readDomainTableDefinitions(db: SupportSQLiteDatabase): Map<String, String> {
        val out = linkedMapOf<String, String>()
        db.query("SELECT name, sql FROM sqlite_master WHERE type = 'table' ORDER BY name ASC").use { c ->
            while (c.moveToNext()) {
                val name = c.getString(0)
                if (isDomainTableName(name)) {
                    out[name] = c.getString(1) ?: ""
                }
            }
        }
        return out
    }

    private fun isDomainTableName(name: String): Boolean {
        return !name.startsWith("sqlite_") &&
            name != "android_metadata" &&
            name != "room_master_table"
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
            collapsed.append(sql[i++]) // opening quote/bracket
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

    private fun readAllTriggers(db: SupportSQLiteDatabase): Map<String, String> {
        val out = linkedMapOf<String, String>()
        db.query("SELECT name, sql FROM sqlite_master WHERE type = 'trigger' ORDER BY name ASC").use { c ->
            while (c.moveToNext()) {
                out[c.getString(0)] = c.getString(1) ?: ""
            }
        }
        return out
    }

    private fun captureTableSnapshot(db: SupportSQLiteDatabase, table: String): TableSchemaSnapshot {
        val columns = mutableListOf<ColumnSignature>()
        db.query("PRAGMA table_info(`$table`)").use { c ->
            val nameIdx = c.getColumnIndexOrThrow("name")
            val typeIdx = c.getColumnIndexOrThrow("type")
            val notNullIdx = c.getColumnIndexOrThrow("notnull")
            val dfltIdx = c.getColumnIndexOrThrow("dflt_value")
            val pkIdx = c.getColumnIndexOrThrow("pk")
            while (c.moveToNext()) {
                columns.add(
                    ColumnSignature(
                        name = c.getString(nameIdx),
                        type = c.getString(typeIdx),
                        notNull = c.getInt(notNullIdx),
                        defaultValue = c.getString(dfltIdx),
                        primaryKey = c.getInt(pkIdx)
                    )
                )
            }
        }

        val foreignKeys = mutableListOf<ForeignKeySignature>()
        val fkGroups = linkedMapOf<Int, MutableList<Triple<Int, ForeignKeySignature, Unit>>>()
        db.query("PRAGMA foreign_key_list(`$table`)").use { c ->
            val idIdx = c.getColumnIndexOrThrow("id")
            val seqIdx = c.getColumnIndexOrThrow("seq")
            val tableIdx = c.getColumnIndexOrThrow("table")
            val fromIdx = c.getColumnIndexOrThrow("from")
            val toIdx = c.getColumnIndexOrThrow("to")
            val onUpdateIdx = c.getColumnIndexOrThrow("on_update")
            val onDeleteIdx = c.getColumnIndexOrThrow("on_delete")
            while (c.moveToNext()) {
                val id = c.getInt(idIdx)
                val seq = c.getInt(seqIdx)
                val sig = ForeignKeySignature(
                    table = c.getString(tableIdx),
                    from = c.getString(fromIdx),
                    to = c.getString(toIdx),
                    onUpdate = c.getString(onUpdateIdx),
                    onDelete = c.getString(onDeleteIdx)
                )
                fkGroups.getOrPut(id) { mutableListOf() }.add(Triple(seq, sig, Unit))
            }
        }
        fkGroups.values.forEach { group ->
            group.sortedBy { it.first }.forEach { foreignKeys.add(it.second) }
        }
        val sortedFks = foreignKeys.sortedWith(compareBy({ it.table }, { it.from }, { it.to }))

        val indices = mutableListOf<IndexSignature>()
        val rawIndices = mutableListOf<Pair<String, Int>>()
        db.query("PRAGMA index_list(`$table`)").use { c ->
            val nameIdx = c.getColumnIndexOrThrow("name")
            val uniqueIdx = c.getColumnIndexOrThrow("unique")
            while (c.moveToNext()) {
                val idxName = c.getString(nameIdx)
                if (!idxName.startsWith("sqlite_autoindex_")) {
                    rawIndices.add(idxName to c.getInt(uniqueIdx))
                }
            }
        }
        rawIndices.sortedBy { it.first }.forEach { (idxName, unique) ->
            val cols = mutableListOf<Pair<Int, String>>()
            db.query("PRAGMA index_info(`$idxName`)").use { c ->
                val seqIdx = c.getColumnIndexOrThrow("seqno")
                val nameIdx = c.getColumnIndexOrThrow("name")
                while (c.moveToNext()) {
                    cols.add(c.getInt(seqIdx) to c.getString(nameIdx))
                }
            }
            indices.add(
                IndexSignature(
                    name = idxName,
                    unique = unique,
                    columns = cols.sortedBy { it.first }.map { it.second }
                )
            )
        }

        return TableSchemaSnapshot(
            columns = columns,
            foreignKeys = sortedFks,
            indices = indices
        )
    }

    private inline fun assertConstraintRejected(block: () -> Unit) {
        var rejected = false
        try {
            block()
        } catch (_: SQLiteConstraintException) {
            rejected = true
        }
        assertTrue("Expected SQLiteConstraintException", rejected)
    }
}
