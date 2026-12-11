package com.nizamkhadijah.laundrymanagement.data.repository

import com.nizamkhadijah.laundrymanagement.domain.model.CatalogDeleteResult
import com.nizamkhadijah.laundrymanagement.domain.model.CatalogStatus
import com.nizamkhadijah.laundrymanagement.domain.model.FeeApplicabilityScope
import com.nizamkhadijah.laundrymanagement.domain.model.FeeApplicationMode
import com.nizamkhadijah.laundrymanagement.domain.model.FeeCalculationType
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceAdditionalFeeMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceCatalogQueryResult
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceCategoryMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.ServicePricingMode
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceUnitCode
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceVariantMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.VariantAdjustmentType
import com.nizamkhadijah.laundrymanagement.domain.model.VariantPricingMode
import com.nizamkhadijah.laundrymanagement.domain.model.WeightRoundingMode

interface ServiceCatalogRepository {

    suspend fun getCatalogSnapshot(): ServiceCatalogQueryResult

    suspend fun createCategory(
        code: String,
        name: String,
        description: String?,
        sortOrder: Int = 0
    ): ServiceCategoryMutationResult

    suspend fun updateCategory(
        categoryId: String,
        code: String,
        name: String,
        description: String?,
        sortOrder: Int
    ): ServiceCategoryMutationResult

    suspend fun setCategoryStatus(
        categoryId: String,
        status: CatalogStatus
    ): ServiceCategoryMutationResult

    suspend fun deleteUnusedCategory(categoryId: String): CatalogDeleteResult

    suspend fun createService(
        categoryId: String,
        serviceCode: String,
        name: String,
        unitCode: ServiceUnitCode,
        pricingMode: ServicePricingMode,
        basePrice: Long,
        estimatedDurationMinutes: Int?,
        description: String?
    ): ServiceMutationResult

    suspend fun updateService(
        serviceId: String,
        categoryId: String,
        serviceCode: String,
        name: String,
        unitCode: ServiceUnitCode,
        pricingMode: ServicePricingMode,
        basePrice: Long,
        estimatedDurationMinutes: Int?,
        description: String?
    ): ServiceMutationResult

    suspend fun setServiceStatus(
        serviceId: String,
        status: CatalogStatus
    ): ServiceMutationResult

    suspend fun deleteUnusedService(serviceId: String): CatalogDeleteResult

    suspend fun createVariant(
        serviceId: String,
        variantCode: String,
        name: String,
        pricingMode: VariantPricingMode,
        fixedPrice: Long?,
        adjustmentType: VariantAdjustmentType?,
        adjustmentValue: Long?,
        minimumWeightGrams: Long?,
        minimumFee: Long?,
        weightRoundingMode: WeightRoundingMode,
        weightRoundingIncrementGrams: Long?,
        estimatedDurationMinutes: Int?,
        cutoffTime: String?
    ): ServiceVariantMutationResult

    suspend fun updateVariant(
        variantId: String,
        variantCode: String,
        name: String,
        pricingMode: VariantPricingMode,
        fixedPrice: Long?,
        adjustmentType: VariantAdjustmentType?,
        adjustmentValue: Long?,
        minimumWeightGrams: Long?,
        minimumFee: Long?,
        weightRoundingMode: WeightRoundingMode,
        weightRoundingIncrementGrams: Long?,
        estimatedDurationMinutes: Int?,
        cutoffTime: String?
    ): ServiceVariantMutationResult

    suspend fun setVariantStatus(
        variantId: String,
        status: CatalogStatus
    ): ServiceVariantMutationResult

    suspend fun deleteUnusedVariant(variantId: String): CatalogDeleteResult

    suspend fun createAdditionalFee(
        serviceId: String?,
        feeCode: String,
        name: String,
        applicabilityScope: FeeApplicabilityScope,
        calculationType: FeeCalculationType,
        amount: Long?,
        percentageBasisPoints: Long?,
        isOptional: Boolean,
        applicationMode: FeeApplicationMode,
        description: String?
    ): ServiceAdditionalFeeMutationResult

    suspend fun updateAdditionalFee(
        feeId: String,
        serviceId: String?,
        feeCode: String,
        name: String,
        applicabilityScope: FeeApplicabilityScope,
        calculationType: FeeCalculationType,
        amount: Long?,
        percentageBasisPoints: Long?,
        isOptional: Boolean,
        applicationMode: FeeApplicationMode,
        description: String?
    ): ServiceAdditionalFeeMutationResult

    suspend fun setAdditionalFeeStatus(
        feeId: String,
        status: CatalogStatus
    ): ServiceAdditionalFeeMutationResult

    suspend fun deleteUnusedAdditionalFee(feeId: String): CatalogDeleteResult
}
