package com.nizamkhadijah.laundrymanagement.data.repository

import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteException
import android.util.JsonReader
import android.util.JsonToken
import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyPartnerDaoWrite
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationAccess
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.AuditLogEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.PerfumePartnerProfileEntity
import com.nizamkhadijah.laundrymanagement.domain.license.H2LicenseContract
import com.nizamkhadijah.laundrymanagement.domain.partner.AuthenticatedPartnerActivationRequest
import com.nizamkhadijah.laundrymanagement.domain.partner.CreatePendingPartnerProfileRequest
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerClock
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerProfileFailure
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerProfileResult
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerProfileStatus
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerProfileSyncAuthenticator
import com.nizamkhadijah.laundrymanagement.domain.partner.PerfumePartnerProfile
import com.nizamkhadijah.laundrymanagement.domain.partner.PerfumePartnerProfileRepository
import com.nizamkhadijah.laundrymanagement.domain.partner.RejoinPartnerProfileRequest
import com.nizamkhadijah.laundrymanagement.domain.partner.SystemPartnerClock
import com.nizamkhadijah.laundrymanagement.domain.partner.VerifiedPartnerActivation
import com.nizamkhadijah.laundrymanagement.domain.partner.toDomainOrNull
import java.io.IOException
import java.io.StringReader
import java.util.UUID
import org.json.JSONObject

/**
 * Package-sealed write capability token required by `PerfumePartnerProfileDao` write entrypoints.
 *
 * Cannot be referenced without `@OptIn(RepositoryOnlyPartnerDaoWrite::class)`, cannot be
 * implemented outside `data.repository` (`sealed interface`), and its sole runtime instance
 * is `private` inside [RoomPerfumePartnerProfileRepository].
 */
@RepositoryOnlyPartnerDaoWrite
sealed interface E11PartnerProfileDaoWriteAccess

/**
 * Room-backed repository enforcing E11 `perfume_partner_profiles` contracts (DEC-141),
 * including atomic SQLite `sync_id` and `issued_at` anti-replay checks recorded inside
 * append-only A6 `audit_logs` within the same database transaction.
 */
class RoomPerfumePartnerProfileRepository(
    private val database: AppDatabase,
    private val syncAuthenticator: PartnerProfileSyncAuthenticator,
    private val clock: PartnerClock = SystemPartnerClock,
    private val uuidGenerator: () -> String = { UUID.randomUUID().toString() },
    private val databaseOperationCoordinator: DatabaseOperationCoordinator? = null
) : PerfumePartnerProfileRepository {

    @OptIn(RepositoryOnlyPartnerDaoWrite::class)
    private object RepoWriteAccess : E11PartnerProfileDaoWriteAccess

    private val writeLock = Any()
    private val businessDao = database.businessDao()
    private val profileDao = database.perfumePartnerProfileDao()
    private val auditLogDao = database.auditLogDao()

    private inline fun <T> withDbLease(
        operationAccess: DatabaseOperationAccess? = null,
        crossinline block: () -> T
    ): T {
        val coordinator = databaseOperationCoordinator ?: return block()
        return if (operationAccess != null) {
            coordinator.withDatabaseOperationBlocking(operationAccess) { block() }
        } else {
            coordinator.withDatabaseOperationBlocking { block() }
        }
    }

    @OptIn(RepositoryOnlyPartnerDaoWrite::class)
    override fun createPendingProfile(
        request: CreatePendingPartnerProfileRequest
    ): PartnerProfileResult<PerfumePartnerProfile> {
        val businessId = request.businessId
        val partnerCode = request.partnerCode.trim()
        if (businessId.isBlank()) {
            return PartnerProfileResult.Rejected(
                PartnerProfileFailure.InvalidInput("business_id", "business_id must not be blank.")
            )
        }
        if (partnerCode.isBlank()) {
            return PartnerProfileResult.Rejected(
                PartnerProfileFailure.InvalidInput("partner_code", "partner_code must not be blank.")
            )
        }
        if (request.rowIdForInsert != null && request.rowIdForInsert.isBlank()) {
            return PartnerProfileResult.Rejected(
                PartnerProfileFailure.InvalidInput("id", "Profile id must not be blank when provided.")
            )
        }
        val nowUtcMillis = clock.nowUtcMillis()
        if (nowUtcMillis < 0L) {
            return PartnerProfileResult.Rejected(
                PartnerProfileFailure.InvalidTimestampInvariant("Current UTC time must be non-negative.")
            )
        }
        val joinedAt = request.joinedAtUtcMillis ?: nowUtcMillis
        if (joinedAt < 0L) {
            return PartnerProfileResult.Rejected(
                PartnerProfileFailure.InvalidTimestampInvariant("joined_at must be non-negative.")
            )
        }

        val candidateId = request.rowIdForInsert ?: uuidGenerator()
        if (candidateId.isBlank()) {
            return PartnerProfileResult.Rejected(
                PartnerProfileFailure.InvalidInput("id", "Generated profile id must not be blank.")
            )
        }

        return synchronized(writeLock) {
            executeWriteTransaction(businessId = businessId, partnerCode = partnerCode) {
                if (businessDao.getBusinessByIdSync(businessId) == null) {
                    return@executeWriteTransaction PartnerProfileResult.Rejected(
                        PartnerProfileFailure.BusinessNotFound(businessId)
                    )
                }
                if (profileDao.getByPartnerCodeSync(businessId, partnerCode) != null) {
                    return@executeWriteTransaction PartnerProfileResult.Rejected(
                        PartnerProfileFailure.DuplicatePartnerCode(businessId, partnerCode)
                    )
                }
                if (profileDao.getByIdSync(candidateId) != null) {
                    return@executeWriteTransaction PartnerProfileResult.Rejected(
                        PartnerProfileFailure.PersistenceRejected("Profile id '$candidateId' already exists.")
                    )
                }

                val entity = PerfumePartnerProfileEntity(
                    id = candidateId,
                    businessId = businessId,
                    partnerCode = partnerCode,
                    partnerStatus = PartnerProfileStatus.PENDING.name,
                    joinedAt = joinedAt,
                    activatedAt = null,
                    terminatedAt = null,
                    createdAt = nowUtcMillis,
                    updatedAt = nowUtcMillis
                )
                profileDao.persistNewPendingProfileSync(RepoWriteAccess, entity)
                PartnerProfileResult.Verified(entity.toDomainOrNull()!!)
            }
        }
    }

    override fun attemptLocalActivation(
        businessId: String,
        profileId: String
    ): PartnerProfileResult<PerfumePartnerProfile> {
        return PartnerProfileResult.Rejected(
            PartnerProfileFailure.UnauthorizedActivation(
                "Local or UI activation to ACTIVE is prohibited by DEC-141; authenticated central server sync is required."
            )
        )
    }

    override fun activateProfileFromServerSync(
        request: AuthenticatedPartnerActivationRequest
    ): PartnerProfileResult<PerfumePartnerProfile> {
        val nowUtcMillis = clock.nowUtcMillis()
        val verifiedActivation = when (val auth = syncAuthenticator.verifyActivationSync(request, nowUtcMillis)) {
            is PartnerProfileResult.Verified -> auth.value
            is PartnerProfileResult.Rejected -> return auth
        }
        return persistAuthenticatedActivation(verifiedActivation, request, nowUtcMillis)
    }

    @OptIn(RepositoryOnlyPartnerDaoWrite::class)
    private fun persistAuthenticatedActivation(
        verifiedActivation: VerifiedPartnerActivation,
        request: AuthenticatedPartnerActivationRequest,
        nowUtcMillis: Long
    ): PartnerProfileResult<PerfumePartnerProfile> {
        val businessId = verifiedActivation.businessId
        val partnerCode = verifiedActivation.partnerCode

        if (request.profileId != null && request.profileId.isBlank()) {
            return PartnerProfileResult.Rejected(
                PartnerProfileFailure.InvalidInput("id", "profileId must not be blank when provided.")
            )
        }
        if (request.joinedAtUtcMillis != null && request.joinedAtUtcMillis < 0L) {
            return PartnerProfileResult.Rejected(
                PartnerProfileFailure.InvalidTimestampInvariant("joined_at must be non-negative.")
            )
        }
        if (verifiedActivation.profileId != null &&
            request.profileId != null &&
            verifiedActivation.profileId != request.profileId
        ) {
            return PartnerProfileResult.Rejected(
                PartnerProfileFailure.UnauthorizedActivation(
                    "Signed proof profile_id '${verifiedActivation.profileId}' does not match request profileId '${request.profileId}'."
                )
            )
        }

        val targetProfileId = request.profileId ?: verifiedActivation.profileId

        return synchronized(writeLock) {
            executeWriteTransaction(businessId = businessId, partnerCode = partnerCode) {
                if (businessDao.getBusinessByIdSync(businessId) == null) {
                    return@executeWriteTransaction PartnerProfileResult.Rejected(
                        PartnerProfileFailure.BusinessNotFound(businessId)
                    )
                }

                val existingById = targetProfileId?.let { profileDao.getByIdInBusinessSync(businessId, it) }
                if (targetProfileId != null && existingById == null) {
                    if (profileDao.getByIdSync(targetProfileId) != null) {
                        return@executeWriteTransaction PartnerProfileResult.Rejected(
                            PartnerProfileFailure.ProfileNotFound(
                                businessId = businessId,
                                reason = "Partner profile '$targetProfileId' not found for business '$businessId'."
                            )
                        )
                    }
                }

                val existingByCode = profileDao.getByPartnerCodeSync(businessId, partnerCode)

                if (existingById != null && existingById.partnerCode != partnerCode) {
                    return@executeWriteTransaction PartnerProfileResult.Rejected(
                        PartnerProfileFailure.ImmutableIdentityViolation(
                            field = "partner_code",
                            reason = "partner_code is immutable: stored='${existingById.partnerCode}', incoming='$partnerCode'."
                        )
                    )
                }
                if (existingById == null && targetProfileId != null && existingByCode != null) {
                    return@executeWriteTransaction PartnerProfileResult.Rejected(
                        PartnerProfileFailure.ImmutableIdentityViolation(
                            field = "id",
                            reason = "partner_code '$partnerCode' is already bound to profile '${existingByCode.id}'."
                        )
                    )
                }

                val existing = existingById ?: existingByCode

                // Atomic anti-replay check on (business_id, sync_id) BEFORE applying any state transition.
                val consumedForSyncId = auditLogDao.listByCorrelationSync(
                    businessId = businessId,
                    action = ACTION_E11_PARTNER_ACTIVATION_SYNC,
                    entityType = ENTITY_TYPE_E11_PROFILE,
                    correlationId = verifiedActivation.syncId
                )
                if (consumedForSyncId.isNotEmpty()) {
                    return@executeWriteTransaction handleReplayedSyncId(
                        consumedForSyncId = consumedForSyncId,
                        verifiedActivation = verifiedActivation,
                        existing = existing,
                        partnerCode = partnerCode
                    )
                }

                if (existing != null) {
                    val currentStatus = PartnerProfileStatus.fromWireValueOrNull(existing.partnerStatus)
                        ?: return@executeWriteTransaction PartnerProfileResult.Rejected(
                            PartnerProfileFailure.InvalidStatus(
                                existing.partnerStatus,
                                "Corrupted stored partner_status '${existing.partnerStatus}'."
                            )
                        )
                    if (currentStatus == PartnerProfileStatus.TERMINATED) {
                        return@executeWriteTransaction PartnerProfileResult.Rejected(
                            PartnerProfileFailure.TerminatedProfileImmutable(existing.id)
                        )
                    }

                    val otherActive = profileDao.listActiveByBusinessSync(businessId)
                        .firstOrNull { it.id != existing.id }
                    if (otherActive != null) {
                        return@executeWriteTransaction PartnerProfileResult.Rejected(
                            PartnerProfileFailure.ActiveProfileAlreadyExists(businessId, otherActive.id)
                        )
                    }

                    val effectiveJoinedAt = existing.joinedAt ?: request.joinedAtUtcMillis
                    if (effectiveJoinedAt != null &&
                        (nowUtcMillis < effectiveJoinedAt || verifiedActivation.issuedAtUtcMillis < effectiveJoinedAt)
                    ) {
                        return@executeWriteTransaction PartnerProfileResult.Rejected(
                            PartnerProfileFailure.InvalidTimestampInvariant(
                                "Activation or proof timestamp precedes joined_at ($effectiveJoinedAt)."
                            )
                        )
                    }

                    if (existing.createdAt < 0L || existing.updatedAt < existing.createdAt) {
                        return@executeWriteTransaction PartnerProfileResult.Rejected(
                            PartnerProfileFailure.InvalidTimestampInvariant(
                                "Stored partner profile '${existing.id}' has invalid created_at/updated_at timestamps."
                            )
                        )
                    }
                    if ((existing.joinedAt != null && existing.joinedAt < 0L) ||
                        (existing.activatedAt != null && existing.activatedAt < 0L)
                    ) {
                        return@executeWriteTransaction PartnerProfileResult.Rejected(
                            PartnerProfileFailure.InvalidTimestampInvariant(
                                "Stored partner profile '${existing.id}' has negative history timestamps."
                            )
                        )
                    }
                    if (nowUtcMillis < existing.createdAt || nowUtcMillis < existing.updatedAt) {
                        return@executeWriteTransaction PartnerProfileResult.Rejected(
                            PartnerProfileFailure.InvalidTimestampInvariant(
                                "Current timestamp ($nowUtcMillis) precedes existing created_at/updated_at."
                            )
                        )
                    }

                    if (verifiedActivation.issuedAtUtcMillis < existing.updatedAt) {
                        return@executeWriteTransaction PartnerProfileResult.Rejected(
                            PartnerProfileFailure.StaleActivationProof(
                                syncId = verifiedActivation.syncId,
                                issuedAtUtcMillis = verifiedActivation.issuedAtUtcMillis,
                                reason = "Activation proof issued_at (${verifiedActivation.issuedAtUtcMillis}) precedes profile updated_at (${existing.updatedAt})."
                            )
                        )
                    }
                    if (currentStatus == PartnerProfileStatus.SUSPENDED &&
                        verifiedActivation.issuedAtUtcMillis <= existing.updatedAt
                    ) {
                        return@executeWriteTransaction PartnerProfileResult.Rejected(
                            PartnerProfileFailure.StaleActivationProof(
                                syncId = verifiedActivation.syncId,
                                issuedAtUtcMillis = verifiedActivation.issuedAtUtcMillis,
                                reason = "Reactivation from SUSPENDED requires issued_at (${verifiedActivation.issuedAtUtcMillis}) strictly greater than suspension updated_at (${existing.updatedAt})."
                            )
                        )
                    }

                    val priorLogs = auditLogDao.listByEntitySync(
                        businessId = businessId,
                        action = ACTION_E11_PARTNER_ACTIVATION_SYNC,
                        entityType = ENTITY_TYPE_E11_PROFILE,
                        entityId = existing.id
                    )
                    val maxPriorIssuedAt = when (val parsed = extractMaxIssuedAt(priorLogs)) {
                        is PartnerProfileResult.Verified -> parsed.value
                        is PartnerProfileResult.Rejected -> return@executeWriteTransaction parsed
                    }
                    if (maxPriorIssuedAt != null && verifiedActivation.issuedAtUtcMillis <= maxPriorIssuedAt) {
                        return@executeWriteTransaction PartnerProfileResult.Rejected(
                            PartnerProfileFailure.StaleActivationProof(
                                syncId = verifiedActivation.syncId,
                                issuedAtUtcMillis = verifiedActivation.issuedAtUtcMillis,
                                reason = "Activation proof issued_at (${verifiedActivation.issuedAtUtcMillis}) is not strictly newer than prior consumed issued_at ($maxPriorIssuedAt)."
                            )
                        )
                    }

                    val effectiveActivatedAt = existing.activatedAt ?: nowUtcMillis
                    if (effectiveJoinedAt != null && effectiveActivatedAt < effectiveJoinedAt) {
                        return@executeWriteTransaction PartnerProfileResult.Rejected(
                            PartnerProfileFailure.InvalidTimestampInvariant(
                                "activated_at ($effectiveActivatedAt) cannot precede joined_at ($effectiveJoinedAt)."
                            )
                        )
                    }

                    if (currentStatus == PartnerProfileStatus.ACTIVE) {
                        recordActivationLedgerEntry(
                            businessId = businessId,
                            profileId = existing.id,
                            beforeStatus = currentStatus.name,
                            resultingStatus = PartnerProfileStatus.ACTIVE.name,
                            verifiedActivation = verifiedActivation,
                            createdAtUtcMillis = nowUtcMillis,
                            idempotentNoOp = true
                        )
                        return@executeWriteTransaction PartnerProfileResult.Verified(existing.toDomainOrNull()!!)
                    }

                    val updated = existing.copy(
                        partnerStatus = PartnerProfileStatus.ACTIVE.name,
                        joinedAt = effectiveJoinedAt,
                        activatedAt = effectiveActivatedAt,
                        terminatedAt = null,
                        updatedAt = nowUtcMillis
                    )
                    val rows = profileDao.persistAuthenticatedActivationSync(
                        access = RepoWriteAccess,
                        verified = verifiedActivation,
                        targetEntity = updated,
                        isInsert = false
                    )
                    if (rows != 1) {
                        return@executeWriteTransaction PartnerProfileResult.Rejected(
                            PartnerProfileFailure.PersistenceRejected("Expected 1 updated row, got $rows.")
                        )
                    }
                    recordActivationLedgerEntry(
                        businessId = businessId,
                        profileId = updated.id,
                        beforeStatus = currentStatus.name,
                        resultingStatus = PartnerProfileStatus.ACTIVE.name,
                        verifiedActivation = verifiedActivation,
                        createdAtUtcMillis = nowUtcMillis,
                        idempotentNoOp = false
                    )
                    return@executeWriteTransaction PartnerProfileResult.Verified(updated.toDomainOrNull()!!)
                }

                // New profile created directly in ACTIVE via authenticated server sync
                val existingActive = profileDao.listActiveByBusinessSync(businessId).firstOrNull()
                if (existingActive != null) {
                    return@executeWriteTransaction PartnerProfileResult.Rejected(
                        PartnerProfileFailure.ActiveProfileAlreadyExists(businessId, existingActive.id)
                    )
                }

                val effectiveJoinedAt = request.joinedAtUtcMillis ?: nowUtcMillis
                if (nowUtcMillis < effectiveJoinedAt || verifiedActivation.issuedAtUtcMillis < effectiveJoinedAt) {
                    return@executeWriteTransaction PartnerProfileResult.Rejected(
                        PartnerProfileFailure.InvalidTimestampInvariant(
                            "Activation or proof timestamp precedes joined_at ($effectiveJoinedAt)."
                        )
                    )
                }

                val newId = targetProfileId ?: uuidGenerator()
                if (newId.isBlank()) {
                    return@executeWriteTransaction PartnerProfileResult.Rejected(
                        PartnerProfileFailure.InvalidInput("id", "Generated profile id must not be blank.")
                    )
                }
                val priorLogsForNewId = auditLogDao.listByEntitySync(
                    businessId = businessId,
                    action = ACTION_E11_PARTNER_ACTIVATION_SYNC,
                    entityType = ENTITY_TYPE_E11_PROFILE,
                    entityId = newId
                )
                if (priorLogsForNewId.isNotEmpty()) {
                    return@executeWriteTransaction PartnerProfileResult.Rejected(
                        PartnerProfileFailure.CorruptedReplayState(
                            "Orphan replay ledger entries exist for uncreated profile id '$newId'."
                        )
                    )
                }

                val newEntity = PerfumePartnerProfileEntity(
                    id = newId,
                    businessId = businessId,
                    partnerCode = partnerCode,
                    partnerStatus = PartnerProfileStatus.ACTIVE.name,
                    joinedAt = effectiveJoinedAt,
                    activatedAt = nowUtcMillis,
                    terminatedAt = null,
                    createdAt = nowUtcMillis,
                    updatedAt = nowUtcMillis
                )
                profileDao.persistAuthenticatedActivationSync(
                    access = RepoWriteAccess,
                    verified = verifiedActivation,
                    targetEntity = newEntity,
                    isInsert = true
                )
                recordActivationLedgerEntry(
                    businessId = businessId,
                    profileId = newEntity.id,
                    beforeStatus = null,
                    resultingStatus = PartnerProfileStatus.ACTIVE.name,
                    verifiedActivation = verifiedActivation,
                    createdAtUtcMillis = nowUtcMillis,
                    idempotentNoOp = false
                )
                PartnerProfileResult.Verified(newEntity.toDomainOrNull()!!)
            }
        }
    }

    private fun handleReplayedSyncId(
        consumedForSyncId: List<AuditLogEntity>,
        verifiedActivation: VerifiedPartnerActivation,
        existing: PerfumePartnerProfileEntity?,
        partnerCode: String
    ): PartnerProfileResult<PerfumePartnerProfile> {
        if (consumedForSyncId.size > 1) {
            return PartnerProfileResult.Rejected(
                PartnerProfileFailure.CorruptedReplayState(
                    "Multiple consumed activation entries exist for sync_id '${verifiedActivation.syncId}'."
                )
            )
        }
        val log = consumedForSyncId.single()
        val ledger = parseActivationLedgerJson(log.afterData)
            ?: return PartnerProfileResult.Rejected(
                PartnerProfileFailure.CorruptedReplayState(
                    "Corrupted activation replay ledger for sync_id '${verifiedActivation.syncId}'."
                )
            )

        if (existing == null ||
            log.entityId != existing.id ||
            ledger.syncId != verifiedActivation.syncId ||
            ledger.partnerCode != partnerCode ||
            ledger.issuedAt != verifiedActivation.issuedAtUtcMillis ||
            ledger.claimsSha256 != verifiedActivation.claimsSha256Hex
        ) {
            return PartnerProfileResult.Rejected(
                PartnerProfileFailure.ReplayDetected(
                    syncId = verifiedActivation.syncId,
                    reason = "sync_id '${verifiedActivation.syncId}' was already consumed with a different profile or payload."
                )
            )
        }

        val currentStatus = PartnerProfileStatus.fromWireValueOrNull(existing.partnerStatus)
            ?: return PartnerProfileResult.Rejected(
                PartnerProfileFailure.InvalidStatus(
                    existing.partnerStatus,
                    "Corrupted stored partner_status '${existing.partnerStatus}'."
                )
            )
        if (currentStatus == PartnerProfileStatus.TERMINATED) {
            return PartnerProfileResult.Rejected(
                PartnerProfileFailure.TerminatedProfileImmutable(existing.id)
            )
        }
        if (currentStatus != PartnerProfileStatus.ACTIVE) {
            return PartnerProfileResult.Rejected(
                PartnerProfileFailure.ReplayDetected(
                    syncId = verifiedActivation.syncId,
                    reason = "Replayed sync_id '${verifiedActivation.syncId}' cannot reactivate profile '${existing.id}' in status '${currentStatus.name}'."
                )
            )
        }

        val entityLogs = auditLogDao.listByEntitySync(
            businessId = verifiedActivation.businessId,
            action = ACTION_E11_PARTNER_ACTIVATION_SYNC,
            entityType = ENTITY_TYPE_E11_PROFILE,
            entityId = existing.id
        )
        for (otherLog in entityLogs) {
            val otherLedger = parseActivationLedgerJson(otherLog.afterData)
                ?: return PartnerProfileResult.Rejected(
                    PartnerProfileFailure.CorruptedReplayState(
                        "Corrupted entity activation history for profile '${existing.id}'."
                    )
                )
            if (otherLedger.syncId != verifiedActivation.syncId &&
                (otherLedger.issuedAt > ledger.issuedAt || otherLog.createdAt > log.createdAt)
            ) {
                return PartnerProfileResult.Rejected(
                    PartnerProfileFailure.ReplayDetected(
                        syncId = verifiedActivation.syncId,
                        reason = "Superseded sync_id '${verifiedActivation.syncId}' cannot be replayed."
                    )
                )
            }
        }

        // Exact matching proof while profile remains on the same ACTIVE state -> safe idempotent no-op.
        return PartnerProfileResult.Verified(existing.toDomainOrNull()!!)
    }

    private fun extractMaxIssuedAt(logs: List<AuditLogEntity>): PartnerProfileResult<Long?> {
        var maxIssuedAt: Long? = null
        for (log in logs) {
            val record = parseActivationLedgerJson(log.afterData)
                ?: return PartnerProfileResult.Rejected(
                    PartnerProfileFailure.CorruptedReplayState(
                        "Corrupted activation replay ledger entry '${log.id}'."
                    )
                )
            if (maxIssuedAt == null || record.issuedAt > maxIssuedAt) {
                maxIssuedAt = record.issuedAt
            }
        }
        return PartnerProfileResult.Verified(maxIssuedAt)
    }

    private fun recordActivationLedgerEntry(
        businessId: String,
        profileId: String,
        beforeStatus: String?,
        resultingStatus: String,
        verifiedActivation: VerifiedPartnerActivation,
        createdAtUtcMillis: Long,
        idempotentNoOp: Boolean
    ) {
        val logId = uuidGenerator()
        require(logId.isNotBlank()) { "Generated audit_log id must not be blank." }
        val afterJson = JSONObject().apply {
            put("schema_version", REPLAY_LEDGER_SCHEMA_V1)
            put("sync_id", verifiedActivation.syncId)
            put("partner_code", verifiedActivation.partnerCode)
            put("issued_at", verifiedActivation.issuedAtUtcMillis)
            put("signing_key_id", verifiedActivation.signingKeyId)
            put("claims_sha256", verifiedActivation.claimsSha256Hex)
            put("resulting_status", resultingStatus)
            put("idempotent_no_op", idempotentNoOp)
        }.toString()
        val beforeJson = beforeStatus?.let { status ->
            JSONObject().put("partner_status", status).toString()
        }
        auditLogDao.insertSync(
            AuditLogEntity(
                id = logId,
                businessId = businessId,
                actorUserId = null,
                actorType = "SYSTEM",
                action = ACTION_E11_PARTNER_ACTIVATION_SYNC,
                entityType = ENTITY_TYPE_E11_PROFILE,
                entityId = profileId,
                beforeData = beforeJson,
                afterData = afterJson,
                reason = "E11 authenticated server activation sync",
                deviceId = null,
                correlationId = verifiedActivation.syncId,
                createdAt = createdAtUtcMillis
            )
        )
    }

    @OptIn(RepositoryOnlyPartnerDaoWrite::class)
    override fun suspendProfile(
        businessId: String,
        profileId: String
    ): PartnerProfileResult<PerfumePartnerProfile> {
        if (businessId.isBlank()) {
            return PartnerProfileResult.Rejected(
                PartnerProfileFailure.InvalidInput("business_id", "business_id must not be blank.")
            )
        }
        if (profileId.isBlank()) {
            return PartnerProfileResult.Rejected(
                PartnerProfileFailure.InvalidInput("id", "profile_id must not be blank.")
            )
        }
        val nowUtcMillis = clock.nowUtcMillis()
        if (nowUtcMillis < 0L) {
            return PartnerProfileResult.Rejected(
                PartnerProfileFailure.InvalidTimestampInvariant("Current UTC time must be non-negative.")
            )
        }

        return synchronized(writeLock) {
            executeWriteTransaction(businessId = businessId) {
                val existing = profileDao.getByIdInBusinessSync(businessId, profileId)
                    ?: return@executeWriteTransaction PartnerProfileResult.Rejected(
                        PartnerProfileFailure.ProfileNotFound(
                            businessId = businessId,
                            reason = "Partner profile '$profileId' not found for business '$businessId'."
                        )
                    )

                val currentStatus = PartnerProfileStatus.fromWireValueOrNull(existing.partnerStatus)
                    ?: return@executeWriteTransaction PartnerProfileResult.Rejected(
                        PartnerProfileFailure.InvalidStatus(
                            existing.partnerStatus,
                            "Corrupted stored partner_status '${existing.partnerStatus}'."
                        )
                    )

                if (currentStatus == PartnerProfileStatus.TERMINATED) {
                    return@executeWriteTransaction PartnerProfileResult.Rejected(
                        PartnerProfileFailure.TerminatedProfileImmutable(existing.id)
                    )
                }
                if (!currentStatus.canTransitionTo(PartnerProfileStatus.SUSPENDED)) {
                    return@executeWriteTransaction PartnerProfileResult.Rejected(
                        PartnerProfileFailure.ForbiddenStatusTransition(currentStatus, PartnerProfileStatus.SUSPENDED)
                    )
                }
                if (existing.createdAt < 0L || existing.updatedAt < existing.createdAt) {
                    return@executeWriteTransaction PartnerProfileResult.Rejected(
                        PartnerProfileFailure.InvalidTimestampInvariant(
                            "Stored partner profile '${existing.id}' has invalid created_at/updated_at timestamps."
                        )
                    )
                }
                if (existing.joinedAt != null && existing.joinedAt < 0L) {
                    return@executeWriteTransaction PartnerProfileResult.Rejected(
                        PartnerProfileFailure.InvalidTimestampInvariant(
                            "Stored partner profile '${existing.id}' has negative joined_at."
                        )
                    )
                }
                if (existing.activatedAt == null || existing.activatedAt < 0L || existing.terminatedAt != null) {
                    return@executeWriteTransaction PartnerProfileResult.Rejected(
                        PartnerProfileFailure.InvalidTimestampInvariant(
                            "Existing ACTIVE profile must carry non-negative activated_at and null terminated_at before suspension."
                        )
                    )
                }
                if (nowUtcMillis < existing.createdAt ||
                    (existing.joinedAt != null && nowUtcMillis < existing.joinedAt) ||
                    nowUtcMillis < existing.activatedAt ||
                    nowUtcMillis < existing.updatedAt
                ) {
                    return@executeWriteTransaction PartnerProfileResult.Rejected(
                        PartnerProfileFailure.InvalidTimestampInvariant(
                            "Suspension timestamp ($nowUtcMillis) precedes stored profile history."
                        )
                    )
                }

                val persisted = profileDao.persistNonActiveTransitionSync(
                    access = RepoWriteAccess,
                    businessId = businessId,
                    profileId = existing.id,
                    targetStatus = PartnerProfileStatus.SUSPENDED,
                    transitionTimestampUtcMillis = nowUtcMillis
                )
                PartnerProfileResult.Verified(persisted.toDomainOrNull()!!)
            }
        }
    }

    @OptIn(RepositoryOnlyPartnerDaoWrite::class)
    override fun terminateProfile(
        businessId: String,
        profileId: String
    ): PartnerProfileResult<PerfumePartnerProfile> {
        if (businessId.isBlank()) {
            return PartnerProfileResult.Rejected(
                PartnerProfileFailure.InvalidInput("business_id", "business_id must not be blank.")
            )
        }
        if (profileId.isBlank()) {
            return PartnerProfileResult.Rejected(
                PartnerProfileFailure.InvalidInput("id", "profile_id must not be blank.")
            )
        }
        val nowUtcMillis = clock.nowUtcMillis()
        if (nowUtcMillis < 0L) {
            return PartnerProfileResult.Rejected(
                PartnerProfileFailure.InvalidTimestampInvariant("Current UTC time must be non-negative.")
            )
        }

        return synchronized(writeLock) {
            executeWriteTransaction(businessId = businessId) {
                val existing = profileDao.getByIdInBusinessSync(businessId, profileId)
                    ?: return@executeWriteTransaction PartnerProfileResult.Rejected(
                        PartnerProfileFailure.ProfileNotFound(
                            businessId = businessId,
                            reason = "Partner profile '$profileId' not found for business '$businessId'."
                        )
                    )

                val currentStatus = PartnerProfileStatus.fromWireValueOrNull(existing.partnerStatus)
                    ?: return@executeWriteTransaction PartnerProfileResult.Rejected(
                        PartnerProfileFailure.InvalidStatus(
                            existing.partnerStatus,
                            "Corrupted stored partner_status '${existing.partnerStatus}'."
                        )
                    )

                if (currentStatus == PartnerProfileStatus.TERMINATED) {
                    return@executeWriteTransaction PartnerProfileResult.Rejected(
                        PartnerProfileFailure.TerminatedProfileImmutable(existing.id)
                    )
                }
                if (!currentStatus.canTransitionTo(PartnerProfileStatus.TERMINATED)) {
                    return@executeWriteTransaction PartnerProfileResult.Rejected(
                        PartnerProfileFailure.ForbiddenStatusTransition(currentStatus, PartnerProfileStatus.TERMINATED)
                    )
                }
                if (existing.createdAt < 0L || existing.updatedAt < existing.createdAt) {
                    return@executeWriteTransaction PartnerProfileResult.Rejected(
                        PartnerProfileFailure.InvalidTimestampInvariant(
                            "Stored partner profile '${existing.id}' has invalid created_at/updated_at timestamps."
                        )
                    )
                }
                if (existing.joinedAt != null && existing.joinedAt < 0L) {
                    return@executeWriteTransaction PartnerProfileResult.Rejected(
                        PartnerProfileFailure.InvalidTimestampInvariant(
                            "Stored partner profile '${existing.id}' has negative joined_at."
                        )
                    )
                }
                if (existing.activatedAt != null && existing.activatedAt < 0L) {
                    return@executeWriteTransaction PartnerProfileResult.Rejected(
                        PartnerProfileFailure.InvalidTimestampInvariant(
                            "Stored partner profile '${existing.id}' has negative activated_at."
                        )
                    )
                }
                if (existing.terminatedAt != null) {
                    return@executeWriteTransaction PartnerProfileResult.Rejected(
                        PartnerProfileFailure.InvalidTimestampInvariant(
                            "Non-TERMINATED partner profile '${existing.id}' must have null terminated_at."
                        )
                    )
                }
                if (nowUtcMillis < existing.createdAt ||
                    nowUtcMillis < existing.updatedAt ||
                    (existing.joinedAt != null && nowUtcMillis < existing.joinedAt) ||
                    (existing.activatedAt != null && nowUtcMillis < existing.activatedAt)
                ) {
                    return@executeWriteTransaction PartnerProfileResult.Rejected(
                        PartnerProfileFailure.InvalidTimestampInvariant(
                            "Termination timestamp ($nowUtcMillis) precedes stored profile timestamps."
                        )
                    )
                }

                // Preserve joinedAt and prior activatedAt inside DAO transaction (never fabricate if null).
                val persisted = profileDao.persistNonActiveTransitionSync(
                    access = RepoWriteAccess,
                    businessId = businessId,
                    profileId = existing.id,
                    targetStatus = PartnerProfileStatus.TERMINATED,
                    transitionTimestampUtcMillis = nowUtcMillis
                )
                PartnerProfileResult.Verified(persisted.toDomainOrNull()!!)
            }
        }
    }

    @OptIn(RepositoryOnlyPartnerDaoWrite::class)
    override fun rejoinAsNewProfile(
        request: RejoinPartnerProfileRequest
    ): PartnerProfileResult<PerfumePartnerProfile> {
        val businessId = request.businessId
        val newPartnerCode = request.newPartnerCode.trim()
        if (businessId.isBlank()) {
            return PartnerProfileResult.Rejected(
                PartnerProfileFailure.InvalidInput("business_id", "business_id must not be blank.")
            )
        }
        if (request.previousTerminatedProfileId.isBlank()) {
            return PartnerProfileResult.Rejected(
                PartnerProfileFailure.InvalidInput(
                    "previous_terminated_profile_id",
                    "previousTerminatedProfileId must not be blank."
                )
            )
        }
        if (newPartnerCode.isBlank()) {
            return PartnerProfileResult.Rejected(
                PartnerProfileFailure.InvalidInput("partner_code", "newPartnerCode must not be blank.")
            )
        }
        if (request.rowIdForInsert != null && request.rowIdForInsert.isBlank()) {
            return PartnerProfileResult.Rejected(
                PartnerProfileFailure.InvalidInput("id", "Profile id must not be blank when provided.")
            )
        }
        val nowUtcMillis = clock.nowUtcMillis()
        if (nowUtcMillis < 0L) {
            return PartnerProfileResult.Rejected(
                PartnerProfileFailure.InvalidTimestampInvariant("Current UTC time must be non-negative.")
            )
        }
        val joinedAt = request.joinedAtUtcMillis ?: nowUtcMillis
        if (joinedAt < 0L) {
            return PartnerProfileResult.Rejected(
                PartnerProfileFailure.InvalidTimestampInvariant("joined_at must be non-negative.")
            )
        }

        val newProfileId = request.rowIdForInsert ?: uuidGenerator()
        if (newProfileId.isBlank() || newProfileId == request.previousTerminatedProfileId) {
            return PartnerProfileResult.Rejected(
                PartnerProfileFailure.TerminatedProfileImmutable(
                    profileId = request.previousTerminatedProfileId,
                    reason = "Rejoin must create a new profile id distinct from TERMINATED profile '${request.previousTerminatedProfileId}'."
                )
            )
        }

        return synchronized(writeLock) {
            executeWriteTransaction(businessId = businessId, partnerCode = newPartnerCode) {
                if (businessDao.getBusinessByIdSync(businessId) == null) {
                    return@executeWriteTransaction PartnerProfileResult.Rejected(
                        PartnerProfileFailure.BusinessNotFound(businessId)
                    )
                }
                val previous = profileDao.getByIdInBusinessSync(businessId, request.previousTerminatedProfileId)
                    ?: return@executeWriteTransaction PartnerProfileResult.Rejected(
                        PartnerProfileFailure.ProfileNotFound(
                            businessId = businessId,
                            reason = "Previous profile '${request.previousTerminatedProfileId}' not found for business '$businessId'."
                        )
                    )
                if (previous.partnerStatus != PartnerProfileStatus.TERMINATED.name) {
                    return@executeWriteTransaction PartnerProfileResult.Rejected(
                        PartnerProfileFailure.ForbiddenStatusTransition(
                            fromStatus = PartnerProfileStatus.fromWireValueOrNull(previous.partnerStatus)
                                ?: PartnerProfileStatus.PENDING,
                            toStatus = PartnerProfileStatus.PENDING,
                            reason = "Rejoin requires previous profile '${previous.id}' to be TERMINATED (actual=${previous.partnerStatus})."
                        )
                    )
                }
                if (profileDao.getByPartnerCodeSync(businessId, newPartnerCode) != null) {
                    return@executeWriteTransaction PartnerProfileResult.Rejected(
                        PartnerProfileFailure.DuplicatePartnerCode(businessId, newPartnerCode)
                    )
                }
                if (profileDao.getByIdSync(newProfileId) != null) {
                    return@executeWriteTransaction PartnerProfileResult.Rejected(
                        PartnerProfileFailure.PersistenceRejected("Profile id '$newProfileId' already exists.")
                    )
                }

                // Rejoin creates a fresh PENDING profile; activation to ACTIVE still requires authenticated server sync.
                val newEntity = PerfumePartnerProfileEntity(
                    id = newProfileId,
                    businessId = businessId,
                    partnerCode = newPartnerCode,
                    partnerStatus = PartnerProfileStatus.PENDING.name,
                    joinedAt = joinedAt,
                    activatedAt = null,
                    terminatedAt = null,
                    createdAt = nowUtcMillis,
                    updatedAt = nowUtcMillis
                )
                profileDao.persistNewPendingProfileSync(RepoWriteAccess, newEntity)
                PartnerProfileResult.Verified(newEntity.toDomainOrNull()!!)
            }
        }
    }

    override fun getActiveProfile(businessId: String): PartnerProfileResult<PerfumePartnerProfile?> =
        getActiveProfileInternal(businessId = businessId, operationAccess = null)

    override fun getActiveProfile(
        businessId: String,
        operationAccess: DatabaseOperationAccess
    ): PartnerProfileResult<PerfumePartnerProfile?> =
        getActiveProfileInternal(businessId = businessId, operationAccess = operationAccess)

    private fun getActiveProfileInternal(
        businessId: String,
        operationAccess: DatabaseOperationAccess?
    ): PartnerProfileResult<PerfumePartnerProfile?> {
        if (businessId.isBlank()) {
            return PartnerProfileResult.Rejected(
                PartnerProfileFailure.InvalidInput("business_id", "business_id must not be blank.")
            )
        }
        return withDbLease(operationAccess) {
            try {
                val activeList = profileDao.listActiveByBusinessSync(businessId)
                if (activeList.size > 1) {
                    return@withDbLease PartnerProfileResult.Rejected(
                        PartnerProfileFailure.ActiveProfileAlreadyExists(
                            businessId = businessId,
                            existingActiveProfileId = activeList.first().id,
                            reason = "Invariant violation: ${activeList.size} ACTIVE partner profiles found for business '$businessId'."
                        )
                    )
                }
                val single = activeList.firstOrNull()
                    ?: return@withDbLease PartnerProfileResult.Verified(null)
                val domain = single.toDomainOrNull()
                    ?: return@withDbLease PartnerProfileResult.Rejected(
                        PartnerProfileFailure.InvalidStatus(
                            single.partnerStatus,
                            "Corrupted stored partner_status '${single.partnerStatus}'."
                        )
                    )
                PartnerProfileResult.Verified(domain)
            } catch (e: SQLiteException) {
                PartnerProfileResult.Rejected(
                    PartnerProfileFailure.PersistenceRejected("SQLite read failed: ${e.message ?: "error"}")
                )
            }
        }
    }

    override fun getProfileById(
        businessId: String,
        profileId: String
    ): PartnerProfileResult<PerfumePartnerProfile?> {
        if (businessId.isBlank()) {
            return PartnerProfileResult.Rejected(
                PartnerProfileFailure.InvalidInput("business_id", "business_id must not be blank.")
            )
        }
        if (profileId.isBlank()) {
            return PartnerProfileResult.Rejected(
                PartnerProfileFailure.InvalidInput("id", "profile_id must not be blank.")
            )
        }
        return withDbLease {
            try {
                val row = profileDao.getByIdInBusinessSync(businessId, profileId)
                    ?: return@withDbLease PartnerProfileResult.Verified(null)
                val domain = row.toDomainOrNull()
                    ?: return@withDbLease PartnerProfileResult.Rejected(
                        PartnerProfileFailure.InvalidStatus(
                            row.partnerStatus,
                            "Corrupted stored partner_status '${row.partnerStatus}'."
                        )
                    )
                PartnerProfileResult.Verified(domain)
            } catch (e: SQLiteException) {
                PartnerProfileResult.Rejected(
                    PartnerProfileFailure.PersistenceRejected("SQLite read failed: ${e.message ?: "error"}")
                )
            }
        }
    }

    override fun getProfileByPartnerCode(
        businessId: String,
        partnerCode: String
    ): PartnerProfileResult<PerfumePartnerProfile?> {
        if (businessId.isBlank()) {
            return PartnerProfileResult.Rejected(
                PartnerProfileFailure.InvalidInput("business_id", "business_id must not be blank.")
            )
        }
        val normalizedCode = partnerCode.trim()
        if (normalizedCode.isBlank()) {
            return PartnerProfileResult.Rejected(
                PartnerProfileFailure.InvalidInput("partner_code", "partner_code must not be blank.")
            )
        }
        return withDbLease {
            try {
                val row = profileDao.getByPartnerCodeSync(businessId, normalizedCode)
                    ?: return@withDbLease PartnerProfileResult.Verified(null)
                val domain = row.toDomainOrNull()
                    ?: return@withDbLease PartnerProfileResult.Rejected(
                        PartnerProfileFailure.InvalidStatus(
                            row.partnerStatus,
                            "Corrupted stored partner_status '${row.partnerStatus}'."
                        )
                    )
                PartnerProfileResult.Verified(domain)
            } catch (e: SQLiteException) {
                PartnerProfileResult.Rejected(
                    PartnerProfileFailure.PersistenceRejected("SQLite read failed: ${e.message ?: "error"}")
                )
            }
        }
    }

    override fun listProfiles(businessId: String): PartnerProfileResult<List<PerfumePartnerProfile>> {
        if (businessId.isBlank()) {
            return PartnerProfileResult.Rejected(
                PartnerProfileFailure.InvalidInput("business_id", "business_id must not be blank.")
            )
        }
        return withDbLease {
            try {
                val rows = profileDao.listByBusinessSync(businessId)
                val mapped = mutableListOf<PerfumePartnerProfile>()
                for (row in rows) {
                    val domain = row.toDomainOrNull()
                        ?: return@withDbLease PartnerProfileResult.Rejected(
                            PartnerProfileFailure.InvalidStatus(
                                row.partnerStatus,
                                "Corrupted stored partner_status '${row.partnerStatus}'."
                            )
                        )
                    mapped.add(domain)
                }
                PartnerProfileResult.Verified(mapped)
            } catch (e: SQLiteException) {
                PartnerProfileResult.Rejected(
                    PartnerProfileFailure.PersistenceRejected("SQLite read failed: ${e.message ?: "error"}")
                )
            }
        }
    }

    private fun <T> executeWriteTransaction(
        businessId: String,
        partnerCode: String? = null,
        block: () -> PartnerProfileResult<T>
    ): PartnerProfileResult<T> {
        return withDbLease {
            try {
                database.runInTransaction<PartnerProfileResult<T>> {
                    block()
                }
            } catch (e: SQLiteConstraintException) {
                val msg = e.message.orEmpty()
                val failure = when {
                    msg.contains("ux_e11_partner_profiles_active_business") ->
                        PartnerProfileFailure.ActiveProfileAlreadyExists(
                            businessId = businessId,
                            existingActiveProfileId = null,
                            reason = "SQLite unique active partner constraint rejected concurrent ACTIVE profile."
                        )
                    msg.contains("ux_e11_partner_profiles_business_partner_code") ->
                        PartnerProfileFailure.DuplicatePartnerCode(
                            businessId = businessId,
                            partnerCode = partnerCode.orEmpty(),
                            reason = "SQLite unique partner_code constraint rejected duplicate partner_code."
                        )
                    else ->
                        PartnerProfileFailure.PersistenceRejected(
                            "SQLite constraint rejected E11 write: ${e.message ?: "constraint violation"}"
                        )
                }
                PartnerProfileResult.Rejected(failure)
            } catch (e: SQLiteException) {
                PartnerProfileResult.Rejected(
                    PartnerProfileFailure.PersistenceRejected(
                        "SQLite rejected E11 write: ${e.message ?: "database error"}"
                    )
                )
            }
        }
    }

    private data class ActivationReplayLedgerRecord(
        val schemaVersion: Int,
        val syncId: String,
        val partnerCode: String,
        val issuedAt: Long,
        val signingKeyId: String,
        val claimsSha256: String,
        val resultingStatus: String,
        val idempotentNoOp: Boolean
    )

    private fun parseActivationLedgerJson(rawJson: String?): ActivationReplayLedgerRecord? {
        if (rawJson.isNullOrBlank()) return null
        return try {
            var schemaVersion: Int? = null
            var syncId: String? = null
            var partnerCode: String? = null
            var issuedAt: Long? = null
            var signingKeyId: String? = null
            var claimsSha256: String? = null
            var resultingStatus: String? = null
            var idempotentNoOp: Boolean? = null

            JsonReader(StringReader(rawJson)).use { reader ->
                reader.isLenient = false
                if (reader.peek() != JsonToken.BEGIN_OBJECT) return null
                reader.beginObject()
                val seen = HashSet<String>()
                while (reader.hasNext()) {
                    val key = reader.nextName()
                    if (!seen.add(key)) return null
                    when (key) {
                        "schema_version" -> {
                            val v = readExactLong(reader) ?: return null
                            if (v != REPLAY_LEDGER_SCHEMA_V1.toLong()) return null
                            schemaVersion = v.toInt()
                        }
                        "sync_id" -> syncId = readNonBlankString(reader) ?: return null
                        "partner_code" -> partnerCode = readNonBlankString(reader) ?: return null
                        "issued_at" -> {
                            val v = readExactLong(reader) ?: return null
                            if (v < 0L || v > H2LicenseContract.MAX_SAFE_JCS_INTEGER) return null
                            issuedAt = v
                        }
                        "signing_key_id" -> signingKeyId = readNonBlankString(reader) ?: return null
                        "claims_sha256" -> claimsSha256 = readNonBlankString(reader) ?: return null
                        "resulting_status" -> resultingStatus = readNonBlankString(reader) ?: return null
                        "idempotent_no_op" -> {
                            if (reader.peek() != JsonToken.BOOLEAN) return null
                            idempotentNoOp = reader.nextBoolean()
                        }
                        else -> return null
                    }
                }
                reader.endObject()
                if (reader.peek() != JsonToken.END_DOCUMENT) return null
            }

            if (schemaVersion == null ||
                syncId == null ||
                partnerCode == null ||
                issuedAt == null ||
                signingKeyId == null ||
                claimsSha256 == null ||
                resultingStatus == null ||
                idempotentNoOp == null
            ) {
                return null
            }

            ActivationReplayLedgerRecord(
                schemaVersion = schemaVersion!!,
                syncId = syncId!!,
                partnerCode = partnerCode!!,
                issuedAt = issuedAt!!,
                signingKeyId = signingKeyId!!,
                claimsSha256 = claimsSha256!!,
                resultingStatus = resultingStatus!!,
                idempotentNoOp = idempotentNoOp!!
            )
        } catch (_: IOException) {
            null
        } catch (_: IllegalStateException) {
            null
        }
    }

    private fun readNonBlankString(reader: JsonReader): String? {
        if (reader.peek() != JsonToken.STRING) return null
        val s = reader.nextString()
        return if (s.isBlank()) null else s
    }

    private fun readExactLong(reader: JsonReader): Long? {
        if (reader.peek() != JsonToken.NUMBER) return null
        val raw = reader.nextString()
        if (!EXACT_INT_REGEX.matches(raw)) return null
        return raw.toLongOrNull()
    }

    companion object {
        internal const val ACTION_E11_PARTNER_ACTIVATION_SYNC = "E11_PARTNER_ACTIVATION_SYNC"
        internal const val ENTITY_TYPE_E11_PROFILE = "PERFUME_PARTNER_PROFILE"
        private const val REPLAY_LEDGER_SCHEMA_V1 = 1
        private val EXACT_INT_REGEX = Regex("^(?:0|[1-9]\\d*)$")

        @OptIn(RepositoryOnlyPartnerDaoWrite::class)
        internal fun isAuthorizedWriteAccess(access: E11PartnerProfileDaoWriteAccess): Boolean =
            access === RepoWriteAccess
    }
}
