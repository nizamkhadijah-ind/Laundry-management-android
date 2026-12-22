package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.AuditActorType
import com.nizamkhadijah.laundrymanagement.domain.model.AuditEntityType
import com.nizamkhadijah.laundrymanagement.domain.model.AuditLogQueryResult
import com.nizamkhadijah.laundrymanagement.domain.model.AutoLockDurationOption
import com.nizamkhadijah.laundrymanagement.domain.model.AutoLockSettingsResult
import com.nizamkhadijah.laundrymanagement.domain.model.Business
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceRegistrationResult
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceType
import com.nizamkhadijah.laundrymanagement.domain.model.EmployeeCreationResult
import com.nizamkhadijah.laundrymanagement.domain.model.EmployeePinResetResult
import com.nizamkhadijah.laundrymanagement.domain.model.EmployeeStatusUpdateResult
import com.nizamkhadijah.laundrymanagement.domain.model.EmployeeUpdateResult
import com.nizamkhadijah.laundrymanagement.domain.model.FirstLoginPinChangeResult
import com.nizamkhadijah.laundrymanagement.domain.model.InitialSetupInput
import com.nizamkhadijah.laundrymanagement.domain.model.InitialSetupResult
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.PinVerificationResult
import com.nizamkhadijah.laundrymanagement.domain.model.SessionActionResult
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.security.AuditPayloadSerializer
import com.nizamkhadijah.laundrymanagement.domain.security.InstallationIdentityStore
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import java.io.File
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLog

@RunWith(RobolectricTestRunner::class)
class AuditLogAndLifecycleIntegrationTest {

    private class InMemoryInstallStore(
        private val id: String = UUID.randomUUID().toString()
    ) : InstallationIdentityStore {
        override suspend fun getOrCreateInstallationId(): String = id
    }

    private data class Env(
        val db: AppDatabase,
        val dbFile: File,
        val sessionStore: ProcessAuthSessionStore,
        val onboardingRepo: OnboardingRepositoryImpl,
        val deviceRepo: DeviceRepositoryImpl,
        val sessionRepo: UserSessionRepositoryImpl,
        val userRepo: UserRepositoryImpl,
        val permRepo: UserPermissionRepositoryImpl,
        val settingsRepo: SecuritySettingsRepositoryImpl,
        val auditRepo: AuditLogRepositoryImpl,
        val business: Business,
        val owner: User,
        val deviceId: String,
        val ownerSessionId: String
    ) : AutoCloseable {
        override fun close() {
            db.close()
            dbFile.delete()
            File("${dbFile.absolutePath}-wal").delete()
            File("${dbFile.absolutePath}-shm").delete()
        }
    }

    private suspend fun createReadyEnv(): Env {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = File(context.cacheDir, "audit_int_${UUID.randomUUID()}.db")
        val db = Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
            .addCallback(AppDatabase.constraintCallback)
            .build()
        val clock = AtomicLong(1_735_689_600_000L)
        val hasher = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000)
        val sessionStore = ProcessAuthSessionStore()
        val onboardingRepo = OnboardingRepositoryImpl(db, hasher, Dispatchers.IO, { clock.getAndIncrement() }, databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }))
        val deviceRepo = DeviceRepositoryImpl(
            database = db,
            installationIdentityStore = InMemoryInstallStore(),
            ioDispatcher = Dispatchers.IO,
            utcTimeProvider = { clock.getAndIncrement() },
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
        )
        val sessionRepo = UserSessionRepositoryImpl(db, sessionStore, DatabaseOperationCoordinator(isMainThread = { false }), hasher, Dispatchers.IO, { clock.getAndIncrement() })
        val userRepo = UserRepositoryImpl(
            userDao = db.userDao(),
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
            pinHasher = hasher,
            ioDispatcher = Dispatchers.IO,
            utcTimeProvider = { clock.getAndIncrement() },
            database = db,
            sessionStore = sessionStore
        )
        val permRepo = UserPermissionRepositoryImpl(
            database = db,
            sessionStore = sessionStore,
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
            ioDispatcher = Dispatchers.IO,
            utcTimeProvider = { clock.getAndIncrement() }
        )
        val settingsRepo = SecuritySettingsRepositoryImpl(
            database = db,
            sessionStore = sessionStore,
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
            ioDispatcher = Dispatchers.IO,
            utcTimeProvider = { clock.getAndIncrement() }
        )
        val auditRepo = AuditLogRepositoryImpl(
            database = db,
            sessionStore = sessionStore,
            ioDispatcher = Dispatchers.IO,
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
        )

        val setup = onboardingRepo.submitInitialSetup(
            InitialSetupInput(
                businessName = "Zamira Audit Wash",
                ownerName = "Nizam",
                ownerPhone = "08123456789",
                businessAddress = "Jl. Melati",
                pin = "123456",
                confirmPin = "123456"
            )
        ) as InitialSetupResult.Success

        val devResult = deviceRepo.ensureCurrentDeviceRegistered(
            businessId = setup.outcome.business.id,
            deviceName = "Pixel 8",
            deviceType = DeviceType.PHONE
        ) as DeviceRegistrationResult.Success

        val sessionResult = sessionRepo.startSessionAfterSetup(
            businessId = setup.outcome.business.id,
            userId = setup.outcome.owner.id,
            deviceId = devResult.device.id
        ) as SessionActionResult.Active

        return Env(
            db = db,
            dbFile = dbFile,
            sessionStore = sessionStore,
            onboardingRepo = onboardingRepo,
            deviceRepo = deviceRepo,
            sessionRepo = sessionRepo,
            userRepo = userRepo,
            permRepo = permRepo,
            settingsRepo = settingsRepo,
            auditRepo = auditRepo,
            business = setup.outcome.business,
            owner = setup.outcome.owner,
            deviceId = devResult.device.id,
            ownerSessionId = sessionResult.session.id
        )
    }

    @Test
    fun `payload serializer produces versioned envelope and fails closed on secrets or non-allowlisted fields`() {
        val validJson = AuditPayloadSerializer.serializeForAction(
            action = AuditAction.EMPLOYEE_CREATED,
            fields = mapOf(
                "user_id" to "emp-1",
                "role" to "EMPLOYEE",
                "status" to "ACTIVE",
                "display_name" to "Siti",
                "phone" to null,
                "must_change_pin" to true
            )
        )!!
        val parsed = AuditPayloadSerializer.parseEnvelope(validJson)
        assertEquals(1, parsed.schemaVersion)
        assertEquals("emp-1", parsed.data["user_id"])
        assertEquals(true, parsed.data["must_change_pin"])

        val forbiddenKeys = listOf(
            "pin",
            "temporary_pin",
            "new_pin",
            "old_pin",
            "pin_hash",
            "pin_salt",
            "password",
            "token",
            "secret",
            "key_material",
            "private_key"
        )
        forbiddenKeys.forEach { badKey ->
            var rejected = false
            try {
                AuditPayloadSerializer.serializeForAction(
                    action = AuditAction.EMPLOYEE_CREATED,
                    fields = mapOf(badKey to "123456")
                )
            } catch (_: IllegalArgumentException) {
                rejected = true
            }
            assertTrue("Field sensitif $badKey wajib ditolak", rejected)
        }

        var unknownRejected = false
        try {
            AuditPayloadSerializer.serializeForAction(
                action = AuditAction.EMPLOYEE_UPDATED,
                fields = mapOf("role" to "OWNER")
            )
        } catch (_: IllegalArgumentException) {
            unknownRejected = true
        }
        assertTrue("Field di luar allowlist wajib ditolak", unknownRejected)
    }

    @Test
    fun `employee lifecycle, permissions, sessions, switch correlation, security settings, and zero secrets in logs`() = runBlocking {
        ShadowLog.clear()
        createReadyEnv().use { env ->
            // Initial setup produced DEVICE_REGISTERED (SYSTEM) and SESSION_STARTED (USER)
            val initialLogs = env.db.auditLogDao().getByBusinessId(env.business.id)
            assertEquals(2, initialLogs.size)
            val deviceAudit = initialLogs.first { it.action == AuditAction.DEVICE_REGISTERED }
            assertEquals(AuditActorType.SYSTEM.name, deviceAudit.actorType)
            assertNull(deviceAudit.actorUserId)
            assertEquals(env.deviceId, deviceAudit.deviceId)
            assertEquals(1, AuditPayloadSerializer.parseEnvelope(deviceAudit.afterData!!).schemaVersion)

            // Re-ensuring existing device does NOT duplicate DEVICE_REGISTERED
            val repeatDev = env.deviceRepo.ensureCurrentDeviceRegistered(env.business.id, "Pixel 8 Updated", DeviceType.PHONE)
            assertTrue(repeatDev is DeviceRegistrationResult.Success)
            assertEquals(2, withContext(Dispatchers.IO) { env.db.auditLogDao().countByBusinessIdSync(env.business.id) })

            // 1. Create employee
            val createRes = env.userRepo.createEmployee("Kasir Budi", "08120000111") as EmployeeCreationResult.Created
            val empId = createRes.outcome.user.id
            val tempPin1 = createRes.outcome.temporaryPin

            // 2. Update employee displayName & phone + no-op repeat doesn't duplicate
            val updRes = env.userRepo.updateEmployee(empId, "Kasir Budi Santoso", "08120000222") as EmployeeUpdateResult.Updated
            assertEquals("Kasir Budi Santoso", updRes.user.displayName)
            assertEquals("08120000222", updRes.user.phone)
            env.userRepo.updateEmployee(empId, "Kasir Budi Santoso", "08120000222") as EmployeeUpdateResult.Updated

            // 3. Grant & revoke permissions (with no-op idempotency)
            assertTrue(env.permRepo.setPermission(env.business.id, empId, PermissionCode.ORDER_CREATE, true) is PermissionMutationResult.Updated)
            assertTrue(env.permRepo.setPermission(env.business.id, empId, PermissionCode.ORDER_CREATE, true) is PermissionMutationResult.Updated)
            assertTrue(env.permRepo.revokePermission(env.business.id, empId, PermissionCode.ORDER_CREATE) is PermissionMutationResult.Revoked)
            assertTrue(env.permRepo.revokePermission(env.business.id, empId, PermissionCode.ORDER_CREATE) is PermissionMutationResult.Revoked)

            // 4. Security settings update + idempotent no-op
            assertTrue(env.settingsRepo.updateIdleAutoLock(env.business.id, AutoLockDurationOption.TEN_MINUTES) is AutoLockSettingsResult.Success)
            assertTrue(env.settingsRepo.updateIdleAutoLock(env.business.id, AutoLockDurationOption.TEN_MINUTES) is AutoLockSettingsResult.Success)

            // 5. Switch user Owner -> Employee (creates shared correlation_id) + cold start reconciliation + first login PIN change
            val switchToEmp = env.sessionRepo.switchUser(env.business.id, env.deviceId, empId, tempPin1) as SessionActionResult.Active
            val empSessionId = switchToEmp.session.id

            // Heartbeat & wrong PIN must NOT produce any audit logs
            val countBeforeNoise = withContext(Dispatchers.IO) { env.db.auditLogDao().countByBusinessIdSync(env.business.id) }
            env.sessionRepo.recordUserActivity(empSessionId, env.business.id)
            assertTrue(env.sessionRepo.switchUser(env.business.id, env.deviceId, env.owner.id, "999999") is SessionActionResult.InvalidCredentials)
            assertEquals(countBeforeNoise, withContext(Dispatchers.IO) { env.db.auditLogDao().countByBusinessIdSync(env.business.id) })

            // Employee first-login PIN change
            val newEmpPin = "258014"
            val pinChangeRes = env.userRepo.changeTemporaryPinOnFirstLogin(newEmpPin, newEmpPin)
            assertTrue(pinChangeRes is FirstLoginPinChangeResult.Success)

            // Owner-gated AuditLogRepository rejects EMPLOYEE!
            assertEquals(AuditLogQueryResult.ActorNotActiveOwner, env.auditRepo.getAuditLogsForCurrentBusiness(env.business.id))

            // Switch back Employee -> Owner
            val switchBackOwner = env.sessionRepo.switchUser(env.business.id, env.deviceId, env.owner.id, "123456") as SessionActionResult.Active
            assertEquals(env.ownerSessionId, switchBackOwner.session.id)

            // Reset employee PIN (ends employee's locked session!)
            val resetRes = env.userRepo.resetEmployeePin(empId) as EmployeePinResetResult.Reset
            val tempPin2 = resetRes.outcome.temporaryPin
            assertTrue(resetRes.outcome.user.mustChangePin)
            assertEquals(1, resetRes.outcome.revokedSessionsCount)
            assertTrue(env.userRepo.verifyUserPin(empId, newEmpPin) is PinVerificationResult.InvalidCredentials)
            assertTrue(env.userRepo.verifyUserPin(empId, tempPin2) is PinVerificationResult.Verified)

            // Owner lock, resume, deactivate employee, activate employee, logout
            assertTrue(env.sessionRepo.lockSession(env.ownerSessionId, env.business.id) is SessionActionResult.Locked)
            assertTrue(env.sessionRepo.lockSession(env.ownerSessionId, env.business.id) is SessionActionResult.Locked)
            assertTrue(env.sessionRepo.resumeLockedSession(env.ownerSessionId, env.business.id, env.deviceId, "123456") is SessionActionResult.Active)

            // Start employee session via authenticateAndStartSession then deactivate employee -> ends session atomically
            env.sessionRepo.authenticateAndStartSession(env.business.id, empId, env.deviceId, tempPin2)
            env.sessionRepo.authenticateAndStartSession(env.business.id, env.owner.id, env.deviceId, "123456")
            // Also have an active/locked session on emp: deactivate sets status INACTIVE + ends emp's locked session
            val deactRes = env.userRepo.updateEmployeeStatus(empId, UserStatus.INACTIVE) as EmployeeStatusUpdateResult.Updated
            assertEquals(UserStatus.INACTIVE, deactRes.user.status)
            val reactRes = env.userRepo.updateEmployeeStatus(empId, UserStatus.ACTIVE) as EmployeeStatusUpdateResult.Updated
            assertEquals(UserStatus.ACTIVE, reactRes.user.status)

            // Query via AuditLogRepository while OWNER is active
            val ownerLogs = (env.auditRepo.getAuditLogsForCurrentBusiness(env.business.id, 200) as AuditLogQueryResult.Success).logs
            val actions = ownerLogs.map { it.action }.toSet()
            assertTrue(
                actions.containsAll(
                    listOf(
                        AuditAction.DEVICE_REGISTERED,
                        AuditAction.SESSION_STARTED,
                        AuditAction.EMPLOYEE_CREATED,
                        AuditAction.EMPLOYEE_UPDATED,
                        AuditAction.USER_PERMISSION_GRANTED,
                        AuditAction.USER_PERMISSION_REVOKED,
                        AuditAction.BUSINESS_SECURITY_SETTINGS_UPDATED,
                        AuditAction.SESSION_LOCKED,
                        AuditAction.USER_SWITCHED,
                        AuditAction.USER_PIN_CHANGED,
                        AuditAction.SESSION_UNLOCKED,
                        AuditAction.EMPLOYEE_PIN_RESET,
                        AuditAction.EMPLOYEE_DEACTIVATED,
                        AuditAction.EMPLOYEE_ACTIVATED
                    )
                )
            )

            // Logout & verify SESSION_ENDED + unauthenticated query guard
            assertTrue(env.sessionRepo.logoutSession(env.ownerSessionId, env.business.id) is SessionActionResult.Ended)
            assertEquals(AuditLogQueryResult.UnauthenticatedSession, env.auditRepo.getAuditLogsForCurrentBusiness(env.business.id))

            // Cold start reconciliation locks any remaining active session as SYSTEM
            env.sessionRepo.authenticateAndStartSession(env.business.id, env.owner.id, env.deviceId, "123456")
            env.sessionStore.clear()
            env.sessionRepo.reconcileColdStartSessions(env.business.id)

            val allPersistedLogs = env.db.auditLogDao().getByBusinessId(env.business.id, 200)
            assertTrue(allPersistedLogs.any { it.action == AuditAction.SESSION_ENDED })
            assertTrue(allPersistedLogs.any { it.action == AuditAction.SESSION_LOCKED && it.actorType == AuditActorType.SYSTEM.name && it.reason == "COLD_START_RECONCILIATION" })

            // Verify USER_SWITCHED correlation_id ties lock + start/unlock + switch
            val switchLog = allPersistedLogs.first { it.action == AuditAction.USER_SWITCHED && it.entityId == empSessionId }
            assertNotNull(switchLog.correlationId)
            val correlated = allPersistedLogs.filter { it.correlationId == switchLog.correlationId }
            assertEquals(3, correlated.size)

            // Verify zero plaintext PIN / hash / salt anywhere in audit payloads or ShadowLog
            val empEntity = env.db.userDao().getUserById(empId)!!
            val sensitiveValues = listOf("123456", tempPin1, tempPin2, newEmpPin, empEntity.pinHash, empEntity.pinSalt)
            allPersistedLogs.forEach { log ->
                val combined = "${log.beforeData.orEmpty()} ${log.afterData.orEmpty()} ${log.reason.orEmpty()}"
                sensitiveValues.forEach { secret ->
                    assertFalse("Data sensitif bocor ke audit log ${log.action}", combined.contains(secret))
                }
            }
            val loggedText = ShadowLog.getLogs().joinToString("\n") { "${it.tag}:${it.msg}" }
            sensitiveValues.forEach { secret ->
                assertFalse("Data sensitif bocor ke ShadowLog", loggedText.contains(secret))
            }
        }
    }

    @Test
    fun `audit insert failure rolls back employee, permission, device, session, and settings mutations atomically`() = runBlocking {
        createReadyEnv().use { env ->
            val empBefore = (env.userRepo.createEmployee("Kasir Rollback", null) as EmployeeCreationResult.Created).outcome.user
            assertTrue(env.settingsRepo.updateIdleAutoLock(env.business.id, AutoLockDurationOption.TEN_MINUTES) is AutoLockSettingsResult.Success)
            val initialUserCount = env.db.userDao().countAll()
            val initialPermCount = env.db.userPermissionDao().countAll()
            val initialAuditCount = env.db.auditLogDao().countAll()
            val initialSettings = env.db.businessSecuritySettingsDao().getByBusinessId(env.business.id)!!

            // Install temporary abort trigger simulating audit write failure
            val sqliteDb = env.db.openHelper.writableDatabase
            sqliteDb.execSQL(
                """
                CREATE TRIGGER `trg_test_fail_audit_insert`
                BEFORE INSERT ON `audit_logs`
                BEGIN
                    SELECT RAISE(ABORT, 'simulated audit insert failure');
                END
                """.trimIndent()
            )

            val createRes = env.userRepo.createEmployee("Harus Rollback", "08120009999")
            assertTrue(createRes is EmployeeCreationResult.DatabaseError)
            assertEquals(initialUserCount, env.db.userDao().countAll())

            val updRes = env.userRepo.updateEmployee(empBefore.id, "Nama Batal", "0899999")
            assertTrue(updRes is EmployeeUpdateResult.DatabaseError)
            assertEquals("Kasir Rollback", env.db.userDao().getUserById(empBefore.id)!!.displayName)

            val statusRes = env.userRepo.updateEmployeeStatus(empBefore.id, UserStatus.INACTIVE)
            assertTrue(statusRes is EmployeeStatusUpdateResult.DatabaseError)
            assertEquals("ACTIVE", env.db.userDao().getUserById(empBefore.id)!!.status)

            val resetRes = env.userRepo.resetEmployeePin(empBefore.id)
            assertTrue(resetRes is EmployeePinResetResult.DatabaseError)
            assertEquals(empBefore.mustChangePin, env.db.userDao().getUserById(empBefore.id)!!.mustChangePin == 1)

            val permRes = env.permRepo.setPermission(env.business.id, empBefore.id, PermissionCode.ORDER_CREATE, true)
            assertTrue(permRes is PermissionMutationResult.DatabaseError)
            assertEquals(initialPermCount, env.db.userPermissionDao().countAll())

            val setRes = env.settingsRepo.updateIdleAutoLock(env.business.id, AutoLockDurationOption.NEVER)
            assertTrue(setRes is AutoLockSettingsResult.StorageError)
            assertEquals(initialSettings.idleTimeout, env.db.businessSecuritySettingsDao().getByBusinessId(env.business.id)!!.idleTimeout)

            val lockRes = env.sessionRepo.lockSession(env.ownerSessionId, env.business.id)
            assertTrue(lockRes is SessionActionResult.DatabaseError)
            assertEquals("ACTIVE", env.db.userSessionDao().getSessionById(env.ownerSessionId)!!.status)

            assertEquals(initialAuditCount, env.db.auditLogDao().countAll())

            // Device registration rollback check on fresh business
            sqliteDb.execSQL("DROP TRIGGER `trg_test_fail_audit_insert`")
            val otherBizId = UUID.randomUUID().toString()
            sqliteDb.execSQL(
                """
                INSERT INTO businesses (
                    id, central_business_id, business_name, owner_name, owner_phone,
                    business_address, business_status, registration_status, identity_verified_at,
                    business_timezone, created_at, updated_at
                ) VALUES (?, NULL, 'Biz Rollback', 'Owner', NULL, NULL, 'ACTIVE', 'LOCAL_ONLY', NULL, 'Asia/Jakarta', 1735689600000, 1735689600000)
                """.trimIndent(),
                arrayOf(otherBizId)
            )
            sqliteDb.execSQL(
                """
                CREATE TRIGGER `trg_test_fail_audit_insert`
                BEFORE INSERT ON `audit_logs`
                BEGIN
                    SELECT RAISE(ABORT, 'simulated audit insert failure');
                END
                """.trimIndent()
            )
            val devRes = env.deviceRepo.ensureCurrentDeviceRegistered(otherBizId, "Rollback Device", DeviceType.PHONE)
            assertTrue(devRes is DeviceRegistrationResult.DatabaseError)
            assertNull(env.db.registeredDeviceDao().getPrimaryActiveDevice(otherBizId))
        }
    }

    @Test
    fun `owner-only audit log query guard rejects cross-tenant access and cleared session`() = runBlocking {
        createReadyEnv().use { env ->
            assertEquals(
                AuditLogQueryResult.TenantMismatch,
                env.auditRepo.getAuditLogsForCurrentBusiness(UUID.randomUUID().toString())
            )
            assertEquals(
                AuditLogQueryResult.TenantMismatch,
                env.auditRepo.getAuditLogsForEntity(UUID.randomUUID().toString(), AuditEntityType.USER, env.owner.id)
            )
            assertEquals(
                AuditLogQueryResult.TenantMismatch,
                env.auditRepo.getAuditLogsForActor(UUID.randomUUID().toString(), env.owner.id)
            )

            env.sessionStore.clear()
            assertEquals(
                AuditLogQueryResult.UnauthenticatedSession,
                env.auditRepo.getAuditLogsForCurrentBusiness(env.business.id)
            )
        }
    }

    @Test
    fun `audit insert failure preserves in-memory session, leases, target sessions, and PIN state across session and employee mutations`() = runBlocking {
        createReadyEnv().use { env ->
            // Create employee, let employee log in once (creating an employee DB session), then switch back to OWNER
            val empCreated = env.userRepo.createEmployee("Kasir Session Guard", "08123334444") as EmployeeCreationResult.Created
            val empId = empCreated.outcome.user.id
            val tempPin = empCreated.outcome.temporaryPin

            val empSwitch = env.sessionRepo.switchUser(env.business.id, env.deviceId, empId, tempPin) as SessionActionResult.Active
            val empSessionId = empSwitch.session.id
            val ownerSwitch = env.sessionRepo.switchUser(env.business.id, env.deviceId, env.owner.id, "123456") as SessionActionResult.Active
            assertEquals(env.ownerSessionId, ownerSwitch.session.id)

            val initialSessionCount = env.db.userSessionDao().getSessionsForBusiness(env.business.id).size
            val initialAuditCount = env.db.auditLogDao().countAll()

            val sqliteDb = env.db.openHelper.writableDatabase
            sqliteDb.execSQL(
                """
                CREATE TRIGGER `trg_test_fail_audit_insert`
                BEFORE INSERT ON `audit_logs`
                BEGIN
                    SELECT RAISE(ABORT, 'simulated audit insert failure');
                END
                """.trimIndent()
            )

            // Acquire a lease for OWNER before failing session invalidation calls
            val ownerLease = env.sessionStore.acquireMutationLease()!!
            assertTrue(ownerLease.isStillValid())

            try {
                // 1. lockSession failure MUST roll back DB AND MUST NOT clear sessionStore or invalidate lease!
                val lockRes = env.sessionRepo.lockSession(env.ownerSessionId, env.business.id)
                assertTrue(lockRes is SessionActionResult.DatabaseError)
                assertEquals("ACTIVE", env.db.userSessionDao().getSessionById(env.ownerSessionId)!!.status)
                assertNotNull("In-memory session must not leak invalidation on rolled-back lockSession", env.sessionStore.getAuthenticatedSession())
                assertEquals(env.ownerSessionId, env.sessionStore.getAuthenticatedSession()!!.userSessionId)
                assertTrue("Existing lease must remain valid after rolled-back lockSession", ownerLease.isStillValid())

                // 2. lockActiveSessionOnDevice failure MUST roll back DB AND MUST NOT clear sessionStore!
                val lockDevRes = env.sessionRepo.lockActiveSessionOnDevice(env.business.id, env.deviceId)
                assertTrue(lockDevRes is SessionActionResult.DatabaseError)
                assertEquals("ACTIVE", env.db.userSessionDao().getSessionById(env.ownerSessionId)!!.status)
                assertNotNull(env.sessionStore.getAuthenticatedSession())
                assertTrue(ownerLease.isStillValid())

                // 3. logoutSession failure MUST roll back DB AND MUST NOT clear sessionStore!
                val logoutRes = env.sessionRepo.logoutSession(env.ownerSessionId, env.business.id)
                assertTrue(logoutRes is SessionActionResult.DatabaseError)
                assertEquals("ACTIVE", env.db.userSessionDao().getSessionById(env.ownerSessionId)!!.status)
                assertNotNull("In-memory session must not be cleared on rolled-back logoutSession", env.sessionStore.getAuthenticatedSession())
                assertTrue(ownerLease.isStillValid())

                // 4. switchUser failure MUST roll back prior session lock + target unlock AND preserve OWNER sessionStore!
                val switchFailRes = env.sessionRepo.switchUser(env.business.id, env.deviceId, empId, tempPin)
                assertTrue(switchFailRes is SessionActionResult.DatabaseError)
                assertEquals("ACTIVE", env.db.userSessionDao().getSessionById(env.ownerSessionId)!!.status)
                assertEquals("LOCKED", env.db.userSessionDao().getSessionById(empSessionId)!!.status)
                assertEquals(env.owner.id, env.sessionStore.getAuthenticatedSession()?.ownerId)
                assertTrue(ownerLease.isStillValid())

                // 5. authenticateAndStartSession failure MUST roll back AND preserve existing OWNER sessionStore!
                val authFailRes = env.sessionRepo.authenticateAndStartSession(env.business.id, empId, env.deviceId, tempPin)
                assertTrue(authFailRes is SessionActionResult.DatabaseError)
                assertEquals(initialSessionCount, env.db.userSessionDao().getSessionsForBusiness(env.business.id).size)
                assertEquals("ACTIVE", env.db.userSessionDao().getSessionById(env.ownerSessionId)!!.status)
                assertEquals(env.owner.id, env.sessionStore.getAuthenticatedSession()?.ownerId)
                assertTrue(ownerLease.isStillValid())

                // 6. deactivate & resetEmployeePin failure MUST NOT end employee's LOCKED session!
                val deactFail = env.userRepo.updateEmployeeStatus(empId, UserStatus.INACTIVE)
                assertTrue(deactFail is EmployeeStatusUpdateResult.DatabaseError)
                assertEquals("ACTIVE", env.db.userDao().getUserById(empId)!!.status)
                assertEquals("LOCKED", env.db.userSessionDao().getSessionById(empSessionId)!!.status)

                val resetFail = env.userRepo.resetEmployeePin(empId)
                assertTrue(resetFail is EmployeePinResetResult.DatabaseError)
                assertEquals("LOCKED", env.db.userSessionDao().getSessionById(empSessionId)!!.status)
                assertTrue(env.userRepo.verifyUserPin(empId, tempPin) is PinVerificationResult.Verified)
            } finally {
                ownerLease.close()
            }

            // 7. resumeLockedSession failure when unauthenticated MUST stay LOCKED & keep sessionStore null
            sqliteDb.execSQL("DROP TRIGGER `trg_test_fail_audit_insert`")
            assertTrue(env.sessionRepo.lockSession(env.ownerSessionId, env.business.id) is SessionActionResult.Locked)
            assertNull(env.sessionStore.getAuthenticatedSession())
            val countBeforeResumeFail = env.db.auditLogDao().countAll()

            sqliteDb.execSQL(
                """
                CREATE TRIGGER `trg_test_fail_audit_insert`
                BEFORE INSERT ON `audit_logs`
                BEGIN
                    SELECT RAISE(ABORT, 'simulated audit insert failure');
                END
                """.trimIndent()
            )
            val resumeFail = env.sessionRepo.resumeLockedSession(env.ownerSessionId, env.business.id, env.deviceId, "123456")
            assertTrue(resumeFail is SessionActionResult.DatabaseError)
            assertEquals("LOCKED", env.db.userSessionDao().getSessionById(env.ownerSessionId)!!.status)
            assertNull(env.sessionStore.getAuthenticatedSession())
            assertEquals(countBeforeResumeFail, env.db.auditLogDao().countAll())

            // 8. changeTemporaryPinOnFirstLogin failure MUST roll back PIN & keep must_change_pin = 1
            sqliteDb.execSQL("DROP TRIGGER `trg_test_fail_audit_insert`")
            assertTrue(env.sessionRepo.switchUser(env.business.id, env.deviceId, empId, tempPin) is SessionActionResult.Active)
            sqliteDb.execSQL(
                """
                CREATE TRIGGER `trg_test_fail_audit_insert`
                BEFORE INSERT ON `audit_logs`
                BEGIN
                    SELECT RAISE(ABORT, 'simulated audit insert failure');
                END
                """.trimIndent()
            )
            val pinChangeFail = env.userRepo.changeTemporaryPinOnFirstLogin("369258", "369258")
            assertTrue(pinChangeFail is FirstLoginPinChangeResult.DatabaseError)
            assertEquals(1, env.db.userDao().getUserById(empId)!!.mustChangePin)
            assertTrue(env.userRepo.verifyUserPin(empId, tempPin) is PinVerificationResult.Verified)
            assertTrue(env.userRepo.verifyUserPin(empId, "369258") is PinVerificationResult.InvalidCredentials)
            assertTrue(initialAuditCount <= env.db.auditLogDao().countAll())
        }
    }

    @Test
    fun `CancellationException propagates cleanly instead of being swallowed as DatabaseError`() = runBlocking {
        createReadyEnv().use { env ->
            val entered = CountDownLatch(1)
            val release = CountDownLatch(1)
            val blockingPermRepo = UserPermissionRepositoryImpl(
                database = env.db,
                sessionStore = env.sessionStore,
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                ioDispatcher = Dispatchers.IO,
                utcTimeProvider = {
                    entered.countDown()
                    release.await()
                    System.currentTimeMillis()
                }
            )
            val emp = (env.userRepo.createEmployee("Kasir Cancel", null) as EmployeeCreationResult.Created).outcome.user

            val job = async(Dispatchers.IO) {
                blockingPermRepo.setPermission(env.business.id, emp.id, PermissionCode.ORDER_CREATE, true)
            }
            try {
                val enteredSuccess = entered.await(10, TimeUnit.SECONDS)
                if (!enteredSuccess) {
                    throw AssertionError(
                        "Latch entered timed out after 10s in CI. Job active: ${job.isActive}, completed: ${job.isCompleted}, cancelled: ${job.isCancelled}"
                    )
                }
                job.cancel()
            } finally {
                release.countDown()
            }
            job.join()
            assertTrue("Coroutine job must end cancelled", job.isCancelled)

            // Verify dependency-thrown CancellationException propagates cleanly without being swallowed as StorageError/DatabaseError
            val cancellingSettingsRepo = SecuritySettingsRepositoryImpl(
                database = env.db,
                sessionStore = env.sessionStore,
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                ioDispatcher = Dispatchers.IO,
                utcTimeProvider = {
                    throw CancellationException("Simulated cancellation from time provider")
                }
            )
            val exceptionJob = async(Dispatchers.IO) {
                cancellingSettingsRepo.updateIdleAutoLock(env.business.id, AutoLockDurationOption.NEVER)
            }
            var caughtDependencyCancellation = false
            try {
                exceptionJob.await()
            } catch (e: CancellationException) {
                assertEquals("Simulated cancellation from time provider", e.message)
                caughtDependencyCancellation = true
            } catch (e: Exception) {
                throw AssertionError("Expected CancellationException from dependency but caught ${e::class.java.simpleName}: ${e.message}", e)
            }
            assertTrue("Dependency CancellationException must propagate rather than turn into StorageError", caughtDependencyCancellation)
        }
    }
}
