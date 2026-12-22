package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
import android.database.Cursor
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.SupportSQLiteQuery
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.ZamiraWashApplication
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMaintenancePhase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessSecuritySettingsEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.RegisteredDeviceEntity
import com.nizamkhadijah.laundrymanagement.domain.model.AutoLockDurationOption
import com.nizamkhadijah.laundrymanagement.domain.model.AutoLockSettings
import com.nizamkhadijah.laundrymanagement.domain.model.Business
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessResult
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CreateBusinessInput
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceType
import com.nizamkhadijah.laundrymanagement.domain.model.RegisteredDevice
import com.nizamkhadijah.laundrymanagement.domain.model.RegistrationStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UpdateBusinessProfileInput
import com.nizamkhadijah.laundrymanagement.domain.security.InstallationIdentityStore
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import java.util.Collections
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GroupAMaintenanceAwareRoomFlowTest {

    private lateinit var context: Context
    private lateinit var coordinator: DatabaseOperationCoordinator
    private lateinit var db: AppDatabase

    private val captureSql = AtomicBoolean(false)
    private val pauseNextSelectFlowQuery = AtomicBoolean(false)
    private val selectQueryEntered = CountDownLatch(1)
    private val allowSelectQueryFinish = CountDownLatch(1)
    private val recordedGroupASelects = Collections.synchronizedList(mutableListOf<SqlObservation>())

    data class SqlObservation(
        val sql: String,
        val activeLeases: Int,
        val phase: DatabaseMaintenancePhase
    )

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        coordinator = DatabaseOperationCoordinator(isMainThread = { false })
        val delegateFactory = FrameworkSQLiteOpenHelperFactory()
        val interceptingFactory = SupportSQLiteOpenHelper.Factory { config ->
            val delegateHelper = delegateFactory.create(config)
            object : SupportSQLiteOpenHelper by delegateHelper {
                override val writableDatabase: SupportSQLiteDatabase
                    get() = wrapDb(delegateHelper.writableDatabase)

                override val readableDatabase: SupportSQLiteDatabase
                    get() = wrapDb(delegateHelper.readableDatabase)
            }
        }
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .openHelperFactory(interceptingFactory)
            .addCallback(AppDatabase.constraintCallback)
            .allowMainThreadQueries()
            .build()
    }

    private fun wrapDb(delegate: SupportSQLiteDatabase): SupportSQLiteDatabase {
        return object : SupportSQLiteDatabase by delegate {
            override fun query(query: SupportSQLiteQuery): Cursor {
                recordAndMaybePause(query.sql)
                return delegate.query(query)
            }

            override fun query(query: String): Cursor {
                recordAndMaybePause(query)
                return delegate.query(query)
            }

            override fun query(query: String, bindArgs: Array<out Any?>): Cursor {
                recordAndMaybePause(query)
                return delegate.query(query, bindArgs)
            }

            override fun query(
                query: SupportSQLiteQuery,
                cancellationSignal: android.os.CancellationSignal?
            ): Cursor {
                recordAndMaybePause(query.sql)
                return delegate.query(query, cancellationSignal)
            }
        }
    }

    private fun recordAndMaybePause(sqlQuery: String) {
        val upper = sqlQuery.trim().uppercase()
        if (isGroupAObservedSelect(upper)) {
            if (captureSql.get()) {
                recordedGroupASelects.add(
                    SqlObservation(
                        sql = upper,
                        activeLeases = coordinator.activeOperationCount,
                        phase = coordinator.maintenanceState.value.phase
                    )
                )
            }
            if (pauseNextSelectFlowQuery.compareAndSet(true, false)) {
                selectQueryEntered.countDown()
                check(allowSelectQueryFinish.await(5, TimeUnit.SECONDS)) {
                    "Timed out waiting for SQL query gate"
                }
            }
        }
    }

    @After
    fun tearDown() {
        allowSelectQueryFinish.countDown()
        db.close()
    }

    @Test
    fun `1_and_2_all_group_A_flows_emit_normally_and_requery_under_lease_on_room_invalidation`() = runBlocking {
        withTimeout(10_000L) {
            val clock = AtomicLong(1_760_000_000_000L)
            val businessId = "biz-${UUID.randomUUID()}"
            val businessRepo = BusinessRepositoryImpl(
                businessDao = db.businessDao(),
                ioDispatcher = Dispatchers.IO,
                utcTimeProvider = { clock.addAndGet(1_000L) },
                database = db,
                databaseOperationCoordinator = coordinator
            )
            val deviceRepo = DeviceRepositoryImpl(
                database = db,
                installationIdentityStore = FixedInstallStore("install-a"),
                ioDispatcher = Dispatchers.IO,
                utcTimeProvider = { clock.addAndGet(1_000L) },
                databaseOperationCoordinator = coordinator
            )
            val securityRepo = SecuritySettingsRepositoryImpl(
                database = db,
                sessionStore = ProcessAuthSessionStore(),
                databaseOperationCoordinator = coordinator,
                ioDispatcher = Dispatchers.IO,
                utcTimeProvider = { clock.addAndGet(1_000L) }
            )

            captureSql.set(true)

            val bizValues = Collections.synchronizedList(mutableListOf<Business?>())
            val devValues = Collections.synchronizedList(mutableListOf<List<RegisteredDevice>>())
            val secValues = Collections.synchronizedList(mutableListOf<AutoLockSettings>())

            val initialBiz = CompletableDeferred<Unit>()
            val updatedBiz = CompletableDeferred<Unit>()
            val initialDev = CompletableDeferred<Unit>()
            val updatedDev = CompletableDeferred<Unit>()
            val initialSec = CompletableDeferred<Unit>()
            val updatedSec = CompletableDeferred<Unit>()

            val j1 = launch(Dispatchers.Default) {
                businessRepo.observePrimaryBusiness().collect { b ->
                    bizValues.add(b)
                    if (b == null) initialBiz.complete(Unit)
                    if (b?.businessName == "Zamira Updated") updatedBiz.complete(Unit)
                }
            }
            val j2 = launch(Dispatchers.Default) {
                deviceRepo.observeDevices(businessId).collect { list ->
                    devValues.add(list)
                    if (list.isEmpty()) initialDev.complete(Unit)
                    if (list.size == 1 && list.first().deviceName == "Kasir 1") updatedDev.complete(Unit)
                }
            }
            val j3 = launch(Dispatchers.Default) {
                securityRepo.observeAutoLockSettings(businessId).collect { settings ->
                    secValues.add(settings)
                    if (settings.idleTimeout == AutoLockDurationOption.FIVE_MINUTES) initialSec.complete(Unit)
                    if (settings.idleTimeout == AutoLockDurationOption.TEN_MINUTES) updatedSec.complete(Unit)
                }
            }

            initialBiz.await()
            initialDev.await()
            initialSec.await()
            assertEquals(3, coordinator.activeOperationCount)

            // Mutate tables via Room to trigger Room InvalidationTracker re-queries during IDLE.
            val now = clock.addAndGet(1_000L)
            db.businessDao().insert(
                BusinessEntity(
                    id = businessId,
                    centralBusinessId = null,
                    businessName = "Zamira Awal",
                    ownerName = "Nizam",
                    ownerPhone = null,
                    businessAddress = null,
                    businessStatus = BusinessStatus.ACTIVE.name,
                    registrationStatus = RegistrationStatus.LOCAL_ONLY.name,
                    identityVerifiedAt = null,
                    businessTimezone = "Asia/Jakarta",
                    createdAt = now,
                    updatedAt = now
                )
            )
            assertTrue(
                businessRepo.updatePrimaryBusinessProfile(
                    UpdateBusinessProfileInput(businessName = "Zamira Updated", ownerName = "Nizam")
                ) is BusinessResult.Success
            )
            db.registeredDeviceDao().insert(
                RegisteredDeviceEntity(
                    id = "dev-1",
                    businessId = businessId,
                    deviceName = "Kasir 1",
                    deviceType = DeviceType.PHONE.name,
                    appInstallationId = "install-1",
                    centralDeviceId = null,
                    isPrimary = 1,
                    status = DeviceStatus.ACTIVE.name,
                    registeredAt = now,
                    lastSeenAt = now
                )
            )
            db.businessSecuritySettingsDao().insertSync(
                BusinessSecuritySettingsEntity(
                    businessId = businessId,
                    idleTimeout = AutoLockDurationOption.TEN_MINUTES.name,
                    backgroundTimeout = AutoLockDurationOption.NEVER.name,
                    updatedAt = now
                )
            )

            updatedBiz.await()
            updatedDev.await()
            updatedSec.await()

            captureSql.set(false)
            assertTrue("Expected SQL re-queries on invalidation", recordedGroupASelects.size >= 6)
            assertTrue(
                "Every Room Flow query/re-query must hold active lease during IDLE: $recordedGroupASelects",
                recordedGroupASelects.all { it.activeLeases >= 1 && it.phase == DatabaseMaintenancePhase.IDLE }
            )

            j1.cancel()
            j2.cancel()
            j3.cancel()
            j1.join()
            j2.join()
            j3.join()
            assertEquals(0, coordinator.activeOperationCount)
        }
    }

    @Test
    fun `3_4_5_6_and_9_draining_waits_for_inflight_room_query_suppresses_stale_and_resubscribes_with_latest_data`() = runBlocking {
        withTimeout(10_000L) {
            val businessId = "biz-${UUID.randomUUID()}"
            val businessRepo = BusinessRepositoryImpl(
                businessDao = db.businessDao(),
                ioDispatcher = Dispatchers.IO,
                database = db,
                databaseOperationCoordinator = coordinator
            )
            val deviceRepo = DeviceRepositoryImpl(
                database = db,
                installationIdentityStore = FixedInstallStore("install-b"),
                ioDispatcher = Dispatchers.IO,
                databaseOperationCoordinator = coordinator
            )
            val securityRepo = SecuritySettingsRepositoryImpl(
                database = db,
                sessionStore = ProcessAuthSessionStore(),
                databaseOperationCoordinator = coordinator,
                ioDispatcher = Dispatchers.IO
            )

            val initialNow = 1_760_000_100_000L
            db.businessDao().insert(
                BusinessEntity(
                    id = businessId,
                    centralBusinessId = null,
                    businessName = "Sebelum Maintenance",
                    ownerName = "Nizam",
                    ownerPhone = null,
                    businessAddress = null,
                    businessStatus = BusinessStatus.ACTIVE.name,
                    registrationStatus = RegistrationStatus.LOCAL_ONLY.name,
                    identityVerifiedAt = null,
                    businessTimezone = "Asia/Jakarta",
                    createdAt = initialNow,
                    updatedAt = initialNow
                )
            )
            db.businessSecuritySettingsDao().insertSync(
                BusinessSecuritySettingsEntity(
                    businessId = businessId,
                    idleTimeout = AutoLockDurationOption.TEN_MINUTES.name,
                    backgroundTimeout = AutoLockDurationOption.FIVE_MINUTES.name,
                    updatedAt = initialNow
                )
            )

            val bizEmissions = Collections.synchronizedList(mutableListOf<String>())
            val secEmissions = Collections.synchronizedList(mutableListOf<AutoLockDurationOption>())
            val devEmissions = Collections.synchronizedList(mutableListOf<Int>())

            val initialAllReady = CountDownLatch(3)
            val afterMaintAllReady = CountDownLatch(3)

            val bizJob = launch(Dispatchers.Default) {
                businessRepo.observePrimaryBusiness().collect { b ->
                    val name = b?.businessName ?: "null"
                    bizEmissions.add(name)
                    if (name == "Sebelum Maintenance") initialAllReady.countDown()
                    if (name == "Setelah Maintenance") afterMaintAllReady.countDown()
                }
            }
            val devJob = launch(Dispatchers.Default) {
                deviceRepo.observeDevices(businessId).collect { list ->
                    devEmissions.add(list.size)
                    if (list.isEmpty()) initialAllReady.countDown()
                    if (list.size == 1) afterMaintAllReady.countDown()
                }
            }
            val secJob = launch(Dispatchers.Default) {
                securityRepo.observeAutoLockSettings(businessId).collect { s ->
                    secEmissions.add(s.idleTimeout)
                    if (s.idleTimeout == AutoLockDurationOption.TEN_MINUTES) initialAllReady.countDown()
                    if (s.idleTimeout == AutoLockDurationOption.NEVER) afterMaintAllReady.countDown()
                }
            }

            assertTrue(initialAllReady.await(5, TimeUnit.SECONDS))
            assertEquals(3, coordinator.activeOperationCount)

            // Fetch current row before arming the synchronous query pause gate, then mutate
            // businesses so Room InvalidationTracker triggers a Flow re-query that pauses mid-SQL.
            val existingBusiness = db.businessDao().getPrimaryBusiness()!!
            pauseNextSelectFlowQuery.set(true)
            db.businessDao().update(
                existingBusiness.copy(
                    businessName = "Stale Saat Draining",
                    updatedAt = initialNow + 100L
                )
            )
            assertTrue(selectQueryEntered.await(5, TimeUnit.SECONDS))

            // Request exclusive maintenance while Room Flow SQL query is actively executing!
            val maintEntered = CompletableDeferred<Unit>()
            val releaseMaint = CompletableDeferred<Unit>()
            val selectsDuringMaintenance = AtomicInteger(0)
            val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
                coordinator.withMaintenance(timeoutMillis = 5_000L) {
                    assertEquals(0, coordinator.activeOperationCount)
                    assertEquals(DatabaseMaintenancePhase.MAINTENANCE_ACTIVE, coordinator.maintenanceState.value.phase)
                    captureSql.set(true)
                    recordedGroupASelects.clear()
                    maintEntered.complete(Unit)
                    releaseMaint.await()
                    selectsDuringMaintenance.set(recordedGroupASelects.size)
                    captureSql.set(false)
                }
            }

            // Maintenance MUST stay in DRAINING and NOT enter MAINTENANCE_ACTIVE while query is still blocked!
            delay(50)
            assertEquals(DatabaseMaintenancePhase.DRAINING, coordinator.maintenanceState.value.phase)
            assertFalse(maintEntered.isCompleted)

            // Let the in-flight SQLite query finish -> Flow finishes unwinding & drops stale result -> maintenance enters!
            allowSelectQueryFinish.countDown()
            maintEntered.await()

            // Mutate all 3 tables inside maintenance using direct DB (no Flow query may fire during MAINTENANCE_ACTIVE!).
            val postNow = initialNow + 500L
            db.businessDao().update(
                existingBusiness.copy(
                    businessName = "Setelah Maintenance",
                    updatedAt = postNow
                )
            )
            db.registeredDeviceDao().insert(
                RegisteredDeviceEntity(
                    id = "dev-post-maint",
                    businessId = businessId,
                    deviceName = "Perangkat Baru",
                    deviceType = DeviceType.TABLET.name,
                    appInstallationId = "install-post",
                    centralDeviceId = null,
                    isPrimary = 1,
                    status = DeviceStatus.ACTIVE.name,
                    registeredAt = postNow,
                    lastSeenAt = postNow
                )
            )
            db.businessSecuritySettingsDao().updateSync(
                BusinessSecuritySettingsEntity(
                    businessId = businessId,
                    idleTimeout = AutoLockDurationOption.NEVER.name,
                    backgroundTimeout = AutoLockDurationOption.NEVER.name,
                    updatedAt = postNow
                )
            )

            // Verify no Group A Flow query ran while MAINTENANCE_ACTIVE was active.
            delay(50)
            releaseMaint.complete(Unit)
            maintJob.join()
            assertEquals(0, selectsDuringMaintenance.get())

            // Wait for all 3 Group A Flows to re-subscribe automatically and receive post-maintenance data.
            assertTrue(afterMaintAllReady.await(5, TimeUnit.SECONDS))
            assertFalse(
                "Stale in-flight result emitted after drain started: $bizEmissions",
                bizEmissions.contains("Stale Saat Draining")
            )
            assertEquals("Setelah Maintenance", bizEmissions.last())
            assertEquals(1, devEmissions.last())
            assertEquals(AutoLockDurationOption.NEVER, secEmissions.last())

            bizJob.cancel()
            devJob.cancel()
            secJob.cancel()
            bizJob.join()
            devJob.join()
            secJob.join()
            assertEquals(0, coordinator.activeOperationCount)
        }
    }

    @Test
    fun `7_and_8_concurrent_group_A_flows_from_appContainer_and_cancellation_release_leases_without_deadlock`() = runBlocking {
        withTimeout(10_000L) {
            val app = context as ZamiraWashApplication
            val container = app.appContainer
            val bizId = "biz-container-${UUID.randomUUID()}"

            val jobs = listOf(
                launch(Dispatchers.IO) { container.businessRepository.observePrimaryBusiness().collect {} },
                launch(Dispatchers.IO) { container.businessRepository.observePrimaryBusiness().collect {} },
                launch(Dispatchers.IO) { container.deviceRepository.observeDevices(bizId).collect {} },
                launch(Dispatchers.IO) { container.deviceRepository.observeDevices(bizId).collect {} },
                launch(Dispatchers.IO) { container.securitySettingsRepository.observeAutoLockSettings(bizId).collect {} },
                launch(Dispatchers.IO) { container.securitySettingsRepository.observeAutoLockSettings(bizId).collect {} }
            )

            // Verify reads succeed and repeated maintenance cycles never deadlock with 6 active Group A flows.
            assertEquals(AutoLockSettings(), container.securitySettingsRepository.observeAutoLockSettings(bizId).first())

            repeat(3) {
                container.databaseOperationCoordinator.withMaintenance(timeoutMillis = 5_000L) {
                    assertEquals(0, container.databaseOperationCoordinator.activeOperationCount)
                    assertEquals(
                        DatabaseMaintenancePhase.MAINTENANCE_ACTIVE,
                        container.databaseOperationCoordinator.maintenanceState.value.phase
                    )
                }
            }

            jobs.forEach { it.cancel() }
            jobs.forEach { it.join() }
            assertEquals(0, container.databaseOperationCoordinator.activeOperationCount)
            assertEquals(
                DatabaseMaintenancePhase.IDLE,
                container.databaseOperationCoordinator.maintenanceState.value.phase
            )
        }
    }

    private fun isGroupAObservedSelect(upperSql: String): Boolean {
        if (!upperSql.startsWith("SELECT")) return false
        return upperSql.contains("FROM BUSINESSES") ||
            upperSql.contains("FROM REGISTERED_DEVICES") ||
            upperSql.contains("FROM BUSINESS_SECURITY_SETTINGS")
    }

    private class FixedInstallStore(private val id: String) : InstallationIdentityStore {
        override suspend fun getOrCreateInstallationId(): String = id
    }
}
