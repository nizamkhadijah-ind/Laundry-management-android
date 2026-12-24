package com.nizamkhadijah.laundrymanagement.data.backup

import android.content.Context
import android.net.Uri
import com.nizamkhadijah.laundrymanagement.BuildConfig
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMaintenanceInProgressException
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMaintenanceReentrantException
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMaintenanceTimeoutException
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.domain.attachment.AttachmentOperationCoordinator
import com.nizamkhadijah.laundrymanagement.domain.attachment.AttachmentSnapshotInProgressException
import com.nizamkhadijah.laundrymanagement.domain.attachment.AttachmentSnapshotReentrantException
import com.nizamkhadijah.laundrymanagement.domain.attachment.AttachmentSnapshotTimeoutException
import com.nizamkhadijah.laundrymanagement.domain.attachment.AttachmentStorageManager
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupExecutionException
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupExecutionResult
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupFailureReason
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupJobRecord
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupJobStatus
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupKdfParameters
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupProgress
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupStage
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupVerificationSummary
import com.nizamkhadijah.laundrymanagement.domain.backup.EncryptedBackupArchiveCodec
import com.nizamkhadijah.laundrymanagement.domain.backup.FullBackupRepository
import com.nizamkhadijah.laundrymanagement.domain.backup.SafVerificationStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.security.LeaseExecutionResult
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import com.nizamkhadijah.laundrymanagement.domain.security.SessionMutationLease
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.Arrays
import java.util.UUID
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Coordinates end-to-end encrypted FULL BACKUP creation, integrity verification, and SAF export.
 *
 * Lock ordering contract (never inverted):
 * 1. Session validation / [SessionMutationLease]
 * 2. [DatabaseOperationCoordinator]
 * 3. [AttachmentOperationCoordinator]
 * 4. Repository mutex (`backupMutex` does not overlap with normal operation locks except serializing backup jobs)
 * 5. [ProcessAuthSessionStore] `stateLock` via `executeWithVerifiedLease`
 * 6. SQLite / Room access
 *
 * Releases DB maintenance and attachment snapshot gates immediately after snapshot & attachment
 * staging complete, before PBKDF2/AES-GCM encryption and SAF streaming run.
 */
class FullBackupCoordinator(
    private val context: Context,
    private val database: AppDatabase,
    private val sessionStore: ProcessAuthSessionStore,
    private val databaseOperationCoordinator: DatabaseOperationCoordinator,
    private val attachmentOperationCoordinator: AttachmentOperationCoordinator,
    private val attachmentStorageManager: AttachmentStorageManager,
    private val jobLedgerStore: BackupJobLedgerStore,
    private val safBackupExporter: SafBackupExporter = SafBackupExporter(context),
    private val codec: EncryptedBackupArchiveCodec = EncryptedBackupArchiveCodec(),
    private val snapshotter: SafeDatabaseSnapshotter = SafeDatabaseSnapshotter(
        database = database,
        databaseOperationCoordinator = databaseOperationCoordinator
    ),
    private val collector: ActiveAttachmentCollector = ActiveAttachmentCollector(
        database = database,
        databaseOperationCoordinator = databaseOperationCoordinator,
        attachmentOperationCoordinator = attachmentOperationCoordinator,
        attachmentStorageManager = attachmentStorageManager
    ),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val jobIdGenerator: () -> String = { UUID.randomUUID().toString() },
    private val appVersionName: String = BuildConfig.VERSION_NAME,
    private val maintenanceDrainTimeoutMillis: Long = DatabaseOperationCoordinator.DEFAULT_MAINTENANCE_TIMEOUT_MILLIS,
    private val attachmentDrainTimeoutMillis: Long = AttachmentOperationCoordinator.DEFAULT_SNAPSHOT_TIMEOUT_MILLIS,
    private val stagingParentDir: File = File(context.applicationContext.filesDir, BACKUP_STAGING_DIR_NAME),
    private val beforeSnapshotHook: (suspend () -> Unit)? = null,
    private val postDatabaseMaintenanceReleasedHook: (suspend () -> Unit)? = null,
    private val postPayloadStagedHook: (suspend () -> Unit)? = null,
    private val isRestoreBlockingProvider: () -> Boolean = { false }
) : FullBackupRepository {

    private val backupMutex = Mutex()
    private val ledgerReconcileMutex = Mutex()
    private val _progress = MutableStateFlow(BackupProgress())
    override val progress: StateFlow<BackupProgress> = _progress.asStateFlow()
    override val lastJobRecord: Flow<BackupJobRecord?> = jobLedgerStore.lastJobRecord
    override val lastCompletedAtUtcMillis: Flow<Long?> = jobLedgerStore.lastCompletedAtUtcMillis

    override suspend fun reconcileStaleRunningJobsOnStartup(): BackupJobRecord? {
        return ledgerReconcileMutex.withLock {
            if (backupMutex.isLocked) {
                return@withLock null
            }
            try {
                withContext(ioDispatcher) {
                    jobLedgerStore.reconcileStaleRunningJob(clock())
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                null
            }
        }
    }

    override suspend fun createAndExportFullBackup(
        passwordChars: CharArray,
        targetUri: Uri,
        kdfParameters: BackupKdfParameters,
        destinationCreatedForThisExport: Boolean
    ): BackupExecutionResult {
        val workingPassword = passwordChars.copyOf()
        Arrays.fill(passwordChars, '\u0000')

        if (isRestoreBlockingProvider()) {
            Arrays.fill(workingPassword, '\u0000')
            return BackupExecutionResult.Failure(
                job = null,
                reason = BackupFailureReason.DATABASE_MAINTENANCE_BUSY,
                message = "Pemulihan backup sedang berlangsung atau menunggu restart. Selesaikan pemulihan terlebih dahulu."
            )
        }

        if (!backupMutex.tryLock()) {
            Arrays.fill(workingPassword, '\u0000')
            return BackupExecutionResult.Failure(
                job = null,
                reason = BackupFailureReason.DATABASE_MAINTENANCE_BUSY,
                message = "Proses backup lain sedang berjalan. Tunggu hingga selesai."
            )
        }

        val jobId = jobIdGenerator()
        val jobStagingDir = File(stagingParentDir, jobId)
        var ledgerRecord: BackupJobRecord? = null
        var recordedAttachments = 0

        return try {
            withContext(ioDispatcher) {
                val activeCoroutineContext = coroutineContext
                val checkCancelled = { activeCoroutineContext.ensureActive() }

                ledgerReconcileMutex.withLock {
                    jobLedgerStore.reconcileStaleRunningJob(clock())
                }

                if (workingPassword.size < EncryptedBackupArchiveCodec.MIN_PASSWORD_LENGTH ||
                    workingPassword.all { it.isWhitespace() }
                ) {
                    throw BackupExecutionException(
                        BackupFailureReason.INVALID_PASSWORD,
                        "Kata sandi backup minimal harus ${EncryptedBackupArchiveCodec.MIN_PASSWORD_LENGTH} karakter."
                    )
                }
                if (targetUri == Uri.EMPTY || targetUri.scheme.isNullOrBlank()) {
                    throw BackupExecutionException(
                        BackupFailureReason.INVALID_EXPORT_URI,
                        "Lokasi tujuan ekspor file backup belum dipilih."
                    )
                }

                // Step 1: Authorize active OWNER session under short DB read lease (released before maintenance)
                val authLease = sessionStore.acquireMutationLease()
                    ?: throw BackupExecutionException(
                        BackupFailureReason.UNAUTHORIZED_ROLE,
                        "Sesi pengguna tidak aktif. Masuk kembali sebagai Pemilik (Owner) untuk membuat backup."
                    )
                val (verifiedBusinessId, verifiedOwnerId) = try {
                    databaseOperationCoordinator.withDatabaseOperationWithAccess { dbAccess ->
                        databaseOperationCoordinator.withDatabaseOperationBlocking(dbAccess) {
                            verifyActiveOwnerWithLease(authLease)
                        }
                    }
                } finally {
                    authLease.close()
                }

                checkCancelled()
                val startedAt = clock()
                ledgerRecord = jobLedgerStore.markRunning(
                    jobId = jobId,
                    businessId = verifiedBusinessId,
                    initiatedByUserId = verifiedOwnerId,
                    startedAtUtcMillis = startedAt,
                    schemaVersion = AppDatabase.DATABASE_VERSION
                )

                _progress.value = BackupProgress(
                    jobId = jobId,
                    stage = BackupStage.PREPARING,
                    statusDetail = "Menyiapkan backup penuh terenkripsi..."
                )

                if (!jobStagingDir.exists() && !jobStagingDir.mkdirs() && !jobStagingDir.exists()) {
                    throw BackupExecutionException(
                        BackupFailureReason.INSUFFICIENT_STORAGE,
                        "Gagal menyiapkan direktori staging backup."
                    )
                }

                val stagingDbFile = File(jobStagingDir, EncryptedBackupArchiveCodec.DATABASE_ENTRY_NAME)
                val stagingPayloadZip = File(jobStagingDir, "payload.tmp.zip")
                val stagingEncryptedArchive = File(jobStagingDir, "archive.tmp.zmbk")
                val verifyTempDir = File(jobStagingDir, "verify_tmp")

                // Step 2: Acquire Session lease -> Exclusive DB maintenance -> Exclusive Attachment snapshot
                val maintenanceSessionLease = sessionStore.acquireMutationLease()
                    ?: throw BackupExecutionException(
                        BackupFailureReason.UNAUTHORIZED_ROLE,
                        "Sesi Pemilik berakhir sebelum snapshot dimulai."
                    )

                val stagedPayload: CollectedBackupPayload = try {
                    _progress.value = BackupProgress(
                        jobId = jobId,
                        stage = BackupStage.DRAINING_AND_SNAPSHOT,
                        statusDetail = "Menjeda transaksi & membuat snapshot database konsisten..."
                    )
                    beforeSnapshotHook?.invoke()
                    checkCancelled()

                    databaseOperationCoordinator.withMaintenanceEarlyRelease(
                        timeoutMillis = maintenanceDrainTimeoutMillis
                    ) { dbAccess, releaseDbMaintenance ->
                        attachmentOperationCoordinator.withSnapshotOperationWithAccess(
                            timeoutMillis = attachmentDrainTimeoutMillis
                        ) { attAccess ->
                            // FASE A (DB -> Attachment both exclusive):
                            // Verify Owner session, capture SQLite snapshot, and read ACTIVE
                            // attachment metadata from the exact same quiescent transactional state.
                            checkCancelled()
                            databaseOperationCoordinator.withDatabaseOperationBlocking(dbAccess) {
                                verifyActiveOwnerWithLease(maintenanceSessionLease)
                            }

                            val dbSnapshot = snapshotter.captureConsistentSnapshot(
                                databaseAccess = dbAccess,
                                targetSnapshotFile = stagingDbFile,
                                checkCancelled = checkCancelled
                            )
                            val activeAttachmentEntities = collector.collectActiveAttachmentMetadata(
                                databaseAccess = dbAccess,
                                checkCancelled = checkCancelled
                            )

                            // Release DB maintenance & session lease immediately before attachment
                            // file hashing and ZIP compression. AttachmentOperationCoordinator remains
                            // in SNAPSHOT_ACTIVE so all attachment mutations/deletes stay blocked.
                            releaseDbMaintenance()
                            maintenanceSessionLease.close()
                            postDatabaseMaintenanceReleasedHook?.invoke()

                            // FASE B (Attachment gate only; DB maintenance is now IDLE):
                            _progress.value = BackupProgress(
                                jobId = jobId,
                                stage = BackupStage.COLLECTING_ATTACHMENTS,
                                statusDetail = "Mengumpulkan & memverifikasi lampiran aktif..."
                            )

                            collector.verifyAndPackageAttachmentsPayload(
                                attachmentAccess = attAccess,
                                activeEntities = activeAttachmentEntities,
                                backupId = jobId,
                                createdAtUtcMillis = startedAt,
                                appVersionName = appVersionName,
                                kdfParameters = kdfParameters,
                                databaseSnapshot = dbSnapshot,
                                outputPayloadZipFile = stagingPayloadZip,
                                onAttachmentProcessed = { processed, total ->
                                    recordedAttachments = total
                                    _progress.value = BackupProgress(
                                        jobId = jobId,
                                        stage = BackupStage.COLLECTING_ATTACHMENTS,
                                        statusDetail = "Memverifikasi lampiran ($processed/$total)...",
                                        processedAttachments = processed,
                                        totalAttachments = total
                                    )
                                },
                                checkCancelled = checkCancelled
                            )
                        }
                    }
                } finally {
                    maintenanceSessionLease.close()
                }
                // FASE C: Both DB maintenance and Attachment snapshot gates are now RELEASED cleanly!

                recordedAttachments = stagedPayload.manifest.attachments.size
                postPayloadStagedHook?.invoke()
                checkCancelled()

                // Remove staging unencrypted DB copy early once packaged into payload zip.
                if (stagingDbFile.exists()) {
                    stagingDbFile.delete()
                }

                // Step 3: Encrypt payload ZIP -> .zmbk
                _progress.value = BackupProgress(
                    jobId = jobId,
                    stage = BackupStage.ENCRYPTING,
                    statusDetail = "Mengenkripsi arsip backup (AES-256-GCM)...",
                    processedAttachments = recordedAttachments,
                    totalAttachments = recordedAttachments
                )
                codec.encryptArchive(
                    payloadZipFile = stagedPayload.payloadZipFile,
                    outputArchiveFile = stagingEncryptedArchive,
                    passwordChars = workingPassword,
                    kdfParameters = kdfParameters,
                    checkCancelled = checkCancelled
                )

                // Delete unencrypted payload zip immediately after encryption succeeds.
                if (stagingPayloadZip.exists()) {
                    stagingPayloadZip.delete()
                }

                checkCancelled()

                // Step 4: Verify encrypted archive integrity & decrypted entry checksums
                _progress.value = BackupProgress(
                    jobId = jobId,
                    stage = BackupStage.VERIFYING,
                    statusDetail = "Memverifikasi integritas arsip terenkripsi...",
                    processedAttachments = recordedAttachments,
                    totalAttachments = recordedAttachments
                )
                codec.verifyEncryptedArchive(
                    archiveFile = stagingEncryptedArchive,
                    passwordChars = workingPassword,
                    tempVerifyDir = verifyTempDir,
                    expectedManifest = stagedPayload.manifest,
                    checkCancelled = checkCancelled
                )

                checkCancelled()

                // Step 5: Export via SAF
                _progress.value = BackupProgress(
                    jobId = jobId,
                    stage = BackupStage.EXPORTING_SAF,
                    statusDetail = "Mengekspor arsip backup ke lokasi pilihan Anda...",
                    processedAttachments = recordedAttachments,
                    totalAttachments = recordedAttachments
                )
                val exportOutcome = safBackupExporter.exportToUri(
                    encryptedArchiveFile = stagingEncryptedArchive,
                    targetUri = targetUri,
                    passwordChars = workingPassword,
                    expectedManifest = stagedPayload.manifest,
                    verifyTempDir = File(jobStagingDir, "saf_verify_tmp"),
                    destinationCreatedForThisExport = destinationCreatedForThisExport,
                    checkCancelled = checkCancelled
                )

                val finishedAt = clock()
                val completedJob = jobLedgerStore.markCompleted(
                    jobId = jobId,
                    finishedAtUtcMillis = finishedAt,
                    attachmentCount = recordedAttachments,
                    archiveSizeBytes = exportOutcome.exportedBytes,
                    safVerificationStatus = exportOutcome.verificationStatus
                )
                val completionDetail = when (exportOutcome.verificationStatus) {
                    SafVerificationStatus.VERIFIED_RE_READ ->
                        "Backup penuh terenkripsi selesai dan lolos verifikasi baca ulang SAF."
                    SafVerificationStatus.UNVERIFIABLE_PROVIDER_NO_READ ->
                        "Backup diekspor, namun penyedia SAF tidak mendukung verifikasi baca ulang."
                }
                _progress.value = BackupProgress(
                    jobId = jobId,
                    stage = BackupStage.COMPLETED,
                    statusDetail = completionDetail,
                    processedAttachments = recordedAttachments,
                    totalAttachments = recordedAttachments
                )
                BackupExecutionResult.Success(
                    job = completedJob,
                    manifest = stagedPayload.manifest,
                    archiveSizeBytes = exportOutcome.exportedBytes,
                    safVerificationStatus = exportOutcome.verificationStatus,
                    safVerificationDetail = exportOutcome.verificationDetail
                )
            }
        } catch (ce: CancellationException) {
            withContext(NonCancellable) {
                val cancelledMessage = "Proses backup dibatalkan sebelum selesai."
                if (ledgerRecord != null) {
                    jobLedgerStore.markTerminalFailure(
                        jobId = jobId,
                        status = BackupJobStatus.CANCELLED,
                        finishedAtUtcMillis = clock(),
                        errorSummary = cancelledMessage,
                        attachmentCount = recordedAttachments
                    )
                }
                _progress.value = BackupProgress(
                    jobId = jobId,
                    stage = BackupStage.CANCELLED,
                    statusDetail = cancelledMessage,
                    processedAttachments = recordedAttachments,
                    totalAttachments = recordedAttachments
                )
            }
            throw ce
        } catch (t: Throwable) {
            val mapped = mapFailure(t)
            val failedJob = if (ledgerRecord != null) {
                withContext(NonCancellable) {
                    jobLedgerStore.markTerminalFailure(
                        jobId = jobId,
                        status = BackupJobStatus.FAILED,
                        finishedAtUtcMillis = clock(),
                        errorSummary = mapped.second,
                        attachmentCount = recordedAttachments
                    )
                }
            } else {
                null
            }
            _progress.value = BackupProgress(
                jobId = jobId,
                stage = BackupStage.FAILED,
                statusDetail = mapped.second,
                processedAttachments = recordedAttachments,
                totalAttachments = recordedAttachments
            )
            BackupExecutionResult.Failure(
                job = failedJob,
                reason = mapped.first,
                message = mapped.second,
                cause = t
            )
        } finally {
            Arrays.fill(workingPassword, '\u0000')
            jobStagingDir.deleteRecursively()
            backupMutex.unlock()
        }
    }

    override suspend fun verifyEncryptedArchive(
        archiveUri: Uri,
        passwordChars: CharArray
    ): BackupVerificationSummary {
        val workingPassword = passwordChars.copyOf()
        Arrays.fill(passwordChars, '\u0000')
        val verifyDir = File(stagingParentDir, "verify_${jobIdGenerator()}")
        return try {
            withContext(ioDispatcher) {
                val activeContext = coroutineContext
                if (archiveUri == Uri.EMPTY || archiveUri.scheme.isNullOrBlank()) {
                    throw BackupExecutionException(
                        BackupFailureReason.INVALID_EXPORT_URI,
                        "URI arsip backup tidak valid."
                    )
                }
                if (!verifyDir.exists()) {
                    verifyDir.mkdirs()
                }
                val tempArchiveFile = File(verifyDir, "archive_read.tmp.zmbk")
                val inputStream = context.applicationContext.contentResolver.openInputStream(archiveUri)
                    ?: throw BackupExecutionException(
                        BackupFailureReason.SAF_OPEN_FAILED,
                        "Tidak dapat membuka arsip backup dari lokasi yang dipilih."
                    )
                try {
                    inputStream.use { input ->
                        FileOutputStream(tempArchiveFile).use { out ->
                            val buf = ByteArray(32 * 1024)
                            while (true) {
                                activeContext.ensureActive()
                                val read = input.read(buf)
                                if (read < 0) break
                                if (read > 0) out.write(buf, 0, read)
                            }
                            out.flush()
                        }
                    }
                } catch (io: IOException) {
                    throw BackupExecutionException(
                        BackupFailureReason.SAF_OPEN_FAILED,
                        "Gagal membaca arsip backup untuk verifikasi: ${io.message ?: "IO error"}",
                        io
                    )
                }
                codec.verifyEncryptedArchive(
                    archiveFile = tempArchiveFile,
                    passwordChars = workingPassword,
                    tempVerifyDir = File(verifyDir, "zip_tmp"),
                    checkCancelled = { activeContext.ensureActive() }
                )
            }
        } finally {
            Arrays.fill(workingPassword, '\u0000')
            verifyDir.deleteRecursively()
        }
    }

    private fun verifyActiveOwnerWithLease(lease: SessionMutationLease): Pair<String, String> {
        return when (val check = sessionStore.executeWithVerifiedLease(lease) {
            val session = lease.session
            val business = database.businessDao().getBusinessByIdSync(session.businessId)
            if (business == null || business.businessStatus != "ACTIVE") {
                throw BackupExecutionException(
                    BackupFailureReason.UNAUTHORIZED_ROLE,
                    "Data usaha tidak aktif untuk membuat backup."
                )
            }
            val user = database.userDao().getUserByIdSync(session.ownerId)
            if (user == null ||
                user.businessId != session.businessId ||
                user.role != UserRole.OWNER.name ||
                user.status != UserStatus.ACTIVE.name
            ) {
                throw BackupExecutionException(
                    BackupFailureReason.UNAUTHORIZED_ROLE,
                    "Hanya Pemilik (Owner) aktif yang berhak membuat backup penuh."
                )
            }
            val persistedSessionId = session.userSessionId
            if (!persistedSessionId.isNullOrBlank()) {
                val persisted = database.userSessionDao().getSessionByIdSync(persistedSessionId)
                if (persisted == null ||
                    persisted.businessId != session.businessId ||
                    persisted.userId != session.ownerId ||
                    persisted.status != UserSessionStatus.ACTIVE.name
                ) {
                    throw BackupExecutionException(
                        BackupFailureReason.UNAUTHORIZED_ROLE,
                        "Sesi pengguna tidak lagi aktif di database lokal."
                    )
                }
            }
            session.businessId to session.ownerId
        }) {
            is LeaseExecutionResult.Executed -> check.value
            is LeaseExecutionResult.Invalidated -> {
                throw BackupExecutionException(
                    BackupFailureReason.UNAUTHORIZED_ROLE,
                    "Sesi berubah atau terkunci saat proses backup berlangsung."
                )
            }
        }
    }

    private fun mapFailure(t: Throwable): Pair<BackupFailureReason, String> = when (t) {
        is BackupExecutionException -> t.reason to t.message.orEmpty().ifBlank {
            "Proses backup gagal."
        }
        is DatabaseMaintenanceTimeoutException,
        is AttachmentSnapshotTimeoutException -> {
            BackupFailureReason.DATABASE_MAINTENANCE_TIMEOUT to
                "Batas waktu menunggu transaksi selesai tercapai. Coba lagi saat transaksi tidak sibuk."
        }
        is DatabaseMaintenanceInProgressException,
        is DatabaseMaintenanceReentrantException,
        is AttachmentSnapshotInProgressException,
        is AttachmentSnapshotReentrantException -> {
            BackupFailureReason.DATABASE_MAINTENANCE_BUSY to
                "Sistem sedang menjalankan maintenance atau snapshot lain."
        }
        else -> {
            BackupFailureReason.UNEXPECTED_ERROR to
                (t.message ?: "Terjadi kesalahan saat membuat arsip backup.")
        }
    }

    companion object {
        const val BACKUP_STAGING_DIR_NAME = "zamira_backup_staging"
    }
}
