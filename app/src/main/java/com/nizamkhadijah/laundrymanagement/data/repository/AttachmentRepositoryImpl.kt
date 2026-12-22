package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.ContentResolver
import android.net.Uri
import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyDomainGDaoWrite
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.AttachmentEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.AuditLogEntity
import com.nizamkhadijah.laundrymanagement.domain.attachment.AttachmentStorageManager
import com.nizamkhadijah.laundrymanagement.domain.attachment.ManagedFileVerificationOutcome
import com.nizamkhadijah.laundrymanagement.domain.attachment.StagedAttachmentCopyOutcome
import com.nizamkhadijah.laundrymanagement.domain.model.Attachment
import com.nizamkhadijah.laundrymanagement.domain.model.AttachmentAccessResult
import com.nizamkhadijah.laundrymanagement.domain.model.AttachmentImportResult
import com.nizamkhadijah.laundrymanagement.domain.model.AttachmentStatus
import com.nizamkhadijah.laundrymanagement.domain.model.AttachmentStatusMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.AttachmentType
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.AuditActorType
import com.nizamkhadijah.laundrymanagement.domain.model.AuditEntityType
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.security.AuditPayloadSerializer
import com.nizamkhadijah.laundrymanagement.domain.security.AuthenticatedOwnerSession
import com.nizamkhadijah.laundrymanagement.domain.security.LeaseExecutionResult
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import com.nizamkhadijah.laundrymanagement.domain.security.SessionInvalidationReason
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import java.util.concurrent.Callable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Implements [AttachmentRepository] with mandatory [DatabaseOperationCoordinator]
 * admission control (M6-01B-18).
 *
 * Lock ordering contract (never invert):
 * Session lease -> DB operation lease ([DatabaseOperationCoordinator]) -> [writeMutex] ->
 * `ProcessAuthSessionStore.stateLock` -> Room transaction.
 *
 * DB lease boundaries vs filesystem I/O:
 * - [importFromUri] / [importFromStream]: DB lease is acquired separately for the pre-copy
 *   authorization check and for the post-copy metadata/audit commit. SAF stream opening,
 *   staging file copy, SHA-256 hashing, atomic move, and failure cleanup run strictly outside
 *   any DB lease or [writeMutex].
 * - [openVerifiedAttachment]: DB lease is acquired for initial metadata lookup and (only when
 *   an `ACTIVE` attachment is found missing/corrupted on disk) separately for the `ACTIVE -> MISSING`
 *   status/audit commit. Disk reading, size checks, and SHA-256 checksum verification run strictly
 *   outside any DB lease.
 * - [markAttachmentDeleted]: DB lease + [writeMutex] cover only the `DELETED` metadata + audit
 *   transaction; physical file deletion runs after the DB lease is released.
 *
 * `DatabaseMaintenanceInProgressException` and `CancellationException` always propagate directly
 * to callers, with `finally` blocks releasing leases and cleaning up uncommitted staged files.
 */
@OptIn(RepositoryOnlyDomainGDaoWrite::class)
class AttachmentRepositoryImpl internal constructor(
    private val database: AppDatabase,
    private val sessionStore: ProcessAuthSessionStore,
    private val storageManager: AttachmentStorageManager,
    private val contentResolver: ContentResolver?,
    private val databaseOperationCoordinator: DatabaseOperationCoordinator,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val utcTimeProvider: () -> Long = { System.currentTimeMillis() },
    private val uuidGenerator: () -> String = { UUID.randomUUID().toString() },
    private val insertAttachmentAction: (AttachmentEntity) -> Unit = { entity ->
        database.attachmentDao().insertSync(AttachmentRepositoryWriteAccess, entity)
    }
) : AttachmentRepository {

    private val businessDao = database.businessDao()
    private val userDao = database.userDao()
    private val userSessionDao = database.userSessionDao()
    private val registeredDeviceDao = database.registeredDeviceDao()
    private val attachmentDao = database.attachmentDao()
    private val auditLogDao = database.auditLogDao()
    private val writeMutex = Mutex()

    override suspend fun importFromUri(
        businessId: String,
        uri: Uri,
        fileName: String,
        mimeType: String,
        attachmentType: AttachmentType,
        expectedSha256: String?
    ): AttachmentImportResult {
        val resolver = contentResolver
            ?: return AttachmentImportResult.StorageWriteFailed("ContentResolver tidak tersedia.")
        return importFromStream(
            businessId = businessId,
            fileName = fileName,
            mimeType = mimeType,
            attachmentType = attachmentType,
            expectedSha256 = expectedSha256,
            openStream = {
                resolver.openInputStream(uri)
                    ?: throw IOException("Sumber file SAF tidak dapat dibuka.")
            }
        )
    }

    override suspend fun importFromStream(
        businessId: String,
        fileName: String,
        mimeType: String,
        attachmentType: AttachmentType,
        expectedSha256: String?,
        openStream: () -> InputStream
    ): AttachmentImportResult {
        val trimmedBusinessId = businessId.trim()
        val trimmedFileName = fileName.trim()
        val trimmedMimeType = mimeType.trim()
        if (trimmedBusinessId.isEmpty() || trimmedFileName.isEmpty() || trimmedMimeType.isEmpty()) {
            return AttachmentImportResult.InvalidInput(
                "businessId, fileName, dan mimeType wajib diisi."
            )
        }

        val lease = sessionStore.acquireMutationLease()
            ?: return AttachmentImportResult.UnauthenticatedSession

        return try {
            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                lease.invalidationReasonOrNull()?.let { reason ->
                    return@withContext reason.toImportRejection()
                }

                val precheckRejection = databaseOperationCoordinator.withDatabaseOperation {
                    try {
                        val execution = sessionStore.executeWithVerifiedLease(lease) {
                            database.runInTransaction(
                                Callable {
                                    authorizeActiveUserSync(
                                        session = lease.session,
                                        targetBusinessId = trimmedBusinessId,
                                        requireOwner = false
                                    )
                                }
                            )
                        }
                        when (execution) {
                            is LeaseExecutionResult.Executed -> when (val auth = execution.value) {
                                is UserAuthSyncResult.Authorized -> null
                                is UserAuthSyncResult.Denied -> auth.reason.toImportRejection()
                            }
                            is LeaseExecutionResult.Invalidated -> execution.reason.toImportRejection()
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        AttachmentImportResult.DatabaseError(
                            message = "Gagal memvalidasi sesi pengguna sebelum menyalin lampiran.",
                            cause = e
                        )
                    }
                }
                if (precheckRejection != null) {
                    return@withContext precheckRejection
                }

                coroutineContext.ensureActive()
                val attachmentId = uuidGenerator()
                val staged = when (
                    val copyOutcome = storageManager.copyFromStream(
                        businessId = trimmedBusinessId,
                        attachmentId = attachmentId,
                        rawFileName = trimmedFileName,
                        expectedSha256 = expectedSha256,
                        openInputStream = openStream
                    )
                ) {
                    is StagedAttachmentCopyOutcome.Success -> copyOutcome
                    is StagedAttachmentCopyOutcome.InvalidInput -> {
                        return@withContext AttachmentImportResult.InvalidInput(copyOutcome.message)
                    }
                    is StagedAttachmentCopyOutcome.PermissionDenied -> {
                        return@withContext AttachmentImportResult.PermissionDenied(
                            message = copyOutcome.message,
                            cause = copyOutcome.cause
                        )
                    }
                    is StagedAttachmentCopyOutcome.StorageWriteFailed -> {
                        return@withContext AttachmentImportResult.StorageWriteFailed(
                            message = copyOutcome.message,
                            cause = copyOutcome.cause
                        )
                    }
                    is StagedAttachmentCopyOutcome.ChecksumMismatch -> {
                        return@withContext AttachmentImportResult.ChecksumMismatch(
                            expectedSha256 = copyOutcome.expectedSha256,
                            actualSha256 = copyOutcome.actualSha256
                        )
                    }
                }

                var dbCommitted = false
                try {
                    coroutineContext.ensureActive()
                    lease.invalidationReasonOrNull()?.let { reason ->
                        return@withContext reason.toImportRejection()
                    }

                    val commitResult = databaseOperationCoordinator.withDatabaseOperation {
                        writeMutex.withLock {
                            coroutineContext.ensureActive()
                            lease.invalidationReasonOrNull()?.let { reason ->
                                return@withLock reason.toImportRejection()
                            }
                            try {
                                val execution = sessionStore.executeWithVerifiedLease(lease) {
                                    database.runInTransaction(
                                        Callable {
                                            val auth = when (
                                                val res = authorizeActiveUserSync(
                                                    session = lease.session,
                                                    targetBusinessId = trimmedBusinessId,
                                                    requireOwner = false
                                                )
                                            ) {
                                                is UserAuthSyncResult.Authorized -> res
                                                is UserAuthSyncResult.Denied -> {
                                                    return@Callable res.reason.toImportRejection()
                                                }
                                            }

                                            val nowUtcMillis = utcTimeProvider()
                                            val entity = AttachmentEntity(
                                                id = attachmentId,
                                                businessId = auth.businessId,
                                                fileName = trimmedFileName,
                                                mimeType = trimmedMimeType,
                                                fileSizeBytes = staged.fileSizeBytes,
                                                storagePath = staged.normalizedStoragePath,
                                                checksumSha256 = staged.checksumSha256,
                                                attachmentType = attachmentType.name,
                                                status = AttachmentStatus.ACTIVE.name,
                                                createdByUserId = auth.actorId,
                                                createdAt = nowUtcMillis
                                            )
                                            insertAttachmentAction(entity)

                                            val auditAfter = AuditPayloadSerializer.serializeForAction(
                                                action = AuditAction.ATTACHMENT_IMPORTED,
                                                fields = mapOf(
                                                    "file_name" to entity.fileName,
                                                    "mime_type" to entity.mimeType,
                                                    "file_size_bytes" to entity.fileSizeBytes,
                                                    "storage_path" to entity.storagePath,
                                                    "checksum_sha256" to entity.checksumSha256,
                                                    "attachment_type" to entity.attachmentType,
                                                    "status" to entity.status
                                                )
                                            )
                                            auditLogDao.insertSync(
                                                AuditLogEntity(
                                                    id = uuidGenerator(),
                                                    businessId = auth.businessId,
                                                    actorUserId = auth.actorId,
                                                    actorType = AuditActorType.USER.name,
                                                    action = AuditAction.ATTACHMENT_IMPORTED,
                                                    entityType = AuditEntityType.ATTACHMENT,
                                                    entityId = entity.id,
                                                    beforeData = null,
                                                    afterData = auditAfter,
                                                    reason = null,
                                                    deviceId = auth.deviceId,
                                                    correlationId = null,
                                                    createdAt = nowUtcMillis
                                                )
                                            )

                                            AttachmentImportResult.Success(entity.toDomain())
                                        }
                                    )
                                }
                                when (execution) {
                                    is LeaseExecutionResult.Executed -> execution.value
                                    is LeaseExecutionResult.Invalidated -> execution.reason.toImportRejection()
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                AttachmentImportResult.DatabaseError(
                                    message = "Gagal menyimpan metadata lampiran terverifikasi ke database.",
                                    cause = e
                                )
                            }
                        }
                    }
                    if (commitResult is AttachmentImportResult.Success) {
                        dbCommitted = true
                    }
                    commitResult
                } finally {
                    if (!dbCommitted) {
                        storageManager.cleanupManagedRelativePath(staged.normalizedStoragePath)
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    override suspend fun openVerifiedAttachment(
        businessId: String,
        attachmentId: String
    ): AttachmentAccessResult {
        val trimmedBusinessId = businessId.trim()
        val trimmedAttachmentId = attachmentId.trim()
        if (trimmedBusinessId.isEmpty() || trimmedAttachmentId.isEmpty()) {
            return AttachmentAccessResult.InvalidInput
        }

        val lease = sessionStore.acquireMutationLease()
            ?: return AttachmentAccessResult.UnauthenticatedSession

        return try {
            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                lease.invalidationReasonOrNull()?.let { reason ->
                    return@withContext reason.toAccessRejection()
                }

                val loaded = databaseOperationCoordinator.withDatabaseOperation {
                    try {
                        val execution = sessionStore.executeWithVerifiedLease(lease) {
                            database.runInTransaction(
                                Callable {
                                    val auth = when (
                                        val res = authorizeActiveUserSync(
                                            session = lease.session,
                                            targetBusinessId = trimmedBusinessId,
                                            requireOwner = false
                                        )
                                    ) {
                                        is UserAuthSyncResult.Authorized -> res
                                        is UserAuthSyncResult.Denied -> {
                                            return@Callable AccessLoadOutcome.Done(res.reason.toAccessRejection())
                                        }
                                    }

                                    val entity = attachmentDao.getByBusinessAndIdSync(
                                        businessId = auth.businessId,
                                        id = trimmedAttachmentId
                                    ) ?: return@Callable AccessLoadOutcome.Done(AttachmentAccessResult.NotFound)

                                    val currentDomain = entity.toDomain()
                                    if (currentDomain.status == AttachmentStatus.DELETED) {
                                        return@Callable AccessLoadOutcome.Done(
                                            AttachmentAccessResult.Deleted(currentDomain)
                                        )
                                    }

                                    AccessLoadOutcome.ReadyForVerification(currentDomain)
                                }
                            )
                        }
                        when (execution) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> {
                                AccessLoadOutcome.Done(execution.reason.toAccessRejection())
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        AccessLoadOutcome.Done(
                            AttachmentAccessResult.DatabaseError(
                                message = "Gagal memverifikasi atau membuka file lampiran.",
                                cause = e
                            )
                        )
                    }
                }

                val loadedDomain = when (loaded) {
                    is AccessLoadOutcome.Done -> return@withContext loaded.result
                    is AccessLoadOutcome.ReadyForVerification -> loaded.attachment
                }

                coroutineContext.ensureActive()
                val verification = storageManager.resolveAndVerifyExistingFile(
                    storagePath = loadedDomain.storagePath,
                    expectedSizeBytes = loadedDomain.fileSizeBytes,
                    expectedChecksumSha256 = loadedDomain.checksumSha256
                )

                when (verification) {
                    is ManagedFileVerificationOutcome.Valid -> {
                        if (loadedDomain.status == AttachmentStatus.MISSING) {
                            AttachmentAccessResult.MissingOrCorruptedFile(
                                attachment = loadedDomain,
                                reason = "Status lampiran sebelumnya sudah ditandai MISSING."
                            )
                        } else {
                            AttachmentAccessResult.ValidFile(
                                attachment = loadedDomain,
                                file = verification.file
                            )
                        }
                    }
                    is ManagedFileVerificationOutcome.Missing,
                    is ManagedFileVerificationOutcome.Corrupted -> {
                        val failureReason = when (verification) {
                            is ManagedFileVerificationOutcome.Missing -> verification.reason
                            is ManagedFileVerificationOutcome.Corrupted -> verification.reason
                            else -> ""
                        }
                        if (loadedDomain.status != AttachmentStatus.ACTIVE) {
                            return@withContext AttachmentAccessResult.MissingOrCorruptedFile(
                                attachment = loadedDomain,
                                reason = failureReason
                            )
                        }

                        coroutineContext.ensureActive()
                        lease.invalidationReasonOrNull()?.let { reason ->
                            return@withContext reason.toAccessRejection()
                        }

                        databaseOperationCoordinator.withDatabaseOperation {
                            writeMutex.withLock {
                                coroutineContext.ensureActive()
                                lease.invalidationReasonOrNull()?.let { reason ->
                                    return@withLock reason.toAccessRejection()
                                }
                                try {
                                    val execution = sessionStore.executeWithVerifiedLease(lease) {
                                        database.runInTransaction(
                                            Callable {
                                                val auth = when (
                                                    val res = authorizeActiveUserSync(
                                                        session = lease.session,
                                                        targetBusinessId = trimmedBusinessId,
                                                        requireOwner = false
                                                    )
                                                ) {
                                                    is UserAuthSyncResult.Authorized -> res
                                                    is UserAuthSyncResult.Denied -> {
                                                        return@Callable res.reason.toAccessRejection()
                                                    }
                                                }

                                                val latestEntity = attachmentDao.getByBusinessAndIdSync(
                                                    businessId = auth.businessId,
                                                    id = trimmedAttachmentId
                                                ) ?: return@Callable AttachmentAccessResult.NotFound

                                                val latestDomain = latestEntity.toDomain()
                                                if (latestDomain.status == AttachmentStatus.DELETED) {
                                                    return@Callable AttachmentAccessResult.Deleted(latestDomain)
                                                }
                                                if (latestDomain.status != AttachmentStatus.ACTIVE) {
                                                    return@Callable AttachmentAccessResult.MissingOrCorruptedFile(
                                                        attachment = latestDomain,
                                                        reason = failureReason
                                                    )
                                                }

                                                val updatedCount = attachmentDao.updateStatusSync(
                                                    access = AttachmentRepositoryWriteAccess,
                                                    businessId = auth.businessId,
                                                    id = latestEntity.id,
                                                    status = AttachmentStatus.MISSING.name
                                                )
                                                check(updatedCount == 1) {
                                                    "Gagal memperbarui status lampiran menjadi MISSING."
                                                }
                                                auditLogDao.insertSync(
                                                    AuditLogEntity(
                                                        id = uuidGenerator(),
                                                        businessId = auth.businessId,
                                                        actorUserId = auth.actorId,
                                                        actorType = AuditActorType.USER.name,
                                                        action = AuditAction.ATTACHMENT_STATUS_CHANGED,
                                                        entityType = AuditEntityType.ATTACHMENT,
                                                        entityId = latestEntity.id,
                                                        beforeData = AuditPayloadSerializer.serializeForAction(
                                                            action = AuditAction.ATTACHMENT_STATUS_CHANGED,
                                                            fields = mapOf("previous_status" to AttachmentStatus.ACTIVE.name)
                                                        ),
                                                        afterData = AuditPayloadSerializer.serializeForAction(
                                                            action = AuditAction.ATTACHMENT_STATUS_CHANGED,
                                                            fields = mapOf("new_status" to AttachmentStatus.MISSING.name)
                                                        ),
                                                        reason = failureReason,
                                                        deviceId = auth.deviceId,
                                                        correlationId = null,
                                                        createdAt = utcTimeProvider()
                                                    )
                                                )
                                                AttachmentAccessResult.MissingOrCorruptedFile(
                                                    attachment = latestDomain.copy(status = AttachmentStatus.MISSING),
                                                    reason = failureReason
                                                )
                                            }
                                        )
                                    }
                                    when (execution) {
                                        is LeaseExecutionResult.Executed -> execution.value
                                        is LeaseExecutionResult.Invalidated -> execution.reason.toAccessRejection()
                                    }
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    AttachmentAccessResult.DatabaseError(
                                        message = "Gagal memverifikasi atau membuka file lampiran.",
                                        cause = e
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    override suspend fun markAttachmentDeleted(
        businessId: String,
        attachmentId: String
    ): AttachmentStatusMutationResult {
        val trimmedBusinessId = businessId.trim()
        val trimmedAttachmentId = attachmentId.trim()
        if (trimmedBusinessId.isEmpty() || trimmedAttachmentId.isEmpty()) {
            return AttachmentStatusMutationResult.InvalidInput
        }

        val lease = sessionStore.acquireMutationLease()
            ?: return AttachmentStatusMutationResult.UnauthenticatedSession

        return try {
            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                lease.invalidationReasonOrNull()?.let { reason ->
                    return@withContext reason.toDeleteRejection()
                }

                val mutationResult = databaseOperationCoordinator.withDatabaseOperation {
                    writeMutex.withLock {
                        coroutineContext.ensureActive()
                        lease.invalidationReasonOrNull()?.let { reason ->
                            return@withLock reason.toDeleteRejection()
                        }

                        try {
                            val execution = sessionStore.executeWithVerifiedLease(lease) {
                                database.runInTransaction(
                                    Callable {
                                        val auth = when (
                                            val res = authorizeActiveUserSync(
                                                session = lease.session,
                                                targetBusinessId = trimmedBusinessId,
                                                requireOwner = true
                                            )
                                        ) {
                                            is UserAuthSyncResult.Authorized -> res
                                            is UserAuthSyncResult.Denied -> {
                                                return@Callable when (res.reason) {
                                                    AuthFailureReason.INVALID_SESSION -> AttachmentStatusMutationResult.InvalidSession
                                                    AuthFailureReason.ACTOR_NOT_AUTHORIZED -> AttachmentStatusMutationResult.ActorNotActiveOwner
                                                    AuthFailureReason.TENANT_MISMATCH -> AttachmentStatusMutationResult.TenantMismatch
                                                }
                                            }
                                        }

                                        val entity = attachmentDao.getByBusinessAndIdSync(
                                            businessId = auth.businessId,
                                            id = trimmedAttachmentId
                                        ) ?: return@Callable AttachmentStatusMutationResult.NotFound

                                        if (entity.status == AttachmentStatus.DELETED.name) {
                                            return@Callable AttachmentStatusMutationResult.Success(entity.toDomain())
                                        }

                                        val updatedCount = attachmentDao.updateStatusSync(
                                            access = AttachmentRepositoryWriteAccess,
                                            businessId = auth.businessId,
                                            id = entity.id,
                                            status = AttachmentStatus.DELETED.name
                                        )
                                        check(updatedCount == 1) {
                                            "Gagal menandai lampiran sebagai DELETED."
                                        }

                                        auditLogDao.insertSync(
                                            AuditLogEntity(
                                                id = uuidGenerator(),
                                                businessId = auth.businessId,
                                                actorUserId = auth.actorId,
                                                actorType = AuditActorType.USER.name,
                                                action = AuditAction.ATTACHMENT_STATUS_CHANGED,
                                                entityType = AuditEntityType.ATTACHMENT,
                                                entityId = entity.id,
                                                beforeData = AuditPayloadSerializer.serializeForAction(
                                                    action = AuditAction.ATTACHMENT_STATUS_CHANGED,
                                                    fields = mapOf("previous_status" to entity.status)
                                                ),
                                                afterData = AuditPayloadSerializer.serializeForAction(
                                                    action = AuditAction.ATTACHMENT_STATUS_CHANGED,
                                                    fields = mapOf("new_status" to AttachmentStatus.DELETED.name)
                                                ),
                                                reason = null,
                                                deviceId = auth.deviceId,
                                                correlationId = null,
                                                createdAt = utcTimeProvider()
                                            )
                                        )

                                        AttachmentStatusMutationResult.Success(
                                            entity.copy(status = AttachmentStatus.DELETED.name).toDomain()
                                        )
                                    }
                                )
                            }
                            when (execution) {
                                is LeaseExecutionResult.Executed -> execution.value
                                is LeaseExecutionResult.Invalidated -> execution.reason.toDeleteRejection()
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            AttachmentStatusMutationResult.DatabaseError(
                                message = "Gagal menghapus logis lampiran.",
                                cause = e
                            )
                        }
                    }
                }

                if (mutationResult is AttachmentStatusMutationResult.Success) {
                    storageManager.cleanupManagedRelativePath(mutationResult.attachment.storagePath)
                }
                mutationResult
            }
        } finally {
            lease.close()
        }
    }

    private fun authorizeActiveUserSync(
        session: AuthenticatedOwnerSession,
        targetBusinessId: String,
        requireOwner: Boolean
    ): UserAuthSyncResult {
        val sessionBusinessId = session.businessId.trim()
        val sessionActorId = session.ownerId.trim()
        if (sessionBusinessId.isEmpty() || sessionActorId.isEmpty()) {
            return UserAuthSyncResult.Denied(AuthFailureReason.INVALID_SESSION)
        }

        val business = businessDao.getBusinessByIdSync(sessionBusinessId)
            ?: return UserAuthSyncResult.Denied(AuthFailureReason.INVALID_SESSION)
        val businessStatus = runCatching {
            BusinessStatus.fromStorage(business.businessStatus)
        }.getOrNull()
        if (businessStatus != BusinessStatus.ACTIVE) {
            return UserAuthSyncResult.Denied(AuthFailureReason.INVALID_SESSION)
        }
        if (business.id != targetBusinessId) {
            return UserAuthSyncResult.Denied(AuthFailureReason.TENANT_MISMATCH)
        }

        val actor = userDao.getUserByIdSync(sessionActorId)
            ?: return UserAuthSyncResult.Denied(AuthFailureReason.ACTOR_NOT_AUTHORIZED)
        if (actor.businessId != business.id) {
            return UserAuthSyncResult.Denied(AuthFailureReason.INVALID_SESSION)
        }
        val role = runCatching { UserRole.fromStorage(actor.role) }.getOrNull()
        val status = runCatching { UserStatus.fromStorage(actor.status) }.getOrNull()
        val roleAllowed = if (requireOwner) {
            role == UserRole.OWNER
        } else {
            role == UserRole.OWNER || role == UserRole.EMPLOYEE
        }
        if (!roleAllowed || status != UserStatus.ACTIVE) {
            return UserAuthSyncResult.Denied(AuthFailureReason.ACTOR_NOT_AUTHORIZED)
        }

        var boundDeviceId: String? = null
        val boundSessionId = session.userSessionId?.trim()
        if (boundSessionId != null) {
            if (boundSessionId.isEmpty()) {
                return UserAuthSyncResult.Denied(AuthFailureReason.INVALID_SESSION)
            }
            val dbSession = userSessionDao.getSessionByIdSync(boundSessionId)
                ?: return UserAuthSyncResult.Denied(AuthFailureReason.INVALID_SESSION)
            val dbSessionStatus = runCatching {
                UserSessionStatus.fromStorage(dbSession.status)
            }.getOrNull()
            if (dbSession.businessId != business.id ||
                dbSession.userId != actor.id ||
                dbSessionStatus != UserSessionStatus.ACTIVE
            ) {
                return UserAuthSyncResult.Denied(AuthFailureReason.INVALID_SESSION)
            }
            boundDeviceId = dbSession.deviceId
        }

        val candidateDeviceId = session.deviceId?.trim()?.takeIf { it.isNotEmpty() } ?: boundDeviceId
        val resolvedDeviceId = candidateDeviceId?.let { devId ->
            registeredDeviceDao.getDeviceByIdSync(devId)
                ?.takeIf { it.businessId == business.id }
                ?.id
        }

        return UserAuthSyncResult.Authorized(
            businessId = business.id,
            actorId = actor.id,
            deviceId = resolvedDeviceId
        )
    }

    private fun AttachmentEntity.toDomain(): Attachment {
        return Attachment(
            id = id,
            businessId = businessId,
            fileName = fileName,
            mimeType = mimeType,
            fileSizeBytes = fileSizeBytes,
            storagePath = storagePath,
            checksumSha256 = checksumSha256,
            attachmentType = AttachmentType.fromStorage(attachmentType),
            status = AttachmentStatus.fromStorage(status),
            createdByUserId = createdByUserId,
            createdAt = createdAt
        )
    }

    private fun SessionInvalidationReason.toImportRejection(): AttachmentImportResult {
        return when (this) {
            SessionInvalidationReason.CLEARED -> AttachmentImportResult.UnauthenticatedSession
            SessionInvalidationReason.REPLACED -> AttachmentImportResult.InvalidSession
        }
    }

    private fun AuthFailureReason.toImportRejection(): AttachmentImportResult {
        return when (this) {
            AuthFailureReason.INVALID_SESSION -> AttachmentImportResult.InvalidSession
            AuthFailureReason.ACTOR_NOT_AUTHORIZED -> AttachmentImportResult.ActorNotActiveUser
            AuthFailureReason.TENANT_MISMATCH -> AttachmentImportResult.TenantMismatch
        }
    }

    private fun SessionInvalidationReason.toAccessRejection(): AttachmentAccessResult {
        return when (this) {
            SessionInvalidationReason.CLEARED -> AttachmentAccessResult.UnauthenticatedSession
            SessionInvalidationReason.REPLACED -> AttachmentAccessResult.InvalidSession
        }
    }

    private fun AuthFailureReason.toAccessRejection(): AttachmentAccessResult {
        return when (this) {
            AuthFailureReason.INVALID_SESSION -> AttachmentAccessResult.InvalidSession
            AuthFailureReason.ACTOR_NOT_AUTHORIZED -> AttachmentAccessResult.ActorNotActiveUser
            AuthFailureReason.TENANT_MISMATCH -> AttachmentAccessResult.TenantMismatch
        }
    }

    private fun SessionInvalidationReason.toDeleteRejection(): AttachmentStatusMutationResult {
        return when (this) {
            SessionInvalidationReason.CLEARED -> AttachmentStatusMutationResult.UnauthenticatedSession
            SessionInvalidationReason.REPLACED -> AttachmentStatusMutationResult.InvalidSession
        }
    }

    private sealed interface AccessLoadOutcome {
        data class ReadyForVerification(val attachment: Attachment) : AccessLoadOutcome
        data class Done(val result: AttachmentAccessResult) : AccessLoadOutcome
    }

    private enum class AuthFailureReason {
        INVALID_SESSION,
        ACTOR_NOT_AUTHORIZED,
        TENANT_MISMATCH
    }

    private sealed interface UserAuthSyncResult {
        data class Authorized(
            val businessId: String,
            val actorId: String,
            val deviceId: String?
        ) : UserAuthSyncResult

        data class Denied(val reason: AuthFailureReason) : UserAuthSyncResult
    }
}
