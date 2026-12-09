package com.nizamkhadijah.laundrymanagement.data.repository

import com.nizamkhadijah.laundrymanagement.domain.model.CompleteOwnerSetupInput
import com.nizamkhadijah.laundrymanagement.domain.model.InitialSetupInput
import com.nizamkhadijah.laundrymanagement.domain.model.InitialSetupResult
import com.nizamkhadijah.laundrymanagement.domain.model.OwnerPinAuthResult
import com.nizamkhadijah.laundrymanagement.domain.model.StartupSetupStatus

interface OnboardingRepository {
    suspend fun checkStartupStatus(): StartupSetupStatus
    suspend fun submitInitialSetup(input: InitialSetupInput): InitialSetupResult
    suspend fun completeOwnerSetupForExistingBusiness(input: CompleteOwnerSetupInput): InitialSetupResult
    suspend fun verifyActiveOwnerPin(pin: String): OwnerPinAuthResult
}
