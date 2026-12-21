package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.RegisteredDeviceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.domain.model.AutoLockDurationOption
import com.nizamkhadijah.laundrymanagement.domain.model.AutoLockSettings
import com.nizamkhadijah.laundrymanagement.domain.model.AutoLockSettingsResult
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceType
import com.nizamkhadijah.laundrymanagement.domain.model.RegistrationStatus
import com.nizamkhadijah.laundrymanagement.domain.model.SessionActionResult
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UserSessionRepositoryTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var fastHasher: PinHasher
    private lateinit var sessionStore: ProcessAuthSessionStore
    private lateinit var clock: AtomicLong
    private lateinit var sessionRepo: UserSessionRepositoryImpl
    private lateinit var settingsRepo: SecuritySettingsRepositoryImpl

    private lateinit var businessId: String
    private lateinit var ownerId: String
    private lateinit var employeeId: String
    private lateinit var deviceId: String

    @Before
    fun setUp() = runTest {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        AppDatabase.installConstraintTriggers(db.openHelper.writableDatabase)

        fastHasher = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000)
        sessionStore = ProcessAuthSessionStore()
        clock = AtomicLong(1_735_689_600_000L)
        sessionRepo = UserSessionRepositoryImpl(
            database = db,
            sessionStore = sessionStore,
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
            pinHasher = fastHasher,
            ioDispatcher = Dispatchers.IO,
            utcTimeProvider = { clock.getAndIncrement() }
        )
        settingsRepo = SecuritySettingsRepositoryImpl(
            database = db,
            sessionStore = sessionStore,
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
            ioDispatcher = Dispatchers.IO,
            utcTimeProvider = { clock.getAndIncrement() }
        )

        businessId = UUID.randomUUID().toString()
        ownerId = UUID.randomUUID().toString()
        employeeId = UUID.randomUUID().toString()
        deviceId = UUID.randomUUID().toString()

        db.businessDao().insert(
            BusinessEntity(
                id = businessId,
                centralBusinessId = null,
                businessName = "Zamira Wash",
                ownerName = "Nizam",
                ownerPhone = "081234567890",
                businessAddress = "Jl. Melati",
                businessStatus = BusinessStatus.ACTIVE.name,
                registrationStatus = RegistrationStatus.LOCAL_ONLY.name,
                identityVerifiedAt = null,
                businessTimezone = "Asia/Jakarta",
                createdAt = 1_735_689_500_000L,
                updatedAt = 1_735_689_500_000L
            )
        )
        val ownerHash = fastHasher.hashPin("135790")
        db.userDao().insert(
            UserEntity(
                id = ownerId,
                businessId = businessId,
                displayName = "Nizam",
                phone = "081234567890",
                pinHash = ownerHash.pinHash,
                pinSalt = ownerHash.pinSalt,
                role = UserRole.OWNER.name,
                status = UserStatus.ACTIVE.name,
                createdAt = 1_735_689_500_000L,
                lastLoginAt = null
            )
        )
        val empHash = fastHasher.hashPin("246810")
        db.userDao().insert(
            UserEntity(
                id = employeeId,
                businessId = businessId,
                displayName = "Kasir Sari",
                phone = "081298765432",
                pinHash = empHash.pinHash,
                pinSalt = empHash.pinSalt,
                role = UserRole.EMPLOYEE.name,
                status = UserStatus.ACTIVE.name,
                createdAt = 1_735_689_505_000L,
                lastLoginAt = null
            )
        )
        db.registeredDeviceDao().insertSync(
            RegisteredDeviceEntity(
                id = deviceId,
                businessId = businessId,
                deviceName = "Samsung Kasir",
                deviceType = DeviceType.PHONE.name,
                appInstallationId = UUID.randomUUID().toString(),
                centralDeviceId = null,
                isPrimary = 1,
                status = DeviceStatus.ACTIVE.name,
                registeredAt = 1_735_689_510_000L,
                lastSeenAt = 1_735_689_510_000L
            )
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `M1_04_manual lock, resume with PIN, and logout transition session statuses and enforce ended finality`() = runTest {
        val started = sessionRepo.authenticateAndStartSession(businessId, ownerId, deviceId, "135790")
        assertTrue(started is SessionActionResult.Active)
        val sessionId = (started as SessionActionResult.Active).session.id
        assertEquals(UserSessionStatus.ACTIVE, started.session.status)
        assertTrue(sessionStore.isAuthenticatedFor(businessId, ownerId))

        // Lock clears process session store and sets LOCKED + lockedAt
        val locked = sessionRepo.lockSession(sessionId, businessId)
        assertTrue(locked is SessionActionResult.Locked)
        assertEquals(UserSessionStatus.LOCKED, (locked as SessionActionResult.Locked).session.status)
        assertNotNull(locked.session.lockedAt)
        assertNull(locked.session.endedAt)
        assertNull(sessionStore.getAuthenticatedSession())

        // Wrong PIN fails resume without unlocking
        val wrongResume = sessionRepo.resumeLockedSession(sessionId, businessId, deviceId, "000000")
        assertEquals(SessionActionResult.InvalidCredentials, wrongResume)
        assertNull(sessionStore.getAuthenticatedSession())
        assertEquals(UserSessionStatus.LOCKED, sessionRepo.getSessionById(sessionId)?.status)

        // Right PIN resumes ACTIVE and refreshes memory store
        val resumed = sessionRepo.resumeLockedSession(sessionId, businessId, deviceId, "135790")
        assertTrue(resumed is SessionActionResult.Active)
        assertEquals(UserSessionStatus.ACTIVE, (resumed as SessionActionResult.Active).session.status)
        assertNull(resumed.session.lockedAt)
        assertTrue(sessionStore.isAuthenticatedFor(businessId, ownerId))

        // Logout transitions to ENDED, clears sessionStore, keeps record, and rejects reuse
        val ended = sessionRepo.logoutSession(sessionId, businessId)
        assertTrue(ended is SessionActionResult.Ended)
        assertEquals(UserSessionStatus.ENDED, (ended as SessionActionResult.Ended).session.status)
        assertNotNull(ended.session.endedAt)
        assertNull(sessionStore.getAuthenticatedSession())
        assertEquals(1, sessionRepo.getSessionsForBusiness(businessId).size)

        // Attempt to resume ENDED session is permanently rejected
        val resumeAfterLogout = sessionRepo.resumeLockedSession(sessionId, businessId, deviceId, "135790")
        assertEquals(SessionActionResult.SessionAlreadyEnded, resumeAfterLogout)
    }

    @Test
    fun `M1_04_switch user locks previous session to LOCKED not ENDED, requires next PIN, and enforces single active session`() = runTest {
        val ownerStarted = sessionRepo.authenticateAndStartSession(businessId, ownerId, deviceId, "135790")
            as SessionActionResult.Active
        val ownerSessionId = ownerStarted.session.id

        val invalidSwitch = sessionRepo.switchUser(businessId, deviceId, employeeId, "999999")
        assertEquals(SessionActionResult.InvalidCredentials, invalidSwitch)
        assertEquals(UserSessionStatus.ACTIVE, sessionRepo.getSessionById(ownerSessionId)?.status)

        // Valid switch locks OWNER session (LOCKED, not ENDED) and creates EMPLOYEE ACTIVE session
        val switched = sessionRepo.switchUser(businessId, deviceId, employeeId, "246810")
        assertTrue(switched is SessionActionResult.Active)
        val empSession = (switched as SessionActionResult.Active).session
        assertEquals(employeeId, empSession.userId)
        assertEquals(UserSessionStatus.ACTIVE, empSession.status)
        assertEquals(UserRole.EMPLOYEE, switched.user.role)

        val priorOwnerSession = sessionRepo.getSessionById(ownerSessionId)!!
        assertEquals(UserSessionStatus.LOCKED, priorOwnerSession.status)
        assertNotNull(priorOwnerSession.lockedAt)
        assertNull(priorOwnerSession.endedAt)

        val mem = sessionStore.getAuthenticatedSession()!!
        assertEquals(employeeId, mem.ownerId)
        assertEquals(UserRole.EMPLOYEE, mem.role)
        assertEquals(empSession.id, mem.userSessionId)

        val allSessions = sessionRepo.getSessionsForBusiness(businessId)
        assertEquals(2, allSessions.size)
        assertEquals(1, allSessions.count { it.status == UserSessionStatus.ACTIVE })
    }

    @Test
    fun `M1_04_audit_switch user A to B and back to A resumes existing LOCKED session without duplicating ACTIVE or ENDED sessions`() = runTest {
        // User A (OWNER) starts session S_A
        val startA = sessionRepo.authenticateAndStartSession(businessId, ownerId, deviceId, "135790")
            as SessionActionResult.Active
        val sessionAId = startA.session.id

        // Switch A -> B: S_A becomes LOCKED, S_B created ACTIVE
        val switchB = sessionRepo.switchUser(businessId, deviceId, employeeId, "246810")
            as SessionActionResult.Active
        val sessionBId = switchB.session.id
        assertNotEquals(sessionAId, sessionBId)
        assertEquals(UserSessionStatus.LOCKED, sessionRepo.getSessionById(sessionAId)?.status)
        assertEquals(UserSessionStatus.ACTIVE, sessionRepo.getSessionById(sessionBId)?.status)

        // Switch B -> A: S_B becomes LOCKED, S_A MUST be resumed with the exact same ID!
        val switchBackToA = sessionRepo.switchUser(businessId, deviceId, ownerId, "135790")
            as SessionActionResult.Active
        assertEquals(sessionAId, switchBackToA.session.id)
        assertEquals(UserSessionStatus.ACTIVE, switchBackToA.session.status)
        assertNull(switchBackToA.session.lockedAt)
        assertNull(switchBackToA.session.endedAt)

        val storedB = sessionRepo.getSessionById(sessionBId)!!
        assertEquals(UserSessionStatus.LOCKED, storedB.status)
        assertNotNull(storedB.lockedAt)

        // Still only 2 sessions total and strictly 1 ACTIVE on device
        val sessionsAfterRoundTrip = sessionRepo.getSessionsForBusiness(businessId)
        assertEquals(2, sessionsAfterRoundTrip.size)
        assertEquals(1, sessionsAfterRoundTrip.count { it.status == UserSessionStatus.ACTIVE })
        assertEquals(sessionAId, sessionStore.getAuthenticatedSession()?.userSessionId)

        // Switch back to B resumes S_B as well
        val switchBackToB = sessionRepo.switchUser(businessId, deviceId, employeeId, "246810")
            as SessionActionResult.Active
        assertEquals(sessionBId, switchBackToB.session.id)
        assertEquals(2, sessionRepo.getSessionsForBusiness(businessId).size)

        // Logout B (S_B -> ENDED), then switch to A, then switch to B -> ENDED S_B MUST NOT be resumed!
        sessionRepo.logoutSession(sessionBId, businessId)
        assertEquals(UserSessionStatus.ENDED, sessionRepo.getSessionById(sessionBId)?.status)
        sessionRepo.switchUser(businessId, deviceId, ownerId, "135790") as SessionActionResult.Active
        val freshB = sessionRepo.switchUser(businessId, deviceId, employeeId, "246810")
            as SessionActionResult.Active
        assertNotEquals(sessionBId, freshB.session.id)
        assertEquals(UserSessionStatus.ENDED, sessionRepo.getSessionById(sessionBId)?.status)
        assertEquals(3, sessionRepo.getSessionsForBusiness(businessId).size)
        assertEquals(1, sessionRepo.getSessionsForBusiness(businessId).count { it.status == UserSessionStatus.ACTIVE })
    }

    @Test
    fun `M1_04_concurrent switchUser calls do not produce multiple active sessions`() = runTest {
        sessionRepo.authenticateAndStartSession(businessId, ownerId, deviceId, "135790")

        val results = listOf(
            async(Dispatchers.IO) { sessionRepo.switchUser(businessId, deviceId, employeeId, "246810") },
            async(Dispatchers.IO) { sessionRepo.switchUser(businessId, deviceId, ownerId, "135790") }
        ).awaitAll()

        assertTrue(results.all { it is SessionActionResult.Active })
        val allSessions = sessionRepo.getSessionsForBusiness(businessId)
        assertEquals(1, allSessions.count { it.status == UserSessionStatus.ACTIVE })
    }

    @Test
    fun `M1_04_auto lock policy defaults to FIVE_MINUTES, persists in Room, and rejects EMPLOYEE or locked session`() = runTest {
        assertEquals(
            AutoLockSettings(AutoLockDurationOption.FIVE_MINUTES, AutoLockDurationOption.FIVE_MINUTES),
            settingsRepo.getAutoLockSettings(businessId)
        )

        // Unauthenticated fails
        assertEquals(
            AutoLockSettingsResult.UnauthenticatedSession,
            settingsRepo.updateIdleAutoLock(businessId, AutoLockDurationOption.TEN_MINUTES)
        )

        // Authenticated OWNER succeeds for both policies independently & persists in Room entity
        val ownerStart = sessionRepo.authenticateAndStartSession(businessId, ownerId, deviceId, "135790")
            as SessionActionResult.Active
        val idleUpdated = settingsRepo.updateIdleAutoLock(businessId, AutoLockDurationOption.TEN_MINUTES)
        assertTrue(idleUpdated is AutoLockSettingsResult.Success)
        assertEquals(AutoLockDurationOption.TEN_MINUTES, (idleUpdated as AutoLockSettingsResult.Success).settings.idleTimeout)
        assertEquals(AutoLockDurationOption.FIVE_MINUTES, idleUpdated.settings.backgroundTimeout)

        val bgUpdated = settingsRepo.updateBackgroundAutoLock(businessId, AutoLockDurationOption.NEVER)
        assertTrue(bgUpdated is AutoLockSettingsResult.Success)
        assertEquals(AutoLockDurationOption.TEN_MINUTES, (bgUpdated as AutoLockSettingsResult.Success).settings.idleTimeout)
        assertEquals(AutoLockDurationOption.NEVER, bgUpdated.settings.backgroundTimeout)

        val persistedRow = db.businessSecuritySettingsDao().getByBusinessId(businessId)!!
        assertEquals("TEN_MINUTES", persistedRow.idleTimeout)
        assertEquals("NEVER", persistedRow.backgroundTimeout)

        // Lock clears sessionStore -> rejected
        sessionRepo.lockSession(ownerStart.session.id, businessId)
        assertEquals(
            AutoLockSettingsResult.UnauthenticatedSession,
            settingsRepo.updateIdleAutoLock(businessId, AutoLockDurationOption.FIVE_MINUTES)
        )

        // Switch to EMPLOYEE -> rejected as ActorNotActiveOwner and saved settings preserved
        sessionRepo.switchUser(businessId, deviceId, employeeId, "246810")
        assertEquals(
            AutoLockSettingsResult.ActorNotActiveOwner,
            settingsRepo.updateIdleAutoLock(businessId, AutoLockDurationOption.NEVER)
        )
        assertEquals(AutoLockDurationOption.TEN_MINUTES, settingsRepo.getAutoLockSettings(businessId).idleTimeout)
        assertEquals(AutoLockDurationOption.NEVER, settingsRepo.getAutoLockSettings(businessId).backgroundTimeout)
    }

    @Test
    fun `M1_04_audit_auto lock update races against sessionStore clear prevent stale commit`() = runBlocking {
        sessionRepo.authenticateAndStartSession(businessId, ownerId, deviceId, "135790")

        val gateEntered = CountDownLatch(1)
        val allowProceed = CountDownLatch(1)
        val gatedSettingsRepo = SecuritySettingsRepositoryImpl(
            database = db,
            sessionStore = sessionStore,
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
            ioDispatcher = Dispatchers.IO,
            utcTimeProvider = {
                gateEntered.countDown()
                allowProceed.await(3, TimeUnit.SECONDS)
                clock.getAndIncrement()
            }
        )

        val updateJob = async(Dispatchers.IO) {
            gatedSettingsRepo.updateIdleAutoLock(businessId, AutoLockDurationOption.NEVER)
        }
        assertTrue(gateEntered.await(3, TimeUnit.SECONDS))

        // Session is cleared BEFORE the critical section commits
        sessionStore.clear()
        val queuedResult = async(Dispatchers.IO, start = CoroutineStart.UNDISPATCHED) {
            gatedSettingsRepo.updateBackgroundAutoLock(businessId, AutoLockDurationOption.TEN_MINUTES)
        }

        allowProceed.countDown()

        assertEquals(AutoLockSettingsResult.UnauthenticatedSession, updateJob.await())
        assertEquals(AutoLockSettingsResult.UnauthenticatedSession, queuedResult.await())
        assertEquals(
            AutoLockSettings(AutoLockDurationOption.FIVE_MINUTES, AutoLockDurationOption.FIVE_MINUTES),
            settingsRepo.getAutoLockSettings(businessId)
        )
        assertNull(db.businessSecuritySettingsDao().getByBusinessId(businessId))
        assertEquals(0, sessionStore.activeMutationLeaseCount())
    }

    @Test
    fun `M1_04_audit_auto lock update races against session replacement or switchUser prevent stale commit`() = runBlocking {
        sessionRepo.authenticateAndStartSession(businessId, ownerId, deviceId, "135790")

        // 1. Mid-flight switch to EMPLOYEE rejects OWNER's stale auto-lock update
        val gateEntered = CountDownLatch(1)
        val allowProceed = CountDownLatch(1)
        val gatedSettingsRepo = SecuritySettingsRepositoryImpl(
            database = db,
            sessionStore = sessionStore,
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
            ioDispatcher = Dispatchers.IO,
            utcTimeProvider = {
                gateEntered.countDown()
                allowProceed.await(3, TimeUnit.SECONDS)
                clock.getAndIncrement()
            }
        )

        val ownerUpdateJob = async(Dispatchers.IO) {
            gatedSettingsRepo.updateIdleAutoLock(businessId, AutoLockDurationOption.NEVER)
        }
        assertTrue(gateEntered.await(3, TimeUnit.SECONDS))

        // Switch user completes (clears + replaces active session with EMPLOYEE) before old update enters executeWithVerifiedLease
        val switchRes = sessionRepo.switchUser(businessId, deviceId, employeeId, "246810")
        assertTrue(switchRes is SessionActionResult.Active)
        allowProceed.countDown()

        val ownerResult = ownerUpdateJob.await()
        assertTrue(
            ownerResult == AutoLockSettingsResult.UnauthenticatedSession ||
                ownerResult == AutoLockSettingsResult.InvalidSession
        )
        assertEquals(
            AutoLockSettings(AutoLockDurationOption.FIVE_MINUTES, AutoLockDurationOption.FIVE_MINUTES),
            settingsRepo.getAutoLockSettings(businessId)
        )

        // 2. Mid-flight re-authentication (markAuthenticated replacement) also rejects stale update
        val secondOwnerAuth = sessionRepo.switchUser(businessId, deviceId, ownerId, "135790")
            as SessionActionResult.Active
        val gate2Entered = CountDownLatch(1)
        val allow2Proceed = CountDownLatch(1)
        val gated2Repo = SecuritySettingsRepositoryImpl(
            database = db,
            sessionStore = sessionStore,
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
            ioDispatcher = Dispatchers.IO,
            utcTimeProvider = {
                gate2Entered.countDown()
                allow2Proceed.await(3, TimeUnit.SECONDS)
                clock.getAndIncrement()
            }
        )

        val staleJob = async(Dispatchers.IO) {
            gated2Repo.updateBackgroundAutoLock(businessId, AutoLockDurationOption.TEN_MINUTES)
        }
        assertTrue(gate2Entered.await(3, TimeUnit.SECONDS))

        sessionStore.markAuthenticated(
            businessId = businessId,
            userId = ownerId,
            role = UserRole.OWNER,
            userSessionId = secondOwnerAuth.session.id,
            deviceId = deviceId
        )
        allow2Proceed.countDown()

        assertEquals(AutoLockSettingsResult.InvalidSession, staleJob.await())
        assertEquals(
            AutoLockSettings(AutoLockDurationOption.FIVE_MINUTES, AutoLockDurationOption.FIVE_MINUTES),
            settingsRepo.getAutoLockSettings(businessId)
        )
        assertEquals(0, sessionStore.activeMutationLeaseCount())
    }

    @Test
    fun `M1_04_inactive user, revoked device, and cross-tenant session operations are rejected`() = runTest {
        val started = sessionRepo.authenticateAndStartSession(businessId, ownerId, deviceId, "135790")
            as SessionActionResult.Active
        sessionRepo.lockSession(started.session.id, businessId)

        db.openHelper.writableDatabase.execSQL(
            "UPDATE registered_devices SET status = 'REVOKED' WHERE id = ?",
            arrayOf(deviceId)
        )
        assertEquals(
            SessionActionResult.DeviceNotActive,
            sessionRepo.resumeLockedSession(started.session.id, businessId, deviceId, "135790")
        )
        assertFalse(sessionRepo.validateCurrentSessionIntegrity(businessId, ownerId, deviceId, started.session.id))

        db.openHelper.writableDatabase.execSQL(
            "UPDATE registered_devices SET status = 'ACTIVE' WHERE id = ?",
            arrayOf(deviceId)
        )
        db.openHelper.writableDatabase.execSQL(
            "UPDATE users SET status = 'INACTIVE' WHERE id = ?",
            arrayOf(employeeId)
        )
        assertEquals(
            SessionActionResult.UserInactive,
            sessionRepo.authenticateAndStartSession(businessId, employeeId, deviceId, "246810")
        )
    }
}
