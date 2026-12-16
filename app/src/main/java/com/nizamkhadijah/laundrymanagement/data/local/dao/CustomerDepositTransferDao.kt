package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerDepositEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerDepositTransferEntity
import com.nizamkhadijah.laundrymanagement.data.repository.CustomerDepositTransferRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.D17CustomerDepositTransferDaoWriteAccess

/**
 * Room DAO for D17 `customer_deposit_transfers` and tenant-scoped D15 `customer_deposits`
 * prerequisite lookups.
 *
 * Raw `@Insert` is `protected`, and repository mutations require BOTH
 * `@OptIn(RepositoryOnlyCustomerDepositTransferDaoWrite::class)` and the package-sealed
 * [D17CustomerDepositTransferDaoWriteAccess] witness owned privately by
 * [CustomerDepositTransferRepositoryImpl].
 */
@Dao
abstract class CustomerDepositTransferDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun insertRawSync(entity: CustomerDepositTransferEntity)

    @RepositoryOnlyCustomerDepositTransferDaoWrite
    @OptIn(RepositoryOnlyCustomerDepositTransferDaoWrite::class)
    internal fun insertSync(
        access: D17CustomerDepositTransferDaoWriteAccess,
        entity: CustomerDepositTransferEntity
    ) {
        check(CustomerDepositTransferRepositoryImpl.isAuthorizedWriteAccess(access)) {
            "Unauthorized direct call to CustomerDepositTransferDao.insertSync."
        }
        insertRawSync(entity)
    }

    @Query(
        """
        SELECT * FROM customer_deposit_transfers
        WHERE business_id = :businessId
          AND id = :transferId
        LIMIT 1
        """
    )
    abstract fun getByIdInBusinessSync(
        businessId: String,
        transferId: String
    ): CustomerDepositTransferEntity?

    @Query(
        """
        SELECT * FROM customer_deposit_transfers
        WHERE business_id = :businessId
          AND idempotency_key = :idempotencyKey
        LIMIT 1
        """
    )
    abstract fun getByIdempotencyKeySync(
        businessId: String,
        idempotencyKey: String
    ): CustomerDepositTransferEntity?

    @Query(
        """
        SELECT * FROM customer_deposit_transfers
        WHERE business_id = :businessId
          AND transfer_number = :transferNumber
        LIMIT 1
        """
    )
    abstract fun getByTransferNumberSync(
        businessId: String,
        transferNumber: String
    ): CustomerDepositTransferEntity?

    @Query(
        """
        SELECT * FROM customer_deposit_transfers
        WHERE business_id = :businessId
        ORDER BY created_at ASC, id ASC
        """
    )
    abstract fun listByBusinessSync(businessId: String): List<CustomerDepositTransferEntity>

    @Query(
        """
        SELECT COUNT(*) FROM customer_deposit_transfers
        WHERE business_id = :businessId
        """
    )
    abstract fun countByBusinessSync(businessId: String): Int

    @Query(
        """
        SELECT * FROM customer_deposits
        WHERE business_id = :businessId
          AND id = :depositId
        LIMIT 1
        """
    )
    abstract fun getCustomerDepositByIdSync(
        businessId: String,
        depositId: String
    ): CustomerDepositEntity?
}
