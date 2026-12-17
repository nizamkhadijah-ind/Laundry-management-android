package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.AccountTransactionEntity
import com.nizamkhadijah.laundrymanagement.data.repository.DomainDPaymentDaoWriteAccess
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentRepositoryImpl

/**
 * Append-only Room DAO for D8 `account_transactions`.
 *
 * Strictly exposes insert and tenant-scoped read queries; NO update or delete methods exist.
 */
@Dao
abstract class AccountTransactionDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun insertRawSync(entity: AccountTransactionEntity)

    @RepositoryOnlyPaymentDaoWrite
    @OptIn(RepositoryOnlyPaymentDaoWrite::class)
    internal fun insertSync(
        access: DomainDPaymentDaoWriteAccess,
        entity: AccountTransactionEntity
    ) {
        check(PaymentRepositoryImpl.isAuthorizedWriteAccess(access)) {
            "Unauthorized direct call to AccountTransactionDao.insertSync."
        }
        insertRawSync(entity)
    }

    @Query(
        """
        SELECT * FROM account_transactions
        WHERE business_id = :businessId
          AND id = :accountTransactionId
        LIMIT 1
        """
    )
    abstract fun getByIdInBusinessSync(
        businessId: String,
        accountTransactionId: String
    ): AccountTransactionEntity?

    @Query(
        """
        SELECT * FROM account_transactions
        WHERE business_id = :businessId
          AND financial_transaction_id = :financialTransactionId
        ORDER BY created_at ASC, id ASC
        """
    )
    abstract fun listByFinancialTransactionSync(
        businessId: String,
        financialTransactionId: String
    ): List<AccountTransactionEntity>

    @Query(
        """
        SELECT COUNT(*)
        FROM account_transactions at
        INNER JOIN financial_transactions ft
            ON ft.business_id = at.business_id
           AND ft.id = at.financial_transaction_id
        WHERE ft.business_id = :businessId
          AND ft.payment_id = :paymentId
          AND ft.status = 'POSTED'
        """
    )
    abstract fun countPostedForPaymentSync(
        businessId: String,
        paymentId: String
    ): Int

    @Query(
        """
        SELECT * FROM account_transactions
        WHERE business_id = :businessId
          AND financial_account_id = :financialAccountId
        ORDER BY created_at DESC, id DESC
        LIMIT :limit OFFSET :offset
        """
    )
    abstract fun listByAccountPaginatedSync(
        businessId: String,
        financialAccountId: String,
        limit: Int,
        offset: Int
    ): List<AccountTransactionEntity>
}
