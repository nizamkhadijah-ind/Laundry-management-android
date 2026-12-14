package com.nizamkhadijah.laundrymanagement.debuglicense

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.nizamkhadijah.laundrymanagement.domain.license.H2PinnedPublicKeyRegistry
import com.nizamkhadijah.laundrymanagement.domain.license.P256PublicKeyValidator
import com.nizamkhadijah.laundrymanagement.domain.license.PinnedECPublicKey
import java.io.IOException
import java.security.InvalidAlgorithmParameterException
import java.security.InvalidKeyException
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.KeyStoreException
import java.security.MessageDigest
import java.security.NoSuchAlgorithmException
import java.security.NoSuchProviderException
import java.security.PrivateKey
import java.security.ProviderException
import java.security.Signature
import java.security.SignatureException
import java.security.UnrecoverableEntryException
import java.security.cert.CertificateException
import java.security.spec.ECGenParameterSpec
import java.util.Base64

internal data class DebugKeyInfo(
    val keyAlias: String,
    val signingKeyId: String,
    val publicKeySpkiBase64: String
)

internal sealed interface DebugKeyInitResult {
    data class Ready(val info: DebugKeyInfo) : DebugKeyInitResult
    data class Unavailable(val userSafeReason: String) : DebugKeyInitResult
}

internal sealed interface DebugClaimsSignResult {
    data class Signed(
        val signatureBase64Der: String,
        val signingKeyId: String
    ) : DebugClaimsSignResult

    data class Failed(val userSafeReason: String) : DebugClaimsSignResult
}

internal interface DebugTestSigningProvider : H2PinnedPublicKeyRegistry {
    val keyAlias: String
    fun ensureInitialized(): DebugKeyInitResult
    fun signCanonicalClaims(canonicalClaimsBytes: ByteArray): DebugClaimsSignResult
}

/**
 * Debug-only ECDSA P-256 signing key manager backed strictly by `AndroidKeyStore`.
 *
 * Security invariants:
 * - Lives strictly under `src/debug`; completely absent from Release source set and APK.
 * - Uses only `AndroidKeyStore` on Android runtime — zero ephemeral or JVM key fallback.
 * - Uses a fixed alias ([DEFAULT_KEY_ALIAS]) and never rotates aliases per app launch.
 * - Never automatically deletes an existing Keystore entry when reading fails.
 * - Never catches `Throwable` broadly; handles Keystore/crypto exceptions explicitly and fails closed.
 * - Never exposes the [PrivateKey] instance outside this class.
 */
internal class DebugTestLicenseKeyManager internal constructor(
    override val keyAlias: String = DEFAULT_KEY_ALIAS
) : DebugTestSigningProvider {

    private data class LoadedKeyMaterial(
        val keyAlias: String,
        val signingKeyId: String,
        val pinnedPublicKey: PinnedECPublicKey,
        val privateKey: PrivateKey
    )

    private sealed interface InternalKeyLoadResult {
        data class Ready(val material: LoadedKeyMaterial) : InternalKeyLoadResult
        data class Unavailable(val userSafeReason: String) : InternalKeyLoadResult
    }

    private val lock = Any()

    @Volatile
    private var cachedMaterial: LoadedKeyMaterial? = null

    override fun ensureInitialized(): DebugKeyInitResult {
        return when (val loadResult = loadOrCreateKeyMaterial()) {
            is InternalKeyLoadResult.Ready -> {
                val material = loadResult.material
                DebugKeyInitResult.Ready(
                    DebugKeyInfo(
                        keyAlias = material.keyAlias,
                        signingKeyId = material.signingKeyId,
                        publicKeySpkiBase64 = Base64.getEncoder()
                            .encodeToString(material.pinnedPublicKey.publicKey.encoded)
                    )
                )
            }
            is InternalKeyLoadResult.Unavailable ->
                DebugKeyInitResult.Unavailable(loadResult.userSafeReason)
        }
    }

    override fun signCanonicalClaims(canonicalClaimsBytes: ByteArray): DebugClaimsSignResult {
        val material = when (val loadResult = loadOrCreateKeyMaterial()) {
            is InternalKeyLoadResult.Ready -> loadResult.material
            is InternalKeyLoadResult.Unavailable ->
                return DebugClaimsSignResult.Failed(loadResult.userSafeReason)
        }

        return try {
            val derSignature = Signature.getInstance(SIGNATURE_ALGORITHM).run {
                initSign(material.privateKey)
                update(canonicalClaimsBytes)
                sign()
            }
            DebugClaimsSignResult.Signed(
                signatureBase64Der = Base64.getEncoder().encodeToString(derSignature),
                signingKeyId = material.signingKeyId
            )
        } catch (_: NoSuchAlgorithmException) {
            DebugClaimsSignResult.Failed(
                "Algoritma tanda tangan SHA256withECDSA tidak tersedia untuk Android Keystore."
            )
        } catch (_: InvalidKeyException) {
            cachedMaterial = null
            DebugClaimsSignResult.Failed(
                "Kunci privat Android Keystore tidak dapat dipakai untuk menandatangani klaim lisensi uji."
            )
        } catch (_: SignatureException) {
            DebugClaimsSignResult.Failed(
                "Proses penandatanganan ECDSA P-256 pada Android Keystore gagal."
            )
        } catch (_: ProviderException) {
            cachedMaterial = null
            DebugClaimsSignResult.Failed(
                "Penyedia Android Keystore gagal menyelesaikan penandatanganan kriptografis."
            )
        } catch (_: SecurityException) {
            DebugClaimsSignResult.Failed(
                "Akses penandatanganan pada Android Keystore ditolak oleh sistem keamanan."
            )
        } catch (_: IllegalStateException) {
            DebugClaimsSignResult.Failed(
                "Objek penandatanganan Android Keystore berada pada status tidak valid."
            )
        }
    }

    override fun findPublicKey(signingKeyId: String): PinnedECPublicKey? {
        if (signingKeyId.isBlank()) return null
        val loadResult = loadOrCreateKeyMaterial()
        return when (loadResult) {
            is InternalKeyLoadResult.Ready -> {
                val material = loadResult.material
                if (signingKeyId == material.signingKeyId) {
                    material.pinnedPublicKey
                } else {
                    null
                }
            }
            is InternalKeyLoadResult.Unavailable -> null
        }
    }

    private fun loadOrCreateKeyMaterial(): InternalKeyLoadResult {
        if (keyAlias.isBlank()) {
            return InternalKeyLoadResult.Unavailable("Alias kunci Android Keystore tidak valid.")
        }
        cachedMaterial?.let { return InternalKeyLoadResult.Ready(it) }
        synchronized(lock) {
            cachedMaterial?.let { return InternalKeyLoadResult.Ready(it) }
            val loadResult = loadOrGenerateInAndroidKeystore()
            if (loadResult is InternalKeyLoadResult.Ready) {
                cachedMaterial = loadResult.material
            }
            return loadResult
        }
    }

    private fun loadOrGenerateInAndroidKeystore(): InternalKeyLoadResult {
        return try {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE_PROVIDER).apply {
                load(null)
            }
            val aliasAlreadyExists = keyStore.containsAlias(keyAlias)
            val entry = if (aliasAlreadyExists) {
                readExistingPrivateKeyEntry(keyStore)
            } else {
                generateNewKeyPairInAndroidKeystore(keyStore)
            }
            when (entry) {
                is EntryResolution.Found -> {
                    val certPublicKey = entry.privateKeyEntry.certificate?.publicKey
                        ?: return InternalKeyLoadResult.Unavailable(
                            "Public key sertifikat Android Keystore tidak tersedia untuk alias '$keyAlias'."
                        )
                    val keyId = computeDebugKeyId(certPublicKey.encoded)
                    val validatedPublic = P256PublicKeyValidator.validatePublicKey(keyId, certPublicKey)
                    InternalKeyLoadResult.Ready(
                        LoadedKeyMaterial(
                            keyAlias = keyAlias,
                            signingKeyId = keyId,
                            pinnedPublicKey = validatedPublic,
                            privateKey = entry.privateKeyEntry.privateKey
                        )
                    )
                }
                is EntryResolution.Failed -> InternalKeyLoadResult.Unavailable(entry.reason)
            }
        } catch (_: NoSuchProviderException) {
            InternalKeyLoadResult.Unavailable(
                "Backend AndroidKeyStore tidak tersedia; lisensi uji Debug tidak dapat diterbitkan."
            )
        } catch (_: KeyStoreException) {
            InternalKeyLoadResult.Unavailable(
                "Android Keystore gagal diakses atau tidak tersedia pada perangkat ini."
            )
        } catch (_: CertificateException) {
            InternalKeyLoadResult.Unavailable(
                "Sertifikat kunci pada Android Keystore gagal dimuat."
            )
        } catch (_: IOException) {
            InternalKeyLoadResult.Unavailable(
                "Gagal membuka penyimpanan Android Keystore."
            )
        } catch (_: UnrecoverableEntryException) {
            InternalKeyLoadResult.Unavailable(
                "Kunci lama pada Android Keystore tidak dapat dipulihkan dan tidak dihapus otomatis."
            )
        } catch (_: NoSuchAlgorithmException) {
            InternalKeyLoadResult.Unavailable(
                "Algoritma ECDSA P-256 atau SHA-256 tidak tersedia pada Android Keystore."
            )
        } catch (_: InvalidAlgorithmParameterException) {
            InternalKeyLoadResult.Unavailable(
                "Parameter kurva secp256r1 ditolak oleh Android Keystore."
            )
        } catch (_: ProviderException) {
            InternalKeyLoadResult.Unavailable(
                "Android Keystore gagal membuat atau membaca pasangan kunci EC P-256."
            )
        } catch (_: SecurityException) {
            InternalKeyLoadResult.Unavailable(
                "Akses ke Android Keystore ditolak oleh kebijakan keamanan perangkat."
            )
        } catch (_: IllegalArgumentException) {
            InternalKeyLoadResult.Unavailable(
                "Public key yang disimpan pada Android Keystore bukan kunci EC P-256 yang valid."
            )
        } catch (_: IllegalStateException) {
            InternalKeyLoadResult.Unavailable(
                "Status Android Keystore tidak valid untuk mengakses kunci penandatanganan."
            )
        }
    }

    private sealed interface EntryResolution {
        data class Found(val privateKeyEntry: KeyStore.PrivateKeyEntry) : EntryResolution
        data class Failed(val reason: String) : EntryResolution
    }

    private fun readExistingPrivateKeyEntry(keyStore: KeyStore): EntryResolution {
        val rawEntry = keyStore.getEntry(keyAlias, null)
            ?: return EntryResolution.Failed(
                "Entri kunci '$keyAlias' pada Android Keystore tidak dapat dibaca (kunci lama tetap dipertahankan)."
            )
        val privateKeyEntry = rawEntry as? KeyStore.PrivateKeyEntry
            ?: return EntryResolution.Failed(
                "Entri '$keyAlias' pada Android Keystore bukan pasangan kunci privat yang sah."
            )
        return EntryResolution.Found(privateKeyEntry)
    }

    private fun generateNewKeyPairInAndroidKeystore(keyStore: KeyStore): EntryResolution {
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

        val rawEntry = keyStore.getEntry(keyAlias, null)
            ?: return EntryResolution.Failed(
                "Pasangan kunci baru '$keyAlias' tidak ditemukan setelah dibuat di Android Keystore."
            )
        val privateKeyEntry = rawEntry as? KeyStore.PrivateKeyEntry
            ?: return EntryResolution.Failed(
                "Entri baru '$keyAlias' di Android Keystore bukan pasangan kunci privat yang valid."
            )
        return EntryResolution.Found(privateKeyEntry)
    }

    private fun computeDebugKeyId(spkiEncoded: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(spkiEncoded)
        val hexPrefix = digest.take(6).joinToString("") { "%02x".format(it) }
        return "debug-ks-$hexPrefix"
    }

    companion object {
        const val ANDROID_KEYSTORE_PROVIDER: String = "AndroidKeyStore"
        const val DEFAULT_KEY_ALIAS: String = "zamira_debug_h2_test_signing_key_v1"
        private const val SIGNATURE_ALGORITHM: String = "SHA256withECDSA"

        val shared: DebugTestLicenseKeyManager by lazy {
            DebugTestLicenseKeyManager(DEFAULT_KEY_ALIAS)
        }
    }
}

/**
 * Debug-only composite registry:
 * checks production pinned keys first, then the Debug signing key registry.
 */
internal class DebugCompositePinnedPublicKeyRegistry(
    private val productionRegistry: H2PinnedPublicKeyRegistry,
    private val debugKeyRegistry: H2PinnedPublicKeyRegistry = DebugTestLicenseKeyManager.shared
) : H2PinnedPublicKeyRegistry {

    override fun findPublicKey(signingKeyId: String): PinnedECPublicKey? {
        productionRegistry.findPublicKey(signingKeyId)?.let { return it }
        return debugKeyRegistry.findPublicKey(signingKeyId)
    }
}
