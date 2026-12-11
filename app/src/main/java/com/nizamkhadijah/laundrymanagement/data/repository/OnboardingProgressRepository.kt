package com.nizamkhadijah.laundrymanagement.data.repository

import com.nizamkhadijah.laundrymanagement.domain.model.OnboardingProgressListResult
import com.nizamkhadijah.laundrymanagement.domain.model.OnboardingStepCode
import com.nizamkhadijah.laundrymanagement.domain.model.OnboardingStepMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.OnboardingStepProgress
import kotlinx.coroutines.flow.Flow

interface OnboardingProgressRepository {

    suspend fun ensureStepsInitialized(): OnboardingProgressListResult

    suspend fun getProgress(): OnboardingProgressListResult

    fun observeProgress(businessId: String): Flow<List<OnboardingStepProgress>>

    suspend fun startStep(stepCode: OnboardingStepCode): OnboardingStepMutationResult

    suspend fun completeStep(stepCode: OnboardingStepCode): OnboardingStepMutationResult

    suspend fun skipStep(stepCode: OnboardingStepCode): OnboardingStepMutationResult

    suspend fun resumeSkippedStep(stepCode: OnboardingStepCode): OnboardingStepMutationResult
}
