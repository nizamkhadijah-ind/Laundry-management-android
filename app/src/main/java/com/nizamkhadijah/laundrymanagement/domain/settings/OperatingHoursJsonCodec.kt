package com.nizamkhadijah.laundrymanagement.domain.settings

import android.util.JsonReader
import android.util.JsonToken
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessSettingConstants
import com.nizamkhadijah.laundrymanagement.domain.model.DayOperatingHours
import com.nizamkhadijah.laundrymanagement.domain.model.OperatingHoursDayOfWeek
import com.nizamkhadijah.laundrymanagement.domain.model.OperatingHoursSchedule
import java.io.StringReader
import java.util.EnumMap
import java.util.Locale

sealed interface OperatingHoursCanonicalResult {
    data class Valid(
        val schedule: OperatingHoursSchedule,
        val canonicalJson: String
    ) : OperatingHoursCanonicalResult

    data class Invalid(val message: String) : OperatingHoursCanonicalResult
}

/**
 * Strict validator and deterministic canonical serializer for `business.operating_hours`.
 *
 * Contract (DOC-044):
 * - Only `business.operating_hours` with `value_type = JSON` is active.
 * - Default canonical value is `{"schema_version":1,"configured":false,"days":{}}`.
 * - Rejects malformed JSON, wrong `schema_version`, missing/extra/duplicate keys, invalid HH:mm,
 *   cross-midnight or zero-length intervals, non-null times when closed, secret-like keys, and
 *   canonical payloads exceeding 4096 UTF-8 bytes.
 */
object OperatingHoursJsonCodec {

    private const val MAX_RAW_INPUT_BYTES = 16 * 1024

    private val expectedRootKeys = setOf("schema_version", "configured", "days")
    private val expectedDayKeys = setOf("is_open", "open_time", "close_time")
    private val timeRegex = Regex("^(\\d{2}):(\\d{2})$")
    private val exactIntegerRegex = Regex("^-?(0|[1-9]\\d*)$")

    private val forbiddenKeyNames = setOf(
        "pin",
        "temporary_pin",
        "temp_pin",
        "new_pin",
        "old_pin",
        "pin_hash",
        "pin_salt",
        "password",
        "passcode",
        "token",
        "access_token",
        "refresh_token",
        "secret",
        "api_key",
        "credential",
        "credentials",
        "private_key",
        "key_material"
    )

    fun isAllowedSettingKey(settingKey: String): Boolean {
        return settingKey in BusinessSettingConstants.ACTIVE_SETTING_KEYS
    }

    fun validateAndCanonicalize(rawJson: String): OperatingHoursCanonicalResult {
        if (rawJson.isBlank()) {
            return OperatingHoursCanonicalResult.Invalid("Payload JSON jam operasional tidak boleh kosong.")
        }
        if (rawJson.startsWith('\uFEFF')) {
            return OperatingHoursCanonicalResult.Invalid("Payload JSON tidak boleh diawali UTF-8 BOM.")
        }
        val rawBytes = rawJson.toByteArray(Charsets.UTF_8).size
        if (rawBytes > MAX_RAW_INPUT_BYTES) {
            return OperatingHoursCanonicalResult.Invalid("Payload JSON melebihi batas ukuran input.")
        }

        val reader = JsonReader(StringReader(rawJson)).apply {
            isLenient = false
        }

        return try {
            reader.use { json ->
                if (json.peek() != JsonToken.BEGIN_OBJECT) {
                    return OperatingHoursCanonicalResult.Invalid("Root JSON jam operasional harus berupa object.")
                }

                json.beginObject()
                val seenRootKeys = LinkedHashSet<String>()
                var schemaVersion: Int? = null
                var configured: Boolean? = null
                var parsedDays: Map<OperatingHoursDayOfWeek, DayOperatingHours>? = null

                while (json.hasNext()) {
                    val key = json.nextName()
                    if (!seenRootKeys.add(key)) {
                        return OperatingHoursCanonicalResult.Invalid("Kunci root duplikat pada JSON: $key")
                    }
                    ensureSafeKeyName(key)?.let { err ->
                        return OperatingHoursCanonicalResult.Invalid(err)
                    }
                    if (key !in expectedRootKeys) {
                        return OperatingHoursCanonicalResult.Invalid("Kunci root tidak dikenali pada JSON jam operasional: $key")
                    }

                    when (key) {
                        "schema_version" -> {
                            if (json.peek() != JsonToken.NUMBER) {
                                return OperatingHoursCanonicalResult.Invalid("schema_version wajib berupa integer 1.")
                            }
                            val rawNumber = json.nextString()
                            if (!exactIntegerRegex.matches(rawNumber)) {
                                return OperatingHoursCanonicalResult.Invalid("schema_version wajib berupa integer baku: $rawNumber")
                            }
                            val parsedVersion = rawNumber.toIntOrNull()
                            if (parsedVersion != BusinessSettingConstants.OPERATING_HOURS_SCHEMA_VERSION) {
                                return OperatingHoursCanonicalResult.Invalid(
                                    "schema_version tidak didukung: $rawNumber (harus ${BusinessSettingConstants.OPERATING_HOURS_SCHEMA_VERSION})."
                                )
                            }
                            schemaVersion = parsedVersion
                        }

                        "configured" -> {
                            if (json.peek() != JsonToken.BOOLEAN) {
                                return OperatingHoursCanonicalResult.Invalid("Field configured wajib boolean.")
                            }
                            configured = json.nextBoolean()
                        }

                        "days" -> {
                            parsedDays = parseDaysObject(json)
                        }
                    }
                }
                json.endObject()

                if (json.peek() != JsonToken.END_DOCUMENT) {
                    return OperatingHoursCanonicalResult.Invalid("Terdapat token tambahan di luar root object JSON.")
                }

                if (seenRootKeys != expectedRootKeys || schemaVersion == null || configured == null || parsedDays == null) {
                    return OperatingHoursCanonicalResult.Invalid(
                        "Root object wajib memiliki tepat field schema_version, configured, dan days."
                    )
                }

                val schedule = OperatingHoursSchedule(
                    schemaVersion = schemaVersion,
                    configured = configured,
                    days = parsedDays
                )
                validateAndSerialize(schedule)
            }
        } catch (e: ValidationException) {
            OperatingHoursCanonicalResult.Invalid(e.message ?: "Payload JSON jam operasional tidak valid.")
        } catch (e: Exception) {
            OperatingHoursCanonicalResult.Invalid("JSON jam operasional malformed: ${e.message ?: "kesalahan parsing"}")
        }
    }

    fun validateAndSerialize(schedule: OperatingHoursSchedule): OperatingHoursCanonicalResult {
        if (schedule.schemaVersion != BusinessSettingConstants.OPERATING_HOURS_SCHEMA_VERSION) {
            return OperatingHoursCanonicalResult.Invalid(
                "schema_version tidak didukung: ${schedule.schemaVersion}."
            )
        }

        if (!schedule.configured) {
            if (schedule.days.isNotEmpty()) {
                return OperatingHoursCanonicalResult.Invalid(
                    "Jika configured=false, object days harus kosong {}."
                )
            }
        } else {
            if (schedule.days.size != OperatingHoursDayOfWeek.entries.size ||
                !schedule.days.keys.containsAll(OperatingHoursDayOfWeek.entries)
            ) {
                return OperatingHoursCanonicalResult.Invalid(
                    "Jika configured=true, days wajib memuat tepat 7 hari MONDAY sampai SUNDAY."
                )
            }
            for ((day, hours) in schedule.days) {
                validateDayOperatingHours(day, hours)?.let { err ->
                    return OperatingHoursCanonicalResult.Invalid(err)
                }
            }
        }

        val orderedDays = EnumMap<OperatingHoursDayOfWeek, DayOperatingHours>(OperatingHoursDayOfWeek::class.java)
        for (day in OperatingHoursDayOfWeek.entries) {
            schedule.days[day]?.let { orderedDays[day] = it }
        }
        val normalizedSchedule = OperatingHoursSchedule(
            schemaVersion = BusinessSettingConstants.OPERATING_HOURS_SCHEMA_VERSION,
            configured = schedule.configured,
            days = orderedDays.toMap()
        )
        val canonicalJson = serializeCanonicalUnchecked(normalizedSchedule)
        val utf8Bytes = canonicalJson.toByteArray(Charsets.UTF_8).size
        if (utf8Bytes > BusinessSettingConstants.MAX_OPERATING_HOURS_JSON_BYTES) {
            return OperatingHoursCanonicalResult.Invalid(
                "Ukuran canonical JSON ($utf8Bytes byte) melebihi batas ${BusinessSettingConstants.MAX_OPERATING_HOURS_JSON_BYTES} byte."
            )
        }

        return OperatingHoursCanonicalResult.Valid(
            schedule = normalizedSchedule,
            canonicalJson = canonicalJson
        )
    }

    private fun parseDaysObject(json: JsonReader): Map<OperatingHoursDayOfWeek, DayOperatingHours> {
        if (json.peek() != JsonToken.BEGIN_OBJECT) {
            throw ValidationException("Field days wajib berupa JSON object.")
        }
        json.beginObject()
        val daysMap = EnumMap<OperatingHoursDayOfWeek, DayOperatingHours>(OperatingHoursDayOfWeek::class.java)
        val seenRawKeys = HashSet<String>()

        while (json.hasNext()) {
            val rawDayKey = json.nextName()
            if (!seenRawKeys.add(rawDayKey)) {
                throw ValidationException("Hari duplikat pada object days: $rawDayKey")
            }
            ensureSafeKeyName(rawDayKey)?.let { err ->
                throw ValidationException(err)
            }
            val dayEnum = OperatingHoursDayOfWeek.fromJsonKeyOrNull(rawDayKey)
                ?: throw ValidationException("Nama hari tidak valid pada days: $rawDayKey")
            daysMap[dayEnum] = parseSingleDayObject(json, dayEnum)
        }

        json.endObject()
        return daysMap
    }

    private fun parseSingleDayObject(
        json: JsonReader,
        day: OperatingHoursDayOfWeek
    ): DayOperatingHours {
        if (json.peek() != JsonToken.BEGIN_OBJECT) {
            throw ValidationException("Entri hari ${day.name} wajib berupa JSON object.")
        }
        json.beginObject()
        val seenKeys = LinkedHashSet<String>()
        var isOpen: Boolean? = null
        var openTime: String? = null
        var closeTime: String? = null

        while (json.hasNext()) {
            val key = json.nextName()
            if (!seenKeys.add(key)) {
                throw ValidationException("Kunci duplikat pada hari ${day.name}: $key")
            }
            ensureSafeKeyName(key)?.let { err ->
                throw ValidationException(err)
            }
            if (key !in expectedDayKeys) {
                throw ValidationException("Kunci tidak dikenal pada hari ${day.name}: $key")
            }

            when (key) {
                "is_open" -> {
                    if (json.peek() != JsonToken.BOOLEAN) {
                        throw ValidationException("is_open pada ${day.name} wajib boolean.")
                    }
                    isOpen = json.nextBoolean()
                }

                "open_time" -> {
                    openTime = readNullableStringToken(json, "${day.name}.open_time")
                }

                "close_time" -> {
                    closeTime = readNullableStringToken(json, "${day.name}.close_time")
                }
            }
        }
        json.endObject()

        if (seenKeys != expectedDayKeys || isOpen == null) {
            throw ValidationException(
                "Entri hari ${day.name} wajib memiliki tepat field is_open, open_time, dan close_time."
            )
        }

        val dayHours = DayOperatingHours(
            isOpen = isOpen,
            openTime = openTime,
            closeTime = closeTime
        )
        validateDayOperatingHours(day, dayHours)?.let { err ->
            throw ValidationException(err)
        }
        return dayHours
    }

    private fun readNullableStringToken(json: JsonReader, fieldLabel: String): String? {
        return when (json.peek()) {
            JsonToken.NULL -> {
                json.nextNull()
                null
            }
            JsonToken.STRING -> json.nextString()
            else -> throw ValidationException("Field $fieldLabel wajib berupa string HH:mm atau null.")
        }
    }

    private fun validateDayOperatingHours(
        day: OperatingHoursDayOfWeek,
        hours: DayOperatingHours
    ): String? {
        if (!hours.isOpen) {
            if (hours.openTime != null || hours.closeTime != null) {
                return "Saat ${day.name} tutup (is_open=false), open_time dan close_time wajib null."
            }
            return null
        }

        val openStr = hours.openTime
            ?: return "Saat ${day.name} buka (is_open=true), open_time wajib diisi."
        val closeStr = hours.closeTime
            ?: return "Saat ${day.name} buka (is_open=true), close_time wajib diisi."

        val openMinutes = parseValid24HourTimeMinutes(openStr)
            ?: return "Format open_time pada ${day.name} tidak valid (harus HH:mm 24 jam): $openStr"
        val closeMinutes = parseValid24HourTimeMinutes(closeStr)
            ?: return "Format close_time pada ${day.name} tidak valid (harus HH:mm 24 jam): $closeStr"

        if (openMinutes >= closeMinutes) {
            return "Jam operasional ${day.name} harus memiliki open_time < close_time pada hari yang sama ($openStr >= $closeStr)."
        }
        return null
    }

    private fun parseValid24HourTimeMinutes(raw: String): Int? {
        val match = timeRegex.matchEntire(raw) ?: return null
        val hour = match.groupValues[1].toIntOrNull() ?: return null
        val minute = match.groupValues[2].toIntOrNull() ?: return null
        if (hour !in 0..23 || minute !in 0..59) return null
        return hour * 60 + minute
    }

    private fun ensureSafeKeyName(rawKey: String): String? {
        val normalized = rawKey.trim().lowercase(Locale.ROOT)
        if (normalized in forbiddenKeyNames ||
            normalized == "pin" ||
            normalized.startsWith("pin_") ||
            normalized.endsWith("_pin") ||
            normalized.contains("password") ||
            normalized.contains("passcode") ||
            normalized.contains("token") ||
            normalized.contains("secret") ||
            normalized.contains("credential") ||
            normalized.contains("pin_hash") ||
            normalized.contains("pin_salt") ||
            normalized.contains("private_key") ||
            normalized.contains("key_material")
        ) {
            return "Field credential, PIN, token, atau secret dilarang dalam pengaturan usaha: $rawKey"
        }
        return null
    }

    private fun serializeCanonicalUnchecked(schedule: OperatingHoursSchedule): String {
        val sb = StringBuilder(if (schedule.configured) 512 else 64)
        sb.append("{\"schema_version\":")
        sb.append(schedule.schemaVersion)
        sb.append(",\"configured\":")
        sb.append(schedule.configured)
        sb.append(",\"days\":{")
        if (schedule.configured) {
            OperatingHoursDayOfWeek.entries.forEachIndexed { index, day ->
                if (index > 0) sb.append(',')
                val entry = schedule.days.getValue(day)
                sb.append('"').append(day.name).append("\":{")
                sb.append("\"is_open\":").append(entry.isOpen)
                sb.append(",\"open_time\":")
                appendJsonNullableString(sb, entry.openTime)
                sb.append(",\"close_time\":")
                appendJsonNullableString(sb, entry.closeTime)
                sb.append('}')
            }
        }
        sb.append("}}")
        return sb.toString()
    }

    private fun appendJsonNullableString(sb: StringBuilder, value: String?) {
        if (value == null) {
            sb.append("null")
        } else {
            sb.append('"').append(value).append('"')
        }
    }

    private class ValidationException(message: String) : RuntimeException(message)
}
