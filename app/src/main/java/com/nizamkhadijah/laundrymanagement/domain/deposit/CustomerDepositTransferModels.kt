package com.nizamkhadijah.laundrymanagement.domain.deposit

import com.nizamkhadijah.laundrymanagement.domain.license.H2JcsCanonicalizer
import com.nizamkhadijah.laundrymanagement.domain.license.H2VerificationResult
import com.nizamkhadijah.laundrymanagement.domain.license.Rfc8785JcsCanonicalizer
import com.nizamkhadijah.laundrymanagement.domain.model.AllocatedDocumentNumber
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import org.json.JSONObject

enum class CustomerDepositTransferStatus {
    PENDING,
    COMPLETED,
    CANCELLED;

    companion object {
        fun fromStorage(value: String): CustomerDepositTransferStatus =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Status transfer deposit tidak dikenali: $value")
    }
}

/**
 * Request model for creating a D17 `customer_deposit_transfers` header (X-20).
 *
 * Intentionally excludes G3 numbering parameters (prefix, padding length, reset policy),
 * initial transfer status (always `PENDING`), and approver identity (derived solely from
 * the verified trusted Owner session).
 */
data class CreateCustomerDepositTransferRequest(
    val businessId: String,
    val sourceDepositId: String,
    val destinationDepositId: String,
    val amount: Long,
    val reason: String,
    val idempotencyKey: String
)

data class CustomerDepositTransfer(
    val id: String,
    val businessId: String,
    val transferNumber: String,
    val sourceDepositId: String,
    val destinationDepositId: String,
    val amount: Long,
    val reason: String,
    val transferStatus: CustomerDepositTransferStatus,
    val idempotencyKey: String,
    val approvedByUserId: String,
    val createdAt: Long
)

enum class CustomerDepositTransferAuthFailureReason {
    UNAUTHENTICATED_SESSION,
    INVALID_SESSION,
    TENANT_MISMATCH,
    OWNER_ROLE_REQUIRED,
    ACTOR_INACTIVE
}

enum class CustomerDepositTransferTransactionFailureReason {
    G3_ALLOCATION_FAILED,
    PERSISTENCE_FAILED,
    INVALID_STATE
}

sealed interface CreateCustomerDepositTransferResult {
    data class Created(
        val transfer: CustomerDepositTransfer,
        val allocatedNumber: AllocatedDocumentNumber
    ) : CreateCustomerDepositTransferResult

    data class IdempotentReplay(
        val transfer: CustomerDepositTransfer
    ) : CreateCustomerDepositTransferResult

    data class IdempotencyConflict(
        val businessId: String,
        val idempotencyKey: String,
        val existingTransferId: String,
        val message: String
    ) : CreateCustomerDepositTransferResult

    data class ValidationFailure(
        val field: String?,
        val message: String
    ) : CreateCustomerDepositTransferResult

    data class AuthorizationFailure(
        val reason: CustomerDepositTransferAuthFailureReason,
        val message: String
    ) : CreateCustomerDepositTransferResult

    data class DepositNotFound(
        val field: String,
        val depositId: String,
        val message: String
    ) : CreateCustomerDepositTransferResult

    data class DepositInactive(
        val field: String,
        val depositId: String,
        val message: String
    ) : CreateCustomerDepositTransferResult

    data class TransactionFailure(
        val reason: CustomerDepositTransferTransactionFailureReason,
        val message: String
    ) : CreateCustomerDepositTransferResult
}

internal class CustomerDepositTransferCanonicalPayloadDigest(
    private val jcsCanonicalizer: H2JcsCanonicalizer = Rfc8785JcsCanonicalizer()
) {
    fun digestHex(
        businessId: String,
        sourceDepositId: String,
        destinationDepositId: String,
        amount: Long,
        reason: String,
        approvedByUserId: String
    ): String {
        val payload = JSONObject().apply {
            put("schema_version", SCHEMA_VERSION)
            put("business_id", businessId.trim())
            put("source_deposit_id", sourceDepositId.trim())
            put("destination_deposit_id", destinationDepositId.trim())
            put("amount", amount)
            put("reason", reason.trim())
            put("approved_by_user_id", approvedByUserId.trim())
        }
        val canonical = when (val jcs = jcsCanonicalizer.canonicalizeToString(payload.toString())) {
            is H2VerificationResult.Verified -> jcs.value
            is H2VerificationResult.Rejected ->
                throw IllegalStateException("Gagal kanonikalisasi payload transfer deposit: ${jcs.failure.reason}")
        }
        val bytes = MessageDigest.getInstance("SHA-256")
            .digest(canonical.toByteArray(StandardCharsets.UTF_8))
        return bytes.joinToString(separator = "") { b ->
            val v = b.toInt() and 0xFF
            HEX_CHARS[v ushr 4].toString() + HEX_CHARS[v and 0x0F].toString()
        }
    }

    private companion object {
        const val SCHEMA_VERSION = 1
        const val HEX_CHARS = "0123456789abcdef"
    }
}
