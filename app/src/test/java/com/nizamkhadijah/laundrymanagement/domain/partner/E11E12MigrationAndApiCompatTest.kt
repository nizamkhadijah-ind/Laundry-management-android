package com.nizamkhadijah.laundrymanagement.domain.partner

import android.content.Context
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.local.dao.PartnerProgramRuleDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.PerfumePartnerProfileDao
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.entity.PartnerProgramRuleEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.PerfumePartnerProfileEntity
import com.nizamkhadijah.laundrymanagement.data.repository.RoomPartnerProgramRuleRepository
import com.nizamkhadijah.laundrymanagement.data.repository.RoomPerfumePartnerProfileRepository
import com.nizamkhadijah.laundrymanagement.di.AppContainer
import com.nizamkhadijah.laundrymanagement.domain.license.Rfc8785JcsCanonicalizer
import java.io.File
import java.lang.reflect.Modifier
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Multi-API (26..36), fresh v9 vs migrated v8->v9, concurrency serialization (including E11 replay),
 * DAO/token boundary reflection checks, and AppContainer fail-closed DI verification for M3-B3.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 28, 30, 33, 36])
class E11E12MigrationAndApiCompatTest {

    private val jcs = Rfc8785JcsCanonicalizer()

    private fun deleteDbFiles(context: Context, dbName: String) {
        val dbFile = context.getDatabasePath(dbName)
        dbFile.delete()
        File("${dbFile.absolutePath}-wal").delete()
        File("${dbFile.absolutePath}-shm").delete()
    }

    @Test
    fun `fresh v9 and migrated v8-to-v9 enforce E11 and E12 repositories identically across API 26 to 36`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "m3_b3_migrated_api${Build.VERSION.SDK_INT}_${UUID.randomUUID()}.db"
        val keyPair = PartnerTestSigningFixture.generateKeyPair()
        val keyId = "e11-compat-key"

        val freshDb = PartnerTestSigningFixture.openInMemoryDb(context)
        val migratedDb = PartnerTestSigningFixture.openMigratedV8ToV9FileDb(context, dbName)
        try {
            listOf(freshDb, migratedDb).forEach { db ->
                val clockMillis = AtomicLong(1_700_000_000_000L)
                val now = clockMillis.get()
                val bizId = "biz-compat"
                PartnerTestSigningFixture.seedBusiness(db, bizId, now)

                val profileRepo = RoomPerfumePartnerProfileRepository(
                    database = db,
                    syncAuthenticator = PartnerTestSigningFixture.createAuthenticator(mapOf(keyId to keyPair), jcs),
                    clock = PartnerClock { clockMillis.get() }
                )
                val ruleRepo = RoomPartnerProgramRuleRepository(
                    database = db,
                    jcsCanonicalizer = jcs,
                    centralSyncAuthenticator = PartnerTestSigningFixture.TestCentralPartnerRuleSyncAuthenticator(jcs),
                    creditBusinessValidator = UncontractedCreditRuleBusinessValidator,
                    clock = PartnerClock { clockMillis.get() }
                )

                val p1 = (profileRepo.createPendingProfile(
                    CreatePendingPartnerProfileRequest(bizId, "COMPAT-1")
                ) as PartnerProfileResult.Verified).value
                val p2 = (profileRepo.createPendingProfile(
                    CreatePendingPartnerProfileRequest(bizId, "COMPAT-2")
                ) as PartnerProfileResult.Verified).value

                val syncId1 = "s1-${UUID.randomUUID()}"
                val claims1 = PartnerTestSigningFixture.buildE11SyncClaimsJson(
                    syncId = syncId1,
                    businessId = bizId,
                    partnerCode = "COMPAT-1",
                    profileId = p1.id,
                    issuedAt = now
                )
                val req1 = AuthenticatedPartnerActivationRequest(
                    businessId = bizId,
                    partnerCode = "COMPAT-1",
                    profileId = p1.id,
                    syncProof = PartnerTestSigningFixture.buildSignedProof(jcs, keyId, keyPair, claims1)
                )
                assertTrue(profileRepo.activateProfileFromServerSync(req1) is PartnerProfileResult.Verified)

                // Suspend then verify replayed sync_id is blocked identically on both fresh & migrated v9
                clockMillis.addAndGet(1_000L)
                assertTrue(profileRepo.suspendProfile(bizId, p1.id) is PartnerProfileResult.Verified)
                val replayAfterSuspend = profileRepo.activateProfileFromServerSync(req1)
                assertTrue((replayAfterSuspend as PartnerProfileResult.Rejected).failure is PartnerProfileFailure.ReplayDetected)

                // Fresh reactivation strictly newer succeeds, and p2 cannot become ACTIVE concurrently
                clockMillis.addAndGet(1_000L)
                val claims1b = PartnerTestSigningFixture.buildE11SyncClaimsJson(
                    syncId = "s1b-${UUID.randomUUID()}",
                    businessId = bizId,
                    partnerCode = "COMPAT-1",
                    profileId = p1.id,
                    issuedAt = clockMillis.get()
                )
                assertTrue(
                    profileRepo.activateProfileFromServerSync(
                        AuthenticatedPartnerActivationRequest(
                            businessId = bizId,
                            partnerCode = "COMPAT-1",
                            profileId = p1.id,
                            syncProof = PartnerTestSigningFixture.buildSignedProof(jcs, keyId, keyPair, claims1b)
                        )
                    ) is PartnerProfileResult.Verified
                )

                val claims2 = PartnerTestSigningFixture.buildE11SyncClaimsJson(
                    syncId = "s2-${UUID.randomUUID()}",
                    businessId = bizId,
                    partnerCode = "COMPAT-2",
                    profileId = p2.id,
                    issuedAt = clockMillis.get()
                )
                val act2 = profileRepo.activateProfileFromServerSync(
                    AuthenticatedPartnerActivationRequest(
                        businessId = bizId,
                        partnerCode = "COMPAT-2",
                        profileId = p2.id,
                        syncProof = PartnerTestSigningFixture.buildSignedProof(jcs, keyId, keyPair, claims2)
                    )
                )
                assertTrue((act2 as PartnerProfileResult.Rejected).failure is PartnerProfileFailure.ActiveProfileAlreadyExists)

                // E12 staged rule stays unsynced & non-selectable, while centrally authenticated sync works
                val staged = (ruleRepo.stageUnverifiedRule(
                    UntrustedPartnerProgramRuleDraft(
                        businessId = bizId,
                        centralRuleId = "compat-staged",
                        ruleVersion = 1L,
                        ruleType = "CREDIT",
                        ruleConfig = """{"staged":true}""",
                        effectiveFrom = now + 100_000L,
                        effectiveUntil = now + 200_000L
                    )
                ) as PartnerRuleResult.Verified).value
                assertNull(staged.syncedAt)

                val syncRule = ruleRepo.syncCentralRule(
                    PartnerTestSigningFixture.buildTestE12Envelope(
                        businessId = bizId,
                        centralRuleId = "compat-rule",
                        ruleVersion = 1L,
                        ruleType = "CREDIT",
                        ruleConfig = """{"schema_version":1}""",
                        effectiveFrom = now - 1_000L,
                        effectiveUntil = now + 60_000L
                    )
                )
                assertTrue(syncRule is PartnerRuleResult.Verified)
                val selected = (ruleRepo.selectEffectiveCreditRule(bizId, now) as PartnerRuleResult.Verified).value
                assertEquals("compat-rule", selected.centralRuleId)
                assertFalse(selected.isOperationalForCreditExecution)
                assertTrue(
                    (ruleRepo.selectOperationalCreditRule(bizId, now) as PartnerRuleResult.Rejected)
                        .failure is PartnerRuleFailure.CreditBusinessSchemaUncontracted
                )
            }
        } finally {
            freshDb.close()
            migratedDb.close()
            deleteDbFiles(context, dbName)
        }
    }

    @Test
    fun `concurrent E11 activation, same-sync_id replay race, and E12 rule sync serialize safely`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = PartnerTestSigningFixture.openInMemoryDb(context)
        val keyPair = PartnerTestSigningFixture.generateKeyPair()
        val keyId = "e11-concurrency-key"
        val now = 1_700_000_000_000L
        val bizId = "biz-concurrent"
        PartnerTestSigningFixture.seedBusiness(db, bizId, now)

        val profileRepo = RoomPerfumePartnerProfileRepository(
            database = db,
            syncAuthenticator = PartnerTestSigningFixture.createAuthenticator(mapOf(keyId to keyPair), jcs),
            clock = PartnerClock { now }
        )
        val ruleRepo = RoomPartnerProgramRuleRepository(
            database = db,
            jcsCanonicalizer = jcs,
            centralSyncAuthenticator = PartnerTestSigningFixture.TestCentralPartnerRuleSyncAuthenticator(jcs),
            clock = PartnerClock { now }
        )

        val executor = Executors.newFixedThreadPool(4)
        try {
            val workerCount = 4
            val startLatch = CountDownLatch(1)
            val doneLatch = CountDownLatch(workerCount)
            val e11Results = java.util.Collections.synchronizedList(mutableListOf<PartnerProfileResult<PerfumePartnerProfile>>())

            for (i in 1..workerCount) {
                val code = "CONC-$i"
                executor.submit {
                    try {
                        startLatch.await(5, TimeUnit.SECONDS)
                        val claims = PartnerTestSigningFixture.buildE11SyncClaimsJson(
                            syncId = "conc-sync-$i",
                            businessId = bizId,
                            partnerCode = code,
                            issuedAt = now
                        )
                        val res = profileRepo.activateProfileFromServerSync(
                            AuthenticatedPartnerActivationRequest(
                                businessId = bizId,
                                partnerCode = code,
                                syncProof = PartnerTestSigningFixture.buildSignedProof(jcs, keyId, keyPair, claims)
                            )
                        )
                        e11Results.add(res)
                    } finally {
                        doneLatch.countDown()
                    }
                }
            }
            startLatch.countDown()
            assertTrue(doneLatch.await(15, TimeUnit.SECONDS))

            assertEquals(1, e11Results.count { it is PartnerProfileResult.Verified })
            assertEquals(
                workerCount - 1,
                e11Results.count { it is PartnerProfileResult.Rejected && it.failure is PartnerProfileFailure.ActiveProfileAlreadyExists }
            )
            val activeProfile = (profileRepo.getActiveProfile(bizId) as PartnerProfileResult.Verified).value
            assertNotNull(activeProfile)
            assertEquals(1, db.auditLogDao().countByBusinessIdSync(bizId))

            // Concurrent identical sync_id race against a second tenant -> exact 1 ledger entry, all safe Verified idempotent no-ops
            val bizRace = "biz-sync-id-race"
            PartnerTestSigningFixture.seedBusiness(db, bizRace, now)
            val raceStart = CountDownLatch(1)
            val raceDone = CountDownLatch(workerCount)
            val sameSyncResults = java.util.Collections.synchronizedList(mutableListOf<PartnerProfileResult<PerfumePartnerProfile>>())
            val sharedClaims = PartnerTestSigningFixture.buildE11SyncClaimsJson(
                syncId = "race-same-sync-id",
                businessId = bizRace,
                partnerCode = "RACE-1",
                issuedAt = now
            )
            val sharedReq = AuthenticatedPartnerActivationRequest(
                businessId = bizRace,
                partnerCode = "RACE-1",
                syncProof = PartnerTestSigningFixture.buildSignedProof(jcs, keyId, keyPair, sharedClaims)
            )
            repeat(workerCount) {
                executor.submit {
                    try {
                        raceStart.await(5, TimeUnit.SECONDS)
                        sameSyncResults.add(profileRepo.activateProfileFromServerSync(sharedReq))
                    } finally {
                        raceDone.countDown()
                    }
                }
            }
            raceStart.countDown()
            assertTrue(raceDone.await(15, TimeUnit.SECONDS))
            assertEquals(workerCount, sameSyncResults.count { it is PartnerProfileResult.Verified })
            assertEquals(1, db.auditLogDao().countByBusinessIdSync(bizRace))

            // Concurrent identical E12 rule sync -> 1 Persisted + (N-1) IdempotentNoOp
            val ruleStart = CountDownLatch(1)
            val ruleDone = CountDownLatch(workerCount)
            val e12Results = java.util.Collections.synchronizedList(mutableListOf<PartnerRuleResult<PartnerRuleSyncOutcome>>())
            val sharedEnvelope = PartnerTestSigningFixture.buildTestE12Envelope(
                businessId = bizId,
                centralRuleId = "conc-rule",
                ruleVersion = 1L,
                ruleType = "CREDIT",
                ruleConfig = """{"a":1,"b":2}""",
                effectiveFrom = 1_000L,
                effectiveUntil = 5_000L
            )
            repeat(workerCount) {
                executor.submit {
                    try {
                        ruleStart.await(5, TimeUnit.SECONDS)
                        e12Results.add(ruleRepo.syncCentralRule(sharedEnvelope))
                    } finally {
                        ruleDone.countDown()
                    }
                }
            }
            ruleStart.countDown()
            assertTrue(ruleDone.await(15, TimeUnit.SECONDS))

            val outcomes = e12Results.map { (it as PartnerRuleResult.Verified).value }
            assertEquals(1, outcomes.count { it is PartnerRuleSyncOutcome.Persisted })
            assertEquals(workerCount - 1, outcomes.count { it is PartnerRuleSyncOutcome.IdempotentNoOp })
            assertEquals(1, (ruleRepo.listRules(bizId) as PartnerRuleResult.Verified).value.size)
        } finally {
            executor.shutdownNow()
            db.close()
        }
    }

    @Test
    fun `DAO raw write methods are protected, compatibility bridges are absent, and write surface is strictly bounded`() {
        val e11Methods = PerfumePartnerProfileDao::class.java.declaredMethods
        val e11InsertRaw = e11Methods.first { it.name == "insertRawSync" }
        val e11UpdateRaw = e11Methods.first { it.name == "updateRawSync" }
        assertTrue(Modifier.isProtected(e11InsertRaw.modifiers))
        assertTrue(Modifier.isProtected(e11UpdateRaw.modifiers))

        val e12Methods = PartnerProgramRuleDao::class.java.declaredMethods
        val e12InsertRaw = e12Methods.first { it.name == "insertRawSync" }
        val e12UpdateRaw = e12Methods.first { it.name == "updateEffectiveUntilAndSyncedAtRawSync" }
        assertTrue(Modifier.isProtected(e12InsertRaw.modifiers))
        assertTrue(Modifier.isProtected(e12UpdateRaw.modifiers))

        // Zero compatibility bridges (even Kotlin internal $-mangled names) remain on either DAO
        val forbiddenMethodNames = setOf("insertSync", "updateSync", "updateEffectiveUntilSync")
        assertTrue(
            "PerfumePartnerProfileDao must expose no insertSync/updateSync bridge",
            e11Methods.none { it.name.substringBefore('$') in forbiddenMethodNames }
        )
        assertTrue(
            "PartnerProgramRuleDao must expose no insertSync/updateEffectiveUntilSync/updateSync bridge",
            e12Methods.none { it.name.substringBefore('$') in forbiddenMethodNames }
        )

        // Verify the only non-protected E11 write methods are the exact guarded entrypoints
        val e11NonReadNonProtected = e11Methods
            .filter { !Modifier.isProtected(it.modifiers) }
            .map { it.name.substringBefore('$') }
            .filter { name ->
                name.startsWith("insert") ||
                    name.startsWith("update") ||
                    name.startsWith("persist") ||
                    name.startsWith("delete") ||
                    name.startsWith("upsert")
            }
            .toSet()
        assertEquals(
            setOf(
                "persistNewPendingProfileSync",
                "persistAuthenticatedActivationSync",
                "persistNonActiveTransitionSync"
            ),
            e11NonReadNonProtected
        )

        // Verify the only non-protected E12 write methods are the exact guarded entrypoints
        val e12NonReadNonProtected = e12Methods
            .filter { !Modifier.isProtected(it.modifiers) }
            .map { it.name.substringBefore('$') }
            .filter { name ->
                name.startsWith("insert") ||
                    name.startsWith("update") ||
                    name.startsWith("persist") ||
                    name.startsWith("stage") ||
                    name.startsWith("delete") ||
                    name.startsWith("upsert")
            }
            .toSet()
        assertEquals(
            setOf("stageUnverifiedRuleSync", "persistVerifiedCentralRuleSync"),
            e12NonReadNonProtected
        )

        // VerifiedPartnerActivation has no raw mint* methods
        val e11TokenMethods = VerifiedPartnerActivation.Companion::class.java.declaredMethods.map { it.name }
        assertFalse(e11TokenMethods.any { it.startsWith("mint") })
    }

    @Test
    fun `ordinary callers cannot bypass synced_at or E11 lifecycle invariants via remaining DAO methods`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = PartnerTestSigningFixture.openInMemoryDb(context)
        val now = 1_700_000_000_000L
        val bizId = "biz-dao-guard"
        PartnerTestSigningFixture.seedBusiness(db, bizId, now)

        try {
            val ruleDao = db.partnerProgramRuleDao()
            val profileDao = db.perfumePartnerProfileDao()

            // E12 stageUnverifiedRuleSync rejects non-null synced_at without writing
            var rejectedSyncedAt = false
            try {
                ruleDao.stageUnverifiedRuleSync(
                    PartnerProgramRuleEntity(
                        id = UUID.randomUUID().toString(),
                        businessId = bizId,
                        centralRuleId = "forged-sync",
                        ruleVersion = 1L,
                        ruleType = "CREDIT",
                        ruleConfig = """{"schema_version":1}""",
                        effectiveFrom = 1_000L,
                        effectiveUntil = 5_000L,
                        syncedAt = now,
                        createdAt = now
                    )
                )
            } catch (_: IllegalArgumentException) {
                rejectedSyncedAt = true
            }
            assertTrue("stageUnverifiedRuleSync must reject non-null syncedAt", rejectedSyncedAt)
            assertEquals(0, ruleDao.countByBusinessSync(bizId))

            // E11 persistNewPendingProfileSync rejects ACTIVE status
            var rejectedActiveInsert = false
            try {
                profileDao.persistNewPendingProfileSync(
                    PerfumePartnerProfileEntity(
                        id = UUID.randomUUID().toString(),
                        businessId = bizId,
                        partnerCode = "FORGED-ACTIVE",
                        partnerStatus = "ACTIVE",
                        joinedAt = now,
                        activatedAt = now,
                        terminatedAt = null,
                        createdAt = now,
                        updatedAt = now
                    )
                )
            } catch (_: IllegalArgumentException) {
                rejectedActiveInsert = true
            }
            assertTrue("persistNewPendingProfileSync must reject ACTIVE status", rejectedActiveInsert)
            assertEquals(0, profileDao.countByBusinessSync(bizId))

            // Seed real PENDING profile via repository, then attempt direct persistNonActiveTransitionSync PENDING -> SUSPENDED
            val profileRepo = RoomPerfumePartnerProfileRepository(
                database = db,
                syncAuthenticator = PartnerTestSigningFixture.createAuthenticator(emptyMap(), jcs),
                clock = PartnerClock { now }
            )
            val pending = (profileRepo.createPendingProfile(
                CreatePendingPartnerProfileRequest(bizId, "GUARD-1")
            ) as PartnerProfileResult.Verified).value

            val pendingEntity = profileDao.getByIdInBusinessSync(bizId, pending.id)!!
            var rejectedPendingToSuspended = false
            try {
                profileDao.persistNonActiveTransitionSync(
                    pendingEntity.copy(
                        partnerStatus = "SUSPENDED",
                        activatedAt = now,
                        updatedAt = now + 100L
                    )
                )
            } catch (_: IllegalArgumentException) {
                rejectedPendingToSuspended = true
            }
            assertTrue("persistNonActiveTransitionSync must reject PENDING -> SUSPENDED", rejectedPendingToSuspended)
            assertEquals("PENDING", profileDao.getByIdInBusinessSync(bizId, pending.id)!!.partnerStatus)

            // Valid PENDING -> TERMINATED works via repository, then TERMINATED -> SUSPENDED via DAO fails
            assertTrue(profileRepo.terminateProfile(bizId, pending.id) is PartnerProfileResult.Verified)
            val terminatedEntity = profileDao.getByIdInBusinessSync(bizId, pending.id)!!
            var rejectedTerminatedUpdate = false
            try {
                profileDao.persistNonActiveTransitionSync(
                    terminatedEntity.copy(
                        partnerStatus = "SUSPENDED",
                        activatedAt = now,
                        terminatedAt = null,
                        updatedAt = now + 200L
                    )
                )
            } catch (_: IllegalArgumentException) {
                rejectedTerminatedUpdate = true
            }
            assertTrue("persistNonActiveTransitionSync must reject TERMINATED -> SUSPENDED", rejectedTerminatedUpdate)
            assertEquals("TERMINATED", profileDao.getByIdInBusinessSync(bizId, pending.id)!!.partnerStatus)
        } finally {
            db.close()
        }
    }

    @Test
    fun `AppContainer exposes fail-closed E11 and E12 repositories and defaults`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        AppDatabase.resetInstanceForTesting()
        val ioExecutor = Executors.newSingleThreadExecutor()
        try {
            val container = AppContainer(context)
            assertNotNull(container.partnerProfileSyncAuthenticator)
            assertNotNull(container.perfumePartnerProfileRepository)
            assertNotNull(container.partnerProgramRuleSyncAuthenticator)
            assertNotNull(container.partnerCreditRuleBusinessValidator)
            assertNotNull(container.partnerProgramRuleRepository)

            val localGuard = container.perfumePartnerProfileRepository.attemptLocalActivation("any", "any")
            assertTrue((localGuard as PartnerProfileResult.Rejected).failure is PartnerProfileFailure.UnauthorizedActivation)

            val untrustedCentralSync = ioExecutor.submit<PartnerRuleResult<PartnerRuleSyncOutcome>> {
                container.partnerProgramRuleRepository.syncCentralRule(
                    PartnerTestSigningFixture.buildTestE12Envelope(
                        businessId = "missing-biz",
                        centralRuleId = "r1",
                        ruleVersion = 1L,
                        ruleType = "CREDIT",
                        ruleConfig = "{}",
                        effectiveFrom = 1_000L
                    )
                )
            }.get(10, TimeUnit.SECONDS)
            assertTrue((untrustedCentralSync as PartnerRuleResult.Rejected).failure is PartnerRuleFailure.UntrustedSyncChannel)

            val noRule = ioExecutor.submit<PartnerRuleResult<PartnerProgramRule>> {
                container.partnerProgramRuleRepository.selectEffectiveCreditRule("missing-biz", 1_000L)
            }.get(10, TimeUnit.SECONDS)
            assertTrue((noRule as PartnerRuleResult.Rejected).failure is PartnerRuleFailure.NoEffectiveRuleFound)

            val noOpRule = ioExecutor.submit<PartnerRuleResult<PartnerProgramRule>> {
                container.partnerProgramRuleRepository.selectOperationalCreditRule("missing-biz", 1_000L)
            }.get(10, TimeUnit.SECONDS)
            assertTrue((noOpRule as PartnerRuleResult.Rejected).failure is PartnerRuleFailure.NoEffectiveRuleFound)
        } finally {
            ioExecutor.shutdownNow()
            AppDatabase.resetInstanceForTesting()
        }
    }
}
