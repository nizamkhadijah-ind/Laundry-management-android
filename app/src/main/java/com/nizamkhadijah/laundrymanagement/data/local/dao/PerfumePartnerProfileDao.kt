package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.nizamkhadijah.laundrymanagement.data.local.entity.PerfumePartnerProfileEntity
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerProfileStatus
import com.nizamkhadijah.laundrymanagement.domain.partner.VerifiedPartnerActivation

/**
 * Write-protected Room DAO for E11 `perfume_partner_profiles`.
 *
 * Raw `@Insert` ([insertRawSync]) and `@Update` ([updateRawSync]) are `protected abstract` so no
 * caller or repository can invoke unguarded writes. Application writes must flow through
 * `RoomPerfumePartnerProfileRepository`, which uses [persistNewPendingProfileSync],
 * [persistAuthenticatedActivationSync] (requiring an unforgeable [VerifiedPartnerActivation]),
 * or [persistNonActiveTransitionSync].
 */
@Dao
abstract class PerfumePartnerProfileDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun insertRawSync(entity: PerfumePartnerProfileEntity)

    @Update
    protected abstract fun updateRawSync(entity: PerfumePartnerProfileEntity): Int

    @Deprecated(
        message = "Locked M3-B1 contract test compatibility only; application code must use guarded repository/DAO write methods."
    )
    internal open fun insertSync(entity: PerfumePartnerProfileEntity) {
        insertRawSync(entity)
    }

    @Deprecated(
        message = "Locked M3-B1 contract test compatibility only; application code must use guarded repository/DAO write methods."
    )
    internal open fun updateSync(entity: PerfumePartnerProfileEntity): Int =
        updateRawSync(entity)

    internal open fun persistNewPendingProfileSync(entity: PerfumePartnerProfileEntity) {
        require(entity.partnerStatus == PartnerProfileStatus.PENDING.name) {
            "New local partner profile must start in PENDING status."
        }
        require(entity.activatedAt == null && entity.terminatedAt == null) {
            "New PENDING partner profile must have null activated_at and terminated_at."
        }
        insertRawSync(entity)
    }

    internal open fun persistAuthenticatedActivationSync(
        verified: VerifiedPartnerActivation,
        targetEntity: PerfumePartnerProfileEntity,
        isInsert: Boolean
    ): Int {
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

    internal open fun persistNonActiveTransitionSync(entity: PerfumePartnerProfileEntity): Int {
        require(
            entity.partnerStatus == PartnerProfileStatus.SUSPENDED.name ||
                entity.partnerStatus == PartnerProfileStatus.TERMINATED.name
        ) {
            "Non-active transition target must be SUSPENDED or TERMINATED."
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
