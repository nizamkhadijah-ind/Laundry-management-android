package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.PartnerCreditUsageAllocationEntity
import com.nizamkhadijah.laundrymanagement.data.repository.E14E15CreditLedgerDaoWriteAccess
import com.nizamkhadijah.laundrymanagement.data.repository.RoomPartnerCreditLedgerRepository
import com.nizamkhadijah.laundrymanagement.domain.partner.E14E15CreditLedgerContract

/**
 * Append-only, write-protected Room DAO for E15 `partner_credit_usage_allocations` (DEC-145).
 *
 * Raw `@Insert` ([insertRawSync]) is `protected`, and production allocation writes require BOTH:
 * 1. `@OptIn(RepositoryOnlyCreditLedgerDaoWrite::class)`, and
 * 2. The package-sealed [E14E15CreditLedgerDaoWriteAccess] witness owned privately by
 *    [RoomPartnerCreditLedgerRepository].
 *
 * All entity reads require `business_id` tenant scoping (unscoped `getByIdSync` is removed).
 */
@Dao
abstract class PartnerCreditUsageAllocationDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun insertRawSync(entity: PartnerCreditUsageAllocationEntity)

    @RepositoryOnlyCreditLedgerDaoWrite
    @OptIn(RepositoryOnlyCreditLedgerDaoWrite::class)
    internal fun insertUsageAllocationSync(
        access: E14E15CreditLedgerDaoWriteAccess,
        entity: PartnerCreditUsageAllocationEntity
    ) {
        check(RoomPartnerCreditLedgerRepository.isAuthorizedWriteAccess(access)) {
            "Unauthorized direct call to PartnerCreditUsageAllocationDao.insertUsageAllocationSync."
        }
        require(entity.id.isNotBlank()) { "E15 id must not be blank." }
        require(entity.businessId.isNotBlank()) { "E15 business_id must not be blank." }
        require(entity.creditTransactionId.isNotBlank()) { "E15 credit_transaction_id must not be blank." }
        require(entity.creditLotId.isNotBlank()) { "E15 credit_lot_id must not be blank." }
        require(entity.orderId.isNotBlank()) { "E15 order_id must not be blank." }
        require(entity.creditsUsed == E14E15CreditLedgerContract.REQUIRED_CREDITS_PER_USE) {
            "E15 M3 requires credits_used = 1 (got ${entity.creditsUsed})."
        }
        require(entity.createdAt >= 0L) {
            "E15 created_at must be non-negative (got ${entity.createdAt})."
        }
        insertRawSync(entity)
    }

    @Query(
        """
        SELECT * FROM partner_credit_usage_allocations
        WHERE business_id = :businessId
          AND id = :id
        LIMIT 1
        """
    )
    abstract fun getByIdInBusinessSync(
        businessId: String,
        id: String
    ): PartnerCreditUsageAllocationEntity?

    @Query(
        """
        SELECT * FROM partner_credit_usage_allocations
        WHERE business_id = :businessId
          AND order_id = :orderId
        LIMIT 1
        """
    )
    abstract fun getByOrderSync(
        businessId: String,
        orderId: String
    ): PartnerCreditUsageAllocationEntity?

    @Query(
        """
        SELECT * FROM partner_credit_usage_allocations
        WHERE business_id = :businessId
          AND order_id = :orderId
        ORDER BY created_at ASC, id ASC
        """
    )
    abstract fun listByOrderSync(
        businessId: String,
        orderId: String
    ): List<PartnerCreditUsageAllocationEntity>

    @Query(
        """
        SELECT * FROM partner_credit_usage_allocations
        WHERE business_id = :businessId
          AND credit_transaction_id = :creditTransactionId
        LIMIT 1
        """
    )
    abstract fun getByTransactionSync(
        businessId: String,
        creditTransactionId: String
    ): PartnerCreditUsageAllocationEntity?

    @Query(
        """
        SELECT * FROM partner_credit_usage_allocations
        WHERE business_id = :businessId
          AND credit_transaction_id = :creditTransactionId
        ORDER BY created_at ASC, id ASC
        """
    )
    abstract fun listByTransactionSync(
        businessId: String,
        creditTransactionId: String
    ): List<PartnerCreditUsageAllocationEntity>

    @Query(
        """
        SELECT * FROM partner_credit_usage_allocations
        WHERE business_id = :businessId
          AND credit_lot_id = :creditLotId
        ORDER BY created_at ASC, id ASC
        """
    )
    abstract fun listByLotSync(
        businessId: String,
        creditLotId: String
    ): List<PartnerCreditUsageAllocationEntity>

    @Query(
        """
        SELECT COUNT(*) FROM partner_credit_usage_allocations a
        WHERE a.business_id = :businessId
          AND a.order_id = :orderId
          AND NOT EXISTS (
            SELECT 1 FROM partner_credit_transactions tx
            WHERE tx.business_id = a.business_id
              AND tx.id = a.credit_transaction_id
              AND tx.transaction_type = 'USE'
              AND tx.direction = 'OUT'
              AND tx.credits = 1
              AND tx.source_order_id = a.order_id
              AND tx.credit_lot_id = a.credit_lot_id
              AND tx.reference_transaction_id IS NULL
              AND tx.central_approval_id IS NULL
          )
        """
    )
    abstract fun countOrphanAllocationsForOrderSync(
        businessId: String,
        orderId: String
    ): Int

    @Query(
        """
        SELECT COALESCE(SUM(credits_used), 0) FROM partner_credit_usage_allocations
        WHERE business_id = :businessId
          AND credit_lot_id = :creditLotId
        """
    )
    abstract fun sumAllocatedCreditsForLotSync(
        businessId: String,
        creditLotId: String
    ): Long

    @Query("SELECT COUNT(*) FROM partner_credit_usage_allocations")
    abstract suspend fun countAll(): Int

    @Query("SELECT COUNT(*) FROM partner_credit_usage_allocations WHERE business_id = :businessId")
    abstract fun countByBusinessSync(businessId: String): Int
}
