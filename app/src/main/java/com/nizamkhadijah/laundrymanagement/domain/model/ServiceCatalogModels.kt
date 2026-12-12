package com.nizamkhadijah.laundrymanagement.domain.model

import com.nizamkhadijah.laundrymanagement.domain.catalog.FixedServiceCategory

enum class CatalogStatus {
    ACTIVE,
    INACTIVE;

    companion object {
        fun fromStorage(value: String): CatalogStatus {
            return entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Status katalog tidak dikenali: $value")
        }

        fun fromStorageOrNull(value: String): CatalogStatus? {
            return entries.firstOrNull { it.name == value }
        }
    }
}

enum class ServiceUnitCode(val labelId: String) {
    KG("Kg"),
    PCS("Pcs"),
    PAIR("Pasang"),
    ITEM("Item");

    companion object {
        fun fromStorage(value: String): ServiceUnitCode {
            return entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Satuan layanan tidak dikenali: $value")
        }

        fun fromStorageOrNull(value: String): ServiceUnitCode? {
            return entries.firstOrNull { it.name == value }
        }
    }
}

enum class ServicePricingMode(val labelId: String) {
    PER_WEIGHT("Per Berat (Kg)"),
    PER_UNIT("Per Satuan"),
    FIXED("Harga Tetap");

    companion object {
        fun fromStorage(value: String): ServicePricingMode {
            return entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Mode harga layanan tidak dikenali: $value")
        }

        fun fromStorageOrNull(value: String): ServicePricingMode? {
            return entries.firstOrNull { it.name == value }
        }
    }
}

enum class VariantPricingMode {
    FIXED_PRICE,
    PRICE_ADJUSTMENT;

    companion object {
        fun fromStorage(value: String): VariantPricingMode {
            return entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Mode harga varian tidak dikenali: $value")
        }

        fun fromStorageOrNull(value: String): VariantPricingMode? {
            return entries.firstOrNull { it.name == value }
        }
    }
}

enum class VariantAdjustmentType {
    FIXED_AMOUNT,
    PERCENTAGE;

    companion object {
        fun fromStorage(value: String): VariantAdjustmentType {
            return entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Tipe penyesuaian varian tidak dikenali: $value")
        }

        fun fromStorageOrNull(value: String): VariantAdjustmentType? {
            return entries.firstOrNull { it.name == value }
        }
    }
}

enum class WeightRoundingMode {
    NONE,
    UP,
    DOWN,
    NEAREST;

    companion object {
        fun fromStorage(value: String): WeightRoundingMode {
            return entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Mode pembulatan berat tidak dikenali: $value")
        }

        fun fromStorageOrNull(value: String): WeightRoundingMode? {
            return entries.firstOrNull { it.name == value }
        }
    }
}

enum class FeeApplicabilityScope {
    SERVICE_ITEM,
    ORDER;

    companion object {
        fun fromStorage(value: String): FeeApplicabilityScope {
            return entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Cakupan biaya tambahan tidak dikenali: $value")
        }

        fun fromStorageOrNull(value: String): FeeApplicabilityScope? {
            return entries.firstOrNull { it.name == value }
        }
    }
}

enum class FeeCalculationType {
    FIXED,
    PER_UNIT,
    PERCENTAGE;

    companion object {
        fun fromStorage(value: String): FeeCalculationType {
            return entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Tipe kalkulasi biaya tambahan tidak dikenali: $value")
        }

        fun fromStorageOrNull(value: String): FeeCalculationType? {
            return entries.firstOrNull { it.name == value }
        }
    }
}

enum class FeeApplicationMode {
    MANUAL,
    AUTOMATIC;

    companion object {
        fun fromStorage(value: String): FeeApplicationMode {
            return entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Mode penerapan biaya tambahan tidak dikenali: $value")
        }

        fun fromStorageOrNull(value: String): FeeApplicationMode? {
            return entries.firstOrNull { it.name == value }
        }
    }
}

data class ServiceCategory(
    val id: String,
    val businessId: String,
    val name: String,
    val code: String,
    val description: String?,
    val sortOrder: Int,
    val status: CatalogStatus,
    val createdAt: Long,
    val updatedAt: Long
)

data class ServiceItem(
    val id: String,
    val businessId: String,
    val categoryId: String,
    val serviceCode: String,
    val name: String,
    val unitCode: ServiceUnitCode,
    val pricingMode: ServicePricingMode,
    val basePrice: Long,
    val estimatedDurationMinutes: Int?,
    val description: String?,
    val status: CatalogStatus,
    val createdAt: Long,
    val updatedAt: Long
)

data class ServiceVariant(
    val id: String,
    val businessId: String,
    val serviceId: String,
    val variantCode: String,
    val name: String,
    val pricingMode: VariantPricingMode,
    val fixedPrice: Long?,
    val adjustmentType: VariantAdjustmentType?,
    val adjustmentValue: Long?,
    val minimumWeightGrams: Long?,
    val minimumFee: Long?,
    val weightRoundingMode: WeightRoundingMode,
    val weightRoundingIncrementGrams: Long?,
    val estimatedDurationMinutes: Int?,
    val cutoffTime: String?,
    val status: CatalogStatus,
    val createdAt: Long,
    val updatedAt: Long
)

data class ServiceAdditionalFee(
    val id: String,
    val businessId: String,
    val serviceId: String?,
    val feeCode: String,
    val name: String,
    val applicabilityScope: FeeApplicabilityScope,
    val calculationType: FeeCalculationType,
    val amount: Long?,
    val percentageBasisPoints: Long?,
    val isOptional: Boolean,
    val applicationMode: FeeApplicationMode,
    val description: String?,
    val status: CatalogStatus
)

data class ServiceCatalogSnapshot(
    val categories: List<ServiceCategory>,
    val services: List<ServiceItem>,
    val variantsByServiceId: Map<String, List<ServiceVariant>>,
    val additionalFees: List<ServiceAdditionalFee>,
    val canManageCatalog: Boolean,
    val legacyCategoriesById: Map<String, ServiceCategory> = emptyMap()
) {
    fun resolveFixedCategory(categoryId: String): FixedServiceCategory {
        val category = legacyCategoriesById[categoryId]
            ?: categories.firstOrNull { it.id == categoryId }
        if (category != null) {
            return FixedServiceCategory.resolveFromCategory(category.code, category.name)
        }
        return FixedServiceCategory.fromCodeOrNull(categoryId) ?: FixedServiceCategory.LAINNYA
    }

    fun categoryIdFor(fixed: FixedServiceCategory): String? {
        return categories.firstOrNull {
            FixedServiceCategory.fromCodeOrNull(it.code) == fixed
        }?.id
    }
}

sealed interface ServiceCatalogQueryResult {
    data class Success(val snapshot: ServiceCatalogSnapshot) : ServiceCatalogQueryResult
    data object UnauthenticatedSession : ServiceCatalogQueryResult
    data object InvalidSession : ServiceCatalogQueryResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : ServiceCatalogQueryResult
}

sealed interface ServiceMutationResult {
    data class Success(val service: ServiceItem) : ServiceMutationResult
    data class InvalidInput(val message: String) : ServiceMutationResult
    data object DuplicateCode : ServiceMutationResult
    data object CategoryNotFound : ServiceMutationResult
    data object NotFound : ServiceMutationResult
    data object UnauthenticatedSession : ServiceMutationResult
    data object InvalidSession : ServiceMutationResult
    data object PermissionDenied : ServiceMutationResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : ServiceMutationResult
}

sealed interface ServiceVariantMutationResult {
    data class Success(val variant: ServiceVariant) : ServiceVariantMutationResult
    data class InvalidInput(val message: String) : ServiceVariantMutationResult
    data object DuplicateCode : ServiceVariantMutationResult
    data object ServiceNotFound : ServiceVariantMutationResult
    data object NotFound : ServiceVariantMutationResult
    data object UnauthenticatedSession : ServiceVariantMutationResult
    data object InvalidSession : ServiceVariantMutationResult
    data object PermissionDenied : ServiceVariantMutationResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : ServiceVariantMutationResult
}

sealed interface ServiceAdditionalFeeMutationResult {
    data class Success(val fee: ServiceAdditionalFee) : ServiceAdditionalFeeMutationResult
    data class InvalidInput(val message: String) : ServiceAdditionalFeeMutationResult
    data object ServiceNotFound : ServiceAdditionalFeeMutationResult
    data object NotFound : ServiceAdditionalFeeMutationResult
    data object UnauthenticatedSession : ServiceAdditionalFeeMutationResult
    data object InvalidSession : ServiceAdditionalFeeMutationResult
    data object PermissionDenied : ServiceAdditionalFeeMutationResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : ServiceAdditionalFeeMutationResult
}

sealed interface CatalogDeleteResult {
    data object Deleted : CatalogDeleteResult
    data class InUseBlocked(val message: String) : CatalogDeleteResult
    data object NotFound : CatalogDeleteResult
    data object UnauthenticatedSession : CatalogDeleteResult
    data object InvalidSession : CatalogDeleteResult
    data object PermissionDenied : CatalogDeleteResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : CatalogDeleteResult
}
