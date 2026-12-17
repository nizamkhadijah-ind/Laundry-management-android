package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerDepositEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerDepositTransactionEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.PaymentDepositAllocationEntity
import com.nizamkhadijah.laundrymanagement.data.repository.DomainDPaymentDaoWriteAccess
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentRepositoryImpl

/**
 * Room DAO for append-only D5 `payment_deposit_allocations` and D16 `TOP_UP` ledger entries.
 *
 * Neither update nor delete operations are exposed anywhere in this DAO.
 */
@Dao
abstract class PaymentDepositAllocationDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun insertDepositTransactionRawSync(entity: CustomerDepositTransactionEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun insertAllocationRawSync(entity: PaymentDepositAllocationEntity)

    @RepositoryOnlyPaymentDaoWrite
    @OptIn(RepositoryOnlyPaymentDaoWrite::class)
    internal fun insertDepositTransactionSync(
        access: DomainDPaymentDaoWriteAccess,
        entity: CustomerDepositTransactionEntity
    ) {
        check(PaymentRepositoryImpl.isAuthorizedWriteAccess(access)) {
            "Unauthorized direct call to PaymentDepositAllocationDao.insertDepositTransactionSync."
        }
        insertDepositTransactionRawSync(entity)
    }

    @RepositoryOnlyPaymentDaoWrite
    @OptIn(RepositoryOnlyPaymentDaoWrite::class)
    internal fun insertAllocationSync(
        access: DomainDPaymentDaoWriteAccess,
        entity: PaymentDepositAllocationEntity
    ) {
        check(PaymentRepositoryImpl.isAuthorizedWriteAccess(access)) {
            "Unauthorized direct call to PaymentDepositAllocationDao.insertAllocationSync."
        }
        insertAllocationRawSync(entity)
    }

    @Query(
        """
        SELECT * FROM customer_deposits
        WHERE business_id = :businessId
          AND id = :depositId
        LIMIT 1
        """
    )
    abstract fun getDepositByIdInBusinessSync(
        businessId: String,
        depositId: String
    ): CustomerDepositEntity?

    @Query(
        """
        SELECT * FROM payment_deposit_allocations
        WHERE business_id = :businessId
          AND payment_id = :paymentId
        ORDER BY created_at ASC, id ASC
        """
    )
    abstract fun listByPaymentSync(
        businessId: String,
        paymentId: String
    ): List<PaymentDepositAllocationEntity>

    @Query(
        """
        SELECT * FROM customer_deposit_transactions
        WHERE business_id = :businessId
          AND id = :transactionId
        LIMIT 1
        """
    )
    abstract fun getDepositTransactionByIdInBusinessSync(
        businessId: String,
        transactionId: String
    ): CustomerDepositTransactionEntity?

    @Query(
        """
        SELECT * FROM customer_deposit_transactions
        WHERE business_id = :businessId
          AND source_payment_id = :paymentId
        ORDER BY created_at ASC, id ASC
        """
    )
    abstract fun listTopUpTransactionsByPaymentSync(
        businessId: String,
        paymentId: String
    ): List<CustomerDepositTransactionEntity>

    @Query(
        """
        SELECT COALESCE(SUM(allocated_amount), 0)
        FROM payment_deposit_allocations
        WHERE business_id = :businessId
          AND payment_id = :paymentId
        """
    )
    abstract fun sumAllocatedForPaymentSync(
        businessId: String,
        paymentId: String
    ): Long

    @Query(
        """
        SELECT COUNT(*)
        FROM customer_deposit_transactions
        WHERE business_id = :businessId
          AND settlement_id = :settlementId
          AND transaction_type = 'PAYMENT'
          AND direction = 'OUT'
        """
    )
    abstract fun countPaymentOutInSettlementSync(
        businessId: String,
        settlementId: String
    ): Int

    @Query(
        """
        SELECT COALESCE(
            SUM(
                CASE direction
                    WHEN 'IN' THEN amount
                    WHEN 'OUT' THEN -amount
                    ELSE 0
                END
            ),
            0
        )
        FROM customer_deposit_transactions
        WHERE business_id = :businessId
          AND deposit_id = :depositId
        """
    )
    abstract fun computeDepositBalanceSync(
        businessId: String,
        depositId: String
    ): Long
}
