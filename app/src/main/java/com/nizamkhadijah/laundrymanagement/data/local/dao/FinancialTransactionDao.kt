package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.FinancialTransactionEntity
import com.nizamkhadijah.laundrymanagement.data.repository.DomainDPaymentDaoWriteAccess
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentRepositoryImpl

/**
 * Room DAO for D7 `financial_transactions` (insert and tenant-scoped read only;
 * no update or delete methods are exposed in M5-PAY-02).
 */
@Dao
abstract class FinancialTransactionDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun insertRawSync(entity: FinancialTransactionEntity)

    @Query(
        """
        UPDATE financial_transactions
        SET status = 'REVERSED'
        WHERE business_id = :businessId
          AND id = :financialTransactionId
          AND status = 'POSTED'
        """
    )
    protected abstract fun markReversedRawSync(
        businessId: String,
        financialTransactionId: String
    ): Int

    @RepositoryOnlyPaymentDaoWrite
    @OptIn(RepositoryOnlyPaymentDaoWrite::class)
    internal fun insertSync(
        access: DomainDPaymentDaoWriteAccess,
        entity: FinancialTransactionEntity
    ) {
        check(PaymentRepositoryImpl.isAuthorizedWriteAccess(access)) {
            "Unauthorized direct call to FinancialTransactionDao.insertSync."
        }
        insertRawSync(entity)
    }

    @RepositoryOnlyPaymentDaoWrite
    @OptIn(RepositoryOnlyPaymentDaoWrite::class)
    internal fun markReversedSync(
        access: DomainDPaymentDaoWriteAccess,
        businessId: String,
        financialTransactionId: String
    ): Int {
        check(PaymentRepositoryImpl.isAuthorizedWriteAccess(access)) {
            "Unauthorized direct call to FinancialTransactionDao.markReversedSync."
        }
        return markReversedRawSync(
            businessId = businessId,
            financialTransactionId = financialTransactionId
        )
    }

    @Query(
        """
        SELECT * FROM financial_transactions
        WHERE business_id = :businessId
          AND id = :financialTransactionId
        LIMIT 1
        """
    )
    abstract fun getByIdInBusinessSync(
        businessId: String,
        financialTransactionId: String
    ): FinancialTransactionEntity?

    @Query(
        """
        SELECT * FROM financial_transactions
        WHERE business_id = :businessId
          AND payment_id = :paymentId
        LIMIT 1
        """
    )
    abstract fun getByPaymentIdSync(
        businessId: String,
        paymentId: String
    ): FinancialTransactionEntity?

    @Query(
        """
        SELECT * FROM financial_transactions
        WHERE business_id = :businessId
          AND idempotency_key = :idempotencyKey
        LIMIT 1
        """
    )
    abstract fun getByIdempotencyKeySync(
        businessId: String,
        idempotencyKey: String
    ): FinancialTransactionEntity?

    @Query(
        """
        SELECT COUNT(*) FROM financial_transactions
        WHERE business_id = :businessId
          AND payment_id = :paymentId
          AND transaction_type = 'PAYMENT'
          AND status = 'POSTED'
        """
    )
    abstract fun countPostedByPaymentSync(
        businessId: String,
        paymentId: String
    ): Int
}
