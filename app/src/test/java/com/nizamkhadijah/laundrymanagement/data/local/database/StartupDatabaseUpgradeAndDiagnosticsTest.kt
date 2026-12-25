package com.nizamkhadijah.laundrymanagement.data.local.database

import android.content.Context
import android.database.sqlite.SQLiteException
import android.os.Build
import android.util.Log
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.repository.OnboardingRepository
import com.nizamkhadijah.laundrymanagement.data.repository.OnboardingRepositoryImpl
import com.nizamkhadijah.laundrymanagement.domain.model.CompleteOwnerSetupInput
import com.nizamkhadijah.laundrymanagement.domain.model.InitialSetupInput
import com.nizamkhadijah.laundrymanagement.domain.model.InitialSetupResult
import com.nizamkhadijah.laundrymanagement.domain.model.OwnerPinAuthResult
import com.nizamkhadijah.laundrymanagement.domain.model.StartupSetupStatus
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.OnboardingViewModel
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.StartupUiState
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 28, 30, 33, 36])
class StartupDatabaseUpgradeAndDiagnosticsTest {

    private lateinit var context: Context
    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        ShadowLog.clear()
        Dispatchers.setMain(testDispatcher)
        AppDatabase.resetInstanceForTesting()
        context = ApplicationProvider.getApplicationContext()
        deleteDefaultDb()
    }

    @After
    fun tearDown() {
        AppDatabase.resetInstanceForTesting()
        deleteDefaultDb()
        Dispatchers.resetMain()
    }

    @Test
    fun `fresh v14 startup succeeds and emits full ZamiraDatabaseStartup stage trace`() = runTest {
        val db = AppDatabase.getInstance(context)
        val repo = OnboardingRepositoryImpl(
            database = db,
            ioDispatcher = Dispatchers.IO,
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
        )
        val vm = OnboardingViewModel(onboardingRepository = repo)
        awaitCondition { vm.startupState.value is StartupUiState.NeedsFullSetup }

        val logs = startupLogs()
        assertTrue(logs.any { it.msg.contains("[STAGE=DATABASE_INITIALIZATION]") })
        assertTrue(logs.any { it.msg.contains("[STAGE=DATABASE_OPEN]") })
        assertTrue(logs.any { it.msg.contains("[STAGE=ROOM_SCHEMA_VALIDATION]") && it.msg.contains("status=passed") })
        assertTrue(logs.any { it.msg.contains("[STAGE=DATABASE_CALLBACK]") && it.msg.contains("action=success") })
        assertTrue(logs.any { it.msg.contains("[STAGE=STARTUP_QUERY]") && it.msg.contains("outcome=NeedsFullSetup") })
        assertTrue(logs.any { it.msg.contains("[STAGE=STARTUP_STATUS_RESULT]") && it.msg.contains("result=NeedsFullSetup") })
    }

    @Test
    fun `empty legacy databases v1 through v13 upgrade cleanly to v14 on update`() = runBlocking {
        for (fromVersion in 1..13) {
            ShadowLog.clear()
            AppDatabase.resetInstanceForTesting()
            createLegacyDatabaseAtVersion(
                version = fromVersion,
                withRoomMasterTable = true,
                withTriggers = (fromVersion >= 5)
            )

            val db = AppDatabase.getInstance(context)
            val repo = OnboardingRepositoryImpl(
                database = db,
                ioDispatcher = Dispatchers.IO,
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            )
            val status = repo.checkStartupStatus()
            assertEquals(
                "API=${Build.VERSION.SDK_INT} empty v$fromVersion->v14 should resolve NeedsFullSetup",
                StartupSetupStatus.NeedsFullSetup,
                status
            )

            val logs = startupLogs()
            assertTrue(logs.any { it.msg.contains("[STAGE=MIGRATION]") && it.msg.contains("action=success") })
            assertTrue(logs.any { it.msg.contains("[STAGE=DATABASE_OPEN]") && it.msg.contains("dbVersion=${AppDatabase.DATABASE_VERSION}") })
            assertTrue(logs.any { it.msg.contains("[STAGE=ROOM_SCHEMA_VALIDATION]") })
            assertTrue(logs.any { it.msg.contains("[STAGE=DATABASE_CALLBACK]") })

            AppDatabase.resetInstanceForTesting()
            deleteDefaultDb()
        }
    }

    @Test
    fun `populated legacy databases v1 through v13 upgrade cleanly to v14 preserving user data`() = runBlocking {
        val hasher = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000)
        val hash = hasher.hashPin("123456")

        for (fromVersion in 1..13) {
            ShadowLog.clear()
            AppDatabase.resetInstanceForTesting()
            createLegacyDatabaseAtVersion(
                version = fromVersion,
                withRoomMasterTable = true,
                withTriggers = (fromVersion >= 5)
            ) { db ->
                seedValidLegacyData(db = db, fromVersion = fromVersion, hash = hash)
            }

            val db = AppDatabase.getInstance(context)
            val repo = OnboardingRepositoryImpl(
                database = db,
                pinHasher = hasher,
                ioDispatcher = Dispatchers.IO,
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            )
            val status = repo.checkStartupStatus()
            if (fromVersion == 1) {
                assertTrue("API=${Build.VERSION.SDK_INT} v1->v14 expected NeedsOwnerSetup, got $status", status is StartupSetupStatus.NeedsOwnerSetup)
                assertEquals("Zamira Test", (status as StartupSetupStatus.NeedsOwnerSetup).existingBusiness.businessName)
            } else {
                assertTrue("API=${Build.VERSION.SDK_INT} v$fromVersion->v14 expected Completed, got $status", status is StartupSetupStatus.Completed)
                val completed = status as StartupSetupStatus.Completed
                assertEquals("Zamira Test", completed.business.businessName)
                assertEquals("Nizam", completed.owner.displayName)
            }

            val logs = startupLogs()
            assertTrue(logs.any { it.msg.contains("[STAGE=MIGRATION]") && it.msg.contains("toVersion=${AppDatabase.DATABASE_VERSION}") })
            assertTrue(logs.any { it.msg.contains("[STAGE=DATABASE_OPEN]") && it.msg.contains("dbVersion=${AppDatabase.DATABASE_VERSION}") })
            assertTrue(logs.any { it.msg.contains("[STAGE=DATABASE_CALLBACK]") && it.msg.contains("action=success") })

            AppDatabase.resetInstanceForTesting()
            deleteDefaultDb()
        }
    }

    @Test
    fun `non-terminal v9 order rejects migration via DEC-154 logs MIGRATION details and recovers cleanly on retry after completion`() = runTest {
        val hasher = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000)
        val hash = hasher.hashPin("123456")

        createLegacyDatabaseAtVersion(
            version = 9,
            withRoomMasterTable = true,
            withTriggers = true
        ) { db ->
            seedValidLegacyData(
                db = db,
                fromVersion = 9,
                hash = hash,
                legacyOrderStatus = "IN_PROGRESS"
            )
        }

        val db = AppDatabase.getInstance(context)
        val repo = OnboardingRepositoryImpl(
            database = db,
            pinHasher = hasher,
            ioDispatcher = Dispatchers.IO,
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
        )
        val vm = OnboardingViewModel(onboardingRepository = repo)
        awaitCondition { vm.startupState.value is StartupUiState.Error }

        val errorState = vm.startupState.value as StartupUiState.Error
        assertTrue(errorState.message.contains("Gagal membaca status setup awal dari database lokal"))
        assertTrue(errorState.message.contains("pesanan aktif"))

        val errorLogs = startupLogs()
        assertTrue(
            errorLogs.any {
                it.type == Log.ERROR &&
                    it.msg.contains("[STAGE=MIGRATION]") &&
                    it.msg.contains("migration=9->10") &&
                    it.msg.contains("exceptionClass=java.lang.IllegalStateException") &&
                    it.msg.contains("DEC-154:") &&
                    it.msg.contains("stackTrace:")
            }
        )
        assertTrue(
            errorLogs.any {
                it.msg.contains("[STAGE=STARTUP_STATUS_RESULT]") &&
                    it.msg.contains("result=DatabaseError") &&
                    it.msg.contains("failedStage=MIGRATION")
            }
        )

        // Ensure data was rolled back cleanly and not wiped, then mark legacy order terminal and retry
        AppDatabase.resetInstanceForTesting()
        val roHelper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(AppDatabase.DATABASE_NAME)
                .callback(object : SupportSQLiteOpenHelper.Callback(9) {
                    override fun onCreate(db: SupportSQLiteDatabase) = Unit
                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        try {
            roHelper.writableDatabase.use { rawDb ->
                assertEquals(9, rawDb.version)
                rawDb.execSQL("UPDATE `orders` SET `order_status` = 'HANDED_OVER', `actual_completed_at` = 2000, `handed_over_at` = 2001 WHERE `id` = 'ord-1'")
            }
        } finally {
            roHelper.close()
        }

        ShadowLog.clear()
        val recoveredDb = AppDatabase.getInstance(context)
        val recoveredRepo = OnboardingRepositoryImpl(
            database = recoveredDb,
            pinHasher = hasher,
            ioDispatcher = Dispatchers.IO,
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
        )
        val retryVm = OnboardingViewModel(onboardingRepository = recoveredRepo, autoLoad = false)
        retryVm.loadStartupStatus()
        awaitCondition { retryVm.startupState.value is StartupUiState.NeedsPinLogin }

        val readyLogin = retryVm.startupState.value as StartupUiState.NeedsPinLogin
        assertEquals("Zamira Test", readyLogin.business.businessName)
        assertEquals("Nizam", readyLogin.owner.displayName)
    }

    @Test
    fun `failure classification distinguishes ROOM_SCHEMA_VALIDATION and DATABASE_CALLBACK`() {
        DatabaseStartupDiagnostics.beginStartupAttempt()
        val schemaException = IllegalStateException(
            "Room cannot verify the data integrity. Looks like you've changed schema but forgot to update the version number."
        )
        assertEquals(
            DatabaseStartupDiagnostics.Stage.ROOM_SCHEMA_VALIDATION,
            DatabaseStartupDiagnostics.classifyOpenOrQueryFailure(schemaException)
        )

        DatabaseStartupDiagnostics.beginStartupAttempt()
        val callbackException = IllegalStateException(
            "Canonical constraint trigger verification failed (1 issue(s)): missing trigger `trg_users_validate_insert`"
        )
        assertEquals(
            DatabaseStartupDiagnostics.Stage.DATABASE_CALLBACK,
            DatabaseStartupDiagnostics.classifyOpenOrQueryFailure(callbackException)
        )
    }

    @Test
    fun `rapid double tap on Coba Lagi cancels stale loadStartupStatus and settles cleanly`() = runTest {
        val firstGate = CompletableDeferred<StartupSetupStatus>()
        val secondGate = CompletableDeferred<StartupSetupStatus>()
        val calls = AtomicInteger(0)

        val repo = object : OnboardingRepository {
            override suspend fun checkStartupStatus(): StartupSetupStatus {
                return when (calls.incrementAndGet()) {
                    1 -> firstGate.await()
                    else -> secondGate.await()
                }
            }

            override suspend fun submitInitialSetup(input: InitialSetupInput): InitialSetupResult =
                error("unused")

            override suspend fun completeOwnerSetupForExistingBusiness(input: CompleteOwnerSetupInput): InitialSetupResult =
                error("unused")

            override suspend fun verifyActiveOwnerPin(pin: String): OwnerPinAuthResult =
                error("unused")
        }

        val vm = OnboardingViewModel(onboardingRepository = repo, autoLoad = false)
        vm.loadStartupStatus()
        advanceUntilIdle()
        assertEquals(StartupUiState.Loading, vm.startupState.value)

        // Tap Coba Lagi rapidly before first attempt finishes
        vm.loadStartupStatus()
        advanceUntilIdle()

        // Resolve second attempt first, then stale first attempt (should remain cancelled)
        secondGate.complete(StartupSetupStatus.NeedsFullSetup)
        firstGate.complete(StartupSetupStatus.DatabaseError("stale failure"))
        advanceUntilIdle()

        assertTrue(vm.startupState.value is StartupUiState.NeedsFullSetup)
        assertEquals(2, calls.get())
    }

    @Test
    fun `diagnostic logs redact PINs hashes salts tokens customer PII and transaction VALUES`() = runBlocking {
        val secretPin = "739152"
        val secretPhone = "089911223344"
        val secretAddress = "JlRahasiaNo99"
        val secretOwnerName = "OwnerRahasia"
        val secretBusinessName = "LaundryRahasia"
        val secretHash = "a".repeat(64)

        val db = AppDatabase.getInstance(context)
        val hasher = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000)
        val repo = OnboardingRepositoryImpl(
            database = db,
            pinHasher = hasher,
            ioDispatcher = Dispatchers.IO,
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
        )

        repo.submitInitialSetup(
            InitialSetupInput(
                businessName = secretBusinessName,
                businessAddress = secretAddress,
                ownerName = secretOwnerName,
                ownerPhone = secretPhone,
                pin = secretPin,
                confirmPin = secretPin
            )
        )
        ShadowLog.clear()

        // Verify checkStartupStatus logs never leak PII
        val okStatus = repo.checkStartupStatus()
        assertTrue(okStatus is StartupSetupStatus.Completed)

        // Verify failure sanitization scrubs SQL VALUES(...), key=value PII/secrets, and standalone 64-char hex digests
        val leakyException = SQLiteException(
            "UNIQUE constraint failed while inserting VALUES('usr-1', '$secretOwnerName', '$secretPin', '$secretHash') " +
                "pin=$secretPin pin_hash=$secretHash pin_salt=salt123 owner_phone=$secretPhone business_name=$secretBusinessName token=tok999 rawDigest $secretHash"
        )
        DatabaseStartupDiagnostics.beginStartupAttempt()
        DatabaseStartupDiagnostics.logFailure(
            stage = DatabaseStartupDiagnostics.Stage.STARTUP_QUERY,
            throwable = leakyException,
            safeDbVersion = AppDatabase.DATABASE_VERSION
        )

        val allStartupMessages = startupLogs().joinToString("\n") { it.msg }
        assertTrue(allStartupMessages.contains("VALUES(<REDACTED>)"))
        assertTrue(allStartupMessages.contains("<HEX64_REDACTED>"))
        assertFalse(allStartupMessages.contains(secretPin))
        assertFalse(allStartupMessages.contains(secretPhone))
        assertFalse(allStartupMessages.contains(secretAddress))
        assertFalse(allStartupMessages.contains(secretOwnerName))
        assertFalse(allStartupMessages.contains(secretBusinessName))
        assertFalse(allStartupMessages.contains(secretHash))
        assertFalse(allStartupMessages.contains("salt123"))
        assertFalse(allStartupMessages.contains("tok999"))
    }

    private fun startupLogs(): List<ShadowLog.LogItem> {
        return ShadowLog.getLogsForTag(DatabaseStartupDiagnostics.TAG).orEmpty()
    }

    private fun kotlinx.coroutines.test.TestScope.awaitCondition(predicate: () -> Boolean) {
        repeat(1000) {
            advanceUntilIdle()
            if (predicate()) return
            Thread.sleep(15)
        }
        advanceUntilIdle()
        val lastLogs = startupLogs().takeLast(5).joinToString(" | ") { it.msg }
        assertTrue("Condition was not satisfied before timeout; recentLogs=[$lastLogs]", predicate())
    }

    private fun deleteDefaultDb() {
        val dbFile = context.getDatabasePath(AppDatabase.DATABASE_NAME)
        dbFile.delete()
        File("${dbFile.absolutePath}-wal").delete()
        File("${dbFile.absolutePath}-shm").delete()
        File("${dbFile.absolutePath}-journal").delete()
    }

    private fun readSchemaJson(version: Int): JSONObject {
        val dbFqn = AppDatabase::class.java.name
        val file = listOf(
            File("schemas/$dbFqn/$version.json"),
            File("app/schemas/$dbFqn/$version.json")
        ).firstOrNull { it.exists() } ?: error("Schema $version.json not found")
        return JSONObject(file.readText(Charsets.UTF_8)).getJSONObject("database")
    }

    private fun createLegacyDatabaseAtVersion(
        version: Int,
        withRoomMasterTable: Boolean = true,
        withTriggers: Boolean = false,
        seedBlock: (SupportSQLiteDatabase) -> Unit = {}
    ) {
        deleteDefaultDb()
        val node = readSchemaJson(version)
        val entities = node.getJSONArray("entities")
        val setupQueries = node.getJSONArray("setupQueries")

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(AppDatabase.DATABASE_NAME)
                .callback(object : SupportSQLiteOpenHelper.Callback(version) {
                    override fun onConfigure(db: SupportSQLiteDatabase) {
                        db.setForeignKeyConstraintsEnabled(true)
                        db.enableWriteAheadLogging()
                    }

                    override fun onCreate(db: SupportSQLiteDatabase) {
                        for (i in 0 until entities.length()) {
                            val e = entities.getJSONObject(i)
                            val tableName = e.getString("tableName")
                            db.execSQL(e.getString("createSql").replace("\${TABLE_NAME}", tableName))
                            val indices = e.optJSONArray("indices")
                            if (indices != null) {
                                for (j in 0 until indices.length()) {
                                    db.execSQL(
                                        indices.getJSONObject(j).getString("createSql")
                                            .replace("\${TABLE_NAME}", tableName)
                                    )
                                }
                            }
                        }
                        if (withRoomMasterTable) {
                            for (i in 0 until setupQueries.length()) {
                                db.execSQL(setupQueries.getString(i))
                            }
                        }
                        if (withTriggers) {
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
                seedBlock(db)
            }
        } finally {
            helper.close()
        }
    }

    private fun seedValidLegacyData(
        db: SupportSQLiteDatabase,
        fromVersion: Int,
        hash: com.nizamkhadijah.laundrymanagement.domain.security.HashedPin,
        legacyOrderStatus: String = "HANDED_OVER"
    ) {
        db.execSQL(
            """
            INSERT INTO businesses (
                id, central_business_id, business_name, owner_name, owner_phone,
                business_address, business_status, registration_status, identity_verified_at,
                business_timezone, created_at, updated_at
            ) VALUES ('biz-1', NULL, 'Zamira Test', 'Nizam', '08123', 'Jl Test', 'ACTIVE', 'LOCAL_ONLY', NULL, 'Asia/Jakarta', 1000, 1000)
            """.trimIndent()
        )
        if (fromVersion >= 2) {
            if (fromVersion >= 5) {
                db.execSQL(
                    """
                    INSERT INTO users (
                        id, business_id, display_name, phone, pin_hash, pin_salt,
                        role, status, created_at, last_login_at, must_change_pin
                    ) VALUES ('usr-1', 'biz-1', 'Nizam', '08123', '${hash.pinHash}', '${hash.pinSalt}', 'OWNER', 'ACTIVE', 1001, NULL, 0)
                    """.trimIndent()
                )
            } else {
                db.execSQL(
                    """
                    INSERT INTO users (
                        id, business_id, display_name, phone, pin_hash, pin_salt,
                        role, status, created_at, last_login_at
                    ) VALUES ('usr-1', 'biz-1', 'Nizam', '08123', '${hash.pinHash}', '${hash.pinSalt}', 'OWNER', 'ACTIVE', 1001, NULL)
                    """.trimIndent()
                )
            }
        }
        if (fromVersion >= 4) {
            db.execSQL(
                """
                INSERT INTO registered_devices (
                    id, business_id, device_name, device_type, app_installation_id,
                    central_device_id, is_primary, status, registered_at, last_seen_at
                ) VALUES ('dev-1', 'biz-1', 'POS', 'PHONE', 'inst-1', NULL, 1, 'ACTIVE', 1002, 1002)
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO user_sessions (
                    id, business_id, user_id, device_id, started_at, last_activity_at, locked_at, ended_at, status
                ) VALUES ('sess-1', 'biz-1', 'usr-1', 'dev-1', 1003, 1003, NULL, NULL, 'ACTIVE')
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO business_security_settings (
                    business_id, idle_timeout, background_timeout, updated_at
                ) VALUES ('biz-1', 'FIVE_MINUTES', 'FIVE_MINUTES', 1004)
                """.trimIndent()
            )
        }
        if (fromVersion >= 7) {
            db.execSQL(
                """
                INSERT INTO customers (
                    id, business_id, customer_number, name, normalized_name,
                    phone, normalized_phone, address, notes, status, credit_limit_amount, created_at, updated_at
                ) VALUES ('cust-1', 'biz-1', 'PEL-001', 'Budi', 'budi', '0812', '0812', 'Jl Mawar', NULL, 'ACTIVE', 0, 1005, 1005)
                """.trimIndent()
            )
            val completedAt = if (legacyOrderStatus == "HANDED_OVER") "1006" else "NULL"
            val handedOverAt = if (legacyOrderStatus == "HANDED_OVER") "1007" else "NULL"
            db.execSQL(
                """
                INSERT INTO orders (
                    id, business_id, customer_id, order_number, idempotency_key, payload_hash,
                    order_status, payment_status, subtotal, discount_total, additional_fee_total, grand_total,
                    estimated_completion_at, actual_completed_at, handed_over_at, notes, created_by_user_id, created_at, updated_at
                ) VALUES (
                    'ord-1', 'biz-1', 'cust-1', 'ORD-001', 'idem-1', '${"a".repeat(64)}',
                    '$legacyOrderStatus', 'PAID', 10000, 0, 0, 10000,
                    NULL, $completedAt, $handedOverAt, NULL, 'usr-1', 1005, 1007
                )
                """.trimIndent()
            )
        }
    }
}
