package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.RegisteredDeviceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserPermissionEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserSessionEntity
import com.nizamkhadijah.laundrymanagement.di.AppContainer
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.AuditActorType
import com.nizamkhadijah.laundrymanagement.domain.model.AuditEntityType
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessResult
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessSettingConstants
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessSettingHistoryResult
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessSettingReadResult
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessSettingUpdateResult
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessSettingValueType
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessSettingVersionAtResult
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CompleteOwnerSetupInput
import com.nizamkhadijah.laundrymanagement.domain.model.CreateBusinessInput
import com.nizamkhadijah.laundrymanagement.domain.model.DayOperatingHours
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceType
import com.nizamkhadijah.laundrymanagement.domain.model.InitialSetupInput
import com.nizamkhadijah.laundrymanagement.domain.model.InitialSetupResult
import com.nizamkhadijah.laundrymanagement.domain.model.OperatingHoursDayOfWeek
import com.nizamkhadijah.laundrymanagement.domain.model.OperatingHoursSchedule
import com.nizamkhadijah.laundrymanagement.domain.model.RegistrationStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.order.OrderStatus
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import com.nizamkhadijah.laundrymanagement.domain.settings.OperatingHoursCanonicalResult
import com.nizamkhadijah.laundrymanagement.domain.settings.OperatingHoursJsonCodec
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BusinessSettingsRepositoryAndOperatingHoursTest {

    private val baseClock = 1_750_100_000_000L

    private fun isolatedDbName(prefix: String): String = "${prefix}_${UUID.randomUUID()}.db"

    private fun deleteDbFiles(context: Context, dbName: String) {
        val file = context.getDatabasePath(dbName)
        file.delete()
        File("${file.absolutePath}-wal").delete()
        File("${file.absolutePath}-shm").delete()
        File("${file.absolutePath}-journal").delete()
    }

    private fun openFreshDb(context: Context, dbName: String): AppDatabase {
        return Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addCallback(AppDatabase.constraintCallback)
            .allowMainThreadQueries()
            .build()
    }

    private fun buildValidWeekSchedule(
        monOpen: String = "08:00",
        monClose: String = "20:00",
        sundayOpen: Boolean = false
    ): OperatingHoursSchedule {
        return OperatingHoursSchedule(
            schemaVersion = 1,
            configured = true,
            days = mapOf(
                OperatingHoursDayOfWeek.MONDAY to DayOperatingHours(true, monOpen, monClose),
                OperatingHoursDayOfWeek.TUESDAY to DayOperatingHours(true, "08:00", "20:00"),
                OperatingHoursDayOfWeek.WEDNESDAY to DayOperatingHours(true, "08:00", "20:00"),
                OperatingHoursDayOfWeek.THURSDAY to DayOperatingHours(true, "08:00", "20:00"),
                OperatingHoursDayOfWeek.FRIDAY to DayOperatingHours(true, "08:00", "21:00"),
                OperatingHoursDayOfWeek.SATURDAY to DayOperatingHours(true, "09:00", "18:00"),
                OperatingHoursDayOfWeek.SUNDAY to if (sundayOpen) {
                    DayOperatingHours(true, "10:00", "16:00")
                } else {
                    DayOperatingHours(false, null, null)
                }
            )
        )
    }

    private suspend fun setupSingleTenantWithSession(
        db: AppDatabase,
        sessionStore: ProcessAuthSessionStore,
        clock: AtomicLong
    ): Triple<String, String, String> {
        val hasher = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000)
        val onboardingRepo = OnboardingRepositoryImpl(
            database = db,
            pinHasher = hasher,
            ioDispatcher = Dispatchers.IO,
            utcTimeProvider = { clock.get() },
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
        )
        val setup = onboardingRepo.submitInitialSetup(
            InitialSetupInput(
                businessName = "Zamira Settings",
                businessAddress = "Jl. Merpati",
                ownerName = "Nizam",
                ownerPhone = "08123456789",
                pin = "123456",
                confirmPin = "123456"
            )
        ) as InitialSetupResult.Success

        val bizId = setup.outcome.business.id
        val ownerId = setup.outcome.owner.id
        val deviceId = "dev-$bizId"
        val sessionId = "sess-$bizId"
        db.withTransaction {
            db.registeredDeviceDao().insertSync(
                RegisteredDeviceEntity(
                    id = deviceId,
                    businessId = bizId,
                    deviceName = "Tablet Kasir",
                    deviceType = DeviceType.TABLET.name,
                    appInstallationId = "inst-$bizId",
                    centralDeviceId = null,
                    isPrimary = 1,
                    status = DeviceStatus.ACTIVE.name,
                    registeredAt = clock.get(),
                    lastSeenAt = clock.get()
                )
            )
            db.userSessionDao().insertSync(
                UserSessionEntity(
                    id = sessionId,
                    businessId = bizId,
                    userId = ownerId,
                    deviceId = deviceId,
                    startedAt = clock.get(),
                    lastActivityAt = clock.get(),
                    lockedAt = null,
                    endedAt = null,
                    status = UserSessionStatus.ACTIVE.name
                )
            )
        }
        sessionStore.markAuthenticated(
            businessId = bizId,
            userId = ownerId,
            role = UserRole.OWNER,
            userSessionId = sessionId,
            deviceId = deviceId
        )
        return Triple(bizId, ownerId, deviceId)
    }

    @Test
    fun `M107_01_fresh_install_business_creation_paths_seed_G1_and_G2_v1_once`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbOnboardingName = isolatedDbName("g_seed_onboard")
        val dbExistingBizName = isolatedDbName("g_seed_existing")
        val dbBizRepoName = isolatedDbName("g_seed_bizrepo")

        try {
            val clock = AtomicLong(baseClock)

            // 1. Path A: OnboardingRepositoryImpl.submitInitialSetup
            val db1 = openFreshDb(context, dbOnboardingName)
            try {
                val repo1 = OnboardingRepositoryImpl(
                    database = db1,
                    pinHasher = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000),
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { clock.get() },
                    databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
                )
                val res = repo1.submitInitialSetup(
                    InitialSetupInput(
                        businessName = "Zamira Fresh A",
                        ownerName = "Nizam",
                        pin = "123456",
                        confirmPin = "123456"
                    )
                ) as InitialSetupResult.Success
                val bizId = res.outcome.business.id

                val g1 = db1.businessSettingDao().getByBusinessAndKeySync(
                    bizId,
                    BusinessSettingConstants.SETTING_KEY_OPERATING_HOURS
                )!!
                val g2List = db1.businessSettingVersionDao().listHistoryWithDerivedEffectiveUntilSync(
                    bizId,
                    BusinessSettingConstants.SETTING_KEY_OPERATING_HOURS
                )
                assertEquals(BusinessSettingConstants.DEFAULT_OPERATING_HOURS_JSON, g1.settingValue)
                assertEquals(BusinessSettingConstants.VALUE_TYPE_JSON, g1.valueType)
                assertNull(g1.updatedByUserId)
                assertEquals(clock.get(), g1.updatedAt)

                assertEquals(1, g2List.size)
                assertEquals(1L, g2List.single().versionNumber)
                assertEquals(BusinessSettingConstants.DEFAULT_OPERATING_HOURS_JSON, g2List.single().settingValueSnapshot)
                assertNull(g2List.single().changedByUserId)
                assertEquals(BusinessSettingConstants.INITIAL_SEED_CHANGE_REASON, g2List.single().changeReason)
                assertNull(g2List.single().effectiveUntil)

                // Re-running idempotent support inside tx does not create duplicate G1 or G2
                db1.withTransaction {
                    DomainGRepositorySupport.seedDefaultOperatingHoursIfMissingInActiveTx(
                        database = db1,
                        businessId = bizId,
                        nowUtcMillis = clock.get() + 5000L,
                        uuidGenerator = { UUID.randomUUID().toString() }
                    )
                }
                assertEquals(
                    1,
                    db1.businessSettingVersionDao().countByBusinessAndKeySync(
                        bizId,
                        BusinessSettingConstants.SETTING_KEY_OPERATING_HOURS
                    )
                )
            } finally {
                db1.close()
            }

            // 2. Path B: OnboardingRepositoryImpl.completeOwnerSetupForExistingBusiness (e.g. legacy v1 upgraded without owner)
            val db2 = openFreshDb(context, dbExistingBizName)
            try {
                db2.businessDao().insert(
                    BusinessEntity(
                        id = "biz-existing-ownerless",
                        centralBusinessId = null,
                        businessName = "Zamira Existing",
                        ownerName = "Khadijah",
                        ownerPhone = null,
                        businessAddress = null,
                        businessStatus = BusinessStatus.ACTIVE.name,
                        registrationStatus = RegistrationStatus.LOCAL_ONLY.name,
                        identityVerifiedAt = null,
                        businessTimezone = "Asia/Jakarta",
                        createdAt = clock.get() - 10_000L,
                        updatedAt = clock.get() - 10_000L
                    )
                )
                val repo2 = OnboardingRepositoryImpl(
                    database = db2,
                    pinHasher = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000),
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { clock.get() },
                    databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
                )
                val res2 = repo2.completeOwnerSetupForExistingBusiness(
                    CompleteOwnerSetupInput(pin = "123456", confirmPin = "123456")
                )
                assertTrue(res2 is InitialSetupResult.Success)
                assertNotNull(
                    db2.businessSettingDao().getByBusinessAndKeySync(
                        "biz-existing-ownerless",
                        BusinessSettingConstants.SETTING_KEY_OPERATING_HOURS
                    )
                )
                assertEquals(
                    1,
                    db2.businessSettingVersionDao().countByBusinessAndKeySync(
                        "biz-existing-ownerless",
                        BusinessSettingConstants.SETTING_KEY_OPERATING_HOURS
                    )
                )
            } finally {
                db2.close()
            }

            // 3. Path C: BusinessRepositoryImpl.createPrimaryBusiness(database = db3)
            val db3 = openFreshDb(context, dbBizRepoName)
            try {
                val bizRepo = BusinessRepositoryImpl(
                    businessDao = db3.businessDao(),
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { clock.get() },
                    database = db3,
                    databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
                )
                val created = (bizRepo.createPrimaryBusiness(
                    CreateBusinessInput(businessName = "Zamira Direct", ownerName = "Owner")
                ) as BusinessResult.Success).data
                assertNotNull(
                    db3.businessSettingDao().getByBusinessAndKeySync(
                        created.id,
                        BusinessSettingConstants.SETTING_KEY_OPERATING_HOURS
                    )
                )
                assertEquals(
                    1,
                    db3.businessSettingVersionDao().countByBusinessAndKeySync(
                        created.id,
                        BusinessSettingConstants.SETTING_KEY_OPERATING_HOURS
                    )
                )
            } finally {
                db3.close()
            }
        } finally {
            deleteDbFiles(context, dbOnboardingName)
            deleteDbFiles(context, dbExistingBizName)
            deleteDbFiles(context, dbBizRepoName)
        }
    }

    @Test
    fun `M107_03_M107_05_M107_06_M107_07_M107_17_update_noop_version_history_audit_A6_and_offline_reopen`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("g_lifecycle")

        try {
            val clock = AtomicLong(baseClock)
            val sessionStore = ProcessAuthSessionStore()
            var bizId: String
            var ownerId: String
            var deviceId: String

            val db = openFreshDb(context, dbName)
            try {
                val setup = setupSingleTenantWithSession(db, sessionStore, clock)
                bizId = setup.first
                ownerId = setup.second
                deviceId = setup.third

                val repo = BusinessSettingsRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { clock.get() }
                )

                // Read initial seeded unconfigured setting
                val initialRead = repo.getOperatingHours(bizId) as BusinessSettingReadResult.Success
                assertEquals(BusinessSettingConstants.DEFAULT_OPERATING_HOURS_JSON, initialRead.setting.settingValue)
                assertFalse(initialRead.parsedSchedule.configured)
                assertEquals(0, db.auditLogDao().countAll())

                // No-op when updating with identical default canonical JSON (even reordered & whitespace-padded)
                clock.addAndGet(1_000L)
                val reorderedDefaultJson = """
                    {
                      "days" : {},
                      "configured" : false,
                      "schema_version" : 1
                    }
                """.trimIndent()
                val noopDefault = repo.updateOperatingHours(
                    businessId = bizId,
                    rawSettingValueJson = reorderedDefaultJson,
                    changeReason = "No-op test"
                )
                assertTrue("Same default canonical value must be NoOp, got $noopDefault", noopDefault is BusinessSettingUpdateResult.NoOp)
                assertEquals(baseClock, (noopDefault as BusinessSettingUpdateResult.NoOp).setting.updatedAt)
                assertEquals(1, db.businessSettingVersionDao().countByBusinessAndKeySync(bizId, BusinessSettingConstants.SETTING_KEY_OPERATING_HOURS))
                assertEquals(0, db.auditLogDao().countAll())

                // M107-03: Valid update -> G2 v2 + G1 updated + A6 BUSINESS_SETTING_CHANGED audit
                val t2 = clock.addAndGet(10_000L)
                val scheduleV2 = buildValidWeekSchedule(monOpen = "08:00", monClose = "20:00", sundayOpen = false)
                val updateV2 = repo.updateOperatingHoursSchedule(
                    businessId = bizId,
                    schedule = scheduleV2,
                    changeReason = "Buka reguler"
                ) as BusinessSettingUpdateResult.Updated
                assertEquals(2L, updateV2.version.versionNumber)
                assertEquals(t2, updateV2.version.effectiveFrom)
                assertNull(updateV2.version.effectiveUntil)
                assertEquals(ownerId, updateV2.version.changedByUserId)
                assertEquals(ownerId, updateV2.setting.updatedByUserId)
                assertEquals(t2, updateV2.setting.updatedAt)
                assertEquals(updateV2.version.settingValueSnapshot, updateV2.setting.settingValue)
                assertEquals(1, db.auditLogDao().countAll())

                val audit = db.auditLogDao().getByBusinessId(bizId).single()
                assertEquals(AuditAction.BUSINESS_SETTING_CHANGED, audit.action)
                assertEquals(AuditEntityType.BUSINESS_SETTING, audit.entityType)
                assertEquals(updateV2.setting.id, audit.entityId)
                assertEquals(AuditActorType.USER.name, audit.actorType)
                assertEquals(ownerId, audit.actorUserId)
                assertEquals(deviceId, audit.deviceId)
                assertEquals("Buka reguler", audit.reason)
                val beforeEnvelope = JSONObject(audit.beforeData!!)
                val afterEnvelope = JSONObject(audit.afterData!!)
                assertEquals(1, beforeEnvelope.getInt("schema_version"))
                assertEquals(1, afterEnvelope.getInt("schema_version"))
                val beforeJson = beforeEnvelope.getJSONObject("data")
                val afterJson = afterEnvelope.getJSONObject("data")
                assertEquals(1L, beforeJson.getLong("version_number"))
                assertEquals(BusinessSettingConstants.DEFAULT_OPERATING_HOURS_JSON, beforeJson.getString("previous_value"))
                assertEquals(2L, afterJson.getLong("version_number"))
                assertEquals(updateV2.version.id, afterJson.getString("version_id"))
                assertEquals(t2, afterJson.getLong("effective_from"))

                // No-op when raw JSON canonicalizes to exact active v2 value
                clock.addAndGet(5_000L)
                val equivalentReorderedV2Json = buildPrettyReorderedOperatingHoursJson()
                val noopV2 = repo.updateOperatingHours(
                    businessId = bizId,
                    rawSettingValueJson = equivalentReorderedV2Json
                )
                assertTrue("Reordered equivalent v2 JSON must yield NoOp", noopV2 is BusinessSettingUpdateResult.NoOp)
                assertEquals(t2, (noopV2 as BusinessSettingUpdateResult.NoOp).setting.updatedAt)
                assertEquals(2, db.businessSettingVersionDao().countByBusinessAndKeySync(bizId, BusinessSettingConstants.SETTING_KEY_OPERATING_HOURS))
                assertEquals(1, db.auditLogDao().countAll())

                // M107-07 / M107-17: Valid v3 update -> derived effective_until timeline
                val t3 = clock.addAndGet(20_000L)
                val scheduleV3 = buildValidWeekSchedule(monOpen = "07:00", monClose = "22:00", sundayOpen = true)
                val updateV3 = repo.updateOperatingHoursSchedule(
                    businessId = bizId,
                    schedule = scheduleV3,
                    changeReason = "Jam Ramadhan"
                ) as BusinessSettingUpdateResult.Updated
                assertEquals(3L, updateV3.version.versionNumber)
                assertEquals(2, db.auditLogDao().countAll())

                val history = (repo.getOperatingHoursHistory(bizId) as BusinessSettingHistoryResult.Success).versions
                assertEquals(listOf(1L, 2L, 3L), history.map { it.versionNumber })
                val v1Row = history[0]
                val v2Row = history[1]
                val v3Row = history[2]
                assertEquals(t2, v1Row.effectiveUntil)
                assertEquals(t3, v2Row.effectiveUntil)
                assertNull(v3Row.effectiveUntil)

                // Effective-at timestamp queries across v1, v2, v3 intervals
                assertTrue(repo.getOperatingHoursEffectiveAt(bizId, baseClock - 1L) is BusinessSettingVersionAtResult.NotEffectiveAtTimestamp)
                val atV1 = repo.getOperatingHoursEffectiveAt(bizId, t2 - 1L) as BusinessSettingVersionAtResult.Found
                assertEquals(1L, atV1.version.versionNumber)
                assertFalse(atV1.parsedSchedule.configured)

                val atV2Boundary = repo.getOperatingHoursEffectiveAt(bizId, t2) as BusinessSettingVersionAtResult.Found
                assertEquals(2L, atV2Boundary.version.versionNumber)
                assertEquals("08:00", atV2Boundary.parsedSchedule.days[OperatingHoursDayOfWeek.MONDAY]?.openTime)

                val atV2End = repo.getOperatingHoursEffectiveAt(bizId, t3 - 1L) as BusinessSettingVersionAtResult.Found
                assertEquals(2L, atV2End.version.versionNumber)

                val atV3 = repo.getOperatingHoursEffectiveAt(bizId, t3 + 60_000L) as BusinessSettingVersionAtResult.Found
                assertEquals(3L, atV3.version.versionNumber)
                assertEquals("07:00", atV3.parsedSchedule.days[OperatingHoursDayOfWeek.MONDAY]?.openTime)
                assertEquals(true, atV3.parsedSchedule.days[OperatingHoursDayOfWeek.SUNDAY]?.isOpen)
            } finally {
                db.close()
            }

            // M107-19: Offline cold reopen preserves G1, full G2 history, and derived effective_until
            val reopened = openFreshDb(context, dbName)
            try {
                val repo2 = BusinessSettingsRepositoryImpl(
                    database = reopened,
                    sessionStore = sessionStore,
                    databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                    ioDispatcher = Dispatchers.IO
                )
                val readAfterReopen = repo2.getOperatingHours(bizId) as BusinessSettingReadResult.Success
                assertEquals("07:00", readAfterReopen.parsedSchedule.days[OperatingHoursDayOfWeek.MONDAY]?.openTime)
                val historyAfterReopen = (repo2.getOperatingHoursHistory(bizId) as BusinessSettingHistoryResult.Success).versions
                assertEquals(listOf(1L, 2L, 3L), historyAfterReopen.map { it.versionNumber })
                assertEquals(0, reopened.openHelper.readableDatabase.query("PRAGMA foreign_key_check").use { it.count })
            } finally {
                reopened.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }

    @Test
    fun `M107_04_M107_14_atomic_transaction_rolls_back_G2_G1_and_A6_together_on_any_step_failure`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("g_atomicity")

        try {
            val clock = AtomicLong(baseClock)
            val sessionStore = ProcessAuthSessionStore()
            val db = openFreshDb(context, dbName)
            try {
                val (bizId, ownerId, _) = setupSingleTenantWithSession(db, sessionStore, clock)
                val targetSchedule = buildValidWeekSchedule()

                // 1. Failure inside G2 insert
                clock.addAndGet(1_000L)
                val repoFailG2 = BusinessSettingsRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { clock.get() },
                    insertVersionAction = { throw IllegalStateException("Injected G2 failure") }
                )
                val resFailG2 = repoFailG2.updateOperatingHoursSchedule(bizId, targetSchedule)
                assertTrue(resFailG2 is BusinessSettingUpdateResult.DatabaseError)
                assertEquals(BusinessSettingConstants.DEFAULT_OPERATING_HOURS_JSON, db.businessSettingDao().getByBusinessAndKeySync(bizId, BusinessSettingConstants.SETTING_KEY_OPERATING_HOURS)!!.settingValue)
                assertEquals(1, db.businessSettingVersionDao().countByBusinessAndKeySync(bizId, BusinessSettingConstants.SETTING_KEY_OPERATING_HOURS))
                assertEquals(0, db.auditLogDao().countAll())

                // 2. Failure inside G1 update (G2 already inserted in tx -> must roll back!)
                clock.addAndGet(1_000L)
                val repoFailG1 = BusinessSettingsRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { clock.get() },
                    updateSettingAction = { _, _, _, _, _ -> throw IllegalStateException("Injected G1 failure") }
                )
                val resFailG1 = repoFailG1.updateOperatingHoursSchedule(bizId, targetSchedule)
                assertTrue(resFailG1 is BusinessSettingUpdateResult.DatabaseError)
                assertEquals(BusinessSettingConstants.DEFAULT_OPERATING_HOURS_JSON, db.businessSettingDao().getByBusinessAndKeySync(bizId, BusinessSettingConstants.SETTING_KEY_OPERATING_HOURS)!!.settingValue)
                assertEquals(1, db.businessSettingVersionDao().countByBusinessAndKeySync(bizId, BusinessSettingConstants.SETTING_KEY_OPERATING_HOURS))
                assertEquals(0, db.auditLogDao().countAll())

                // 3. Failure inside A6 audit insert (G2 and G1 already executed in tx -> BOTH must roll back!)
                clock.addAndGet(1_000L)
                val repoFailAudit = BusinessSettingsRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { clock.get() },
                    insertAuditLogAction = { throw IllegalStateException("Injected A6 audit failure") }
                )
                val resFailAudit = repoFailAudit.updateOperatingHoursSchedule(bizId, targetSchedule)
                assertTrue(resFailAudit is BusinessSettingUpdateResult.DatabaseError)
                val g1AfterAuditFail = db.businessSettingDao().getByBusinessAndKeySync(bizId, BusinessSettingConstants.SETTING_KEY_OPERATING_HOURS)!!
                assertEquals(BusinessSettingConstants.DEFAULT_OPERATING_HOURS_JSON, g1AfterAuditFail.settingValue)
                assertNull(g1AfterAuditFail.updatedByUserId)
                assertEquals(1, db.businessSettingVersionDao().countByBusinessAndKeySync(bizId, BusinessSettingConstants.SETTING_KEY_OPERATING_HOURS))
                assertEquals(0, db.auditLogDao().countAll())

                // 4. Subsequent normal update succeeds cleanly with v2 (no corrupted sequence!)
                clock.addAndGet(1_000L)
                val repoOk = BusinessSettingsRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { clock.get() }
                )
                val resOk = repoOk.updateOperatingHoursSchedule(bizId, targetSchedule) as BusinessSettingUpdateResult.Updated
                assertEquals(2L, resOk.version.versionNumber)
                assertEquals(ownerId, resOk.version.changedByUserId)
                assertEquals(1, db.auditLogDao().countAll())
                assertEquals(0, db.openHelper.readableDatabase.query("PRAGMA foreign_key_check").use { it.count })
            } finally {
                db.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }

    @Test
    fun `M107_09_M107_10_M107_16_validation_rejects_unknown_keys_valueTypes_malformed_JSON_invalid_hours_and_secrets`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("g_validation")

        try {
            val clock = AtomicLong(baseClock)
            val sessionStore = ProcessAuthSessionStore()
            val db = openFreshDb(context, dbName)
            try {
                val (bizId, _, _) = setupSingleTenantWithSession(db, sessionStore, clock)
                val repo = BusinessSettingsRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { clock.incrementAndGet() }
                )

                // Unknown setting keys rejected on reads and writes
                for (badKey in listOf("", "   ", "business.currency", "business.timezone", "receipt.header", "BUSINESS.OPERATING_HOURS")) {
                    assertTrue(repo.getOperatingHours(bizId, badKey) is BusinessSettingReadResult.UnsupportedSettingKey)
                    assertTrue(repo.getOperatingHoursHistory(bizId, badKey) is BusinessSettingHistoryResult.UnsupportedSettingKey)
                    assertTrue(repo.getOperatingHoursEffectiveAt(bizId, baseClock, badKey) is BusinessSettingVersionAtResult.UnsupportedSettingKey)
                    assertTrue(
                        repo.updateOperatingHours(
                            businessId = bizId,
                            settingKey = badKey,
                            rawSettingValueJson = BusinessSettingConstants.DEFAULT_OPERATING_HOURS_JSON
                        ) is BusinessSettingUpdateResult.UnsupportedSettingKey
                    )
                }

                // Invalid value_type rejected
                for (badType in listOf(BusinessSettingValueType.STRING, BusinessSettingValueType.NUMBER, BusinessSettingValueType.BOOLEAN)) {
                    assertTrue(
                        repo.updateOperatingHours(
                            businessId = bizId,
                            valueType = badType,
                            rawSettingValueJson = BusinessSettingConstants.DEFAULT_OPERATING_HOURS_JSON
                        ) is BusinessSettingUpdateResult.InvalidValueType
                    )
                }

                // Malformed, schema, time, size, and secret payloads rejected
                val invalidPayloads = listOf(
                    "",
                    "   ",
                    "\uFEFF{\"schema_version\":1,\"configured\":false,\"days\":{}}",
                    "[]",
                    "{not valid json}",
                    "{\"schema_version\":1,\"configured\":false,\"days\":{}} trailing",
                    "{\"schema_version\":2,\"configured\":false,\"days\":{}}",
                    "{\"schema_version\":1.0,\"configured\":false,\"days\":{}}",
                    "{\"schema_version\":\"1\",\"configured\":false,\"days\":{}}",
                    "{\"schema_version\":1,\"configured\":true,\"days\":{}}",
                    "{\"schema_version\":1,\"configured\":false,\"days\":{\"MONDAY\":{\"is_open\":false,\"open_time\":null,\"close_time\":null}}}",
                    "{\"schema_version\":1,\"configured\":false,\"schema_version\":1,\"days\":{}}",
                    "{\"schema_version\":1,\"configured\":false,\"days\":{},\"extra_key\":true}",
                    "{\"schema_version\":1,\"configured\":false,\"days\":{},\"pin\":\"123456\"}",
                    "{\"schema_version\":1,\"configured\":false,\"days\":{},\"api_token\":\"tok\"}",
                    "{\"schema_version\":1,\"configured\":false,\"days\":{},\"secret\":\"sec\"}"
                )
                for (payload in invalidPayloads) {
                    val res = repo.updateOperatingHours(businessId = bizId, rawSettingValueJson = payload)
                    assertTrue("Expected ValidationError for payload: $payload, got $res", res is BusinessSettingUpdateResult.ValidationError)
                }

                // Schedule-level invalid hours: missing day, invalid HH:mm, cross-midnight, open==close, closed with non-null time
                val baseDays = buildValidWeekSchedule().days
                val invalidSchedules = listOf(
                    // Missing SUNDAY (<7 days)
                    OperatingHoursSchedule(configured = true, days = baseDays.filterKeys { it != OperatingHoursDayOfWeek.SUNDAY }),
                    // Invalid 24h time
                    OperatingHoursSchedule(
                        configured = true,
                        days = baseDays + (OperatingHoursDayOfWeek.MONDAY to DayOperatingHours(true, "25:00", "23:00"))
                    ),
                    // Non-zero-padded HH:mm
                    OperatingHoursSchedule(
                        configured = true,
                        days = baseDays + (OperatingHoursDayOfWeek.MONDAY to DayOperatingHours(true, "8:00", "20:00"))
                    ),
                    // Cross-midnight 22:00 -> 06:00
                    OperatingHoursSchedule(
                        configured = true,
                        days = baseDays + (OperatingHoursDayOfWeek.MONDAY to DayOperatingHours(true, "22:00", "06:00"))
                    ),
                    // Zero-length open == close
                    OperatingHoursSchedule(
                        configured = true,
                        days = baseDays + (OperatingHoursDayOfWeek.MONDAY to DayOperatingHours(true, "09:00", "09:00"))
                    ),
                    // Closed day with non-null time
                    OperatingHoursSchedule(
                        configured = true,
                        days = baseDays + (OperatingHoursDayOfWeek.SUNDAY to DayOperatingHours(false, "09:00", null))
                    ),
                    // Open day with null close_time
                    OperatingHoursSchedule(
                        configured = true,
                        days = baseDays + (OperatingHoursDayOfWeek.MONDAY to DayOperatingHours(true, "09:00", null))
                    )
                )
                for (badSchedule in invalidSchedules) {
                    val res = repo.updateOperatingHoursSchedule(bizId, badSchedule)
                    assertTrue("Expected ValidationError for schedule, got $res", res is BusinessSettingUpdateResult.ValidationError)
                }

                // Size limit (> 4096 UTF-8 bytes) rejected in codec & repo
                val oversized = "{\"schema_version\":1,\"configured\":false,\"days\":{}," +
                    "\"pad\":\"${"x".repeat(5000)}\"}"
                assertTrue(OperatingHoursJsonCodec.validateAndCanonicalize(oversized) is OperatingHoursCanonicalResult.Invalid)
                assertTrue(repo.updateOperatingHours(bizId, rawSettingValueJson = oversized) is BusinessSettingUpdateResult.ValidationError)

                // Verify nothing was mutated
                assertEquals(1, db.businessSettingVersionDao().countByBusinessAndKeySync(bizId, BusinessSettingConstants.SETTING_KEY_OPERATING_HOURS))
                assertEquals(0, db.auditLogDao().countAll())
            } finally {
                db.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }

    @Test
    fun `M107_11_M107_12_M107_13_access_control_rejects_employee_inactive_owner_unauth_and_cross_tenant`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("g_acl_tenant")

        try {
            val clock = AtomicLong(baseClock)
            val sessionStore = ProcessAuthSessionStore()
            val db = openFreshDb(context, dbName)
            try {
                val (bizA, ownerA, _) = setupSingleTenantWithSession(db, sessionStore, clock)
                val hasher = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000)
                val empHash = hasher.hashPin("654321")
                val empA = "emp-a"
                val empSessionA = "sess-emp-a"
                val bizB = "biz-b"
                val ownerB = "owner-b"

                db.withTransaction {
                    // Add active EMPLOYEE + explicit DB permission + ACTIVE session in Business A
                    db.userDao().insert(
                        UserEntity(
                            id = empA,
                            businessId = bizA,
                            displayName = "Kasir A",
                            phone = null,
                            pinHash = empHash.pinHash,
                            pinSalt = empHash.pinSalt,
                            role = UserRole.EMPLOYEE.name,
                            status = UserStatus.ACTIVE.name,
                            createdAt = clock.get(),
                            lastLoginAt = null,
                            mustChangePin = 0
                        )
                    )
                    db.userPermissionDao().insert(
                        UserPermissionEntity(
                            id = "perm-emp-a",
                            businessId = bizA,
                            userId = empA,
                            permissionCode = "MANAGE_SETTINGS",
                            isAllowed = 1,
                            createdAt = clock.get(),
                            updatedAt = clock.get()
                        )
                    )
                    val empDeviceId = "dev-emp-$bizA"
                    db.registeredDeviceDao().insertSync(
                        RegisteredDeviceEntity(
                            id = empDeviceId,
                            businessId = bizA,
                            deviceName = "HP Kasir",
                            deviceType = DeviceType.PHONE.name,
                            appInstallationId = "inst-emp-$bizA",
                            centralDeviceId = null,
                            isPrimary = 0,
                            status = DeviceStatus.ACTIVE.name,
                            registeredAt = clock.get(),
                            lastSeenAt = clock.get()
                        )
                    )
                    db.userSessionDao().insertSync(
                        UserSessionEntity(
                            id = empSessionA,
                            businessId = bizA,
                            userId = empA,
                            deviceId = empDeviceId,
                            startedAt = clock.get(),
                            lastActivityAt = clock.get(),
                            lockedAt = null,
                            endedAt = null,
                            status = UserSessionStatus.ACTIVE.name
                        )
                    )

                    // Add separate tenant Business B + Owner B + seeded G1/G2
                    db.businessDao().insert(
                        BusinessEntity(
                            id = bizB,
                            centralBusinessId = null,
                            businessName = "Zamira B",
                            ownerName = "Owner B",
                            ownerPhone = null,
                            businessAddress = null,
                            businessStatus = BusinessStatus.ACTIVE.name,
                            registrationStatus = RegistrationStatus.LOCAL_ONLY.name,
                            identityVerifiedAt = null,
                            businessTimezone = "Asia/Jakarta",
                            createdAt = clock.get(),
                            updatedAt = clock.get()
                        )
                    )
                    db.userDao().insert(
                        UserEntity(
                            id = ownerB,
                            businessId = bizB,
                            displayName = "Owner B",
                            phone = null,
                            pinHash = empHash.pinHash,
                            pinSalt = empHash.pinSalt,
                            role = UserRole.OWNER.name,
                            status = UserStatus.ACTIVE.name,
                            createdAt = clock.get(),
                            lastLoginAt = null,
                            mustChangePin = 0
                        )
                    )
                    DomainGRepositorySupport.seedDefaultOperatingHoursIfMissingInActiveTx(
                        database = db,
                        businessId = bizB,
                        nowUtcMillis = clock.get(),
                        uuidGenerator = { UUID.randomUUID().toString() }
                    )
                }

                val repo = BusinessSettingsRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { clock.incrementAndGet() }
                )
                val newSchedule = buildValidWeekSchedule()

                // 1. M107-12 / M107-13: Active Owner A targeting Business B -> TenantMismatch on ALL reads & writes
                assertTrue(repo.getOperatingHours(bizB) is BusinessSettingReadResult.TenantMismatch)
                assertTrue(repo.getOperatingHoursHistory(bizB) is BusinessSettingHistoryResult.TenantMismatch)
                assertTrue(repo.getOperatingHoursEffectiveAt(bizB, clock.get()) is BusinessSettingVersionAtResult.TenantMismatch)
                assertTrue(repo.updateOperatingHoursSchedule(bizB, newSchedule) is BusinessSettingUpdateResult.TenantMismatch)

                // Verify Business B untouched
                assertEquals(
                    BusinessSettingConstants.DEFAULT_OPERATING_HOURS_JSON,
                    db.businessSettingDao().getByBusinessAndKeySync(bizB, BusinessSettingConstants.SETTING_KEY_OPERATING_HOURS)!!.settingValue
                )
                assertEquals(0, db.auditLogDao().countAll())

                // 2. M107-11: EMPLOYEE cannot read or write even inside own Business A
                sessionStore.markAuthenticated(
                    businessId = bizA,
                    userId = empA,
                    role = UserRole.EMPLOYEE,
                    userSessionId = empSessionA,
                    deviceId = "dev-emp-$bizA"
                )
                assertTrue(repo.getOperatingHours(bizA) is BusinessSettingReadResult.ActorNotActiveOwner)
                assertTrue(repo.getOperatingHoursHistory(bizA) is BusinessSettingHistoryResult.ActorNotActiveOwner)
                assertTrue(repo.getOperatingHoursEffectiveAt(bizA, clock.get()) is BusinessSettingVersionAtResult.ActorNotActiveOwner)
                assertTrue(repo.updateOperatingHoursSchedule(bizA, newSchedule) is BusinessSettingUpdateResult.ActorNotActiveOwner)
                assertEquals(0, db.auditLogDao().countAll())

                // 3. Unauthenticated (session cleared) rejected
                sessionStore.clear()
                assertTrue(repo.getOperatingHours(bizA) is BusinessSettingReadResult.UnauthenticatedSession)
                assertTrue(repo.getOperatingHoursHistory(bizA) is BusinessSettingHistoryResult.UnauthenticatedSession)
                assertTrue(repo.getOperatingHoursEffectiveAt(bizA, clock.get()) is BusinessSettingVersionAtResult.UnauthenticatedSession)
                assertTrue(repo.updateOperatingHoursSchedule(bizA, newSchedule) is BusinessSettingUpdateResult.UnauthenticatedSession)

                // 3b. Invalid session (LOCKED, ENDED, and missing userSessionId) rejected
                val lockedSessionId = "sess-locked-$bizA"
                val endedSessionId = "sess-ended-$bizA"
                db.withTransaction {
                    db.userSessionDao().insertSync(
                        UserSessionEntity(
                            id = lockedSessionId,
                            businessId = bizA,
                            userId = ownerA,
                            deviceId = "dev-$bizA",
                            startedAt = clock.get(),
                            lastActivityAt = clock.get(),
                            lockedAt = clock.get(),
                            endedAt = null,
                            status = UserSessionStatus.LOCKED.name
                        )
                    )
                    db.userSessionDao().insertSync(
                        UserSessionEntity(
                            id = endedSessionId,
                            businessId = bizA,
                            userId = ownerA,
                            deviceId = "dev-$bizA",
                            startedAt = clock.get(),
                            lastActivityAt = clock.get(),
                            lockedAt = null,
                            endedAt = clock.get(),
                            status = UserSessionStatus.ENDED.name
                        )
                    )
                }
                for (badSess in listOf(lockedSessionId, endedSessionId, "sess-missing-$bizA")) {
                    sessionStore.markAuthenticated(
                        businessId = bizA,
                        userId = ownerA,
                        role = UserRole.OWNER,
                        userSessionId = badSess,
                        deviceId = "dev-$bizA"
                    )
                    assertTrue("Locked/ended/missing session $badSess must yield InvalidSession on read", repo.getOperatingHours(bizA) is BusinessSettingReadResult.InvalidSession)
                    assertTrue("Locked/ended/missing session $badSess must yield InvalidSession on update", repo.updateOperatingHoursSchedule(bizA, newSchedule) is BusinessSettingUpdateResult.InvalidSession)
                }

                // 3c. INACTIVE OWNER rejected (add a second active owner first to respect trg_users_preserve_active_owner)
                val inactiveOwnerId = "owner-inactive-$bizA"
                val inactiveOwnerDeviceId = "dev-inactive-$bizA"
                val inactiveOwnerSessionId = "sess-inactive-$bizA"
                db.withTransaction {
                    db.userDao().insert(
                        UserEntity(
                            id = inactiveOwnerId,
                            businessId = bizA,
                            displayName = "Owner Nonaktif",
                            phone = null,
                            pinHash = empHash.pinHash,
                            pinSalt = empHash.pinSalt,
                            role = UserRole.OWNER.name,
                            status = UserStatus.INACTIVE.name,
                            createdAt = clock.get(),
                            lastLoginAt = null,
                            mustChangePin = 0
                        )
                    )
                    db.registeredDeviceDao().insertSync(
                        RegisteredDeviceEntity(
                            id = inactiveOwnerDeviceId,
                            businessId = bizA,
                            deviceName = "Tablet Nonaktif",
                            deviceType = DeviceType.TABLET.name,
                            appInstallationId = "inst-inactive-$bizA",
                            centralDeviceId = null,
                            isPrimary = 0,
                            status = DeviceStatus.ACTIVE.name,
                            registeredAt = clock.get(),
                            lastSeenAt = clock.get()
                        )
                    )
                    db.userSessionDao().insertSync(
                        UserSessionEntity(
                            id = inactiveOwnerSessionId,
                            businessId = bizA,
                            userId = inactiveOwnerId,
                            deviceId = inactiveOwnerDeviceId,
                            startedAt = clock.get(),
                            lastActivityAt = clock.get(),
                            lockedAt = null,
                            endedAt = null,
                            status = UserSessionStatus.ACTIVE.name
                        )
                    )
                }
                sessionStore.markAuthenticated(
                    businessId = bizA,
                    userId = inactiveOwnerId,
                    role = UserRole.OWNER,
                    userSessionId = inactiveOwnerSessionId,
                    deviceId = inactiveOwnerDeviceId
                )
                assertTrue(repo.getOperatingHours(bizA) is BusinessSettingReadResult.ActorNotActiveOwner)
                assertTrue(repo.getOperatingHoursHistory(bizA) is BusinessSettingHistoryResult.ActorNotActiveOwner)
                assertTrue(repo.getOperatingHoursEffectiveAt(bizA, clock.get()) is BusinessSettingVersionAtResult.ActorNotActiveOwner)
                assertTrue(repo.updateOperatingHoursSchedule(bizA, newSchedule) is BusinessSettingUpdateResult.ActorNotActiveOwner)
                assertEquals(0, db.auditLogDao().countAll())

                // 4. Cross-tenant DB trigger rejects Owner B actor id written under Business A
                var crossTenantSqlRejected = false
                try {
                    db.openHelper.writableDatabase.execSQL(
                        """
                        INSERT INTO business_setting_versions (
                            id, business_id, setting_key, version_number, setting_value_snapshot,
                            effective_from, changed_by_user_id, change_reason, created_at
                        ) VALUES ('v-x', ?, 'business.operating_hours', 2, '{"schema_version":1,"configured":false,"days":{}}', ?, ?, NULL, ?)
                        """.trimIndent(),
                        arrayOf<Any?>(bizA, clock.incrementAndGet(), ownerB, clock.get())
                    )
                } catch (_: SQLiteConstraintException) {
                    crossTenantSqlRejected = true
                }
                assertTrue("Cross-tenant changed_by_user_id must be rejected at DB layer", crossTenantSqlRejected)

                // 4b. Direct SQL UPDATE with NULL actor and direct SQL DELETE on G1 rejected
                var nullUpdateRejected = false
                try {
                    db.openHelper.writableDatabase.execSQL(
                        "UPDATE business_settings SET updated_by_user_id = NULL, updated_at = ? WHERE business_id = ?",
                        arrayOf<Any?>(clock.incrementAndGet(), bizA)
                    )
                } catch (_: SQLiteConstraintException) {
                    nullUpdateRejected = true
                }
                assertTrue("Direct G1 UPDATE with NULL actor must be rejected", nullUpdateRejected)

                var g1DeleteRejected = false
                try {
                    db.openHelper.writableDatabase.execSQL(
                        "DELETE FROM business_settings WHERE business_id = ?",
                        arrayOf<Any?>(bizA)
                    )
                } catch (_: SQLiteConstraintException) {
                    g1DeleteRejected = true
                }
                assertTrue("Direct G1 DELETE must be rejected by trg_g1_no_delete", g1DeleteRejected)

                // Restore Owner A session -> works cleanly
                sessionStore.markAuthenticated(
                    businessId = bizA,
                    userId = ownerA,
                    role = UserRole.OWNER,
                    userSessionId = "sess-$bizA",
                    deviceId = "dev-$bizA"
                )
                assertTrue(repo.updateOperatingHoursSchedule(bizA, newSchedule) is BusinessSettingUpdateResult.Updated)
            } finally {
                db.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }

    @Test
    fun `M107_15_M107_18_M107_20_concurrency_clock_regression_no_side_effects_and_AppContainer_wiring`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("g_concurrency")

        try {
            val clock = AtomicLong(baseClock)
            val sessionStore = ProcessAuthSessionStore()
            val db = openFreshDb(context, dbName)
            try {
                val (bizId, ownerId, _) = setupSingleTenantWithSession(db, sessionStore, clock)

                // Seed an order to prove M107-18 (setting updates never touch existing orders or timezone)
                db.withTransaction {
                    db.customerDao().insertSync(
                        CustomerEntity(
                            id = "cust-18",
                            businessId = bizId,
                            customerNumber = "PEL-18",
                            name = "Rina",
                            normalizedName = "rina",
                            phone = "08123",
                            normalizedPhone = "08123",
                            address = null,
                            notes = null,
                            status = "ACTIVE",
                            creditLimitAmount = 0L,
                            createdAt = clock.get(),
                            updatedAt = clock.get()
                        )
                    )
                    db.openHelper.writableDatabase.execSQL(
                        """
                        INSERT INTO orders (
                            id, business_id, customer_id, order_number, idempotency_key, payload_hash,
                            order_status, payment_status, subtotal, discount_total, additional_fee_total, grand_total,
                            estimated_completion_at, actual_completed_at, handed_over_at, notes,
                            created_by_user_id, created_at, updated_at
                        ) VALUES (
                            'ord-18', ?, 'cust-18', 'ORD-0018', 'idem-18', ?,
                            ?, 'UNPAID', 50000, 0, 0, 50000,
                            NULL, NULL, NULL, NULL, ?, ?, ?
                        )
                        """.trimIndent(),
                        arrayOf<Any?>(bizId, "0".repeat(64), OrderStatus.IN_PROGRESS.name, ownerId, clock.get(), clock.get())
                    )
                }

                // Concurrent / double-tap updates serialize cleanly with contiguous versions 2..5
                val monotonicClock = AtomicLong(baseClock + 1_000L)
                val repo = BusinessSettingsRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { monotonicClock.addAndGet(1_000L) }
                )

                val schedules = listOf(
                    buildValidWeekSchedule(monOpen = "08:00", monClose = "18:00"),
                    buildValidWeekSchedule(monOpen = "08:30", monClose = "19:00"),
                    buildValidWeekSchedule(monOpen = "09:00", monClose = "20:00"),
                    buildValidWeekSchedule(monOpen = "09:30", monClose = "21:00")
                )
                val results = schedules.mapIndexed { idx, sched ->
                    async(Dispatchers.IO) {
                        repo.updateOperatingHoursSchedule(bizId, sched, changeReason = "Concurrent $idx")
                    }
                }.awaitAll()

                assertTrue(results.all { it is BusinessSettingUpdateResult.Updated })
                val history = (repo.getOperatingHoursHistory(bizId) as BusinessSettingHistoryResult.Success).versions
                assertEquals(listOf(1L, 2L, 3L, 4L, 5L), history.map { it.versionNumber })

                // Clock regression rejected cleanly without mutating DB
                val regressingRepo = BusinessSettingsRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { baseClock } // strictly <= latest effective_from
                )
                val clockFail = regressingRepo.updateOperatingHoursSchedule(
                    bizId,
                    buildValidWeekSchedule(monOpen = "06:00", monClose = "12:00")
                )
                assertTrue(clockFail is BusinessSettingUpdateResult.ClockRegression)
                assertEquals(5, db.businessSettingVersionDao().countByBusinessAndKeySync(bizId, BusinessSettingConstants.SETTING_KEY_OPERATING_HOURS))

                // M107-18: Orders & businessTimezone unaffected
                assertEquals("Asia/Jakarta", db.businessDao().getBusinessByIdSync(bizId)!!.businessTimezone)
                val persistedOrder = db.orderDao().getByIdInBusinessSync(bizId, "ord-18")!!
                assertEquals(50_000L, persistedOrder.grandTotal)
                assertEquals(OrderStatus.IN_PROGRESS.name, persistedOrder.orderStatus)
                assertEquals(0, db.openHelper.readableDatabase.query("PRAGMA foreign_key_check").use { it.count })
            } finally {
                db.close()
            }

            // AppContainer wiring sanity check
            AppDatabase.resetInstanceForTesting()
            try {
                val container = AppContainer(context)
                assertNotNull(container.businessSettingsRepository)
            } finally {
                AppDatabase.resetInstanceForTesting()
                context.getDatabasePath(AppDatabase.DATABASE_NAME).delete()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }

    private fun buildPrettyReorderedOperatingHoursJson(): String {
        return """
            {
              "days": {
                "SUNDAY": { "close_time": null, "is_open": false, "open_time": null },
                "FRIDAY": { "is_open": true, "close_time": "21:00", "open_time": "08:00" },
                "MONDAY": { "close_time": "20:00", "open_time": "08:00", "is_open": true },
                "SATURDAY": { "open_time": "09:00", "close_time": "18:00", "is_open": true },
                "THURSDAY": { "is_open": true, "open_time": "08:00", "close_time": "20:00" },
                "TUESDAY": { "open_time": "08:00", "is_open": true, "close_time": "20:00" },
                "WEDNESDAY": { "close_time": "20:00", "open_time": "08:00", "is_open": true }
              },
              "configured": true,
              "schema_version": 1
            }
        """.trimIndent()
    }
}
