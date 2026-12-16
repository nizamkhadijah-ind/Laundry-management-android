package com.nizamkhadijah.laundrymanagement.data.repository

import com.nizamkhadijah.laundrymanagement.domain.model.IssueReceiptResult
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptDocumentListResult
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptDocumentReadResult

interface ReceiptDocumentRepository {

    suspend fun issueOrderReceipt(
        businessId: String,
        orderId: String,
        templateId: String? = null,
        fileAttachmentId: String? = null
    ): IssueReceiptResult

    suspend fun issuePaymentReceipt(
        businessId: String,
        paymentId: String,
        templateId: String? = null,
        fileAttachmentId: String? = null
    ): IssueReceiptResult

    suspend fun getReceiptForReprint(
        businessId: String,
        documentId: String
    ): ReceiptDocumentReadResult

    suspend fun listOrderReceipts(
        businessId: String,
        orderId: String
    ): ReceiptDocumentListResult

    suspend fun listPaymentReceipts(
        businessId: String,
        paymentId: String
    ): ReceiptDocumentListResult
}
