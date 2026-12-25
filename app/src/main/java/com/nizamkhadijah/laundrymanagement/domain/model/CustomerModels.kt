package com.nizamkhadijah.laundrymanagement.domain.model

enum class CustomerStatus {
    ACTIVE,
    ARCHIVED;

    companion object {
        fun fromStorage(value: String): CustomerStatus {
            return entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Status pelanggan tidak dikenali: $value")
        }

        fun fromStorageOrNull(value: String): CustomerStatus? {
            return entries.firstOrNull { it.name == value }
        }
    }
}

enum class CustomerStatusFilter {
    ALL,
    ACTIVE,
    ARCHIVED
}

enum class CustomerNoteType {
    GENERAL,
    SERVICE,
    COMPLAINT,
    OTHER;

    companion object {
        fun fromStorage(value: String): CustomerNoteType {
            return entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Jenis catatan pelanggan tidak dikenali: $value")
        }

        fun fromStorageOrNull(value: String): CustomerNoteType? {
            return entries.firstOrNull { it.name == value }
        }
    }
}

enum class CustomerNoteStatus {
    ACTIVE,
    ARCHIVED;

    companion object {
        fun fromStorage(value: String): CustomerNoteStatus {
            return entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Status catatan pelanggan tidak dikenali: $value")
        }

        fun fromStorageOrNull(value: String): CustomerNoteStatus? {
            return entries.firstOrNull { it.name == value }
        }
    }
}

enum class CustomerPreferenceValueType {
    STRING,
    INTEGER,
    BOOLEAN,
    JSON;

    companion object {
        fun fromStorage(value: String): CustomerPreferenceValueType {
            return entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Tipe nilai preferensi tidak dikenali: $value")
        }

        fun fromStorageOrNull(value: String): CustomerPreferenceValueType? {
            return entries.firstOrNull { it.name == value }
        }
    }
}

enum class CustomerFollowUpType {
    SERVICE,
    COMPLAINT,
    PAYMENT,
    DELIVERY,
    OTHER;

    companion object {
        fun fromStorage(value: String): CustomerFollowUpType {
            return entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Jenis tindak lanjut tidak dikenali: $value")
        }

        fun fromStorageOrNull(value: String): CustomerFollowUpType? {
            return entries.firstOrNull { it.name == value }
        }
    }
}

enum class CustomerFollowUpStatus {
    PENDING,
    COMPLETED,
    CANCELLED;

    companion object {
        fun fromStorage(value: String): CustomerFollowUpStatus {
            return entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Status tindak lanjut tidak dikenali: $value")
        }

        fun fromStorageOrNull(value: String): CustomerFollowUpStatus? {
            return entries.firstOrNull { it.name == value }
        }
    }
}

enum class DuplicateMatchReason {
    SAME_NAME,
    SAME_PHONE,
    BOTH
}

data class Customer(
    val id: String,
    val businessId: String,
    val customerNumber: String,
    val name: String,
    val normalizedName: String,
    val phone: String?,
    val normalizedPhone: String?,
    val address: String?,
    val notes: String?,
    val status: CustomerStatus,
    val creditLimitAmount: Long?,
    val createdAt: Long,
    val updatedAt: Long
)

data class CustomerDuplicateCandidate(
    val customer: Customer,
    val matchReason: DuplicateMatchReason
)

data class CustomerNote(
    val id: String,
    val businessId: String,
    val customerId: String,
    val noteType: CustomerNoteType,
    val content: String,
    val createdByUserId: String,
    val createdAt: Long,
    val updatedAt: Long,
    val status: CustomerNoteStatus
)

data class CustomerPreference(
    val id: String,
    val businessId: String,
    val customerId: String,
    val preferenceKey: String,
    val preferenceValue: String,
    val valueType: CustomerPreferenceValueType,
    val updatedByUserId: String?,
    val updatedAt: Long
)

data class CustomerFollowUp(
    val id: String,
    val businessId: String,
    val customerId: String,
    val followUpType: CustomerFollowUpType,
    val description: String,
    val dueAt: Long?,
    val status: CustomerFollowUpStatus,
    val assignedUserId: String?,
    val completedAt: Long?,
    val cancelledAt: Long?,
    val createdAt: Long
)

data class CustomerAssignableStaff(
    val userId: String,
    val displayName: String,
    val role: UserRole
)

data class CustomerDetail(
    val customer: Customer,
    val notes: List<CustomerNote>,
    val preferences: List<CustomerPreference>,
    val followUps: List<CustomerFollowUp>,
    val orderCount: Int,
    val canEditCreditLimit: Boolean,
    val assignableStaff: List<CustomerAssignableStaff>
)

data class CustomerPage(
    val items: List<Customer>,
    val page: Int,
    val pageSize: Int,
    val hasMore: Boolean,
    val totalInBusiness: Int
)

sealed interface CustomerPageResult {
    data class Success(val page: CustomerPage) : CustomerPageResult
    data object UnauthenticatedSession : CustomerPageResult
    data object InvalidSession : CustomerPageResult
    data object PermissionDenied : CustomerPageResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : CustomerPageResult
}

sealed interface CustomerDetailResult {
    data class Success(val detail: CustomerDetail) : CustomerDetailResult
    data object NotFound : CustomerDetailResult
    data object UnauthenticatedSession : CustomerDetailResult
    data object InvalidSession : CustomerDetailResult
    data object PermissionDenied : CustomerDetailResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : CustomerDetailResult
}

sealed interface CustomerDuplicateCheckResult {
    data class Success(val candidates: List<CustomerDuplicateCandidate>) : CustomerDuplicateCheckResult
    data object UnauthenticatedSession : CustomerDuplicateCheckResult
    data object InvalidSession : CustomerDuplicateCheckResult
    data object PermissionDenied : CustomerDuplicateCheckResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : CustomerDuplicateCheckResult
}

sealed interface CustomerMutationResult {
    data class Success(
        val customer: Customer,
        val duplicateWarnings: List<CustomerDuplicateCandidate> = emptyList()
    ) : CustomerMutationResult

    data class InvalidInput(val message: String) : CustomerMutationResult
    data object NotFound : CustomerMutationResult
    data object UnauthenticatedSession : CustomerMutationResult
    data object InvalidSession : CustomerMutationResult
    data object PermissionDenied : CustomerMutationResult
    data object OwnerRequiredForCreditLimit : CustomerMutationResult
    data object ReasonRequired : CustomerMutationResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : CustomerMutationResult
}

sealed interface CustomerNoteMutationResult {
    data class Success(val note: CustomerNote) : CustomerNoteMutationResult
    data class InvalidInput(val message: String) : CustomerNoteMutationResult
    data object NotFound : CustomerNoteMutationResult
    data object UnauthenticatedSession : CustomerNoteMutationResult
    data object InvalidSession : CustomerNoteMutationResult
    data object PermissionDenied : CustomerNoteMutationResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : CustomerNoteMutationResult
}

sealed interface CustomerPreferenceMutationResult {
    data class Success(val preference: CustomerPreference) : CustomerPreferenceMutationResult
    data class InvalidInput(val message: String) : CustomerPreferenceMutationResult
    data object NotFound : CustomerPreferenceMutationResult
    data object UnauthenticatedSession : CustomerPreferenceMutationResult
    data object InvalidSession : CustomerPreferenceMutationResult
    data object PermissionDenied : CustomerPreferenceMutationResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : CustomerPreferenceMutationResult
}

sealed interface CustomerPreferenceDeleteResult {
    data object Deleted : CustomerPreferenceDeleteResult
    data object NotFound : CustomerPreferenceDeleteResult
    data object UnauthenticatedSession : CustomerPreferenceDeleteResult
    data object InvalidSession : CustomerPreferenceDeleteResult
    data object PermissionDenied : CustomerPreferenceDeleteResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : CustomerPreferenceDeleteResult
}

sealed interface OperationalPreferencesSaveResult {
    data class Success(val savedPreferences: List<CustomerPreference>) : OperationalPreferencesSaveResult
    data class InvalidInput(val message: String) : OperationalPreferencesSaveResult
    data object NotFound : OperationalPreferencesSaveResult
    data object UnauthenticatedSession : OperationalPreferencesSaveResult
    data object InvalidSession : OperationalPreferencesSaveResult
    data object PermissionDenied : OperationalPreferencesSaveResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : OperationalPreferencesSaveResult
}

sealed interface CustomerFollowUpMutationResult {
    data class Success(val followUp: CustomerFollowUp) : CustomerFollowUpMutationResult
    data class InvalidInput(val message: String) : CustomerFollowUpMutationResult
    data object InvalidTransition : CustomerFollowUpMutationResult
    data object NotFound : CustomerFollowUpMutationResult
    data object AssignedUserNotFound : CustomerFollowUpMutationResult
    data object UnauthenticatedSession : CustomerFollowUpMutationResult
    data object InvalidSession : CustomerFollowUpMutationResult
    data object PermissionDenied : CustomerFollowUpMutationResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : CustomerFollowUpMutationResult
}

sealed interface PendingFollowUpListResult {
    data class Success(val followUps: List<CustomerFollowUp>) : PendingFollowUpListResult
    data object UnauthenticatedSession : PendingFollowUpListResult
    data object InvalidSession : PendingFollowUpListResult
    data object PermissionDenied : PendingFollowUpListResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : PendingFollowUpListResult
}
