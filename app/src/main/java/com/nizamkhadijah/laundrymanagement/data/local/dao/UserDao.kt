package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import kotlinx.coroutines.flow.Flow

sealed interface CreateInitialOwnerDaoOutcome {
    data class Created(val user: UserEntity) : CreateInitialOwnerDaoOutcome
    data object PrimaryBusinessNotFound : CreateInitialOwnerDaoOutcome
    data object OwnerAlreadyExists : CreateInitialOwnerDaoOutcome
}

@Dao
interface UserDao {

    @Query("SELECT * FROM businesses ORDER BY created_at ASC LIMIT 1")
    suspend fun getPrimaryBusinessForOwnerSetup(): BusinessEntity?

    @Query("SELECT * FROM users WHERE id = :userId LIMIT 1")
    suspend fun getUserById(userId: String): UserEntity?

    @Query("SELECT * FROM users WHERE id = :userId LIMIT 1")
    fun getUserByIdSync(userId: String): UserEntity?

    @Query("SELECT * FROM users WHERE business_id = :businessId AND role = :role ORDER BY created_at ASC")
    suspend fun getUsersByRole(businessId: String, role: String): List<UserEntity>

    @Query("SELECT * FROM users WHERE business_id = :businessId AND role = :role AND status = :status ORDER BY created_at ASC")
    suspend fun getUsersByRoleAndStatus(businessId: String, role: String, status: String): List<UserEntity>

    @Query("SELECT * FROM users WHERE business_id = :businessId AND status = 'ACTIVE' ORDER BY created_at ASC")
    suspend fun getActiveUsersByBusiness(businessId: String): List<UserEntity>

    @Query("SELECT * FROM users WHERE business_id = :businessId AND status = 'ACTIVE' ORDER BY created_at ASC")
    fun getActiveUsersByBusinessSync(businessId: String): List<UserEntity>

    @Query("SELECT * FROM users WHERE business_id = :businessId ORDER BY created_at ASC")
    fun observeUsersByBusiness(businessId: String): Flow<List<UserEntity>>

    @Query("SELECT * FROM users WHERE business_id = :businessId AND role = 'EMPLOYEE' ORDER BY created_at DESC, display_name ASC")
    suspend fun getEmployeesByBusiness(businessId: String): List<UserEntity>

    @Query("SELECT * FROM users WHERE business_id = :businessId AND role = 'EMPLOYEE' ORDER BY created_at DESC, display_name ASC")
    fun observeEmployeesByBusiness(businessId: String): Flow<List<UserEntity>>

    @Query("SELECT COUNT(*) FROM users WHERE business_id = :businessId AND role = :role")
    suspend fun countUsersByRole(businessId: String, role: String): Int

    @Query("SELECT COUNT(*) FROM users WHERE business_id = :businessId AND role = :role")
    fun countUsersByRoleSync(businessId: String, role: String): Int

    @Query("SELECT COUNT(*) FROM users WHERE business_id = :businessId AND role = :role AND status = :status")
    suspend fun countUsersByRoleAndStatus(businessId: String, role: String, status: String): Int

    @Query("SELECT COUNT(*) FROM users WHERE business_id = :businessId AND role = :role AND status = :status")
    fun countUsersByRoleAndStatusSync(businessId: String, role: String, status: String): Int

    @Query("SELECT COUNT(*) FROM users")
    suspend fun countAll(): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(user: UserEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insertSync(user: UserEntity)

    @Query("UPDATE users SET last_login_at = :lastLoginAt WHERE id = :userId AND business_id = :businessId")
    fun updateLastLoginAtSync(userId: String, businessId: String, lastLoginAt: Long): Int

    @Query(
        """
        UPDATE users
        SET pin_hash = :pinHash,
            pin_salt = :pinSalt,
            must_change_pin = 0
        WHERE id = :userId
          AND business_id = :businessId
          AND status = 'ACTIVE'
          AND must_change_pin = 1
        """
    )
    fun updatePinAndClearMustChangeSync(
        userId: String,
        businessId: String,
        pinHash: String,
        pinSalt: String
    ): Int

    @Query(
        """
        UPDATE users
        SET status = :status
        WHERE id = :userId
          AND business_id = :businessId
          AND role = 'EMPLOYEE'
        """
    )
    fun updateEmployeeStatusSync(
        userId: String,
        businessId: String,
        status: String
    ): Int

    @Query(
        """
        UPDATE users
        SET display_name = :displayName,
            phone = :phone
        WHERE id = :userId
          AND business_id = :businessId
          AND role = 'EMPLOYEE'
        """
    )
    fun updateEmployeeProfileSync(
        userId: String,
        businessId: String,
        displayName: String,
        phone: String?
    ): Int

    @Query(
        """
        UPDATE users
        SET pin_hash = :pinHash,
            pin_salt = :pinSalt,
            must_change_pin = 1
        WHERE id = :userId
          AND business_id = :businessId
          AND role = 'EMPLOYEE'
        """
    )
    fun resetEmployeePinSync(
        userId: String,
        businessId: String,
        pinHash: String,
        pinSalt: String
    ): Int

    @Transaction
    suspend fun createInitialOwnerIfAbsent(
        userId: String,
        pinHash: String,
        pinSalt: String,
        createdAtUtcMillis: Long
    ): CreateInitialOwnerDaoOutcome {
        val primaryBusiness = getPrimaryBusinessForOwnerSetup()
            ?: return CreateInitialOwnerDaoOutcome.PrimaryBusinessNotFound

        if (countUsersByRoleAndStatus(primaryBusiness.id, UserRole.OWNER.name, UserStatus.ACTIVE.name) > 0) {
            return CreateInitialOwnerDaoOutcome.OwnerAlreadyExists
        }

        val ownerEntity = UserEntity(
            id = userId,
            businessId = primaryBusiness.id,
            displayName = primaryBusiness.ownerName,
            phone = primaryBusiness.ownerPhone,
            pinHash = pinHash,
            pinSalt = pinSalt,
            role = UserRole.OWNER.name,
            status = UserStatus.ACTIVE.name,
            createdAt = createdAtUtcMillis,
            lastLoginAt = null,
            mustChangePin = 0
        )
        insert(ownerEntity)
        return CreateInitialOwnerDaoOutcome.Created(ownerEntity)
    }
}
