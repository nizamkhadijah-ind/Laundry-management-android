package com.nizamkhadijah.laundrymanagement.data.repository

import com.nizamkhadijah.laundrymanagement.domain.model.EmployeeCreationResult
import com.nizamkhadijah.laundrymanagement.domain.model.EmployeeListResult
import com.nizamkhadijah.laundrymanagement.domain.model.EmployeePinResetResult
import com.nizamkhadijah.laundrymanagement.domain.model.EmployeeStatusUpdateResult
import com.nizamkhadijah.laundrymanagement.domain.model.EmployeeUpdateResult
import com.nizamkhadijah.laundrymanagement.domain.model.FirstLoginPinChangeResult
import com.nizamkhadijah.laundrymanagement.domain.model.PinVerificationResult
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.model.UserResult
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import kotlinx.coroutines.flow.Flow

interface UserRepository {
    suspend fun createInitialOwner(pin: String): UserResult<User>
    suspend fun verifyUserPin(userId: String, pin: String): PinVerificationResult
    suspend fun getUserById(userId: String): UserResult<User?>
    suspend fun getPrimaryBusinessOwner(): UserResult<User?>
    fun observeUsers(businessId: String): Flow<List<User>>

    suspend fun createEmployee(displayName: String, phone: String?): EmployeeCreationResult
    suspend fun updateEmployee(targetUserId: String, displayName: String, phone: String?): EmployeeUpdateResult
    suspend fun updateEmployeeStatus(targetUserId: String, newStatus: UserStatus): EmployeeStatusUpdateResult
    suspend fun resetEmployeePin(targetUserId: String): EmployeePinResetResult
    suspend fun getEmployeesForCurrentBusiness(): EmployeeListResult
    fun observeEmployees(businessId: String): Flow<List<User>>
    suspend fun changeTemporaryPinOnFirstLogin(
        newPin: String,
        confirmPin: String
    ): FirstLoginPinChangeResult
}
