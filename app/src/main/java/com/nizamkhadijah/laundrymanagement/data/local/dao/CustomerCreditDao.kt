package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerCreditEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerCreditTransactionEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerCreditTransferEntity
import com.nizamkhadijah.laundrymanagement.data.repository.DomainDFinanceDaoWriteAccess
import com.nizamkhadijah.laundrymanagement.data.repository.FinanceDaoWriteGuard

/**
 * Room DAO for D18 `customer_credits`, append-only D19 `customer_credit_transactions`,
 * and D19A `customer_credit_transfers`.
 */
@Dao
abstract class CustomerCreditDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun insertAccountRawSync(entity: CustomerCreditEntity)

    @Query(
        """
        UPDATE customer_credits
        SET status = :status,
            updated_at = :updatedAt
        WHERE business_id = :businessId
          AND id = :creditId
        """
    )
    protected abstract fun updateAccountStatusRawSync(
        businessId: String,
        creditId: String,
        status: String,
        updatedAt: Long
    ): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun insertTransactionRawSync(entity: CustomerCreditTransactionEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun insertTransferRawSync(entity: CustomerCreditTransferEntity)

    @Query(
        """
        UPDATE customer_credit_transfers
        SET transfer_status = 'COMPLETED',
            approved_by_user_id = :approvedByUserId,
            completed_at = :completedAt
        WHERE business_id = :businessId
          AND id = :transferId
          AND transfer_status = 'PENDING'
        """
    )
    protected abstract fun markTransferCompletedRawSync(
        businessId: String,
        transferId: String,
        approvedByUserId: String,
        completedAt: Long
    ): Int

    @Query(
        """
        UPDATE customer_credit_transfers
        SET transfer_status = 'CANCELLED',
            approved_by_user_id = :approvedByUserId
        WHERE business_id = :businessId
          AND id = :transferId
          AND transfer_status = 'PENDING'
        """
    )
    protected abstract fun markTransferCancelledRawSync(
        businessId: String,
        transferId: String,
        approvedByUserId: String
    ): Int

    @RepositoryOnlyFinanceDaoWrite
    @OptIn(RepositoryOnlyFinanceDaoWrite::class)
    internal fun insertAccountSync(access: DomainDFinanceDaoWriteAccess, entity: CustomerCreditEntity) {
        check(FinanceDaoWriteGuard.isAuthorized(access)) { "Unauthorized call to CustomerCreditDao.insertAccountSync." }
        insertAccountRawSync(entity)
    }

    @RepositoryOnlyFinanceDaoWrite
    @OptIn(RepositoryOnlyFinanceDaoWrite::class)
    internal fun updateAccountStatusSync(
        access: DomainDFinanceDaoWriteAccess,
        businessId: String,
        creditId: String,
        status: String,
        updatedAt: Long
    ): Int {
        check(FinanceDaoWriteGuard.isAuthorized(access)) { "Unauthorized call to CustomerCreditDao.updateAccountStatusSync." }
        return updateAccountStatusRawSync(businessId, creditId, status, updatedAt)
    }

    @RepositoryOnlyFinanceDaoWrite
    @OptIn(RepositoryOnlyFinanceDaoWrite::class)
    internal fun insertTransactionSync(
        access: DomainDFinanceDaoWriteAccess,
        entity: CustomerCreditTransactionEntity
    ) {
        check(FinanceDaoWriteGuard.isAuthorized(access)) { "Unauthorized call to CustomerCreditDao.insertTransactionSync." }
        insertTransactionRawSync(entity)
    }

    @RepositoryOnlyFinanceDaoWrite
    @OptIn(RepositoryOnlyFinanceDaoWrite::class)
    internal fun insertTransferSync(access: DomainDFinanceDaoWriteAccess, entity: CustomerCreditTransferEntity) {
        check(FinanceDaoWriteGuard.isAuthorized(access)) { "Unauthorized call to CustomerCreditDao.insertTransferSync." }
        insertTransferRawSync(entity)
    }

    @RepositoryOnlyFinanceDaoWrite
    @OptIn(RepositoryOnlyFinanceDaoWrite::class)
    internal fun markTransferCompletedSync(
        access: DomainDFinanceDaoWriteAccess,
        businessId: String,
        transferId: String,
        approvedByUserId: String,
        completedAt: Long
    ): Int {
        check(FinanceDaoWriteGuard.isAuthorized(access)) { "Unauthorized call to CustomerCreditDao.markTransferCompletedSync." }
        return markTransferCompletedRawSync(businessId, transferId, approvedByUserId, completedAt)
    }

    @RepositoryOnlyFinanceDaoWrite
    @OptIn(RepositoryOnlyFinanceDaoWrite::class)
    internal fun markTransferCancelledSync(
        access: DomainDFinanceDaoWriteAccess,
        businessId: String,
        transferId: String,
        approvedByUserId: String
    ): Int {
        check(FinanceDaoWriteGuard.isAuthorized(access)) { "Unauthorized call to CustomerCreditDao.markTransferCancelledSync." }
        return markTransferCancelledRawSync(businessId, transferId, approvedByUserId)
    }

    @Query("SELECT * FROM customer_credits WHERE business_id = :businessId AND id = :creditId LIMIT 1")
    abstract fun getAccountByIdSync(businessId: String, creditId: String): CustomerCreditEntity?

    @Query(
        """
        SELECT * FROM customer_credits
        WHERE business_id = :businessId
          AND customer_id = :customerId
        ORDER BY CASE WHEN status = 'ACTIVE' THEN 0 ELSE 1 END, created_at ASC, id ASC
        """
    )
    abstract fun listAccountsByCustomerSync(businessId: String, customerId: String): List<CustomerCreditEntity>

    @Query(
        """
        SELECT * FROM customer_credits
        WHERE business_id = :businessId
        ORDER BY CASE WHEN status = 'ACTIVE' THEN 0 ELSE 1 END, updated_at DESC, id DESC
        LIMIT :limit OFFSET :offset
        """
    )
    abstract fun listAccountsByBusinessSync(
        businessId: String,
        limit: Int = 100,
        offset: Int = 0
    ): List<CustomerCreditEntity>

    @Query(
        """
        SELECT COALESCE(SUM(CASE direction WHEN 'IN' THEN amount WHEN 'OUT' THEN -amount ELSE 0 END), 0)
        FROM customer_credit_transactions
        WHERE business_id = :businessId
          AND credit_id = :creditId
        """
    )
    abstract fun computeBalanceSync(businessId: String, creditId: String): Long

    @Query(
        """
        SELECT * FROM customer_credit_transactions
        WHERE business_id = :businessId
          AND id = :transactionId
        LIMIT 1
        """
    )
    abstract fun getTransactionByIdSync(businessId: String, transactionId: String): CustomerCreditTransactionEntity?

    @Query(
        """
        SELECT * FROM customer_credit_transactions
        WHERE business_id = :businessId
          AND credit_id = :creditId
        ORDER BY created_at DESC, id DESC
        LIMIT :limit OFFSET :offset
        """
    )
    abstract fun listTransactionsByCreditSync(
        businessId: String,
        creditId: String,
        limit: Int = 100,
        offset: Int = 0
    ): List<CustomerCreditTransactionEntity>

    @Query(
        """
        SELECT COUNT(*) FROM customer_credit_transactions
        WHERE business_id = :businessId
          AND reference_transaction_id = :referenceTransactionId
          AND transaction_type = 'REVERSAL'
        """
    )
    abstract fun countReversalForTransactionSync(businessId: String, referenceTransactionId: String): Int

    @Query(
        """
        SELECT * FROM customer_credit_transfers
        WHERE business_id = :businessId
        ORDER BY created_at DESC, id DESC
        LIMIT :limit
        """
    )
    abstract fun listTransfersByBusinessSync(businessId: String, limit: Int = 100): List<CustomerCreditTransferEntity>

    @Query(
        """
        SELECT * FROM customer_credit_transfers
        WHERE business_id = :businessId
          AND id = :transferId
        LIMIT 1
        """
    )
    abstract fun getTransferByIdSync(businessId: String, transferId: String): CustomerCreditTransferEntity?

    @Query(
        """
        SELECT * FROM customer_credit_transfers
        WHERE business_id = :businessId
          AND idempotency_key = :idempotencyKey
        LIMIT 1
        """
    )
    abstract fun getTransferByIdempotencyKeySync(businessId: String, idempotencyKey: String): CustomerCreditTransferEntity?

    @Query(
        """
        SELECT COALESCE(SUM(amount), 0)
        FROM customer_credit_transactions
        WHERE business_id = :businessId
          AND source_order_id = :orderId
          AND transaction_type = 'PAYMENT'
          AND direction = 'OUT'
        """
    )
    abstract fun sumOrderPaymentsSync(businessId: String, orderId: String): Long
}
