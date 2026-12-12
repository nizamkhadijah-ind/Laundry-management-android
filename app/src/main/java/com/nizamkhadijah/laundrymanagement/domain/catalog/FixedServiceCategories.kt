package com.nizamkhadijah.laundrymanagement.domain.catalog

import java.util.Locale

enum class FixedServiceCategory(
    val code: String,
    val displayName: String,
    val sortOrder: Int
) {
    KILOAN(
        code = "KILOAN",
        displayName = "Kiloan",
        sortOrder = 0
    ),
    SATUAN(
        code = "SATUAN",
        displayName = "Satuan",
        sortOrder = 1
    ),
    SEPATU(
        code = "SEPATU",
        displayName = "Sepatu",
        sortOrder = 2
    ),
    TAS(
        code = "TAS",
        displayName = "Tas",
        sortOrder = 3
    ),
    BEDCOVER_KARPET(
        code = "BEDCOVER_KARPET",
        displayName = "Bedcover & Karpet",
        sortOrder = 4
    ),
    LAINNYA(
        code = "LAINNYA",
        displayName = "Lainnya",
        sortOrder = 5
    );

    companion object {
        private val WORD_TAS_REGEX = Regex("\\btas\\b")

        fun fromCodeOrNull(rawCode: String?): FixedServiceCategory? {
            val normalized = rawCode?.trim()?.uppercase(Locale.ROOT)?.replace(Regex("[\\s\\-]+"), "_")
                ?.takeIf { it.isNotEmpty() }
                ?: return null
            return entries.firstOrNull { it.code == normalized }
        }

        fun resolveFromCategory(code: String?, name: String?): FixedServiceCategory {
            fromCodeOrNull(code)?.let { return it }

            val normalizedCode = code?.trim()?.uppercase(Locale.ROOT)
                ?.replace(Regex("[\\s\\-]+"), "_")
                .orEmpty()
            val normalizedName = name?.trim()?.lowercase(Locale.ROOT).orEmpty()

            return when {
                normalizedCode == "KIL" ||
                    normalizedCode.startsWith("KILO") ||
                    normalizedName.contains("kiloan") -> KILOAN
                normalizedCode == "SAT" ||
                    normalizedCode.startsWith("SATU") ||
                    normalizedName.contains("satuan") -> SATUAN
                normalizedCode == "SPT" ||
                    normalizedCode.contains("SEPATU") ||
                    normalizedName.contains("sepatu") -> SEPATU
                normalizedCode == "TAS" ||
                    WORD_TAS_REGEX.containsMatchIn(normalizedName) -> TAS
                normalizedCode == "BC" ||
                    normalizedCode == "KPT" ||
                    normalizedCode.contains("BEDCOVER") ||
                    normalizedCode.contains("KARPET") ||
                    normalizedName.contains("bedcover") ||
                    normalizedName.contains("karpet") -> BEDCOVER_KARPET
                normalizedCode == "OTH" ||
                    normalizedCode == "OTHER" ||
                    normalizedCode == "LAIN" ||
                    normalizedName.contains("lainnya") -> LAINNYA
                else -> LAINNYA
            }
        }
    }
}
