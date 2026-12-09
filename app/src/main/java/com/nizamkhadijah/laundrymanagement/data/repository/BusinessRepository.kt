package com.nizamkhadijah.laundrymanagement.data.repository

import com.nizamkhadijah.laundrymanagement.domain.model.Business
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessResult
import com.nizamkhadijah.laundrymanagement.domain.model.CreateBusinessInput
import com.nizamkhadijah.laundrymanagement.domain.model.PrimaryBusinessCheckResult
import com.nizamkhadijah.laundrymanagement.domain.model.UpdateBusinessProfileInput
import kotlinx.coroutines.flow.Flow

interface BusinessRepository {
    suspend fun createPrimaryBusiness(input: CreateBusinessInput): BusinessResult<Business>
    suspend fun getPrimaryBusiness(): BusinessResult<Business?>
    fun observePrimaryBusiness(): Flow<Business?>
    suspend fun updatePrimaryBusinessProfile(input: UpdateBusinessProfileInput): BusinessResult<Business>
    suspend fun hasPrimaryBusiness(): PrimaryBusinessCheckResult
}
