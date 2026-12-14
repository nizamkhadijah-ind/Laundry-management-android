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
    SETTINGS_MANAGE,
    PRODUCTION_QUEUE_VIEW,
    PRODUCTION_WORKFLOW_CONFIGURE,
    PRODUCTION_STAGE_UPDATE,
    PRODUCTION_STAGE_REOPEN,
    PRODUCTION_TASK_MANAGE,
    PRODUCTION_QC_RECORD,
    PRODUCTION_QC_ACCEPT_FINDING,
    PRODUCTION_PACKING_CONFIRM,
    PRODUCTION_INCIDENT_REPORT,
    PRODUCTION_INCIDENT_MANAGE,
    PRODUCTION_REWORK_MANAGE,
    HANDOVER_EXECUTE,
    HANDOVER_CANCEL,
    PRODUCTION_HANDOVER_PAYMENT_OVERRIDE;

    fun isOwnerOnly(): Boolean =
        this == SETTINGS_MANAGE ||
            this == PRODUCTION_WORKFLOW_CONFIGURE ||
            this == PRODUCTION_QC_ACCEPT_FINDING ||
            this == PRODUCTION_HANDOVER_PAYMENT_OVERRIDE

    companion object {
        val PRODUCTION_PRESET_CODES: Set<PermissionCode> = setOf(
            PRODUCTION_QUEUE_VIEW,
            PRODUCTION_STAGE_UPDATE,
            PRODUCTION_TASK_MANAGE,
            PRODUCTION_QC_RECORD,
            PRODUCTION_PACKING_CONFIRM,
            PRODUCTION_INCIDENT_REPORT,
            PRODUCTION_INCIDENT_MANAGE,
            PRODUCTION_REWORK_MANAGE
        )

        val CASHIER_PRESET_CODES: Set<PermissionCode> = setOf(
            ORDER_CREATE,
            PAYMENT_RECEIVE,
            CUSTOMER_VIEW,
            PRODUCTION_QUEUE_VIEW,
            HANDOVER_EXECUTE,
            HANDOVER_CANCEL
        )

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
