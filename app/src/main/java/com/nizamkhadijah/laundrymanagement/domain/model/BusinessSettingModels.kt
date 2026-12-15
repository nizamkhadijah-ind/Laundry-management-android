package com.nizamkhadijah.laundrymanagement.domain.model

object BusinessSettingConstants {
    const val SETTING_KEY_OPERATING_HOURS = "business.operating_hours"
    const val VALUE_TYPE_JSON = "JSON"
    const val OPERATING_HOURS_SCHEMA_VERSION = 1
    const val MAX_OPERATING_HOURS_JSON_BYTES = 4096
    const val DEFAULT_OPERATING_HOURS_JSON = "{\"schema_version\":1,\"configured\":false,\"days\":{}}"
    const val INITIAL_SEED_CHANGE_REASON = "INITIAL_DEFAULT_SEED"

    val ACTIVE_SETTING_KEYS: Set<String> = setOf(SETTING_KEY_OPERATING_HOURS)
}

enum class BusinessSettingValueType {
    STRING,
    NUMBER,
    BOOLEAN,
    JSON;

    companion object {
        fun fromStorage(value: String): BusinessSettingValueType {
            return entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Tipe nilai pengaturan tidak dikenali: $value")
        }
    }
}

enum class OperatingHoursDayOfWeek {
    MONDAY,
    TUESDAY,
    WEDNESDAY,
    THURSDAY,
    FRIDAY,
    SATURDAY,
    SUNDAY;

    companion object {
        fun fromJsonKeyOrNull(key: String): OperatingHoursDayOfWeek? {
            return entries.firstOrNull { it.name == key }
        }
    }
}

data class DayOperatingHours(
    val isOpen: Boolean,
    val openTime: String?,
    val closeTime: String?
)

data class OperatingHoursSchedule(
    val schemaVersion: Int = BusinessSettingConstants.OPERATING_HOURS_SCHEMA_VERSION,
    val configured: Boolean,
    val days: Map<OperatingHoursDayOfWeek, DayOperatingHours>
) {
    companion object {
        val UNCONFIGURED = OperatingHoursSchedule(
            schemaVersion = BusinessSettingConstants.OPERATING_HOURS_SCHEMA_VERSION,
            configured = false,
            days = emptyMap()
        )
    }
}

data class BusinessSetting(
    val id: String,
    val businessId: String,
    val settingKey: String,
    val settingValue: String,
    val valueType: BusinessSettingValueType,
    val updatedByUserId: String?,
    val updatedAt: Long
)

data class BusinessSettingVersion(
    val id: String,
    val businessId: String,
    val settingKey: String,
    val versionNumber: Long,
    val settingValueSnapshot: String,
    val effectiveFrom: Long,
    val effectiveUntil: Long?,
    val changedByUserId: String?,
    val changeReason: String?,
    val createdAt: Long
)

sealed interface BusinessSettingReadResult {
    data class Success(
        val setting: BusinessSetting,
        val parsedSchedule: OperatingHoursSchedule
    ) : BusinessSettingReadResult

    data object InvalidInput : BusinessSettingReadResult
    data object UnsupportedSettingKey : BusinessSettingReadResult
    data object UnauthenticatedSession : BusinessSettingReadResult
    data object InvalidSession : BusinessSettingReadResult
    data object ActorNotActiveOwner : BusinessSettingReadResult
    data object TenantMismatch : BusinessSettingReadResult
    data object SettingNotFound : BusinessSettingReadResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : BusinessSettingReadResult
}

sealed interface BusinessSettingHistoryResult {
    data class Success(val versions: List<BusinessSettingVersion>) : BusinessSettingHistoryResult
    data object InvalidInput : BusinessSettingHistoryResult
    data object UnsupportedSettingKey : BusinessSettingHistoryResult
    data object UnauthenticatedSession : BusinessSettingHistoryResult
    data object InvalidSession : BusinessSettingHistoryResult
    data object ActorNotActiveOwner : BusinessSettingHistoryResult
    data object TenantMismatch : BusinessSettingHistoryResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : BusinessSettingHistoryResult
}

sealed interface BusinessSettingVersionAtResult {
    data class Found(
        val version: BusinessSettingVersion,
        val parsedSchedule: OperatingHoursSchedule
    ) : BusinessSettingVersionAtResult

    data object NotEffectiveAtTimestamp : BusinessSettingVersionAtResult
    data object InvalidInput : BusinessSettingVersionAtResult
    data object UnsupportedSettingKey : BusinessSettingVersionAtResult
    data object UnauthenticatedSession : BusinessSettingVersionAtResult
    data object InvalidSession : BusinessSettingVersionAtResult
    data object ActorNotActiveOwner : BusinessSettingVersionAtResult
    data object TenantMismatch : BusinessSettingVersionAtResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : BusinessSettingVersionAtResult
}

sealed interface BusinessSettingUpdateResult {
    data class Updated(
        val setting: BusinessSetting,
        val version: BusinessSettingVersion,
        val parsedSchedule: OperatingHoursSchedule
    ) : BusinessSettingUpdateResult

    data class NoOp(
        val setting: BusinessSetting,
        val latestVersion: BusinessSettingVersion,
        val parsedSchedule: OperatingHoursSchedule
    ) : BusinessSettingUpdateResult

    data class ValidationError(val message: String) : BusinessSettingUpdateResult
    data object UnsupportedSettingKey : BusinessSettingUpdateResult
    data object InvalidValueType : BusinessSettingUpdateResult
    data object UnauthenticatedSession : BusinessSettingUpdateResult
    data object InvalidSession : BusinessSettingUpdateResult
    data object ActorNotActiveOwner : BusinessSettingUpdateResult
    data object TenantMismatch : BusinessSettingUpdateResult
    data object SettingNotFound : BusinessSettingUpdateResult
    data class ClockRegression(
        val currentEffectiveFrom: Long,
        val attemptedEffectiveFrom: Long,
        val message: String
    ) : BusinessSettingUpdateResult

    data class DatabaseError(val message: String, val cause: Throwable? = null) : BusinessSettingUpdateResult
}
