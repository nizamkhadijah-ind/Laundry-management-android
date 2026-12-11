package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserPermissionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface UserPermissionDao {

    @Query("SELECT * FROM businesses WHERE id = :businessId LIMIT 1")
    suspend fun getBusinessById(businessId: String): BusinessEntity?

    @Query("SELECT * FROM businesses WHERE id = :businessId LIMIT 1")
    fun getBusinessByIdSync(businessId: String): BusinessEntity?

    @Query(
        "SELECT * FROM user_permissions WHERE business_id = :businessId AND user_id = :userId AND permission_code = :permissionCode LIMIT 1"
    )
    suspend fun getPermission(
        businessId: String,
        userId: String,
        permissionCode: String
    ): UserPermissionEntity?

    @Query(
        "SELECT * FROM user_permissions WHERE business_id = :businessId AND user_id = :userId AND permission_code = :permissionCode LIMIT 1"
    )
    fun getPermissionSync(
        businessId: String,
        userId: String,
        permissionCode: String
    ): UserPermissionEntity?

    @Query(
        "SELECT * FROM user_permissions WHERE business_id = :businessId AND user_id = :userId ORDER BY permission_code ASC"
    )
    suspend fun getPermissionsForUser(
        businessId: String,
        userId: String
    ): List<UserPermissionEntity>

    @Query(
        "SELECT * FROM user_permissions WHERE business_id = :businessId AND user_id = :userId ORDER BY permission_code ASC"
    )
    fun getPermissionsForUserSync(
        businessId: String,
        userId: String
    ): List<UserPermissionEntity>

    @Query(
        "SELECT * FROM user_permissions WHERE business_id = :businessId AND user_id = :userId ORDER BY permission_code ASC"
    )
    fun observePermissionsForUser(
        businessId: String,
        userId: String
    ): Flow<List<UserPermissionEntity>>

    @Query("SELECT COUNT(*) FROM user_permissions")
    suspend fun countAll(): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: UserPermissionEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insertSync(entity: UserPermissionEntity)

    @Query(
        """
        UPDATE user_permissions
        SET is_allowed = :isAllowed, updated_at = :updatedAt
        WHERE business_id = :businessId
          AND user_id = :userId
          AND permission_code = :permissionCode
        """
    )
    suspend fun updatePermissionStatus(
        businessId: String,
        userId: String,
        permissionCode: String,
        isAllowed: Int,
        updatedAt: Long
    ): Int

    @Query(
        """
        UPDATE user_permissions
        SET is_allowed = :isAllowed, updated_at = :updatedAt
        WHERE business_id = :businessId
          AND user_id = :userId
          AND permission_code = :permissionCode
        """
    )
    fun updatePermissionStatusSync(
        businessId: String,
        userId: String,
        permissionCode: String,
        isAllowed: Int,
        updatedAt: Long
    ): Int

    @Transaction
    suspend fun upsertPermissionAtomically(
        id: String,
        businessId: String,
        userId: String,
        permissionCode: String,
        isAllowed: Int,
        nowUtcMillis: Long
    ): UserPermissionEntity {
        val updatedRows = updatePermissionStatus(
            businessId = businessId,
            userId = userId,
            permissionCode = permissionCode,
            isAllowed = isAllowed,
            updatedAt = nowUtcMillis
        )
        if (updatedRows > 0) {
            return getPermission(
                businessId = businessId,
                userId = userId,
                permissionCode = permissionCode
            ) ?: error("Record izin gagal dibaca setelah pembaruan atomik")
        }

        val inserted = UserPermissionEntity(
            id = id,
            businessId = businessId,
            userId = userId,
            permissionCode = permissionCode,
            isAllowed = isAllowed,
            createdAt = nowUtcMillis,
            updatedAt = nowUtcMillis
        )
        insert(inserted)
        return inserted
    }

    @Transaction
    fun upsertPermissionAtomicallySync(
        id: String,
        businessId: String,
        userId: String,
        permissionCode: String,
        isAllowed: Int,
        nowUtcMillis: Long
    ): UserPermissionEntity {
        val updatedRows = updatePermissionStatusSync(
            businessId = businessId,
            userId = userId,
            permissionCode = permissionCode,
            isAllowed = isAllowed,
            updatedAt = nowUtcMillis
        )
        if (updatedRows > 0) {
            return getPermissionSync(
                businessId = businessId,
                userId = userId,
                permissionCode = permissionCode
            ) ?: error("Record izin gagal dibaca setelah pembaruan atomik")
        }

        val inserted = UserPermissionEntity(
            id = id,
            businessId = businessId,
            userId = userId,
            permissionCode = permissionCode,
            isAllowed = isAllowed,
            createdAt = nowUtcMillis,
            updatedAt = nowUtcMillis
        )
        insertSync(inserted)
        return inserted
    }
}
