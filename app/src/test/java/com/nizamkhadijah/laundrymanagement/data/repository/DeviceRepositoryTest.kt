package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.ZamiraWashApplication
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMaintenanceInProgressException
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMaintenancePhase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.RegisteredDeviceEntity
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceRegistrationResult
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceType
import com.nizamkhadijah.laundrymanagement.domain.model.RegistrationStatus
import com.nizamkhadijah.laundrymanagement.domain.security.DataStoreInstallationIdentityStore
import com.nizamkhadijah.laundrymanagement.domain.security.InMemoryInstallationIdentityStore
import com.nizamkhadijah.laundrymanagement.domain.security.InstallationIdentityStore
import java.io.File
import java.lang.reflect.InvocationTargetException
import java.util.Collections
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DeviceRepositoryTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        AppDatabase.installConstraintTriggers(db.openHelper.writableDatabase)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `M1_04_app installation identity persists valid UUID v4 across DataStore instances`() = runTest {
        val prefsFile = File(context.cacheDir, "install_id_test_${UUID.randomUUID()}.preferences_pb")
        try {
            val scope1 = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            val ds1 = PreferenceDataStoreFactory.create(scope = scope1, produceFile = { prefsFile })
            val store1 = DataStoreInstallationIdentityStore(ds1)
            val id1 = store1.getOrCreateInstallationId()

            val uuidRegex = Regex("^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$")
            assertTrue("Expected RFC-4122 UUID v4, got $id1", uuidRegex.matches(id1.lowercase()))
            assertEquals(id1, store1.getOrCreateInstallationId())

            // Close first DataStore scope so FileStorage releases the file lock before simulating restart.
            scope1.coroutineContext[Job]!!.cancelAndJoin()

            val scope2 = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            try {
                val ds2 = PreferenceDataStoreFactory.create(scope = scope2, produceFile = { prefsFile })
                val store2 = DataStoreInstallationIdentityStore(ds2)
                assertEquals(id1, store2.getOrCreateInstallationId())
            } finally {
                scope2.coroutineContext[Job]!!.cancelAndJoin()
            }
        } finally {
            prefsFile.delete()
        }
    }

    @Test
    fun `M1_04_first registration creates primary ACTIVE device and subsequent launches reuse and update last_seen_at without duplicates`() = runTest {
        val businessId = seedBusiness(BusinessStatus.ACTIVE)
        val clock = AtomicLong(1_735_689_600_000L)
        val identityStore = InMemoryInstallationIdentityStore { "11111111-1111-4111-8111-111111111111" }
        val repo = DeviceRepositoryImpl(
            database = db,
            installationIdentityStore = identityStore,
            ioDispatcher = Dispatchers.IO,
            utcTimeProvider = { clock.get() },
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
        )

        val first = repo.ensureCurrentDeviceRegistered(businessId, "Kasir Samsung A54", DeviceType.PHONE)
        assertTrue(first is DeviceRegistrationResult.Success)
        val device1 = (first as DeviceRegistrationResult.Success).device
        assertTrue(device1.isPrimary)
        assertEquals(DeviceStatus.ACTIVE, device1.status)
        assertEquals(DeviceType.PHONE, device1.deviceType)
        assertEquals(1_735_689_600_000L, device1.registeredAt)
        assertEquals(1_735_689_600_000L, device1.lastSeenAt)

        // Second launch at later timestamp reuses existing record without duplication
        clock.set(1_735_689_720_000L)
        val second = repo.ensureCurrentDeviceRegistered(businessId, "Kasir Samsung A54", DeviceType.PHONE)
        assertTrue(second is DeviceRegistrationResult.Success)
        val device2 = (second as DeviceRegistrationResult.Success).device
        assertEquals(device1.id, device2.id)
        assertEquals(device1.registeredAt, device2.registeredAt)
        assertEquals(1_735_689_720_000L, device2.lastSeenAt)
        assertEquals(1, repo.observeDevices(businessId).first().size)
    }

    @Test
    fun `M1_04_revoked or replaced installation device is rejected without silent replacement`() = runTest {
        val businessId = seedBusiness(BusinessStatus.ACTIVE)
        val installIdRevoked = "22222222-2222-4222-8222-222222222222"
        val installIdReplaced = "33333333-3333-4333-8333-333333333333"

        db.registeredDeviceDao().insertSync(
            RegisteredDeviceEntity(
                id = "dev-revoked",
                businessId = businessId,
                deviceName = "HP Lama",
                deviceType = DeviceType.PHONE.name,
                appInstallationId = installIdRevoked,
                centralDeviceId = null,
                isPrimary = 1,
                status = DeviceStatus.REVOKED.name,
                registeredAt = 1_735_689_500_000L,
                lastSeenAt = 1_735_689_550_000L
            )
        )
        db.registeredDeviceDao().insertSync(
            RegisteredDeviceEntity(
                id = "dev-replaced",
                businessId = businessId,
                deviceName = "Tablet Lama",
                deviceType = DeviceType.TABLET.name,
                appInstallationId = installIdReplaced,
                centralDeviceId = null,
                isPrimary = 0,
                status = DeviceStatus.REPLACED.name,
                registeredAt = 1_735_689_500_000L,
                lastSeenAt = 1_735_689_550_000L
            )
        )

        val repoRevoked = DeviceRepositoryImpl(
            database = db,
            installationIdentityStore = InMemoryInstallationIdentityStore { installIdRevoked },
            ioDispatcher = Dispatchers.IO,
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
        )
        assertEquals(
            DeviceRegistrationResult.DeviceRevoked,
            repoRevoked.ensureCurrentDeviceRegistered(businessId, "HP Lama", DeviceType.PHONE)
        )

        val repoReplaced = DeviceRepositoryImpl(
            database = db,
            installationIdentityStore = InMemoryInstallationIdentityStore { installIdReplaced },
            ioDispatcher = Dispatchers.IO,
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
        )
        assertEquals(
            DeviceRegistrationResult.DeviceReplaced,
            repoReplaced.ensureCurrentDeviceRegistered(businessId, "Tablet Lama", DeviceType.TABLET)
        )

        // No new devices were inserted
        assertEquals(2, repoRevoked.observeDevices(businessId).first().size)
    }

    @Test
    fun `M1_04_second installation cannot register second primary active device for same business`() = runTest {
        val businessId = seedBusiness(BusinessStatus.ACTIVE)
        val sharedCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
        val repoA = DeviceRepositoryImpl(
            database = db,
            installationIdentityStore = InMemoryInstallationIdentityStore { "44444444-4444-4444-8444-444444444444" },
            ioDispatcher = Dispatchers.IO,
            databaseOperationCoordinator = sharedCoordinator
        )
        val repoB = DeviceRepositoryImpl(
            database = db,
            installationIdentityStore = InMemoryInstallationIdentityStore { "55555555-5555-4555-8555-555555555555" },
            ioDispatcher = Dispatchers.IO,
            databaseOperationCoordinator = sharedCoordinator
        )

        assertTrue(repoA.ensureCurrentDeviceRegistered(businessId, "HP Utama", DeviceType.PHONE) is DeviceRegistrationResult.Success)
        assertEquals(
            DeviceRegistrationResult.PrimaryDeviceAlreadyExists,
            repoB.ensureCurrentDeviceRegistered(businessId, "HP Kedua", DeviceType.PHONE)
        )
        assertNotNull(repoA.getPrimaryActiveDevice(businessId))
        assertEquals(1, repoA.observeDevices(businessId).first().size)
    }

    @Test
    fun `M1_04_inactive or unknown business rejects registration and touchLastSeen`() = runTest {
        val inactiveBizId = seedBusiness(BusinessStatus.SUSPENDED)
        val repo = DeviceRepositoryImpl(
            database = db,
            installationIdentityStore = InMemoryInstallationIdentityStore { "66666666-6666-4666-8666-666666666666" },
            ioDispatcher = Dispatchers.IO,
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
        )

        assertEquals(
            DeviceRegistrationResult.BusinessInactive,
            repo.ensureCurrentDeviceRegistered(inactiveBizId, "HP Test", DeviceType.PHONE)
        )
        assertEquals(
            DeviceRegistrationResult.BusinessNotFound,
            repo.ensureCurrentDeviceRegistered("missing-biz", "HP Test", DeviceType.PHONE)
        )
        assertEquals(0, repo.observeDevices(inactiveBizId).first().size)
    }

    @Test
    fun `M6_01B_02_all_four_suspend_methods_acquire_single_lease_and_release_on_success`() = runBlocking {
        val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
        val captureEnabled = AtomicBoolean(false)
        val observedLeaseCounts = Collections.synchronizedList(mutableListOf<Pair<String, Int>>())

        val observedDb = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryCallback(
                { sqlQuery, _ ->
                    if (captureEnabled.get() && isDeviceRepoSql(sqlQuery)) {
                        observedLeaseCounts.add(sqlQuery to coordinator.activeOperationCount)
                    }
                },
                Executor { it.run() }
            )
            .build()
        try {
            AppDatabase.installConstraintTriggers(observedDb.openHelper.writableDatabase)
            val businessId = seedBusiness(BusinessStatus.ACTIVE, observedDb)
            val clock = AtomicLong(1_735_689_600_000L)
            val repo = DeviceRepositoryImpl(
                database = observedDb,
                installationIdentityStore = InMemoryInstallationIdentityStore { "77777777-7777-4777-8777-777777777777" },
                ioDispatcher = Dispatchers.IO,
                utcTimeProvider = { clock.getAndIncrement() },
                databaseOperationCoordinator = coordinator
            )

            // 1. ensureCurrentDeviceRegistered
            observedLeaseCounts.clear()
            captureEnabled.set(true)
            val registerResult = repo.ensureCurrentDeviceRegistered(businessId, "Kasir Utama", DeviceType.PHONE)
            captureEnabled.set(false)
            assertTrue(registerResult is DeviceRegistrationResult.Success)
            val deviceId = (registerResult as DeviceRegistrationResult.Success).device.id
            assertTrue("Expected SQL queries during registration", observedLeaseCounts.isNotEmpty())
            assertTrue(
                "Expected exactly 1 active lease for all registration SQL calls, got $observedLeaseCounts",
                observedLeaseCounts.all { it.second == 1 }
            )
            assertEquals(0, coordinator.activeOperationCount)

            // 2. getDeviceById
            observedLeaseCounts.clear()
            captureEnabled.set(true)
            val byId = repo.getDeviceById(deviceId)
            captureEnabled.set(false)
            assertNotNull(byId)
            assertTrue("Expected SQL query during getDeviceById", observedLeaseCounts.isNotEmpty())
            assertTrue(
                "Expected exactly 1 active lease for getDeviceById, got $observedLeaseCounts",
                observedLeaseCounts.all { it.second == 1 }
            )
            assertEquals(0, coordinator.activeOperationCount)

            // 3. getPrimaryActiveDevice
            observedLeaseCounts.clear()
            captureEnabled.set(true)
            val primary = repo.getPrimaryActiveDevice(businessId)
            captureEnabled.set(false)
            assertNotNull(primary)
            assertTrue("Expected SQL query during getPrimaryActiveDevice", observedLeaseCounts.isNotEmpty())
            assertTrue(
                "Expected exactly 1 active lease for getPrimaryActiveDevice, got $observedLeaseCounts",
                observedLeaseCounts.all { it.second == 1 }
            )
            assertEquals(0, coordinator.activeOperationCount)

            // 4. touchLastSeen
            observedLeaseCounts.clear()
            captureEnabled.set(true)
            val touched = repo.touchLastSeen(businessId, deviceId)
            captureEnabled.set(false)
            assertTrue(touched)
            assertTrue("Expected SQL queries during touchLastSeen", observedLeaseCounts.isNotEmpty())
            assertTrue(
                "Expected exactly 1 active lease for touchLastSeen, got $observedLeaseCounts",
                observedLeaseCounts.all { it.second == 1 }
            )
            assertEquals(0, coordinator.activeOperationCount)
            assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
        } finally {
            captureEnabled.set(false)
            observedDb.close()
        }
    }

    @Test
    fun `M6_01B_02_ensureCurrentDeviceRegistered_runs_installationIdentityStore_outside_db_lease`() = runBlocking {
        withTimeout(10_000L) {
            val businessId = seedBusiness(BusinessStatus.ACTIVE)
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val storeEntered = CompletableDeferred<Unit>()
            val allowStoreFinish = CompletableDeferred<Unit>()
            val observedCountInStore = AtomicInteger(-1)

            val gatedStore = object : InstallationIdentityStore {
                override suspend fun getOrCreateInstallationId(): String {
                    observedCountInStore.set(coordinator.activeOperationCount)
                    storeEntered.complete(Unit)
                    allowStoreFinish.await()
                    return "88888888-8888-4888-8888-888888888888"
                }
            }
            val repo = DeviceRepositoryImpl(
                database = db,
                installationIdentityStore = gatedStore,
                ioDispatcher = Dispatchers.IO,
                databaseOperationCoordinator = coordinator
            )

            val registerDeferred = async(Dispatchers.IO) {
                runCatching {
                    repo.ensureCurrentDeviceRegistered(businessId, "Kasir DataStore", DeviceType.PHONE)
                }
            }
            storeEntered.await()
            assertEquals(0, observedCountInStore.get())
            assertEquals(0, coordinator.activeOperationCount)

            // Maintenance must NOT block on DataStore I/O.
            val maintEntered = CompletableDeferred<Unit>()
            val releaseMaint = CompletableDeferred<Unit>()
            val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
                coordinator.withMaintenance(timeoutMillis = 2_000L) {
                    assertEquals(0, coordinator.activeOperationCount)
                    maintEntered.complete(Unit)
                    releaseMaint.await()
                }
            }
            maintEntered.await()
            assertEquals(DatabaseMaintenancePhase.MAINTENANCE_ACTIVE, coordinator.maintenanceState.value.phase)

            // Unblocking DataStore while maintenance is active must fail at the DB gate.
            allowStoreFinish.complete(Unit)
            val registerOutcome = registerDeferred.await()
            assertTrue(
                "Expected DatabaseMaintenanceInProgressException, got $registerOutcome",
                registerOutcome.exceptionOrNull() is DatabaseMaintenanceInProgressException
            )
            assertEquals(0, queryInt("SELECT COUNT(*) FROM registered_devices", db))

            releaseMaint.complete(Unit)
            maintJob.join()
            assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
        }
    }

    @Test
    fun `M6_01B_02_active_maintenance_rejects_all_four_methods_without_executing_sql`() = runBlocking {
        withTimeout(10_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val sqlCount = AtomicInteger(0)
            val trackingActive = AtomicBoolean(false)

            val trackedDb = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
                .allowMainThreadQueries()
                .setQueryCallback(
                    { sqlQuery, _ ->
                        if (trackingActive.get() && isDeviceRepoSql(sqlQuery)) {
                            sqlCount.incrementAndGet()
                        }
                    },
                    Executor { it.run() }
                )
                .build()
            try {
                AppDatabase.installConstraintTriggers(trackedDb.openHelper.writableDatabase)
                val businessId = seedBusiness(BusinessStatus.ACTIVE, trackedDb)
                val repo = DeviceRepositoryImpl(
                    database = trackedDb,
                    installationIdentityStore = InMemoryInstallationIdentityStore { "99999999-9999-4999-8999-999999999999" },
                    ioDispatcher = Dispatchers.IO,
                    databaseOperationCoordinator = coordinator
                )
                val registered = repo.ensureCurrentDeviceRegistered(businessId, "Kasir Awal", DeviceType.PHONE)
                val deviceId = (registered as DeviceRegistrationResult.Success).device.id

                val maintEntered = CompletableDeferred<Unit>()
                val releaseMaint = CompletableDeferred<Unit>()
                val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
                    coordinator.withMaintenance(timeoutMillis = 5_000L) {
                        maintEntered.complete(Unit)
                        releaseMaint.await()
                    }
                }
                maintEntered.await()
                trackingActive.set(true)

                // Invalid/empty inputs still return without acquiring lease or hitting SQL.
                assertEquals(
                    DeviceRegistrationResult.InvalidInput,
                    repo.ensureCurrentDeviceRegistered("   ", "HP", DeviceType.PHONE)
                )
                assertNull(repo.getDeviceById("  "))
                assertNull(repo.getPrimaryActiveDevice("  "))
                assertFalse(repo.touchLastSeen("  ", deviceId))

                assertThrowsMaintenanceInProgress {
                    repo.ensureCurrentDeviceRegistered(businessId, "Kasir Baru", DeviceType.PHONE)
                }
                assertThrowsMaintenanceInProgress {
                    repo.getDeviceById(deviceId)
                }
                assertThrowsMaintenanceInProgress {
                    repo.getPrimaryActiveDevice(businessId)
                }
                assertThrowsMaintenanceInProgress {
                    repo.touchLastSeen(businessId, deviceId)
                }
                assertEquals("Expected zero SQL queries while maintenance is active", 0, sqlCount.get())

                trackingActive.set(false)
                releaseMaint.complete(Unit)
                maintJob.join()
                assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)

                // After maintenance ends, operations work again.
                assertNotNull(repo.getDeviceById(deviceId))
                assertNotNull(repo.getPrimaryActiveDevice(businessId))
                assertTrue(repo.touchLastSeen(businessId, deviceId))
                assertEquals(0, coordinator.activeOperationCount)
            } finally {
                trackingActive.set(false)
                trackedDb.close()
            }
        }
    }

    @Test
    fun `M6_01B_02_maintenance_waits_for_active_write_and_read_operations_to_finish`() = runBlocking {
        withTimeout(10_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val pauseNextDeviceInsert = AtomicBoolean(false)
            val pauseNextDeviceSelect = AtomicBoolean(false)
            var sqlEnteredLatch = CountDownLatch(1)
            var allowSqlFinishLatch = CountDownLatch(1)

            val gatedDb = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
                .allowMainThreadQueries()
                .setQueryCallback(
                    { sqlQuery, _ ->
                        val upper = sqlQuery.uppercase()
                        if (pauseNextDeviceInsert.get() && upper.contains("INSERT") && upper.contains("REGISTERED_DEVICES")) {
                            pauseNextDeviceInsert.set(false)
                            sqlEnteredLatch.countDown()
                            check(allowSqlFinishLatch.await(5, TimeUnit.SECONDS)) { "Timed out waiting for insert gate" }
                        } else if (pauseNextDeviceSelect.get() && upper.contains("SELECT") && upper.contains("REGISTERED_DEVICES")) {
                            pauseNextDeviceSelect.set(false)
                            sqlEnteredLatch.countDown()
                            check(allowSqlFinishLatch.await(5, TimeUnit.SECONDS)) { "Timed out waiting for select gate" }
                        }
                    },
                    Executor { it.run() }
                )
                .build()
            try {
                AppDatabase.installConstraintTriggers(gatedDb.openHelper.writableDatabase)
                val businessId = seedBusiness(BusinessStatus.ACTIVE, gatedDb)
                val repo = DeviceRepositoryImpl(
                    database = gatedDb,
                    installationIdentityStore = InMemoryInstallationIdentityStore { "aaaaaaaa-1111-4111-8111-111111111111" },
                    ioDispatcher = Dispatchers.IO,
                    databaseOperationCoordinator = coordinator
                )

                // Phase 1: maintenance waits for active write (ensureCurrentDeviceRegistered)
                sqlEnteredLatch = CountDownLatch(1)
                allowSqlFinishLatch = CountDownLatch(1)
                pauseNextDeviceInsert.set(true)

                val writeDeferred = async(Dispatchers.IO) {
                    repo.ensureCurrentDeviceRegistered(businessId, "Kasir Write", DeviceType.PHONE)
                }
                assertTrue(sqlEnteredLatch.await(5, TimeUnit.SECONDS))
                assertEquals(1, coordinator.activeOperationCount)

                val writeMaintEntered = CompletableDeferred<Unit>()
                val writeMaintJob = launch(start = CoroutineStart.UNDISPATCHED) {
                    coordinator.withMaintenance(timeoutMillis = 5_000L) {
                        assertEquals(0, coordinator.activeOperationCount)
                        writeMaintEntered.complete(Unit)
                    }
                }
                assertEquals(DatabaseMaintenancePhase.DRAINING, coordinator.maintenanceState.value.phase)
                assertFalse(writeMaintEntered.isCompleted)

                allowSqlFinishLatch.countDown()
                assertTrue(writeDeferred.await() is DeviceRegistrationResult.Success)
                writeMaintEntered.await()
                writeMaintJob.join()
                assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)

                // Phase 2: maintenance waits for active read (getPrimaryActiveDevice)
                sqlEnteredLatch = CountDownLatch(1)
                allowSqlFinishLatch = CountDownLatch(1)
                pauseNextDeviceSelect.set(true)

                val readDeferred = async(Dispatchers.IO) {
                    repo.getPrimaryActiveDevice(businessId)
                }
                assertTrue(sqlEnteredLatch.await(5, TimeUnit.SECONDS))
                assertEquals(1, coordinator.activeOperationCount)

                val readMaintEntered = CompletableDeferred<Unit>()
                val readMaintJob = launch(start = CoroutineStart.UNDISPATCHED) {
                    coordinator.withMaintenance(timeoutMillis = 5_000L) {
                        assertEquals(0, coordinator.activeOperationCount)
                        readMaintEntered.complete(Unit)
                    }
                }
                assertEquals(DatabaseMaintenancePhase.DRAINING, coordinator.maintenanceState.value.phase)
                assertFalse(readMaintEntered.isCompleted)

                allowSqlFinishLatch.countDown()
                assertNotNull(readDeferred.await())
                readMaintEntered.await()
                readMaintJob.join()
                assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
                assertEquals(0, coordinator.activeOperationCount)
            } finally {
                allowSqlFinishLatch.countDown()
                gatedDb.close()
            }
        }
    }

    @Test
    fun `M6_01B_02_registration_and_audit_log_are_atomic_and_audit_failure_rolls_back_and_releases_lease`() = runBlocking {
        // Success path: 1 device + 1 DEVICE_REGISTERED audit log
        val businessId = seedBusiness(BusinessStatus.ACTIVE)
        val okCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
        val okRepo = DeviceRepositoryImpl(
            database = db,
            installationIdentityStore = InMemoryInstallationIdentityStore { "bbbbbbbb-2222-4222-8222-222222222222" },
            ioDispatcher = Dispatchers.IO,
            databaseOperationCoordinator = okCoordinator
        )
        val okResult = okRepo.ensureCurrentDeviceRegistered(businessId, "Kasir Atomik", DeviceType.PHONE)
        assertTrue(okResult is DeviceRegistrationResult.Success)
        assertEquals(1, queryInt("SELECT COUNT(*) FROM registered_devices", db))
        assertEquals(1, queryInt("SELECT COUNT(*) FROM audit_logs WHERE action = 'DEVICE_REGISTERED'", db))
        assertEquals(0, okCoordinator.activeOperationCount)

        // Rollback path: trigger fails audit_logs insert after registered_devices insert
        val rollbackDb = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            AppDatabase.installConstraintTriggers(rollbackDb.openHelper.writableDatabase)
            val rollbackBusinessId = seedBusiness(BusinessStatus.ACTIVE, rollbackDb)
            rollbackDb.openHelper.writableDatabase.execSQL(
                """
                CREATE TRIGGER IF NOT EXISTS fail_audit_insert_for_device_test
                BEFORE INSERT ON audit_logs
                BEGIN
                    SELECT RAISE(ABORT, 'simulated_audit_failure');
                END
                """.trimIndent()
            )
            val rollbackCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val rollbackRepo = DeviceRepositoryImpl(
                database = rollbackDb,
                installationIdentityStore = InMemoryInstallationIdentityStore { "cccccccc-3333-4333-8333-333333333333" },
                ioDispatcher = Dispatchers.IO,
                databaseOperationCoordinator = rollbackCoordinator
            )

            val failed = rollbackRepo.ensureCurrentDeviceRegistered(rollbackBusinessId, "Kasir Rollback", DeviceType.PHONE)
            assertTrue("Expected DatabaseError on audit insert failure, got $failed", failed is DeviceRegistrationResult.DatabaseError)
            assertEquals(0, queryInt("SELECT COUNT(*) FROM registered_devices", rollbackDb))
            assertEquals(0, queryInt("SELECT COUNT(*) FROM audit_logs", rollbackDb))
            assertEquals(0, rollbackCoordinator.activeOperationCount)

            var maintSucceeded = false
            rollbackCoordinator.withMaintenance(timeoutMillis = 2_000L) {
                maintSucceeded = true
            }
            assertTrue(maintSucceeded)
        } finally {
            rollbackDb.close()
        }
    }

    @Test
    fun `M6_01B_02_exceptions_and_cancellation_release_lease_and_unblock_maintenance`() = runBlocking {
        withTimeout(10_000L) {
            // 1. Write exception in touchLastSeen releases lease and preserves false return
            val updateFailDb = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
                .allowMainThreadQueries()
                .build()
            try {
                AppDatabase.installConstraintTriggers(updateFailDb.openHelper.writableDatabase)
                val businessId = seedBusiness(BusinessStatus.ACTIVE, updateFailDb)
                val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
                val repo = DeviceRepositoryImpl(
                    database = updateFailDb,
                    installationIdentityStore = InMemoryInstallationIdentityStore { "dddddddd-4444-4444-8444-444444444444" },
                    ioDispatcher = Dispatchers.IO,
                    databaseOperationCoordinator = coordinator
                )
                val deviceId = (repo.ensureCurrentDeviceRegistered(businessId, "Kasir Touch", DeviceType.PHONE)
                    as DeviceRegistrationResult.Success).device.id
                updateFailDb.openHelper.writableDatabase.execSQL(
                    """
                    CREATE TRIGGER IF NOT EXISTS fail_device_update_for_test
                    BEFORE UPDATE ON registered_devices
                    BEGIN
                        SELECT RAISE(ABORT, 'simulated_update_failure');
                    END
                    """.trimIndent()
                )
                assertFalse(repo.touchLastSeen(businessId, deviceId))
                assertEquals(0, coordinator.activeOperationCount)

                // 2. CancellationException in ensureCurrentDeviceRegistered & touchLastSeen propagates and releases lease
                val cancelRegRepo = DeviceRepositoryImpl(
                    database = updateFailDb,
                    installationIdentityStore = InMemoryInstallationIdentityStore { "eeeeeeee-5555-4555-8555-555555555555" },
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { throw CancellationException("simulated-cancel-register") },
                    databaseOperationCoordinator = coordinator
                )
                try {
                    cancelRegRepo.ensureCurrentDeviceRegistered(businessId, "Kasir Cancel", DeviceType.PHONE)
                    fail("Expected CancellationException from ensureCurrentDeviceRegistered")
                } catch (_: CancellationException) {
                    // Expected
                }
                assertEquals(0, coordinator.activeOperationCount)

                val cancelTouchRepo = DeviceRepositoryImpl(
                    database = updateFailDb,
                    installationIdentityStore = InMemoryInstallationIdentityStore { "dddddddd-4444-4444-8444-444444444444" },
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { throw CancellationException("simulated-cancel-touch") },
                    databaseOperationCoordinator = coordinator
                )
                try {
                    cancelTouchRepo.touchLastSeen(businessId, deviceId)
                    fail("Expected CancellationException from touchLastSeen")
                } catch (_: CancellationException) {
                    // Expected
                }
                assertEquals(0, coordinator.activeOperationCount)

                // 3. Cancellation while holding lease unblocks waiting maintenance
                val cancelStore = object : InstallationIdentityStore {
                    override suspend fun getOrCreateInstallationId(): String = "ffffffff-6666-4666-8666-666666666666"
                }
                val gateEntered = CountDownLatch(1)
                val releaseGate = CountDownLatch(1)
                val cancelWhileDrainingRepo = DeviceRepositoryImpl(
                    database = updateFailDb,
                    installationIdentityStore = cancelStore,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = {
                        gateEntered.countDown()
                        check(releaseGate.await(5, TimeUnit.SECONDS)) { "Timed out waiting for cancel gate" }
                        throw CancellationException("simulated-cancel-during-drain")
                    },
                    databaseOperationCoordinator = coordinator
                )
                val opJob = launch(Dispatchers.IO) {
                    cancelWhileDrainingRepo.ensureCurrentDeviceRegistered(businessId, "Kasir Drain Cancel", DeviceType.PHONE)
                }
                assertTrue(gateEntered.await(5, TimeUnit.SECONDS))
                assertEquals(1, coordinator.activeOperationCount)

                val maintEntered = CompletableDeferred<Unit>()
                val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
                    coordinator.withMaintenance(timeoutMillis = 5_000L) {
                        assertEquals(0, coordinator.activeOperationCount)
                        maintEntered.complete(Unit)
                    }
                }
                assertEquals(DatabaseMaintenancePhase.DRAINING, coordinator.maintenanceState.value.phase)
                releaseGate.countDown()
                opJob.join()
                assertTrue(opJob.isCancelled)
                assertEquals(0, coordinator.activeOperationCount)
                maintEntered.await()
                maintJob.join()
                assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
            } finally {
                updateFailDb.close()
            }

            // 4. Read exceptions on a closed DB release the lease cleanly
            val closedDb = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
                .allowMainThreadQueries()
                .build()
            closedDb.close()
            val readCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val readRepo = DeviceRepositoryImpl(
                database = closedDb,
                installationIdentityStore = InMemoryInstallationIdentityStore { "12121212-1212-4121-8121-121212121212" },
                ioDispatcher = Dispatchers.IO,
                databaseOperationCoordinator = readCoordinator
            )
            try {
                readRepo.getDeviceById("dev-1")
                fail("Expected exception reading from closed DB")
            } catch (_: Exception) {
                // Expected
            }
            assertEquals(0, readCoordinator.activeOperationCount)
            try {
                readRepo.getPrimaryActiveDevice("biz-1")
                fail("Expected exception reading from closed DB")
            } catch (_: Exception) {
                // Expected
            }
            assertEquals(0, readCoordinator.activeOperationCount)

            var maintSucceeded = false
            readCoordinator.withMaintenance(timeoutMillis = 2_000L) {
                maintSucceeded = true
            }
            assertTrue(maintSucceeded)
        }
    }

    @Test
    fun `M6_01B_02_two_repository_instances_sharing_one_coordinator_obey_same_gate`() = runBlocking {
        withTimeout(10_000L) {
            val sharedCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val pauseNextInsert = AtomicBoolean(false)
            val insertEntered = CountDownLatch(1)
            val allowInsertFinish = CountDownLatch(1)

            val sharedDb = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
                .allowMainThreadQueries()
                .setQueryCallback(
                    { sqlQuery, _ ->
                        val upper = sqlQuery.uppercase()
                        if (pauseNextInsert.get() && upper.contains("INSERT") && upper.contains("REGISTERED_DEVICES")) {
                            pauseNextInsert.set(false)
                            insertEntered.countDown()
                            check(allowInsertFinish.await(5, TimeUnit.SECONDS)) { "Timed out waiting for shared insert gate" }
                        }
                    },
                    Executor { it.run() }
                )
                .build()
            try {
                AppDatabase.installConstraintTriggers(sharedDb.openHelper.writableDatabase)
                val businessId = seedBusiness(BusinessStatus.ACTIVE, sharedDb)
                val repoA = DeviceRepositoryImpl(
                    database = sharedDb,
                    installationIdentityStore = InMemoryInstallationIdentityStore { "13131313-1313-4131-8131-131313131313" },
                    ioDispatcher = Dispatchers.IO,
                    databaseOperationCoordinator = sharedCoordinator
                )
                val repoB = DeviceRepositoryImpl(
                    database = sharedDb,
                    installationIdentityStore = InMemoryInstallationIdentityStore { "14141414-1414-4141-8141-141414141414" },
                    ioDispatcher = Dispatchers.IO,
                    databaseOperationCoordinator = sharedCoordinator
                )

                pauseNextInsert.set(true)
                val repoADeferred = async(Dispatchers.IO) {
                    repoA.ensureCurrentDeviceRegistered(businessId, "HP A", DeviceType.PHONE)
                }
                assertTrue(insertEntered.await(5, TimeUnit.SECONDS))
                assertEquals(1, sharedCoordinator.activeOperationCount)

                val maintEntered = CompletableDeferred<Unit>()
                val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
                    sharedCoordinator.withMaintenance(timeoutMillis = 5_000L) {
                        maintEntered.complete(Unit)
                    }
                }
                assertEquals(DatabaseMaintenancePhase.DRAINING, sharedCoordinator.maintenanceState.value.phase)

                // repoB shares the same coordinator and must be rejected while repoA is draining.
                assertThrowsMaintenanceInProgress {
                    repoB.getPrimaryActiveDevice(businessId)
                }
                assertThrowsMaintenanceInProgress {
                    repoB.touchLastSeen(businessId, "any-id")
                }

                allowInsertFinish.countDown()
                val resA = repoADeferred.await()
                assertTrue(resA is DeviceRegistrationResult.Success)
                maintEntered.await()
                maintJob.join()
                assertEquals(DatabaseMaintenancePhase.IDLE, sharedCoordinator.maintenanceState.value.phase)

                val seenByB = repoB.getPrimaryActiveDevice(businessId)
                assertNotNull(seenByB)
                assertEquals((resA as DeviceRegistrationResult.Success).device.id, seenByB!!.id)
            } finally {
                allowInsertFinish.countDown()
                sharedDb.close()
            }
        }
    }

    @Test
    fun `M6_01B_02_appContainer_injects_singleton_coordinator_into_deviceRepository`() = runBlocking {
        withTimeout(10_000L) {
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

            assertThrowsMaintenanceInProgress {
                container.deviceRepository.getPrimaryActiveDevice("biz-singleton-check")
            }

            releaseMaint.complete(Unit)
            maintJob.join()
            assertEquals(DatabaseMaintenancePhase.IDLE, container.databaseOperationCoordinator.maintenanceState.value.phase)
        }
    }

    @Test
    fun `M6_01B_02_constructor_requires_explicit_databaseOperationCoordinator_without_default`() {
        val nonSyntheticConstructors = DeviceRepositoryImpl::class.java.declaredConstructors
            .filterNot { it.isSynthetic }
        assertTrue(
            "Expected exactly one non-synthetic constructor on DeviceRepositoryImpl",
            nonSyntheticConstructors.size == 1
        )
        val primaryConstructor = nonSyntheticConstructors.single()
        assertTrue(
            "Primary constructor must require DatabaseOperationCoordinator",
            primaryConstructor.parameterTypes.contains(DatabaseOperationCoordinator::class.java)
        )
        assertFalse(
            "No constructor overload may omit DatabaseOperationCoordinator",
            nonSyntheticConstructors.any { !it.parameterTypes.contains(DatabaseOperationCoordinator::class.java) }
        )

        val defaultBridge = DeviceRepositoryImpl::class.java.declaredConstructors
            .singleOrNull { it.isSynthetic }
        assertNotNull(defaultBridge)
        val args = arrayOfNulls<Any>(defaultBridge!!.parameterTypes.size)
        args[0] = db
        args[1] = InMemoryInstallationIdentityStore { "15151515-1515-4151-8151-151515151515" }
        // Bits 2..4 represent defaulted optional parameters; bit 5 (coordinator) has no default.
        args[defaultBridge.parameterTypes.size - 2] = 0b011100 or (1 shl 5)
        try {
            defaultBridge.newInstance(*args)
            fail("Expected failure when databaseOperationCoordinator is omitted")
        } catch (e: InvocationTargetException) {
            assertTrue(
                "Expected NullPointerException for required coordinator parameter, got ${e.targetException}",
                e.targetException is NullPointerException
            )
        }
    }

    private fun isDeviceRepoSql(sqlQuery: String): Boolean {
        val upper = sqlQuery.uppercase()
        return upper.contains("REGISTERED_DEVICES") ||
            upper.contains("BUSINESSES") ||
            upper.contains("AUDIT_LOGS")
    }

    private fun queryInt(sql: String, targetDb: AppDatabase): Int {
        targetDb.openHelper.writableDatabase.query(sql).use { cursor ->
            assertTrue(cursor.moveToFirst())
            return cursor.getInt(0)
        }
    }

    private suspend fun assertThrowsMaintenanceInProgress(block: suspend () -> Unit) {
        try {
            block()
            fail("Expected DatabaseMaintenanceInProgressException")
        } catch (_: DatabaseMaintenanceInProgressException) {
            // Expected
        }
    }

    private suspend fun seedBusiness(
        status: BusinessStatus,
        targetDb: AppDatabase = db
    ): String {
        val id = UUID.randomUUID().toString()
        targetDb.businessDao().insert(
            BusinessEntity(
                id = id,
                centralBusinessId = null,
                businessName = "Zamira Wash",
                ownerName = "Nizam",
                ownerPhone = "08123456789",
                businessAddress = "Jl. Mawar",
                businessStatus = status.name,
                registrationStatus = RegistrationStatus.LOCAL_ONLY.name,
                identityVerifiedAt = null,
                businessTimezone = "Asia/Jakarta",
                createdAt = 1_735_689_500_000L,
                updatedAt = 1_735_689_500_000L
            )
        )
        return id
    }
}
