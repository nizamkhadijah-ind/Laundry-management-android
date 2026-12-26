package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerDepositEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerDepositTransactionEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerDepositTransferEntity
import com.nizamkhadijah.laundrymanagement.data.repository.DomainDFinanceDaoWriteAccess
import com.nizamkhadijah.laundrymanagement.data.repository.FinanceDaoWriteGuard

/**
 * Room DAO for D15 `customer_deposits`, append-only D16 `customer_deposit_transactions`,
 * and D17 completion/cancellation transitions (leaving `CustomerDepositTransferDao` untouched).
 */
@Dao
abstract class CustomerDepositDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun insertAccountRawSync(entity: CustomerDepositEntity)

    @Query(
        """
        UPDATE customer_deposits
        SET status = :status,
            updated_at = :updatedAt
        WHERE business_id = :businessId
          AND id = :depositId
        """
    )
    protected abstract fun updateAccountStatusRawSync(
        businessId: String,
        depositId: String,
        status: String,
        updatedAt: Long
    ): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun insertTransactionRawSync(entity: CustomerDepositTransactionEntity)

    @Query(
        """
        UPDATE customer_deposit_transfers
        SET transfer_status = :newStatus
        WHERE business_id = :businessId
          AND id = :transferId
          AND transfer_status = 'PENDING'
        """
    )
    protected abstract fun updateTransferStatusRawSync(
        businessId: String,
        transferId: String,
        newStatus: String
    ): Int

    @RepositoryOnlyFinanceDaoWrite
    @OptIn(RepositoryOnlyFinanceDaoWrite::class)
    internal fun insertAccountSync(access: DomainDFinanceDaoWriteAccess, entity: CustomerDepositEntity) {
        check(FinanceDaoWriteGuard.isAuthorized(access)) { "Unauthorized call to CustomerDepositDao.insertAccountSync." }
        insertAccountRawSync(entity)
    }

    @RepositoryOnlyFinanceDaoWrite
    @OptIn(RepositoryOnlyFinanceDaoWrite::class)
    internal fun updateAccountStatusSync(
        access: DomainDFinanceDaoWriteAccess,
        businessId: String,
        depositId: String,
        status: String,
        updatedAt: Long
    ): Int {
        check(FinanceDaoWriteGuard.isAuthorized(access)) { "Unauthorized call to CustomerDepositDao.updateAccountStatusSync." }
        return updateAccountStatusRawSync(businessId, depositId, status, updatedAt)
    }

    @RepositoryOnlyFinanceDaoWrite
    @OptIn(RepositoryOnlyFinanceDaoWrite::class)
    internal fun insertTransactionSync(
        access: DomainDFinanceDaoWriteAccess,
        entity: CustomerDepositTransactionEntity
    ) {
        check(FinanceDaoWriteGuard.isAuthorized(access)) { "Unauthorized call to CustomerDepositDao.insertTransactionSync." }
        insertTransactionRawSync(entity)
    }

    @RepositoryOnlyFinanceDaoWrite
    @OptIn(RepositoryOnlyFinanceDaoWrite::class)
    internal fun updateTransferStatusSync(
        access: DomainDFinanceDaoWriteAccess,
        businessId: String,
        transferId: String,
        newStatus: String
    ): Int {
        check(FinanceDaoWriteGuard.isAuthorized(access)) { "Unauthorized call to CustomerDepositDao.updateTransferStatusSync." }
        require(newStatus == "COMPLETED" || newStatus == "CANCELLED") { "Invalid D17 status target: $newStatus" }
        return updateTransferStatusRawSync(businessId, transferId, newStatus)
    }

    @Query("SELECT * FROM customer_deposits WHERE business_id = :businessId AND id = :depositId LIMIT 1")
    abstract fun getAccountByIdSync(businessId: String, depositId: String): CustomerDepositEntity?

    @Query(
        """
        SELECT * FROM customer_deposits
        WHERE business_id = :businessId
          AND customer_id = :customerId
        ORDER BY CASE WHEN status = 'ACTIVE' THEN 0 ELSE 1 END, created_at ASC, id ASC
        """
    )
    abstract fun listAccountsByCustomerSync(businessId: String, customerId: String): List<CustomerDepositEntity>

    @Query(
        """
        SELECT * FROM customer_deposits
        WHERE business_id = :businessId
        ORDER BY CASE WHEN status = 'ACTIVE' THEN 0 ELSE 1 END, updated_at DESC, id DESC
        LIMIT :limit OFFSET :offset
        """
    )
    abstract fun listAccountsByBusinessSync(
        businessId: String,
        limit: Int = 100,
        offset: Int = 0
    ): List<CustomerDepositEntity>

    @Query(
        """
        SELECT COALESCE(SUM(CASE direction WHEN 'IN' THEN amount WHEN 'OUT' THEN -amount ELSE 0 END), 0)
        FROM customer_deposit_transactions
        WHERE business_id = :businessId
          AND deposit_id = :depositId
        """
    )
    abstract fun computeBalanceSync(businessId: String, depositId: String): Long

    @Query(
        """
        SELECT * FROM customer_deposit_transactions
        WHERE business_id = :businessId
          AND id = :transactionId
        LIMIT 1
        """
    )
    abstract fun getTransactionByIdSync(businessId: String, transactionId: String): CustomerDepositTransactionEntity?

    @Query(
        """
        SELECT * FROM customer_deposit_transactions
        WHERE business_id = :businessId
          AND deposit_id = :depositId
        ORDER BY created_at DESC, id DESC
        LIMIT :limit OFFSET :offset
        """
    )
    abstract fun listTransactionsByDepositSync(
        businessId: String,
        depositId: String,
        limit: Int = 100,
        offset: Int = 0
    ): List<CustomerDepositTransactionEntity>

    @Query(
        """
        SELECT COUNT(*) FROM customer_deposit_transactions
        WHERE business_id = :businessId
          AND reference_transaction_id = :referenceTransactionId
          AND transaction_type = 'REVERSAL'
        """
    )
    abstract fun countReversalForTransactionSync(businessId: String, referenceTransactionId: String): Int

    @Query(
        """
        SELECT * FROM customer_deposit_transfers
        WHERE business_id = :businessId
        ORDER BY created_at DESC, id DESC
        LIMIT :limit
        """
    )
    abstract fun listTransfersByBusinessSync(businessId: String, limit: Int = 100): List<CustomerDepositTransferEntity>

    @Query(
        """
        SELECT * FROM customer_deposit_transfers
        WHERE business_id = :businessId
          AND id = :transferId
        LIMIT 1
        """
    )
    abstract fun getTransferByIdSync(businessId: String, transferId: String): CustomerDepositTransferEntity?

    @Query(
        """
        SELECT COALESCE(SUM(amount), 0)
        FROM customer_deposit_transactions
        WHERE business_id = :businessId
          AND source_order_id = :orderId
          AND transaction_type = 'PAYMENT'
          AND direction = 'OUT'
        """
    )
    abstract fun sumOrderPaymentsSync(businessId: String, orderId: String): Long
}
