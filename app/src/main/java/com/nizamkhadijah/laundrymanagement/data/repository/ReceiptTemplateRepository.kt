package com.nizamkhadijah.laundrymanagement.data.repository

import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptDocumentType
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptTemplateListResult
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptTemplateMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptTemplateStatus
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptTemplateVersion

sealed interface ReceiptTemplateVersionAtResult {
    data class Found(val version: ReceiptTemplateVersion) : ReceiptTemplateVersionAtResult
    data object NotEffectiveAtTimestamp : ReceiptTemplateVersionAtResult
    data object TemplateNotFound : ReceiptTemplateVersionAtResult
    data object InvalidInput : ReceiptTemplateVersionAtResult
    data object UnauthenticatedSession : ReceiptTemplateVersionAtResult
    data object InvalidSession : ReceiptTemplateVersionAtResult
    data object ActorNotActiveUser : ReceiptTemplateVersionAtResult
    data object TenantMismatch : ReceiptTemplateVersionAtResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : ReceiptTemplateVersionAtResult
}

interface ReceiptTemplateRepository {

    suspend fun listTemplates(
        businessId: String,
        documentType: ReceiptDocumentType? = null
    ): ReceiptTemplateListResult

    suspend fun getEffectiveTemplateVersionAt(
        businessId: String,
        templateId: String,
        atUtcMillis: Long
    ): ReceiptTemplateVersionAtResult

    suspend fun createTemplate(
        businessId: String,
        templateName: String,
        documentType: ReceiptDocumentType,
        rawTemplateConfigJson: String,
        setAsDefault: Boolean = false
    ): ReceiptTemplateMutationResult

    suspend fun publishNewVersion(
        businessId: String,
        templateId: String,
        rawTemplateConfigJson: String
    ): ReceiptTemplateMutationResult

    suspend fun setDefaultTemplate(
        businessId: String,
        templateId: String
    ): ReceiptTemplateMutationResult

    suspend fun updateTemplateName(
        businessId: String,
        templateId: String,
        templateName: String
    ): ReceiptTemplateMutationResult

    suspend fun setTemplateStatus(
        businessId: String,
        templateId: String,
        newStatus: ReceiptTemplateStatus
    ): ReceiptTemplateMutationResult
}
