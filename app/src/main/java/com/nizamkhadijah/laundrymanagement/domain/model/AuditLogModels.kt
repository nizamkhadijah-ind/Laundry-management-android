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
    const val CUSTOMER_CREATED = "CUSTOMER_CREATED"
    const val CUSTOMER_UPDATED = "CUSTOMER_UPDATED"
    const val CUSTOMER_ARCHIVED = "CUSTOMER_ARCHIVED"
    const val CUSTOMER_REACTIVATED = "CUSTOMER_REACTIVATED"
    const val CUSTOMER_CREDIT_LIMIT_UPDATED = "CUSTOMER_CREDIT_LIMIT_UPDATED"
    const val CUSTOMER_NOTE_CREATED = "CUSTOMER_NOTE_CREATED"
    const val CUSTOMER_NOTE_UPDATED = "CUSTOMER_NOTE_UPDATED"
    const val CUSTOMER_NOTE_ARCHIVED = "CUSTOMER_NOTE_ARCHIVED"
    const val CUSTOMER_NOTE_DELETED = "CUSTOMER_NOTE_DELETED"
    const val CUSTOMER_PREFERENCE_UPSERTED = "CUSTOMER_PREFERENCE_UPSERTED"
    const val CUSTOMER_PREFERENCE_DELETED = "CUSTOMER_PREFERENCE_DELETED"
    const val CUSTOMER_FOLLOW_UP_CREATED = "CUSTOMER_FOLLOW_UP_CREATED"
    const val CUSTOMER_FOLLOW_UP_COMPLETED = "CUSTOMER_FOLLOW_UP_COMPLETED"
    const val CUSTOMER_FOLLOW_UP_CANCELLED = "CUSTOMER_FOLLOW_UP_CANCELLED"
    const val SERVICE_CATEGORY_CREATED = "SERVICE_CATEGORY_CREATED"
    const val SERVICE_CATEGORY_UPDATED = "SERVICE_CATEGORY_UPDATED"
    const val SERVICE_CATEGORY_STATUS_CHANGED = "SERVICE_CATEGORY_STATUS_CHANGED"
    const val SERVICE_CATEGORY_DELETED = "SERVICE_CATEGORY_DELETED"
    const val SERVICE_CREATED = "SERVICE_CREATED"
    const val SERVICE_UPDATED = "SERVICE_UPDATED"
    const val SERVICE_STATUS_CHANGED = "SERVICE_STATUS_CHANGED"
    const val SERVICE_DELETED = "SERVICE_DELETED"
    const val SERVICE_VARIANT_CREATED = "SERVICE_VARIANT_CREATED"
    const val SERVICE_VARIANT_UPDATED = "SERVICE_VARIANT_UPDATED"
    const val SERVICE_VARIANT_STATUS_CHANGED = "SERVICE_VARIANT_STATUS_CHANGED"
    const val SERVICE_VARIANT_DELETED = "SERVICE_VARIANT_DELETED"
    const val SERVICE_ADDITIONAL_FEE_CREATED = "SERVICE_ADDITIONAL_FEE_CREATED"
    const val SERVICE_ADDITIONAL_FEE_UPDATED = "SERVICE_ADDITIONAL_FEE_UPDATED"
    const val SERVICE_ADDITIONAL_FEE_STATUS_CHANGED = "SERVICE_ADDITIONAL_FEE_STATUS_CHANGED"
    const val SERVICE_ADDITIONAL_FEE_DELETED = "SERVICE_ADDITIONAL_FEE_DELETED"
    const val ORDER_CREATED = "ORDER_CREATED"
}

object AuditEntityType {
    const val USER = "USER"
    const val USER_PERMISSION = "USER_PERMISSION"
    const val REGISTERED_DEVICE = "REGISTERED_DEVICE"
    const val USER_SESSION = "USER_SESSION"
    const val BUSINESS_SECURITY_SETTINGS = "BUSINESS_SECURITY_SETTINGS"
    const val ONBOARDING_PROGRESS = "ONBOARDING_PROGRESS"
    const val CUSTOMER = "CUSTOMER"
    const val CUSTOMER_NOTE = "CUSTOMER_NOTE"
    const val CUSTOMER_PREFERENCE = "CUSTOMER_PREFERENCE"
    const val CUSTOMER_FOLLOW_UP = "CUSTOMER_FOLLOW_UP"
    const val SERVICE_CATEGORY = "SERVICE_CATEGORY"
    const val SERVICE = "SERVICE"
    const val SERVICE_VARIANT = "SERVICE_VARIANT"
    const val SERVICE_ADDITIONAL_FEE = "SERVICE_ADDITIONAL_FEE"
    const val ORDER = "ORDER"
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
