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
import com.nizamkhadijah.laundrymanagement.data.local.entity.RegisteredDeviceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserSessionEntity
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.AuditEntityType
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceType
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptDocumentType
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptTemplateListResult
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptTemplateMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptTemplateStatus
import com.nizamkhadijah.laundrymanagement.domain.model.RegistrationStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import java.lang.reflect.InvocationTargetException
import java.util.Collections
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReceiptTemplateRepositoryCoordinatorTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun `M6_01B_05_constructor_requires_explicit_databaseOperationCoordinator_without_default`() {
        val nonSyntheticConstructors = ReceiptTemplateRepositoryImpl::class.java.declaredConstructors
            .filterNot { it.isSynthetic }
        assertEquals(
            "Expected exactly one non-synthetic constructor on ReceiptTemplateRepositoryImpl",
            1,
            nonSyntheticConstructors.size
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

        val db = createInMemoryDb()
        try {
            val defaultBridge = ReceiptTemplateRepositoryImpl::class.java.declaredConstructors
                .singleOrNull { it.isSynthetic }
            assertNotNull(defaultBridge)
            val args = arrayOfNulls<Any>(defaultBridge!!.parameterTypes.size)
            args[0] = db
            args[1] = ProcessAuthSessionStore()
            // Bits 2, 3, 4 are defaulted (ioDispatcher, utcTimeProvider, uuidGenerator); bit 5 (coordinator) is required.
            args[defaultBridge.parameterTypes.size - 2] = 0b11100 or (1 shl 5)
            try {
                defaultBridge.newInstance(*args)
                fail("Expected failure when databaseOperationCoordinator is omitted")
            } catch (e: InvocationTargetException) {
                assertTrue(
                    "Expected NullPointerException for required coordinator parameter, got ${e.targetException}",
                    e.targetException is NullPointerException
                )
            }
        } finally {
            db.close()
        }
    }

    @Test
    fun `M6_01B_05_appContainer_injects_singleton_coordinator_into_receiptTemplateRepository`() = runBlocking {
        withTimeout(10_000L) {
            val app = context as ZamiraWashApplication
            val container = app.appContainer
            container.processAuthSessionStore.markAuthenticated(
                businessId = "biz-singleton-tpl",
                userId = "owner-singleton-tpl",
                role = UserRole.OWNER
            )
            try {
                val maintEntered = CompletableDeferred<Unit>()
                val releaseMaint = CompletableDeferred<Unit>()

                val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
                    container.databaseOperationCoordinator.withMaintenance(timeoutMillis = 5_000L) {
                        maintEntered.complete(Unit)
                        releaseMaint.await()
                    }
                }
                maintEntered.await()

                val repo = container.receiptTemplateRepository
                assertThrowsMaintenanceInProgress {
                    repo.listTemplates("biz-singleton-tpl")
                }
                assertThrowsMaintenanceInProgress {
                    repo.getEffectiveTemplateVersionAt("biz-singleton-tpl", "tpl-1", 100L)
                }
                assertThrowsMaintenanceInProgress {
                    repo.createTemplate("biz-singleton-tpl", "Nota", ReceiptDocumentType.ORDER_RECEIPT, validConfigJson("A"), true)
                }
                assertThrowsMaintenanceInProgress {
                    repo.publishNewVersion("biz-singleton-tpl", "tpl-1", validConfigJson("B"))
                }
                assertThrowsMaintenanceInProgress {
                    repo.setDefaultTemplate("biz-singleton-tpl", "tpl-1")
                }
                assertThrowsMaintenanceInProgress {
                    repo.updateTemplateName("biz-singleton-tpl", "tpl-1", "Baru")
                }
                assertThrowsMaintenanceInProgress {
                    repo.setTemplateStatus("biz-singleton-tpl", "tpl-1", ReceiptTemplateStatus.INACTIVE)
                }
                assertEquals(0, container.processAuthSessionStore.activeMutationLeaseCount())

                // Same singleton gate also controls previously integrated repositories.
                assertThrowsMaintenanceInProgress {
                    container.businessRepository.hasPrimaryBusiness()
                }
                assertThrowsMaintenanceInProgress {
                    container.deviceRepository.getPrimaryActiveDevice("biz-singleton-tpl")
                }
                assertThrowsMaintenanceInProgress {
                    container.onboardingProgressRepository.getProgress()
                }
                assertThrowsMaintenanceInProgress {
                    container.auditLogRepository.getAuditLogsForCurrentBusiness("biz-singleton-tpl")
                }

                releaseMaint.complete(Unit)
                maintJob.join()
                assertEquals(
                    DatabaseMaintenancePhase.IDLE,
                    container.databaseOperationCoordinator.maintenanceState.value.phase
                )
            } finally {
                container.processAuthSessionStore.clear()
            }
        }
    }

    @Test
    fun `M6_01B_05_all_seven_operations_acquire_single_db_lease_and_release_both_leases_on_success`() = runBlocking {
        val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
        val captureEnabled = AtomicBoolean(false)
        val observedLeaseCounts = Collections.synchronizedList(mutableListOf<Pair<String, Int>>())

        val db = createInMemoryDb { sqlQuery ->
            if (captureEnabled.get() && isTemplateRepoSql(sqlQuery)) {
                observedLeaseCounts.add(sqlQuery to coordinator.activeOperationCount)
            }
        }
        try {
            val clock = AtomicLong(1_735_689_600_000L)
            val sessionStore = ProcessAuthSessionStore()
            val fixture = seedActiveFixture(db, sessionStore, now = clock.get())

            val repo = ReceiptTemplateRepositoryImpl(
                database = db,
                sessionStore = sessionStore,
                ioDispatcher = Dispatchers.IO,
                utcTimeProvider = { clock.addAndGet(1_000L) },
                databaseOperationCoordinator = coordinator
            )

            fun assertSingleLeaseRecorded(label: String) {
                assertTrue("Expected SQL queries during $label", observedLeaseCounts.isNotEmpty())
                assertTrue(
                    "Expected exactly 1 active DB lease for all SQL calls in $label, got $observedLeaseCounts",
                    observedLeaseCounts.all { it.second == 1 }
                )
                assertEquals("DB lease not released after $label", 0, coordinator.activeOperationCount)
                assertEquals("Session lease not released after $label", 0, sessionStore.activeMutationLeaseCount())
            }

            // 1. createTemplate
            observedLeaseCounts.clear()
            captureEnabled.set(true)
            val created1 = repo.createTemplate(
                businessId = fixture.businessId,
                templateName = "Template 1",
                documentType = ReceiptDocumentType.ORDER_RECEIPT,
                rawTemplateConfigJson = validConfigJson("V1"),
                setAsDefault = true
            )
            captureEnabled.set(false)
            assertTrue(created1 is ReceiptTemplateMutationResult.Success)
            val tpl1Id = (created1 as ReceiptTemplateMutationResult.Success).template.id
            assertSingleLeaseRecorded("createTemplate")

            // 2. publishNewVersion
            observedLeaseCounts.clear()
            captureEnabled.set(true)
            val v2 = repo.publishNewVersion(fixture.businessId, tpl1Id, validConfigJson("V2"))
            captureEnabled.set(false)
            assertTrue(v2 is ReceiptTemplateMutationResult.Success)
            val v2Effective = (v2 as ReceiptTemplateMutationResult.Success).version.effectiveFrom
            assertSingleLeaseRecorded("publishNewVersion")

            // 3. listTemplates
            observedLeaseCounts.clear()
            captureEnabled.set(true)
            val listRes = repo.listTemplates(fixture.businessId, ReceiptDocumentType.ORDER_RECEIPT)
            captureEnabled.set(false)
            assertTrue(listRes is ReceiptTemplateListResult.Success && listRes.templates.size == 1)
            assertSingleLeaseRecorded("listTemplates")

            // 4. getEffectiveTemplateVersionAt
            observedLeaseCounts.clear()
            captureEnabled.set(true)
            val versionAtRes = repo.getEffectiveTemplateVersionAt(fixture.businessId, tpl1Id, v2Effective)
            captureEnabled.set(false)
            assertTrue(versionAtRes is ReceiptTemplateVersionAtResult.Found && versionAtRes.version.versionNumber == 2L)
            assertSingleLeaseRecorded("getEffectiveTemplateVersionAt")

            // 5. updateTemplateName
            observedLeaseCounts.clear()
            captureEnabled.set(true)
            val renamed = repo.updateTemplateName(fixture.businessId, tpl1Id, "Template 1 Renamed")
            captureEnabled.set(false)
            assertTrue(renamed is ReceiptTemplateMutationResult.Success)
            assertSingleLeaseRecorded("updateTemplateName")

            // Create second template to allow setDefaultTemplate & setTemplateStatus transitions
            val tpl2Id = (repo.createTemplate(
                businessId = fixture.businessId,
                templateName = "Template 2",
                documentType = ReceiptDocumentType.ORDER_RECEIPT,
                rawTemplateConfigJson = validConfigJson("T2"),
                setAsDefault = false
            ) as ReceiptTemplateMutationResult.Success).template.id

            // 6. setDefaultTemplate
            observedLeaseCounts.clear()
            captureEnabled.set(true)
            val defaultRes = repo.setDefaultTemplate(fixture.businessId, tpl2Id)
            captureEnabled.set(false)
            assertTrue(defaultRes is ReceiptTemplateMutationResult.Success && defaultRes.template.isDefault)
            assertSingleLeaseRecorded("setDefaultTemplate")

            // 7. setTemplateStatus
            observedLeaseCounts.clear()
            captureEnabled.set(true)
            val statusRes = repo.setTemplateStatus(fixture.businessId, tpl1Id, ReceiptTemplateStatus.INACTIVE)
            captureEnabled.set(false)
            assertTrue(statusRes is ReceiptTemplateMutationResult.Success && statusRes.template.status == ReceiptTemplateStatus.INACTIVE)
            assertSingleLeaseRecorded("setTemplateStatus")

            assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
        } finally {
            captureEnabled.set(false)
            db.close()
        }
    }

    @Test
    fun `M6_01B_05_active_maintenance_rejects_all_seven_operations_without_sql_or_database_error_mapping`() = runBlocking {
        withTimeout(10_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val sqlCount = AtomicInteger(0)
            val trackingActive = AtomicBoolean(false)

            val db = createInMemoryDb { sqlQuery ->
                if (trackingActive.get() && isTemplateRepoSql(sqlQuery)) {
                    sqlCount.incrementAndGet()
                }
            }
            try {
                val clock = AtomicLong(1_735_689_600_000L)
                val sessionStore = ProcessAuthSessionStore()
                val fixture = seedActiveFixture(db, sessionStore, now = clock.get())
                val repo = ReceiptTemplateRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { clock.addAndGet(1_000L) },
                    databaseOperationCoordinator = coordinator
                )

                val tplId = (repo.createTemplate(
                    businessId = fixture.businessId,
                    templateName = "Existing",
                    documentType = ReceiptDocumentType.ORDER_RECEIPT,
                    rawTemplateConfigJson = validConfigJson("Seed"),
                    setAsDefault = true
                ) as ReceiptTemplateMutationResult.Success).template.id

                val maintEntered = CompletableDeferred<Unit>()
                val releaseMaint = CompletableDeferred<Unit>()
                val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
                    coordinator.withMaintenance(timeoutMillis = 5_000L) {
                        maintEntered.complete(Unit)
                        releaseMaint.await()
                    }
                }
                maintEntered.await()

                sqlCount.set(0)
                trackingActive.set(true)

                // Verify maintenance exception propagates directly (never mapped to DatabaseError).
                assertThrowsMaintenanceInProgress { repo.listTemplates(fixture.businessId) }
                assertThrowsMaintenanceInProgress { repo.getEffectiveTemplateVersionAt(fixture.businessId, tplId, clock.get()) }
                assertThrowsMaintenanceInProgress {
                    repo.createTemplate(fixture.businessId, "Blocked", ReceiptDocumentType.ORDER_RECEIPT, validConfigJson("B"), false)
                }
                assertThrowsMaintenanceInProgress {
                    repo.publishNewVersion(fixture.businessId, tplId, validConfigJson("V2"))
                }
                assertThrowsMaintenanceInProgress { repo.setDefaultTemplate(fixture.businessId, tplId) }
                assertThrowsMaintenanceInProgress { repo.updateTemplateName(fixture.businessId, tplId, "Renamed") }
                assertThrowsMaintenanceInProgress {
                    repo.setTemplateStatus(fixture.businessId, tplId, ReceiptTemplateStatus.INACTIVE)
                }

                trackingActive.set(false)
                assertEquals("Zero SQL queries must execute during maintenance rejection", 0, sqlCount.get())
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())

                releaseMaint.complete(Unit)
                maintJob.join()

                // Operations resume normally after maintenance completes.
                assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
                val afterList = repo.listTemplates(fixture.businessId)
                assertTrue(afterList is ReceiptTemplateListResult.Success && afterList.templates.size == 1)
                val afterCreate = repo.createTemplate(
                    businessId = fixture.businessId,
                    templateName = "After Maintenance",
                    documentType = ReceiptDocumentType.ORDER_RECEIPT,
                    rawTemplateConfigJson = validConfigJson("After"),
                    setAsDefault = false
                )
                assertTrue(afterCreate is ReceiptTemplateMutationResult.Success)
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
            } finally {
                trackingActive.set(false)
                db.close()
            }
        }
    }

    @Test
    fun `M6_01B_05_maintenance_drains_active_mutation_and_rejects_new_operations_without_blocking_on_writeMutex`() = runBlocking {
        withTimeout(10_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val clock = AtomicLong(1_735_689_600_000L)
            val pauseNextClock = AtomicBoolean(false)
            val clockEntered = CountDownLatch(1)
            val allowClockFinish = CountDownLatch(1)
            val sqlDuringDraining = AtomicInteger(0)
            val trackDrainingSql = AtomicBoolean(false)

            val db = createInMemoryDb { sqlQuery ->
                if (trackDrainingSql.get() && isTemplateRepoSql(sqlQuery)) {
                    sqlDuringDraining.incrementAndGet()
                }
            }
            try {
                val sessionStore = ProcessAuthSessionStore()
                val fixture = seedActiveFixture(db, sessionStore, now = clock.get())
                val repo = ReceiptTemplateRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = {
                        if (pauseNextClock.compareAndSet(true, false)) {
                            clockEntered.countDown()
                            check(allowClockFinish.await(5, TimeUnit.SECONDS)) {
                                "Timed out waiting for mutation clock gate"
                            }
                        }
                        clock.addAndGet(1_000L)
                    },
                    databaseOperationCoordinator = coordinator
                )

                val existingTplId = (repo.createTemplate(
                    businessId = fixture.businessId,
                    templateName = "Existing",
                    documentType = ReceiptDocumentType.ORDER_RECEIPT,
                    rawTemplateConfigJson = validConfigJson("Base"),
                    setAsDefault = true
                ) as ReceiptTemplateMutationResult.Success).template.id

                // Phase A: Hold active mutation inside DB lease + writeMutex + executeWithVerifiedLease + Room transaction.
                pauseNextClock.set(true)
                val activeMutation = async(Dispatchers.IO) {
                    repo.createTemplate(
                        businessId = fixture.businessId,
                        templateName = "In Flight",
                        documentType = ReceiptDocumentType.ORDER_RECEIPT,
                        rawTemplateConfigJson = validConfigJson("InFlight"),
                        setAsDefault = false
                    )
                }
                assertTrue(clockEntered.await(5, TimeUnit.SECONDS))
                assertEquals(1, coordinator.activeOperationCount)

                // Start maintenance -> must transition to DRAINING and wait for activeMutation.
                // Note: ProcessAuthSessionStore.stateLock is intentionally held by executeWithVerifiedLease
                // for the duration of the Room transaction, so do not query sessionStore while paused.
                val maintEntered = CompletableDeferred<Unit>()
                val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
                    coordinator.withMaintenance(timeoutMillis = 5_000L) {
                        assertEquals(0, coordinator.activeOperationCount)
                        maintEntered.complete(Unit)
                    }
                }
                assertEquals(DatabaseMaintenancePhase.DRAINING, coordinator.maintenanceState.value.phase)
                assertFalse(maintEntered.isCompleted)

                // Release active mutation -> finishes cleanly, then maintenance proceeds to IDLE.
                allowClockFinish.countDown()
                val activeResult = activeMutation.await()
                assertTrue(activeResult is ReceiptTemplateMutationResult.Success)
                maintEntered.await()
                maintJob.join()
                assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())

                // Phase B: Verify all 7 operations are immediately rejected with 0 SQL and 0 leaked
                // session leases while coordinator is in DRAINING (using an independent DB lease holder
                // so ProcessAuthSessionStore.stateLock is free).
                val holderEntered = CompletableDeferred<Unit>()
                val releaseHolder = CompletableDeferred<Unit>()
                val holderJob = launch(Dispatchers.IO) {
                    coordinator.withDatabaseOperation {
                        holderEntered.complete(Unit)
                        releaseHolder.await()
                    }
                }
                holderEntered.await()
                assertEquals(1, coordinator.activeOperationCount)

                val drainMaintEntered = CompletableDeferred<Unit>()
                val drainMaintJob = launch(start = CoroutineStart.UNDISPATCHED) {
                    coordinator.withMaintenance(timeoutMillis = 5_000L) {
                        assertEquals(0, coordinator.activeOperationCount)
                        drainMaintEntered.complete(Unit)
                    }
                }
                assertEquals(DatabaseMaintenancePhase.DRAINING, coordinator.maintenanceState.value.phase)
                assertFalse(drainMaintEntered.isCompleted)

                trackDrainingSql.set(true)
                assertThrowsMaintenanceInProgress { repo.listTemplates(fixture.businessId) }
                assertThrowsMaintenanceInProgress {
                    repo.getEffectiveTemplateVersionAt(fixture.businessId, existingTplId, clock.get())
                }
                assertThrowsMaintenanceInProgress {
                    repo.createTemplate(fixture.businessId, "Drain New", ReceiptDocumentType.ORDER_RECEIPT, validConfigJson("D"), false)
                }
                assertThrowsMaintenanceInProgress {
                    repo.publishNewVersion(fixture.businessId, existingTplId, validConfigJson("V2"))
                }
                assertThrowsMaintenanceInProgress { repo.setDefaultTemplate(fixture.businessId, existingTplId) }
                assertThrowsMaintenanceInProgress { repo.updateTemplateName(fixture.businessId, existingTplId, "Nope") }
                assertThrowsMaintenanceInProgress {
                    repo.setTemplateStatus(fixture.businessId, existingTplId, ReceiptTemplateStatus.INACTIVE)
                }
                trackDrainingSql.set(false)
                assertEquals("No SQL allowed from rejected ops during DRAINING", 0, sqlDuringDraining.get())
                assertEquals(1, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())

                releaseHolder.complete(Unit)
                holderJob.join()
                drainMaintEntered.await()
                drainMaintJob.join()

                assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
            } finally {
                allowClockFinish.countDown()
                trackDrainingSql.set(false)
                db.close()
            }
        }
    }

    @Test
    fun `M6_01B_05_exceptions_and_cancellation_release_all_leases_and_mutex`() = runBlocking {
        withTimeout(10_000L) {
            // 1. Closed database produces DatabaseError and releases all leases.
            val closedCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val closedSessionStore = ProcessAuthSessionStore()
            val closedDb = createInMemoryDb()
            val closedFixture = seedActiveFixture(closedDb, closedSessionStore)
            closedDb.close()

            val closedRepo = ReceiptTemplateRepositoryImpl(
                database = closedDb,
                sessionStore = closedSessionStore,
                ioDispatcher = Dispatchers.IO,
                databaseOperationCoordinator = closedCoordinator
            )

            assertTrue(closedRepo.listTemplates(closedFixture.businessId) is ReceiptTemplateListResult.DatabaseError)
            assertEquals(0, closedCoordinator.activeOperationCount)
            assertEquals(0, closedSessionStore.activeMutationLeaseCount())

            assertTrue(
                closedRepo.getEffectiveTemplateVersionAt(closedFixture.businessId, "tpl-1", 10L)
                    is ReceiptTemplateVersionAtResult.DatabaseError
            )
            assertEquals(0, closedCoordinator.activeOperationCount)
            assertEquals(0, closedSessionStore.activeMutationLeaseCount())

            assertTrue(
                closedRepo.createTemplate(
                    closedFixture.businessId,
                    "Fail",
                    ReceiptDocumentType.ORDER_RECEIPT,
                    validConfigJson("X"),
                    true
                ) is ReceiptTemplateMutationResult.DatabaseError
            )
            assertEquals(0, closedCoordinator.activeOperationCount)
            assertEquals(0, closedSessionStore.activeMutationLeaseCount())

            var closedMaintOk = false
            closedCoordinator.withMaintenance(timeoutMillis = 2_000L) { closedMaintOk = true }
            assertTrue(closedMaintOk)

            // 2. Cancellation before ioDispatcher runs releases session lease and never acquires DB lease.
            val readDispatchEntered = CompletableDeferred<Unit>()
            val pendingReadDispatch = AtomicReference<Runnable?>(null)
            val pausedReadDispatcher = object : CoroutineDispatcher() {
                override fun dispatch(context: CoroutineContext, block: Runnable) {
                    pendingReadDispatch.set(block)
                    readDispatchEntered.complete(Unit)
                }
            }
            val cancelSessionStore = ProcessAuthSessionStore()
            cancelSessionStore.markAuthenticated("biz-cancel", "owner-cancel", role = UserRole.OWNER)
            val cancelCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val cancelDb = createInMemoryDb()
            try {
                val readRepo = ReceiptTemplateRepositoryImpl(
                    database = cancelDb,
                    sessionStore = cancelSessionStore,
                    ioDispatcher = pausedReadDispatcher,
                    databaseOperationCoordinator = cancelCoordinator
                )
                val cancelledRead = launch(start = CoroutineStart.UNDISPATCHED) {
                    readRepo.listTemplates("biz-cancel")
                }
                readDispatchEntered.await()
                assertEquals(1, cancelSessionStore.activeMutationLeaseCount())
                assertEquals(0, cancelCoordinator.activeOperationCount)
                cancelledRead.cancel()
                pendingReadDispatch.get()?.run()
                cancelledRead.join()
                assertTrue(cancelledRead.isCancelled)
                assertEquals(0, cancelSessionStore.activeMutationLeaseCount())
                assertEquals(0, cancelCoordinator.activeOperationCount)

                val mutDispatchEntered = CompletableDeferred<Unit>()
                val pendingMutDispatch = AtomicReference<Runnable?>(null)
                val pausedMutDispatcher = object : CoroutineDispatcher() {
                    override fun dispatch(context: CoroutineContext, block: Runnable) {
                        pendingMutDispatch.set(block)
                        mutDispatchEntered.complete(Unit)
                    }
                }
                val mutRepo = ReceiptTemplateRepositoryImpl(
                    database = cancelDb,
                    sessionStore = cancelSessionStore,
                    ioDispatcher = pausedMutDispatcher,
                    databaseOperationCoordinator = cancelCoordinator
                )
                val cancelledMut = launch(start = CoroutineStart.UNDISPATCHED) {
                    mutRepo.createTemplate("biz-cancel", "Cancelled", ReceiptDocumentType.ORDER_RECEIPT, validConfigJson("C"), false)
                }
                mutDispatchEntered.await()
                assertEquals(1, cancelSessionStore.activeMutationLeaseCount())
                assertEquals(0, cancelCoordinator.activeOperationCount)
                cancelledMut.cancel()
                pendingMutDispatch.get()?.run()
                cancelledMut.join()
                assertTrue(cancelledMut.isCancelled)
                assertEquals(0, cancelSessionStore.activeMutationLeaseCount())
                assertEquals(0, cancelCoordinator.activeOperationCount)
            } finally {
                cancelDb.close()
            }

            // 3. Cancellation while active operation holds DB lease + writeMutex releases everything and unblocks maintenance.
            val activeCancelCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val clock = AtomicLong(1_735_689_600_000L)
            val pauseClock = AtomicBoolean(true)
            val clockEntered = CountDownLatch(1)
            val throwCancel = AtomicBoolean(false)
            val releaseClock = CountDownLatch(1)
            val activeCancelDb = createInMemoryDb()
            try {
                val sessionStore = ProcessAuthSessionStore()
                val fixture = seedActiveFixture(activeCancelDb, sessionStore, now = clock.get())
                val repo = ReceiptTemplateRepositoryImpl(
                    database = activeCancelDb,
                    sessionStore = sessionStore,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = {
                        if (pauseClock.compareAndSet(true, false)) {
                            clockEntered.countDown()
                            check(releaseClock.await(5, TimeUnit.SECONDS)) { "Timed out waiting for cancel clock gate" }
                            if (throwCancel.get()) {
                                throw CancellationException("Simulated cancellation inside active mutation")
                            }
                        }
                        clock.addAndGet(1_000L)
                    },
                    databaseOperationCoordinator = activeCancelCoordinator
                )

                val opJob = launch(Dispatchers.IO) {
                    repo.createTemplate(
                        businessId = fixture.businessId,
                        templateName = "Cancel Active",
                        documentType = ReceiptDocumentType.ORDER_RECEIPT,
                        rawTemplateConfigJson = validConfigJson("CA"),
                        setAsDefault = true
                    )
                }
                assertTrue(clockEntered.await(5, TimeUnit.SECONDS))
                assertEquals(1, activeCancelCoordinator.activeOperationCount)

                val maintEntered = CompletableDeferred<Unit>()
                val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
                    activeCancelCoordinator.withMaintenance(timeoutMillis = 5_000L) {
                        assertEquals(0, activeCancelCoordinator.activeOperationCount)
                        maintEntered.complete(Unit)
                    }
                }
                assertEquals(DatabaseMaintenancePhase.DRAINING, activeCancelCoordinator.maintenanceState.value.phase)

                throwCancel.set(true)
                opJob.cancel()
                releaseClock.countDown()
                opJob.join()
                assertTrue(opJob.isCancelled)

                maintEntered.await()
                maintJob.join()
                assertEquals(0, activeCancelCoordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
                assertEquals(DatabaseMaintenancePhase.IDLE, activeCancelCoordinator.maintenanceState.value.phase)

                // Confirm writeMutex was released too: subsequent mutation succeeds.
                val followUp = repo.createTemplate(
                    businessId = fixture.businessId,
                    templateName = "After Cancel",
                    documentType = ReceiptDocumentType.ORDER_RECEIPT,
                    rawTemplateConfigJson = validConfigJson("OK"),
                    setAsDefault = true
                )
                assertTrue(followUp is ReceiptTemplateMutationResult.Success)
            } finally {
                releaseClock.countDown()
                activeCancelDb.close()
            }
        }
    }

    @Test
    fun `M6_01B_05_business_rules_authorization_versioning_defaults_and_audit_are_preserved`() = runBlocking {
        val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
        val clock = AtomicLong(1_735_689_600_000L)
        val db = createInMemoryDb()
        try {
            val sessionStore = ProcessAuthSessionStore()
            val fixture = seedActiveFixture(db, sessionStore, now = clock.get())
            val repo = ReceiptTemplateRepositoryImpl(
                database = db,
                sessionStore = sessionStore,
                ioDispatcher = Dispatchers.IO,
                utcTimeProvider = { clock.get() },
                databaseOperationCoordinator = coordinator
            )

            // Invalid JSON rejected before acquiring DB lease.
            val invalidJson = repo.createTemplate(
                businessId = fixture.businessId,
                templateName = "Bad JSON",
                documentType = ReceiptDocumentType.ORDER_RECEIPT,
                rawTemplateConfigJson = "{not-json",
                setAsDefault = true
            )
            assertTrue(invalidJson is ReceiptTemplateMutationResult.ValidationError)
            assertEquals(0, coordinator.activeOperationCount)
            assertEquals(0, sessionStore.activeMutationLeaseCount())

            // Create first template -> auto-promoted to default with version 1.
            val t1Time = clock.addAndGet(1_000L)
            val t1Res = repo.createTemplate(
                businessId = fixture.businessId,
                templateName = "Nota Utama",
                documentType = ReceiptDocumentType.ORDER_RECEIPT,
                rawTemplateConfigJson = validConfigJson("Header 1"),
                setAsDefault = false
            ) as ReceiptTemplateMutationResult.Success
            assertTrue(t1Res.template.isDefault)
            assertEquals(1L, t1Res.version.versionNumber)
            assertEquals(t1Time, t1Res.version.effectiveFrom)

            // Non-monotonic effectiveFrom rejected.
            val sameTimeVersion = repo.publishNewVersion(fixture.businessId, t1Res.template.id, validConfigJson("Header 2"))
            assertTrue(sameTimeVersion is ReceiptTemplateMutationResult.ValidationError)

            // Publish version 2 with newer timestamp.
            val t2Time = clock.addAndGet(1_000L)
            val v2Res = repo.publishNewVersion(
                fixture.businessId,
                t1Res.template.id,
                validConfigJson("Header 2")
            ) as ReceiptTemplateMutationResult.Success
            assertEquals(2L, v2Res.version.versionNumber)
            assertEquals(t2Time, v2Res.version.effectiveFrom)

            // Historical effective version lookup returns v1 before t2Time and v2 at t2Time.
            val atV1 = repo.getEffectiveTemplateVersionAt(fixture.businessId, t1Res.template.id, t1Time)
            assertTrue(atV1 is ReceiptTemplateVersionAtResult.Found && atV1.version.versionNumber == 1L)
            val atV2 = repo.getEffectiveTemplateVersionAt(fixture.businessId, t1Res.template.id, t2Time)
            assertTrue(atV2 is ReceiptTemplateVersionAtResult.Found && atV2.version.versionNumber == 2L)

            // Cannot deactivate the last active template.
            assertTrue(
                repo.setTemplateStatus(
                    fixture.businessId,
                    t1Res.template.id,
                    ReceiptTemplateStatus.INACTIVE
                ) is ReceiptTemplateMutationResult.LastActiveTemplateCannotBeDeactivated
            )

            // Create second template, switch default, rename, and deactivate first template.
            clock.addAndGet(1_000L)
            val t2Res = repo.createTemplate(
                businessId = fixture.businessId,
                templateName = "Nota Kedua",
                documentType = ReceiptDocumentType.ORDER_RECEIPT,
                rawTemplateConfigJson = validConfigJson("Header T2"),
                setAsDefault = false
            ) as ReceiptTemplateMutationResult.Success
            assertFalse(t2Res.template.isDefault)

            clock.addAndGet(1_000L)
            val promoted = repo.setDefaultTemplate(fixture.businessId, t2Res.template.id) as ReceiptTemplateMutationResult.Success
            assertTrue(promoted.template.isDefault)

            clock.addAndGet(1_000L)
            val renamed = repo.updateTemplateName(fixture.businessId, t2Res.template.id, "Nota Kedua Baru") as ReceiptTemplateMutationResult.Success
            assertEquals("Nota Kedua Baru", renamed.template.templateName)

            clock.addAndGet(1_000L)
            val deactivated = repo.setTemplateStatus(
                fixture.businessId,
                t1Res.template.id,
                ReceiptTemplateStatus.INACTIVE
            ) as ReceiptTemplateMutationResult.Success
            assertEquals(ReceiptTemplateStatus.INACTIVE, deactivated.template.status)

            // Audit logs recorded atomically for all 5 mutation types with deviceId.
            val logs = db.auditLogDao().getByBusinessId(fixture.businessId, limit = 50)
            val actions = logs.map { it.action }
            assertTrue(actions.contains(AuditAction.RECEIPT_TEMPLATE_CREATED))
            assertTrue(actions.contains(AuditAction.RECEIPT_TEMPLATE_VERSION_PUBLISHED))
            assertTrue(actions.contains(AuditAction.RECEIPT_TEMPLATE_UPDATED))
            assertTrue(actions.contains(AuditAction.RECEIPT_TEMPLATE_STATUS_CHANGED))
            assertTrue(logs.all { it.deviceId == fixture.deviceId })
            assertTrue(logs.any { it.entityType == AuditEntityType.RECEIPT_TEMPLATE_VERSION })

            // Employee can read templates & effective version, but cannot perform mutations.
            sessionStore.markAuthenticated(
                businessId = fixture.businessId,
                userId = fixture.employeeId,
                role = UserRole.EMPLOYEE,
                userSessionId = fixture.employeeSessionId,
                deviceId = fixture.employeeDeviceId
            )
            assertTrue(repo.listTemplates(fixture.businessId) is ReceiptTemplateListResult.Success)
            assertTrue(
                repo.getEffectiveTemplateVersionAt(fixture.businessId, t1Res.template.id, t2Time)
                    is ReceiptTemplateVersionAtResult.Found
            )
            assertTrue(
                repo.createTemplate(fixture.businessId, "Emp", ReceiptDocumentType.ORDER_RECEIPT, validConfigJson("E"), false)
                    is ReceiptTemplateMutationResult.ActorNotActiveOwner
            )
            assertTrue(
                repo.publishNewVersion(fixture.businessId, t2Res.template.id, validConfigJson("E2"))
                    is ReceiptTemplateMutationResult.ActorNotActiveOwner
            )
            assertTrue(
                repo.setDefaultTemplate(fixture.businessId, t2Res.template.id)
                    is ReceiptTemplateMutationResult.ActorNotActiveOwner
            )
            assertTrue(
                repo.updateTemplateName(fixture.businessId, t2Res.template.id, "Nope")
                    is ReceiptTemplateMutationResult.ActorNotActiveOwner
            )
            assertTrue(
                repo.setTemplateStatus(fixture.businessId, t2Res.template.id, ReceiptTemplateStatus.INACTIVE)
                    is ReceiptTemplateMutationResult.ActorNotActiveOwner
            )

            // Locked bound session rejected.
            db.userSessionDao().lockActiveSessionSync(
                sessionId = fixture.employeeSessionId,
                businessId = fixture.businessId,
                lockedAt = clock.get()
            )
            assertTrue(repo.listTemplates(fixture.businessId) is ReceiptTemplateListResult.InvalidSession)

            // Suspended business rejected.
            sessionStore.markAuthenticated(
                businessId = fixture.businessId,
                userId = fixture.ownerId,
                role = UserRole.OWNER,
                userSessionId = fixture.ownerSessionId,
                deviceId = fixture.deviceId
            )
            db.openHelper.writableDatabase.execSQL(
                "UPDATE businesses SET business_status = ? WHERE id = ?",
                arrayOf<Any?>(BusinessStatus.SUSPENDED.name, fixture.businessId)
            )
            assertTrue(repo.listTemplates(fixture.businessId) is ReceiptTemplateListResult.InvalidSession)

            // Tenant mismatch when business is active.
            db.openHelper.writableDatabase.execSQL(
                "UPDATE businesses SET business_status = ? WHERE id = ?",
                arrayOf<Any?>(BusinessStatus.ACTIVE.name, fixture.businessId)
            )
            assertTrue(repo.listTemplates("other-business-id") is ReceiptTemplateListResult.TenantMismatch)

            // Unauthenticated session rejected.
            sessionStore.clear()
            assertTrue(repo.listTemplates(fixture.businessId) is ReceiptTemplateListResult.UnauthenticatedSession)

            assertEquals(0, coordinator.activeOperationCount)
            assertEquals(0, sessionStore.activeMutationLeaseCount())
        } finally {
            db.close()
        }
    }

    private data class SeededFixture(
        val businessId: String,
        val ownerId: String,
        val employeeId: String,
        val deviceId: String,
        val employeeDeviceId: String,
        val ownerSessionId: String,
        val employeeSessionId: String
    )

    private suspend fun seedActiveFixture(
        db: AppDatabase,
        sessionStore: ProcessAuthSessionStore,
        now: Long = 1_735_689_600_000L
    ): SeededFixture {
        val businessId = "biz-${UUID.randomUUID()}"
        val ownerId = "owner-${UUID.randomUUID()}"
        val employeeId = "emp-${UUID.randomUUID()}"
        val deviceId = "dev-owner-${UUID.randomUUID()}"
        val employeeDeviceId = "dev-emp-${UUID.randomUUID()}"
        val ownerSessionId = "sess-owner-${UUID.randomUUID()}"
        val employeeSessionId = "sess-emp-${UUID.randomUUID()}"

        db.businessDao().insert(
            BusinessEntity(
                id = businessId,
                centralBusinessId = null,
                businessName = "Zamira Wash",
                ownerName = "Pemilik",
                ownerPhone = "081234567890",
                businessAddress = "Jl. Mawar No. 1",
                businessStatus = BusinessStatus.ACTIVE.name,
                registrationStatus = RegistrationStatus.LOCAL_ONLY.name,
                identityVerifiedAt = null,
                businessTimezone = "Asia/Jakarta",
                createdAt = now,
                updatedAt = now
            )
        )
        db.userDao().insert(
            UserEntity(
                id = ownerId,
                businessId = businessId,
                displayName = "Pemilik",
                phone = "081200000001",
                role = UserRole.OWNER.name,
                pinHash = "hash-owner",
                pinSalt = "salt-owner",
                status = UserStatus.ACTIVE.name,
                createdAt = now,
                lastLoginAt = now,
                mustChangePin = 0
            )
        )
        db.userDao().insert(
            UserEntity(
                id = employeeId,
                businessId = businessId,
                displayName = "Kasir",
                phone = "081200000002",
                role = UserRole.EMPLOYEE.name,
                pinHash = "hash-emp",
                pinSalt = "salt-emp",
                status = UserStatus.ACTIVE.name,
                createdAt = now,
                lastLoginAt = now,
                mustChangePin = 0
            )
        )
        db.registeredDeviceDao().insertSync(
            RegisteredDeviceEntity(
                id = deviceId,
                businessId = businessId,
                deviceName = "Perangkat Kasir",
                deviceType = DeviceType.PHONE.name,
                appInstallationId = UUID.randomUUID().toString(),
                centralDeviceId = null,
                isPrimary = 1,
                status = DeviceStatus.ACTIVE.name,
                registeredAt = now,
                lastSeenAt = now
            )
        )
        db.registeredDeviceDao().insertSync(
            RegisteredDeviceEntity(
                id = employeeDeviceId,
                businessId = businessId,
                deviceName = "Perangkat Kasir Cadangan",
                deviceType = DeviceType.PHONE.name,
                appInstallationId = UUID.randomUUID().toString(),
                centralDeviceId = null,
                isPrimary = 0,
                status = DeviceStatus.ACTIVE.name,
                registeredAt = now,
                lastSeenAt = now
            )
        )
        db.userSessionDao().insertSync(
            UserSessionEntity(
                id = ownerSessionId,
                businessId = businessId,
                userId = ownerId,
                deviceId = deviceId,
                startedAt = now,
                lastActivityAt = now,
                lockedAt = null,
                endedAt = null,
                status = UserSessionStatus.ACTIVE.name
            )
        )
        db.userSessionDao().insertSync(
            UserSessionEntity(
                id = employeeSessionId,
                businessId = businessId,
                userId = employeeId,
                deviceId = employeeDeviceId,
                startedAt = now,
                lastActivityAt = now,
                lockedAt = null,
                endedAt = null,
                status = UserSessionStatus.ACTIVE.name
            )
        )
        sessionStore.markAuthenticated(
            businessId = businessId,
            userId = ownerId,
            role = UserRole.OWNER,
            userSessionId = ownerSessionId,
            deviceId = deviceId
        )
        return SeededFixture(businessId, ownerId, employeeId, deviceId, employeeDeviceId, ownerSessionId, employeeSessionId)
    }

    private fun validConfigJson(headerText: String): String = """
        {
          "schema_version": 1,
          "paper_width_mm": 58,
          "layout": {
            "show_business_name": true,
            "show_business_address": true,
            "show_business_phone": true,
            "show_customer_name": true,
            "show_customer_phone": false,
            "show_cashier_name": true,
            "show_item_details": true,
            "show_price_breakdown": true,
            "show_payment_summary": false,
            "show_payment_method": false,
            "show_notes": true
          },
          "header_text": "$headerText",
          "footer_text": "Terima kasih"
        }
    """.trimIndent()

    private fun createInMemoryDb(onSql: ((String) -> Unit)? = null): AppDatabase {
        val builder = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .addCallback(AppDatabase.constraintCallback)
            .allowMainThreadQueries()
        if (onSql != null) {
            builder.setQueryCallback(
                { sqlQuery, _ -> onSql(sqlQuery) },
                Executor { it.run() }
            )
        }
        return builder.build()
    }

    private fun isTemplateRepoSql(sqlQuery: String): Boolean {
        val upper = sqlQuery.uppercase()
        return upper.contains("RECEIPT_TEMPLATES") ||
            upper.contains("RECEIPT_TEMPLATE_VERSIONS") ||
            upper.contains("AUDIT_LOGS") ||
            upper.contains("BUSINESSES") ||
            upper.contains("USERS") ||
            upper.contains("USER_SESSIONS") ||
            upper.contains("REGISTERED_DEVICES")
    }

    private suspend fun assertThrowsMaintenanceInProgress(block: suspend () -> Unit) {
        try {
            block()
            fail("Expected DatabaseMaintenanceInProgressException")
        } catch (_: DatabaseMaintenanceInProgressException) {
            // Expected
        }
    }
}
