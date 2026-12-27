package com.nizamkhadijah.laundrymanagement.data.local.database

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.data.repository.UserRepositoryImpl
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.RegistrationStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserResult
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppDatabaseMigrationTest {

    private fun resolveSchemaFile(version: Int): File {
        val dbFqn = AppDatabase::class.java.name
        val candidates = listOf(
            File("schemas/$dbFqn/$version.json"),
            File("app/schemas/$dbFqn/$version.json")
        )
        return candidates.firstOrNull { it.exists() }
            ?: error("File skema Room versi $version tidak ditemukan di ${candidates.map { it.path }}")
    }

    private fun createVersionDatabaseFromSchemaFile(
        context: Context,
        version: Int,
        dbName: String,
        seedData: (SupportSQLiteDatabase) -> Unit
    ) {
        val schemaJson = JSONObject(resolveSchemaFile(version).readText())
        val databaseNode = schemaJson.getJSONObject("database")
        assertEquals(version, databaseNode.getInt("version"))

        val entities = databaseNode.getJSONArray("entities")
        val setupQueries = databaseNode.getJSONArray("setupQueries")

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(version) {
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
                                    val indexSql = indices.getJSONObject(j)
                                        .getString("createSql")
                                        .replace("\${TABLE_NAME}", tableName)
                                    db.execSQL(indexSql)
                                }
                            }
                        }
                        for (i in 0 until setupQueries.length()) {
                            db.execSQL(setupQueries.getString(i))
                        }
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )

        helper.writableDatabase.use { db ->
            assertEquals(version, db.version)
            seedData(db)
        }
        helper.close()
    }

    @Test
    fun `D_migrate1To2To3 preserves businesses data, leaves users and permissions empty, enforces FK and index, and validates v3 schema`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration_1_to_3_${UUID.randomUUID()}.db"
        val businessId = UUID.randomUUID().toString()

        try {
            createVersionDatabaseFromSchemaFile(context, 1, dbName) { db ->
                db.execSQL(
                    """
                    INSERT INTO businesses (
                        id, central_business_id, business_name, owner_name, owner_phone,
                        business_address, business_status, registration_status, identity_verified_at,
                        business_timezone, created_at, updated_at
                    ) VALUES (
                        '$businessId', NULL, 'Zamira Wash Lama', 'Nizam', '08123456789',
                        'Jl. Mawar No. 1', 'ACTIVE', 'LOCAL_ONLY', NULL,
                        'Asia/Jakarta', 1735689600000, 1735689605000
                    )
                    """.trimIndent()
                )
            }

            // Reopen v1 database with Room v6 + explicit MIGRATION_1_2..MIGRATION_5_6 (Room validates v6 schema automatically)
            val upgradedDb = Room.databaseBuilder(
                context,
                HistoricalV9AppDatabase::class.java,
                dbName
            )
                .addMigrations(
                    AppDatabase.MIGRATION_1_2,
                    AppDatabase.MIGRATION_2_3,
                    AppDatabase.MIGRATION_3_4,
                    AppDatabase.MIGRATION_4_5,
                    AppDatabase.MIGRATION_5_6,
                    AppDatabase.MIGRATION_6_7,
                    AppDatabase.MIGRATION_7_8,
                    AppDatabase.MIGRATION_8_9
                )
                .build()

            try {
                val persistedBusiness = upgradedDb.businessDao().getPrimaryBusiness()!!
                assertEquals(businessId, persistedBusiness.id)
                assertEquals("Zamira Wash Lama", persistedBusiness.businessName)
                assertEquals("Nizam", persistedBusiness.ownerName)
                assertEquals("08123456789", persistedBusiness.ownerPhone)
                assertEquals("Jl. Mawar No. 1", persistedBusiness.businessAddress)
                assertEquals("ACTIVE", persistedBusiness.businessStatus)
                assertEquals("LOCAL_ONLY", persistedBusiness.registrationStatus)
                assertEquals("Asia/Jakarta", persistedBusiness.businessTimezone)
                assertEquals(1735689600000L, persistedBusiness.createdAt)
                assertEquals(1735689605000L, persistedBusiness.updatedAt)

                assertEquals(0, upgradedDb.userDao().countAll())
                assertEquals(0, upgradedDb.userPermissionDao().countAll())

                val sqliteDb = upgradedDb.openHelper.writableDatabase
                assertEquals(9, sqliteDb.version)

                var hasUniqueUsersIndex = false
                sqliteDb.query("PRAGMA index_list('users')").use { cursor ->
                    val nameCol = cursor.getColumnIndexOrThrow("name")
                    val uniqueCol = cursor.getColumnIndexOrThrow("unique")
                    while (cursor.moveToNext()) {
                        if (cursor.getString(nameCol) == "index_users_business_id_id" && cursor.getInt(uniqueCol) == 1) {
                            hasUniqueUsersIndex = true
                        }
                    }
                }
                assertTrue(hasUniqueUsersIndex)

                var hasUniquePermissionsIndex = false
                sqliteDb.query("PRAGMA index_list('user_permissions')").use { cursor ->
                    val nameCol = cursor.getColumnIndexOrThrow("name")
                    val uniqueCol = cursor.getColumnIndexOrThrow("unique")
                    while (cursor.moveToNext()) {
                        if (cursor.getString(nameCol) == "index_user_permissions_business_id_user_id_permission_code" &&
                            cursor.getInt(uniqueCol) == 1
                        ) {
                            hasUniquePermissionsIndex = true
                        }
                    }
                }
                assertTrue(hasUniquePermissionsIndex)

                val hashed = PinHasher().hashPin("123456")
                var fkRejected = false
                try {
                    upgradedDb.userDao().insert(
                        UserEntity(
                            id = UUID.randomUUID().toString(),
                            businessId = UUID.randomUUID().toString(),
                            displayName = "Orphan After Migration",
                            phone = null,
                            pinHash = hashed.pinHash,
                            pinSalt = hashed.pinSalt,
                            role = UserRole.OWNER.name,
                            status = UserStatus.ACTIVE.name,
                            createdAt = 1735689610000L,
                            lastLoginAt = null
                        )
                    )
                } catch (_: SQLiteConstraintException) {
                    fkRejected = true
                }
                assertTrue(fkRejected)

                val ownerId = UUID.randomUUID().toString()
                upgradedDb.userDao().insert(
                    UserEntity(
                        id = ownerId,
                        businessId = businessId,
                        displayName = "Nizam",
                        phone = "08123456789",
                        pinHash = hashed.pinHash,
                        pinSalt = hashed.pinSalt,
                        role = UserRole.OWNER.name,
                        status = UserStatus.ACTIVE.name,
                        createdAt = 1735689615000L,
                        lastLoginAt = null
                    )
                )
                assertEquals(1, upgradedDb.userDao().countAll())

                var restrictTriggered = false
                try {
                    sqliteDb.execSQL("DELETE FROM businesses WHERE id = ?", arrayOf(businessId))
                } catch (_: SQLiteConstraintException) {
                    restrictTriggered = true
                }
                assertTrue(restrictTriggered)
            } finally {
                upgradedDb.close()
            }
        } finally {
            val dbFile = context.getDatabasePath(dbName)
            dbFile.delete()
            File("${dbFile.absolutePath}-wal").delete()
            File("${dbFile.absolutePath}-shm").delete()
        }
    }

    @Test
    fun `M1_03_migrate2To3 preserves businesses and users data, creates user_permissions with composite FK and unique index`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration_2_to_3_${UUID.randomUUID()}.db"
        val businessId = UUID.randomUUID().toString()
        val ownerId = UUID.randomUUID().toString()
        val employeeId = UUID.randomUUID().toString()
        val hashedOwner = PinHasher().hashPin("135790")
        val hashedEmployee = PinHasher().hashPin("246810")

        try {
            createVersionDatabaseFromSchemaFile(context, 2, dbName) { db ->
                db.execSQL(
                    """
                    INSERT INTO businesses (
                        id, central_business_id, business_name, owner_name, owner_phone,
                        business_address, business_status, registration_status, identity_verified_at,
                        business_timezone, created_at, updated_at
                    ) VALUES (
                        '$businessId', NULL, 'Zamira Wash V2', 'Nizam', '08123456789',
                        'Jl. Melati No. 5', 'ACTIVE', 'LOCAL_ONLY', NULL,
                        'Asia/Jakarta', 1735689600000, 1735689605000
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO users (
                        id, business_id, display_name, phone, pin_hash, pin_salt,
                        role, status, created_at, last_login_at
                    ) VALUES (
                        '$ownerId', '$businessId', 'Nizam', '08123456789',
                        '${hashedOwner.pinHash}', '${hashedOwner.pinSalt}',
                        'OWNER', 'ACTIVE', 1735689610000, NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO users (
                        id, business_id, display_name, phone, pin_hash, pin_salt,
                        role, status, created_at, last_login_at
                    ) VALUES (
                        '$employeeId', '$businessId', 'Kasir Siti', '08129876543',
                        '${hashedEmployee.pinHash}', '${hashedEmployee.pinSalt}',
                        'EMPLOYEE', 'ACTIVE', 1735689615000, NULL
                    )
                    """.trimIndent()
                )
            }

            val upgradedDb = Room.databaseBuilder(
                context,
                HistoricalV9AppDatabase::class.java,
                dbName
            )
                .addMigrations(
                    AppDatabase.MIGRATION_2_3,
                    AppDatabase.MIGRATION_3_4,
                    AppDatabase.MIGRATION_4_5,
                    AppDatabase.MIGRATION_5_6,
                    AppDatabase.MIGRATION_6_7,
                    AppDatabase.MIGRATION_7_8,
                    AppDatabase.MIGRATION_8_9
                )
                .build()

            try {
                val sqliteDb = upgradedDb.openHelper.writableDatabase
                assertEquals(9, sqliteDb.version)

                // Old businesses and users data remain intact
                val persistedBusiness = upgradedDb.businessDao().getPrimaryBusiness()!!
                assertEquals(businessId, persistedBusiness.id)
                assertEquals("Zamira Wash V2", persistedBusiness.businessName)

                val persistedOwner = upgradedDb.userDao().getUserById(ownerId)!!
                assertEquals(businessId, persistedOwner.businessId)
                assertEquals("Nizam", persistedOwner.displayName)
                assertEquals(UserRole.OWNER.name, persistedOwner.role)

                val persistedEmployee = upgradedDb.userDao().getUserById(employeeId)!!
                assertEquals(businessId, persistedEmployee.businessId)
                assertEquals("Kasir Siti", persistedEmployee.displayName)
                assertEquals(UserRole.EMPLOYEE.name, persistedEmployee.role)

                assertEquals(2, upgradedDb.userDao().countAll())
                assertEquals(0, upgradedDb.userPermissionDao().countAll())

                // Verify user_permissions indices exist
                val foundIndices = mutableSetOf<String>()
                sqliteDb.query("PRAGMA index_list('user_permissions')").use { cursor ->
                    val nameCol = cursor.getColumnIndexOrThrow("name")
                    while (cursor.moveToNext()) {
                        foundIndices.add(cursor.getString(nameCol))
                    }
                }
                assertTrue(foundIndices.contains("index_user_permissions_business_id_user_id_permission_code"))
                assertTrue(foundIndices.contains("index_user_permissions_business_id_permission_code"))
                assertTrue(foundIndices.contains("index_user_permissions_user_id"))

                // Valid permission insert succeeds on migrated DB
                val saved = upgradedDb.userPermissionDao().upsertPermissionAtomically(
                    id = UUID.randomUUID().toString(),
                    businessId = businessId,
                    userId = employeeId,
                    permissionCode = "ORDER_CREATE",
                    isAllowed = 1,
                    nowUtcMillis = 1735689620000L
                )
                assertEquals(1, saved.isAllowed)
                assertEquals(1, upgradedDb.userPermissionDao().countAll())

                // Unique constraint prevents duplicate (business_id, user_id, permission_code) on migrated DB
                var duplicateRejected = false
                try {
                    sqliteDb.execSQL(
                        """
                        INSERT INTO user_permissions (id, business_id, user_id, permission_code, is_allowed, created_at, updated_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?)
                        """.trimIndent(),
                        arrayOf(
                            UUID.randomUUID().toString(),
                            businessId,
                            employeeId,
                            "ORDER_CREATE",
                            0,
                            1735689625000L,
                            1735689625000L
                        )
                    )
                } catch (_: SQLiteConstraintException) {
                    duplicateRejected = true
                }
                assertTrue(duplicateRejected)

                // Composite FK rejects invalid (business_id, user_id) pairing on migrated DB
                var fkRejected = false
                try {
                    sqliteDb.execSQL(
                        """
                        INSERT INTO user_permissions (id, business_id, user_id, permission_code, is_allowed, created_at, updated_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?)
                        """.trimIndent(),
                        arrayOf(
                            UUID.randomUUID().toString(),
                            UUID.randomUUID().toString(),
                            employeeId,
                            "ORDER_EDIT",
                            1,
                            1735689630000L,
                            1735689630000L
                        )
                    )
                } catch (_: SQLiteConstraintException) {
                    fkRejected = true
                }
                assertTrue(fkRejected)
                assertEquals(1, upgradedDb.userPermissionDao().countAll())
            } finally {
                upgradedDb.close()
            }
        } finally {
            val dbFile = context.getDatabasePath(dbName)
            dbFile.delete()
            File("${dbFile.absolutePath}-wal").delete()
            File("${dbFile.absolutePath}-shm").delete()
        }
    }

    @Test
    fun `D_opening v1 database without migration fails instead of destructively wiping data`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "no_destructive_migration_v1_${UUID.randomUUID()}.db"
        val businessId = UUID.randomUUID().toString()

        try {
            createVersionDatabaseFromSchemaFile(context, 1, dbName) { db ->
                db.execSQL(
                    """
                    INSERT INTO businesses (
                        id, central_business_id, business_name, owner_name, owner_phone,
                        business_address, business_status, registration_status, identity_verified_at,
                        business_timezone, created_at, updated_at
                    ) VALUES (
                        '$businessId', NULL, 'Zamira Wash Penting', 'Nizam', NULL,
                        NULL, 'ACTIVE', 'LOCAL_ONLY', NULL,
                        'Asia/Jakarta', 1735689600000, 1735689600000
                    )
                    """.trimIndent()
                )
            }

            val dbWithoutMigration = Room.databaseBuilder(
                context,
                HistoricalV9AppDatabase::class.java,
                dbName
            ).build()

            var migrationErrorThrown = false
            try {
                dbWithoutMigration.businessDao().getPrimaryBusiness()
            } catch (_: IllegalStateException) {
                migrationErrorThrown = true
            } finally {
                dbWithoutMigration.close()
            }
            assertTrue(migrationErrorThrown)

            val recoveredDb = Room.databaseBuilder(
                context,
                HistoricalV9AppDatabase::class.java,
                dbName
            )
                .addMigrations(
                    AppDatabase.MIGRATION_1_2,
                    AppDatabase.MIGRATION_2_3,
                    AppDatabase.MIGRATION_3_4,
                    AppDatabase.MIGRATION_4_5,
                    AppDatabase.MIGRATION_5_6,
                    AppDatabase.MIGRATION_6_7,
                    AppDatabase.MIGRATION_7_8,
                    AppDatabase.MIGRATION_8_9
                )
                .build()

            try {
                val business = recoveredDb.businessDao().getPrimaryBusiness()!!
                assertEquals(businessId, business.id)
                assertEquals("Zamira Wash Penting", business.businessName)
            } finally {
                recoveredDb.close()
            }
        } finally {
            val dbFile = context.getDatabasePath(dbName)
            dbFile.delete()
            File("${dbFile.absolutePath}-wal").delete()
            File("${dbFile.absolutePath}-shm").delete()
        }
    }

    @Test
    fun `M1_03_opening v2 database without MIGRATION_2_3 fails instead of destructively wiping data`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "no_destructive_migration_v2_${UUID.randomUUID()}.db"
        val businessId = UUID.randomUUID().toString()
        val ownerId = UUID.randomUUID().toString()
        val hashed = PinHasher().hashPin("654321")

        try {
            createVersionDatabaseFromSchemaFile(context, 2, dbName) { db ->
                db.execSQL(
                    """
                    INSERT INTO businesses (
                        id, central_business_id, business_name, owner_name, owner_phone,
                        business_address, business_status, registration_status, identity_verified_at,
                        business_timezone, created_at, updated_at
                    ) VALUES (
                        '$businessId', NULL, 'Zamira Wash V2 Aman', 'Nizam', NULL,
                        NULL, 'ACTIVE', 'LOCAL_ONLY', NULL,
                        'Asia/Jakarta', 1735689600000, 1735689600000
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO users (
                        id, business_id, display_name, phone, pin_hash, pin_salt,
                        role, status, created_at, last_login_at
                    ) VALUES (
                        '$ownerId', '$businessId', 'Nizam', NULL,
                        '${hashed.pinHash}', '${hashed.pinSalt}',
                        'OWNER', 'ACTIVE', 1735689600000, NULL
                    )
                    """.trimIndent()
                )
            }

            val dbWithoutMigration = Room.databaseBuilder(
                context,
                HistoricalV9AppDatabase::class.java,
                dbName
            ).build()

            var migrationErrorThrown = false
            try {
                dbWithoutMigration.userDao().getUserById(ownerId)
            } catch (_: IllegalStateException) {
                migrationErrorThrown = true
            } finally {
                dbWithoutMigration.close()
            }
            assertTrue(migrationErrorThrown)

            val recoveredDb = Room.databaseBuilder(
                context,
                HistoricalV9AppDatabase::class.java,
                dbName
            )
                .addMigrations(
                    AppDatabase.MIGRATION_2_3,
                    AppDatabase.MIGRATION_3_4,
                    AppDatabase.MIGRATION_4_5,
                    AppDatabase.MIGRATION_5_6,
                    AppDatabase.MIGRATION_6_7,
                    AppDatabase.MIGRATION_7_8,
                    AppDatabase.MIGRATION_8_9
                )
                .build()

            try {
                val business = recoveredDb.businessDao().getPrimaryBusiness()!!
                assertEquals(businessId, business.id)
                assertEquals("Zamira Wash V2 Aman", business.businessName)
                val owner = recoveredDb.userDao().getUserById(ownerId)!!
                assertEquals(ownerId, owner.id)
            } finally {
                recoveredDb.close()
            }
        } finally {
            val dbFile = context.getDatabasePath(dbName)
            dbFile.delete()
            File("${dbFile.absolutePath}-wal").delete()
            File("${dbFile.absolutePath}-shm").delete()
        }
    }

    @Test
    fun `M1_04_migrate3To4 preserves v3 data and enforces registered_devices and user_sessions FKs, indices, and single-active triggers`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration_3_to_4_${UUID.randomUUID()}.db"
        val businessId = UUID.randomUUID().toString()
        val ownerId = UUID.randomUUID().toString()
        val employeeId = UUID.randomUUID().toString()
        val permId = UUID.randomUUID().toString()
        val hashedOwner = PinHasher().hashPin("123456")
        val hashedEmployee = PinHasher().hashPin("654321")

        try {
            createVersionDatabaseFromSchemaFile(context, 3, dbName) { db ->
                db.execSQL(
                    """
                    INSERT INTO businesses (
                        id, central_business_id, business_name, owner_name, owner_phone,
                        business_address, business_status, registration_status, identity_verified_at,
                        business_timezone, created_at, updated_at
                    ) VALUES (
                        '$businessId', NULL, 'Zamira Wash V3', 'Nizam', '08123456789',
                        'Jl. Kenanga No. 8', 'ACTIVE', 'LOCAL_ONLY', NULL,
                        'Asia/Jakarta', 1735689600000, 1735689605000
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO users (
                        id, business_id, display_name, phone, pin_hash, pin_salt,
                        role, status, created_at, last_login_at
                    ) VALUES (
                        '$ownerId', '$businessId', 'Nizam', '08123456789',
                        '${hashedOwner.pinHash}', '${hashedOwner.pinSalt}',
                        'OWNER', 'ACTIVE', 1735689610000, NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO users (
                        id, business_id, display_name, phone, pin_hash, pin_salt,
                        role, status, created_at, last_login_at
                    ) VALUES (
                        '$employeeId', '$businessId', 'Kasir Ani', NULL,
                        '${hashedEmployee.pinHash}', '${hashedEmployee.pinSalt}',
                        'EMPLOYEE', 'ACTIVE', 1735689612000, NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO user_permissions (
                        id, business_id, user_id, permission_code, is_allowed, created_at, updated_at
                    ) VALUES (
                        '$permId', '$businessId', '$employeeId', 'ORDER_CREATE', 1, 1735689615000, 1735689615000
                    )
                    """.trimIndent()
                )
            }

            val upgradedDb = Room.databaseBuilder(
                context,
                HistoricalV9AppDatabase::class.java,
                dbName
            )
                .addMigrations(
                    AppDatabase.MIGRATION_3_4,
                    AppDatabase.MIGRATION_4_5,
                    AppDatabase.MIGRATION_5_6,
                    AppDatabase.MIGRATION_6_7,
                    AppDatabase.MIGRATION_7_8,
                    AppDatabase.MIGRATION_8_9
                )
                .build()

            try {
                val sqliteDb = upgradedDb.openHelper.writableDatabase
                assertEquals(9, sqliteDb.version)

                // Existing v3 tables remain intact
                val business = upgradedDb.businessDao().getPrimaryBusiness()!!
                assertEquals("Zamira Wash V3", business.businessName)
                assertEquals(2, upgradedDb.userDao().countAll())
                assertEquals(1, upgradedDb.userPermissionDao().countAll())
                assertEquals(
                    1,
                    upgradedDb.userPermissionDao().getPermission(businessId, employeeId, "ORDER_CREATE")?.isAllowed
                )

                // Verify indices on registered_devices and user_sessions
                val deviceIndices = mutableSetOf<String>()
                sqliteDb.query("PRAGMA index_list('registered_devices')").use { cursor ->
                    val nameCol = cursor.getColumnIndexOrThrow("name")
                    while (cursor.moveToNext()) deviceIndices.add(cursor.getString(nameCol))
                }
                assertTrue(deviceIndices.contains("index_registered_devices_business_id_id"))
                assertTrue(deviceIndices.contains("index_registered_devices_business_id_app_installation_id"))
                assertTrue(deviceIndices.contains("index_registered_devices_business_id_is_primary_status"))

                val sessionIndices = mutableSetOf<String>()
                sqliteDb.query("PRAGMA index_list('user_sessions')").use { cursor ->
                    val nameCol = cursor.getColumnIndexOrThrow("name")
                    while (cursor.moveToNext()) sessionIndices.add(cursor.getString(nameCol))
                }
                assertTrue(sessionIndices.contains("index_user_sessions_business_id_user_id"))
                assertTrue(sessionIndices.contains("index_user_sessions_business_id_device_id"))
                assertTrue(sessionIndices.contains("index_user_sessions_business_id_device_id_status"))
                assertTrue(sessionIndices.contains("index_user_sessions_business_id_status"))

                // Insert primary active device
                val device1Id = UUID.randomUUID().toString()
                val install1Id = UUID.randomUUID().toString()
                sqliteDb.execSQL(
                    """
                    INSERT INTO registered_devices (
                        id, business_id, device_name, device_type, app_installation_id,
                        central_device_id, is_primary, status, registered_at, last_seen_at
                    ) VALUES (?, ?, ?, ?, ?, NULL, 1, 'ACTIVE', 1735689620000, 1735689620000)
                    """.trimIndent(),
                    arrayOf(device1Id, businessId, "Pixel Kasir", "PHONE", install1Id)
                )

                // Trigger prevents 2nd primary ACTIVE device on same business
                var secondPrimaryRejected = false
                try {
                    sqliteDb.execSQL(
                        """
                        INSERT INTO registered_devices (
                            id, business_id, device_name, device_type, app_installation_id,
                            central_device_id, is_primary, status, registered_at, last_seen_at
                        ) VALUES (?, ?, ?, ?, ?, NULL, 1, 'ACTIVE', 1735689625000, 1735689625000)
                        """.trimIndent(),
                        arrayOf(UUID.randomUUID().toString(), businessId, "Tablet Kasir", "TABLET", UUID.randomUUID().toString())
                    )
                } catch (_: SQLiteConstraintException) {
                    secondPrimaryRejected = true
                }
                assertTrue(secondPrimaryRejected)

                // Unique (business_id, app_installation_id) prevents duplicate installation registration
                var duplicateInstallRejected = false
                try {
                    sqliteDb.execSQL(
                        """
                        INSERT INTO registered_devices (
                            id, business_id, device_name, device_type, app_installation_id,
                            central_device_id, is_primary, status, registered_at, last_seen_at
                        ) VALUES (?, ?, ?, ?, ?, NULL, 0, 'ACTIVE', 1735689626000, 1735689626000)
                        """.trimIndent(),
                        arrayOf(UUID.randomUUID().toString(), businessId, "Duplicate Install", "PHONE", install1Id)
                    )
                } catch (_: SQLiteConstraintException) {
                    duplicateInstallRejected = true
                }
                assertTrue(duplicateInstallRejected)

                // Composite FK rejects cross-tenant user_sessions insert
                var crossTenantRejected = false
                try {
                    sqliteDb.execSQL(
                        """
                        INSERT INTO user_sessions (
                            id, business_id, user_id, device_id, started_at, last_activity_at, locked_at, ended_at, status
                        ) VALUES (?, ?, ?, ?, 1735689630000, 1735689630000, NULL, NULL, 'ACTIVE')
                        """.trimIndent(),
                        arrayOf(UUID.randomUUID().toString(), UUID.randomUUID().toString(), ownerId, device1Id)
                    )
                } catch (_: SQLiteConstraintException) {
                    crossTenantRejected = true
                }
                assertTrue(crossTenantRejected)

                // Insert 1 ACTIVE session, 1 LOCKED session, 1 ENDED session on same device -> succeeds
                val activeSessionId = UUID.randomUUID().toString()
                sqliteDb.execSQL(
                    """
                    INSERT INTO user_sessions (
                        id, business_id, user_id, device_id, started_at, last_activity_at, locked_at, ended_at, status
                    ) VALUES (?, ?, ?, ?, 1735689631000, 1735689631000, NULL, NULL, 'ACTIVE')
                    """.trimIndent(),
                    arrayOf(activeSessionId, businessId, ownerId, device1Id)
                )
                sqliteDb.execSQL(
                    """
                    INSERT INTO user_sessions (
                        id, business_id, user_id, device_id, started_at, last_activity_at, locked_at, ended_at, status
                    ) VALUES (?, ?, ?, ?, 1735689628000, 1735689629000, 1735689629500, NULL, 'LOCKED')
                    """.trimIndent(),
                    arrayOf(UUID.randomUUID().toString(), businessId, employeeId, device1Id)
                )
                sqliteDb.execSQL(
                    """
                    INSERT INTO user_sessions (
                        id, business_id, user_id, device_id, started_at, last_activity_at, locked_at, ended_at, status
                    ) VALUES (?, ?, ?, ?, 1735689620000, 1735689621000, NULL, 1735689625000, 'ENDED')
                    """.trimIndent(),
                    arrayOf(UUID.randomUUID().toString(), businessId, ownerId, device1Id)
                )

                // Trigger prevents 2nd ACTIVE session on same (business_id, device_id)
                var secondActiveSessionRejected = false
                try {
                    sqliteDb.execSQL(
                        """
                        INSERT INTO user_sessions (
                            id, business_id, user_id, device_id, started_at, last_activity_at, locked_at, ended_at, status
                        ) VALUES (?, ?, ?, ?, 1735689635000, 1735689635000, NULL, NULL, 'ACTIVE')
                        """.trimIndent(),
                        arrayOf(UUID.randomUUID().toString(), businessId, employeeId, device1Id)
                    )
                } catch (_: SQLiteConstraintException) {
                    secondActiveSessionRejected = true
                }
                assertTrue(secondActiveSessionRejected)

                // ON DELETE RESTRICT prevents deleting device referenced by user_sessions
                var deleteDeviceRestricted = false
                try {
                    sqliteDb.execSQL("DELETE FROM registered_devices WHERE id = ?", arrayOf(device1Id))
                } catch (_: SQLiteConstraintException) {
                    deleteDeviceRestricted = true
                }
                assertTrue(deleteDeviceRestricted)

                // business_security_settings table created & migrated business gets FIVE_MINUTES defaults
                val migratedSettings = upgradedDb.businessSecuritySettingsDao().getByBusinessId(businessId)!!
                assertEquals("FIVE_MINUTES", migratedSettings.idleTimeout)
                assertEquals("FIVE_MINUTES", migratedSettings.backgroundTimeout)

                // Primary key prevents duplicate row per business
                var duplicateSettingsRejected = false
                try {
                    sqliteDb.execSQL(
                        """
                        INSERT INTO business_security_settings (
                            business_id, idle_timeout, background_timeout, updated_at
                        ) VALUES (?, 'TEN_MINUTES', 'NEVER', 1735689640000)
                        """.trimIndent(),
                        arrayOf(businessId)
                    )
                } catch (_: SQLiteConstraintException) {
                    duplicateSettingsRejected = true
                }
                assertTrue(duplicateSettingsRejected)

                // Foreign key rejects orphan business_id
                var orphanSettingsRejected = false
                try {
                    sqliteDb.execSQL(
                        """
                        INSERT INTO business_security_settings (
                            business_id, idle_timeout, background_timeout, updated_at
                        ) VALUES (?, 'FIVE_MINUTES', 'FIVE_MINUTES', 1735689640000)
                        """.trimIndent(),
                        arrayOf(UUID.randomUUID().toString())
                    )
                } catch (_: SQLiteConstraintException) {
                    orphanSettingsRejected = true
                }
                assertTrue(orphanSettingsRejected)

                // Constraint trigger rejects invalid auto-lock duration value on insert/update
                var invalidDurationRejected = false
                try {
                    sqliteDb.execSQL(
                        "UPDATE business_security_settings SET idle_timeout = 'INVALID_OPTION' WHERE business_id = ?",
                        arrayOf(businessId)
                    )
                } catch (_: SQLiteConstraintException) {
                    invalidDurationRejected = true
                }
                assertTrue(invalidDurationRejected)

                // Verify SQLite PRAGMA column defaults and omitted-column INSERT on migrated DB
                assertSecuritySettingsColumnDefaults(sqliteDb)
                val secondBusinessId = UUID.randomUUID().toString()
                upgradedDb.businessDao().insert(
                    BusinessEntity(
                        id = secondBusinessId,
                        centralBusinessId = null,
                        businessName = "Usaha Baru Pasca Migrasi",
                        ownerName = "Nizam",
                        ownerPhone = null,
                        businessAddress = null,
                        businessStatus = BusinessStatus.ACTIVE.name,
                        registrationStatus = RegistrationStatus.LOCAL_ONLY.name,
                        identityVerifiedAt = null,
                        businessTimezone = "Asia/Jakarta",
                        createdAt = 1735689650000L,
                        updatedAt = 1735689650000L
                    )
                )
                sqliteDb.execSQL(
                    "INSERT INTO business_security_settings (business_id, updated_at) VALUES (?, ?)",
                    arrayOf(secondBusinessId, 1735689650000L)
                )
                val insertedBySqlDefault = upgradedDb.businessSecuritySettingsDao().getByBusinessId(secondBusinessId)!!
                assertEquals("FIVE_MINUTES", insertedBySqlDefault.idleTimeout)
                assertEquals("FIVE_MINUTES", insertedBySqlDefault.backgroundTimeout)
            } finally {
                upgradedDb.close()
            }
        } finally {
            val dbFile = context.getDatabasePath(dbName)
            dbFile.delete()
            File("${dbFile.absolutePath}-wal").delete()
            File("${dbFile.absolutePath}-shm").delete()
        }
    }

    @Test
    fun `M1_04_opening v3 database without MIGRATION_3_4 fails instead of destructively wiping data`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "no_destructive_migration_v3_${UUID.randomUUID()}.db"
        val businessId = UUID.randomUUID().toString()
        val ownerId = UUID.randomUUID().toString()
        val hashed = PinHasher().hashPin("654321")

        try {
            createVersionDatabaseFromSchemaFile(context, 3, dbName) { db ->
                db.execSQL(
                    """
                    INSERT INTO businesses (
                        id, central_business_id, business_name, owner_name, owner_phone,
                        business_address, business_status, registration_status, identity_verified_at,
                        business_timezone, created_at, updated_at
                    ) VALUES (
                        '$businessId', NULL, 'Zamira Wash V3 Aman', 'Nizam', NULL,
                        NULL, 'ACTIVE', 'LOCAL_ONLY', NULL,
                        'Asia/Jakarta', 1735689600000, 1735689600000
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO users (
                        id, business_id, display_name, phone, pin_hash, pin_salt,
                        role, status, created_at, last_login_at
                    ) VALUES (
                        '$ownerId', '$businessId', 'Nizam', NULL,
                        '${hashed.pinHash}', '${hashed.pinSalt}',
                        'OWNER', 'ACTIVE', 1735689600000, NULL
                    )
                    """.trimIndent()
                )
            }

            val dbWithoutMigration = Room.databaseBuilder(
                context,
                HistoricalV9AppDatabase::class.java,
                dbName
            ).build()

            var migrationErrorThrown = false
            try {
                dbWithoutMigration.userDao().getUserById(ownerId)
            } catch (_: IllegalStateException) {
                migrationErrorThrown = true
            } finally {
                dbWithoutMigration.close()
            }
            assertTrue(migrationErrorThrown)

            val recoveredDb = Room.databaseBuilder(
                context,
                HistoricalV9AppDatabase::class.java,
                dbName
            )
                .addMigrations(
                    AppDatabase.MIGRATION_3_4,
                    AppDatabase.MIGRATION_4_5,
                    AppDatabase.MIGRATION_5_6,
                    AppDatabase.MIGRATION_6_7,
                    AppDatabase.MIGRATION_7_8,
                    AppDatabase.MIGRATION_8_9
                )
                .build()

            try {
                val business = recoveredDb.businessDao().getPrimaryBusiness()!!
                assertEquals(businessId, business.id)
                assertEquals("Zamira Wash V3 Aman", business.businessName)
                val owner = recoveredDb.userDao().getUserById(ownerId)!!
                assertEquals(ownerId, owner.id)
            } finally {
                recoveredDb.close()
            }
        } finally {
            val dbFile = context.getDatabasePath(dbName)
            dbFile.delete()
            File("${dbFile.absolutePath}-wal").delete()
            File("${dbFile.absolutePath}-shm").delete()
        }
    }

    @Test
    fun `M1_04_fresh v4 database applies SQL default FIVE_MINUTES for idle_timeout and background_timeout`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "fresh_v4_defaults_${UUID.randomUUID()}.db"
        val businessId = UUID.randomUUID().toString()

        try {
            val freshDb = Room.databaseBuilder(
                context,
                AppDatabase::class.java,
                dbName
            ).build()

            try {
                val sqliteDb = freshDb.openHelper.writableDatabase
                assertEquals(AppDatabase.DATABASE_VERSION, sqliteDb.version)
                assertSecuritySettingsColumnDefaults(sqliteDb)

                freshDb.businessDao().insert(
                    BusinessEntity(
                        id = businessId,
                        centralBusinessId = null,
                        businessName = "Zamira Wash Baru",
                        ownerName = "Nizam",
                        ownerPhone = null,
                        businessAddress = null,
                        businessStatus = BusinessStatus.ACTIVE.name,
                        registrationStatus = RegistrationStatus.LOCAL_ONLY.name,
                        identityVerifiedAt = null,
                        businessTimezone = "Asia/Jakarta",
                        createdAt = 1735689700000L,
                        updatedAt = 1735689700000L
                    )
                )

                // Insert omitting idle_timeout & background_timeout so SQLite DEFAULT 'FIVE_MINUTES' is exercised directly
                sqliteDb.execSQL(
                    "INSERT INTO business_security_settings (business_id, updated_at) VALUES (?, ?)",
                    arrayOf(businessId, 1735689700000L)
                )

                val persisted = freshDb.businessSecuritySettingsDao().getByBusinessId(businessId)!!
                assertEquals("FIVE_MINUTES", persisted.idleTimeout)
                assertEquals("FIVE_MINUTES", persisted.backgroundTimeout)
            } finally {
                freshDb.close()
            }
        } finally {
            val dbFile = context.getDatabasePath(dbName)
            dbFile.delete()
            File("${dbFile.absolutePath}-wal").delete()
            File("${dbFile.absolutePath}-shm").delete()
        }
    }

    private fun assertSecuritySettingsColumnDefaults(db: SupportSQLiteDatabase) {
        val defaultsByColumn = mutableMapOf<String, String?>()
        db.query("PRAGMA table_info('business_security_settings')").use { cursor ->
            val nameCol = cursor.getColumnIndexOrThrow("name")
            val dfltCol = cursor.getColumnIndexOrThrow("dflt_value")
            while (cursor.moveToNext()) {
                defaultsByColumn[cursor.getString(nameCol)] = cursor.getString(dfltCol)
            }
        }
        assertEquals("'FIVE_MINUTES'", defaultsByColumn["idle_timeout"])
        assertEquals("'FIVE_MINUTES'", defaultsByColumn["background_timeout"])
    }

    @Test
    fun `M1_05_migrate4To5 preserves users and user_sessions, defaults must_change_pin to 0, and fails without migration`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration_4_to_5_${UUID.randomUUID()}.db"
        val businessId = UUID.randomUUID().toString()
        val ownerId = UUID.randomUUID().toString()
        val legacyEmployeeId = UUID.randomUUID().toString()
        val permissionId = UUID.randomUUID().toString()
        val deviceId = UUID.randomUUID().toString()
        val sessionId = UUID.randomUUID().toString()
        val fastHasher = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000)
        val hashedOwner = fastHasher.hashPin("123456")
        val hashedLegacyEmployee = fastHasher.hashPin("654321")
        val ownerCreatedAt = 1735689610000L
        val ownerLastLoginAt = 1735689611500L
        val empCreatedAt = 1735689612000L
        val empLastLoginAt = 1735689612500L

        try {
            createVersionDatabaseFromSchemaFile(context, 4, dbName) { db ->
                // Confirm v4 schema genuinely lacks must_change_pin before migration
                val v4Columns = mutableSetOf<String>()
                db.query("PRAGMA table_info('users')").use { cursor ->
                    val nameCol = cursor.getColumnIndexOrThrow("name")
                    while (cursor.moveToNext()) {
                        v4Columns.add(cursor.getString(nameCol))
                    }
                }
                assertFalse("Skema v4 seharusnya belum memiliki kolom must_change_pin", v4Columns.contains("must_change_pin"))

                db.execSQL(
                    """
                    INSERT INTO businesses (
                        id, central_business_id, business_name, owner_name, owner_phone,
                        business_address, business_status, registration_status, identity_verified_at,
                        business_timezone, created_at, updated_at
                    ) VALUES (
                        '$businessId', NULL, 'Zamira Wash V4', 'Nizam', '08123456789',
                        'Jl. Flamboyan No. 4', 'ACTIVE', 'LOCAL_ONLY', NULL,
                        'Asia/Jakarta', 1735689600000, 1735689605000
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO users (
                        id, business_id, display_name, phone, pin_hash, pin_salt,
                        role, status, created_at, last_login_at
                    ) VALUES (
                        '$ownerId', '$businessId', 'Nizam Owner', '08123456789',
                        '${hashedOwner.pinHash}', '${hashedOwner.pinSalt}',
                        'OWNER', 'ACTIVE', $ownerCreatedAt, $ownerLastLoginAt
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO users (
                        id, business_id, display_name, phone, pin_hash, pin_salt,
                        role, status, created_at, last_login_at
                    ) VALUES (
                        '$legacyEmployeeId', '$businessId', 'Kasir Lama', '08129876543',
                        '${hashedLegacyEmployee.pinHash}', '${hashedLegacyEmployee.pinSalt}',
                        'EMPLOYEE', 'ACTIVE', $empCreatedAt, $empLastLoginAt
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO user_permissions (
                        id, business_id, user_id, permission_code, is_allowed, created_at, updated_at
                    ) VALUES (
                        '$permissionId', '$businessId', '$legacyEmployeeId', 'ORDER_CREATE', 1, 1735689612600, 1735689612600
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO registered_devices (
                        id, business_id, device_name, device_type, app_installation_id,
                        central_device_id, is_primary, status, registered_at, last_seen_at
                    ) VALUES (
                        '$deviceId', '$businessId', 'Pixel V4', 'PHONE', '${UUID.randomUUID()}',
                        NULL, 1, 'ACTIVE', 1735689613000, 1735689613000
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO user_sessions (
                        id, business_id, user_id, device_id, started_at, last_activity_at, locked_at, ended_at, status
                    ) VALUES (
                        '$sessionId', '$businessId', '$ownerId', '$deviceId', 1735689614000, 1735689614000, 1735689614500, NULL, 'LOCKED'
                    )
                    """.trimIndent()
                )
            }

            // Opening v4 without MIGRATION_4_5 must fail instead of destructively resetting data
            val dbWithoutMigration = Room.databaseBuilder(
                context,
                HistoricalV9AppDatabase::class.java,
                dbName
            ).build()
            var migrationErrorThrown = false
            try {
                dbWithoutMigration.userDao().getUserById(ownerId)
            } catch (_: IllegalStateException) {
                migrationErrorThrown = true
            } finally {
                dbWithoutMigration.close()
            }
            assertTrue(migrationErrorThrown)

            // Spy wrapper around official AppDatabase.MIGRATION_4_5 to prove migration v4 -> v5 executes
            val migration4To5Executed = AtomicBoolean(false)
            val trackedMigration4To5 = object : Migration(4, 5) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    assertEquals(4, db.version)
                    AppDatabase.MIGRATION_4_5.migrate(db)
                    migration4To5Executed.set(true)
                }
            }

            val upgradedDb = Room.databaseBuilder(
                context,
                HistoricalV9AppDatabase::class.java,
                dbName
            )
                .addMigrations(trackedMigration4To5, AppDatabase.MIGRATION_5_6, AppDatabase.MIGRATION_6_7, AppDatabase.MIGRATION_7_8, AppDatabase.MIGRATION_8_9)
                .build()

            try {
                val sqliteDb = upgradedDb.openHelper.writableDatabase
                assertTrue("MIGRATION_4_5 wajib dijalankan saat membuka DB v4 di Room v9", migration4To5Executed.get())
                assertEquals(9, sqliteDb.version)
                assertUsersMustChangePinDefault(sqliteDb)

                // Business preserved intact
                val persistedBusiness = upgradedDb.businessDao().getPrimaryBusiness()!!
                assertEquals(businessId, persistedBusiness.id)
                assertEquals("Zamira Wash V4", persistedBusiness.businessName)
                assertEquals("Nizam", persistedBusiness.ownerName)

                // Both legacy accounts found via DAO and all columns preserved untouched
                assertEquals(2, upgradedDb.userDao().countAll())
                val activeUsers = upgradedDb.userDao().getActiveUsersByBusiness(businessId)
                assertEquals(setOf(ownerId, legacyEmployeeId), activeUsers.map { it.id }.toSet())

                val migratedOwner = upgradedDb.userDao().getUserById(ownerId)!!
                assertEquals(ownerId, migratedOwner.id)
                assertEquals(businessId, migratedOwner.businessId)
                assertEquals("Nizam Owner", migratedOwner.displayName)
                assertEquals("08123456789", migratedOwner.phone)
                assertEquals(hashedOwner.pinHash, migratedOwner.pinHash)
                assertEquals(hashedOwner.pinSalt, migratedOwner.pinSalt)
                assertEquals(UserRole.OWNER.name, migratedOwner.role)
                assertEquals(UserStatus.ACTIVE.name, migratedOwner.status)
                assertEquals(ownerCreatedAt, migratedOwner.createdAt)
                assertEquals(ownerLastLoginAt, migratedOwner.lastLoginAt)
                assertEquals(0, migratedOwner.mustChangePin)

                val migratedLegacyEmp = upgradedDb.userDao().getUserById(legacyEmployeeId)!!
                assertEquals(legacyEmployeeId, migratedLegacyEmp.id)
                assertEquals(businessId, migratedLegacyEmp.businessId)
                assertEquals("Kasir Lama", migratedLegacyEmp.displayName)
                assertEquals("08129876543", migratedLegacyEmp.phone)
                assertEquals(hashedLegacyEmployee.pinHash, migratedLegacyEmp.pinHash)
                assertEquals(hashedLegacyEmployee.pinSalt, migratedLegacyEmp.pinSalt)
                assertEquals(UserRole.EMPLOYEE.name, migratedLegacyEmp.role)
                assertEquals(UserStatus.ACTIVE.name, migratedLegacyEmp.status)
                assertEquals(empCreatedAt, migratedLegacyEmp.createdAt)
                assertEquals(empLastLoginAt, migratedLegacyEmp.lastLoginAt)
                assertEquals(0, migratedLegacyEmp.mustChangePin)

                // Domain layer reports mustChangePin = false for both legacy accounts
                val userRepo = UserRepositoryImpl(
                    upgradedDb.userDao(),
                    DatabaseOperationCoordinator(isMainThread = { false }),
                    fastHasher
                )
                val ownerDomain = (userRepo.getUserById(ownerId) as UserResult.Success).data!!
                val empDomain = (userRepo.getUserById(legacyEmployeeId) as UserResult.Success).data!!
                assertFalse(ownerDomain.mustChangePin)
                assertFalse(empDomain.mustChangePin)

                // Permissions and sessions preserved intact
                assertEquals(1, upgradedDb.userPermissionDao().countAll())
                val preservedPerm = upgradedDb.userPermissionDao().getPermission(businessId, legacyEmployeeId, "ORDER_CREATE")!!
                assertEquals(permissionId, preservedPerm.id)
                assertEquals(1, preservedPerm.isAllowed)

                val preservedSession = upgradedDb.userSessionDao().getSessionById(sessionId)!!
                assertEquals(ownerId, preservedSession.userId)
                assertEquals("LOCKED", preservedSession.status)

                // Newly registered employee with must_change_pin = 1 persists cleanly
                val newEmpHash = fastHasher.hashPin("482910")
                val newEmpId = UUID.randomUUID().toString()
                upgradedDb.userDao().insert(
                    UserEntity(
                        id = newEmpId,
                        businessId = businessId,
                        displayName = "Kasir Baru",
                        phone = "08123450000",
                        pinHash = newEmpHash.pinHash,
                        pinSalt = newEmpHash.pinSalt,
                        role = UserRole.EMPLOYEE.name,
                        status = UserStatus.ACTIVE.name,
                        mustChangePin = 1,
                        createdAt = 1735689620000L,
                        lastLoginAt = null
                    )
                )
                assertEquals(1, upgradedDb.userDao().getUserById(newEmpId)!!.mustChangePin)
            } finally {
                upgradedDb.close()
            }
        } finally {
            val dbFile = context.getDatabasePath(dbName)
            dbFile.delete()
            File("${dbFile.absolutePath}-wal").delete()
            File("${dbFile.absolutePath}-shm").delete()
        }
    }

    @Test
    fun `fresh v5 database applies SQL default 0 for users must_change_pin`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "fresh_v5_must_change_pin_${UUID.randomUUID()}.db"
        val businessId = UUID.randomUUID().toString()
        val ownerId = UUID.randomUUID().toString()
        val hashed = PinHasher().hashPin("123456")

        try {
            val freshDb = Room.databaseBuilder(
                context,
                AppDatabase::class.java,
                dbName
            ).build()

            try {
                val sqliteDb = freshDb.openHelper.writableDatabase
                assertEquals(AppDatabase.DATABASE_VERSION, sqliteDb.version)
                assertUsersMustChangePinDefault(sqliteDb)

                freshDb.businessDao().insert(
                    BusinessEntity(
                        id = businessId,
                        centralBusinessId = null,
                        businessName = "Zamira Wash V5",
                        ownerName = "Nizam",
                        ownerPhone = null,
                        businessAddress = null,
                        businessStatus = BusinessStatus.ACTIVE.name,
                        registrationStatus = RegistrationStatus.LOCAL_ONLY.name,
                        identityVerifiedAt = null,
                        businessTimezone = "Asia/Jakarta",
                        createdAt = 1735689700000L,
                        updatedAt = 1735689700000L
                    )
                )

                // Insert omitting must_change_pin to verify SQLite DEFAULT 0 directly
                sqliteDb.execSQL(
                    """
                    INSERT INTO users (
                        id, business_id, display_name, phone, pin_hash, pin_salt,
                        role, status, created_at, last_login_at
                    ) VALUES (?, ?, ?, NULL, ?, ?, 'OWNER', 'ACTIVE', 1735689700000, NULL)
                    """.trimIndent(),
                    arrayOf(ownerId, businessId, "Nizam", hashed.pinHash, hashed.pinSalt)
                )

                val persisted = freshDb.userDao().getUserById(ownerId)!!
                assertEquals(0, persisted.mustChangePin)
            } finally {
                freshDb.close()
            }
        } finally {
            val dbFile = context.getDatabasePath(dbName)
            dbFile.delete()
            File("${dbFile.absolutePath}-wal").delete()
            File("${dbFile.absolutePath}-shm").delete()
        }
    }

    private fun assertUsersMustChangePinDefault(db: SupportSQLiteDatabase) {
        val defaultsByColumn = mutableMapOf<String, String?>()
        db.query("PRAGMA table_info('users')").use { cursor ->
            val nameCol = cursor.getColumnIndexOrThrow("name")
            val dfltCol = cursor.getColumnIndexOrThrow("dflt_value")
            while (cursor.moveToNext()) {
                defaultsByColumn[cursor.getString(nameCol)] = cursor.getString(dfltCol)
            }
        }
        assertEquals("0", defaultsByColumn["must_change_pin"])
    }

    @Test
    fun `M2_migrate6To7 preserves all Domain A data, creates all 12 Domain B tables empty, and fails without migration`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration_6_to_7_${UUID.randomUUID()}.db"
        val businessId = UUID.randomUUID().toString()
        val ownerId = UUID.randomUUID().toString()
        val hashed = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000).hashPin("123456")

        try {
            createVersionDatabaseFromSchemaFile(context, 6, dbName) { db ->
                db.execSQL(
                    """
                    INSERT INTO businesses (
                        id, central_business_id, business_name, owner_name, owner_phone,
                        business_address, business_status, registration_status, identity_verified_at,
                        business_timezone, created_at, updated_at
                    ) VALUES (
                        '$businessId', NULL, 'Zamira Wash V6', 'Nizam', '08123456789',
                        'Jl. Flamboyan 6', 'ACTIVE', 'LOCAL_ONLY', NULL,
                        'Asia/Jakarta', 1735689600000, 1735689605000
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO users (
                        id, business_id, display_name, phone, pin_hash, pin_salt,
                        role, status, created_at, last_login_at, must_change_pin
                    ) VALUES (
                        '$ownerId', '$businessId', 'Nizam Owner', '08123456789',
                        '${hashed.pinHash}', '${hashed.pinSalt}',
                        'OWNER', 'ACTIVE', 1735689610000, NULL, 0
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO audit_logs (
                        id, business_id, actor_user_id, actor_type, action, entity_type, entity_id, created_at
                    ) VALUES (
                        'aud-v6-1', '$businessId', '$ownerId', 'USER', 'TEST_AUDIT', 'BUSINESS', '$businessId', 1735689611000
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO onboarding_progress (
                        id, business_id, step_code, status, completed_at, updated_at
                    ) VALUES (
                        'onb-v6-1', '$businessId', 'BUSINESS_PROFILE', 'COMPLETED', 1735689612000, 1735689612000
                    )
                    """.trimIndent()
                )
            }

            val withoutMigration = Room.databaseBuilder(context, HistoricalV9AppDatabase::class.java, dbName).build()
            var missingMigrationFailed = false
            try {
                withoutMigration.businessDao().getPrimaryBusiness()
            } catch (_: IllegalStateException) {
                missingMigrationFailed = true
            } finally {
                withoutMigration.close()
            }
            assertTrue("Opening v6 without MIGRATION_6_7 must fail", missingMigrationFailed)

            val upgradedDb = Room.databaseBuilder(context, HistoricalV9AppDatabase::class.java, dbName)
                .addMigrations(AppDatabase.MIGRATION_6_7, AppDatabase.MIGRATION_7_8, AppDatabase.MIGRATION_8_9)
                .addCallback(AppDatabase.constraintCallback)
                .build()
            try {
                val sqliteDb = upgradedDb.openHelper.writableDatabase
                assertEquals(9, sqliteDb.version)
                assertFalse(sqliteDb.query("PRAGMA foreign_key_check").use { it.moveToNext() })

                val business = upgradedDb.businessDao().getPrimaryBusiness()!!
                assertEquals("Zamira Wash V6", business.businessName)
                assertEquals(1, upgradedDb.userDao().countAll())
                assertEquals(1, upgradedDb.auditLogDao().countAll())
                assertEquals(1, upgradedDb.onboardingProgressDao().countAll())

                assertEquals(0, upgradedDb.customerDao().countAll())
                assertEquals(0, upgradedDb.customerNoteDao().countAll())
                assertEquals(0, upgradedDb.customerPreferenceDao().countAll())
                assertEquals(0, upgradedDb.customerFollowUpDao().countAll())
                assertEquals(0, upgradedDb.serviceCategoryDao().countAll())
                assertEquals(0, upgradedDb.serviceDao().countAll())
                assertEquals(0, upgradedDb.serviceVariantDao().countAll())
                assertEquals(0, upgradedDb.serviceAdditionalFeeDao().countAll())
                assertEquals(0, upgradedDb.orderReferenceDao().countAllOrders())
                assertEquals(0, upgradedDb.orderReferenceDao().countAllOrderItems())
                assertEquals(0, upgradedDb.orderReferenceDao().countAllOrderAdjustments())
                assertEquals(0, upgradedDb.orderReferenceDao().countAllOrderRevisions())
            } finally {
                upgradedDb.close()
            }
        } finally {
            val dbFile = context.getDatabasePath(dbName)
            dbFile.delete()
            File("${dbFile.absolutePath}-wal").delete()
            File("${dbFile.absolutePath}-shm").delete()
        }
    }
}
