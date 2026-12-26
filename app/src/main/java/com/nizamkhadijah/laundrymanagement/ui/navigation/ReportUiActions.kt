package com.nizamkhadijah.laundrymanagement.ui.navigation

import android.net.Uri
import com.nizamkhadijah.laundrymanagement.domain.model.ReportExportFormat
import com.nizamkhadijah.laundrymanagement.domain.model.ReportExportType
import com.nizamkhadijah.laundrymanagement.domain.model.ReportPeriod

data class ReportUiActions(
    val onOpenReports: () -> Unit = {},
    val onCloseReports: () -> Unit = {},
    val onRefresh: () -> Unit = {},
    val onSelectPeriod: (ReportPeriod) -> Unit = {},
    val onCustomStartDateChange: (String) -> Unit = {},
    val onCustomEndDateChange: (String) -> Unit = {},
    val onApplyCustomDateRange: () -> Unit = {},
    val onSelectExportType: (ReportExportType) -> Unit = {},
    val onSelectExportFormat: (ReportExportFormat) -> Unit = {},
    val onPrepareSafSaveForJob: (String) -> Pair<String, ReportExportFormat>? = { null },
    val onSafExportUriSelected: (Uri?) -> Unit = {},
    val onExportPrivateAppStorage: (ReportExportType, ReportExportFormat) -> Unit = { _, _ -> },
    val onDismissFeedback: () -> Unit = {}
)
