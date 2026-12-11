package com.nizamkhadijah.laundrymanagement.domain.model

enum class PermissionCode {
    ORDER_CREATE,
    ORDER_EDIT,
    ORDER_CANCEL,
    PAYMENT_RECEIVE,
    PAYMENT_REFUND_REQUEST,
    CUSTOMER_VIEW,
    INVENTORY_ADJUST,
    REPORT_VIEW,
    SETTINGS_MANAGE;

    companion object {
        fun fromCodeOrNull(rawCode: String): PermissionCode? {
            val normalized = rawCode.trim()
            if (normalized.isEmpty()) return null
            return entries.firstOrNull { it.name == normalized }
        }

        fun fromStorage(value: String): PermissionCode {
            return entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Kode izin tidak dikenali: $value")
        }
    }
}

data class UserPermission(
    val id: String,
    val businessId: String,
    val userId: String,
    val permissionCode: PermissionCode,
    val isAllowed: Boolean,
    val createdAt: Long,
    val updatedAt: Long
)

enum class PermissionDenyReason {
    UNKNOWN_PERMISSION_CODE,
    INVALID_TENANT_OR_USER_ID,
    USER_NOT_FOUND,
    BUSINESS_MISMATCH,
    USER_INACTIVE,
    PERMISSION_NOT_GRANTED,
    PERMISSION_EXPLICITLY_DENIED,
    UNRECOGNIZED_STORAGE_STATE
}

sealed interface PermissionCheckResult {
    val isAllowed: Boolean
        get() = this is Allowed

    data class Allowed(
        val permissionCode: PermissionCode,
        val grantedByRole: UserRole
    ) : PermissionCheckResult

    data class Denied(
        val reason: PermissionDenyReason
    ) : PermissionCheckResult

    data class DatabaseError(
        val message: String,
        val cause: Throwable? = null
    ) : PermissionCheckResult
}

sealed interface PermissionMutationResult {
    data class Updated(val permission: UserPermission) : PermissionMutationResult
    data class Revoked(val permission: UserPermission?) : PermissionMutationResult
    data object UnknownPermissionCode : PermissionMutationResult
    data object InvalidInput : PermissionMutationResult
    data object UnauthenticatedSession : PermissionMutationResult
    data object InvalidSession : PermissionMutationResult
    data object ActorNotFound : PermissionMutationResult
    data object ActorNotActiveOwner : PermissionMutationResult
    data object SelfGrantForbidden : PermissionMutationResult
    data object TargetUserNotFound : PermissionMutationResult
    data object TargetUserInactive : PermissionMutationResult
    data object TargetNotEmployee : PermissionMutationResult
    data object TenantMismatch : PermissionMutationResult
    data class DatabaseError(
        val message: String,
        val cause: Throwable? = null
    ) : PermissionMutationResult
}

sealed interface PermissionListResult {
    data class Success(val permissions: List<UserPermission>) : PermissionListResult
    data object InvalidInput : PermissionListResult
    data object UnauthenticatedSession : PermissionListResult
    data object InvalidSession : PermissionListResult
    data object ActorNotActiveOwner : PermissionListResult
    data object UserNotFound : PermissionListResult
    data object TenantMismatch : PermissionListResult
    data class DatabaseError(
        val message: String,
        val cause: Throwable? = null
    ) : PermissionListResult
}
