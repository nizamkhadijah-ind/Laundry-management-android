package com.nizamkhadijah.laundrymanagement.data.repository

import android.database.sqlite.SQLiteException
import androidx.room.withTransaction
import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyDomainCDaoWrite
import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyOrderDaoWrite
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationAccess
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.AuditLogEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.OrderAdjustmentEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.OrderEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.OrderItemEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.OrderItemProductionStageEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ServiceAdditionalFeeEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ServiceCategoryEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ServiceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ServiceVariantEntity
import com.nizamkhadijah.laundrymanagement.domain.license.H2LicenseVerificationService
import com.nizamkhadijah.laundrymanagement.domain.license.H2OrderCreateMode
import com.nizamkhadijah.laundrymanagement.domain.license.H2VerificationFailure
import com.nizamkhadijah.laundrymanagement.domain.license.H2VerificationResult
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.AuditActorType
import com.nizamkhadijah.laundrymanagement.domain.model.AuditEntityType
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CatalogStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DocumentNumberAllocationException
import com.nizamkhadijah.laundrymanagement.domain.model.FeeApplicabilityScope
import com.nizamkhadijah.laundrymanagement.domain.model.FeeApplicationMode
import com.nizamkhadijah.laundrymanagement.domain.model.FeeCalculationType
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceAdditionalFee
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceItem
import com.nizamkhadijah.laundrymanagement.domain.model.ServicePricingMode
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceUnitCode
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceVariant
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.model.VariantAdjustmentType
import com.nizamkhadijah.laundrymanagement.domain.model.VariantPricingMode
import com.nizamkhadijah.laundrymanagement.domain.model.WeightRoundingMode
import com.nizamkhadijah.laundrymanagement.domain.numbering.DocumentNumberSequenceAllocator
import com.nizamkhadijah.laundrymanagement.domain.order.CreatedOrder
import com.nizamkhadijah.laundrymanagement.domain.order.CreatedOrderAdjustment
import com.nizamkhadijah.laundrymanagement.domain.order.CreatedOrderItem
import com.nizamkhadijah.laundrymanagement.domain.order.OrderAdjustmentCalculationType
import com.nizamkhadijah.laundrymanagement.domain.order.OrderAdjustmentDirection
import com.nizamkhadijah.laundrymanagement.domain.order.OrderAdjustmentType
import com.nizamkhadijah.laundrymanagement.domain.order.OrderAuthFailureReason
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreationCalculator
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreationRepository
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreationResult
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreateRequest
import com.nizamkhadijah.laundrymanagement.domain.order.OrderEntitlementFailureReason
import com.nizamkhadijah.laundrymanagement.domain.order.OrderStatus
import com.nizamkhadijah.laundrymanagement.domain.order.OrderTransactionFailureReason
import com.nizamkhadijah.laundrymanagement.domain.order.PaymentStatus
import com.nizamkhadijah.laundrymanagement.domain.order.ResolvedOrderItemMaster
import com.nizamkhadijah.laundrymanagement.domain.partner.E13CreditLotFailure
import com.nizamkhadijah.laundrymanagement.domain.partner.E13CreditLotResult
import com.nizamkhadijah.laundrymanagement.domain.partner.E14E15LedgerFailure
import com.nizamkhadijah.laundrymanagement.domain.partner.E14E15LedgerResult
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerCreditLedgerRepository
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerCreditLot
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerCreditLotRepository
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerCreditLotStatus
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerProfileFailure
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerProfileResult
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerRuleFailure
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerRuleResult
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerProgramRuleRepository
import com.nizamkhadijah.laundrymanagement.domain.partner.PerfumePartnerProfile
import com.nizamkhadijah.laundrymanagement.domain.partner.PerfumePartnerProfileRepository
import com.nizamkhadijah.laundrymanagement.domain.partner.RecordPartnerCreditUseAndAllocationRequest
import com.nizamkhadijah.laundrymanagement.domain.production.CanonicalMediumStage
import com.nizamkhadijah.laundrymanagement.domain.production.OrderItemStageStatus
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionWorkflowStatus
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionWorkflowType
import com.nizamkhadijah.laundrymanagement.domain.security.AuditPayloadSerializer
import com.nizamkhadijah.laundrymanagement.domain.security.AuthenticatedOwnerSession
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import com.nizamkhadijah.laundrymanagement.domain.security.SessionInvalidationReason
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Package-sealed write capability token required by `OrderDao` write entrypoints.
 *
 * Cannot be referenced without `@OptIn(RepositoryOnlyOrderDaoWrite::class)`, cannot be
 * implemented outside `data.repository` (`sealed interface`), and its sole runtime instance
 * is `private` inside [OrderCreationRepositoryImpl].
 */
@RepositoryOnlyOrderDaoWrite
sealed interface B10OrderDaoWriteAccess

internal enum class OrderWriteCheckpoint {
    AFTER_G3_ALLOCATION,
    AFTER_ORDER_INSERT,
    AFTER_ITEMS_INSERT,
    AFTER_ADJUSTMENTS_INSERT,
    AFTER_E14_E15_RECORDED,
    AFTER_PRE_COMMIT_CARDINALITY,
    AFTER_E13_CREDIT_CONSUME,
    BEFORE_RECONCILIATION,
    AFTER_RECONCILIATION,
    AFTER_AUDIT_INSERT
}

internal fun interface OrderWriteFailureInjectionHook {
    fun onCheckpoint(checkpoint: OrderWriteCheckpoint)
}

/**
 * Single atomic B10–B12 order creation orchestrator (M3-B6 / M3-B6.1).
 *
 * Executes entirely inside ONE caller-owned `AppDatabase.withTransaction` block:
 * 1. Validates actor, session, tenant isolation, and `ORDER_CREATE` / manual-adjustment permission.
 * 2. Performs tenant-scoped idempotency lookup (`idempotency_key` + canonical SHA-256 `payload_hash`)
 *    BEFORE entitlement expiry and credit availability checks (DEC-136).
 * 3. Validates customer, catalog items/variants/fees, and computes checked 64-bit integer totals.
 * 4. Verifies H2 license entitlement synchronously without opening nested transactions.
 * 5. In `UNLIMITED` mode, atomically executes G3 sequence allocation, B10/B11/B12 inserts, and A6 audit.
 * 6. In `PARTNER_CREDIT` mode, validates E11 active profile, E12 operational CREDIT rule, and E13 FEFO
 *    eligible credit lot BEFORE any mutation; then atomically allocates G3, inserts B10–B12, records
 *    E14/E15 (`recordUseAndAllocationInActiveTx`), verifies pre-commit E14/E15 cardinality and E13
 *    eligibility, consumes 1 credit via `PartnerCreditLotRepository.consumeOneCreditInActiveTx`, verifies
 *    post-debit E13/E15 ledger reconciliation, and records A6 audit inside the same Room transaction.
 * Lock ordering contract in [createOrder]:
 * `sessionStore.acquireMutationLease() -> session/tenant/pure validation -> ioDispatcher ->`
 * `ensureActive -> databaseOperationCoordinator.withDatabaseOperation -> writeMutex.withLock ->`
 * `session lease invalidation check -> single AppDatabase.withTransaction` (`lease.close()` in `finally`).
 */
class OrderCreationRepositoryImpl internal constructor(
    private val database: AppDatabase,
    private val sessionStore: ProcessAuthSessionStore,
    private val documentNumberSequenceAllocator: DocumentNumberSequenceAllocator,
    private val h2LicenseVerificationService: H2LicenseVerificationService,
    private val perfumePartnerProfileRepository: PerfumePartnerProfileRepository,
    private val partnerProgramRuleRepository: PartnerProgramRuleRepository,
    private val partnerCreditLotRepository: PartnerCreditLotRepository,
    private val partnerCreditLedgerRepository: PartnerCreditLedgerRepository,
    private val databaseOperationCoordinator: DatabaseOperationCoordinator,
    private val calculator: OrderCreationCalculator = OrderCreationCalculator(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val utcTimeProvider: () -> Long = { System.currentTimeMillis() },
    private val uuidGenerator: () -> String = { UUID.randomUUID().toString() },
    private val failureInjectionHook: OrderWriteFailureInjectionHook = OrderWriteFailureInjectionHook {}
) : OrderCreationRepository {

    constructor(
        database: AppDatabase,
        sessionStore: ProcessAuthSessionStore,
        documentNumberSequenceAllocator: DocumentNumberSequenceAllocator,
        h2LicenseVerificationService: H2LicenseVerificationService,
        perfumePartnerProfileRepository: PerfumePartnerProfileRepository,
        partnerProgramRuleRepository: PartnerProgramRuleRepository,
        partnerCreditLotRepository: PartnerCreditLotRepository,
        partnerCreditLedgerRepository: PartnerCreditLedgerRepository,
        databaseOperationCoordinator: DatabaseOperationCoordinator,
        calculator: OrderCreationCalculator = OrderCreationCalculator(),
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
        utcTimeProvider: () -> Long = { System.currentTimeMillis() },
        uuidGenerator: () -> String = { UUID.randomUUID().toString() }
    ) : this(
        database = database,
        sessionStore = sessionStore,
        documentNumberSequenceAllocator = documentNumberSequenceAllocator,
        h2LicenseVerificationService = h2LicenseVerificationService,
        perfumePartnerProfileRepository = perfumePartnerProfileRepository,
        partnerProgramRuleRepository = partnerProgramRuleRepository,
        partnerCreditLotRepository = partnerCreditLotRepository,
        partnerCreditLedgerRepository = partnerCreditLedgerRepository,
        databaseOperationCoordinator = databaseOperationCoordinator,
        calculator = calculator,
        ioDispatcher = ioDispatcher,
        utcTimeProvider = utcTimeProvider,
        uuidGenerator = uuidGenerator,
        failureInjectionHook = OrderWriteFailureInjectionHook {}
    )

    @OptIn(RepositoryOnlyOrderDaoWrite::class)
    private object RepoWriteAccess : B10OrderDaoWriteAccess

    private val businessDao = database.businessDao()
    private val userDao = database.userDao()
    private val userPermissionDao = database.userPermissionDao()
    private val userSessionDao = database.userSessionDao()
    private val registeredDeviceDao = database.registeredDeviceDao()
    private val customerDao = database.customerDao()
    private val serviceCategoryDao = database.serviceCategoryDao()
    private val serviceDao = database.serviceDao()
    private val serviceVariantDao = database.serviceVariantDao()
    private val serviceAdditionalFeeDao = database.serviceAdditionalFeeDao()
    private val orderDao = database.orderDao()
    private val auditLogDao = database.auditLogDao()
    private val productionWorkflowDao = database.productionWorkflowDao()
    private val productionStageDao = database.productionStageDao()
    private val orderItemProductionStageDao = database.orderItemProductionStageDao()
    private val writeMutex = Mutex()

    private class OrderTransactionAbortException(
        val failureResult: OrderCreationResult
    ) : RuntimeException("Order transaction aborted with domain failure")

    private data class PartnerCreditContext(
        val partnerProfile: PerfumePartnerProfile,
        val selectedLot: PartnerCreditLot
    )

    @OptIn(RepositoryOnlyOrderDaoWrite::class)
    override suspend fun createOrder(request: OrderCreateRequest): OrderCreationResult {
        val lease = sessionStore.acquireMutationLease()
            ?: return OrderCreationResult.AuthorizationFailure(
                reason = OrderAuthFailureReason.UNAUTHENTICATED_SESSION,
                message = "Sesi pengguna belum aktif. Silakan masuk kembali."
            )

        return try {
            val session = lease.session
            if (session.businessId.isBlank() || session.ownerId.isBlank()) {
                return OrderCreationResult.AuthorizationFailure(
                    reason = OrderAuthFailureReason.INVALID_SESSION,
                    message = "Sesi pengguna tidak valid."
                )
            }

            val requestedBusinessId = request.businessId.trim()
            if (requestedBusinessId.isNotEmpty() && requestedBusinessId != session.businessId.trim()) {
                return OrderCreationResult.AuthorizationFailure(
                    reason = OrderAuthFailureReason.TENANT_MISMATCH,
                    message = "Akses ditolak karena bisnis pada sesi tidak cocok."
                )
            }

            val validated = when (val validation = calculator.validatePureInput(request)) {
                is OrderCreationCalculator.PureInputValidationResult.Valid -> validation.validated
                is OrderCreationCalculator.PureInputValidationResult.Invalid ->
                    return OrderCreationResult.ValidationFailure(validation.field, validation.message)
            }

            val nowUtcMillis = utcTimeProvider()
            if (nowUtcMillis < 0L) {
                return OrderCreationResult.ValidationFailure(
                    field = "created_at",
                    message = "Waktu perangkat tidak valid."
                )
            }

            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                databaseOperationCoordinator.withDatabaseOperationWithAccess { operationAccess ->
                    writeMutex.withLock {
                        coroutineContext.ensureActive()
                        when (lease.invalidationReasonOrNull()) {
                            SessionInvalidationReason.CLEARED ->
                                return@withLock OrderCreationResult.AuthorizationFailure(
                                    reason = OrderAuthFailureReason.UNAUTHENTICATED_SESSION,
                                    message = "Sesi pengguna telah berakhir. Silakan masuk kembali."
                                )
                            SessionInvalidationReason.REPLACED ->
                                return@withLock OrderCreationResult.AuthorizationFailure(
                                    reason = OrderAuthFailureReason.INVALID_SESSION,
                                    message = "Sesi pengguna telah digantikan. Silakan ulangi transaksi."
                                )
                            null -> Unit
                        }

                        try {
                            database.withTransaction {
                                executeOrderCreateInActiveTransaction(
                                    session = session,
                                    leaseInvalidationCheck = { lease.invalidationReasonOrNull() },
                                    validated = validated,
                                    nowUtcMillis = nowUtcMillis,
                                    operationAccess = operationAccess
                                )
                            }
                        } catch (abort: OrderTransactionAbortException) {
                            abort.failureResult
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: SQLiteException) {
                            OrderCreationResult.TransactionFailure(
                                reason = OrderTransactionFailureReason.PERSISTENCE_FAILED,
                                message = "Gagal menyimpan pesanan ke basis data lokal. Seluruh perubahan telah dibatalkan."
                            )
                        } catch (_: Exception) {
                            OrderCreationResult.TransactionFailure(
                                reason = OrderTransactionFailureReason.PERSISTENCE_FAILED,
                                message = "Terjadi kesalahan saat memproses transaksi pesanan. Seluruh perubahan telah dibatalkan."
                            )
                        }
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    @OptIn(RepositoryOnlyOrderDaoWrite::class)
    private fun executeOrderCreateInActiveTransaction(
        session: AuthenticatedOwnerSession,
        leaseInvalidationCheck: () -> SessionInvalidationReason?,
        validated: com.nizamkhadijah.laundrymanagement.domain.order.ValidatedOrderCreationInput,
        nowUtcMillis: Long,
        operationAccess: DatabaseOperationAccess
    ): OrderCreationResult {
        val businessId = validated.businessId
        val business = businessDao.getBusinessByIdSync(businessId)
            ?: return OrderCreationResult.AuthorizationFailure(
                reason = OrderAuthFailureReason.INVALID_SESSION,
                message = "Data bisnis tidak ditemukan atau sesi tidak valid."
            )
        val businessStatus = runCatching { BusinessStatus.fromStorage(business.businessStatus) }.getOrNull()
        if (businessStatus != BusinessStatus.ACTIVE) {
            return OrderCreationResult.AuthorizationFailure(
                reason = OrderAuthFailureReason.INVALID_SESSION,
                message = "Status bisnis tidak aktif untuk membuat pesanan."
            )
        }

        val actor = userDao.getUserByIdSync(session.ownerId.trim())
            ?: return OrderCreationResult.AuthorizationFailure(
                reason = OrderAuthFailureReason.INVALID_SESSION,
                message = "Akun pengguna tidak ditemukan."
            )
        if (actor.businessId != business.id) {
            return OrderCreationResult.AuthorizationFailure(
                reason = OrderAuthFailureReason.TENANT_MISMATCH,
                message = "Akun pengguna tidak terdaftar pada bisnis ini."
            )
        }
        val actorStatus = runCatching { UserStatus.fromStorage(actor.status) }.getOrNull()
        val actorRole = runCatching { UserRole.fromStorage(actor.role) }.getOrNull()
        if (actorStatus != UserStatus.ACTIVE || actorRole == null) {
            return OrderCreationResult.AuthorizationFailure(
                reason = OrderAuthFailureReason.INVALID_SESSION,
                message = "Akun pengguna sudah tidak aktif."
            )
        }

        val boundSessionId = session.userSessionId?.trim()?.takeIf { it.isNotEmpty() }
        if (boundSessionId != null) {
            val storedSession = userSessionDao.getSessionByIdSync(boundSessionId)
                ?: return OrderCreationResult.AuthorizationFailure(
                    reason = OrderAuthFailureReason.INVALID_SESSION,
                    message = "Sesi login tidak ditemukan."
                )
            val storedSessionStatus = runCatching { UserSessionStatus.fromStorage(storedSession.status) }.getOrNull()
            if (storedSession.businessId != business.id ||
                storedSession.userId != actor.id ||
                storedSessionStatus != UserSessionStatus.ACTIVE
            ) {
                return OrderCreationResult.AuthorizationFailure(
                    reason = OrderAuthFailureReason.INVALID_SESSION,
                    message = "Sesi login sudah terkunci atau tidak aktif."
                )
            }
        }

        val hasOrderCreatePermission = if (actorRole == UserRole.OWNER) {
            true
        } else {
            userPermissionDao.getPermissionSync(
                businessId = business.id,
                userId = actor.id,
                permissionCode = PermissionCode.ORDER_CREATE.name
            )?.isAllowed == 1
        }
        if (!hasOrderCreatePermission) {
            return OrderCreationResult.AuthorizationFailure(
                reason = OrderAuthFailureReason.PERMISSION_DENIED,
                message = "Anda tidak memiliki izin untuk membuat pesanan."
            )
        }

        // DEC-136: Tenant-scoped idempotency lookup runs AFTER actor/session/tenant/permission check
        // and BEFORE H2 entitlement expiry and partner-credit availability checks.
        val existingByKey = orderDao.getByIdempotencyKeySync(business.id, validated.idempotencyKey)
        if (existingByKey != null) {
            return if (existingByKey.payloadHash.equals(validated.payloadHash, ignoreCase = true)) {
                val items = orderDao.listItemsByOrderSync(business.id, existingByKey.id)
                val adjustments = orderDao.listAdjustmentsByOrderSync(business.id, existingByKey.id)
                OrderCreationResult.IdempotentReplay(
                    reconstructCreatedOrder(existingByKey, items, adjustments)
                )
            } else {
                OrderCreationResult.IdempotencyConflict(
                    businessId = business.id,
                    idempotencyKey = validated.idempotencyKey,
                    existingOrderId = existingByKey.id,
                    message = "Pesanan dengan kunci pengajuan ini sudah tercatat dengan rincian berbeda."
                )
            }
        }

        // Validate manual price override / manual adjustment authorization & owner approval
        val approvalCheck = validateManualAdjustmentAuthorization(
            businessId = business.id,
            actorRole = actorRole,
            actorUserId = actor.id,
            validated = validated
        )
        if (approvalCheck != null) return approvalCheck

        // Validate active customer in the same tenant
        val customer = customerDao.getByIdSync(business.id, validated.customerId)
            ?: return OrderCreationResult.ValidationFailure(
                field = "customer_id",
                message = "Pelanggan tidak ditemukan pada bisnis ini."
            )
        val customerStatus = runCatching { CustomerStatus.fromStorage(customer.status) }.getOrNull()
        if (customerStatus != CustomerStatus.ACTIVE) {
            return OrderCreationResult.ValidationFailure(
                field = "customer_id",
                message = "Pelanggan yang dipilih sudah diarsipkan dan tidak dapat digunakan untuk pesanan baru."
            )
        }

        // Resolve active catalog items, categories, variants, and B9 fees
        val allActiveBusinessFees = serviceAdditionalFeeDao.listByBusinessSync(
            businessId = business.id,
            statusFilter = CatalogStatus.ACTIVE.name,
            scopeFilter = null,
            serviceId = null
        ).map { it.toDomain() }

        val resolvedItems = ArrayList<ResolvedOrderItemMaster>(validated.items.size)
        val categoryCache = HashMap<String, ServiceCategoryEntity?>()
        for ((index, item) in validated.items.withIndex()) {
            val serviceEntity = serviceDao.getByIdSync(business.id, item.serviceId)
                ?: return OrderCreationResult.ValidationFailure(
                    field = "items[$index].service_id",
                    message = "Layanan pada baris ${index + 1} tidak ditemukan."
                )
            val service = serviceEntity.toDomain()
            if (service.status != CatalogStatus.ACTIVE) {
                return OrderCreationResult.ValidationFailure(
                    field = "items[$index].service_id",
                    message = "Layanan '${service.name}' sudah nonaktif."
                )
            }
            val category = categoryCache.getOrPut(service.categoryId) {
                serviceCategoryDao.getByIdSync(business.id, service.categoryId)
            }
            if (category == null || category.status != CatalogStatus.ACTIVE.name) {
                return OrderCreationResult.ValidationFailure(
                    field = "items[$index].service_id",
                    message = "Kategori layanan '${service.name}' tidak aktif."
                )
            }

            val variant = if (item.variantId != null) {
                val vEntity = serviceVariantDao.getByIdSync(business.id, item.variantId)
                    ?: return OrderCreationResult.ValidationFailure(
                        field = "items[$index].variant_id",
                        message = "Varian pada baris ${index + 1} tidak ditemukan."
                    )
                if (vEntity.serviceId != service.id) {
                    return OrderCreationResult.ValidationFailure(
                        field = "items[$index].variant_id",
                        message = "Varian tidak sesuai dengan layanan '${service.name}'."
                    )
                }
                val vDomain = vEntity.toDomain()
                if (vDomain.status != CatalogStatus.ACTIVE) {
                    return OrderCreationResult.ValidationFailure(
                        field = "items[$index].variant_id",
                        message = "Varian '${vDomain.name}' sudah nonaktif."
                    )
                }
                vDomain
            } else {
                null
            }

            val itemFees = resolveServiceItemFees(
                businessId = business.id,
                serviceId = service.id,
                itemIndex = index,
                selectedFeeIds = item.selectedServiceFeeIds,
                excludedOptionalAutoFeeIds = item.excludedOptionalAutoFeeIds,
                allActiveFees = allActiveBusinessFees
            ) ?: return resolveServiceItemFeesError(
                businessId = business.id,
                serviceId = service.id,
                itemIndex = index,
                selectedFeeIds = item.selectedServiceFeeIds,
                excludedOptionalAutoFeeIds = item.excludedOptionalAutoFeeIds,
                allActiveFees = allActiveBusinessFees
            )

            resolvedItems.add(
                ResolvedOrderItemMaster(
                    item = item,
                    service = service,
                    variant = variant,
                    appliedServiceFees = itemFees
                )
            )
        }

        val orderFees = resolveOrderScopeFees(
            businessId = business.id,
            selectedOrderFeeIds = validated.selectedOrderFeeIds,
            excludedOptionalAutoOrderFeeIds = validated.excludedOptionalAutoOrderFeeIds,
            allActiveFees = allActiveBusinessFees
        ) ?: return resolveOrderScopeFeesError(
            businessId = business.id,
            selectedOrderFeeIds = validated.selectedOrderFeeIds,
            excludedOptionalAutoOrderFeeIds = validated.excludedOptionalAutoOrderFeeIds,
            allActiveFees = allActiveBusinessFees
        )

        // Pure deterministic 64-bit integer calculation
        val calculatedPlan = when (
            val calcResult = calculator.calculateOrder(
                resolvedItems = resolvedItems,
                appliedOrderFees = orderFees,
                manualOrderAdjustments = validated.manualOrderAdjustments,
                actorUserId = actor.id
            )
        ) {
            is OrderCreationCalculator.CalculationResult.Calculated -> calcResult.plan
            is OrderCreationCalculator.CalculationResult.Failed ->
                return OrderCreationResult.ValidationFailure(calcResult.field, calcResult.message)
        }

        if (calculatedPlan.subtotal - calculatedPlan.discountTotal + calculatedPlan.additionalFeeTotal !=
            calculatedPlan.grandTotal
        ) {
            return OrderCreationResult.TransactionFailure(
                reason = OrderTransactionFailureReason.INVARIANT_MISMATCH,
                message = "Total kalkulasi pesanan tidak konsisten."
            )
        }

        // H2 license verification (inherits caller-held DB lease via operationAccess; zero nested lease/tx)
        val entitlement = when (
            val h2 = h2LicenseVerificationService.getVerifiedEntitlement(
                businessId = business.id,
                centralLicenseId = validated.centralLicenseId,
                operationAccess = operationAccess
            )
        ) {
            is H2VerificationResult.Verified -> h2.value
            is H2VerificationResult.Rejected -> return mapH2Failure(h2.failure)
        }

        val partnerCreditContext: PartnerCreditContext? = when (entitlement.orderCreateMode) {
            H2OrderCreateMode.UNLIMITED -> null
            H2OrderCreateMode.PARTNER_CREDIT -> {
                // Validate E11 ACTIVE partner profile, E12 operational CREDIT rule, and E13 FEFO lot
                // BEFORE any mutation while inheriting caller-held coordinator lease.
                val activeProfile = when (
                    val e11 = perfumePartnerProfileRepository.getActiveProfile(
                        businessId = business.id,
                        operationAccess = operationAccess
                    )
                ) {
                    is PartnerProfileResult.Verified -> e11.value
                        ?: return OrderCreationResult.EntitlementFailure(
                            reason = OrderEntitlementFailureReason.PARTNER_PROFILE_MISSING,
                            message = "Profil mitra parfum aktif belum tersedia untuk membuat pesanan."
                        )
                    is PartnerProfileResult.Rejected -> return mapPartnerProfileFailure(e11.failure)
                }

                when (
                    val e12 = partnerProgramRuleRepository.selectOperationalCreditRule(
                        businessId = business.id,
                        atUtcMillis = nowUtcMillis,
                        operationAccess = operationAccess
                    )
                ) {
                    is PartnerRuleResult.Verified -> Unit
                    is PartnerRuleResult.Rejected -> return mapPartnerRuleFailure(e12.failure)
                }

                val selectedLot = when (
                    val e13 = partnerCreditLotRepository.selectNextEligibleFefoLot(
                        businessId = business.id,
                        partnerProfileId = activeProfile.id,
                        atUtcMillis = nowUtcMillis,
                        operationAccess = operationAccess
                    )
                ) {
                    is E13CreditLotResult.Verified -> e13.value
                    is E13CreditLotResult.Rejected -> return mapE13Failure(e13.failure, nowUtcMillis)
                }

                PartnerCreditContext(
                    partnerProfile = activeProfile,
                    selectedLot = selectedLot
                )
            }
        }

        // Atomic write phase (all mutations below abort & roll back via OrderTransactionAbortException on failure)
        val allocatedNumber = try {
            documentNumberSequenceAllocator.allocateNextOrderNumber(
                businessId = business.id,
                orderCreatedAtUtcMillis = nowUtcMillis,
                prefix = validated.numberPrefix,
                paddingLength = validated.numberPaddingLength,
                resetPolicy = validated.numberResetPolicy,
                updatedAtUtcMillis = nowUtcMillis
            )
        } catch (_: DocumentNumberAllocationException) {
            throw OrderTransactionAbortException(
                OrderCreationResult.TransactionFailure(
                    reason = OrderTransactionFailureReason.G3_ALLOCATION_FAILED,
                    message = "Gagal mengalokasikan nomor urut pesanan. Seluruh perubahan dibatalkan."
                )
            )
        }
        failureInjectionHook.onCheckpoint(OrderWriteCheckpoint.AFTER_G3_ALLOCATION)

        val orderId = uuidGenerator()
        if (orderId.isBlank()) {
            throw OrderTransactionAbortException(
                OrderCreationResult.TransactionFailure(
                    reason = OrderTransactionFailureReason.PERSISTENCE_FAILED,
                    message = "Gagal menghasilkan identitas pesanan baru."
                )
            )
        }

        val orderEntity = OrderEntity(
            id = orderId,
            businessId = business.id,
            customerId = customer.id,
            orderNumber = allocatedNumber.formattedNumber,
            idempotencyKey = validated.idempotencyKey,
            payloadHash = validated.payloadHash,
            orderStatus = OrderStatus.RECEIVED.name,
            paymentStatus = PaymentStatus.UNPAID.name,
            subtotal = calculatedPlan.subtotal,
            discountTotal = calculatedPlan.discountTotal,
            additionalFeeTotal = calculatedPlan.additionalFeeTotal,
            grandTotal = calculatedPlan.grandTotal,
            estimatedCompletionAt = validated.estimatedCompletionAtUtcMillis,
            actualCompletedAt = null,
            handedOverAt = null,
            notes = validated.notes,
            createdByUserId = actor.id,
            createdAt = nowUtcMillis,
            updatedAt = nowUtcMillis
        )
        orderDao.insertOrderSync(RepoWriteAccess, orderEntity)
        failureInjectionHook.onCheckpoint(OrderWriteCheckpoint.AFTER_ORDER_INSERT)

        val itemEntities = calculatedPlan.items.map { itemPlan ->
            val itemId = uuidGenerator()
            if (itemId.isBlank()) {
                throw OrderTransactionAbortException(
                    OrderCreationResult.TransactionFailure(
                        reason = OrderTransactionFailureReason.PERSISTENCE_FAILED,
                        message = "Gagal menghasilkan identitas rincian pesanan."
                    )
                )
            }
            OrderItemEntity(
                id = itemId,
                businessId = business.id,
                orderId = orderEntity.id,
                serviceId = itemPlan.serviceId,
                serviceNameSnapshot = itemPlan.serviceNameSnapshot,
                serviceCodeSnapshot = itemPlan.serviceCodeSnapshot,
                unitCodeSnapshot = itemPlan.unitCodeSnapshot.name,
                variantId = itemPlan.variantId,
                variantNameSnapshot = itemPlan.variantNameSnapshot,
                quantity = itemPlan.quantity,
                actualWeightGrams = itemPlan.actualWeightGrams,
                billableWeightGrams = itemPlan.billableWeightGrams,
                unitPrice = itemPlan.unitPrice,
                basePriceSnapshot = itemPlan.basePriceSnapshot,
                pricingFormulaSnapshot = itemPlan.pricingFormulaSnapshot,
                lineSubtotal = itemPlan.lineSubtotal,
                lineDiscount = itemPlan.lineDiscount,
                lineAdditionalFee = itemPlan.lineAdditionalFee,
                lineTotal = itemPlan.lineTotal,
                createdAt = nowUtcMillis
            )
        }
        orderDao.insertOrderItemsSync(RepoWriteAccess, itemEntities)
        failureInjectionHook.onCheckpoint(OrderWriteCheckpoint.AFTER_ITEMS_INSERT)

        snapshotOrderItemProductionStagesInActiveTx(
            businessId = business.id,
            itemEntities = itemEntities,
            nowUtcMillis = nowUtcMillis
        )

        val adjustmentEntities = calculatedPlan.allAdjustments.map { adjPlan ->
            val adjId = uuidGenerator()
            if (adjId.isBlank()) {
                throw OrderTransactionAbortException(
                    OrderCreationResult.TransactionFailure(
                        reason = OrderTransactionFailureReason.PERSISTENCE_FAILED,
                        message = "Gagal menghasilkan identitas penyesuaian pesanan."
                    )
                )
            }
            val linkedOrderItemId = adjPlan.orderItemIndex?.let { idx -> itemEntities[idx].id }
            OrderAdjustmentEntity(
                id = adjId,
                businessId = business.id,
                orderId = orderEntity.id,
                orderItemId = linkedOrderItemId,
                adjustmentType = adjPlan.adjustmentType.name,
                calculationType = adjPlan.persistedCalculationType.name,
                calculationValue = adjPlan.persistedCalculationValue,
                calculatedAmount = adjPlan.calculatedAmount,
                adjustmentDirection = adjPlan.direction.name,
                serviceAdditionalFeeId = adjPlan.serviceAdditionalFeeId,
                feeCodeSnapshot = adjPlan.feeCodeSnapshot,
                feeNameSnapshot = adjPlan.feeNameSnapshot,
                calculationTypeSnapshot = adjPlan.calculationTypeSnapshot,
                calculationValueSnapshot = adjPlan.calculationValueSnapshot,
                calculationBaseAmountSnapshot = adjPlan.calculationBaseAmountSnapshot,
                reason = adjPlan.reason,
                approvedByUserId = adjPlan.approvedByUserId,
                createdByUserId = actor.id,
                createdAt = nowUtcMillis
            )
        }
        if (adjustmentEntities.isNotEmpty()) {
            orderDao.insertOrderAdjustmentsSync(RepoWriteAccess, adjustmentEntities)
        }
        failureInjectionHook.onCheckpoint(OrderWriteCheckpoint.AFTER_ADJUSTMENTS_INSERT)

        if (partnerCreditContext != null) {
            executePartnerCreditUseAndReconcile(
                businessId = business.id,
                orderId = orderEntity.id,
                context = partnerCreditContext,
                nowUtcMillis = nowUtcMillis
            )
        }

        val deviceId = resolveValidatedDeviceIdSync(business.id, session)
        val auditPayload = AuditPayloadSerializer.serializeForAction(
            action = AuditAction.ORDER_CREATED,
            fields = mapOf(
                "order_id" to orderEntity.id,
                "order_number" to orderEntity.orderNumber,
                "customer_id" to orderEntity.customerId,
                "order_status" to orderEntity.orderStatus,
                "payment_status" to orderEntity.paymentStatus,
                "subtotal" to orderEntity.subtotal,
                "discount_total" to orderEntity.discountTotal,
                "additional_fee_total" to orderEntity.additionalFeeTotal,
                "grand_total" to orderEntity.grandTotal,
                "item_count" to itemEntities.size,
                "adjustment_count" to adjustmentEntities.size,
                "entitlement_mode" to entitlement.orderCreateMode.name,
                "idempotency_key" to orderEntity.idempotencyKey,
                "payload_hash" to orderEntity.payloadHash,
                "estimated_completion_at" to orderEntity.estimatedCompletionAt
            )
        )
        auditLogDao.insertSync(
            AuditLogEntity(
                id = uuidGenerator(),
                businessId = business.id,
                actorUserId = actor.id,
                actorType = AuditActorType.USER.name,
                action = AuditAction.ORDER_CREATED,
                entityType = AuditEntityType.ORDER,
                entityId = orderEntity.id,
                beforeData = null,
                afterData = auditPayload,
                reason = null,
                deviceId = deviceId,
                correlationId = orderEntity.idempotencyKey,
                createdAt = nowUtcMillis
            )
        )
        failureInjectionHook.onCheckpoint(OrderWriteCheckpoint.AFTER_AUDIT_INSERT)

        when (leaseInvalidationCheck()) {
            SessionInvalidationReason.CLEARED ->
                throw OrderTransactionAbortException(
                    OrderCreationResult.AuthorizationFailure(
                        reason = OrderAuthFailureReason.UNAUTHENTICATED_SESSION,
                        message = "Sesi berakhir sebelum pesanan selesai disimpan. Perubahan dibatalkan."
                    )
                )
            SessionInvalidationReason.REPLACED ->
                throw OrderTransactionAbortException(
                    OrderCreationResult.AuthorizationFailure(
                        reason = OrderAuthFailureReason.INVALID_SESSION,
                        message = "Sesi digantikan sebelum pesanan selesai disimpan. Perubahan dibatalkan."
                    )
                )
            null -> Unit
        }

        return OrderCreationResult.Created(
            order = reconstructCreatedOrder(orderEntity, itemEntities, adjustmentEntities),
            allocatedNumber = allocatedNumber,
            entitlementMode = entitlement.orderCreateMode
        )
    }

    private fun validateManualAdjustmentAuthorization(
        businessId: String,
        actorRole: UserRole,
        actorUserId: String,
        validated: com.nizamkhadijah.laundrymanagement.domain.order.ValidatedOrderCreationInput
    ): OrderCreationResult? {
        val approverIds = buildSet {
            validated.items.forEach { item ->
                item.manualPriceOverride?.approvedByUserId?.let { add(it) }
                item.manualAdjustments.forEach { adj -> adj.approvedByUserId?.let { add(it) } }
            }
            validated.manualOrderAdjustments.forEach { adj -> adj.approvedByUserId?.let { add(it) } }
        }

        for (approverId in approverIds) {
            val approver = userDao.getUserByIdSync(approverId)
                ?: return OrderCreationResult.AuthorizationFailure(
                    reason = OrderAuthFailureReason.APPROVAL_REQUIRED,
                    message = "Penyetuju (Owner) tidak ditemukan."
                )
            val status = runCatching { UserStatus.fromStorage(approver.status) }.getOrNull()
            val role = runCatching { UserRole.fromStorage(approver.role) }.getOrNull()
            if (approver.businessId != businessId || status != UserStatus.ACTIVE || role != UserRole.OWNER) {
                return OrderCreationResult.AuthorizationFailure(
                    reason = OrderAuthFailureReason.APPROVAL_REQUIRED,
                    message = "Persetujuan penyesuaian harga wajib diberikan oleh Owner aktif pada bisnis ini."
                )
            }
        }

        if (actorRole == UserRole.EMPLOYEE && validated.requiresManualAdjustmentAuthority()) {
            val hasEditPerm = userPermissionDao.getPermissionSync(
                businessId = businessId,
                userId = actorUserId,
                permissionCode = PermissionCode.ORDER_EDIT.name
            )?.isAllowed == 1
            if (!hasEditPerm) {
                val missingApproval = validated.items.any { item ->
                    (item.manualPriceOverride != null && item.manualPriceOverride.approvedByUserId == null) ||
                        item.manualAdjustments.any { it.approvedByUserId == null }
                } || validated.manualOrderAdjustments.any { it.approvedByUserId == null }
                if (missingApproval) {
                    return OrderCreationResult.AuthorizationFailure(
                        reason = OrderAuthFailureReason.APPROVAL_REQUIRED,
                        message = "Perubahan harga atau diskon manual memerlukan izin ORDER_EDIT atau persetujuan Owner aktif."
                    )
                }
            }
        }

        return null
    }

    private fun resolveServiceItemFees(
        businessId: String,
        serviceId: String,
        itemIndex: Int,
        selectedFeeIds: List<String>,
        excludedOptionalAutoFeeIds: List<String>,
        allActiveFees: List<ServiceAdditionalFee>
    ): List<ServiceAdditionalFee>? {
        val selected = ArrayList<ServiceAdditionalFee>(selectedFeeIds.size)
        val selectedSet = HashSet<String>()
        for (feeId in selectedFeeIds) {
            val fee = serviceAdditionalFeeDao.getByIdSync(businessId, feeId)?.toDomain() ?: return null
            if (fee.status != CatalogStatus.ACTIVE ||
                fee.applicabilityScope != FeeApplicabilityScope.SERVICE_ITEM ||
                (fee.serviceId != null && fee.serviceId != serviceId)
            ) {
                return null
            }
            if (selectedSet.add(fee.id)) {
                selected.add(fee)
            }
        }

        val applicableAutoFees = allActiveFees.filter { fee ->
            fee.applicabilityScope == FeeApplicabilityScope.SERVICE_ITEM &&
                fee.applicationMode == FeeApplicationMode.AUTOMATIC &&
                (fee.serviceId == null || fee.serviceId == serviceId)
        }
        for (excludedId in excludedOptionalAutoFeeIds) {
            val matching = applicableAutoFees.firstOrNull { it.id == excludedId } ?: return null
            if (!matching.isOptional) return null
        }

        val excludedSet = excludedOptionalAutoFeeIds.toSet()
        for (autoFee in applicableAutoFees) {
            if (autoFee.id !in excludedSet && selectedSet.add(autoFee.id)) {
                selected.add(autoFee)
            }
        }
        return selected
    }

    private fun resolveServiceItemFeesError(
        businessId: String,
        serviceId: String,
        itemIndex: Int,
        selectedFeeIds: List<String>,
        excludedOptionalAutoFeeIds: List<String>,
        allActiveFees: List<ServiceAdditionalFee>
    ): OrderCreationResult.ValidationFailure {
        for (feeId in selectedFeeIds) {
            val fee = serviceAdditionalFeeDao.getByIdSync(businessId, feeId)?.toDomain()
                ?: return OrderCreationResult.ValidationFailure(
                    field = "items[$itemIndex].selected_service_fee_ids",
                    message = "Biaya layanan yang dipilih tidak ditemukan."
                )
            if (fee.status != CatalogStatus.ACTIVE) {
                return OrderCreationResult.ValidationFailure(
                    field = "items[$itemIndex].selected_service_fee_ids",
                    message = "Biaya layanan '${fee.name}' sudah nonaktif."
                )
            }
            if (fee.applicabilityScope != FeeApplicabilityScope.SERVICE_ITEM ||
                (fee.serviceId != null && fee.serviceId != serviceId)
            ) {
                return OrderCreationResult.ValidationFailure(
                    field = "items[$itemIndex].selected_service_fee_ids",
                    message = "Biaya layanan '${fee.name}' tidak berlaku untuk layanan ini."
                )
            }
        }
        val applicableAutoFees = allActiveFees.filter { fee ->
            fee.applicabilityScope == FeeApplicabilityScope.SERVICE_ITEM &&
                fee.applicationMode == FeeApplicationMode.AUTOMATIC &&
                (fee.serviceId == null || fee.serviceId == serviceId)
        }
        for (excludedId in excludedOptionalAutoFeeIds) {
            val matching = applicableAutoFees.firstOrNull { it.id == excludedId }
                ?: return OrderCreationResult.ValidationFailure(
                    field = "items[$itemIndex].excluded_optional_auto_fee_ids",
                    message = "Biaya otomatis yang dikecualikan tidak berlaku untuk baris ${itemIndex + 1}."
                )
            if (!matching.isOptional) {
                return OrderCreationResult.ValidationFailure(
                    field = "items[$itemIndex].excluded_optional_auto_fee_ids",
                    message = "Biaya otomatis wajib '${matching.name}' tidak dapat dikecualikan."
                )
            }
        }
        return OrderCreationResult.ValidationFailure(
            field = "items[$itemIndex].selected_service_fee_ids",
            message = "Konfigurasi biaya layanan tidak valid."
        )
    }

    private fun resolveOrderScopeFees(
        businessId: String,
        selectedOrderFeeIds: List<String>,
        excludedOptionalAutoOrderFeeIds: List<String>,
        allActiveFees: List<ServiceAdditionalFee>
    ): List<ServiceAdditionalFee>? {
        val selected = ArrayList<ServiceAdditionalFee>(selectedOrderFeeIds.size)
        val selectedSet = HashSet<String>()
        for (feeId in selectedOrderFeeIds) {
            val fee = serviceAdditionalFeeDao.getByIdSync(businessId, feeId)?.toDomain() ?: return null
            if (fee.status != CatalogStatus.ACTIVE ||
                fee.applicabilityScope != FeeApplicabilityScope.ORDER ||
                fee.serviceId != null
            ) {
                return null
            }
            if (selectedSet.add(fee.id)) {
                selected.add(fee)
            }
        }

        val applicableAutoOrderFees = allActiveFees.filter { fee ->
            fee.applicabilityScope == FeeApplicabilityScope.ORDER &&
                fee.applicationMode == FeeApplicationMode.AUTOMATIC &&
                fee.serviceId == null
        }
        for (excludedId in excludedOptionalAutoOrderFeeIds) {
            val matching = applicableAutoOrderFees.firstOrNull { it.id == excludedId } ?: return null
            if (!matching.isOptional) return null
        }

        val excludedSet = excludedOptionalAutoOrderFeeIds.toSet()
        for (autoFee in applicableAutoOrderFees) {
            if (autoFee.id !in excludedSet && selectedSet.add(autoFee.id)) {
                selected.add(autoFee)
            }
        }
        return selected
    }

    private fun resolveOrderScopeFeesError(
        businessId: String,
        selectedOrderFeeIds: List<String>,
        excludedOptionalAutoOrderFeeIds: List<String>,
        allActiveFees: List<ServiceAdditionalFee>
    ): OrderCreationResult.ValidationFailure {
        for (feeId in selectedOrderFeeIds) {
            val fee = serviceAdditionalFeeDao.getByIdSync(businessId, feeId)?.toDomain()
                ?: return OrderCreationResult.ValidationFailure(
                    field = "selected_order_fee_ids",
                    message = "Biaya tambahan pesanan tidak ditemukan."
                )
            if (fee.status != CatalogStatus.ACTIVE) {
                return OrderCreationResult.ValidationFailure(
                    field = "selected_order_fee_ids",
                    message = "Biaya tambahan '${fee.name}' sudah nonaktif."
                )
            }
            if (fee.applicabilityScope != FeeApplicabilityScope.ORDER || fee.serviceId != null) {
                return OrderCreationResult.ValidationFailure(
                    field = "selected_order_fee_ids",
                    message = "Biaya tambahan '${fee.name}' tidak berlaku untuk cakupan pesanan."
                )
            }
        }
        val applicableAutoOrderFees = allActiveFees.filter { fee ->
            fee.applicabilityScope == FeeApplicabilityScope.ORDER &&
                fee.applicationMode == FeeApplicationMode.AUTOMATIC &&
                fee.serviceId == null
        }
        for (excludedId in excludedOptionalAutoOrderFeeIds) {
            val matching = applicableAutoOrderFees.firstOrNull { it.id == excludedId }
                ?: return OrderCreationResult.ValidationFailure(
                    field = "excluded_optional_auto_order_fee_ids",
                    message = "Biaya pesanan otomatis yang dikecualikan tidak valid."
                )
            if (!matching.isOptional) {
                return OrderCreationResult.ValidationFailure(
                    field = "excluded_optional_auto_order_fee_ids",
                    message = "Biaya pesanan wajib '${matching.name}' tidak dapat dikecualikan."
                )
            }
        }
        return OrderCreationResult.ValidationFailure(
            field = "selected_order_fee_ids",
            message = "Konfigurasi biaya tambahan pesanan tidak valid."
        )
    }

    private fun mapH2Failure(failure: H2VerificationFailure): OrderCreationResult.EntitlementFailure {
        val reason = when (failure) {
            is H2VerificationFailure.LicenseCacheMissing ->
                OrderEntitlementFailureReason.LICENSE_MISSING
            is H2VerificationFailure.LicenseExpiredValidUntil,
            is H2VerificationFailure.OfflineValidationWindowExpired ->
                OrderEntitlementFailureReason.LICENSE_EXPIRED
            is H2VerificationFailure.OrderCreateDisabled ->
                OrderEntitlementFailureReason.ORDER_CREATE_DISABLED
            else -> OrderEntitlementFailureReason.LICENSE_INVALID
        }
        val userMessage = when (reason) {
            OrderEntitlementFailureReason.LICENSE_MISSING ->
                "Lisensi bisnis lokal belum tersedia. Sinkronkan lisensi terlebih dahulu."
            OrderEntitlementFailureReason.LICENSE_EXPIRED ->
                "Masa berlaku verifikasi lisensi offline telah berakhir. Lakukan sinkronisasi ulang."
            OrderEntitlementFailureReason.ORDER_CREATE_DISABLED ->
                "Pembuatan pesanan tidak diaktifkan pada lisensi bisnis saat ini."
            else ->
                "Lisensi bisnis lokal tidak valid atau tidak dapat diverifikasi."
        }
        return OrderCreationResult.EntitlementFailure(reason = reason, message = userMessage)
    }

    private fun mapPartnerProfileFailure(failure: PartnerProfileFailure): OrderCreationResult.EntitlementFailure {
        val reason = when (failure) {
            is PartnerProfileFailure.ProfileNotFound -> OrderEntitlementFailureReason.PARTNER_PROFILE_MISSING
            else -> OrderEntitlementFailureReason.PARTNER_PROFILE_INACTIVE
        }
        return OrderCreationResult.EntitlementFailure(
            reason = reason,
            message = "Profil mitra parfum belum aktif untuk mode kredit mitra."
        )
    }

    private fun mapPartnerRuleFailure(failure: PartnerRuleFailure): OrderCreationResult.EntitlementFailure {
        val reason = when (failure) {
            is PartnerRuleFailure.CreditBusinessSchemaUncontracted ->
                OrderEntitlementFailureReason.PARTNER_RULE_UNCONTRACTED
            else -> OrderEntitlementFailureReason.PARTNER_RULE_UNAVAILABLE
        }
        val message = when (reason) {
            OrderEntitlementFailureReason.PARTNER_RULE_UNCONTRACTED ->
                "Aturan program kredit mitra belum memiliki skema operasional yang disetujui."
            else ->
                "Aturan program kredit mitra yang berlaku belum tersedia atau belum tersinkron."
        }
        return OrderCreationResult.EntitlementFailure(reason = reason, message = message)
    }

    private fun mapE13Failure(
        failure: E13CreditLotFailure,
        evaluatedAtUtcMillis: Long
    ): OrderCreationResult {
        return when (failure) {
            is E13CreditLotFailure.NoEligibleCreditLot,
            is E13CreditLotFailure.LotExpired,
            is E13CreditLotFailure.LotDepleted,
            is E13CreditLotFailure.LotStatusIneligible -> OrderCreationResult.InsufficientCredit(
                message = "Kredit mitra parfum tidak mencukupi atau sudah kedaluwarsa.",
                evaluatedAtUtcMillis = evaluatedAtUtcMillis
            )
            else -> OrderCreationResult.EntitlementFailure(
                reason = OrderEntitlementFailureReason.LICENSE_INVALID,
                message = "Data lot kredit mitra tidak dapat diverifikasi secara kriptografis."
            )
        }
    }

    @OptIn(RepositoryOnlyDomainCDaoWrite::class)
    private fun snapshotOrderItemProductionStagesInActiveTx(
        businessId: String,
        itemEntities: List<OrderItemEntity>,
        nowUtcMillis: Long
    ) {
        if (database.openHelper.writableDatabase.version < 10) {
            return
        }

        val workflow = productionWorkflowDao.getActiveDefaultSync(businessId)
            ?: throw OrderTransactionAbortException(
                OrderCreationResult.TransactionFailure(
                    reason = OrderTransactionFailureReason.INVALID_STATE,
                    message = "Alur produksi aktif default belum tersedia untuk usaha ini. Pembuatan pesanan dibatalkan."
                )
            )

        if (workflow.status != ProductionWorkflowStatus.ACTIVE.name ||
            (workflow.workflowType != ProductionWorkflowType.MEDIUM.name &&
                workflow.workflowType != ProductionWorkflowType.CUSTOM.name)
        ) {
            throw OrderTransactionAbortException(
                OrderCreationResult.TransactionFailure(
                    reason = OrderTransactionFailureReason.INVALID_STATE,
                    message = "Konfigurasi alur produksi default tidak valid untuk rilis M4."
                )
            )
        }

        val activeStages = productionStageDao.listActiveByWorkflowSync(businessId, workflow.id)
        val hasPreHandoverStage = activeStages.any { it.stageCode != CanonicalMediumStage.HANDED_OVER_CODE }
        val hasValidHandedOver = activeStages.any {
            it.stageCode == CanonicalMediumStage.HANDED_OVER_CODE && it.isRequired == 1 && it.isActive == 1
        }
        if (!hasPreHandoverStage || !hasValidHandedOver) {
            throw OrderTransactionAbortException(
                OrderCreationResult.TransactionFailure(
                    reason = OrderTransactionFailureReason.INVALID_STATE,
                    message = "Tahapan produksi aktif pada alur default tidak lengkap."
                )
            )
        }

        val snapshotEntities = ArrayList<OrderItemProductionStageEntity>(itemEntities.size * activeStages.size)
        for (item in itemEntities) {
            for (stage in activeStages) {
                val snapshotId = uuidGenerator()
                if (snapshotId.isBlank()) {
                    throw OrderTransactionAbortException(
                        OrderCreationResult.TransactionFailure(
                            reason = OrderTransactionFailureReason.PERSISTENCE_FAILED,
                            message = "Gagal menghasilkan identitas snapshot tahapan produksi."
                        )
                    )
                }
                snapshotEntities += OrderItemProductionStageEntity(
                    id = snapshotId,
                    businessId = businessId,
                    orderId = item.orderId,
                    orderItemId = item.id,
                    productionStageId = stage.id,
                    workflowId = workflow.id,
                    workflowVersion = workflow.versionNumber,
                    stageCodeSnapshot = stage.stageCode,
                    stageNameSnapshot = stage.stageName,
                    sequenceNumber = stage.sequenceNumber,
                    isRequiredSnapshot = 1,
                    status = OrderItemStageStatus.PENDING.name,
                    startedAt = null,
                    completedAt = null,
                    updatedAt = nowUtcMillis
                )
            }
        }
        orderItemProductionStageDao.insertAllSync(OrderSnapshotWriteAccess, snapshotEntities)
    }

    private fun executePartnerCreditUseAndReconcile(
        businessId: String,
        orderId: String,
        context: PartnerCreditContext,
        nowUtcMillis: Long
    ) {
        val creditTxId = uuidGenerator()
        val creditAllocId = uuidGenerator()
        if (creditTxId.isBlank() || creditAllocId.isBlank()) {
            throw OrderTransactionAbortException(
                OrderCreationResult.TransactionFailure(
                    reason = OrderTransactionFailureReason.PERSISTENCE_FAILED,
                    message = "Gagal menghasilkan identitas transaksi dan alokasi kredit mitra."
                )
            )
        }

        // Step 12: Record E14 USE (OUT, 1) and E15 usage allocation (1 credit) inside active Room tx.
        when (
            val ledgerResult = partnerCreditLedgerRepository.recordUseAndAllocationInActiveTx(
                RecordPartnerCreditUseAndAllocationRequest(
                    transactionId = creditTxId,
                    allocationId = creditAllocId,
                    businessId = businessId,
                    partnerProfileId = context.partnerProfile.id,
                    creditLotId = context.selectedLot.id,
                    sourceOrderId = orderId,
                    createdAtUtcMillis = nowUtcMillis
                )
            )
        ) {
            is E14E15LedgerResult.Verified -> Unit
            is E14E15LedgerResult.Rejected -> {
                throw OrderTransactionAbortException(
                    mapLedgerFailure(ledgerResult.failure, nowUtcMillis)
                )
            }
        }
        failureInjectionHook.onCheckpoint(OrderWriteCheckpoint.AFTER_E14_E15_RECORDED)

        // Step 13: Explicitly verify pre-commit E14/E15 cardinality and E13 eligibility BEFORE debit
        // changes credits_remaining / lot status to DEPLETED.
        when (
            val preCommitResult = partnerCreditLedgerRepository.verifyPreCommitCardinalityInActiveTx(
                businessId = businessId,
                orderId = orderId,
                expectedTransactionId = creditTxId,
                expectedCreditLotId = context.selectedLot.id,
                expectedPartnerProfileId = context.partnerProfile.id
            )
        ) {
            is E14E15LedgerResult.Verified -> Unit
            is E14E15LedgerResult.Rejected -> {
                throw OrderTransactionAbortException(
                    mapLedgerFailure(preCommitResult.failure, nowUtcMillis)
                )
            }
        }
        failureInjectionHook.onCheckpoint(OrderWriteCheckpoint.AFTER_PRE_COMMIT_CARDINALITY)

        // Step 14: Atomically consume 1 credit from E13 through the guarded repository boundary.
        val consumedLot = when (
            val consumeResult = partnerCreditLotRepository.consumeOneCreditInActiveTx(
                businessId = businessId,
                partnerProfileId = context.partnerProfile.id,
                lotId = context.selectedLot.id,
                atUtcMillis = nowUtcMillis
            )
        ) {
            is E13CreditLotResult.Verified -> consumeResult.value
            is E13CreditLotResult.Rejected -> {
                throw OrderTransactionAbortException(
                    mapE13ConsumeFailure(consumeResult.failure, nowUtcMillis)
                )
            }
        }
        failureInjectionHook.onCheckpoint(OrderWriteCheckpoint.AFTER_E13_CREDIT_CONSUME)

        // Step 15: Post-debit reconciliation check inside the same transaction.
        failureInjectionHook.onCheckpoint(OrderWriteCheckpoint.BEFORE_RECONCILIATION)
        verifyPostDebitCreditReconciliation(
            businessId = businessId,
            orderId = orderId,
            partnerProfileId = context.partnerProfile.id,
            preDebitLot = context.selectedLot,
            consumedLot = consumedLot,
            expectedTransactionId = creditTxId,
            expectedAllocationId = creditAllocId
        )
        failureInjectionHook.onCheckpoint(OrderWriteCheckpoint.AFTER_RECONCILIATION)
    }

    private fun verifyPostDebitCreditReconciliation(
        businessId: String,
        orderId: String,
        partnerProfileId: String,
        preDebitLot: PartnerCreditLot,
        consumedLot: PartnerCreditLot,
        expectedTransactionId: String,
        expectedAllocationId: String
    ) {
        val reloadedLot = when (val lotRes = partnerCreditLotRepository.getLotById(businessId, preDebitLot.id)) {
            is E13CreditLotResult.Verified -> lotRes.value
                ?: throw OrderTransactionAbortException(
                    OrderCreationResult.TransactionFailure(
                        reason = OrderTransactionFailureReason.CREDIT_RECONCILIATION_FAILED,
                        message = "Lot kredit '${preDebitLot.id}' tidak ditemukan setelah debit kredit."
                    )
                )
            is E13CreditLotResult.Rejected -> {
                throw OrderTransactionAbortException(
                    OrderCreationResult.TransactionFailure(
                        reason = OrderTransactionFailureReason.CREDIT_RECONCILIATION_FAILED,
                        message = "Rekonsiliasi integritas lot kredit gagal: ${lotRes.failure.reason}"
                    )
                )
            }
        }

        val expectedRemaining = preDebitLot.creditsRemaining - 1L
        val expectedStatus = if (expectedRemaining == 0L) {
            PartnerCreditLotStatus.DEPLETED
        } else {
            PartnerCreditLotStatus.ACTIVE
        }

        if (reloadedLot.businessId != businessId ||
            reloadedLot.partnerProfileId != partnerProfileId ||
            reloadedLot.creditsGranted <= 0L ||
            reloadedLot.creditsRemaining < 0L ||
            reloadedLot.creditsRemaining > reloadedLot.creditsGranted ||
            reloadedLot.creditsRemaining != expectedRemaining ||
            reloadedLot.status != expectedStatus ||
            reloadedLot != consumedLot
        ) {
            throw OrderTransactionAbortException(
                OrderCreationResult.TransactionFailure(
                    reason = OrderTransactionFailureReason.CREDIT_RECONCILIATION_FAILED,
                    message = "Rekonsiliasi saldo lot kredit E13 tidak konsisten setelah debit kredit."
                )
            )
        }

        val allocatedSum = when (
            val sumRes = partnerCreditLedgerRepository.sumAllocatedCreditsForLot(businessId, reloadedLot.id)
        ) {
            is E14E15LedgerResult.Verified -> sumRes.value
            is E14E15LedgerResult.Rejected -> {
                throw OrderTransactionAbortException(
                    OrderCreationResult.TransactionFailure(
                        reason = OrderTransactionFailureReason.CREDIT_RECONCILIATION_FAILED,
                        message = "Gagal menghitung total alokasi kredit E15 untuk rekonsiliasi: ${sumRes.failure.reason}"
                    )
                )
            }
        }

        if (allocatedSum < 0L || allocatedSum > reloadedLot.creditsGranted) {
            throw OrderTransactionAbortException(
                OrderCreationResult.TransactionFailure(
                    reason = OrderTransactionFailureReason.CREDIT_RECONCILIATION_FAILED,
                    message = "Total alokasi kredit E15 ($allocatedSum) melebihi kapasitas lot (${reloadedLot.creditsGranted})."
                )
            )
        }

        val usedCreditsFromLot = reloadedLot.creditsGranted - reloadedLot.creditsRemaining
        if (usedCreditsFromLot != allocatedSum) {
            throw OrderTransactionAbortException(
                OrderCreationResult.TransactionFailure(
                    reason = OrderTransactionFailureReason.CREDIT_RECONCILIATION_FAILED,
                    message = "Ketidakcocokan rekonsiliasi kredit: terpakai pada E13=$usedCreditsFromLot, total alokasi E15=$allocatedSum."
                )
            )
        }

        val orderTx = when (val txRes = partnerCreditLedgerRepository.getUseTransactionByOrder(businessId, orderId)) {
            is E14E15LedgerResult.Verified -> txRes.value
            is E14E15LedgerResult.Rejected -> {
                throw OrderTransactionAbortException(
                    OrderCreationResult.TransactionFailure(
                        reason = OrderTransactionFailureReason.CREDIT_RECONCILIATION_FAILED,
                        message = "Gagal memverifikasi transaksi E14 pesanan: ${txRes.failure.reason}"
                    )
                )
            }
        }
        val orderAlloc = when (val allocRes = partnerCreditLedgerRepository.getAllocationByOrder(businessId, orderId)) {
            is E14E15LedgerResult.Verified -> allocRes.value
            is E14E15LedgerResult.Rejected -> {
                throw OrderTransactionAbortException(
                    OrderCreationResult.TransactionFailure(
                        reason = OrderTransactionFailureReason.CREDIT_RECONCILIATION_FAILED,
                        message = "Gagal memverifikasi alokasi E15 pesanan: ${allocRes.failure.reason}"
                    )
                )
            }
        }
        if (orderTx == null ||
            orderAlloc == null ||
            orderTx.id != expectedTransactionId ||
            orderAlloc.id != expectedAllocationId ||
            orderAlloc.creditTransactionId != orderTx.id ||
            orderTx.creditLotId != reloadedLot.id ||
            orderAlloc.creditLotId != reloadedLot.id ||
            orderTx.credits != 1L ||
            orderAlloc.creditsUsed != 1L
        ) {
            throw OrderTransactionAbortException(
                OrderCreationResult.TransactionFailure(
                    reason = OrderTransactionFailureReason.CREDIT_RECONCILIATION_FAILED,
                    message = "Pasangan E14/E15 pesanan tidak konsisten dengan debit lot E13."
                )
            )
        }
    }

    private fun mapLedgerFailure(
        failure: E14E15LedgerFailure,
        evaluatedAtUtcMillis: Long
    ): OrderCreationResult {
        return when (failure) {
            is E14E15LedgerFailure.CreditLotIneligible -> when (failure.underlyingFailure) {
                is E13CreditLotFailure.NoEligibleCreditLot,
                is E13CreditLotFailure.LotExpired,
                is E13CreditLotFailure.LotDepleted,
                is E13CreditLotFailure.LotStatusIneligible -> OrderCreationResult.InsufficientCredit(
                    message = "Kredit mitra parfum tidak mencukupi atau sudah kedaluwarsa.",
                    evaluatedAtUtcMillis = evaluatedAtUtcMillis
                )
                else -> OrderCreationResult.TransactionFailure(
                    reason = OrderTransactionFailureReason.CREDIT_LEDGER_FAILED,
                    message = "Gagal memverifikasi kelayakan kredit mitra pada buku besar: ${failure.reason}"
                )
            }
            is E14E15LedgerFailure.LotCapacityExceeded -> OrderCreationResult.InsufficientCredit(
                message = "Kapasitas alokasi pada lot kredit mitra sudah penuh.",
                evaluatedAtUtcMillis = evaluatedAtUtcMillis
            )
            else -> OrderCreationResult.TransactionFailure(
                reason = OrderTransactionFailureReason.CREDIT_LEDGER_FAILED,
                message = "Gagal mencatat penggunaan kredit mitra: ${failure.reason}"
            )
        }
    }

    private fun mapE13ConsumeFailure(
        failure: E13CreditLotFailure,
        evaluatedAtUtcMillis: Long
    ): OrderCreationResult {
        return when (failure) {
            is E13CreditLotFailure.NoEligibleCreditLot,
            is E13CreditLotFailure.LotExpired,
            is E13CreditLotFailure.LotDepleted,
            is E13CreditLotFailure.LotStatusIneligible -> OrderCreationResult.InsufficientCredit(
                message = "Kredit mitra parfum tidak mencukupi atau sudah kedaluwarsa saat debit kredit.",
                evaluatedAtUtcMillis = evaluatedAtUtcMillis
            )
            else -> OrderCreationResult.TransactionFailure(
                reason = OrderTransactionFailureReason.CREDIT_LEDGER_FAILED,
                message = "Gagal mengurangi saldo lot kredit E13: ${failure.reason}"
            )
        }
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

    private fun reconstructCreatedOrder(
        order: OrderEntity,
        items: List<OrderItemEntity>,
        adjustments: List<OrderAdjustmentEntity>
    ): CreatedOrder {
        return CreatedOrder(
            id = order.id,
            businessId = order.businessId,
            customerId = order.customerId,
            orderNumber = order.orderNumber,
            idempotencyKey = order.idempotencyKey,
            payloadHash = order.payloadHash,
            orderStatus = OrderStatus.fromStorage(order.orderStatus),
            paymentStatus = PaymentStatus.fromStorage(order.paymentStatus),
            subtotal = order.subtotal,
            discountTotal = order.discountTotal,
            additionalFeeTotal = order.additionalFeeTotal,
            grandTotal = order.grandTotal,
            estimatedCompletionAt = order.estimatedCompletionAt,
            actualCompletedAt = order.actualCompletedAt,
            handedOverAt = order.handedOverAt,
            notes = order.notes,
            createdByUserId = order.createdByUserId,
            createdAt = order.createdAt,
            updatedAt = order.updatedAt,
            items = items.map { item ->
                CreatedOrderItem(
                    id = item.id,
                    businessId = item.businessId,
                    orderId = item.orderId,
                    serviceId = item.serviceId,
                    serviceNameSnapshot = item.serviceNameSnapshot,
                    serviceCodeSnapshot = item.serviceCodeSnapshot,
                    unitCodeSnapshot = ServiceUnitCode.fromStorage(item.unitCodeSnapshot),
                    variantId = item.variantId,
                    variantNameSnapshot = item.variantNameSnapshot,
                    quantity = item.quantity,
                    actualWeightGrams = item.actualWeightGrams,
                    billableWeightGrams = item.billableWeightGrams,
                    unitPrice = item.unitPrice,
                    basePriceSnapshot = item.basePriceSnapshot,
                    pricingFormulaSnapshot = item.pricingFormulaSnapshot,
                    lineSubtotal = item.lineSubtotal,
                    lineDiscount = item.lineDiscount,
                    lineAdditionalFee = item.lineAdditionalFee,
                    lineTotal = item.lineTotal,
                    createdAt = item.createdAt
                )
            },
            adjustments = adjustments.map { adj ->
                CreatedOrderAdjustment(
                    id = adj.id,
                    businessId = adj.businessId,
                    orderId = adj.orderId,
                    orderItemId = adj.orderItemId,
                    adjustmentType = OrderAdjustmentType.fromStorage(adj.adjustmentType),
                    calculationType = OrderAdjustmentCalculationType.fromStorage(adj.calculationType),
                    calculationValue = adj.calculationValue,
                    calculatedAmount = adj.calculatedAmount,
                    adjustmentDirection = OrderAdjustmentDirection.fromStorage(
                        adj.adjustmentDirection ?: OrderAdjustmentDirection.ADD.name
                    ),
                    serviceAdditionalFeeId = adj.serviceAdditionalFeeId,
                    feeCodeSnapshot = adj.feeCodeSnapshot,
                    feeNameSnapshot = adj.feeNameSnapshot,
                    calculationTypeSnapshot = adj.calculationTypeSnapshot,
                    calculationValueSnapshot = adj.calculationValueSnapshot,
                    calculationBaseAmountSnapshot = adj.calculationBaseAmountSnapshot,
                    reason = adj.reason,
                    approvedByUserId = adj.approvedByUserId,
                    createdByUserId = adj.createdByUserId,
                    createdAt = adj.createdAt
                )
            }
        )
    }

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
        @RepositoryOnlyOrderDaoWrite
        internal fun isAuthorizedWriteAccess(access: B10OrderDaoWriteAccess): Boolean =
            access === RepoWriteAccess
    }
}
