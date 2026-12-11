package com.nizamkhadijah.laundrymanagement.domain.model

enum class AuditActorType {
    USER,
    SYSTEM,
    ADMIN;

    companion object {
        fun fromStorage(value: String): AuditActorType {
            return entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Tipe aktor audit tidak dikenali: $value")
        }
    }
}

object AuditAction {
    const val EMPLOYEE_CREATED = "EMPLOYEE_CREATED"
    const val EMPLOYEE_UPDATED = "EMPLOYEE_UPDATED"
    const val EMPLOYEE_ACTIVATED = "EMPLOYEE_ACTIVATED"
    const val EMPLOYEE_DEACTIVATED = "EMPLOYEE_DEACTIVATED"
    const val EMPLOYEE_PIN_RESET = "EMPLOYEE_PIN_RESET"
    const val USER_PIN_CHANGED = "USER_PIN_CHANGED"
    const val USER_PERMISSION_GRANTED = "USER_PERMISSION_GRANTED"
    const val USER_PERMISSION_REVOKED = "USER_PERMISSION_REVOKED"
    const val DEVICE_REGISTERED = "DEVICE_REGISTERED"
    const val DEVICE_REVOKED = "DEVICE_REVOKED"
    const val DEVICE_REPLACED = "DEVICE_REPLACED"
    const val SESSION_STARTED = "SESSION_STARTED"
    const val SESSION_LOCKED = "SESSION_LOCKED"
    const val SESSION_UNLOCKED = "SESSION_UNLOCKED"
    const val SESSION_ENDED = "SESSION_ENDED"
    const val USER_SWITCHED = "USER_SWITCHED"
    const val BUSINESS_SECURITY_SETTINGS_UPDATED = "BUSINESS_SECURITY_SETTINGS_UPDATED"
    const val ONBOARDING_STEP_COMPLETED = "ONBOARDING_STEP_COMPLETED"
    const val ONBOARDING_STEP_SKIPPED = "ONBOARDING_STEP_SKIPPED"
}

object AuditEntityType {
    const val USER = "USER"
    const val USER_PERMISSION = "USER_PERMISSION"
    const val REGISTERED_DEVICE = "REGISTERED_DEVICE"
    const val USER_SESSION = "USER_SESSION"
    const val BUSINESS_SECURITY_SETTINGS = "BUSINESS_SECURITY_SETTINGS"
    const val ONBOARDING_PROGRESS = "ONBOARDING_PROGRESS"
}

data class AuditLog(
    val id: String,
    val businessId: String,
    val actorUserId: String?,
    val actorType: AuditActorType,
    val action: String,
    val entityType: String,
    val entityId: String,
    val beforeData: String?,
    val afterData: String?,
    val reason: String?,
    val deviceId: String?,
    val correlationId: String?,
    val createdAt: Long
)

sealed interface AuditLogQueryResult {
    data class Success(val logs: List<AuditLog>) : AuditLogQueryResult
    data object InvalidInput : AuditLogQueryResult
    data object UnauthenticatedSession : AuditLogQueryResult
    data object InvalidSession : AuditLogQueryResult
    data object ActorNotActiveOwner : AuditLogQueryResult
    data object TenantMismatch : AuditLogQueryResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : AuditLogQueryResult
}
