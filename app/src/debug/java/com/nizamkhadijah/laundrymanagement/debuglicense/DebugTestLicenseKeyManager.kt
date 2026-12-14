package com.nizamkhadijah.laundrymanagement.debuglicense

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.nizamkhadijah.laundrymanagement.domain.license.H2PinnedPublicKeyRegistry
import com.nizamkhadijah.laundrymanagement.domain.license.P256PublicKeyValidator
import com.nizamkhadijah.laundrymanagement.domain.license.PinnedECPublicKey
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64

internal enum class DebugKeyStorageBackend {
    ANDROID_KEYSTORE,
    EPHEMERAL_JVM_RUNTIME
}

/**
 * Debug-only ECDSA P-256 signing key manager.
 *
 * Security invariants:
 * - Lives strictly under `src/debug`; completely absent from Release source set and APK.
 * - Never embeds or persists raw private key bytes in source, resources, BuildConfig, files, or DataStore.
 * - On Android devices/emulators, generates and stores the P-256 private key inside `AndroidKeyStore`.
 * - In local JVM/Robolectric unit test environments lacking `AndroidKeyStore`, falls back to an
 *   ephemeral runtime-generated in-memory P-256 `KeyPair` for the lifetime of the debug process.
 * - Never exposes the [PrivateKey] instance outside this class.
 */
internal class DebugTestLicenseKeyManager private constructor(
    private val keyAlias: String
) : H2PinnedPublicKeyRegistry {

    private data class LoadedKeyMaterial(
        val signingKeyId: String,
        val pinnedPublicKey: PinnedECPublicKey,
        val privateKey: PrivateKey,
        val backend: DebugKeyStorageBackend
    )

    private val lock = Any()

    @Volatile
    private var cachedMaterial: LoadedKeyMaterial? = null

    fun ensureInitialized(): DebugKeyInfo {
        val material = loadOrCreateKeyMaterial()
        return DebugKeyInfo(
            signingKeyId = material.signingKeyId,
            backend = material.backend,
            publicKeySpkiBase64 = Base64.getEncoder().encodeToString(material.pinnedPublicKey.publicKey.encoded)
        )
    }

    fun currentSigningKeyId(): String = loadOrCreateKeyMaterial().signingKeyId

    fun currentBackend(): DebugKeyStorageBackend = loadOrCreateKeyMaterial().backend

    fun signCanonicalClaims(canonicalClaimsBytes: ByteArray): String {
        val material = loadOrCreateKeyMaterial()
        val derSignature = Signature.getInstance("SHA256withECDSA").run {
            initSign(material.privateKey)
            update(canonicalClaimsBytes)
            sign()
        }
        return Base64.getEncoder().encodeToString(derSignature)
    }

    override fun findPublicKey(signingKeyId: String): PinnedECPublicKey? {
        if (signingKeyId.isBlank()) return null
        val material = loadOrCreateKeyMaterial()
        return if (signingKeyId == material.signingKeyId) {
            material.pinnedPublicKey
        } else {
            null
        }
    }

    private fun loadOrCreateKeyMaterial(): LoadedKeyMaterial {
        cachedMaterial?.let { return it }
        synchronized(lock) {
            cachedMaterial?.let { return it }
            val created = tryLoadOrGenerateInAndroidKeystore()
                ?: generateEphemeralJvmKeyMaterial()
            cachedMaterial = created
            return created
        }
    }

    private fun tryLoadOrGenerateInAndroidKeystore(): LoadedKeyMaterial? {
        return try {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE_PROVIDER).apply {
                load(null)
            }
            val existingEntry = keyStore.getEntry(keyAlias, null) as? KeyStore.PrivateKeyEntry
            val entry = if (existingEntry != null) {
                existingEntry
            } else {
                val generator = KeyPairGenerator.getInstance(
                    KeyProperties.KEY_ALGORITHM_EC,
                    ANDROID_KEYSTORE_PROVIDER
                )
                val spec = KeyGenParameterSpec.Builder(
                    keyAlias,
                    KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY
                )
                    .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                    .setDigests(KeyProperties.DIGEST_SHA256)
                    .build()
                generator.initialize(spec)
                generator.generateKeyPair()
                keyStore.getEntry(keyAlias, null) as? KeyStore.PrivateKeyEntry
            } ?: return null

            val certPublicKey = entry.certificate?.publicKey ?: return null
            val keyId = computeDebugKeyId(certPublicKey.encoded)
            val validatedPublic = P256PublicKeyValidator.validatePublicKey(keyId, certPublicKey)
            LoadedKeyMaterial(
                signingKeyId = keyId,
                pinnedPublicKey = validatedPublic,
                privateKey = entry.privateKey,
                backend = DebugKeyStorageBackend.ANDROID_KEYSTORE
            )
        } catch (_: Throwable) {
            null
        }
    }

    private fun generateEphemeralJvmKeyMaterial(): LoadedKeyMaterial {
        val pair: KeyPair = KeyPairGenerator.getInstance("EC").apply {
            initialize(ECGenParameterSpec("secp256r1"))
        }.generateKeyPair()
        val keyId = computeDebugKeyId(pair.public.encoded)
        val validatedPublic = P256PublicKeyValidator.validatePublicKey(keyId, pair.public)
        return LoadedKeyMaterial(
            signingKeyId = keyId,
            pinnedPublicKey = validatedPublic,
            privateKey = pair.private,
            backend = DebugKeyStorageBackend.EPHEMERAL_JVM_RUNTIME
        )
    }

    private fun computeDebugKeyId(spkiEncoded: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(spkiEncoded)
        val hexPrefix = digest.take(6).joinToString("") { "%02x".format(it) }
        return "debug-ks-$hexPrefix"
    }

    companion object {
        private const val ANDROID_KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val DEFAULT_KEY_ALIAS = "zamira_debug_h2_test_signing_key_v1"

        val shared: DebugTestLicenseKeyManager by lazy {
            DebugTestLicenseKeyManager(DEFAULT_KEY_ALIAS)
        }

        fun createIsolatedForTesting(alias: String = "test-${System.nanoTime()}"): DebugTestLicenseKeyManager =
            DebugTestLicenseKeyManager(alias)
    }
}

internal data class DebugKeyInfo(
    val signingKeyId: String,
    val backend: DebugKeyStorageBackend,
    val publicKeySpkiBase64: String
)

/**
 * Debug-only composite registry:
 * checks production pinned keys first, then the runtime-generated Debug Keystore public key.
 */
internal class DebugCompositePinnedPublicKeyRegistry(
    private val productionRegistry: H2PinnedPublicKeyRegistry,
    private val debugKeyManager: DebugTestLicenseKeyManager
) : H2PinnedPublicKeyRegistry {

    override fun findPublicKey(signingKeyId: String): PinnedECPublicKey? {
        productionRegistry.findPublicKey(signingKeyId)?.let { return it }
        return debugKeyManager.findPublicKey(signingKeyId)
    }
}
