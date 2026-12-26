package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.ReceivableEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ReceivableWriteOffEntity
import com.nizamkhadijah.laundrymanagement.data.repository.DomainDFinanceDaoWriteAccess
import com.nizamkhadijah.laundrymanagement.data.repository.FinanceDaoWriteGuard

/**
 * Room DAO for D13 `receivables` and D14 `receivable_write_offs`.
 * `ReceivableReadDao` remains untouched for M6-03 compatibility.
 */
@Dao
abstract class ReceivableDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun insertReceivableRawSync(entity: ReceivableEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun insertWriteOffRawSync(entity: ReceivableWriteOffEntity)

    @Query(
        """
        UPDATE receivables
        SET outstanding_amount = :outstandingAmount,
            due_date = :dueDate,
            status = :status,
            updated_at = :updatedAt
        WHERE business_id = :businessId
          AND id = :receivableId
        """
    )
    protected abstract fun updateReceivableStateRawSync(
        businessId: String,
        receivableId: String,
        outstandingAmount: Long,
        dueDate: Long?,
        status: String,
        updatedAt: Long
    ): Int

    @RepositoryOnlyFinanceDaoWrite
    @OptIn(RepositoryOnlyFinanceDaoWrite::class)
    internal fun insertReceivableSync(access: DomainDFinanceDaoWriteAccess, entity: ReceivableEntity) {
        check(FinanceDaoWriteGuard.isAuthorized(access)) { "Unauthorized call to ReceivableDao.insertReceivableSync." }
        insertReceivableRawSync(entity)
    }

    @RepositoryOnlyFinanceDaoWrite
    @OptIn(RepositoryOnlyFinanceDaoWrite::class)
    internal fun insertWriteOffSync(access: DomainDFinanceDaoWriteAccess, entity: ReceivableWriteOffEntity) {
        check(FinanceDaoWriteGuard.isAuthorized(access)) { "Unauthorized call to ReceivableDao.insertWriteOffSync." }
        insertWriteOffRawSync(entity)
    }

    @RepositoryOnlyFinanceDaoWrite
    @OptIn(RepositoryOnlyFinanceDaoWrite::class)
    internal fun updateReceivableStateSync(
        access: DomainDFinanceDaoWriteAccess,
        businessId: String,
        receivableId: String,
        outstandingAmount: Long,
        dueDate: Long?,
        status: String,
        updatedAt: Long
    ): Int {
        check(FinanceDaoWriteGuard.isAuthorized(access)) { "Unauthorized call to ReceivableDao.updateReceivableStateSync." }
        return updateReceivableStateRawSync(businessId, receivableId, outstandingAmount, dueDate, status, updatedAt)
    }

    @Query("SELECT * FROM receivables WHERE business_id = :businessId AND id = :receivableId LIMIT 1")
    abstract fun getByIdInBusinessSync(businessId: String, receivableId: String): ReceivableEntity?

    @Query(
        """
        SELECT * FROM receivables
        WHERE business_id = :businessId
          AND order_id = :orderId
        ORDER BY created_at DESC, id DESC
        LIMIT 1
        """
    )
    abstract fun getLatestByOrderSync(businessId: String, orderId: String): ReceivableEntity?

    @Query(
        """
        SELECT * FROM receivables
        WHERE business_id = :businessId
          AND (:statusFilter IS NULL OR status = :statusFilter)
          AND (:customerId IS NULL OR customer_id = :customerId)
        ORDER BY CASE WHEN status IN ('OPEN', 'PARTIAL') THEN 0 ELSE 1 END,
                 CASE WHEN due_date IS NULL THEN 1 ELSE 0 END,
                 due_date ASC,
                 created_at DESC,
                 id DESC
        LIMIT :limit OFFSET :offset
        """
    )
    abstract fun listByBusinessSync(
        businessId: String,
        statusFilter: String? = null,
        customerId: String? = null,
        limit: Int = 100,
        offset: Int = 0
    ): List<ReceivableEntity>

    @Query(
        """
        SELECT COALESCE(SUM(outstanding_amount), 0)
        FROM receivables
        WHERE business_id = :businessId
          AND customer_id = :customerId
          AND status IN ('OPEN', 'PARTIAL')
        """
    )
    abstract fun sumOpenOutstandingByCustomerSync(businessId: String, customerId: String): Long

    @Query(
        """
        SELECT COALESCE(SUM(outstanding_amount), 0)
        FROM receivables
        WHERE business_id = :businessId
          AND status IN ('OPEN', 'PARTIAL')
        """
    )
    abstract fun sumOpenOutstandingByBusinessSync(businessId: String): Long

    @Query(
        """
        SELECT * FROM receivable_write_offs
        WHERE business_id = :businessId
          AND receivable_id = :receivableId
        ORDER BY created_at DESC, id DESC
        """
    )
    abstract fun listWriteOffsByReceivableSync(businessId: String, receivableId: String): List<ReceivableWriteOffEntity>

    @Query(
        """
        SELECT COALESCE(SUM(amount), 0)
        FROM receivable_write_offs
        WHERE business_id = :businessId
          AND receivable_id = :receivableId
        """
    )
    abstract fun sumWriteOffsByReceivableSync(businessId: String, receivableId: String): Long
}
