package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
import android.net.Uri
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
import com.nizamkhadijah.laundrymanagement.domain.attachment.AttachmentOperationCoordinator
import com.nizamkhadijah.laundrymanagement.domain.attachment.AttachmentStorageManager
import com.nizamkhadijah.laundrymanagement.domain.model.AttachmentAccessResult
import com.nizamkhadijah.laundrymanagement.domain.model.AttachmentImportResult
import com.nizamkhadijah.laundrymanagement.domain.model.AttachmentStatus
import com.nizamkhadijah.laundrymanagement.domain.model.AttachmentStatusMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.AttachmentType
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.AuditEntityType
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceType
import com.nizamkhadijah.laundrymanagement.domain.model.RegistrationStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.lang.reflect.InvocationTargetException
import java.security.MessageDigest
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
import org.junit.After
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
class AttachmentRepositoryCoordinatorTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        val app = context as ZamiraWashApplication
        app.appContainer.processAuthSessionStore.clear()
    }

    @Test
    fun `M6_01B_18_constructor_requires_explicit_databaseOperationCoordinator_without_default`() {
        val nonSyntheticConstructors = AttachmentRepositoryImpl::class.java.declaredConstructors
            .filterNot { it.isSynthetic }
        assertEquals(
            "Expected exactly one non-synthetic constructor on AttachmentRepositoryImpl",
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

        val syntheticBridge = AttachmentRepositoryImpl::class.java.declaredConstructors
            .singleOrNull { it.isSynthetic }
        assertNotNull("Expected synthetic \$default constructor bridge", syntheticBridge)

        val db = createInMemoryDb()
        val managedRoot = File(context.cacheDir, "att_ctor_test_${UUID.randomUUID()}")
        try {
            val params = syntheticBridge!!.parameterTypes
            val coordinatorIndex = params.indexOf(DatabaseOperationCoordinator::class.java)
            assertTrue("Synthetic bridge must include DatabaseOperationCoordinator", coordinatorIndex >= 0)
            val args = arrayOfNulls<Any>(params.size)
            args[0] = db
            args[1] = ProcessAuthSessionStore()
            args[2] = AttachmentStorageManager(managedRoot)
            args[3] = context.contentResolver
            // Omit coordinator (bit at coordinatorIndex) while allowing defaulted trailing params.
            var mask = 0
            for (i in (coordinatorIndex + 1) until (params.size - 2)) {
                mask = mask or (1 shl i)
            }
            args[params.size - 2] = mask
            try {
                syntheticBridge.newInstance(*args)
                fail("Expected NullPointerException when databaseOperationCoordinator is omitted")
            } catch (e: InvocationTargetException) {
                assertTrue(
                    "Expected NullPointerException for omitted coordinator, got ${e.targetException}",
                    e.targetException is NullPointerException
                )
            }
        } finally {
            db.close()
            managedRoot.deleteRecursively()
        }
    }

    @Test
    fun `M6_01B_18_appContainer_injects_singleton_coordinator_into_attachmentRepository`() = runBlocking {
        withTimeout(15_000L) {
            val app = context as ZamiraWashApplication
            val container = app.appContainer
            container.processAuthSessionStore.markAuthenticated(
                businessId = "biz-singleton-att",
                userId = "owner-singleton-att",
                role = UserRole.OWNER
            )
            val sourceFile = File(context.cacheDir, "att_singleton_${UUID.randomUUID()}.pdf")
            sourceFile.writeBytes("PDF".toByteArray())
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

                val repo = container.attachmentRepository
                assertThrowsMaintenanceInProgress {
                    repo.importFromUri(
                        businessId = "biz-singleton-att",
                        uri = Uri.fromFile(sourceFile),
                        fileName = "nota.pdf",
                        mimeType = "application/pdf",
                        attachmentType = AttachmentType.DOCUMENT
                    )
                }
                assertThrowsMaintenanceInProgress {
                    repo.importFromStream(
                        businessId = "biz-singleton-att",
                        fileName = "nota.pdf",
                        mimeType = "application/pdf",
                        attachmentType = AttachmentType.DOCUMENT,
                        openStream = { ByteArrayInputStream("PDF".toByteArray()) }
                    )
                }
                assertThrowsMaintenanceInProgress {
                    repo.openVerifiedAttachment("biz-singleton-att", "att-1")
                }
                assertThrowsMaintenanceInProgress {
                    repo.markAttachmentDeleted("biz-singleton-att", "att-1")
                }
                assertEquals(0, container.processAuthSessionStore.activeMutationLeaseCount())

                // Same singleton coordinator gates previously integrated repositories
                assertThrowsMaintenanceInProgress { container.businessRepository.hasPrimaryBusiness() }
                assertThrowsMaintenanceInProgress { container.receiptTemplateRepository.listTemplates("biz-singleton-att") }
                assertThrowsMaintenanceInProgress { container.receiptDocumentRepository.listOrderReceipts("biz-singleton-att", "ord-1") }

                releaseMaint.complete(Unit)
                maintJob.join()
                assertEquals(
                    DatabaseMaintenancePhase.IDLE,
                    container.databaseOperationCoordinator.maintenanceState.value.phase
                )
            } finally {
                container.processAuthSessionStore.clear()
                sourceFile.delete()
            }
        }
    }

    @Test
    fun `M6_01B_18_sql_runs_under_db_lease_and_db_lease_is_not_held_during_file_io_or_hashing`() = runBlocking {
        withTimeout(15_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val captureSql = AtomicBoolean(false)
            val observedLeaseCounts = Collections.synchronizedList(mutableListOf<Pair<String, Int>>())
            val observedDuringIo = Collections.synchronizedList(mutableListOf<Int>())
            val managedRoot = File(context.filesDir, "att_lease_boundary_${UUID.randomUUID()}")
            val sourceFile = File(context.cacheDir, "att_uri_${UUID.randomUUID()}.pdf")

            val db = createInMemoryDb { sqlQuery ->
                if (captureSql.get() && isAttachmentRepoSql(sqlQuery)) {
                    observedLeaseCounts.add(sqlQuery to coordinator.activeOperationCount)
                }
            }
            try {
                val clock = AtomicLong(1_760_800_000_000L)
                val sessionStore = ProcessAuthSessionStore()
                val fixture = seedActiveFixture(db, sessionStore, now = clock.get())
                val storageManager = AttachmentStorageManager(
                    managedRootDir = managedRoot,
                    copyChunkObserver = {
                        observedDuringIo.add(coordinator.activeOperationCount)
                    }
                )
                val repo = AttachmentRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    storageManager = storageManager,
                    contentResolver = context.contentResolver,
                    databaseOperationCoordinator = coordinator,
                    attachmentOperationCoordinator = AttachmentOperationCoordinator(),
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { clock.addAndGet(1_000L) }
                )

                fun assertAllSqlUnderLease(label: String) {
                    assertTrue("Expected SQL queries during $label", observedLeaseCounts.isNotEmpty())
                    assertTrue(
                        "All SQL in $label must run with activeOperationCount == 1, got $observedLeaseCounts",
                        observedLeaseCounts.all { it.second == 1 }
                    )
                    assertEquals("DB lease not released after $label", 0, coordinator.activeOperationCount)
                    assertEquals("Session lease not released after $label", 0, sessionStore.activeMutationLeaseCount())
                }

                // 1. importFromStream: DB lease must be 0 during openStream & chunk copy/hashing, 1 during SQL
                val streamBytes = "Stream payload bytes for SHA-256".toByteArray()
                observedLeaseCounts.clear()
                observedDuringIo.clear()
                captureSql.set(true)
                val streamRes = repo.importFromStream(
                    businessId = fixture.businessId,
                    fileName = "stream.pdf",
                    mimeType = "application/pdf",
                    attachmentType = AttachmentType.DOCUMENT,
                    expectedSha256 = sha256Hex(streamBytes),
                    openStream = {
                        observedDuringIo.add(coordinator.activeOperationCount)
                        ByteArrayInputStream(streamBytes)
                    }
                )
                captureSql.set(false)
                assertTrue(streamRes is AttachmentImportResult.Success)
                assertTrue("Expected file I/O observations", observedDuringIo.isNotEmpty())
                assertTrue(
                    "DB lease MUST NOT be held during SAF stream open or copy/hashing, got $observedDuringIo",
                    observedDuringIo.all { it == 0 }
                )
                assertAllSqlUnderLease("importFromStream")

                // 2. importFromUri
                val uriBytes = "URI payload bytes".toByteArray()
                sourceFile.writeBytes(uriBytes)
                observedLeaseCounts.clear()
                observedDuringIo.clear()
                captureSql.set(true)
                val uriRes = repo.importFromUri(
                    businessId = fixture.businessId,
                    uri = Uri.fromFile(sourceFile),
                    fileName = "uri.pdf",
                    mimeType = "application/pdf",
                    attachmentType = AttachmentType.PAYMENT_PROOF,
                    expectedSha256 = sha256Hex(uriBytes)
                )
                captureSql.set(false)
                assertTrue(uriRes is AttachmentImportResult.Success)
                val importedUri = (uriRes as AttachmentImportResult.Success).attachment
                assertTrue(observedDuringIo.isNotEmpty() && observedDuringIo.all { it == 0 })
                assertAllSqlUnderLease("importFromUri")

                // 3. openVerifiedAttachment (valid file)
                observedLeaseCounts.clear()
                captureSql.set(true)
                val openValid = repo.openVerifiedAttachment(fixture.businessId, importedUri.id)
                captureSql.set(false)
                assertTrue(openValid is AttachmentAccessResult.ValidFile)
                assertAllSqlUnderLease("openVerifiedAttachment(valid)")

                // 4. openVerifiedAttachment (corrupted file -> ACTIVE -> MISSING)
                (openValid as AttachmentAccessResult.ValidFile).file.writeBytes("CORRUPTED".toByteArray())
                observedLeaseCounts.clear()
                captureSql.set(true)
                val openCorrupted = repo.openVerifiedAttachment(fixture.businessId, importedUri.id)
                captureSql.set(false)
                assertTrue(openCorrupted is AttachmentAccessResult.MissingOrCorruptedFile)
                assertEquals(
                    AttachmentStatus.MISSING,
                    (openCorrupted as AttachmentAccessResult.MissingOrCorruptedFile).attachment.status
                )
                assertAllSqlUnderLease("openVerifiedAttachment(corrupted->MISSING)")

                // 5. markAttachmentDeleted
                val streamAtt = (streamRes as AttachmentImportResult.Success).attachment
                observedLeaseCounts.clear()
                captureSql.set(true)
                val deletedRes = repo.markAttachmentDeleted(fixture.businessId, streamAtt.id)
                captureSql.set(false)
                assertTrue(deletedRes is AttachmentStatusMutationResult.Success)
                assertAllSqlUnderLease("markAttachmentDeleted")
            } finally {
                captureSql.set(false)
                db.close()
                managedRoot.deleteRecursively()
                sourceFile.delete()
            }
        }
    }

    @Test
    fun `M6_01B_18_active_maintenance_rejects_all_operations_without_sql_or_file_leak`() = runBlocking {
        withTimeout(15_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val sqlCount = AtomicInteger(0)
            val trackingActive = AtomicBoolean(false)
            val managedRoot = File(context.filesDir, "att_maint_reject_${UUID.randomUUID()}")
            val sourceFile = File(context.cacheDir, "att_maint_src_${UUID.randomUUID()}.pdf")
            sourceFile.writeBytes("Maintain test".toByteArray())

            val db = createInMemoryDb { sqlQuery ->
                if (trackingActive.get() && isAttachmentRepoSql(sqlQuery)) {
                    sqlCount.incrementAndGet()
                }
            }
            try {
                val clock = AtomicLong(1_760_800_000_000L)
                val sessionStore = ProcessAuthSessionStore()
                val fixture = seedActiveFixture(db, sessionStore, now = clock.get())
                val storageManager = AttachmentStorageManager(managedRoot)
                val repo = AttachmentRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    storageManager = storageManager,
                    contentResolver = context.contentResolver,
                    databaseOperationCoordinator = coordinator,
                    attachmentOperationCoordinator = AttachmentOperationCoordinator(),
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { clock.addAndGet(1_000L) }
                )

                val seeded = (repo.importFromStream(
                    businessId = fixture.businessId,
                    fileName = "existing.pdf",
                    mimeType = "application/pdf",
                    attachmentType = AttachmentType.DOCUMENT,
                    openStream = { ByteArrayInputStream("existing".toByteArray()) }
                ) as AttachmentImportResult.Success).attachment

                val maintEntered = CompletableDeferred<Unit>()
                val releaseMaint = CompletableDeferred<Unit>()
                val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
                    coordinator.withMaintenance(timeoutMillis = 5_000L) {
                        maintEntered.complete(Unit)
                        releaseMaint.await()
                    }
                }
                maintEntered.await()

                val streamOpenedDuringMaint = AtomicBoolean(false)
                sqlCount.set(0)
                trackingActive.set(true)

                assertThrowsMaintenanceInProgress {
                    repo.importFromUri(
                        businessId = fixture.businessId,
                        uri = Uri.fromFile(sourceFile),
                        fileName = "blocked.pdf",
                        mimeType = "application/pdf",
                        attachmentType = AttachmentType.DOCUMENT
                    )
                }
                assertThrowsMaintenanceInProgress {
                    repo.importFromStream(
                        businessId = fixture.businessId,
                        fileName = "blocked2.pdf",
                        mimeType = "application/pdf",
                        attachmentType = AttachmentType.DOCUMENT,
                        openStream = {
                            streamOpenedDuringMaint.set(true)
                            ByteArrayInputStream("blocked".toByteArray())
                        }
                    )
                }
                assertThrowsMaintenanceInProgress {
                    repo.openVerifiedAttachment(fixture.businessId, seeded.id)
                }
                assertThrowsMaintenanceInProgress {
                    repo.markAttachmentDeleted(fixture.businessId, seeded.id)
                }

                trackingActive.set(false)
                assertFalse("SAF stream must not be opened when maintenance blocks precheck", streamOpenedDuringMaint.get())
                assertEquals("Zero SQL queries must execute during maintenance rejection", 0, sqlCount.get())
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())

                releaseMaint.complete(Unit)
                maintJob.join()

                // Operations resume normally once maintenance finishes.
                assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
                val openedAfter = repo.openVerifiedAttachment(fixture.businessId, seeded.id)
                assertTrue(openedAfter is AttachmentAccessResult.ValidFile)
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
            } finally {
                trackingActive.set(false)
                db.close()
                managedRoot.deleteRecursively()
                sourceFile.delete()
            }
        }
    }

    @Test
    fun `M6_01B_18_maintenance_drains_inflight_db_operation_and_does_not_block_on_stream_copy`() = runBlocking {
        withTimeout(15_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val clock = AtomicLong(1_760_800_000_000L)
            val managedRoot = File(context.filesDir, "att_drain_${UUID.randomUUID()}")
            val db = createInMemoryDb()

            try {
                val sessionStore = ProcessAuthSessionStore()
                val fixture = seedActiveFixture(db, sessionStore, now = clock.get())
                val storageManager = AttachmentStorageManager(managedRoot)

                // Part A: Maintenance waits (DRAINING) for an in-flight DB write (Phase C inside Room tx).
                val pauseClock = AtomicBoolean(true)
                val insertEntered = CountDownLatch(1)
                val releaseInsert = CountDownLatch(1)
                val drainingRepo = AttachmentRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    storageManager = storageManager,
                    contentResolver = context.contentResolver,
                    databaseOperationCoordinator = coordinator,
                    attachmentOperationCoordinator = AttachmentOperationCoordinator(),
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = {
                        if (pauseClock.compareAndSet(true, false)) {
                            insertEntered.countDown()
                            check(releaseInsert.await(5, TimeUnit.SECONDS)) {
                                "Timed out waiting for Phase C clock gate"
                            }
                        }
                        clock.addAndGet(1_000L)
                    }
                )

                val inFlightImport = async(Dispatchers.IO) {
                    drainingRepo.importFromStream(
                        businessId = fixture.businessId,
                        fileName = "inflight.pdf",
                        mimeType = "application/pdf",
                        attachmentType = AttachmentType.DOCUMENT,
                        openStream = { ByteArrayInputStream("inflight-bytes".toByteArray()) }
                    )
                }
                assertTrue(insertEntered.await(5, TimeUnit.SECONDS))
                assertEquals(1, coordinator.activeOperationCount)

                val maintEntered = CompletableDeferred<Unit>()
                val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
                    coordinator.withMaintenance(timeoutMillis = 5_000L) {
                        assertEquals(0, coordinator.activeOperationCount)
                        maintEntered.complete(Unit)
                    }
                }
                assertEquals(DatabaseMaintenancePhase.DRAINING, coordinator.maintenanceState.value.phase)
                assertFalse(maintEntered.isCompleted)

                releaseInsert.countDown()
                val inFlightResult = inFlightImport.await()
                assertTrue(inFlightResult is AttachmentImportResult.Success)
                val seededId = (inFlightResult as AttachmentImportResult.Success).attachment.id
                maintEntered.await()
                maintJob.join()
                assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)

                // Part B: Verify all operations are immediately rejected during DRAINING when another
                // DB operation holds a lease (without holding ProcessAuthSessionStore.stateLock).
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

                assertThrowsMaintenanceInProgress {
                    drainingRepo.importFromStream(
                        businessId = fixture.businessId,
                        fileName = "drain-blocked.pdf",
                        mimeType = "application/pdf",
                        attachmentType = AttachmentType.DOCUMENT,
                        openStream = { ByteArrayInputStream("blocked".toByteArray()) }
                    )
                }
                assertThrowsMaintenanceInProgress {
                    drainingRepo.openVerifiedAttachment(fixture.businessId, seededId)
                }
                assertThrowsMaintenanceInProgress {
                    drainingRepo.markAttachmentDeleted(fixture.businessId, seededId)
                }
                assertEquals(0, sessionStore.activeMutationLeaseCount())

                releaseHolder.complete(Unit)
                holderJob.join()
                drainMaintEntered.await()
                drainMaintJob.join()
                assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)

                // Part C: Maintenance does NOT wait on slow SAF stream copy (no DB lease held during I/O),
                // and Phase C rejects + cleans up staged file if maintenance becomes active during copy.
                val streamEntered = CountDownLatch(1)
                val releaseStream = CountDownLatch(1)
                val phaseCMaintEntered = CompletableDeferred<Unit>()
                val releasePhaseCMaint = CompletableDeferred<Unit>()
                val ioImport = async(Dispatchers.IO) {
                    runCatching {
                        drainingRepo.importFromStream(
                            businessId = fixture.businessId,
                            fileName = "slow-saf.pdf",
                            mimeType = "application/pdf",
                            attachmentType = AttachmentType.PAYMENT_PROOF,
                            openStream = {
                                streamEntered.countDown()
                                check(releaseStream.await(5, TimeUnit.SECONDS)) {
                                    "Timed out waiting for stream gate"
                                }
                                ByteArrayInputStream("slow-saf-payload".toByteArray())
                            }
                        )
                    }
                }
                assertTrue(streamEntered.await(5, TimeUnit.SECONDS))
                assertEquals("No DB lease may be held during SAF stream copy", 0, coordinator.activeOperationCount)

                // Maintenance enters MAINTENANCE_ACTIVE immediately without waiting for releaseStream!
                val phaseCMaintJob = launch(start = CoroutineStart.UNDISPATCHED) {
                    coordinator.withMaintenance(timeoutMillis = 5_000L) {
                        phaseCMaintEntered.complete(Unit)
                        releasePhaseCMaint.await()
                    }
                }
                phaseCMaintEntered.await()
                assertEquals(DatabaseMaintenancePhase.MAINTENANCE_ACTIVE, coordinator.maintenanceState.value.phase)

                // Let SAF stream finish while maintenance is still active -> Phase C rejects & cleans up file!
                releaseStream.countDown()
                val ioImportOutcome = ioImport.await()
                assertTrue(
                    "Expected DatabaseMaintenanceInProgressException, got $ioImportOutcome",
                    ioImportOutcome.exceptionOrNull() is DatabaseMaintenanceInProgressException
                )
                releasePhaseCMaint.complete(Unit)
                phaseCMaintJob.join()

                assertEquals(1, db.attachmentDao().countByBusinessSync(fixture.businessId))
                val filesOnDisk = listAllFilesRecursively(managedRoot)
                assertEquals("Staged/final file from rejected Phase C must be cleaned up", 1, filesOnDisk.size)
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
            } finally {
                db.close()
                managedRoot.deleteRecursively()
            }
        }
    }

    @Test
    fun `M6_01B_18_cancellation_and_exceptions_release_leases_mutex_and_cleanup_staging_files`() = runBlocking {
        withTimeout(15_000L) {
            // 1. Closed DB produces DatabaseError and releases all leases.
            val closedCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val closedSessionStore = ProcessAuthSessionStore()
            val closedManagedRoot = File(context.filesDir, "att_closed_${UUID.randomUUID()}")
            val closedDb = createInMemoryDb()
            val closedFixture = seedActiveFixture(closedDb, closedSessionStore)
            closedDb.close()
            try {
                val closedRepo = AttachmentRepositoryImpl(
                    database = closedDb,
                    sessionStore = closedSessionStore,
                    storageManager = AttachmentStorageManager(closedManagedRoot),
                    contentResolver = context.contentResolver,
                    databaseOperationCoordinator = closedCoordinator,
                    attachmentOperationCoordinator = AttachmentOperationCoordinator(),
                    ioDispatcher = Dispatchers.IO
                )
                assertTrue(
                    closedRepo.importFromStream(
                        businessId = closedFixture.businessId,
                        fileName = "closed.pdf",
                        mimeType = "application/pdf",
                        attachmentType = AttachmentType.DOCUMENT,
                        openStream = { ByteArrayInputStream("x".toByteArray()) }
                    ) is AttachmentImportResult.DatabaseError
                )
                assertEquals(0, closedCoordinator.activeOperationCount)
                assertEquals(0, closedSessionStore.activeMutationLeaseCount())

                assertTrue(
                    closedRepo.openVerifiedAttachment(closedFixture.businessId, "att-1")
                        is AttachmentAccessResult.DatabaseError
                )
                assertEquals(0, closedCoordinator.activeOperationCount)
                assertEquals(0, closedSessionStore.activeMutationLeaseCount())

                assertTrue(
                    closedRepo.markAttachmentDeleted(closedFixture.businessId, "att-1")
                        is AttachmentStatusMutationResult.DatabaseError
                )
                assertEquals(0, closedCoordinator.activeOperationCount)
                assertEquals(0, closedSessionStore.activeMutationLeaseCount())

                var maintRan = false
                closedCoordinator.withMaintenance(timeoutMillis = 2_000L) { maintRan = true }
                assertTrue(maintRan)
                assertEquals(emptyList<File>(), listAllFilesRecursively(closedManagedRoot))
            } finally {
                closedManagedRoot.deleteRecursively()
            }

            // 2. Cancellation before ioDispatcher runs releases session lease and acquires 0 DB leases.
            val dispatchEntered = CompletableDeferred<Unit>()
            val pendingDispatch = AtomicReference<Runnable?>(null)
            val pausedDispatcher = object : CoroutineDispatcher() {
                override fun dispatch(context: CoroutineContext, block: Runnable) {
                    pendingDispatch.set(block)
                    dispatchEntered.complete(Unit)
                }
            }
            val cancelPreSession = ProcessAuthSessionStore()
            cancelPreSession.markAuthenticated("biz-c", "owner-c", role = UserRole.OWNER)
            val cancelPreCoord = DatabaseOperationCoordinator(isMainThread = { false })
            val cancelPreDb = createInMemoryDb()
            val cancelPreRoot = File(context.filesDir, "att_cancel_pre_${UUID.randomUUID()}")
            try {
                val preRepo = AttachmentRepositoryImpl(
                    database = cancelPreDb,
                    sessionStore = cancelPreSession,
                    storageManager = AttachmentStorageManager(cancelPreRoot),
                    contentResolver = context.contentResolver,
                    databaseOperationCoordinator = cancelPreCoord,
                    attachmentOperationCoordinator = AttachmentOperationCoordinator(),
                    ioDispatcher = pausedDispatcher
                )
                val cancelledJob = launch(start = CoroutineStart.UNDISPATCHED) {
                    preRepo.importFromStream(
                        businessId = "biz-c",
                        fileName = "pre.pdf",
                        mimeType = "application/pdf",
                        attachmentType = AttachmentType.DOCUMENT,
                        openStream = { ByteArrayInputStream("x".toByteArray()) }
                    )
                }
                dispatchEntered.await()
                assertEquals(1, cancelPreSession.activeMutationLeaseCount())
                assertEquals(0, cancelPreCoord.activeOperationCount)
                cancelledJob.cancel()
                pendingDispatch.get()?.run()
                cancelledJob.join()
                assertTrue(cancelledJob.isCancelled)
                assertEquals(0, cancelPreSession.activeMutationLeaseCount())
                assertEquals(0, cancelPreCoord.activeOperationCount)
            } finally {
                cancelPreDb.close()
                cancelPreRoot.deleteRecursively()
            }

            // 3. Cancellation after copyFromStream completes (before Phase C) cleans final file + releases leases.
            val postCopyCoord = DatabaseOperationCoordinator(isMainThread = { false })
            val postCopyDb = createInMemoryDb()
            val postCopyRoot = File(context.filesDir, "att_cancel_postcopy_${UUID.randomUUID()}")
            try {
                val sessionStore = ProcessAuthSessionStore()
                val fixture = seedActiveFixture(postCopyDb, sessionStore)
                lateinit var jobRef: kotlinx.coroutines.Job
                val cancelStorageManager = AttachmentStorageManager(
                    managedRootDir = postCopyRoot,
                    copyChunkObserver = {
                        // Cancel coroutine while copy is finishing so copy succeeds, then Phase C precheck catches cancellation.
                        jobRef.cancel()
                    }
                )
                val repo = AttachmentRepositoryImpl(
                    database = postCopyDb,
                    sessionStore = sessionStore,
                    storageManager = cancelStorageManager,
                    contentResolver = context.contentResolver,
                    databaseOperationCoordinator = postCopyCoord,
                    attachmentOperationCoordinator = AttachmentOperationCoordinator(),
                    ioDispatcher = Dispatchers.IO
                )
                jobRef = launch(Dispatchers.IO) {
                    repo.importFromStream(
                        businessId = fixture.businessId,
                        fileName = "postcopy.pdf",
                        mimeType = "application/pdf",
                        attachmentType = AttachmentType.DOCUMENT,
                        openStream = { ByteArrayInputStream("cancel-after-copy".toByteArray()) }
                    )
                }
                jobRef.join()
                assertTrue(jobRef.isCancelled)
                assertEquals(0, postCopyDb.attachmentDao().countByBusinessSync(fixture.businessId))
                assertEquals(emptyList<File>(), listAllFilesRecursively(postCopyRoot))
                assertEquals(0, postCopyCoord.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
            } finally {
                postCopyDb.close()
                postCopyRoot.deleteRecursively()
            }

            // 4. Cancellation inside active Phase C DB transaction rolls back tx, cleans staged file,
            //    releases writeMutex + DB lease + session lease, unblocks maintenance, and allows follow-up mutations.
            val activeCancelCoord = DatabaseOperationCoordinator(isMainThread = { false })
            val clock = AtomicLong(1_760_800_000_000L)
            val pauseInsert = AtomicBoolean(true)
            val insertEntered = CountDownLatch(1)
            val releaseInsert = CountDownLatch(1)
            val throwCancel = AtomicBoolean(false)
            val activeCancelDb = createInMemoryDb()
            val activeCancelRoot = File(context.filesDir, "att_cancel_tx_${UUID.randomUUID()}")
            try {
                val sessionStore = ProcessAuthSessionStore()
                val fixture = seedActiveFixture(activeCancelDb, sessionStore, now = clock.get())
                val repo = AttachmentRepositoryImpl(
                    database = activeCancelDb,
                    sessionStore = sessionStore,
                    storageManager = AttachmentStorageManager(activeCancelRoot),
                    contentResolver = context.contentResolver,
                    databaseOperationCoordinator = activeCancelCoord,
                    attachmentOperationCoordinator = AttachmentOperationCoordinator(),
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = {
                        if (pauseInsert.compareAndSet(true, false)) {
                            insertEntered.countDown()
                            check(releaseInsert.await(5, TimeUnit.SECONDS)) { "Timed out waiting for cancel gate" }
                            if (throwCancel.get()) {
                                throw CancellationException("Simulated cancellation inside Phase C DB tx")
                            }
                        }
                        clock.addAndGet(1_000L)
                    }
                )

                val opJob = launch(Dispatchers.IO) {
                    repo.importFromStream(
                        businessId = fixture.businessId,
                        fileName = "cancel-tx.pdf",
                        mimeType = "application/pdf",
                        attachmentType = AttachmentType.DOCUMENT,
                        openStream = { ByteArrayInputStream("cancel-tx-bytes".toByteArray()) }
                    )
                }
                assertTrue(insertEntered.await(5, TimeUnit.SECONDS))
                assertEquals(1, activeCancelCoord.activeOperationCount)

                val maintEntered = CompletableDeferred<Unit>()
                val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
                    activeCancelCoord.withMaintenance(timeoutMillis = 5_000L) {
                        assertEquals(0, activeCancelCoord.activeOperationCount)
                        maintEntered.complete(Unit)
                    }
                }
                assertEquals(DatabaseMaintenancePhase.DRAINING, activeCancelCoord.maintenanceState.value.phase)

                throwCancel.set(true)
                opJob.cancel()
                releaseInsert.countDown()
                opJob.join()
                assertTrue(opJob.isCancelled)

                maintEntered.await()
                maintJob.join()
                assertEquals(0, activeCancelCoord.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
                assertEquals(DatabaseMaintenancePhase.IDLE, activeCancelCoord.maintenanceState.value.phase)
                assertEquals(0, activeCancelDb.attachmentDao().countByBusinessSync(fixture.businessId))
                assertEquals(emptyList<File>(), listAllFilesRecursively(activeCancelRoot))

                // writeMutex must be released so subsequent import + delete succeed cleanly.
                val followUp = repo.importFromStream(
                    businessId = fixture.businessId,
                    fileName = "after-cancel.pdf",
                    mimeType = "application/pdf",
                    attachmentType = AttachmentType.DOCUMENT,
                    openStream = { ByteArrayInputStream("ok-after-cancel".toByteArray()) }
                )
                assertTrue("Follow-up import after cancellation must succeed, got $followUp", followUp is AttachmentImportResult.Success)
                val deletedFollowUp = repo.markAttachmentDeleted(
                    fixture.businessId,
                    (followUp as AttachmentImportResult.Success).attachment.id
                )
                assertTrue(deletedFollowUp is AttachmentStatusMutationResult.Success)
                assertEquals(emptyList<File>(), listAllFilesRecursively(activeCancelRoot))
            } finally {
                releaseInsert.countDown()
                activeCancelDb.close()
                activeCancelRoot.deleteRecursively()
            }
        }
    }

    @Test
    fun `M6_01B_18_failed_import_or_session_invalidation_cleans_files_and_leaves_no_active_metadata`() = runBlocking {
        withTimeout(15_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val managedRoot = File(context.filesDir, "att_fail_invariants_${UUID.randomUUID()}")
            val db = createInMemoryDb()
            try {
                val clock = AtomicLong(1_760_800_000_000L)
                val sessionStore = ProcessAuthSessionStore()
                val fixture = seedActiveFixture(db, sessionStore, now = clock.get())
                val storageManager = AttachmentStorageManager(managedRoot)

                val repo = AttachmentRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    storageManager = storageManager,
                    contentResolver = context.contentResolver,
                    databaseOperationCoordinator = coordinator,
                    attachmentOperationCoordinator = AttachmentOperationCoordinator(),
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { clock.addAndGet(1_000L) }
                )

                // 1. SAF permission failure
                assertTrue(
                    repo.importFromStream(
                        businessId = fixture.businessId,
                        fileName = "perm.pdf",
                        mimeType = "application/pdf",
                        attachmentType = AttachmentType.PAYMENT_PROOF,
                        openStream = { throw SecurityException("SAF denied") }
                    ) is AttachmentImportResult.PermissionDenied
                )

                // 2. IOException mid-stream
                assertTrue(
                    repo.importFromStream(
                        businessId = fixture.businessId,
                        fileName = "io.pdf",
                        mimeType = "application/pdf",
                        attachmentType = AttachmentType.DOCUMENT,
                        openStream = {
                            object : InputStream() {
                                private var sent = false
                                override fun read(): Int = -1
                                override fun read(b: ByteArray, off: Int, len: Int): Int {
                                    if (!sent) {
                                        sent = true
                                        val chunk = "chunk".toByteArray()
                                        System.arraycopy(chunk, 0, b, off, chunk.size)
                                        return chunk.size
                                    }
                                    throw IOException("Disk full")
                                }
                            }
                        }
                    ) is AttachmentImportResult.StorageWriteFailed
                )

                // 3. Checksum mismatch
                assertTrue(
                    repo.importFromStream(
                        businessId = fixture.businessId,
                        fileName = "badsha.pdf",
                        mimeType = "application/pdf",
                        attachmentType = AttachmentType.DOCUMENT,
                        expectedSha256 = "f".repeat(64),
                        openStream = { ByteArrayInputStream("actual-bytes".toByteArray()) }
                    ) is AttachmentImportResult.ChecksumMismatch
                )

                // 4. Session invalidated during copyFromStream -> Phase C rejects & cleans staged file!
                val invalidatedRes = repo.importFromStream(
                    businessId = fixture.businessId,
                    fileName = "session-cleared.pdf",
                    mimeType = "application/pdf",
                    attachmentType = AttachmentType.DOCUMENT,
                    openStream = {
                        sessionStore.clear()
                        ByteArrayInputStream("cleared-during-copy".toByteArray())
                    }
                )
                assertEquals(AttachmentImportResult.UnauthenticatedSession, invalidatedRes)

                // 5. DB metadata write failure -> cleans staged file & rolls back tx!
                sessionStore.markAuthenticated(
                    businessId = fixture.businessId,
                    userId = fixture.ownerId,
                    role = UserRole.OWNER,
                    userSessionId = fixture.ownerSessionId,
                    deviceId = fixture.deviceId
                )
                val failingDbRepo = AttachmentRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    storageManager = storageManager,
                    contentResolver = context.contentResolver,
                    databaseOperationCoordinator = coordinator,
                    attachmentOperationCoordinator = AttachmentOperationCoordinator(),
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { clock.addAndGet(1_000L) },
                    insertAttachmentAction = {
                        throw IllegalStateException("Injected metadata failure")
                    }
                )
                assertTrue(
                    failingDbRepo.importFromStream(
                        businessId = fixture.businessId,
                        fileName = "dbfail.pdf",
                        mimeType = "application/pdf",
                        attachmentType = AttachmentType.DOCUMENT,
                        openStream = { ByteArrayInputStream("db-fail-bytes".toByteArray()) }
                    ) is AttachmentImportResult.DatabaseError
                )

                assertEquals(0, db.attachmentDao().countByBusinessSync(fixture.businessId))
                assertTrue(db.auditLogDao().getByBusinessId(fixture.businessId, limit = 50).isEmpty())
                assertEquals(emptyList<File>(), listAllFilesRecursively(managedRoot))
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
            } finally {
                db.close()
                managedRoot.deleteRecursively()
            }
        }
    }

    @Test
    fun `M6_01B_18_regression_auth_tenant_audit_checksum_and_concurrent_delete_during_verify`() = runBlocking {
        withTimeout(15_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val managedRoot = File(context.filesDir, "att_reg_${UUID.randomUUID()}")
            val db = createInMemoryDb()
            try {
                val clock = AtomicLong(1_760_800_000_000L)
                val sessionStore = ProcessAuthSessionStore()
                val fixture = seedActiveFixture(db, sessionStore, now = clock.get())
                val storageManager = AttachmentStorageManager(managedRoot)

                val repo = AttachmentRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    storageManager = storageManager,
                    contentResolver = context.contentResolver,
                    databaseOperationCoordinator = coordinator,
                    attachmentOperationCoordinator = AttachmentOperationCoordinator(),
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { clock.addAndGet(1_000L) }
                )

                // Employee can import & verify attachment, cannot mark deleted.
                sessionStore.markAuthenticated(
                    businessId = fixture.businessId,
                    userId = fixture.employeeId,
                    role = UserRole.EMPLOYEE,
                    userSessionId = fixture.employeeSessionId,
                    deviceId = fixture.employeeDeviceId
                )
                val payload = "Regression payload".toByteArray()
                val imported = (repo.importFromStream(
                    businessId = fixture.businessId,
                    fileName = "bukti.png",
                    mimeType = "image/png",
                    attachmentType = AttachmentType.PAYMENT_PROOF,
                    expectedSha256 = sha256Hex(payload),
                    openStream = { ByteArrayInputStream(payload) }
                ) as AttachmentImportResult.Success).attachment

                assertTrue(repo.openVerifiedAttachment(fixture.businessId, imported.id) is AttachmentAccessResult.ValidFile)
                assertEquals(
                    AttachmentStatusMutationResult.ActorNotActiveOwner,
                    repo.markAttachmentDeleted(fixture.businessId, imported.id)
                )
                assertEquals(
                    AttachmentAccessResult.TenantMismatch,
                    repo.openVerifiedAttachment("other-tenant", imported.id)
                )

                // Tamper file -> transitions ACTIVE -> MISSING with atomic audit log.
                val managedFile = storageManager.resolveManagedFileOrNull(imported.storagePath)!!
                managedFile.writeBytes("tampered".toByteArray())
                val missingRes = repo.openVerifiedAttachment(fixture.businessId, imported.id)
                assertTrue(missingRes is AttachmentAccessResult.MissingOrCorruptedFile)
                assertEquals(
                    AttachmentStatus.MISSING,
                    (missingRes as AttachmentAccessResult.MissingOrCorruptedFile).attachment.status
                )

                // Owner marks deleted -> transitions MISSING -> DELETED with audit log.
                sessionStore.markAuthenticated(
                    businessId = fixture.businessId,
                    userId = fixture.ownerId,
                    role = UserRole.OWNER,
                    userSessionId = fixture.ownerSessionId,
                    deviceId = fixture.deviceId
                )
                val deletedRes = repo.markAttachmentDeleted(fixture.businessId, imported.id)
                assertTrue(deletedRes is AttachmentStatusMutationResult.Success)
                assertEquals(
                    AttachmentStatus.DELETED,
                    (deletedRes as AttachmentStatusMutationResult.Success).attachment.status
                )
                assertFalse(managedFile.exists())
                assertTrue(repo.openVerifiedAttachment(fixture.businessId, imported.id) is AttachmentAccessResult.Deleted)

                val logs = db.auditLogDao().getByEntity(fixture.businessId, AuditEntityType.ATTACHMENT, imported.id)
                assertTrue(logs.any { it.action == AuditAction.ATTACHMENT_IMPORTED && it.deviceId == fixture.employeeDeviceId })
                assertTrue(logs.any { it.action == AuditAction.ATTACHMENT_STATUS_CHANGED })

                // Locked session rejected.
                db.userSessionDao().lockActiveSessionSync(
                    sessionId = fixture.ownerSessionId,
                    businessId = fixture.businessId,
                    lockedAt = clock.get()
                )
                assertEquals(
                    AttachmentAccessResult.InvalidSession,
                    repo.openVerifiedAttachment(fixture.businessId, imported.id)
                )
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
            } finally {
                db.close()
                managedRoot.deleteRecursively()
            }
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
        now: Long = 1_760_800_000_000L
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

    private fun isAttachmentRepoSql(sqlQuery: String): Boolean {
        val upper = sqlQuery.uppercase()
        return upper.contains("ATTACHMENTS") ||
            upper.contains("AUDIT_LOGS") ||
            upper.contains("BUSINESSES") ||
            upper.contains("USERS") ||
            upper.contains("USER_SESSIONS") ||
            upper.contains("REGISTERED_DEVICES")
    }

    private fun sha256Hex(bytes: ByteArray): String {
        return MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it) }
    }

    private fun listAllFilesRecursively(dir: File): List<File> {
        if (!dir.exists()) return emptyList()
        return dir.walkTopDown().filter { it.isFile }.toList()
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
