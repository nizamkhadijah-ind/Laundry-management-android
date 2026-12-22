package com.nizamkhadijah.laundrymanagement.backup

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.backup.ActiveAttachmentCollector
import com.nizamkhadijah.laundrymanagement.data.backup.SafeDatabaseSnapshotter
import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyDomainGDaoWrite
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.AttachmentEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.data.repository.AttachmentRepositoryWriteAccess
import com.nizamkhadijah.laundrymanagement.domain.attachment.AttachmentOperationCoordinator
import com.nizamkhadijah.laundrymanagement.domain.attachment.AttachmentOperationPhase
import com.nizamkhadijah.laundrymanagement.domain.attachment.AttachmentSnapshotInProgressException
import com.nizamkhadijah.laundrymanagement.domain.attachment.AttachmentStorageManager
import com.nizamkhadijah.laundrymanagement.domain.attachment.StagedAttachmentCopyOutcome
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupExecutionException
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupFailureReason
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupKdfParameters
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupManifest
import com.nizamkhadijah.laundrymanagement.domain.backup.EncryptedBackupArchiveCodec
import com.nizamkhadijah.laundrymanagement.domain.model.AttachmentStatus
import com.nizamkhadijah.laundrymanagement.domain.model.AttachmentType
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.RegistrationStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import java.io.ByteArrayInputStream
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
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

@OptIn(RepositoryOnlyDomainGDaoWrite::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BackupAttachmentAndManifestTest {

    private lateinit var context: Context
    private val tempDirs = mutableListOf<File>()
    private val openDatabases = mutableListOf<AppDatabase>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        openDatabases.forEach { if (it.isOpen) it.close() }
        openDatabases.clear()
        tempDirs.forEach { it.deleteRecursively() }
        tempDirs.clear()
    }

    @Test
    fun `B33 packages ACTIVE attachments only, excludes staging or non-active files, and blocks concurrent attachment ops`() =
        runBlocking {
            withTimeout(15_000L) {
                val rootTemp = createTempDir("b33_collect_")
                val dbFile = File(rootTemp, "app.db")
                val db = createFileBackedDb(dbFile)
                val activeStorageDir = File(rootTemp, "zamira_attachments")
                val stagingStorageDir = File(rootTemp, "zamira_attachment_staging")
                val storageManager = AttachmentStorageManager(activeStorageDir, stagingRootDir = stagingStorageDir)
                val dbCoord = DatabaseOperationCoordinator(isMainThread = { false })
                val attCoord = AttachmentOperationCoordinator()

                val now = 1_767_225_600_000L
                val bizId = "biz-att-1"
                val userId = "owner-att-1"
                seedBusinessAndOwner(db, bizId, userId, now)

                // Seed 2 ACTIVE attachments
                val activeBytes1 = "Nota pelanggan 001".toByteArray(Charsets.UTF_8)
                val att1Out = storageManager.copyFromStream(
                    businessId = bizId,
                    attachmentId = "att-1",
                    rawFileName = "nota_001.jpg",
                    openInputStream = { ByteArrayInputStream(activeBytes1) }
                ) as StagedAttachmentCopyOutcome.Success

                val activeBytes2 = "Foto barang cucian".toByteArray(Charsets.UTF_8)
                val att2Out = storageManager.copyFromStream(
                    businessId = bizId,
                    attachmentId = "att-2",
                    rawFileName = "foto cucian.png",
                    openInputStream = { ByteArrayInputStream(activeBytes2) }
                ) as StagedAttachmentCopyOutcome.Success

                // Seed a DELETED attachment record & staging temp files that must be ignored
                db.attachmentDao().insertSync(
                    AttachmentRepositoryWriteAccess,
                    AttachmentEntity(
                        id = "att-1",
                        businessId = bizId,
                        fileName = "nota_001.jpg",
                        mimeType = "image/jpeg",
                        fileSizeBytes = att1Out.fileSizeBytes,
                        storagePath = att1Out.normalizedStoragePath,
                        checksumSha256 = att1Out.checksumSha256,
                        attachmentType = AttachmentType.PAYMENT_PROOF.name,
                        status = AttachmentStatus.ACTIVE.name,
                        createdByUserId = userId,
                        createdAt = now
                    )
                )
                db.attachmentDao().insertSync(
                    AttachmentRepositoryWriteAccess,
                    AttachmentEntity(
                        id = "att-2",
                        businessId = bizId,
                        fileName = "foto cucian.png",
                        mimeType = "image/png",
                        fileSizeBytes = att2Out.fileSizeBytes,
                        storagePath = att2Out.normalizedStoragePath,
                        checksumSha256 = att2Out.checksumSha256,
                        attachmentType = AttachmentType.PHOTO.name,
                        status = AttachmentStatus.ACTIVE.name,
                        createdByUserId = userId,
                        createdAt = now + 10
                    )
                )
                db.attachmentDao().insertSync(
                    AttachmentRepositoryWriteAccess,
                    AttachmentEntity(
                        id = "att-deleted",
                        businessId = bizId,
                        fileName = "old.jpg",
                        mimeType = "image/jpeg",
                        fileSizeBytes = 10L,
                        storagePath = "biz-att-1/att-deleted/old.jpg",
                        checksumSha256 = "0".repeat(64),
                        attachmentType = AttachmentType.OTHER.name,
                        status = AttachmentStatus.DELETED.name,
                        createdByUserId = userId,
                        createdAt = now + 20
                    )
                )

                // Create unreferenced staging files that MUST NOT be included
                File(stagingStorageDir, "staged_orphan.tmp").apply {
                    parentFile?.mkdirs()
                    writeText("orphan staging bytes")
                }
                File(activeStorageDir, ".tmp.partial").apply {
                    parentFile?.mkdirs()
                    writeText("temp artifact")
                }

                val snapshotFile = File(rootTemp, "database.sqlite")
                val payloadZipFile = File(rootTemp, "payload.zip")
                val snapshotter = SafeDatabaseSnapshotter(db, dbCoord)
                val collector = ActiveAttachmentCollector(db, dbCoord, attCoord, storageManager)

                var concurrentAttBlocked = false
                val collected = async(Dispatchers.IO) {
                    dbCoord.withMaintenanceWithAccess { dbAccess ->
                        attCoord.withSnapshotOperationWithAccess { attAccess ->
                            assertEquals(AttachmentOperationPhase.SNAPSHOT_ACTIVE, attCoord.operationState.value.phase)
                            try {
                                kotlinx.coroutines.runBlocking {
                                    attCoord.withAttachmentOperation { Unit }
                                }
                            } catch (_: AttachmentSnapshotInProgressException) {
                                concurrentAttBlocked = true
                            }
                            val snap = snapshotter.captureConsistentSnapshot(dbAccess, snapshotFile)
                            collector.collectAndPackagePayload(
                                databaseAccess = dbAccess,
                                attachmentAccess = attAccess,
                                backupId = "bkp-1",
                                createdAtUtcMillis = now,
                                appVersionName = "1.0.0-test",
                                kdfParameters = BackupKdfParameters(iterations = 120_000),
                                databaseSnapshot = snap,
                                outputPayloadZipFile = payloadZipFile
                            )
                        }
                    }
                }.await()

                assertTrue(concurrentAttBlocked)
                assertEquals(AttachmentOperationPhase.IDLE, attCoord.operationState.value.phase)
                assertEquals(0, attCoord.operationState.value.activeOperationCount)
                assertEquals(2, collected.manifest.attachments.size)

                // Check zip entries & manifest safety (no absolute file paths/URIs/passwords)
                ZipFile(collected.payloadZipFile).use { zip ->
                    assertNotNull(zip.getEntry(EncryptedBackupArchiveCodec.MANIFEST_ENTRY_NAME))
                    assertNotNull(zip.getEntry(EncryptedBackupArchiveCodec.DATABASE_ENTRY_NAME))
                    val entryNames = zip.entries().asSequence().map { it.name }.toSet()
                    assertEquals(4, entryNames.size)
                    assertTrue(entryNames.none { it.contains("staged_orphan") || it.contains(".tmp.") || it.contains("att-deleted") })

                    val manifestRaw = zip.getInputStream(zip.getEntry(EncryptedBackupArchiveCodec.MANIFEST_ENTRY_NAME))
                        .bufferedReader().readText()
                    assertFalse(manifestRaw.contains(rootTemp.absolutePath))
                    assertFalse(manifestRaw.contains("content://"))
                    val parsed = BackupManifest.fromJsonString(manifestRaw)
                    assertEquals(collected.manifest, parsed)
                    assertEquals(sha256Hex(activeBytes1), parsed.attachments[0].sha256)
                    assertEquals(sha256Hex(activeBytes2), parsed.attachments[1].sha256)
                }
            }
        }

    @Test
    fun `B33 missing or checksum-corrupted ACTIVE attachment fails entire backup cleanly`() = runBlocking {
        withTimeout(15_000L) {
            val rootTemp = createTempDir("b33_corrupt_")
            val dbFile = File(rootTemp, "app.db")
            val db = createFileBackedDb(dbFile)
            val storageManager = AttachmentStorageManager(File(rootTemp, "zamira_attachments"), stagingRootDir = File(rootTemp, "zamira_attachment_staging"))
            val dbCoord = DatabaseOperationCoordinator(isMainThread = { false })
            val attCoord = AttachmentOperationCoordinator()

            val now = 1_767_225_600_000L
            seedBusinessAndOwner(db, "biz-corrupt", "owner-corrupt", now)

            val bytes = "Lampiran Asli".toByteArray()
            val copied = storageManager.copyFromStream(
                businessId = "biz-corrupt",
                attachmentId = "att-corrupt",
                rawFileName = "bukti.jpg",
                openInputStream = { ByteArrayInputStream(bytes) }
            ) as StagedAttachmentCopyOutcome.Success

            db.attachmentDao().insertSync(
                AttachmentRepositoryWriteAccess,
                AttachmentEntity(
                    id = "att-corrupt",
                    businessId = "biz-corrupt",
                    fileName = "bukti.jpg",
                    mimeType = "image/jpeg",
                    fileSizeBytes = copied.fileSizeBytes,
                    storagePath = copied.normalizedStoragePath,
                    checksumSha256 = copied.checksumSha256,
                    attachmentType = AttachmentType.PAYMENT_PROOF.name,
                    status = AttachmentStatus.ACTIVE.name,
                    createdByUserId = "owner-corrupt",
                    createdAt = now
                )
            )

            // Corrupt the physical file while keeping same size -> SHA mismatch
            copied.managedFile.writeBytes("Lampiran Pals".toByteArray())

            val snapshotter = SafeDatabaseSnapshotter(db, dbCoord)
            val collector = ActiveAttachmentCollector(db, dbCoord, attCoord, storageManager)

            try {
                kotlinx.coroutines.withContext(Dispatchers.IO) {
                    dbCoord.withMaintenanceWithAccess { dbAccess ->
                        attCoord.withSnapshotOperationWithAccess { attAccess ->
                            val snap = snapshotter.captureConsistentSnapshot(dbAccess, File(rootTemp, "db.sqlite"))
                            collector.collectAndPackagePayload(
                                databaseAccess = dbAccess,
                                attachmentAccess = attAccess,
                                backupId = "bkp-corrupt",
                                createdAtUtcMillis = now,
                                appVersionName = "1.0.0",
                                kdfParameters = BackupKdfParameters(),
                                databaseSnapshot = snap,
                                outputPayloadZipFile = File(rootTemp, "payload.zip")
                            )
                        }
                    }
                }
                fail("Expected ATTACHMENT_MISSING_OR_CORRUPT")
            } catch (e: BackupExecutionException) {
                assertEquals(BackupFailureReason.ATTACHMENT_MISSING_OR_CORRUPT, e.reason)
            }

            // Now delete the physical file -> Missing must also fail
            copied.managedFile.delete()
            try {
                kotlinx.coroutines.withContext(Dispatchers.IO) {
                    dbCoord.withMaintenanceWithAccess { dbAccess ->
                        attCoord.withSnapshotOperationWithAccess { attAccess ->
                            val snap = snapshotter.captureConsistentSnapshot(dbAccess, File(rootTemp, "db2.sqlite"))
                            collector.collectAndPackagePayload(
                                databaseAccess = dbAccess,
                                attachmentAccess = attAccess,
                                backupId = "bkp-missing",
                                createdAtUtcMillis = now,
                                appVersionName = "1.0.0",
                                kdfParameters = BackupKdfParameters(),
                                databaseSnapshot = snap,
                                outputPayloadZipFile = File(rootTemp, "payload2.zip")
                            )
                        }
                    }
                }
                fail("Expected ATTACHMENT_MISSING_OR_CORRUPT")
            } catch (e: BackupExecutionException) {
                assertEquals(BackupFailureReason.ATTACHMENT_MISSING_OR_CORRUPT, e.reason)
            }

            assertEquals(AttachmentOperationPhase.IDLE, attCoord.operationState.value.phase)
        }
    }

    @Test
    fun `B33 rejects traversal storage paths and cleans gates on cancellation`() = runBlocking {
        withTimeout(15_000L) {
            // Traversal & absolute paths are blocked both by storage validator and G14 SQLite trigger
            assertFalse(AttachmentStorageManager.isValidManagedRelativePath("../outside/secret.txt"))
            assertFalse(AttachmentStorageManager.isValidManagedRelativePath("/etc/passwd"))

            val rootTemp = createTempDir("b33_unsafe_")
            val dbFile = File(rootTemp, "app.db")
            val db = createFileBackedDb(dbFile)
            val storageManager = AttachmentStorageManager(File(rootTemp, "zamira_attachments"), stagingRootDir = File(rootTemp, "zamira_attachment_staging"))
            val dbCoord = DatabaseOperationCoordinator(isMainThread = { false })
            val attCoord = AttachmentOperationCoordinator()

            val now = 1_767_225_600_000L
            seedBusinessAndOwner(db, "biz-unsafe", "owner-unsafe", now)

            db.attachmentDao().insertSync(
                AttachmentRepositoryWriteAccess,
                AttachmentEntity(
                    id = "att-trav",
                    businessId = "biz-unsafe",
                    fileName = "secret.txt",
                    mimeType = "text/plain",
                    fileSizeBytes = 10L,
                    storagePath = "biz-unsafe/att-trav/.tmp.secret.txt",
                    checksumSha256 = "a".repeat(64),
                    attachmentType = AttachmentType.OTHER.name,
                    status = AttachmentStatus.ACTIVE.name,
                    createdByUserId = "owner-unsafe",
                    createdAt = now
                )
            )

            val snapshotter = SafeDatabaseSnapshotter(db, dbCoord)
            val collector = ActiveAttachmentCollector(db, dbCoord, attCoord, storageManager)

            try {
                kotlinx.coroutines.withContext(Dispatchers.IO) {
                    dbCoord.withMaintenanceWithAccess { dbAccess ->
                        attCoord.withSnapshotOperationWithAccess { attAccess ->
                            val snap = snapshotter.captureConsistentSnapshot(dbAccess, File(rootTemp, "db.sqlite"))
                            collector.collectAndPackagePayload(
                                databaseAccess = dbAccess,
                                attachmentAccess = attAccess,
                                backupId = "bkp-trav",
                                createdAtUtcMillis = now,
                                appVersionName = "1.0.0",
                                kdfParameters = BackupKdfParameters(),
                                databaseSnapshot = snap,
                                outputPayloadZipFile = File(rootTemp, "payload.zip")
                            )
                        }
                    }
                }
                fail("Expected ATTACHMENT_UNSAFE_PATH")
            } catch (e: BackupExecutionException) {
                assertEquals(BackupFailureReason.ATTACHMENT_UNSAFE_PATH, e.reason)
            }

            // Cancellation check releases gate cleanly
            try {
                kotlinx.coroutines.withContext(Dispatchers.IO) {
                    dbCoord.withMaintenanceWithAccess { dbAccess ->
                        attCoord.withSnapshotOperationWithAccess { attAccess ->
                            val snap = snapshotter.captureConsistentSnapshot(dbAccess, File(rootTemp, "db2.sqlite"))
                            collector.collectAndPackagePayload(
                                databaseAccess = dbAccess,
                                attachmentAccess = attAccess,
                                backupId = "bkp-cancel",
                                createdAtUtcMillis = now,
                                appVersionName = "1.0.0",
                                kdfParameters = BackupKdfParameters(),
                                databaseSnapshot = snap,
                                outputPayloadZipFile = File(rootTemp, "payload2.zip"),
                                checkCancelled = { throw CancellationException("Cancelled mid collection") }
                            )
                        }
                    }
                }
                fail("Expected CancellationException")
            } catch (_: CancellationException) {
                // Expected
            }
            assertEquals(AttachmentOperationPhase.IDLE, attCoord.operationState.value.phase)
        }
    }

    private fun createTempDir(prefix: String): File =
        File(context.cacheDir, "$prefix${UUID.randomUUID()}").apply { mkdirs() }.also { tempDirs.add(it) }

    private fun createFileBackedDb(dbFile: File): AppDatabase {
        return Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
            .addCallback(AppDatabase.constraintCallback)
            .allowMainThreadQueries()
            .build()
            .also {
                openDatabases.add(it)
                it.openHelper.writableDatabase
            }
    }

    private suspend fun seedBusinessAndOwner(
        db: AppDatabase,
        businessId: String,
        ownerId: String,
        now: Long
    ) {
        db.businessDao().insert(
            BusinessEntity(
                id = businessId,
                centralBusinessId = null,
                businessName = "Zamira Collector Test",
                ownerName = "Pemilik",
                ownerPhone = "081234567890",
                businessAddress = "Jl. Test",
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
                phone = "081234567890",
                role = UserRole.OWNER.name,
                pinHash = "hash",
                pinSalt = "salt",
                status = UserStatus.ACTIVE.name,
                createdAt = now,
                lastLoginAt = now,
                mustChangePin = 0
            )
        )
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
