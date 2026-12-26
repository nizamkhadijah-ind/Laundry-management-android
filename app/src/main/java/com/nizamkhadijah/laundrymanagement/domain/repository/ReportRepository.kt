package com.nizamkhadijah.laundrymanagement.domain.repository

import com.nizamkhadijah.laundrymanagement.domain.model.BusinessReportSummary
import com.nizamkhadijah.laundrymanagement.domain.model.DateRange
import com.nizamkhadijah.laundrymanagement.domain.model.ReportPeriod
import com.nizamkhadijah.laundrymanagement.domain.security.AuthenticatedOwnerSession

sealed interface BusinessReportResult {
    data class Success(val summary: BusinessReportSummary) : BusinessReportResult
    data object UnauthenticatedSession : BusinessReportResult
    data object InvalidSession : BusinessReportResult
    data object PermissionDenied : BusinessReportResult
    data object TenantMismatch : BusinessReportResult
    data class InvalidInput(val message: String) : BusinessReportResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : BusinessReportResult
}

interface ReportRepository {
    suspend fun getBusinessReport(
        session: AuthenticatedOwnerSession,
        targetBusinessId: String,
        period: ReportPeriod,
        customRange: DateRange?
    ): BusinessReportResult
}
