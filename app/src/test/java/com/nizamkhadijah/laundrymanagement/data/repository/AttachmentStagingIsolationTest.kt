package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.ZamiraWashApplication
import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyDomainGDaoWrite
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.AttachmentEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.RegisteredDeviceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserSessionEntity
import com.nizamkhadijah.laundrymanagement.domain.attachment.AttachmentOperationCoordinator
import com.nizamkhadijah.laundrymanagement.domain.attachment.AttachmentOperationPhase
import com.nizamkhadijah.laundrymanagement.domain.attachment.AttachmentSnapshotInProgressException
import com.nizamkhadijah.laundrymanagement.domain.attachment.AttachmentStorageManager
import com.nizamkhadijah.laundrymanagement.domain.attachment.StagedAttachmentCopyOutcome
import com.nizamkhadijah.laundrymanagement.domain.attachment.StagedTempFileOutcome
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
import java.io.IOException
import java.nio.file.Files
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AttachmentStagingIsolationTest {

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
    fun `appContainer storage manager isolates stagingRootDir outside active rootDir`() {
        val app = context as ZamiraWashApplication
        val storageManager = app.appContainer.attachmentStorageManager
        val activePath = storageManager.rootDir.canonicalFile.path
        val stagingPath = storageManager.stagingRootDir.canonicalFile.path

        assertEquals(AttachmentStorageManager.DEFAULT_ROOT_DIRECTORY_NAME, storageManager.rootDir.name)
        assertEquals(AttachmentStorageManager.DEFAULT_STAGING_DIRECTORY_NAME, storageManager.stagingRootDir.name)
        assertFalse(stagingPath == activePath)
        assertFalse(stagingPath.startsWith("$activePath${File.separator}"))
        assertFalse(activePath.startsWith("$stagingPath${File.separator}"))
    }

    @Test
    fun `staging during active snapshot writes only to stagingRootDir and never appears as active attachment`() = runBlocking {
        withTimeout(15_000L) {
            val attCoordinator = AttachmentOperationCoordinator()
            val managedRoot = File(context.filesDir, "att_iso_active_${UUID.randomUUID()}")
            val storageManager = AttachmentStorageManager(managedRoot)

            try {
                val activeInitial = storageManager.copyFromStream(
                    businessId = "biz-iso-1",
                    attachmentId = "att-active-0",
                    rawFileName = "existing.pdf",
                    openInputStream = { ByteArrayInputStream("existing-active".toByteArray()) }
                ) as StagedAttachmentCopyOutcome.Success

                val snapEntered = CompletableDeferred<Unit>()
                val releaseSnap = CompletableDeferred<Unit>()
                val snapJob = launch(start = CoroutineStart.UNDISPATCHED) {
                    attCoordinator.withSnapshotOperation(timeoutMillis = 5_000L) {
                        snapEntered.complete(Unit)
                        releaseSnap.await()
                    }
                }
                snapEntered.await()
                assertEquals(AttachmentOperationPhase.SNAPSHOT_ACTIVE, attCoordinator.operationState.value.phase)

                // Even if stageFromStream runs while snapshot is active, staging file stays strictly
                // under stagingRootDir and is invisible to active rootDir / snapshot file listing.
                val stagedOutcome = storageManager.stageFromStream(
                    businessId = "biz-iso-1",
                    attachmentId = "att-staged-during-snap",
                    rawFileName = "staged.pdf",
                    openInputStream = { ByteArrayInputStream("staged-only-payload".toByteArray()) }
                ) as StagedTempFileOutcome.Success

                assertTrue(
                    "Staged temp file must live inside stagingRootDir",
                    stagedOutcome.tempFile.canonicalPath.startsWith("${storageManager.stagingRootDir.path}${File.separator}")
                )
                assertFalse(
                    "Staged temp file must never live inside active rootDir",
                    stagedOutcome.tempFile.canonicalPath.startsWith("${storageManager.rootDir.path}${File.separator}")
                )
                assertEquals(listOf(activeInitial.normalizedStoragePath), storageManager.listActiveManagedRelativePaths())
                assertEquals(listOf(activeInitial.managedFile.canonicalFile), listAllFilesRecursively(storageManager.rootDir).map { it.canonicalFile })
                assertEquals(listOf(stagedOutcome.tempFile.canonicalFile), listAllFilesRecursively(storageManager.stagingRootDir).map { it.canonicalFile })

                assertTrue(storageManager.cleanupStagedTempFile(stagedOutcome))
                assertEquals(emptyList<File>(), listAllFilesRecursively(storageManager.stagingRootDir))
                assertTrue("Existing active file must remain intact", activeInitial.managedFile.isFile)

                releaseSnap.complete(Unit)
                snapJob.join()
            } finally {
                managedRoot.deleteRecursively()
                storageManager.stagingRootDir.deleteRecursively()
            }
        }
    }

    @Test
    fun `snapshot while staging in progress excludes staging file and blocks promotion with clean rollback`() = runBlocking {
        withTimeout(15_000L) {
            val dbCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val attCoordinator = AttachmentOperationCoordinator()
            val managedRoot = File(context.filesDir, "att_iso_concurrent_${UUID.randomUUID()}")
            val stagingStarted = CountDownLatch(1)
            val allowStagingFinish = CountDownLatch(1)
            val storageManager = AttachmentStorageManager(
                managedRootDir = managedRoot,
                copyChunkObserver = {
                    stagingStarted.countDown()
                    check(allowStagingFinish.await(5, TimeUnit.SECONDS)) { "Timed out waiting to finish staging" }
                }
            )
            val db = createInMemoryDb()

            try {
                val clock = AtomicLong(1_760_800_000_000L)
                val sessionStore = ProcessAuthSessionStore()
                val fixture = seedActiveFixture(db, sessionStore, now = clock.get())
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

                val importDeferred = async(Dispatchers.IO) {
                    runCatching {
                        repo.importFromStream(
                            businessId = fixture.businessId,
                            fileName = "concurrent-stage.pdf",
                            mimeType = "application/pdf",
                            attachmentType = AttachmentType.DOCUMENT,
                            openStream = { ByteArrayInputStream("staging-in-flight".toByteArray()) }
                        )
                    }
                }

                assertTrue(stagingStarted.await(5, TimeUnit.SECONDS))
                assertEquals(0, attCoordinator.activeOperationCount)
                assertEquals(0, dbCoordinator.activeOperationCount)
                // Active rootDir must not even have staging files while staging is running.
                assertEquals(emptyList<File>(), listAllFilesRecursively(storageManager.rootDir))
                assertEquals(1, listAllFilesRecursively(storageManager.stagingRootDir).size)

                val snapEntered = CompletableDeferred<Unit>()
                val releaseSnap = CompletableDeferred<Unit>()
                val snapJob = launch(start = CoroutineStart.UNDISPATCHED) {
                    attCoordinator.withSnapshotOperation(timeoutMillis = 5_000L) {
                        snapEntered.complete(Unit)
                        assertEquals(emptyList<String>(), storageManager.listActiveManagedRelativePaths())
                        releaseSnap.await()
                    }
                }
                snapEntered.await()
                assertEquals(AttachmentOperationPhase.SNAPSHOT_ACTIVE, attCoordinator.operationState.value.phase)

                // Let staging finish while snapshot is active -> promotion is blocked and staging file cleaned!
                allowStagingFinish.countDown()
                val outcome = importDeferred.await()
                assertTrue(
                    "Expected AttachmentSnapshotInProgressException during promotion, got $outcome",
                    outcome.exceptionOrNull() is AttachmentSnapshotInProgressException
                )

                releaseSnap.complete(Unit)
                snapJob.join()

                assertEquals(0, db.attachmentDao().countByBusinessSync(fixture.businessId))
                assertEquals(emptyList<File>(), listAllFilesRecursively(storageManager.rootDir))
                assertEquals(emptyList<File>(), listAllFilesRecursively(storageManager.stagingRootDir))
                assertEquals(0, attCoordinator.activeOperationCount)
                assertEquals(0, dbCoordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
            } finally {
                allowStagingFinish.countDown()
                db.close()
                managedRoot.deleteRecursively()
                storageManager.stagingRootDir.deleteRecursively()
            }
        }
    }

    @Test
    fun `promotion rejected by active snapshot cleans staging without modifying existing active files or metadata`() = runBlocking {
        withTimeout(15_000L) {
            val dbCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val attCoordinator = AttachmentOperationCoordinator()
            val managedRoot = File(context.filesDir, "att_iso_reject_promote_${UUID.randomUUID()}")
            val stagingDone = CountDownLatch(1)
            val snapConfirmed = CountDownLatch(1)
            val armed = AtomicBoolean(false)
            val storageManager = AttachmentStorageManager(
                managedRootDir = managedRoot,
                copyChunkObserver = {
                    if (armed.compareAndSet(true, false)) {
                        stagingDone.countDown()
                        check(snapConfirmed.await(5, TimeUnit.SECONDS)) { "Snapshot activation gate timed out" }
                    }
                }
            )
            val db = createInMemoryDb()

            try {
                val clock = AtomicLong(1_760_800_000_000L)
                val sessionStore = ProcessAuthSessionStore()
                val fixture = seedActiveFixture(db, sessionStore, now = clock.get())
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

                val existingBytes = "existing-active-attachment".toByteArray()
                val existing = (repo.importFromStream(
                    businessId = fixture.businessId,
                    fileName = "active.pdf",
                    mimeType = "application/pdf",
                    attachmentType = AttachmentType.DOCUMENT,
                    expectedSha256 = sha256Hex(existingBytes),
                    openStream = { ByteArrayInputStream(existingBytes) }
                ) as AttachmentImportResult.Success).attachment

                armed.set(true)
                val rejectedImport = async(Dispatchers.IO) {
                    runCatching {
                        repo.importFromStream(
                            businessId = fixture.businessId,
                            fileName = "blocked-promote.pdf",
                            mimeType = "application/pdf",
                            attachmentType = AttachmentType.PAYMENT_PROOF,
                            openStream = { ByteArrayInputStream("blocked-at-promote".toByteArray()) }
                        )
                    }
                }

                assertTrue(stagingDone.await(5, TimeUnit.SECONDS))
                val snapEntered = CompletableDeferred<Unit>()
                val releaseSnap = CompletableDeferred<Unit>()
                val snapJob = launch(start = CoroutineStart.UNDISPATCHED) {
                    attCoordinator.withSnapshotOperation(timeoutMillis = 5_000L) {
                        snapEntered.complete(Unit)
                        releaseSnap.await()
                    }
                }
                snapEntered.await()
                snapConfirmed.countDown()

                val outcome = rejectedImport.await()
                assertTrue(outcome.exceptionOrNull() is AttachmentSnapshotInProgressException)
                releaseSnap.complete(Unit)
                snapJob.join()

                assertEquals(1, db.attachmentDao().countByBusinessSync(fixture.businessId))
                assertEquals(listOf(existing.storagePath), storageManager.listActiveManagedRelativePaths())
                assertEquals(emptyList<File>(), listAllFilesRecursively(storageManager.stagingRootDir))
                val verified = repo.openVerifiedAttachment(fixture.businessId, existing.id)
                assertTrue(verified is AttachmentAccessResult.ValidFile)
                assertEquals(existingBytes.toList(), (verified as AttachmentAccessResult.ValidFile).file.readBytes().toList())
            } finally {
                snapConfirmed.countDown()
                db.close()
                managedRoot.deleteRecursively()
                storageManager.stagingRootDir.deleteRecursively()
            }
        }
    }

    @Test
    fun `metadata failure after promotion cleans promoted target and staging without harming existing active files`() = runBlocking {
        withTimeout(15_000L) {
            val dbCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val attCoordinator = AttachmentOperationCoordinator()
            val managedRoot = File(context.filesDir, "att_iso_tx_fail_${UUID.randomUUID()}")
            val storageManager = AttachmentStorageManager(managedRoot)
            val db = createInMemoryDb()

            try {
                val clock = AtomicLong(1_760_800_000_000L)
                val sessionStore = ProcessAuthSessionStore()
                val fixture = seedActiveFixture(db, sessionStore, now = clock.get())

                val okRepo = AttachmentRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    storageManager = storageManager,
                    contentResolver = context.contentResolver,
                    databaseOperationCoordinator = dbCoordinator,
                    attachmentOperationCoordinator = attCoordinator,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { clock.addAndGet(1_000L) }
                )
                val existing = (okRepo.importFromStream(
                    businessId = fixture.businessId,
                    fileName = "keep.pdf",
                    mimeType = "application/pdf",
                    attachmentType = AttachmentType.DOCUMENT,
                    openStream = { ByteArrayInputStream("keep-safe".toByteArray()) }
                ) as AttachmentImportResult.Success).attachment

                val failingRepo = AttachmentRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    storageManager = storageManager,
                    contentResolver = context.contentResolver,
                    databaseOperationCoordinator = dbCoordinator,
                    attachmentOperationCoordinator = attCoordinator,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { clock.addAndGet(1_000L) },
                    insertAttachmentAction = {
                        throw IllegalStateException("Injected DB write failure after promote")
                    }
                )
                val result = failingRepo.importFromStream(
                    businessId = fixture.businessId,
                    fileName = "fail-tx.pdf",
                    mimeType = "application/pdf",
                    attachmentType = AttachmentType.DOCUMENT,
                    openStream = { ByteArrayInputStream("must-be-rolled-back".toByteArray()) }
                )
                assertTrue(result is AttachmentImportResult.DatabaseError)

                assertEquals(1, db.attachmentDao().countByBusinessSync(fixture.businessId))
                assertEquals(listOf(existing.storagePath), storageManager.listActiveManagedRelativePaths())
                assertEquals(emptyList<File>(), listAllFilesRecursively(storageManager.stagingRootDir))
                assertTrue(okRepo.openVerifiedAttachment(fixture.businessId, existing.id) is AttachmentAccessResult.ValidFile)
                assertEquals(0, attCoordinator.activeOperationCount)
                assertEquals(0, dbCoordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
            } finally {
                db.close()
                managedRoot.deleteRecursively()
                storageManager.stagingRootDir.deleteRecursively()
            }
        }
    }

    @Test
    fun `cancellation during staging cleans up staging files and leaves active root untouched`() = runBlocking {
        withTimeout(15_000L) {
            val dbCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val attCoordinator = AttachmentOperationCoordinator()
            val managedRoot = File(context.filesDir, "att_iso_cancel_${UUID.randomUUID()}")
            val storageManager = AttachmentStorageManager(
                managedRootDir = managedRoot,
                copyChunkObserver = {
                    throw CancellationException("Cancelled mid-staging stream")
                }
            )
            val db = createInMemoryDb()

            try {
                val clock = AtomicLong(1_760_800_000_000L)
                val sessionStore = ProcessAuthSessionStore()
                val fixture = seedActiveFixture(db, sessionStore, now = clock.get())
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

                val job = launch(Dispatchers.IO) {
                    repo.importFromStream(
                        businessId = fixture.businessId,
                        fileName = "cancel-mid-stage.pdf",
                        mimeType = "application/pdf",
                        attachmentType = AttachmentType.DOCUMENT,
                        openStream = { ByteArrayInputStream("cancel-stage-bytes".toByteArray()) }
                    )
                }
                job.join()
                assertTrue(job.isCancelled)

                assertEquals(0, db.attachmentDao().countByBusinessSync(fixture.businessId))
                assertEquals(emptyList<File>(), listAllFilesRecursively(storageManager.rootDir))
                assertEquals(emptyList<File>(), listAllFilesRecursively(storageManager.stagingRootDir))
                assertEquals(0, attCoordinator.activeOperationCount)
                assertEquals(0, dbCoordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
            } finally {
                db.close()
                managedRoot.deleteRecursively()
                storageManager.stagingRootDir.deleteRecursively()
            }
        }
    }

    @Test
    fun `path traversal and symlinks during staging and promotion are rejected without harming valid active files`() {
        val managedRoot = File(context.filesDir, "att_iso_sec_${UUID.randomUUID()}")
        val externalTarget = File(context.cacheDir, "att_iso_outside_${UUID.randomUUID()}")
        externalTarget.mkdirs()
        val storageManager = AttachmentStorageManager(managedRoot)

        try {
            // Seed a valid active attachment that must never be touched by forged promotion/cleanup attempts.
            val activeVictim = storageManager.copyFromStream(
                businessId = "biz-victim",
                attachmentId = "att-keep",
                rawFileName = "victim.pdf",
                openInputStream = { ByteArrayInputStream("do-not-delete".toByteArray()) }
            ) as StagedAttachmentCopyOutcome.Success

            // 1. Traversal tokens & unsafe tempIdProvider rejected during stageFromStream.
            assertTrue(
                storageManager.stageFromStream(
                    businessId = "../escape",
                    attachmentId = "att-1",
                    rawFileName = "a.pdf",
                    openInputStream = { ByteArrayInputStream("x".toByteArray()) }
                ) is StagedTempFileOutcome.InvalidInput
            )
            assertTrue(
                storageManager.stageFromStream(
                    businessId = "biz-1",
                    attachmentId = "../../att",
                    rawFileName = "a.pdf",
                    openInputStream = { ByteArrayInputStream("x".toByteArray()) }
                ) is StagedTempFileOutcome.InvalidInput
            )
            val evilTempIdStorage = AttachmentStorageManager(
                managedRootDir = managedRoot,
                tempIdProvider = { "../../escape" }
            )
            assertTrue(
                evilTempIdStorage.stageFromStream(
                    businessId = "biz-1",
                    attachmentId = "att-1",
                    rawFileName = "a.pdf",
                    openInputStream = { ByteArrayInputStream("x".toByteArray()) }
                ) is StagedTempFileOutcome.InvalidInput
            )

            // 2. Forged promoteStagedFile paths (source in active rootDir, wrong tenant target, traversal path,
            //    or forged finalFile pointing to another active file) are all rejected safely.
            val validStaged = storageManager.stageFromStream(
                businessId = "biz-real",
                attachmentId = "att-real",
                rawFileName = "real.pdf",
                openInputStream = { ByteArrayInputStream("real-bytes".toByteArray()) }
            ) as StagedTempFileOutcome.Success

            val forgedFromActiveRoot = validStaged.copy(tempFile = activeVictim.managedFile)
            assertTrue(storageManager.promoteStagedFile(forgedFromActiveRoot) is StagedAttachmentCopyOutcome.InvalidInput)
            assertTrue("Active file must NEVER be deleted by rejected promote", activeVictim.managedFile.isFile)

            val forgedFinalToVictim = validStaged.copy(finalFile = activeVictim.managedFile)
            assertTrue(storageManager.promoteStagedFile(forgedFinalToVictim) is StagedAttachmentCopyOutcome.InvalidInput)
            assertTrue("Forged target file must NEVER be deleted", activeVictim.managedFile.isFile)

            val forgedTraversalPath = validStaged.copy(normalizedStoragePath = "../biz-victim/att-keep.pdf")
            assertTrue(storageManager.promoteStagedFile(forgedTraversalPath) is StagedAttachmentCopyOutcome.InvalidInput)
            assertTrue(activeVictim.managedFile.isFile)

            val cleanTempAfterForged = storageManager.stageFromStream(
                businessId = "biz-real",
                attachmentId = "att-real-2",
                rawFileName = "real2.pdf",
                openInputStream = { ByteArrayInputStream("real-bytes-2".toByteArray()) }
            ) as StagedTempFileOutcome.Success
            val forgedWrongTenant = cleanTempAfterForged.copy(
                finalFile = File(File(storageManager.rootDir, "biz-victim"), "att-real-2.pdf")
            )
            assertTrue(storageManager.promoteStagedFile(forgedWrongTenant) is StagedAttachmentCopyOutcome.InvalidInput)
            assertTrue(activeVictim.managedFile.isFile)

            // 3. Symlinked staging tenant dir and symlinked staging file are rejected cleanly.
            val symTenant = File(storageManager.stagingRootDir, "biz-sym")
            Files.createSymbolicLink(symTenant.toPath(), externalTarget.toPath())
            assertTrue(
                storageManager.stageFromStream(
                    businessId = "biz-sym",
                    attachmentId = "att-sym",
                    rawFileName = "sym.pdf",
                    openInputStream = { ByteArrayInputStream("sym-data".toByteArray()) }
                ) is StagedTempFileOutcome.InvalidInput
            )
            assertEquals(emptyList<File>(), externalTarget.listFiles()?.toList().orEmpty())

            val fixedTempStorage = AttachmentStorageManager(
                managedRootDir = managedRoot,
                tempIdProvider = { "fixed-tmp-id" }
            )
            val bizSymFileDir = File(fixedTempStorage.stagingRootDir, "biz-sym-file").apply { mkdirs() }
            val outsideFile = File(externalTarget, "secret.txt").apply { writeText("outside-secret") }
            val symTmpFile = File(bizSymFileDir, ".tmp.att-sym-file.fixed-tmp-id")
            Files.createSymbolicLink(symTmpFile.toPath(), outsideFile.toPath())
            assertTrue(
                fixedTempStorage.stageFromStream(
                    businessId = "biz-sym-file",
                    attachmentId = "att-sym-file",
                    rawFileName = "symfile.pdf",
                    openInputStream = { ByteArrayInputStream("overwrite-attempt".toByteArray()) }
                ) is StagedTempFileOutcome.InvalidInput
            )
            assertEquals("outside-secret", outsideFile.readText())

            // 4. cleanupStagedTempFile must never delete a symlink target outside stagingRootDir.
            val outsideVictim = File(externalTarget, "keep-outside.txt").apply { writeText("keep") }
            val symCleanupCandidate = File(bizSymFileDir, ".tmp.att-clean.1")
            Files.createSymbolicLink(symCleanupCandidate.toPath(), outsideVictim.toPath())
            val forgedSymlinkStage = cleanTempAfterForged.copy(
                businessId = "biz-sym-file",
                tempFile = symCleanupCandidate
            )
            assertFalse(storageManager.cleanupStagedTempFile(forgedSymlinkStage))
            assertTrue("Outside symlink target must remain untouched", outsideVictim.isFile)

            // 5. Symlinked active tenant directory in rootDir is rejected during both stage and promote.
            val symActiveTenant = File(storageManager.rootDir, "biz-sym-active")
            Files.createSymbolicLink(symActiveTenant.toPath(), externalTarget.toPath())
            assertTrue(
                storageManager.stageFromStream(
                    businessId = "biz-sym-active",
                    attachmentId = "att-sym-active",
                    rawFileName = "symactive.pdf",
                    openInputStream = { ByteArrayInputStream("sym-active".toByteArray()) }
                ) is StagedTempFileOutcome.InvalidInput
            )
            assertFalse(File(externalTarget, "att-sym-active.pdf").exists())
        } finally {
            managedRoot.deleteRecursively()
            storageManager.stagingRootDir.deleteRecursively()
            externalTarget.deleteRecursively()
        }
    }

    @OptIn(RepositoryOnlyDomainGDaoWrite::class)
    @Test
    fun `legacy stored attachments remain verifiable and openable and active dir has zero temp files across all outcomes`() = runBlocking {
        withTimeout(15_000L) {
            val dbCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val attCoordinator = AttachmentOperationCoordinator()
            val managedRoot = File(context.filesDir, "att_iso_legacy_${UUID.randomUUID()}")
            val storageManager = AttachmentStorageManager(managedRoot)
            val db = createInMemoryDb()

            try {
                val clock = AtomicLong(1_760_800_000_000L)
                val sessionStore = ProcessAuthSessionStore()
                val fixture = seedActiveFixture(db, sessionStore, now = clock.get())

                // 1. Seed a legacy active attachment directly in rootDir + DB (prior to isolated staging).
                val legacyId = "att-legacy-${UUID.randomUUID()}"
                val legacyBytes = "legacy-attachment-content".toByteArray()
                val legacyRelPath = "${fixture.businessId}/$legacyId.pdf"
                val legacyFile = File(storageManager.rootDir, legacyRelPath).apply {
                    parentFile?.mkdirs()
                    writeBytes(legacyBytes)
                }
                db.attachmentDao().insertSync(
                    AttachmentRepositoryWriteAccess,
                    AttachmentEntity(
                        id = legacyId,
                        businessId = fixture.businessId,
                        fileName = "legacy.pdf",
                        mimeType = "application/pdf",
                        fileSizeBytes = legacyBytes.size.toLong(),
                        storagePath = legacyRelPath,
                        checksumSha256 = sha256Hex(legacyBytes),
                        attachmentType = AttachmentType.DOCUMENT.name,
                        status = AttachmentStatus.ACTIVE.name,
                        createdByUserId = fixture.ownerId,
                        createdAt = clock.get()
                    )
                )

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

                val legacyOpened = repo.openVerifiedAttachment(fixture.businessId, legacyId)
                assertTrue(legacyOpened is AttachmentAccessResult.ValidFile)
                assertEquals(legacyBytes.toList(), (legacyOpened as AttachmentAccessResult.ValidFile).file.readBytes().toList())

                // 2. Run success + multiple failed imports and verify zero temp artifacts leak into rootDir or stagingRootDir.
                val newOk = repo.importFromStream(
                    businessId = fixture.businessId,
                    fileName = "new.pdf",
                    mimeType = "application/pdf",
                    attachmentType = AttachmentType.PAYMENT_PROOF,
                    openStream = { ByteArrayInputStream("new-active-file".toByteArray()) }
                )
                assertTrue(newOk is AttachmentImportResult.Success)

                assertTrue(
                    repo.importFromStream(
                        businessId = fixture.businessId,
                        fileName = "badsha.pdf",
                        mimeType = "application/pdf",
                        attachmentType = AttachmentType.DOCUMENT,
                        expectedSha256 = "0".repeat(64),
                        openStream = { ByteArrayInputStream("mismatch".toByteArray()) }
                    ) is AttachmentImportResult.ChecksumMismatch
                )
                assertTrue(
                    repo.importFromStream(
                        businessId = fixture.businessId,
                        fileName = "ioerr.pdf",
                        mimeType = "application/pdf",
                        attachmentType = AttachmentType.DOCUMENT,
                        openStream = { throw IOException("stream failure") }
                    ) is AttachmentImportResult.StorageWriteFailed
                )

                val allActiveFiles = listAllFilesRecursively(storageManager.rootDir)
                assertTrue("No .tmp files may exist in active rootDir", allActiveFiles.none { it.name.startsWith(".tmp.") })
                assertEquals(2, allActiveFiles.size)
                assertEquals(
                    setOf(legacyRelPath, (newOk as AttachmentImportResult.Success).attachment.storagePath),
                    storageManager.listActiveManagedRelativePaths().toSet()
                )
                assertEquals(emptyList<File>(), listAllFilesRecursively(storageManager.stagingRootDir))
                assertTrue(legacyFile.isFile)
                assertTrue(repo.markAttachmentDeleted(fixture.businessId, legacyId) is AttachmentStatusMutationResult.Success)
                assertFalse(legacyFile.exists())
            } finally {
                db.close()
                managedRoot.deleteRecursively()
                storageManager.stagingRootDir.deleteRecursively()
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

    private fun createInMemoryDb(): AppDatabase {
        return Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .addCallback(AppDatabase.constraintCallback)
            .allowMainThreadQueries()
            .build()
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun listAllFilesRecursively(dir: File): List<File> =
        if (!dir.exists()) emptyList() else dir.walkTopDown().filter { it.isFile }.toList()
}
