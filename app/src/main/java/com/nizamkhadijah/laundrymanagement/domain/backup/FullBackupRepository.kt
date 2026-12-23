package com.nizamkhadijah.laundrymanagement.domain.backup

import android.net.Uri
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface FullBackupRepository {
    val progress: StateFlow<BackupProgress>
    val lastJobRecord: Flow<BackupJobRecord?>
    val lastCompletedAtUtcMillis: Flow<Long?>

    /**
     * Creates a consistent, encrypted full backup archive (SQLite database snapshot + all ACTIVE
     * attachments + `manifest.json`) and exports it directly to the user-selected [targetUri] via SAF.
     *
     * Note: The caller should pass a freshly copied `CharArray` if they intend to inspect it separately;
     * this method zeros the passed [passwordChars] array in `finally`.
     */
    suspend fun createAndExportFullBackup(
        passwordChars: CharArray,
        targetUri: Uri,
        kdfParameters: BackupKdfParameters = BackupKdfParameters(),
        destinationCreatedForThisExport: Boolean = false
    ): BackupExecutionResult

    /**
     * Best-effort, non-overlapping startup reconciliation for any stale `RUNNING` backup job rows
     * left by an interrupted process. Never races an active backup or alters terminal rows.
     */
    suspend fun reconcileStaleRunningJobsOnStartup(): BackupJobRecord? = null

    /**
     * Verifies an encrypted `.zmbk` archive against [passwordChars] using streaming GCM decryption
     * and manifest entry SHA-256 checks. Zeros [passwordChars] in `finally`.
     */
    suspend fun verifyEncryptedArchive(
        archiveUri: Uri,
        passwordChars: CharArray
    ): BackupVerificationSummary
}
