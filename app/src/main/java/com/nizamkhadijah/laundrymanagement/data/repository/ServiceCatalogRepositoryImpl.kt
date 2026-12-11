package com.nizamkhadijah.laundrymanagement.data.repository

import com.nizamkhadijah.laundrymanagement.data.local.dao.computeNextUpdatedAt
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.entity.AuditLogEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ServiceAdditionalFeeEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ServiceCategoryEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ServiceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ServiceVariantEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.AuditActorType
import com.nizamkhadijah.laundrymanagement.domain.model.AuditEntityType
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CatalogDeleteResult
import com.nizamkhadijah.laundrymanagement.domain.model.CatalogStatus
import com.nizamkhadijah.laundrymanagement.domain.model.FeeApplicabilityScope
import com.nizamkhadijah.laundrymanagement.domain.model.FeeApplicationMode
import com.nizamkhadijah.laundrymanagement.domain.model.FeeCalculationType
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceAdditionalFee
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceAdditionalFeeMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceCatalogQueryResult
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceCatalogSnapshot
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceCategory
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceCategoryMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceItem
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.ServicePricingMode
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceUnitCode
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceVariant
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceVariantMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.model.VariantAdjustmentType
import com.nizamkhadijah.laundrymanagement.domain.model.VariantPricingMode
import com.nizamkhadijah.laundrymanagement.domain.model.WeightRoundingMode
import com.nizamkhadijah.laundrymanagement.domain.security.AuditPayloadSerializer
import com.nizamkhadijah.laundrymanagement.domain.security.AuthenticatedOwnerSession
import com.nizamkhadijah.laundrymanagement.domain.security.LeaseExecutionResult
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import com.nizamkhadijah.laundrymanagement.domain.security.SessionInvalidationReason
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Callable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class ServiceCatalogRepositoryImpl(
    private val database: AppDatabase,
    private val sessionStore: ProcessAuthSessionStore,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val utcTimeProvider: () -> Long = { System.currentTimeMillis() },
    private val uuidGenerator: () -> String = { UUID.randomUUID().toString() }
) : ServiceCatalogRepository {

    private val businessDao = database.businessDao()
    private val userDao = database.userDao()
    private val userPermissionDao = database.userPermissionDao()
    private val registeredDeviceDao = database.registeredDeviceDao()
    private val userSessionDao = database.userSessionDao()
    private val auditLogDao = database.auditLogDao()
    private val serviceCategoryDao = database.serviceCategoryDao()
    private val serviceDao = database.serviceDao()
    private val serviceVariantDao = database.serviceVariantDao()
    private val serviceAdditionalFeeDao = database.serviceAdditionalFeeDao()
    private val orderReferenceDao = database.orderReferenceDao()
    private val writeMutex = Mutex()

    override suspend fun getCatalogSnapshot(): ServiceCatalogQueryResult {
        val lease = sessionStore.acquireMutationLease()
            ?: return ServiceCatalogQueryResult.UnauthenticatedSession

        return try {
            val session = lease.session
            if (isInvalidSessionShape(session)) return ServiceCatalogQueryResult.InvalidSession

            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                try {
                    when (
                        val execution = sessionStore.executeWithVerifiedLease(lease) {
                            database.runInTransaction(
                                Callable {
                                    val auth = validateCatalogViewerSync(session)
                                    if (!auth.isValid) {
                                        return@Callable ServiceCatalogQueryResult.InvalidSession
                                    }
                                    val businessId = auth.business!!.id
                                    val categories = serviceCategoryDao.listByBusinessSync(businessId, null)
                                        .map { it.toDomain() }
                                    val services = serviceDao.listByBusinessSync(businessId, null, null)
                                        .map { it.toDomain() }
                                    val variantsMap = linkedMapOf<String, List<ServiceVariant>>()
                                    services.forEach { svc ->
                                        variantsMap[svc.id] = serviceVariantDao
                                            .listByServiceSync(businessId, svc.id, null)
                                            .map { it.toDomain() }
                                    }
                                    val fees = serviceAdditionalFeeDao.listByBusinessSync(
                                        businessId = businessId,
                                        statusFilter = null,
                                        scopeFilter = null,
                                        serviceId = null
                                    ).map { it.toDomain() }

                                    ServiceCatalogQueryResult.Success(
                                        ServiceCatalogSnapshot(
                                            categories = categories,
                                            services = services,
                                            variantsByServiceId = variantsMap,
                                            additionalFees = fees,
                                            canManageCatalog = auth.canManageCatalog
                                        )
                                    )
                                }
                            )
                        }
                    ) {
                        is LeaseExecutionResult.Executed -> execution.value
                        is LeaseExecutionResult.Invalidated -> when (execution.reason) {
                            SessionInvalidationReason.CLEARED -> ServiceCatalogQueryResult.UnauthenticatedSession
                            SessionInvalidationReason.REPLACED -> ServiceCatalogQueryResult.InvalidSession
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    ServiceCatalogQueryResult.DatabaseError("Gagal memuat katalog layanan.", e)
                }
            }
        } finally {
            lease.close()
        }
    }

    override suspend fun createCategory(
        code: String,
        name: String,
        description: String?,
        sortOrder: Int
    ): ServiceCategoryMutationResult {
        val cleanCode = normalizeCode(code)
        val cleanName = name.trim()
        if (cleanCode.isEmpty()) return ServiceCategoryMutationResult.InvalidInput("Kode kategori wajib diisi.")
        if (cleanName.isEmpty()) return ServiceCategoryMutationResult.InvalidInput("Nama kategori wajib diisi.")
        if (sortOrder < 0) return ServiceCategoryMutationResult.InvalidInput("Urutan tampil minimal 0.")
        val cleanDesc = description?.trim()?.takeIf { it.isNotEmpty() }

        return runCatalogWrite(
            onUnauthenticated = { ServiceCategoryMutationResult.UnauthenticatedSession },
            onInvalidSession = { ServiceCategoryMutationResult.InvalidSession },
            onPermissionDenied = { ServiceCategoryMutationResult.PermissionDenied },
            onDatabaseError = { ServiceCategoryMutationResult.DatabaseError("Gagal menambah kategori layanan.", it) }
        ) { businessId, actorId, deviceId, now ->
            if (serviceCategoryDao.getByCodeSync(businessId, cleanCode) != null) {
                return@runCatalogWrite ServiceCategoryMutationResult.DuplicateCode
            }
            val entity = ServiceCategoryEntity(
                id = uuidGenerator(),
                businessId = businessId,
                name = cleanName,
                code = cleanCode,
                description = cleanDesc,
                sortOrder = sortOrder,
                status = CatalogStatus.ACTIVE.name,
                createdAt = now,
                updatedAt = now
            )
            serviceCategoryDao.insertSync(entity)
            insertAuditSync(
                businessId = businessId,
                actorId = actorId,
                deviceId = deviceId,
                now = now,
                action = AuditAction.SERVICE_CATEGORY_CREATED,
                entityType = AuditEntityType.SERVICE_CATEGORY,
                entityId = entity.id,
                beforeFields = null,
                afterFields = mapOf(
                    "code" to entity.code,
                    "name" to entity.name,
                    "description" to entity.description,
                    "sort_order" to entity.sortOrder,
                    "status" to entity.status
                )
            )
            ServiceCategoryMutationResult.Success(entity.toDomain())
        }
    }

    override suspend fun updateCategory(
        categoryId: String,
        code: String,
        name: String,
        description: String?,
        sortOrder: Int
    ): ServiceCategoryMutationResult {
        val trimmedId = categoryId.trim()
        if (trimmedId.isEmpty()) return ServiceCategoryMutationResult.NotFound
        val cleanCode = normalizeCode(code)
        val cleanName = name.trim()
        if (cleanCode.isEmpty()) return ServiceCategoryMutationResult.InvalidInput("Kode kategori wajib diisi.")
        if (cleanName.isEmpty()) return ServiceCategoryMutationResult.InvalidInput("Nama kategori wajib diisi.")
        if (sortOrder < 0) return ServiceCategoryMutationResult.InvalidInput("Urutan tampil minimal 0.")
        val cleanDesc = description?.trim()?.takeIf { it.isNotEmpty() }

        return runCatalogWrite(
            onUnauthenticated = { ServiceCategoryMutationResult.UnauthenticatedSession },
            onInvalidSession = { ServiceCategoryMutationResult.InvalidSession },
            onPermissionDenied = { ServiceCategoryMutationResult.PermissionDenied },
            onDatabaseError = { ServiceCategoryMutationResult.DatabaseError("Gagal memperbarui kategori layanan.", it) }
        ) { businessId, actorId, deviceId, now ->
            val existing = serviceCategoryDao.getByIdSync(businessId, trimmedId)
                ?: return@runCatalogWrite ServiceCategoryMutationResult.NotFound
            val codeConflict = serviceCategoryDao.getByCodeSync(businessId, cleanCode)
            if (codeConflict != null && codeConflict.id != existing.id) {
                return@runCatalogWrite ServiceCategoryMutationResult.DuplicateCode
            }
            val updated = existing.copy(
                code = cleanCode,
                name = cleanName,
                description = cleanDesc,
                sortOrder = sortOrder,
                updatedAt = computeNextUpdatedAt(existing.updatedAt, now)
            )
            serviceCategoryDao.updateSync(updated)
            insertAuditSync(
                businessId = businessId,
                actorId = actorId,
                deviceId = deviceId,
                now = now,
                action = AuditAction.SERVICE_CATEGORY_UPDATED,
                entityType = AuditEntityType.SERVICE_CATEGORY,
                entityId = updated.id,
                beforeFields = mapOf(
                    "code" to existing.code,
                    "name" to existing.name,
                    "description" to existing.description,
                    "sort_order" to existing.sortOrder
                ),
                afterFields = mapOf(
                    "code" to updated.code,
                    "name" to updated.name,
                    "description" to updated.description,
                    "sort_order" to updated.sortOrder
                )
            )
            ServiceCategoryMutationResult.Success(updated.toDomain())
        }
    }

    override suspend fun setCategoryStatus(
        categoryId: String,
        status: CatalogStatus
    ): ServiceCategoryMutationResult {
        val trimmedId = categoryId.trim()
        if (trimmedId.isEmpty()) return ServiceCategoryMutationResult.NotFound

        return runCatalogWrite(
            onUnauthenticated = { ServiceCategoryMutationResult.UnauthenticatedSession },
            onInvalidSession = { ServiceCategoryMutationResult.InvalidSession },
            onPermissionDenied = { ServiceCategoryMutationResult.PermissionDenied },
            onDatabaseError = { ServiceCategoryMutationResult.DatabaseError("Gagal mengubah status kategori.", it) }
        ) { businessId, actorId, deviceId, now ->
            val existing = serviceCategoryDao.getByIdSync(businessId, trimmedId)
                ?: return@runCatalogWrite ServiceCategoryMutationResult.NotFound
            if (existing.status == status.name) {
                return@runCatalogWrite ServiceCategoryMutationResult.Success(existing.toDomain())
            }
            val updated = existing.copy(
                status = status.name,
                updatedAt = computeNextUpdatedAt(existing.updatedAt, now)
            )
            serviceCategoryDao.updateSync(updated)
            insertAuditSync(
                businessId = businessId,
                actorId = actorId,
                deviceId = deviceId,
                now = now,
                action = AuditAction.SERVICE_CATEGORY_STATUS_CHANGED,
                entityType = AuditEntityType.SERVICE_CATEGORY,
                entityId = updated.id,
                beforeFields = mapOf("status" to existing.status),
                afterFields = mapOf("status" to updated.status)
            )
            ServiceCategoryMutationResult.Success(updated.toDomain())
        }
    }

    override suspend fun deleteUnusedCategory(categoryId: String): CatalogDeleteResult {
        val trimmedId = categoryId.trim()
        if (trimmedId.isEmpty()) return CatalogDeleteResult.NotFound

        return runCatalogWrite(
            onUnauthenticated = { CatalogDeleteResult.UnauthenticatedSession },
            onInvalidSession = { CatalogDeleteResult.InvalidSession },
            onPermissionDenied = { CatalogDeleteResult.PermissionDenied },
            onDatabaseError = { CatalogDeleteResult.DatabaseError("Gagal menghapus kategori layanan.", it) }
        ) { businessId, actorId, deviceId, now ->
            val existing = serviceCategoryDao.getByIdSync(businessId, trimmedId)
                ?: return@runCatalogWrite CatalogDeleteResult.NotFound
            if (serviceCategoryDao.countServicesUsingCategorySync(businessId, trimmedId) > 0) {
                return@runCatalogWrite CatalogDeleteResult.InUseBlocked(
                    "Kategori sudah memiliki layanan terkait; nonaktifkan kategori alih-alih menghapus."
                )
            }
            serviceCategoryDao.deleteUnusedByIdSync(businessId, trimmedId)
            insertAuditSync(
                businessId = businessId,
                actorId = actorId,
                deviceId = deviceId,
                now = now,
                action = AuditAction.SERVICE_CATEGORY_DELETED,
                entityType = AuditEntityType.SERVICE_CATEGORY,
                entityId = existing.id,
                beforeFields = mapOf(
                    "code" to existing.code,
                    "name" to existing.name,
                    "status" to existing.status
                ),
                afterFields = null
            )
            CatalogDeleteResult.Deleted
        }
    }

    override suspend fun createService(
        categoryId: String,
        serviceCode: String,
        name: String,
        unitCode: ServiceUnitCode,
        pricingMode: ServicePricingMode,
        basePrice: Long,
        estimatedDurationMinutes: Int?,
        description: String?
    ): ServiceMutationResult {
        val trimmedCategoryId = categoryId.trim()
        val cleanCode = normalizeCode(serviceCode)
        val cleanName = name.trim()
        if (trimmedCategoryId.isEmpty()) return ServiceMutationResult.CategoryNotFound
        if (cleanCode.isEmpty()) return ServiceMutationResult.InvalidInput("Kode layanan wajib diisi.")
        if (cleanName.isEmpty()) return ServiceMutationResult.InvalidInput("Nama layanan wajib diisi.")
        if (basePrice < 0L) return ServiceMutationResult.InvalidInput("Harga dasar tidak boleh negatif.")
        if (estimatedDurationMinutes != null && estimatedDurationMinutes <= 0) {
            return ServiceMutationResult.InvalidInput("Estimasi durasi harus lebih dari 0 menit.")
        }
        val cleanDesc = description?.trim()?.takeIf { it.isNotEmpty() }

        return runCatalogWrite(
            onUnauthenticated = { ServiceMutationResult.UnauthenticatedSession },
            onInvalidSession = { ServiceMutationResult.InvalidSession },
            onPermissionDenied = { ServiceMutationResult.PermissionDenied },
            onDatabaseError = { ServiceMutationResult.DatabaseError("Gagal menambah layanan baru.", it) }
        ) { businessId, actorId, deviceId, now ->
            serviceCategoryDao.getByIdSync(businessId, trimmedCategoryId)
                ?: return@runCatalogWrite ServiceMutationResult.CategoryNotFound
            if (serviceDao.getByCodeSync(businessId, cleanCode) != null) {
                return@runCatalogWrite ServiceMutationResult.DuplicateCode
            }
            val entity = ServiceEntity(
                id = uuidGenerator(),
                businessId = businessId,
                categoryId = trimmedCategoryId,
                serviceCode = cleanCode,
                name = cleanName,
                unitCode = unitCode.name,
                pricingMode = pricingMode.name,
                basePrice = basePrice,
                estimatedDurationMinutes = estimatedDurationMinutes,
                description = cleanDesc,
                status = CatalogStatus.ACTIVE.name,
                createdAt = now,
                updatedAt = now
            )
            serviceDao.insertSync(entity)
            insertAuditSync(
                businessId = businessId,
                actorId = actorId,
                deviceId = deviceId,
                now = now,
                action = AuditAction.SERVICE_CREATED,
                entityType = AuditEntityType.SERVICE,
                entityId = entity.id,
                beforeFields = null,
                afterFields = mapOf(
                    "category_id" to entity.categoryId,
                    "service_code" to entity.serviceCode,
                    "name" to entity.name,
                    "unit_code" to entity.unitCode,
                    "pricing_mode" to entity.pricingMode,
                    "base_price" to entity.basePrice,
                    "estimated_duration_minutes" to entity.estimatedDurationMinutes,
                    "description" to entity.description,
                    "status" to entity.status
                )
            )
            ServiceMutationResult.Success(entity.toDomain())
        }
    }

    override suspend fun updateService(
        serviceId: String,
        categoryId: String,
        serviceCode: String,
        name: String,
        unitCode: ServiceUnitCode,
        pricingMode: ServicePricingMode,
        basePrice: Long,
        estimatedDurationMinutes: Int?,
        description: String?
    ): ServiceMutationResult {
        val trimmedId = serviceId.trim()
        val trimmedCategoryId = categoryId.trim()
        if (trimmedId.isEmpty()) return ServiceMutationResult.NotFound
        if (trimmedCategoryId.isEmpty()) return ServiceMutationResult.CategoryNotFound
        val cleanCode = normalizeCode(serviceCode)
        val cleanName = name.trim()
        if (cleanCode.isEmpty()) return ServiceMutationResult.InvalidInput("Kode layanan wajib diisi.")
        if (cleanName.isEmpty()) return ServiceMutationResult.InvalidInput("Nama layanan wajib diisi.")
        if (basePrice < 0L) return ServiceMutationResult.InvalidInput("Harga dasar tidak boleh negatif.")
        if (estimatedDurationMinutes != null && estimatedDurationMinutes <= 0) {
            return ServiceMutationResult.InvalidInput("Estimasi durasi harus lebih dari 0 menit.")
        }
        val cleanDesc = description?.trim()?.takeIf { it.isNotEmpty() }

        return runCatalogWrite(
            onUnauthenticated = { ServiceMutationResult.UnauthenticatedSession },
            onInvalidSession = { ServiceMutationResult.InvalidSession },
            onPermissionDenied = { ServiceMutationResult.PermissionDenied },
            onDatabaseError = { ServiceMutationResult.DatabaseError("Gagal memperbarui layanan.", it) }
        ) { businessId, actorId, deviceId, now ->
            val existing = serviceDao.getByIdSync(businessId, trimmedId)
                ?: return@runCatalogWrite ServiceMutationResult.NotFound
            serviceCategoryDao.getByIdSync(businessId, trimmedCategoryId)
                ?: return@runCatalogWrite ServiceMutationResult.CategoryNotFound
            val codeConflict = serviceDao.getByCodeSync(businessId, cleanCode)
            if (codeConflict != null && codeConflict.id != existing.id) {
                return@runCatalogWrite ServiceMutationResult.DuplicateCode
            }
            val updated = existing.copy(
                categoryId = trimmedCategoryId,
                serviceCode = cleanCode,
                name = cleanName,
                unitCode = unitCode.name,
                pricingMode = pricingMode.name,
                basePrice = basePrice,
                estimatedDurationMinutes = estimatedDurationMinutes,
                description = cleanDesc,
                updatedAt = computeNextUpdatedAt(existing.updatedAt, now)
            )
            serviceDao.updateSync(updated)
            insertAuditSync(
                businessId = businessId,
                actorId = actorId,
                deviceId = deviceId,
                now = now,
                action = AuditAction.SERVICE_UPDATED,
                entityType = AuditEntityType.SERVICE,
                entityId = updated.id,
                beforeFields = mapOf(
                    "category_id" to existing.categoryId,
                    "service_code" to existing.serviceCode,
                    "name" to existing.name,
                    "unit_code" to existing.unitCode,
                    "pricing_mode" to existing.pricingMode,
                    "base_price" to existing.basePrice,
                    "estimated_duration_minutes" to existing.estimatedDurationMinutes,
                    "description" to existing.description
                ),
                afterFields = mapOf(
                    "category_id" to updated.categoryId,
                    "service_code" to updated.serviceCode,
                    "name" to updated.name,
                    "unit_code" to updated.unitCode,
                    "pricing_mode" to updated.pricingMode,
                    "base_price" to updated.basePrice,
                    "estimated_duration_minutes" to updated.estimatedDurationMinutes,
                    "description" to updated.description
                )
            )
            ServiceMutationResult.Success(updated.toDomain())
        }
    }

    override suspend fun setServiceStatus(
        serviceId: String,
        status: CatalogStatus
    ): ServiceMutationResult {
        val trimmedId = serviceId.trim()
        if (trimmedId.isEmpty()) return ServiceMutationResult.NotFound

        return runCatalogWrite(
            onUnauthenticated = { ServiceMutationResult.UnauthenticatedSession },
            onInvalidSession = { ServiceMutationResult.InvalidSession },
            onPermissionDenied = { ServiceMutationResult.PermissionDenied },
            onDatabaseError = { ServiceMutationResult.DatabaseError("Gagal mengubah status layanan.", it) }
        ) { businessId, actorId, deviceId, now ->
            val existing = serviceDao.getByIdSync(businessId, trimmedId)
                ?: return@runCatalogWrite ServiceMutationResult.NotFound
            if (existing.status == status.name) {
                return@runCatalogWrite ServiceMutationResult.Success(existing.toDomain())
            }
            val updated = existing.copy(
                status = status.name,
                updatedAt = computeNextUpdatedAt(existing.updatedAt, now)
            )
            serviceDao.updateSync(updated)
            insertAuditSync(
                businessId = businessId,
                actorId = actorId,
                deviceId = deviceId,
                now = now,
                action = AuditAction.SERVICE_STATUS_CHANGED,
                entityType = AuditEntityType.SERVICE,
                entityId = updated.id,
                beforeFields = mapOf("status" to existing.status),
                afterFields = mapOf("status" to updated.status)
            )
            ServiceMutationResult.Success(updated.toDomain())
        }
    }

    override suspend fun deleteUnusedService(serviceId: String): CatalogDeleteResult {
        val trimmedId = serviceId.trim()
        if (trimmedId.isEmpty()) return CatalogDeleteResult.NotFound

        return runCatalogWrite(
            onUnauthenticated = { CatalogDeleteResult.UnauthenticatedSession },
            onInvalidSession = { CatalogDeleteResult.InvalidSession },
            onPermissionDenied = { CatalogDeleteResult.PermissionDenied },
            onDatabaseError = { CatalogDeleteResult.DatabaseError("Gagal menghapus layanan.", it) }
        ) { businessId, actorId, deviceId, now ->
            val existing = serviceDao.getByIdSync(businessId, trimmedId)
                ?: return@runCatalogWrite CatalogDeleteResult.NotFound
            if (orderReferenceDao.countOrderItemsForServiceSync(businessId, trimmedId) > 0) {
                return@runCatalogWrite CatalogDeleteResult.InUseBlocked(
                    "Layanan sudah tercatat dalam pesanan; nonaktifkan layanan alih-alih menghapus."
                )
            }
            if (serviceVariantDao.listByServiceSync(businessId, trimmedId, null).isNotEmpty()) {
                return@runCatalogWrite CatalogDeleteResult.InUseBlocked(
                    "Layanan masih memiliki varian; hapus/nonaktifkan variannya terlebih dahulu."
                )
            }
            val linkedFees = serviceAdditionalFeeDao.listByBusinessSync(businessId, null, null, trimmedId)
                .any { it.serviceId == trimmedId }
            if (linkedFees) {
                return@runCatalogWrite CatalogDeleteResult.InUseBlocked(
                    "Layanan masih terikat biaya tambahan khusus layanan; hapus biaya tersebut dahulu."
                )
            }

            serviceDao.deleteUnusedByIdSync(businessId, trimmedId)
            insertAuditSync(
                businessId = businessId,
                actorId = actorId,
                deviceId = deviceId,
                now = now,
                action = AuditAction.SERVICE_DELETED,
                entityType = AuditEntityType.SERVICE,
                entityId = existing.id,
                beforeFields = mapOf(
                    "service_code" to existing.serviceCode,
                    "name" to existing.name,
                    "status" to existing.status
                ),
                afterFields = null
            )
            CatalogDeleteResult.Deleted
        }
    }

    override suspend fun createVariant(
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
    ): ServiceVariantMutationResult {
        val trimmedServiceId = serviceId.trim()
        if (trimmedServiceId.isEmpty()) return ServiceVariantMutationResult.ServiceNotFound
        val validated = validateVariantInput(
            variantCode = variantCode,
            name = name,
            pricingMode = pricingMode,
            fixedPrice = fixedPrice,
            adjustmentType = adjustmentType,
            adjustmentValue = adjustmentValue,
            minimumWeightGrams = minimumWeightGrams,
            minimumFee = minimumFee,
            weightRoundingMode = weightRoundingMode,
            weightRoundingIncrementGrams = weightRoundingIncrementGrams,
            estimatedDurationMinutes = estimatedDurationMinutes,
            cutoffTime = cutoffTime
        )
        if (validated.error != null) return ServiceVariantMutationResult.InvalidInput(validated.error)

        return runCatalogWrite(
            onUnauthenticated = { ServiceVariantMutationResult.UnauthenticatedSession },
            onInvalidSession = { ServiceVariantMutationResult.InvalidSession },
            onPermissionDenied = { ServiceVariantMutationResult.PermissionDenied },
            onDatabaseError = { ServiceVariantMutationResult.DatabaseError("Gagal menambah varian layanan.", it) }
        ) { businessId, actorId, deviceId, now ->
            serviceDao.getByIdSync(businessId, trimmedServiceId)
                ?: return@runCatalogWrite ServiceVariantMutationResult.ServiceNotFound
            if (serviceVariantDao.getByServiceAndCodeSync(businessId, trimmedServiceId, validated.code) != null) {
                return@runCatalogWrite ServiceVariantMutationResult.DuplicateCode
            }
            val entity = ServiceVariantEntity(
                id = uuidGenerator(),
                businessId = businessId,
                serviceId = trimmedServiceId,
                variantCode = validated.code,
                name = validated.name,
                pricingMode = pricingMode.name,
                fixedPrice = validated.fixedPrice,
                adjustmentType = validated.adjustmentType?.name,
                adjustmentValue = validated.adjustmentValue,
                minimumWeightGrams = minimumWeightGrams,
                minimumFee = minimumFee,
                weightRoundingMode = weightRoundingMode.name,
                weightRoundingIncrementGrams = validated.incrementGrams,
                estimatedDurationMinutes = estimatedDurationMinutes,
                cutoffTime = validated.cutoffTime,
                status = CatalogStatus.ACTIVE.name,
                createdAt = now,
                updatedAt = now
            )
            serviceVariantDao.insertSync(entity)
            insertAuditSync(
                businessId = businessId,
                actorId = actorId,
                deviceId = deviceId,
                now = now,
                action = AuditAction.SERVICE_VARIANT_CREATED,
                entityType = AuditEntityType.SERVICE_VARIANT,
                entityId = entity.id,
                beforeFields = null,
                afterFields = mapOf(
                    "service_id" to entity.serviceId,
                    "variant_code" to entity.variantCode,
                    "name" to entity.name,
                    "pricing_mode" to entity.pricingMode,
                    "fixed_price" to entity.fixedPrice,
                    "adjustment_type" to entity.adjustmentType,
                    "adjustment_value" to entity.adjustmentValue,
                    "minimum_weight_grams" to entity.minimumWeightGrams,
                    "minimum_fee" to entity.minimumFee,
                    "weight_rounding_mode" to entity.weightRoundingMode,
                    "weight_rounding_increment_grams" to entity.weightRoundingIncrementGrams,
                    "estimated_duration_minutes" to entity.estimatedDurationMinutes,
                    "cutoff_time" to entity.cutoffTime,
                    "status" to entity.status
                )
            )
            ServiceVariantMutationResult.Success(entity.toDomain())
        }
    }

    override suspend fun updateVariant(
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
    ): ServiceVariantMutationResult {
        val trimmedId = variantId.trim()
        if (trimmedId.isEmpty()) return ServiceVariantMutationResult.NotFound
        val validated = validateVariantInput(
            variantCode = variantCode,
            name = name,
            pricingMode = pricingMode,
            fixedPrice = fixedPrice,
            adjustmentType = adjustmentType,
            adjustmentValue = adjustmentValue,
            minimumWeightGrams = minimumWeightGrams,
            minimumFee = minimumFee,
            weightRoundingMode = weightRoundingMode,
            weightRoundingIncrementGrams = weightRoundingIncrementGrams,
            estimatedDurationMinutes = estimatedDurationMinutes,
            cutoffTime = cutoffTime
        )
        if (validated.error != null) return ServiceVariantMutationResult.InvalidInput(validated.error)

        return runCatalogWrite(
            onUnauthenticated = { ServiceVariantMutationResult.UnauthenticatedSession },
            onInvalidSession = { ServiceVariantMutationResult.InvalidSession },
            onPermissionDenied = { ServiceVariantMutationResult.PermissionDenied },
            onDatabaseError = { ServiceVariantMutationResult.DatabaseError("Gagal memperbarui varian layanan.", it) }
        ) { businessId, actorId, deviceId, now ->
            val existing = serviceVariantDao.getByIdSync(businessId, trimmedId)
                ?: return@runCatalogWrite ServiceVariantMutationResult.NotFound
            val conflict = serviceVariantDao.getByServiceAndCodeSync(businessId, existing.serviceId, validated.code)
            if (conflict != null && conflict.id != existing.id) {
                return@runCatalogWrite ServiceVariantMutationResult.DuplicateCode
            }
            val updated = existing.copy(
                variantCode = validated.code,
                name = validated.name,
                pricingMode = pricingMode.name,
                fixedPrice = validated.fixedPrice,
                adjustmentType = validated.adjustmentType?.name,
                adjustmentValue = validated.adjustmentValue,
                minimumWeightGrams = minimumWeightGrams,
                minimumFee = minimumFee,
                weightRoundingMode = weightRoundingMode.name,
                weightRoundingIncrementGrams = validated.incrementGrams,
                estimatedDurationMinutes = estimatedDurationMinutes,
                cutoffTime = validated.cutoffTime,
                updatedAt = computeNextUpdatedAt(existing.updatedAt, now)
            )
            serviceVariantDao.updateSync(updated)
            insertAuditSync(
                businessId = businessId,
                actorId = actorId,
                deviceId = deviceId,
                now = now,
                action = AuditAction.SERVICE_VARIANT_UPDATED,
                entityType = AuditEntityType.SERVICE_VARIANT,
                entityId = updated.id,
                beforeFields = mapOf(
                    "variant_code" to existing.variantCode,
                    "name" to existing.name,
                    "pricing_mode" to existing.pricingMode,
                    "fixed_price" to existing.fixedPrice,
                    "adjustment_type" to existing.adjustmentType,
                    "adjustment_value" to existing.adjustmentValue,
                    "minimum_weight_grams" to existing.minimumWeightGrams,
                    "minimum_fee" to existing.minimumFee,
                    "weight_rounding_mode" to existing.weightRoundingMode,
                    "weight_rounding_increment_grams" to existing.weightRoundingIncrementGrams,
                    "estimated_duration_minutes" to existing.estimatedDurationMinutes,
                    "cutoff_time" to existing.cutoffTime
                ),
                afterFields = mapOf(
                    "variant_code" to updated.variantCode,
                    "name" to updated.name,
                    "pricing_mode" to updated.pricingMode,
                    "fixed_price" to updated.fixedPrice,
                    "adjustment_type" to updated.adjustmentType,
                    "adjustment_value" to updated.adjustmentValue,
                    "minimum_weight_grams" to updated.minimumWeightGrams,
                    "minimum_fee" to updated.minimumFee,
                    "weight_rounding_mode" to updated.weightRoundingMode,
                    "weight_rounding_increment_grams" to updated.weightRoundingIncrementGrams,
                    "estimated_duration_minutes" to updated.estimatedDurationMinutes,
                    "cutoff_time" to updated.cutoffTime
                )
            )
            ServiceVariantMutationResult.Success(updated.toDomain())
        }
    }

    override suspend fun setVariantStatus(
        variantId: String,
        status: CatalogStatus
    ): ServiceVariantMutationResult {
        val trimmedId = variantId.trim()
        if (trimmedId.isEmpty()) return ServiceVariantMutationResult.NotFound

        return runCatalogWrite(
            onUnauthenticated = { ServiceVariantMutationResult.UnauthenticatedSession },
            onInvalidSession = { ServiceVariantMutationResult.InvalidSession },
            onPermissionDenied = { ServiceVariantMutationResult.PermissionDenied },
            onDatabaseError = { ServiceVariantMutationResult.DatabaseError("Gagal mengubah status varian.", it) }
        ) { businessId, actorId, deviceId, now ->
            val existing = serviceVariantDao.getByIdSync(businessId, trimmedId)
                ?: return@runCatalogWrite ServiceVariantMutationResult.NotFound
            if (existing.status == status.name) {
                return@runCatalogWrite ServiceVariantMutationResult.Success(existing.toDomain())
            }
            val updated = existing.copy(
                status = status.name,
                updatedAt = computeNextUpdatedAt(existing.updatedAt, now)
            )
            serviceVariantDao.updateSync(updated)
            insertAuditSync(
                businessId = businessId,
                actorId = actorId,
                deviceId = deviceId,
                now = now,
                action = AuditAction.SERVICE_VARIANT_STATUS_CHANGED,
                entityType = AuditEntityType.SERVICE_VARIANT,
                entityId = updated.id,
                beforeFields = mapOf("status" to existing.status),
                afterFields = mapOf("status" to updated.status)
            )
            ServiceVariantMutationResult.Success(updated.toDomain())
        }
    }

    override suspend fun deleteUnusedVariant(variantId: String): CatalogDeleteResult {
        val trimmedId = variantId.trim()
        if (trimmedId.isEmpty()) return CatalogDeleteResult.NotFound

        return runCatalogWrite(
            onUnauthenticated = { CatalogDeleteResult.UnauthenticatedSession },
            onInvalidSession = { CatalogDeleteResult.InvalidSession },
            onPermissionDenied = { CatalogDeleteResult.PermissionDenied },
            onDatabaseError = { CatalogDeleteResult.DatabaseError("Gagal menghapus varian layanan.", it) }
        ) { businessId, actorId, deviceId, now ->
            val existing = serviceVariantDao.getByIdSync(businessId, trimmedId)
                ?: return@runCatalogWrite CatalogDeleteResult.NotFound
            if (orderReferenceDao.countOrderItemsForVariantSync(businessId, existing.serviceId, trimmedId) > 0) {
                return@runCatalogWrite CatalogDeleteResult.InUseBlocked(
                    "Varian sudah digunakan di pesanan; nonaktifkan varian alih-alih menghapus."
                )
            }
            serviceVariantDao.deleteUnusedByIdSync(businessId, trimmedId)
            insertAuditSync(
                businessId = businessId,
                actorId = actorId,
                deviceId = deviceId,
                now = now,
                action = AuditAction.SERVICE_VARIANT_DELETED,
                entityType = AuditEntityType.SERVICE_VARIANT,
                entityId = existing.id,
                beforeFields = mapOf(
                    "service_id" to existing.serviceId,
                    "variant_code" to existing.variantCode,
                    "name" to existing.name,
                    "status" to existing.status
                ),
                afterFields = null
            )
            CatalogDeleteResult.Deleted
        }
    }

    override suspend fun createAdditionalFee(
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
    ): ServiceAdditionalFeeMutationResult {
        val validated = validateFeeInput(
            serviceId = serviceId,
            feeCode = feeCode,
            name = name,
            applicabilityScope = applicabilityScope,
            calculationType = calculationType,
            amount = amount,
            percentageBasisPoints = percentageBasisPoints,
            description = description
        )
        if (validated.error != null) return ServiceAdditionalFeeMutationResult.InvalidInput(validated.error)

        return runCatalogWrite(
            onUnauthenticated = { ServiceAdditionalFeeMutationResult.UnauthenticatedSession },
            onInvalidSession = { ServiceAdditionalFeeMutationResult.InvalidSession },
            onPermissionDenied = { ServiceAdditionalFeeMutationResult.PermissionDenied },
            onDatabaseError = { ServiceAdditionalFeeMutationResult.DatabaseError("Gagal menambah biaya tambahan.", it) }
        ) { businessId, actorId, deviceId, now ->
            if (validated.cleanServiceId != null) {
                serviceDao.getByIdSync(businessId, validated.cleanServiceId)
                    ?: return@runCatalogWrite ServiceAdditionalFeeMutationResult.ServiceNotFound
            }
            if (serviceAdditionalFeeDao.getByCodeAndServiceSync(businessId, validated.code, validated.cleanServiceId) != null) {
                return@runCatalogWrite ServiceAdditionalFeeMutationResult.InvalidInput(
                    "Kode biaya tambahan sudah digunakan pada cakupan ini."
                )
            }
            val entity = ServiceAdditionalFeeEntity(
                id = uuidGenerator(),
                businessId = businessId,
                serviceId = validated.cleanServiceId,
                feeCode = validated.code,
                name = validated.name,
                applicabilityScope = applicabilityScope.name,
                calculationType = calculationType.name,
                amount = validated.amount,
                percentageBasisPoints = validated.bps,
                isOptional = if (isOptional) 1 else 0,
                applicationMode = applicationMode.name,
                description = validated.description,
                status = CatalogStatus.ACTIVE.name
            )
            serviceAdditionalFeeDao.insertSync(entity)
            insertAuditSync(
                businessId = businessId,
                actorId = actorId,
                deviceId = deviceId,
                now = now,
                action = AuditAction.SERVICE_ADDITIONAL_FEE_CREATED,
                entityType = AuditEntityType.SERVICE_ADDITIONAL_FEE,
                entityId = entity.id,
                beforeFields = null,
                afterFields = mapOf(
                    "service_id" to entity.serviceId,
                    "fee_code" to entity.feeCode,
                    "name" to entity.name,
                    "applicability_scope" to entity.applicabilityScope,
                    "calculation_type" to entity.calculationType,
                    "amount" to entity.amount,
                    "percentage_basis_points" to entity.percentageBasisPoints,
                    "is_optional" to entity.isOptional,
                    "application_mode" to entity.applicationMode,
                    "description" to entity.description,
                    "status" to entity.status
                )
            )
            ServiceAdditionalFeeMutationResult.Success(entity.toDomain())
        }
    }

    override suspend fun updateAdditionalFee(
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
    ): ServiceAdditionalFeeMutationResult {
        val trimmedId = feeId.trim()
        if (trimmedId.isEmpty()) return ServiceAdditionalFeeMutationResult.NotFound
        val validated = validateFeeInput(
            serviceId = serviceId,
            feeCode = feeCode,
            name = name,
            applicabilityScope = applicabilityScope,
            calculationType = calculationType,
            amount = amount,
            percentageBasisPoints = percentageBasisPoints,
            description = description
        )
        if (validated.error != null) return ServiceAdditionalFeeMutationResult.InvalidInput(validated.error)

        return runCatalogWrite(
            onUnauthenticated = { ServiceAdditionalFeeMutationResult.UnauthenticatedSession },
            onInvalidSession = { ServiceAdditionalFeeMutationResult.InvalidSession },
            onPermissionDenied = { ServiceAdditionalFeeMutationResult.PermissionDenied },
            onDatabaseError = { ServiceAdditionalFeeMutationResult.DatabaseError("Gagal memperbarui biaya tambahan.", it) }
        ) { businessId, actorId, deviceId, now ->
            val existing = serviceAdditionalFeeDao.getByIdSync(businessId, trimmedId)
                ?: return@runCatalogWrite ServiceAdditionalFeeMutationResult.NotFound
            if (validated.cleanServiceId != null) {
                serviceDao.getByIdSync(businessId, validated.cleanServiceId)
                    ?: return@runCatalogWrite ServiceAdditionalFeeMutationResult.ServiceNotFound
            }
            val conflict = serviceAdditionalFeeDao.getByCodeAndServiceSync(businessId, validated.code, validated.cleanServiceId)
            if (conflict != null && conflict.id != existing.id) {
                return@runCatalogWrite ServiceAdditionalFeeMutationResult.InvalidInput(
                    "Kode biaya tambahan sudah digunakan pada cakupan ini."
                )
            }
            val updated = existing.copy(
                serviceId = validated.cleanServiceId,
                feeCode = validated.code,
                name = validated.name,
                applicabilityScope = applicabilityScope.name,
                calculationType = calculationType.name,
                amount = validated.amount,
                percentageBasisPoints = validated.bps,
                isOptional = if (isOptional) 1 else 0,
                applicationMode = applicationMode.name,
                description = validated.description
            )
            serviceAdditionalFeeDao.updateSync(updated)
            insertAuditSync(
                businessId = businessId,
                actorId = actorId,
                deviceId = deviceId,
                now = now,
                action = AuditAction.SERVICE_ADDITIONAL_FEE_UPDATED,
                entityType = AuditEntityType.SERVICE_ADDITIONAL_FEE,
                entityId = updated.id,
                beforeFields = mapOf(
                    "service_id" to existing.serviceId,
                    "fee_code" to existing.feeCode,
                    "name" to existing.name,
                    "applicability_scope" to existing.applicabilityScope,
                    "calculation_type" to existing.calculationType,
                    "amount" to existing.amount,
                    "percentage_basis_points" to existing.percentageBasisPoints,
                    "is_optional" to existing.isOptional,
                    "application_mode" to existing.applicationMode,
                    "description" to existing.description
                ),
                afterFields = mapOf(
                    "service_id" to updated.serviceId,
                    "fee_code" to updated.feeCode,
                    "name" to updated.name,
                    "applicability_scope" to updated.applicabilityScope,
                    "calculation_type" to updated.calculationType,
                    "amount" to updated.amount,
                    "percentage_basis_points" to updated.percentageBasisPoints,
                    "is_optional" to updated.isOptional,
                    "application_mode" to updated.applicationMode,
                    "description" to updated.description
                )
            )
            ServiceAdditionalFeeMutationResult.Success(updated.toDomain())
        }
    }

    override suspend fun setAdditionalFeeStatus(
        feeId: String,
        status: CatalogStatus
    ): ServiceAdditionalFeeMutationResult {
        val trimmedId = feeId.trim()
        if (trimmedId.isEmpty()) return ServiceAdditionalFeeMutationResult.NotFound

        return runCatalogWrite(
            onUnauthenticated = { ServiceAdditionalFeeMutationResult.UnauthenticatedSession },
            onInvalidSession = { ServiceAdditionalFeeMutationResult.InvalidSession },
            onPermissionDenied = { ServiceAdditionalFeeMutationResult.PermissionDenied },
            onDatabaseError = { ServiceAdditionalFeeMutationResult.DatabaseError("Gagal mengubah status biaya tambahan.", it) }
        ) { businessId, actorId, deviceId, now ->
            val existing = serviceAdditionalFeeDao.getByIdSync(businessId, trimmedId)
                ?: return@runCatalogWrite ServiceAdditionalFeeMutationResult.NotFound
            if (existing.status == status.name) {
                return@runCatalogWrite ServiceAdditionalFeeMutationResult.Success(existing.toDomain())
            }
            val updated = existing.copy(status = status.name)
            serviceAdditionalFeeDao.updateSync(updated)
            insertAuditSync(
                businessId = businessId,
                actorId = actorId,
                deviceId = deviceId,
                now = now,
                action = AuditAction.SERVICE_ADDITIONAL_FEE_STATUS_CHANGED,
                entityType = AuditEntityType.SERVICE_ADDITIONAL_FEE,
                entityId = updated.id,
                beforeFields = mapOf("status" to existing.status),
                afterFields = mapOf("status" to updated.status)
            )
            ServiceAdditionalFeeMutationResult.Success(updated.toDomain())
        }
    }

    override suspend fun deleteUnusedAdditionalFee(feeId: String): CatalogDeleteResult {
        val trimmedId = feeId.trim()
        if (trimmedId.isEmpty()) return CatalogDeleteResult.NotFound

        return runCatalogWrite(
            onUnauthenticated = { CatalogDeleteResult.UnauthenticatedSession },
            onInvalidSession = { CatalogDeleteResult.InvalidSession },
            onPermissionDenied = { CatalogDeleteResult.PermissionDenied },
            onDatabaseError = { CatalogDeleteResult.DatabaseError("Gagal menghapus biaya tambahan.", it) }
        ) { businessId, actorId, deviceId, now ->
            val existing = serviceAdditionalFeeDao.getByIdSync(businessId, trimmedId)
                ?: return@runCatalogWrite CatalogDeleteResult.NotFound
            if (orderReferenceDao.countAdjustmentsForFeeSync(businessId, trimmedId) > 0) {
                return@runCatalogWrite CatalogDeleteResult.InUseBlocked(
                    "Biaya tambahan sudah tercatat di pesanan; nonaktifkan alih-alih menghapus."
                )
            }
            serviceAdditionalFeeDao.deleteUnusedByIdSync(businessId, trimmedId)
            insertAuditSync(
                businessId = businessId,
                actorId = actorId,
                deviceId = deviceId,
                now = now,
                action = AuditAction.SERVICE_ADDITIONAL_FEE_DELETED,
                entityType = AuditEntityType.SERVICE_ADDITIONAL_FEE,
                entityId = existing.id,
                beforeFields = mapOf(
                    "fee_code" to existing.feeCode,
                    "name" to existing.name,
                    "applicability_scope" to existing.applicabilityScope,
                    "status" to existing.status
                ),
                afterFields = null
            )
            CatalogDeleteResult.Deleted
        }
    }

    private suspend fun <T> runCatalogWrite(
        onUnauthenticated: () -> T,
        onInvalidSession: () -> T,
        onPermissionDenied: () -> T,
        onDatabaseError: (Throwable) -> T,
        block: (businessId: String, actorId: String, deviceId: String?, nowUtcMillis: Long) -> T
    ): T {
        val lease = sessionStore.acquireMutationLease() ?: return onUnauthenticated()
        return try {
            val session = lease.session
            if (isInvalidSessionShape(session)) return onInvalidSession()

            writeMutex.withLock {
                withContext(ioDispatcher) {
                    coroutineContext.ensureActive()
                    lease.invalidationReasonOrNull()?.let { reason ->
                        return@withContext when (reason) {
                            SessionInvalidationReason.CLEARED -> onUnauthenticated()
                            SessionInvalidationReason.REPLACED -> onInvalidSession()
                        }
                    }

                    try {
                        val nowUtcMillis = utcTimeProvider()
                        coroutineContext.ensureActive()
                        when (
                            val execution = sessionStore.executeWithVerifiedLease(lease) {
                                database.runInTransaction(
                                    Callable {
                                        val auth = validateCatalogViewerSync(session)
                                        if (!auth.isValid) return@Callable onInvalidSession()
                                        if (!auth.canManageCatalog) return@Callable onPermissionDenied()
                                        val businessId = auth.business!!.id
                                        val actorId = auth.actor!!.id
                                        val deviceId = resolveValidatedDeviceIdSync(businessId, session)
                                        block(businessId, actorId, deviceId, nowUtcMillis)
                                    }
                                )
                            }
                        ) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> when (execution.reason) {
                                SessionInvalidationReason.CLEARED -> onUnauthenticated()
                                SessionInvalidationReason.REPLACED -> onInvalidSession()
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        onDatabaseError(e)
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    private fun insertAuditSync(
        businessId: String,
        actorId: String,
        deviceId: String?,
        now: Long,
        action: String,
        entityType: String,
        entityId: String,
        beforeFields: Map<String, Any?>?,
        afterFields: Map<String, Any?>?
    ) {
        auditLogDao.insertSync(
            AuditLogEntity(
                id = uuidGenerator(),
                businessId = businessId,
                actorUserId = actorId,
                actorType = AuditActorType.USER.name,
                action = action,
                entityType = entityType,
                entityId = entityId,
                beforeData = beforeFields?.let { AuditPayloadSerializer.serializeForAction(action, it) },
                afterData = afterFields?.let { AuditPayloadSerializer.serializeForAction(action, it) },
                reason = null,
                deviceId = deviceId,
                correlationId = null,
                createdAt = now
            )
        )
    }

    private data class ValidatedVariant(
        val code: String = "",
        val name: String = "",
        val fixedPrice: Long? = null,
        val adjustmentType: VariantAdjustmentType? = null,
        val adjustmentValue: Long? = null,
        val incrementGrams: Long? = null,
        val cutoffTime: String? = null,
        val error: String? = null
    )

    private fun validateVariantInput(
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
    ): ValidatedVariant {
        val cleanCode = normalizeCode(variantCode)
        val cleanName = name.trim()
        if (cleanCode.isEmpty()) return ValidatedVariant(error = "Kode varian wajib diisi.")
        if (cleanName.isEmpty()) return ValidatedVariant(error = "Nama varian wajib diisi.")

        val resolvedFixedPrice: Long?
        val resolvedAdjType: VariantAdjustmentType?
        val resolvedAdjValue: Long?
        when (pricingMode) {
            VariantPricingMode.FIXED_PRICE -> {
                if (fixedPrice == null || fixedPrice < 0L) {
                    return ValidatedVariant(error = "Harga tetap varian harus >= 0.")
                }
                resolvedFixedPrice = fixedPrice
                resolvedAdjType = null
                resolvedAdjValue = null
            }
            VariantPricingMode.PRICE_ADJUSTMENT -> {
                if (adjustmentType == null || adjustmentValue == null || adjustmentValue < 0L) {
                    return ValidatedVariant(error = "Tipe dan nilai penyesuaian harga varian wajib >= 0.")
                }
                resolvedFixedPrice = null
                resolvedAdjType = adjustmentType
                resolvedAdjValue = adjustmentValue
            }
        }

        if (minimumWeightGrams != null && minimumWeightGrams < 0L) {
            return ValidatedVariant(error = "Minimum berat (gram) tidak boleh negatif.")
        }
        if (minimumFee != null && minimumFee < 0L) {
            return ValidatedVariant(error = "Minimum biaya varian tidak boleh negatif.")
        }
        val resolvedIncrement: Long? = when (weightRoundingMode) {
            WeightRoundingMode.NONE -> null
            WeightRoundingMode.UP, WeightRoundingMode.DOWN, WeightRoundingMode.NEAREST -> {
                if (weightRoundingIncrementGrams == null || weightRoundingIncrementGrams <= 0L) {
                    return ValidatedVariant(error = "Kelipatan pembulatan berat (gram) harus > 0.")
                }
                weightRoundingIncrementGrams
            }
        }
        if (estimatedDurationMinutes != null && estimatedDurationMinutes <= 0) {
            return ValidatedVariant(error = "Estimasi durasi varian harus > 0 menit.")
        }
        val cleanCutoff = cutoffTime?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanCutoff != null && !CUTOFF_TIME_REGEX.matches(cleanCutoff)) {
            return ValidatedVariant(error = "Format jam batas (cutoff) harus HH:mm yang valid (00:00 - 23:59).")
        }

        return ValidatedVariant(
            code = cleanCode,
            name = cleanName,
            fixedPrice = resolvedFixedPrice,
            adjustmentType = resolvedAdjType,
            adjustmentValue = resolvedAdjValue,
            incrementGrams = resolvedIncrement,
            cutoffTime = cleanCutoff
        )
    }

    private data class ValidatedFee(
        val cleanServiceId: String? = null,
        val code: String = "",
        val name: String = "",
        val amount: Long? = null,
        val bps: Long? = null,
        val description: String? = null,
        val error: String? = null
    )

    private fun validateFeeInput(
        serviceId: String?,
        feeCode: String,
        name: String,
        applicabilityScope: FeeApplicabilityScope,
        calculationType: FeeCalculationType,
        amount: Long?,
        percentageBasisPoints: Long?,
        description: String?
    ): ValidatedFee {
        val cleanCode = normalizeCode(feeCode)
        val cleanName = name.trim()
        if (cleanCode.isEmpty()) return ValidatedFee(error = "Kode biaya tambahan wajib diisi.")
        if (cleanName.isEmpty()) return ValidatedFee(error = "Nama biaya tambahan wajib diisi.")

        val cleanServiceId = serviceId?.trim()?.takeIf { it.isNotEmpty() }
        if (applicabilityScope == FeeApplicabilityScope.ORDER && cleanServiceId != null) {
            return ValidatedFee(error = "Biaya cakupan ORDER tidak boleh terikat pada layanan tertentu.")
        }

        val resolvedAmount: Long?
        val resolvedBps: Long?
        when (calculationType) {
            FeeCalculationType.FIXED, FeeCalculationType.PER_UNIT -> {
                if (amount == null || amount < 0L) {
                    return ValidatedFee(error = "Nominal biaya tambahan harus >= 0.")
                }
                resolvedAmount = amount
                resolvedBps = null
            }
            FeeCalculationType.PERCENTAGE -> {
                if (percentageBasisPoints == null || percentageBasisPoints < 0L) {
                    return ValidatedFee(error = "Persentase (basis point) harus >= 0.")
                }
                resolvedAmount = null
                resolvedBps = percentageBasisPoints
            }
        }

        return ValidatedFee(
            cleanServiceId = cleanServiceId,
            code = cleanCode,
            name = cleanName,
            amount = resolvedAmount,
            bps = resolvedBps,
            description = description?.trim()?.takeIf { it.isNotEmpty() }
        )
    }

    private data class CatalogAuthCheck(
        val isValid: Boolean = false,
        val canManageCatalog: Boolean = false,
        val business: BusinessEntity? = null,
        val actor: UserEntity? = null
    )

    private fun isInvalidSessionShape(session: AuthenticatedOwnerSession): Boolean {
        return session.businessId.trim().isEmpty() || session.ownerId.trim().isEmpty()
    }

    private fun validateCatalogViewerSync(session: AuthenticatedOwnerSession): CatalogAuthCheck {
        val business = businessDao.getBusinessByIdSync(session.businessId.trim())
            ?: return CatalogAuthCheck()
        val businessStatus = runCatching { BusinessStatus.fromStorage(business.businessStatus) }.getOrNull()
        if (businessStatus != BusinessStatus.ACTIVE) return CatalogAuthCheck()

        val actor = userDao.getUserByIdSync(session.ownerId.trim()) ?: return CatalogAuthCheck()
        if (actor.businessId != business.id) return CatalogAuthCheck()
        val actorStatus = runCatching { UserStatus.fromStorage(actor.status) }.getOrNull()
        val actorRole = runCatching { UserRole.fromStorage(actor.role) }.getOrNull()
        if (actorStatus != UserStatus.ACTIVE || actorRole == null) return CatalogAuthCheck()

        val canManage = if (actorRole == UserRole.OWNER) {
            true
        } else {
            userPermissionDao.getPermissionSync(
                businessId = business.id,
                userId = actor.id,
                permissionCode = PermissionCode.SETTINGS_MANAGE.name
            )?.isAllowed == 1
        }
        return CatalogAuthCheck(
            isValid = true,
            canManageCatalog = canManage,
            business = business,
            actor = actor
        )
    }

    private fun resolveValidatedDeviceIdSync(
        businessId: String,
        session: AuthenticatedOwnerSession
    ): String? {
        val boundSessionDeviceId = session.userSessionId?.trim()?.takeIf { it.isNotEmpty() }
            ?.let { sessionId -> userSessionDao.getSessionByIdSync(sessionId)?.deviceId }
        val candidateId = session.deviceId?.trim()?.takeIf { it.isNotEmpty() }
            ?: boundSessionDeviceId
            ?: return null
        val device = registeredDeviceDao.getDeviceByIdSync(candidateId) ?: return null
        return if (device.businessId == businessId) device.id else null
    }

    private fun normalizeCode(raw: String): String =
        raw.trim().replace(Regex("\\s+"), "_").uppercase(Locale.ROOT)

    private fun ServiceCategoryEntity.toDomain(): ServiceCategory = ServiceCategory(
        id = id,
        businessId = businessId,
        name = name,
        code = code,
        description = description,
        sortOrder = sortOrder,
        status = CatalogStatus.fromStorage(status),
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    private fun ServiceEntity.toDomain(): ServiceItem = ServiceItem(
        id = id,
        businessId = businessId,
        categoryId = categoryId,
        serviceCode = serviceCode,
        name = name,
        unitCode = ServiceUnitCode.fromStorage(unitCode),
        pricingMode = ServicePricingMode.fromStorage(pricingMode),
        basePrice = basePrice,
        estimatedDurationMinutes = estimatedDurationMinutes,
        description = description,
        status = CatalogStatus.fromStorage(status),
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    private fun ServiceVariantEntity.toDomain(): ServiceVariant = ServiceVariant(
        id = id,
        businessId = businessId,
        serviceId = serviceId,
        variantCode = variantCode,
        name = name,
        pricingMode = VariantPricingMode.fromStorage(pricingMode),
        fixedPrice = fixedPrice,
        adjustmentType = adjustmentType?.let { VariantAdjustmentType.fromStorage(it) },
        adjustmentValue = adjustmentValue,
        minimumWeightGrams = minimumWeightGrams,
        minimumFee = minimumFee,
        weightRoundingMode = WeightRoundingMode.fromStorage(weightRoundingMode),
        weightRoundingIncrementGrams = weightRoundingIncrementGrams,
        estimatedDurationMinutes = estimatedDurationMinutes,
        cutoffTime = cutoffTime,
        status = CatalogStatus.fromStorage(status),
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    private fun ServiceAdditionalFeeEntity.toDomain(): ServiceAdditionalFee = ServiceAdditionalFee(
        id = id,
        businessId = businessId,
        serviceId = serviceId,
        feeCode = feeCode,
        name = name,
        applicabilityScope = FeeApplicabilityScope.fromStorage(applicabilityScope),
        calculationType = FeeCalculationType.fromStorage(calculationType),
        amount = amount,
        percentageBasisPoints = percentageBasisPoints,
        isOptional = isOptional == 1,
        applicationMode = FeeApplicationMode.fromStorage(applicationMode),
        description = description,
        status = CatalogStatus.fromStorage(status)
    )

    companion object {
        private val CUTOFF_TIME_REGEX = Regex("^([01]\\d|2[0-3]):[0-5]\\d$")
    }
}
