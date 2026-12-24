package com.nizamkhadijah.laundrymanagement.domain.backup

import org.json.JSONObject

enum class RestoreStage {
    IDLE,
    READING_ARCHIVE,
    VERIFYING_ARCHIVE,
    STAGING_DATABASE,
    MIGRATING_AND_VALIDATING_DB,
    STAGING_ATTACHMENTS,
    READY_FOR_CONFIRMATION,
    SCHEDULING_ACTIVATION,
    AWAITING_COLD_START_RESTART,
    FAILED,
    CANCELLED
}

data class RestoreProgress(
    val restoreId: String? = null,
    val stage: RestoreStage = RestoreStage.IDLE,
    val statusDetail: String = "",
    val processedAttachments: Int = 0,
    val totalAttachments: Int = 0
) {
    val isInProgress: Boolean
        get() = when (stage) {
            RestoreStage.READING_ARCHIVE,
            RestoreStage.VERIFYING_ARCHIVE,
            RestoreStage.STAGING_DATABASE,
            RestoreStage.MIGRATING_AND_VALIDATING_DB,
            RestoreStage.STAGING_ATTACHMENTS,
            RestoreStage.SCHEDULING_ACTIVATION -> true
            RestoreStage.IDLE,
            RestoreStage.READY_FOR_CONFIRMATION,
            RestoreStage.AWAITING_COLD_START_RESTART,
            RestoreStage.FAILED,
            RestoreStage.CANCELLED -> false
        }
}

enum class RestoreFailureReason {
    UNAUTHORIZED_ROLE,
    INVALID_PASSWORD,
    INVALID_ARCHIVE_URI,
    SAF_OPEN_FAILED,
    CORRUPT_HEADER_OR_MAGIC,
    UNSUPPORTED_ARCHIVE_VERSION,
    AUTHENTICATION_FAILED,
    TRUNCATED_ARCHIVE,
    MANIFEST_INVALID_OR_MISSING,
    UNSAFE_ARCHIVE_ENTRY_OR_DUPLICATE,
    CHECKSUM_OR_SIZE_MISMATCH,
    ATTACHMENT_MISSING_OR_INVALID,
    BUSINESS_IDENTITY_MISMATCH,
    UNSUPPORTED_NEWER_SCHEMA,
    MISSING_MIGRATION_PATH,
    DATABASE_INTEGRITY_FAILED,
    FOREIGN_KEY_VIOLATION,
    DATABASE_MAINTENANCE_BUSY,
    INSUFFICIENT_STORAGE,
    RESTORE_ALREADY_IN_PROGRESS,
    ACTIVATION_FAILED_ROLLED_BACK,
    CORRUPT_RESTORE_JOURNAL,
    CANCELLED,
    UNEXPECTED_ERROR
}

class RestoreExecutionException(
    val reason: RestoreFailureReason,
    message: String,
    cause: Throwable? = null
) : RuntimeException(message, cause)

enum class BusinessIdentityValidationMode {
    /**
     * Requires extracted business to match the active session business (by `id`, or by verified
     * matching non-blank `centralBusinessId` for cross-device replacement of the same registered business).
     */
    MATCH_ACTIVE_BUSINESS,

    /**
     * Validates internal consistency across `businesses`, `users`, `attachments`, `backup_jobs`, and
     * manifest without matching an existing local active business (e.g., unit-level restore of empty DB).
     */
    INTERNAL_CONSISTENCY_ONLY
}

/**
 * Validated metadata displayed to Owner ONLY AFTER AEAD authentication, archive integrity checks,
 * isolated Room migration, SQLite integrity/FK checks, and staged attachment verification succeed.
 * Never contains passwords, encryption keys, or SAF URIs.
 */
data class RestoreSummaryPreview(
    val restoreId: String,
    val backupId: String,
    val createdAtUtcMillis: Long,
    val appVersionName: String,
    val sourceSchemaVersion: Int,
    val targetSchemaVersion: Int,
    val attachmentCount: Int,
    val totalAttachmentBytes: Long,
    val databaseSizeBytes: Long,
    val businessId: String,
    val businessName: String
)

sealed interface RestorePreparationResult {
    data class ReadyForConfirmation(
        val summary: RestoreSummaryPreview
    ) : RestorePreparationResult

    data class Failure(
        val reason: RestoreFailureReason,
        val message: String,
        val cause: Throwable? = null
    ) : RestorePreparationResult

    data class Cancelled(
        val message: String
    ) : RestorePreparationResult
}

sealed interface RestoreConfirmationResult {
    data class ScheduledAwaitingRestart(
        val restoreId: String,
        val backupId: String,
        val summary: RestoreSummaryPreview
    ) : RestoreConfirmationResult

    data class Failure(
        val reason: RestoreFailureReason,
        val message: String,
        val cause: Throwable? = null
    ) : RestoreConfirmationResult
}

enum class RestoreActivationState {
    /** Staged & verified; user confirmed destructive replacement. Cold-start swap has not yet begun. */
    STAGED_AWAITING_COLD_START,

    /** Moving active database & active attachments into isolated rollback directory. */
    MOVING_ACTIVE_TO_ROLLBACK,

    /** Active data safely backed up into rollback directory; staged data not yet moved to active. */
    ACTIVE_BACKED_UP,

    /** Copying staged database & staged attachments into active storage locations. */
    ACTIVATING_STAGED_DATA,

    /** Active files replaced with restored copy; waiting for Room open + health check before cleanup. */
    AWAITING_STARTUP_HEALTH_CHECK,

    /** Health check failed or was interrupted before completion; restoring original data from rollback. */
    ROLLING_BACK,

    /** Health check succeeded and terminal SUCCEEDED outcome is durable; only cleanup remains. */
    COMMITTED,

    /** Rollback succeeded and terminal ROLLED_BACK outcome is durable; only cleanup remains. */
    ROLLED_BACK
}

sealed interface RestoreJournalReadResult {
    data object Absent : RestoreJournalReadResult

    data class Valid(
        val journal: RestoreActivationJournal,
        val recoveredFromBackup: Boolean = false
    ) : RestoreJournalReadResult

    data class Corrupt(
        val reason: String,
        val corruptedPrimary: Boolean = true,
        val corruptedBackup: Boolean = false
    ) : RestoreJournalReadResult
}

/**
 * Durable Room-independent journal written atomically to `<filesDir>/zamira_restore_workspace/journal.json`.
 * Never stores passwords, encryption keys, or SAF URIs.
 */
data class RestoreActivationJournal(
    val restoreId: String,
    val backupId: String,
    val state: RestoreActivationState,
    val businessId: String,
    val businessName: String,
    val backupCreatedAtUtcMillis: Long,
    val appVersionName: String,
    val sourceSchemaVersion: Int,
    val targetSchemaVersion: Int,
    val attachmentCount: Int,
    val stagedDatabaseRelativePath: String,
    val stagedAttachmentsRelativePath: String,
    val rollbackRelativePath: String,
    val hadOriginalDatabase: Boolean = false,
    val hadOriginalAttachments: Boolean = false,
    val scheduledAtUtcMillis: Long,
    val updatedAtUtcMillis: Long,
    val failureMessage: String? = null
) {
    fun toJsonString(): String {
        return JSONObject().apply {
            put("restoreId", restoreId)
            put("backupId", backupId)
            put("state", state.name)
            put("businessId", businessId)
            put("businessName", businessName)
            put("backupCreatedAtUtcMillis", backupCreatedAtUtcMillis)
            put("appVersionName", appVersionName)
            put("sourceSchemaVersion", sourceSchemaVersion)
            put("targetSchemaVersion", targetSchemaVersion)
            put("attachmentCount", attachmentCount)
            put("stagedDatabaseRelativePath", stagedDatabaseRelativePath)
            put("stagedAttachmentsRelativePath", stagedAttachmentsRelativePath)
            put("rollbackRelativePath", rollbackRelativePath)
            put("hadOriginalDatabase", hadOriginalDatabase)
            put("hadOriginalAttachments", hadOriginalAttachments)
            put("scheduledAtUtcMillis", scheduledAtUtcMillis)
            put("updatedAtUtcMillis", updatedAtUtcMillis)
            if (failureMessage != null) {
                put("failureMessage", failureMessage)
            }
        }.toString(2)
    }

    companion object {
        fun fromJsonString(json: String): RestoreActivationJournal {
            val trimmed = json.trim()
            require(trimmed.startsWith("{") && trimmed.endsWith("}")) {
                "Format JSON jurnal restore tidak lengkap atau terpotong."
            }
            val tokener = org.json.JSONTokener(trimmed)
            val parsed = tokener.nextValue() as? JSONObject
                ?: throw IllegalArgumentException("Root jurnal restore harus berupa objek JSON.")
            require(!tokener.more()) {
                "Terdapat karakter tambahan tidak valid setelah objek JSON jurnal restore."
            }

            fun reqNonBlank(key: String): String {
                require(parsed.has(key) && !parsed.isNull(key)) { "Field '$key' jurnal tidak ditemukan." }
                return parsed.getString(key).also {
                    require(it.isNotBlank()) { "Field '$key' jurnal tidak boleh kosong." }
                }
            }

            return RestoreActivationJournal(
                restoreId = reqNonBlank("restoreId"),
                backupId = reqNonBlank("backupId"),
                state = RestoreActivationState.valueOf(reqNonBlank("state")),
                businessId = reqNonBlank("businessId"),
                businessName = reqNonBlank("businessName"),
                backupCreatedAtUtcMillis = parsed.getLong("backupCreatedAtUtcMillis"),
                appVersionName = reqNonBlank("appVersionName"),
                sourceSchemaVersion = parsed.getInt("sourceSchemaVersion"),
                targetSchemaVersion = parsed.getInt("targetSchemaVersion"),
                attachmentCount = parsed.getInt("attachmentCount").also {
                    require(it >= 0) { "attachmentCount tidak boleh negatif." }
                },
                stagedDatabaseRelativePath = reqNonBlank("stagedDatabaseRelativePath"),
                stagedAttachmentsRelativePath = reqNonBlank("stagedAttachmentsRelativePath"),
                rollbackRelativePath = reqNonBlank("rollbackRelativePath"),
                hadOriginalDatabase = parsed.optBoolean("hadOriginalDatabase", false),
                hadOriginalAttachments = parsed.optBoolean("hadOriginalAttachments", false),
                scheduledAtUtcMillis = parsed.getLong("scheduledAtUtcMillis"),
                updatedAtUtcMillis = parsed.getLong("updatedAtUtcMillis"),
                failureMessage = if (parsed.isNull("failureMessage")) {
                    null
                } else {
                    parsed.optString("failureMessage").takeIf { it.isNotBlank() }
                }
            )
        }
    }
}

enum class PostStartupRestoreOutcomeStatus {
    SUCCEEDED,
    ROLLED_BACK,
    ROLLBACK_FAILED
}

data class PostStartupRestoreOutcome(
    val restoreId: String,
    val backupId: String,
    val status: PostStartupRestoreOutcomeStatus,
    val businessName: String,
    val sourceSchemaVersion: Int,
    val targetSchemaVersion: Int,
    val attachmentCount: Int,
    val backupCreatedAtUtcMillis: Long,
    val completedAtUtcMillis: Long,
    val message: String
) {
    fun toJsonString(): String {
        return JSONObject().apply {
            put("restoreId", restoreId)
            put("backupId", backupId)
            put("status", status.name)
            put("businessName", businessName)
            put("sourceSchemaVersion", sourceSchemaVersion)
            put("targetSchemaVersion", targetSchemaVersion)
            put("attachmentCount", attachmentCount)
            put("backupCreatedAtUtcMillis", backupCreatedAtUtcMillis)
            put("completedAtUtcMillis", completedAtUtcMillis)
            put("message", message)
        }.toString(2)
    }

    companion object {
        fun fromJsonString(json: String): PostStartupRestoreOutcome {
            val obj = JSONObject(json)
            return PostStartupRestoreOutcome(
                restoreId = obj.getString("restoreId"),
                backupId = obj.getString("backupId"),
                status = PostStartupRestoreOutcomeStatus.valueOf(obj.getString("status")),
                businessName = obj.getString("businessName"),
                sourceSchemaVersion = obj.getInt("sourceSchemaVersion"),
                targetSchemaVersion = obj.getInt("targetSchemaVersion"),
                attachmentCount = obj.getInt("attachmentCount"),
                backupCreatedAtUtcMillis = obj.getLong("backupCreatedAtUtcMillis"),
                completedAtUtcMillis = obj.getLong("completedAtUtcMillis"),
                message = obj.getString("message")
            )
        }
    }
}
