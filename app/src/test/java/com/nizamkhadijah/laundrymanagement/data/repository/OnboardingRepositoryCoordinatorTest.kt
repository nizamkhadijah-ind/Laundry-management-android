package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.ZamiraWashApplication
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMaintenanceInProgressException
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMaintenancePhase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CompleteOwnerSetupInput
import com.nizamkhadijah.laundrymanagement.domain.model.DEFAULT_BUSINESS_TIMEZONE
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceRegistrationResult
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceType
import com.nizamkhadijah.laundrymanagement.domain.model.InitialSetupInput
import com.nizamkhadijah.laundrymanagement.domain.model.InitialSetupResult
import com.nizamkhadijah.laundrymanagement.domain.model.OwnerPinAuthResult
import com.nizamkhadijah.laundrymanagement.domain.model.RegistrationStatus
import com.nizamkhadijah.laundrymanagement.domain.model.StartupSetupStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.security.InstallationIdentityStore
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import java.io.File
import java.lang.reflect.InvocationTargetException
import java.util.Collections
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OnboardingRepositoryCoordinatorTest {

    private lateinit var context: Context
    private lateinit var fastHasher: PinHasher

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        fastHasher = PinHasher.createForTesting(
            defaultIterations = 10_000,
            minAllowedIterations = 10_000
        )
    }

    @Test
    fun `M6_01B_23_constructor_requires_explicit_databaseOperationCoordinator_without_default`() {
        val nonSyntheticConstructors = OnboardingRepositoryImpl::class.java.declaredConstructors
            .filterNot { it.isSynthetic }
        assertTrue("Expected at least 2 non-synthetic constructors", nonSyntheticConstructors.size >= 2)
        assertTrue(
            "All constructors must require DatabaseOperationCoordinator",
            nonSyntheticConstructors.all { it.parameterTypes.contains(DatabaseOperationCoordinator::class.java) }
        )

        val syntheticBridges = OnboardingRepositoryImpl::class.java.declaredConstructors
            .filter { it.isSynthetic }
        assertTrue("Expected synthetic \$default constructor bridges", syntheticBridges.isNotEmpty())

        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            for (bridge in syntheticBridges) {
                val params = bridge.parameterTypes
                val coordIndex = params.indexOf(DatabaseOperationCoordinator::class.java)
                assertTrue("Synthetic bridge must include DatabaseOperationCoordinator", coordIndex >= 0)
                val args = arrayOfNulls<Any>(params.size)
                args[0] = db
                // If internal constructor (has BusinessDao + UserDao)
                val isInternal = params.size >= 9 && params[1].simpleName == "BusinessDao"
                if (isInternal) {
                    args[1] = db.businessDao()
                    args[2] = db.userDao()
                }
                val startDefaultIndex = if (isInternal) 3 else 1
                var mask = 0
                for (i in startDefaultIndex until coordIndex) {
                    mask = mask or (1 shl i)
                }
                args[params.size - 2] = mask
                try {
                    bridge.newInstance(*args)
                    fail("Expected NullPointerException when databaseOperationCoordinator is omitted on $bridge")
                } catch (e: InvocationTargetException) {
                    assertTrue(
                        "Expected NullPointerException for omitted coordinator, got ${e.targetException}",
                        e.targetException is NullPointerException
                    )
                }
            }
        } finally {
            db.close()
        }
    }

    @Test
    fun `M6_01B_23_appContainer_injects_singleton_coordinator`() = runBlocking {
        withTimeout(15_000L) {
            val app = context as ZamiraWashApplication
            val container = app.appContainer
            val maintEntered = CompletableDeferred<Unit>()
            val releaseMaint = CompletableDeferred<Unit>()
            val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
                container.databaseOperationCoordinator.withMaintenance(timeoutMillis = 5_000L) {
                    maintEntered.complete(Unit)
                    releaseMaint.await()
                }
            }
            maintEntered.await()

            val repo = container.onboardingRepository
            assertThrowsMaintenanceInProgress { repo.checkStartupStatus() }
            assertThrowsMaintenanceInProgress {
                repo.submitInitialSetup(
                    InitialSetupInput("Zamira Singleton", ownerName = "Owner", pin = "123456", confirmPin = "123456")
                )
            }
            assertThrowsMaintenanceInProgress {
                repo.completeOwnerSetupForExistingBusiness(CompleteOwnerSetupInput("123456", "123456"))
            }
            assertThrowsMaintenanceInProgress { repo.verifyActiveOwnerPin("123456") }

            releaseMaint.complete(Unit)
            maintJob.join()
            assertEquals(DatabaseMaintenancePhase.IDLE, container.databaseOperationCoordinator.maintenanceState.value.phase)
            assertEquals(0, container.databaseOperationCoordinator.activeOperationCount)
        }
    }

    @Test
    fun `M6_01B_23_all_public_methods_run_sql_under_db_lease_and_reject_in_maintenance_active_and_draining`() = runBlocking {
        withTimeout(20_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val captureSql = AtomicBoolean(false)
            val observedLeaseCounts = Collections.synchronizedList(mutableListOf<Pair<String, Int>>())

            val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
                .allowMainThreadQueries()
                .setQueryExecutor { it.run() }
                .setTransactionExecutor { it.run() }
                .setQueryCallback(
                    { sqlQuery, _ ->
                        if (captureSql.get() && isOnboardingRepoSql(sqlQuery)) {
                            observedLeaseCounts.add(sqlQuery to coordinator.activeOperationCount)
                        }
                    },
                    Executor { it.run() }
                )
                .addCallback(AppDatabase.constraintCallback)
                .build()

            try {
                val clock = AtomicLong(1_767_225_600_000L)
                val repo = OnboardingRepositoryImpl(
                    database = db,
                    pinHasher = fastHasher,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { clock.addAndGet(1_000L) },
                    databaseOperationCoordinator = coordinator
                )

                fun assertAllSqlUnderLease(label: String) {
                    assertTrue("Expected SQL queries during $label", observedLeaseCounts.isNotEmpty())
                    assertTrue(
                        "All SQL in $label must run with activeOperationCount == 1, got $observedLeaseCounts",
                        observedLeaseCounts.all { it.second == 1 }
                    )
                    assertEquals("DB lease leaked after $label", 0, coordinator.activeOperationCount)
                    observedLeaseCounts.clear()
                }

                captureSql.set(true)

                // 1. checkStartupStatus (NeedsFullSetup)
                assertEquals(StartupSetupStatus.NeedsFullSetup, repo.checkStartupStatus())
                assertAllSqlUnderLease("checkStartupStatus(NeedsFullSetup)")

                // 2. submitInitialSetup
                val setupRes = repo.submitInitialSetup(
                    InitialSetupInput(
                        businessName = "Zamira Coord",
                        businessAddress = "Jl. Mawar No. 1",
                        businessTimezone = DEFAULT_BUSINESS_TIMEZONE,
                        ownerName = "Pemilik Satu",
                        ownerPhone = "081234567890",
                        pin = "246810",
                        confirmPin = "246810"
                    )
                )
                assertTrue("Expected Success, got $setupRes", setupRes is InitialSetupResult.Success)
                assertAllSqlUnderLease("submitInitialSetup")

                // 3. checkStartupStatus (Completed)
                assertTrue(repo.checkStartupStatus() is StartupSetupStatus.Completed)
                assertAllSqlUnderLease("checkStartupStatus(Completed)")

                // 4. verifyActiveOwnerPin
                assertTrue(repo.verifyActiveOwnerPin("246810") is OwnerPinAuthResult.Verified)
                assertAllSqlUnderLease("verifyActiveOwnerPin(Match)")
                assertTrue(repo.verifyActiveOwnerPin("000000") is OwnerPinAuthResult.InvalidCredentials)
                assertAllSqlUnderLease("verifyActiveOwnerPin(Mismatch)")

                // 5. completeOwnerSetupForExistingBusiness (pre-check rejection when owner already exists)
                assertEquals(
                    InitialSetupResult.OwnerAlreadyExists,
                    repo.completeOwnerSetupForExistingBusiness(CompleteOwnerSetupInput("112233", "112233"))
                )
                assertAllSqlUnderLease("completeOwnerSetupForExistingBusiness(OwnerAlreadyExists)")

                // Reject all 4 methods during MAINTENANCE_ACTIVE without running any SQL
                captureSql.set(false)
                val maintEntered = CompletableDeferred<Unit>()
                val releaseMaint = CompletableDeferred<Unit>()
                val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
                    coordinator.withMaintenance(timeoutMillis = 5_000L) {
                        maintEntered.complete(Unit)
                        releaseMaint.await()
                    }
                }
                maintEntered.await()
                assertEquals(DatabaseMaintenancePhase.MAINTENANCE_ACTIVE, coordinator.maintenanceState.value.phase)

                captureSql.set(true)
                observedLeaseCounts.clear()
                assertThrowsMaintenanceInProgress { repo.checkStartupStatus() }
                assertThrowsMaintenanceInProgress {
                    repo.submitInitialSetup(
                        InitialSetupInput("Baru", ownerName = "Owner", pin = "123456", confirmPin = "123456")
                    )
                }
                assertThrowsMaintenanceInProgress {
                    repo.completeOwnerSetupForExistingBusiness(CompleteOwnerSetupInput("123456", "123456"))
                }
                assertThrowsMaintenanceInProgress { repo.verifyActiveOwnerPin("246810") }
                assertTrue("No SQL may run during MAINTENANCE_ACTIVE: $observedLeaseCounts", observedLeaseCounts.isEmpty())

                releaseMaint.complete(Unit)
                maintJob.join()

                // Reject all 4 methods during DRAINING without running any SQL
                val opHeld = CompletableDeferred<Unit>()
                val releaseOp = CompletableDeferred<Unit>()
                val holderJob = launch(Dispatchers.IO) {
                    coordinator.withDatabaseOperation {
                        opHeld.complete(Unit)
                        releaseOp.await()
                    }
                }
                opHeld.await()
                val drainJob = launch(Dispatchers.IO) {
                    coordinator.withMaintenance(timeoutMillis = 5_000L) {}
                }
                while (coordinator.maintenanceState.value.phase != DatabaseMaintenancePhase.DRAINING) {
                    delay(5L)
                }

                observedLeaseCounts.clear()
                assertThrowsMaintenanceInProgress { repo.checkStartupStatus() }
                assertThrowsMaintenanceInProgress {
                    repo.submitInitialSetup(
                        InitialSetupInput("Baru", ownerName = "Owner", pin = "123456", confirmPin = "123456")
                    )
                }
                assertThrowsMaintenanceInProgress {
                    repo.completeOwnerSetupForExistingBusiness(CompleteOwnerSetupInput("123456", "123456"))
                }
                assertThrowsMaintenanceInProgress { repo.verifyActiveOwnerPin("246810") }
                assertTrue("No SQL may run during DRAINING: $observedLeaseCounts", observedLeaseCounts.isEmpty())

                releaseOp.complete(Unit)
                holderJob.join()
                drainJob.join()
                assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
                assertEquals(0, coordinator.activeOperationCount)
            } finally {
                db.close()
            }
        }
    }

    @Test
    fun `M6_01B_23_maintenance_waits_for_active_setup_and_blocks_new_operations_during_drain`() = runBlocking {
        withTimeout(20_000L) {
            val dbFile = File.createTempFile("m6_onb_drain_", ".db")
            try {
                val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
                val opEnteredTx = CountDownLatch(1)
                val releaseActiveOp = CountDownLatch(1)
                val armPause = AtomicBoolean(false)

                val db = Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
                    .allowMainThreadQueries()
                    .setQueryCallback(
                        { sqlQuery, _ ->
                            val lower = sqlQuery.lowercase()
                            if (armPause.get() && lower.contains("insert") && lower.contains("businesses") &&
                                armPause.compareAndSet(true, false)
                            ) {
                                opEnteredTx.countDown()
                                releaseActiveOp.await(10, TimeUnit.SECONDS)
                            }
                        },
                        Executor { it.run() }
                    )
                    .addCallback(AppDatabase.constraintCallback)
                    .build()

                try {
                    val repo = OnboardingRepositoryImpl(
                        database = db,
                        pinHasher = fastHasher,
                        ioDispatcher = Dispatchers.IO,
                        databaseOperationCoordinator = coordinator
                    )

                    armPause.set(true)
                    val activeSetup = async(Dispatchers.IO) {
                        repo.submitInitialSetup(
                            InitialSetupInput("Zamira Drain", ownerName = "Owner Drain", pin = "135790", confirmPin = "135790")
                        )
                    }
                    assertTrue("Active setup must enter DB lease #2", opEnteredTx.await(10, TimeUnit.SECONDS))
                    assertEquals(1, coordinator.activeOperationCount)

                    val maintEntered = AtomicBoolean(false)
                    val releaseMaint = CompletableDeferred<Unit>()
                    val maintJob = launch(Dispatchers.IO) {
                        coordinator.withMaintenance(timeoutMillis = 10_000L) {
                            maintEntered.set(true)
                            releaseMaint.await()
                        }
                    }
                    while (coordinator.maintenanceState.value.phase != DatabaseMaintenancePhase.DRAINING) {
                        delay(5L)
                    }
                    assertTrue("Maintenance must wait while active setup holds lease", !maintEntered.get())

                    // New operations are immediately rejected during DRAINING
                    assertThrowsMaintenanceInProgress { repo.checkStartupStatus() }
                    assertThrowsMaintenanceInProgress { repo.verifyActiveOwnerPin("135790") }
                    assertThrowsMaintenanceInProgress {
                        repo.completeOwnerSetupForExistingBusiness(CompleteOwnerSetupInput("135790", "135790"))
                    }
                    assertThrowsMaintenanceInProgress {
                        repo.submitInitialSetup(
                            InitialSetupInput("Duplikat", ownerName = "Owner 2", pin = "246810", confirmPin = "246810")
                        )
                    }
                    assertEquals(1, coordinator.activeOperationCount)

                    releaseActiveOp.countDown()
                    val setupResult = activeSetup.await()
                    assertTrue("Expected Success, got $setupResult", setupResult is InitialSetupResult.Success)
                    releaseMaint.complete(Unit)
                    maintJob.join()

                    assertTrue("Maintenance must enter after drain completes", maintEntered.get())
                    assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
                    assertEquals(0, coordinator.activeOperationCount)
                    assertEquals(1, countTableRows(db, "businesses"))
                    assertEquals(1, countTableRows(db, "users"))
                } finally {
                    db.close()
                }
            } finally {
                dbFile.delete()
                File("${dbFile.absolutePath}-wal").delete()
                File("${dbFile.absolutePath}-shm").delete()
            }
        }
    }

    @Test
    fun `M6_01B_23_cancellation_and_closed_db_release_leases_and_mutexes`() = runBlocking {
        withTimeout(20_000L) {
            val dbFile = File.createTempFile("m6_onb_cancel_", ".db")
            try {
                val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
                val opEntered = CountDownLatch(1)
                val releaseOp = CountDownLatch(1)
                val armWritePause = AtomicBoolean(false)
                val armReadPause = AtomicBoolean(false)

                val db = Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
                    .allowMainThreadQueries()
                    .setQueryCallback(
                        { sqlQuery, _ ->
                            val lower = sqlQuery.lowercase()
                            if (armWritePause.get() && lower.contains("insert") && lower.contains("businesses") &&
                                armWritePause.compareAndSet(true, false)
                            ) {
                                opEntered.countDown()
                                releaseOp.await(10, TimeUnit.SECONDS)
                            } else if (armReadPause.get() && lower.contains("select") && lower.contains("users") &&
                                armReadPause.compareAndSet(true, false)
                            ) {
                                opEntered.countDown()
                                releaseOp.await(10, TimeUnit.SECONDS)
                            }
                        },
                        Executor { it.run() }
                    )
                    .addCallback(AppDatabase.constraintCallback)
                    .build()

                try {
                    val repo = OnboardingRepositoryImpl(
                        database = db,
                        pinHasher = fastHasher,
                        ioDispatcher = Dispatchers.IO,
                        databaseOperationCoordinator = coordinator
                    )

                    // 1. Cancel in-flight submitInitialSetup -> CancellationException propagated, lease + writeMutex released
                    armWritePause.set(true)
                    val writeJob = launch(Dispatchers.IO) {
                        repo.submitInitialSetup(
                            InitialSetupInput("Zamira Cancel", ownerName = "Owner", pin = "123456", confirmPin = "123456")
                        )
                    }
                    assertTrue(opEntered.await(10, TimeUnit.SECONDS))
                    writeJob.cancel()
                    releaseOp.countDown()
                    writeJob.join()
                    assertTrue(writeJob.isCancelled)
                    assertEquals(0, coordinator.activeOperationCount)

                    // Subsequent write acquires writeMutex + DB lease and succeeds
                    val setupRes = repo.submitInitialSetup(
                        InitialSetupInput("Zamira Recover", ownerName = "Owner", pin = "654321", confirmPin = "654321")
                    )
                    assertTrue("Expected Success after cancel, got $setupRes", setupRes is InitialSetupResult.Success)
                    assertEquals(0, coordinator.activeOperationCount)

                    // 2. Subsequent verifyActiveOwnerPin acquires authMutex + DB lease and returns Verified
                    assertTrue(repo.verifyActiveOwnerPin("654321") is OwnerPinAuthResult.Verified)
                    assertEquals(0, coordinator.activeOperationCount)

                    // 3. Closed database -> Room 2.7+ cancels its internal coroutineScope (JobCancellationException)
                    //    or throws IllegalStateException mapped to DatabaseError; either way no DB lease leaks.
                    db.close()
                    assertClosedDbFailsWithoutLeakingLease(coordinator) { repo.checkStartupStatus() is StartupSetupStatus.DatabaseError }
                    assertClosedDbFailsWithoutLeakingLease(coordinator) {
                        repo.submitInitialSetup(
                            InitialSetupInput("Closed", ownerName = "Owner", pin = "123456", confirmPin = "123456")
                        ) is InitialSetupResult.DatabaseError
                    }
                    assertClosedDbFailsWithoutLeakingLease(coordinator) {
                        repo.completeOwnerSetupForExistingBusiness(CompleteOwnerSetupInput("123456", "123456")) is InitialSetupResult.DatabaseError
                    }
                    assertClosedDbFailsWithoutLeakingLease(coordinator) { repo.verifyActiveOwnerPin("654321") is OwnerPinAuthResult.DatabaseError }
                    assertEquals(0, coordinator.activeOperationCount)
                } finally {
                    if (db.isOpen) db.close()
                }
            } finally {
                dbFile.delete()
                File("${dbFile.absolutePath}-wal").delete()
                File("${dbFile.absolutePath}-shm").delete()
            }
        }
    }

    @Test
    fun `M6_01B_23_atomic_rollback_on_seed_failure_and_business_user_device_integrity`() = runBlocking {
        withTimeout(20_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
                .allowMainThreadQueries()
                .addCallback(AppDatabase.constraintCallback)
                .build()
            try {
                val repo = OnboardingRepositoryImpl(
                    database = db,
                    pinHasher = fastHasher,
                    ioDispatcher = Dispatchers.IO,
                    databaseOperationCoordinator = coordinator
                )

                // A. Force failure during v14 receipt_templates seed on submitInitialSetup -> full atomic rollback
                db.openHelper.writableDatabase.execSQL(
                    """
                    CREATE TRIGGER fail_onboarding_seed_receipt_template
                    BEFORE INSERT ON receipt_templates
                    BEGIN
                        SELECT RAISE(ABORT, 'Simulated seed failure during initial setup');
                    END
                    """.trimIndent()
                )

                val input = InitialSetupInput(
                    businessName = "Zamira Atomic",
                    businessAddress = "Jl. Melati No. 3",
                    businessTimezone = DEFAULT_BUSINESS_TIMEZONE,
                    ownerName = "Pemilik Atomik",
                    ownerPhone = "081200001111",
                    pin = "314159",
                    confirmPin = "314159"
                )
                val failedInitial = repo.submitInitialSetup(input)
                assertTrue("Expected DatabaseError, got $failedInitial", failedInitial is InitialSetupResult.DatabaseError)
                assertEquals(0, countTableRows(db, "businesses"))
                assertEquals(0, countTableRows(db, "users"))
                assertEquals(0, countTableRows(db, "production_workflows"))
                assertEquals(0, countTableRows(db, "production_stages"))
                assertEquals(0, countTableRows(db, "business_settings"))
                assertEquals(0, countTableRows(db, "business_setting_versions"))
                assertEquals(0, countTableRows(db, "receipt_templates"))
                assertEquals(0, countTableRows(db, "receipt_template_versions"))
                assertEquals(StartupSetupStatus.NeedsFullSetup, repo.checkStartupStatus())
                assertEquals(0, coordinator.activeOperationCount)

                // Drop trigger -> retry succeeds with coherent Business + Owner + Seeds + Device relation
                db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_onboarding_seed_receipt_template")
                val successRes = repo.submitInitialSetup(input) as InitialSetupResult.Success
                val business = successRes.outcome.business
                val owner = successRes.outcome.owner
                assertEquals(business.id, owner.businessId)
                assertEquals(UserRole.OWNER, owner.role)
                assertEquals(UserStatus.ACTIVE, owner.status)
                assertEquals(1, countTableRows(db, "businesses"))
                assertEquals(1, countTableRows(db, "users"))
                assertTrue(countTableRows(db, "production_workflows") >= 1)
                assertTrue(countTableRows(db, "business_settings") >= 1)
                assertTrue(countTableRows(db, "receipt_templates") >= 1)

                val deviceRepo = DeviceRepositoryImpl(
                    database = db,
                    installationIdentityStore = object : InstallationIdentityStore {
                        private val id = UUID.randomUUID().toString()
                        override suspend fun getOrCreateInstallationId(): String = id
                    },
                    ioDispatcher = Dispatchers.IO,
                    databaseOperationCoordinator = coordinator
                )
                val deviceRes = deviceRepo.ensureCurrentDeviceRegistered(
                    businessId = business.id,
                    deviceName = "Tablet Kasir",
                    deviceType = DeviceType.TABLET
                ) as DeviceRegistrationResult.Success
                assertEquals(business.id, deviceRes.device.businessId)
                assertEquals(0, coordinator.activeOperationCount)
            } finally {
                db.close()
            }

            // B. Force failure during v14 receipt_templates seed on completeOwnerSetupForExistingBusiness -> full rollback
            val db2 = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
                .allowMainThreadQueries()
                .addCallback(AppDatabase.constraintCallback)
                .build()
            try {
                val now = 1_767_225_600_000L
                db2.businessDao().insert(
                    BusinessEntity(
                        id = "biz-legacy-no-owner",
                        centralBusinessId = null,
                        businessName = "Zamira Legacy",
                        ownerName = "Pemilik Legacy",
                        ownerPhone = "081233334444",
                        businessAddress = "Jl. Kenanga",
                        businessStatus = BusinessStatus.ACTIVE.name,
                        registrationStatus = RegistrationStatus.LOCAL_ONLY.name,
                        identityVerifiedAt = null,
                        businessTimezone = DEFAULT_BUSINESS_TIMEZONE,
                        createdAt = now,
                        updatedAt = now
                    )
                )

                val repo2 = OnboardingRepositoryImpl(
                    database = db2,
                    pinHasher = fastHasher,
                    ioDispatcher = Dispatchers.IO,
                    databaseOperationCoordinator = coordinator
                )
                assertTrue(repo2.checkStartupStatus() is StartupSetupStatus.NeedsOwnerSetup)

                db2.openHelper.writableDatabase.execSQL(
                    """
                    CREATE TRIGGER fail_owner_setup_seed_receipt_template
                    BEFORE INSERT ON receipt_templates
                    BEGIN
                        SELECT RAISE(ABORT, 'Simulated seed failure during owner setup');
                    END
                    """.trimIndent()
                )

                val failedOwnerSetup = repo2.completeOwnerSetupForExistingBusiness(
                    CompleteOwnerSetupInput("112233", "112233")
                )
                assertTrue("Expected DatabaseError, got $failedOwnerSetup", failedOwnerSetup is InitialSetupResult.DatabaseError)
                assertEquals(1, countTableRows(db2, "businesses"))
                assertEquals(0, countTableRows(db2, "users"))
                assertEquals(0, countTableRows(db2, "production_workflows"))
                assertEquals(0, countTableRows(db2, "business_settings"))
                assertEquals(0, countTableRows(db2, "receipt_templates"))
                assertTrue(repo2.checkStartupStatus() is StartupSetupStatus.NeedsOwnerSetup)
                assertEquals(0, coordinator.activeOperationCount)

                db2.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_owner_setup_seed_receipt_template")
                val recovered = repo2.completeOwnerSetupForExistingBusiness(
                    CompleteOwnerSetupInput("112233", "112233")
                ) as InitialSetupResult.Success
                assertEquals("biz-legacy-no-owner", recovered.outcome.business.id)
                assertEquals("biz-legacy-no-owner", recovered.outcome.owner.businessId)
                assertTrue(repo2.checkStartupStatus() is StartupSetupStatus.Completed)
                assertTrue(repo2.verifyActiveOwnerPin("112233") is OwnerPinAuthResult.Verified)
                assertEquals(0, coordinator.activeOperationCount)
            } finally {
                db2.close()
            }
        }
    }

    private fun countTableRows(db: AppDatabase, tableName: String): Int =
        db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM $tableName").use { cursor ->
            if (cursor.moveToFirst()) cursor.getInt(0) else 0
        }

    private suspend fun assertClosedDbFailsWithoutLeakingLease(
        coordinator: DatabaseOperationCoordinator,
        block: suspend () -> Boolean
    ) {
        val returnedDatabaseError = try {
            block()
        } catch (_: kotlinx.coroutines.CancellationException) {
            true
        }
        assertTrue("Expected DatabaseError or Room CancellationException on closed DB", returnedDatabaseError)
        assertEquals("DB lease leaked after closed-DB call", 0, coordinator.activeOperationCount)
    }

    private suspend fun assertThrowsMaintenanceInProgress(block: suspend () -> Unit) {
        try {
            block()
            fail("Expected DatabaseMaintenanceInProgressException")
        } catch (_: DatabaseMaintenanceInProgressException) {
            // Expected
        }
    }

    private fun isOnboardingRepoSql(sql: String): Boolean {
        val normalized = sql.trim().uppercase()
        if (normalized.startsWith("PRAGMA") || normalized.startsWith("BEGIN") ||
            normalized == "COMMIT" || normalized == "END" || normalized == "ROLLBACK"
        ) {
            return false
        }
        val lower = sql.lowercase()
        return lower.contains("businesses") ||
            lower.contains("users") ||
            lower.contains("production_workflows") ||
            lower.contains("production_stages") ||
            lower.contains("business_settings") ||
            lower.contains("business_setting_versions") ||
            lower.contains("receipt_templates") ||
            lower.contains("receipt_template_versions")
    }
}
