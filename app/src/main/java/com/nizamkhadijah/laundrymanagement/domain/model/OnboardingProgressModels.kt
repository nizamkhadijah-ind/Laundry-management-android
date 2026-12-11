package com.nizamkhadijah.laundrymanagement.domain.model

enum class OnboardingStepCode(
    val displayOrder: Int,
    val isOptional: Boolean,
    val isModuleAvailable: Boolean
) {
    BUSINESS_PROFILE(
        displayOrder = 1,
        isOptional = false,
        isModuleAvailable = true
    ),
    SERVICE_SETUP(
        displayOrder = 2,
        isOptional = true,
        isModuleAvailable = false
    ),
    PRODUCTION_SETUP(
        displayOrder = 3,
        isOptional = true,
        isModuleAvailable = false
    ),
    FINANCE_SETUP(
        displayOrder = 4,
        isOptional = true,
        isModuleAvailable = false
    ),
    STAFF_SETUP(
        displayOrder = 5,
        isOptional = true,
        isModuleAvailable = true
    ),
    RECEIPT_SETUP(
        displayOrder = 6,
        isOptional = true,
        isModuleAvailable = false
    ),
    BACKUP_SETUP(
        displayOrder = 7,
        isOptional = true,
        isModuleAvailable = false
    );

    companion object {
        fun fromCodeOrNull(rawCode: String): OnboardingStepCode? {
            val normalized = rawCode.trim()
            if (normalized.isEmpty()) return null
            return entries.firstOrNull { it.name == normalized }
        }

        fun fromStorage(value: String): OnboardingStepCode {
            return entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Kode langkah onboarding tidak dikenali: $value")
        }
    }
}

enum class OnboardingStepStatus {
    NOT_STARTED,
    IN_PROGRESS,
    COMPLETED,
    SKIPPED;

    fun requiresCompletedTimestamp(): Boolean {
        return this == COMPLETED || this == SKIPPED
    }

    companion object {
        fun fromStorage(value: String): OnboardingStepStatus {
            return entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Status langkah onboarding tidak dikenali: $value")
        }
    }
}

data class OnboardingStepProgress(
    val id: String,
    val businessId: String,
    val stepCode: OnboardingStepCode,
    val status: OnboardingStepStatus,
    val completedAt: Long?,
    val updatedAt: Long,
    val isConfigurationSatisfied: Boolean = false
) {
    val isOptional: Boolean
        get() = stepCode.isOptional

    val isModuleAvailable: Boolean
        get() = stepCode.isModuleAvailable
}

data class OnboardingProgressSummary(
    val businessId: String,
    val steps: List<OnboardingStepProgress>
) {
    val totalCount: Int
        get() = steps.size

    /**
     * DEC-121: SKIPPED is an independent terminal/skippable status and MUST NOT
     * be counted as COMPLETED.
     */
    val completedCount: Int
        get() = steps.count { it.status == OnboardingStepStatus.COMPLETED }

    val skippedCount: Int
        get() = steps.count { it.status == OnboardingStepStatus.SKIPPED }

    val inProgressCount: Int
        get() = steps.count { it.status == OnboardingStepStatus.IN_PROGRESS }

    val notStartedCount: Int
        get() = steps.count { it.status == OnboardingStepStatus.NOT_STARTED }

    val mandatoryCompletedCount: Int
        get() = steps.count { !it.isOptional && it.status == OnboardingStepStatus.COMPLETED }

    val mandatoryTotalCount: Int
        get() = steps.count { !it.isOptional }
}

sealed interface OnboardingProgressListResult {
    data class Success(val summary: OnboardingProgressSummary) : OnboardingProgressListResult
    data object UnauthenticatedSession : OnboardingProgressListResult
    data object InvalidSession : OnboardingProgressListResult
    data object ActorNotActiveOwner : OnboardingProgressListResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : OnboardingProgressListResult
}

sealed interface OnboardingStepMutationResult {
    data class Updated(val step: OnboardingStepProgress) : OnboardingStepMutationResult
    data object UnauthenticatedSession : OnboardingStepMutationResult
    data object InvalidSession : OnboardingStepMutationResult
    data object ActorNotActiveOwner : OnboardingStepMutationResult
    data object TenantMismatch : OnboardingStepMutationResult
    data object StepNotFound : OnboardingStepMutationResult
    data object StepNotOptional : OnboardingStepMutationResult
    data object ModuleNotAvailable : OnboardingStepMutationResult
    data object PrerequisitesNotMet : OnboardingStepMutationResult
    data object InvalidTransition : OnboardingStepMutationResult
    data object ConcurrentModification : OnboardingStepMutationResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : OnboardingStepMutationResult
}
