package com.nizamkhadijah.laundrymanagement.domain.order

import com.nizamkhadijah.laundrymanagement.domain.license.H2JcsCanonicalizer
import com.nizamkhadijah.laundrymanagement.domain.license.H2VerificationResult
import com.nizamkhadijah.laundrymanagement.domain.license.Rfc8785JcsCanonicalizer
import com.nizamkhadijah.laundrymanagement.domain.model.CatalogStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DocumentNumberDefaults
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
import org.json.JSONObject

/**
 * Pure, deterministic 64-bit integer calculation and validation engine for M3 orders
 * (`M3_TRANSACTION_CALCULATION_CONTRACT.md` §§1–9, DOC-045 §§4–6, DEC-099/100/129).
 *
 * Zero Float/Double usage; all multiplications, additions, and subtractions use overflow-checked
 * 64-bit integer arithmetic with half-up rounding to whole Rupiah.
 */
class OrderCreationCalculator(
    private val payloadHasher: OrderCanonicalPayloadHasher = OrderCanonicalPayloadHasher(),
    private val jcsCanonicalizer: H2JcsCanonicalizer = Rfc8785JcsCanonicalizer()
) {

    sealed interface PureInputValidationResult {
        data class Valid(val validated: ValidatedOrderCreationInput) : PureInputValidationResult
        data class Invalid(val field: String?, val message: String) : PureInputValidationResult
    }

    sealed interface CalculationResult {
        data class Calculated(val plan: CalculatedOrderPlan) : CalculationResult
        data class Failed(val field: String?, val message: String) : CalculationResult
    }

    fun validatePureInput(request: OrderCreateRequest): PureInputValidationResult {
        val businessId = request.businessId.trim()
        if (businessId.isEmpty()) {
            return PureInputValidationResult.Invalid("business_id", "ID bisnis wajib diisi.")
        }
        val customerId = request.customerId.trim()
        if (customerId.isEmpty()) {
            return PureInputValidationResult.Invalid("customer_id", "Pelanggan wajib dipilih.")
        }
        val idempotencyKey = request.idempotencyKey.trim()
        if (idempotencyKey.isEmpty()) {
            return PureInputValidationResult.Invalid("idempotency_key", "Kunci idempotensi wajib diisi.")
        }
        if (request.items.isEmpty()) {
            return PureInputValidationResult.Invalid("items", "Pesanan harus memiliki minimal satu layanan.")
        }
        if (request.estimatedCompletionAtUtcMillis != null && request.estimatedCompletionAtUtcMillis < 0L) {
            return PureInputValidationResult.Invalid(
                "estimated_completion_at",
                "Estimasi selesai tidak boleh negatif."
            )
        }
        if (request.centralLicenseId != null && request.centralLicenseId.isBlank()) {
            return PureInputValidationResult.Invalid(
                "central_license_id",
                "central_license_id tidak boleh kosong jika diisi."
            )
        }
        if (request.numberPaddingLength !in DocumentNumberDefaults.MIN_PADDING_LENGTH..DocumentNumberDefaults.MAX_PADDING_LENGTH) {
            return PureInputValidationResult.Invalid(
                "number_padding_length",
                "Panjang padding nomor order harus 1..12."
            )
        }
        val normalizedPrefix = request.numberPrefix?.trim()?.takeIf { it.isNotEmpty() }
        if (request.numberPrefix != null && normalizedPrefix == null) {
            return PureInputValidationResult.Invalid(
                "number_prefix",
                "Prefix nomor order tidak boleh hanya spasi."
            )
        }
        if (normalizedPrefix != null &&
            (normalizedPrefix.length !in DocumentNumberDefaults.MIN_PREFIX_LENGTH..DocumentNumberDefaults.MAX_PREFIX_LENGTH ||
                normalizedPrefix.any { ch -> ch !in 'A'..'Z' && ch !in '0'..'9' })
        ) {
            return PureInputValidationResult.Invalid(
                "number_prefix",
                "Prefix nomor order harus huruf kapital A-Z atau angka 0-9 (1..10 karakter)."
            )
        }

        val validatedItems = ArrayList<ValidatedOrderCreateItem>(request.items.size)
        for ((index, rawItem) in request.items.withIndex()) {
            val serviceId = rawItem.serviceId.trim()
            if (serviceId.isEmpty()) {
                return PureInputValidationResult.Invalid(
                    "items[$index].service_id",
                    "Layanan pada baris ${index + 1} wajib diisi."
                )
            }
            val variantId = rawItem.variantId?.trim()?.takeIf { it.isNotEmpty() }
            if (rawItem.variantId != null && variantId == null) {
                return PureInputValidationResult.Invalid(
                    "items[$index].variant_id",
                    "Varian pada baris ${index + 1} tidak boleh kosong."
                )
            }
            if (rawItem.quantity <= 0L || rawItem.quantity > Int.MAX_VALUE.toLong()) {
                return PureInputValidationResult.Invalid(
                    "items[$index].quantity",
                    "Kuantitas baris ${index + 1} harus bilangan bulat positif."
                )
            }

            val actualWeightGramsInt: Int? = when (val weight = rawItem.weightInput) {
                null -> null
                is OrderItemWeightInput.Grams -> {
                    if (weight.actualWeightGrams <= 0L || weight.actualWeightGrams > Int.MAX_VALUE.toLong()) {
                        return PureInputValidationResult.Invalid(
                            "items[$index].actual_weight_grams",
                            "Berat aktual baris ${index + 1} harus lebih dari 0 dan valid dalam gram."
                        )
                    }
                    weight.actualWeightGrams.toInt()
                }
                is OrderItemWeightInput.KilogramsText -> {
                    val parsedGrams = parseKilogramsExactToGramsOrNull(weight.rawKilograms)
                        ?: return PureInputValidationResult.Invalid(
                            "items[$index].weight_kg",
                            "Format berat kg baris ${index + 1} tidak valid (maksimal 3 angka desimal dan > 0)."
                        )
                    if (parsedGrams > Int.MAX_VALUE.toLong()) {
                        return PureInputValidationResult.Invalid(
                            "items[$index].weight_kg",
                            "Berat baris ${index + 1} melebihi batas maksimum."
                        )
                    }
                    parsedGrams.toInt()
                }
            }

            val validatedOverride = if (rawItem.manualPriceOverride != null) {
                val ov = rawItem.manualPriceOverride
                if (ov.overrideUnitPrice < 0L) {
                    return PureInputValidationResult.Invalid(
                        "items[$index].manual_price_override.override_unit_price",
                        "Harga manual baris ${index + 1} tidak boleh negatif."
                    )
                }
                val cleanReason = ov.reason.trim()
                if (cleanReason.isEmpty()) {
                    return PureInputValidationResult.Invalid(
                        "items[$index].manual_price_override.reason",
                        "Alasan perubahan harga manual baris ${index + 1} wajib diisi."
                    )
                }
                val approver = ov.approvedByUserId?.trim()?.takeIf { it.isNotEmpty() }
                if (ov.approvedByUserId != null && approver == null) {
                    return PureInputValidationResult.Invalid(
                        "items[$index].manual_price_override.approved_by_user_id",
                        "ID penyetuju tidak boleh kosong."
                    )
                }
                ValidatedManualPriceOverride(
                    overrideUnitPrice = ov.overrideUnitPrice,
                    reason = cleanReason,
                    approvedByUserId = approver
                )
            } else {
                null
            }

            val selectedFeeIds = normalizeIdList(rawItem.selectedServiceFeeIds)
                ?: return PureInputValidationResult.Invalid(
                    "items[$index].selected_service_fee_ids",
                    "Daftar biaya layanan baris ${index + 1} memuat ID kosong."
                )
            val excludedAutoFeeIds = normalizeIdList(rawItem.excludedOptionalAutoFeeIds)
                ?: return PureInputValidationResult.Invalid(
                    "items[$index].excluded_optional_auto_fee_ids",
                    "Daftar pengecualian biaya opsional baris ${index + 1} memuat ID kosong."
                )

            val validatedItemManualAdjs = ArrayList<ValidatedManualAdjustment>(rawItem.manualAdjustments.size)
            for ((adjIndex, adj) in rawItem.manualAdjustments.withIndex()) {
                when (
                    val res = validateManualAdjustmentInput(
                        fieldPrefix = "items[$index].manual_adjustments[$adjIndex]",
                        input = adj
                    )
                ) {
                    is ManualAdjValidation.Valid -> validatedItemManualAdjs.add(res.validated)
                    is ManualAdjValidation.Invalid ->
                        return PureInputValidationResult.Invalid(res.field, res.message)
                }
            }

            validatedItems.add(
                ValidatedOrderCreateItem(
                    serviceId = serviceId,
                    variantId = variantId,
                    quantity = rawItem.quantity.toInt(),
                    actualWeightGrams = actualWeightGramsInt,
                    manualPriceOverride = validatedOverride,
                    selectedServiceFeeIds = selectedFeeIds,
                    excludedOptionalAutoFeeIds = excludedAutoFeeIds,
                    manualAdjustments = validatedItemManualAdjs
                )
            )
        }

        val selectedOrderFees = normalizeIdList(request.selectedOrderFeeIds)
            ?: return PureInputValidationResult.Invalid(
                "selected_order_fee_ids",
                "Daftar biaya tambahan pesanan memuat ID kosong."
            )
        val excludedAutoOrderFees = normalizeIdList(request.excludedOptionalAutoOrderFeeIds)
            ?: return PureInputValidationResult.Invalid(
                "excluded_optional_auto_order_fee_ids",
                "Daftar pengecualian biaya opsional pesanan memuat ID kosong."
            )

        val validatedOrderAdjs = ArrayList<ValidatedManualAdjustment>(request.manualOrderAdjustments.size)
        for ((adjIndex, adj) in request.manualOrderAdjustments.withIndex()) {
            when (
                val res = validateManualAdjustmentInput(
                    fieldPrefix = "manual_order_adjustments[$adjIndex]",
                    input = adj
                )
            ) {
                is ManualAdjValidation.Valid -> validatedOrderAdjs.add(res.validated)
                is ManualAdjValidation.Invalid ->
                    return PureInputValidationResult.Invalid(res.field, res.message)
            }
        }

        val cleanNotes = request.notes?.trim()?.takeIf { it.isNotEmpty() }
        val cleanLicenseId = request.centralLicenseId?.trim()

        val digest = payloadHasher.hashValidatedInput(
            businessId = businessId,
            customerId = customerId,
            items = validatedItems,
            selectedOrderFeeIds = selectedOrderFees,
            excludedOptionalAutoOrderFeeIds = excludedAutoOrderFees,
            manualOrderAdjustments = validatedOrderAdjs,
            estimatedCompletionAtUtcMillis = request.estimatedCompletionAtUtcMillis,
            notes = cleanNotes,
            centralLicenseId = cleanLicenseId,
            numberPrefix = normalizedPrefix,
            numberPaddingLength = request.numberPaddingLength,
            numberResetPolicyName = request.numberResetPolicy.name
        )

        return PureInputValidationResult.Valid(
            ValidatedOrderCreationInput(
                businessId = businessId,
                customerId = customerId,
                idempotencyKey = idempotencyKey,
                items = validatedItems,
                selectedOrderFeeIds = selectedOrderFees,
                excludedOptionalAutoOrderFeeIds = excludedAutoOrderFees,
                manualOrderAdjustments = validatedOrderAdjs,
                estimatedCompletionAtUtcMillis = request.estimatedCompletionAtUtcMillis,
                notes = cleanNotes,
                centralLicenseId = cleanLicenseId,
                numberPrefix = normalizedPrefix,
                numberPaddingLength = request.numberPaddingLength,
                numberResetPolicy = request.numberResetPolicy,
                canonicalPayloadJson = digest.canonicalJson,
                payloadHash = digest.sha256Hex
            )
        )
    }

    fun calculateOrder(
        resolvedItems: List<ResolvedOrderItemMaster>,
        appliedOrderFees: List<ServiceAdditionalFee>,
        manualOrderAdjustments: List<ValidatedManualAdjustment>,
        actorUserId: String
    ): CalculationResult {
        if (resolvedItems.isEmpty()) {
            return CalculationResult.Failed("items", "Pesanan harus memiliki minimal satu item.")
        }

        val itemPlans = ArrayList<CalculatedOrderItemPlan>(resolvedItems.size)
        var orderSubtotal = 0L
        var itemDiscountTotal = 0L
        var itemAdditionalFeeTotal = 0L
        var sumLineSubtotalsAfterItemDiscounts = 0L

        for ((index, resolved) in resolvedItems.withIndex()) {
            val service = resolved.service
            val variant = resolved.variant
            val input = resolved.item

            if (service.status != CatalogStatus.ACTIVE) {
                return CalculationResult.Failed(
                    "items[$index].service_id",
                    "Layanan '${service.name}' sudah tidak aktif."
                )
            }
            if (service.basePrice < 0L) {
                return CalculationResult.Failed(
                    "items[$index].service_id",
                    "Harga dasar layanan tidak valid."
                )
            }
            if (variant != null) {
                if (variant.businessId != service.businessId || variant.serviceId != service.id) {
                    return CalculationResult.Failed(
                        "items[$index].variant_id",
                        "Varian tidak cocok dengan layanan '${service.name}'."
                    )
                }
                if (variant.status != CatalogStatus.ACTIVE) {
                    return CalculationResult.Failed(
                        "items[$index].variant_id",
                        "Varian '${variant.name}' sudah tidak aktif."
                    )
                }
            }

            // Unit code vs pricing mode compatibility (M3 §4-5)
            when (service.pricingMode) {
                ServicePricingMode.PER_WEIGHT -> {
                    if (service.unitCode != ServiceUnitCode.KG) {
                        return CalculationResult.Failed(
                            "items[$index].service_id",
                            "Mode PER_WEIGHT hanya berlaku untuk satuan KG."
                        )
                    }
                }
                ServicePricingMode.PER_UNIT -> {
                    if (service.unitCode == ServiceUnitCode.KG) {
                        return CalculationResult.Failed(
                            "items[$index].service_id",
                            "Mode PER_UNIT hanya berlaku untuk satuan PCS/PAIR/ITEM."
                        )
                    }
                }
                ServicePricingMode.FIXED -> {
                    if (input.quantity != 1) {
                        return CalculationResult.Failed(
                            "items[$index].quantity",
                            "Layanan mode FIXED wajib memiliki kuantitas = 1."
                        )
                    }
                }
            }

            // Weight & quantity invariants per DEC-129 / M3 §4
            val actualWeightGrams: Int?
            val roundedWeightGrams: Long?
            val billableWeightGrams: Int?
            var minimumWeightApplied = false

            if (service.unitCode == ServiceUnitCode.KG) {
                if (input.quantity != 1) {
                    return CalculationResult.Failed(
                        "items[$index].quantity",
                        "Baris layanan KG wajib memiliki kuantitas = 1 per batch timbang."
                    )
                }
                val rawActual = input.actualWeightGrams
                    ?: return CalculationResult.Failed(
                        "items[$index].actual_weight_grams",
                        "Berat aktual wajib diisi untuk layanan kiloan."
                    )
                if (rawActual <= 0) {
                    return CalculationResult.Failed(
                        "items[$index].actual_weight_grams",
                        "Berat aktual harus lebih dari 0 gram."
                    )
                }
                actualWeightGrams = rawActual

                val minWeight = variant?.minimumWeightGrams
                if (minWeight != null && minWeight < 0L) {
                    return CalculationResult.Failed("items[$index].variant_id", "Minimum berat varian tidak valid.")
                }
                val weightAfterMinimum = if (minWeight != null && rawActual.toLong() < minWeight) {
                    minimumWeightApplied = true
                    minWeight
                } else {
                    rawActual.toLong()
                }

                val rounded = try {
                    applyVariantRounding(
                        basisGrams = weightAfterMinimum,
                        mode = variant?.weightRoundingMode ?: WeightRoundingMode.NONE,
                        incrementGrams = variant?.weightRoundingIncrementGrams
                    )
                } catch (e: ArithmeticException) {
                    return CalculationResult.Failed("items[$index].actual_weight_grams", "Perhitungan berat melebihi batas kapasitas.")
                } catch (e: IllegalArgumentException) {
                    return CalculationResult.Failed("items[$index].variant_id", e.message ?: "Konfigurasi pembulatan berat tidak valid.")
                }

                if (rounded <= 0L || rounded > Int.MAX_VALUE.toLong()) {
                    return CalculationResult.Failed(
                        "items[$index].actual_weight_grams",
                        "Berat tagihan hasil pembulatan tidak valid (harus > 0 gram)."
                    )
                }
                roundedWeightGrams = rounded
                billableWeightGrams = rounded.toInt()
            } else {
                if (input.actualWeightGrams != null) {
                    return CalculationResult.Failed(
                        "items[$index].actual_weight_grams",
                        "Layanan non-KG tidak boleh memiliki data berat."
                    )
                }
                actualWeightGrams = null
                roundedWeightGrams = null
                billableWeightGrams = null
            }

            // Effective unit price from service + variant (+ optional manual override)
            val masterEffectiveUnitPrice = try {
                computeMasterEffectivePrice(service, variant)
            } catch (e: ArithmeticException) {
                return CalculationResult.Failed("items[$index]", "Perhitungan harga efektif melebihi batas kapasitas.")
            } catch (e: IllegalArgumentException) {
                return CalculationResult.Failed("items[$index].variant_id", e.message ?: "Konfigurasi harga varian tidak valid.")
            }
            if (masterEffectiveUnitPrice < 0L) {
                return CalculationResult.Failed("items[$index]", "Harga efektif tidak boleh negatif.")
            }

            val effectiveUnitPrice = input.manualPriceOverride?.overrideUnitPrice ?: masterEffectiveUnitPrice

            // Base line amount + minimum fee floor
            val rawLineAmount = try {
                when (service.pricingMode) {
                    ServicePricingMode.PER_WEIGHT ->
                        roundHalfUpDiv(
                            Math.multiplyExact(billableWeightGrams!!.toLong(), effectiveUnitPrice),
                            1000L
                        )
                    ServicePricingMode.PER_UNIT ->
                        Math.multiplyExact(input.quantity.toLong(), effectiveUnitPrice)
                    ServicePricingMode.FIXED ->
                        effectiveUnitPrice
                }
            } catch (e: ArithmeticException) {
                return CalculationResult.Failed("items[$index]", "Perhitungan subtotal baris melebihi batas kapasitas.")
            }

            val minFee = variant?.minimumFee
            if (minFee != null && minFee < 0L) {
                return CalculationResult.Failed("items[$index].variant_id", "Minimum biaya varian tidak valid.")
            }
            val minimumFeeApplied = minFee != null && rawLineAmount < minFee
            val lineSubtotal = if (minimumFeeApplied) minFee!! else rawLineAmount
            if (lineSubtotal < 0L) {
                return CalculationResult.Failed("items[$index]", "Subtotal baris tidak boleh negatif.")
            }

            // Item-level adjustments: B9 SERVICE_ITEM fees + manual item adjustments
            val itemAdjustments = ArrayList<CalculatedAdjustmentPlan>()
            var lineAdditionalFee = 0L
            var lineDiscount = 0L

            for (fee in resolved.appliedServiceFees) {
                if (fee.status != CatalogStatus.ACTIVE ||
                    fee.applicabilityScope != FeeApplicabilityScope.SERVICE_ITEM ||
                    (fee.serviceId != null && fee.serviceId != service.id)
                ) {
                    return CalculationResult.Failed(
                        "items[$index].selected_service_fee_ids",
                        "Biaya layanan '${fee.name}' tidak berlaku atau tidak aktif untuk layanan ini."
                    )
                }
                val calcFee = try {
                    calculateB9FeeAmount(
                        fee = fee,
                        basisAmount = lineSubtotal,
                        quantity = input.quantity,
                        billableWeightGrams = billableWeightGrams
                    )
                } catch (e: ArithmeticException) {
                    return CalculationResult.Failed("items[$index]", "Perhitungan biaya layanan melebihi batas kapasitas.")
                } catch (e: IllegalArgumentException) {
                    return CalculationResult.Failed("items[$index]", e.message ?: "Konfigurasi biaya layanan tidak valid.")
                }
                if (calcFee < 0L) {
                    return CalculationResult.Failed("items[$index]", "Nilai biaya tambahan tidak boleh negatif.")
                }
                lineAdditionalFee = try {
                    Math.addExact(lineAdditionalFee, calcFee)
                } catch (e: ArithmeticException) {
                    return CalculationResult.Failed("items[$index]", "Total biaya tambahan baris melebihi batas kapasitas.")
                }
                itemAdjustments.add(
                    buildB9AdjustmentPlan(
                        orderItemIndex = index,
                        fee = fee,
                        basisAmount = lineSubtotal,
                        quantity = input.quantity,
                        billableWeightGrams = billableWeightGrams,
                        calculatedAmount = calcFee
                    )
                )
            }

            for (adj in input.manualAdjustments) {
                val eligibleBase = lineSubtotal
                val calcAdj = try {
                    calculateAdjustmentAmount(
                        calculationType = adj.calculationType,
                        calculationValue = adj.calculationValue,
                        eligibleBase = eligibleBase
                    )
                } catch (e: ArithmeticException) {
                    return CalculationResult.Failed("items[$index].manual_adjustments", "Perhitungan penyesuaian melebihi batas kapasitas.")
                }
                if (calcAdj < 0L) {
                    return CalculationResult.Failed("items[$index].manual_adjustments", "Hasil penyesuaian tidak boleh negatif.")
                }

                when (adj.direction) {
                    OrderAdjustmentDirection.DEDUCT -> {
                        val nextLineDiscount = try {
                            Math.addExact(lineDiscount, calcAdj)
                        } catch (e: ArithmeticException) {
                            return CalculationResult.Failed("items[$index].manual_adjustments", "Total diskon baris melebihi batas kapasitas.")
                        }
                        if (nextLineDiscount > lineSubtotal) {
                            return CalculationResult.Failed(
                                "items[$index].manual_adjustments",
                                "Diskon/pengurangan item tidak boleh melebihi subtotal item."
                            )
                        }
                        lineDiscount = nextLineDiscount
                    }
                    OrderAdjustmentDirection.ADD -> {
                        lineAdditionalFee = try {
                            Math.addExact(lineAdditionalFee, calcAdj)
                        } catch (e: ArithmeticException) {
                            return CalculationResult.Failed("items[$index].manual_adjustments", "Total penambahan item melebihi batas kapasitas.")
                        }
                    }
                }

                itemAdjustments.add(
                    CalculatedAdjustmentPlan(
                        orderItemIndex = index,
                        adjustmentType = adj.adjustmentType,
                        persistedCalculationType = adj.calculationType,
                        persistedCalculationValue = adj.calculationValue,
                        calculatedAmount = calcAdj,
                        direction = adj.direction,
                        serviceAdditionalFeeId = null,
                        feeCodeSnapshot = null,
                        feeNameSnapshot = null,
                        calculationTypeSnapshot = adj.calculationType.name,
                        calculationValueSnapshot = adj.calculationValue,
                        calculationBaseAmountSnapshot = eligibleBase,
                        reason = adj.reason,
                        approvedByUserId = adj.approvedByUserId
                    )
                )
            }

            val lineAfterDiscount = try {
                Math.subtractExact(lineSubtotal, lineDiscount)
            } catch (e: ArithmeticException) {
                return CalculationResult.Failed("items[$index]", "Selisih subtotal baris tidak valid.")
            }
            if (lineAfterDiscount < 0L) {
                return CalculationResult.Failed("items[$index]", "Diskon item melebihi subtotal item.")
            }

            val lineTotal = try {
                Math.addExact(lineAfterDiscount, lineAdditionalFee)
            } catch (e: ArithmeticException) {
                return CalculationResult.Failed("items[$index]", "Total baris melebihi batas kapasitas.")
            }
            if (lineTotal < 0L) {
                return CalculationResult.Failed("items[$index]", "Total baris tidak boleh negatif.")
            }

            val formulaJson = buildPricingFormulaSnapshotJson(
                service = service,
                variant = variant,
                masterEffectiveUnitPrice = masterEffectiveUnitPrice,
                effectiveUnitPrice = effectiveUnitPrice,
                manualOverride = input.manualPriceOverride,
                actualWeightGrams = actualWeightGrams,
                roundedWeightGrams = roundedWeightGrams,
                billableWeightGrams = billableWeightGrams,
                minimumWeightApplied = minimumWeightApplied,
                minimumFeeApplied = minimumFeeApplied,
                rawLineAmount = rawLineAmount,
                lineSubtotal = lineSubtotal,
                actorUserId = actorUserId
            )

            orderSubtotal = try {
                Math.addExact(orderSubtotal, lineSubtotal)
            } catch (e: ArithmeticException) {
                return CalculationResult.Failed("subtotal", "Subtotal pesanan melebihi batas kapasitas.")
            }
            itemDiscountTotal = try {
                Math.addExact(itemDiscountTotal, lineDiscount)
            } catch (e: ArithmeticException) {
                return CalculationResult.Failed("discount_total", "Diskon pesanan melebihi batas kapasitas.")
            }
            itemAdditionalFeeTotal = try {
                Math.addExact(itemAdditionalFeeTotal, lineAdditionalFee)
            } catch (e: ArithmeticException) {
                return CalculationResult.Failed("additional_fee_total", "Biaya tambahan pesanan melebihi batas kapasitas.")
            }
            sumLineSubtotalsAfterItemDiscounts = try {
                Math.addExact(sumLineSubtotalsAfterItemDiscounts, lineAfterDiscount)
            } catch (e: ArithmeticException) {
                return CalculationResult.Failed("subtotal", "Basis kalkulasi order melebihi batas kapasitas.")
            }

            itemPlans.add(
                CalculatedOrderItemPlan(
                    serviceId = service.id,
                    serviceNameSnapshot = service.name,
                    serviceCodeSnapshot = service.serviceCode,
                    unitCodeSnapshot = service.unitCode,
                    variantId = variant?.id,
                    variantNameSnapshot = variant?.name,
                    quantity = input.quantity,
                    actualWeightGrams = actualWeightGrams,
                    billableWeightGrams = billableWeightGrams,
                    unitPrice = effectiveUnitPrice,
                    basePriceSnapshot = service.basePrice,
                    pricingFormulaSnapshot = formulaJson,
                    lineSubtotal = lineSubtotal,
                    lineDiscount = lineDiscount,
                    lineAdditionalFee = lineAdditionalFee,
                    lineTotal = lineTotal,
                    itemAdjustments = itemAdjustments
                )
            )
        }

        // Order-level adjustments (non-compounding basis = sum of line subtotals after item discounts)
        val orderEligibleBasis = sumLineSubtotalsAfterItemDiscounts
        val totalLineCountOrUnits = itemPlans.sumOf { item ->
            try {
                Math.addExact(0L, item.quantity.toLong())
            } catch (e: ArithmeticException) {
                return CalculationResult.Failed("selected_order_fee_ids", "Total kuantitas unit melebihi batas kapasitas.")
            }
        }
        val orderAdjustments = ArrayList<CalculatedAdjustmentPlan>()
        var orderLevelDeductions = 0L
        var orderLevelAdditions = 0L

        for (fee in appliedOrderFees) {
            if (fee.status != CatalogStatus.ACTIVE ||
                fee.applicabilityScope != FeeApplicabilityScope.ORDER ||
                fee.serviceId != null
            ) {
                return CalculationResult.Failed(
                    "selected_order_fee_ids",
                    "Biaya tambahan pesanan '${fee.name}' tidak aktif atau cakupan tidak sesuai."
                )
            }
            val calcFee = try {
                when (fee.calculationType) {
                    FeeCalculationType.FIXED -> requireNotNull(fee.amount)
                    FeeCalculationType.PER_UNIT -> {
                        val unitAmt = requireNotNull(fee.amount)
                        // Order-level PER_UNIT sums exact per-line unit contributions before final half-up
                        var acc = 0L
                        for (item in itemPlans) {
                            val lineContrib = if (item.unitCodeSnapshot == ServiceUnitCode.KG) {
                                roundHalfUpDiv(
                                    Math.multiplyExact(unitAmt, item.billableWeightGrams!!.toLong()),
                                    1000L
                                )
                            } else {
                                Math.multiplyExact(unitAmt, item.quantity.toLong())
                            }
                            acc = Math.addExact(acc, lineContrib)
                        }
                        acc
                    }
                    FeeCalculationType.PERCENTAGE ->
                        roundHalfUpDiv(
                            Math.multiplyExact(orderEligibleBasis, requireNotNull(fee.percentageBasisPoints)),
                            10_000L
                        )
                }
            } catch (e: ArithmeticException) {
                return CalculationResult.Failed("selected_order_fee_ids", "Perhitungan biaya pesanan melebihi batas kapasitas.")
            } catch (e: IllegalArgumentException) {
                return CalculationResult.Failed("selected_order_fee_ids", e.message ?: "Konfigurasi biaya pesanan tidak valid.")
            }
            if (calcFee < 0L) {
                return CalculationResult.Failed("selected_order_fee_ids", "Biaya pesanan tidak boleh negatif.")
            }
            orderLevelAdditions = try {
                Math.addExact(orderLevelAdditions, calcFee)
            } catch (e: ArithmeticException) {
                return CalculationResult.Failed("additional_fee_total", "Total biaya pesanan melebihi batas kapasitas.")
            }
            orderAdjustments.add(
                buildB9AdjustmentPlan(
                    orderItemIndex = null,
                    fee = fee,
                    basisAmount = orderEligibleBasis,
                    quantity = if (totalLineCountOrUnits > Int.MAX_VALUE) Int.MAX_VALUE else totalLineCountOrUnits.toInt(),
                    billableWeightGrams = null,
                    calculatedAmount = calcFee
                )
            )
        }

        for (adj in manualOrderAdjustments) {
            val calcAdj = try {
                calculateAdjustmentAmount(
                    calculationType = adj.calculationType,
                    calculationValue = adj.calculationValue,
                    eligibleBase = orderEligibleBasis
                )
            } catch (e: ArithmeticException) {
                return CalculationResult.Failed("manual_order_adjustments", "Perhitungan penyesuaian pesanan melebihi batas kapasitas.")
            }
            if (calcAdj < 0L) {
                return CalculationResult.Failed("manual_order_adjustments", "Nilai penyesuaian pesanan tidak boleh negatif.")
            }

            when (adj.direction) {
                OrderAdjustmentDirection.DEDUCT -> {
                    val nextOrderDeductions = try {
                        Math.addExact(orderLevelDeductions, calcAdj)
                    } catch (e: ArithmeticException) {
                        return CalculationResult.Failed("manual_order_adjustments", "Total pengurangan pesanan melebihi batas kapasitas.")
                    }
                    if (nextOrderDeductions > orderEligibleBasis) {
                        return CalculationResult.Failed(
                            "manual_order_adjustments",
                            "Diskon/pengurangan pesanan tidak boleh melebihi basis subtotal pesanan."
                        )
                    }
                    orderLevelDeductions = nextOrderDeductions
                }
                OrderAdjustmentDirection.ADD -> {
                    orderLevelAdditions = try {
                        Math.addExact(orderLevelAdditions, calcAdj)
                    } catch (e: ArithmeticException) {
                        return CalculationResult.Failed("manual_order_adjustments", "Total penambahan pesanan melebihi batas kapasitas.")
                    }
                }
            }

            orderAdjustments.add(
                CalculatedAdjustmentPlan(
                    orderItemIndex = null,
                    adjustmentType = adj.adjustmentType,
                    persistedCalculationType = adj.calculationType,
                    persistedCalculationValue = adj.calculationValue,
                    calculatedAmount = calcAdj,
                    direction = adj.direction,
                    serviceAdditionalFeeId = null,
                    feeCodeSnapshot = null,
                    feeNameSnapshot = null,
                    calculationTypeSnapshot = adj.calculationType.name,
                    calculationValueSnapshot = adj.calculationValue,
                    calculationBaseAmountSnapshot = orderEligibleBasis,
                    reason = adj.reason,
                    approvedByUserId = adj.approvedByUserId
                )
            )
        }

        val totalDiscount = try {
            Math.addExact(itemDiscountTotal, orderLevelDeductions)
        } catch (e: ArithmeticException) {
            return CalculationResult.Failed("discount_total", "Total diskon pesanan melebihi batas kapasitas.")
        }
        val totalAdditionalFee = try {
            Math.addExact(itemAdditionalFeeTotal, orderLevelAdditions)
        } catch (e: ArithmeticException) {
            return CalculationResult.Failed("additional_fee_total", "Total biaya tambahan pesanan melebihi batas kapasitas.")
        }

        val subtotalMinusDiscount = try {
            Math.subtractExact(orderSubtotal, totalDiscount)
        } catch (e: ArithmeticException) {
            return CalculationResult.Failed("grand_total", "Perhitungan total pesanan tidak valid.")
        }
        if (subtotalMinusDiscount < 0L) {
            return CalculationResult.Failed("discount_total", "Total diskon tidak boleh melebihi subtotal.")
        }

        val grandTotal = try {
            Math.addExact(subtotalMinusDiscount, totalAdditionalFee)
        } catch (e: ArithmeticException) {
            return CalculationResult.Failed("grand_total", "Grand total pesanan melebihi batas kapasitas.")
        }
        if (grandTotal < 0L) {
            return CalculationResult.Failed("grand_total", "Grand total pesanan tidak boleh negatif.")
        }

        val allAdjustments = ArrayList<CalculatedAdjustmentPlan>(
            itemPlans.sumOf { it.itemAdjustments.size } + orderAdjustments.size
        )
        itemPlans.forEach { allAdjustments.addAll(it.itemAdjustments) }
        allAdjustments.addAll(orderAdjustments)

        return CalculationResult.Calculated(
            CalculatedOrderPlan(
                items = itemPlans,
                orderAdjustments = orderAdjustments,
                allAdjustments = allAdjustments,
                subtotal = orderSubtotal,
                discountTotal = totalDiscount,
                additionalFeeTotal = totalAdditionalFee,
                grandTotal = grandTotal
            )
        )
    }

    private sealed interface ManualAdjValidation {
        data class Valid(val validated: ValidatedManualAdjustment) : ManualAdjValidation
        data class Invalid(val field: String, val message: String) : ManualAdjValidation
    }

    private fun validateManualAdjustmentInput(
        fieldPrefix: String,
        input: OrderManualAdjustmentInput
    ): ManualAdjValidation {
        if (input.calculationValue < 0L) {
            return ManualAdjValidation.Invalid(
                "$fieldPrefix.calculation_value",
                "Nilai penyesuaian tidak boleh negatif."
            )
        }
        val resolvedDirection = when (input.adjustmentType) {
            OrderAdjustmentType.DISCOUNT -> {
                if (input.direction != null && input.direction != OrderAdjustmentDirection.DEDUCT) {
                    return ManualAdjValidation.Invalid(
                        "$fieldPrefix.direction",
                        "Penyesuaian DISCOUNT wajib berarah DEDUCT."
                    )
                }
                OrderAdjustmentDirection.DEDUCT
            }
            OrderAdjustmentType.ADDITIONAL_FEE -> {
                if (input.direction != null && input.direction != OrderAdjustmentDirection.ADD) {
                    return ManualAdjValidation.Invalid(
                        "$fieldPrefix.direction",
                        "Penyesuaian ADDITIONAL_FEE wajib berarah ADD."
                    )
                }
                OrderAdjustmentDirection.ADD
            }
            OrderAdjustmentType.PRICE_CORRECTION -> {
                input.direction ?: return ManualAdjValidation.Invalid(
                    "$fieldPrefix.direction",
                    "PRICE_CORRECTION wajib menyatakan arah ADD atau DEDUCT."
                )
            }
        }
        val cleanReason = input.reason.trim()
        if (cleanReason.isEmpty()) {
            return ManualAdjValidation.Invalid(
                "$fieldPrefix.reason",
                "Alasan penyesuaian manual wajib diisi."
            )
        }
        val approver = input.approvedByUserId?.trim()?.takeIf { it.isNotEmpty() }
        if (input.approvedByUserId != null && approver == null) {
            return ManualAdjValidation.Invalid(
                "$fieldPrefix.approved_by_user_id",
                "ID penyetuju tidak boleh kosong."
            )
        }
        return ManualAdjValidation.Valid(
            ValidatedManualAdjustment(
                adjustmentType = input.adjustmentType,
                calculationType = input.calculationType,
                calculationValue = input.calculationValue,
                direction = resolvedDirection,
                reason = cleanReason,
                approvedByUserId = approver
            )
        )
    }

    private fun normalizeIdList(ids: List<String>): List<String>? {
        val result = ArrayList<String>(ids.size)
        for (raw in ids) {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null
            if (trimmed !in result) {
                result.add(trimmed)
            }
        }
        return result
    }

    private fun computeMasterEffectivePrice(
        service: ServiceItem,
        variant: ServiceVariant?
    ): Long {
        if (variant == null) return service.basePrice
        return when (variant.pricingMode) {
            VariantPricingMode.FIXED_PRICE ->
                variant.fixedPrice ?: throw IllegalArgumentException("Harga tetap varian belum diisi.")
            VariantPricingMode.PRICE_ADJUSTMENT -> {
                val adjValue = variant.adjustmentValue
                    ?: throw IllegalArgumentException("Nilai penyesuaian varian belum diisi.")
                if (adjValue < 0L) {
                    throw IllegalArgumentException("Nilai penyesuaian varian tidak boleh negatif.")
                }
                when (variant.adjustmentType) {
                    VariantAdjustmentType.FIXED_AMOUNT -> Math.addExact(service.basePrice, adjValue)
                    VariantAdjustmentType.PERCENTAGE -> {
                        val delta = roundHalfUpDiv(
                            Math.multiplyExact(service.basePrice, adjValue),
                            10_000L
                        )
                        Math.addExact(service.basePrice, delta)
                    }
                    null -> throw IllegalArgumentException("Tipe penyesuaian varian belum diisi.")
                }
            }
        }
    }

    private fun calculateB9FeeAmount(
        fee: ServiceAdditionalFee,
        basisAmount: Long,
        quantity: Int,
        billableWeightGrams: Int?
    ): Long {
        return when (fee.calculationType) {
            FeeCalculationType.FIXED -> {
                val amount = fee.amount
                    ?: throw IllegalArgumentException("Nominal biaya '${fee.name}' belum diisi.")
                require(amount >= 0L) { "Nominal biaya tidak boleh negatif." }
                amount
            }
            FeeCalculationType.PER_UNIT -> {
                val amount = fee.amount
                    ?: throw IllegalArgumentException("Nominal per unit biaya '${fee.name}' belum diisi.")
                require(amount >= 0L) { "Nominal biaya tidak boleh negatif." }
                if (billableWeightGrams != null) {
                    roundHalfUpDiv(Math.multiplyExact(amount, billableWeightGrams.toLong()), 1000L)
                } else {
                    Math.multiplyExact(amount, quantity.toLong())
                }
            }
            FeeCalculationType.PERCENTAGE -> {
                val bps = fee.percentageBasisPoints
                    ?: throw IllegalArgumentException("Persentase biaya '${fee.name}' belum diisi.")
                require(bps >= 0L) { "Persentase biaya tidak boleh negatif." }
                roundHalfUpDiv(Math.multiplyExact(basisAmount, bps), 10_000L)
            }
        }
    }

    private fun buildB9AdjustmentPlan(
        orderItemIndex: Int?,
        fee: ServiceAdditionalFee,
        basisAmount: Long,
        quantity: Int,
        billableWeightGrams: Int?,
        calculatedAmount: Long
    ): CalculatedAdjustmentPlan {
        // B12 SQLite guard permits calculation_type IN ('FIXED', 'PERCENTAGE'); PER_UNIT B9 fees
        // materialize as FIXED with calculation_type_snapshot = 'PER_UNIT' and original unit rate
        // preserved in calculation_value_snapshot (DEC-100).
        val persistedType: OrderAdjustmentCalculationType
        val persistedValue: Long
        val snapshotValue: Long
        val snapshotBase: Long

        when (fee.calculationType) {
            FeeCalculationType.FIXED -> {
                val amt = requireNotNull(fee.amount)
                persistedType = OrderAdjustmentCalculationType.FIXED
                persistedValue = amt
                snapshotValue = amt
                snapshotBase = basisAmount
            }
            FeeCalculationType.PER_UNIT -> {
                val unitAmt = requireNotNull(fee.amount)
                persistedType = OrderAdjustmentCalculationType.FIXED
                persistedValue = calculatedAmount
                snapshotValue = unitAmt
                snapshotBase = billableWeightGrams?.toLong() ?: quantity.toLong()
            }
            FeeCalculationType.PERCENTAGE -> {
                val bps = requireNotNull(fee.percentageBasisPoints)
                persistedType = OrderAdjustmentCalculationType.PERCENTAGE
                persistedValue = bps
                snapshotValue = bps
                snapshotBase = basisAmount
            }
        }

        return CalculatedAdjustmentPlan(
            orderItemIndex = orderItemIndex,
            adjustmentType = OrderAdjustmentType.ADDITIONAL_FEE,
            persistedCalculationType = persistedType,
            persistedCalculationValue = persistedValue,
            calculatedAmount = calculatedAmount,
            direction = OrderAdjustmentDirection.ADD,
            serviceAdditionalFeeId = fee.id,
            feeCodeSnapshot = fee.feeCode,
            feeNameSnapshot = fee.name,
            calculationTypeSnapshot = fee.calculationType.name,
            calculationValueSnapshot = snapshotValue,
            calculationBaseAmountSnapshot = snapshotBase,
            reason = null,
            approvedByUserId = null
        )
    }

    private fun calculateAdjustmentAmount(
        calculationType: OrderAdjustmentCalculationType,
        calculationValue: Long,
        eligibleBase: Long
    ): Long {
        return when (calculationType) {
            OrderAdjustmentCalculationType.FIXED -> calculationValue
            OrderAdjustmentCalculationType.PERCENTAGE ->
                roundHalfUpDiv(Math.multiplyExact(eligibleBase, calculationValue), 10_000L)
        }
    }

    private fun buildPricingFormulaSnapshotJson(
        service: ServiceItem,
        variant: ServiceVariant?,
        masterEffectiveUnitPrice: Long,
        effectiveUnitPrice: Long,
        manualOverride: ValidatedManualPriceOverride?,
        actualWeightGrams: Int?,
        roundedWeightGrams: Long?,
        billableWeightGrams: Int?,
        minimumWeightApplied: Boolean,
        minimumFeeApplied: Boolean,
        rawLineAmount: Long,
        lineSubtotal: Long,
        actorUserId: String
    ): String {
        val obj = JSONObject().apply {
            put("schema_version", OrderCanonicalPayloadHasher.CANONICAL_PAYLOAD_SCHEMA_VERSION)
            put("calculation_contract_version", OrderCanonicalPayloadHasher.CALCULATION_CONTRACT_VERSION)
            put("service_id", service.id)
            put("service_code", service.serviceCode)
            put("unit_code", service.unitCode.name)
            put("pricing_mode", service.pricingMode.name)
            put("base_price", service.basePrice)
            put("variant_id", variant?.id ?: JSONObject.NULL)
            put("variant_code", variant?.variantCode ?: JSONObject.NULL)
            put("variant_pricing_mode", variant?.pricingMode?.name ?: JSONObject.NULL)
            put("variant_fixed_price", variant?.fixedPrice ?: JSONObject.NULL)
            put("variant_adjustment_type", variant?.adjustmentType?.name ?: JSONObject.NULL)
            put("variant_adjustment_value", variant?.adjustmentValue ?: JSONObject.NULL)
            put("minimum_weight_grams", variant?.minimumWeightGrams ?: JSONObject.NULL)
            put("minimum_fee", variant?.minimumFee ?: JSONObject.NULL)
            put("weight_rounding_mode", (variant?.weightRoundingMode ?: WeightRoundingMode.NONE).name)
            put("weight_rounding_increment_grams", variant?.weightRoundingIncrementGrams ?: JSONObject.NULL)
            put("master_effective_unit_price", masterEffectiveUnitPrice)
            put("effective_unit_price", effectiveUnitPrice)
            put(
                "manual_override",
                manualOverride?.let { ov ->
                    JSONObject().apply {
                        put("original_master_price", masterEffectiveUnitPrice)
                        put("override_unit_price", ov.overrideUnitPrice)
                        put("reason", ov.reason)
                        put("actor_user_id", actorUserId)
                        put("approved_by_user_id", ov.approvedByUserId ?: JSONObject.NULL)
                    }
                } ?: JSONObject.NULL
            )
            put("actual_weight_grams", actualWeightGrams ?: JSONObject.NULL)
            put("rounded_weight_grams", roundedWeightGrams ?: JSONObject.NULL)
            put("billable_weight_grams", billableWeightGrams ?: JSONObject.NULL)
            put("minimum_weight_applied", minimumWeightApplied)
            put("minimum_fee_applied", minimumFeeApplied)
            put("raw_line_amount", rawLineAmount)
            put("line_subtotal", lineSubtotal)
        }
        return when (val jcs = jcsCanonicalizer.canonicalizeToString(obj.toString())) {
            is H2VerificationResult.Verified -> jcs.value
            is H2VerificationResult.Rejected -> obj.toString()
        }
    }

    companion object {
        /**
         * Exact half-up integer division without overflow risk even near Long.MAX_VALUE.
         */
        fun roundHalfUpDiv(numerator: Long, denominator: Long): Long {
            require(denominator > 0L) { "Pembagi harus positif: $denominator" }
            require(numerator >= 0L) { "Pembilang tidak boleh negatif: $numerator" }
            val quotient = numerator / denominator
            val remainder = numerator % denominator
            return if (remainder >= denominator - remainder) {
                Math.addExact(quotient, 1L)
            } else {
                quotient
            }
        }

        fun applyVariantRounding(
            basisGrams: Long,
            mode: WeightRoundingMode,
            incrementGrams: Long?
        ): Long {
            require(basisGrams > 0L) { "Berat dasar harus lebih dari 0 gram." }
            return when (mode) {
                WeightRoundingMode.NONE -> basisGrams
                WeightRoundingMode.UP -> {
                    val inc = requireNotNull(incrementGrams) { "Kelipatan pembulatan berat wajib diisi." }
                    require(inc > 0L) { "Kelipatan pembulatan berat harus lebih dari 0." }
                    val full = basisGrams / inc
                    val units = if (basisGrams % inc == 0L) full else Math.addExact(full, 1L)
                    Math.multiplyExact(units, inc)
                }
                WeightRoundingMode.DOWN -> {
                    val inc = requireNotNull(incrementGrams) { "Kelipatan pembulatan berat wajib diisi." }
                    require(inc > 0L) { "Kelipatan pembulatan berat harus lebih dari 0." }
                    Math.multiplyExact(basisGrams / inc, inc)
                }
                WeightRoundingMode.NEAREST -> {
                    val inc = requireNotNull(incrementGrams) { "Kelipatan pembulatan berat wajib diisi." }
                    require(inc > 0L) { "Kelipatan pembulatan berat harus lebih dari 0." }
                    val units = roundHalfUpDiv(basisGrams, inc)
                    Math.multiplyExact(units, inc)
                }
            }
        }

        fun parseKilogramsExactToGramsOrNull(rawKilograms: String): Long? {
            val trimmed = rawKilograms.trim()
            if (trimmed.isEmpty()) return null
            val normalized = trimmed.replace(',', '.')
            if (!EXACT_KG_REGEX.matches(normalized)) return null
            val parts = normalized.split('.')
            val wholeKg = parts[0].toLongOrNull() ?: return null
            val fracPart = parts.getOrNull(1).orEmpty()
            if (fracPart.length > 3) return null
            val milli = fracPart.padEnd(3, '0').toLongOrNull() ?: return null
            return runCatching {
                val wholeGrams = Math.multiplyExact(wholeKg, 1000L)
                Math.addExact(wholeGrams, milli)
            }.getOrNull()?.takeIf { it > 0L }
        }

        private val EXACT_KG_REGEX = Regex("^\\d+(?:\\.\\d{1,3})?$")
    }
}
