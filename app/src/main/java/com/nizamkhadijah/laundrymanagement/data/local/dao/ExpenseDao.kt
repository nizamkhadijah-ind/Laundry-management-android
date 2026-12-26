package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.ExpenseCategoryEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ExpenseEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ExpensePaymentAllocationEntity
import com.nizamkhadijah.laundrymanagement.data.repository.DomainDFinanceDaoWriteAccess
import com.nizamkhadijah.laundrymanagement.data.repository.FinanceDaoWriteGuard

/**
 * Room DAO for D9 `expense_categories`, D10 `expenses`, and D11 `expense_payment_allocations`.
 */
@Dao
abstract class ExpenseDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun insertCategoryRawSync(entity: ExpenseCategoryEntity)

    @Query(
        """
        UPDATE expense_categories
        SET category_code = :categoryCode,
            category_name = :categoryName,
            description = :description,
            status = :status
        WHERE business_id = :businessId
          AND id = :categoryId
        """
    )
    protected abstract fun updateCategoryRawSync(
        businessId: String,
        categoryId: String,
        categoryCode: String,
        categoryName: String,
        description: String?,
        status: String
    ): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun insertExpenseRawSync(entity: ExpenseEntity)

    @Query(
        """
        UPDATE expenses
        SET category_id = :categoryId,
            description = :description,
            total_amount = :totalAmount,
            expense_date = :expenseDate,
            due_date = :dueDate,
            updated_at = :updatedAt
        WHERE business_id = :businessId
          AND id = :expenseId
        """
    )
    protected abstract fun updateExpenseRawSync(
        businessId: String,
        expenseId: String,
        categoryId: String,
        description: String,
        totalAmount: Long,
        expenseDate: Long,
        dueDate: Long?,
        updatedAt: Long
    ): Int

    @Query(
        """
        UPDATE expenses
        SET payment_status = :paymentStatus,
            updated_at = :updatedAt
        WHERE business_id = :businessId
          AND id = :expenseId
        """
    )
    protected abstract fun updateExpensePaymentStatusRawSync(
        businessId: String,
        expenseId: String,
        paymentStatus: String,
        updatedAt: Long
    ): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun insertAllocationRawSync(entity: ExpensePaymentAllocationEntity)

    @Query(
        """
        UPDATE expense_payment_allocations
        SET payment_status = 'CONFIRMED'
        WHERE business_id = :businessId
          AND id = :allocationId
          AND payment_status = 'PENDING'
        """
    )
    protected abstract fun markAllocationConfirmedRawSync(businessId: String, allocationId: String): Int

    @RepositoryOnlyFinanceDaoWrite
    @OptIn(RepositoryOnlyFinanceDaoWrite::class)
    internal fun insertCategorySync(access: DomainDFinanceDaoWriteAccess, entity: ExpenseCategoryEntity) {
        check(FinanceDaoWriteGuard.isAuthorized(access)) { "Unauthorized call to ExpenseDao.insertCategorySync." }
        insertCategoryRawSync(entity)
    }

    @RepositoryOnlyFinanceDaoWrite
    @OptIn(RepositoryOnlyFinanceDaoWrite::class)
    internal fun updateCategorySync(
        access: DomainDFinanceDaoWriteAccess,
        businessId: String,
        categoryId: String,
        categoryCode: String,
        categoryName: String,
        description: String?,
        status: String
    ): Int {
        check(FinanceDaoWriteGuard.isAuthorized(access)) { "Unauthorized call to ExpenseDao.updateCategorySync." }
        return updateCategoryRawSync(businessId, categoryId, categoryCode, categoryName, description, status)
    }

    @RepositoryOnlyFinanceDaoWrite
    @OptIn(RepositoryOnlyFinanceDaoWrite::class)
    internal fun insertExpenseSync(access: DomainDFinanceDaoWriteAccess, entity: ExpenseEntity) {
        check(FinanceDaoWriteGuard.isAuthorized(access)) { "Unauthorized call to ExpenseDao.insertExpenseSync." }
        insertExpenseRawSync(entity)
    }

    @RepositoryOnlyFinanceDaoWrite
    @OptIn(RepositoryOnlyFinanceDaoWrite::class)
    internal fun updateExpenseSync(
        access: DomainDFinanceDaoWriteAccess,
        businessId: String,
        expenseId: String,
        categoryId: String,
        description: String,
        totalAmount: Long,
        expenseDate: Long,
        dueDate: Long?,
        updatedAt: Long
    ): Int {
        check(FinanceDaoWriteGuard.isAuthorized(access)) { "Unauthorized call to ExpenseDao.updateExpenseSync." }
        return updateExpenseRawSync(businessId, expenseId, categoryId, description, totalAmount, expenseDate, dueDate, updatedAt)
    }

    @RepositoryOnlyFinanceDaoWrite
    @OptIn(RepositoryOnlyFinanceDaoWrite::class)
    internal fun updateExpensePaymentStatusSync(
        access: DomainDFinanceDaoWriteAccess,
        businessId: String,
        expenseId: String,
        paymentStatus: String,
        updatedAt: Long
    ): Int {
        check(FinanceDaoWriteGuard.isAuthorized(access)) { "Unauthorized call to ExpenseDao.updateExpensePaymentStatusSync." }
        return updateExpensePaymentStatusRawSync(businessId, expenseId, paymentStatus, updatedAt)
    }

    @RepositoryOnlyFinanceDaoWrite
    @OptIn(RepositoryOnlyFinanceDaoWrite::class)
    internal fun insertAllocationSync(
        access: DomainDFinanceDaoWriteAccess,
        entity: ExpensePaymentAllocationEntity
    ) {
        check(FinanceDaoWriteGuard.isAuthorized(access)) { "Unauthorized call to ExpenseDao.insertAllocationSync." }
        insertAllocationRawSync(entity)
    }

    @RepositoryOnlyFinanceDaoWrite
    @OptIn(RepositoryOnlyFinanceDaoWrite::class)
    internal fun markAllocationConfirmedSync(
        access: DomainDFinanceDaoWriteAccess,
        businessId: String,
        allocationId: String
    ): Int {
        check(FinanceDaoWriteGuard.isAuthorized(access)) { "Unauthorized call to ExpenseDao.markAllocationConfirmedSync." }
        return markAllocationConfirmedRawSync(businessId, allocationId)
    }

    @Query("SELECT * FROM expense_categories WHERE business_id = :businessId AND id = :categoryId LIMIT 1")
    abstract fun getCategoryByIdSync(businessId: String, categoryId: String): ExpenseCategoryEntity?

    @Query(
        """
        SELECT * FROM expense_categories
        WHERE business_id = :businessId
          AND category_code = :categoryCode
        LIMIT 1
        """
    )
    abstract fun getCategoryByCodeSync(businessId: String, categoryCode: String): ExpenseCategoryEntity?

    @Query(
        """
        SELECT * FROM expense_categories
        WHERE business_id = :businessId
        ORDER BY CASE WHEN status = 'ACTIVE' THEN 0 ELSE 1 END, category_name ASC, id ASC
        """
    )
    abstract fun listCategoriesByBusinessSync(businessId: String): List<ExpenseCategoryEntity>

    @Query("SELECT * FROM expenses WHERE business_id = :businessId AND id = :expenseId LIMIT 1")
    abstract fun getExpenseByIdSync(businessId: String, expenseId: String): ExpenseEntity?

    @Query(
        """
        SELECT * FROM expenses
        WHERE business_id = :businessId
          AND (:statusFilter IS NULL OR payment_status = :statusFilter)
        ORDER BY expense_date DESC, created_at DESC, id DESC
        LIMIT :limit OFFSET :offset
        """
    )
    abstract fun listExpensesByBusinessSync(
        businessId: String,
        statusFilter: String? = null,
        limit: Int = 100,
        offset: Int = 0
    ): List<ExpenseEntity>

    @Query(
        """
        SELECT * FROM expense_payment_allocations
        WHERE business_id = :businessId
          AND expense_id = :expenseId
        ORDER BY paid_at DESC, id DESC
        """
    )
    abstract fun listAllocationsByExpenseSync(businessId: String, expenseId: String): List<ExpensePaymentAllocationEntity>

    @Query(
        """
        SELECT COALESCE(SUM(paid_amount), 0)
        FROM expense_payment_allocations
        WHERE business_id = :businessId
          AND expense_id = :expenseId
          AND payment_status = 'CONFIRMED'
        """
    )
    abstract fun sumConfirmedPaidByExpenseSync(businessId: String, expenseId: String): Long

    @Query(
        """
        SELECT COALESCE(SUM(total_amount), 0)
        FROM expenses
        WHERE business_id = :businessId
          AND expense_date >= :startUtcMillis
          AND expense_date < :endUtcMillis
        """
    )
    abstract fun sumTotalInRangeSync(businessId: String, startUtcMillis: Long, endUtcMillis: Long): Long
}
