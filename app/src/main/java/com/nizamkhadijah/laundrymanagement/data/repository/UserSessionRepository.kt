package com.nizamkhadijah.laundrymanagement.data.repository

import com.nizamkhadijah.laundrymanagement.domain.model.SessionActionResult
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.model.UserSession
import kotlinx.coroutines.flow.Flow

interface UserSessionRepository {

    suspend fun startSessionAfterSetup(
        businessId: String,
        userId: String,
        deviceId: String
    ): SessionActionResult

    suspend fun authenticateAndStartSession(
        businessId: String,
        userId: String,
        deviceId: String,
        pin: String
    ): SessionActionResult

    suspend fun lockSession(
        sessionId: String,
        businessId: String
    ): SessionActionResult

    suspend fun lockActiveSessionOnDevice(
        businessId: String,
        deviceId: String
    ): SessionActionResult?

    suspend fun resumeLockedSession(
        sessionId: String,
        businessId: String,
        deviceId: String,
        pin: String
    ): SessionActionResult

    suspend fun logoutSession(
        sessionId: String,
        businessId: String
    ): SessionActionResult

    suspend fun switchUser(
        businessId: String,
        deviceId: String,
        targetUserId: String,
        pin: String
    ): SessionActionResult

    suspend fun reconcileColdStartSessions(businessId: String)

    suspend fun recordUserActivity(sessionId: String, businessId: String)

    suspend fun validateCurrentSessionIntegrity(
        businessId: String,
        userId: String,
        deviceId: String,
        sessionId: String
    ): Boolean

    suspend fun getSessionById(sessionId: String): UserSession?

    suspend fun getActiveSessionOnDevice(businessId: String, deviceId: String): UserSession?

    suspend fun getLatestNonEndedSession(businessId: String, deviceId: String): UserSession?

    suspend fun getActiveUsersForBusiness(businessId: String): List<User>

    suspend fun getSessionsForBusiness(businessId: String): List<UserSession>

    fun observeActiveSessionOnDevice(businessId: String, deviceId: String): Flow<UserSession?>

    fun observeSessionsForBusiness(businessId: String): Flow<List<UserSession>>
}
