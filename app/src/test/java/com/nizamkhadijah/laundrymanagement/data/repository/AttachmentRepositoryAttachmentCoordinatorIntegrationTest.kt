package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.ZamiraWashApplication
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMaintenancePhase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.RegisteredDeviceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserSessionEntity
import com.nizamkhadijah.laundrymanagement.domain.attachment.AttachmentOperationCoordinator
import com.nizamkhadijah.laundrymanagement.domain.attachment.AttachmentOperationPhase
import com.nizamkhadijah.laundrymanagement.domain.attachment.AttachmentSnapshotInProgressException
import com.nizamkhadijah.laundrymanagement.domain.attachment.AttachmentStorageManager
import com.nizamkhadijah.laundrymanagement.domain.model.AttachmentAccessResult
import com.nizamkhadijah.laundrymanagement.domain.model.AttachmentImportResult
import com.nizamkhadijah.laundrymanagement.domain.model.AttachmentStatus
import com.nizamkhadijah.laundrymanagement.domain.model.AttachmentStatusMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.AttachmentType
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
import java.lang.reflect.InvocationTargetException
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AttachmentRepositoryAttachmentCoordinatorIntegrationTest {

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
    fun `M6_01B_25_constructor_requires_explicit_attachmentOperationCoordinator_without_default`() {
        val primary = AttachmentRepositoryImpl::class.java.declaredConstructors
            .filterNot { it.isSynthetic }
            .single()
        assertTrue(primary.parameterTypes.contains(AttachmentOperationCoordinator::class.java))

        val syntheticBridge = AttachmentRepositoryImpl::class.java.declaredConstructors
            .singleOrNull { it.isSynthetic }
        assertNotNull("Expected synthetic \$default constructor bridge", syntheticBridge)

        val db = createInMemoryDb()
        val managedRoot = File(context.cacheDir, "att_coord_ctor_${UUID.randomUUID()}")
        try {
            val params = syntheticBridge!!.parameterTypes
            val attCoordIdx = params.indexOf(AttachmentOperationCoordinator::class.java)
            assertTrue(attCoordIdx >= 0)
            val args = arrayOfNulls<Any>(params.size)
            args[0] = db
            args[1] = ProcessAuthSessionStore()
            args[2] = AttachmentStorageManager(managedRoot)
            args[3] = context.contentResolver
            args[4] = DatabaseOperationCoordinator(isMainThread = { false })
            // Leave args[attCoordIdx] null while allowing trailing defaulted parameters.
            var mask = 0
            for (i in (attCoordIdx + 1) until (params.size - 2)) {
                mask = mask or (1 shl i)
            }
            args[params.size - 2] = mask
            try {
                syntheticBridge.newInstance(*args)
                fail("Expected NullPointerException when attachmentOperationCoordinator is omitted")
            } catch (e: InvocationTargetException) {
                assertTrue(
                    "Expected NullPointerException, got ${e.targetException}",
                    e.targetException is NullPointerException
                )
            }
        } finally {
            db.close()
            managedRoot.deleteRecursively()
        }
    }

    @Test
    fun `M6_01B_25_appContainer_uses_single_shared_attachmentOperationCoordinator_for_attachmentRepository`() = runBlocking {
        withTimeout(15_000L) {
            val app = context as ZamiraWashApplication
            val container = app.appContainer

            val sharedCoordinator = container.attachmentOperationCoordinator
            assertSame(sharedCoordinator, container.attachmentOperationCoordinator)

            val repo = container.attachmentRepository as AttachmentRepositoryImpl
            val field = AttachmentRepositoryImpl::class.java.getDeclaredField("attachmentOperationCoordinator")
            field.isAccessible = true
            assertSame(
                "AppContainer must inject its exact shared AttachmentOperationCoordinator into AttachmentRepository",
                sharedCoordinator,
                field.get(repo)
            )

            container.processAuthSessionStore.markAuthenticated(
                businessId = "biz-di-shared",
                userId = "owner-di-shared",
                role = UserRole.OWNER
            )
            val sourceFile = File(context.cacheDir, "att_di_${UUID.randomUUID()}.pdf")
            sourceFile.writeBytes("PDF".toByteArray())
            try {
                val snapEntered = CompletableDeferred<Unit>()
                val releaseSnap = CompletableDeferred<Unit>()
                val snapJob = launch(start = CoroutineStart.UNDISPATCHED) {
                    sharedCoordinator.withSnapshotOperation(timeoutMillis = 5_000L) {
                        snapEntered.complete(Unit)
                        releaseSnap.await()
                    }
                }
                snapEntered.await()

                assertThrowsSnapshotInProgress {
                    repo.importFromUri(
                        businessId = "biz-di-shared",
                        uri = Uri.fromFile(sourceFile),
                        fileName = "nota.pdf",
                        mimeType = "application/pdf",
                        attachmentType = AttachmentType.DOCUMENT
                    )
                }
                assertThrowsSnapshotInProgress {
                    repo.importFromStream(
                        businessId = "biz-di-shared",
                        fileName = "nota.pdf",
                        mimeType = "application/pdf",
                        attachmentType = AttachmentType.DOCUMENT,
                        openStream = { ByteArrayInputStream("PDF".toByteArray()) }
                    )
                }
                assertThrowsSnapshotInProgress { repo.openVerifiedAttachment("biz-di-shared", "att-1") }
                assertThrowsSnapshotInProgress { repo.markAttachmentDeleted("biz-di-shared", "att-1") }
                assertEquals(0, container.databaseOperationCoordinator.activeOperationCount)
                assertEquals(0, container.processAuthSessionStore.activeMutationLeaseCount())

                releaseSnap.complete(Unit)
                snapJob.join()
                assertEquals(AttachmentOperationPhase.IDLE, sharedCoordinator.operationState.value.phase)
            } finally {
                container.processAuthSessionStore.clear()
                sourceFile.delete()
            }
        }
    }

    @Test
    fun `M6_01B_25_active_snapshot_blocks_all_normal_repository_operations_without_sql_or_io`() = runBlocking {
        withTimeout(15_000L) {
            val dbCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val attCoordinator = AttachmentOperationCoordinator()
            val sqlCount = AtomicInteger(0)
            val trackSql = AtomicBoolean(false)
            val managedRoot = File(context.filesDir, "att_snap_reject_${UUID.randomUUID()}")
            val sourceFile = File(context.cacheDir, "att_snap_src_${UUID.randomUUID()}.pdf")
            sourceFile.writeBytes("Snapshot-blocked".toByteArray())

            val db = createInMemoryDb { sql ->
                if (trackSql.get() && isAttachmentRepoSql(sql)) {
                    sqlCount.incrementAndGet()
                }
            }
            try {
                val clock = AtomicLong(1_760_800_000_000L)
                val sessionStore = ProcessAuthSessionStore()
                val fixture = seedActiveFixture(db, sessionStore, now = clock.get())
                val repo = AttachmentRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    storageManager = AttachmentStorageManager(managedRoot),
                    contentResolver = context.contentResolver,
                    databaseOperationCoordinator = dbCoordinator,
                    attachmentOperationCoordinator = attCoordinator,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { clock.addAndGet(1_000L) }
                )

                val existing = (repo.importFromStream(
                    businessId = fixture.businessId,
                    fileName = "active-existing.pdf",
                    mimeType = "application/pdf",
                    attachmentType = AttachmentType.DOCUMENT,
                    openStream = { ByteArrayInputStream("keep-me-intact".toByteArray()) }
                ) as AttachmentImportResult.Success).attachment

                val snapEntered = CompletableDeferred<Unit>()
                val releaseSnap = CompletableDeferred<Unit>()
                val snapJob = launch(start = CoroutineStart.UNDISPATCHED) {
                    attCoordinator.withSnapshotOperation(timeoutMillis = 5_000L) {
                        snapEntered.complete(Unit)
                        releaseSnap.await()
                    }
                }
                snapEntered.await()

                val streamOpened = AtomicBoolean(false)
                sqlCount.set(0)
                trackSql.set(true)

                assertThrowsSnapshotInProgress {
                    repo.importFromUri(
                        businessId = fixture.businessId,
                        uri = Uri.fromFile(sourceFile),
                        fileName = "blocked.pdf",
                        mimeType = "application/pdf",
                        attachmentType = AttachmentType.DOCUMENT
                    )
                }
                assertThrowsSnapshotInProgress {
                    repo.importFromStream(
                        businessId = fixture.businessId,
                        fileName = "blocked2.pdf",
                        mimeType = "application/pdf",
                        attachmentType = AttachmentType.DOCUMENT,
                        openStream = {
                            streamOpened.set(true)
                            ByteArrayInputStream("blocked".toByteArray())
                        }
                    )
                }
                assertThrowsSnapshotInProgress { repo.openVerifiedAttachment(fixture.businessId, existing.id) }
                assertThrowsSnapshotInProgress { repo.markAttachmentDeleted(fixture.businessId, existing.id) }

                trackSql.set(false)
                assertFalse("SAF stream must not open during snapshot", streamOpened.get())
                assertEquals("Zero SQL queries allowed during snapshot rejection", 0, sqlCount.get())
                assertEquals(0, dbCoordinator.activeOperationCount)
                assertEquals(0, attCoordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())

                releaseSnap.complete(Unit)
                snapJob.join()

                // Existing ACTIVE attachment was never deleted or mutated during snapshot.
                val opened = repo.openVerifiedAttachment(fixture.businessId, existing.id)
                assertTrue(opened is AttachmentAccessResult.ValidFile)
                assertEquals(
                    "keep-me-intact".toByteArray().toList(),
                    (opened as AttachmentAccessResult.ValidFile).file.readBytes().toList()
                )
            } finally {
                trackSql.set(false)
                db.close()
                managedRoot.deleteRecursively()
                sourceFile.delete()
            }
        }
    }

    @Test
    fun `M6_01B_25_exclusive_snapshot_drains_running_verify_import_and_delete_before_entering`() = runBlocking {
        withTimeout(15_000L) {
            val dbCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val attCoordinator = AttachmentOperationCoordinator()
            val managedRoot = File(context.filesDir, "att_snap_drain_${UUID.randomUUID()}")
            val db = createInMemoryDb()
            try {
                val clock = AtomicLong(1_760_800_000_000L)
                val sessionStore = ProcessAuthSessionStore()
                val fixture = seedActiveFixture(db, sessionStore, now = clock.get())

                // 1. Drain in-flight openVerifiedAttachment disk verification.
                val pauseVerify = AtomicBoolean(false)
                val verifyEntered = CountDownLatch(1)
                val releaseVerify = CountDownLatch(1)
                val verifyRepo = AttachmentRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    storageManager = AttachmentStorageManager(
                        managedRootDir = managedRoot,
                        verifyChunkObserver = {
                            if (pauseVerify.compareAndSet(true, false)) {
                                verifyEntered.countDown()
                                check(releaseVerify.await(5, TimeUnit.SECONDS)) { "Verify gate timeout" }
                            }
                        }
                    ),
                    contentResolver = context.contentResolver,
                    databaseOperationCoordinator = dbCoordinator,
                    attachmentOperationCoordinator = attCoordinator,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { clock.addAndGet(1_000L) }
                )

                val seeded = (verifyRepo.importFromStream(
                    businessId = fixture.businessId,
                    fileName = "verify-drain.pdf",
                    mimeType = "application/pdf",
                    attachmentType = AttachmentType.DOCUMENT,
                    openStream = { ByteArrayInputStream("verify-payload".toByteArray()) }
                ) as AttachmentImportResult.Success).attachment

                pauseVerify.set(true)
                val inFlightVerify = async(Dispatchers.IO) {
                    verifyRepo.openVerifiedAttachment(fixture.businessId, seeded.id)
                }
                assertTrue(verifyEntered.await(5, TimeUnit.SECONDS))
                assertEquals(1, attCoordinator.activeOperationCount)
                assertEquals(0, dbCoordinator.activeOperationCount)

                val snapAfterVerify = CompletableDeferred<Unit>()
                val snapJob1 = launch(start = CoroutineStart.UNDISPATCHED) {
                    attCoordinator.withSnapshotOperation(timeoutMillis = 5_000L) {
                        assertEquals(0, attCoordinator.activeOperationCount)
                        snapAfterVerify.complete(Unit)
                    }
                }
                assertEquals(AttachmentOperationPhase.DRAINING, attCoordinator.operationState.value.phase)
                assertFalse(snapAfterVerify.isCompleted)

                // New normal ops rejected during DRAINING.
                assertThrowsSnapshotInProgress {
                    verifyRepo.markAttachmentDeleted(fixture.businessId, seeded.id)
                }

                releaseVerify.countDown()
                assertTrue(inFlightVerify.await() is AttachmentAccessResult.ValidFile)
                snapAfterVerify.await()
                snapJob1.join()
                assertEquals(AttachmentOperationPhase.IDLE, attCoordinator.operationState.value.phase)

                // 2. Drain in-flight markAttachmentDeleted metadata + physical cleanup.
                val pauseDeleteClock = AtomicBoolean(true)
                val deleteEntered = CountDownLatch(1)
                val releaseDelete = CountDownLatch(1)
                val deleteRepo = AttachmentRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    storageManager = AttachmentStorageManager(managedRoot),
                    contentResolver = context.contentResolver,
                    databaseOperationCoordinator = dbCoordinator,
                    attachmentOperationCoordinator = attCoordinator,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = {
                        if (pauseDeleteClock.compareAndSet(true, false)) {
                            deleteEntered.countDown()
                            check(releaseDelete.await(5, TimeUnit.SECONDS)) { "Delete gate timeout" }
                        }
                        clock.addAndGet(1_000L)
                    }
                )

                val inFlightDelete = async(Dispatchers.IO) {
                    deleteRepo.markAttachmentDeleted(fixture.businessId, seeded.id)
                }
                assertTrue(deleteEntered.await(5, TimeUnit.SECONDS))
                assertEquals(1, attCoordinator.activeOperationCount)

                val snapAfterDelete = CompletableDeferred<Unit>()
                val snapJob2 = launch(start = CoroutineStart.UNDISPATCHED) {
                    attCoordinator.withSnapshotOperation(timeoutMillis = 5_000L) {
                        assertEquals(0, attCoordinator.activeOperationCount)
                        // Physical deletion finished BEFORE snapshot entered!
                        assertEquals(emptyList<File>(), listAllFilesRecursively(managedRoot))
                        snapAfterDelete.complete(Unit)
                    }
                }
                assertEquals(AttachmentOperationPhase.DRAINING, attCoordinator.operationState.value.phase)
                assertFalse(snapAfterDelete.isCompleted)

                releaseDelete.countDown()
                assertTrue(inFlightDelete.await() is AttachmentStatusMutationResult.Success)
                snapAfterDelete.await()
                snapJob2.join()
                assertEquals(0, attCoordinator.activeOperationCount)
                assertEquals(0, dbCoordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
            } finally {
                db.close()
                managedRoot.deleteRecursively()
            }
        }
    }

    @Test
    fun `M6_01B_25_concurrent_normal_ops_metadata_failure_rollback_and_cancellation_keep_disk_consistent`() = runBlocking {
        withTimeout(15_000L) {
            val dbCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val attCoordinator = AttachmentOperationCoordinator()
            val managedRoot = File(context.filesDir, "att_concurrent_norm_${UUID.randomUUID()}")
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
                    databaseOperationCoordinator = dbCoordinator,
                    attachmentOperationCoordinator = attCoordinator,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { clock.addAndGet(1_000L) }
                )

                // 1. Two concurrent normal imports run cleanly without corrupting files.
                val startBarrier = CyclicBarrier(2)
                val payloadA = "Concurrent attachment payload ALPHA".toByteArray()
                val payloadB = "Concurrent attachment payload BETA!".toByteArray()

                val jobA = async(Dispatchers.IO) {
                    startBarrier.await(5, TimeUnit.SECONDS)
                    repo.importFromStream(
                        businessId = fixture.businessId,
                        fileName = "alpha.pdf",
                        mimeType = "application/pdf",
                        attachmentType = AttachmentType.DOCUMENT,
                        expectedSha256 = sha256Hex(payloadA),
                        openStream = { ByteArrayInputStream(payloadA) }
                    )
                }
                val jobB = async(Dispatchers.IO) {
                    startBarrier.await(5, TimeUnit.SECONDS)
                    repo.importFromStream(
                        businessId = fixture.businessId,
                        fileName = "beta.jpg",
                        mimeType = "image/jpeg",
                        attachmentType = AttachmentType.PHOTO,
                        expectedSha256 = sha256Hex(payloadB),
                        openStream = { ByteArrayInputStream(payloadB) }
                    )
                }

                val resA = jobA.await() as AttachmentImportResult.Success
                val resB = jobB.await() as AttachmentImportResult.Success
                val fileA = (repo.openVerifiedAttachment(fixture.businessId, resA.attachment.id) as AttachmentAccessResult.ValidFile).file
                val fileB = (repo.openVerifiedAttachment(fixture.businessId, resB.attachment.id) as AttachmentAccessResult.ValidFile).file
                assertEquals(payloadA.toList(), fileA.readBytes().toList())
                assertEquals(payloadB.toList(), fileB.readBytes().toList())

                // 2. Metadata persistence failure AFTER file promotion cleans up new target file without affecting existing ACTIVE files.
                val failingDbRepo = AttachmentRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    storageManager = storageManager,
                    contentResolver = context.contentResolver,
                    databaseOperationCoordinator = dbCoordinator,
                    attachmentOperationCoordinator = attCoordinator,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { clock.addAndGet(1_000L) },
                    insertAttachmentAction = {
                        throw IllegalStateException("Injected metadata persist failure")
                    }
                )
                val failRes = failingDbRepo.importFromStream(
                    businessId = fixture.businessId,
                    fileName = "should-rollback.pdf",
                    mimeType = "application/pdf",
                    attachmentType = AttachmentType.DOCUMENT,
                    openStream = { ByteArrayInputStream("rollback-payload".toByteArray()) }
                )
                assertTrue(failRes is AttachmentImportResult.DatabaseError)
                assertEquals(2, db.attachmentDao().countByBusinessSync(fixture.businessId))
                assertEquals(setOf(fileA.canonicalPath, fileB.canonicalPath), listAllFilesRecursively(managedRoot).map { it.canonicalPath }.toSet())

                // Existing ACTIVE attachments verify intact.
                assertTrue(repo.openVerifiedAttachment(fixture.businessId, resA.attachment.id) is AttachmentAccessResult.ValidFile)
                assertTrue(repo.openVerifiedAttachment(fixture.businessId, resB.attachment.id) is AttachmentAccessResult.ValidFile)

                // 3. Cancellation inside Phase C DB tx releases AttachmentOperationCoordinator & unblocks snapshot.
                val pauseCancel = AtomicBoolean(true)
                val cancelEntered = CountDownLatch(1)
                val releaseCancel = CountDownLatch(1)
                val cancelRepo = AttachmentRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    storageManager = storageManager,
                    contentResolver = context.contentResolver,
                    databaseOperationCoordinator = dbCoordinator,
                    attachmentOperationCoordinator = attCoordinator,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = {
                        if (pauseCancel.compareAndSet(true, false)) {
                            cancelEntered.countDown()
                            check(releaseCancel.await(5, TimeUnit.SECONDS))
                            throw CancellationException("Cancelled in Phase C")
                        }
                        clock.addAndGet(1_000L)
                    }
                )
                val cancelJob = launch(Dispatchers.IO) {
                    cancelRepo.importFromStream(
                        businessId = fixture.businessId,
                        fileName = "cancelled.pdf",
                        mimeType = "application/pdf",
                        attachmentType = AttachmentType.DOCUMENT,
                        openStream = { ByteArrayInputStream("cancelled-bytes".toByteArray()) }
                    )
                }
                assertTrue(cancelEntered.await(5, TimeUnit.SECONDS))

                val snapEntered = CompletableDeferred<Unit>()
                val snapJob = launch(start = CoroutineStart.UNDISPATCHED) {
                    attCoordinator.withSnapshotOperation(timeoutMillis = 5_000L) {
                        assertEquals(0, attCoordinator.activeOperationCount)
                        assertEquals(2, listAllFilesRecursively(managedRoot).size)
                        snapEntered.complete(Unit)
                    }
                }
                cancelJob.cancel()
                releaseCancel.countDown()
                cancelJob.join()
                snapEntered.await()
                snapJob.join()

                assertEquals(0, attCoordinator.activeOperationCount)
                assertEquals(0, dbCoordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
            } finally {
                db.close()
                managedRoot.deleteRecursively()
            }
        }
    }

    @Test
    fun `M6_01B_25_combined_db_maintenance_and_attachment_snapshot_race_with_repo_ops_never_deadlocks`() = runBlocking {
        withTimeout(20_000L) {
            val dbCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val attCoordinator = AttachmentOperationCoordinator()
            val managedRoot = File(context.filesDir, "att_deadlock_race_${UUID.randomUUID()}")
            val db = createInMemoryDb()
            val executor = Executors.newFixedThreadPool(4)
            val unexpectedError = AtomicReference<Throwable?>(null)

            try {
                val clock = AtomicLong(1_760_800_000_000L)
                val sessionStore = ProcessAuthSessionStore()
                val fixture = seedActiveFixture(db, sessionStore, now = clock.get())
                val repo = AttachmentRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    storageManager = AttachmentStorageManager(managedRoot),
                    contentResolver = context.contentResolver,
                    databaseOperationCoordinator = dbCoordinator,
                    attachmentOperationCoordinator = attCoordinator,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { clock.addAndGet(1_000L) }
                )

                val persistentAtt = (repo.importFromStream(
                    businessId = fixture.businessId,
                    fileName = "persistent.pdf",
                    mimeType = "application/pdf",
                    attachmentType = AttachmentType.DOCUMENT,
                    openStream = { ByteArrayInputStream("persistent-data".toByteArray()) }
                ) as AttachmentImportResult.Success).attachment

                val rounds = 20
                repeat(rounds) { roundIdx ->
                    val barrier = CyclicBarrier(4)
                    val done = CountDownLatch(4)

                    // Worker 1: importFromStream
                    executor.execute {
                        try {
                            barrier.await(5, TimeUnit.SECONDS)
                            runBlocking {
                                repo.importFromStream(
                                    businessId = fixture.businessId,
                                    fileName = "race-$roundIdx.pdf",
                                    mimeType = "application/pdf",
                                    attachmentType = AttachmentType.PAYMENT_PROOF,
                                    openStream = { ByteArrayInputStream("race-$roundIdx".toByteArray()) }
                                )
                            }
                        } catch (_: Exception) {
                            // Maintenance or snapshot rejections expected
                        } catch (t: Throwable) {
                            unexpectedError.compareAndSet(null, t)
                        } finally {
                            done.countDown()
                        }
                    }

                    // Worker 2: openVerifiedAttachment
                    executor.execute {
                        try {
                            barrier.await(5, TimeUnit.SECONDS)
                            runBlocking {
                                val res = repo.openVerifiedAttachment(fixture.businessId, persistentAtt.id)
                                if (res !is AttachmentAccessResult.ValidFile) {
                                    unexpectedError.compareAndSet(null, AssertionError("Unexpected verify result: $res"))
                                }
                            }
                        } catch (_: Exception) {
                            // Maintenance or snapshot rejections expected
                        } catch (t: Throwable) {
                            unexpectedError.compareAndSet(null, t)
                        } finally {
                            done.countDown()
                        }
                    }

                    // Worker 3: markAttachmentDeleted (unknown id avoids deleting persistentAtt while hitting full lock path)
                    executor.execute {
                        try {
                            barrier.await(5, TimeUnit.SECONDS)
                            runBlocking {
                                repo.markAttachmentDeleted(fixture.businessId, "non-existent-$roundIdx")
                            }
                        } catch (_: Exception) {
                            // Maintenance or snapshot rejections expected
                        } catch (t: Throwable) {
                            unexpectedError.compareAndSet(null, t)
                        } finally {
                            done.countDown()
                        }
                    }

                    // Worker 4: exclusive backup-style coordinator nesting: DB maintenance -> Attachment snapshot
                    executor.execute {
                        try {
                            barrier.await(5, TimeUnit.SECONDS)
                            runBlocking {
                                dbCoordinator.withMaintenance(timeoutMillis = 5_000L) {
                                    attCoordinator.withSnapshotOperation(timeoutMillis = 5_000L) {
                                        assertEquals(0, dbCoordinator.activeOperationCount)
                                        assertEquals(0, attCoordinator.activeOperationCount)
                                        assertEquals(
                                            DatabaseMaintenancePhase.MAINTENANCE_ACTIVE,
                                            dbCoordinator.maintenanceState.value.phase
                                        )
                                        assertEquals(
                                            AttachmentOperationPhase.SNAPSHOT_ACTIVE,
                                            attCoordinator.operationState.value.phase
                                        )
                                    }
                                }
                            }
                        } catch (t: Throwable) {
                            unexpectedError.compareAndSet(null, t)
                        } finally {
                            done.countDown()
                        }
                    }

                    assertTrue("Deadlock or stall in round $roundIdx", done.await(10, TimeUnit.SECONDS))
                    assertEquals(null, unexpectedError.get())
                    assertEquals(0, dbCoordinator.activeOperationCount)
                    assertEquals(0, attCoordinator.activeOperationCount)
                    assertEquals(DatabaseMaintenancePhase.IDLE, dbCoordinator.maintenanceState.value.phase)
                    assertEquals(AttachmentOperationPhase.IDLE, attCoordinator.operationState.value.phase)
                    assertEquals(0, sessionStore.activeMutationLeaseCount())
                }
            } finally {
                executor.shutdownNow()
                db.close()
                managedRoot.deleteRecursively()
            }
        }
    }

    private data class SeededFixture(
        val businessId: String,
        val ownerId: String,
        val deviceId: String,
        val ownerSessionId: String
    )

    private suspend fun seedActiveFixture(
        db: AppDatabase,
        sessionStore: ProcessAuthSessionStore,
        now: Long
    ): SeededFixture {
        val businessId = "biz-${UUID.randomUUID()}"
        val ownerId = "owner-${UUID.randomUUID()}"
        val deviceId = "dev-${UUID.randomUUID()}"
        val ownerSessionId = "sess-${UUID.randomUUID()}"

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
        sessionStore.markAuthenticated(
            businessId = businessId,
            userId = ownerId,
            role = UserRole.OWNER,
            userSessionId = ownerSessionId,
            deviceId = deviceId
        )
        return SeededFixture(businessId, ownerId, deviceId, ownerSessionId)
    }

    private fun createInMemoryDb(onSql: ((String) -> Unit)? = null): AppDatabase {
        val builder = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .addCallback(AppDatabase.constraintCallback)
            .allowMainThreadQueries()
        if (onSql != null) {
            builder.setQueryCallback({ sql, _ -> onSql(sql) }, Executor { it.run() })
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

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun listAllFilesRecursively(dir: File): List<File> =
        if (!dir.exists()) emptyList() else dir.walkTopDown().filter { it.isFile }.toList()

    private suspend fun assertThrowsSnapshotInProgress(block: suspend () -> Unit) {
        try {
            block()
            fail("Expected AttachmentSnapshotInProgressException")
        } catch (_: AttachmentSnapshotInProgressException) {
            // Expected
        }
    }
}
