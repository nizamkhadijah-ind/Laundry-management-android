package com.nizamkhadijah.laundrymanagement.data.repository

import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCheckResult
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionListResult
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.UserPermission
import kotlinx.coroutines.flow.Flow

interface UserPermissionRepository {

    suspend fun checkPermission(
        businessId: String,
        userId: String,
        permissionCode: PermissionCode
    ): PermissionCheckResult

    suspend fun checkPermission(
        businessId: String,
        userId: String,
        rawPermissionCode: String
    ): PermissionCheckResult

    suspend fun setPermission(
        actorUserId: String,
        businessId: String,
        targetUserId: String,
        permissionCode: PermissionCode,
        isAllowed: Boolean
    ): PermissionMutationResult

    suspend fun setPermission(
        actorUserId: String,
        businessId: String,
        targetUserId: String,
        rawPermissionCode: String,
        isAllowed: Boolean
    ): PermissionMutationResult

    suspend fun revokePermission(
        actorUserId: String,
        businessId: String,
        targetUserId: String,
        permissionCode: PermissionCode
    ): PermissionMutationResult

    suspend fun revokePermission(
        actorUserId: String,
        businessId: String,
        targetUserId: String,
        rawPermissionCode: String
    ): PermissionMutationResult

    suspend fun getPermissionsForUser(
        businessId: String,
        userId: String
    ): PermissionListResult

    fun observePermissionsForUser(
        businessId: String,
        userId: String
    ): Flow<List<UserPermission>>
}
