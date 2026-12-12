package com.nizamkhadijah.laundrymanagement.domain.customer

import com.nizamkhadijah.laundrymanagement.domain.model.CustomerPreference
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerPreferenceValueType
import java.util.Locale
import org.json.JSONArray

enum class FragrancePreferenceOption(val labelId: String) {
    TANPA_PARFUM("Tanpa parfum"),
    FRESH("Fresh"),
    FLORAL("Floral"),
    SOFT("Soft");

    companion object {
        fun fromStoredValueOrNull(raw: String): FragrancePreferenceOption? {
            return when (normalizeToken(raw)) {
                "tanpa_parfum", "tanpa_pewangi", "no_perfume", "none", "unscented", "non_parfum" ->
                    TANPA_PARFUM
                "fresh", "segar" -> FRESH
                "floral", "bunga" -> FLORAL
                "soft", "lembut" -> SOFT
                else -> null
            }
        }
    }
}

enum class WashHandlingPreferenceOption(val labelId: String) {
    PISAH_WARNA("Pisah warna"),
    PISAH_JENIS_KAIN("Pisah jenis kain"),
    PENANGANAN_KHUSUS("Penanganan khusus");

    companion object {
        fun fromStoredValueOrNull(raw: String): WashHandlingPreferenceOption? {
            return when (normalizeToken(raw)) {
                "pisah_warna", "separate_colors", "pisahkan_warna" -> PISAH_WARNA
                "pisah_jenis_kain", "pisah_kain", "separate_fabrics", "pisahkan_jenis_kain" ->
                    PISAH_JENIS_KAIN
                "penanganan_khusus", "special_handling", "khusus" -> PENANGANAN_KHUSUS
                else -> null
            }
        }
    }
}

enum class FinishingPreferenceOption(val labelId: String) {
    LIPAT("Lipat"),
    GANTUNG("Gantung");

    companion object {
        fun fromStoredValueOrNull(raw: String): FinishingPreferenceOption? {
            return when (normalizeToken(raw)) {
                "lipat", "fold", "folded" -> LIPAT
                "gantung", "hang", "hanger", "hanging" -> GANTUNG
                else -> null
            }
        }
    }
}

data class LegacyPreferenceItem(
    val preference: CustomerPreference,
    val displayValue: String,
    val isInvalidLegacy: Boolean
)

data class ParsedOperationalPreferences(
    val aroma: FragrancePreferenceOption? = null,
    val washHandlings: Set<WashHandlingPreferenceOption> = emptySet(),
    val finishing: FinishingPreferenceOption? = null,
    val specialNotes: String = "",
    val hasValidCanonicalAroma: Boolean = false,
    val hasValidCanonicalWashHandling: Boolean = false,
    val hasValidCanonicalFinishing: Boolean = false,
    val hasValidCanonicalSpecialNotes: Boolean = false,
    val legacyOtherPreferences: List<LegacyPreferenceItem> = emptyList()
) {
    val hasAnyOperationalPreference: Boolean
        get() = aroma != null || washHandlings.isNotEmpty() || finishing != null || specialNotes.isNotBlank()

    val hasAnyCanonicalOperationalRow: Boolean
        get() = hasValidCanonicalAroma ||
            hasValidCanonicalWashHandling ||
            hasValidCanonicalFinishing ||
            hasValidCanonicalSpecialNotes
}

object OperationalCustomerPreferences {

    const val KEY_AROMA_PARFUM = "aroma_parfum"
    const val KEY_PENANGANAN_CUCIAN = "penanganan_cucian"
    const val KEY_FINISHING = "finishing"
    const val KEY_CATATAN_KHUSUS = "catatan_khusus"

    private val AROMA_KEY_ALIASES = setOf(
        "aroma_parfum",
        "parfum",
        "parfum_favorit",
        "aroma",
        "fragrance",
        "perfume_aroma",
        "wangi"
    )

    private val WASH_HANDLING_KEY_ALIASES = setOf(
        "penanganan_cucian",
        "wash_handling",
        "handling",
        "penanganan"
    )

    private val FINISHING_KEY_ALIASES = setOf(
        "finishing",
        "lipat_gantung",
        "penyelesaian"
    )

    private val SPECIAL_NOTES_KEY_ALIASES = setOf(
        "catatan_khusus",
        "special_notes",
        "catatan_preferensi",
        "notes_khusus"
    )

    fun canonicalKeyGroupOrNull(rawKey: String): String? {
        return when (normalizeToken(rawKey)) {
            in AROMA_KEY_ALIASES -> KEY_AROMA_PARFUM
            in WASH_HANDLING_KEY_ALIASES -> KEY_PENANGANAN_CUCIAN
            in FINISHING_KEY_ALIASES -> KEY_FINISHING
            in SPECIAL_NOTES_KEY_ALIASES -> KEY_CATATAN_KHUSUS
            else -> null
        }
    }

    fun isCanonicalKey(rawKey: String, canonicalKey: String): Boolean {
        return rawKey.trim().equals(canonicalKey, ignoreCase = true)
    }

    fun serializeWashHandlings(selected: Set<WashHandlingPreferenceOption>): String {
        val ordered = WashHandlingPreferenceOption.entries.filter { it in selected }
        val jsonArray = JSONArray()
        ordered.forEach { jsonArray.put(it.labelId) }
        return jsonArray.toString()
    }

    fun isValidOperationalEntryForCanonicalKey(
        canonicalKey: String,
        valueType: CustomerPreferenceValueType,
        rawValue: String
    ): Boolean {
        return when (canonicalKey) {
            KEY_AROMA_PARFUM ->
                valueType == CustomerPreferenceValueType.STRING &&
                    FragrancePreferenceOption.fromStoredValueOrNull(rawValue) != null
            KEY_PENANGANAN_CUCIAN ->
                parseWashHandlingJsonOrNull(valueType, rawValue) != null
            KEY_FINISHING ->
                valueType == CustomerPreferenceValueType.STRING &&
                    FinishingPreferenceOption.fromStoredValueOrNull(rawValue) != null
            KEY_CATATAN_KHUSUS ->
                valueType == CustomerPreferenceValueType.STRING && rawValue.trim().isNotEmpty()
            else -> false
        }
    }

    fun parse(preferences: List<CustomerPreference>): ParsedOperationalPreferences {
        var aroma: FragrancePreferenceOption? = null
        var aromaFromCanonical = false
        var hasValidCanonicalAroma = false

        var washHandlings: Set<WashHandlingPreferenceOption> = emptySet()
        var washFromCanonical = false
        var hasValidCanonicalWash = false

        var finishing: FinishingPreferenceOption? = null
        var finishingFromCanonical = false
        var hasValidCanonicalFinishing = false

        var specialNotes = ""
        var notesFromCanonical = false
        var hasValidCanonicalNotes = false

        val legacyOther = mutableListOf<LegacyPreferenceItem>()

        val orderedPreferences = preferences.sortedByDescending { pref ->
            isCanonicalKey(pref.preferenceKey, KEY_AROMA_PARFUM) ||
                isCanonicalKey(pref.preferenceKey, KEY_PENANGANAN_CUCIAN) ||
                isCanonicalKey(pref.preferenceKey, KEY_FINISHING) ||
                isCanonicalKey(pref.preferenceKey, KEY_CATATAN_KHUSUS)
        }

        for (pref in orderedPreferences) {
            val isExactAromaKey = isCanonicalKey(pref.preferenceKey, KEY_AROMA_PARFUM)
            val isExactWashKey = isCanonicalKey(pref.preferenceKey, KEY_PENANGANAN_CUCIAN)
            val isExactFinishingKey = isCanonicalKey(pref.preferenceKey, KEY_FINISHING)
            val isExactNotesKey = isCanonicalKey(pref.preferenceKey, KEY_CATATAN_KHUSUS)

            when (canonicalKeyGroupOrNull(pref.preferenceKey)) {
                KEY_AROMA_PARFUM -> {
                    val parsed = if (pref.valueType == CustomerPreferenceValueType.STRING) {
                        FragrancePreferenceOption.fromStoredValueOrNull(pref.preferenceValue)
                    } else {
                        null
                    }
                    if (parsed != null) {
                        if (isExactAromaKey) {
                            aroma = parsed
                            aromaFromCanonical = true
                            hasValidCanonicalAroma = true
                        } else if (!aromaFromCanonical && aroma == null) {
                            aroma = parsed
                        } else {
                            legacyOther.add(
                                LegacyPreferenceItem(
                                    preference = pref,
                                    displayValue = safeDisplayLegacyValue(pref),
                                    isInvalidLegacy = false
                                )
                            )
                        }
                    } else {
                        legacyOther.add(
                            LegacyPreferenceItem(
                                preference = pref,
                                displayValue = safeDisplayLegacyValue(pref),
                                isInvalidLegacy = true
                            )
                        )
                    }
                }

                KEY_PENANGANAN_CUCIAN -> {
                    val parsed = parseWashHandlingJsonOrNull(pref.valueType, pref.preferenceValue)
                    if (parsed != null) {
                        if (isExactWashKey) {
                            washHandlings = parsed
                            washFromCanonical = true
                            hasValidCanonicalWash = true
                        } else if (!washFromCanonical && washHandlings.isEmpty()) {
                            washHandlings = parsed
                        } else {
                            legacyOther.add(
                                LegacyPreferenceItem(
                                    preference = pref,
                                    displayValue = safeDisplayLegacyValue(pref),
                                    isInvalidLegacy = false
                                )
                            )
                        }
                    } else {
                        legacyOther.add(
                            LegacyPreferenceItem(
                                preference = pref,
                                displayValue = safeDisplayLegacyValue(pref),
                                isInvalidLegacy = true
                            )
                        )
                    }
                }

                KEY_FINISHING -> {
                    val parsed = if (pref.valueType == CustomerPreferenceValueType.STRING) {
                        FinishingPreferenceOption.fromStoredValueOrNull(pref.preferenceValue)
                    } else {
                        null
                    }
                    if (parsed != null) {
                        if (isExactFinishingKey) {
                            finishing = parsed
                            finishingFromCanonical = true
                            hasValidCanonicalFinishing = true
                        } else if (!finishingFromCanonical && finishing == null) {
                            finishing = parsed
                        } else {
                            legacyOther.add(
                                LegacyPreferenceItem(
                                    preference = pref,
                                    displayValue = safeDisplayLegacyValue(pref),
                                    isInvalidLegacy = false
                                )
                            )
                        }
                    } else {
                        legacyOther.add(
                            LegacyPreferenceItem(
                                preference = pref,
                                displayValue = safeDisplayLegacyValue(pref),
                                isInvalidLegacy = true
                            )
                        )
                    }
                }

                KEY_CATATAN_KHUSUS -> {
                    val trimmed = pref.preferenceValue.trim()
                    val isValid = pref.valueType == CustomerPreferenceValueType.STRING && trimmed.isNotEmpty()
                    if (isValid) {
                        if (isExactNotesKey) {
                            specialNotes = trimmed
                            notesFromCanonical = true
                            hasValidCanonicalNotes = true
                        } else if (!notesFromCanonical && specialNotes.isEmpty()) {
                            specialNotes = trimmed
                        } else {
                            legacyOther.add(
                                LegacyPreferenceItem(
                                    preference = pref,
                                    displayValue = safeDisplayLegacyValue(pref),
                                    isInvalidLegacy = false
                                )
                            )
                        }
                    } else {
                        legacyOther.add(
                            LegacyPreferenceItem(
                                preference = pref,
                                displayValue = safeDisplayLegacyValue(pref),
                                isInvalidLegacy = true
                            )
                        )
                    }
                }

                else -> {
                    val isInvalidLegacy = !isStoredValueStructurallyValid(pref)
                    legacyOther.add(
                        LegacyPreferenceItem(
                            preference = pref,
                            displayValue = safeDisplayLegacyValue(pref),
                            isInvalidLegacy = isInvalidLegacy
                        )
                    )
                }
            }
        }

        return ParsedOperationalPreferences(
            aroma = aroma,
            washHandlings = washHandlings,
            finishing = finishing,
            specialNotes = specialNotes,
            hasValidCanonicalAroma = hasValidCanonicalAroma,
            hasValidCanonicalWashHandling = hasValidCanonicalWash,
            hasValidCanonicalFinishing = hasValidCanonicalFinishing,
            hasValidCanonicalSpecialNotes = hasValidCanonicalNotes,
            legacyOtherPreferences = legacyOther
        )
    }

    private fun parseWashHandlingJsonOrNull(
        valueType: CustomerPreferenceValueType,
        rawValue: String
    ): Set<WashHandlingPreferenceOption>? {
        if (valueType != CustomerPreferenceValueType.JSON) return null
        return runCatching {
            val arr = JSONArray(rawValue.trim())
            if (arr.length() == 0) return null
            val result = linkedSetOf<WashHandlingPreferenceOption>()
            for (i in 0 until arr.length()) {
                val item = arr.opt(i) as? String ?: return null
                val mapped = WashHandlingPreferenceOption.fromStoredValueOrNull(item) ?: return null
                result.add(mapped)
            }
            if (result.isEmpty()) null else result.toSet()
        }.getOrNull()
    }

    private fun isStoredValueStructurallyValid(pref: CustomerPreference): Boolean {
        return CustomerPreferenceValidator.validateAndCanonicalize(
            rawKey = pref.preferenceKey,
            rawValue = pref.preferenceValue,
            valueType = pref.valueType
        ) is CustomerPreferenceValidator.ValidationResult.Valid
    }

    private fun safeDisplayLegacyValue(pref: CustomerPreference): String {
        val raw = pref.preferenceValue.trim()
        if (raw.isEmpty()) return "-"
        if (pref.valueType == CustomerPreferenceValueType.JSON) {
            runCatching {
                val arr = JSONArray(raw)
                val items = (0 until arr.length()).map { idx -> arr.opt(idx)?.toString().orEmpty() }
                    .filter { it.isNotBlank() }
                if (items.isNotEmpty()) return items.joinToString(", ")
            }
        }
        return raw
    }
}

private fun normalizeToken(raw: String): String {
    return raw.trim()
        .lowercase(Locale.ROOT)
        .replace(Regex("[^a-z0-9]+"), "_")
        .trim('_')
}
