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
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.security.MessageDigest
import java.util.Locale

sealed interface ColdStartActivationOutcome {
    data object NoPendingActivation : ColdStartActivationOutcome
    data class ActivatedAwaitingHealthCheck(val journal: RestoreActivationJournal) : ColdStartActivationOutcome
    data class RolledBack(val outcome: PostStartupRestoreOutcome) : ColdStartActivationOutcome
    data class FailedRollbackError(val outcome: PostStartupRestoreOutcome, val cause: Throwable?) : ColdStartActivationOutcome
}

sealed interface StartupHealthCheckResult {
    data object NotApplicable : StartupHealthCheckResult
    data class Committed(val outcome: PostStartupRestoreOutcome) : StartupHealthCheckResult
    data class FailedRollbackScheduled(val message: String, val cause: Throwable? = null) : StartupHealthCheckResult
}

/**
 * Room-independent and [AppContainer]-independent cold-start activation & rollback recovery engine.
 *
 * Executed at the very beginning of `ZamiraWashApplication.onCreate()` BEFORE `AppContainer` or
 * [AppDatabase] initializes. Ensures:
 * - No hot-swap of SQLite files or attachment directories in a live process.
 * - Active DB (`zamira_wash_local.db`, `-wal`, `-shm`, `-journal`) + `zamira_attachments` are backed
 *   up together and restored together as ONE unit on any failure or crash.
 * - Rollback files are preserved across `AWAITING_STARTUP_HEALTH_CHECK` until [AppDatabase] opens
 *   and passes post-open SQLite + business + attachment health checks.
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
    private val onBeforeRollbackDeletesBackup: (() -> Unit)? = null
) {
    val journalStore: PendingRestoreJournalStore = PendingRestoreJournalStore(workspaceDirProvider())

    fun hasUnstartedPendingActivation(): Boolean {
        return journalStore.readJournalOrNull()?.state == RestoreActivationState.STAGED_AWAITING_COLD_START
    }

    fun hasPendingJournal(): Boolean = journalStore.readJournalOrNull() != null

    /**
     * Executes pending restore activation or interrupted crash recovery synchronously on cold start
     * BEFORE Room / AppDatabase opens.
     */
    @Synchronized
    fun executeOnApplicationCreate(): ColdStartActivationOutcome {
        val existingJournal = journalStore.readJournalOrNull()
        cleanupOrphanedCandidateDirectories(activeJournal = existingJournal)

        if (existingJournal == null) {
            return ColdStartActivationOutcome.NoPendingActivation
        }

        return when (existingJournal.state) {
            RestoreActivationState.STAGED_AWAITING_COLD_START -> {
                executeStagedActivation(existingJournal)
            }
            RestoreActivationState.MOVING_ACTIVE_TO_ROLLBACK,
            RestoreActivationState.ACTIVE_BACKED_UP -> {
                // Active originals were not replaced before crash/kill; preserve originals cleanly.
                val failureMessage = "Proses persiapan aktivasi restore terhenti sebelum penggantian data. Data asli perangkat tetap utuh."
                cleanupRollbackAndCandidate(existingJournal)
                val outcome = recordTerminalOutcome(
                    journal = existingJournal,
                    status = PostStartupRestoreOutcomeStatus.ROLLED_BACK,
                    message = failureMessage
                )
                journalStore.clearJournal()
                ColdStartActivationOutcome.RolledBack(outcome)
            }
            RestoreActivationState.ACTIVATING_STAGED_DATA -> {
                recoverByRollingBack(
                    journal = existingJournal,
                    reasonMessage = "Aktivasi data restore terhenti sebelum selesai; database dan lampiran dikembalikan ke kondisi awal."
                )
            }
            RestoreActivationState.AWAITING_STARTUP_HEALTH_CHECK -> {
                recoverByRollingBack(
                    journal = existingJournal,
                    reasonMessage = "Pemeriksaan startup pasca-restore gagal atau terhenti; database dan lampiran otomatis dikembalikan ke kondisi sebelum restore."
                )
            }
            RestoreActivationState.ROLLING_BACK -> {
                recoverByRollingBack(
                    journal = existingJournal,
                    reasonMessage = existingJournal.failureMessage
                        ?: "Melanjutkan pemulihan rollback data asli setelah proses sebelumnya terhenti."
                )
            }
        }
    }

    @Synchronized
    fun scheduleRollbackIfAwaitingHealthCheck(reason: String) {
        val journal = journalStore.readJournalOrNull() ?: return
        if (journal.state != RestoreActivationState.AWAITING_STARTUP_HEALTH_CHECK) return
        val message = "Database pasca-restore gagal dibuka ($reason); rollback otomatis dijadwalkan saat aplikasi dibuka ulang."
        transitionJournal(
            journal.copy(
                state = RestoreActivationState.ROLLING_BACK,
                updatedAtUtcMillis = clock(),
                failureMessage = message
            )
        )
    }

    /**
     * Executed ONLY AFTER [AppDatabase] opens cleanly and startup health checks verify DB integrity,
     * foreign keys, primary business/owner rows, and every ACTIVE attachment physical file.
     * Rollback files are preserved until every assertion here passes.
     */
    @Synchronized
    fun verifyStartupHealthCheckAndComplete(database: AppDatabase): StartupHealthCheckResult {
        val journal = journalStore.readJournalOrNull() ?: return StartupHealthCheckResult.NotApplicable
        if (journal.state != RestoreActivationState.AWAITING_STARTUP_HEALTH_CHECK) {
            return StartupHealthCheckResult.NotApplicable
        }

        return try {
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

            val committedOutcome = recordTerminalOutcome(
                journal = journal,
                status = PostStartupRestoreOutcomeStatus.SUCCEEDED,
                message = "Data usaha '${journal.businessName}' berhasil dipulihkan (${journal.attachmentCount} lampiran, schema v${journal.sourceSchemaVersion} -> v${journal.targetSchemaVersion})."
            )
            cleanupRollbackAndCandidate(journal)
            journalStore.clearJournal()
            StartupHealthCheckResult.Committed(committedOutcome)
        } catch (t: Throwable) {
            val failReason = "Pemeriksaan kesehatan startup pasca-restore gagal (${t.message ?: "error"}); rollback otomatis dijadwalkan saat aplikasi dibuka ulang."
            transitionJournal(
                journal.copy(
                    state = RestoreActivationState.ROLLING_BACK,
                    updatedAtUtcMillis = clock(),
                    failureMessage = failReason
                )
            )
            StartupHealthCheckResult.FailedRollbackScheduled(message = failReason, cause = t)
        }
    }

    private fun executeStagedActivation(initialJournal: RestoreActivationJournal): ColdStartActivationOutcome {
        val stagedDb = journalStore.resolveInsideWorkspaceOrNull(initialJournal.stagedDatabaseRelativePath)
        val stagedAttachments = journalStore.resolveInsideWorkspaceOrNull(initialJournal.stagedAttachmentsRelativePath)
        val rollbackDir = journalStore.resolveInsideWorkspaceOrNull(initialJournal.rollbackRelativePath)

        if (stagedDb == null || !stagedDb.isFile || stagedAttachments == null || !stagedAttachments.isDirectory || rollbackDir == null) {
            cleanupRollbackAndCandidate(initialJournal)
            val outcome = recordTerminalOutcome(
                journal = initialJournal,
                status = PostStartupRestoreOutcomeStatus.ROLLED_BACK,
                message = "File staging restore tidak lengkap sebelum aktivasi; data asli perangkat tetap utuh."
            )
            journalStore.clearJournal()
            return ColdStartActivationOutcome.RolledBack(outcome)
        }

        if (!isStandaloneSqliteIntegrityOk(stagedDb)) {
            cleanupRollbackAndCandidate(initialJournal)
            val outcome = recordTerminalOutcome(
                journal = initialJournal,
                status = PostStartupRestoreOutcomeStatus.ROLLED_BACK,
                message = "Database staging gagal pemeriksaan integritas sebelum aktivasi; data asli perangkat tetap utuh."
            )
            journalStore.clearJournal()
            return ColdStartActivationOutcome.RolledBack(outcome)
        }

        val activeDbFile = activeDbFileProvider()
        val activeAttDir = activeAttachmentsDirProvider()
        val hadOriginalDb = activeDbFile.exists() ||
            SQLITE_SIDECAR_SUFFIXES.any { File("${activeDbFile.path}$it").exists() }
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
        } catch (t: Exception) {
            val message = "Aktivasi restore gagal (${t.message ?: t::class.java.simpleName}); database dan lampiran dikembalikan ke kondisi awal."
            recoverByRollingBack(journal = currentJournal, reasonMessage = message, originalCause = t)
        }
    }

    private fun recoverByRollingBack(
        journal: RestoreActivationJournal,
        reasonMessage: String,
        originalCause: Throwable? = null
    ): ColdStartActivationOutcome {
        return try {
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

            // 1. Restore original database (or clean partial active DB if none existed originally)
            deleteDatabaseAndSidecars(activeDbFile)
            if (rollbackJournal.hadOriginalDatabase) {
                val rollbackDbDir = File(rollbackDir, ROLLBACK_DB_SUBDIR)
                val backupMainDb = File(rollbackDbDir, activeDbFile.name)
                if (!backupMainDb.isFile) {
                    throw IOException("File rollback database asli hilang dari direktori rollback.")
                }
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
                if (!rollbackAttDir.isDirectory) {
                    throw IOException("Direktori rollback lampiran asli hilang.")
                }
                copyDirectoryRecursively(rollbackAttDir, activeAttDir)
            }

            onBeforeRollbackDeletesBackup?.invoke()

            val outcome = recordTerminalOutcome(
                journal = rollbackJournal,
                status = PostStartupRestoreOutcomeStatus.ROLLED_BACK,
                message = reasonMessage
            )
            cleanupRollbackAndCandidate(rollbackJournal)
            journalStore.clearJournal()
            ColdStartActivationOutcome.RolledBack(outcome)
        } catch (rollbackErr: Exception) {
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
            ColdStartActivationOutcome.FailedRollbackError(outcome, rollbackErr)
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
            if (activeDbFile.isFile) {
                copyFileFsync(activeDbFile, File(rollbackDbDir, activeDbFile.name))
            }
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

    private fun cleanupRollbackAndCandidate(journal: RestoreActivationJournal) {
        journalStore.resolveInsideWorkspaceOrNull(journal.rollbackRelativePath)?.let { rollbackDir ->
            if (rollbackDir.exists()) rollbackDir.deleteRecursively()
        }
        val stagedCandidateRoot = journalStore.resolveInsideWorkspaceOrNull(
            "${PendingRestoreJournalStore.CANDIDATES_DIR_NAME}/${journal.restoreId}"
        )
        if (stagedCandidateRoot != null && stagedCandidateRoot.exists()) {
            stagedCandidateRoot.deleteRecursively()
        }
    }

    private fun cleanupOrphanedCandidateDirectories(activeJournal: RestoreActivationJournal?) {
        val candidatesDir = journalStore.candidatesDir
        if (!candidatesDir.isDirectory) return
        val keepRestoreId = activeJournal?.restoreId
        candidatesDir.listFiles()?.forEach { child ->
            if (child.name != keepRestoreId) {
                child.deleteRecursively()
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
                try {
                    output.fd.sync()
                } catch (_: IOException) {
                }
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
