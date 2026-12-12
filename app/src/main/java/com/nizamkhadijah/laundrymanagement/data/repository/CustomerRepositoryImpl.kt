package com.nizamkhadijah.laundrymanagement.data.repository

import com.nizamkhadijah.laundrymanagement.data.local.dao.computeNextUpdatedAt
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.entity.AuditLogEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerFollowUpEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerNoteEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerPreferenceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.domain.customer.CustomerNormalizer
import com.nizamkhadijah.laundrymanagement.domain.customer.CustomerPreferenceValidator
import com.nizamkhadijah.laundrymanagement.domain.customer.FinishingPreferenceOption
import com.nizamkhadijah.laundrymanagement.domain.customer.FragrancePreferenceOption
import com.nizamkhadijah.laundrymanagement.domain.customer.OperationalCustomerPreferences
import com.nizamkhadijah.laundrymanagement.domain.customer.WashHandlingPreferenceOption
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.AuditActorType
import com.nizamkhadijah.laundrymanagement.domain.model.AuditEntityType
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.Customer
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerAssignableStaff
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerDetail
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerDetailResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerDuplicateCandidate
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerDuplicateCheckResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerFollowUp
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerFollowUpMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerFollowUpStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerFollowUpType
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerNote
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerNoteMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerNoteStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerNoteType
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerPage
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerPageResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerPreference
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerPreferenceDeleteResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerPreferenceMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerPreferenceValueType
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerStatusFilter
import com.nizamkhadijah.laundrymanagement.domain.model.DuplicateMatchReason
import com.nizamkhadijah.laundrymanagement.domain.model.OperationalPreferencesSaveResult
import com.nizamkhadijah.laundrymanagement.domain.model.PendingFollowUpListResult
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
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

class CustomerRepositoryImpl(
    private val database: AppDatabase,
    private val sessionStore: ProcessAuthSessionStore,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val utcTimeProvider: () -> Long = { System.currentTimeMillis() },
    private val uuidGenerator: () -> String = { UUID.randomUUID().toString() }
) : CustomerRepository {

    private val businessDao = database.businessDao()
    private val userDao = database.userDao()
    private val userPermissionDao = database.userPermissionDao()
    private val registeredDeviceDao = database.registeredDeviceDao()
    private val userSessionDao = database.userSessionDao()
    private val auditLogDao = database.auditLogDao()
    private val customerDao = database.customerDao()
    private val customerNoteDao = database.customerNoteDao()
    private val customerPreferenceDao = database.customerPreferenceDao()
    private val customerFollowUpDao = database.customerFollowUpDao()
    private val orderReferenceDao = database.orderReferenceDao()
    private val writeMutex = Mutex()

    override suspend fun listCustomers(
        query: String,
        statusFilter: CustomerStatusFilter,
        page: Int,
        pageSize: Int
    ): CustomerPageResult {
        if (page < 0 || pageSize <= 0 || pageSize > MAX_PAGE_SIZE) {
            return CustomerPageResult.DatabaseError("Parameter halaman pelanggan tidak valid.")
        }
        val lease = sessionStore.acquireMutationLease()
            ?: return CustomerPageResult.UnauthenticatedSession

        return try {
            val session = lease.session
            if (isInvalidSessionShape(session)) return CustomerPageResult.InvalidSession

            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                try {
                    when (
                        val execution = sessionStore.executeWithVerifiedLease(lease) {
                            database.runInTransaction(
                                Callable {
                                    val auth = validateAuthorizedCustomerActorSync(session)
                                    if (auth.rejection != null) {
                                        return@Callable when (auth.rejection) {
                                            AuthRejection.INVALID_SESSION -> CustomerPageResult.InvalidSession
                                            AuthRejection.PERMISSION_DENIED -> CustomerPageResult.PermissionDenied
                                        }
                                    }
                                    val businessId = auth.business!!.id
                                    val dbStatusFilter = when (statusFilter) {
                                        CustomerStatusFilter.ALL -> null
                                        CustomerStatusFilter.ACTIVE -> CustomerStatus.ACTIVE.name
                                        CustomerStatusFilter.ARCHIVED -> CustomerStatus.ARCHIVED.name
                                    }
                                    val offset = page * pageSize
                                    val fetchLimit = pageSize + 1
                                    val trimmedQuery = query.trim()
                                    val rows = if (trimmedQuery.isEmpty()) {
                                        customerDao.listPagedSync(
                                            businessId = businessId,
                                            statusFilter = dbStatusFilter,
                                            limit = fetchLimit,
                                            offset = offset
                                        )
                                    } else {
                                        val namePrefix = CustomerNormalizer.normalizeName(trimmedQuery)
                                        val nameUpper = CustomerNormalizer.prefixUpperBound(namePrefix)
                                        val phonePrefix = CustomerNormalizer.extractPhoneSearchPrefixOrNull(trimmedQuery)
                                        val phoneUpper = phonePrefix?.let { CustomerNormalizer.prefixUpperBound(it) }
                                        val numberPrefix = trimmedQuery.uppercase(Locale.ROOT)
                                        val numberUpper = CustomerNormalizer.prefixUpperBound(numberPrefix)
                                        customerDao.searchPagedSync(
                                            businessId = businessId,
                                            statusFilter = dbStatusFilter,
                                            namePrefix = namePrefix,
                                            nameUpperBound = nameUpper,
                                            phonePrefix = phonePrefix,
                                            phoneUpperBound = phoneUpper,
                                            numberPrefix = numberPrefix,
                                            numberUpperBound = numberUpper,
                                            limit = fetchLimit,
                                            offset = offset
                                        )
                                    }
                                    val totalCount = customerDao.countByBusinessSync(businessId)
                                    val hasMore = rows.size > pageSize
                                    val pageItems = rows.take(pageSize).map { it.toDomain() }
                                    CustomerPageResult.Success(
                                        CustomerPage(
                                            items = pageItems,
                                            page = page,
                                            pageSize = pageSize,
                                            hasMore = hasMore,
                                            totalInBusiness = totalCount
                                        )
                                    )
                                }
                            )
                        }
                    ) {
                        is LeaseExecutionResult.Executed -> execution.value
                        is LeaseExecutionResult.Invalidated -> when (execution.reason) {
                            SessionInvalidationReason.CLEARED -> CustomerPageResult.UnauthenticatedSession
                            SessionInvalidationReason.REPLACED -> CustomerPageResult.InvalidSession
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    CustomerPageResult.DatabaseError("Gagal memuat daftar pelanggan lokal.", e)
                }
            }
        } finally {
            lease.close()
        }
    }

    override suspend fun getCustomerDetail(
        customerId: String,
        includeArchivedNotes: Boolean
    ): CustomerDetailResult {
        val trimmedId = customerId.trim()
        if (trimmedId.isEmpty()) return CustomerDetailResult.NotFound

        val lease = sessionStore.acquireMutationLease()
            ?: return CustomerDetailResult.UnauthenticatedSession

        return try {
            val session = lease.session
            if (isInvalidSessionShape(session)) return CustomerDetailResult.InvalidSession

            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                try {
                    when (
                        val execution = sessionStore.executeWithVerifiedLease(lease) {
                            database.runInTransaction(
                                Callable {
                                    val auth = validateAuthorizedCustomerActorSync(session)
                                    if (auth.rejection != null) {
                                        return@Callable when (auth.rejection) {
                                            AuthRejection.INVALID_SESSION -> CustomerDetailResult.InvalidSession
                                            AuthRejection.PERMISSION_DENIED -> CustomerDetailResult.PermissionDenied
                                        }
                                    }
                                    val businessId = auth.business!!.id
                                    val entity = customerDao.getByIdSync(businessId, trimmedId)
                                        ?: return@Callable CustomerDetailResult.NotFound

                                    val notes = customerNoteDao.listByCustomerSync(
                                        businessId = businessId,
                                        customerId = trimmedId,
                                        includeArchived = if (includeArchivedNotes) 1 else 0,
                                        limit = DETAIL_CRM_LIMIT,
                                        offset = 0
                                    ).map { it.toDomain() }

                                    val preferences = customerPreferenceDao.listByCustomerSync(
                                        businessId = businessId,
                                        customerId = trimmedId
                                    ).map { it.toDomain() }

                                    val followUps = customerFollowUpDao.listByCustomerSync(
                                        businessId = businessId,
                                        customerId = trimmedId,
                                        limit = DETAIL_CRM_LIMIT,
                                        offset = 0
                                    ).map { it.toDomain() }

                                    val orderCount = orderReferenceDao.countOrdersForCustomerSync(
                                        businessId = businessId,
                                        customerId = trimmedId
                                    )

                                    val assignableStaff = userDao.getActiveUsersByBusinessSync(businessId)
                                        .mapNotNull { staff ->
                                            val role = runCatching { UserRole.fromStorage(staff.role) }.getOrNull()
                                                ?: return@mapNotNull null
                                            CustomerAssignableStaff(
                                                userId = staff.id,
                                                displayName = staff.displayName,
                                                role = role
                                            )
                                        }

                                    CustomerDetailResult.Success(
                                        CustomerDetail(
                                            customer = entity.toDomain(),
                                            notes = notes,
                                            preferences = preferences,
                                            followUps = followUps,
                                            orderCount = orderCount,
                                            canEditCreditLimit = auth.actorRole == UserRole.OWNER,
                                            assignableStaff = assignableStaff
                                        )
                                    )
                                }
                            )
                        }
                    ) {
                        is LeaseExecutionResult.Executed -> execution.value
                        is LeaseExecutionResult.Invalidated -> when (execution.reason) {
                            SessionInvalidationReason.CLEARED -> CustomerDetailResult.UnauthenticatedSession
                            SessionInvalidationReason.REPLACED -> CustomerDetailResult.InvalidSession
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    CustomerDetailResult.DatabaseError("Gagal memuat detail pelanggan.", e)
                }
            }
        } finally {
            lease.close()
        }
    }

    override suspend fun findDuplicateCandidates(
        name: String,
        phone: String?,
        excludeCustomerId: String?
    ): CustomerDuplicateCheckResult {
        val normalizedName = CustomerNormalizer.normalizeName(name)
        val phoneResult = CustomerNormalizer.normalizePhone(phone)
        val normalizedPhone = (phoneResult as? CustomerNormalizer.PhoneNormalizationResult.Valid)?.normalizedPhone
        if (normalizedName.isEmpty() && normalizedPhone == null) {
            return CustomerDuplicateCheckResult.Success(emptyList())
        }

        val lease = sessionStore.acquireMutationLease()
            ?: return CustomerDuplicateCheckResult.UnauthenticatedSession

        return try {
            val session = lease.session
            if (isInvalidSessionShape(session)) return CustomerDuplicateCheckResult.InvalidSession

            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                try {
                    when (
                        val execution = sessionStore.executeWithVerifiedLease(lease) {
                            database.runInTransaction(
                                Callable {
                                    val auth = validateAuthorizedCustomerActorSync(session)
                                    if (auth.rejection != null) {
                                        return@Callable when (auth.rejection) {
                                            AuthRejection.INVALID_SESSION -> CustomerDuplicateCheckResult.InvalidSession
                                            AuthRejection.PERMISSION_DENIED -> CustomerDuplicateCheckResult.PermissionDenied
                                        }
                                    }
                                    val candidates = findDuplicatesSync(
                                        businessId = auth.business!!.id,
                                        normalizedName = normalizedName,
                                        normalizedPhone = normalizedPhone,
                                        excludeCustomerId = excludeCustomerId?.trim()?.takeIf { it.isNotEmpty() }
                                    )
                                    CustomerDuplicateCheckResult.Success(candidates)
                                }
                            )
                        }
                    ) {
                        is LeaseExecutionResult.Executed -> execution.value
                        is LeaseExecutionResult.Invalidated -> when (execution.reason) {
                            SessionInvalidationReason.CLEARED -> CustomerDuplicateCheckResult.UnauthenticatedSession
                            SessionInvalidationReason.REPLACED -> CustomerDuplicateCheckResult.InvalidSession
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    CustomerDuplicateCheckResult.DatabaseError("Gagal memeriksa duplikat pelanggan.", e)
                }
            }
        } finally {
            lease.close()
        }
    }

    override suspend fun createCustomer(
        name: String,
        phone: String?,
        address: String?,
        notes: String?,
        creditLimitAmount: Long?,
        creditLimitReason: String?
    ): CustomerMutationResult {
        val displayName = name.trim().replace(WHITESPACE_RUN_REGEX, " ")
        val normalizedName = CustomerNormalizer.normalizeName(displayName)
        if (displayName.isEmpty() || normalizedName.isEmpty()) {
            return CustomerMutationResult.InvalidInput("Nama pelanggan wajib diisi.")
        }

        val phoneNorm = when (val res = CustomerNormalizer.normalizePhone(phone)) {
            is CustomerNormalizer.PhoneNormalizationResult.Valid -> res
            is CustomerNormalizer.PhoneNormalizationResult.Invalid -> {
                return CustomerMutationResult.InvalidInput(res.message)
            }
        }

        if (creditLimitAmount != null && creditLimitAmount < 0L) {
            return CustomerMutationResult.InvalidInput("Batas kredit tidak boleh negatif.")
        }
        val cleanAddress = address?.trim()?.takeIf { it.isNotEmpty() }
        val cleanNotes = notes?.trim()?.takeIf { it.isNotEmpty() }
        val cleanCreditReason = creditLimitReason?.trim()?.takeIf { it.isNotEmpty() }

        val lease = sessionStore.acquireMutationLease()
            ?: return CustomerMutationResult.UnauthenticatedSession

        return try {
            val session = lease.session
            if (isInvalidSessionShape(session)) return CustomerMutationResult.InvalidSession

            writeMutex.withLock {
                withContext(ioDispatcher) {
                    coroutineContext.ensureActive()
                    lease.invalidationReasonOrNull()?.let { return@withContext it.toCustomerMutationRejection() }

                    try {
                        val nowUtcMillis = utcTimeProvider()
                        coroutineContext.ensureActive()
                        when (
                            val execution = sessionStore.executeWithVerifiedLease(lease) {
                                database.runInTransaction(
                                    Callable {
                                        val auth = validateAuthorizedCustomerActorSync(session)
                                        if (auth.rejection != null) {
                                            return@Callable auth.rejection.toCustomerMutationResult()
                                        }
                                        val businessId = auth.business!!.id
                                        val actor = auth.actor!!

                                        if (creditLimitAmount != 0L) {
                                            if (auth.actorRole != UserRole.OWNER) {
                                                return@Callable CustomerMutationResult.OwnerRequiredForCreditLimit
                                            }
                                            if (cleanCreditReason == null) {
                                                return@Callable CustomerMutationResult.ReasonRequired
                                            }
                                        }

                                        val duplicateWarnings = findDuplicatesSync(
                                            businessId = businessId,
                                            normalizedName = normalizedName,
                                            normalizedPhone = phoneNorm.normalizedPhone,
                                            excludeCustomerId = null
                                        )

                                        val customerNumber = allocateNextCustomerNumberSync(businessId)
                                        val entity = CustomerEntity(
                                            id = uuidGenerator(),
                                            businessId = businessId,
                                            customerNumber = customerNumber,
                                            name = displayName,
                                            normalizedName = normalizedName,
                                            phone = phoneNorm.displayPhone,
                                            normalizedPhone = phoneNorm.normalizedPhone,
                                            address = cleanAddress,
                                            notes = cleanNotes,
                                            status = CustomerStatus.ACTIVE.name,
                                            creditLimitAmount = creditLimitAmount,
                                            createdAt = nowUtcMillis,
                                            updatedAt = nowUtcMillis
                                        )
                                        customerDao.insertSync(entity)

                                        auditLogDao.insertSync(
                                            AuditLogEntity(
                                                id = uuidGenerator(),
                                                businessId = businessId,
                                                actorUserId = actor.id,
                                                actorType = AuditActorType.USER.name,
                                                action = AuditAction.CUSTOMER_CREATED,
                                                entityType = AuditEntityType.CUSTOMER,
                                                entityId = entity.id,
                                                beforeData = null,
                                                afterData = AuditPayloadSerializer.serializeForAction(
                                                    action = AuditAction.CUSTOMER_CREATED,
                                                    fields = mapOf(
                                                        "customer_number" to entity.customerNumber,
                                                        "name" to entity.name,
                                                        "normalized_name" to entity.normalizedName,
                                                        "phone" to entity.phone,
                                                        "normalized_phone" to entity.normalizedPhone,
                                                        "address" to entity.address,
                                                        "notes" to entity.notes,
                                                        "status" to entity.status,
                                                        "credit_limit_amount" to entity.creditLimitAmount
                                                    )
                                                ),
                                                reason = cleanCreditReason,
                                                deviceId = resolveValidatedDeviceIdSync(businessId, session),
                                                correlationId = null,
                                                createdAt = nowUtcMillis
                                            )
                                        )

                                        CustomerMutationResult.Success(
                                            customer = entity.toDomain(),
                                            duplicateWarnings = duplicateWarnings
                                        )
                                    }
                                )
                            }
                        ) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> execution.reason.toCustomerMutationRejection()
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        CustomerMutationResult.DatabaseError("Gagal menyimpan pelanggan baru.", e)
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    override suspend fun updateCustomer(
        customerId: String,
        name: String,
        phone: String?,
        address: String?,
        notes: String?
    ): CustomerMutationResult {
        val trimmedId = customerId.trim()
        if (trimmedId.isEmpty()) return CustomerMutationResult.NotFound

        val displayName = name.trim().replace(WHITESPACE_RUN_REGEX, " ")
        val normalizedName = CustomerNormalizer.normalizeName(displayName)
        if (displayName.isEmpty() || normalizedName.isEmpty()) {
            return CustomerMutationResult.InvalidInput("Nama pelanggan wajib diisi.")
        }

        val phoneNorm = when (val res = CustomerNormalizer.normalizePhone(phone)) {
            is CustomerNormalizer.PhoneNormalizationResult.Valid -> res
            is CustomerNormalizer.PhoneNormalizationResult.Invalid -> {
                return CustomerMutationResult.InvalidInput(res.message)
            }
        }
        val cleanAddress = address?.trim()?.takeIf { it.isNotEmpty() }
        val cleanNotes = notes?.trim()?.takeIf { it.isNotEmpty() }

        val lease = sessionStore.acquireMutationLease()
            ?: return CustomerMutationResult.UnauthenticatedSession

        return try {
            val session = lease.session
            if (isInvalidSessionShape(session)) return CustomerMutationResult.InvalidSession

            writeMutex.withLock {
                withContext(ioDispatcher) {
                    coroutineContext.ensureActive()
                    lease.invalidationReasonOrNull()?.let { return@withContext it.toCustomerMutationRejection() }

                    try {
                        val nowUtcMillis = utcTimeProvider()
                        coroutineContext.ensureActive()
                        when (
                            val execution = sessionStore.executeWithVerifiedLease(lease) {
                                database.runInTransaction(
                                    Callable {
                                        val auth = validateAuthorizedCustomerActorSync(session)
                                        if (auth.rejection != null) {
                                            return@Callable auth.rejection.toCustomerMutationResult()
                                        }
                                        val businessId = auth.business!!.id
                                        val actor = auth.actor!!
                                        val existing = customerDao.getByIdSync(businessId, trimmedId)
                                            ?: return@Callable CustomerMutationResult.NotFound

                                        val duplicateWarnings = findDuplicatesSync(
                                            businessId = businessId,
                                            normalizedName = normalizedName,
                                            normalizedPhone = phoneNorm.normalizedPhone,
                                            excludeCustomerId = existing.id
                                        )

                                        val updated = existing.copy(
                                            name = displayName,
                                            normalizedName = normalizedName,
                                            phone = phoneNorm.displayPhone,
                                            normalizedPhone = phoneNorm.normalizedPhone,
                                            address = cleanAddress,
                                            notes = cleanNotes,
                                            updatedAt = computeNextUpdatedAt(existing.updatedAt, nowUtcMillis)
                                        )
                                        customerDao.updateSync(updated)

                                        auditLogDao.insertSync(
                                            AuditLogEntity(
                                                id = uuidGenerator(),
                                                businessId = businessId,
                                                actorUserId = actor.id,
                                                actorType = AuditActorType.USER.name,
                                                action = AuditAction.CUSTOMER_UPDATED,
                                                entityType = AuditEntityType.CUSTOMER,
                                                entityId = updated.id,
                                                beforeData = AuditPayloadSerializer.serializeForAction(
                                                    action = AuditAction.CUSTOMER_UPDATED,
                                                    fields = mapOf(
                                                        "name" to existing.name,
                                                        "normalized_name" to existing.normalizedName,
                                                        "phone" to existing.phone,
                                                        "normalized_phone" to existing.normalizedPhone,
                                                        "address" to existing.address,
                                                        "notes" to existing.notes
                                                    )
                                                ),
                                                afterData = AuditPayloadSerializer.serializeForAction(
                                                    action = AuditAction.CUSTOMER_UPDATED,
                                                    fields = mapOf(
                                                        "name" to updated.name,
                                                        "normalized_name" to updated.normalizedName,
                                                        "phone" to updated.phone,
                                                        "normalized_phone" to updated.normalizedPhone,
                                                        "address" to updated.address,
                                                        "notes" to updated.notes
                                                    )
                                                ),
                                                reason = null,
                                                deviceId = resolveValidatedDeviceIdSync(businessId, session),
                                                correlationId = null,
                                                createdAt = nowUtcMillis
                                            )
                                        )

                                        CustomerMutationResult.Success(
                                            customer = updated.toDomain(),
                                            duplicateWarnings = duplicateWarnings
                                        )
                                    }
                                )
                            }
                        ) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> execution.reason.toCustomerMutationRejection()
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        CustomerMutationResult.DatabaseError("Gagal memperbarui data pelanggan.", e)
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    override suspend fun archiveCustomer(customerId: String, reason: String?): CustomerMutationResult {
        return updateCustomerStatus(
            customerId = customerId,
            targetStatus = CustomerStatus.ARCHIVED,
            action = AuditAction.CUSTOMER_ARCHIVED,
            reason = reason
        )
    }

    override suspend fun reactivateCustomer(customerId: String, reason: String?): CustomerMutationResult {
        return updateCustomerStatus(
            customerId = customerId,
            targetStatus = CustomerStatus.ACTIVE,
            action = AuditAction.CUSTOMER_REACTIVATED,
            reason = reason
        )
    }

    private suspend fun updateCustomerStatus(
        customerId: String,
        targetStatus: CustomerStatus,
        action: String,
        reason: String?
    ): CustomerMutationResult {
        val trimmedId = customerId.trim()
        if (trimmedId.isEmpty()) return CustomerMutationResult.NotFound
        val cleanReason = reason?.trim()?.takeIf { it.isNotEmpty() }

        val lease = sessionStore.acquireMutationLease()
            ?: return CustomerMutationResult.UnauthenticatedSession

        return try {
            val session = lease.session
            if (isInvalidSessionShape(session)) return CustomerMutationResult.InvalidSession

            writeMutex.withLock {
                withContext(ioDispatcher) {
                    coroutineContext.ensureActive()
                    lease.invalidationReasonOrNull()?.let { return@withContext it.toCustomerMutationRejection() }

                    try {
                        val nowUtcMillis = utcTimeProvider()
                        coroutineContext.ensureActive()
                        when (
                            val execution = sessionStore.executeWithVerifiedLease(lease) {
                                database.runInTransaction(
                                    Callable {
                                        val auth = validateAuthorizedCustomerActorSync(session)
                                        if (auth.rejection != null) {
                                            return@Callable auth.rejection.toCustomerMutationResult()
                                        }
                                        val businessId = auth.business!!.id
                                        val actor = auth.actor!!
                                        val existing = customerDao.getByIdSync(businessId, trimmedId)
                                            ?: return@Callable CustomerMutationResult.NotFound

                                        if (existing.status == targetStatus.name) {
                                            return@Callable CustomerMutationResult.Success(existing.toDomain())
                                        }

                                        val updated = existing.copy(
                                            status = targetStatus.name,
                                            updatedAt = computeNextUpdatedAt(existing.updatedAt, nowUtcMillis)
                                        )
                                        customerDao.updateSync(updated)

                                        auditLogDao.insertSync(
                                            AuditLogEntity(
                                                id = uuidGenerator(),
                                                businessId = businessId,
                                                actorUserId = actor.id,
                                                actorType = AuditActorType.USER.name,
                                                action = action,
                                                entityType = AuditEntityType.CUSTOMER,
                                                entityId = updated.id,
                                                beforeData = AuditPayloadSerializer.serializeForAction(
                                                    action = action,
                                                    fields = mapOf("status" to existing.status)
                                                ),
                                                afterData = AuditPayloadSerializer.serializeForAction(
                                                    action = action,
                                                    fields = mapOf("status" to updated.status)
                                                ),
                                                reason = cleanReason,
                                                deviceId = resolveValidatedDeviceIdSync(businessId, session),
                                                correlationId = null,
                                                createdAt = nowUtcMillis
                                            )
                                        )

                                        CustomerMutationResult.Success(updated.toDomain())
                                    }
                                )
                            }
                        ) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> execution.reason.toCustomerMutationRejection()
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        CustomerMutationResult.DatabaseError("Gagal mengubah status pelanggan.", e)
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    override suspend fun updateCreditLimit(
        customerId: String,
        newCreditLimitAmount: Long?,
        reason: String
    ): CustomerMutationResult {
        val trimmedId = customerId.trim()
        if (trimmedId.isEmpty()) return CustomerMutationResult.NotFound

        if (newCreditLimitAmount != null && newCreditLimitAmount < 0L) {
            return CustomerMutationResult.InvalidInput("Batas kredit tidak boleh negatif.")
        }
        val cleanReason = reason.trim()
        if (cleanReason.isEmpty()) {
            return CustomerMutationResult.ReasonRequired
        }

        val lease = sessionStore.acquireMutationLease()
            ?: return CustomerMutationResult.UnauthenticatedSession

        return try {
            val session = lease.session
            if (isInvalidSessionShape(session)) return CustomerMutationResult.InvalidSession

            writeMutex.withLock {
                withContext(ioDispatcher) {
                    coroutineContext.ensureActive()
                    lease.invalidationReasonOrNull()?.let { return@withContext it.toCustomerMutationRejection() }

                    try {
                        val nowUtcMillis = utcTimeProvider()
                        coroutineContext.ensureActive()
                        when (
                            val execution = sessionStore.executeWithVerifiedLease(lease) {
                                database.runInTransaction(
                                    Callable {
                                        val auth = validateAuthorizedCustomerActorSync(session)
                                        if (auth.rejection != null) {
                                            return@Callable auth.rejection.toCustomerMutationResult()
                                        }
                                        if (auth.actorRole != UserRole.OWNER) {
                                            return@Callable CustomerMutationResult.OwnerRequiredForCreditLimit
                                        }

                                        val businessId = auth.business!!.id
                                        val actor = auth.actor!!
                                        val existing = customerDao.getByIdSync(businessId, trimmedId)
                                            ?: return@Callable CustomerMutationResult.NotFound

                                        val updated = existing.copy(
                                            creditLimitAmount = newCreditLimitAmount,
                                            updatedAt = computeNextUpdatedAt(existing.updatedAt, nowUtcMillis)
                                        )
                                        customerDao.updateSync(updated)

                                        auditLogDao.insertSync(
                                            AuditLogEntity(
                                                id = uuidGenerator(),
                                                businessId = businessId,
                                                actorUserId = actor.id,
                                                actorType = AuditActorType.USER.name,
                                                action = AuditAction.CUSTOMER_CREDIT_LIMIT_UPDATED,
                                                entityType = AuditEntityType.CUSTOMER,
                                                entityId = updated.id,
                                                beforeData = AuditPayloadSerializer.serializeForAction(
                                                    action = AuditAction.CUSTOMER_CREDIT_LIMIT_UPDATED,
                                                    fields = mapOf("credit_limit_amount" to existing.creditLimitAmount)
                                                ),
                                                afterData = AuditPayloadSerializer.serializeForAction(
                                                    action = AuditAction.CUSTOMER_CREDIT_LIMIT_UPDATED,
                                                    fields = mapOf("credit_limit_amount" to updated.creditLimitAmount)
                                                ),
                                                reason = cleanReason,
                                                deviceId = resolveValidatedDeviceIdSync(businessId, session),
                                                correlationId = null,
                                                createdAt = nowUtcMillis
                                            )
                                        )

                                        CustomerMutationResult.Success(updated.toDomain())
                                    }
                                )
                            }
                        ) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> execution.reason.toCustomerMutationRejection()
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        CustomerMutationResult.DatabaseError("Gagal memperbarui batas kredit pelanggan.", e)
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    override suspend fun addNote(
        customerId: String,
        noteType: CustomerNoteType,
        content: String
    ): CustomerNoteMutationResult {
        val trimmedCustomerId = customerId.trim()
        if (trimmedCustomerId.isEmpty()) return CustomerNoteMutationResult.NotFound
        val trimmedContent = content.trim()
        if (trimmedContent.isEmpty()) {
            return CustomerNoteMutationResult.InvalidInput("Isi catatan pelanggan wajib diisi.")
        }

        val lease = sessionStore.acquireMutationLease()
            ?: return CustomerNoteMutationResult.UnauthenticatedSession

        return try {
            val session = lease.session
            if (isInvalidSessionShape(session)) return CustomerNoteMutationResult.InvalidSession

            writeMutex.withLock {
                withContext(ioDispatcher) {
                    coroutineContext.ensureActive()
                    lease.invalidationReasonOrNull()?.let { return@withContext it.toNoteMutationRejection() }

                    try {
                        val nowUtcMillis = utcTimeProvider()
                        coroutineContext.ensureActive()
                        when (
                            val execution = sessionStore.executeWithVerifiedLease(lease) {
                                database.runInTransaction(
                                    Callable {
                                        val auth = validateAuthorizedCustomerActorSync(session)
                                        if (auth.rejection != null) {
                                            return@Callable auth.rejection.toNoteMutationResult()
                                        }
                                        val businessId = auth.business!!.id
                                        val actor = auth.actor!!
                                        customerDao.getByIdSync(businessId, trimmedCustomerId)
                                            ?: return@Callable CustomerNoteMutationResult.NotFound

                                        val entity = CustomerNoteEntity(
                                            id = uuidGenerator(),
                                            businessId = businessId,
                                            customerId = trimmedCustomerId,
                                            noteType = noteType.name,
                                            content = trimmedContent,
                                            createdByUserId = actor.id,
                                            createdAt = nowUtcMillis,
                                            updatedAt = nowUtcMillis,
                                            status = CustomerNoteStatus.ACTIVE.name
                                        )
                                        customerNoteDao.insertSync(entity)

                                        auditLogDao.insertSync(
                                            AuditLogEntity(
                                                id = uuidGenerator(),
                                                businessId = businessId,
                                                actorUserId = actor.id,
                                                actorType = AuditActorType.USER.name,
                                                action = AuditAction.CUSTOMER_NOTE_CREATED,
                                                entityType = AuditEntityType.CUSTOMER_NOTE,
                                                entityId = entity.id,
                                                beforeData = null,
                                                afterData = AuditPayloadSerializer.serializeForAction(
                                                    action = AuditAction.CUSTOMER_NOTE_CREATED,
                                                    fields = mapOf(
                                                        "customer_id" to entity.customerId,
                                                        "note_type" to entity.noteType,
                                                        "content" to entity.content,
                                                        "status" to entity.status,
                                                        "created_by_user_id" to entity.createdByUserId
                                                    )
                                                ),
                                                reason = null,
                                                deviceId = resolveValidatedDeviceIdSync(businessId, session),
                                                correlationId = null,
                                                createdAt = nowUtcMillis
                                            )
                                        )

                                        CustomerNoteMutationResult.Success(entity.toDomain())
                                    }
                                )
                            }
                        ) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> execution.reason.toNoteMutationRejection()
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        CustomerNoteMutationResult.DatabaseError("Gagal menambahkan catatan pelanggan.", e)
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    override suspend fun updateNote(
        noteId: String,
        noteType: CustomerNoteType,
        content: String
    ): CustomerNoteMutationResult {
        val trimmedNoteId = noteId.trim()
        if (trimmedNoteId.isEmpty()) return CustomerNoteMutationResult.NotFound
        val trimmedContent = content.trim()
        if (trimmedContent.isEmpty()) {
            return CustomerNoteMutationResult.InvalidInput("Isi catatan pelanggan wajib diisi.")
        }

        val lease = sessionStore.acquireMutationLease()
            ?: return CustomerNoteMutationResult.UnauthenticatedSession

        return try {
            val session = lease.session
            if (isInvalidSessionShape(session)) return CustomerNoteMutationResult.InvalidSession

            writeMutex.withLock {
                withContext(ioDispatcher) {
                    coroutineContext.ensureActive()
                    lease.invalidationReasonOrNull()?.let { return@withContext it.toNoteMutationRejection() }

                    try {
                        val nowUtcMillis = utcTimeProvider()
                        coroutineContext.ensureActive()
                        when (
                            val execution = sessionStore.executeWithVerifiedLease(lease) {
                                database.runInTransaction(
                                    Callable {
                                        val auth = validateAuthorizedCustomerActorSync(session)
                                        if (auth.rejection != null) {
                                            return@Callable auth.rejection.toNoteMutationResult()
                                        }
                                        val businessId = auth.business!!.id
                                        val actor = auth.actor!!
                                        val existing = customerNoteDao.getByIdSync(businessId, trimmedNoteId)
                                            ?: return@Callable CustomerNoteMutationResult.NotFound

                                        val updated = existing.copy(
                                            noteType = noteType.name,
                                            content = trimmedContent,
                                            updatedAt = computeNextUpdatedAt(existing.updatedAt, nowUtcMillis)
                                        )
                                        customerNoteDao.updateSync(updated)

                                        auditLogDao.insertSync(
                                            AuditLogEntity(
                                                id = uuidGenerator(),
                                                businessId = businessId,
                                                actorUserId = actor.id,
                                                actorType = AuditActorType.USER.name,
                                                action = AuditAction.CUSTOMER_NOTE_UPDATED,
                                                entityType = AuditEntityType.CUSTOMER_NOTE,
                                                entityId = updated.id,
                                                beforeData = AuditPayloadSerializer.serializeForAction(
                                                    action = AuditAction.CUSTOMER_NOTE_UPDATED,
                                                    fields = mapOf(
                                                        "note_type" to existing.noteType,
                                                        "content" to existing.content,
                                                        "status" to existing.status
                                                    )
                                                ),
                                                afterData = AuditPayloadSerializer.serializeForAction(
                                                    action = AuditAction.CUSTOMER_NOTE_UPDATED,
                                                    fields = mapOf(
                                                        "note_type" to updated.noteType,
                                                        "content" to updated.content,
                                                        "status" to updated.status
                                                    )
                                                ),
                                                reason = null,
                                                deviceId = resolveValidatedDeviceIdSync(businessId, session),
                                                correlationId = null,
                                                createdAt = nowUtcMillis
                                            )
                                        )

                                        CustomerNoteMutationResult.Success(updated.toDomain())
                                    }
                                )
                            }
                        ) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> execution.reason.toNoteMutationRejection()
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        CustomerNoteMutationResult.DatabaseError("Gagal memperbarui catatan pelanggan.", e)
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    override suspend fun archiveNote(noteId: String): CustomerNoteMutationResult {
        val trimmedNoteId = noteId.trim()
        if (trimmedNoteId.isEmpty()) return CustomerNoteMutationResult.NotFound

        val lease = sessionStore.acquireMutationLease()
            ?: return CustomerNoteMutationResult.UnauthenticatedSession

        return try {
            val session = lease.session
            if (isInvalidSessionShape(session)) return CustomerNoteMutationResult.InvalidSession

            writeMutex.withLock {
                withContext(ioDispatcher) {
                    coroutineContext.ensureActive()
                    lease.invalidationReasonOrNull()?.let { return@withContext it.toNoteMutationRejection() }

                    try {
                        val nowUtcMillis = utcTimeProvider()
                        coroutineContext.ensureActive()
                        when (
                            val execution = sessionStore.executeWithVerifiedLease(lease) {
                                database.runInTransaction(
                                    Callable {
                                        val auth = validateAuthorizedCustomerActorSync(session)
                                        if (auth.rejection != null) {
                                            return@Callable auth.rejection.toNoteMutationResult()
                                        }
                                        val businessId = auth.business!!.id
                                        val actor = auth.actor!!
                                        val existing = customerNoteDao.getByIdSync(businessId, trimmedNoteId)
                                            ?: return@Callable CustomerNoteMutationResult.NotFound
                                        if (existing.status == CustomerNoteStatus.ARCHIVED.name) {
                                            return@Callable CustomerNoteMutationResult.Success(existing.toDomain())
                                        }

                                        val updated = existing.copy(
                                            status = CustomerNoteStatus.ARCHIVED.name,
                                            updatedAt = computeNextUpdatedAt(existing.updatedAt, nowUtcMillis)
                                        )
                                        customerNoteDao.updateSync(updated)

                                        auditLogDao.insertSync(
                                            AuditLogEntity(
                                                id = uuidGenerator(),
                                                businessId = businessId,
                                                actorUserId = actor.id,
                                                actorType = AuditActorType.USER.name,
                                                action = AuditAction.CUSTOMER_NOTE_ARCHIVED,
                                                entityType = AuditEntityType.CUSTOMER_NOTE,
                                                entityId = updated.id,
                                                beforeData = AuditPayloadSerializer.serializeForAction(
                                                    action = AuditAction.CUSTOMER_NOTE_ARCHIVED,
                                                    fields = mapOf("status" to existing.status)
                                                ),
                                                afterData = AuditPayloadSerializer.serializeForAction(
                                                    action = AuditAction.CUSTOMER_NOTE_ARCHIVED,
                                                    fields = mapOf("status" to updated.status)
                                                ),
                                                reason = null,
                                                deviceId = resolveValidatedDeviceIdSync(businessId, session),
                                                correlationId = null,
                                                createdAt = nowUtcMillis
                                            )
                                        )

                                        CustomerNoteMutationResult.Success(updated.toDomain())
                                    }
                                )
                            }
                        ) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> execution.reason.toNoteMutationRejection()
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        CustomerNoteMutationResult.DatabaseError("Gagal mengarsipkan catatan pelanggan.", e)
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    override suspend fun deleteNote(noteId: String): CustomerNoteMutationResult {
        val trimmedNoteId = noteId.trim()
        if (trimmedNoteId.isEmpty()) return CustomerNoteMutationResult.NotFound

        val lease = sessionStore.acquireMutationLease()
            ?: return CustomerNoteMutationResult.UnauthenticatedSession

        return try {
            val session = lease.session
            if (isInvalidSessionShape(session)) return CustomerNoteMutationResult.InvalidSession

            writeMutex.withLock {
                withContext(ioDispatcher) {
                    coroutineContext.ensureActive()
                    lease.invalidationReasonOrNull()?.let { return@withContext it.toNoteMutationRejection() }

                    try {
                        val nowUtcMillis = utcTimeProvider()
                        coroutineContext.ensureActive()
                        when (
                            val execution = sessionStore.executeWithVerifiedLease(lease) {
                                database.runInTransaction(
                                    Callable {
                                        val auth = validateAuthorizedCustomerActorSync(session)
                                        if (auth.rejection != null) {
                                            return@Callable auth.rejection.toNoteMutationResult()
                                        }
                                        val businessId = auth.business!!.id
                                        val actor = auth.actor!!
                                        val existing = customerNoteDao.getByIdSync(businessId, trimmedNoteId)
                                            ?: return@Callable CustomerNoteMutationResult.NotFound

                                        val snapshotBefore = mapOf(
                                            "id" to existing.id,
                                            "business_id" to existing.businessId,
                                            "customer_id" to existing.customerId,
                                            "note_type" to existing.noteType,
                                            "content" to existing.content,
                                            "created_by_user_id" to existing.createdByUserId,
                                            "created_at" to existing.createdAt,
                                            "updated_at" to existing.updatedAt,
                                            "status" to existing.status
                                        )

                                        auditLogDao.insertSync(
                                            AuditLogEntity(
                                                id = uuidGenerator(),
                                                businessId = businessId,
                                                actorUserId = actor.id,
                                                actorType = AuditActorType.USER.name,
                                                action = AuditAction.CUSTOMER_NOTE_DELETED,
                                                entityType = AuditEntityType.CUSTOMER_NOTE,
                                                entityId = existing.id,
                                                beforeData = AuditPayloadSerializer.serializeForAction(
                                                    action = AuditAction.CUSTOMER_NOTE_DELETED,
                                                    fields = snapshotBefore
                                                ),
                                                afterData = null,
                                                reason = null,
                                                deviceId = resolveValidatedDeviceIdSync(businessId, session),
                                                correlationId = null,
                                                createdAt = nowUtcMillis
                                            )
                                        )

                                        val deletedCount = customerNoteDao.deleteByIdSync(businessId, trimmedNoteId)
                                        if (deletedCount != 1) {
                                            throw IllegalStateException("Gagal menghapus catatan pelanggan (jumlah baris terhapus: $deletedCount).")
                                        }

                                        CustomerNoteMutationResult.Success(existing.toDomain())
                                    }
                                )
                            }
                        ) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> execution.reason.toNoteMutationRejection()
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        CustomerNoteMutationResult.DatabaseError("Gagal menghapus catatan pelanggan.", e)
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    override suspend fun upsertPreference(
        customerId: String,
        key: String,
        rawValue: String,
        valueType: CustomerPreferenceValueType
    ): CustomerPreferenceMutationResult {
        val trimmedCustomerId = customerId.trim()
        if (trimmedCustomerId.isEmpty()) return CustomerPreferenceMutationResult.NotFound

        val validated = when (
            val res = CustomerPreferenceValidator.validateAndCanonicalize(key, rawValue, valueType)
        ) {
            is CustomerPreferenceValidator.ValidationResult.Valid -> res
            is CustomerPreferenceValidator.ValidationResult.Invalid -> {
                return CustomerPreferenceMutationResult.InvalidInput(res.message)
            }
        }

        val lease = sessionStore.acquireMutationLease()
            ?: return CustomerPreferenceMutationResult.UnauthenticatedSession

        return try {
            val session = lease.session
            if (isInvalidSessionShape(session)) return CustomerPreferenceMutationResult.InvalidSession

            writeMutex.withLock {
                withContext(ioDispatcher) {
                    coroutineContext.ensureActive()
                    lease.invalidationReasonOrNull()?.let { return@withContext it.toPreferenceMutationRejection() }

                    try {
                        val nowUtcMillis = utcTimeProvider()
                        coroutineContext.ensureActive()
                        when (
                            val execution = sessionStore.executeWithVerifiedLease(lease) {
                                database.runInTransaction(
                                    Callable {
                                        val auth = validateAuthorizedCustomerActorSync(session)
                                        if (auth.rejection != null) {
                                            return@Callable auth.rejection.toPreferenceMutationResult()
                                        }
                                        val businessId = auth.business!!.id
                                        val actor = auth.actor!!
                                        customerDao.getByIdSync(businessId, trimmedCustomerId)
                                            ?: return@Callable CustomerPreferenceMutationResult.NotFound

                                        val existingList = customerPreferenceDao.listByCustomerSync(
                                            businessId = businessId,
                                            customerId = trimmedCustomerId
                                        )
                                        val existing = existingList.firstOrNull {
                                            it.preferenceKey == validated.normalizedKey
                                        } ?: existingList.firstOrNull {
                                            it.preferenceKey.trim().equals(validated.normalizedKey, ignoreCase = true)
                                        }

                                        val saved = if (existing == null) {
                                            CustomerPreferenceEntity(
                                                id = uuidGenerator(),
                                                businessId = businessId,
                                                customerId = trimmedCustomerId,
                                                preferenceKey = validated.normalizedKey,
                                                preferenceValue = validated.canonicalValue,
                                                valueType = validated.valueType.name,
                                                updatedByUserId = actor.id,
                                                updatedAt = nowUtcMillis
                                            ).also { customerPreferenceDao.insertSync(it) }
                                        } else {
                                            existing.copy(
                                                preferenceKey = validated.normalizedKey,
                                                preferenceValue = validated.canonicalValue,
                                                valueType = validated.valueType.name,
                                                updatedByUserId = actor.id,
                                                updatedAt = computeNextUpdatedAt(existing.updatedAt, nowUtcMillis)
                                            ).also { customerPreferenceDao.updateSync(it) }
                                        }

                                        auditLogDao.insertSync(
                                            AuditLogEntity(
                                                id = uuidGenerator(),
                                                businessId = businessId,
                                                actorUserId = actor.id,
                                                actorType = AuditActorType.USER.name,
                                                action = AuditAction.CUSTOMER_PREFERENCE_UPSERTED,
                                                entityType = AuditEntityType.CUSTOMER_PREFERENCE,
                                                entityId = saved.id,
                                                beforeData = existing?.let {
                                                    AuditPayloadSerializer.serializeForAction(
                                                        action = AuditAction.CUSTOMER_PREFERENCE_UPSERTED,
                                                        fields = mapOf(
                                                            "customer_id" to it.customerId,
                                                            "preference_key" to it.preferenceKey,
                                                            "preference_value" to it.preferenceValue,
                                                            "value_type" to it.valueType
                                                        )
                                                    )
                                                },
                                                afterData = AuditPayloadSerializer.serializeForAction(
                                                    action = AuditAction.CUSTOMER_PREFERENCE_UPSERTED,
                                                    fields = mapOf(
                                                        "customer_id" to saved.customerId,
                                                        "preference_key" to saved.preferenceKey,
                                                        "preference_value" to saved.preferenceValue,
                                                        "value_type" to saved.valueType
                                                    )
                                                ),
                                                reason = null,
                                                deviceId = resolveValidatedDeviceIdSync(businessId, session),
                                                correlationId = null,
                                                createdAt = nowUtcMillis
                                            )
                                        )

                                        CustomerPreferenceMutationResult.Success(saved.toDomain())
                                    }
                                )
                            }
                        ) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> execution.reason.toPreferenceMutationRejection()
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        CustomerPreferenceMutationResult.DatabaseError("Gagal menyimpan preferensi pelanggan.", e)
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    override suspend fun saveOperationalPreferences(
        customerId: String,
        aroma: FragrancePreferenceOption?,
        washHandlings: Set<WashHandlingPreferenceOption>,
        finishing: FinishingPreferenceOption?,
        specialNotes: String
    ): OperationalPreferencesSaveResult {
        val trimmedCustomerId = customerId.trim()
        if (trimmedCustomerId.isEmpty()) return OperationalPreferencesSaveResult.NotFound

        val desiredTargets = linkedMapOf<String, CustomerPreferenceValidator.ValidationResult.Valid?>()
        val rawTargets = listOf(
            OperationalCustomerPreferences.KEY_AROMA_PARFUM to aroma?.let {
                CustomerPreferenceValueType.STRING to it.labelId
            },
            OperationalCustomerPreferences.KEY_PENANGANAN_CUCIAN to washHandlings.takeIf { it.isNotEmpty() }?.let {
                CustomerPreferenceValueType.JSON to OperationalCustomerPreferences.serializeWashHandlings(it)
            },
            OperationalCustomerPreferences.KEY_FINISHING to finishing?.let {
                CustomerPreferenceValueType.STRING to it.labelId
            },
            OperationalCustomerPreferences.KEY_CATATAN_KHUSUS to specialNotes.trim().takeIf { it.isNotEmpty() }?.let {
                CustomerPreferenceValueType.STRING to it
            }
        )

        for ((canonicalKey, pair) in rawTargets) {
            if (pair == null) {
                desiredTargets[canonicalKey] = null
            } else {
                when (val validation = CustomerPreferenceValidator.validateAndCanonicalize(canonicalKey, pair.second, pair.first)) {
                    is CustomerPreferenceValidator.ValidationResult.Valid -> desiredTargets[canonicalKey] = validation
                    is CustomerPreferenceValidator.ValidationResult.Invalid -> {
                        return OperationalPreferencesSaveResult.InvalidInput(validation.message)
                    }
                }
            }
        }

        val lease = sessionStore.acquireMutationLease()
            ?: return OperationalPreferencesSaveResult.UnauthenticatedSession

        return try {
            val session = lease.session
            if (isInvalidSessionShape(session)) return OperationalPreferencesSaveResult.InvalidSession

            writeMutex.withLock {
                withContext(ioDispatcher) {
                    coroutineContext.ensureActive()
                    lease.invalidationReasonOrNull()?.let { reason ->
                        return@withContext when (reason) {
                            SessionInvalidationReason.CLEARED -> OperationalPreferencesSaveResult.UnauthenticatedSession
                            SessionInvalidationReason.REPLACED -> OperationalPreferencesSaveResult.InvalidSession
                        }
                    }

                    try {
                        val nowUtcMillis = utcTimeProvider()
                        coroutineContext.ensureActive()
                        when (
                            val execution = sessionStore.executeWithVerifiedLease(lease) {
                                database.runInTransaction(
                                    Callable {
                                        val auth = validateAuthorizedCustomerActorSync(session)
                                        if (auth.rejection != null) {
                                            return@Callable when (auth.rejection) {
                                                AuthRejection.INVALID_SESSION -> OperationalPreferencesSaveResult.InvalidSession
                                                AuthRejection.PERMISSION_DENIED -> OperationalPreferencesSaveResult.PermissionDenied
                                            }
                                        }
                                        val businessId = auth.business!!.id
                                        val actor = auth.actor!!
                                        customerDao.getByIdSync(businessId, trimmedCustomerId)
                                            ?: return@Callable OperationalPreferencesSaveResult.NotFound

                                        val existingRows = customerPreferenceDao.listByCustomerSync(
                                            businessId = businessId,
                                            customerId = trimmedCustomerId
                                        )
                                        val deviceId = resolveValidatedDeviceIdSync(businessId, session)
                                        val savedPreferences = mutableListOf<CustomerPreference>()

                                        for ((canonicalKey, validatedTarget) in desiredTargets) {
                                            val existing = existingRows.firstOrNull {
                                                it.preferenceKey == canonicalKey
                                            } ?: existingRows.firstOrNull {
                                                it.preferenceKey.trim().equals(canonicalKey, ignoreCase = true)
                                            }

                                            if (validatedTarget != null) {
                                                if (existing == null) {
                                                    val created = CustomerPreferenceEntity(
                                                        id = uuidGenerator(),
                                                        businessId = businessId,
                                                        customerId = trimmedCustomerId,
                                                        preferenceKey = validatedTarget.normalizedKey,
                                                        preferenceValue = validatedTarget.canonicalValue,
                                                        valueType = validatedTarget.valueType.name,
                                                        updatedByUserId = actor.id,
                                                        updatedAt = nowUtcMillis
                                                    )
                                                    customerPreferenceDao.insertSync(created)
                                                    auditLogDao.insertSync(
                                                        AuditLogEntity(
                                                            id = uuidGenerator(),
                                                            businessId = businessId,
                                                            actorUserId = actor.id,
                                                            actorType = AuditActorType.USER.name,
                                                            action = AuditAction.CUSTOMER_PREFERENCE_UPSERTED,
                                                            entityType = AuditEntityType.CUSTOMER_PREFERENCE,
                                                            entityId = created.id,
                                                            beforeData = null,
                                                            afterData = AuditPayloadSerializer.serializeForAction(
                                                                action = AuditAction.CUSTOMER_PREFERENCE_UPSERTED,
                                                                fields = mapOf(
                                                                    "customer_id" to created.customerId,
                                                                    "preference_key" to created.preferenceKey,
                                                                    "preference_value" to created.preferenceValue,
                                                                    "value_type" to created.valueType
                                                                )
                                                            ),
                                                            reason = null,
                                                            deviceId = deviceId,
                                                            correlationId = null,
                                                            createdAt = nowUtcMillis
                                                        )
                                                    )
                                                    savedPreferences.add(created.toDomain())
                                                } else if (
                                                    existing.preferenceKey == validatedTarget.normalizedKey &&
                                                    existing.preferenceValue == validatedTarget.canonicalValue &&
                                                    existing.valueType == validatedTarget.valueType.name
                                                ) {
                                                    savedPreferences.add(existing.toDomain())
                                                } else {
                                                    val updated = existing.copy(
                                                        preferenceKey = validatedTarget.normalizedKey,
                                                        preferenceValue = validatedTarget.canonicalValue,
                                                        valueType = validatedTarget.valueType.name,
                                                        updatedByUserId = actor.id,
                                                        updatedAt = computeNextUpdatedAt(existing.updatedAt, nowUtcMillis)
                                                    )
                                                    customerPreferenceDao.updateSync(updated)
                                                    auditLogDao.insertSync(
                                                        AuditLogEntity(
                                                            id = uuidGenerator(),
                                                            businessId = businessId,
                                                            actorUserId = actor.id,
                                                            actorType = AuditActorType.USER.name,
                                                            action = AuditAction.CUSTOMER_PREFERENCE_UPSERTED,
                                                            entityType = AuditEntityType.CUSTOMER_PREFERENCE,
                                                            entityId = updated.id,
                                                            beforeData = AuditPayloadSerializer.serializeForAction(
                                                                action = AuditAction.CUSTOMER_PREFERENCE_UPSERTED,
                                                                fields = mapOf(
                                                                    "customer_id" to existing.customerId,
                                                                    "preference_key" to existing.preferenceKey,
                                                                    "preference_value" to existing.preferenceValue,
                                                                    "value_type" to existing.valueType
                                                                )
                                                            ),
                                                            afterData = AuditPayloadSerializer.serializeForAction(
                                                                action = AuditAction.CUSTOMER_PREFERENCE_UPSERTED,
                                                                fields = mapOf(
                                                                    "customer_id" to updated.customerId,
                                                                    "preference_key" to updated.preferenceKey,
                                                                    "preference_value" to updated.preferenceValue,
                                                                    "value_type" to updated.valueType
                                                                )
                                                            ),
                                                            reason = null,
                                                            deviceId = deviceId,
                                                            correlationId = null,
                                                            createdAt = nowUtcMillis
                                                        )
                                                    )
                                                    savedPreferences.add(updated.toDomain())
                                                }
                                            } else if (existing != null) {
                                                val existingType = CustomerPreferenceValueType.fromStorageOrNull(existing.valueType)
                                                val isValidCanonicalOperationalRow = existingType != null &&
                                                    OperationalCustomerPreferences.isValidOperationalEntryForCanonicalKey(
                                                        canonicalKey = canonicalKey,
                                                        valueType = existingType,
                                                        rawValue = existing.preferenceValue
                                                    )
                                                if (isValidCanonicalOperationalRow) {
                                                    customerPreferenceDao.deleteByIdSync(businessId, existing.id)
                                                    auditLogDao.insertSync(
                                                        AuditLogEntity(
                                                            id = uuidGenerator(),
                                                            businessId = businessId,
                                                            actorUserId = actor.id,
                                                            actorType = AuditActorType.USER.name,
                                                            action = AuditAction.CUSTOMER_PREFERENCE_DELETED,
                                                            entityType = AuditEntityType.CUSTOMER_PREFERENCE,
                                                            entityId = existing.id,
                                                            beforeData = AuditPayloadSerializer.serializeForAction(
                                                                action = AuditAction.CUSTOMER_PREFERENCE_DELETED,
                                                                fields = mapOf(
                                                                    "customer_id" to existing.customerId,
                                                                    "preference_key" to existing.preferenceKey,
                                                                    "preference_value" to existing.preferenceValue,
                                                                    "value_type" to existing.valueType
                                                                )
                                                            ),
                                                            afterData = null,
                                                            reason = null,
                                                            deviceId = deviceId,
                                                            correlationId = null,
                                                            createdAt = nowUtcMillis
                                                        )
                                                    )
                                                }
                                            }
                                        }

                                        OperationalPreferencesSaveResult.Success(savedPreferences)
                                    }
                                )
                            }
                        ) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> when (execution.reason) {
                                SessionInvalidationReason.CLEARED -> OperationalPreferencesSaveResult.UnauthenticatedSession
                                SessionInvalidationReason.REPLACED -> OperationalPreferencesSaveResult.InvalidSession
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        OperationalPreferencesSaveResult.DatabaseError("Gagal menyimpan preferensi pelanggan.", e)
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    override suspend fun deletePreference(preferenceId: String): CustomerPreferenceDeleteResult {
        val trimmedId = preferenceId.trim()
        if (trimmedId.isEmpty()) return CustomerPreferenceDeleteResult.NotFound

        val lease = sessionStore.acquireMutationLease()
            ?: return CustomerPreferenceDeleteResult.UnauthenticatedSession

        return try {
            val session = lease.session
            if (isInvalidSessionShape(session)) return CustomerPreferenceDeleteResult.InvalidSession

            writeMutex.withLock {
                withContext(ioDispatcher) {
                    coroutineContext.ensureActive()
                    lease.invalidationReasonOrNull()?.let { reason ->
                        return@withContext when (reason) {
                            SessionInvalidationReason.CLEARED -> CustomerPreferenceDeleteResult.UnauthenticatedSession
                            SessionInvalidationReason.REPLACED -> CustomerPreferenceDeleteResult.InvalidSession
                        }
                    }

                    try {
                        val nowUtcMillis = utcTimeProvider()
                        coroutineContext.ensureActive()
                        when (
                            val execution = sessionStore.executeWithVerifiedLease(lease) {
                                database.runInTransaction(
                                    Callable {
                                        val auth = validateAuthorizedCustomerActorSync(session)
                                        if (auth.rejection != null) {
                                            return@Callable when (auth.rejection) {
                                                AuthRejection.INVALID_SESSION -> CustomerPreferenceDeleteResult.InvalidSession
                                                AuthRejection.PERMISSION_DENIED -> CustomerPreferenceDeleteResult.PermissionDenied
                                            }
                                        }
                                        val businessId = auth.business!!.id
                                        val actor = auth.actor!!
                                        val existing = customerPreferenceDao.getByIdSync(businessId, trimmedId)
                                            ?: return@Callable CustomerPreferenceDeleteResult.NotFound

                                        customerPreferenceDao.deleteByIdSync(businessId, trimmedId)

                                        auditLogDao.insertSync(
                                            AuditLogEntity(
                                                id = uuidGenerator(),
                                                businessId = businessId,
                                                actorUserId = actor.id,
                                                actorType = AuditActorType.USER.name,
                                                action = AuditAction.CUSTOMER_PREFERENCE_DELETED,
                                                entityType = AuditEntityType.CUSTOMER_PREFERENCE,
                                                entityId = existing.id,
                                                beforeData = AuditPayloadSerializer.serializeForAction(
                                                    action = AuditAction.CUSTOMER_PREFERENCE_DELETED,
                                                    fields = mapOf(
                                                        "customer_id" to existing.customerId,
                                                        "preference_key" to existing.preferenceKey,
                                                        "preference_value" to existing.preferenceValue,
                                                        "value_type" to existing.valueType
                                                    )
                                                ),
                                                afterData = null,
                                                reason = null,
                                                deviceId = resolveValidatedDeviceIdSync(businessId, session),
                                                correlationId = null,
                                                createdAt = nowUtcMillis
                                            )
                                        )

                                        CustomerPreferenceDeleteResult.Deleted
                                    }
                                )
                            }
                        ) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> when (execution.reason) {
                                SessionInvalidationReason.CLEARED -> CustomerPreferenceDeleteResult.UnauthenticatedSession
                                SessionInvalidationReason.REPLACED -> CustomerPreferenceDeleteResult.InvalidSession
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        CustomerPreferenceDeleteResult.DatabaseError("Gagal menghapus preferensi pelanggan.", e)
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    override suspend fun createFollowUp(
        customerId: String,
        followUpType: CustomerFollowUpType,
        description: String,
        dueAt: Long?,
        assignedUserId: String?
    ): CustomerFollowUpMutationResult {
        val trimmedCustomerId = customerId.trim()
        if (trimmedCustomerId.isEmpty()) return CustomerFollowUpMutationResult.NotFound
        val cleanDescription = description.trim()
        if (cleanDescription.isEmpty()) {
            return CustomerFollowUpMutationResult.InvalidInput("Deskripsi tindak lanjut wajib diisi.")
        }
        val cleanAssignedId = assignedUserId?.trim()?.takeIf { it.isNotEmpty() }

        val lease = sessionStore.acquireMutationLease()
            ?: return CustomerFollowUpMutationResult.UnauthenticatedSession

        return try {
            val session = lease.session
            if (isInvalidSessionShape(session)) return CustomerFollowUpMutationResult.InvalidSession

            writeMutex.withLock {
                withContext(ioDispatcher) {
                    coroutineContext.ensureActive()
                    lease.invalidationReasonOrNull()?.let { return@withContext it.toFollowUpMutationRejection() }

                    try {
                        val nowUtcMillis = utcTimeProvider()
                        coroutineContext.ensureActive()
                        when (
                            val execution = sessionStore.executeWithVerifiedLease(lease) {
                                database.runInTransaction(
                                    Callable {
                                        val auth = validateAuthorizedCustomerActorSync(session)
                                        if (auth.rejection != null) {
                                            return@Callable auth.rejection.toFollowUpMutationResult()
                                        }
                                        val businessId = auth.business!!.id
                                        val actor = auth.actor!!
                                        customerDao.getByIdSync(businessId, trimmedCustomerId)
                                            ?: return@Callable CustomerFollowUpMutationResult.NotFound

                                        if (cleanAssignedId != null) {
                                            val assignee = userDao.getUserByIdSync(cleanAssignedId)
                                            if (assignee == null ||
                                                assignee.businessId != businessId ||
                                                assignee.status != UserStatus.ACTIVE.name
                                            ) {
                                                return@Callable CustomerFollowUpMutationResult.AssignedUserNotFound
                                            }
                                        }

                                        val entity = CustomerFollowUpEntity(
                                            id = uuidGenerator(),
                                            businessId = businessId,
                                            customerId = trimmedCustomerId,
                                            followUpType = followUpType.name,
                                            description = cleanDescription,
                                            dueAt = dueAt,
                                            status = CustomerFollowUpStatus.PENDING.name,
                                            assignedUserId = cleanAssignedId,
                                            completedAt = null,
                                            cancelledAt = null,
                                            createdAt = nowUtcMillis
                                        )
                                        customerFollowUpDao.insertSync(entity)

                                        auditLogDao.insertSync(
                                            AuditLogEntity(
                                                id = uuidGenerator(),
                                                businessId = businessId,
                                                actorUserId = actor.id,
                                                actorType = AuditActorType.USER.name,
                                                action = AuditAction.CUSTOMER_FOLLOW_UP_CREATED,
                                                entityType = AuditEntityType.CUSTOMER_FOLLOW_UP,
                                                entityId = entity.id,
                                                beforeData = null,
                                                afterData = AuditPayloadSerializer.serializeForAction(
                                                    action = AuditAction.CUSTOMER_FOLLOW_UP_CREATED,
                                                    fields = mapOf(
                                                        "customer_id" to entity.customerId,
                                                        "follow_up_type" to entity.followUpType,
                                                        "description" to entity.description,
                                                        "due_at" to entity.dueAt,
                                                        "status" to entity.status,
                                                        "assigned_user_id" to entity.assignedUserId
                                                    )
                                                ),
                                                reason = null,
                                                deviceId = resolveValidatedDeviceIdSync(businessId, session),
                                                correlationId = null,
                                                createdAt = nowUtcMillis
                                            )
                                        )

                                        CustomerFollowUpMutationResult.Success(entity.toDomain())
                                    }
                                )
                            }
                        ) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> execution.reason.toFollowUpMutationRejection()
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        CustomerFollowUpMutationResult.DatabaseError("Gagal membuat tindak lanjut pelanggan.", e)
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    override suspend fun completeFollowUp(followUpId: String): CustomerFollowUpMutationResult {
        return transitionFollowUp(
            followUpId = followUpId,
            targetStatus = CustomerFollowUpStatus.COMPLETED,
            action = AuditAction.CUSTOMER_FOLLOW_UP_COMPLETED
        )
    }

    override suspend fun cancelFollowUp(followUpId: String): CustomerFollowUpMutationResult {
        return transitionFollowUp(
            followUpId = followUpId,
            targetStatus = CustomerFollowUpStatus.CANCELLED,
            action = AuditAction.CUSTOMER_FOLLOW_UP_CANCELLED
        )
    }

    private suspend fun transitionFollowUp(
        followUpId: String,
        targetStatus: CustomerFollowUpStatus,
        action: String
    ): CustomerFollowUpMutationResult {
        val trimmedId = followUpId.trim()
        if (trimmedId.isEmpty()) return CustomerFollowUpMutationResult.NotFound

        val lease = sessionStore.acquireMutationLease()
            ?: return CustomerFollowUpMutationResult.UnauthenticatedSession

        return try {
            val session = lease.session
            if (isInvalidSessionShape(session)) return CustomerFollowUpMutationResult.InvalidSession

            writeMutex.withLock {
                withContext(ioDispatcher) {
                    coroutineContext.ensureActive()
                    lease.invalidationReasonOrNull()?.let { return@withContext it.toFollowUpMutationRejection() }

                    try {
                        val nowUtcMillis = utcTimeProvider()
                        coroutineContext.ensureActive()
                        when (
                            val execution = sessionStore.executeWithVerifiedLease(lease) {
                                database.runInTransaction(
                                    Callable {
                                        val auth = validateAuthorizedCustomerActorSync(session)
                                        if (auth.rejection != null) {
                                            return@Callable auth.rejection.toFollowUpMutationResult()
                                        }
                                        val businessId = auth.business!!.id
                                        val actor = auth.actor!!
                                        val existing = customerFollowUpDao.getByIdSync(businessId, trimmedId)
                                            ?: return@Callable CustomerFollowUpMutationResult.NotFound

                                        val currentStatus = CustomerFollowUpStatus.fromStorageOrNull(existing.status)
                                        if (currentStatus != CustomerFollowUpStatus.PENDING) {
                                            return@Callable CustomerFollowUpMutationResult.InvalidTransition
                                        }

                                        val updated = existing.copy(
                                            status = targetStatus.name,
                                            completedAt = if (targetStatus == CustomerFollowUpStatus.COMPLETED) nowUtcMillis else null,
                                            cancelledAt = if (targetStatus == CustomerFollowUpStatus.CANCELLED) nowUtcMillis else null
                                        )
                                        customerFollowUpDao.updateSync(updated)

                                        auditLogDao.insertSync(
                                            AuditLogEntity(
                                                id = uuidGenerator(),
                                                businessId = businessId,
                                                actorUserId = actor.id,
                                                actorType = AuditActorType.USER.name,
                                                action = action,
                                                entityType = AuditEntityType.CUSTOMER_FOLLOW_UP,
                                                entityId = updated.id,
                                                beforeData = AuditPayloadSerializer.serializeForAction(
                                                    action = action,
                                                    fields = mapOf(
                                                        "status" to existing.status,
                                                        "completed_at" to existing.completedAt,
                                                        "cancelled_at" to existing.cancelledAt
                                                    )
                                                ),
                                                afterData = AuditPayloadSerializer.serializeForAction(
                                                    action = action,
                                                    fields = mapOf(
                                                        "status" to updated.status,
                                                        "completed_at" to updated.completedAt,
                                                        "cancelled_at" to updated.cancelledAt
                                                    )
                                                ),
                                                reason = null,
                                                deviceId = resolveValidatedDeviceIdSync(businessId, session),
                                                correlationId = null,
                                                createdAt = nowUtcMillis
                                            )
                                        )

                                        CustomerFollowUpMutationResult.Success(updated.toDomain())
                                    }
                                )
                            }
                        ) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> execution.reason.toFollowUpMutationRejection()
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        CustomerFollowUpMutationResult.DatabaseError("Gagal memperbarui status tindak lanjut.", e)
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    override suspend fun listPendingFollowUps(limit: Int, offset: Int): PendingFollowUpListResult {
        if (limit <= 0 || offset < 0) {
            return PendingFollowUpListResult.Success(emptyList())
        }
        val lease = sessionStore.acquireMutationLease()
            ?: return PendingFollowUpListResult.UnauthenticatedSession

        return try {
            val session = lease.session
            if (isInvalidSessionShape(session)) return PendingFollowUpListResult.InvalidSession

            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                try {
                    when (
                        val execution = sessionStore.executeWithVerifiedLease(lease) {
                            database.runInTransaction(
                                Callable {
                                    val auth = validateAuthorizedCustomerActorSync(session)
                                    if (auth.rejection != null) {
                                        return@Callable when (auth.rejection) {
                                            AuthRejection.INVALID_SESSION -> PendingFollowUpListResult.InvalidSession
                                            AuthRejection.PERMISSION_DENIED -> PendingFollowUpListResult.PermissionDenied
                                        }
                                    }
                                    val rows = customerFollowUpDao.listPendingByBusinessSync(
                                        businessId = auth.business!!.id,
                                        limit = limit,
                                        offset = offset
                                    ).map { it.toDomain() }
                                    PendingFollowUpListResult.Success(rows)
                                }
                            )
                        }
                    ) {
                        is LeaseExecutionResult.Executed -> execution.value
                        is LeaseExecutionResult.Invalidated -> when (execution.reason) {
                            SessionInvalidationReason.CLEARED -> PendingFollowUpListResult.UnauthenticatedSession
                            SessionInvalidationReason.REPLACED -> PendingFollowUpListResult.InvalidSession
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    PendingFollowUpListResult.DatabaseError("Gagal memuat daftar tindak lanjut tertunda.", e)
                }
            }
        } finally {
            lease.close()
        }
    }

    private fun allocateNextCustomerNumberSync(businessId: String): String {
        val maxExisting = customerDao.findMaxCustomerNumberWithPrefixSync(
            businessId = businessId,
            prefix = CUSTOMER_NUMBER_PREFIX,
            upperBound = CustomerNormalizer.prefixUpperBound(CUSTOMER_NUMBER_PREFIX)
        )
        var nextSeq = maxExisting
            ?.removePrefix(CUSTOMER_NUMBER_PREFIX)
            ?.toIntOrNull()
            ?.plus(1)
            ?: (customerDao.countByBusinessSync(businessId) + 1)

        if (nextSeq < 1) nextSeq = 1
        while (true) {
            val candidate = String.format(Locale.US, "%s%05d", CUSTOMER_NUMBER_PREFIX, nextSeq)
            if (customerDao.getByCustomerNumberSync(businessId, candidate) == null) {
                return candidate
            }
            nextSeq++
        }
    }

    private fun findDuplicatesSync(
        businessId: String,
        normalizedName: String,
        normalizedPhone: String?,
        excludeCustomerId: String?
    ): List<CustomerDuplicateCandidate> {
        val byId = linkedMapOf<String, Pair<CustomerEntity, DuplicateMatchReason>>()
        if (normalizedName.isNotEmpty()) {
            customerDao.findExactNormalizedNameMatchesSync(
                businessId = businessId,
                normalizedName = normalizedName,
                excludeCustomerId = excludeCustomerId
            ).forEach { entity ->
                byId[entity.id] = entity to DuplicateMatchReason.SAME_NAME
            }
        }
        if (normalizedPhone != null) {
            customerDao.findExactNormalizedPhoneMatchesSync(
                businessId = businessId,
                normalizedPhone = normalizedPhone,
                excludeCustomerId = excludeCustomerId
            ).forEach { entity ->
                val existing = byId[entity.id]
                val reason = if (existing != null) DuplicateMatchReason.BOTH else DuplicateMatchReason.SAME_PHONE
                byId[entity.id] = entity to reason
            }
        }
        return byId.values.map { (entity, reason) ->
            CustomerDuplicateCandidate(
                customer = entity.toDomain(),
                matchReason = reason
            )
        }
    }

    private enum class AuthRejection {
        INVALID_SESSION,
        PERMISSION_DENIED
    }

    private data class AuthorizedActorCheck(
        val business: BusinessEntity? = null,
        val actor: UserEntity? = null,
        val actorRole: UserRole? = null,
        val rejection: AuthRejection? = null
    )

    private fun isInvalidSessionShape(session: AuthenticatedOwnerSession): Boolean {
        return session.businessId.trim().isEmpty() || session.ownerId.trim().isEmpty()
    }

    private fun validateAuthorizedCustomerActorSync(
        session: AuthenticatedOwnerSession
    ): AuthorizedActorCheck {
        val business = businessDao.getBusinessByIdSync(session.businessId.trim())
            ?: return AuthorizedActorCheck(rejection = AuthRejection.INVALID_SESSION)
        val businessStatus = runCatching { BusinessStatus.fromStorage(business.businessStatus) }.getOrNull()
        if (businessStatus != BusinessStatus.ACTIVE) {
            return AuthorizedActorCheck(rejection = AuthRejection.INVALID_SESSION)
        }

        val actor = userDao.getUserByIdSync(session.ownerId.trim())
            ?: return AuthorizedActorCheck(rejection = AuthRejection.INVALID_SESSION)
        if (actor.businessId != business.id) {
            return AuthorizedActorCheck(rejection = AuthRejection.INVALID_SESSION)
        }
        val actorStatus = runCatching { UserStatus.fromStorage(actor.status) }.getOrNull()
        val actorRole = runCatching { UserRole.fromStorage(actor.role) }.getOrNull()
        if (actorStatus != UserStatus.ACTIVE || actorRole == null) {
            return AuthorizedActorCheck(rejection = AuthRejection.INVALID_SESSION)
        }

        if (actorRole == UserRole.EMPLOYEE) {
            val permission = userPermissionDao.getPermissionSync(
                businessId = business.id,
                userId = actor.id,
                permissionCode = PermissionCode.CUSTOMER_VIEW.name
            )
            if (permission == null || permission.isAllowed != 1) {
                return AuthorizedActorCheck(rejection = AuthRejection.PERMISSION_DENIED)
            }
        }

        return AuthorizedActorCheck(
            business = business,
            actor = actor,
            actorRole = actorRole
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

    private fun AuthRejection.toCustomerMutationResult(): CustomerMutationResult {
        return when (this) {
            AuthRejection.INVALID_SESSION -> CustomerMutationResult.InvalidSession
            AuthRejection.PERMISSION_DENIED -> CustomerMutationResult.PermissionDenied
        }
    }

    private fun SessionInvalidationReason.toCustomerMutationRejection(): CustomerMutationResult {
        return when (this) {
            SessionInvalidationReason.CLEARED -> CustomerMutationResult.UnauthenticatedSession
            SessionInvalidationReason.REPLACED -> CustomerMutationResult.InvalidSession
        }
    }

    private fun AuthRejection.toNoteMutationResult(): CustomerNoteMutationResult {
        return when (this) {
            AuthRejection.INVALID_SESSION -> CustomerNoteMutationResult.InvalidSession
            AuthRejection.PERMISSION_DENIED -> CustomerNoteMutationResult.PermissionDenied
        }
    }

    private fun SessionInvalidationReason.toNoteMutationRejection(): CustomerNoteMutationResult {
        return when (this) {
            SessionInvalidationReason.CLEARED -> CustomerNoteMutationResult.UnauthenticatedSession
            SessionInvalidationReason.REPLACED -> CustomerNoteMutationResult.InvalidSession
        }
    }

    private fun AuthRejection.toPreferenceMutationResult(): CustomerPreferenceMutationResult {
        return when (this) {
            AuthRejection.INVALID_SESSION -> CustomerPreferenceMutationResult.InvalidSession
            AuthRejection.PERMISSION_DENIED -> CustomerPreferenceMutationResult.PermissionDenied
        }
    }

    private fun SessionInvalidationReason.toPreferenceMutationRejection(): CustomerPreferenceMutationResult {
        return when (this) {
            SessionInvalidationReason.CLEARED -> CustomerPreferenceMutationResult.UnauthenticatedSession
            SessionInvalidationReason.REPLACED -> CustomerPreferenceMutationResult.InvalidSession
        }
    }

    private fun AuthRejection.toFollowUpMutationResult(): CustomerFollowUpMutationResult {
        return when (this) {
            AuthRejection.INVALID_SESSION -> CustomerFollowUpMutationResult.InvalidSession
            AuthRejection.PERMISSION_DENIED -> CustomerFollowUpMutationResult.PermissionDenied
        }
    }

    private fun SessionInvalidationReason.toFollowUpMutationRejection(): CustomerFollowUpMutationResult {
        return when (this) {
            SessionInvalidationReason.CLEARED -> CustomerFollowUpMutationResult.UnauthenticatedSession
            SessionInvalidationReason.REPLACED -> CustomerFollowUpMutationResult.InvalidSession
        }
    }

    private fun CustomerEntity.toDomain(): Customer = Customer(
        id = id,
        businessId = businessId,
        customerNumber = customerNumber,
        name = name,
        normalizedName = normalizedName,
        phone = phone,
        normalizedPhone = normalizedPhone,
        address = address,
        notes = notes,
        status = CustomerStatus.fromStorage(status),
        creditLimitAmount = creditLimitAmount,
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    private fun CustomerNoteEntity.toDomain(): CustomerNote = CustomerNote(
        id = id,
        businessId = businessId,
        customerId = customerId,
        noteType = CustomerNoteType.fromStorage(noteType),
        content = content,
        createdByUserId = createdByUserId,
        createdAt = createdAt,
        updatedAt = updatedAt,
        status = CustomerNoteStatus.fromStorage(status)
    )

    private fun CustomerPreferenceEntity.toDomain(): CustomerPreference = CustomerPreference(
        id = id,
        businessId = businessId,
        customerId = customerId,
        preferenceKey = preferenceKey,
        preferenceValue = preferenceValue,
        valueType = CustomerPreferenceValueType.fromStorage(valueType),
        updatedByUserId = updatedByUserId,
        updatedAt = updatedAt
    )

    private fun CustomerFollowUpEntity.toDomain(): CustomerFollowUp = CustomerFollowUp(
        id = id,
        businessId = businessId,
        customerId = customerId,
        followUpType = CustomerFollowUpType.fromStorage(followUpType),
        description = description,
        dueAt = dueAt,
        status = CustomerFollowUpStatus.fromStorage(status),
        assignedUserId = assignedUserId,
        completedAt = completedAt,
        cancelledAt = cancelledAt,
        createdAt = createdAt
    )

    companion object {
        private const val CUSTOMER_NUMBER_PREFIX = "PEL-"
        private const val MAX_PAGE_SIZE = 100
        private const val DETAIL_CRM_LIMIT = 200
        private val WHITESPACE_RUN_REGEX = Regex("\\s+")
    }
}
