package com.nizamkhadijah.laundrymanagement.domain.customer

import com.nizamkhadijah.laundrymanagement.domain.model.CustomerPreferenceValueType
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

/**
 * Validates and canonicalizes B3 `customer_preferences` entries in Kotlin without relying on
 * SQLite JSON1 extensions, and enforces the 4 KiB (4096-byte UTF-8) payload limit.
 */
object CustomerPreferenceValidator {

    const val MAX_VALUE_UTF8_BYTES = 4096

    sealed interface ValidationResult {
        data class Valid(
            val normalizedKey: String,
            val canonicalValue: String,
            val valueType: CustomerPreferenceValueType
        ) : ValidationResult

        data class Invalid(val message: String) : ValidationResult
    }

    fun validateAndCanonicalize(
        rawKey: String,
        rawValue: String,
        valueType: CustomerPreferenceValueType
    ): ValidationResult {
        val normalizedKey = rawKey.trim()
        if (normalizedKey.isEmpty()) {
            return ValidationResult.Invalid("Kunci preferensi tidak boleh kosong.")
        }

        val trimmedValue = rawValue.trim()
        val canonicalValue = when (valueType) {
            CustomerPreferenceValueType.STRING -> {
                if (trimmedValue.isEmpty()) {
                    return ValidationResult.Invalid("Nilai preferensi teks tidak boleh kosong.")
                }
                trimmedValue
            }
            CustomerPreferenceValueType.INTEGER -> {
                val parsed = trimmedValue.toLongOrNull()
                    ?: return ValidationResult.Invalid(
                        "Nilai preferensi INTEGER harus berupa bilangan bulat 64-bit yang valid."
                    )
                parsed.toString()
            }
            CustomerPreferenceValueType.BOOLEAN -> {
                when (trimmedValue.lowercase(Locale.ROOT)) {
                    "true" -> "true"
                    "false" -> "false"
                    else -> return ValidationResult.Invalid(
                        "Nilai preferensi BOOLEAN harus bernilai true atau false."
                    )
                }
            }
            CustomerPreferenceValueType.JSON -> {
                if (trimmedValue.isEmpty()) {
                    return ValidationResult.Invalid("Nilai preferensi JSON tidak boleh kosong.")
                }
                canonicalizeJsonOrNull(trimmedValue)
                    ?: return ValidationResult.Invalid(
                        "Nilai preferensi JSON tidak valid (harus objek atau array JSON yang valid)."
                    )
            }
        }

        val byteCount = canonicalValue.toByteArray(Charsets.UTF_8).size
        if (byteCount > MAX_VALUE_UTF8_BYTES) {
            return ValidationResult.Invalid(
                "Ukuran nilai preferensi ($byteCount byte UTF-8) melebihi batas maksimum $MAX_VALUE_UTF8_BYTES byte."
            )
        }

        return ValidationResult.Valid(
            normalizedKey = normalizedKey,
            canonicalValue = canonicalValue,
            valueType = valueType
        )
    }

    private fun canonicalizeJsonOrNull(raw: String): String? {
        return runCatching {
            val tokener = JSONTokener(raw)
            val root = tokener.nextValue()
            if (tokener.more()) {
                val nextChar = tokener.nextClean()
                if (nextChar != '\u0000') {
                    return null
                }
            }
            when (root) {
                is JSONObject -> serializeCanonicalJsonObject(root)
                is JSONArray -> serializeCanonicalJsonArray(root)
                else -> null
            }
        }.getOrNull()
    }

    private fun serializeCanonicalJsonObject(obj: JSONObject): String {
        val sortedKeys = mutableListOf<String>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            sortedKeys.add(keys.next())
        }
        sortedKeys.sort()

        val sb = StringBuilder()
        sb.append('{')
        sortedKeys.forEachIndexed { idx, key ->
            if (idx > 0) sb.append(',')
            sb.append(JSONObject.quote(key))
            sb.append(':')
            sb.append(serializeJsonValue(obj.get(key)))
        }
        sb.append('}')
        return sb.toString()
    }

    private fun serializeCanonicalJsonArray(arr: JSONArray): String {
        val sb = StringBuilder()
        sb.append('[')
        for (i in 0 until arr.length()) {
            if (i > 0) sb.append(',')
            sb.append(serializeJsonValue(arr.get(i)))
        }
        sb.append(']')
        return sb.toString()
    }

    private fun serializeJsonValue(value: Any?): String {
        return when (value) {
            null, JSONObject.NULL -> "null"
            is Boolean -> value.toString()
            is Number -> JSONObject.numberToString(value)
            is String -> JSONObject.quote(value)
            is JSONObject -> serializeCanonicalJsonObject(value)
            is JSONArray -> serializeCanonicalJsonArray(value)
            else -> JSONObject.quote(value.toString())
        }
    }
}
