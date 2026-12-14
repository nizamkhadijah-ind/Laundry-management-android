package com.nizamkhadijah.laundrymanagement.domain.license

import java.math.BigInteger
import java.security.KeyFactory
import java.security.PublicKey
import java.security.interfaces.ECPublicKey
import java.security.spec.ECFieldFp
import java.security.spec.ECParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

data class PinnedECPublicKey(
    val keyId: String,
    val publicKey: ECPublicKey
)

/**
 * Narrow trust-anchor registry mapping pinned `signing_key_id` values to validated P-256 public keys.
 *
 * Public keys MUST NEVER be loaded dynamically from untrusted license payloads.
 */
interface H2PinnedPublicKeyRegistry {
    fun findPublicKey(signingKeyId: String): PinnedECPublicKey?
}

/**
 * Validates that an X.509/SPKI EC public key strictly uses NIST P-256 (`secp256r1`) parameters
 * and lies on the curve before pinning.
 */
object P256PublicKeyValidator {

    // NIST P-256 (secp256r1 / prime256v1) domain parameters
    private val P = BigInteger("FFFFFFFF00000001000000000000000000000000FFFFFFFFFFFFFFFFFFFFFFFF", 16)
    private val A = BigInteger("FFFFFFFF00000001000000000000000000000000FFFFFFFFFFFFFFFFFFFFFFFC", 16)
    private val B = BigInteger("5AC635D8AA3A93E7B3EBBD55769886BC651D06B0CC53B0F63BCE3C3E27D2604B", 16)
    private val GX = BigInteger("6B17D1F2E12C4247F8BCE6E563A440F277037D812DEB33A0F4A13945D898C296", 16)
    private val GY = BigInteger("4FE342E2FE1A7F9B8EE7EB4A7C0F9E162BCE33576B315ECECBB6406837BF51F5", 16)
    val ORDER_N: BigInteger = BigInteger("FFFFFFFF00000000FFFFFFFFFFFFFFFFBCE6FAADA7179E84F3B9CAC2FC632551", 16)

    fun parseAndValidateSpkiBase64(keyId: String, spkiBase64: String): PinnedECPublicKey {
        require(keyId.isNotBlank()) { "signing_key_id must not be blank." }
        val spkiBytes = Base64.getDecoder().decode(spkiBase64.trim())
        val key = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(spkiBytes))
        return validatePublicKey(keyId, key)
    }

    fun validatePublicKey(keyId: String, publicKey: PublicKey): PinnedECPublicKey {
        require(keyId.isNotBlank()) { "signing_key_id must not be blank." }
        val ecKey = publicKey as? ECPublicKey
            ?: throw IllegalArgumentException("Pinned key '$keyId' is not an ECPublicKey.")
        require(isNistP256(ecKey.params)) {
            "Pinned key '$keyId' must use NIST P-256 (secp256r1) curve parameters."
        }
        val point = ecKey.w
        val x = point.affineX
        val y = point.affineY
        require(x != null && y != null) { "Pinned key '$keyId' must not be point at infinity." }
        require(x >= BigInteger.ZERO && x < P && y >= BigInteger.ZERO && y < P) {
            "Pinned key '$keyId' coordinates out of P-256 field range."
        }
        val lhs = y.modPow(BigInteger.valueOf(2), P)
        val rhs = x.modPow(BigInteger.valueOf(3), P)
            .add(A.multiply(x))
            .add(B)
            .mod(P)
        require(lhs == rhs) { "Pinned key '$keyId' point does not lie on NIST P-256 curve." }
        return PinnedECPublicKey(keyId = keyId, publicKey = ecKey)
    }

    private fun isNistP256(params: ECParameterSpec): Boolean {
        val field = params.curve.field as? ECFieldFp ?: return false
        return field.p == P &&
            params.curve.a == A &&
            params.curve.b == B &&
            params.generator.affineX == GX &&
            params.generator.affineY == GY &&
            params.order == ORDER_N &&
            params.cofactor == 1
    }
}

data class PinnedKeyConfigEntry(
    val keyId: String,
    val spkiBase64: String
)

sealed interface H2PinnedKeyConfigLoadResult {
    data object Unconfigured : H2PinnedKeyConfigLoadResult
    data class Configured(val keys: List<PinnedECPublicKey>) : H2PinnedKeyConfigLoadResult
    data class Invalid(val reason: String) : H2PinnedKeyConfigLoadResult
}

/**
 * Parses and validates build-configured pinned ECDSA P-256 SPKI public keys for H2 verification.
 *
 * Format for [loadFromEncodedConfig]: entries separated by `;` or newline, each structured as
 * `<signing_key_id>=<base64_spki>`. Multiple keys are supported simultaneously so production
 * app releases can overlap outgoing and incoming keys during key rotation (DEC-132 / DEC-140).
 *
 * Fails closed (`Unconfigured` or `Invalid`) whenever keys are absent, malformed, duplicated,
 * or not valid NIST P-256 SPKI points.
 */
object H2PinnedPublicKeyConfigLoader {

    fun loadFromEncodedConfig(rawConfig: String?): H2PinnedKeyConfigLoadResult {
        val trimmed = rawConfig?.trim().orEmpty()
        if (trimmed.isEmpty()) {
            return H2PinnedKeyConfigLoadResult.Unconfigured
        }

        val tokens = trimmed
            .split(';', '\n')
            .map { it.trim() }

        if (tokens.any { it.isEmpty() }) {
            return H2PinnedKeyConfigLoadResult.Invalid(
                "H2 pinned public key configuration contains an empty entry."
            )
        }

        val entries = ArrayList<PinnedKeyConfigEntry>(tokens.size)
        for (token in tokens) {
            val separatorIdx = token.indexOf('=')
            if (separatorIdx <= 0 || separatorIdx >= token.lastIndex) {
                return H2PinnedKeyConfigLoadResult.Invalid(
                    "Each H2 pinned key entry must follow '<signing_key_id>=<base64_spki>' format."
                )
            }
            val keyId = token.substring(0, separatorIdx).trim()
            val spkiBase64 = token.substring(separatorIdx + 1).trim()
            if (keyId.isEmpty() || spkiBase64.isEmpty()) {
                return H2PinnedKeyConfigLoadResult.Invalid(
                    "Pinned key id and SPKI payload must not be blank."
                )
            }
            entries.add(PinnedKeyConfigEntry(keyId = keyId, spkiBase64 = spkiBase64))
        }

        return loadFromEntries(entries)
    }

    fun loadFromEntries(entries: Collection<PinnedKeyConfigEntry>): H2PinnedKeyConfigLoadResult {
        if (entries.isEmpty()) {
            return H2PinnedKeyConfigLoadResult.Unconfigured
        }

        val seenKeyIds = HashSet<String>(entries.size)
        val validatedKeys = ArrayList<PinnedECPublicKey>(entries.size)
        for (entry in entries) {
            val normalizedKeyId = entry.keyId.trim()
            if (normalizedKeyId.isEmpty()) {
                return H2PinnedKeyConfigLoadResult.Invalid("Pinned signing_key_id must not be blank.")
            }
            if (!seenKeyIds.add(normalizedKeyId)) {
                return H2PinnedKeyConfigLoadResult.Invalid(
                    "Duplicate pinned signing_key_id '$normalizedKeyId' in configuration."
                )
            }
            val validated = try {
                P256PublicKeyValidator.parseAndValidateSpkiBase64(
                    keyId = normalizedKeyId,
                    spkiBase64 = entry.spkiBase64
                )
            } catch (e: Exception) {
                return H2PinnedKeyConfigLoadResult.Invalid(
                    "Invalid P-256 SPKI public key for '$normalizedKeyId': ${e.message ?: "invalid key"}"
                )
            }
            validatedKeys.add(validated)
        }
        return H2PinnedKeyConfigLoadResult.Configured(validatedKeys)
    }
}

/**
 * Application pinned-key registry.
 *
 * Production keys are NOT hardcoded in source code; they are supplied via trusted build-time
 * configuration ([fromConfiguration]) with overlap support for app-release key rotation.
 * Until production public keys are supplied, [findPublicKey] fails closed by returning `null`.
 */
class AppPinnedPublicKeyRegistry(
    keys: Collection<PinnedECPublicKey> = emptyList(),
    val configurationError: String? = null
) : H2PinnedPublicKeyRegistry {

    private val pinnedKeysById: Map<String, PinnedECPublicKey> = keys.associate { key ->
        val validated = P256PublicKeyValidator.validatePublicKey(key.keyId, key.publicKey)
        validated.keyId to validated
    }

    val isConfigured: Boolean
        get() = pinnedKeysById.isNotEmpty() && configurationError == null

    val pinnedKeyIds: Set<String>
        get() = pinnedKeysById.keys

    override fun findPublicKey(signingKeyId: String): PinnedECPublicKey? {
        if (signingKeyId.isBlank()) return null
        return pinnedKeysById[signingKeyId]
    }

    companion object {
        fun fromConfiguration(rawConfig: String?): AppPinnedPublicKeyRegistry {
            return when (val loaded = H2PinnedPublicKeyConfigLoader.loadFromEncodedConfig(rawConfig)) {
                H2PinnedKeyConfigLoadResult.Unconfigured -> AppPinnedPublicKeyRegistry(
                    keys = emptyList(),
                    configurationError = null
                )
                is H2PinnedKeyConfigLoadResult.Configured -> AppPinnedPublicKeyRegistry(
                    keys = loaded.keys,
                    configurationError = null
                )
                is H2PinnedKeyConfigLoadResult.Invalid -> AppPinnedPublicKeyRegistry(
                    keys = emptyList(),
                    configurationError = loaded.reason
                )
            }
        }
    }
}
