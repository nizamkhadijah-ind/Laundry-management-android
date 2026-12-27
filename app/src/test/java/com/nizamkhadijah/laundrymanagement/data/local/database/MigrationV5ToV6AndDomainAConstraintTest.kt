package com.nizamkhadijah.laundrymanagement.data.local.database

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.local.entity.AuditLogEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.OnboardingProgressEntity
import com.nizamkhadijah.laundrymanagement.data.repository.UserRepositoryImpl
import com.nizamkhadijah.laundrymanagement.domain.model.AuditActorType
import com.nizamkhadijah.laundrymanagement.domain.model.PinVerificationResult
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

@RunWith(RobolectricTestRunner::class)
class MigrationV5ToV6AndDomainAConstraintTest {

    private fun createV5DatabaseFromSchema(
        context: Context,
        dbName: String,
        seedBlock: (SQLiteDatabase) -> Unit = {}
    ) {
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()
        if (dbFile.exists()) dbFile.delete()

        val dbFqn = AppDatabase::class.java.name
        val schemaFile = listOf(
            File("schemas/$dbFqn/5.json"),
            File("app/schemas/$dbFqn/5.json")
        ).firstOrNull { it.exists() }
            ?: error("Schema file 5.json not found")
        val schemaJson = schemaFile.readText()
        val root = JSONObject(schemaJson).getJSONObject("database")
        val entities = root.getJSONArray("entities")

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
            seedBlock(sqliteDb)
        } finally {
            sqliteDb.close()
        }
    }

    private fun deleteDbFiles(context: Context, dbName: String) {
        val dbFile = context.getDatabasePath(dbName)
        dbFile.delete()
        File("${dbFile.absolutePath}-wal").delete()
        File("${dbFile.absolutePath}-shm").delete()
    }

    private fun listTables(db: SupportSQLiteDatabase): Set<String> {
        val tables = mutableSetOf<String>()
        db.query("SELECT name FROM sqlite_master WHERE type = 'table'").use { cursor ->
            while (cursor.moveToNext()) tables.add(cursor.getString(0))
        }
        return tables
    }

    @Test
    fun `fresh v6 database creates all 8 Domain A tables with foreign keys and triggers active`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "fresh_v6_full_${UUID.randomUUID()}.db"

        try {
            val db = AppDatabase.getInstanceForTestOrFresh(context, dbName)
            try {
                val sqliteDb = db.openHelper.writableDatabase
                assertEquals(AppDatabase.DATABASE_VERSION, sqliteDb.version)

                val tables = listTables(sqliteDb)
                assertTrue(
                    tables.containsAll(
                        listOf(
                            "businesses",
                            "users",
                            "user_permissions",
                            "registered_devices",
                            "user_sessions",
                            "business_security_settings",
                            "audit_logs",
                            "onboarding_progress"
                        )
                    )
                )
                assertEquals(0, db.auditLogDao().countAll())
                assertEquals(0, db.onboardingProgressDao().countAll())
                assertForeignKeyEnforcement(sqliteDb)
                verifyDomainAConstraintsOnDatabase(db, sqliteDb)
            } finally {
                db.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }

    @Test
    fun `migrate 5 to 6 on empty v5 database succeeds and leaves audit_logs and onboarding_progress empty`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "empty_v5_to_v6_${UUID.randomUUID()}.db"

        try {
            createV5DatabaseFromSchema(context, dbName)
            val upgraded = Room.databaseBuilder(context, HistoricalV9AppDatabase::class.java, dbName)
                .addMigrations(AppDatabase.MIGRATION_5_6, AppDatabase.MIGRATION_6_7, AppDatabase.MIGRATION_7_8, AppDatabase.MIGRATION_8_9)
                .build()
            try {
                val sqliteDb = upgraded.openHelper.writableDatabase
                assertEquals(9, sqliteDb.version)
                assertEquals(0, upgraded.businessDao().count())
                assertEquals(0, upgraded.userDao().countAll())
                assertEquals(0, upgraded.auditLogDao().countAll())
                assertEquals(0, upgraded.onboardingProgressDao().countAll())
                assertForeignKeyEnforcement(sqliteDb)
            } finally {
                upgraded.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }

    @Test
    fun `migrate 5 to 6 preserves all v5 fixtures, hashes, PIN login, leaves A6 and A7 empty, and enforces Domain A constraints`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "rich_v5_to_v6_${UUID.randomUUID()}.db"
        val businessId = UUID.randomUUID().toString()
        val ownerId = UUID.randomUUID().toString()
        val empActiveId = UUID.randomUUID().toString()
        val empTempPinId = UUID.randomUUID().toString()
        val permId = UUID.randomUUID().toString()
        val primaryDeviceId = UUID.randomUUID().toString()
        val secondaryDeviceId = UUID.randomUUID().toString()
        val activeSessionId = UUID.randomUUID().toString()
        val lockedSessionId = UUID.randomUUID().toString()
        val endedSessionId = UUID.randomUUID().toString()

        val fastHasher = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000)
        val ownerHash = fastHasher.hashPin("123456")
        val empHash = fastHasher.hashPin("654321")
        val empTempHash = fastHasher.hashPin("246813")

        try {
            createV5DatabaseFromSchema(context, dbName) { db ->
                db.execSQL(
                    """
                    INSERT INTO businesses (
                        id, central_business_id, business_name, owner_name, owner_phone,
                        business_address, business_status, registration_status, identity_verified_at,
                        business_timezone, created_at, updated_at
                    ) VALUES (
                        '$businessId', NULL, 'Zamira Wash V5 Lengkap', 'Nizam', '08123456789',
                        'Jl. Mawar No. 9', 'ACTIVE', 'LOCAL_ONLY', NULL,
                        'Asia/Jakarta', 1735689600000, 1735689605000
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO users (
                        id, business_id, display_name, phone, pin_hash, pin_salt,
                        role, status, created_at, last_login_at, must_change_pin
                    ) VALUES
                        ('$ownerId', '$businessId', 'Nizam Owner', '08123456789', '${ownerHash.pinHash}', '${ownerHash.pinSalt}', 'OWNER', 'ACTIVE', 1735689610000, 1735689615000, 0),
                        ('$empActiveId', '$businessId', 'Kasir Aktif', '08129990001', '${empHash.pinHash}', '${empHash.pinSalt}', 'EMPLOYEE', 'ACTIVE', 1735689611000, 1735689616000, 0),
                        ('$empTempPinId', '$businessId', 'Kasir Baru', NULL, '${empTempHash.pinHash}', '${empTempHash.pinSalt}', 'EMPLOYEE', 'INACTIVE', 1735689612000, NULL, 1)
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO user_permissions (
                        id, business_id, user_id, permission_code, is_allowed, created_at, updated_at
                    ) VALUES (
                        '$permId', '$businessId', '$empActiveId', 'ORDER_CREATE', 1, 1735689613000, 1735689614000
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO registered_devices (
                        id, business_id, device_name, device_type, app_installation_id,
                        central_device_id, is_primary, status, registered_at, last_seen_at
                    ) VALUES
                        ('$primaryDeviceId', '$businessId', 'Pixel Utama', 'PHONE', '${UUID.randomUUID()}', NULL, 1, 'ACTIVE', 1735689615000, 1735689619000),
                        ('$secondaryDeviceId', '$businessId', 'Tablet Lama', 'TABLET', '${UUID.randomUUID()}', NULL, 0, 'REVOKED', 1735689615500, 1735689616000)
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO user_sessions (
                        id, business_id, user_id, device_id, started_at, last_activity_at, locked_at, ended_at, status
                    ) VALUES
                        ('$activeSessionId', '$businessId', '$ownerId', '$primaryDeviceId', 1735689620000, 1735689625000, NULL, NULL, 'ACTIVE'),
                        ('$lockedSessionId', '$businessId', '$empActiveId', '$primaryDeviceId', 1735689618000, 1735689618500, 1735689619000, NULL, 'LOCKED'),
                        ('$endedSessionId', '$businessId', '$ownerId', '$primaryDeviceId', 1735689610000, 1735689611000, NULL, 1735689612000, 'ENDED')
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO business_security_settings (
                        business_id, idle_timeout, background_timeout, updated_at
                    ) VALUES (
                        '$businessId', 'TEN_MINUTES', 'NEVER', 1735689630000
                    )
                    """.trimIndent()
                )
            }

            // Opening v5 DB without MIGRATION_5_6 must fail cleanly rather than wipe data
            val missingMigrationDb = Room.databaseBuilder(context, HistoricalV9AppDatabase::class.java, dbName).build()
            var missingMigrationFailed = false
            try {
                missingMigrationDb.businessDao().getPrimaryBusiness()
            } catch (_: IllegalStateException) {
                missingMigrationFailed = true
            } finally {
                missingMigrationDb.close()
            }
            assertTrue(missingMigrationFailed)

            val upgraded = Room.databaseBuilder(context, HistoricalV9AppDatabase::class.java, dbName)
                .addMigrations(AppDatabase.MIGRATION_5_6, AppDatabase.MIGRATION_6_7, AppDatabase.MIGRATION_7_8, AppDatabase.MIGRATION_8_9)
                .build()
            try {
                val sqliteDb = upgraded.openHelper.writableDatabase
                assertEquals(9, sqliteDb.version)
                assertForeignKeyEnforcement(sqliteDb)

                // Zero synthetic historical audits or onboarding progress created by migration
                assertEquals(0, upgraded.auditLogDao().countAll())
                assertEquals(0, upgraded.onboardingProgressDao().countAll())

                // All A1-A5 & A11 rows preserved intact
                assertEquals(1, upgraded.businessDao().count())
                assertEquals("Zamira Wash V5 Lengkap", upgraded.businessDao().getPrimaryBusiness()!!.businessName)

                assertEquals(3, upgraded.userDao().countAll())
                val migratedOwner = upgraded.userDao().getUserById(ownerId)!!
                assertEquals(ownerHash.pinHash, migratedOwner.pinHash)
                assertEquals(ownerHash.pinSalt, migratedOwner.pinSalt)
                assertEquals(0, migratedOwner.mustChangePin)

                val migratedTempEmp = upgraded.userDao().getUserById(empTempPinId)!!
                assertEquals(1, migratedTempEmp.mustChangePin)
                assertEquals("INACTIVE", migratedTempEmp.status)

                assertEquals(1, upgraded.userPermissionDao().countAll())
                assertEquals(1, upgraded.userPermissionDao().getPermission(businessId, empActiveId, "ORDER_CREATE")?.isAllowed)

                assertEquals(2, upgraded.registeredDeviceDao().countAll())
                assertEquals(3, upgraded.userSessionDao().countAll())

                val settings = upgraded.businessSecuritySettingsDao().getByBusinessId(businessId)!!
                assertEquals("TEN_MINUTES", settings.idleTimeout)
                assertEquals("NEVER", settings.backgroundTimeout)

                // Existing PIN verification still succeeds after migration
                val userRepo = UserRepositoryImpl(
                    upgraded.userDao(),
                    DatabaseOperationCoordinator(isMainThread = { false }),
                    fastHasher
                )
                val ownerPinCheck = userRepo.verifyUserPin(ownerId, "123456")
                assertTrue(ownerPinCheck is PinVerificationResult.Verified)
                val empPinCheck = userRepo.verifyUserPin(empActiveId, "654321")
                assertTrue(empPinCheck is PinVerificationResult.Verified)

                verifyDomainAConstraintsOnDatabase(upgraded, sqliteDb, existingBusinessId = businessId, existingOwnerId = ownerId, existingEmployeeId = empActiveId)
                verifyAuditQueryPlansUseIndices(sqliteDb)
            } finally {
                upgraded.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }

    @Test
    fun `migrate 5 to 6 preflight rejects corrupt LOCKED session missing locked_at and leaves DB at version 5 intact`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "corrupt_v5_locked_${UUID.randomUUID()}.db"
        val businessId = UUID.randomUUID().toString()
        val ownerId = UUID.randomUUID().toString()
        val deviceId = UUID.randomUUID().toString()
        val corruptSessionId = UUID.randomUUID().toString()
        val hash = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000).hashPin("123456")

        try {
            createV5DatabaseFromSchema(context, dbName) { db ->
                db.execSQL(
                    """
                    INSERT INTO businesses (
                        id, central_business_id, business_name, owner_name, owner_phone,
                        business_address, business_status, registration_status, identity_verified_at,
                        business_timezone, created_at, updated_at
                    ) VALUES (
                        '$businessId', NULL, 'Zamira Corrupt', 'Nizam', NULL,
                        NULL, 'ACTIVE', 'LOCAL_ONLY', NULL,
                        'Asia/Jakarta', 1735689600000, 1735689600000
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO users (
                        id, business_id, display_name, phone, pin_hash, pin_salt,
                        role, status, created_at, last_login_at, must_change_pin
                    ) VALUES (
                        '$ownerId', '$businessId', 'Nizam', NULL, '${hash.pinHash}', '${hash.pinSalt}',
                        'OWNER', 'ACTIVE', 1735689601000, NULL, 0
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO registered_devices (
                        id, business_id, device_name, device_type, app_installation_id,
                        central_device_id, is_primary, status, registered_at, last_seen_at
                    ) VALUES (
                        '$deviceId', '$businessId', 'Pixel', 'PHONE', '${UUID.randomUUID()}',
                        NULL, 1, 'ACTIVE', 1735689602000, NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO user_sessions (
                        id, business_id, user_id, device_id, started_at, last_activity_at, locked_at, ended_at, status
                    ) VALUES (
                        '$corruptSessionId', '$businessId', '$ownerId', '$deviceId', 1735689603000, 1735689603000, NULL, NULL, 'LOCKED'
                    )
                    """.trimIndent()
                )
            }

            val brokenUpgradeDb = Room.databaseBuilder(context, HistoricalV9AppDatabase::class.java, dbName)
                .addMigrations(AppDatabase.MIGRATION_5_6, AppDatabase.MIGRATION_6_7, AppDatabase.MIGRATION_7_8, AppDatabase.MIGRATION_8_9)
                .build()
            var preflightRejected = false
            try {
                brokenUpgradeDb.userDao().getUserById(ownerId)
            } catch (e: IllegalStateException) {
                preflightRejected = e.message?.contains("preflight", ignoreCase = true) == true
            } finally {
                brokenUpgradeDb.close()
            }
            assertTrue("Preflight wajib menolak baris LOCKED tanpa locked_at", preflightRejected)

            // Verify raw file stayed at version 5 with zero rows dropped and no partial audit_logs table
            val rawDb = SQLiteDatabase.openDatabase(context.getDatabasePath(dbName).absolutePath, null, SQLiteDatabase.OPEN_READONLY)
            try {
                assertEquals(5, rawDb.version)
                rawDb.rawQuery("SELECT COUNT(*) FROM user_sessions WHERE id = ?", arrayOf(corruptSessionId)).use { c ->
                    assertTrue(c.moveToFirst())
                    assertEquals(1, c.getInt(0))
                }
                rawDb.rawQuery("SELECT COUNT(*) FROM sqlite_master WHERE type = 'table' AND name = 'audit_logs'", null).use { c ->
                    assertTrue(c.moveToFirst())
                    assertEquals(0, c.getInt(0))
                }
            } finally {
                rawDb.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }

    @Test
    fun `migrate 5 to 6 rolls back atomically on mid-migration failure without partial tables`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "rollback_v5_v6_${UUID.randomUUID()}.db"
        val businessId = UUID.randomUUID().toString()

        try {
            createV5DatabaseFromSchema(context, dbName) { db ->
                db.execSQL(
                    """
                    INSERT INTO businesses (
                        id, central_business_id, business_name, owner_name, owner_phone,
                        business_address, business_status, registration_status, identity_verified_at,
                        business_timezone, created_at, updated_at
                    ) VALUES (
                        '$businessId', NULL, 'Zamira Rollback', 'Nizam', NULL,
                        NULL, 'ACTIVE', 'LOCAL_ONLY', NULL,
                        'Asia/Jakarta', 1735689600000, 1735689600000
                    )
                    """.trimIndent()
                )
            }

            val failingMigration = object : androidx.room.migration.Migration(5, 6) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    AppDatabase.MIGRATION_5_6.migrate(db)
                    throw IllegalStateException("Simulasi kegagalan sesudah create table sebelum commit")
                }
            }

            val db = Room.databaseBuilder(context, HistoricalV9AppDatabase::class.java, dbName)
                .addMigrations(
                    failingMigration,
                    AppDatabase.MIGRATION_6_7,
                    AppDatabase.MIGRATION_7_8,
                    AppDatabase.MIGRATION_8_9
                )
                .build()
            var threw = false
            try {
                db.businessDao().getPrimaryBusiness()
            } catch (_: IllegalStateException) {
                threw = true
            } finally {
                db.close()
            }
            assertTrue(threw)

            val rawDb = SQLiteDatabase.openDatabase(context.getDatabasePath(dbName).absolutePath, null, SQLiteDatabase.OPEN_READONLY)
            try {
                assertEquals(5, rawDb.version)
                rawDb.rawQuery("SELECT COUNT(*) FROM sqlite_master WHERE type = 'table' AND name IN ('audit_logs', 'onboarding_progress')", null).use { c ->
                    assertTrue(c.moveToFirst())
                    assertEquals(0, c.getInt(0))
                }
                rawDb.rawQuery("SELECT COUNT(*) FROM businesses WHERE id = ?", arrayOf(businessId)).use { c ->
                    assertTrue(c.moveToFirst())
                    assertEquals(1, c.getInt(0))
                }
            } finally {
                rawDb.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }

    private fun assertForeignKeyEnforcement(db: SupportSQLiteDatabase) {
        val fkEnabled = db.query("PRAGMA foreign_keys").use { c ->
            c.moveToFirst() && c.getInt(0) == 1
        }
        assertTrue("PRAGMA foreign_keys harus aktif", fkEnabled)
        db.query("PRAGMA foreign_key_check").use { c ->
            assertFalse("PRAGMA foreign_key_check harus bersih", c.moveToNext())
        }
    }

    private suspend fun verifyDomainAConstraintsOnDatabase(
        db: AppDatabase,
        sqliteDb: SupportSQLiteDatabase,
        existingBusinessId: String? = null,
        existingOwnerId: String? = null,
        existingEmployeeId: String? = null
    ) {
        val fastHasher = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000)
        val hash = fastHasher.hashPin("123456")

        val bizId = existingBusinessId ?: UUID.randomUUID().toString().also { newBiz ->
            sqliteDb.execSQL(
                """
                INSERT INTO businesses (
                    id, central_business_id, business_name, owner_name, owner_phone,
                    business_address, business_status, registration_status, identity_verified_at,
                    business_timezone, created_at, updated_at
                ) VALUES (
                    '$newBiz', NULL, 'Zamira Test Constraints', 'Nizam', NULL,
                    NULL, 'ACTIVE', 'LOCAL_ONLY', NULL,
                    'Asia/Jakarta', 1735689600000, 1735689600000
                )
                """.trimIndent()
            )
        }
        val ownerId = existingOwnerId ?: UUID.randomUUID().toString().also { newOwner ->
            sqliteDb.execSQL(
                """
                INSERT INTO users (
                    id, business_id, display_name, phone, pin_hash, pin_salt,
                    role, status, created_at, last_login_at, must_change_pin
                ) VALUES (
                    '$newOwner', '$bizId', 'Owner Test', NULL, '${hash.pinHash}', '${hash.pinSalt}',
                    'OWNER', 'ACTIVE', 1735689601000, NULL, 0
                )
                """.trimIndent()
            )
        }
        val empId = existingEmployeeId ?: UUID.randomUUID().toString().also { newEmp ->
            sqliteDb.execSQL(
                """
                INSERT INTO users (
                    id, business_id, display_name, phone, pin_hash, pin_salt,
                    role, status, created_at, last_login_at, must_change_pin
                ) VALUES (
                    '$newEmp', '$bizId', 'Emp Test', NULL, '${hash.pinHash}', '${hash.pinSalt}',
                    'EMPLOYEE', 'ACTIVE', 1735689602000, NULL, 0
                )
                """.trimIndent()
            )
        }

        // A1 businesses invalid status
        assertConstraintRejected {
            sqliteDb.execSQL("UPDATE businesses SET business_status = 'DELETED' WHERE id = ?", arrayOf(bizId))
        }
        // A2 users invalid role/must_change_pin & last-active-OWNER preservation
        assertConstraintRejected {
            sqliteDb.execSQL("UPDATE users SET must_change_pin = 2 WHERE id = ?", arrayOf(empId))
        }
        assertConstraintRejected {
            sqliteDb.execSQL("UPDATE users SET status = 'INACTIVE' WHERE id = ?", arrayOf(ownerId))
        }
        assertConstraintRejected {
            sqliteDb.execSQL("UPDATE users SET role = 'EMPLOYEE' WHERE id = ?", arrayOf(ownerId))
        }
        assertConstraintRejected {
            sqliteDb.execSQL("DELETE FROM users WHERE id = ?", arrayOf(ownerId))
        }

        // A3 user_permissions invalid is_allowed
        assertConstraintRejected {
            sqliteDb.execSQL(
                """
                INSERT INTO user_permissions (id, business_id, user_id, permission_code, is_allowed, created_at, updated_at)
                VALUES (?, ?, ?, 'ORDER_EDIT', 9, 1735689603000, 1735689603000)
                """.trimIndent(),
                arrayOf(UUID.randomUUID().toString(), bizId, empId)
            )
        }

        // A5 registered_devices invalid type/status
        assertConstraintRejected {
            sqliteDb.execSQL(
                """
                INSERT INTO registered_devices (
                    id, business_id, device_name, device_type, app_installation_id,
                    central_device_id, is_primary, status, registered_at, last_seen_at
                ) VALUES (?, ?, 'Bad', 'WATCH', ?, NULL, 0, 'ACTIVE', 1735689604000, NULL)
                """.trimIndent(),
                arrayOf(UUID.randomUUID().toString(), bizId, UUID.randomUUID().toString())
            )
        }

        // Ensure one device exists for session tests
        val testDeviceId = db.registeredDeviceDao().getPrimaryActiveDevice(bizId)?.id
            ?: UUID.randomUUID().toString().also { devId ->
                sqliteDb.execSQL(
                    """
                    INSERT INTO registered_devices (
                        id, business_id, device_name, device_type, app_installation_id,
                        central_device_id, is_primary, status, registered_at, last_seen_at
                    ) VALUES (?, ?, 'Dev Constraint', 'PHONE', ?, NULL, 1, 'ACTIVE', 1735689605000, NULL)
                    """.trimIndent(),
                    arrayOf(devId, bizId, UUID.randomUUID().toString())
                )
            }

        // A4 user_sessions state/timestamp invariants
        assertConstraintRejected {
            sqliteDb.execSQL(
                """
                INSERT INTO user_sessions (id, business_id, user_id, device_id, started_at, last_activity_at, locked_at, ended_at, status)
                VALUES (?, ?, ?, ?, 1735689606000, 1735689606000, NULL, NULL, 'LOCKED')
                """.trimIndent(),
                arrayOf(UUID.randomUUID().toString(), bizId, empId, testDeviceId)
            )
        }
        assertConstraintRejected {
            sqliteDb.execSQL(
                """
                INSERT INTO user_sessions (id, business_id, user_id, device_id, started_at, last_activity_at, locked_at, ended_at, status)
                VALUES (?, ?, ?, ?, 1735689606000, 1735689606000, 1735689607000, NULL, 'ENDED')
                """.trimIndent(),
                arrayOf(UUID.randomUUID().toString(), bizId, empId, testDeviceId)
            )
        }
        assertConstraintRejected {
            sqliteDb.execSQL(
                """
                INSERT INTO user_sessions (id, business_id, user_id, device_id, started_at, last_activity_at, locked_at, ended_at, status)
                VALUES (?, ?, ?, ?, 1735689606000, 1735689606000, 1735689607000, NULL, 'ACTIVE')
                """.trimIndent(),
                arrayOf(UUID.randomUUID().toString(), bizId, empId, testDeviceId)
            )
        }

        // A6 audit_logs actor / append-only / FK constraints
        val userAuditId = UUID.randomUUID().toString()
        db.auditLogDao().insert(
            AuditLogEntity(
                id = userAuditId,
                businessId = bizId,
                actorUserId = ownerId,
                actorType = AuditActorType.USER.name,
                action = "EMPLOYEE_CREATED",
                entityType = "USER",
                entityId = empId,
                afterData = """{"schema_version":1,"data":{"user_id":"$empId"}}""",
                createdAt = 1735689608000L
            )
        )
        val systemAuditId = UUID.randomUUID().toString()
        db.auditLogDao().insert(
            AuditLogEntity(
                id = systemAuditId,
                businessId = bizId,
                actorUserId = null,
                actorType = AuditActorType.SYSTEM.name,
                action = "DEVICE_REGISTERED",
                entityType = "REGISTERED_DEVICE",
                entityId = testDeviceId,
                afterData = """{"schema_version":1,"data":{"device_id":"$testDeviceId"}}""",
                createdAt = 1735689608100L
            )
        )
        assertConstraintRejected {
            sqliteDb.execSQL(
                """
                INSERT INTO audit_logs (id, business_id, actor_user_id, actor_type, action, entity_type, entity_id, created_at)
                VALUES (?, ?, NULL, 'USER', 'TEST', 'USER', ?, 1735689608200)
                """.trimIndent(),
                arrayOf(UUID.randomUUID().toString(), bizId, empId)
            )
        }
        assertConstraintRejected {
            sqliteDb.execSQL(
                """
                INSERT INTO audit_logs (id, business_id, actor_user_id, actor_type, action, entity_type, entity_id, created_at)
                VALUES (?, ?, ?, 'SYSTEM', 'TEST', 'USER', ?, 1735689608300)
                """.trimIndent(),
                arrayOf(UUID.randomUUID().toString(), bizId, ownerId, empId)
            )
        }
        // Inactive USER actor rejected
        val inactiveEmpId = UUID.randomUUID().toString()
        sqliteDb.execSQL(
            """
            INSERT INTO users (id, business_id, display_name, phone, pin_hash, pin_salt, role, status, created_at, last_login_at, must_change_pin)
            VALUES (?, ?, 'Inactive Emp', NULL, ?, ?, 'EMPLOYEE', 'INACTIVE', 1735689608350, NULL, 0)
            """.trimIndent(),
            arrayOf(inactiveEmpId, bizId, hash.pinHash, hash.pinSalt)
        )
        assertConstraintRejected {
            sqliteDb.execSQL(
                """
                INSERT INTO audit_logs (id, business_id, actor_user_id, actor_type, action, entity_type, entity_id, created_at)
                VALUES (?, ?, ?, 'USER', 'TEST', 'USER', ?, 1735689608400)
                """.trimIndent(),
                arrayOf(UUID.randomUUID().toString(), bizId, inactiveEmpId, empId)
            )
        }
        // Append-only triggers forbid UPDATE & DELETE
        assertConstraintRejected {
            sqliteDb.execSQL("UPDATE audit_logs SET reason = 'tampered' WHERE id = ?", arrayOf(userAuditId))
        }
        assertConstraintRejected {
            sqliteDb.execSQL("DELETE FROM audit_logs WHERE id = ?", arrayOf(userAuditId))
        }
        // Restrict deleting referenced user / business
        assertConstraintRejected {
            sqliteDb.execSQL("DELETE FROM users WHERE id = ?", arrayOf(ownerId))
        }
        assertConstraintRejected {
            sqliteDb.execSQL("DELETE FROM businesses WHERE id = ?", arrayOf(bizId))
        }

        // A7 onboarding_progress constraints
        val step1Id = UUID.randomUUID().toString()
        db.onboardingProgressDao().insert(
            OnboardingProgressEntity(
                id = step1Id,
                businessId = bizId,
                stepCode = "BUSINESS_PROFILE",
                status = "COMPLETED",
                completedAt = 1735689609000L,
                updatedAt = 1735689609000L
            )
        )
        assertNotNull(db.onboardingProgressDao().getByBusinessAndStep(bizId, "BUSINESS_PROFILE"))
        db.onboardingProgressDao().insert(
            OnboardingProgressEntity(
                id = UUID.randomUUID().toString(),
                businessId = bizId,
                stepCode = "DEVICE_SETUP",
                status = "NOT_STARTED",
                completedAt = null,
                updatedAt = 1735689609100L
            )
        )
        assertConstraintRejected {
            db.onboardingProgressDao().insert(
                OnboardingProgressEntity(
                    id = UUID.randomUUID().toString(),
                    businessId = bizId,
                    stepCode = "PIN_POLICY",
                    status = "COMPLETED",
                    completedAt = null,
                    updatedAt = 1735689609200L
                )
            )
        }
        assertConstraintRejected {
            db.onboardingProgressDao().insert(
                OnboardingProgressEntity(
                    id = UUID.randomUUID().toString(),
                    businessId = bizId,
                    stepCode = "PRINTER_SETUP",
                    status = "IN_PROGRESS",
                    completedAt = 1735689609300L,
                    updatedAt = 1735689609300L
                )
            )
        }
        assertConstraintRejected {
            db.onboardingProgressDao().insert(
                OnboardingProgressEntity(
                    id = UUID.randomUUID().toString(),
                    businessId = bizId,
                    stepCode = "BUSINESS_PROFILE",
                    status = "SKIPPED",
                    completedAt = 1735689609400L,
                    updatedAt = 1735689609400L
                )
            )
        }
    }

    private fun verifyAuditQueryPlansUseIndices(db: SupportSQLiteDatabase) {
        val queries = listOf(
            "EXPLAIN QUERY PLAN SELECT * FROM audit_logs WHERE business_id = 'b1' ORDER BY created_at DESC, id DESC LIMIT 50" to "index_audit_logs_business_id_created_at_id",
            "EXPLAIN QUERY PLAN SELECT * FROM audit_logs WHERE business_id = 'b1' AND entity_type = 'USER' AND entity_id = 'u1' ORDER BY created_at DESC, id DESC LIMIT 50" to "index_audit_logs_business_id_entity_type_entity_id_created_at_id",
            "EXPLAIN QUERY PLAN SELECT * FROM audit_logs WHERE business_id = 'b1' AND actor_user_id = 'a1' ORDER BY created_at DESC, id DESC LIMIT 50" to "index_audit_logs_business_id_actor_user_id_created_at_id"
        )
        queries.forEach { (sql, expectedIndex) ->
            val details = buildList {
                db.query(sql).use { cursor ->
                    val detailCol = cursor.getColumnIndexOrThrow("detail")
                    while (cursor.moveToNext()) {
                        add(cursor.getString(detailCol))
                    }
                }
            }
            val joined = details.joinToString(" | ")
            assertTrue("Query plan wajib menggunakan $expectedIndex, aktual: $joined", joined.contains(expectedIndex))
            assertFalse("Query plan tidak boleh pakai TEMP B-TREE sorting: $joined", joined.contains("USE TEMP B-TREE FOR ORDER BY"))
        }
    }

    private inline fun assertConstraintRejected(block: () -> Unit) {
        var rejected = false
        try {
            block()
        } catch (_: SQLiteConstraintException) {
            rejected = true
        }
        assertTrue("Operasi tidak valid wajib ditolak SQLiteConstraintException", rejected)
    }

    private fun AppDatabase.Companion.getInstanceForTestOrFresh(
        context: Context,
        dbName: String
    ): AppDatabase {
        return Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addCallback(object : androidx.room.RoomDatabase.Callback() {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    super.onCreate(db)
                    installConstraintTriggers(db)
                }

                override fun onOpen(db: SupportSQLiteDatabase) {
                    super.onOpen(db)
                    if (!db.isReadOnly) {
                        if (!db.inTransaction()) {
                            db.setForeignKeyConstraintsEnabled(true)
                        }
                        installConstraintTriggers(db)
                    }
                }
            })
            .build()
    }
}
