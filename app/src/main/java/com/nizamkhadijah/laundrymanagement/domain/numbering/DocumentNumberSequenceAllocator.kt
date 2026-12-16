package com.nizamkhadijah.laundrymanagement.domain.numbering

import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.entity.DocumentNumberSequenceEntity
import com.nizamkhadijah.laundrymanagement.domain.model.AllocatedDocumentNumber
import com.nizamkhadijah.laundrymanagement.domain.model.DocumentNumberAllocationException.BusinessNotFoundException
import com.nizamkhadijah.laundrymanagement.domain.model.DocumentNumberAllocationException.InvalidAllocationInputException
import com.nizamkhadijah.laundrymanagement.domain.model.DocumentNumberAllocationException.InvalidBusinessTimezoneException
import com.nizamkhadijah.laundrymanagement.domain.model.DocumentNumberAllocationException.SequenceConfigurationConflictException
import com.nizamkhadijah.laundrymanagement.domain.model.DocumentNumberAllocationException.SequenceExhaustedException
import com.nizamkhadijah.laundrymanagement.domain.model.DocumentNumberAllocationException.TransactionRequiredException
import com.nizamkhadijah.laundrymanagement.domain.model.DocumentNumberAllocationRequest
import com.nizamkhadijah.laundrymanagement.domain.model.DocumentNumberDefaults
import com.nizamkhadijah.laundrymanagement.domain.model.DocumentType
import com.nizamkhadijah.laundrymanagement.domain.model.SequenceResetPolicy
import java.time.DateTimeException
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import java.util.UUID

/**
 * G3 caller-transaction-scoped document number allocator primitive.
 *
 * This primitive MUST be invoked inside an active Room database transaction owned by the caller.
 * It NEVER opens its own transaction, NEVER commits independently, and NEVER performs network I/O.
 */
class DocumentNumberSequenceAllocator(
    private val database: AppDatabase,
    private val uuidProvider: () -> String = { UUID.randomUUID().toString() }
) {
    private val businessDao = database.businessDao()
    private val sequenceDao = database.documentNumberSequenceDao()

    /**
     * Explicit semantic-default entry point for ORDER document numbers.
     * Supplies ORDER defaults (`prefix = null` -> `ORD`, `paddingLength = 6`, `resetPolicy = MONTHLY`)
     * unless overridden by an owner-configured format.
     */
    fun allocateNextOrderNumber(
        businessId: String,
        orderCreatedAtUtcMillis: Long,
        prefix: String? = null,
        paddingLength: Int = DocumentNumberDefaults.ORDER_DEFAULT_PADDING_LENGTH,
        resetPolicy: SequenceResetPolicy = DocumentNumberDefaults.ORDER_DEFAULT_RESET_POLICY,
        updatedAtUtcMillis: Long = orderCreatedAtUtcMillis
    ): AllocatedDocumentNumber {
        return allocateNext(
            DocumentNumberAllocationRequest(
                businessId = businessId,
                documentType = DocumentType.ORDER,
                documentCreatedAtUtcMillis = orderCreatedAtUtcMillis,
                prefix = prefix,
                paddingLength = paddingLength,
                resetPolicy = resetPolicy,
                updatedAtUtcMillis = updatedAtUtcMillis
            )
        )
    }

    /**
     * Canonical locked entry point for D17 `customer_deposit_transfers` (`DEPOSIT_TRANSFER`, DEC-163).
     * Enforces `prefix = "DTR"`, `paddingLength = 6`, and `resetPolicy = NEVER` with no
     * request or UI override parameters and without using ORDER defaults.
     */
    fun allocateNextDepositTransferNumber(
        businessId: String,
        transferCreatedAtUtcMillis: Long,
        updatedAtUtcMillis: Long = transferCreatedAtUtcMillis
    ): AllocatedDocumentNumber {
        return allocateNext(
            DocumentNumberAllocationRequest(
                businessId = businessId,
                documentType = DocumentType.DEPOSIT_TRANSFER,
                documentCreatedAtUtcMillis = transferCreatedAtUtcMillis,
                prefix = DocumentNumberDefaults.DEPOSIT_TRANSFER_PREFIX,
                paddingLength = DocumentNumberDefaults.DEPOSIT_TRANSFER_PADDING_LENGTH,
                resetPolicy = DocumentNumberDefaults.DEPOSIT_TRANSFER_RESET_POLICY,
                updatedAtUtcMillis = updatedAtUtcMillis
            )
        )
    }

    /**
     * Allocates the next monotonic document number for [request] inside the caller's active Room
     * transaction. Non-ORDER types receive NO implicit ORDER defaults.
     */
    fun allocateNext(request: DocumentNumberAllocationRequest): AllocatedDocumentNumber {
        if (!database.inTransaction()) {
            throw TransactionRequiredException(
                "G3 allocator must be called inside an active caller-owned Room transaction"
            )
        }

        validateRequest(request)

        val business = businessDao.getBusinessByIdSync(request.businessId)
            ?: throw BusinessNotFoundException("Business tidak ditemukan: ${request.businessId}")

        val zoneId = parseBusinessTimezoneOrThrow(business.businessTimezone)
        val period = computePeriod(
            instantUtcMillis = request.documentCreatedAtUtcMillis,
            zoneId = zoneId,
            resetPolicy = request.resetPolicy
        )

        sequenceDao.insertOrIgnoreSync(
            DocumentNumberSequenceEntity(
                id = uuidProvider(),
                businessId = request.businessId,
                documentType = request.documentType.name,
                periodKey = period.periodKey,
                prefix = request.prefix,
                nextNumber = 1L,
                paddingLength = request.paddingLength,
                resetPolicy = request.resetPolicy.name,
                updatedAt = request.updatedAtUtcMillis
            )
        )

        val affectedRows = sequenceDao.incrementNextNumberSync(
            businessId = request.businessId,
            documentType = request.documentType.name,
            periodKey = period.periodKey,
            updatedAt = request.updatedAtUtcMillis
        )

        if (affectedRows != 1) {
            val currentRow = sequenceDao.getByKeySync(
                businessId = request.businessId,
                documentType = request.documentType.name,
                periodKey = period.periodKey
            )
            if (currentRow != null && currentRow.nextNumber >= DocumentNumberDefaults.EXHAUSTED_SENTINEL) {
                throw SequenceExhaustedException(
                    "Urutan nomor dokumen ${request.documentType.name} periode '${period.periodKey}' telah mencapai batas maksimum"
                )
            }
            throw SequenceConfigurationConflictException(
                "Gagal mengalokasikan nomor dokumen ${request.documentType.name} periode '${period.periodKey}' (affectedRows=$affectedRows)"
            )
        }

        val updatedRow = sequenceDao.getByKeySync(
            businessId = request.businessId,
            documentType = request.documentType.name,
            periodKey = period.periodKey
        ) ?: throw IllegalStateException(
            "Baris sequence tidak ditemukan setelah UPDATE dalam transaksi yang sama"
        )

        val requestedNormalizedPrefix = normalizePrefixForComparison(request.documentType, request.prefix)
        val storedNormalizedPrefix = normalizePrefixForComparison(request.documentType, updatedRow.prefix)
        if (storedNormalizedPrefix != requestedNormalizedPrefix ||
            updatedRow.paddingLength != request.paddingLength ||
            updatedRow.resetPolicy != request.resetPolicy.name
        ) {
            throw SequenceConfigurationConflictException(
                "Konfigurasi sequence tidak konsisten dengan konfigurasi yang diminta"
            )
        }

        val allocatedSequence = updatedRow.nextNumber - 1L
        if (allocatedSequence < 1L || allocatedSequence >= DocumentNumberDefaults.EXHAUSTED_SENTINEL) {
            throw SequenceExhaustedException(
                "Nilai sequence teralokasi di luar batas valid: $allocatedSequence"
            )
        }

        val effectiveDisplayPrefix = when (request.documentType) {
            DocumentType.ORDER -> updatedRow.prefix ?: DocumentNumberDefaults.ORDER_DEFAULT_PREFIX
            else -> updatedRow.prefix
        }

        val formattedNumber = formatDocumentNumber(
            effectivePrefix = effectiveDisplayPrefix,
            displayPeriodSegment = period.displaySegment,
            sequenceValue = allocatedSequence,
            paddingLength = updatedRow.paddingLength
        )

        return AllocatedDocumentNumber(
            sequenceId = updatedRow.id,
            businessId = updatedRow.businessId,
            documentType = request.documentType,
            periodKey = period.periodKey,
            sequenceValue = allocatedSequence,
            formattedNumber = formattedNumber,
            rawPrefix = updatedRow.prefix,
            effectivePrefix = effectiveDisplayPrefix,
            paddingLength = updatedRow.paddingLength,
            resetPolicy = request.resetPolicy
        )
    }

    private fun validateRequest(request: DocumentNumberAllocationRequest) {
        if (request.businessId.isBlank()) {
            throw InvalidAllocationInputException("businessId tidak boleh kosong")
        }
        if (request.documentType == DocumentType.OTHER) {
            throw InvalidAllocationInputException(
                "DocumentType.OTHER dinonaktifkan hingga kontrak whitelist/FK disetujui"
            )
        }
        if (request.documentCreatedAtUtcMillis < 0L) {
            throw InvalidAllocationInputException(
                "documentCreatedAtUtcMillis tidak boleh negatif: ${request.documentCreatedAtUtcMillis}"
            )
        }
        if (request.updatedAtUtcMillis < 0L) {
            throw InvalidAllocationInputException(
                "updatedAtUtcMillis tidak boleh negatif: ${request.updatedAtUtcMillis}"
            )
        }
        if (request.paddingLength !in DocumentNumberDefaults.MIN_PADDING_LENGTH..DocumentNumberDefaults.MAX_PADDING_LENGTH) {
            throw InvalidAllocationInputException(
                "paddingLength harus 1..12, diterima: ${request.paddingLength}"
            )
        }
        val prefix = request.prefix
        if (prefix != null) {
            if (prefix != prefix.trim() ||
                prefix.length !in DocumentNumberDefaults.MIN_PREFIX_LENGTH..DocumentNumberDefaults.MAX_PREFIX_LENGTH ||
                prefix.any { ch -> ch !in 'A'..'Z' && ch !in '0'..'9' }
            ) {
                throw InvalidAllocationInputException(
                    "prefix harus trimmed ASCII huruf besar A-Z / angka 0-9 dengan panjang 1..10"
                )
            }
        }
    }

    private fun parseBusinessTimezoneOrThrow(rawTimezone: String): ZoneId {
        if (rawTimezone.isBlank() || rawTimezone != rawTimezone.trim()) {
            throw InvalidBusinessTimezoneException(
                "business_timezone kosong atau tidak valid: '$rawTimezone'"
            )
        }
        return try {
            ZoneId.of(rawTimezone)
        } catch (e: DateTimeException) {
            throw InvalidBusinessTimezoneException(
                "business_timezone tidak valid: '$rawTimezone'",
                cause = e
            )
        }
    }

    private fun computePeriod(
        instantUtcMillis: Long,
        zoneId: ZoneId,
        resetPolicy: SequenceResetPolicy
    ): PeriodInfo {
        val zoned = Instant.ofEpochMilli(instantUtcMillis).atZone(zoneId)
        val year = zoned.year
        if (year !in 1..9999) {
            throw InvalidAllocationInputException(
                "Tahun kalender bisnis di luar rentang 0001..9999: $year"
            )
        }
        return when (resetPolicy) {
            SequenceResetPolicy.NEVER -> PeriodInfo(
                periodKey = "",
                displaySegment = null
            )
            SequenceResetPolicy.YEARLY -> {
                val periodKey = String.format(Locale.US, "%04d", year)
                PeriodInfo(
                    periodKey = periodKey,
                    displaySegment = periodKey
                )
            }
            SequenceResetPolicy.MONTHLY -> {
                val month = zoned.monthValue
                val periodKey = String.format(Locale.US, "%04d-%02d", year, month)
                val displaySegment = String.format(Locale.US, "%04d%02d", year, month)
                PeriodInfo(
                    periodKey = periodKey,
                    displaySegment = displaySegment
                )
            }
        }
    }

    private fun normalizePrefixForComparison(
        documentType: DocumentType,
        prefix: String?
    ): String {
        return when {
            prefix != null -> prefix
            documentType == DocumentType.ORDER -> DocumentNumberDefaults.ORDER_DEFAULT_PREFIX
            else -> ""
        }
    }

    private fun formatDocumentNumber(
        effectivePrefix: String?,
        displayPeriodSegment: String?,
        sequenceValue: Long,
        paddingLength: Int
    ): String {
        val paddedSequence = sequenceValue.toString().padStart(paddingLength, '0')
        return listOfNotNull(
            effectivePrefix,
            displayPeriodSegment,
            paddedSequence
        ).joinToString("-")
    }

    private data class PeriodInfo(
        val periodKey: String,
        val displaySegment: String?
    )
}
