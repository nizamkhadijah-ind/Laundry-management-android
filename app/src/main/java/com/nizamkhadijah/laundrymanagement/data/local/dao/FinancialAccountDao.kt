package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.FinancialAccountEntity
import kotlinx.coroutines.flow.Flow

/**
 * Tenant-scoped read DAO for D1 `financial_accounts` and posted D8 ledger balance aggregation.
 */
@Dao
abstract class FinancialAccountDao {

    @Query(
        """
        SELECT * FROM financial_accounts
        WHERE business_id = :businessId
          AND status = 'ACTIVE'
        ORDER BY is_default DESC, account_name ASC, id ASC
        """
    )
    abstract fun listActiveByBusinessSync(businessId: String): List<FinancialAccountEntity>

    @Query(
        """
        SELECT * FROM financial_accounts
        WHERE business_id = :businessId
          AND status = 'ACTIVE'
        ORDER BY is_default DESC, account_name ASC, id ASC
        """
    )
    abstract fun observeActiveByBusiness(businessId: String): Flow<List<FinancialAccountEntity>>

    @Query(
        """
        SELECT * FROM financial_accounts
        WHERE business_id = :businessId
          AND id = :accountId
        LIMIT 1
        """
    )
    abstract fun getByIdInBusinessSync(
        businessId: String,
        accountId: String
    ): FinancialAccountEntity?

    /**
     * Computes net posted account movement from append-only D8 `account_transactions`
     * joined with `POSTED` D7 `financial_transactions` so pending/reversed entries are excluded.
     */
    @Query(
        """
        SELECT COALESCE(
            SUM(
                CASE at.direction
                    WHEN 'IN' THEN at.amount
                    WHEN 'OUT' THEN -at.amount
                    ELSE 0
                END
            ),
            0
        )
        FROM account_transactions at
        INNER JOIN financial_transactions ft
            ON ft.business_id = at.business_id
           AND ft.id = at.financial_transaction_id
        WHERE at.business_id = :businessId
          AND at.financial_account_id = :accountId
          AND ft.status = 'POSTED'
        """
    )
    abstract fun computePostedLedgerDeltaSync(
        businessId: String,
        accountId: String
    ): Long
}
