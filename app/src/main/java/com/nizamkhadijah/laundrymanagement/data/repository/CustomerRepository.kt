package com.nizamkhadijah.laundrymanagement.data.repository

import com.nizamkhadijah.laundrymanagement.domain.customer.FinishingPreferenceOption
import com.nizamkhadijah.laundrymanagement.domain.customer.FragrancePreferenceOption
import com.nizamkhadijah.laundrymanagement.domain.customer.WashHandlingPreferenceOption
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerDetailResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerDuplicateCheckResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerFollowUpMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerFollowUpType
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerNoteMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerNoteType
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerPageResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerPreferenceDeleteResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerPreferenceMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerPreferenceValueType
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerStatusFilter
import com.nizamkhadijah.laundrymanagement.domain.model.OperationalPreferencesSaveResult
import com.nizamkhadijah.laundrymanagement.domain.model.PendingFollowUpListResult

interface CustomerRepository {

    suspend fun listCustomers(
        query: String = "",
        statusFilter: CustomerStatusFilter = CustomerStatusFilter.ACTIVE,
        page: Int = 0,
        pageSize: Int = DEFAULT_PAGE_SIZE
    ): CustomerPageResult

    suspend fun getCustomerDetail(
        customerId: String,
        includeArchivedNotes: Boolean = true
    ): CustomerDetailResult

    suspend fun findDuplicateCandidates(
        name: String,
        phone: String?,
        excludeCustomerId: String? = null
    ): CustomerDuplicateCheckResult

    suspend fun createCustomer(
        name: String,
        phone: String?,
        address: String?,
        notes: String?,
        creditLimitAmount: Long? = 0L,
        creditLimitReason: String? = null
    ): CustomerMutationResult

    suspend fun updateCustomer(
        customerId: String,
        name: String,
        phone: String?,
        address: String?,
        notes: String?
    ): CustomerMutationResult

    suspend fun archiveCustomer(customerId: String, reason: String? = null): CustomerMutationResult

    suspend fun reactivateCustomer(customerId: String, reason: String? = null): CustomerMutationResult

    suspend fun updateCreditLimit(
        customerId: String,
        newCreditLimitAmount: Long?,
        reason: String
    ): CustomerMutationResult

    suspend fun addNote(
        customerId: String,
        noteType: CustomerNoteType,
        content: String
    ): CustomerNoteMutationResult

    suspend fun updateNote(
        noteId: String,
        noteType: CustomerNoteType,
        content: String
    ): CustomerNoteMutationResult

    suspend fun archiveNote(noteId: String): CustomerNoteMutationResult

    suspend fun deleteNote(noteId: String): CustomerNoteMutationResult

    suspend fun upsertPreference(
        customerId: String,
        key: String,
        rawValue: String,
        valueType: CustomerPreferenceValueType
    ): CustomerPreferenceMutationResult

    suspend fun saveOperationalPreferences(
        customerId: String,
        aroma: FragrancePreferenceOption?,
        washHandlings: Set<WashHandlingPreferenceOption>,
        finishing: FinishingPreferenceOption?,
        specialNotes: String
    ): OperationalPreferencesSaveResult

    suspend fun deletePreference(preferenceId: String): CustomerPreferenceDeleteResult

    suspend fun createFollowUp(
        customerId: String,
        followUpType: CustomerFollowUpType,
        description: String,
        dueAt: Long?,
        assignedUserId: String?
    ): CustomerFollowUpMutationResult

    suspend fun completeFollowUp(followUpId: String): CustomerFollowUpMutationResult

    suspend fun cancelFollowUp(followUpId: String): CustomerFollowUpMutationResult

    suspend fun listPendingFollowUps(
        limit: Int = 50,
        offset: Int = 0
    ): PendingFollowUpListResult

    companion object {
        const val DEFAULT_PAGE_SIZE = 25
    }
}
