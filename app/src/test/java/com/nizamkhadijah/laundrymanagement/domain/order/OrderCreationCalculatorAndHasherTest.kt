package com.nizamkhadijah.laundrymanagement.domain.order

import com.nizamkhadijah.laundrymanagement.domain.model.CatalogStatus
import com.nizamkhadijah.laundrymanagement.domain.model.FeeApplicabilityScope
import com.nizamkhadijah.laundrymanagement.domain.model.FeeApplicationMode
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OrderCreationCalculatorAndHasherTest {

    private val calculator = OrderCreationCalculator()
    private val bizId = "biz-calc-1"
    private val actorId = "user-owner-1"

    private fun kgService(
        id: String = "svc-kg",
        basePrice: Long = 8_000L
    ) = ServiceItem(
        id = id,
        businessId = bizId,
        categoryId = "cat-1",
        serviceCode = "CUCI_KG",
        name = "Cuci Lipat",
        unitCode = ServiceUnitCode.KG,
        pricingMode = ServicePricingMode.PER_WEIGHT,
        basePrice = basePrice,
        estimatedDurationMinutes = 1440,
        description = null,
        status = CatalogStatus.ACTIVE,
        createdAt = 1_000L,
        updatedAt = 1_000L
    )

    private fun pcsService(
        id: String = "svc-pcs",
        basePrice: Long = 5_000L
    ) = ServiceItem(
        id = id,
        businessId = bizId,
        categoryId = "cat-1",
        serviceCode = "SATUAN_PCS",
        name = "Cuci Satuan",
        unitCode = ServiceUnitCode.PCS,
        pricingMode = ServicePricingMode.PER_UNIT,
        basePrice = basePrice,
        estimatedDurationMinutes = 1440,
        description = null,
        status = CatalogStatus.ACTIVE,
        createdAt = 1_000L,
        updatedAt = 1_000L
    )

    private fun fixedService(
        id: String = "svc-fixed",
        basePrice: Long = 12_500L
    ) = ServiceItem(
        id = id,
        businessId = bizId,
        categoryId = "cat-1",
        serviceCode = "KARPET_FIXED",
        name = "Cuci Karpet Paket",
        unitCode = ServiceUnitCode.ITEM,
        pricingMode = ServicePricingMode.FIXED,
        basePrice = basePrice,
        estimatedDurationMinutes = 2880,
        description = null,
        status = CatalogStatus.ACTIVE,
        createdAt = 1_000L,
        updatedAt = 1_000L
    )

    private fun variant(
        serviceId: String = "svc-kg",
        pricingMode: VariantPricingMode = VariantPricingMode.PRICE_ADJUSTMENT,
        fixedPrice: Long? = null,
        adjustmentType: VariantAdjustmentType? = VariantAdjustmentType.FIXED_AMOUNT,
        adjustmentValue: Long? = 0L,
        minimumWeightGrams: Long? = null,
        minimumFee: Long? = null,
        roundingMode: WeightRoundingMode = WeightRoundingMode.NONE,
        roundingIncrementGrams: Long? = null
    ) = ServiceVariant(
        id = "var-1",
        businessId = bizId,
        serviceId = serviceId,
        variantCode = "VAR-1",
        name = "Varian Uji",
        pricingMode = pricingMode,
        fixedPrice = fixedPrice,
        adjustmentType = adjustmentType,
        adjustmentValue = adjustmentValue,
        minimumWeightGrams = minimumWeightGrams,
        minimumFee = minimumFee,
        weightRoundingMode = roundingMode,
        weightRoundingIncrementGrams = roundingIncrementGrams,
        estimatedDurationMinutes = null,
        cutoffTime = null,
        status = CatalogStatus.ACTIVE,
        createdAt = 1_000L,
        updatedAt = 1_000L
    )

    private fun validateSingleItem(
        serviceId: String = "svc-kg",
        variantId: String? = null,
        quantity: Long = 1L,
        weightInput: OrderItemWeightInput? = null,
        manualOverride: OrderManualPriceOverrideInput? = null,
        manualAdjustments: List<OrderManualAdjustmentInput> = emptyList(),
        manualOrderAdjustments: List<OrderManualAdjustmentInput> = emptyList()
    ): ValidatedOrderCreationInput {
        val req = OrderCreateRequest(
            businessId = bizId,
            customerId = "cust-1",
            idempotencyKey = "idem-calc-1",
            items = listOf(
                OrderCreateItemInput(
                    serviceId = serviceId,
                    variantId = variantId,
                    quantity = quantity,
                    weightInput = weightInput,
                    manualPriceOverride = manualOverride,
                    manualAdjustments = manualAdjustments
                )
            ),
            manualOrderAdjustments = manualOrderAdjustments
        )
        return (calculator.validatePureInput(req) as OrderCreationCalculator.PureInputValidationResult.Valid).validated
    }

    @Test
    fun `golden tests 1 to 12 match M3_TRANSACTION_CALCULATION_CONTRACT section 9`() {
        // 1. KG basic: 2,5 kg x Rp8.000/kg = Rp20.000
        run {
            val v = validateSingleItem(weightInput = OrderItemWeightInput.KilogramsText("2,5"))
            val res = calculator.calculateOrder(
                resolvedItems = listOf(ResolvedOrderItemMaster(v.items.single(), kgService(), null, emptyList())),
                appliedOrderFees = emptyList(),
                manualOrderAdjustments = emptyList(),
                actorUserId = actorId
            ) as OrderCreationCalculator.CalculationResult.Calculated
            assertEquals(2500, res.plan.items.single().actualWeightGrams)
            assertEquals(2500, res.plan.items.single().billableWeightGrams)
            assertEquals(20_000L, res.plan.grandTotal)
        }

        // 2. KG fractional: 0,075 kg x Rp8.000/kg = Rp600
        run {
            val v = validateSingleItem(weightInput = OrderItemWeightInput.KilogramsText("0,075"))
            val res = calculator.calculateOrder(
                resolvedItems = listOf(ResolvedOrderItemMaster(v.items.single(), kgService(), null, emptyList())),
                appliedOrderFees = emptyList(),
                manualOrderAdjustments = emptyList(),
                actorUserId = actorId
            ) as OrderCreationCalculator.CalculationResult.Calculated
            assertEquals(75, res.plan.items.single().actualWeightGrams)
            assertEquals(600L, res.plan.grandTotal)
        }

        // 3. KG min weight: 1.200 g, min 2.000 g, Rp8.000/kg = Rp16.000
        run {
            val v = validateSingleItem(variantId = "var-1", weightInput = OrderItemWeightInput.Grams(1_200L))
            val res = calculator.calculateOrder(
                resolvedItems = listOf(
                    ResolvedOrderItemMaster(
                        v.items.single(),
                        kgService(),
                        variant(minimumWeightGrams = 2_000L),
                        emptyList()
                    )
                ),
                appliedOrderFees = emptyList(),
                manualOrderAdjustments = emptyList(),
                actorUserId = actorId
            ) as OrderCreationCalculator.CalculationResult.Calculated
            assertEquals(1_200, res.plan.items.single().actualWeightGrams)
            assertEquals(2_000, res.plan.items.single().billableWeightGrams)
            assertEquals(16_000L, res.plan.grandTotal)
        }

        // 4. KG rounding UP: 2.120 g, increment 500 g, Rp8.000/kg = 2.500 g -> Rp20.000
        run {
            val v = validateSingleItem(variantId = "var-1", weightInput = OrderItemWeightInput.Grams(2_120L))
            val res = calculator.calculateOrder(
                resolvedItems = listOf(
                    ResolvedOrderItemMaster(
                        v.items.single(),
                        kgService(),
                        variant(roundingMode = WeightRoundingMode.UP, roundingIncrementGrams = 500L),
                        emptyList()
                    )
                ),
                appliedOrderFees = emptyList(),
                manualOrderAdjustments = emptyList(),
                actorUserId = actorId
            ) as OrderCreationCalculator.CalculationResult.Calculated
            assertEquals(2_120, res.plan.items.single().actualWeightGrams)
            assertEquals(2_500, res.plan.items.single().billableWeightGrams)
            assertEquals(20_000L, res.plan.grandTotal)
        }

        // 5. KG rounding DOWN: 2.120 g, increment 500 g, Rp8.000/kg = 2.000 g -> Rp16.000
        run {
            val v = validateSingleItem(variantId = "var-1", weightInput = OrderItemWeightInput.Grams(2_120L))
            val res = calculator.calculateOrder(
                resolvedItems = listOf(
                    ResolvedOrderItemMaster(
                        v.items.single(),
                        kgService(),
                        variant(roundingMode = WeightRoundingMode.DOWN, roundingIncrementGrams = 500L),
                        emptyList()
                    )
                ),
                appliedOrderFees = emptyList(),
                manualOrderAdjustments = emptyList(),
                actorUserId = actorId
            ) as OrderCreationCalculator.CalculationResult.Calculated
            assertEquals(2_000, res.plan.items.single().billableWeightGrams)
            assertEquals(16_000L, res.plan.grandTotal)
        }

        // 6. KG nearest tie: 2.250 g, increment 500 g, Rp8.000/kg = 2.500 g -> Rp20.000
        run {
            val v = validateSingleItem(variantId = "var-1", weightInput = OrderItemWeightInput.Grams(2_250L))
            val res = calculator.calculateOrder(
                resolvedItems = listOf(
                    ResolvedOrderItemMaster(
                        v.items.single(),
                        kgService(),
                        variant(roundingMode = WeightRoundingMode.NEAREST, roundingIncrementGrams = 500L),
                        emptyList()
                    )
                ),
                appliedOrderFees = emptyList(),
                manualOrderAdjustments = emptyList(),
                actorUserId = actorId
            ) as OrderCreationCalculator.CalculationResult.Calculated
            assertEquals(2_500, res.plan.items.single().billableWeightGrams)
            assertEquals(20_000L, res.plan.grandTotal)
        }

        // 7. PCS: 3 pcs x Rp5.000 = Rp15.000
        run {
            val v = validateSingleItem(serviceId = "svc-pcs", quantity = 3L)
            val res = calculator.calculateOrder(
                resolvedItems = listOf(ResolvedOrderItemMaster(v.items.single(), pcsService(), null, emptyList())),
                appliedOrderFees = emptyList(),
                manualOrderAdjustments = emptyList(),
                actorUserId = actorId
            ) as OrderCreationCalculator.CalculationResult.Calculated
            assertNull(res.plan.items.single().actualWeightGrams)
            assertNull(res.plan.items.single().billableWeightGrams)
            assertEquals(15_000L, res.plan.grandTotal)
        }

        // 8. Fixed line: one line, fixed Rp12.500 = Rp12.500
        run {
            val v = validateSingleItem(serviceId = "svc-fixed", quantity = 1L)
            val res = calculator.calculateOrder(
                resolvedItems = listOf(ResolvedOrderItemMaster(v.items.single(), fixedService(), null, emptyList())),
                appliedOrderFees = emptyList(),
                manualOrderAdjustments = emptyList(),
                actorUserId = actorId
            ) as OrderCreationCalculator.CalculationResult.Calculated
            assertEquals(12_500L, res.plan.grandTotal)
        }

        // 9. 12.5% fee: base Rp20.000, 1.250 bps = Rp2.500
        run {
            val fee = ServiceAdditionalFee(
                id = "fee-pct",
                businessId = bizId,
                serviceId = null,
                feeCode = "EXPRESS_FEE",
                name = "Biaya Ekspres 12.5%",
                applicabilityScope = FeeApplicabilityScope.SERVICE_ITEM,
                calculationType = FeeCalculationType.PERCENTAGE,
                amount = null,
                percentageBasisPoints = 1_250L,
                isOptional = true,
                applicationMode = FeeApplicationMode.MANUAL,
                description = null,
                status = CatalogStatus.ACTIVE
            )
            val v = validateSingleItem(weightInput = OrderItemWeightInput.KilogramsText("2,500"))
            val res = calculator.calculateOrder(
                resolvedItems = listOf(ResolvedOrderItemMaster(v.items.single(), kgService(), null, listOf(fee))),
                appliedOrderFees = emptyList(),
                manualOrderAdjustments = emptyList(),
                actorUserId = actorId
            ) as OrderCreationCalculator.CalculationResult.Calculated
            assertEquals(20_000L, res.plan.subtotal)
            assertEquals(2_500L, res.plan.additionalFeeTotal)
            assertEquals(22_500L, res.plan.grandTotal)
        }

        // 10. Half-up tie: base Rp1, 5.000 bps = Rp1
        run {
            val fee = ServiceAdditionalFee(
                id = "fee-tie",
                businessId = bizId,
                serviceId = null,
                feeCode = "TIE_FEE",
                name = "Biaya Tie",
                applicabilityScope = FeeApplicabilityScope.ORDER,
                calculationType = FeeCalculationType.PERCENTAGE,
                amount = null,
                percentageBasisPoints = 5_000L,
                isOptional = true,
                applicationMode = FeeApplicationMode.MANUAL,
                description = null,
                status = CatalogStatus.ACTIVE
            )
            val v = validateSingleItem(serviceId = "svc-fixed", quantity = 1L)
            val res = calculator.calculateOrder(
                resolvedItems = listOf(ResolvedOrderItemMaster(v.items.single(), fixedService(basePrice = 1L), null, emptyList())),
                appliedOrderFees = listOf(fee),
                manualOrderAdjustments = emptyList(),
                actorUserId = actorId
            ) as OrderCreationCalculator.CalculationResult.Calculated
            assertEquals(1L, res.plan.subtotal)
            assertEquals(1L, res.plan.additionalFeeTotal)
            assertEquals(2L, res.plan.grandTotal)
        }

        // 11. Discount cap: base Rp10.000, discount Rp12.000 -> reject
        run {
            val v = validateSingleItem(
                serviceId = "svc-fixed",
                quantity = 1L,
                manualAdjustments = listOf(
                    OrderManualAdjustmentInput(
                        adjustmentType = OrderAdjustmentType.DISCOUNT,
                        calculationType = OrderAdjustmentCalculationType.FIXED,
                        calculationValue = 12_000L,
                        reason = "Diskon berlebih"
                    )
                )
            )
            val res = calculator.calculateOrder(
                resolvedItems = listOf(ResolvedOrderItemMaster(v.items.single(), fixedService(basePrice = 10_000L), null, emptyList())),
                appliedOrderFees = emptyList(),
                manualOrderAdjustments = emptyList(),
                actorUserId = actorId
            )
            assertTrue(res is OrderCreationCalculator.CalculationResult.Failed)
        }

        // 12. Overflow: multiplication exceeds Int64 -> reject cleanly
        run {
            val v = validateSingleItem(serviceId = "svc-pcs", quantity = 1_000_000L)
            val res = calculator.calculateOrder(
                resolvedItems = listOf(
                    ResolvedOrderItemMaster(
                        v.items.single(),
                        pcsService(basePrice = Long.MAX_VALUE / 100L),
                        null,
                        emptyList()
                    )
                ),
                appliedOrderFees = emptyList(),
                manualOrderAdjustments = emptyList(),
                actorUserId = actorId
            )
            assertTrue(res is OrderCreationCalculator.CalculationResult.Failed)
        }
    }

    @Test
    fun `kilogram parser enforces exact Indonesian decimal rules and rejects invalid formats`() {
        assertEquals(2_500L, OrderCreationCalculator.parseKilogramsExactToGramsOrNull("2,5"))
        assertEquals(2_500L, OrderCreationCalculator.parseKilogramsExactToGramsOrNull("2.500"))
        assertEquals(75L, OrderCreationCalculator.parseKilogramsExactToGramsOrNull("0,075"))
        assertEquals(3_000L, OrderCreationCalculator.parseKilogramsExactToGramsOrNull(" 3 "))

        assertNull(OrderCreationCalculator.parseKilogramsExactToGramsOrNull("0"))
        assertNull(OrderCreationCalculator.parseKilogramsExactToGramsOrNull("0,000"))
        assertNull(OrderCreationCalculator.parseKilogramsExactToGramsOrNull("-2,5"))
        assertNull(OrderCreationCalculator.parseKilogramsExactToGramsOrNull("+2,5"))
        assertNull(OrderCreationCalculator.parseKilogramsExactToGramsOrNull("1,2505"))
        assertNull(OrderCreationCalculator.parseKilogramsExactToGramsOrNull("1.200,5"))
        assertNull(OrderCreationCalculator.parseKilogramsExactToGramsOrNull("1,200.5"))
        assertNull(OrderCreationCalculator.parseKilogramsExactToGramsOrNull("NaN"))
        assertNull(OrderCreationCalculator.parseKilogramsExactToGramsOrNull("Infinity"))
        assertNull(OrderCreationCalculator.parseKilogramsExactToGramsOrNull(""))
    }

    @Test
    fun `rounding DOWN to zero is rejected and minimum_weight is applied before rounding`() {
        val vDownZero = validateSingleItem(variantId = "var-1", weightInput = OrderItemWeightInput.Grams(400L))
        val failRes = calculator.calculateOrder(
            resolvedItems = listOf(
                ResolvedOrderItemMaster(
                    vDownZero.items.single(),
                    kgService(),
                    variant(roundingMode = WeightRoundingMode.DOWN, roundingIncrementGrams = 500L),
                    emptyList()
                )
            ),
            appliedOrderFees = emptyList(),
            manualOrderAdjustments = emptyList(),
            actorUserId = actorId
        )
        assertTrue(failRes is OrderCreationCalculator.CalculationResult.Failed)

        // 400 g with minimumWeight 600 g and rounding DOWN increment 500 g -> basis 600 g -> DOWN to 500 g
        val vWithMin = validateSingleItem(variantId = "var-1", weightInput = OrderItemWeightInput.Grams(400L))
        val okRes = calculator.calculateOrder(
            resolvedItems = listOf(
                ResolvedOrderItemMaster(
                    vWithMin.items.single(),
                    kgService(basePrice = 10_000L),
                    variant(
                        minimumWeightGrams = 600L,
                        roundingMode = WeightRoundingMode.DOWN,
                        roundingIncrementGrams = 500L
                    ),
                    emptyList()
                )
            ),
            appliedOrderFees = emptyList(),
            manualOrderAdjustments = emptyList(),
            actorUserId = actorId
        ) as OrderCreationCalculator.CalculationResult.Calculated
        assertEquals(400, okRes.plan.items.single().actualWeightGrams)
        assertEquals(500, okRes.plan.items.single().billableWeightGrams)
        assertEquals(5_000L, okRes.plan.grandTotal)
    }

    @Test
    fun `variant pricing, minimum_fee, non-compounding fees, B9 PER_UNIT snapshot, and manual override`() {
        val pctVariant = variant(
            pricingMode = VariantPricingMode.PRICE_ADJUSTMENT,
            adjustmentType = VariantAdjustmentType.PERCENTAGE,
            adjustmentValue = 2_500L, // +25% on 8.000 = 10.000/kg
            minimumFee = 25_000L
        )
        val perUnitKgFee = ServiceAdditionalFee(
            id = "fee-pewangi",
            businessId = bizId,
            serviceId = "svc-kg",
            feeCode = "PEWANGI_EXTRA",
            name = "Pewangi Extra",
            applicabilityScope = FeeApplicabilityScope.SERVICE_ITEM,
            calculationType = FeeCalculationType.PER_UNIT,
            amount = 1_500L,
            percentageBasisPoints = null,
            isOptional = false,
            applicationMode = FeeApplicationMode.AUTOMATIC,
            description = null,
            status = CatalogStatus.ACTIVE
        )
        val orderPctFee = ServiceAdditionalFee(
            id = "fee-order-pct",
            businessId = bizId,
            serviceId = null,
            feeCode = "PACKING_PCT",
            name = "Packing 10%",
            applicabilityScope = FeeApplicabilityScope.ORDER,
            calculationType = FeeCalculationType.PERCENTAGE,
            amount = null,
            percentageBasisPoints = 1_000L, // 10% of aggregate subtotal after item discount (NOT compounding item fee)
            isOptional = false,
            applicationMode = FeeApplicationMode.AUTOMATIC,
            description = null,
            status = CatalogStatus.ACTIVE
        )

        val v = validateSingleItem(
            variantId = "var-1",
            weightInput = OrderItemWeightInput.KilogramsText("2,000"),
            manualOverride = OrderManualPriceOverrideInput(
                overrideUnitPrice = 11_000L,
                reason = "Negosiasi pelanggan tetap",
                approvedByUserId = "owner-1"
            ),
            manualAdjustments = listOf(
                OrderManualAdjustmentInput(
                    adjustmentType = OrderAdjustmentType.DISCOUNT,
                    calculationType = OrderAdjustmentCalculationType.FIXED,
                    calculationValue = 5_000L,
                    reason = "Diskon promo"
                )
            ),
            manualOrderAdjustments = listOf(
                OrderManualAdjustmentInput(
                    adjustmentType = OrderAdjustmentType.PRICE_CORRECTION,
                    calculationType = OrderAdjustmentCalculationType.FIXED,
                    calculationValue = 1_000L,
                    direction = OrderAdjustmentDirection.DEDUCT,
                    reason = "Pembulatan kasir"
                )
            )
        )

        val calc = calculator.calculateOrder(
            resolvedItems = listOf(
                ResolvedOrderItemMaster(
                    v.items.single(),
                    kgService(basePrice = 8_000L),
                    pctVariant,
                    listOf(perUnitKgFee)
                )
            ),
            appliedOrderFees = listOf(orderPctFee),
            manualOrderAdjustments = v.manualOrderAdjustments,
            actorUserId = actorId
        ) as OrderCreationCalculator.CalculationResult.Calculated

        val itemPlan = calc.plan.items.single()
        // Master effective = 8000 + 25% = 10000; manual override = 11000 -> raw = 22000; min_fee = 25000 -> line_subtotal = 25000
        assertEquals(11_000L, itemPlan.unitPrice)
        assertEquals(25_000L, itemPlan.lineSubtotal)
        assertEquals(5_000L, itemPlan.lineDiscount)
        // PER_UNIT fee on 2.000g * 1.500 = 3.000, persisted as FIXED with calculationTypeSnapshot=PER_UNIT & valueSnapshot=1500
        assertEquals(3_000L, itemPlan.lineAdditionalFee)
        assertEquals(23_000L, itemPlan.lineTotal)

        val feeAdj = itemPlan.itemAdjustments.first { it.serviceAdditionalFeeId == "fee-pewangi" }
        assertEquals(OrderAdjustmentCalculationType.FIXED, feeAdj.persistedCalculationType)
        assertEquals(3_000L, feeAdj.persistedCalculationValue)
        assertEquals("PER_UNIT", feeAdj.calculationTypeSnapshot)
        assertEquals(1_500L, feeAdj.calculationValueSnapshot)

        // Order percentage fee basis = 25.000 - 5.000 = 20.000 (excludes 3.000 item fee) -> 10% = 2.000
        val orderFeeAdj = calc.plan.orderAdjustments.first { it.serviceAdditionalFeeId == "fee-order-pct" }
        assertEquals(20_000L, orderFeeAdj.calculationBaseAmountSnapshot)
        assertEquals(2_000L, orderFeeAdj.calculatedAmount)

        // Totals: subtotal=25.000, discount=5.000 + 1.000(DEDUCT)=6.000, addFee=3.000 + 2.000=5.000, grand=24.000
        assertEquals(25_000L, calc.plan.subtotal)
        assertEquals(6_000L, calc.plan.discountTotal)
        assertEquals(5_000L, calc.plan.additionalFeeTotal)
        assertEquals(24_000L, calc.plan.grandTotal)

        val snapshot = JSONObject(itemPlan.pricingFormulaSnapshot)
        assertEquals(10_000L, snapshot.getLong("master_effective_unit_price"))
        assertEquals(11_000L, snapshot.getLong("effective_unit_price"))
        assertTrue(snapshot.getBoolean("minimum_fee_applied"))
        assertEquals(10_000L, snapshot.getJSONObject("manual_override").getLong("original_master_price"))
    }

    @Test
    fun `canonical payload hash is deterministic across formatting and idempotency_key changes, but changes on payload drift`() {
        val req1 = OrderCreateRequest(
            businessId = bizId,
            customerId = "cust-1",
            idempotencyKey = "idem-1",
            items = listOf(
                OrderCreateItemInput(
                    serviceId = "svc-kg",
                    weightInput = OrderItemWeightInput.KilogramsText("2,5"),
                    selectedServiceFeeIds = listOf("fee-b", "fee-a", "fee-b")
                )
            ),
            notes = "  Catatan uji  "
        )
        val req2SamePayloadDifferentKeyAndFormat = OrderCreateRequest(
            businessId = bizId,
            customerId = "cust-1",
            idempotencyKey = "idem-999",
            items = listOf(
                OrderCreateItemInput(
                    serviceId = "svc-kg",
                    weightInput = OrderItemWeightInput.Grams(2_500L),
                    selectedServiceFeeIds = listOf("fee-a", "fee-b")
                )
            ),
            notes = "Catatan uji"
        )
        val req3DifferentWeight = req1.copy(
            items = listOf(
                OrderCreateItemInput(
                    serviceId = "svc-kg",
                    weightInput = OrderItemWeightInput.Grams(2_600L),
                    selectedServiceFeeIds = listOf("fee-a", "fee-b")
                )
            )
        )

        val v1 = (calculator.validatePureInput(req1) as OrderCreationCalculator.PureInputValidationResult.Valid).validated
        val v2 = (calculator.validatePureInput(req2SamePayloadDifferentKeyAndFormat) as OrderCreationCalculator.PureInputValidationResult.Valid).validated
        val v3 = (calculator.validatePureInput(req3DifferentWeight) as OrderCreationCalculator.PureInputValidationResult.Valid).validated

        assertEquals(64, v1.payloadHash.length)
        assertTrue(v1.payloadHash.all { it in '0'..'9' || it in 'a'..'f' })
        assertEquals(v1.payloadHash, v2.payloadHash)
        assertNotEquals(v1.payloadHash, v3.payloadHash)
    }
}
