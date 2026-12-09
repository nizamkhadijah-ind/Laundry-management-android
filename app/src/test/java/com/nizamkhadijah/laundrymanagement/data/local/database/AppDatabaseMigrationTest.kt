package com.nizamkhadijah.laundrymanagement.data.local.database

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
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

    private fun createVersion1DatabaseFromSchemaFile(
        context: Context,
        dbName: String,
        seedV1Data: (SupportSQLiteDatabase) -> Unit
    ) {
        val schemaJson = JSONObject(resolveSchemaFile(1).readText())
        val databaseNode = schemaJson.getJSONObject("database")
        assertEquals(1, databaseNode.getInt("version"))

        val entities = databaseNode.getJSONArray("entities")
        val setupQueries = databaseNode.getJSONArray("setupQueries")

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        for (i in 0 until entities.length()) {
                            val entityObj = entities.getJSONObject(i)
                            val tableName = entityObj.getString("tableName")
                            val createSql = entityObj.getString("createSql")
                                .replace("\${TABLE_NAME}", tableName)
                            db.execSQL(createSql)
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
            assertEquals(1, db.version)
            seedV1Data(db)
        }
        helper.close()
    }

    @Test
    fun `D_migrate1To2 preserves businesses data, leaves users empty, enforces FK and index, and validates v2 schema`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration_1_to_2_${UUID.randomUUID()}.db"
        val businessId = UUID.randomUUID().toString()

        try {
            createVersion1DatabaseFromSchemaFile(context, dbName) { db ->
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

            // Reopen v1 database with Room v2 + explicit MIGRATION_1_2 (Room validates v2 schema automatically)
            val upgradedDb = Room.databaseBuilder(
                context,
                AppDatabase::class.java,
                dbName
            )
                .addMigrations(AppDatabase.MIGRATION_1_2)
                .build()

            try {
                // 4. Old businesses data remains completely intact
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

                // 5. users table exists and is empty after migration
                assertEquals(0, upgradedDb.userDao().countAll())

                // 6. Unique index (business_id, id) is present and active
                val sqliteDb = upgradedDb.openHelper.writableDatabase
                assertEquals(2, sqliteDb.version)

                var hasUniqueCompositeIndex = false
                sqliteDb.query("PRAGMA index_list('users')").use { cursor ->
                    val nameCol = cursor.getColumnIndexOrThrow("name")
                    val uniqueCol = cursor.getColumnIndexOrThrow("unique")
                    while (cursor.moveToNext()) {
                        if (cursor.getString(nameCol) == "index_users_business_id_id" && cursor.getInt(uniqueCol) == 1) {
                            hasUniqueCompositeIndex = true
                        }
                    }
                }
                assertTrue(hasUniqueCompositeIndex)

                // 6b. Foreign key rejects non-existent business_id on migrated database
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

                // 6c. Insert valid owner linked to migrated business succeeds and ON DELETE RESTRICT protects business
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
    fun `D_opening v1 database without migration fails instead of destructively wiping data`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "no_destructive_migration_${UUID.randomUUID()}.db"
        val businessId = UUID.randomUUID().toString()

        try {
            createVersion1DatabaseFromSchemaFile(context, dbName) { db ->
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

            // Opening without MIGRATION_1_2 must fail rather than wipe v1 data
            val dbWithoutMigration = Room.databaseBuilder(
                context,
                AppDatabase::class.java,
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

            // Reopening WITH MIGRATION_1_2 afterward proves v1 data was NEVER wiped
            val recoveredDb = Room.databaseBuilder(
                context,
                AppDatabase::class.java,
                dbName
            )
                .addMigrations(AppDatabase.MIGRATION_1_2)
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
}
