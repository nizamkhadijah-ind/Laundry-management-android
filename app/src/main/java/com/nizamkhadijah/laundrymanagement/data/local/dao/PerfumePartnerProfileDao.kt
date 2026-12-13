package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.nizamkhadijah.laundrymanagement.data.local.entity.PerfumePartnerProfileEntity
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerProfileStatus
import com.nizamkhadijah.laundrymanagement.domain.partner.VerifiedPartnerActivation

/**
 * Write-protected Room DAO for E11 `perfume_partner_profiles`.
 *
 * Raw `@Insert` ([insertRawSync]) and `@Update` ([updateRawSync]) are `protected abstract` and
 * no raw `insertSync`/`updateSync` compatibility bridges exist. Application writes must flow
 * through `RoomPerfumePartnerProfileRepository`:
 * - [persistNewPendingProfileSync] only accepts new `PENDING` rows with null `activated_at`/`terminated_at`.
 * - [persistAuthenticatedActivationSync] requires an unforgeable [VerifiedPartnerActivation] token.
 * - [persistNonActiveTransitionSync] atomically verifies existing state, transition legality,
 *   immutable identity (`business_id`, `partner_code`, `joined_at`), and timestamp monotonicity.
 */
@Dao
abstract class PerfumePartnerProfileDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun insertRawSync(entity: PerfumePartnerProfileEntity)

    @Update
    protected abstract fun updateRawSync(entity: PerfumePartnerProfileEntity): Int

    internal open fun persistNewPendingProfileSync(entity: PerfumePartnerProfileEntity) {
        require(entity.id.isNotBlank()) { "New partner profile id must not be blank." }
        require(entity.businessId.isNotBlank()) { "New partner profile business_id must not be blank." }
        require(entity.partnerCode.isNotBlank()) { "New partner profile partner_code must not be blank." }
        require(entity.partnerStatus == PartnerProfileStatus.PENDING.name) {
            "New local partner profile must start in PENDING status."
        }
        require(entity.activatedAt == null && entity.terminatedAt == null) {
            "New PENDING partner profile must have null activated_at and terminated_at."
        }
        require(entity.createdAt >= 0L && entity.updatedAt >= 0L) {
            "New PENDING partner profile timestamps must be non-negative."
        }
        require(entity.joinedAt == null || entity.joinedAt >= 0L) {
            "New PENDING partner profile joined_at must be non-negative when present."
        }
        insertRawSync(entity)
    }

    internal open fun persistAuthenticatedActivationSync(
        verified: VerifiedPartnerActivation,
        targetEntity: PerfumePartnerProfileEntity,
        isInsert: Boolean
    ): Int {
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
        require(targetEntity.activatedAt != null && targetEntity.terminatedAt == null) {
            "ACTIVE partner profile must carry non-null activated_at and null terminated_at."
        }
        return if (isInsert) {
            insertRawSync(targetEntity)
            1
        } else {
            updateRawSync(targetEntity)
        }
    }

    @Transaction
    internal open fun persistNonActiveTransitionSync(entity: PerfumePartnerProfileEntity): Int {
        val targetStatus = PartnerProfileStatus.fromWireValueOrNull(entity.partnerStatus)
        require(
            targetStatus == PartnerProfileStatus.SUSPENDED ||
                targetStatus == PartnerProfileStatus.TERMINATED
        ) {
            "Non-active transition target must be SUSPENDED or TERMINATED."
        }
        if (targetStatus == PartnerProfileStatus.SUSPENDED) {
            require(entity.activatedAt != null && entity.terminatedAt == null) {
                "SUSPENDED partner profile must preserve activated_at and keep terminated_at null."
            }
        } else {
            require(entity.terminatedAt != null) {
                "TERMINATED partner profile must carry non-null terminated_at."
            }
        }
        val existing = getByIdInBusinessSync(entity.businessId, entity.id)
            ?: throw IllegalStateException(
                "Partner profile '${entity.id}' not found in business '${entity.businessId}'."
            )
        val currentStatus = PartnerProfileStatus.fromWireValueOrNull(existing.partnerStatus)
            ?: throw IllegalStateException("Corrupted stored partner_status '${existing.partnerStatus}'.")
        require(currentStatus.canTransitionTo(targetStatus)) {
            "Forbidden E11 lifecycle transition: $currentStatus -> $targetStatus."
        }
        require(entity.partnerCode == existing.partnerCode) {
            "E11 partner_code is immutable."
        }
        require(entity.joinedAt == existing.joinedAt) {
            "E11 joined_at cannot be modified during non-active transition."
        }
        require(entity.createdAt == existing.createdAt) {
            "E11 created_at is immutable."
        }
        if (existing.activatedAt != null) {
            require(entity.activatedAt == existing.activatedAt) {
                "E11 existing activated_at history must be preserved."
            }
        } else {
            require(entity.activatedAt == null) {
                "Cannot fabricate activated_at during PENDING -> TERMINATED transition."
            }
        }
        require(entity.updatedAt >= existing.updatedAt) {
            "Non-active transition updated_at (${entity.updatedAt}) cannot precede existing updated_at (${existing.updatedAt})."
        }
        return updateRawSync(entity)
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
