package com.nizamkhadijah.laundrymanagement.domain.backup

import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import org.json.JSONArray
import org.json.JSONObject

enum class BackupStage {
    IDLE,
    PREPARING,
    DRAINING_AND_SNAPSHOT,
    COLLECTING_ATTACHMENTS,
    ENCRYPTING,
    VERIFYING,
    EXPORTING_SAF,
    COMPLETED,
    FAILED,
    CANCELLED
}

data class BackupProgress(
    val jobId: String? = null,
    val stage: BackupStage = BackupStage.IDLE,
    val statusDetail: String = "",
    val processedAttachments: Int = 0,
    val totalAttachments: Int = 0
)

enum class BackupJobStatus {
    RUNNING,
    COMPLETED,
    FAILED,
    CANCELLED
}

enum class SafVerificationStatus {
    /** Re-read from SAF destination succeeded and passed size + AEAD + manifest verification. */
    VERIFIED_RE_READ,
    /** Export write completed, but the SAF provider refused/returned null for post-write read-back. */
    UNVERIFIABLE_PROVIDER_NO_READ
}

data class BackupJobRecord(
    val jobId: String,
    val status: BackupJobStatus,
    val startedAtUtcMillis: Long,
    val finishedAtUtcMillis: Long? = null,
    val schemaVersion: Int = AppDatabase.DATABASE_VERSION,
    val attachmentCount: Int = 0,
    val archiveSizeBytes: Long = 0L,
    val safVerificationStatus: SafVerificationStatus? = null,
    val errorSummary: String? = null
)

enum class BackupFailureReason {
    UNAUTHORIZED_ROLE,
    INVALID_PASSWORD,
    INVALID_EXPORT_URI,
    DATABASE_MAINTENANCE_TIMEOUT,
    DATABASE_MAINTENANCE_BUSY,
    DATABASE_WAL_CHECKPOINT_FAILED,
    DATABASE_INTEGRITY_FAILED,
    ATTACHMENT_MISSING_OR_CORRUPT,
    ATTACHMENT_UNSAFE_PATH,
    ATTACHMENT_CONCURRENT_CONFLICT,
    ENCRYPTION_FAILED,
    ARCHIVE_VERIFICATION_FAILED,
    SAF_OPEN_FAILED,
    SAF_WRITE_FAILED,
    SAF_VERIFICATION_FAILED,
    INSUFFICIENT_STORAGE,
    CANCELLED,
    UNEXPECTED_ERROR
}

class BackupExecutionException(
    val reason: BackupFailureReason,
    message: String,
    cause: Throwable? = null
) : RuntimeException(message, cause)

data class BackupKdfParameters(
    val algorithmId: Byte = KDF_ALG_PBKDF2_HMAC_SHA256,
    val cipherAlgorithmId: Byte = CIPHER_ALG_AES_256_GCM,
    val iterations: Int = DEFAULT_PBKDF2_ITERATIONS,
    val saltLengthBytes: Int = DEFAULT_SALT_BYTES,
    val nonceLengthBytes: Int = DEFAULT_NONCE_BYTES
) {
    init {
        require(algorithmId == KDF_ALG_PBKDF2_HMAC_SHA256) {
            "KDF algorithm ID tidak didukung: $algorithmId"
        }
        require(cipherAlgorithmId == CIPHER_ALG_AES_256_GCM) {
            "Cipher algorithm ID tidak didukung: $cipherAlgorithmId"
        }
        require(iterations in MIN_PBKDF2_ITERATIONS..MAX_PBKDF2_ITERATIONS) {
            "Iterasi PBKDF2 berada di luar batas aman: $iterations"
        }
        require(saltLengthBytes == DEFAULT_SALT_BYTES) {
            "Panjang salt harus $DEFAULT_SALT_BYTES byte, ditemukan $saltLengthBytes."
        }
        require(nonceLengthBytes == DEFAULT_NONCE_BYTES) {
            "Panjang nonce GCM harus $DEFAULT_NONCE_BYTES byte, ditemukan $nonceLengthBytes."
        }
    }

    companion object {
        const val KDF_ALG_PBKDF2_HMAC_SHA256: Byte = 1
        const val CIPHER_ALG_AES_256_GCM: Byte = 1
        const val MIN_PBKDF2_ITERATIONS: Int = 100_000
        const val MAX_PBKDF2_ITERATIONS: Int = 5_000_000
        const val DEFAULT_PBKDF2_ITERATIONS: Int = 210_000
        const val DEFAULT_SALT_BYTES: Int = 32
        const val DEFAULT_NONCE_BYTES: Int = 12
        const val GCM_TAG_LENGTH_BITS: Int = 128
        const val GCM_TAG_LENGTH_BYTES: Int = 16

        /**
         * Benchmarked in JVM/Robolectric unit tests (`BackupKdfBenchmark`), while physical
         * calibration on a minSdk 26 device must still be verified on actual hardware.
         */
        const val HARDWARE_CALIBRATION_ON_MIN_SDK_26_PENDING: Boolean = true
    }
}

data class BackupArchiveHeader(
    val formatVersion: Short,
    val kdfAlgorithmId: Byte,
    val cipherAlgorithmId: Byte,
    val kdfIterations: Int,
    val salt: ByteArray,
    val nonce: ByteArray,
    val ciphertextWithTagLength: Long,
    val rawHeaderBytes: ByteArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BackupArchiveHeader) return false
        return formatVersion == other.formatVersion &&
            kdfAlgorithmId == other.kdfAlgorithmId &&
            cipherAlgorithmId == other.cipherAlgorithmId &&
            kdfIterations == other.kdfIterations &&
            salt.contentEquals(other.salt) &&
            nonce.contentEquals(other.nonce) &&
            ciphertextWithTagLength == other.ciphertextWithTagLength &&
            rawHeaderBytes.contentEquals(other.rawHeaderBytes)
    }

    override fun hashCode(): Int {
        var result = formatVersion.toInt()
        result = 31 * result + kdfAlgorithmId
        result = 31 * result + cipherAlgorithmId
        result = 31 * result + kdfIterations
        result = 31 * result + salt.contentHashCode()
        result = 31 * result + nonce.contentHashCode()
        result = 31 * result + ciphertextWithTagLength.hashCode()
        result = 31 * result + rawHeaderBytes.contentHashCode()
        return result
    }
}

data class ManifestDatabaseEntry(
    val archiveEntryPath: String,
    val sizeBytes: Long,
    val sha256: String,
    val userVersion: Int,
    val integrityCheckPassed: Boolean
)

data class ManifestAttachmentEntry(
    val attachmentId: String,
    val businessId: String,
    val attachmentType: String,
    val fileName: String,
    val mimeType: String,
    val archiveEntryPath: String,
    val sizeBytes: Long,
    val sha256: String,
    val createdAtUtcMillis: Long
)

/**
 * Backup archive manifest embedded inside the encrypted ZIP payload.
 * Never stores absolute device filesystem paths, SAF URIs, plaintext keys, or passwords.
 */
data class BackupManifest(
    val formatVersion: Int,
    val backupId: String,
    val createdAtUtcMillis: Long,
    val appVersionName: String,
    val schemaVersion: Int,
    val kdfAlgorithm: String,
    val kdfIterations: Int,
    val database: ManifestDatabaseEntry,
    val attachments: List<ManifestAttachmentEntry>
) {
    fun toJsonString(): String {
        val root = JSONObject()
        root.put("formatVersion", formatVersion)
        root.put("backupId", backupId)
        root.put("createdAtUtcMillis", createdAtUtcMillis)
        root.put("appVersionName", appVersionName)
        root.put("schemaVersion", schemaVersion)
        root.put("kdfAlgorithm", kdfAlgorithm)
        root.put("kdfIterations", kdfIterations)

        val dbObj = JSONObject().apply {
            put("archiveEntryPath", database.archiveEntryPath)
            put("sizeBytes", database.sizeBytes)
            put("sha256", database.sha256)
            put("userVersion", database.userVersion)
            put("integrityCheckPassed", database.integrityCheckPassed)
        }
        root.put("database", dbObj)

        val attArray = JSONArray()
        for (item in attachments) {
            attArray.put(
                JSONObject().apply {
                    put("attachmentId", item.attachmentId)
                    put("businessId", item.businessId)
                    put("attachmentType", item.attachmentType)
                    put("fileName", item.fileName)
                    put("mimeType", item.mimeType)
                    put("archiveEntryPath", item.archiveEntryPath)
                    put("sizeBytes", item.sizeBytes)
                    put("sha256", item.sha256)
                    put("createdAtUtcMillis", item.createdAtUtcMillis)
                }
            )
        }
        root.put("attachments", attArray)
        root.put("attachmentCount", attachments.size)
        return root.toString(2)
    }

    companion object {
        fun fromJsonString(json: String): BackupManifest {
            val root = JSONObject(json)
            val dbObj = root.getJSONObject("database")
            val database = ManifestDatabaseEntry(
                archiveEntryPath = dbObj.getString("archiveEntryPath"),
                sizeBytes = dbObj.getLong("sizeBytes"),
                sha256 = dbObj.getString("sha256"),
                userVersion = dbObj.getInt("userVersion"),
                integrityCheckPassed = dbObj.getBoolean("integrityCheckPassed")
            )
            val attArray = root.getJSONArray("attachments")
            val attachments = ArrayList<ManifestAttachmentEntry>(attArray.length())
            for (i in 0 until attArray.length()) {
                val obj = attArray.getJSONObject(i)
                attachments.add(
                    ManifestAttachmentEntry(
                        attachmentId = obj.getString("attachmentId"),
                        businessId = obj.getString("businessId"),
                        attachmentType = obj.getString("attachmentType"),
                        fileName = obj.getString("fileName"),
                        mimeType = obj.getString("mimeType"),
                        archiveEntryPath = obj.getString("archiveEntryPath"),
                        sizeBytes = obj.getLong("sizeBytes"),
                        sha256 = obj.getString("sha256"),
                        createdAtUtcMillis = obj.getLong("createdAtUtcMillis")
                    )
                )
            }
            return BackupManifest(
                formatVersion = root.getInt("formatVersion"),
                backupId = root.getString("backupId"),
                createdAtUtcMillis = root.getLong("createdAtUtcMillis"),
                appVersionName = root.getString("appVersionName"),
                schemaVersion = root.getInt("schemaVersion"),
                kdfAlgorithm = root.getString("kdfAlgorithm"),
                kdfIterations = root.getInt("kdfIterations"),
                database = database,
                attachments = attachments
            )
        }
    }
}

data class BackupVerificationSummary(
    val header: BackupArchiveHeader,
    val manifest: BackupManifest,
    val verifiedAttachmentCount: Int
)

sealed interface BackupExecutionResult {
    data class Success(
        val job: BackupJobRecord,
        val manifest: BackupManifest,
        val archiveSizeBytes: Long,
        val safVerificationStatus: SafVerificationStatus = SafVerificationStatus.VERIFIED_RE_READ,
        val safVerificationDetail: String? = null
    ) : BackupExecutionResult

    data class Failure(
        val job: BackupJobRecord?,
        val reason: BackupFailureReason,
        val message: String,
        val cause: Throwable? = null
    ) : BackupExecutionResult

    data class Cancelled(
        val job: BackupJobRecord?,
        val message: String
    ) : BackupExecutionResult
}
