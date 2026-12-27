package com.nizamkhadijah.laundrymanagement.registration

import android.content.Context
import android.database.sqlite.SQLiteException
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.database.TenantRegistrationDatabaseContract
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.RegisteredDeviceEntity
import com.nizamkhadijah.laundrymanagement.data.repository.TenantRegistrationRepositoryImpl
import com.nizamkhadijah.laundrymanagement.domain.model.RegistrationStatus
import com.nizamkhadijah.laundrymanagement.domain.registration.DeviceIdentityDerivationResult
import com.nizamkhadijah.laundrymanagement.domain.registration.DeviceIdentityDeriver
import com.nizamkhadijah.laundrymanagement.domain.registration.TenantQrProtocolResult
import com.nizamkhadijah.laundrymanagement.domain.registration.TenantQrRequestCodec
import com.nizamkhadijah.laundrymanagement.domain.registration.TenantQrRequestContract
import com.nizamkhadijah.laundrymanagement.domain.registration.TenantRegistrationRequestResult
import com.nizamkhadijah.laundrymanagement.domain.registration.TenantRegistrationRequestStatus
import com.nizamkhadijah.laundrymanagement.domain.security.InstallationIdentityStore
import java.io.File
import java.io.IOException
import java.security.NoSuchAlgorithmException
import java.util.UUID
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TenantRegistrationRepositoryAndMigrationTest {

    private lateinit var context: Context
    private val createdDbNames = mutableListOf<String>()
    private val openDatabases = mutableListOf<AppDatabase>()

    private val installationUuid = "11111111-2222-4333-8444-555555555555"
    private val otherInstallationUuid = "99999999-8888-4777-8666-555555555555"
    private val baseNow = 1_767_225_600_000L

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        openDatabases.forEach { runCatching { it.close() } }
        openDatabases.clear()
        createdDbNames.forEach { deleteDbFiles(it) }
        createdDbNames.clear()
    }

    private fun isolatedDbName(prefix: String): String {
        val name = "${prefix}_${UUID.randomUUID().toString().replace("-", "")}.db"
        createdDbNames.add(name)
        return name
    }

    private fun openFreshDb(name: String = isolatedDbName("m703_repo")): AppDatabase {
        val db = Room.databaseBuilder(context, AppDatabase::class.java, name)
            .addMigrations(*AppDatabase.ALL_MIGRATIONS)
            .addCallback(AppDatabase.constraintCallback)
            .allowMainThreadQueries()
            .build()
        openDatabases.add(db)
        return db
    }

    private fun seedBusinessAndDevice(
        db: AppDatabase,
        businessId: String = "biz-m703-001",
        centralBusinessId: String? = "central-xyz-123",
        registrationStatus: String = RegistrationStatus.LOCAL_ONLY.name,
        identityVerifiedAt: Long? = null,
        deviceInstallationId: String = installationUuid,
        deviceId: String = "dev-row-primary"
    ) {
        val sqlDb = db.openHelper.writableDatabase
        sqlDb.execSQL(
            """
            INSERT INTO businesses (
                id, central_business_id, business_name, owner_name, owner_phone,
                business_address, business_status, registration_status, identity_verified_at,
                business_timezone, created_at, updated_at
            ) VALUES (?, ?, ?, ?, ?, ?, 'ACTIVE', ?, ?, 'Asia/Jakarta', ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(
                businessId,
                centralBusinessId,
                "Zamira Laundry",
                "Ibu Zamira",
                "081234567890",
                "Jl. Mawar No. 1",
                registrationStatus,
                identityVerifiedAt,
                baseNow,
                baseNow
            )
        )
        sqlDb.execSQL(
            """
            INSERT INTO registered_devices (
                id, business_id, device_name, device_type, app_installation_id,
                central_device_id, is_primary, status, registered_at, last_seen_at
            ) VALUES (?, ?, 'HP Kasir', 'PHONE', ?, NULL, 1, 'ACTIVE', ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(deviceId, businessId, deviceInstallationId, baseNow, baseNow)
        )
    }

    private fun fakeIdentityStore(value: String = installationUuid): InstallationIdentityStore =
        object : InstallationIdentityStore {
            override suspend fun getOrCreateInstallationId(): String = value
        }

    @Test
    fun `test 8 - active request is reused idempotently and never verifies business or mutates centralBusinessId`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val db = openFreshDb()
        seedBusinessAndDevice(db, centralBusinessId = "central-stable-99")

        var currentNow = baseNow + 1_000L
        var uuidSeq = 0
        val uuids = listOf(
            "10000000-0000-4000-8000-000000000001",
            "10000000-0000-4000-8000-000000000002"
        )
        val repo = TenantRegistrationRepositoryImpl(
            database = db,
            installationIdentityStore = fakeIdentityStore(),
            databaseOperationCoordinator = DatabaseOperationCoordinator(),
            ioDispatcher = dispatcher,
            utcTimeProvider = { currentNow },
            uuidGenerator = { uuids[uuidSeq++] }
        )

        val first = repo.createOrReuseRequest()
        assertTrue(first is TenantRegistrationRequestResult.Success)
        val firstSuccess = first as TenantRegistrationRequestResult.Success
        assertEquals(false, firstSuccess.reusedExisting)
        assertEquals(RegistrationStatus.PENDING, firstSuccess.data.registrationStatus)
        assertEquals("biz-m703-001", firstSuccess.data.business.id)
        assertEquals("central-stable-99", firstSuccess.data.business.centralBusinessId)
        assertNull(firstSuccess.data.business.identityVerifiedAt)
        assertEquals(0L, firstSuccess.data.latestRequest?.currentSequence)

        // Decode produced wire payload and check protocol binding
        val wire = firstSuccess.data.activeWirePayload!!
        val decoded = TenantQrRequestCodec.decodeWire(
            wire = wire,
            nowEpochMillis = currentNow + 1_000L,
            expectedTenantId = "biz-m703-001",
            expectedDeviceId = firstSuccess.data.deviceId
        )
        assertTrue(decoded is TenantQrProtocolResult.Success)

        // Second call within TTL must reuse exact same row
        currentNow += 60_000L
        val second = repo.createOrReuseRequest()
        assertTrue(second is TenantRegistrationRequestResult.Success)
        val secondSuccess = second as TenantRegistrationRequestResult.Success
        assertEquals(true, secondSuccess.reusedExisting)
        assertEquals(firstSuccess.data.latestRequest?.requestId, secondSuccess.data.latestRequest?.requestId)
        assertEquals(firstSuccess.data.latestRequest?.challengeId, secondSuccess.data.latestRequest?.challengeId)
        assertEquals(wire, secondSuccess.data.activeWirePayload)
        assertEquals(1, db.tenantRegistrationRequestDao().getAllForBusinessSync("biz-m703-001").size)
    }

    @Test
    fun `test 9 - expired request generates new request and preserves old EXPIRED row in history`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val db = openFreshDb()
        seedBusinessAndDevice(db)

        var currentNow = baseNow + 1_000L
        val uuids = ArrayDeque(
            listOf(
                "20000000-0000-4000-8000-000000000001",
                "20000000-0000-4000-8000-000000000002"
            )
        )
        val repo = TenantRegistrationRepositoryImpl(
            database = db,
            installationIdentityStore = fakeIdentityStore(),
            databaseOperationCoordinator = DatabaseOperationCoordinator(),
            ioDispatcher = dispatcher,
            utcTimeProvider = { currentNow },
            uuidGenerator = { uuids.removeFirst() }
        )

        val first = (repo.createOrReuseRequest() as TenantRegistrationRequestResult.Success).data
        val firstRequestId = first.latestRequest!!.requestId

        // Advance past 10-minute TTL
        currentNow += TenantQrRequestContract.MAX_TTL_MILLIS + 1_000L

        // loadCurrentState reports EXPIRED without creating a new request automatically
        val loadedExpired = (repo.loadCurrentState() as TenantRegistrationRequestResult.Success).data
        assertEquals(TenantRegistrationRequestStatus.EXPIRED, loadedExpired.latestRequest?.status)
        assertNull(loadedExpired.activeWirePayload)
        assertEquals(1, db.tenantRegistrationRequestDao().getAllForBusinessSync("biz-m703-001").size)

        // Explicit regenerate marks old row EXPIRED and inserts new ACTIVE row
        val regenerated = repo.regenerateExpiredRequest() as TenantRegistrationRequestResult.Success
        assertEquals(false, regenerated.reusedExisting)
        val secondRequestId = regenerated.data.latestRequest!!.requestId
        assertNotEquals(firstRequestId, secondRequestId)
        assertEquals(TenantRegistrationRequestStatus.ACTIVE, regenerated.data.latestRequest?.status)

        val allRows = db.tenantRegistrationRequestDao().getAllForBusinessSync("biz-m703-001")
        assertEquals(2, allRows.size)
        val oldRow = allRows.first { it.requestId == firstRequestId }
        val newRow = allRows.first { it.requestId == secondRequestId }
        assertEquals(TenantRegistrationRequestStatus.EXPIRED.name, oldRow.status)
        assertEquals(TenantRegistrationRequestStatus.ACTIVE.name, newRow.status)
    }

    @Test
    fun `test 10 - CANCELLED and CONSUMED requests are no longer active and new request can be created`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val db = openFreshDb()
        seedBusinessAndDevice(db)

        var currentNow = baseNow + 1_000L
        val uuids = ArrayDeque(
            listOf(
                "30000000-0000-4000-8000-000000000001",
                "30000000-0000-4000-8000-000000000002",
                "30000000-0000-4000-8000-000000000003"
            )
        )
        val repo = TenantRegistrationRepositoryImpl(
            database = db,
            installationIdentityStore = fakeIdentityStore(),
            databaseOperationCoordinator = DatabaseOperationCoordinator(),
            ioDispatcher = dispatcher,
            utcTimeProvider = { currentNow },
            uuidGenerator = { uuids.removeFirst() }
        )

        val r1 = (repo.createOrReuseRequest() as TenantRegistrationRequestResult.Success).data.latestRequest!!
        db.tenantRegistrationRequestDao().updateStatusSync(
            requestId = r1.requestId,
            newStatus = TenantRegistrationRequestStatus.CANCELLED.name,
            updatedAt = currentNow + 500L
        )

        currentNow += 1_000L
        val r2 = (repo.createOrReuseRequest() as TenantRegistrationRequestResult.Success).data.latestRequest!!
        assertNotEquals(r1.requestId, r2.requestId)
        db.tenantRegistrationRequestDao().updateStatusSync(
            requestId = r2.requestId,
            newStatus = TenantRegistrationRequestStatus.CONSUMED.name,
            updatedAt = currentNow + 500L
        )

        currentNow += 1_000L
        val r3 = (repo.createOrReuseRequest() as TenantRegistrationRequestResult.Success).data.latestRequest!!
        assertNotEquals(r2.requestId, r3.requestId)
        assertEquals(TenantRegistrationRequestStatus.ACTIVE, r3.status)

        val all = db.tenantRegistrationRequestDao().getAllForBusinessSync("biz-m703-001")
            .associateBy { it.requestId }
        assertEquals(3, all.size)
        assertEquals("CANCELLED", all.getValue(r1.requestId).status)
        assertEquals("CONSUMED", all.getValue(r2.requestId).status)
        assertEquals("ACTIVE", all.getValue(r3.requestId).status)
    }

    @Test
    fun `test 11 - atomicity rolls back business registration_status when request insert fails`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val db = openFreshDb()
        seedBusinessAndDevice(db, registrationStatus = RegistrationStatus.LOCAL_ONLY.name)

        // Pre-insert an existing terminal row with the colliding request_id
        val collidingId = "40000000-0000-4000-8000-000000000001"
        val derived = DeviceIdentityDeriver.deriveFromInstallationId(installationUuid)
            as DeviceIdentityDerivationResult.Success
        db.openHelper.writableDatabase.execSQL(
            """
            INSERT INTO tenant_registration_requests (
                request_id, business_id, tenant_id, device_id, device_fingerprint,
                challenge_id, issued_at, expires_at, request_type, current_sequence,
                status, created_at, updated_at
            ) VALUES (?, 'biz-m703-001', 'biz-m703-001', ?, ?, ?, ?, ?, 'REGISTER_TENANT', 0, 'CANCELLED', ?, ?)
            """.trimIndent(),
            arrayOf<Any>(
                collidingId,
                derived.deviceId,
                derived.deviceFingerprint,
                DeviceIdentityDeriver.generateChallengeId(),
                baseNow,
                baseNow + 600_000L,
                baseNow,
                baseNow
            )
        )

        val repo = TenantRegistrationRepositoryImpl(
            database = db,
            installationIdentityStore = fakeIdentityStore(),
            databaseOperationCoordinator = DatabaseOperationCoordinator(),
            ioDispatcher = dispatcher,
            utcTimeProvider = { baseNow + 2_000L },
            uuidGenerator = { collidingId }
        )

        val result = repo.createOrReuseRequest()
        assertTrue("Expected DatabaseError on colliding PK, got $result", result is TenantRegistrationRequestResult.DatabaseError)
        val bizAfter = db.businessDao().getBusinessByIdSync("biz-m703-001")!!
        assertEquals(RegistrationStatus.LOCAL_ONLY.name, bizAfter.registrationStatus)
    }

    @Test
    fun `handles cross-device restore conflict, AlreadyVerified, BusinessNotFound, DataStore error, invalid UUID, and missing SHA-256`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)

        // 1. Cross-device restore conflict: DB has source device's installationId, DataStore has target's
        val conflictDb = openFreshDb(isolatedDbName("m703_conflict"))
        seedBusinessAndDevice(
            db = conflictDb,
            deviceId = "dev-source-old",
            deviceInstallationId = otherInstallationUuid
        )
        val conflictRepo = TenantRegistrationRepositoryImpl(
            database = conflictDb,
            installationIdentityStore = fakeIdentityStore(installationUuid),
            databaseOperationCoordinator = DatabaseOperationCoordinator(),
            ioDispatcher = dispatcher,
            utcTimeProvider = { baseNow + 1_000L }
        )
        val conflictResult = conflictRepo.createOrReuseRequest()
        assertTrue(conflictResult is TenantRegistrationRequestResult.DeviceConflict)
        assertEquals("dev-source-old", (conflictResult as TenantRegistrationRequestResult.DeviceConflict).existingPrimaryDeviceId)
        // Old device row MUST stay untouched
        assertEquals(
            otherInstallationUuid,
            conflictDb.registeredDeviceDao().getDeviceByIdSync("dev-source-old")?.appInstallationId
        )
        assertEquals(
            RegistrationStatus.LOCAL_ONLY.name,
            conflictDb.businessDao().getBusinessByIdSync("biz-m703-001")?.registrationStatus
        )

        // 2. AlreadyVerified
        val verifiedDb = openFreshDb(isolatedDbName("m703_verified"))
        seedBusinessAndDevice(
            db = verifiedDb,
            registrationStatus = RegistrationStatus.VERIFIED.name,
            identityVerifiedAt = baseNow
        )
        val verifiedRepo = TenantRegistrationRepositoryImpl(
            database = verifiedDb,
            installationIdentityStore = fakeIdentityStore(),
            databaseOperationCoordinator = DatabaseOperationCoordinator(),
            ioDispatcher = dispatcher,
            utcTimeProvider = { baseNow + 1_000L }
        )
        assertTrue(verifiedRepo.createOrReuseRequest() is TenantRegistrationRequestResult.AlreadyVerified)

        // 3. BusinessNotFound
        val emptyDb = openFreshDb(isolatedDbName("m703_empty"))
        val emptyRepo = TenantRegistrationRepositoryImpl(
            database = emptyDb,
            installationIdentityStore = fakeIdentityStore(),
            databaseOperationCoordinator = DatabaseOperationCoordinator(),
            ioDispatcher = dispatcher,
            utcTimeProvider = { baseNow + 1_000L }
        )
        assertTrue(emptyRepo.createOrReuseRequest() is TenantRegistrationRequestResult.BusinessNotFound)

        // 4. DataStore failure
        val failingStoreRepo = TenantRegistrationRepositoryImpl(
            database = emptyDb,
            installationIdentityStore = object : InstallationIdentityStore {
                override suspend fun getOrCreateInstallationId(): String = throw IOException("DataStore unreadable")
            },
            databaseOperationCoordinator = DatabaseOperationCoordinator(),
            ioDispatcher = dispatcher
        )
        assertTrue(failingStoreRepo.createOrReuseRequest() is TenantRegistrationRequestResult.IdentityStoreError)

        // 5. Invalid UUID
        val badUuidRepo = TenantRegistrationRepositoryImpl(
            database = emptyDb,
            installationIdentityStore = fakeIdentityStore("   "),
            databaseOperationCoordinator = DatabaseOperationCoordinator(),
            ioDispatcher = dispatcher
        )
        assertTrue(badUuidRepo.createOrReuseRequest() is TenantRegistrationRequestResult.InvalidInstallationId)

        // 6. CryptoUnavailable
        val noShaRepo = TenantRegistrationRepositoryImpl(
            database = emptyDb,
            installationIdentityStore = fakeIdentityStore(),
            databaseOperationCoordinator = DatabaseOperationCoordinator(),
            ioDispatcher = dispatcher,
            digestProvider = { throw NoSuchAlgorithmException("no sha-256") }
        )
        assertTrue(noShaRepo.createOrReuseRequest() is TenantRegistrationRequestResult.CryptoUnavailable)
    }

    @Test
    fun `test 12 and 13 - migration v17 to v18 preserves existing business and device data, matches fresh v18, and enforces constraints`() {
        val migratedName = isolatedDbName("mig_17_18")
        val freshName = isolatedDbName("fresh_18")
        val now = baseNow

        createV17DatabaseFromExportedSchema(migratedName) { sqlDb ->
            sqlDb.execSQL(
                """
                INSERT INTO businesses (
                    id, central_business_id, business_name, owner_name, owner_phone,
                    business_address, business_status, registration_status, identity_verified_at,
                    business_timezone, created_at, updated_at
                ) VALUES ('biz-v17', 'central-v17', 'Zamira V17', 'Ibu Zamira', '081234567890', 'Jl. Melati', 'ACTIVE', 'LOCAL_ONLY', NULL, 'Asia/Jakarta', $now, $now)
                """.trimIndent()
            )
            sqlDb.execSQL(
                """
                INSERT INTO registered_devices (
                    id, business_id, device_name, device_type, app_installation_id,
                    central_device_id, is_primary, status, registered_at, last_seen_at
                ) VALUES ('dev-v17', 'biz-v17', 'Kasir Utama', 'PHONE', '$installationUuid', NULL, 1, 'ACTIVE', $now, $now)
                """.trimIndent()
            )
        }

        val migratedRoom = openFreshDb(migratedName)
        val freshRoom = openFreshDb(freshName)
        val migDb = migratedRoom.openHelper.writableDatabase
        val freshDb = freshRoom.openHelper.writableDatabase

        assertEquals(18, AppDatabase.DATABASE_VERSION)
        assertEquals(18, migDb.version)
        assertEquals(18, freshDb.version)

        // Existing business & device preserved unchanged
        migDb.query("SELECT id, central_business_id, business_name, registration_status FROM businesses WHERE id = 'biz-v17'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("biz-v17", c.getString(0))
            assertEquals("central-v17", c.getString(1))
            assertEquals("Zamira V17", c.getString(2))
            assertEquals("LOCAL_ONLY", c.getString(3))
        }
        migDb.query("SELECT id, app_installation_id, is_primary, status FROM registered_devices WHERE id = 'dev-v17'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("dev-v17", c.getString(0))
            assertEquals(installationUuid, c.getString(1))
            assertEquals(1, c.getInt(2))
            assertEquals("ACTIVE", c.getString(3))
        }

        // Schema parity on new table
        val table = TenantRegistrationDatabaseContract.TABLE_NAME
        assertEquals(readColumns(freshDb, table), readColumns(migDb, table))
        assertEquals(readIndexes(freshDb, table), readIndexes(migDb, table))
        assertEquals(readTriggerNames(freshDb, table), readTriggerNames(migDb, table))

        migDb.query("PRAGMA integrity_check").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("ok", c.getString(0))
        }
        migDb.query("PRAGMA foreign_key_check").use { c ->
            assertEquals(0, c.count)
        }

        // Enforce partial unique active index + immutable trigger + terminal lock + no delete
        val fp = "a".repeat(64)
        val ch1 = DeviceIdentityDeriver.generateChallengeId()
        val ch2 = DeviceIdentityDeriver.generateChallengeId()
        migDb.execSQL(
            """
            INSERT INTO $table (
                request_id, business_id, tenant_id, device_id, device_fingerprint,
                challenge_id, issued_at, expires_at, request_type, current_sequence,
                status, created_at, updated_at
            ) VALUES ('req-1', 'biz-v17', 'biz-v17', 'dev-aaaaaaaaaaaaaaaa', '$fp', '$ch1', $now, ${now + 600_000L}, 'REGISTER_TENANT', 0, 'ACTIVE', $now, $now)
            """.trimIndent()
        )
        assertSqlFails("Duplicate ACTIVE request for same (tenant_id, device_id) must fail") {
            migDb.execSQL(
                """
                INSERT INTO $table (
                    request_id, business_id, tenant_id, device_id, device_fingerprint,
                    challenge_id, issued_at, expires_at, request_type, current_sequence,
                    status, created_at, updated_at
                ) VALUES ('req-2', 'biz-v17', 'biz-v17', 'dev-aaaaaaaaaaaaaaaa', '$fp', '$ch2', $now, ${now + 600_000L}, 'REGISTER_TENANT', 0, 'ACTIVE', $now, $now)
                """.trimIndent()
            )
        }
        assertSqlFails("Core request field mutation must fail") {
            migDb.execSQL("UPDATE $table SET challenge_id = '$ch2', updated_at = ${now + 1} WHERE request_id = 'req-1'")
        }
        assertSqlFails("History delete must fail") {
            migDb.execSQL("DELETE FROM $table WHERE request_id = 'req-1'")
        }
        migDb.execSQL("UPDATE $table SET status = 'EXPIRED', updated_at = ${now + 2} WHERE request_id = 'req-1'")
        assertSqlFails("Terminal status transition back to ACTIVE must fail") {
            migDb.execSQL("UPDATE $table SET status = 'ACTIVE', updated_at = ${now + 3} WHERE request_id = 'req-1'")
        }
    }

    private fun createV17DatabaseFromExportedSchema(
        dbName: String,
        seed: (SupportSQLiteDatabase) -> Unit
    ) {
        val schemaFile = File(
            "schemas/com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase/17.json"
        ).takeIf { it.exists() }
            ?: File(
                "app/schemas/com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase/17.json"
            )
        assertTrue("Expected exported schema 17.json at ${schemaFile.absolutePath}", schemaFile.exists())

        val root = JSONObject(schemaFile.readText(Charsets.UTF_8))
        val databaseJson = root.getJSONObject("database")
        val entities = databaseJson.getJSONArray("entities")

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(17) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        for (i in 0 until entities.length()) {
                            val entity = entities.getJSONObject(i)
                            val tableName = entity.getString("tableName")
                            val createSql = entity.getString("createSql")
                                .replace("\${TABLE_NAME}", tableName)
                            db.execSQL(createSql)
                            val indices = entity.optJSONArray("indices")
                            if (indices != null) {
                                for (j in 0 until indices.length()) {
                                    val idx = indices.getJSONObject(j)
                                    val idxSql = idx.getString("createSql")
                                        .replace("\${TABLE_NAME}", tableName)
                                    db.execSQL(idxSql)
                                }
                            }
                        }
                        val setupQueries = databaseJson.optJSONArray("setupQueries")
                        if (setupQueries != null) {
                            for (i in 0 until setupQueries.length()) {
                                db.execSQL(setupQueries.getString(i))
                            }
                        }
                        seed(db)
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        helper.writableDatabase.close()
        helper.close()
    }

    private fun readColumns(db: SupportSQLiteDatabase, table: String): List<String> {
        val result = mutableListOf<String>()
        db.query("PRAGMA table_info(`$table`)").use { c ->
            while (c.moveToNext()) {
                result.add("${c.getString(1)}:${c.getString(2)}:${c.getInt(3)}:${c.getInt(5)}")
            }
        }
        return result
    }

    private fun readIndexes(db: SupportSQLiteDatabase, table: String): Set<String> {
        val result = mutableSetOf<String>()
        db.query("SELECT name, sql FROM sqlite_master WHERE type='index' AND tbl_name=? AND sql IS NOT NULL", arrayOf(table)).use { c ->
            while (c.moveToNext()) {
                result.add("${c.getString(0)}|${c.getString(1).replace(Regex("\\s+"), " ").trim()}")
            }
        }
        return result
    }

    private fun readTriggerNames(db: SupportSQLiteDatabase, table: String): Set<String> {
        val result = mutableSetOf<String>()
        db.query("SELECT name FROM sqlite_master WHERE type='trigger' AND tbl_name=?", arrayOf(table)).use { c ->
            while (c.moveToNext()) {
                result.add(c.getString(0))
            }
        }
        return result
    }

    private fun assertSqlFails(message: String, block: () -> Unit) {
        try {
            block()
            fail(message)
        } catch (_: SQLiteException) {
            // Expected
        }
    }

    private fun deleteDbFiles(name: String) {
        val dbFile = context.getDatabasePath(name)
        dbFile.delete()
        File("${dbFile.path}-wal").delete()
        File("${dbFile.path}-shm").delete()
    }
}
