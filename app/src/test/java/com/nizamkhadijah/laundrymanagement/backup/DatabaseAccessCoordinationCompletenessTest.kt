package com.nizamkhadijah.laundrymanagement.backup

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMaintenanceInProgressException
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMaintenancePhase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.PartnerCreditLotEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.PerfumePartnerProfileEntity
import com.nizamkhadijah.laundrymanagement.data.repository.RoomH2LicensePersistenceBoundary
import com.nizamkhadijah.laundrymanagement.data.repository.RoomPartnerCreditLedgerRepository
import com.nizamkhadijah.laundrymanagement.data.repository.RoomPartnerCreditLotRepository
import com.nizamkhadijah.laundrymanagement.data.repository.RoomPartnerProgramRuleRepository
import com.nizamkhadijah.laundrymanagement.data.repository.RoomPerfumePartnerProfileRepository
import com.nizamkhadijah.laundrymanagement.debuglicense.DebugTestLicenseIssueResult
import com.nizamkhadijah.laundrymanagement.debuglicense.DebugTestLicenseIssuer
import com.nizamkhadijah.laundrymanagement.debuglicense.TestJvmDebugSigningProvider
import com.nizamkhadijah.laundrymanagement.diagnostics.ActiveRoomSqliteDiagnostics
import com.nizamkhadijah.laundrymanagement.diagnostics.SqliteDiagnosticStatus
import com.nizamkhadijah.laundrymanagement.diagnostics.SqliteDiagnosticsViewModel
import com.nizamkhadijah.laundrymanagement.diagnostics.SqliteInspectionResult
import com.nizamkhadijah.laundrymanagement.domain.license.DefaultH2ClaimsValidator
import com.nizamkhadijah.laundrymanagement.domain.license.DefaultH2LicenseVerificationService
import com.nizamkhadijah.laundrymanagement.domain.license.DefaultH2OfflineValidityEvaluator
import com.nizamkhadijah.laundrymanagement.domain.license.EcdsaP256Sha256SignatureVerifier
import com.nizamkhadijah.laundrymanagement.domain.license.H2Clock
import com.nizamkhadijah.laundrymanagement.domain.license.Rfc8785JcsCanonicalizer
import com.nizamkhadijah.laundrymanagement.domain.license.StrictJsonH2ClaimsParser
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.RegistrationStatus
import com.nizamkhadijah.laundrymanagement.domain.partner.AppPartnerGrantPinnedPublicKeyRegistry
import com.nizamkhadijah.laundrymanagement.domain.partner.CreatePendingPartnerProfileRequest
import com.nizamkhadijah.laundrymanagement.domain.partner.E13TestSigningFixture
import com.nizamkhadijah.laundrymanagement.domain.partner.EcdsaPartnerCreditGrantVerifier
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerClock
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerProfileStatus
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerRuleType
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerTestSigningFixture
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerCreditLotStatus
import com.nizamkhadijah.laundrymanagement.domain.partner.UntrustedPartnerProgramRuleDraft
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DatabaseAccessCoordinationCompletenessTest {

    private lateinit var context: Context
    private val openDatabases = mutableListOf<AppDatabase>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        openDatabases.forEach { db ->
            if (db.isOpen) db.close()
        }
        openDatabases.clear()
    }

    @Test
    fun `B29 diagnostics inspect and viewModel are gated by DatabaseOperationCoordinator`() = runBlocking {
        withTimeout(10_000L) {
            val db = createInMemoryDb()
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })

            // Fails cleanly during active maintenance without blocking indefinitely
            val maintenanceEntered = CompletableDeferred<Unit>()
            val releaseMaintenance = CompletableDeferred<Unit>()
            val maintenanceJob = async(Dispatchers.IO) {
                coordinator.withMaintenance {
                    maintenanceEntered.complete(Unit)
                    releaseMaintenance.await()
                }
            }
            maintenanceEntered.await()

            val failedResult = async(Dispatchers.IO) {
                ActiveRoomSqliteDiagnostics.inspect(
                    databaseProvider = { db },
                    databaseOperationCoordinator = coordinator
                )
            }.await()
            assertTrue(failedResult is SqliteInspectionResult.Failed)
            assertTrue(
                "Expected maintenance rejection message, got ${(failedResult as SqliteInspectionResult.Failed).errorMessage}",
                failedResult.errorMessage.contains("maintenance", ignoreCase = true)
            )

            // ViewModel reflects blocked failure while maintenance active
            val vm = SqliteDiagnosticsViewModel(
                databaseProvider = { db },
                ioDispatcher = Dispatchers.IO,
                databaseOperationCoordinatorProvider = { coordinator }
            )
            // Poll briefly until auto-check finishes
            repeat(80) {
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                if (vm.uiState.value.status != SqliteDiagnosticStatus.IDLE &&
                    vm.uiState.value.status != SqliteDiagnosticStatus.CHECKING
                ) return@repeat
                kotlinx.coroutines.delay(20)
            }
            assertEquals(SqliteDiagnosticStatus.FAILED, vm.uiState.value.status)

            // Release maintenance and re-verify diagnostics succeed and release lease
            releaseMaintenance.complete(Unit)
            maintenanceJob.await()

            vm.runCheck()
            repeat(80) {
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                if (vm.uiState.value.status == SqliteDiagnosticStatus.SUCCESS) return@repeat
                kotlinx.coroutines.delay(20)
            }
            assertEquals(SqliteDiagnosticStatus.SUCCESS, vm.uiState.value.status)
            assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
            assertEquals(0, coordinator.maintenanceState.value.activeOperationCount)
        }
    }

    @Test
    fun `B30 DebugTestLicenseIssuer gates direct LicenseCacheDao access through DatabaseOperationCoordinator`() =
        runBlocking {
            withTimeout(10_000L) {
                val db = createInMemoryDb()
                seedBusiness(db, "biz-lic-1")
                val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
                val jcs = Rfc8785JcsCanonicalizer()
                val signer = TestJvmDebugSigningProvider()
                signer.ensureInitialized()
                val now = 1_767_225_600_000L
                val clock = H2Clock { now }

                val claimsParser = StrictJsonH2ClaimsParser(jcs)
                val verificationService = DefaultH2LicenseVerificationService(
                    strictClaimsParser = claimsParser,
                    jcsCanonicalizer = jcs,
                    signatureVerifier = EcdsaP256Sha256SignatureVerifier(signer),
                    claimsValidator = DefaultH2ClaimsValidator(claimsParser),
                    offlineValidityEvaluator = DefaultH2OfflineValidityEvaluator(),
                    persistenceBoundary = RoomH2LicensePersistenceBoundary(
                        database = db,
                        jcsCanonicalizer = jcs,
                        databaseOperationCoordinator = coordinator
                    ),
                    clock = clock
                )
                val issuer = DebugTestLicenseIssuer(
                    database = db,
                    h2LicenseVerificationService = verificationService,
                    jcsCanonicalizer = jcs,
                    keyManager = signer,
                    verifierRegistry = signer,
                    clock = clock,
                    ioDispatcher = Dispatchers.IO,
                    databaseOperationCoordinator = coordinator
                )

                val maintenanceEntered = CompletableDeferred<Unit>()
                val releaseMaintenance = CompletableDeferred<Unit>()
                val maintenanceJob = async(Dispatchers.IO) {
                    coordinator.withMaintenance {
                        maintenanceEntered.complete(Unit)
                        releaseMaintenance.await()
                    }
                }
                maintenanceEntered.await()

                try {
                    issuer.inspectCurrentState("biz-lic-1")
                    fail("Expected DatabaseMaintenanceInProgressException while inspecting during maintenance")
                } catch (_: DatabaseMaintenanceInProgressException) {
                    // Expected
                }

                try {
                    issuer.issueAndVerifyTestLicense("biz-lic-1")
                    fail("Expected DatabaseMaintenanceInProgressException while issuing during maintenance")
                } catch (_: DatabaseMaintenanceInProgressException) {
                    // Expected
                }

                releaseMaintenance.complete(Unit)
                maintenanceJob.await()

                val issueResult = issuer.issueAndVerifyTestLicense("biz-lic-1")
                assertTrue("Expected IssuedAndVerified, got $issueResult", issueResult is DebugTestLicenseIssueResult.IssuedAndVerified)
                assertEquals(0, coordinator.maintenanceState.value.activeOperationCount)
            }
        }

    @Test
    fun `B30 all four partner repositories reject during maintenance and support inherited DatabaseOperationAccess`() =
        runBlocking {
            withTimeout(15_000L) {
                val db = createInMemoryDb()
                val bizId = "biz-partner-coord"
                val now = 1_767_225_600_000L
                seedBusiness(db, bizId)
                val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
                val jcs = Rfc8785JcsCanonicalizer()
                val clock = PartnerClock { now }

                val profileRepo = RoomPerfumePartnerProfileRepository(
                    database = db,
                    syncAuthenticator = PartnerTestSigningFixture.createAuthenticator(emptyMap(), jcs),
                    clock = clock,
                    databaseOperationCoordinator = coordinator
                )
                val ruleRepo = RoomPartnerProgramRuleRepository(
                    database = db,
                    jcsCanonicalizer = jcs,
                    clock = clock,
                    databaseOperationCoordinator = coordinator
                )
                val grantVerifier = EcdsaPartnerCreditGrantVerifier(
                    jcsCanonicalizer = jcs,
                    keyRegistry = AppPartnerGrantPinnedPublicKeyRegistry()
                )
                val lotRepo = RoomPartnerCreditLotRepository(
                    database = db,
                    jcsCanonicalizer = jcs,
                    grantVerifier = grantVerifier,
                    clock = clock,
                    databaseOperationCoordinator = coordinator
                )
                val ledgerRepo = RoomPartnerCreditLedgerRepository(
                    database = db,
                    grantVerifier = grantVerifier,
                    databaseOperationCoordinator = coordinator
                )

                val profileId = "prof-coord-1"
                val lotId = "lot-coord-1"
                db.openHelper.writableDatabase.execSQL(
                    """
                    INSERT INTO perfume_partner_profiles (
                        id, business_id, partner_code, partner_status, joined_at,
                        activated_at, terminated_at, created_at, updated_at
                    ) VALUES (?, ?, ?, ?, ?, ?, NULL, ?, ?)
                    """.trimIndent(),
                    arrayOf<Any?>(
                        profileId, bizId, "ZAM-PARTNER-1", PartnerProfileStatus.ACTIVE.name,
                        now, now, now, now
                    )
                )
                E13TestSigningFixture.insertCreditLotSql(
                    db.openHelper.writableDatabase,
                    PartnerCreditLotEntity(
                        id = lotId,
                        businessId = bizId,
                        partnerProfileId = profileId,
                        grantReferenceId = "grant-ref-1",
                        grantPayloadJson = "{}",
                        grantSignature = "sig",
                        grantSigningKeyId = "key-1",
                        creditsGranted = 5L,
                        creditsRemaining = 5L,
                        grantedAt = now,
                        expiresAt = E13TestSigningFixture.expectedExpiryUtcMillis(now),
                        status = PartnerCreditLotStatus.ACTIVE.name
                    )
                )

                // During maintenance, all four repositories reject standalone calls immediately
                val maintenanceEntered = CompletableDeferred<Unit>()
                val releaseMaintenance = CompletableDeferred<Unit>()
                val maintenanceJob = async(Dispatchers.IO) {
                    coordinator.withMaintenance {
                        maintenanceEntered.complete(Unit)
                        releaseMaintenance.await()
                    }
                }
                maintenanceEntered.await()

                assertMaintenanceRejected {
                    profileRepo.getActiveProfile(bizId)
                }
                assertMaintenanceRejected {
                    profileRepo.createPendingProfile(CreatePendingPartnerProfileRequest(bizId, "NEW-CODE"))
                }
                assertMaintenanceRejected {
                    ruleRepo.listRules(bizId)
                }
                assertMaintenanceRejected {
                    ruleRepo.stageUnverifiedRule(
                        UntrustedPartnerProgramRuleDraft(
                            businessId = bizId,
                            centralRuleId = "rule-1",
                            ruleVersion = 1L,
                            ruleType = PartnerRuleType.CREDIT.name,
                            ruleConfig = "{}",
                            effectiveFrom = now
                        )
                    )
                }
                assertMaintenanceRejected {
                    lotRepo.listLotsForBusiness(bizId)
                }
                assertMaintenanceRejected {
                    lotRepo.getLotById(bizId, lotId)
                }
                assertMaintenanceRejected {
                    ledgerRepo.sumAllocatedCreditsForLot(bizId, lotId)
                }
                assertMaintenanceRejected {
                    ledgerRepo.getUseTransactionByOrder(bizId, "order-1")
                }

                releaseMaintenance.complete(Unit)
                maintenanceJob.await()

                // Verify inherited DatabaseOperationAccess inside parent lease works with zero extra leases
                val inheritedResult = async(Dispatchers.IO) {
                    coordinator.withDatabaseOperationWithAccess { access ->
                        val activeProfile = profileRepo.getActiveProfile(bizId, access)
                        val ruleList = ruleRepo.selectEffectiveRule(bizId, PartnerRuleType.CREDIT, now, access)
                        val lotRes = lotRepo.getLotById(bizId, lotId, access)
                        val sumRes = ledgerRepo.sumAllocatedCreditsForLot(bizId, lotId, access)
                        Triple(activeProfile, lotRes, Pair(ruleList, sumRes))
                    }
                }.await()
                assertNotNull(inheritedResult.first)
                assertNotNull(inheritedResult.second)
                assertEquals(0, coordinator.maintenanceState.value.activeOperationCount)
                assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
            }
        }

    private suspend fun assertMaintenanceRejected(block: () -> Unit) {
        try {
            kotlinx.coroutines.withContext(Dispatchers.IO) {
                block()
            }
            fail("Expected DatabaseMaintenanceInProgressException")
        } catch (_: DatabaseMaintenanceInProgressException) {
            // Expected
        }
    }

    private fun createInMemoryDb(): AppDatabase {
        return Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .addCallback(AppDatabase.constraintCallback)
            .allowMainThreadQueries()
            .build()
            .also { openDatabases.add(it) }
    }

    private suspend fun seedBusiness(db: AppDatabase, businessId: String) {
        val now = 1_767_225_600_000L
        db.businessDao().insert(
            BusinessEntity(
                id = businessId,
                centralBusinessId = null,
                businessName = "Zamira Test",
                ownerName = "Owner",
                ownerPhone = "081234567890",
                businessAddress = "Jl. Test",
                businessStatus = BusinessStatus.ACTIVE.name,
                registrationStatus = RegistrationStatus.LOCAL_ONLY.name,
                identityVerifiedAt = null,
                businessTimezone = "Asia/Jakarta",
                createdAt = now,
                updatedAt = now
            )
        )
    }
}
