package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerCreditEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerCreditTransactionEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.PaymentCreditAllocationEntity
import com.nizamkhadijah.laundrymanagement.data.repository.DomainDPaymentDaoWriteAccess
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentRepositoryImpl

/**
 * Room DAO for append-only D6 `payment_credit_allocations` and D19 `TOP_UP` ledger entries.
 *
 * Neither update nor delete operations are exposed anywhere in this DAO.
 */
@Dao
abstract class PaymentCreditAllocationDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun insertCreditTransactionRawSync(entity: CustomerCreditTransactionEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun insertAllocationRawSync(entity: PaymentCreditAllocationEntity)

    @RepositoryOnlyPaymentDaoWrite
    @OptIn(RepositoryOnlyPaymentDaoWrite::class)
    internal fun insertCreditTransactionSync(
        access: DomainDPaymentDaoWriteAccess,
        entity: CustomerCreditTransactionEntity
    ) {
        check(PaymentRepositoryImpl.isAuthorizedWriteAccess(access)) {
            "Unauthorized direct call to PaymentCreditAllocationDao.insertCreditTransactionSync."
        }
        insertCreditTransactionRawSync(entity)
    }

    @RepositoryOnlyPaymentDaoWrite
    @OptIn(RepositoryOnlyPaymentDaoWrite::class)
    internal fun insertAllocationSync(
        access: DomainDPaymentDaoWriteAccess,
        entity: PaymentCreditAllocationEntity
    ) {
        check(PaymentRepositoryImpl.isAuthorizedWriteAccess(access)) {
            "Unauthorized direct call to PaymentCreditAllocationDao.insertAllocationSync."
        }
        insertAllocationRawSync(entity)
    }

    @Query(
        """
        SELECT * FROM customer_credits
        WHERE business_id = :businessId
          AND id = :creditId
        LIMIT 1
        """
    )
    abstract fun getCreditByIdInBusinessSync(
        businessId: String,
        creditId: String
    ): CustomerCreditEntity?

    @Query(
        """
        SELECT * FROM payment_credit_allocations
        WHERE business_id = :businessId
          AND payment_id = :paymentId
        ORDER BY created_at ASC, id ASC
        """
    )
    abstract fun listByPaymentSync(
        businessId: String,
        paymentId: String
    ): List<PaymentCreditAllocationEntity>

    @Query(
        """
        SELECT * FROM customer_credit_transactions
        WHERE business_id = :businessId
          AND id = :transactionId
        LIMIT 1
        """
    )
    abstract fun getCreditTransactionByIdInBusinessSync(
        businessId: String,
        transactionId: String
    ): CustomerCreditTransactionEntity?

    @Query(
        """
        SELECT * FROM customer_credit_transactions
        WHERE business_id = :businessId
          AND source_payment_id = :paymentId
        ORDER BY created_at ASC, id ASC
        """
    )
    abstract fun listTopUpTransactionsByPaymentSync(
        businessId: String,
        paymentId: String
    ): List<CustomerCreditTransactionEntity>

    @Query(
        """
        SELECT COALESCE(SUM(allocated_amount), 0)
        FROM payment_credit_allocations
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
        FROM customer_credit_transactions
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
        FROM customer_credit_transactions
        WHERE business_id = :businessId
          AND credit_id = :creditId
        """
    )
    abstract fun computeCreditBalanceSync(
        businessId: String,
        creditId: String
    ): Long
}
