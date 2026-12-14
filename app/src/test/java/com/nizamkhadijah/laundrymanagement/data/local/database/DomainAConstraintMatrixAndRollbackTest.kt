package com.nizamkhadijah.laundrymanagement.data.local.database

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DomainAConstraintMatrixAndRollbackTest {

    private fun deleteDbFiles(context: Context, dbName: String) {
        val dbFile = context.getDatabasePath(dbName)
        dbFile.delete()
        File("${dbFile.absolutePath}-wal").delete()
        File("${dbFile.absolutePath}-shm").delete()
    }

    private fun createV5DatabaseFromSchema(
        context: Context,
        dbName: String,
        enableForeignKeysOnSeed: Boolean = true,
        seedBlock: (SQLiteDatabase) -> Unit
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
        val root = JSONObject(schemaFile.readText()).getJSONObject("database")
        val entities = root.getJSONArray("entities")

        val sqliteDb = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        try {
            sqliteDb.execSQL("PRAGMA foreign_keys = ${if (enableForeignKeysOnSeed) "ON" else "OFF"}")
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

    @Test
    fun `complete Domain A direct-SQL INSERT and UPDATE positive and negative matrix passes on Fresh v6 and Migrated v5-to-v6`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()

        // Run against (1) Fresh v6 DB and (2) Migrated v5 -> v6 DB
        val freshDbName = "matrix_fresh_${UUID.randomUUID()}.db"
        val migratedDbName = "matrix_migrated_${UUID.randomUUID()}.db"

        try {
            val freshDb = Room.databaseBuilder(context, AppDatabase::class.java, freshDbName)
                .addCallback(AppDatabase.constraintCallback)
                .build()
            try {
                assertFullConstraintMatrix(freshDb.openHelper.writableDatabase)
            } finally {
                freshDb.close()
            }

            createV5DatabaseFromSchema(context, migratedDbName) { sqlite ->
                sqlite.execSQL(
                    """
                    INSERT INTO businesses (
                        id, central_business_id, business_name, owner_name, owner_phone,
                        business_address, business_status, registration_status, identity_verified_at,
                        business_timezone, created_at, updated_at
                    ) VALUES ('v5-biz', NULL, 'V5 Existing', 'Nizam', NULL, NULL, 'ACTIVE', 'LOCAL_ONLY', NULL, 'Asia/Jakarta', 100, 100)
                    """.trimIndent()
                )
            }
            val migratedDb = Room.databaseBuilder(context, HistoricalV9AppDatabase::class.java, migratedDbName)
                .addMigrations(AppDatabase.MIGRATION_5_6, AppDatabase.MIGRATION_6_7, AppDatabase.MIGRATION_7_8, AppDatabase.MIGRATION_8_9)
                .addCallback(AppDatabase.constraintCallback)
                .build()
            try {
                assertFullConstraintMatrix(migratedDb.openHelper.writableDatabase)
            } finally {
                migratedDb.close()
            }
        } finally {
            deleteDbFiles(context, freshDbName)
            deleteDbFiles(context, migratedDbName)
        }
    }

    private fun assertFullConstraintMatrix(db: SupportSQLiteDatabase) {
        val hasher = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000)
        val pinHash = hasher.hashPin("123456")
        val bizA = "biz-${UUID.randomUUID()}"
        val bizB = "biz-${UUID.randomUUID()}"

        // 1. businesses: positive INSERT & UPDATE across all valid enums; negative INSERT & UPDATE
        listOf(
            "ACTIVE" to "LOCAL_ONLY",
            "INACTIVE" to "PENDING",
            "SUSPENDED" to "VERIFIED"
        ).forEachIndexed { idx, (bStatus, rStatus) ->
            val id = if (idx == 0) bizA else "biz-enum-$idx-${UUID.randomUUID()}"
            db.execSQL(
                """
                INSERT INTO businesses (
                    id, central_business_id, business_name, owner_name, owner_phone,
                    business_address, business_status, registration_status, identity_verified_at,
                    business_timezone, created_at, updated_at
                ) VALUES (?, NULL, 'Biz', 'Owner', NULL, NULL, ?, ?, NULL, 'Asia/Jakarta', 1000, 1000)
                """.trimIndent(),
                arrayOf(id, bStatus, rStatus)
            )
        }
        db.execSQL(
            """
            INSERT INTO businesses (
                id, central_business_id, business_name, owner_name, owner_phone,
                business_address, business_status, registration_status, identity_verified_at,
                business_timezone, created_at, updated_at
            ) VALUES (?, NULL, 'Biz B', 'Owner B', NULL, NULL, 'ACTIVE', 'REJECTED', NULL, 'Asia/Jakarta', 1000, 1000)
            """.trimIndent(),
            arrayOf(bizB)
        )
        db.execSQL("UPDATE businesses SET business_status = 'SUSPENDED', registration_status = 'VERIFIED' WHERE id = ?", arrayOf(bizB))
        db.execSQL("UPDATE businesses SET business_status = 'ACTIVE', registration_status = 'LOCAL_ONLY' WHERE id = ?", arrayOf(bizB))

        assertConstraintRejected {
            db.execSQL(
                "INSERT INTO businesses (id, central_business_id, business_name, owner_name, owner_phone, business_address, business_status, registration_status, identity_verified_at, business_timezone, created_at, updated_at) VALUES (?, NULL, 'Bad', 'O', NULL, NULL, 'DELETED', 'LOCAL_ONLY', NULL, 'Asia/Jakarta', 1, 1)",
                arrayOf(UUID.randomUUID().toString())
            )
        }
        assertConstraintRejected {
            db.execSQL(
                "INSERT INTO businesses (id, central_business_id, business_name, owner_name, owner_phone, business_address, business_status, registration_status, identity_verified_at, business_timezone, created_at, updated_at) VALUES (?, NULL, 'Bad', 'O', NULL, NULL, 'ACTIVE', 'APPROVED', NULL, 'Asia/Jakarta', 1, 1)",
                arrayOf(UUID.randomUUID().toString())
            )
        }
        assertConstraintRejected {
            db.execSQL("UPDATE businesses SET business_status = 'ARCHIVED' WHERE id = ?", arrayOf(bizA))
        }
        assertConstraintRejected {
            db.execSQL("UPDATE businesses SET registration_status = 'UNKNOWN' WHERE id = ?", arrayOf(bizA))
        }

        // 2. users: positive INSERT & UPDATE; negative enums, must_change_pin, and min-1 ACTIVE OWNER
        val ownerA1 = "owner-a1-${UUID.randomUUID()}"
        val ownerA2 = "owner-a2-${UUID.randomUUID()}"
        val empA1 = "emp-a1-${UUID.randomUUID()}"
        val empB1 = "emp-b1-${UUID.randomUUID()}"
        val ownerB1 = "owner-b1-${UUID.randomUUID()}"

        db.execSQL(
            "INSERT INTO users (id, business_id, display_name, phone, pin_hash, pin_salt, role, status, created_at, last_login_at, must_change_pin) VALUES (?, ?, 'Owner A1', NULL, ?, ?, 'OWNER', 'ACTIVE', 1, NULL, 0)",
            arrayOf(ownerA1, bizA, pinHash.pinHash, pinHash.pinSalt)
        )
        db.execSQL(
            "INSERT INTO users (id, business_id, display_name, phone, pin_hash, pin_salt, role, status, created_at, last_login_at, must_change_pin) VALUES (?, ?, 'Emp A1', NULL, ?, ?, 'EMPLOYEE', 'ACTIVE', 2, NULL, 1)",
            arrayOf(empA1, bizA, pinHash.pinHash, pinHash.pinSalt)
        )
        db.execSQL(
            "INSERT INTO users (id, business_id, display_name, phone, pin_hash, pin_salt, role, status, created_at, last_login_at, must_change_pin) VALUES (?, ?, 'Owner B1', NULL, ?, ?, 'OWNER', 'ACTIVE', 3, NULL, 0)",
            arrayOf(ownerB1, bizB, pinHash.pinHash, pinHash.pinSalt)
        )
        db.execSQL(
            "INSERT INTO users (id, business_id, display_name, phone, pin_hash, pin_salt, role, status, created_at, last_login_at, must_change_pin) VALUES (?, ?, 'Emp B1', NULL, ?, ?, 'EMPLOYEE', 'INACTIVE', 4, NULL, 0)",
            arrayOf(empB1, bizB, pinHash.pinHash, pinHash.pinSalt)
        )

        // Negative INSERTs on users
        assertConstraintRejected {
            db.execSQL(
                "INSERT INTO users (id, business_id, display_name, phone, pin_hash, pin_salt, role, status, created_at, last_login_at, must_change_pin) VALUES (?, ?, 'BadRole', NULL, 'h', 's', 'MANAGER', 'ACTIVE', 1, NULL, 0)",
                arrayOf(UUID.randomUUID().toString(), bizA)
            )
        }
        assertConstraintRejected {
            db.execSQL(
                "INSERT INTO users (id, business_id, display_name, phone, pin_hash, pin_salt, role, status, created_at, last_login_at, must_change_pin) VALUES (?, ?, 'BadStatus', NULL, 'h', 's', 'EMPLOYEE', 'SUSPENDED', 1, NULL, 0)",
                arrayOf(UUID.randomUUID().toString(), bizA)
            )
        }
        assertConstraintRejected {
            db.execSQL(
                "INSERT INTO users (id, business_id, display_name, phone, pin_hash, pin_salt, role, status, created_at, last_login_at, must_change_pin) VALUES (?, ?, 'BadPinFlag', NULL, 'h', 's', 'EMPLOYEE', 'ACTIVE', 1, NULL, 2)",
                arrayOf(UUID.randomUUID().toString(), bizA)
            )
        }
        // Negative UPDATEs on users
        assertConstraintRejected {
            db.execSQL("UPDATE users SET role = 'SUPERVISOR' WHERE id = ?", arrayOf(empA1))
        }
        assertConstraintRejected {
            db.execSQL("UPDATE users SET status = 'DELETED' WHERE id = ?", arrayOf(empA1))
        }
        assertConstraintRejected {
            db.execSQL("UPDATE users SET must_change_pin = -1 WHERE id = ?", arrayOf(empA1))
        }
        // Last active OWNER in bizA cannot be deactivated, demoted, moved cross-tenant, or deleted
        assertConstraintRejected {
            db.execSQL("UPDATE users SET status = 'INACTIVE' WHERE id = ?", arrayOf(ownerA1))
        }
        assertConstraintRejected {
            db.execSQL("UPDATE users SET role = 'EMPLOYEE' WHERE id = ?", arrayOf(ownerA1))
        }
        assertConstraintRejected {
            db.execSQL("UPDATE users SET business_id = ? WHERE id = ?", arrayOf(bizB, ownerA1))
        }
        assertConstraintRejected {
            db.execSQL("DELETE FROM users WHERE id = ?", arrayOf(ownerA1))
        }
        // Adding a 2nd ACTIVE OWNER allows updating/deactivating the 2nd OWNER
        db.execSQL(
            "INSERT INTO users (id, business_id, display_name, phone, pin_hash, pin_salt, role, status, created_at, last_login_at, must_change_pin) VALUES (?, ?, 'Owner A2', NULL, ?, ?, 'OWNER', 'ACTIVE', 5, NULL, 0)",
            arrayOf(ownerA2, bizA, pinHash.pinHash, pinHash.pinSalt)
        )
        db.execSQL("UPDATE users SET status = 'INACTIVE' WHERE id = ?", arrayOf(ownerA2))
        db.execSQL("UPDATE users SET status = 'ACTIVE' WHERE id = ?", arrayOf(ownerA2))
        db.execSQL("DELETE FROM users WHERE id = ?", arrayOf(ownerA2))

        // 3. user_permissions: positive/negative INSERT & UPDATE + composite FK + unique
        val permId = UUID.randomUUID().toString()
        db.execSQL(
            "INSERT INTO user_permissions (id, business_id, user_id, permission_code, is_allowed, created_at, updated_at) VALUES (?, ?, ?, 'ORDER_CREATE', 1, 10, 10)",
            arrayOf(permId, bizA, empA1)
        )
        db.execSQL("UPDATE user_permissions SET is_allowed = 0, updated_at = 11 WHERE id = ?", arrayOf(permId))
        db.execSQL("UPDATE user_permissions SET is_allowed = 1, updated_at = 12 WHERE id = ?", arrayOf(permId))
        assertConstraintRejected {
            db.execSQL(
                "INSERT INTO user_permissions (id, business_id, user_id, permission_code, is_allowed, created_at, updated_at) VALUES (?, ?, ?, 'ORDER_EDIT', 2, 10, 10)",
                arrayOf(UUID.randomUUID().toString(), bizA, empA1)
            )
        }
        assertConstraintRejected {
            db.execSQL("UPDATE user_permissions SET is_allowed = -1 WHERE id = ?", arrayOf(permId))
        }
        assertConstraintRejected {
            // Cross-business user FK must fail
            db.execSQL(
                "INSERT INTO user_permissions (id, business_id, user_id, permission_code, is_allowed, created_at, updated_at) VALUES (?, ?, ?, 'ORDER_VOID', 1, 10, 10)",
                arrayOf(UUID.randomUUID().toString(), bizA, empB1)
            )
        }
        assertConstraintRejected {
            // Duplicate (business_id, user_id, permission_code) must fail
            db.execSQL(
                "INSERT INTO user_permissions (id, business_id, user_id, permission_code, is_allowed, created_at, updated_at) VALUES (?, ?, ?, 'ORDER_CREATE', 0, 10, 10)",
                arrayOf(UUID.randomUUID().toString(), bizA, empA1)
            )
        }

        // 4. registered_devices: positive/negative INSERT & UPDATE + max 1 ACTIVE is_primary=1 per business
        val devPrimaryA = "dev-pa-${UUID.randomUUID()}"
        val devSecondaryA = "dev-sa-${UUID.randomUUID()}"
        val devRevokedA = "dev-ra-${UUID.randomUUID()}"
        db.execSQL(
            "INSERT INTO registered_devices (id, business_id, device_name, device_type, app_installation_id, central_device_id, is_primary, status, registered_at, last_seen_at) VALUES (?, ?, 'Primary Phone', 'PHONE', ?, NULL, 1, 'ACTIVE', 100, 100)",
            arrayOf(devPrimaryA, bizA, UUID.randomUUID().toString())
        )
        db.execSQL(
            "INSERT INTO registered_devices (id, business_id, device_name, device_type, app_installation_id, central_device_id, is_primary, status, registered_at, last_seen_at) VALUES (?, ?, 'Cashier Tablet', 'TABLET', ?, NULL, 0, 'ACTIVE', 101, 101)",
            arrayOf(devSecondaryA, bizA, UUID.randomUUID().toString())
        )
        db.execSQL(
            "INSERT INTO registered_devices (id, business_id, device_name, device_type, app_installation_id, central_device_id, is_primary, status, registered_at, last_seen_at) VALUES (?, ?, 'Old Other', 'OTHER', ?, NULL, 1, 'REVOKED', 102, 102)",
            arrayOf(devRevokedA, bizA, UUID.randomUUID().toString())
        )
        // Negative INSERTs on registered_devices
        assertConstraintRejected {
            db.execSQL(
                "INSERT INTO registered_devices (id, business_id, device_name, device_type, app_installation_id, central_device_id, is_primary, status, registered_at, last_seen_at) VALUES (?, ?, 'BadType', 'DESKTOP', ?, NULL, 0, 'ACTIVE', 100, NULL)",
                arrayOf(UUID.randomUUID().toString(), bizA, UUID.randomUUID().toString())
            )
        }
        assertConstraintRejected {
            db.execSQL(
                "INSERT INTO registered_devices (id, business_id, device_name, device_type, app_installation_id, central_device_id, is_primary, status, registered_at, last_seen_at) VALUES (?, ?, 'BadStat', 'PHONE', ?, NULL, 0, 'DELETED', 100, NULL)",
                arrayOf(UUID.randomUUID().toString(), bizA, UUID.randomUUID().toString())
            )
        }
        assertConstraintRejected {
            db.execSQL(
                "INSERT INTO registered_devices (id, business_id, device_name, device_type, app_installation_id, central_device_id, is_primary, status, registered_at, last_seen_at) VALUES (?, ?, 'BadPrim', 'PHONE', ?, NULL, 2, 'ACTIVE', 100, NULL)",
                arrayOf(UUID.randomUUID().toString(), bizA, UUID.randomUUID().toString())
            )
        }
        assertConstraintRejected {
            // Second ACTIVE is_primary=1 in same business rejected on INSERT
            db.execSQL(
                "INSERT INTO registered_devices (id, business_id, device_name, device_type, app_installation_id, central_device_id, is_primary, status, registered_at, last_seen_at) VALUES (?, ?, 'SecondPrim', 'PHONE', ?, NULL, 1, 'ACTIVE', 103, NULL)",
                arrayOf(UUID.randomUUID().toString(), bizA, UUID.randomUUID().toString())
            )
        }
        // Negative UPDATEs on registered_devices
        assertConstraintRejected {
            db.execSQL("UPDATE registered_devices SET device_type = 'WEARABLE' WHERE id = ?", arrayOf(devSecondaryA))
        }
        assertConstraintRejected {
            db.execSQL("UPDATE registered_devices SET status = 'LOCKED' WHERE id = ?", arrayOf(devSecondaryA))
        }
        assertConstraintRejected {
            db.execSQL("UPDATE registered_devices SET is_primary = 5 WHERE id = ?", arrayOf(devSecondaryA))
        }
        assertConstraintRejected {
            // Promoting devSecondaryA to is_primary=1 while devPrimaryA is ACTIVE rejected on UPDATE
            db.execSQL("UPDATE registered_devices SET is_primary = 1 WHERE id = ?", arrayOf(devSecondaryA))
        }
        assertConstraintRejected {
            // Reactivating devRevokedA (which has is_primary=1) while devPrimaryA is ACTIVE rejected on UPDATE
            db.execSQL("UPDATE registered_devices SET status = 'ACTIVE' WHERE id = ?", arrayOf(devRevokedA))
        }
        // Different business CAN have its own ACTIVE is_primary=1 device
        val devPrimaryB = "dev-pb-${UUID.randomUUID()}"
        db.execSQL(
            "INSERT INTO registered_devices (id, business_id, device_name, device_type, app_installation_id, central_device_id, is_primary, status, registered_at, last_seen_at) VALUES (?, ?, 'Primary B', 'PHONE', ?, NULL, 1, 'ACTIVE', 105, NULL)",
            arrayOf(devPrimaryB, bizB, UUID.randomUUID().toString())
        )
        // Replacing old primary allows promoting secondary on bizA
        db.execSQL("UPDATE registered_devices SET status = 'REPLACED' WHERE id = ?", arrayOf(devPrimaryA))
        db.execSQL("UPDATE registered_devices SET is_primary = 1 WHERE id = ?", arrayOf(devSecondaryA))
        // Switch back so devPrimaryA is active primary again
        db.execSQL("UPDATE registered_devices SET is_primary = 0 WHERE id = ?", arrayOf(devSecondaryA))
        db.execSQL("UPDATE registered_devices SET status = 'ACTIVE' WHERE id = ?", arrayOf(devPrimaryA))

        // 5. user_sessions: positive/negative INSERT & UPDATE + max 1 ACTIVE per (business_id, device_id)
        val sessActiveA = "sess-aa-${UUID.randomUUID()}"
        val sessLockedA = "sess-la-${UUID.randomUUID()}"
        val sessEndedA = "sess-ea-${UUID.randomUUID()}"
        db.execSQL(
            "INSERT INTO user_sessions (id, business_id, user_id, device_id, started_at, last_activity_at, locked_at, ended_at, status) VALUES (?, ?, ?, ?, 100, 100, NULL, NULL, 'ACTIVE')",
            arrayOf(sessActiveA, bizA, ownerA1, devPrimaryA)
        )
        db.execSQL(
            "INSERT INTO user_sessions (id, business_id, user_id, device_id, started_at, last_activity_at, locked_at, ended_at, status) VALUES (?, ?, ?, ?, 90, 95, 96, NULL, 'LOCKED')",
            arrayOf(sessLockedA, bizA, empA1, devPrimaryA)
        )
        db.execSQL(
            "INSERT INTO user_sessions (id, business_id, user_id, device_id, started_at, last_activity_at, locked_at, ended_at, status) VALUES (?, ?, ?, ?, 80, 81, NULL, 82, 'ENDED')",
            arrayOf(sessEndedA, bizA, empA1, devPrimaryA)
        )
        // Multiple ACTIVE sessions allowed on DIFFERENT devices
        val sessActiveSecondary = "sess-as-${UUID.randomUUID()}"
        db.execSQL(
            "INSERT INTO user_sessions (id, business_id, user_id, device_id, started_at, last_activity_at, locked_at, ended_at, status) VALUES (?, ?, ?, ?, 101, 101, NULL, NULL, 'ACTIVE')",
            arrayOf(sessActiveSecondary, bizA, empA1, devSecondaryA)
        )

        // Negative INSERTs on user_sessions
        assertConstraintRejected {
            db.execSQL(
                "INSERT INTO user_sessions (id, business_id, user_id, device_id, started_at, last_activity_at, locked_at, ended_at, status) VALUES (?, ?, ?, ?, 102, 102, NULL, NULL, 'PAUSED')",
                arrayOf(UUID.randomUUID().toString(), bizA, empA1, devPrimaryA)
            )
        }
        assertConstraintRejected {
            db.execSQL(
                "INSERT INTO user_sessions (id, business_id, user_id, device_id, started_at, last_activity_at, locked_at, ended_at, status) VALUES (?, ?, ?, ?, 102, 102, 103, NULL, 'ACTIVE')",
                arrayOf(UUID.randomUUID().toString(), bizA, empA1, devSecondaryA)
            )
        }
        assertConstraintRejected {
            db.execSQL(
                "INSERT INTO user_sessions (id, business_id, user_id, device_id, started_at, last_activity_at, locked_at, ended_at, status) VALUES (?, ?, ?, ?, 102, 102, NULL, 103, 'ACTIVE')",
                arrayOf(UUID.randomUUID().toString(), bizA, empA1, devPrimaryA)
            )
        }
        assertConstraintRejected {
            db.execSQL(
                "INSERT INTO user_sessions (id, business_id, user_id, device_id, started_at, last_activity_at, locked_at, ended_at, status) VALUES (?, ?, ?, ?, 102, 102, NULL, NULL, 'LOCKED')",
                arrayOf(UUID.randomUUID().toString(), bizA, empA1, devPrimaryA)
            )
        }
        assertConstraintRejected {
            db.execSQL(
                "INSERT INTO user_sessions (id, business_id, user_id, device_id, started_at, last_activity_at, locked_at, ended_at, status) VALUES (?, ?, ?, ?, 102, 102, 103, 104, 'LOCKED')",
                arrayOf(UUID.randomUUID().toString(), bizA, empA1, devPrimaryA)
            )
        }
        assertConstraintRejected {
            db.execSQL(
                "INSERT INTO user_sessions (id, business_id, user_id, device_id, started_at, last_activity_at, locked_at, ended_at, status) VALUES (?, ?, ?, ?, 102, 102, 103, NULL, 'ENDED')",
                arrayOf(UUID.randomUUID().toString(), bizA, empA1, devPrimaryA)
            )
        }
        assertConstraintRejected {
            // Second ACTIVE on same device rejected on INSERT
            db.execSQL(
                "INSERT INTO user_sessions (id, business_id, user_id, device_id, started_at, last_activity_at, locked_at, ended_at, status) VALUES (?, ?, ?, ?, 102, 102, NULL, NULL, 'ACTIVE')",
                arrayOf(UUID.randomUUID().toString(), bizA, empA1, devPrimaryA)
            )
        }
        // Negative UPDATEs on user_sessions
        assertConstraintRejected {
            // Unlocking sessLockedA while sessActiveA is ACTIVE on same device rejected on UPDATE
            db.execSQL("UPDATE user_sessions SET status = 'ACTIVE', locked_at = NULL WHERE id = ?", arrayOf(sessLockedA))
        }
        assertConstraintRejected {
            db.execSQL("UPDATE user_sessions SET status = 'LOCKED', locked_at = NULL WHERE id = ?", arrayOf(sessActiveA))
        }
        assertConstraintRejected {
            db.execSQL("UPDATE user_sessions SET status = 'ENDED', ended_at = NULL WHERE id = ?", arrayOf(sessActiveA))
        }
        assertConstraintRejected {
            db.execSQL("UPDATE user_sessions SET status = 'INVALID' WHERE id = ?", arrayOf(sessLockedA))
        }
        // Locking sessActiveA allows unlocking sessLockedA cleanly
        db.execSQL("UPDATE user_sessions SET status = 'LOCKED', locked_at = 110 WHERE id = ?", arrayOf(sessActiveA))
        db.execSQL("UPDATE user_sessions SET status = 'ACTIVE', locked_at = NULL, last_activity_at = 111 WHERE id = ?", arrayOf(sessLockedA))
        db.execSQL("UPDATE user_sessions SET status = 'ENDED', ended_at = 112 WHERE id = ?", arrayOf(sessLockedA))
        db.execSQL("UPDATE user_sessions SET status = 'ACTIVE', locked_at = NULL, last_activity_at = 113 WHERE id = ?", arrayOf(sessActiveA))

        // 6. business_security_settings: defaults + positive/negative INSERT & UPDATE
        db.execSQL("INSERT INTO business_security_settings (business_id, updated_at) VALUES (?, 500)", arrayOf(bizA))
        db.query("SELECT idle_timeout, background_timeout FROM business_security_settings WHERE business_id = ?", arrayOf(bizA)).use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("FIVE_MINUTES", c.getString(0))
            assertEquals("FIVE_MINUTES", c.getString(1))
        }
        db.execSQL("UPDATE business_security_settings SET idle_timeout = 'TEN_MINUTES', background_timeout = 'NEVER' WHERE business_id = ?", arrayOf(bizA))
        assertConstraintRejected {
            db.execSQL("INSERT INTO business_security_settings (business_id, idle_timeout, background_timeout, updated_at) VALUES (?, 'ONE_MINUTE', 'FIVE_MINUTES', 500)", arrayOf(bizB))
        }
        assertConstraintRejected {
            db.execSQL("INSERT INTO business_security_settings (business_id, idle_timeout, background_timeout, updated_at) VALUES (?, 'FIVE_MINUTES', 'ALWAYS', 500)", arrayOf(bizB))
        }
        assertConstraintRejected {
            db.execSQL("UPDATE business_security_settings SET idle_timeout = 'THIRTY_SECONDS' WHERE business_id = ?", arrayOf(bizA))
        }
        assertConstraintRejected {
            db.execSQL("UPDATE business_security_settings SET background_timeout = 'ZERO' WHERE business_id = ?", arrayOf(bizA))
        }

        // 7. audit_logs: positive USER/SYSTEM/ADMIN + negative actor_type, inactive/cross-biz actor, empty fields, UPDATE/DELETE
        val aUserId = "aud-u-${UUID.randomUUID()}"
        val aSysId = "aud-s-${UUID.randomUUID()}"
        val aAdminId = "aud-a-${UUID.randomUUID()}"
        db.execSQL(
            "INSERT INTO audit_logs (id, business_id, actor_user_id, actor_type, action, entity_type, entity_id, created_at) VALUES (?, ?, ?, 'USER', 'EMPLOYEE_CREATED', 'USER', ?, 200)",
            arrayOf(aUserId, bizA, ownerA1, empA1)
        )
        db.execSQL(
            "INSERT INTO audit_logs (id, business_id, actor_user_id, actor_type, action, entity_type, entity_id, created_at) VALUES (?, ?, NULL, 'SYSTEM', 'SESSION_LOCKED', 'USER_SESSION', ?, 201)",
            arrayOf(aSysId, bizA, sessActiveA)
        )
        db.execSQL(
            "INSERT INTO audit_logs (id, business_id, actor_user_id, actor_type, action, entity_type, entity_id, created_at) VALUES (?, ?, NULL, 'ADMIN', 'BUSINESS_SECURITY_SETTINGS_UPDATED', 'BUSINESS_SECURITY_SETTINGS', ?, 202)",
            arrayOf(aAdminId, bizA, bizA)
        )
        // Negative INSERTs on audit_logs
        assertConstraintRejected {
            db.execSQL(
                "INSERT INTO audit_logs (id, business_id, actor_user_id, actor_type, action, entity_type, entity_id, created_at) VALUES (?, ?, NULL, 'BOT', 'TEST', 'USER', ?, 203)",
                arrayOf(UUID.randomUUID().toString(), bizA, empA1)
            )
        }
        assertConstraintRejected {
            db.execSQL(
                "INSERT INTO audit_logs (id, business_id, actor_user_id, actor_type, action, entity_type, entity_id, created_at) VALUES (?, ?, NULL, 'USER', 'TEST', 'USER', ?, 203)",
                arrayOf(UUID.randomUUID().toString(), bizA, empA1)
            )
        }
        assertConstraintRejected {
            db.execSQL(
                "INSERT INTO audit_logs (id, business_id, actor_user_id, actor_type, action, entity_type, entity_id, created_at) VALUES (?, ?, ?, 'SYSTEM', 'TEST', 'USER', ?, 203)",
                arrayOf(UUID.randomUUID().toString(), bizA, ownerA1, empA1)
            )
        }
        assertConstraintRejected {
            db.execSQL(
                "INSERT INTO audit_logs (id, business_id, actor_user_id, actor_type, action, entity_type, entity_id, created_at) VALUES (?, ?, ?, 'ADMIN', 'TEST', 'USER', ?, 203)",
                arrayOf(UUID.randomUUID().toString(), bizA, ownerA1, empA1)
            )
        }
        assertConstraintRejected {
            // INACTIVE user actor rejected
            db.execSQL(
                "INSERT INTO audit_logs (id, business_id, actor_user_id, actor_type, action, entity_type, entity_id, created_at) VALUES (?, ?, ?, 'USER', 'TEST', 'USER', ?, 203)",
                arrayOf(UUID.randomUUID().toString(), bizB, empB1, empB1)
            )
        }
        assertConstraintRejected {
            // Cross-business ACTIVE user actor rejected
            db.execSQL(
                "INSERT INTO audit_logs (id, business_id, actor_user_id, actor_type, action, entity_type, entity_id, created_at) VALUES (?, ?, ?, 'USER', 'TEST', 'USER', ?, 203)",
                arrayOf(UUID.randomUUID().toString(), bizA, ownerB1, empA1)
            )
        }
        assertConstraintRejected {
            db.execSQL(
                "INSERT INTO audit_logs (id, business_id, actor_user_id, actor_type, action, entity_type, entity_id, created_at) VALUES (?, ?, NULL, 'SYSTEM', '   ', 'USER', ?, 203)",
                arrayOf(UUID.randomUUID().toString(), bizA, empA1)
            )
        }
        assertConstraintRejected {
            db.execSQL(
                "INSERT INTO audit_logs (id, business_id, actor_user_id, actor_type, action, entity_type, entity_id, created_at) VALUES (?, ?, NULL, 'SYSTEM', 'TEST', '  ', ?, 203)",
                arrayOf(UUID.randomUUID().toString(), bizA, empA1)
            )
        }
        assertConstraintRejected {
            db.execSQL(
                "INSERT INTO audit_logs (id, business_id, actor_user_id, actor_type, action, entity_type, entity_id, created_at) VALUES (?, ?, NULL, 'SYSTEM', 'TEST', 'USER', '', 203)",
                arrayOf(UUID.randomUUID().toString(), bizA)
            )
        }
        // Append-only UPDATE & DELETE always aborted
        assertConstraintRejected {
            db.execSQL("UPDATE audit_logs SET reason = 'edit' WHERE id = ?", arrayOf(aUserId))
        }
        assertConstraintRejected {
            db.execSQL("DELETE FROM audit_logs WHERE id = ?", arrayOf(aSysId))
        }

        // 8. onboarding_progress (DEC-121): positive/negative INSERT & UPDATE + UNIQUE(business_id, step_code)
        val ob1 = "ob-1-${UUID.randomUUID()}"
        val ob2 = "ob-2-${UUID.randomUUID()}"
        db.execSQL(
            "INSERT INTO onboarding_progress (id, business_id, step_code, status, completed_at, updated_at) VALUES (?, ?, 'STEP_BIZ', 'NOT_STARTED', NULL, 300)",
            arrayOf(ob1, bizA)
        )
        db.execSQL("UPDATE onboarding_progress SET status = 'IN_PROGRESS', completed_at = NULL, updated_at = 301 WHERE id = ?", arrayOf(ob1))
        db.execSQL("UPDATE onboarding_progress SET status = 'COMPLETED', completed_at = 302, updated_at = 302 WHERE id = ?", arrayOf(ob1))
        db.execSQL(
            "INSERT INTO onboarding_progress (id, business_id, step_code, status, completed_at, updated_at) VALUES (?, ?, 'STEP_PRINTER', 'SKIPPED', 303, 303)",
            arrayOf(ob2, bizA)
        )
        db.execSQL("UPDATE onboarding_progress SET status = 'IN_PROGRESS', completed_at = NULL, updated_at = 304 WHERE id = ?", arrayOf(ob2))

        // Negative INSERTs on onboarding_progress
        assertConstraintRejected {
            db.execSQL(
                "INSERT INTO onboarding_progress (id, business_id, step_code, status, completed_at, updated_at) VALUES (?, ?, '', 'NOT_STARTED', NULL, 305)",
                arrayOf(UUID.randomUUID().toString(), bizA)
            )
        }
        assertConstraintRejected {
            db.execSQL(
                "INSERT INTO onboarding_progress (id, business_id, step_code, status, completed_at, updated_at) VALUES (?, ?, 'STEP_X', 'DONE', 305, 305)",
                arrayOf(UUID.randomUUID().toString(), bizA)
            )
        }
        assertConstraintRejected {
            db.execSQL(
                "INSERT INTO onboarding_progress (id, business_id, step_code, status, completed_at, updated_at) VALUES (?, ?, 'STEP_X', 'COMPLETED', NULL, 305)",
                arrayOf(UUID.randomUUID().toString(), bizA)
            )
        }
        assertConstraintRejected {
            db.execSQL(
                "INSERT INTO onboarding_progress (id, business_id, step_code, status, completed_at, updated_at) VALUES (?, ?, 'STEP_X', 'SKIPPED', NULL, 305)",
                arrayOf(UUID.randomUUID().toString(), bizA)
            )
        }
        assertConstraintRejected {
            db.execSQL(
                "INSERT INTO onboarding_progress (id, business_id, step_code, status, completed_at, updated_at) VALUES (?, ?, 'STEP_X', 'IN_PROGRESS', 305, 305)",
                arrayOf(UUID.randomUUID().toString(), bizA)
            )
        }
        assertConstraintRejected {
            // Duplicate (business_id, step_code) rejected on INSERT
            db.execSQL(
                "INSERT INTO onboarding_progress (id, business_id, step_code, status, completed_at, updated_at) VALUES (?, ?, 'STEP_BIZ', 'NOT_STARTED', NULL, 305)",
                arrayOf(UUID.randomUUID().toString(), bizA)
            )
        }
        // Negative UPDATEs on onboarding_progress
        assertConstraintRejected {
            db.execSQL("UPDATE onboarding_progress SET status = 'SKIPPED', completed_at = NULL WHERE id = ?", arrayOf(ob2))
        }
        assertConstraintRejected {
            db.execSQL("UPDATE onboarding_progress SET status = 'NOT_STARTED', completed_at = 310 WHERE id = ?", arrayOf(ob1))
        }
        assertConstraintRejected {
            db.execSQL("UPDATE onboarding_progress SET status = 'UNKNOWN' WHERE id = ?", arrayOf(ob2))
        }
        assertConstraintRejected {
            db.execSQL("UPDATE onboarding_progress SET step_code = 'STEP_BIZ' WHERE id = ?", arrayOf(ob2))
        }
    }

    @Test
    fun `legacy invalid v5 fixture variants fail preflight atomically and leave DB at version 5 intact`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val hasher = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000)
        val pinHash = hasher.hashPin("123456")

        data class CorruptCase(
            val label: String,
            val enableFkDuringSeed: Boolean = true,
            val expectedTableCheck: String,
            val seed: (SQLiteDatabase) -> Unit
        )

        val cases = listOf(
            CorruptCase(
                label = "invalid businesses.business_status",
                expectedTableCheck = "businesses"
            ) { db ->
                db.execSQL("INSERT INTO businesses (id, central_business_id, business_name, owner_name, owner_phone, business_address, business_status, registration_status, identity_verified_at, business_timezone, created_at, updated_at) VALUES ('b-bad-1', NULL, 'Bad Biz', 'Owner', NULL, NULL, 'DELETED', 'LOCAL_ONLY', NULL, 'Asia/Jakarta', 1, 1)")
            },
            CorruptCase(
                label = "invalid users.must_change_pin",
                expectedTableCheck = "users"
            ) { db ->
                db.execSQL("INSERT INTO businesses (id, central_business_id, business_name, owner_name, owner_phone, business_address, business_status, registration_status, identity_verified_at, business_timezone, created_at, updated_at) VALUES ('b-u', NULL, 'Biz', 'Owner', NULL, NULL, 'ACTIVE', 'LOCAL_ONLY', NULL, 'Asia/Jakarta', 1, 1)")
                db.execSQL("INSERT INTO users (id, business_id, display_name, phone, pin_hash, pin_salt, role, status, created_at, last_login_at, must_change_pin) VALUES ('u-bad', 'b-u', 'Owner', NULL, '${pinHash.pinHash}', '${pinHash.pinSalt}', 'OWNER', 'ACTIVE', 1, NULL, 7)")
            },
            CorruptCase(
                label = "duplicate active primary devices",
                expectedTableCheck = "registered_devices"
            ) { db ->
                db.execSQL("INSERT INTO businesses (id, central_business_id, business_name, owner_name, owner_phone, business_address, business_status, registration_status, identity_verified_at, business_timezone, created_at, updated_at) VALUES ('b-d', NULL, 'Biz', 'Owner', NULL, NULL, 'ACTIVE', 'LOCAL_ONLY', NULL, 'Asia/Jakarta', 1, 1)")
                db.execSQL("INSERT INTO registered_devices (id, business_id, device_name, device_type, app_installation_id, central_device_id, is_primary, status, registered_at, last_seen_at) VALUES ('d1', 'b-d', 'D1', 'PHONE', 'i1', NULL, 1, 'ACTIVE', 1, NULL)")
                db.execSQL("INSERT INTO registered_devices (id, business_id, device_name, device_type, app_installation_id, central_device_id, is_primary, status, registered_at, last_seen_at) VALUES ('d2', 'b-d', 'D2', 'PHONE', 'i2', NULL, 1, 'ACTIVE', 2, NULL)")
            },
            CorruptCase(
                label = "duplicate ACTIVE sessions on same device",
                expectedTableCheck = "user_sessions"
            ) { db ->
                db.execSQL("INSERT INTO businesses (id, central_business_id, business_name, owner_name, owner_phone, business_address, business_status, registration_status, identity_verified_at, business_timezone, created_at, updated_at) VALUES ('b-s', NULL, 'Biz', 'Owner', NULL, NULL, 'ACTIVE', 'LOCAL_ONLY', NULL, 'Asia/Jakarta', 1, 1)")
                db.execSQL("INSERT INTO users (id, business_id, display_name, phone, pin_hash, pin_salt, role, status, created_at, last_login_at, must_change_pin) VALUES ('u-s1', 'b-s', 'O', NULL, '${pinHash.pinHash}', '${pinHash.pinSalt}', 'OWNER', 'ACTIVE', 1, NULL, 0)")
                db.execSQL("INSERT INTO users (id, business_id, display_name, phone, pin_hash, pin_salt, role, status, created_at, last_login_at, must_change_pin) VALUES ('u-s2', 'b-s', 'E', NULL, '${pinHash.pinHash}', '${pinHash.pinSalt}', 'EMPLOYEE', 'ACTIVE', 2, NULL, 0)")
                db.execSQL("INSERT INTO registered_devices (id, business_id, device_name, device_type, app_installation_id, central_device_id, is_primary, status, registered_at, last_seen_at) VALUES ('d-s', 'b-s', 'D1', 'PHONE', 'i-s', NULL, 1, 'ACTIVE', 1, NULL)")
                db.execSQL("INSERT INTO user_sessions (id, business_id, user_id, device_id, started_at, last_activity_at, locked_at, ended_at, status) VALUES ('s1', 'b-s', 'u-s1', 'd-s', 1, 1, NULL, NULL, 'ACTIVE')")
                db.execSQL("INSERT INTO user_sessions (id, business_id, user_id, device_id, started_at, last_activity_at, locked_at, ended_at, status) VALUES ('s2', 'b-s', 'u-s2', 'd-s', 2, 2, NULL, NULL, 'ACTIVE')")
            },
            CorruptCase(
                label = "invalid business_security_settings idle_timeout",
                expectedTableCheck = "business_security_settings"
            ) { db ->
                db.execSQL("INSERT INTO businesses (id, central_business_id, business_name, owner_name, owner_phone, business_address, business_status, registration_status, identity_verified_at, business_timezone, created_at, updated_at) VALUES ('b-sec', NULL, 'Biz', 'Owner', NULL, NULL, 'ACTIVE', 'LOCAL_ONLY', NULL, 'Asia/Jakarta', 1, 1)")
                db.execSQL("INSERT INTO business_security_settings (business_id, idle_timeout, background_timeout, updated_at) VALUES ('b-sec', 'THIRTY_SECONDS', 'FIVE_MINUTES', 1)")
            },
            CorruptCase(
                label = "orphan foreign key violation in v5",
                enableFkDuringSeed = false,
                expectedTableCheck = "user_permissions"
            ) { db ->
                db.execSQL("INSERT INTO businesses (id, central_business_id, business_name, owner_name, owner_phone, business_address, business_status, registration_status, identity_verified_at, business_timezone, created_at, updated_at) VALUES ('b-fk', NULL, 'Biz', 'Owner', NULL, NULL, 'ACTIVE', 'LOCAL_ONLY', NULL, 'Asia/Jakarta', 1, 1)")
                db.execSQL("INSERT INTO user_permissions (id, business_id, user_id, permission_code, is_allowed, created_at, updated_at) VALUES ('p-orphan', 'b-fk', 'missing-user', 'ORDER_CREATE', 1, 1, 1)")
            }
        )

        cases.forEachIndexed { index, testCase ->
            val dbName = "legacy_invalid_${index}_${UUID.randomUUID()}.db"
            try {
                createV5DatabaseFromSchema(context, dbName, testCase.enableFkDuringSeed, testCase.seed)
                val migrationDb = Room.databaseBuilder(context, HistoricalV9AppDatabase::class.java, dbName)
                    .addMigrations(
                        AppDatabase.MIGRATION_5_6,
                        AppDatabase.MIGRATION_6_7,
                        AppDatabase.MIGRATION_7_8,
                        AppDatabase.MIGRATION_8_9
                    )
                    .addCallback(AppDatabase.constraintCallback)
                    .build()
                var rejected = false
                try {
                    migrationDb.openHelper.writableDatabase
                } catch (_: IllegalStateException) {
                    rejected = true
                } finally {
                    migrationDb.close()
                }
                assertTrue("Preflight must reject ${testCase.label}", rejected)

                val ro = SQLiteDatabase.openDatabase(
                    context.getDatabasePath(dbName).absolutePath,
                    null,
                    SQLiteDatabase.OPEN_READONLY
                )
                try {
                    assertEquals("DB must remain at v5 for ${testCase.label}", 5, ro.version)
                    ro.rawQuery(
                        "SELECT COUNT(*) FROM sqlite_master WHERE name IN ('audit_logs', 'onboarding_progress', 'trg_audit_logs_no_update', 'trg_onboarding_progress_validate_insert')",
                        null
                    ).use { c ->
                        assertTrue(c.moveToFirst())
                        assertEquals("No partial v6 artifacts allowed for ${testCase.label}", 0, c.getInt(0))
                    }
                    ro.rawQuery("SELECT COUNT(*) FROM `${testCase.expectedTableCheck}`", null).use { c ->
                        assertTrue(c.moveToFirst())
                        assertTrue("Existing v5 data must stay intact for ${testCase.label}", c.getInt(0) >= 1)
                    }
                } finally {
                    ro.close()
                }
            } finally {
                deleteDbFiles(context, dbName)
            }
        }
    }

    @Test
    fun `mid-migration constraint failure after A6 creation rolls back all v6 tables, indices, and triggers`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "mid_mig_abort_${UUID.randomUUID()}.db"
        try {
            createV5DatabaseFromSchema(context, dbName) { db ->
                db.execSQL("INSERT INTO businesses (id, central_business_id, business_name, owner_name, owner_phone, business_address, business_status, registration_status, identity_verified_at, business_timezone, created_at, updated_at) VALUES ('b-mid', NULL, 'Mid Rollback', 'Owner', NULL, NULL, 'ACTIVE', 'LOCAL_ONLY', NULL, 'Asia/Jakarta', 1, 1)")
            }

            val midFailureMigration = object : Migration(5, 6) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    AppDatabase.MIGRATION_5_6.migrate(db)
                    // Trigger a real SQLiteConstraintException from an installed v6 trigger before transaction commit
                    db.execSQL(
                        "INSERT INTO audit_logs (id, business_id, actor_user_id, actor_type, action, entity_type, entity_id, created_at) VALUES ('bad-audit', 'b-mid', NULL, 'USER', 'TEST', 'BUSINESS', 'b-mid', 1)"
                    )
                }
            }

            val db = Room.databaseBuilder(context, HistoricalV9AppDatabase::class.java, dbName)
                .addMigrations(midFailureMigration, AppDatabase.MIGRATION_6_7, AppDatabase.MIGRATION_7_8, AppDatabase.MIGRATION_8_9)
                .build()
            var aborted = false
            try {
                db.openHelper.writableDatabase
            } catch (_: SQLiteConstraintException) {
                aborted = true
            } finally {
                db.close()
            }
            assertTrue("Mid-migration constraint abort must propagate", aborted)

            val ro = SQLiteDatabase.openDatabase(
                context.getDatabasePath(dbName).absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY
            )
            try {
                assertEquals(5, ro.version)
                ro.rawQuery(
                    "SELECT COUNT(*) FROM sqlite_master WHERE name LIKE '%audit_logs%' OR name LIKE '%onboarding_progress%'",
                    null
                ).use { c ->
                    assertTrue(c.moveToFirst())
                    assertEquals("All A6/A7 tables, indices, and triggers must roll back completely", 0, c.getInt(0))
                }
                ro.rawQuery("SELECT COUNT(*) FROM businesses WHERE id = 'b-mid'", null).use { c ->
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
