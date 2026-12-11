package com.nizamkhadijah.laundrymanagement.domain.catalog

import com.nizamkhadijah.laundrymanagement.domain.model.FeeApplicabilityScope
import com.nizamkhadijah.laundrymanagement.domain.model.FeeCalculationType
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceAdditionalFee
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceItem
import com.nizamkhadijah.laundrymanagement.domain.model.ServicePricingMode
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceUnitCode
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceVariant
import com.nizamkhadijah.laundrymanagement.domain.model.VariantAdjustmentType
import com.nizamkhadijah.laundrymanagement.domain.model.VariantPricingMode
import com.nizamkhadijah.laundrymanagement.domain.model.WeightRoundingMode

/**
 * Pure 64-bit integer pricing calculator per DEC-099 / DOC-045:
 * - No floating-point (`Float`/`Double`/`REAL`) arithmetic.
 * - Standard half-up integer division per line.
 * - Non-compounding additional fees.
 * - Weight rounding & minimum weight/fee rules applied deterministically.
 */
object ServicePricingCalculator {

    data class PricePreviewInput(
        val service: ServiceItem,
        val variant: ServiceVariant? = null,
        val quantity: Long = 1L,
        val actualWeightGrams: Long? = null,
        val selectedServiceFees: List<ServiceAdditionalFee> = emptyList(),
        val selectedOrderFees: List<ServiceAdditionalFee> = emptyList()
    )

    data class AppliedFeeBreakdown(
        val fee: ServiceAdditionalFee,
        val calculatedAmount: Long
    )

    data class PricePreviewBreakdown(
        val actualWeightGrams: Long?,
        val roundedWeightGrams: Long?,
        val billableWeightGrams: Long?,
        val effectiveUnitPrice: Long,
        val rawLineAmount: Long,
        val lineSubtotalAfterVariant: Long,
        val serviceFeeBreakdowns: List<AppliedFeeBreakdown>,
        val serviceFeesTotal: Long,
        val orderFeeBreakdowns: List<AppliedFeeBreakdown>,
        val orderFeesTotal: Long,
        val finalTotal: Long,
        val minimumWeightApplied: Boolean,
        val minimumFeeApplied: Boolean
    )

    /**
     * Exact half-up integer division for non-negative numerator and positive denominator.
     */
    fun roundHalfUpDiv(numerator: Long, denominator: Long): Long {
        require(denominator > 0L) { "Pembagi harus positif: $denominator" }
        require(numerator >= 0L) { "Pembilang tidak boleh negatif: $numerator" }
        val half = denominator / 2L
        return Math.addExact(numerator, half) / denominator
    }

    fun applyWeightRounding(
        actualWeightGrams: Long,
        mode: WeightRoundingMode,
        incrementGrams: Long?
    ): Long {
        require(actualWeightGrams > 0L) { "Berat aktual harus > 0 gram" }
        return when (mode) {
            WeightRoundingMode.NONE -> actualWeightGrams
            WeightRoundingMode.UP -> {
                val inc = requireNotNull(incrementGrams) { "Increment pembulatan wajib diisi" }
                require(inc > 0L) { "Increment pembulatan harus > 0" }
                val units = Math.addExact(actualWeightGrams, inc - 1L) / inc
                Math.multiplyExact(units, inc)
            }
            WeightRoundingMode.DOWN -> {
                val inc = requireNotNull(incrementGrams) { "Increment pembulatan wajib diisi" }
                require(inc > 0L) { "Increment pembulatan harus > 0" }
                Math.multiplyExact(actualWeightGrams / inc, inc)
            }
            WeightRoundingMode.NEAREST -> {
                val inc = requireNotNull(incrementGrams) { "Increment pembulatan wajib diisi" }
                require(inc > 0L) { "Increment pembulatan harus > 0" }
                val units = roundHalfUpDiv(actualWeightGrams, inc)
                Math.multiplyExact(units, inc)
            }
        }
    }

    fun calculatePreview(input: PricePreviewInput): PricePreviewBreakdown {
        val service = input.service
        val variant = input.variant
        require(input.quantity > 0L) { "Jumlah satuan harus lebih dari 0" }
        if (variant != null) {
            require(variant.serviceId == service.id) {
                "Varian tidak cocok dengan layanan yang dipilih."
            }
        }

        val effectiveUnitPrice: Long = if (variant == null) {
            service.basePrice
        } else {
            when (variant.pricingMode) {
                VariantPricingMode.FIXED_PRICE -> requireNotNull(variant.fixedPrice)
                VariantPricingMode.PRICE_ADJUSTMENT -> {
                    val adjValue = requireNotNull(variant.adjustmentValue)
                    when (requireNotNull(variant.adjustmentType)) {
                        VariantAdjustmentType.FIXED_AMOUNT ->
                            Math.addExact(service.basePrice, adjValue)
                        VariantAdjustmentType.PERCENTAGE -> {
                            val delta = roundHalfUpDiv(
                                Math.multiplyExact(service.basePrice, adjValue),
                                10_000L
                            )
                            Math.addExact(service.basePrice, delta)
                        }
                    }
                }
            }
        }

        val isWeightBased = service.unitCode == ServiceUnitCode.KG &&
            service.pricingMode == ServicePricingMode.PER_WEIGHT

        var roundedWeight: Long? = null
        var billableWeight: Long? = null
        var minimumWeightApplied = false

        val rawLineAmount: Long = when {
            isWeightBased -> {
                val actualGrams = input.actualWeightGrams
                    ?: throw IllegalArgumentException("Berat aktual (gram) wajib diisi untuk layanan kiloan.")
                require(actualGrams > 0L) { "Berat aktual harus lebih dari 0 gram." }
                val rounded = if (variant != null) {
                    applyWeightRounding(
                        actualWeightGrams = actualGrams,
                        mode = variant.weightRoundingMode,
                        incrementGrams = variant.weightRoundingIncrementGrams
                    )
                } else {
                    actualGrams
                }
                roundedWeight = rounded
                val minWeight = variant?.minimumWeightGrams
                val effectiveBillable = if (minWeight != null && rounded < minWeight) {
                    minimumWeightApplied = true
                    minWeight
                } else {
                    rounded
                }
                billableWeight = effectiveBillable
                roundHalfUpDiv(Math.multiplyExact(effectiveBillable, effectiveUnitPrice), 1000L)
            }
            service.pricingMode == ServicePricingMode.PER_UNIT -> {
                Math.multiplyExact(input.quantity, effectiveUnitPrice)
            }
            service.pricingMode == ServicePricingMode.FIXED -> {
                effectiveUnitPrice
            }
            else -> {
                // Fallback if unit is KG but pricingMode is PER_UNIT/FIXED
                if (service.pricingMode == ServicePricingMode.PER_UNIT) {
                    Math.multiplyExact(input.quantity, effectiveUnitPrice)
                } else {
                    effectiveUnitPrice
                }
            }
        }

        val minFee = variant?.minimumFee
        val minimumFeeApplied = minFee != null && rawLineAmount < minFee
        val lineSubtotal = if (minimumFeeApplied) minFee!! else rawLineAmount

        // Non-compounding SERVICE_ITEM fees on lineSubtotalAfterVariant
        val serviceFeeBreakdowns = input.selectedServiceFees
            .filter { it.applicabilityScope == FeeApplicabilityScope.SERVICE_ITEM }
            .filter { it.serviceId == null || it.serviceId == service.id }
            .map { fee ->
                val calcAmount = calculateFeeAmount(
                    fee = fee,
                    basisAmount = lineSubtotal,
                    unitQuantity = input.quantity
                )
                AppliedFeeBreakdown(fee = fee, calculatedAmount = calcAmount)
            }
        val serviceFeesTotal = serviceFeeBreakdowns.fold(0L) { acc, item ->
            Math.addExact(acc, item.calculatedAmount)
        }

        // Non-compounding ORDER fees on order basis (in simulator, single-line basis = lineSubtotal)
        val orderFeeBreakdowns = input.selectedOrderFees
            .filter { it.applicabilityScope == FeeApplicabilityScope.ORDER }
            .map { fee ->
                val calcAmount = calculateFeeAmount(
                    fee = fee,
                    basisAmount = lineSubtotal,
                    unitQuantity = input.quantity
                )
                AppliedFeeBreakdown(fee = fee, calculatedAmount = calcAmount)
            }
        val orderFeesTotal = orderFeeBreakdowns.fold(0L) { acc, item ->
            Math.addExact(acc, item.calculatedAmount)
        }

        val finalTotal = Math.addExact(
            Math.addExact(lineSubtotal, serviceFeesTotal),
            orderFeesTotal
        )

        return PricePreviewBreakdown(
            actualWeightGrams = input.actualWeightGrams,
            roundedWeightGrams = roundedWeight,
            billableWeightGrams = billableWeight,
            effectiveUnitPrice = effectiveUnitPrice,
            rawLineAmount = rawLineAmount,
            lineSubtotalAfterVariant = lineSubtotal,
            serviceFeeBreakdowns = serviceFeeBreakdowns,
            serviceFeesTotal = serviceFeesTotal,
            orderFeeBreakdowns = orderFeeBreakdowns,
            orderFeesTotal = orderFeesTotal,
            finalTotal = finalTotal,
            minimumWeightApplied = minimumWeightApplied,
            minimumFeeApplied = minimumFeeApplied
        )
    }

    fun calculateFeeAmount(
        fee: ServiceAdditionalFee,
        basisAmount: Long,
        unitQuantity: Long
    ): Long {
        require(basisAmount >= 0L) { "Basis perhitungan biaya tidak boleh negatif" }
        require(unitQuantity > 0L) { "Jumlah unit biaya harus positif" }
        return when (fee.calculationType) {
            FeeCalculationType.FIXED -> requireNotNull(fee.amount)
            FeeCalculationType.PER_UNIT -> Math.multiplyExact(requireNotNull(fee.amount), unitQuantity)
            FeeCalculationType.PERCENTAGE -> {
                val bps = requireNotNull(fee.percentageBasisPoints)
                roundHalfUpDiv(Math.multiplyExact(basisAmount, bps), 10_000L)
            }
        }
    }

    /**
     * Validates and converts a decimal kilogram string (e.g. "2,5" or "2.5") into integer grams
     * without floating-point rounding drift.
     */
    fun parseKilogramsInputToGramsOrNull(rawKg: String): Long? {
        val trimmed = rawKg.trim().replace(',', '.')
        if (trimmed.isEmpty()) return null
        if (!KG_REGEX.matches(trimmed)) return null
        val parts = trimmed.split('.')
        val wholeKg = parts[0].toLongOrNull() ?: return null
        val fracPart = parts.getOrNull(1).orEmpty()
        if (fracPart.length > 3) return null
        val paddedMilli = fracPart.padEnd(3, '0').toLongOrNull() ?: return null
        return runCatching {
            val wholeGrams = Math.multiplyExact(wholeKg, 1000L)
            Math.addExact(wholeGrams, paddedMilli)
        }.getOrNull()?.takeIf { it > 0L }
    }

    fun formatGramsAsKilograms(grams: Long): String {
        val whole = grams / 1000L
        val rem = (grams % 1000L).toInt()
        if (rem == 0) return "$whole kg"
        val frac = rem.toString().padStart(3, '0').trimEnd('0')
        return "$whole,$frac kg"
    }

    private val KG_REGEX = Regex("^\\d+(?:\\.\\d{1,3})?$")
}
