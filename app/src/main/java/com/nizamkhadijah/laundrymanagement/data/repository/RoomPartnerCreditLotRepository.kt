package com.nizamkhadijah.laundrymanagement.data.repository

import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteException
import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyCreditLotDaoWrite
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationAccess
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.PartnerCreditLotEntity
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
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerCreditLotStatus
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
    private val uuidGenerator: () -> String = { UUID.randomUUID().toString() },
    private val databaseOperationCoordinator: DatabaseOperationCoordinator? = null
) : PartnerCreditLotRepository {

    @OptIn(RepositoryOnlyCreditLotDaoWrite::class)
    private object RepoWriteAccess : E13CreditLotDaoWriteAccess

    private val writeLock = Any()
    private val businessDao = database.businessDao()
    private val partnerProfileDao = database.perfumePartnerProfileDao()
    private val creditLotDao = database.partnerCreditLotDao()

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

        return withDbLease {
            synchronized(writeLock) {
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
                            jcsCanonicalizer = jcsCanonicalizer,
                            grantVerifier = grantVerifier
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

        val entity = withDbLease {
            creditLotDao.getByIdInBusinessSync(businessId, lotId)
        }
            ?: return E13CreditLotResult.Rejected(
                E13CreditLotFailure.LotNotFound(businessId = businessId, lotId = lotId)
            )
        val validatedLot = when (val validation = validatePersistedLot(entity)) {
            is E13CreditLotResult.Verified -> validation.value
            is E13CreditLotResult.Rejected -> return validation
        }
        return eligibilityEvaluator.evaluateEligibility(validatedLot, atUtcMillis)
    }

    @OptIn(RepositoryOnlyCreditLotDaoWrite::class)
    override fun consumeOneCreditInActiveTx(
        businessId: String,
        partnerProfileId: String,
        lotId: String,
        atUtcMillis: Long
    ): E13CreditLotResult<PartnerCreditLot> {
        if (!database.inTransaction()) {
            return E13CreditLotResult.Rejected(E13CreditLotFailure.MissingActiveTransaction())
        }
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
        if (businessDao.getBusinessByIdSync(businessId) == null) {
            return E13CreditLotResult.Rejected(E13CreditLotFailure.BusinessNotFound(businessId))
        }
        if (partnerProfileDao.getByIdInBusinessSync(businessId, partnerProfileId) == null) {
            return E13CreditLotResult.Rejected(
                E13CreditLotFailure.PartnerProfileNotFound(businessId, partnerProfileId)
            )
        }

        val currentEntity = creditLotDao.getByIdInBusinessSync(businessId, lotId)
            ?: return E13CreditLotResult.Rejected(
                E13CreditLotFailure.LotNotFound(businessId = businessId, lotId = lotId)
            )
        if (currentEntity.partnerProfileId != partnerProfileId) {
            return E13CreditLotResult.Rejected(
                E13CreditLotFailure.PartnerMismatch(
                    lotId = lotId,
                    expectedPartnerProfileId = partnerProfileId,
                    actualPartnerProfileId = currentEntity.partnerProfileId
                )
            )
        }

        val validatedLot = when (val validation = validatePersistedLot(currentEntity)) {
            is E13CreditLotResult.Verified -> validation.value
            is E13CreditLotResult.Rejected -> return validation
        }
        when (val eligibility = eligibilityEvaluator.evaluateEligibility(validatedLot, atUtcMillis)) {
            is E13CreditLotResult.Verified -> Unit
            is E13CreditLotResult.Rejected -> return eligibility
        }

        val updatedRows = try {
            creditLotDao.consumeOneCreditSync(
                access = RepoWriteAccess,
                businessId = businessId,
                lotId = lotId,
                partnerProfileId = partnerProfileId,
                atUtcMillis = atUtcMillis
            )
        } catch (e: SQLiteConstraintException) {
            return E13CreditLotResult.Rejected(
                E13CreditLotFailure.PersistenceRejected(
                    "SQLite constraint rejected E13 credit consumption for lot '$lotId': ${e.message ?: "constraint violation"}"
                )
            )
        } catch (e: SQLiteException) {
            return E13CreditLotResult.Rejected(
                E13CreditLotFailure.PersistenceRejected(
                    "SQLite rejected E13 credit consumption for lot '$lotId': ${e.message ?: "database error"}"
                )
            )
        }

        if (updatedRows != 1) {
            if (updatedRows == 0) {
                val refreshed = creditLotDao.getByIdInBusinessSync(businessId, lotId)
                val refreshedDomain = refreshed?.toDomainOrNull()
                if (refreshedDomain != null) {
                    when (val reeval = eligibilityEvaluator.evaluateEligibility(refreshedDomain, atUtcMillis)) {
                        is E13CreditLotResult.Rejected -> return reeval
                        is E13CreditLotResult.Verified -> {
                            return E13CreditLotResult.Rejected(
                                E13CreditLotFailure.LotDepleted(lotId = lotId)
                            )
                        }
                    }
                }
                return E13CreditLotResult.Rejected(
                    E13CreditLotFailure.LotDepleted(lotId = lotId)
                )
            }
            return E13CreditLotResult.Rejected(
                E13CreditLotFailure.PersistenceRejected(
                    "E13 credit consumption for lot '$lotId' expected 1 updated row but affected $updatedRows rows."
                )
            )
        }

        val updatedEntity = creditLotDao.getByIdInBusinessSync(businessId, lotId)
            ?: return E13CreditLotResult.Rejected(
                E13CreditLotFailure.CorruptedLotRecord(
                    lotId = lotId,
                    reason = "Credit lot '$lotId' disappeared immediately after 1-row credit consumption."
                )
            )
        val updatedLot = when (val postCheck = validatePersistedLot(updatedEntity)) {
            is E13CreditLotResult.Verified -> postCheck.value
            is E13CreditLotResult.Rejected -> return postCheck
        }
        val expectedRemaining = validatedLot.creditsRemaining - 1L
        val expectedStatus = if (expectedRemaining == 0L) {
            PartnerCreditLotStatus.DEPLETED
        } else {
            PartnerCreditLotStatus.ACTIVE
        }
        if (updatedLot.creditsRemaining != expectedRemaining || updatedLot.status != expectedStatus) {
            return E13CreditLotResult.Rejected(
                E13CreditLotFailure.CorruptedLotRecord(
                    lotId = lotId,
                    reason = "Post-consumption E13 lot '$lotId' state mismatch: expected remaining=$expectedRemaining/status=${expectedStatus.name}, actual remaining=${updatedLot.creditsRemaining}/status=${updatedLot.status.name}."
                )
            )
        }
        return E13CreditLotResult.Verified(updatedLot)
    }

    override fun selectNextEligibleFefoLot(
        businessId: String,
        partnerProfileId: String,
        atUtcMillis: Long
    ): E13CreditLotResult<PartnerCreditLot> =
        selectNextEligibleFefoLotInternal(
            businessId = businessId,
            partnerProfileId = partnerProfileId,
            atUtcMillis = atUtcMillis,
            operationAccess = null
        )

    override fun selectNextEligibleFefoLot(
        businessId: String,
        partnerProfileId: String,
        atUtcMillis: Long,
        operationAccess: DatabaseOperationAccess
    ): E13CreditLotResult<PartnerCreditLot> =
        selectNextEligibleFefoLotInternal(
            businessId = businessId,
            partnerProfileId = partnerProfileId,
            atUtcMillis = atUtcMillis,
            operationAccess = operationAccess
        )

    private fun selectNextEligibleFefoLotInternal(
        businessId: String,
        partnerProfileId: String,
        atUtcMillis: Long,
        operationAccess: DatabaseOperationAccess?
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

        val candidate = withDbLease(operationAccess) {
            if (businessDao.getBusinessByIdSync(businessId) == null) {
                return@withDbLease E13CreditLotResult.Rejected(E13CreditLotFailure.BusinessNotFound(businessId))
            }
            if (partnerProfileDao.getByIdInBusinessSync(businessId, partnerProfileId) == null) {
                return@withDbLease E13CreditLotResult.Rejected(
                    E13CreditLotFailure.PartnerProfileNotFound(businessId, partnerProfileId)
                )
            }
            val found = creditLotDao.findNextEligibleFefoLotSync(
                businessId = businessId,
                partnerProfileId = partnerProfileId,
                atUtcMillis = atUtcMillis
            ) ?: return@withDbLease E13CreditLotResult.Rejected(
                E13CreditLotFailure.NoEligibleCreditLot(
                    businessId = businessId,
                    partnerProfileId = partnerProfileId,
                    evaluatedAtUtcMillis = atUtcMillis
                )
            )
            E13CreditLotResult.Verified(found)
        }

        val candidateEntity = when (candidate) {
            is E13CreditLotResult.Verified -> candidate.value
            is E13CreditLotResult.Rejected -> return candidate
        }

        // Fail-closed: if the selected FEFO candidate fails persisted grant integrity verification,
        // reject immediately and never skip forward to a subsequent lot.
        val validatedLot = when (val validation = validatePersistedLot(candidateEntity)) {
            is E13CreditLotResult.Verified -> validation.value
            is E13CreditLotResult.Rejected -> return validation
        }
        return eligibilityEvaluator.evaluateEligibility(validatedLot, atUtcMillis)
    }

    override fun getLotById(
        businessId: String,
        lotId: String
    ): E13CreditLotResult<PartnerCreditLot?> =
        getLotByIdInternal(businessId = businessId, lotId = lotId, operationAccess = null)

    override fun getLotById(
        businessId: String,
        lotId: String,
        operationAccess: DatabaseOperationAccess
    ): E13CreditLotResult<PartnerCreditLot?> =
        getLotByIdInternal(businessId = businessId, lotId = lotId, operationAccess = operationAccess)

    private fun getLotByIdInternal(
        businessId: String,
        lotId: String,
        operationAccess: DatabaseOperationAccess?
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
        val entity = withDbLease(operationAccess) {
            creditLotDao.getByIdInBusinessSync(businessId, lotId)
        } ?: return E13CreditLotResult.Verified(null)
        return validatePersistedLot(entity)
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
        val entity = withDbLease {
            creditLotDao.getByGrantReferenceSync(businessId, grantReferenceId)
        } ?: return E13CreditLotResult.Verified(null)
        return validatePersistedLot(entity)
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
        val entities = withDbLease {
            creditLotDao.listByPartnerSync(businessId, partnerProfileId)
        }
        return validateAndMapLotList(entities)
    }

    override fun listLotsForBusiness(
        businessId: String
    ): E13CreditLotResult<List<PartnerCreditLot>> {
        if (businessId.isBlank()) {
            return E13CreditLotResult.Rejected(
                E13CreditLotFailure.InvalidInput("business_id", "business_id must not be blank.")
            )
        }
        val entities = withDbLease {
            creditLotDao.listByBusinessSync(businessId)
        }
        return validateAndMapLotList(entities)
    }

    private fun validateAndMapLotList(
        entities: List<PartnerCreditLotEntity>
    ): E13CreditLotResult<List<PartnerCreditLot>> {
        val mapped = ArrayList<PartnerCreditLot>(entities.size)
        for (entity in entities) {
            when (val validation = validatePersistedLot(entity)) {
                is E13CreditLotResult.Verified -> mapped.add(validation.value)
                is E13CreditLotResult.Rejected -> return validation
            }
        }
        return E13CreditLotResult.Verified(mapped)
    }

    private fun validatePersistedLot(
        entity: PartnerCreditLotEntity
    ): E13CreditLotResult<PartnerCreditLot> {
        val domain = entity.toDomainOrNull()
            ?: return E13CreditLotResult.Rejected(
                E13CreditLotFailure.CorruptedLotRecord(
                    lotId = entity.id,
                    reason = "Stored E13 lot '${entity.id}' violates physical invariants."
                )
            )
        val grantCheck = grantVerifier.verifyPersistedGrant(entity)
        if (grantCheck is E13CreditLotResult.Rejected) {
            return grantCheck
        }
        return E13CreditLotResult.Verified(domain)
    }

    companion object {
        @RepositoryOnlyCreditLotDaoWrite
        internal fun isAuthorizedWriteAccess(access: E13CreditLotDaoWriteAccess): Boolean =
            access === RepoWriteAccess
    }
}
