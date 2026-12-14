package com.nizamkhadijah.laundrymanagement.debuglicense

import android.security.keystore.KeyGenParameterSpec
import com.nizamkhadijah.laundrymanagement.domain.license.P256PublicKeyValidator
import com.nizamkhadijah.laundrymanagement.domain.license.PinnedECPublicKey
import java.io.InputStream
import java.io.OutputStream
import java.security.InvalidAlgorithmParameterException
import java.security.Key
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyPairGeneratorSpi
import java.security.KeyStore
import java.security.KeyStoreException
import java.security.KeyStoreSpi
import java.security.MessageDigest
import java.security.Provider
import java.security.PublicKey
import java.security.SecureRandom
import java.security.Security
import java.security.Signature
import java.security.UnrecoverableEntryException
import java.security.cert.Certificate
import java.security.spec.AlgorithmParameterSpec
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import java.util.Collections
import java.util.Date
import java.util.Enumeration
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Test-only in-memory ECDSA P-256 signer living strictly under `src/test`.
 * Used for fast deterministic JVM/Robolectric unit tests without adding any JVM key fallback
 * into `src/debug` or `src/main`.
 */
internal class TestJvmDebugSigningProvider(
    override val keyAlias: String = DebugTestLicenseKeyManager.DEFAULT_KEY_ALIAS,
    private val forcedInitFailureReason: String? = null,
    private val forcedSignFailureReason: String? = null
) : DebugTestSigningProvider {

    private var pair: KeyPair? = null
    private var signingKeyId: String? = null
    private var pinnedPublicKey: PinnedECPublicKey? = null

    override fun ensureInitialized(): DebugKeyInitResult {
        forcedInitFailureReason?.let { return DebugKeyInitResult.Unavailable(it) }
        val existingPair = pair
        val existingId = signingKeyId
        val existingPinned = pinnedPublicKey
        if (existingPair != null && existingId != null && existingPinned != null) {
            return DebugKeyInitResult.Ready(
                DebugKeyInfo(
                    keyAlias = keyAlias,
                    signingKeyId = existingId,
                    publicKeySpkiBase64 = Base64.getEncoder()
                        .encodeToString(existingPinned.publicKey.encoded)
                )
            )
        }

        val generated = KeyPairGenerator.getInstance("EC").apply {
            initialize(ECGenParameterSpec("secp256r1"))
        }.generateKeyPair()
        val digest = MessageDigest.getInstance("SHA-256").digest(generated.public.encoded)
        val hexPrefix = digest.take(6).joinToString("") { "%02x".format(it) }
        val keyId = "test-jvm-$hexPrefix"
        val validated = P256PublicKeyValidator.validatePublicKey(keyId, generated.public)

        pair = generated
        signingKeyId = keyId
        pinnedPublicKey = validated
        return DebugKeyInitResult.Ready(
            DebugKeyInfo(
                keyAlias = keyAlias,
                signingKeyId = keyId,
                publicKeySpkiBase64 = Base64.getEncoder()
                    .encodeToString(validated.publicKey.encoded)
            )
        )
    }

    override fun signCanonicalClaims(canonicalClaimsBytes: ByteArray): DebugClaimsSignResult {
        forcedSignFailureReason?.let { return DebugClaimsSignResult.Failed(it) }
        val initResult = ensureInitialized()
        if (initResult is DebugKeyInitResult.Unavailable) {
            return DebugClaimsSignResult.Failed(initResult.userSafeReason)
        }
        val activePair = requireNotNull(pair)
        val activeKeyId = requireNotNull(signingKeyId)
        val derSignature = Signature.getInstance("SHA256withECDSA").run {
            initSign(activePair.private)
            update(canonicalClaimsBytes)
            sign()
        }
        return DebugClaimsSignResult.Signed(
            signatureBase64Der = Base64.getEncoder().encodeToString(derSignature),
            signingKeyId = activeKeyId
        )
    }

    override fun findPublicKey(signingKeyId: String): PinnedECPublicKey? {
        if (signingKeyId.isBlank()) return null
        if (forcedInitFailureReason != null) return null
        if (ensureInitialized() !is DebugKeyInitResult.Ready) return null
        return if (signingKeyId == this.signingKeyId) pinnedPublicKey else null
    }
}

/**
 * Test-only JCA Provider simulating `AndroidKeyStore` storage semantics inside JVM/Robolectric
 * so unit tests can exercise real [DebugTestLicenseKeyManager] code paths (including key reuse,
 * read failures, and verifying zero automatic entry deletions) without embedding any fallback in APK code.
 */
internal object TestAndroidKeyStoreHarness {
    val entries = ConcurrentHashMap<String, KeyStore.Entry>()
    val deleteEntryCallCount = AtomicInteger(0)

    @Volatile
    var loadExceptionFactory: (() -> Exception)? = null

    @Volatile
    var getEntryExceptionFactory: (() -> Exception)? = null

    fun reset() {
        entries.clear()
        deleteEntryCallCount.set(0)
        loadExceptionFactory = null
        getEntryExceptionFactory = null
    }

    inline fun <T> withInstalledProvider(block: () -> T): T {
        reset()
        Security.removeProvider(DebugTestLicenseKeyManager.ANDROID_KEYSTORE_PROVIDER)
        val provider = TestAndroidKeyStoreProvider()
        Security.addProvider(provider)
        return try {
            block()
        } finally {
            Security.removeProvider(DebugTestLicenseKeyManager.ANDROID_KEYSTORE_PROVIDER)
            reset()
        }
    }
}

@Suppress("DEPRECATION")
internal class TestAndroidKeyStoreProvider : Provider(
    DebugTestLicenseKeyManager.ANDROID_KEYSTORE_PROVIDER,
    1.0,
    "Test-only AndroidKeyStore JCA Provider for JVM/Robolectric verification"
) {
    init {
        put("KeyStore.${DebugTestLicenseKeyManager.ANDROID_KEYSTORE_PROVIDER}", TestAndroidKeyStoreSpi::class.java.name)
        put("KeyPairGenerator.EC", TestAndroidKeyPairGeneratorSpi::class.java.name)
    }
}

internal class TestAndroidKeyStoreSpi : KeyStoreSpi() {
    override fun engineLoad(stream: InputStream?, password: CharArray?) {
        TestAndroidKeyStoreHarness.loadExceptionFactory?.invoke()?.let { throw it }
    }

    override fun engineContainsAlias(alias: String?): Boolean {
        if (alias == null) return false
        return TestAndroidKeyStoreHarness.entries.containsKey(alias)
    }

    override fun engineGetEntry(alias: String?, protParam: KeyStore.ProtectionParameter?): KeyStore.Entry? {
        TestAndroidKeyStoreHarness.getEntryExceptionFactory?.invoke()?.let { throw it }
        if (alias == null) return null
        return TestAndroidKeyStoreHarness.entries[alias]
    }

    override fun engineGetKey(alias: String?, password: CharArray?): Key? {
        val entry = alias?.let { TestAndroidKeyStoreHarness.entries[it] }
        return (entry as? KeyStore.PrivateKeyEntry)?.privateKey
    }

    override fun engineGetCertificateChain(alias: String?): Array<Certificate>? {
        val entry = alias?.let { TestAndroidKeyStoreHarness.entries[it] }
        return (entry as? KeyStore.PrivateKeyEntry)?.certificateChain
    }

    override fun engineGetCertificate(alias: String?): Certificate? {
        val entry = alias?.let { TestAndroidKeyStoreHarness.entries[it] }
        return (entry as? KeyStore.PrivateKeyEntry)?.certificate
    }

    override fun engineGetCreationDate(alias: String?): Date? =
        if (engineContainsAlias(alias)) Date(0L) else null

    override fun engineSetKeyEntry(
        alias: String?,
        key: Key?,
        password: CharArray?,
        chain: Array<out Certificate>?
    ) {
        if (alias == null || key !is java.security.PrivateKey || chain == null || chain.isEmpty()) {
            throw KeyStoreException("Invalid key entry parameters")
        }
        TestAndroidKeyStoreHarness.entries[alias] = KeyStore.PrivateKeyEntry(key, chain)
    }

    override fun engineSetKeyEntry(alias: String?, key: ByteArray?, chain: Array<out Certificate>?) {
        throw KeyStoreException("Encoded private key import unsupported")
    }

    override fun engineSetCertificateEntry(alias: String?, cert: Certificate?) {
        throw KeyStoreException("Trusted certificate entry unsupported")
    }

    override fun engineDeleteEntry(alias: String?) {
        TestAndroidKeyStoreHarness.deleteEntryCallCount.incrementAndGet()
        if (alias != null) {
            TestAndroidKeyStoreHarness.entries.remove(alias)
        }
    }

    override fun engineAliases(): Enumeration<String> =
        Collections.enumeration(TestAndroidKeyStoreHarness.entries.keys.toList())

    override fun engineSize(): Int = TestAndroidKeyStoreHarness.entries.size

    override fun engineIsKeyEntry(alias: String?): Boolean =
        alias != null && TestAndroidKeyStoreHarness.entries[alias] is KeyStore.PrivateKeyEntry

    override fun engineIsCertificateEntry(alias: String?): Boolean = false

    override fun engineGetCertificateAlias(cert: Certificate?): String? = null

    override fun engineStore(stream: OutputStream?, password: CharArray?) {
        // In-memory test store
    }
}

internal class TestAndroidKeyPairGeneratorSpi : KeyPairGeneratorSpi() {
    private var spec: KeyGenParameterSpec? = null
    private var secureRandom: SecureRandom = SecureRandom()

    override fun initialize(keysize: Int, random: SecureRandom) {
        throw InvalidAlgorithmParameterException("Use KeyGenParameterSpec")
    }

    override fun initialize(params: AlgorithmParameterSpec, random: SecureRandom) {
        val keyGenSpec = params as? KeyGenParameterSpec
            ?: throw InvalidAlgorithmParameterException("Expected KeyGenParameterSpec")
        this.spec = keyGenSpec
        this.secureRandom = random
    }

    override fun generateKeyPair(): KeyPair {
        val activeSpec = spec ?: throw IllegalStateException("KeyPairGenerator not initialized")
        val ecSpec = activeSpec.algorithmParameterSpec as? ECGenParameterSpec
            ?: ECGenParameterSpec("secp256r1")
        val delegateProvider = Security.getProviders("KeyPairGenerator.EC")
            .firstOrNull { it.name != DebugTestLicenseKeyManager.ANDROID_KEYSTORE_PROVIDER }
            ?: throw IllegalStateException("No EC KeyPairGenerator provider available on JVM")
        val pair = KeyPairGenerator.getInstance("EC", delegateProvider).apply {
            initialize(ecSpec, secureRandom)
        }.generateKeyPair()
        val certificate = TestEcPublicKeyCertificate(pair.public)
        TestAndroidKeyStoreHarness.entries[activeSpec.keystoreAlias] =
            KeyStore.PrivateKeyEntry(pair.private, arrayOf(certificate))
        return pair
    }

    private class TestEcPublicKeyCertificate(
        private val ecPublicKey: PublicKey
    ) : Certificate("X.509") {
        override fun getEncoded(): ByteArray = ecPublicKey.encoded.copyOf()
        override fun verify(key: PublicKey) = Unit
        override fun verify(key: PublicKey, sigProvider: String) = Unit
        override fun toString(): String = "TestEcPublicKeyCertificate(${ecPublicKey.algorithm})"
        override fun getPublicKey(): PublicKey = ecPublicKey
    }
}
