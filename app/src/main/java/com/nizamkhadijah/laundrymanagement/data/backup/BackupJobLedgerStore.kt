package com.nizamkhadijah.laundrymanagement.data.backup

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyDomainGDaoWrite
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.BackupJobEntity
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupJobRecord
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupJobStatus
import com.nizamkhadijah.laundrymanagement.domain.backup.SafVerificationStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * Authoritative backup job ledger backed by Room `backup_jobs` (schema v15, M6-01 / G21),
 * coordinated through [DatabaseOperationCoordinator].
 *
 * Optional [dataStore] is maintained **only** as a fast non-authoritative UI cache mirror.
 * Passwords, derived keys, salts, nonces, and SAF document URIs are never stored here.
 */
@OptIn(RepositoryOnlyDomainGDaoWrite::class)
class BackupJobLedgerStore(
    private val database: AppDatabase,
    private val databaseOperationCoordinator: DatabaseOperationCoordinator,
    private val dataStore: DataStore<Preferences>? = null
) {

    val lastJobRecord: Flow<BackupJobRecord?> = databaseOperationCoordinator.observeDatabaseFlow {
        database.backupJobDao().observeLatest()
    }.map { it?.toDomain() }

    val lastCompletedAtUtcMillis: Flow<Long?> = databaseOperationCoordinator.observeDatabaseFlow {
        database.backupJobDao().observeLatestCompletedAt()
    }

    /**
     * Reconciles any stale `RUNNING` job rows left behind by an interrupted process into `FAILED`.
     */
    suspend fun reconcileStaleRunningJob(nowUtcMillis: Long): BackupJobRecord? {
        val latest = withContext(Dispatchers.IO) {
            databaseOperationCoordinator.withDatabaseOperationWithAccess { access ->
                databaseOperationCoordinator.withDatabaseOperationBlocking(access) {
                    val dao = database.backupJobDao()
                    val running = dao.listRunningSync()
                    if (running.isNotEmpty()) {
                        dao.reconcileAllRunningJobsSync(
                            finishedAtUtc = nowUtcMillis,
                            errorSummary = STALE_RUNNING_ERROR_MESSAGE
                        )
                    }
                    dao.getLatestSync()?.toDomain()
                }
            }
        }
        syncCacheBestEffort(latest, completedAtOverride = null)
        return latest
    }

    /**
     * Commits a `RUNNING` row into Room **before** SQLite snapshot capture so the snapshot inside
     * `.zmbk` contains `status = 'RUNNING'` for `id == manifest.backupId`.
     */
    suspend fun markRunning(
        jobId: String,
        businessId: String,
        initiatedByUserId: String?,
        startedAtUtcMillis: Long,
        schemaVersion: Int = AppDatabase.DATABASE_VERSION
    ): BackupJobRecord {
        val entity = BackupJobEntity(
            id = jobId,
            businessId = businessId,
            createdByUserId = initiatedByUserId,
            backupType = BackupJobEntity.BACKUP_TYPE_MANUAL,
            backupScope = BackupJobEntity.BACKUP_SCOPE_FULL,
            status = BackupJobStatus.RUNNING.name,
            startedAtUtc = startedAtUtcMillis,
            finishedAtUtc = null,
            schemaVersion = schemaVersion,
            attachmentCount = 0,
            archiveSizeBytes = 0L,
            safVerificationStatus = null,
            errorSummary = null,
            createdAt = startedAtUtcMillis
        )
        val record = withContext(Dispatchers.IO) {
            databaseOperationCoordinator.withDatabaseOperationWithAccess { access ->
                databaseOperationCoordinator.withDatabaseOperationBlocking(access) {
                    database.backupJobDao().insertSync(entity)
                    entity.toDomain()
                }
            }
        }
        syncCacheBestEffort(record, completedAtOverride = null)
        return record
    }

    /**
     * Transitions an existing `RUNNING` row to `COMPLETED` only after encryption, local archive
     * verification, and SAF export have succeeded.
     */
    suspend fun markCompleted(
        jobId: String,
        finishedAtUtcMillis: Long,
        attachmentCount: Int,
        archiveSizeBytes: Long,
        safVerificationStatus: SafVerificationStatus = SafVerificationStatus.VERIFIED_RE_READ
    ): BackupJobRecord {
        val record = withContext(Dispatchers.IO) {
            databaseOperationCoordinator.withDatabaseOperationWithAccess { access ->
                databaseOperationCoordinator.withDatabaseOperationBlocking(access) {
                    val dao = database.backupJobDao()
                    val existing = dao.getByIdSync(jobId)
                        ?: throw IllegalStateException("Baris backup_jobs '$jobId' tidak ditemukan untuk ditandai selesai.")
                    val effectiveFinished = maxOf(finishedAtUtcMillis, existing.startedAtUtc)
                    val updated = dao.markCompletedSync(
                        jobId = jobId,
                        finishedAtUtc = effectiveFinished,
                        attachmentCount = attachmentCount,
                        archiveSizeBytes = archiveSizeBytes,
                        safVerificationStatus = safVerificationStatus.name
                    )
                    check(updated == 1) {
                        "Transisi backup_jobs '$jobId' ke COMPLETED gagal (updated=$updated, status=${existing.status})."
                    }
                    dao.getByIdSync(jobId)!!.toDomain()
                }
            }
        }
        syncCacheBestEffort(record, completedAtOverride = record.finishedAtUtcMillis)
        return record
    }

    /**
     * Transitions a `RUNNING` row to `FAILED` or `CANCELLED`.
     * Safe to call in cleanup/catch blocks: returns the current row if already terminal or absent.
     */
    suspend fun markTerminalFailure(
        jobId: String,
        status: BackupJobStatus,
        finishedAtUtcMillis: Long,
        errorSummary: String,
        attachmentCount: Int = 0
    ): BackupJobRecord? {
        require(status == BackupJobStatus.FAILED || status == BackupJobStatus.CANCELLED) {
            "Status terminal harus FAILED atau CANCELLED, ditemukan $status"
        }
        val record = withContext(Dispatchers.IO) {
            databaseOperationCoordinator.withDatabaseOperationWithAccess { access ->
                databaseOperationCoordinator.withDatabaseOperationBlocking(access) {
                    val dao = database.backupJobDao()
                    val existing = dao.getByIdSync(jobId) ?: return@withDatabaseOperationBlocking null
                    if (existing.status != BackupJobStatus.RUNNING.name) {
                        return@withDatabaseOperationBlocking existing.toDomain()
                    }
                    val effectiveFinished = maxOf(finishedAtUtcMillis, existing.startedAtUtc)
                    dao.markTerminalFailureSync(
                        jobId = jobId,
                        status = status.name,
                        finishedAtUtc = effectiveFinished,
                        attachmentCount = attachmentCount,
                        errorSummary = errorSummary
                    )
                    dao.getByIdSync(jobId)?.toDomain()
                }
            }
        }
        if (record != null) {
            syncCacheBestEffort(record, completedAtOverride = null)
        }
        return record
    }

    suspend fun getJobById(jobId: String): BackupJobRecord? = withContext(Dispatchers.IO) {
        databaseOperationCoordinator.withDatabaseOperationWithAccess { access ->
            databaseOperationCoordinator.withDatabaseOperationBlocking(access) {
                database.backupJobDao().getByIdSync(jobId)?.toDomain()
            }
        }
    }

    private suspend fun syncCacheBestEffort(
        record: BackupJobRecord?,
        completedAtOverride: Long?
    ) {
        val store = dataStore ?: return
        if (record == null) return
        try {
            store.edit { prefs ->
                prefs[KEY_JOB_ID] = record.jobId
                prefs[KEY_STATUS] = record.status.name
                prefs[KEY_STARTED_AT] = record.startedAtUtcMillis
                if (record.finishedAtUtcMillis != null) {
                    prefs[KEY_FINISHED_AT] = record.finishedAtUtcMillis
                } else {
                    prefs.remove(KEY_FINISHED_AT)
                }
                prefs[KEY_SCHEMA_VERSION] = record.schemaVersion
                prefs[KEY_ATTACHMENT_COUNT] = record.attachmentCount
                prefs[KEY_ARCHIVE_SIZE_BYTES] = record.archiveSizeBytes
                if (record.safVerificationStatus != null) {
                    prefs[KEY_SAF_VERIFICATION_STATUS] = record.safVerificationStatus.name
                } else {
                    prefs.remove(KEY_SAF_VERIFICATION_STATUS)
                }
                if (record.errorSummary != null) {
                    prefs[KEY_ERROR_SUMMARY] = record.errorSummary
                } else {
                    prefs.remove(KEY_ERROR_SUMMARY)
                }
                if (completedAtOverride != null) {
                    prefs[KEY_LAST_COMPLETED_AT] = completedAtOverride
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            // DataStore is strictly a secondary UI cache mirror; Room remains authoritative.
        }
    }

    private fun BackupJobEntity.toDomain(): BackupJobRecord {
        val parsedStatus = BackupJobStatus.entries.firstOrNull { it.name == status }
            ?: BackupJobStatus.FAILED
        val parsedSafStatus = safVerificationStatus?.let { raw ->
            SafVerificationStatus.entries.firstOrNull { it.name == raw }
        }
        return BackupJobRecord(
            jobId = id,
            status = parsedStatus,
            startedAtUtcMillis = startedAtUtc,
            finishedAtUtcMillis = finishedAtUtc,
            schemaVersion = schemaVersion,
            attachmentCount = attachmentCount,
            archiveSizeBytes = archiveSizeBytes,
            safVerificationStatus = parsedSafStatus,
            errorSummary = errorSummary
        )
    }

    companion object {
        const val STALE_RUNNING_ERROR_MESSAGE =
            "Proses backup sebelumnya terhenti sebelum selesai."

        private val KEY_JOB_ID = stringPreferencesKey("backup_job_id")
        private val KEY_STATUS = stringPreferencesKey("backup_job_status")
        private val KEY_STARTED_AT = longPreferencesKey("backup_started_at_utc")
        private val KEY_FINISHED_AT = longPreferencesKey("backup_finished_at_utc")
        private val KEY_SCHEMA_VERSION = intPreferencesKey("backup_schema_version")
        private val KEY_ATTACHMENT_COUNT = intPreferencesKey("backup_attachment_count")
        private val KEY_ARCHIVE_SIZE_BYTES = longPreferencesKey("backup_archive_size_bytes")
        private val KEY_SAF_VERIFICATION_STATUS = stringPreferencesKey("backup_saf_verification_status")
        private val KEY_ERROR_SUMMARY = stringPreferencesKey("backup_error_summary")
        private val KEY_LAST_COMPLETED_AT = longPreferencesKey("backup_last_completed_at_utc")
    }
}
