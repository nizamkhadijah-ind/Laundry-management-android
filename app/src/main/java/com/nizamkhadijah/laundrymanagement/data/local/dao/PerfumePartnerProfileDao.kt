package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.nizamkhadijah.laundrymanagement.data.local.entity.PerfumePartnerProfileEntity
import com.nizamkhadijah.laundrymanagement.data.repository.E11PartnerProfileDaoWriteAccess
import com.nizamkhadijah.laundrymanagement.data.repository.RoomPerfumePartnerProfileRepository
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerProfileStatus
import com.nizamkhadijah.laundrymanagement.domain.partner.VerifiedPartnerActivation

/**
 * Write-protected Room DAO for E11 `perfume_partner_profiles`.
 *
 * Raw `@Insert` ([insertRawSync]), `@Update` ([updateRawSync]), and internal `@Transaction`
 * execution primitives are `protected` so external callers cannot invoke them or generate
 * Room-accessible bypasses. All production write entrypoints require BOTH:
 * 1. Explicit `@OptIn(RepositoryOnlyPartnerDaoWrite::class)` (compile error otherwise), and
 * 2. The package-sealed [E11PartnerProfileDaoWriteAccess] witness owned privately by
 *    [RoomPerfumePartnerProfileRepository] (verified at runtime by object identity `===`).
 */
@Dao
abstract class PerfumePartnerProfileDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun insertRawSync(entity: PerfumePartnerProfileEntity)

    @Update
    protected abstract fun updateRawSync(entity: PerfumePartnerProfileEntity): Int

    @Transaction
    protected open fun executeInsertPendingRawSync(entity: PerfumePartnerProfileEntity) {
        insertRawSync(entity)
    }

    @Transaction
    protected open fun executeAuthenticatedActivationRawSync(
        targetEntity: PerfumePartnerProfileEntity,
        isInsert: Boolean
    ): Int {
        if (isInsert) {
            require(getActiveByBusinessSync(targetEntity.businessId) == null) {
                "Business '${targetEntity.businessId}' already has an ACTIVE partner profile."
            }
            require(getByPartnerCodeSync(targetEntity.businessId, targetEntity.partnerCode) == null) {
                "partner_code '${targetEntity.partnerCode}' already exists in business '${targetEntity.businessId}'."
            }
            insertRawSync(targetEntity)
            return 1
        }

        val existing = getByIdInBusinessSync(targetEntity.businessId, targetEntity.id)
            ?: throw IllegalStateException(
                "Partner profile '${targetEntity.id}' not found in business '${targetEntity.businessId}'."
            )
        val currentStatus = PartnerProfileStatus.fromWireValueOrNull(existing.partnerStatus)
            ?: throw IllegalStateException("Corrupted stored partner_status '${existing.partnerStatus}'.")
        require(currentStatus != PartnerProfileStatus.TERMINATED) {
            "TERMINATED partner profile '${existing.id}' is immutable."
        }
        require(
            currentStatus == PartnerProfileStatus.PENDING ||
                currentStatus == PartnerProfileStatus.SUSPENDED
        ) {
            "Activation update requires PENDING or SUSPENDED source status, got $currentStatus."
        }
        require(targetEntity.partnerCode == existing.partnerCode) {
            "E11 partner_code is immutable."
        }
        require(targetEntity.createdAt == existing.createdAt) {
            "E11 created_at is immutable."
        }
        if (existing.joinedAt != null) {
            require(targetEntity.joinedAt == existing.joinedAt) {
                "E11 existing joined_at is immutable."
            }
        }
        if (existing.activatedAt != null) {
            require(targetEntity.activatedAt == existing.activatedAt) {
                "E11 existing activated_at history must be preserved on reactivation."
            }
        }
        require(targetEntity.updatedAt >= existing.updatedAt) {
            "Activation updated_at (${targetEntity.updatedAt}) cannot precede existing updated_at (${existing.updatedAt})."
        }
        val otherActive = listActiveByBusinessSync(targetEntity.businessId)
            .firstOrNull { it.id != existing.id }
        require(otherActive == null) {
            "Business '${targetEntity.businessId}' already has ACTIVE partner profile '${otherActive?.id}'."
        }
        return updateRawSync(targetEntity)
    }

    @Transaction
    protected open fun executeNonActiveTransitionRawSync(
        businessId: String,
        profileId: String,
        targetStatusWire: String,
        transitionTimestampUtcMillis: Long
    ): PerfumePartnerProfileEntity {
        val targetStatus = PartnerProfileStatus.fromWireValueOrNull(targetStatusWire)
        require(
            targetStatus == PartnerProfileStatus.SUSPENDED ||
                targetStatus == PartnerProfileStatus.TERMINATED
        ) {
            "Non-active transition target must be SUSPENDED or TERMINATED."
        }
        require(transitionTimestampUtcMillis >= 0L) {
            "Transition timestamp ($transitionTimestampUtcMillis) must be non-negative."
        }

        val existing = getByIdInBusinessSync(businessId, profileId)
            ?: throw IllegalStateException(
                "Partner profile '$profileId' not found in business '$businessId'."
            )
        val currentStatus = PartnerProfileStatus.fromWireValueOrNull(existing.partnerStatus)
            ?: throw IllegalStateException("Corrupted stored partner_status '${existing.partnerStatus}'.")
        require(currentStatus != PartnerProfileStatus.TERMINATED) {
            "TERMINATED partner profile '${existing.id}' is immutable."
        }
        require(currentStatus.canTransitionTo(targetStatus)) {
            "Forbidden E11 lifecycle transition: $currentStatus -> $targetStatus."
        }
        require(existing.createdAt >= 0L && existing.updatedAt >= existing.createdAt) {
            "Stored partner profile '${existing.id}' has corrupted created_at/updated_at invariants."
        }
        require(existing.joinedAt == null || existing.joinedAt >= 0L) {
            "Stored partner profile '${existing.id}' has negative joined_at."
        }
        require(existing.terminatedAt == null) {
            "Non-TERMINATED partner profile '${existing.id}' must have null terminated_at."
        }
        if (targetStatus == PartnerProfileStatus.SUSPENDED) {
            require(existing.activatedAt != null && existing.activatedAt >= 0L) {
                "SUSPENDED transition requires non-negative stored activated_at."
            }
        }
        if (existing.activatedAt != null) {
            require(existing.activatedAt >= 0L) {
                "Stored partner profile '${existing.id}' has negative activated_at."
            }
            require(existing.joinedAt == null || existing.activatedAt >= existing.joinedAt) {
                "Stored activated_at (${existing.activatedAt}) precedes joined_at (${existing.joinedAt})."
            }
            require(existing.updatedAt >= existing.activatedAt) {
                "Stored updated_at (${existing.updatedAt}) precedes activated_at (${existing.activatedAt})."
            }
        }
        require(transitionTimestampUtcMillis >= existing.createdAt) {
            "Transition timestamp ($transitionTimestampUtcMillis) cannot precede created_at (${existing.createdAt})."
        }
        require(transitionTimestampUtcMillis >= existing.updatedAt) {
            "Transition timestamp ($transitionTimestampUtcMillis) cannot precede updated_at (${existing.updatedAt})."
        }
        if (existing.joinedAt != null) {
            require(transitionTimestampUtcMillis >= existing.joinedAt) {
                "Transition timestamp ($transitionTimestampUtcMillis) cannot precede joined_at (${existing.joinedAt})."
            }
        }
        if (existing.activatedAt != null) {
            require(transitionTimestampUtcMillis >= existing.activatedAt) {
                "Transition timestamp ($transitionTimestampUtcMillis) cannot precede activated_at (${existing.activatedAt})."
            }
        }

        val targetEntity = existing.copy(
            partnerStatus = targetStatus.name,
            terminatedAt = if (targetStatus == PartnerProfileStatus.TERMINATED) {
                transitionTimestampUtcMillis
            } else {
                null
            },
            updatedAt = transitionTimestampUtcMillis
        )
        val rows = updateRawSync(targetEntity)
        check(rows == 1) {
            "Expected 1 updated row for non-active E11 transition on '${existing.id}', got $rows."
        }
        return targetEntity
    }

    @RepositoryOnlyPartnerDaoWrite
    @OptIn(RepositoryOnlyPartnerDaoWrite::class)
    internal fun persistNewPendingProfileSync(
        access: E11PartnerProfileDaoWriteAccess,
        entity: PerfumePartnerProfileEntity
    ) {
        check(RoomPerfumePartnerProfileRepository.isAuthorizedWriteAccess(access)) {
            "Unauthorized direct call to PerfumePartnerProfileDao.persistNewPendingProfileSync."
        }
        require(entity.id.isNotBlank()) { "New partner profile id must not be blank." }
        require(entity.businessId.isNotBlank()) { "New partner profile business_id must not be blank." }
        require(entity.partnerCode.isNotBlank()) { "New partner profile partner_code must not be blank." }
        require(entity.partnerStatus == PartnerProfileStatus.PENDING.name) {
            "New local partner profile must start in PENDING status."
        }
        require(entity.activatedAt == null && entity.terminatedAt == null) {
            "New PENDING partner profile must have null activated_at and terminated_at."
        }
        require(entity.createdAt >= 0L && entity.updatedAt >= entity.createdAt) {
            "New PENDING partner profile timestamps must be non-negative and monotonic."
        }
        require(entity.joinedAt == null || entity.joinedAt >= 0L) {
            "New PENDING partner profile joined_at must be non-negative when present."
        }
        executeInsertPendingRawSync(entity)
    }

    @RepositoryOnlyPartnerDaoWrite
    @OptIn(RepositoryOnlyPartnerDaoWrite::class)
    internal fun persistAuthenticatedActivationSync(
        access: E11PartnerProfileDaoWriteAccess,
        verified: VerifiedPartnerActivation,
        targetEntity: PerfumePartnerProfileEntity,
        isInsert: Boolean
    ): Int {
        check(RoomPerfumePartnerProfileRepository.isAuthorizedWriteAccess(access)) {
            "Unauthorized direct call to PerfumePartnerProfileDao.persistAuthenticatedActivationSync."
        }
        require(targetEntity.id.isNotBlank()) { "Target partner profile id must not be blank." }
        require(targetEntity.businessId == verified.businessId) {
            "Verified activation business_id mismatch."
        }
        require(targetEntity.partnerCode == verified.partnerCode) {
            "Verified activation partner_code mismatch."
        }
        require(verified.profileId == null || verified.profileId == targetEntity.id) {
            "Verified activation profile_id mismatch."
        }
        require(targetEntity.partnerStatus == PartnerProfileStatus.ACTIVE.name) {
            "Authenticated activation target must have partner_status = ACTIVE."
        }
        require(targetEntity.activatedAt != null && targetEntity.activatedAt >= 0L && targetEntity.terminatedAt == null) {
            "ACTIVE partner profile must carry non-negative activated_at and null terminated_at."
        }
        require(targetEntity.createdAt >= 0L && targetEntity.updatedAt >= targetEntity.createdAt) {
            "ACTIVE partner profile timestamps must be non-negative and monotonic."
        }
        require(targetEntity.updatedAt >= targetEntity.activatedAt) {
            "ACTIVE partner profile updated_at cannot precede activated_at."
        }
        require(
            targetEntity.joinedAt == null ||
                (targetEntity.joinedAt >= 0L &&
                    targetEntity.activatedAt >= targetEntity.joinedAt &&
                    targetEntity.updatedAt >= targetEntity.joinedAt)
        ) {
            "ACTIVE partner profile joined_at invariants violated."
        }
        return executeAuthenticatedActivationRawSync(
            targetEntity = targetEntity,
            isInsert = isInsert
        )
    }

    @RepositoryOnlyPartnerDaoWrite
    @OptIn(RepositoryOnlyPartnerDaoWrite::class)
    internal fun persistNonActiveTransitionSync(
        access: E11PartnerProfileDaoWriteAccess,
        businessId: String,
        profileId: String,
        targetStatus: PartnerProfileStatus,
        transitionTimestampUtcMillis: Long
    ): PerfumePartnerProfileEntity {
        check(RoomPerfumePartnerProfileRepository.isAuthorizedWriteAccess(access)) {
            "Unauthorized direct call to PerfumePartnerProfileDao.persistNonActiveTransitionSync."
        }
        require(businessId.isNotBlank()) { "business_id must not be blank." }
        require(profileId.isNotBlank()) { "profile_id must not be blank." }
        require(
            targetStatus == PartnerProfileStatus.SUSPENDED ||
                targetStatus == PartnerProfileStatus.TERMINATED
        ) {
            "Non-active transition target must be SUSPENDED or TERMINATED."
        }
        require(transitionTimestampUtcMillis >= 0L) {
            "Transition timestamp ($transitionTimestampUtcMillis) must be non-negative."
        }
        return executeNonActiveTransitionRawSync(
            businessId = businessId,
            profileId = profileId,
            targetStatusWire = targetStatus.name,
            transitionTimestampUtcMillis = transitionTimestampUtcMillis
        )
    }

    @Query("SELECT * FROM perfume_partner_profiles WHERE id = :id LIMIT 1")
    abstract fun getByIdSync(id: String): PerfumePartnerProfileEntity?

    @Query(
        """
        SELECT * FROM perfume_partner_profiles
        WHERE business_id = :businessId
          AND id = :id
        LIMIT 1
        """
    )
    abstract fun getByIdInBusinessSync(
        businessId: String,
        id: String
    ): PerfumePartnerProfileEntity?

    @Query(
        """
        SELECT * FROM perfume_partner_profiles
        WHERE business_id = :businessId
          AND partner_status = 'ACTIVE'
        LIMIT 1
        """
    )
    abstract fun getActiveByBusinessSync(businessId: String): PerfumePartnerProfileEntity?

    @Query(
        """
        SELECT * FROM perfume_partner_profiles
        WHERE business_id = :businessId
          AND partner_status = 'ACTIVE'
        ORDER BY created_at ASC, id ASC
        """
    )
    abstract fun listActiveByBusinessSync(businessId: String): List<PerfumePartnerProfileEntity>

    @Query(
        """
        SELECT * FROM perfume_partner_profiles
        WHERE business_id = :businessId
          AND partner_code = :partnerCode
        LIMIT 1
        """
    )
    abstract fun getByPartnerCodeSync(
        businessId: String,
        partnerCode: String
    ): PerfumePartnerProfileEntity?

    @Query(
        """
        SELECT * FROM perfume_partner_profiles
        WHERE business_id = :businessId
        ORDER BY created_at ASC, id ASC
        """
    )
    abstract fun listByBusinessSync(businessId: String): List<PerfumePartnerProfileEntity>

    @Query("SELECT COUNT(*) FROM perfume_partner_profiles")
    abstract suspend fun countAll(): Int

    @Query("SELECT COUNT(*) FROM perfume_partner_profiles WHERE business_id = :businessId")
    abstract fun countByBusinessSync(businessId: String): Int
}
