package com.nizamkhadijah.laundrymanagement.data.backup

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.domain.attachment.AttachmentStorageManager
import com.nizamkhadijah.laundrymanagement.domain.backup.EncryptedBackupArchiveCodec.Companion.toLowerHex
import com.nizamkhadijah.laundrymanagement.domain.backup.PostStartupRestoreOutcome
import com.nizamkhadijah.laundrymanagement.domain.backup.PostStartupRestoreOutcomeStatus
import com.nizamkhadijah.laundrymanagement.domain.backup.RestoreActivationJournal
import com.nizamkhadijah.laundrymanagement.domain.backup.RestoreActivationState
import com.nizamkhadijah.laundrymanagement.domain.backup.RestoreJournalReadResult
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.security.MessageDigest

sealed interface ColdStartActivationOutcome {
    data object NoPendingActivation : ColdStartActivationOutcome
    data class ActivatedAwaitingHealthCheck(val journal: RestoreActivationJournal) : ColdStartActivationOutcome
    data class RolledBack(val outcome: PostStartupRestoreOutcome) : ColdStartActivationOutcome
    data class TerminalCleanupCompleted(val outcome: PostStartupRestoreOutcome) : ColdStartActivationOutcome
    data class BlockedCorruptJournal(val reason: String) : ColdStartActivationOutcome
    data class BlockedSidecarWithoutPrimary(
        val journal: RestoreActivationJournal,
        val reason: String
    ) : ColdStartActivationOutcome
    data class FailedRollbackError(val outcome: PostStartupRestoreOutcome, val cause: Throwable?) : ColdStartActivationOutcome
}

sealed interface StartupHealthCheckResult {
    data object NotApplicable : StartupHealthCheckResult
    data class Committed(val outcome: PostStartupRestoreOutcome) : StartupHealthCheckResult
    data class FailedRollbackScheduled(val message: String, val cause: Throwable? = null) : StartupHealthCheckResult
}

enum class ActiveDatabasePresence {
    PRIMARY_AND_OPTIONAL_SIDECARS,
    SIDECAR_WITHOUT_PRIMARY,
    ABSENT
}

data class ActiveDatabaseInspection(
    val presence: ActiveDatabasePresence,
    val primaryFile: File,
    val existingSidecarFiles: List<File>
)

/**
 * Room-independent and [AppContainer]-independent cold-start activation & rollback recovery engine.
 *
 * Executed at the very beginning of `ZamiraWashApplication.onCreate()` BEFORE `AppContainer` or
 * [AppDatabase] initializes. Ensures:
 * - No hot-swap of SQLite files or attachment directories in a live process.
 * - Corrupt restore journals halt safely before opening Room and NEVER delete candidate/rollback files.
 * - Orphaned SQLite sidecars without a primary DB halt activation safely without data destruction.
 * - Terminal outcomes (`SUCCEEDED` / `ROLLED_BACK`) and durable terminal states (`COMMITTED` / `ROLLED_BACK`)
 *   are persisted BEFORE rollback/candidate cleanup, and the journal is deleted ONLY after cleanup finishes.
 */
class ColdStartRestoreActivationManager(
    context: Context,
    private val activeDbFileProvider: () -> File = {
        context.applicationContext.getDatabasePath(AppDatabase.DATABASE_NAME)
    },
    private val activeAttachmentsDirProvider: () -> File = {
        File(context.applicationContext.filesDir, AttachmentStorageManager.DEFAULT_ROOT_DIRECTORY_NAME)
    },
    workspaceDirProvider: () -> File = {
        File(context.applicationContext.filesDir, PendingRestoreJournalStore.DEFAULT_WORKSPACE_DIR_NAME)
    },
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val onAfterJournalTransition: ((RestoreActivationState) -> Unit)? = null,
    private val onAfterDatabaseReplacedDuringActivation: (() -> Unit)? = null,
    private val onAfterAttachmentsReplacedDuringActivation: (() -> Unit)? = null,
    private val onBeforeRollbackDeletesBackup: (() -> Unit)? = null,
    journalFileOps: JournalFileOps = DefaultJournalFileOps(),
    private val fileSyncAction: (FileOutputStream) -> Unit = { it.fd.sync() },
    private val onDuringTerminalCleanup: ((RestoreActivationState) -> Unit)? = null,
    private val onBeforeJournalDeleteInTerminalState: ((RestoreActivationState) -> Unit)? = null,
    private val directoryDeleteAction: (File) -> Boolean = { it.deleteRecursively() }
) {
    val journalStore: PendingRestoreJournalStore = PendingRestoreJournalStore(
        workspaceDir = workspaceDirProvider(),
        fileOps = journalFileOps
    )

    fun hasUnstartedPendingActivation(): Boolean {
        val read = journalStore.readJournalClassified()
        return read is RestoreJournalReadResult.Valid &&
            read.journal.state == RestoreActivationState.STAGED_AWAITING_COLD_START
    }

    fun hasPendingJournal(): Boolean {
        return journalStore.readJournalClassified() !is RestoreJournalReadResult.Absent
    }

    fun inspectActiveDatabase(): ActiveDatabaseInspection {
        val activeDbFile = activeDbFileProvider()
        val sidecars = SQLITE_SIDECAR_SUFFIXES
            .map { File("${activeDbFile.path}$it") }
            .filter { it.exists() }
        val presence = when {
            activeDbFile.isFile -> ActiveDatabasePresence.PRIMARY_AND_OPTIONAL_SIDECARS
            sidecars.isNotEmpty() -> ActiveDatabasePresence.SIDECAR_WITHOUT_PRIMARY
            else -> ActiveDatabasePresence.ABSENT
        }
        return ActiveDatabaseInspection(
            presence = presence,
            primaryFile = activeDbFile,
            existingSidecarFiles = sidecars
        )
    }

    /**
     * Executes pending restore activation or interrupted crash recovery synchronously on cold start
     * BEFORE Room / AppDatabase opens.
     */
    @Synchronized
    fun executeOnApplicationCreate(): ColdStartActivationOutcome {
        return when (val readResult = journalStore.readJournalClassified()) {
            is RestoreJournalReadResult.Absent -> {
                cleanupOrphanedCandidateDirectories(keepRestoreId = null)
                ColdStartActivationOutcome.NoPendingActivation
            }
            is RestoreJournalReadResult.Corrupt -> {
                // CRITICAL: Never clean candidates/rollback directories or delete anything when journal is CORRUPT.
                ColdStartActivationOutcome.BlockedCorruptJournal(readResult.reason)
            }
            is RestoreJournalReadResult.Valid -> {
                val existingJournal = readResult.journal
                cleanupOrphanedCandidateDirectories(keepRestoreId = existingJournal.restoreId)
                if (readResult.recoveredFromBackup) {
                    try {
                        journalStore.writeJournalAtomically(existingJournal)
                    } catch (e: Exception) {
                        val outcome = PostStartupRestoreOutcome(
                            restoreId = existingJournal.restoreId,
                            backupId = existingJournal.backupId,
                            status = PostStartupRestoreOutcomeStatus.ROLLBACK_FAILED,
                            businessName = existingJournal.businessName,
                            sourceSchemaVersion = existingJournal.sourceSchemaVersion,
                            targetSchemaVersion = existingJournal.targetSchemaVersion,
                            attachmentCount = existingJournal.attachmentCount,
                            backupCreatedAtUtcMillis = existingJournal.backupCreatedAtUtcMillis,
                            completedAtUtcMillis = clock(),
                            message = "Gagal memulihkan jurnal dari cadangan terverifikasi (${e.message ?: "error"})."
                        )
                        return ColdStartActivationOutcome.FailedRollbackError(outcome, e)
                    }
                }

                when (existingJournal.state) {
                    RestoreActivationState.STAGED_AWAITING_COLD_START -> {
                        executeStagedActivation(existingJournal)
                    }
                    RestoreActivationState.MOVING_ACTIVE_TO_ROLLBACK,
                    RestoreActivationState.ACTIVE_BACKED_UP -> {
                        val failureMessage =
                            "Proses persiapan aktivasi restore terhenti sebelum penggantian data. Data asli perangkat tetap utuh."
                        completePreReplacementInterruptionAsRolledBack(existingJournal, failureMessage)
                    }
                    RestoreActivationState.ACTIVATING_STAGED_DATA -> {
                        recoverByRollingBack(
                            journal = existingJournal,
                            reasonMessage =
                                "Aktivasi data restore terhenti sebelum selesai; database dan lampiran dikembalikan ke kondisi awal."
                        )
                    }
                    RestoreActivationState.AWAITING_STARTUP_HEALTH_CHECK -> {
                        recoverByRollingBack(
                            journal = existingJournal,
                            reasonMessage =
                                "Pemeriksaan startup pasca-restore gagal atau terhenti; database dan lampiran otomatis dikembalikan ke kondisi sebelum restore."
                        )
                    }
                    RestoreActivationState.ROLLING_BACK -> {
                        recoverByRollingBack(
                            journal = existingJournal,
                            reasonMessage = existingJournal.failureMessage
                                ?: "Melanjutkan pemulihan rollback data asli setelah proses sebelumnya terhenti."
                        )
                    }
                    RestoreActivationState.COMMITTED -> {
                        resumeTerminalCleanup(
                            journal = existingJournal,
                            expectedStatus = PostStartupRestoreOutcomeStatus.SUCCEEDED
                        )
                    }
                    RestoreActivationState.ROLLED_BACK -> {
                        resumeTerminalCleanup(
                            journal = existingJournal,
                            expectedStatus = PostStartupRestoreOutcomeStatus.ROLLED_BACK
                        )
                    }
                }
            }
        }
    }

    @Synchronized
    fun scheduleRollbackIfAwaitingHealthCheck(reason: String) {
        val valid = journalStore.readJournalClassified() as? RestoreJournalReadResult.Valid ?: return
        val journal = valid.journal
        if (journal.state != RestoreActivationState.AWAITING_STARTUP_HEALTH_CHECK) return
        val message =
            "Database pasca-restore gagal dibuka ($reason); rollback otomatis dijadwalkan saat aplikasi dibuka ulang."
        try {
            transitionJournal(
                journal.copy(
                    state = RestoreActivationState.ROLLING_BACK,
                    updatedAtUtcMillis = clock(),
                    failureMessage = message
                )
            )
        } catch (_: IOException) {
            // Even if scheduling journal update fails, AWAITING_STARTUP_HEALTH_CHECK still rolls back on next cold start.
        }
    }

    /**
     * Executed ONLY AFTER [AppDatabase] opens cleanly and startup health checks verify DB integrity,
     * foreign keys, primary business/owner rows, and every ACTIVE attachment physical file.
     *
     * Separated into two distinct phases:
     * 1. Verification & Commit: verify DB + attachments, then durably write `last_result = SUCCEEDED`
     *    and `journal = COMMITTED`. Failures in this phase schedule `ROLLING_BACK`.
     * 2. Terminal Cleanup: delete staging candidates + rollback backup, then clear the journal.
     *    Once `COMMITTED` is saved, any cleanup failure NEVER reverts the journal to `ROLLING_BACK`
     *    and NEVER deletes the journal; the next cold start finishes via [resumeTerminalCleanup].
     */
    @Synchronized
    fun verifyStartupHealthCheckAndComplete(database: AppDatabase): StartupHealthCheckResult {
        val valid = journalStore.readJournalClassified() as? RestoreJournalReadResult.Valid
            ?: return StartupHealthCheckResult.NotApplicable
        val journal = valid.journal
        if (journal.state != RestoreActivationState.AWAITING_STARTUP_HEALTH_CHECK) {
            return StartupHealthCheckResult.NotApplicable
        }

        // Phase 1: Startup health verification and durable terminal commit.
        var wroteSucceededOutcome = false
        val committedPair: Pair<PostStartupRestoreOutcome, RestoreActivationJournal> = try {
            val writableDb = database.openHelper.writableDatabase

            val integrityOk = writableDb.query("PRAGMA integrity_check").use { cursor ->
                val rows = mutableListOf<String>()
                while (cursor.moveToNext()) {
                    rows.add(cursor.getString(0)?.trim().orEmpty())
                }
                rows.size == 1 && rows[0].equals("ok", ignoreCase = true)
            }
            check(integrityOk) { "PRAGMA integrity_check pasca-aktivasi gagal." }

            val fkClean = writableDb.query("PRAGMA foreign_key_check").use { cursor ->
                !cursor.moveToFirst()
            }
            check(fkClean) { "PRAGMA foreign_key_check pasca-aktivasi mendeteksi pelanggaran relasi." }

            val primaryBusiness = database.businessDao().getBusinessByIdSync(journal.businessId)
            check(primaryBusiness != null && primaryBusiness.businessStatus == "ACTIVE") {
                "Identitas usaha utama pasca-restore tidak ditemukan atau tidak aktif."
            }

            val activeOwnerCount = writableDb.query(
                "SELECT COUNT(*) FROM `users` WHERE `business_id` = ? AND `role` = 'OWNER' AND `status` = 'ACTIVE'",
                arrayOf(journal.businessId)
            ).use { cursor ->
                if (cursor.moveToFirst()) cursor.getInt(0) else 0
            }
            check(activeOwnerCount >= 1) {
                "Akun Pemilik (OWNER) aktif pasca-restore tidak ditemukan."
            }

            val storageManager = AttachmentStorageManager(
                managedRootDir = activeAttachmentsDirProvider().canonicalFile
            )
            val activeAttachments = database.attachmentDao().listAllByStatusSync("ACTIVE")
            check(activeAttachments.size == journal.attachmentCount) {
                "Jumlah lampiran ACTIVE pasca-restore (${activeAttachments.size}) tidak sesuai manifest (${journal.attachmentCount})."
            }
            for (att in activeAttachments) {
                val outcome = storageManager.resolveAndVerifyExistingFile(
                    storagePath = att.storagePath,
                    expectedSizeBytes = att.fileSizeBytes,
                    expectedChecksumSha256 = att.checksumSha256
                )
                check(outcome is com.nizamkhadijah.laundrymanagement.domain.attachment.ManagedFileVerificationOutcome.Valid) {
                    "Verifikasi lampiran ACTIVE '${att.id}' pasca-aktivasi gagal."
                }
            }

            val successMessage =
                "Data usaha '${journal.businessName}' berhasil dipulihkan (${journal.attachmentCount} lampiran, schema v${journal.sourceSchemaVersion} -> v${journal.targetSchemaVersion})."
            val committedOutcome = recordTerminalOutcome(
                journal = journal,
                status = PostStartupRestoreOutcomeStatus.SUCCEEDED,
                message = successMessage
            )
            wroteSucceededOutcome = true

            val committedJournal = journal.copy(
                state = RestoreActivationState.COMMITTED,
                updatedAtUtcMillis = clock(),
                failureMessage = null
            )
            journalStore.writeJournalAtomically(committedJournal)
            committedOutcome to committedJournal
        } catch (e: Exception) {
            val persisted = (journalStore.readJournalClassified() as? RestoreJournalReadResult.Valid)?.journal
            if (persisted?.state == RestoreActivationState.COMMITTED) {
                val existingOutcome = journalStore.readLastResultOrNull() ?: PostStartupRestoreOutcome(
                    restoreId = persisted.restoreId,
                    backupId = persisted.backupId,
                    status = PostStartupRestoreOutcomeStatus.SUCCEEDED,
                    businessName = persisted.businessName,
                    sourceSchemaVersion = persisted.sourceSchemaVersion,
                    targetSchemaVersion = persisted.targetSchemaVersion,
                    attachmentCount = persisted.attachmentCount,
                    backupCreatedAtUtcMillis = persisted.backupCreatedAtUtcMillis,
                    completedAtUtcMillis = clock(),
                    message = "Data usaha '${persisted.businessName}' berhasil dipulihkan."
                )
                return StartupHealthCheckResult.Committed(existingOutcome)
            }

            val failReason =
                "Pemeriksaan kesehatan startup pasca-restore gagal (${e.message ?: "error"}); rollback otomatis dijadwalkan saat aplikasi dibuka ulang."
            if (wroteSucceededOutcome) {
                try {
                    recordTerminalOutcome(
                        journal = journal,
                        status = PostStartupRestoreOutcomeStatus.ROLLBACK_FAILED,
                        message = failReason
                    )
                } catch (_: Exception) {
                }
            }
            try {
                transitionJournal(
                    journal.copy(
                        state = RestoreActivationState.ROLLING_BACK,
                        updatedAtUtcMillis = clock(),
                        failureMessage = failReason
                    )
                )
            } catch (_: Exception) {
            }
            return StartupHealthCheckResult.FailedRollbackScheduled(message = failReason, cause = e)
        }

        val (committedOutcome, committedJournal) = committedPair

        // Phase 2: Cleanup and journal removal AFTER COMMITTED is durably persisted.
        // Never revert COMMITTED -> ROLLING_BACK and never delete the journal if cleanup fails.
        return try {
            onAfterJournalTransition?.invoke(RestoreActivationState.COMMITTED)
            cleanupRollbackAndCandidate(committedJournal, terminalState = RestoreActivationState.COMMITTED)
            onBeforeJournalDeleteInTerminalState?.invoke(RestoreActivationState.COMMITTED)
            journalStore.clearJournal()
            StartupHealthCheckResult.Committed(committedOutcome)
        } catch (_: Exception) {
            StartupHealthCheckResult.Committed(committedOutcome)
        }
    }

    private fun executeStagedActivation(initialJournal: RestoreActivationJournal): ColdStartActivationOutcome {
        val stagedDb = journalStore.resolveInsideWorkspaceOrNull(initialJournal.stagedDatabaseRelativePath)
        val stagedAttachments = journalStore.resolveInsideWorkspaceOrNull(initialJournal.stagedAttachmentsRelativePath)
        val rollbackDir = journalStore.resolveInsideWorkspaceOrNull(initialJournal.rollbackRelativePath)

        if (stagedDb == null || !stagedDb.isFile || stagedAttachments == null || !stagedAttachments.isDirectory || rollbackDir == null) {
            val message = "File staging restore tidak lengkap sebelum aktivasi; data asli perangkat tetap utuh."
            return completePreReplacementInterruptionAsRolledBack(initialJournal, message)
        }

        if (!isStandaloneSqliteIntegrityOk(stagedDb)) {
            val message = "Database staging gagal pemeriksaan integritas sebelum aktivasi; data asli perangkat tetap utuh."
            return completePreReplacementInterruptionAsRolledBack(initialJournal, message)
        }

        val dbInspection = inspectActiveDatabase()
        if (dbInspection.presence == ActiveDatabasePresence.SIDECAR_WITHOUT_PRIMARY) {
            val sidecarNames = dbInspection.existingSidecarFiles.joinToString(", ") { it.name }
            val reason =
                "File database utama tidak ditemukan sementara file sidecar SQLite ($sidecarNames) masih ada. " +
                    "Aktivasi dihentikan sebelum mengganti data; seluruh file sidecar, staging, dan jurnal dipertahankan untuk pemulihan aman."
            val blockedOutcome = PostStartupRestoreOutcome(
                restoreId = initialJournal.restoreId,
                backupId = initialJournal.backupId,
                status = PostStartupRestoreOutcomeStatus.ROLLBACK_FAILED,
                businessName = initialJournal.businessName,
                sourceSchemaVersion = initialJournal.sourceSchemaVersion,
                targetSchemaVersion = initialJournal.targetSchemaVersion,
                attachmentCount = initialJournal.attachmentCount,
                backupCreatedAtUtcMillis = initialJournal.backupCreatedAtUtcMillis,
                completedAtUtcMillis = clock(),
                message = reason
            )
            try {
                journalStore.writeLastResultAtomically(blockedOutcome)
            } catch (_: Exception) {
            }
            return ColdStartActivationOutcome.BlockedSidecarWithoutPrimary(
                journal = initialJournal,
                reason = reason
            )
        }

        val activeDbFile = dbInspection.primaryFile
        val activeAttDir = activeAttachmentsDirProvider()
        val hadOriginalDb = dbInspection.presence == ActiveDatabasePresence.PRIMARY_AND_OPTIONAL_SIDECARS
        val hadOriginalAttachments = activeAttDir.exists() &&
            activeAttDir.listFiles()?.isNotEmpty() == true

        var currentJournal = initialJournal.copy(
            hadOriginalDatabase = hadOriginalDb,
            hadOriginalAttachments = hadOriginalAttachments
        )

        return try {
            // Checkpoint 1: MOVING_ACTIVE_TO_ROLLBACK (copies active data safely while originals remain untouched)
            currentJournal = transitionJournal(
                currentJournal.copy(
                    state = RestoreActivationState.MOVING_ACTIVE_TO_ROLLBACK,
                    updatedAtUtcMillis = clock()
                )
            )
            backupActiveDataToRollback(
                activeDbFile = activeDbFile,
                activeAttachmentsDir = activeAttDir,
                rollbackDir = rollbackDir,
                hadOriginalDb = hadOriginalDb,
                hadOriginalAttachments = hadOriginalAttachments
            )

            // Checkpoint 2: ACTIVE_BACKED_UP
            currentJournal = transitionJournal(
                currentJournal.copy(
                    state = RestoreActivationState.ACTIVE_BACKED_UP,
                    updatedAtUtcMillis = clock()
                )
            )

            // Checkpoint 3: ACTIVATING_STAGED_DATA
            currentJournal = transitionJournal(
                currentJournal.copy(
                    state = RestoreActivationState.ACTIVATING_STAGED_DATA,
                    updatedAtUtcMillis = clock()
                )
            )

            replaceActiveDatabaseFile(stagedDb = stagedDb, activeDbFile = activeDbFile)
            onAfterDatabaseReplacedDuringActivation?.invoke()

            replaceActiveAttachmentsDir(stagedAttachmentsDir = stagedAttachments, activeAttachmentsDir = activeAttDir)
            onAfterAttachmentsReplacedDuringActivation?.invoke()

            // Checkpoint 4: AWAITING_STARTUP_HEALTH_CHECK (preserve rollback & staging until Room health check passes!)
            currentJournal = transitionJournal(
                currentJournal.copy(
                    state = RestoreActivationState.AWAITING_STARTUP_HEALTH_CHECK,
                    updatedAtUtcMillis = clock()
                )
            )

            ColdStartActivationOutcome.ActivatedAwaitingHealthCheck(currentJournal)
        } catch (e: Exception) {
            // If failure occurred BEFORE active originals were ever touched (still STAGED, MOVING_ACTIVE_TO_ROLLBACK,
            // or ACTIVE_BACKED_UP) — e.g. fd.sync() error during backup or journal write — halt safely without
            // deleting rollback or modifying active files.
            if (currentJournal.state == RestoreActivationState.STAGED_AWAITING_COLD_START ||
                currentJournal.state == RestoreActivationState.MOVING_ACTIVE_TO_ROLLBACK
            ) {
                val message =
                    "Persiapan cadangan rollback aktivasi gagal (${e.message ?: e::class.java.simpleName}); data asli tetap utuh dan jurnal/cadangan dipertahankan."
                val failedOutcome = PostStartupRestoreOutcome(
                    restoreId = currentJournal.restoreId,
                    backupId = currentJournal.backupId,
                    status = PostStartupRestoreOutcomeStatus.ROLLBACK_FAILED,
                    businessName = currentJournal.businessName,
                    sourceSchemaVersion = currentJournal.sourceSchemaVersion,
                    targetSchemaVersion = currentJournal.targetSchemaVersion,
                    attachmentCount = currentJournal.attachmentCount,
                    backupCreatedAtUtcMillis = currentJournal.backupCreatedAtUtcMillis,
                    completedAtUtcMillis = clock(),
                    message = message
                )
                try {
                    journalStore.writeLastResultAtomically(failedOutcome)
                } catch (_: Exception) {
                }
                ColdStartActivationOutcome.FailedRollbackError(failedOutcome, e)
            } else {
                val message =
                    "Aktivasi restore gagal (${e.message ?: e::class.java.simpleName}); database dan lampiran dikembalikan ke kondisi awal."
                recoverByRollingBack(journal = currentJournal, reasonMessage = message)
            }
        }
    }

    private fun completePreReplacementInterruptionAsRolledBack(
        journal: RestoreActivationJournal,
        reasonMessage: String
    ): ColdStartActivationOutcome {
        var wroteRolledBackOutcome = false
        val terminalPair: Pair<PostStartupRestoreOutcome, RestoreActivationJournal> = try {
            val outcome = recordTerminalOutcome(
                journal = journal,
                status = PostStartupRestoreOutcomeStatus.ROLLED_BACK,
                message = reasonMessage
            )
            wroteRolledBackOutcome = true
            val terminalJournal = journal.copy(
                state = RestoreActivationState.ROLLED_BACK,
                updatedAtUtcMillis = clock(),
                failureMessage = reasonMessage
            )
            journalStore.writeJournalAtomically(terminalJournal)
            outcome to terminalJournal
        } catch (e: Exception) {
            val persisted = (journalStore.readJournalClassified() as? RestoreJournalReadResult.Valid)?.journal
            if (persisted?.state == RestoreActivationState.ROLLED_BACK) {
                val existingOutcome = journalStore.readLastResultOrNull() ?: PostStartupRestoreOutcome(
                    restoreId = persisted.restoreId,
                    backupId = persisted.backupId,
                    status = PostStartupRestoreOutcomeStatus.ROLLED_BACK,
                    businessName = persisted.businessName,
                    sourceSchemaVersion = persisted.sourceSchemaVersion,
                    targetSchemaVersion = persisted.targetSchemaVersion,
                    attachmentCount = persisted.attachmentCount,
                    backupCreatedAtUtcMillis = persisted.backupCreatedAtUtcMillis,
                    completedAtUtcMillis = clock(),
                    message = reasonMessage
                )
                return ColdStartActivationOutcome.RolledBack(existingOutcome)
            }

            val failedOutcome = PostStartupRestoreOutcome(
                restoreId = journal.restoreId,
                backupId = journal.backupId,
                status = PostStartupRestoreOutcomeStatus.ROLLBACK_FAILED,
                businessName = journal.businessName,
                sourceSchemaVersion = journal.sourceSchemaVersion,
                targetSchemaVersion = journal.targetSchemaVersion,
                attachmentCount = journal.attachmentCount,
                backupCreatedAtUtcMillis = journal.backupCreatedAtUtcMillis,
                completedAtUtcMillis = clock(),
                message = "Gagal menyelesaikan pembatalan aktivasi (${e.message ?: "error"}); workspace dipertahankan."
            )
            if (wroteRolledBackOutcome) {
                try {
                    journalStore.writeLastResultAtomically(failedOutcome)
                } catch (_: Throwable) {
                }
            }
            return ColdStartActivationOutcome.FailedRollbackError(failedOutcome, e)
        }

        val (rolledBackOutcome, terminalJournal) = terminalPair
        return try {
            onAfterJournalTransition?.invoke(RestoreActivationState.ROLLED_BACK)
            cleanupRollbackAndCandidate(terminalJournal, terminalState = RestoreActivationState.ROLLED_BACK)
            onBeforeJournalDeleteInTerminalState?.invoke(RestoreActivationState.ROLLED_BACK)
            journalStore.clearJournal()
            ColdStartActivationOutcome.RolledBack(rolledBackOutcome)
        } catch (_: Exception) {
            ColdStartActivationOutcome.RolledBack(rolledBackOutcome)
        }
    }

    private fun resumeTerminalCleanup(
        journal: RestoreActivationJournal,
        expectedStatus: PostStartupRestoreOutcomeStatus
    ): ColdStartActivationOutcome {
        val outcome = try {
            val existingResult = journalStore.readLastResultOrNull()
            if (existingResult != null &&
                existingResult.restoreId == journal.restoreId &&
                existingResult.status == expectedStatus
            ) {
                existingResult
            } else {
                val fallbackMessage = when (expectedStatus) {
                    PostStartupRestoreOutcomeStatus.SUCCEEDED ->
                        "Data usaha '${journal.businessName}' berhasil dipulihkan (${journal.attachmentCount} lampiran, schema v${journal.sourceSchemaVersion} -> v${journal.targetSchemaVersion})."
                    PostStartupRestoreOutcomeStatus.ROLLED_BACK ->
                        journal.failureMessage
                            ?: "Pemulihan dibatalkan dan data asli dikembalikan ke kondisi sebelum restore."
                    PostStartupRestoreOutcomeStatus.ROLLBACK_FAILED ->
                        journal.failureMessage ?: "Pemulihan rollback gagal."
                }
                recordTerminalOutcome(
                    journal = journal,
                    status = expectedStatus,
                    message = fallbackMessage
                )
            }
        } catch (e: Exception) {
            val failedOutcome = PostStartupRestoreOutcome(
                restoreId = journal.restoreId,
                backupId = journal.backupId,
                status = PostStartupRestoreOutcomeStatus.ROLLBACK_FAILED,
                businessName = journal.businessName,
                sourceSchemaVersion = journal.sourceSchemaVersion,
                targetSchemaVersion = journal.targetSchemaVersion,
                attachmentCount = journal.attachmentCount,
                backupCreatedAtUtcMillis = journal.backupCreatedAtUtcMillis,
                completedAtUtcMillis = clock(),
                message = "Pembersihan akhir pemulihan gagal (${e.message ?: "error"}); jurnal dan file tetap dipertahankan."
            )
            return ColdStartActivationOutcome.FailedRollbackError(failedOutcome, e)
        }

        return try {
            cleanupRollbackAndCandidate(journal, terminalState = journal.state)
            onBeforeJournalDeleteInTerminalState?.invoke(journal.state)
            journalStore.clearJournal()
            ColdStartActivationOutcome.TerminalCleanupCompleted(outcome)
        } catch (_: Exception) {
            // Terminal journal (COMMITTED / ROLLED_BACK) remains intact and is NOT cleared;
            // cleanup will be resumed idempotently on the next cold start.
            ColdStartActivationOutcome.TerminalCleanupCompleted(outcome)
        }
    }

    private fun recoverByRollingBack(
        journal: RestoreActivationJournal,
        reasonMessage: String
    ): ColdStartActivationOutcome {
        val terminalPair: Pair<PostStartupRestoreOutcome, RestoreActivationJournal> = try {
            val rollbackJournal = transitionJournal(
                journal.copy(
                    state = RestoreActivationState.ROLLING_BACK,
                    updatedAtUtcMillis = clock(),
                    failureMessage = reasonMessage
                )
            )
            val rollbackDir = journalStore.resolveInsideWorkspaceOrNull(rollbackJournal.rollbackRelativePath)
                ?: throw IOException("Path rollback restore tidak valid.")

            val activeDbFile = activeDbFileProvider()
            val activeAttDir = activeAttachmentsDirProvider()

            // Verify rollback payload BEFORE clearing active files if original DB existed
            if (rollbackJournal.hadOriginalDatabase) {
                val rollbackDbDir = File(rollbackDir, ROLLBACK_DB_SUBDIR)
                val backupMainDb = File(rollbackDbDir, activeDbFile.name)
                if (!backupMainDb.isFile) {
                    throw IOException("File rollback database asli hilang dari direktori rollback.")
                }
            }
            if (rollbackJournal.hadOriginalAttachments) {
                val rollbackAttDir = File(rollbackDir, ROLLBACK_ATTACHMENTS_SUBDIR)
                if (!rollbackAttDir.isDirectory) {
                    throw IOException("Direktori rollback lampiran asli hilang.")
                }
            }

            // 1. Restore original database (or clean partial active DB if none existed originally)
            deleteDatabaseAndSidecars(activeDbFile)
            if (rollbackJournal.hadOriginalDatabase) {
                val rollbackDbDir = File(rollbackDir, ROLLBACK_DB_SUBDIR)
                val backupMainDb = File(rollbackDbDir, activeDbFile.name)
                copyFileFsync(backupMainDb, activeDbFile)
                for (suffix in SQLITE_SIDECAR_SUFFIXES) {
                    val backupSidecar = File(rollbackDbDir, "${activeDbFile.name}$suffix")
                    if (backupSidecar.isFile) {
                        copyFileFsync(backupSidecar, File("${activeDbFile.path}$suffix"))
                    }
                }
            }

            // 2. Restore original attachments (or clear partial active attachments if none existed originally)
            clearDirectoryContents(activeAttDir)
            if (rollbackJournal.hadOriginalAttachments) {
                val rollbackAttDir = File(rollbackDir, ROLLBACK_ATTACHMENTS_SUBDIR)
                copyDirectoryRecursively(rollbackAttDir, activeAttDir)
            }

            onBeforeRollbackDeletesBackup?.invoke()

            // 3. Record terminal outcome & durable terminal state BEFORE cleaning rollback/candidate & deleting journal!
            val outcome = recordTerminalOutcome(
                journal = rollbackJournal,
                status = PostStartupRestoreOutcomeStatus.ROLLED_BACK,
                message = reasonMessage
            )
            val terminalJournal = rollbackJournal.copy(
                state = RestoreActivationState.ROLLED_BACK,
                updatedAtUtcMillis = clock(),
                failureMessage = reasonMessage
            )
            journalStore.writeJournalAtomically(terminalJournal)
            outcome to terminalJournal
        } catch (rollbackErr: Exception) {
            val persisted = (journalStore.readJournalClassified() as? RestoreJournalReadResult.Valid)?.journal
            if (persisted?.state == RestoreActivationState.ROLLED_BACK) {
                val existingOutcome = journalStore.readLastResultOrNull() ?: PostStartupRestoreOutcome(
                    restoreId = persisted.restoreId,
                    backupId = persisted.backupId,
                    status = PostStartupRestoreOutcomeStatus.ROLLED_BACK,
                    businessName = persisted.businessName,
                    sourceSchemaVersion = persisted.sourceSchemaVersion,
                    targetSchemaVersion = persisted.targetSchemaVersion,
                    attachmentCount = persisted.attachmentCount,
                    backupCreatedAtUtcMillis = persisted.backupCreatedAtUtcMillis,
                    completedAtUtcMillis = clock(),
                    message = reasonMessage
                )
                return ColdStartActivationOutcome.RolledBack(existingOutcome)
            }

            val outcome = PostStartupRestoreOutcome(
                restoreId = journal.restoreId,
                backupId = journal.backupId,
                status = PostStartupRestoreOutcomeStatus.ROLLBACK_FAILED,
                businessName = journal.businessName,
                sourceSchemaVersion = journal.sourceSchemaVersion,
                targetSchemaVersion = journal.targetSchemaVersion,
                attachmentCount = journal.attachmentCount,
                backupCreatedAtUtcMillis = journal.backupCreatedAtUtcMillis,
                completedAtUtcMillis = clock(),
                message = "Rollback gagal (${rollbackErr.message ?: "error"}); cadangan rollback dipertahankan."
            )
            try {
                journalStore.writeLastResultAtomically(outcome)
            } catch (_: Throwable) {
            }
            return ColdStartActivationOutcome.FailedRollbackError(outcome, rollbackErr)
        }

        val (rolledBackOutcome, terminalJournal) = terminalPair
        // Phase 2: Cleanup after ROLLED_BACK is durably persisted.
        // Never revert ROLLED_BACK -> ROLLING_BACK / ROLLBACK_FAILED and never clear journal on cleanup error.
        return try {
            onAfterJournalTransition?.invoke(RestoreActivationState.ROLLED_BACK)
            cleanupRollbackAndCandidate(terminalJournal, terminalState = RestoreActivationState.ROLLED_BACK)
            onBeforeJournalDeleteInTerminalState?.invoke(RestoreActivationState.ROLLED_BACK)
            journalStore.clearJournal()
            ColdStartActivationOutcome.RolledBack(rolledBackOutcome)
        } catch (_: Exception) {
            ColdStartActivationOutcome.RolledBack(rolledBackOutcome)
        }
    }

    private fun backupActiveDataToRollback(
        activeDbFile: File,
        activeAttachmentsDir: File,
        rollbackDir: File,
        hadOriginalDb: Boolean,
        hadOriginalAttachments: Boolean
    ) {
        if (rollbackDir.exists()) {
            rollbackDir.deleteRecursively()
        }
        val rollbackDbDir = File(rollbackDir, ROLLBACK_DB_SUBDIR)
        val rollbackAttDir = File(rollbackDir, ROLLBACK_ATTACHMENTS_SUBDIR)
        if (!rollbackDbDir.mkdirs() && !rollbackDbDir.exists()) {
            throw IOException("Gagal membuat direktori rollback database.")
        }
        if (!rollbackAttDir.mkdirs() && !rollbackAttDir.exists()) {
            throw IOException("Gagal membuat direktori rollback lampiran.")
        }

        if (hadOriginalDb) {
            if (!activeDbFile.isFile) {
                throw IOException("File database utama aktif tidak ditemukan saat membuat salinan rollback.")
            }
            copyFileFsync(activeDbFile, File(rollbackDbDir, activeDbFile.name))
            for (suffix in SQLITE_SIDECAR_SUFFIXES) {
                val sidecar = File("${activeDbFile.path}$suffix")
                if (sidecar.isFile) {
                    copyFileFsync(sidecar, File(rollbackDbDir, "${activeDbFile.name}$suffix"))
                }
            }
        }
        if (hadOriginalAttachments && activeAttachmentsDir.isDirectory) {
            copyDirectoryRecursively(activeAttachmentsDir, rollbackAttDir)
        }
    }

    private fun replaceActiveDatabaseFile(stagedDb: File, activeDbFile: File) {
        activeDbFile.parentFile?.let { parent ->
            if (!parent.exists() && !parent.mkdirs() && !parent.exists()) {
                throw IOException("Gagal menyiapkan direktori database aplikasi.")
            }
        }
        deleteDatabaseAndSidecars(activeDbFile)
        copyFileFsync(stagedDb, activeDbFile)
        if (!activeDbFile.isFile || activeDbFile.length() != stagedDb.length()) {
            throw IOException("Verifikasi ukuran file database hasil salin aktivasi gagal.")
        }
    }

    private fun replaceActiveAttachmentsDir(stagedAttachmentsDir: File, activeAttachmentsDir: File) {
        clearDirectoryContents(activeAttachmentsDir)
        if (!activeAttachmentsDir.exists() && !activeAttachmentsDir.mkdirs() && !activeAttachmentsDir.exists()) {
            throw IOException("Gagal menyiapkan direktori lampiran aktif aplikasi.")
        }
        copyDirectoryRecursively(stagedAttachmentsDir, activeAttachmentsDir)
    }

    private fun transitionJournal(next: RestoreActivationJournal): RestoreActivationJournal {
        journalStore.writeJournalAtomically(next)
        onAfterJournalTransition?.invoke(next.state)
        return next
    }

    private fun recordTerminalOutcome(
        journal: RestoreActivationJournal,
        status: PostStartupRestoreOutcomeStatus,
        message: String
    ): PostStartupRestoreOutcome {
        return PostStartupRestoreOutcome(
            restoreId = journal.restoreId,
            backupId = journal.backupId,
            status = status,
            businessName = journal.businessName,
            sourceSchemaVersion = journal.sourceSchemaVersion,
            targetSchemaVersion = journal.targetSchemaVersion,
            attachmentCount = journal.attachmentCount,
            backupCreatedAtUtcMillis = journal.backupCreatedAtUtcMillis,
            completedAtUtcMillis = clock(),
            message = message
        ).also { outcome ->
            journalStore.writeLastResultAtomically(outcome)
        }
    }

    private fun cleanupRollbackAndCandidate(
        journal: RestoreActivationJournal,
        terminalState: RestoreActivationState
    ) {
        val stagedCandidateRoot = journalStore.resolveInsideWorkspaceOrNull(
            "${PendingRestoreJournalStore.CANDIDATES_DIR_NAME}/${journal.restoreId}"
        )
        if (stagedCandidateRoot != null && stagedCandidateRoot.exists()) {
            if (!directoryDeleteAction(stagedCandidateRoot)) {
                throw IOException("Gagal menghapus direktori staging kandidat restore.")
            }
        }
        onDuringTerminalCleanup?.invoke(terminalState)
        journalStore.resolveInsideWorkspaceOrNull(journal.rollbackRelativePath)?.let { rollbackDir ->
            if (rollbackDir.exists() && !directoryDeleteAction(rollbackDir)) {
                throw IOException("Gagal menghapus direktori rollback restore.")
            }
        }
    }

    private fun cleanupOrphanedCandidateDirectories(keepRestoreId: String?) {
        val candidatesDir = journalStore.candidatesDir
        if (candidatesDir.isDirectory) {
            candidatesDir.listFiles()?.forEach { child ->
                if (child.name != keepRestoreId) {
                    child.deleteRecursively()
                }
            }
        }
        val rollbackRoot = journalStore.rollbackRootDir
        if (rollbackRoot.isDirectory) {
            rollbackRoot.listFiles()?.forEach { child ->
                if (child.name != keepRestoreId) {
                    child.deleteRecursively()
                }
            }
        }
    }

    private fun deleteDatabaseAndSidecars(dbFile: File) {
        if (dbFile.exists()) {
            if (!dbFile.delete()) {
                throw IOException("Gagal menghapus file database aktif sebelum penggantian.")
            }
        }
        for (suffix in SQLITE_SIDECAR_SUFFIXES) {
            val sidecar = File("${dbFile.path}$suffix")
            if (sidecar.exists() && !sidecar.delete()) {
                throw IOException("Gagal menghapus file sidecar SQLite (${sidecar.name}).")
            }
        }
    }

    private fun clearDirectoryContents(dir: File) {
        if (!dir.exists()) return
        if (Files.isSymbolicLink(dir.toPath())) {
            throw IOException("Direktori target lampiran tidak boleh berupa symbolic link.")
        }
        val children = dir.listFiles() ?: return
        for (child in children) {
            if (!child.deleteRecursively()) {
                throw IOException("Gagal membersihkan lampiran lama: ${child.name}")
            }
        }
    }

    private fun copyDirectoryRecursively(sourceDir: File, targetDir: File) {
        if (Files.isSymbolicLink(sourceDir.toPath())) {
            throw IOException("Direktori sumber tidak boleh berupa symbolic link (${sourceDir.name}).")
        }
        if (!targetDir.exists() && !targetDir.mkdirs() && !targetDir.exists()) {
            throw IOException("Gagal membuat direktori target: ${targetDir.name}")
        }
        val children = sourceDir.listFiles()?.sortedBy { it.name }.orEmpty()
        for (child in children) {
            if (Files.isSymbolicLink(child.toPath())) {
                throw IOException("File sumber tidak boleh berupa symbolic link (${child.name}).")
            }
            val dest = File(targetDir, child.name)
            if (child.isDirectory) {
                copyDirectoryRecursively(child, dest)
            } else if (child.isFile) {
                copyFileFsync(child, dest)
            }
        }
    }

    private fun copyFileFsync(source: File, target: File) {
        target.parentFile?.let { parent ->
            if (!parent.exists() && !parent.mkdirs() && !parent.exists()) {
                throw IOException("Gagal menyiapkan direktori target salin file.")
            }
        }
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(COPY_BUFFER_SIZE)
        var copied = 0L
        FileInputStream(source).use { input ->
            FileOutputStream(target).use { output ->
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    if (read > 0) {
                        digest.update(buffer, 0, read)
                        output.write(buffer, 0, read)
                        copied += read.toLong()
                    }
                }
                output.flush()
                fileSyncAction(output)
            }
        }
        val srcHash = digest.digest().toLowerHex()
        val dstHash = sha256Of(target)
        if (copied != source.length() || srcHash != dstHash) {
            throw IOException("Verifikasi salinan file gagal untuk ${target.name}.")
        }
    }

    private fun sha256Of(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(COPY_BUFFER_SIZE)
        FileInputStream(file).use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                if (read > 0) digest.update(buffer, 0, read)
            }
        }
        return digest.digest().toLowerHex()
    }

    private fun isStandaloneSqliteIntegrityOk(dbFile: File): Boolean {
        var roDb: SQLiteDatabase? = null
        return try {
            roDb = SQLiteDatabase.openDatabase(dbFile.path, null, SQLiteDatabase.OPEN_READONLY)
            roDb.rawQuery("PRAGMA integrity_check", null).use { cursor ->
                val rows = mutableListOf<String>()
                while (cursor.moveToNext()) {
                    rows.add(cursor.getString(0)?.trim().orEmpty())
                }
                rows.size == 1 && rows[0].equals("ok", ignoreCase = true)
            }
        } catch (_: Throwable) {
            false
        } finally {
            try {
                roDb?.close()
            } catch (_: Throwable) {
            }
        }
    }

    companion object {
        private const val COPY_BUFFER_SIZE = 32 * 1024
        private const val ROLLBACK_DB_SUBDIR = "db"
        private const val ROLLBACK_ATTACHMENTS_SUBDIR = "attachments"
        private val SQLITE_SIDECAR_SUFFIXES = listOf("-wal", "-shm", "-journal")
    }
}
