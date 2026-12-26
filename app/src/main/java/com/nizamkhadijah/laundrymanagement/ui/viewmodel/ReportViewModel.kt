package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessReportSummary
import com.nizamkhadijah.laundrymanagement.domain.model.DEFAULT_BUSINESS_TIMEZONE
import com.nizamkhadijah.laundrymanagement.domain.model.DateRange
import com.nizamkhadijah.laundrymanagement.domain.model.ReportDateRangeCalculator
import com.nizamkhadijah.laundrymanagement.domain.model.ReportExportFormat
import com.nizamkhadijah.laundrymanagement.domain.model.ReportExportType
import com.nizamkhadijah.laundrymanagement.domain.model.ReportPeriod
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.repository.BusinessReportResult
import com.nizamkhadijah.laundrymanagement.domain.repository.ExportJobRecord
import com.nizamkhadijah.laundrymanagement.domain.repository.ExportRepository
import com.nizamkhadijah.laundrymanagement.domain.repository.ExportResult
import com.nizamkhadijah.laundrymanagement.domain.repository.ReportRepository
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ReportUiState(
    val isOpen: Boolean = false,
    val isLoading: Boolean = false,
    val summary: BusinessReportSummary? = null,
    val selectedPeriod: ReportPeriod = ReportPeriod.THIS_MONTH,
    val customRange: DateRange? = null,
    val customStartDateText: String = "",
    val customEndDateText: String = "",
    val selectedExportType: ReportExportType = ReportExportType.REPORT,
    val selectedExportFormat: ReportExportFormat = ReportExportFormat.CSV,
    val exportJobs: List<ExportJobRecord> = emptyList(),
    val errorMessage: String? = null,
    val permissionDenied: Boolean = false,
    val exportInProgress: Boolean = false,
    val exportSuccessMessage: String? = null,
    val wasSafExportCancelled: Boolean = false
)

class ReportViewModel(
    private val reportRepository: ReportRepository,
    private val exportRepository: ExportRepository,
    private val sessionStore: ProcessAuthSessionStore,
    private val utcTimeProvider: () -> Long = { System.currentTimeMillis() }
) : ViewModel() {

    private val _uiState = MutableStateFlow(ReportUiState())
    val uiState: StateFlow<ReportUiState> = _uiState.asStateFlow()

    private var pendingSafExportType: ReportExportType? = null
    private var pendingSafExportFormat: ReportExportFormat? = null

    fun openReports() {
        _uiState.update {
            it.copy(
                isOpen = true,
                exportSuccessMessage = null,
                wasSafExportCancelled = false,
                errorMessage = null
            )
        }
        loadReport()
        loadExportJobs()
    }

    fun closeReports() {
        if (_uiState.value.exportInProgress) return
        pendingSafExportType = null
        pendingSafExportFormat = null
        _uiState.update { it.copy(isOpen = false) }
    }

    fun resetForSessionChange() {
        pendingSafExportType = null
        pendingSafExportFormat = null
        _uiState.value = ReportUiState()
    }

    fun selectPeriod(period: ReportPeriod) {
        if (period != ReportPeriod.CUSTOM) {
            loadReport(period = period, customRange = null)
        } else {
            val current = _uiState.value
            val zoneId = ReportDateRangeCalculator.resolveZoneIdOrNull(
                current.summary?.businessTimezone ?: DEFAULT_BUSINESS_TIMEZONE
            ) ?: java.time.ZoneOffset.UTC
            val today = Instant.ofEpochMilli(utcTimeProvider()).atZone(zoneId).toLocalDate()
            val defaultStart = current.customStartDateText.ifBlank {
                today.withDayOfMonth(1).format(DateTimeFormatter.ISO_LOCAL_DATE)
            }
            val defaultEnd = current.customEndDateText.ifBlank {
                today.format(DateTimeFormatter.ISO_LOCAL_DATE)
            }
            _uiState.update {
                it.copy(
                    selectedPeriod = ReportPeriod.CUSTOM,
                    customStartDateText = defaultStart,
                    customEndDateText = defaultEnd,
                    errorMessage = null
                )
            }
            val existingRange = current.customRange
            if (existingRange != null && existingRange.isValid()) {
                loadReport(period = ReportPeriod.CUSTOM, customRange = existingRange)
            }
        }
    }

    fun onCustomStartDateChanged(value: String) {
        _uiState.update { it.copy(customStartDateText = value, errorMessage = null) }
    }

    fun onCustomEndDateChanged(value: String) {
        _uiState.update { it.copy(customEndDateText = value, errorMessage = null) }
    }

    fun applyCustomDateRange() {
        val current = _uiState.value
        val zoneId = ReportDateRangeCalculator.resolveZoneIdOrNull(
            current.summary?.businessTimezone ?: DEFAULT_BUSINESS_TIMEZONE
        )
        if (zoneId == null) {
            _uiState.update { it.copy(errorMessage = "Zona waktu usaha tidak valid.") }
            return
        }
        val startDate = try {
            LocalDate.parse(current.customStartDateText.trim(), DateTimeFormatter.ISO_LOCAL_DATE)
        } catch (_: DateTimeParseException) {
            null
        }
        val endDate = try {
            LocalDate.parse(current.customEndDateText.trim(), DateTimeFormatter.ISO_LOCAL_DATE)
        } catch (_: DateTimeParseException) {
            null
        }
        if (startDate == null || endDate == null) {
            _uiState.update {
                it.copy(errorMessage = "Format tanggal harus YYYY-MM-DD (contoh: 2026-04-01).")
            }
            return
        }
        val range = ReportDateRangeCalculator.fromInclusiveLocalDates(
            startDate = startDate,
            endDate = endDate,
            zoneId = zoneId
        )
        if (range == null || !range.isValid()) {
            _uiState.update {
                it.copy(errorMessage = "Tanggal akhir harus sama dengan atau setelah tanggal awal.")
            }
            return
        }
        loadReport(period = ReportPeriod.CUSTOM, customRange = range)
    }

    fun applyCustomRangeMillis(range: DateRange) {
        if (!range.isValid()) {
            _uiState.update { it.copy(errorMessage = "Rentang tanggal kustom tidak valid.") }
            return
        }
        loadReport(period = ReportPeriod.CUSTOM, customRange = range)
    }

    fun selectExportType(exportType: ReportExportType) {
        val summary = _uiState.value.summary
        if (summary != null && summary.actorRole == UserRole.EMPLOYEE && exportType != ReportExportType.REPORT) {
            _uiState.update {
                it.copy(
                    selectedExportType = ReportExportType.REPORT,
                    errorMessage = "Karyawan hanya dapat mengekspor ringkasan laporan."
                )
            }
            return
        }
        _uiState.update {
            it.copy(
                selectedExportType = exportType,
                exportSuccessMessage = null,
                wasSafExportCancelled = false,
                errorMessage = null
            )
        }
    }

    fun selectExportFormat(format: ReportExportFormat) {
        _uiState.update {
            it.copy(
                selectedExportFormat = format,
                exportSuccessMessage = null,
                wasSafExportCancelled = false,
                errorMessage = null
            )
        }
    }

    fun loadReport(
        period: ReportPeriod = _uiState.value.selectedPeriod,
        customRange: DateRange? = _uiState.value.customRange
    ) {
        val session = sessionStore.getAuthenticatedSession()
        if (session == null || session.businessId.isBlank()) {
            _uiState.update {
                it.copy(
                    isLoading = false,
                    permissionDenied = true,
                    errorMessage = "Sesi tidak valid."
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                isLoading = true,
                selectedPeriod = period,
                customRange = customRange,
                errorMessage = null,
                permissionDenied = false
            )
        }

        viewModelScope.launch {
            when (val result = reportRepository.getBusinessReport(session, session.businessId, period, customRange)) {
                is BusinessReportResult.Success -> {
                    val enforcedExportType = if (
                        result.summary.actorRole == UserRole.EMPLOYEE &&
                        _uiState.value.selectedExportType != ReportExportType.REPORT
                    ) {
                        ReportExportType.REPORT
                    } else {
                        _uiState.value.selectedExportType
                    }
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            summary = result.summary,
                            selectedExportType = enforcedExportType,
                            permissionDenied = false,
                            errorMessage = null
                        )
                    }
                    loadExportJobs()
                }
                BusinessReportResult.PermissionDenied -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            permissionDenied = true,
                            errorMessage = "Akses laporan ditolak."
                        )
                    }
                }
                BusinessReportResult.UnauthenticatedSession,
                BusinessReportResult.InvalidSession,
                BusinessReportResult.TenantMismatch -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            permissionDenied = true,
                            errorMessage = "Sesi kedaluwarsa atau tidak valid."
                        )
                    }
                }
                is BusinessReportResult.InvalidInput -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = result.message
                        )
                    }
                }
                is BusinessReportResult.DatabaseError -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = result.message
                        )
                    }
                }
            }
        }
    }

    fun loadExportJobs() {
        val session = sessionStore.getAuthenticatedSession() ?: return
        val businessId = session.businessId
        if (businessId.isBlank()) return

        viewModelScope.launch {
            val jobs = exportRepository.getExportJobs(session, businessId, limit = 15, offset = 0)
            _uiState.update { it.copy(exportJobs = jobs) }
        }
    }

    fun prepareSafExport(
        exportType: ReportExportType = _uiState.value.selectedExportType,
        format: ReportExportFormat = _uiState.value.selectedExportFormat
    ): String? {
        val current = _uiState.value
        if (current.exportInProgress || current.permissionDenied) return null
        val session = sessionStore.getAuthenticatedSession()
        if (session == null || session.businessId.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Sesi tidak valid untuk ekspor.") }
            return null
        }
        if (current.summary?.actorRole == UserRole.EMPLOYEE && exportType != ReportExportType.REPORT) {
            _uiState.update { it.copy(errorMessage = "Karyawan hanya diizinkan mengekspor ringkasan laporan.") }
            return null
        }
        if (current.selectedPeriod == ReportPeriod.CUSTOM &&
            (current.customRange == null || !current.customRange.isValid())
        ) {
            _uiState.update { it.copy(errorMessage = "Terapkan rentang tanggal kustom yang valid terlebih dahulu.") }
            return null
        }

        pendingSafExportType = exportType
        pendingSafExportFormat = format
        _uiState.update {
            it.copy(
                exportSuccessMessage = null,
                wasSafExportCancelled = false,
                errorMessage = null
            )
        }
        val dateStamp = LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE)
        return "zamira-${exportType.name.lowercase()}-${dateStamp}.${format.extension}"
    }

    fun onSafExportUriSelected(uri: Uri?) {
        val type = pendingSafExportType ?: _uiState.value.selectedExportType
        val format = pendingSafExportFormat ?: _uiState.value.selectedExportFormat
        pendingSafExportType = null
        pendingSafExportFormat = null

        if (uri == null) {
            _uiState.update {
                it.copy(
                    exportInProgress = false,
                    exportSuccessMessage = null,
                    wasSafExportCancelled = true
                )
            }
            return
        }

        requestExport(exportType = type, format = format, safDestinationUri = uri)
    }

    fun requestExport(
        exportType: ReportExportType = _uiState.value.selectedExportType,
        format: ReportExportFormat = _uiState.value.selectedExportFormat,
        safDestinationUri: Uri? = null
    ) {
        val session = sessionStore.getAuthenticatedSession()
        if (session == null || session.businessId.isBlank()) {
            _uiState.update {
                it.copy(
                    exportInProgress = false,
                    errorMessage = "Sesi tidak valid."
                )
            }
            return
        }
        val businessId = session.businessId

        _uiState.update {
            it.copy(
                exportInProgress = true,
                exportSuccessMessage = null,
                wasSafExportCancelled = false,
                errorMessage = null
            )
        }

        viewModelScope.launch {
            when (
                val result = exportRepository.requestExport(
                    session = session,
                    targetBusinessId = businessId,
                    exportType = exportType,
                    format = format,
                    period = _uiState.value.selectedPeriod,
                    customRange = _uiState.value.customRange,
                    safDestinationUri = safDestinationUri
                )
            ) {
                is ExportResult.Success -> {
                    val jobs = exportRepository.getExportJobs(session, businessId, limit = 15, offset = 0)
                    _uiState.update {
                        it.copy(
                            exportInProgress = false,
                            exportJobs = jobs,
                            wasSafExportCancelled = false,
                            exportSuccessMessage = "Ekspor ${format.name} (${exportType.name}) berhasil disimpan: ${result.file.fileName}"
                        )
                    }
                }
                ExportResult.Cancelled -> {
                    _uiState.update {
                        it.copy(
                            exportInProgress = false,
                            wasSafExportCancelled = true
                        )
                    }
                }
                ExportResult.PermissionDenied -> {
                    _uiState.update {
                        it.copy(
                            exportInProgress = false,
                            errorMessage = "Akses ekspor ditolak."
                        )
                    }
                }
                is ExportResult.InvalidInput -> {
                    _uiState.update {
                        it.copy(
                            exportInProgress = false,
                            errorMessage = result.message
                        )
                    }
                }
                is ExportResult.StorageError -> {
                    val jobs = exportRepository.getExportJobs(session, businessId, limit = 15, offset = 0)
                    _uiState.update {
                        it.copy(
                            exportInProgress = false,
                            exportJobs = jobs,
                            errorMessage = result.message
                        )
                    }
                }
                is ExportResult.DatabaseError -> {
                    _uiState.update {
                        it.copy(
                            exportInProgress = false,
                            errorMessage = result.message
                        )
                    }
                }
                ExportResult.UnauthenticatedSession,
                ExportResult.InvalidSession,
                ExportResult.TenantMismatch -> {
                    _uiState.update {
                        it.copy(
                            exportInProgress = false,
                            permissionDenied = true,
                            errorMessage = "Sesi kedaluwarsa atau tidak valid."
                        )
                    }
                }
            }
        }
    }

    fun dismissFeedback() {
        _uiState.update {
            it.copy(
                exportSuccessMessage = null,
                wasSafExportCancelled = false,
                errorMessage = null
            )
        }
    }

    class Factory(
        private val reportRepositoryProvider: () -> ReportRepository,
        private val exportRepositoryProvider: () -> ExportRepository,
        private val sessionStoreProvider: () -> ProcessAuthSessionStore
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(ReportViewModel::class.java)) {
                return ReportViewModel(
                    reportRepository = reportRepositoryProvider(),
                    exportRepository = exportRepositoryProvider(),
                    sessionStore = sessionStoreProvider()
                ) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
