package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.AccountTransactionEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.FinancialAccountEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.FinancialTransactionEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.PaymentMethodEntity
import com.nizamkhadijah.laundrymanagement.data.repository.DomainDFinanceDaoWriteAccess
import com.nizamkhadijah.laundrymanagement.data.repository.FinanceDaoWriteGuard

/**
 * Room DAO for D1/D2 management writes and D7/D8 ledger posting & queries used by M5 finance
 * operations (refunds, expenses, transfers, adjustments, owner funding).
 */
@Dao
abstract class FinanceLedgerDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun insertAccountRawSync(entity: FinancialAccountEntity)

    @Query(
        """
        UPDATE financial_accounts
        SET is_default = 0,
            updated_at = :updatedAt
        WHERE business_id = :businessId
          AND is_default = 1
          AND status = 'ACTIVE'
        """
    )
    protected abstract fun clearDefaultActiveAccountRawSync(businessId: String, updatedAt: Long): Int

    @Query(
        """
        UPDATE financial_accounts
        SET account_name = :accountName,
            account_type = :accountType,
            provider_name = :providerName,
            account_number_masked = :accountNumberMasked,
            is_default = :isDefault,
            status = :status,
            updated_at = :updatedAt
        WHERE business_id = :businessId
          AND id = :accountId
        """
    )
    protected abstract fun updateAccountRawSync(
        businessId: String,
        accountId: String,
        accountName: String,
        accountType: String,
        providerName: String?,
        accountNumberMasked: String?,
        isDefault: Int,
        status: String,
        updatedAt: Long
    ): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun insertPaymentMethodRawSync(entity: PaymentMethodEntity)

    @Query(
        """
        UPDATE payment_methods
        SET method_name = :methodName,
            method_type = :methodType,
            requires_manual_confirmation = :requiresManualConfirmation,
            default_account_id = :defaultAccountId,
            status = :status,
            updated_at = :updatedAt
        WHERE business_id = :businessId
          AND id = :paymentMethodId
        """
    )
    protected abstract fun updatePaymentMethodRawSync(
        businessId: String,
        paymentMethodId: String,
        methodName: String,
        methodType: String,
        requiresManualConfirmation: Int,
        defaultAccountId: String?,
        status: String,
        updatedAt: Long
    ): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun insertFinancialTransactionRawSync(entity: FinancialTransactionEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun insertAccountTransactionRawSync(entity: AccountTransactionEntity)

    @RepositoryOnlyFinanceDaoWrite
    @OptIn(RepositoryOnlyFinanceDaoWrite::class)
    internal fun insertAccountSync(access: DomainDFinanceDaoWriteAccess, entity: FinancialAccountEntity) {
        check(FinanceDaoWriteGuard.isAuthorized(access)) { "Unauthorized call to FinanceLedgerDao.insertAccountSync." }
        insertAccountRawSync(entity)
    }

    @RepositoryOnlyFinanceDaoWrite
    @OptIn(RepositoryOnlyFinanceDaoWrite::class)
    internal fun clearDefaultActiveAccountSync(
        access: DomainDFinanceDaoWriteAccess,
        businessId: String,
        updatedAt: Long
    ): Int {
        check(FinanceDaoWriteGuard.isAuthorized(access)) { "Unauthorized call to FinanceLedgerDao.clearDefaultActiveAccountSync." }
        return clearDefaultActiveAccountRawSync(businessId, updatedAt)
    }

    @RepositoryOnlyFinanceDaoWrite
    @OptIn(RepositoryOnlyFinanceDaoWrite::class)
    internal fun updateAccountSync(
        access: DomainDFinanceDaoWriteAccess,
        businessId: String,
        accountId: String,
        accountName: String,
        accountType: String,
        providerName: String?,
        accountNumberMasked: String?,
        isDefault: Int,
        status: String,
        updatedAt: Long
    ): Int {
        check(FinanceDaoWriteGuard.isAuthorized(access)) { "Unauthorized call to FinanceLedgerDao.updateAccountSync." }
        return updateAccountRawSync(
            businessId, accountId, accountName, accountType, providerName, accountNumberMasked, isDefault, status, updatedAt
        )
    }

    @RepositoryOnlyFinanceDaoWrite
    @OptIn(RepositoryOnlyFinanceDaoWrite::class)
    internal fun insertPaymentMethodSync(access: DomainDFinanceDaoWriteAccess, entity: PaymentMethodEntity) {
        check(FinanceDaoWriteGuard.isAuthorized(access)) { "Unauthorized call to FinanceLedgerDao.insertPaymentMethodSync." }
        insertPaymentMethodRawSync(entity)
    }

    @RepositoryOnlyFinanceDaoWrite
    @OptIn(RepositoryOnlyFinanceDaoWrite::class)
    internal fun updatePaymentMethodSync(
        access: DomainDFinanceDaoWriteAccess,
        businessId: String,
        paymentMethodId: String,
        methodName: String,
        methodType: String,
        requiresManualConfirmation: Int,
        defaultAccountId: String?,
        status: String,
        updatedAt: Long
    ): Int {
        check(FinanceDaoWriteGuard.isAuthorized(access)) { "Unauthorized call to FinanceLedgerDao.updatePaymentMethodSync." }
        return updatePaymentMethodRawSync(
            businessId, paymentMethodId, methodName, methodType, requiresManualConfirmation, defaultAccountId, status, updatedAt
        )
    }

    @RepositoryOnlyFinanceDaoWrite
    @OptIn(RepositoryOnlyFinanceDaoWrite::class)
    internal fun insertFinancialTransactionSync(
        access: DomainDFinanceDaoWriteAccess,
        entity: FinancialTransactionEntity
    ) {
        check(FinanceDaoWriteGuard.isAuthorized(access)) { "Unauthorized call to FinanceLedgerDao.insertFinancialTransactionSync." }
        insertFinancialTransactionRawSync(entity)
    }

    @RepositoryOnlyFinanceDaoWrite
    @OptIn(RepositoryOnlyFinanceDaoWrite::class)
    internal fun insertAccountTransactionSync(
        access: DomainDFinanceDaoWriteAccess,
        entity: AccountTransactionEntity
    ) {
        check(FinanceDaoWriteGuard.isAuthorized(access)) { "Unauthorized call to FinanceLedgerDao.insertAccountTransactionSync." }
        insertAccountTransactionRawSync(entity)
    }

    @Query(
        """
        SELECT * FROM financial_accounts
        WHERE business_id = :businessId
        ORDER BY CASE WHEN status = 'ACTIVE' THEN 0 ELSE 1 END, is_default DESC, account_name ASC, id ASC
        """
    )
    abstract fun listAllAccountsByBusinessSync(businessId: String): List<FinancialAccountEntity>

    @Query(
        """
        SELECT * FROM financial_accounts
        WHERE business_id = :businessId
          AND account_code = :accountCode
        LIMIT 1
        """
    )
    abstract fun getAccountByCodeSync(businessId: String, accountCode: String): FinancialAccountEntity?

    @Query(
        """
        SELECT * FROM payment_methods
        WHERE business_id = :businessId
        ORDER BY CASE WHEN status = 'ACTIVE' THEN 0 ELSE 1 END,
                 CASE WHEN method_type = 'CASH' THEN 0 ELSE 1 END,
                 method_name ASC,
                 id ASC
        """
    )
    abstract fun listAllPaymentMethodsByBusinessSync(businessId: String): List<PaymentMethodEntity>

    @Query(
        """
        SELECT * FROM payment_methods
        WHERE business_id = :businessId
          AND method_code = :methodCode
        LIMIT 1
        """
    )
    abstract fun getPaymentMethodByCodeSync(businessId: String, methodCode: String): PaymentMethodEntity?

    @Query(
        """
        SELECT * FROM financial_transactions
        WHERE business_id = :businessId
          AND (:typeFilter IS NULL OR transaction_type = :typeFilter)
          AND (:statusFilter IS NULL OR status = :statusFilter)
        ORDER BY created_at DESC, id DESC
        LIMIT :limit OFFSET :offset
        """
    )
    abstract fun listFinancialTransactionsByBusinessSync(
        businessId: String,
        typeFilter: String? = null,
        statusFilter: String? = null,
        limit: Int = 100,
        offset: Int = 0
    ): List<FinancialTransactionEntity>

    @Query(
        """
        SELECT * FROM account_transactions
        WHERE business_id = :businessId
          AND (:accountId IS NULL OR financial_account_id = :accountId)
        ORDER BY created_at DESC, id DESC
        LIMIT :limit OFFSET :offset
        """
    )
    abstract fun listAccountTransactionsByBusinessSync(
        businessId: String,
        accountId: String? = null,
        limit: Int = 100,
        offset: Int = 0
    ): List<AccountTransactionEntity>

    @Query(
        """
        SELECT COALESCE(SUM(CASE at.direction WHEN 'IN' THEN at.amount WHEN 'OUT' THEN -at.amount ELSE 0 END), 0)
        FROM account_transactions at
        INNER JOIN financial_transactions ft
            ON ft.business_id = at.business_id
           AND ft.id = at.financial_transaction_id
        WHERE at.business_id = :businessId
          AND at.financial_account_id = :accountId
          AND ft.status = 'POSTED'
        """
    )
    abstract fun computePostedDeltaForAccountSync(businessId: String, accountId: String): Long

    @Query(
        """
        SELECT COUNT(*) FROM financial_transactions
        WHERE business_id = :businessId
          AND status = 'POSTED'
          AND id NOT IN (
              SELECT DISTINCT financial_transaction_id
              FROM account_transactions
              WHERE business_id = :businessId
          )
        """
    )
    abstract fun countPostedWithoutAccountLegsSync(businessId: String): Int

    @Query(
        """
        SELECT COUNT(*) FROM financial_transactions
        WHERE business_id = :businessId
          AND status = 'REVERSED'
        """
    )
    abstract fun countReversedTransactionsSync(businessId: String): Int
}
