package com.nizamkhadijah.laundrymanagement.data.repository

import com.nizamkhadijah.laundrymanagement.data.local.dao.computeNextUpdatedAt
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.AuditLogEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.OnboardingProgressEntity
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.AuditActorType
import com.nizamkhadijah.laundrymanagement.domain.model.AuditEntityType
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.OnboardingProgressListResult
import com.nizamkhadijah.laundrymanagement.domain.model.OnboardingProgressSummary
import com.nizamkhadijah.laundrymanagement.domain.model.OnboardingStepCode
import com.nizamkhadijah.laundrymanagement.domain.model.OnboardingStepMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.OnboardingStepProgress
import com.nizamkhadijah.laundrymanagement.domain.model.OnboardingStepStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.security.AuditPayloadSerializer
import com.nizamkhadijah.laundrymanagement.domain.security.AuthenticatedOwnerSession
import com.nizamkhadijah.laundrymanagement.domain.security.LeaseExecutionResult
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import com.nizamkhadijah.laundrymanagement.domain.security.SessionInvalidationReason
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.Callable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Room-backed [OnboardingProgressRepository] implementation.
 *
 * Maintenance coordination coverage (M6-01B-03):
 * - Protected by [databaseOperationCoordinator]: [ensureStepsInitialized], [getProgress],
 *   [startStep], [completeStep], [skipStep], and [resumeSkippedStep] (the four transition
 *   methods share [transitionStep]).
 * - NOT yet protected: [observeProgress] (reactive Room [Flow] can re-execute queries on
 *   table invalidation and must not hold a lease for its collection lifetime; deferred to a
 *   dedicated Flow maintenance design).
 */
class OnboardingProgressRepositoryImpl(
    private val database: AppDatabase,
    private val sessionStore: ProcessAuthSessionStore,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val utcTimeProvider: () -> Long = { System.currentTimeMillis() },
    private val uuidGenerator: () -> String = { UUID.randomUUID().toString() },
    private val databaseOperationCoordinator: DatabaseOperationCoordinator
) : OnboardingProgressRepository {

    private val businessDao = database.businessDao()
    private val userDao = database.userDao()
    private val onboardingProgressDao = database.onboardingProgressDao()
    private val registeredDeviceDao = database.registeredDeviceDao()
    private val userSessionDao = database.userSessionDao()
    private val auditLogDao = database.auditLogDao()
    private val writeMutex = Mutex()

    override suspend fun ensureStepsInitialized(): OnboardingProgressListResult {
        val lease = sessionStore.acquireMutationLease()
            ?: return OnboardingProgressListResult.UnauthenticatedSession

        return try {
            val session = lease.session
            if (isInvalidSessionShape(session)) {
                return OnboardingProgressListResult.InvalidSession
            }

            // Lock order: session lease -> ioDispatcher -> DB lease -> writeMutex -> sessionStore API -> Room transaction.
            // withDatabaseOperation stays outside the Room error catch so DatabaseMaintenanceInProgressException propagates.
            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                databaseOperationCoordinator.withDatabaseOperation {
                    writeMutex.withLock {
                        coroutineContext.ensureActive()
                        lease.invalidationReasonOrNull()?.let { reason ->
                            return@withLock reason.toListRejection()
                        }

                        try {
                            val nowUtcMillis = utcTimeProvider()
                            coroutineContext.ensureActive()
                            when (
                                val execution = sessionStore.executeWithVerifiedLease(lease) {
                                    database.runInTransaction(
                                        Callable {
                                            val auth = validateAuthorizedOwnerSessionSync(session)
                                            if (auth.rejection != null) {
                                                return@Callable auth.rejection.toListResult()
                                            }
                                            val business = auth.business!!

                                            OnboardingStepCode.entries.forEach { stepCode ->
                                                val entity = OnboardingProgressEntity(
                                                    id = uuidGenerator(),
                                                    businessId = business.id,
                                                    stepCode = stepCode.name,
                                                    status = OnboardingStepStatus.NOT_STARTED.name,
                                                    completedAt = null,
                                                    updatedAt = nowUtcMillis
                                                )
                                                onboardingProgressDao.insertOrIgnoreSync(entity)
                                            }

                                            val summary = buildSummarySync(business)
                                            OnboardingProgressListResult.Success(summary)
                                        }
                                    )
                                }
                            ) {
                                is LeaseExecutionResult.Executed -> execution.value
                                is LeaseExecutionResult.Invalidated -> execution.reason.toListRejection()
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            OnboardingProgressListResult.DatabaseError(
                                message = "Gagal menyiapkan daftar progres onboarding usaha.",
                                cause = e
                            )
                        }
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    override suspend fun getProgress(): OnboardingProgressListResult {
        val lease = sessionStore.acquireMutationLease()
            ?: return OnboardingProgressListResult.UnauthenticatedSession

        return try {
            val session = lease.session
            if (isInvalidSessionShape(session)) {
                return OnboardingProgressListResult.InvalidSession
            }

            // Lock order: session lease -> ioDispatcher -> DB lease -> sessionStore API -> Room transaction.
            // withDatabaseOperation stays outside the Room error catch so DatabaseMaintenanceInProgressException propagates.
            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                databaseOperationCoordinator.withDatabaseOperation {
                    coroutineContext.ensureActive()
                    try {
                        when (
                            val execution = sessionStore.executeWithVerifiedLease(lease) {
                                database.runInTransaction(
                                    Callable {
                                        val auth = validateAuthorizedOwnerSessionSync(session)
                                        if (auth.rejection != null) {
                                            return@Callable auth.rejection.toListResult()
                                        }
                                        OnboardingProgressListResult.Success(buildSummarySync(auth.business!!))
                                    }
                                )
                            }
                        ) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> execution.reason.toListRejection()
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        OnboardingProgressListResult.DatabaseError(
                            message = "Gagal membaca progres onboarding usaha.",
                            cause = e
                        )
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    /**
     * Observes onboarding progress reactively from Room.
     *
     * NOTE (M6-01B-03): This [Flow] is intentionally NOT wrapped in
     * [DatabaseOperationCoordinator.withDatabaseOperation] because Room Flows re-execute
     * queries after invalidation and must not hold a lease across the collection lifetime.
     * This path remains unprotected and will be addressed by a dedicated Flow design.
     */
    override fun observeProgress(businessId: String): Flow<List<OnboardingStepProgress>> {
        val trimmedBusinessId = businessId.trim()
        if (trimmedBusinessId.isEmpty()) {
            return flowOf(emptyList())
        }

        return onboardingProgressDao.observeByBusinessId(trimmedBusinessId)
            .map { entities ->
                val session = sessionStore.getAuthenticatedSession() ?: return@map emptyList()
                if (session.businessId.trim() != trimmedBusinessId) return@map emptyList()
                val auth = validateAuthorizedOwnerSessionSync(session)
                if (auth.rejection != null || auth.business == null) {
                    return@map emptyList()
                }
                val business = auth.business
                val employeeCount = userDao.countUsersByRoleSync(business.id, UserRole.EMPLOYEE.name)
                val ownerCount = userDao.countUsersByRoleAndStatusSync(
                    business.id,
                    UserRole.OWNER.name,
                    UserStatus.ACTIVE.name
                )
                entities.mapNotNull { entity ->
                    entity.toDomainOrNull(
                        isConfigurationSatisfied = isConfigurationSatisfiedSync(
                            business = business,
                            activeOwnerCount = ownerCount,
                            employeeCount = employeeCount,
                            stepCode = OnboardingStepCode.fromCodeOrNull(entity.stepCode)
                        )
                    )
                }.sortedBy { it.stepCode.displayOrder }
            }
            .flowOn(ioDispatcher)
    }

    override suspend fun startStep(stepCode: OnboardingStepCode): OnboardingStepMutationResult {
        return transitionStep(
            stepCode = stepCode,
            targetStatus = OnboardingStepStatus.IN_PROGRESS,
            allowedFromStatuses = setOf(OnboardingStepStatus.NOT_STARTED),
            auditAction = null
        )
    }

    override suspend fun completeStep(stepCode: OnboardingStepCode): OnboardingStepMutationResult {
        return transitionStep(
            stepCode = stepCode,
            targetStatus = OnboardingStepStatus.COMPLETED,
            allowedFromStatuses = setOf(
                OnboardingStepStatus.NOT_STARTED,
                OnboardingStepStatus.IN_PROGRESS
            ),
            auditAction = AuditAction.ONBOARDING_STEP_COMPLETED
        )
    }

    override suspend fun skipStep(stepCode: OnboardingStepCode): OnboardingStepMutationResult {
        return transitionStep(
            stepCode = stepCode,
            targetStatus = OnboardingStepStatus.SKIPPED,
            allowedFromStatuses = setOf(
                OnboardingStepStatus.NOT_STARTED,
                OnboardingStepStatus.IN_PROGRESS
            ),
            auditAction = AuditAction.ONBOARDING_STEP_SKIPPED
        )
    }

    override suspend fun resumeSkippedStep(stepCode: OnboardingStepCode): OnboardingStepMutationResult {
        return transitionStep(
            stepCode = stepCode,
            targetStatus = OnboardingStepStatus.IN_PROGRESS,
            allowedFromStatuses = setOf(OnboardingStepStatus.SKIPPED),
            auditAction = null
        )
    }

    private suspend fun transitionStep(
        stepCode: OnboardingStepCode,
        targetStatus: OnboardingStepStatus,
        allowedFromStatuses: Set<OnboardingStepStatus>,
        auditAction: String?
    ): OnboardingStepMutationResult {
        val lease = sessionStore.acquireMutationLease()
            ?: return OnboardingStepMutationResult.UnauthenticatedSession

        return try {
            val session = lease.session
            if (isInvalidSessionShape(session)) {
                return OnboardingStepMutationResult.InvalidSession
            }

            // Lock order: session lease -> ioDispatcher -> DB lease -> writeMutex -> sessionStore API -> Room transaction.
            // withDatabaseOperation stays outside the Room error catch so DatabaseMaintenanceInProgressException propagates.
            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                databaseOperationCoordinator.withDatabaseOperation {
                    writeMutex.withLock {
                        coroutineContext.ensureActive()
                        lease.invalidationReasonOrNull()?.let { reason ->
                            return@withLock reason.toMutationRejection()
                        }

                        try {
                            val nowUtcMillis = utcTimeProvider()
                            coroutineContext.ensureActive()

                            when (
                                val execution = sessionStore.executeWithVerifiedLease(lease) {
                                    database.runInTransaction(
                                        Callable {
                                            val auth = validateAuthorizedOwnerSessionSync(session)
                                            if (auth.rejection != null) {
                                                return@Callable auth.rejection.toMutationResult()
                                            }
                                            val business = auth.business!!

                                            if (targetStatus == OnboardingStepStatus.SKIPPED && !stepCode.isOptional) {
                                                return@Callable OnboardingStepMutationResult.StepNotOptional
                                            }

                                            val existing = onboardingProgressDao.getByBusinessAndStepSync(
                                                businessId = business.id,
                                                stepCode = stepCode.name
                                            ) ?: return@Callable OnboardingStepMutationResult.StepNotFound

                                            val currentStatus = runCatching {
                                                OnboardingStepStatus.fromStorage(existing.status)
                                            }.getOrNull()
                                                ?: return@Callable OnboardingStepMutationResult.InvalidTransition

                                            if (currentStatus !in allowedFromStatuses) {
                                                return@Callable OnboardingStepMutationResult.InvalidTransition
                                            }

                                            if (targetStatus == OnboardingStepStatus.COMPLETED && !stepCode.isModuleAvailable) {
                                                return@Callable OnboardingStepMutationResult.ModuleNotAvailable
                                            }

                                            val activeOwnerCount = userDao.countUsersByRoleAndStatusSync(
                                                business.id,
                                                UserRole.OWNER.name,
                                                UserStatus.ACTIVE.name
                                            )
                                            val employeeCount = userDao.countUsersByRoleSync(
                                                business.id,
                                                UserRole.EMPLOYEE.name
                                            )
                                            val isConfigSatisfied = isConfigurationSatisfiedSync(
                                                business = business,
                                                activeOwnerCount = activeOwnerCount,
                                                employeeCount = employeeCount,
                                                stepCode = stepCode
                                            )

                                            if (targetStatus == OnboardingStepStatus.COMPLETED && !isConfigSatisfied) {
                                                return@Callable OnboardingStepMutationResult.PrerequisitesNotMet
                                            }

                                            val completedAt: Long? = if (targetStatus.requiresCompletedTimestamp()) {
                                                nowUtcMillis
                                            } else {
                                                null
                                            }
                                            val nextUpdatedAt = computeNextUpdatedAt(
                                                previousUpdatedAt = existing.updatedAt,
                                                nowUtcMillis = nowUtcMillis
                                            )

                                            val affectedRows = onboardingProgressDao.updateStepStatusConditionallySync(
                                                businessId = business.id,
                                                stepCode = stepCode.name,
                                                expectedStatus = currentStatus.name,
                                                newStatus = targetStatus.name,
                                                completedAt = completedAt,
                                                updatedAt = nextUpdatedAt
                                            )
                                            if (affectedRows != 1) {
                                                return@Callable OnboardingStepMutationResult.ConcurrentModification
                                            }

                                            val updatedEntity = onboardingProgressDao.getByBusinessAndStepSync(
                                                businessId = business.id,
                                                stepCode = stepCode.name
                                            ) ?: return@Callable OnboardingStepMutationResult.DatabaseError(
                                                message = "Status langkah onboarding gagal dibaca kembali setelah pembaruan."
                                            )

                                            if (auditAction != null) {
                                                auditLogDao.insertSync(
                                                    AuditLogEntity(
                                                        id = uuidGenerator(),
                                                        businessId = business.id,
                                                        actorUserId = session.ownerId.trim(),
                                                        actorType = AuditActorType.USER.name,
                                                        action = auditAction,
                                                        entityType = AuditEntityType.ONBOARDING_PROGRESS,
                                                        entityId = updatedEntity.id,
                                                        beforeData = AuditPayloadSerializer.serializeForAction(
                                                            action = auditAction,
                                                            fields = mapOf(
                                                                "step_code" to stepCode.name,
                                                                "status" to currentStatus.name,
                                                                "is_optional" to stepCode.isOptional,
                                                                "completed_at" to existing.completedAt
                                                            )
                                                        ),
                                                        afterData = AuditPayloadSerializer.serializeForAction(
                                                            action = auditAction,
                                                            fields = mapOf(
                                                                "step_code" to stepCode.name,
                                                                "status" to targetStatus.name,
                                                                "is_optional" to stepCode.isOptional,
                                                                "completed_at" to completedAt
                                                            )
                                                        ),
                                                        reason = null,
                                                        deviceId = resolveValidatedDeviceIdSync(business.id, session),
                                                        correlationId = null,
                                                        createdAt = nowUtcMillis
                                                    )
                                                )
                                            }

                                            OnboardingStepMutationResult.Updated(
                                                updatedEntity.toDomain(isConfigurationSatisfied = isConfigSatisfied)
                                            )
                                        }
                                    )
                                }
                            ) {
                                is LeaseExecutionResult.Executed -> execution.value
                                is LeaseExecutionResult.Invalidated -> execution.reason.toMutationRejection()
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            OnboardingStepMutationResult.DatabaseError(
                                message = "Gagal memperbarui progres onboarding usaha.",
                                cause = e
                            )
                        }
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    private fun buildSummarySync(business: BusinessEntity): OnboardingProgressSummary {
        val activeOwnerCount = userDao.countUsersByRoleAndStatusSync(
            business.id,
            UserRole.OWNER.name,
            UserStatus.ACTIVE.name
        )
        val employeeCount = userDao.countUsersByRoleSync(
            business.id,
            UserRole.EMPLOYEE.name
        )
        val steps = onboardingProgressDao.getByBusinessIdSync(business.id)
            .mapNotNull { entity ->
                val code = OnboardingStepCode.fromCodeOrNull(entity.stepCode) ?: return@mapNotNull null
                entity.toDomainOrNull(
                    isConfigurationSatisfied = isConfigurationSatisfiedSync(
                        business = business,
                        activeOwnerCount = activeOwnerCount,
                        employeeCount = employeeCount,
                        stepCode = code
                    )
                )
            }
            .sortedBy { it.stepCode.displayOrder }
        return OnboardingProgressSummary(
            businessId = business.id,
            steps = steps
        )
    }

    private fun isConfigurationSatisfiedSync(
        business: BusinessEntity,
        activeOwnerCount: Int,
        employeeCount: Int,
        stepCode: OnboardingStepCode?
    ): Boolean {
        return when (stepCode) {
            OnboardingStepCode.BUSINESS_PROFILE -> {
                val isBusinessActive = runCatching {
                    BusinessStatus.fromStorage(business.businessStatus) == BusinessStatus.ACTIVE
                }.getOrDefault(false)
                val validZone = runCatching {
                    ZoneId.of(business.businessTimezone.trim())
                }.isSuccess
                isBusinessActive &&
                    business.businessName.isNotBlank() &&
                    business.ownerName.isNotBlank() &&
                    validZone &&
                    activeOwnerCount > 0
            }
            OnboardingStepCode.STAFF_SETUP -> employeeCount > 0
            OnboardingStepCode.SERVICE_SETUP,
            OnboardingStepCode.PRODUCTION_SETUP,
            OnboardingStepCode.FINANCE_SETUP,
            OnboardingStepCode.RECEIPT_SETUP,
            OnboardingStepCode.BACKUP_SETUP,
            null -> false
        }
    }

    private enum class AuthRejection {
        INVALID_SESSION,
        ACTOR_NOT_ACTIVE_OWNER
    }

    private data class AuthorizedOwnerCheck(
        val business: BusinessEntity? = null,
        val rejection: AuthRejection? = null
    )

    private fun AuthRejection.toListResult(): OnboardingProgressListResult {
        return when (this) {
            AuthRejection.INVALID_SESSION -> OnboardingProgressListResult.InvalidSession
            AuthRejection.ACTOR_NOT_ACTIVE_OWNER -> OnboardingProgressListResult.ActorNotActiveOwner
        }
    }

    private fun AuthRejection.toMutationResult(): OnboardingStepMutationResult {
        return when (this) {
            AuthRejection.INVALID_SESSION -> OnboardingStepMutationResult.InvalidSession
            AuthRejection.ACTOR_NOT_ACTIVE_OWNER -> OnboardingStepMutationResult.ActorNotActiveOwner
        }
    }

    private fun isInvalidSessionShape(session: AuthenticatedOwnerSession): Boolean {
        return session.businessId.trim().isEmpty() || session.ownerId.trim().isEmpty()
    }

    private fun validateAuthorizedOwnerSessionSync(
        session: AuthenticatedOwnerSession
    ): AuthorizedOwnerCheck {
        val sessionBusinessId = session.businessId.trim()
        val sessionActorId = session.ownerId.trim()
        val business = businessDao.getBusinessByIdSync(sessionBusinessId)
            ?: return AuthorizedOwnerCheck(rejection = AuthRejection.INVALID_SESSION)
        val businessStatus = runCatching { BusinessStatus.fromStorage(business.businessStatus) }.getOrNull()
        if (businessStatus != BusinessStatus.ACTIVE) {
            return AuthorizedOwnerCheck(rejection = AuthRejection.INVALID_SESSION)
        }

        val actor = userDao.getUserByIdSync(sessionActorId)
            ?: return AuthorizedOwnerCheck(rejection = AuthRejection.INVALID_SESSION)
        if (actor.businessId != business.id) {
            return AuthorizedOwnerCheck(rejection = AuthRejection.INVALID_SESSION)
        }

        val actorRole = runCatching { UserRole.fromStorage(actor.role) }.getOrNull()
        val actorStatus = runCatching { UserStatus.fromStorage(actor.status) }.getOrNull()
        if (actorRole != UserRole.OWNER || actorStatus != UserStatus.ACTIVE) {
            return AuthorizedOwnerCheck(rejection = AuthRejection.ACTOR_NOT_ACTIVE_OWNER)
        }

        return AuthorizedOwnerCheck(business = business)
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

    private fun OnboardingProgressEntity.toDomain(
        isConfigurationSatisfied: Boolean
    ): OnboardingStepProgress {
        return OnboardingStepProgress(
            id = id,
            businessId = businessId,
            stepCode = OnboardingStepCode.fromStorage(stepCode),
            status = OnboardingStepStatus.fromStorage(status),
            completedAt = completedAt,
            updatedAt = updatedAt,
            isConfigurationSatisfied = isConfigurationSatisfied
        )
    }

    private fun OnboardingProgressEntity.toDomainOrNull(
        isConfigurationSatisfied: Boolean
    ): OnboardingStepProgress? {
        val parsedCode = OnboardingStepCode.fromCodeOrNull(stepCode) ?: return null
        val parsedStatus = runCatching { OnboardingStepStatus.fromStorage(status) }.getOrNull()
            ?: return null
        return OnboardingStepProgress(
            id = id,
            businessId = businessId,
            stepCode = parsedCode,
            status = parsedStatus,
            completedAt = completedAt,
            updatedAt = updatedAt,
            isConfigurationSatisfied = isConfigurationSatisfied
        )
    }

    private fun SessionInvalidationReason.toListRejection(): OnboardingProgressListResult {
        return when (this) {
            SessionInvalidationReason.CLEARED -> OnboardingProgressListResult.UnauthenticatedSession
            SessionInvalidationReason.REPLACED -> OnboardingProgressListResult.InvalidSession
        }
    }

    private fun SessionInvalidationReason.toMutationRejection(): OnboardingStepMutationResult {
        return when (this) {
            SessionInvalidationReason.CLEARED -> OnboardingStepMutationResult.UnauthenticatedSession
            SessionInvalidationReason.REPLACED -> OnboardingStepMutationResult.InvalidSession
        }
    }
}
