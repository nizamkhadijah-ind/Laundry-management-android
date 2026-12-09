package com.nizamkhadijah.laundrymanagement.data.repository

import com.nizamkhadijah.laundrymanagement.domain.model.PinVerificationResult
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.model.UserResult
import kotlinx.coroutines.flow.Flow

interface UserRepository {
    suspend fun createInitialOwner(pin: String): UserResult<User>
    suspend fun verifyUserPin(userId: String, pin: String): PinVerificationResult
    suspend fun getUserById(userId: String): UserResult<User?>
    suspend fun getPrimaryBusinessOwner(): UserResult<User?>
    fun observeUsers(businessId: String): Flow<List<User>>
}
