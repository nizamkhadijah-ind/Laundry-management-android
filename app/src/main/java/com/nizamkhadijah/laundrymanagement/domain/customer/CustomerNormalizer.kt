package com.nizamkhadijah.laundrymanagement.domain.customer

import java.text.Normalizer

/**
 * Deterministic DEC-097 normalization for B1 `customers` name and phone fields.
 *
 * Rules:
 * - Name: Unicode NFKC, trim, collapse any whitespace sequence to a single ASCII space `' '`,
 *   locale-independent Unicode case fold while preserving punctuation and diacritics.
 * - Phone: Blank/null -> null. Convert Unicode decimal digits to ASCII `'0'..'9'`, remove
 *   separators (whitespace, `-`, `(`, `)`, `.`), preserve single leading `+` without guessing
 *   or inferring any country code.
 */
object CustomerNormalizer {

    sealed interface PhoneNormalizationResult {
        data class Valid(
            val displayPhone: String?,
            val normalizedPhone: String?
        ) : PhoneNormalizationResult

        data class Invalid(val message: String) : PhoneNormalizationResult
    }

    fun normalizeName(raw: String): String {
        val nfkc = Normalizer.normalize(raw, Normalizer.Form.NFKC)
        val collapsed = collapseAndTrimWhitespace(nfkc)
        if (collapsed.isEmpty()) return ""

        val out = StringBuilder(collapsed.length)
        var index = 0
        while (index < collapsed.length) {
            val cp = collapsed.codePointAt(index)
            val folded = Character.toLowerCase(Character.toUpperCase(cp))
            out.appendCodePoint(folded)
            index += Character.charCount(cp)
        }
        return out.toString()
    }

    fun normalizePhone(raw: String?): PhoneNormalizationResult {
        if (raw == null) {
            return PhoneNormalizationResult.Valid(displayPhone = null, normalizedPhone = null)
        }
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            return PhoneNormalizationResult.Valid(displayPhone = null, normalizedPhone = null)
        }

        val normalized = StringBuilder(trimmed.length)
        var digitCount = 0
        var index = 0
        while (index < trimmed.length) {
            val cp = trimmed.codePointAt(index)
            when {
                Character.isWhitespace(cp) ||
                    cp == '-'.code ||
                    cp == '('.code ||
                    cp == ')'.code ||
                    cp == '.'.code -> {
                    // Separator: strip from normalized_phone while preserving display string.
                }
                cp == '+'.code -> {
                    if (normalized.isNotEmpty()) {
                        return PhoneNormalizationResult.Invalid(
                            "Tanda '+' pada nomor telepon hanya diperbolehkan di bagian paling depan."
                        )
                    }
                    normalized.append('+')
                }
                Character.isDigit(cp) -> {
                    val digitValue = Character.digit(cp, 10)
                    if (digitValue !in 0..9) {
                        return PhoneNormalizationResult.Invalid(
                            "Nomor telepon mengandung digit yang tidak dikenali."
                        )
                    }
                    normalized.append(('0'.code + digitValue).toChar())
                    digitCount++
                }
                else -> {
                    return PhoneNormalizationResult.Invalid(
                        "Nomor telepon hanya boleh berisi angka, tanda '+' di depan, dan pemisah standar."
                    )
                }
            }
            index += Character.charCount(cp)
        }

        if (digitCount == 0) {
            return PhoneNormalizationResult.Invalid(
                "Nomor telepon harus memuat minimal satu angka."
            )
        }

        return PhoneNormalizationResult.Valid(
            displayPhone = trimmed,
            normalizedPhone = normalized.toString()
        )
    }

    /**
     * Computes a strict B-tree range upper bound for prefix search (`col >= prefix AND col < upperBound`).
     */
    fun prefixUpperBound(prefix: String): String {
        if (prefix.isEmpty()) return "\uFFFF"
        val chars = prefix.toCharArray()
        for (i in chars.indices.reversed()) {
            if (chars[i] < Char.MAX_VALUE) {
                chars[i] = chars[i] + 1
                return String(chars, 0, i + 1)
            }
        }
        return "$prefix\uFFFF"
    }

    /**
     * Attempts to extract a phone prefix query if the user typed digits / `+` / separators.
     * Returns null when the search text is purely alphabetical or mixed non-phone text.
     */
    fun extractPhoneSearchPrefixOrNull(rawQuery: String): String? {
        return when (val res = normalizePhone(rawQuery)) {
            is PhoneNormalizationResult.Valid -> res.normalizedPhone
            is PhoneNormalizationResult.Invalid -> null
        }
    }

    private fun collapseAndTrimWhitespace(input: String): String {
        val sb = StringBuilder(input.length)
        var pendingSpace = false
        var index = 0
        while (index < input.length) {
            val cp = input.codePointAt(index)
            if (Character.isWhitespace(cp)) {
                if (sb.isNotEmpty()) {
                    pendingSpace = true
                }
            } else {
                if (pendingSpace) {
                    sb.append(' ')
                    pendingSpace = false
                }
                sb.appendCodePoint(cp)
            }
            index += Character.charCount(cp)
        }
        return sb.toString()
    }
}
