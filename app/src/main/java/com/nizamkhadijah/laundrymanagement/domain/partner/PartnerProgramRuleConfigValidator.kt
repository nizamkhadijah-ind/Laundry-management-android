package com.nizamkhadijah.laundrymanagement.domain.partner

import android.util.JsonReader
import android.util.JsonToken
import java.io.IOException
import java.io.StringReader

/**
 * Strict application-layer JSON object validator for E12 `partner_program_rules.rule_config`.
 *
 * Uses `android.util.JsonReader` (available since API 11; compatible with `minSdk = 26`) in strict
 * mode (`isLenient = false`) so validation does not depend on SQLite JSON1 extensions
 * (`json_valid` / `json_type`), which are unavailable on Android API 26–33 system SQLite.
 *
 * Note: This validator guarantees RFC 8259 JSON object syntax only. It intentionally does NOT
 * invent or enforce a `CREDIT` field schema, as no normative field schema is yet defined in
 * `DEC-142` / `DOMAIN_E_PHYSICAL_DATABASE_SPECIFICATION.md`.
 */
object PartnerProgramRuleConfigValidator {

    private const val MAX_NESTING_DEPTH = 64
    private val JSON_NUMBER_REGEX = Regex("^-?(?:0|[1-9]\\d*)(?:\\.\\d+)?(?:[eE][+-]?\\d+)?$")

    sealed interface ValidationResult {
        data object Valid : ValidationResult
        data class Invalid(val reason: String) : ValidationResult
    }

    fun validate(rawRuleConfig: String): ValidationResult {
        if (rawRuleConfig.isBlank()) {
            return ValidationResult.Invalid("rule_config tidak boleh kosong atau hanya berisi whitespace.")
        }
        if (rawRuleConfig[0] == '\uFEFF') {
            return ValidationResult.Invalid("rule_config tidak boleh diawali UTF-8 BOM.")
        }

        return try {
            JsonReader(StringReader(rawRuleConfig)).use { reader ->
                reader.isLenient = false
                if (reader.peek() != JsonToken.BEGIN_OBJECT) {
                    return ValidationResult.Invalid("rule_config harus berupa JSON object pada root.")
                }
                consumeObject(reader, depth = 0)
                if (reader.peek() != JsonToken.END_DOCUMENT) {
                    return ValidationResult.Invalid("rule_config mengandung token tambahan setelah root JSON object.")
                }
            }
            ValidationResult.Valid
        } catch (e: IOException) {
            ValidationResult.Invalid("rule_config bukan JSON object yang valid: ${e.message ?: "malformed JSON"}")
        } catch (e: IllegalStateException) {
            ValidationResult.Invalid("rule_config memiliki struktur JSON tidak valid: ${e.message ?: "invalid state"}")
        } catch (e: IllegalArgumentException) {
            ValidationResult.Invalid("rule_config tidak memenuhi batas struktur JSON: ${e.message ?: "invalid structure"}")
        }
    }

    fun isValidRuleConfigObject(rawRuleConfig: String): Boolean {
        return validate(rawRuleConfig) is ValidationResult.Valid
    }

    fun requireValidRuleConfigObject(rawRuleConfig: String) {
        when (val result = validate(rawRuleConfig)) {
            ValidationResult.Valid -> Unit
            is ValidationResult.Invalid -> throw IllegalArgumentException(result.reason)
        }
    }

    private fun consumeObject(reader: JsonReader, depth: Int) {
        require(depth < MAX_NESTING_DEPTH) {
            "Kedalaman nesting JSON melebihi batas $MAX_NESTING_DEPTH."
        }
        reader.beginObject()
        val seenKeys = HashSet<String>()
        while (reader.hasNext()) {
            val name = reader.nextName()
            if (!seenKeys.add(name)) {
                throw IllegalArgumentException("rule_config mengandung key JSON duplikat: '$name'.")
            }
            consumeValue(reader, depth + 1)
        }
        reader.endObject()
    }

    private fun consumeArray(reader: JsonReader, depth: Int) {
        require(depth < MAX_NESTING_DEPTH) {
            "Kedalaman nesting JSON melebihi batas $MAX_NESTING_DEPTH."
        }
        reader.beginArray()
        while (reader.hasNext()) {
            consumeValue(reader, depth + 1)
        }
        reader.endArray()
    }

    private fun consumeValue(reader: JsonReader, depth: Int) {
        when (reader.peek()) {
            JsonToken.BEGIN_OBJECT -> consumeObject(reader, depth)
            JsonToken.BEGIN_ARRAY -> consumeArray(reader, depth)
            JsonToken.STRING -> reader.nextString()
            JsonToken.NUMBER -> {
                val rawNumber = reader.nextString()
                if (!JSON_NUMBER_REGEX.matches(rawNumber)) {
                    throw IOException("Literal angka JSON tidak valid: '$rawNumber'")
                }
            }
            JsonToken.BOOLEAN -> reader.nextBoolean()
            JsonToken.NULL -> reader.nextNull()
            else -> throw IOException("Token JSON tidak terduga: ${reader.peek()}")
        }
    }
}
