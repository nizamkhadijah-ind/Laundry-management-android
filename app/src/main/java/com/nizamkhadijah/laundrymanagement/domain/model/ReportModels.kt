package com.nizamkhadijah.laundrymanagement.domain.model

import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

enum class ReportPeriod {
    TODAY,
    LAST_7_DAYS,
    THIS_MONTH,
    PREVIOUS_MONTH,
    CUSTOM
}

enum class ReportExportType {
    CUSTOMERS,
    ORDERS,
    PAYMENTS,
    REPORT
}

enum class ReportExportFormat(
    val extension: String,
    val mimeType: String
) {
    CSV("csv", "text/csv"),
    XLSX("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
    PDF("pdf", "application/pdf")
}

data class DateRange(
    val startUtcMillis: Long,
    val endUtcMillis: Long
) {
    fun isValid(): Boolean = startUtcMillis >= 0L && endUtcMillis > startUtcMillis
}

data class FinancialReportData(
    val orderValue: Long,
    val actualReceiptsConfirmed: Long,
    val pendingPayments: Long,
    val depositUsage: Long,
    val creditUsage: Long,
    val openReceivables: Long,
    val realizedRefunds: Long,
    val activeCashBalance: Long,
    val isAvailable: Boolean = true
)

data class OperationalReportData(
    val totalOrdersCount: Int,
    val orderStatusDistribution: Map<String, Int>,
    val totalOrderValue: Long,
    val productionSummary: Map<String, Int>,
    val handoverSummary: Map<String, Int>,
    val isAvailable: Boolean = true
)

data class CustomerReportData(
    val newCustomersCount: Int,
    val customersWithOrdersCount: Int,
    val repeatTransactionCustomersCount: Int,
    val activeCustomersCount: Int,
    val isAvailable: Boolean = true
)

data class BusinessReportSummary(
    val period: ReportPeriod,
    val dateRange: DateRange,
    val operational: OperationalReportData,
    val financial: FinancialReportData,
    val customer: CustomerReportData,
    val snapshotTimestamp: Long,
    val businessTimezone: String = DEFAULT_BUSINESS_TIMEZONE,
    val actorRole: UserRole = UserRole.OWNER
)

object ReportDateRangeCalculator {
    fun resolveZoneIdOrNull(rawTimezone: String?): ZoneId? {
        val timezoneId = rawTimezone?.trim().orEmpty().ifEmpty { DEFAULT_BUSINESS_TIMEZONE }
        return try {
            ZoneId.of(timezoneId)
        } catch (_: DateTimeException) {
            null
        }
    }

    /**
     * Computes half-open `[startUtcMillis, endUtcMillis)` in the business timezone.
     */
    fun computeDateRange(
        period: ReportPeriod,
        customRange: DateRange?,
        zoneId: ZoneId,
        nowMillis: Long
    ): DateRange? {
        val nowZdt = ZonedDateTime.ofInstant(Instant.ofEpochMilli(nowMillis), zoneId)
        val todayStart = nowZdt.toLocalDate().atStartOfDay(zoneId)

        return when (period) {
            ReportPeriod.TODAY -> {
                DateRange(
                    startUtcMillis = todayStart.toInstant().toEpochMilli(),
                    endUtcMillis = todayStart.plusDays(1).toInstant().toEpochMilli()
                )
            }
            ReportPeriod.LAST_7_DAYS -> {
                val start = todayStart.minusDays(6)
                DateRange(
                    startUtcMillis = start.toInstant().toEpochMilli(),
                    endUtcMillis = todayStart.plusDays(1).toInstant().toEpochMilli()
                )
            }
            ReportPeriod.THIS_MONTH -> {
                val start = todayStart.withDayOfMonth(1)
                DateRange(
                    startUtcMillis = start.toInstant().toEpochMilli(),
                    endUtcMillis = start.plusMonths(1).toInstant().toEpochMilli()
                )
            }
            ReportPeriod.PREVIOUS_MONTH -> {
                val end = todayStart.withDayOfMonth(1)
                val start = end.minusMonths(1)
                DateRange(
                    startUtcMillis = start.toInstant().toEpochMilli(),
                    endUtcMillis = end.toInstant().toEpochMilli()
                )
            }
            ReportPeriod.CUSTOM -> {
                customRange?.takeIf { it.isValid() }
            }
        }
    }

    /**
     * Converts inclusive local dates `[startDate, endDate]` in business timezone
     * into half-open `[startUtcMillis, endUtcMillis)`.
     */
    fun fromInclusiveLocalDates(
        startDate: LocalDate,
        endDate: LocalDate,
        zoneId: ZoneId
    ): DateRange? {
        if (endDate.isBefore(startDate)) return null
        val startMillis = startDate.atStartOfDay(zoneId).toInstant().toEpochMilli()
        val endMillis = endDate.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
        return DateRange(startUtcMillis = startMillis, endUtcMillis = endMillis)
    }
}
