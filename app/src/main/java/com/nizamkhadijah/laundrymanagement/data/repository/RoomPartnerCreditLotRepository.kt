package com.nizamkhadijah.laundrymanagement.data.repository

import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteException
import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyCreditLotDaoWrite
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.domain.license.H2JcsCanonicalizer
import com.nizamkhadijah.laundrymanagement.domain.partner.DefaultPartnerCreditLotEligibilityEvaluator
import com.nizamkhadijah.laundrymanagement.domain.partner.E13CreditLotFailure
import com.nizamkhadijah.laundrymanagement.domain.partner.E13CreditLotResult
import com.nizamkhadijah.laundrymanagement.domain.partner.E13GrantIngestionOutcome
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerClock
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerCreditGrantVerifier
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerCreditLot
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerCreditLotEligibilityEvaluator
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerCreditLotRepository
import com.nizamkhadijah.laundrymanagement.domain.partner.SignedPartnerCreditGrantEnvelope
import com.nizamkhadijah.laundrymanagement.domain.partner.SystemPartnerClock
import com.nizamkhadijah.laundrymanagement.domain.partner.toDomainOrNull
import java.util.UUID

/**
 * Package-sealed write capability token required by `PartnerCreditLotDao.persistVerifiedGrantSync`.
 *
 * Cannot be referenced without `@OptIn(RepositoryOnlyCreditLotDaoWrite::class)`, cannot be
 * implemented outside `data.repository`, and its sole runtime instance is `private` inside
 * [RoomPartnerCreditLotRepository].
 */
@RepositoryOnlyCreditLotDaoWrite
sealed interface E13CreditLotDaoWriteAccess

/**
 * Room-backed repository enforcing E13 `partner_credit_lots` contracts (DEC-143).
 */
class RoomPartnerCreditLotRepository(
    private val database: AppDatabase,
    private val jcsCanonicalizer: H2JcsCanonicalizer,
    private val grantVerifier: PartnerCreditGrantVerifier,
    private val eligibilityEvaluator: PartnerCreditLotEligibilityEvaluator =
        DefaultPartnerCreditLotEligibilityEvaluator(),
    private val clock: PartnerClock = SystemPartnerClock,
    private val uuidGenerator: () -> String = { UUID.randomUUID().toString() }
) : PartnerCreditLotRepository {

    @OptIn(RepositoryOnlyCreditLotDaoWrite::class)
    private object RepoWriteAccess : E13CreditLotDaoWriteAccess

    private val writeLock = Any()
    private val businessDao = database.businessDao()
    private val partnerProfileDao = database.perfumePartnerProfileDao()
    private val creditLotDao = database.partnerCreditLotDao()

    @OptIn(RepositoryOnlyCreditLotDaoWrite::class)
    override fun ingestSignedGrant(
        envelope: SignedPartnerCreditGrantEnvelope
    ): E13CreditLotResult<E13GrantIngestionOutcome> {
        // Run all JCS, strict JSON, ECDSA P-256, claim-binding, and UTC 12-month expiry checks
        // BEFORE acquiring writeLock or opening a Room transaction (no network calls inside DB tx).
        val verified = when (val result = grantVerifier.verifySignedGrant(envelope)) {
            is E13CreditLotResult.Verified -> result.value
            is E13CreditLotResult.Rejected -> return result
        }

        val candidateLotId = envelope.rowIdForInsert ?: uuidGenerator()
        if (candidateLotId.isBlank()) {
            return E13CreditLotResult.Rejected(
                E13CreditLotFailure.InvalidInput("id", "Generated lot id must not be blank.")
            )
        }

        return synchronized(writeLock) {
            try {
                database.runInTransaction<E13CreditLotResult<E13GrantIngestionOutcome>> {
                    if (businessDao.getBusinessByIdSync(verified.businessId) == null) {
                        return@runInTransaction E13CreditLotResult.Rejected(
                            E13CreditLotFailure.BusinessNotFound(verified.businessId)
                        )
                    }
                    if (partnerProfileDao.getByIdInBusinessSync(
                            verified.businessId,
                            verified.partnerProfileId
                        ) == null
                    ) {
                        return@runInTransaction E13CreditLotResult.Rejected(
                            E13CreditLotFailure.PartnerProfileNotFound(
                                businessId = verified.businessId,
                                partnerProfileId = verified.partnerProfileId
                            )
                        )
                    }

                    creditLotDao.persistVerifiedGrantSync(
                        access = RepoWriteAccess,
                        verified = verified,
                        candidateLotId = candidateLotId,
                        jcsCanonicalizer = jcsCanonicalizer
                    )
                }
            } catch (e: SQLiteConstraintException) {
                E13CreditLotResult.Rejected(
                    E13CreditLotFailure.PersistenceRejected(
                        "SQLite constraint rejected E13 credit lot grant '${verified.grantReferenceId}': ${e.message ?: "constraint violation"}"
                    )
                )
            } catch (e: SQLiteException) {
                E13CreditLotResult.Rejected(
                    E13CreditLotFailure.PersistenceRejected(
                        "SQLite rejected E13 credit lot grant '${verified.grantReferenceId}': ${e.message ?: "database error"}"
                    )
                )
            }
        }
    }

    override fun evaluateLotEligibility(
        businessId: String,
        lotId: String,
        atUtcMillis: Long
    ): E13CreditLotResult<PartnerCreditLot> {
        if (businessId.isBlank()) {
            return E13CreditLotResult.Rejected(
                E13CreditLotFailure.InvalidInput("business_id", "business_id must not be blank.")
            )
        }
        if (lotId.isBlank()) {
            return E13CreditLotResult.Rejected(
                E13CreditLotFailure.InvalidInput("lot_id", "lot_id must not be blank.")
            )
        }
        if (atUtcMillis < 0L) {
            return E13CreditLotResult.Rejected(
                E13CreditLotFailure.InvalidInput(
                    "atUtcMillis",
                    "Evaluation UTC timestamp must be non-negative (received $atUtcMillis)."
                )
            )
        }

        val entity = creditLotDao.getByIdInBusinessSync(businessId, lotId)
            ?: return E13CreditLotResult.Rejected(
                E13CreditLotFailure.LotNotFound(businessId = businessId, lotId = lotId)
            )
        val domain = entity.toDomainOrNull()
            ?: return E13CreditLotResult.Rejected(
                E13CreditLotFailure.CorruptedLotRecord(
                    lotId = entity.id,
                    reason = "Stored E13 lot '${entity.id}' violates physical invariants."
                )
            )
        val claimsCheck = grantVerifier.verifyEntityClaimsBinding(entity)
        if (claimsCheck is E13CreditLotResult.Rejected) {
            return claimsCheck
        }
        return eligibilityEvaluator.evaluateEligibility(domain, atUtcMillis)
    }

    override fun selectNextEligibleFefoLot(
        businessId: String,
        partnerProfileId: String,
        atUtcMillis: Long
    ): E13CreditLotResult<PartnerCreditLot> {
        if (businessId.isBlank()) {
            return E13CreditLotResult.Rejected(
                E13CreditLotFailure.InvalidInput("business_id", "business_id must not be blank.")
            )
        }
        if (partnerProfileId.isBlank()) {
            return E13CreditLotResult.Rejected(
                E13CreditLotFailure.InvalidInput("partner_profile_id", "partner_profile_id must not be blank.")
            )
        }
        if (atUtcMillis < 0L) {
            return E13CreditLotResult.Rejected(
                E13CreditLotFailure.InvalidInput(
                    "atUtcMillis",
                    "Evaluation UTC timestamp must be non-negative (received $atUtcMillis)."
                )
            )
        }
        if (businessDao.getBusinessByIdSync(businessId) == null) {
            return E13CreditLotResult.Rejected(E13CreditLotFailure.BusinessNotFound(businessId))
        }
        if (partnerProfileDao.getByIdInBusinessSync(businessId, partnerProfileId) == null) {
            return E13CreditLotResult.Rejected(
                E13CreditLotFailure.PartnerProfileNotFound(businessId, partnerProfileId)
            )
        }

        val candidate = creditLotDao.findNextEligibleFefoLotSync(
            businessId = businessId,
            partnerProfileId = partnerProfileId,
            atUtcMillis = atUtcMillis
        ) ?: return E13CreditLotResult.Rejected(
            E13CreditLotFailure.NoEligibleCreditLot(
                businessId = businessId,
                partnerProfileId = partnerProfileId,
                evaluatedAtUtcMillis = atUtcMillis
            )
        )

        val domain = candidate.toDomainOrNull()
            ?: return E13CreditLotResult.Rejected(
                E13CreditLotFailure.CorruptedLotRecord(
                    lotId = candidate.id,
                    reason = "Selected E13 FEFO lot '${candidate.id}' violates physical invariants."
                )
            )
        val claimsCheck = grantVerifier.verifyEntityClaimsBinding(candidate)
        if (claimsCheck is E13CreditLotResult.Rejected) {
            return claimsCheck
        }
        return eligibilityEvaluator.evaluateEligibility(domain, atUtcMillis)
    }

    override fun getLotById(
        businessId: String,
        lotId: String
    ): E13CreditLotResult<PartnerCreditLot?> {
        if (businessId.isBlank()) {
            return E13CreditLotResult.Rejected(
                E13CreditLotFailure.InvalidInput("business_id", "business_id must not be blank.")
            )
        }
        if (lotId.isBlank()) {
            return E13CreditLotResult.Rejected(
                E13CreditLotFailure.InvalidInput("lot_id", "lot_id must not be blank.")
            )
        }
        val entity = creditLotDao.getByIdInBusinessSync(businessId, lotId)
            ?: return E13CreditLotResult.Verified(null)
        val domain = entity.toDomainOrNull()
            ?: return E13CreditLotResult.Rejected(
                E13CreditLotFailure.CorruptedLotRecord(
                    lotId = entity.id,
                    reason = "Stored E13 lot '${entity.id}' violates physical invariants."
                )
            )
        val claimsCheck = grantVerifier.verifyEntityClaimsBinding(entity)
        if (claimsCheck is E13CreditLotResult.Rejected) {
            return claimsCheck
        }
        return E13CreditLotResult.Verified(domain)
    }

    override fun getLotByGrantReference(
        businessId: String,
        grantReferenceId: String
    ): E13CreditLotResult<PartnerCreditLot?> {
        if (businessId.isBlank()) {
            return E13CreditLotResult.Rejected(
                E13CreditLotFailure.InvalidInput("business_id", "business_id must not be blank.")
            )
        }
        if (grantReferenceId.isBlank()) {
            return E13CreditLotResult.Rejected(
                E13CreditLotFailure.InvalidInput("grant_reference_id", "grant_reference_id must not be blank.")
            )
        }
        val entity = creditLotDao.getByGrantReferenceSync(businessId, grantReferenceId)
            ?: return E13CreditLotResult.Verified(null)
        val domain = entity.toDomainOrNull()
            ?: return E13CreditLotResult.Rejected(
                E13CreditLotFailure.CorruptedLotRecord(
                    lotId = entity.id,
                    reason = "Stored E13 lot '${entity.id}' violates physical invariants."
                )
            )
        val claimsCheck = grantVerifier.verifyEntityClaimsBinding(entity)
        if (claimsCheck is E13CreditLotResult.Rejected) {
            return claimsCheck
        }
        return E13CreditLotResult.Verified(domain)
    }

    override fun listLotsForPartner(
        businessId: String,
        partnerProfileId: String
    ): E13CreditLotResult<List<PartnerCreditLot>> {
        if (businessId.isBlank()) {
            return E13CreditLotResult.Rejected(
                E13CreditLotFailure.InvalidInput("business_id", "business_id must not be blank.")
            )
        }
        if (partnerProfileId.isBlank()) {
            return E13CreditLotResult.Rejected(
                E13CreditLotFailure.InvalidInput("partner_profile_id", "partner_profile_id must not be blank.")
            )
        }
        val entities = creditLotDao.listByPartnerSync(businessId, partnerProfileId)
        val mapped = ArrayList<PartnerCreditLot>(entities.size)
        for (entity in entities) {
            val domain = entity.toDomainOrNull()
                ?: return E13CreditLotResult.Rejected(
                    E13CreditLotFailure.CorruptedLotRecord(
                        lotId = entity.id,
                        reason = "Stored E13 lot '${entity.id}' violates physical invariants."
                    )
                )
            mapped.add(domain)
        }
        return E13CreditLotResult.Verified(mapped)
    }

    override fun listLotsForBusiness(
        businessId: String
    ): E13CreditLotResult<List<PartnerCreditLot>> {
        if (businessId.isBlank()) {
            return E13CreditLotResult.Rejected(
                E13CreditLotFailure.InvalidInput("business_id", "business_id must not be blank.")
            )
        }
        val entities = creditLotDao.listByBusinessSync(businessId)
        val mapped = ArrayList<PartnerCreditLot>(entities.size)
        for (entity in entities) {
            val domain = entity.toDomainOrNull()
                ?: return E13CreditLotResult.Rejected(
                    E13CreditLotFailure.CorruptedLotRecord(
                        lotId = entity.id,
                        reason = "Stored E13 lot '${entity.id}' violates physical invariants."
                    )
                )
            mapped.add(domain)
        }
        return E13CreditLotResult.Verified(mapped)
    }

    companion object {
        @RepositoryOnlyCreditLotDaoWrite
        internal fun isAuthorizedWriteAccess(access: E13CreditLotDaoWriteAccess): Boolean =
            access === RepoWriteAccess
    }
}
