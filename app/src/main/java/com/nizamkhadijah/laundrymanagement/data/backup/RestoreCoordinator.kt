package com.nizamkhadijah.laundrymanagement.data.backup

import android.content.Context
import android.net.Uri
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMaintenanceInProgressException
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMaintenanceReentrantException
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMaintenanceTimeoutException
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.domain.attachment.AttachmentOperationCoordinator
import com.nizamkhadijah.laundrymanagement.domain.attachment.AttachmentSnapshotInProgressException
import com.nizamkhadijah.laundrymanagement.domain.attachment.AttachmentSnapshotReentrantException
import com.nizamkhadijah.laundrymanagement.domain.attachment.AttachmentSnapshotTimeoutException
import com.nizamkhadijah.laundrymanagement.domain.backup.BusinessIdentityValidationMode
import com.nizamkhadijah.laundrymanagement.domain.backup.EncryptedBackupArchiveCodec
import com.nizamkhadijah.laundrymanagement.domain.backup.PostStartupRestoreOutcome
import com.nizamkhadijah.laundrymanagement.domain.backup.RestoreActivationJournal
import com.nizamkhadijah.laundrymanagement.domain.backup.RestoreActivationState
import com.nizamkhadijah.laundrymanagement.domain.backup.RestoreConfirmationResult
import com.nizamkhadijah.laundrymanagement.domain.backup.RestoreExecutionException
import com.nizamkhadijah.laundrymanagement.domain.backup.RestoreFailureReason
import com.nizamkhadijah.laundrymanagement.domain.backup.RestoreJournalReadResult
import com.nizamkhadijah.laundrymanagement.domain.backup.RestorePreparationResult
import com.nizamkhadijah.laundrymanagement.domain.backup.RestoreProgress
import com.nizamkhadijah.laundrymanagement.domain.backup.RestoreRepository
import com.nizamkhadijah.laundrymanagement.domain.backup.RestoreStage
import com.nizamkhadijah.laundrymanagement.domain.backup.RestoreSummaryPreview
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Coordinates end-to-end encrypted archive staging, AEAD authentication, isolated Room migration,
 * SQLite integrity + foreign key checks, attachment staging, and atomic cold-start scheduling.
 *
 * Active database files and `<filesDir>/zamira_attachments/` are NEVER modified here; actual swaps
 * happen exclusively in [ColdStartRestoreActivationManager] before [AppDatabase] initializes.
 */
class RestoreCoordinator(
    private val context: Context,
    private val database: AppDatabase,
    private val sessionStore: ProcessAuthSessionStore,
    private val databaseOperationCoordinator: DatabaseOperationCoordinator,
    private val attachmentOperationCoordinator: AttachmentOperationCoordinator,
    private val activationManager: ColdStartRestoreActivationManager,
    private val codec: EncryptedBackupArchiveCodec = EncryptedBackupArchiveCodec(),
    private val databaseValidator: RestoreStagingDatabaseValidator = RestoreStagingDatabaseValidator(context),
    private val attachmentStager: RestoreAttachmentStager = RestoreAttachmentStager(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val restoreIdGenerator: () -> String = { UUID.randomUUID().toString() },
    private val maintenanceDrainTimeoutMillis: Long = DatabaseOperationCoordinator.DEFAULT_MAINTENANCE_TIMEOUT_MILLIS,
    private val attachmentDrainTimeoutMillis: Long = AttachmentOperationCoordinator.DEFAULT_SNAPSHOT_TIMEOUT_MILLIS,
    private val afterStreamCopyHook: (suspend () -> Unit)? = null
) : RestoreRepository {

    private data class PreparedCandidate(
        val summary: RestoreSummaryPreview,
        val candidateRootDir: File,
        val stagedDatabaseFile: File,
        val stagedAttachmentsDir: File
    )

    private val journalStore: PendingRestoreJournalStore = activationManager.journalStore
    private val restoreMutex = Mutex()
    private val candidateLock = Any()
    private var preparedCandidate: PreparedCandidate? = null

    private val _progress = MutableStateFlow(RestoreProgress())
    override val progress: StateFlow<RestoreProgress> = _progress.asStateFlow()

    private val _preparedSummary = MutableStateFlow<RestoreSummaryPreview?>(null)
    override val preparedSummary: StateFlow<RestoreSummaryPreview?> = _preparedSummary.asStateFlow()

    private val _hasPendingActivation = MutableStateFlow(activationManager.hasUnstartedPendingActivation())
    override val hasPendingActivation: StateFlow<Boolean> = _hasPendingActivation.asStateFlow()

    private val _postStartupOutcome = MutableStateFlow(journalStore.readLastResultOrNull())
    override val postStartupOutcome: StateFlow<PostStartupRestoreOutcome?> = _postStartupOutcome.asStateFlow()

    override fun refreshStateFromWorkspace() {
        _hasPendingActivation.value = activationManager.hasUnstartedPendingActivation()
        _postStartupOutcome.value = journalStore.readLastResultOrNull()
    }

    override fun dismissPostStartupOutcome() {
        journalStore.clearLastResult()
        _postStartupOutcome.value = null
    }

    override suspend fun prepareRestoreFromUri(
        archiveUri: Uri,
        passwordChars: CharArray,
        businessIdentityValidationMode: BusinessIdentityValidationMode
    ): RestorePreparationResult {
        val workingPassword = passwordChars.copyOf()
        Arrays.fill(passwordChars, '\u0000')

        if (!restoreMutex.tryLock()) {
            Arrays.fill(workingPassword, '\u0000')
            return RestorePreparationResult.Failure(
                reason = RestoreFailureReason.RESTORE_ALREADY_IN_PROGRESS,
                message = "Proses pemulihan lain sedang berjalan. Tunggu hingga selesai."
            )
        }

        val restoreId = restoreIdGenerator()
        val candidateDir = File(journalStore.candidatesDir, restoreId)
        var candidateKept = false

        return try {
            withContext(ioDispatcher) {
                val activeCoroutineContext = coroutineContext
                val checkCancelled = { activeCoroutineContext.ensureActive() }

                when (val journalCheck = journalStore.readJournalClassified()) {
                    is RestoreJournalReadResult.Valid -> throw RestoreExecutionException(
                        RestoreFailureReason.RESTORE_ALREADY_IN_PROGRESS,
                        "Sudah ada pemulihan yang dijadwalkan untuk diaktifkan saat aplikasi dibuka ulang."
                    )
                    is RestoreJournalReadResult.Corrupt -> throw RestoreExecutionException(
                        RestoreFailureReason.CORRUPT_RESTORE_JOURNAL,
                        "Jurnal pemulihan sebelumnya rusak (${journalCheck.reason}). Operasi restore baru diblokir demi keamanan data."
                    )
                    RestoreJournalReadResult.Absent -> Unit
                }
                if (databaseOperationCoordinator.maintenanceState.value.isBlockingNewOperations) {
                    throw RestoreExecutionException(
                        RestoreFailureReason.DATABASE_MAINTENANCE_BUSY,
                        "Database sedang berada dalam mode maintenance backup/lainnya. Tunggu hingga selesai."
                    )
                }

                if (workingPassword.size < EncryptedBackupArchiveCodec.MIN_PASSWORD_LENGTH ||
                    workingPassword.all { it.isWhitespace() }
                ) {
                    throw RestoreExecutionException(
                        RestoreFailureReason.INVALID_PASSWORD,
                        "Kata sandi arsip backup minimal harus ${EncryptedBackupArchiveCodec.MIN_PASSWORD_LENGTH} karakter."
                    )
                }
                if (archiveUri == Uri.EMPTY || archiveUri.scheme.isNullOrBlank()) {
                    throw RestoreExecutionException(
                        RestoreFailureReason.INVALID_ARCHIVE_URI,
                        "File arsip backup (.zmbk) belum dipilih atau URI tidak valid."
                    )
                }

                // Clear any older unconfirmed candidate before staging a new one.
                clearUnconfirmedPreparedCandidateLocked()

                // Verify active OWNER session via short DB lease (never writes active DB).
                val authLease = sessionStore.acquireMutationLease()
                    ?: throw RestoreExecutionException(
                        RestoreFailureReason.UNAUTHORIZED_ROLE,
                        "Sesi pengguna tidak aktif. Masuk kembali sebagai Pemilik (Owner) untuk memulihkan backup."
                    )
                val activeBusiness = try {
                    databaseOperationCoordinator.withDatabaseOperationWithAccess { dbAccess ->
                        databaseOperationCoordinator.withDatabaseOperationBlocking(dbAccess) {
                            verifyActiveOwnerAndBusinessWithLease(authLease)
                        }
                    }
                } finally {
                    authLease.close()
                }

                checkCancelled()
                journalStore.ensureWorkspaceExists()
                if (!candidateDir.exists() && !candidateDir.mkdirs() && !candidateDir.exists()) {
                    throw RestoreExecutionException(
                        RestoreFailureReason.INSUFFICIENT_STORAGE,
                        "Gagal menyiapkan direktori staging pemulihan privat aplikasi."
                    )
                }

                val stagedArchiveCopy = File(candidateDir, "archive_input.tmp.zmbk")
                val decryptWorkDir = File(candidateDir, "decrypt_tmp")
                val extractedRawDb = File(candidateDir, "extracted_raw.sqlite")
                val extractedAttachmentsDir = File(candidateDir, "extracted_att")
                val stagedMigratedDb = File(candidateDir, STAGED_DATABASE_FILE_NAME)
                val stagedAttachmentsDir = File(candidateDir, STAGED_ATTACHMENTS_DIR_NAME)

                // Step 1: Stream SAF archive to isolated staging without loading full archive into RAM
                _progress.value = RestoreProgress(
                    restoreId = restoreId,
                    stage = RestoreStage.READING_ARCHIVE,
                    statusDetail = "Membaca arsip backup terenkripsi ke staging privat..."
                )
                streamUriToFile(
                    archiveUri = archiveUri,
                    targetFile = stagedArchiveCopy,
                    checkCancelled = checkCancelled
                )
                afterStreamCopyHook?.invoke()
                checkCancelled()

                // Step 2: AEAD authentication + header & strict ZIP verification + extraction
                _progress.value = RestoreProgress(
                    restoreId = restoreId,
                    stage = RestoreStage.VERIFYING_ARCHIVE,
                    statusDetail = "Mengautentikasi kata sandi & memverifikasi integritas arsip..."
                )
                val extracted = codec.decryptAndExtractForRestore(
                    archiveFile = stagedArchiveCopy,
                    passwordChars = workingPassword,
                    tempDecryptDir = decryptWorkDir,
                    outputDatabaseFile = extractedRawDb,
                    outputAttachmentsDir = extractedAttachmentsDir,
                    checkCancelled = checkCancelled
                )

                // Delete copied archive & decrypt scratch folder promptly once payload is verified
                if (stagedArchiveCopy.exists()) stagedArchiveCopy.delete()
                if (decryptWorkDir.exists()) decryptWorkDir.deleteRecursively()
                checkCancelled()

                // Step 3: Isolated Room migration + PRAGMA integrity_check + foreign_key_check + business identity
                _progress.value = RestoreProgress(
                    restoreId = restoreId,
                    stage = RestoreStage.MIGRATING_AND_VALIDATING_DB,
                    statusDetail = "Memvalidasi skema database, integritas SQLite & identitas usaha..."
                )
                val validatedDb = databaseValidator.validateAndMigrateToStaging(
                    extractedDatabaseFile = extracted.extractedDatabaseFile,
                    stagingDatabaseOutputFile = stagedMigratedDb,
                    manifest = extracted.manifest,
                    expectedActiveBusiness = activeBusiness,
                    businessIdentityValidationMode = businessIdentityValidationMode,
                    checkCancelled = checkCancelled
                )
                if (extractedRawDb.exists()) extractedRawDb.delete()
                checkCancelled()

                // Step 4: Stage & verify all ACTIVE attachments against migrated DB & manifest
                _progress.value = RestoreProgress(
                    restoreId = restoreId,
                    stage = RestoreStage.STAGING_ATTACHMENTS,
                    statusDetail = "Menyiapkan & memverifikasi file lampiran di staging...",
                    processedAttachments = 0,
                    totalAttachments = validatedDb.activeAttachments.size
                )
                val stagedAttachments = attachmentStager.stageAndVerifyAttachments(
                    dbActiveAttachments = validatedDb.activeAttachments,
                    manifest = extracted.manifest,
                    extractedAttachmentsById = extracted.extractedAttachmentsById,
                    stagedAttachmentsRootDir = stagedAttachmentsDir,
                    onAttachmentStaged = { processed, total ->
                        _progress.value = RestoreProgress(
                            restoreId = restoreId,
                            stage = RestoreStage.STAGING_ATTACHMENTS,
                            statusDetail = "Memverifikasi lampiran ($processed/$total)...",
                            processedAttachments = processed,
                            totalAttachments = total
                        )
                    },
                    checkCancelled = checkCancelled
                )
                if (extractedAttachmentsDir.exists()) extractedAttachmentsDir.deleteRecursively()
                checkCancelled()

                val summary = RestoreSummaryPreview(
                    restoreId = restoreId,
                    backupId = extracted.manifest.backupId,
                    createdAtUtcMillis = extracted.manifest.createdAtUtcMillis,
                    appVersionName = extracted.manifest.appVersionName,
                    sourceSchemaVersion = validatedDb.sourceSchemaVersion,
                    targetSchemaVersion = validatedDb.targetSchemaVersion,
                    attachmentCount = stagedAttachments.verifiedCount,
                    totalAttachmentBytes = stagedAttachments.totalBytes,
                    databaseSizeBytes = validatedDb.migratedDatabaseSizeBytes,
                    businessId = validatedDb.businessId,
                    businessName = validatedDb.businessName
                )

                synchronized(candidateLock) {
                    preparedCandidate = PreparedCandidate(
                        summary = summary,
                        candidateRootDir = candidateDir,
                        stagedDatabaseFile = stagedMigratedDb,
                        stagedAttachmentsDir = stagedAttachmentsDir
                    )
                }
                candidateKept = true
                _preparedSummary.value = summary
                _progress.value = RestoreProgress(
                    restoreId = restoreId,
                    stage = RestoreStage.READY_FOR_CONFIRMATION,
                    statusDetail = "Arsip valid dan siap dipulihkan. Konfirmasi penggantian data diperlukan.",
                    processedAttachments = summary.attachmentCount,
                    totalAttachments = summary.attachmentCount
                )
                RestorePreparationResult.ReadyForConfirmation(summary)
            }
        } catch (ce: CancellationException) {
            withContext(NonCancellable) {
                candidateDir.deleteRecursively()
                _preparedSummary.value = null
                _progress.value = RestoreProgress(
                    restoreId = restoreId,
                    stage = RestoreStage.CANCELLED,
                    statusDetail = "Validasi arsip pemulihan dibatalkan."
                )
            }
            throw ce
        } catch (t: Throwable) {
            candidateDir.deleteRecursively()
            _preparedSummary.value = null
            val mapped = mapPreparationFailure(t)
            _progress.value = RestoreProgress(
                restoreId = restoreId,
                stage = RestoreStage.FAILED,
                statusDetail = mapped.second
            )
            RestorePreparationResult.Failure(
                reason = mapped.first,
                message = mapped.second,
                cause = t
            )
        } finally {
            Arrays.fill(workingPassword, '\u0000')
            if (!candidateKept && candidateDir.exists()) {
                candidateDir.deleteRecursively()
            }
            restoreMutex.unlock()
        }
    }

    override suspend fun confirmAndScheduleRestore(restoreId: String): RestoreConfirmationResult {
        if (!restoreMutex.tryLock()) {
            return RestoreConfirmationResult.Failure(
                reason = RestoreFailureReason.RESTORE_ALREADY_IN_PROGRESS,
                message = "Proses pemulihan sedang berlangsung."
            )
        }
        return try {
            withContext(ioDispatcher) {
                when (val journalCheck = journalStore.readJournalClassified()) {
                    is RestoreJournalReadResult.Valid -> throw RestoreExecutionException(
                        RestoreFailureReason.RESTORE_ALREADY_IN_PROGRESS,
                        "Pemulihan lain sudah dijadwalkan untuk diaktifkan saat restart."
                    )
                    is RestoreJournalReadResult.Corrupt -> throw RestoreExecutionException(
                        RestoreFailureReason.CORRUPT_RESTORE_JOURNAL,
                        "Jurnal pemulihan rusak (${journalCheck.reason}); jadwal aktivasi baru diblokir."
                    )
                    RestoreJournalReadResult.Absent -> Unit
                }
                val candidate = synchronized(candidateLock) { preparedCandidate }
                if (candidate == null || candidate.summary.restoreId != restoreId) {
                    throw RestoreExecutionException(
                        RestoreFailureReason.MANIFEST_INVALID_OR_MISSING,
                        "Data staging pemulihan tidak ditemukan atau sudah kedaluwarsa. Pilih ulang arsip backup."
                    )
                }
                if (!candidate.stagedDatabaseFile.isFile || !candidate.stagedAttachmentsDir.isDirectory) {
                    synchronized(candidateLock) { preparedCandidate = null }
                    _preparedSummary.value = null
                    throw RestoreExecutionException(
                        RestoreFailureReason.DATABASE_INTEGRITY_FAILED,
                        "File staging pemulihan hilang sebelum jadwal aktivasi ditulis."
                    )
                }

                _progress.value = RestoreProgress(
                    restoreId = restoreId,
                    stage = RestoreStage.SCHEDULING_ACTIVATION,
                    statusDetail = "Menjeda transaksi & menulis jurnal aktivasi cold-start..."
                )

                val authLease = sessionStore.acquireMutationLease()
                    ?: throw RestoreExecutionException(
                        RestoreFailureReason.UNAUTHORIZED_ROLE,
                        "Sesi Pemilik berakhir sebelum konfirmasi pemulihan."
                    )

                try {
                    // Drain any active DB and attachment operations cleanly before committing journal
                    databaseOperationCoordinator.withMaintenanceWithAccess(timeoutMillis = maintenanceDrainTimeoutMillis) { dbAccess ->
                        attachmentOperationCoordinator.withSnapshotOperationWithAccess(
                            timeoutMillis = attachmentDrainTimeoutMillis
                        ) {
                            databaseOperationCoordinator.withDatabaseOperationBlocking(dbAccess) {
                                verifyActiveOwnerAndBusinessWithLease(authLease)
                            }
                            val now = clock()
                            val summary = candidate.summary
                            val journal = RestoreActivationJournal(
                                restoreId = summary.restoreId,
                                backupId = summary.backupId,
                                state = RestoreActivationState.STAGED_AWAITING_COLD_START,
                                businessId = summary.businessId,
                                businessName = summary.businessName,
                                backupCreatedAtUtcMillis = summary.createdAtUtcMillis,
                                appVersionName = summary.appVersionName,
                                sourceSchemaVersion = summary.sourceSchemaVersion,
                                targetSchemaVersion = summary.targetSchemaVersion,
                                attachmentCount = summary.attachmentCount,
                                stagedDatabaseRelativePath =
                                    "${PendingRestoreJournalStore.CANDIDATES_DIR_NAME}/${summary.restoreId}/$STAGED_DATABASE_FILE_NAME",
                                stagedAttachmentsRelativePath =
                                    "${PendingRestoreJournalStore.CANDIDATES_DIR_NAME}/${summary.restoreId}/$STAGED_ATTACHMENTS_DIR_NAME",
                                rollbackRelativePath =
                                    "${PendingRestoreJournalStore.ROLLBACK_DIR_NAME}/${summary.restoreId}",
                                scheduledAtUtcMillis = now,
                                updatedAtUtcMillis = now
                            )
                            journalStore.writeJournalAtomically(journal)
                        }
                    }
                } finally {
                    authLease.close()
                }

                // Clear active in-memory session so app enters gated pending-restart mode safely
                sessionStore.clear()
                synchronized(candidateLock) { preparedCandidate = null }
                _preparedSummary.value = null
                _hasPendingActivation.value = true
                _progress.value = RestoreProgress(
                    restoreId = restoreId,
                    stage = RestoreStage.AWAITING_COLD_START_RESTART,
                    statusDetail = "Pemulihan dijadwalkan. Tutup dan buka ulang aplikasi untuk mengaktifkan data baru."
                )

                RestoreConfirmationResult.ScheduledAwaitingRestart(
                    restoreId = restoreId,
                    backupId = candidate.summary.backupId,
                    summary = candidate.summary
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            val mapped = mapPreparationFailure(t)
            _progress.value = RestoreProgress(
                restoreId = restoreId,
                stage = RestoreStage.FAILED,
                statusDetail = mapped.second
            )
            RestoreConfirmationResult.Failure(
                reason = mapped.first,
                message = mapped.second,
                cause = t
            )
        } finally {
            restoreMutex.unlock()
        }
    }

    override suspend fun cancelPreparedRestore() {
        restoreMutex.withLock {
            withContext(ioDispatcher) {
                clearUnconfirmedPreparedCandidateLocked()
                _preparedSummary.value = null
                _progress.value = RestoreProgress(
                    stage = RestoreStage.CANCELLED,
                    statusDetail = "Pemulihan dibatalkan. Data aktif perangkat tidak berubah."
                )
            }
        }
    }

    override suspend fun cancelScheduledActivationBeforeRestart(): Boolean {
        return restoreMutex.withLock {
            withContext(ioDispatcher) {
                when (val readResult = journalStore.readJournalClassified()) {
                    RestoreJournalReadResult.Absent,
                    is RestoreJournalReadResult.Corrupt -> {
                        _hasPendingActivation.value = false
                        return@withContext false
                    }
                    is RestoreJournalReadResult.Valid -> {
                        val journal = readResult.journal
                        if (journal.state != RestoreActivationState.STAGED_AWAITING_COLD_START) {
                            return@withContext false
                        }
                        val candidateDir = File(journalStore.candidatesDir, journal.restoreId)
                        if (candidateDir.exists()) {
                            candidateDir.deleteRecursively()
                        }
                        journalStore.clearJournal()
                        _hasPendingActivation.value = false
                        _progress.value = RestoreProgress(
                            stage = RestoreStage.CANCELLED,
                            statusDetail = "Jadwal aktivasi pemulihan dibatalkan sebelum restart. Data aktif tetap utuh."
                        )
                        true
                    }
                }
            }
        }
    }

    private fun clearUnconfirmedPreparedCandidateLocked() {
        val prev = synchronized(candidateLock) {
            preparedCandidate.also { preparedCandidate = null }
        }
        prev?.candidateRootDir?.let { dir ->
            if (dir.exists()) dir.deleteRecursively()
        }
    }

    private fun streamUriToFile(
        archiveUri: Uri,
        targetFile: File,
        checkCancelled: () -> Unit
    ) {
        val inputStream = try {
            context.applicationContext.contentResolver.openInputStream(archiveUri)
        } catch (sec: SecurityException) {
            throw RestoreExecutionException(
                RestoreFailureReason.SAF_OPEN_FAILED,
                "Izin akses SAF untuk membaca arsip backup ditolak.",
                sec
            )
        } catch (t: Throwable) {
            throw RestoreExecutionException(
                RestoreFailureReason.SAF_OPEN_FAILED,
                "Gagal membuka file arsip backup dari SAF: ${t.message ?: "error"}",
                t
            )
        } ?: throw RestoreExecutionException(
            RestoreFailureReason.SAF_OPEN_FAILED,
            "Tidak dapat membuka aliran file arsip backup dari lokasi yang dipilih."
        )

        try {
            inputStream.use { input ->
                FileOutputStream(targetFile).use { out ->
                    val buffer = ByteArray(STREAM_BUFFER_SIZE)
                    while (true) {
                        checkCancelled()
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (read > 0) {
                            out.write(buffer, 0, read)
                        }
                    }
                    out.flush()
                    out.fd.sync()
                }
            }
        } catch (ce: CancellationException) {
            if (targetFile.exists()) targetFile.delete()
            throw ce
        } catch (sec: SecurityException) {
            if (targetFile.exists()) targetFile.delete()
            throw RestoreExecutionException(
                RestoreFailureReason.SAF_OPEN_FAILED,
                "Izin membaca arsip backup dicabut saat proses pembacaan.",
                sec
            )
        } catch (io: IOException) {
            if (targetFile.exists()) targetFile.delete()
            if (EncryptedBackupArchiveCodec.isInsufficientSpaceError(io)) {
                throw RestoreExecutionException(
                    RestoreFailureReason.INSUFFICIENT_STORAGE,
                    "Ruang penyimpanan tidak cukup saat menyalin arsip ke staging pemulihan.",
                    io
                )
            }
            throw RestoreExecutionException(
                RestoreFailureReason.SAF_OPEN_FAILED,
                "Gagal membaca file arsip backup dari SAF: ${io.message ?: "IO error"}",
                io
            )
        }
    }

    private fun verifyActiveOwnerAndBusinessWithLease(lease: SessionMutationLease): BusinessEntity {
        return when (val check = sessionStore.executeWithVerifiedLease(lease) {
            val session = lease.session
            val business = database.businessDao().getBusinessByIdSync(session.businessId)
            if (business == null || business.businessStatus != "ACTIVE") {
                throw RestoreExecutionException(
                    RestoreFailureReason.UNAUTHORIZED_ROLE,
                    "Data usaha tidak aktif untuk menjalankan pemulihan."
                )
            }
            val user = database.userDao().getUserByIdSync(session.ownerId)
            if (user == null ||
                user.businessId != session.businessId ||
                user.role != UserRole.OWNER.name ||
                user.status != UserStatus.ACTIVE.name
            ) {
                throw RestoreExecutionException(
                    RestoreFailureReason.UNAUTHORIZED_ROLE,
                    "Hanya akun Pemilik (Owner) aktif yang berhak memulihkan backup."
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
                    throw RestoreExecutionException(
                        RestoreFailureReason.UNAUTHORIZED_ROLE,
                        "Sesi pengguna tidak lagi aktif di database lokal."
                    )
                }
            }
            business
        }) {
            is LeaseExecutionResult.Executed -> check.value
            is LeaseExecutionResult.Invalidated -> {
                throw RestoreExecutionException(
                    RestoreFailureReason.UNAUTHORIZED_ROLE,
                    "Sesi berubah atau terkunci saat proses pemulihan berlangsung."
                )
            }
        }
    }

    private fun mapPreparationFailure(t: Throwable): Pair<RestoreFailureReason, String> = when (t) {
        is RestoreExecutionException -> t.reason to t.message.orEmpty().ifBlank {
            "Validasi arsip pemulihan gagal."
        }
        is DatabaseMaintenanceTimeoutException,
        is AttachmentSnapshotTimeoutException,
        is DatabaseMaintenanceInProgressException,
        is DatabaseMaintenanceReentrantException,
        is AttachmentSnapshotInProgressException,
        is AttachmentSnapshotReentrantException -> {
            RestoreFailureReason.DATABASE_MAINTENANCE_BUSY to
                "Transaksi atau maintenance database sedang sibuk. Coba lagi sebentar."
        }
        else -> {
            if (EncryptedBackupArchiveCodec.isInsufficientSpaceError(t)) {
                RestoreFailureReason.INSUFFICIENT_STORAGE to
                    "Ruang penyimpanan perangkat tidak mencukupi untuk staging pemulihan."
            } else {
                RestoreFailureReason.UNEXPECTED_ERROR to
                    (t.message ?: "Terjadi kesalahan saat menyiapkan pemulihan backup.")
            }
        }
    }

    companion object {
        const val STAGED_DATABASE_FILE_NAME = "staged_database.sqlite"
        const val STAGED_ATTACHMENTS_DIR_NAME = "staged_attachments"
        private const val STREAM_BUFFER_SIZE = 32 * 1024
    }
}
