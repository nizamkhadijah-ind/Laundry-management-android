package com.nizamkhadijah.laundrymanagement.data.backup

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupJobRecord
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupJobStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * Persists only non-sensitive backup execution ledger metadata outside Room (DataStore Preferences),
 * keeping Room schema unchanged at version 14 and never storing passwords, derived keys, salts,
 * nonces, or SAF document URIs.
 */
class BackupJobLedgerStore(
    private val dataStore: DataStore<Preferences>
) {

    val lastJobRecord: Flow<BackupJobRecord?> = dataStore.data.map(::parseJobRecord)

    val lastCompletedAtUtcMillis: Flow<Long?> = dataStore.data.map { prefs ->
        prefs[KEY_LAST_COMPLETED_AT]
    }

    suspend fun reconcileStaleRunningJob(nowUtcMillis: Long): BackupJobRecord? {
        var reconciled: BackupJobRecord? = null
        dataStore.edit { prefs ->
            val rawStatus = prefs[KEY_STATUS] ?: return@edit
            if (rawStatus == BackupJobStatus.RUNNING.name) {
                prefs[KEY_STATUS] = BackupJobStatus.FAILED.name
                prefs[KEY_FINISHED_AT] = nowUtcMillis
                prefs[KEY_ERROR_SUMMARY] = STALE_RUNNING_ERROR_MESSAGE
                reconciled = parseJobRecord(prefs)
            }
        }
        return reconciled ?: parseJobRecord(dataStore.data.first())
    }

    suspend fun markRunning(
        jobId: String,
        startedAtUtcMillis: Long,
        schemaVersion: Int = AppDatabase.DATABASE_VERSION
    ): BackupJobRecord {
        lateinit var record: BackupJobRecord
        dataStore.edit { prefs ->
            prefs[KEY_JOB_ID] = jobId
            prefs[KEY_STATUS] = BackupJobStatus.RUNNING.name
            prefs[KEY_STARTED_AT] = startedAtUtcMillis
            prefs.remove(KEY_FINISHED_AT)
            prefs[KEY_SCHEMA_VERSION] = schemaVersion
            prefs[KEY_ATTACHMENT_COUNT] = 0
            prefs[KEY_ARCHIVE_SIZE_BYTES] = 0L
            prefs.remove(KEY_ERROR_SUMMARY)
            record = BackupJobRecord(
                jobId = jobId,
                status = BackupJobStatus.RUNNING,
                startedAtUtcMillis = startedAtUtcMillis,
                finishedAtUtcMillis = null,
                schemaVersion = schemaVersion,
                attachmentCount = 0,
                archiveSizeBytes = 0L,
                errorSummary = null
            )
        }
        return record
    }

    suspend fun markCompleted(
        jobId: String,
        finishedAtUtcMillis: Long,
        attachmentCount: Int,
        archiveSizeBytes: Long
    ): BackupJobRecord {
        lateinit var record: BackupJobRecord
        dataStore.edit { prefs ->
            val startedAt = prefs[KEY_STARTED_AT] ?: finishedAtUtcMillis
            val schemaVersion = prefs[KEY_SCHEMA_VERSION] ?: AppDatabase.DATABASE_VERSION
            prefs[KEY_JOB_ID] = jobId
            prefs[KEY_STATUS] = BackupJobStatus.COMPLETED.name
            prefs[KEY_FINISHED_AT] = finishedAtUtcMillis
            prefs[KEY_ATTACHMENT_COUNT] = attachmentCount
            prefs[KEY_ARCHIVE_SIZE_BYTES] = archiveSizeBytes
            prefs[KEY_LAST_COMPLETED_AT] = finishedAtUtcMillis
            prefs.remove(KEY_ERROR_SUMMARY)
            record = BackupJobRecord(
                jobId = jobId,
                status = BackupJobStatus.COMPLETED,
                startedAtUtcMillis = startedAt,
                finishedAtUtcMillis = finishedAtUtcMillis,
                schemaVersion = schemaVersion,
                attachmentCount = attachmentCount,
                archiveSizeBytes = archiveSizeBytes,
                errorSummary = null
            )
        }
        return record
    }

    suspend fun markTerminalFailure(
        jobId: String,
        status: BackupJobStatus,
        finishedAtUtcMillis: Long,
        errorSummary: String,
        attachmentCount: Int = 0
    ): BackupJobRecord {
        require(status == BackupJobStatus.FAILED || status == BackupJobStatus.CANCELLED) {
            "Status terminal harus FAILED atau CANCELLED, ditemukan $status"
        }
        lateinit var record: BackupJobRecord
        dataStore.edit { prefs ->
            val startedAt = prefs[KEY_STARTED_AT] ?: finishedAtUtcMillis
            val schemaVersion = prefs[KEY_SCHEMA_VERSION] ?: AppDatabase.DATABASE_VERSION
            prefs[KEY_JOB_ID] = jobId
            prefs[KEY_STATUS] = status.name
            prefs[KEY_FINISHED_AT] = finishedAtUtcMillis
            prefs[KEY_ATTACHMENT_COUNT] = attachmentCount
            prefs[KEY_ARCHIVE_SIZE_BYTES] = 0L
            prefs[KEY_ERROR_SUMMARY] = errorSummary
            record = BackupJobRecord(
                jobId = jobId,
                status = status,
                startedAtUtcMillis = startedAt,
                finishedAtUtcMillis = finishedAtUtcMillis,
                schemaVersion = schemaVersion,
                attachmentCount = attachmentCount,
                archiveSizeBytes = 0L,
                errorSummary = errorSummary
            )
        }
        return record
    }

    private fun parseJobRecord(prefs: Preferences): BackupJobRecord? {
        val jobId = prefs[KEY_JOB_ID] ?: return null
        val statusName = prefs[KEY_STATUS] ?: return null
        val status = BackupJobStatus.entries.firstOrNull { it.name == statusName } ?: return null
        val startedAt = prefs[KEY_STARTED_AT] ?: return null
        return BackupJobRecord(
            jobId = jobId,
            status = status,
            startedAtUtcMillis = startedAt,
            finishedAtUtcMillis = prefs[KEY_FINISHED_AT],
            schemaVersion = prefs[KEY_SCHEMA_VERSION] ?: AppDatabase.DATABASE_VERSION,
            attachmentCount = prefs[KEY_ATTACHMENT_COUNT] ?: 0,
            archiveSizeBytes = prefs[KEY_ARCHIVE_SIZE_BYTES] ?: 0L,
            errorSummary = prefs[KEY_ERROR_SUMMARY]
        )
    }

    companion object {
        private const val STALE_RUNNING_ERROR_MESSAGE =
            "Proses backup sebelumnya terhenti sebelum selesai."

        private val KEY_JOB_ID = stringPreferencesKey("backup_job_id")
        private val KEY_STATUS = stringPreferencesKey("backup_job_status")
        private val KEY_STARTED_AT = longPreferencesKey("backup_started_at_utc")
        private val KEY_FINISHED_AT = longPreferencesKey("backup_finished_at_utc")
        private val KEY_SCHEMA_VERSION = intPreferencesKey("backup_schema_version")
        private val KEY_ATTACHMENT_COUNT = intPreferencesKey("backup_attachment_count")
        private val KEY_ARCHIVE_SIZE_BYTES = longPreferencesKey("backup_archive_size_bytes")
        private val KEY_ERROR_SUMMARY = stringPreferencesKey("backup_error_summary")
        private val KEY_LAST_COMPLETED_AT = longPreferencesKey("backup_last_completed_at_utc")
    }
}
