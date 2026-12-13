package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.nizamkhadijah.laundrymanagement.data.local.entity.PartnerCreditLotEntity
import com.nizamkhadijah.laundrymanagement.data.repository.E13CreditLotDaoWriteAccess
import com.nizamkhadijah.laundrymanagement.data.repository.RoomPartnerCreditLotRepository
import com.nizamkhadijah.laundrymanagement.domain.license.H2JcsCanonicalizer
import com.nizamkhadijah.laundrymanagement.domain.license.H2VerificationResult
import com.nizamkhadijah.laundrymanagement.domain.partner.E13CreditLotFailure
import com.nizamkhadijah.laundrymanagement.domain.partner.E13CreditLotResult
import com.nizamkhadijah.laundrymanagement.domain.partner.E13GrantIngestionOutcome
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerCreditGrantVerifier
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerCreditLotStatus
import com.nizamkhadijah.laundrymanagement.domain.partner.VerifiedPartnerCreditGrant
import com.nizamkhadijah.laundrymanagement.domain.partner.toDomainOrNull

/**
 * Room DAO for E13 `partner_credit_lots` (DEC-143).
 *
 * Grant insertion and credit consumption primitives ([insertRawSync],
 * [executeIngestVerifiedGrantRawSync], [consumeOneCreditRawSync]) are `protected`,
 * and production writes require BOTH `@OptIn(RepositoryOnlyCreditLotDaoWrite::class)`
 * and the package-sealed [E13CreditLotDaoWriteAccess] witness owned privately by
 * [RoomPartnerCreditLotRepository].
 */
@Dao
abstract class PartnerCreditLotDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun insertRawSync(entity: PartnerCreditLotEntity)

    @Transaction
    protected open fun executeIngestVerifiedGrantRawSync(
        verified: VerifiedPartnerCreditGrant,
        candidateLotId: String,
        jcsCanonicalizer: H2JcsCanonicalizer,
        grantVerifier: PartnerCreditGrantVerifier
    ): E13CreditLotResult<E13GrantIngestionOutcome> {
        val existing = getByGrantReferenceSync(verified.businessId, verified.grantReferenceId)
        if (existing != null) {
            val existingCanonicalPayload = when (
                val jcs = jcsCanonicalizer.canonicalizeToString(existing.grantPayloadJson)
            ) {
                is H2VerificationResult.Verified -> jcs.value
                is H2VerificationResult.Rejected -> {
                    return E13CreditLotResult.Rejected(
                        E13CreditLotFailure.CorruptedLotRecord(
                            lotId = existing.id,
                            reason = "Existing lot '${existing.id}' has invalid grant_payload_json: ${jcs.failure.reason}"
                        )
                    )
                }
            }

            val isIdenticalGrant =
                existingCanonicalPayload == verified.canonicalGrantPayloadJson &&
                    existing.businessId == verified.businessId &&
                    existing.partnerProfileId == verified.partnerProfileId &&
                    existing.grantReferenceId == verified.grantReferenceId &&
                    existing.creditsGranted == verified.creditsGranted &&
                    existing.grantedAt == verified.grantedAt &&
                    existing.expiresAt == verified.expiresAt

            if (!isIdenticalGrant) {
                return E13CreditLotResult.Rejected(
                    E13CreditLotFailure.GrantReferenceConflict(
                        businessId = verified.businessId,
                        grantReferenceId = verified.grantReferenceId
                    )
                )
            }

            val existingIntegrity = grantVerifier.verifyPersistedGrant(existing)
            if (existingIntegrity is E13CreditLotResult.Rejected) {
                return existingIntegrity
            }

            val existingDomain = existing.toDomainOrNull()
                ?: return E13CreditLotResult.Rejected(
                    E13CreditLotFailure.CorruptedLotRecord(
                        lotId = existing.id,
                        reason = "Existing lot '${existing.id}' failed domain invariant validation."
                    )
                )
            return E13CreditLotResult.Verified(E13GrantIngestionOutcome.IdempotentNoOp(existingDomain))
        }

        if (getByIdSync(candidateLotId) != null) {
            return E13CreditLotResult.Rejected(
                E13CreditLotFailure.PersistenceRejected(
                    "Credit lot id '$candidateLotId' already exists."
                )
            )
        }

        val entity = PartnerCreditLotEntity(
            id = candidateLotId,
            businessId = verified.businessId,
            partnerProfileId = verified.partnerProfileId,
            grantReferenceId = verified.grantReferenceId,
            grantPayloadJson = verified.canonicalGrantPayloadJson,
            grantSignature = verified.grantSignature,
            grantSigningKeyId = verified.grantSigningKeyId,
            creditsGranted = verified.creditsGranted,
            creditsRemaining = verified.creditsGranted,
            grantedAt = verified.grantedAt,
            expiresAt = verified.expiresAt,
            status = PartnerCreditLotStatus.ACTIVE.name
        )
        insertRawSync(entity)
        val persistedDomain = entity.toDomainOrNull()
            ?: return E13CreditLotResult.Rejected(
                E13CreditLotFailure.CorruptedLotRecord(
                    lotId = entity.id,
                    reason = "Newly persisted lot '${entity.id}' failed domain invariant validation."
                )
            )
        return E13CreditLotResult.Verified(E13GrantIngestionOutcome.Persisted(persistedDomain))
    }

    @RepositoryOnlyCreditLotDaoWrite
    @OptIn(RepositoryOnlyCreditLotDaoWrite::class)
    internal fun persistVerifiedGrantSync(
        access: E13CreditLotDaoWriteAccess,
        verified: VerifiedPartnerCreditGrant,
        candidateLotId: String,
        jcsCanonicalizer: H2JcsCanonicalizer,
        grantVerifier: PartnerCreditGrantVerifier
    ): E13CreditLotResult<E13GrantIngestionOutcome> {
        check(RoomPartnerCreditLotRepository.isAuthorizedWriteAccess(access)) {
            "Unauthorized direct call to PartnerCreditLotDao.persistVerifiedGrantSync."
        }
        require(candidateLotId.isNotBlank()) { "Candidate credit lot id must not be blank." }
        require(verified.businessId.isNotBlank()) { "Verified grant business_id must not be blank." }
        require(verified.partnerProfileId.isNotBlank()) { "Verified grant partner_profile_id must not be blank." }
        require(verified.grantReferenceId.isNotBlank()) { "Verified grant grant_reference_id must not be blank." }
        require(verified.creditsGranted > 0L) { "Verified grant credits_granted must be positive." }
        require(verified.grantedAt >= 0L && verified.expiresAt > verified.grantedAt) {
            "Verified grant timestamps violate granted_at >= 0 and expires_at > granted_at."
        }
        return executeIngestVerifiedGrantRawSync(
            verified = verified,
            candidateLotId = candidateLotId,
            jcsCanonicalizer = jcsCanonicalizer,
            grantVerifier = grantVerifier
        )
    }

    @Query("SELECT * FROM partner_credit_lots WHERE id = :id LIMIT 1")
    abstract fun getByIdSync(id: String): PartnerCreditLotEntity?

    @Query(
        """
        SELECT * FROM partner_credit_lots
        WHERE business_id = :businessId
          AND id = :id
        LIMIT 1
        """
    )
    abstract fun getByIdInBusinessSync(
        businessId: String,
        id: String
    ): PartnerCreditLotEntity?

    @Query(
        """
        SELECT * FROM partner_credit_lots
        WHERE business_id = :businessId
          AND grant_reference_id = :grantReferenceId
        LIMIT 1
        """
    )
    abstract fun getByGrantReferenceSync(
        businessId: String,
        grantReferenceId: String
    ): PartnerCreditLotEntity?

    @Query(
        """
        SELECT * FROM partner_credit_lots
        WHERE business_id = :businessId
          AND partner_profile_id = :partnerProfileId
          AND status = 'ACTIVE'
          AND expires_at > :atUtcMillis
          AND credits_remaining >= 1
        ORDER BY expires_at ASC, granted_at ASC, id ASC
        LIMIT 1
        """
    )
    abstract fun findNextEligibleFefoLotSync(
        businessId: String,
        partnerProfileId: String,
        atUtcMillis: Long
    ): PartnerCreditLotEntity?

    @Query(
        """
        SELECT * FROM partner_credit_lots
        WHERE business_id = :businessId
          AND partner_profile_id = :partnerProfileId
          AND status = 'ACTIVE'
          AND expires_at > :atUtcMillis
          AND credits_remaining >= 1
        ORDER BY expires_at ASC, granted_at ASC, id ASC
        """
    )
    abstract fun listEligibleFefoLotsSync(
        businessId: String,
        partnerProfileId: String,
        atUtcMillis: Long
    ): List<PartnerCreditLotEntity>

    @Query(
        """
        SELECT * FROM partner_credit_lots
        WHERE business_id = :businessId
          AND partner_profile_id = :partnerProfileId
        ORDER BY expires_at ASC, granted_at ASC, id ASC
        """
    )
    abstract fun listByPartnerSync(
        businessId: String,
        partnerProfileId: String
    ): List<PartnerCreditLotEntity>

    @Query(
        """
        SELECT * FROM partner_credit_lots
        WHERE business_id = :businessId
        ORDER BY expires_at ASC, granted_at ASC, id ASC
        """
    )
    abstract fun listByBusinessSync(businessId: String): List<PartnerCreditLotEntity>

    /**
     * Protected atomic E13 credit consumption primitive retained from M3-B1 schema contract.
     * Production callers must go through [RoomPartnerCreditLotRepository.consumeOneCreditInActiveTx],
     * which holds the sole [E13CreditLotDaoWriteAccess] witness for [consumeOneCreditSync].
     */
    @Query(
        """
        UPDATE partner_credit_lots
        SET credits_remaining = credits_remaining - 1,
            status = CASE WHEN credits_remaining - 1 = 0 THEN 'DEPLETED' ELSE status END
        WHERE business_id = :businessId
          AND id = :lotId
          AND partner_profile_id = :partnerProfileId
          AND status = 'ACTIVE'
          AND expires_at > :atUtcMillis
          AND credits_remaining >= 1
        """
    )
    protected abstract fun consumeOneCreditRawSync(
        businessId: String,
        lotId: String,
        partnerProfileId: String,
        atUtcMillis: Long
    ): Int

    @RepositoryOnlyCreditLotDaoWrite
    @OptIn(RepositoryOnlyCreditLotDaoWrite::class)
    internal fun consumeOneCreditSync(
        access: E13CreditLotDaoWriteAccess,
        businessId: String,
        lotId: String,
        partnerProfileId: String,
        atUtcMillis: Long
    ): Int {
        check(RoomPartnerCreditLotRepository.isAuthorizedWriteAccess(access)) {
            "Unauthorized direct call to PartnerCreditLotDao.consumeOneCreditSync."
        }
        require(businessId.isNotBlank()) { "Credit lot business_id must not be blank." }
        require(lotId.isNotBlank()) { "Credit lot id must not be blank." }
        require(partnerProfileId.isNotBlank()) { "Credit lot partner_profile_id must not be blank." }
        require(atUtcMillis >= 0L) {
            "Evaluation UTC timestamp must be non-negative (received $atUtcMillis)."
        }
        return consumeOneCreditRawSync(
            businessId = businessId,
            lotId = lotId,
            partnerProfileId = partnerProfileId,
            atUtcMillis = atUtcMillis
        )
    }

    @Query("SELECT COUNT(*) FROM partner_credit_lots")
    abstract suspend fun countAll(): Int

    @Query("SELECT COUNT(*) FROM partner_credit_lots WHERE business_id = :businessId")
    abstract fun countByBusinessSync(businessId: String): Int
}
