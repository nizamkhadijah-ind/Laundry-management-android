package com.nizamkhadijah.laundrymanagement.domain.finance

import com.nizamkhadijah.laundrymanagement.domain.model.UserRole

enum class FinanceAuthFailureReason {
    UNAUTHENTICATED_SESSION,
    INVALID_SESSION,
    TENANT_MISMATCH,
    INACTIVE_USER,
    OWNER_ONLY_REQUIRED,
    PERMISSION_DENIED,
    PERMISSION_REVOKED,
    UNKNOWN_PERMISSION
}

sealed interface FinanceActor {
    val businessId: String
    val userId: String
    val role: UserRole

    data class Owner(
        override val businessId: String,
        override val userId: String
    ) : FinanceActor {
        override val role: UserRole = UserRole.OWNER
    }

    data class Employee(
        override val businessId: String,
        override val userId: String
    ) : FinanceActor {
        override val role: UserRole = UserRole.EMPLOYEE
    }
}

sealed interface FinanceReadResult<out T> {
    data class Success<T>(val data: T) : FinanceReadResult<T>

    data class ValidationFailure(
        val field: String,
        val message: String
    ) : FinanceReadResult<Nothing>

    data class AuthorizationFailure(
        val reason: FinanceAuthFailureReason,
        val message: String
    ) : FinanceReadResult<Nothing>

    data class NotFound(
        val entityType: String,
        val entityId: String,
        val message: String
    ) : FinanceReadResult<Nothing>

    data class DatabaseFailure(
        val message: String
    ) : FinanceReadResult<Nothing>
}

sealed interface FinanceMutationResult<out T> {
    data class Success<T>(
        val data: T,
        val replayed: Boolean = false
    ) : FinanceMutationResult<T>

    data class ValidationFailure(
        val field: String,
        val message: String
    ) : FinanceMutationResult<Nothing>

    data class AuthorizationFailure(
        val reason: FinanceAuthFailureReason,
        val message: String
    ) : FinanceMutationResult<Nothing>

    data class NotFound(
        val entityType: String,
        val entityId: String,
        val message: String
    ) : FinanceMutationResult<Nothing>

    data class NotEligible(
        val reason: String,
        val message: String
    ) : FinanceMutationResult<Nothing>

    data class IdempotencyConflict(
        val idempotencyKey: String,
        val existingResourceId: String?,
        val message: String
    ) : FinanceMutationResult<Nothing>

    data class LifecycleRejected(
        val message: String
    ) : FinanceMutationResult<Nothing>

    data class DatabaseFailure(
        val message: String
    ) : FinanceMutationResult<Nothing>
}
