package com.nizamkhadijah.laundrymanagement.data.local.database

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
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
class RoomMigrationV1ToV7IntegrationTest {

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

    private val expectedAll20Tables = setOf(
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

    private val expectedDomainB12Tables = setOf(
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
        "order_revisions"
    )

    private val forbiddenOutOfScopeTables = listOf(
        "customer_consents",
        "order_work_groups",
        "order_work_group_items"
    )

    private val productionMigrations = arrayOf(
        AppDatabase.MIGRATION_1_2,
        AppDatabase.MIGRATION_2_3,
        AppDatabase.MIGRATION_3_4,
        AppDatabase.MIGRATION_4_5,
        AppDatabase.MIGRATION_5_6,
        AppDatabase.MIGRATION_6_7,
        AppDatabase.MIGRATION_7_8,
        AppDatabase.MIGRATION_8_9
    )

    private fun isolatedDbName(prefix: String): String {
        val name = "${prefix}_${UUID.randomUUID()}.db"
        assertFalse(
            "Test DB must never collide with production DB ${AppDatabase.DATABASE_NAME}",
            name == AppDatabase.DATABASE_NAME
        )
        return name
    }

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
            ?: error("Exported Room schema $version.json not found for $dbFqn in ${candidates.map { it.path }}")
    }

    private fun readExportedSchemaJson(version: Int): JSONObject {
        val file = resolveSchemaFile(version)
        val dbNode = JSONObject(file.readText(Charsets.UTF_8)).getJSONObject("database")
        assertEquals(
            "Schema file ${file.path} version mismatch",
            version,
            dbNode.getInt("version")
        )
        return dbNode
    }

    private fun createV1DatabaseFromSchema(
        context: Context,
        dbName: String,
        seedBlock: (SupportSQLiteDatabase) -> Unit
    ) {
        val v1Node = readExportedSchemaJson(1)
        val entities = v1Node.getJSONArray("entities")
        val setupQueries = v1Node.getJSONArray("setupQueries")

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(1) {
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
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        try {
            helper.writableDatabase.use { db ->
                assertEquals(1, db.version)
                db.setForeignKeyConstraintsEnabled(true)
                seedBlock(db)
            }
        } finally {
            helper.close()
        }
    }

    private fun runStepMigration(
        context: Context,
        dbName: String,
        fromVersion: Int,
        toVersion: Int,
        migration: Migration,
        postMigrationBlock: (SupportSQLiteDatabase) -> Unit
    ) {
        assertEquals(fromVersion, migration.startVersion)
        assertEquals(toVersion, migration.endVersion)

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(toVersion) {
                    override fun onConfigure(db: SupportSQLiteDatabase) {
                        db.setForeignKeyConstraintsEnabled(true)
                    }

                    override fun onCreate(db: SupportSQLiteDatabase) {
                        throw AssertionError("Expected existing DB at version $fromVersion, not fresh onCreate")
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
                        assertEquals("Unexpected start version before v$fromVersion->v$toVersion", fromVersion, oldVersion)
                        assertEquals("Unexpected target version during v$fromVersion->v$toVersion", toVersion, newVersion)
                        migration.migrate(db)
                    }
                })
                .build()
        )
        try {
            helper.writableDatabase.use { db ->
                db.setForeignKeyConstraintsEnabled(true)
                assertEquals("Database version after MIGRATION_${fromVersion}_$toVersion", toVersion, db.version)
                assertSchemaMatchesExportedJson(db, toVersion)
                assertForeignKeyCheckClean(db, "after MIGRATION_${fromVersion}_$toVersion")
                postMigrationBlock(db)
            }
        } finally {
            helper.close()
        }
    }

    @Test
    fun `all 7 historical and target Room schema files v1 through v7 exist and are valid`() {
        val expectedTableCounts = mapOf(
            1 to 1,
            2 to 2,
            3 to 3,
            4 to 6,
            5 to 6,
            6 to 8,
            7 to 20,
            8 to 21,
            9 to 27
        )
        for (version in 1..9) {
            val dbNode = readExportedSchemaJson(version)
            val entities = dbNode.getJSONArray("entities")
            assertEquals("Unexpected entity count in $version.json", expectedTableCounts.getValue(version), entities.length())
            assertTrue(dbNode.getString("identityHash").isNotBlank())
        }
        assertEquals("zamira_wash_local.db", AppDatabase.DATABASE_NAME)
    }

    @Test
    fun `full chain v1 to v7 executes MIGRATION_1_2 through MIGRATION_6_7 sequentially, preserves v1 data, validates schema v7, foreign keys, integrity, and Domain B scope`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("m2c_full_v1_v7")
        val bizPrimaryId = "biz-v1-primary-${UUID.randomUUID()}"
        val bizMinimalId = "biz-v1-minimal-${UUID.randomUUID()}"

        try {
            createV1DatabaseFromSchema(context, dbName) { v1Db ->
                v1Db.execSQL(
                    """
                    INSERT INTO businesses (
                        id, central_business_id, business_name, owner_name, owner_phone,
                        business_address, business_status, registration_status, identity_verified_at,
                        business_timezone, created_at, updated_at
                    ) VALUES
                        ('$bizPrimaryId', 'central-01', 'Zamira Wash Pusat', 'Khadijah', '081234567890',
                         'Jl. Merdeka No. 10', 'ACTIVE', 'VERIFIED', 1735689500000,
                         'Asia/Jakarta', 1735689600000, 1735689605000),
                        ('$bizMinimalId', NULL, 'Zamira Wash Cabang', 'Nizam', NULL,
                         NULL, 'INACTIVE', 'LOCAL_ONLY', NULL,
                         'Asia/Makassar', 1735689610000, 1735689620000)
                    """.trimIndent()
                )
            }

            // Track exact sequential execution order 1->2->3->4->5->6->7 delegating directly to production Migrations
            val executedSteps = mutableListOf<String>()
            val stepCounter = AtomicInteger(0)
            val trackedMigrations = productionMigrations.map { prod ->
                object : Migration(prod.startVersion, prod.endVersion) {
                    override fun migrate(db: SupportSQLiteDatabase) {
                        val seq = stepCounter.incrementAndGet()
                        executedSteps.add("$seq:${prod.startVersion}->${prod.endVersion}")
                        prod.migrate(db)
                    }
                }
            }.toTypedArray()

            // Open WITHOUT constraintCallback first to prove migrations themselves install triggers & partial indexes
            val migratedWithoutCallback = Room.databaseBuilder(context, HistoricalV9AppDatabase::class.java, dbName)
                .addMigrations(*trackedMigrations)
                .allowMainThreadQueries()
                .build()
            try {
                val sqlite = migratedWithoutCallback.openHelper.writableDatabase
                sqlite.setForeignKeyConstraintsEnabled(true)

                assertEquals(
                    listOf("1:1->2", "2:2->3", "3:3->4", "4:4->5", "5:5->6", "6:6->7", "7:7->8", "8:8->9"),
                    executedSteps
                )
                assertEquals(9, sqlite.version)
                assertEquals(readExportedSchemaJson(9).getString("identityHash"), readIdentityHash(sqlite))
                assertSchemaMatchesExportedJson(sqlite, 9)
                assertForeignKeyCheckClean(sqlite, "full v1->v7 migration")
                assertIntegrityCheckOk(sqlite, "full v1->v7 migration")
                assertDomainBScopeAndEmptySeedTables(sqlite)
                assertCanonicalTriggersAndPartialIndexes(sqlite)

                // Verify initial v1 businesses preserved verbatim
                val allBusinesses = listOf(
                    migratedWithoutCallback.businessDao().getBusinessByIdSync(bizPrimaryId),
                    migratedWithoutCallback.businessDao().getBusinessByIdSync(bizMinimalId)
                )
                val primary = allBusinesses[0]!!
                assertEquals("central-01", primary.centralBusinessId)
                assertEquals("Zamira Wash Pusat", primary.businessName)
                assertEquals("Khadijah", primary.ownerName)
                assertEquals("081234567890", primary.ownerPhone)
                assertEquals("Jl. Merdeka No. 10", primary.businessAddress)
                assertEquals("ACTIVE", primary.businessStatus)
                assertEquals("VERIFIED", primary.registrationStatus)
                assertEquals(1735689500000L, primary.identityVerifiedAt)
                assertEquals("Asia/Jakarta", primary.businessTimezone)
                assertEquals(1735689600000L, primary.createdAt)
                assertEquals(1735689605000L, primary.updatedAt)

                val minimal = allBusinesses[1]!!
                assertNull(minimal.centralBusinessId)
                assertEquals("Zamira Wash Cabang", minimal.businessName)
                assertEquals("Nizam", minimal.ownerName)
                assertNull(minimal.ownerPhone)
                assertNull(minimal.businessAddress)
                assertEquals("INACTIVE", minimal.businessStatus)
                assertEquals("LOCAL_ONLY", minimal.registrationStatus)
                assertNull(minimal.identityVerifiedAt)
                assertEquals("Asia/Makassar", minimal.businessTimezone)
                assertEquals(1735689610000L, minimal.createdAt)
                assertEquals(1735689620000L, minimal.updatedAt)

                // Verify MIGRATION_3_4 auto-created business_security_settings with FIVE_MINUTES defaults
                val secPrimary = migratedWithoutCallback.businessSecuritySettingsDao().getByBusinessId(bizPrimaryId)!!
                assertEquals("FIVE_MINUTES", secPrimary.idleTimeout)
                assertEquals("FIVE_MINUTES", secPrimary.backgroundTimeout)
                assertEquals(1735689605000L, secPrimary.updatedAt)

                val secMinimal = migratedWithoutCallback.businessSecuritySettingsDao().getByBusinessId(bizMinimalId)!!
                assertEquals("FIVE_MINUTES", secMinimal.idleTimeout)
                assertEquals("FIVE_MINUTES", secMinimal.backgroundTimeout)
                assertEquals(1735689620000L, secMinimal.updatedAt)

                // Verify no synthetic dummy data inserted into any other table
                assertEquals(2, migratedWithoutCallback.businessDao().count())
                assertEquals(0, migratedWithoutCallback.userDao().countAll())
                assertEquals(0, migratedWithoutCallback.userPermissionDao().countAll())
                assertEquals(0, migratedWithoutCallback.registeredDeviceDao().countAll())
                assertEquals(0, migratedWithoutCallback.userSessionDao().countAll())
                assertEquals(0, migratedWithoutCallback.auditLogDao().countAll())
                assertEquals(0, migratedWithoutCallback.onboardingProgressDao().countAll())
            } finally {
                migratedWithoutCallback.close()
            }

            // Reopen with production constraintCallback as used in AppDatabase.getInstance
            val reopenedWithCallback = Room.databaseBuilder(context, HistoricalV9AppDatabase::class.java, dbName)
                .addMigrations(*productionMigrations)
                .addCallback(AppDatabase.constraintCallback)
                .allowMainThreadQueries()
                .build()
            try {
                val sqlite = reopenedWithCallback.openHelper.writableDatabase
                assertEquals(9, sqlite.version)
                assertCanonicalTriggersAndPartialIndexes(sqlite)
                assertForeignKeyCheckClean(sqlite, "reopen with constraintCallback")
                assertIntegrityCheckOk(sqlite, "reopen with constraintCallback")
            } finally {
                reopenedWithCallback.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }

    @Test
    fun `staged migration v1-v2-v3-v4-v5-v6-v7 seeds representative data at each intermediate version and preserves records, defaults, nullability, and relations`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("m2c_staged_v1_v7")
        val fastHasher = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000)
        val ownerHash = fastHasher.hashPin("123456")
        val empHash = fastHasher.hashPin("654321")
        val tempEmpHash = fastHasher.hashPin("246810")

        val bizId = "biz-staged-1"
        val ownerId = "usr-owner-staged"
        val empId = "usr-emp-staged"
        val tempEmpId = "usr-temp-staged"
        val permId = "perm-staged-1"
        val deviceId = "dev-staged-1"
        val sessionId = "sess-staged-1"
        val auditId = "aud-staged-1"
        val onboardingId = "onb-staged-1"

        try {
            // v1 seed
            createV1DatabaseFromSchema(context, dbName) { db1 ->
                db1.execSQL(
                    """
                    INSERT INTO businesses (
                        id, central_business_id, business_name, owner_name, owner_phone,
                        business_address, business_status, registration_status, identity_verified_at,
                        business_timezone, created_at, updated_at
                    ) VALUES (
                        '$bizId', NULL, 'Zamira Staged', 'Nizam', '081200001111',
                        'Jl. Melati No. 7', 'ACTIVE', 'LOCAL_ONLY', NULL,
                        'Asia/Jakarta', 1735689600000, 1735689605000
                    )
                    """.trimIndent()
                )
            }

            // v1 -> v2 + seed users
            runStepMigration(context, dbName, 1, 2, AppDatabase.MIGRATION_1_2) { db2 ->
                db2.execSQL(
                    """
                    INSERT INTO users (
                        id, business_id, display_name, phone, pin_hash, pin_salt,
                        role, status, created_at, last_login_at
                    ) VALUES
                        ('$ownerId', '$bizId', 'Nizam Owner', '081200001111', '${ownerHash.pinHash}', '${ownerHash.pinSalt}', 'OWNER', 'ACTIVE', 1735689610000, 1735689615000),
                        ('$empId', '$bizId', 'Siti Kasir', NULL, '${empHash.pinHash}', '${empHash.pinSalt}', 'EMPLOYEE', 'ACTIVE', 1735689611000, NULL)
                    """.trimIndent()
                )
            }

            // v2 -> v3 + seed user_permissions
            runStepMigration(context, dbName, 2, 3, AppDatabase.MIGRATION_2_3) { db3 ->
                db3.execSQL(
                    """
                    INSERT INTO user_permissions (
                        id, business_id, user_id, permission_code, is_allowed, created_at, updated_at
                    ) VALUES (
                        '$permId', '$bizId', '$empId', 'ORDER_CREATE', 1, 1735689620000, 1735689620000
                    )
                    """.trimIndent()
                )
            }

            // v3 -> v4 + verify security settings default backfill + seed registered_devices & user_sessions
            runStepMigration(context, dbName, 3, 4, AppDatabase.MIGRATION_3_4) { db4 ->
                db4.query(
                    "SELECT idle_timeout, background_timeout, updated_at FROM business_security_settings WHERE business_id = ?",
                    arrayOf(bizId)
                ).use { c ->
                    assertTrue(c.moveToFirst())
                    assertEquals("FIVE_MINUTES", c.getString(0))
                    assertEquals("FIVE_MINUTES", c.getString(1))
                    assertEquals(1735689605000L, c.getLong(2))
                }
                db4.execSQL(
                    """
                    INSERT INTO registered_devices (
                        id, business_id, device_name, device_type, app_installation_id,
                        central_device_id, is_primary, status, registered_at, last_seen_at
                    ) VALUES (
                        '$deviceId', '$bizId', 'Kasir Utama', 'PHONE', 'install-staged-1',
                        NULL, 1, 'ACTIVE', 1735689630000, 1735689635000
                    )
                    """.trimIndent()
                )
                db4.execSQL(
                    """
                    INSERT INTO user_sessions (
                        id, business_id, user_id, device_id, started_at, last_activity_at, locked_at, ended_at, status
                    ) VALUES (
                        '$sessionId', '$bizId', '$ownerId', '$deviceId', 1735689640000, 1735689645000, NULL, NULL, 'ACTIVE'
                    )
                    """.trimIndent()
                )
            }

            // v4 -> v5 + verify legacy users got must_change_pin = 0 + seed user with must_change_pin = 1
            runStepMigration(context, dbName, 4, 5, AppDatabase.MIGRATION_4_5) { db5 ->
                db5.query("SELECT must_change_pin FROM users WHERE id = ?", arrayOf(ownerId)).use { c ->
                    assertTrue(c.moveToFirst())
                    assertEquals(0, c.getInt(0))
                }
                db5.query("SELECT must_change_pin FROM users WHERE id = ?", arrayOf(empId)).use { c ->
                    assertTrue(c.moveToFirst())
                    assertEquals(0, c.getInt(0))
                }
                db5.execSQL(
                    """
                    INSERT INTO users (
                        id, business_id, display_name, phone, pin_hash, pin_salt,
                        role, status, created_at, last_login_at, must_change_pin
                    ) VALUES (
                        '$tempEmpId', '$bizId', 'Budi Magang', NULL, '${tempEmpHash.pinHash}', '${tempEmpHash.pinSalt}',
                        'EMPLOYEE', 'INACTIVE', 1735689650000, NULL, 1
                    )
                    """.trimIndent()
                )
            }

            // v5 -> v6 + verify A6/A7 empty + seed audit_logs & onboarding_progress
            runStepMigration(context, dbName, 5, 6, AppDatabase.MIGRATION_5_6) { db6 ->
                assertEquals(0, queryCount(db6, "audit_logs"))
                assertEquals(0, queryCount(db6, "onboarding_progress"))
                db6.execSQL(
                    """
                    INSERT INTO audit_logs (
                        id, business_id, actor_user_id, actor_type, action, entity_type, entity_id,
                        before_data, after_data, reason, device_id, correlation_id, created_at
                    ) VALUES (
                        '$auditId', '$bizId', '$ownerId', 'USER', 'BUSINESS_CREATED', 'BUSINESS', '$bizId',
                        NULL, '{"schema_version":1}', NULL, '$deviceId', NULL, 1735689660000
                    )
                    """.trimIndent()
                )
                db6.execSQL(
                    """
                    INSERT INTO onboarding_progress (
                        id, business_id, step_code, status, completed_at, updated_at
                    ) VALUES (
                        '$onboardingId', '$bizId', 'BUSINESS_PROFILE', 'COMPLETED', 1735689665000, 1735689665000
                    )
                    """.trimIndent()
                )
            }

            // v6 -> v7 via RoomDatabase (also validates RoomOpenDelegate schema hash and entity mapping)
            val roomDb = Room.databaseBuilder(context, HistoricalV9AppDatabase::class.java, dbName)
                .addMigrations(*productionMigrations)
                .addCallback(AppDatabase.constraintCallback)
                .allowMainThreadQueries()
                .build()
            try {
                val db7 = roomDb.openHelper.writableDatabase
                db7.setForeignKeyConstraintsEnabled(true)
                assertEquals(9, db7.version)
                assertSchemaMatchesExportedJson(db7, 9)
                assertDomainBScopeAndEmptySeedTables(db7)
                assertForeignKeyCheckClean(db7, "staged v1->v7 final")
                assertIntegrityCheckOk(db7, "staged v1->v7 final")

                // Verify all Domain A records from v1..v6 survived intact
                val persistedBiz = roomDb.businessDao().getBusinessByIdSync(bizId)!!
                assertEquals("Zamira Staged", persistedBiz.businessName)
                assertEquals("081200001111", persistedBiz.ownerPhone)

                val persistedOwner = roomDb.userDao().getUserById(ownerId)!!
                assertEquals(ownerHash.pinHash, persistedOwner.pinHash)
                assertEquals(ownerHash.pinSalt, persistedOwner.pinSalt)
                assertEquals(0, persistedOwner.mustChangePin)

                val persistedEmp = roomDb.userDao().getUserById(empId)!!
                assertNull(persistedEmp.phone)
                assertEquals(0, persistedEmp.mustChangePin)

                val persistedTemp = roomDb.userDao().getUserById(tempEmpId)!!
                assertEquals(1, persistedTemp.mustChangePin)
                assertEquals("INACTIVE", persistedTemp.status)

                val perm = roomDb.userPermissionDao().getPermission(bizId, empId, "ORDER_CREATE")!!
                assertEquals(permId, perm.id)
                assertEquals(1, perm.isAllowed)

                assertNotNull(roomDb.registeredDeviceDao().getPrimaryActiveDevice(bizId))
                assertNotNull(roomDb.userSessionDao().getSessionById(sessionId))
                assertEquals("FIVE_MINUTES", roomDb.businessSecuritySettingsDao().getByBusinessId(bizId)!!.idleTimeout)
                assertEquals(1, roomDb.auditLogDao().countAll())
                assertEquals("COMPLETED", roomDb.onboardingProgressDao().getByBusinessAndStep(bizId, "BUSINESS_PROFILE")!!.status)

                // Test Domain B default values, nullability, and relations to v1 business / v2 owner
                val custId = "cust-staged-1"
                val catId = "cat-staged-1"
                val svcId = "svc-staged-1"
                val ordId = "ord-staged-1"
                val payloadHex = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"

                // Omit credit_limit_amount to verify SQLite DEFAULT 0, keep nullable phone/address/notes NULL
                db7.execSQL(
                    """
                    INSERT INTO customers (
                        id, business_id, customer_number, name, normalized_name,
                        phone, normalized_phone, address, notes, status, created_at, updated_at
                    ) VALUES (
                        '$custId', '$bizId', 'PEL-00001', 'Pelanggan Staged', 'pelanggan staged',
                        NULL, NULL, NULL, NULL, 'ACTIVE', 1735689700000, 1735689700000
                    )
                    """.trimIndent()
                )
                val insertedCustomer = roomDb.customerDao().getByIdSync(bizId, custId)!!
                assertEquals(0L, insertedCustomer.creditLimitAmount)
                assertNull(insertedCustomer.phone)
                assertNull(insertedCustomer.address)

                // Omit sort_order to verify SQLite DEFAULT 0
                db7.execSQL(
                    """
                    INSERT INTO service_categories (
                        id, business_id, name, code, description, status, created_at, updated_at
                    ) VALUES (
                        '$catId', '$bizId', 'Kiloan', 'KIL', NULL, 'ACTIVE', 1735689701000, 1735689701000
                    )
                    """.trimIndent()
                )
                val insertedCategory = roomDb.serviceCategoryDao().getByIdSync(bizId, catId)!!
                assertEquals(0, insertedCategory.sortOrder)
                assertNull(insertedCategory.description)

                db7.execSQL(
                    """
                    INSERT INTO services (
                        id, business_id, category_id, service_code, name, unit_code,
                        pricing_mode, base_price, estimated_duration_minutes, description, status, created_at, updated_at
                    ) VALUES (
                        '$svcId', '$bizId', '$catId', 'CKG', 'Cuci Kering', 'KG',
                        'PER_WEIGHT', 7000, NULL, NULL, 'ACTIVE', 1735689702000, 1735689702000
                    )
                    """.trimIndent()
                )
                db7.execSQL(
                    """
                    INSERT INTO orders (
                        id, business_id, customer_id, order_number, idempotency_key, payload_hash,
                        order_status, payment_status, subtotal, discount_total, additional_fee_total, grand_total,
                        estimated_completion_at, actual_completed_at, handed_over_at, notes,
                        created_by_user_id, created_at, updated_at
                    ) VALUES (
                        '$ordId', '$bizId', '$custId', 'ORD-00001', 'idem-staged-1', '$payloadHex',
                        'RECEIVED', 'UNPAID', 14000, 0, 0, 14000,
                        NULL, NULL, NULL, NULL,
                        '$ownerId', 1735689703000, 1735689703000
                    )
                    """.trimIndent()
                )
                assertEquals(1, roomDb.orderReferenceDao().countAllOrders())
                assertForeignKeyCheckClean(db7, "staged v1->v7 after cross-version Domain A/B writes")
                assertIntegrityCheckOk(db7, "staged v1->v7 after cross-version Domain A/B writes")
            } finally {
                roomDb.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }

    @Test
    fun `migrated v1 to v7 database enforces all 51 triggers, repairs drifted trigger without IF NOT EXISTS silence, and rejects invalid SQLite mutations`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("m2c_triggers_v1_v7")
        val fastHasher = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000)
        val ownerHash = fastHasher.hashPin("123456")

        try {
            createV1DatabaseFromSchema(context, dbName) { v1Db ->
                v1Db.execSQL(
                    """
                    INSERT INTO businesses (
                        id, central_business_id, business_name, owner_name, owner_phone,
                        business_address, business_status, registration_status, identity_verified_at,
                        business_timezone, created_at, updated_at
                    ) VALUES (
                        'biz-trg-1', NULL, 'Zamira Trigger Test', 'Nizam', NULL,
                        NULL, 'ACTIVE', 'LOCAL_ONLY', NULL,
                        'Asia/Jakarta', 1735689600000, 1735689600000
                    )
                    """.trimIndent()
                )
            }

            val roomDb = Room.databaseBuilder(context, HistoricalV9AppDatabase::class.java, dbName)
                .addMigrations(*productionMigrations)
                .addCallback(AppDatabase.constraintCallback)
                .build()
            try {
                val db = roomDb.openHelper.writableDatabase
                db.setForeignKeyConstraintsEnabled(true)
                assertCanonicalTriggersAndPartialIndexes(db)

                // Verify installer does NOT silently keep wrong trigger definitions (not masked by IF NOT EXISTS)
                db.execSQL("DROP TRIGGER `trg_b_orders_insert_guard`")
                db.execSQL(
                    """
                    CREATE TRIGGER `trg_b_orders_insert_guard`
                    BEFORE INSERT ON `orders`
                    WHEN 0
                    BEGIN
                        SELECT RAISE(ABORT, 'broken drifted trigger');
                    END
                    """.trimIndent()
                )
                AppDatabase.installConstraintTriggers(db)
                assertCanonicalTriggersAndPartialIndexes(db)

                // Seed valid prerequisite rows for negative trigger assertions
                db.execSQL(
                    """
                    INSERT INTO users (
                        id, business_id, display_name, phone, pin_hash, pin_salt,
                        role, status, created_at, last_login_at, must_change_pin
                    ) VALUES (
                        'usr-trg-owner', 'biz-trg-1', 'Owner Trg', NULL, '${ownerHash.pinHash}', '${ownerHash.pinSalt}',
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
                        'dev-trg-1', 'biz-trg-1', 'Phone 1', 'PHONE', 'inst-trg-1',
                        NULL, 1, 'ACTIVE', 1735689602000, NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO customers (
                        id, business_id, customer_number, name, normalized_name,
                        phone, normalized_phone, address, notes, status, credit_limit_amount, created_at, updated_at
                    ) VALUES (
                        'cust-trg-1', 'biz-trg-1', 'PEL-00001', 'Ani', 'ani',
                        NULL, NULL, NULL, NULL, 'ACTIVE', 0, 1735689603000, 1735689603000
                    )
                    """.trimIndent()
                )
                val validHash = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
                db.execSQL(
                    """
                    INSERT INTO orders (
                        id, business_id, customer_id, order_number, idempotency_key, payload_hash,
                        order_status, payment_status, subtotal, discount_total, additional_fee_total, grand_total,
                        estimated_completion_at, actual_completed_at, handed_over_at, notes,
                        created_by_user_id, created_at, updated_at
                    ) VALUES (
                        'ord-trg-1', 'biz-trg-1', 'cust-trg-1', 'ORD-1', 'idem-1', '$validHash',
                        'RECEIVED', 'UNPAID', 10000, 0, 0, 10000,
                        NULL, NULL, NULL, NULL,
                        'usr-trg-owner', 1735689604000, 1735689604000
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO audit_logs (
                        id, business_id, actor_user_id, actor_type, action, entity_type, entity_id, created_at
                    ) VALUES (
                        'aud-trg-1', 'biz-trg-1', 'usr-trg-owner', 'USER', 'CREATED', 'BUSINESS', 'biz-trg-1', 1735689605000
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO order_revisions (
                        id, business_id, order_id, revision_number, revision_type, before_snapshot, after_snapshot,
                        reason, created_by_user_id, approved_by_user_id, created_at
                    ) VALUES (
                        'rev-trg-1', 'biz-trg-1', 'ord-trg-1', 1, 'EDIT', '{}', '{}',
                        'Initial revision', 'usr-trg-owner', NULL, 1735689606000
                    )
                    """.trimIndent()
                )

                assertConstraintRejected("businesses.business_status invalid") {
                    db.execSQL("UPDATE businesses SET business_status = 'BROKEN' WHERE id = 'biz-trg-1'")
                }
                assertConstraintRejected("last ACTIVE OWNER cannot be deactivated") {
                    db.execSQL("UPDATE users SET status = 'INACTIVE' WHERE id = 'usr-trg-owner'")
                }
                assertConstraintRejected("second primary ACTIVE device rejected") {
                    db.execSQL(
                        """
                        INSERT INTO registered_devices (
                            id, business_id, device_name, device_type, app_installation_id,
                            central_device_id, is_primary, status, registered_at, last_seen_at
                        ) VALUES (
                            'dev-trg-2', 'biz-trg-1', 'Tablet 2', 'TABLET', 'inst-trg-2',
                            NULL, 1, 'ACTIVE', 1735689607000, NULL
                        )
                        """.trimIndent()
                    )
                }
                assertConstraintRejected("audit_logs UPDATE blocked (append-only)") {
                    db.execSQL("UPDATE audit_logs SET reason = 'tamper' WHERE id = 'aud-trg-1'")
                }
                assertConstraintRejected("audit_logs DELETE blocked (append-only)") {
                    db.execSQL("DELETE FROM audit_logs WHERE id = 'aud-trg-1'")
                }
                assertConstraintRejected("customers phone/normalized_phone asymmetry rejected") {
                    db.execSQL(
                        """
                        INSERT INTO customers (
                            id, business_id, customer_number, name, normalized_name,
                            phone, normalized_phone, address, notes, status, credit_limit_amount, created_at, updated_at
                        ) VALUES (
                            'cust-bad', 'biz-trg-1', 'PEL-00002', 'Bad', 'bad',
                            '0812', NULL, NULL, NULL, 'ACTIVE', 0, 1, 1
                        )
                        """.trimIndent()
                    )
                }
                assertConstraintRejected("orders arithmetic invariant subtotal-discount+fee != grand_total rejected") {
                    db.execSQL(
                        """
                        INSERT INTO orders (
                            id, business_id, customer_id, order_number, idempotency_key, payload_hash,
                            order_status, payment_status, subtotal, discount_total, additional_fee_total, grand_total,
                            estimated_completion_at, actual_completed_at, handed_over_at, notes,
                            created_by_user_id, created_at, updated_at
                        ) VALUES (
                            'ord-bad', 'biz-trg-1', 'cust-trg-1', 'ORD-BAD', 'idem-bad', '$validHash',
                            'RECEIVED', 'UNPAID', 10000, 1000, 0, 10000,
                            NULL, NULL, NULL, NULL,
                            'usr-trg-owner', 1735689608000, 1735689608000
                        )
                        """.trimIndent()
                    )
                }
                assertConstraintRejected("order_revisions UPDATE blocked (append-only)") {
                    db.execSQL("UPDATE order_revisions SET reason = 'tamper' WHERE id = 'rev-trg-1'")
                }
                assertConstraintRejected("order_revisions DELETE blocked (append-only)") {
                    db.execSQL("DELETE FROM order_revisions WHERE id = 'rev-trg-1'")
                }

                assertForeignKeyCheckClean(db, "after trigger rejection tests")
                assertIntegrityCheckOk(db, "after trigger rejection tests")
            } finally {
                roomDb.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }

    @Test
    fun `fresh v7 database and migrated v1 to v7 database have full physical structure, index, FK, trigger, and integrity parity`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val freshDbName = isolatedDbName("m2c_parity_fresh_v7")
        val migratedDbName = isolatedDbName("m2c_parity_migrated_v1_v7")

        try {
            createV1DatabaseFromSchema(context, migratedDbName) { v1Db ->
                v1Db.execSQL(
                    """
                    INSERT INTO businesses (
                        id, central_business_id, business_name, owner_name, owner_phone,
                        business_address, business_status, registration_status, identity_verified_at,
                        business_timezone, created_at, updated_at
                    ) VALUES (
                        'biz-parity-v1', NULL, 'Zamira Parity V1', 'Nizam', NULL,
                        NULL, 'ACTIVE', 'LOCAL_ONLY', NULL,
                        'Asia/Jakarta', 1735689600000, 1735689600000
                    )
                    """.trimIndent()
                )
            }

            val freshDb = Room.databaseBuilder(context, HistoricalV9AppDatabase::class.java, freshDbName)
                .addCallback(AppDatabase.constraintCallback)
                .build()
            val migratedDb = Room.databaseBuilder(context, HistoricalV9AppDatabase::class.java, migratedDbName)
                .addMigrations(*productionMigrations)
                .addCallback(AppDatabase.constraintCallback)
                .build()

            try {
                val freshSqlite = freshDb.openHelper.writableDatabase
                val migratedSqlite = migratedDb.openHelper.writableDatabase
                freshSqlite.setForeignKeyConstraintsEnabled(true)
                migratedSqlite.setForeignKeyConstraintsEnabled(true)

                assertEquals(9, freshSqlite.version)
                assertEquals(9, migratedSqlite.version)
                assertEquals(readIdentityHash(freshSqlite), readIdentityHash(migratedSqlite))
                assertEquals(readExportedSchemaJson(9).getString("identityHash"), readIdentityHash(migratedSqlite))

                val freshTables = listDomainTables(freshSqlite)
                val migratedTables = listDomainTables(migratedSqlite)
                assertEquals(expectedAll20Tables, freshTables)
                assertEquals(expectedAll20Tables, migratedTables)

                forbiddenOutOfScopeTables.forEach { forbidden ->
                    assertFalse("Fresh v7 must not contain $forbidden", freshTables.contains(forbidden))
                    assertFalse("Migrated v1->v7 must not contain $forbidden", migratedTables.contains(forbidden))
                }

                expectedAll20Tables.sorted().forEach { table ->
                    assertEquals(
                        "Column structure mismatch between fresh v7 and migrated v1->v7 on table `$table`",
                        readColumns(freshSqlite, table),
                        readColumns(migratedSqlite, table)
                    )
                    assertEquals(
                        "Foreign key mismatch between fresh v7 and migrated v1->v7 on table `$table`",
                        readForeignKeys(freshSqlite, table),
                        readForeignKeys(migratedSqlite, table)
                    )
                    assertEquals(
                        "Index mismatch between fresh v7 and migrated v1->v7 on table `$table`",
                        readIndices(freshSqlite, table),
                        readIndices(migratedSqlite, table)
                    )
                    assertEquals(
                        "CREATE TABLE SQL mismatch between fresh v7 and migrated v1->v7 on table `$table`",
                        normalizeTableSql(readTableCreateSql(freshSqlite, table)),
                        normalizeTableSql(readTableCreateSql(migratedSqlite, table))
                    )
                }

                assertEquals(readPartialIndices(freshSqlite), readPartialIndices(migratedSqlite))
                assertEquals(readTriggers(freshSqlite), readTriggers(migratedSqlite))
                assertEquals(emptySet<String>(), readViews(freshSqlite))
                assertEquals(emptySet<String>(), readViews(migratedSqlite))

                assertSchemaMatchesExportedJson(freshSqlite, 9)
                assertSchemaMatchesExportedJson(migratedSqlite, 9)
                assertForeignKeyCheckClean(freshSqlite, "fresh v7")
                assertForeignKeyCheckClean(migratedSqlite, "migrated v1->v7")
                assertIntegrityCheckOk(freshSqlite, "fresh v7")
                assertIntegrityCheckOk(migratedSqlite, "migrated v1->v7")
            } finally {
                freshDb.close()
                migratedDb.close()
            }
        } finally {
            deleteDbFiles(context, freshDbName)
            deleteDbFiles(context, migratedDbName)
        }
    }

    private fun assertSchemaMatchesExportedJson(db: SupportSQLiteDatabase, version: Int) {
        val schemaNode = readExportedSchemaJson(version)
        val entities = schemaNode.getJSONArray("entities")
        val expectedTables = mutableSetOf<String>()
        for (i in 0 until entities.length()) {
            expectedTables.add(entities.getJSONObject(i).getString("tableName"))
        }

        val actualTables = listDomainTables(db)
        assertEquals("Table set mismatch against schema $version.json", expectedTables, actualTables)

        for (i in 0 until entities.length()) {
            val entity = entities.getJSONObject(i)
            val tableName = entity.getString("tableName")

            val pkColumns = jsonStringList(entity.getJSONObject("primaryKey").getJSONArray("columnNames"))
            val fields = entity.getJSONArray("fields")
            val expectedCols = mutableListOf<ColumnSpec>()
            for (f in 0 until fields.length()) {
                val field = fields.getJSONObject(f)
                val colName = field.getString("columnName")
                val pkIdx = pkColumns.indexOf(colName)
                expectedCols.add(
                    ColumnSpec(
                        name = colName,
                        type = field.getString("affinity"),
                        notNull = if (field.optBoolean("notNull", false)) 1 else 0,
                        defaultValue = if (field.has("defaultValue") && !field.isNull("defaultValue")) {
                            field.getString("defaultValue")
                        } else {
                            null
                        },
                        primaryKeyOrder = if (pkIdx >= 0) pkIdx + 1 else 0
                    )
                )
            }
            val actualCols = readColumns(db, tableName)
            assertEquals("Schema v$version column mismatch on table `$tableName`", expectedCols, actualCols)

            val fksArray = entity.optJSONArray("foreignKeys")
            val expectedFks = mutableListOf<ForeignKeySpec>()
            if (fksArray != null) {
                for (k in 0 until fksArray.length()) {
                    val fk = fksArray.getJSONObject(k)
                    expectedFks.add(
                        ForeignKeySpec(
                            table = fk.getString("table"),
                            fromColumns = jsonStringList(fk.getJSONArray("columns")),
                            toColumns = jsonStringList(fk.getJSONArray("referencedColumns")),
                            onUpdate = fk.getString("onUpdate"),
                            onDelete = fk.getString("onDelete")
                        )
                    )
                }
            }
            val sortedExpectedFks = expectedFks.sortedWith(
                compareBy({ it.table }, { it.fromColumns.joinToString(",") }, { it.toColumns.joinToString(",") })
            )
            val actualFks = readForeignKeys(db, tableName)
            assertEquals("Schema v$version foreign key mismatch on table `$tableName`", sortedExpectedFks, actualFks)

            val idxArray = entity.optJSONArray("indices")
            val expectedIndices = mutableListOf<IndexSpec>()
            if (idxArray != null) {
                for (x in 0 until idxArray.length()) {
                    val idx = idxArray.getJSONObject(x)
                    expectedIndices.add(
                        IndexSpec(
                            name = idx.getString("name"),
                            unique = if (idx.optBoolean("unique", false)) 1 else 0,
                            columns = jsonStringList(idx.getJSONArray("columnNames"))
                        )
                    )
                }
            }
            val actualIndicesByName = readIndices(db, tableName).associateBy { it.name }
            expectedIndices.forEach { expectedIdx ->
                val actualIdx = actualIndicesByName[expectedIdx.name]
                assertNotNull("Missing expected v$version index `${expectedIdx.name}` on table `$tableName`", actualIdx)
                assertEquals(
                    "Index definition mismatch for `${expectedIdx.name}` on table `$tableName` (v$version)",
                    expectedIdx,
                    actualIdx
                )
            }
        }
    }

    private fun assertDomainBScopeAndEmptySeedTables(db: SupportSQLiteDatabase) {
        val tables = listDomainTables(db)
        expectedDomainB12Tables.forEach { table ->
            assertTrue("Required Domain B table `$table` missing at v7", tables.contains(table))
            assertEquals("Domain B table `$table` must have 0 synthetic rows after migration", 0, queryCount(db, table))
        }
        forbiddenOutOfScopeTables.forEach { forbidden ->
            assertFalse("Out-of-scope table `$forbidden` must NOT exist in v7", tables.contains(forbidden))
        }
    }

    private fun assertCanonicalTriggersAndPartialIndexes(db: SupportSQLiteDatabase) {
        AppDatabase.verifyManagedPartialIndexesStrict(db)
        AppDatabase.verifyManagedTriggersStrict(db)
        val actualTriggers = readTriggers(db)
        val expectedSpecs = HistoricalV9AppDatabase.canonicalTriggerSpecsV9()
        assertEquals(69, expectedSpecs.size)
        assertEquals(
            "Unexpected or missing triggers compared to canonical 69 triggers",
            expectedSpecs.map { it.name }.toSet(),
            actualTriggers.keys
        )
        expectedSpecs.forEach { spec ->
            val (tbl, normalizedSql) = actualTriggers.getValue(spec.name)
            assertEquals("Trigger `${spec.name}` table mismatch", spec.tableName, tbl)
            assertEquals(
                "Trigger `${spec.name}` SQL mismatch",
                AppDatabase.normalizeTriggerSql(spec.createSql),
                normalizedSql
            )
        }
    }

    private fun assertForeignKeyCheckClean(db: SupportSQLiteDatabase, stage: String) {
        db.query("PRAGMA foreign_key_check").use { c ->
            if (c.moveToFirst()) {
                val tbl = c.getString(0)
                val rowId = c.getLong(1)
                val parent = c.getString(2)
                throw AssertionError(
                    "PRAGMA foreign_key_check violation at [$stage]: table=$tbl, rowid=$rowId, parent=$parent"
                )
            }
        }
    }

    private fun assertIntegrityCheckOk(db: SupportSQLiteDatabase, stage: String) {
        val results = mutableListOf<String>()
        db.query("PRAGMA integrity_check").use { c ->
            while (c.moveToNext()) {
                results.add(c.getString(0))
            }
        }
        assertEquals("PRAGMA integrity_check failed at [$stage]: $results", listOf("ok"), results)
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

    private fun readViews(db: SupportSQLiteDatabase): Set<String> {
        val out = mutableSetOf<String>()
        db.query("SELECT name FROM sqlite_master WHERE type = 'view'").use { c ->
            while (c.moveToNext()) {
                out.add(c.getString(0))
            }
        }
        return out
    }

    private fun readTableCreateSql(db: SupportSQLiteDatabase, table: String): String {
        return db.query(
            "SELECT sql FROM sqlite_master WHERE type = 'table' AND name = ? LIMIT 1",
            arrayOf(table)
        ).use { c ->
            assertTrue("Missing table `$table` in sqlite_master", c.moveToFirst())
            c.getString(0) ?: ""
        }
    }

    private fun readIdentityHash(db: SupportSQLiteDatabase): String {
        return db.query("SELECT identity_hash FROM room_master_table WHERE id = 42 LIMIT 1").use { c ->
            assertTrue("room_master_table row 42 missing", c.moveToFirst())
            c.getString(0)
        }
    }

    private fun readColumns(db: SupportSQLiteDatabase, table: String): List<ColumnSpec> {
        val cols = mutableListOf<ColumnSpec>()
        db.query("PRAGMA table_info(`$table`)").use { c ->
            val nameIdx = c.getColumnIndexOrThrow("name")
            val typeIdx = c.getColumnIndexOrThrow("type")
            val nnIdx = c.getColumnIndexOrThrow("notnull")
            val dfltIdx = c.getColumnIndexOrThrow("dflt_value")
            val pkIdx = c.getColumnIndexOrThrow("pk")
            while (c.moveToNext()) {
                cols.add(
                    ColumnSpec(
                        name = c.getString(nameIdx),
                        type = c.getString(typeIdx),
                        notNull = c.getInt(nnIdx),
                        defaultValue = c.getString(dfltIdx),
                        primaryKeyOrder = c.getInt(pkIdx)
                    )
                )
            }
        }
        return cols
    }

    private fun readForeignKeys(db: SupportSQLiteDatabase, table: String): List<ForeignKeySpec> {
        data class RawFk(
            val seq: Int,
            val table: String,
            val from: String,
            val to: String,
            val onUpdate: String,
            val onDelete: String
        )
        val grouped = linkedMapOf<Int, MutableList<RawFk>>()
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
                grouped.getOrPut(id) { mutableListOf() }.add(
                    RawFk(
                        seq = c.getInt(seqIdx),
                        table = c.getString(tableIdx),
                        from = c.getString(fromIdx),
                        to = c.getString(toIdx),
                        onUpdate = c.getString(onUpdateIdx),
                        onDelete = c.getString(onDeleteIdx)
                    )
                )
            }
        }
        return grouped.values.map { group ->
            val sorted = group.sortedBy { it.seq }
            ForeignKeySpec(
                table = sorted.first().table,
                fromColumns = sorted.map { it.from },
                toColumns = sorted.map { it.to },
                onUpdate = sorted.first().onUpdate,
                onDelete = sorted.first().onDelete
            )
        }.sortedWith(
            compareBy({ it.table }, { it.fromColumns.joinToString(",") }, { it.toColumns.joinToString(",") })
        )
    }

    private fun readIndices(db: SupportSQLiteDatabase, table: String): List<IndexSpec> {
        val raw = mutableListOf<Pair<String, Int>>()
        db.query("PRAGMA index_list(`$table`)").use { c ->
            val nameIdx = c.getColumnIndexOrThrow("name")
            val uniqueIdx = c.getColumnIndexOrThrow("unique")
            while (c.moveToNext()) {
                val name = c.getString(nameIdx)
                if (!name.startsWith("sqlite_autoindex_")) {
                    raw.add(name to c.getInt(uniqueIdx))
                }
            }
        }
        return raw.sortedBy { it.first }.map { (idxName, unique) ->
            val cols = mutableListOf<Pair<Int, String>>()
            db.query("PRAGMA index_info(`$idxName`)").use { c ->
                val seqIdx = c.getColumnIndexOrThrow("seqno")
                val nameIdx = c.getColumnIndexOrThrow("name")
                while (c.moveToNext()) {
                    cols.add(c.getInt(seqIdx) to c.getString(nameIdx))
                }
            }
            IndexSpec(
                name = idxName,
                unique = unique,
                columns = cols.sortedBy { it.first }.map { it.second }
            )
        }
    }

    private fun readPartialIndices(db: SupportSQLiteDatabase): Map<String, Pair<String, String>> {
        val out = linkedMapOf<String, Pair<String, String>>()
        db.query(
            "SELECT name, tbl_name, sql FROM sqlite_master WHERE type = 'index' AND sql LIKE '%WHERE%' ORDER BY name ASC"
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
            "SELECT name, tbl_name, sql FROM sqlite_master WHERE type = 'trigger' ORDER BY name ASC"
        ).use { c ->
            while (c.moveToNext()) {
                out[c.getString(0)] = c.getString(1) to AppDatabase.normalizeTriggerSql(c.getString(2) ?: "")
            }
        }
        return out
    }

    private fun jsonStringList(arr: JSONArray): List<String> =
        List(arr.length()) { idx -> arr.getString(idx) }

    private fun normalizeTableSql(sql: String): String {
        val collapsed = AppDatabase.normalizeTriggerSql(sql)
            .replace(" (", "(")
            .replace("( ", "(")
            .replace(" )", ")")
            .replace(" ,", ",")
            .replace(",", ", ")
            .replace("  ", " ")
            .trim()
        return if (collapsed.startsWith("CREATE TABLE IF NOT EXISTS ")) {
            "CREATE TABLE " + collapsed.removePrefix("CREATE TABLE IF NOT EXISTS ")
        } else {
            collapsed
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
}
