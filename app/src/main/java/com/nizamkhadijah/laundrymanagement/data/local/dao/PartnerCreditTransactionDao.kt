package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.PartnerCreditTransactionEntity
import com.nizamkhadijah.laundrymanagement.data.repository.E14E15CreditLedgerDaoWriteAccess
import com.nizamkhadijah.laundrymanagement.data.repository.RoomPartnerCreditLedgerRepository
import com.nizamkhadijah.laundrymanagement.domain.partner.E14CreditDirection
import com.nizamkhadijah.laundrymanagement.domain.partner.E14CreditTransactionType
import com.nizamkhadijah.laundrymanagement.domain.partner.E14E15CreditLedgerContract

/**
 * Append-only, write-protected Room DAO for E14 `partner_credit_transactions` (DEC-144).
 *
 * Raw `@Insert` ([insertRawSync]) is `protected`, and production ledger writes require BOTH:
 * 1. `@OptIn(RepositoryOnlyCreditLedgerDaoWrite::class)`, and
 * 2. The package-sealed [E14E15CreditLedgerDaoWriteAccess] witness owned privately by
 *    [RoomPartnerCreditLedgerRepository].
 *
 * All entity reads require `business_id` tenant scoping (unscoped `getByIdSync` is removed).
 */
@Dao
abstract class PartnerCreditTransactionDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun insertRawSync(entity: PartnerCreditTransactionEntity)

    @RepositoryOnlyCreditLedgerDaoWrite
    @OptIn(RepositoryOnlyCreditLedgerDaoWrite::class)
    internal fun insertUseTransactionSync(
        access: E14E15CreditLedgerDaoWriteAccess,
        entity: PartnerCreditTransactionEntity
    ) {
        check(RoomPartnerCreditLedgerRepository.isAuthorizedWriteAccess(access)) {
            "Unauthorized direct call to PartnerCreditTransactionDao.insertUseTransactionSync."
        }
        require(entity.id.isNotBlank()) { "E14 id must not be blank." }
        require(entity.businessId.isNotBlank()) { "E14 business_id must not be blank." }
        require(entity.partnerProfileId.isNotBlank()) { "E14 partner_profile_id must not be blank." }
        require(!entity.creditLotId.isNullOrBlank()) { "E14 USE requires non-blank credit_lot_id." }
        require(!entity.sourceOrderId.isNullOrBlank()) { "E14 USE requires non-blank source_order_id." }
        require(entity.transactionType == E14CreditTransactionType.USE.name) {
            "E14 M3 only permits transaction_type = USE (got '${entity.transactionType}')."
        }
        require(entity.direction == E14CreditDirection.OUT.name) {
            "E14 M3 USE requires direction = OUT (got '${entity.direction}')."
        }
        require(entity.credits == E14E15CreditLedgerContract.REQUIRED_CREDITS_PER_USE) {
            "E14 M3 USE requires credits = 1 (got ${entity.credits})."
        }
        require(entity.referenceTransactionId == null) {
            "E14 M3 USE requires null reference_transaction_id."
        }
        require(entity.centralApprovalId == null) {
            "E14 M3 USE requires null central_approval_id."
        }
        require(entity.createdAt >= 0L) {
            "E14 created_at must be non-negative (got ${entity.createdAt})."
        }
        insertRawSync(entity)
    }

    @Query(
        """
        SELECT * FROM partner_credit_transactions
        WHERE business_id = :businessId
          AND id = :id
        LIMIT 1
        """
    )
    abstract fun getByIdInBusinessSync(
        businessId: String,
        id: String
    ): PartnerCreditTransactionEntity?

    @Query(
        """
        SELECT * FROM partner_credit_transactions
        WHERE business_id = :businessId
          AND source_order_id = :sourceOrderId
          AND transaction_type = 'USE'
        LIMIT 1
        """
    )
    abstract fun getUseByOrderSync(
        businessId: String,
        sourceOrderId: String
    ): PartnerCreditTransactionEntity?

    @Query(
        """
        SELECT * FROM partner_credit_transactions
        WHERE business_id = :businessId
          AND source_order_id = :sourceOrderId
        ORDER BY created_at ASC, id ASC
        """
    )
    abstract fun listBySourceOrderSync(
        businessId: String,
        sourceOrderId: String
    ): List<PartnerCreditTransactionEntity>

    @Query(
        """
        SELECT * FROM partner_credit_transactions
        WHERE business_id = :businessId
          AND partner_profile_id = :partnerProfileId
        ORDER BY created_at DESC, id DESC
        """
    )
    abstract fun listByPartnerSync(
        businessId: String,
        partnerProfileId: String
    ): List<PartnerCreditTransactionEntity>

    @Query(
        """
        SELECT * FROM partner_credit_transactions
        WHERE business_id = :businessId
          AND credit_lot_id = :creditLotId
        ORDER BY created_at ASC, id ASC
        """
    )
    abstract fun listByLotSync(
        businessId: String,
        creditLotId: String
    ): List<PartnerCreditTransactionEntity>

    @Query("SELECT COUNT(*) FROM partner_credit_transactions")
    abstract suspend fun countAll(): Int

    @Query("SELECT COUNT(*) FROM partner_credit_transactions WHERE business_id = :businessId")
    abstract fun countByBusinessSync(businessId: String): Int
}
