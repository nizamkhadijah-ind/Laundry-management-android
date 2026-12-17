package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.PaymentMethodEntity
import kotlinx.coroutines.flow.Flow

/**
 * Tenant-scoped read DAO for D2 `payment_methods`.
 */
@Dao
abstract class PaymentMethodDao {

    @Query(
        """
        SELECT * FROM payment_methods
        WHERE business_id = :businessId
          AND status = 'ACTIVE'
        ORDER BY CASE WHEN method_type = 'CASH' THEN 0 ELSE 1 END, method_name ASC, id ASC
        """
    )
    abstract fun listActiveByBusinessSync(businessId: String): List<PaymentMethodEntity>

    @Query(
        """
        SELECT * FROM payment_methods
        WHERE business_id = :businessId
          AND status = 'ACTIVE'
        ORDER BY CASE WHEN method_type = 'CASH' THEN 0 ELSE 1 END, method_name ASC, id ASC
        """
    )
    abstract fun observeActiveByBusiness(businessId: String): Flow<List<PaymentMethodEntity>>

    @Query(
        """
        SELECT * FROM payment_methods
        WHERE business_id = :businessId
          AND id = :paymentMethodId
        LIMIT 1
        """
    )
    abstract fun getByIdInBusinessSync(
        businessId: String,
        paymentMethodId: String
    ): PaymentMethodEntity?
}
