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
    @OptIn(com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyPartnerDaoWrite::class)
    fun `DAO raw write methods are protected, compatibility bridges are absent, and write surface is strictly bounded`() {
        val e11Methods = PerfumePartnerProfileDao::class.java.declaredMethods
        val e11ProtectedPrimitives = setOf(
            "insertRawSync",
            "updateRawSync",
            "executeInsertPendingRawSync",
            "executeAuthenticatedActivationRawSync",
            "executeNonActiveTransitionRawSync"
        )
        e11ProtectedPrimitives.forEach { methodName ->
            val m = e11Methods.firstOrNull { it.name.substringBefore('$') == methodName }
            assertNotNull("Expected E11 raw primitive $methodName", m)
            assertTrue("$methodName must be protected", Modifier.isProtected(m!!.modifiers))
        }

        val e12Methods = PartnerProgramRuleDao::class.java.declaredMethods
        val e12ProtectedPrimitives = setOf(
            "insertRawSync",
            "updateEffectiveUntilAndSyncedAtRawSync",
            "executeStageUnverifiedRuleRawSync",
            "executeVerifiedCentralRuleSyncRawSync"
        )
        e12ProtectedPrimitives.forEach { methodName ->
            val m = e12Methods.firstOrNull { it.name.substringBefore('$') == methodName }
            assertNotNull("Expected E12 raw primitive $methodName", m)
            assertTrue("$methodName must be protected", Modifier.isProtected(m!!.modifiers))
        }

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

        // Verify the only non-protected E11 write methods are the exact guarded final entrypoints
        val e11GuardedMethods = e11Methods
            .filter { !Modifier.isProtected(it.modifiers) }
            .filter { method ->
                val name = method.name.substringBefore('$')
                name.startsWith("insert") ||
                    name.startsWith("update") ||
                    name.startsWith("persist") ||
                    name.startsWith("execute") ||
                    name.startsWith("delete") ||
                    name.startsWith("upsert")
            }
        assertEquals(
            setOf(
                "persistNewPendingProfileSync",
                "persistAuthenticatedActivationSync",
                "persistNonActiveTransitionSync"
            ),
            e11GuardedMethods.map { it.name.substringBefore('$') }.toSet()
        )
        e11GuardedMethods.forEach { method ->
            assertTrue("${method.name} must be final", Modifier.isFinal(method.modifiers))
            assertEquals(
                "${method.name} must require E11PartnerProfileDaoWriteAccess as first parameter",
                com.nizamkhadijah.laundrymanagement.data.repository.E11PartnerProfileDaoWriteAccess::class.java,
                method.parameterTypes.firstOrNull()
            )
        }
        val persistNonActiveMethod = e11GuardedMethods.first {
            it.name.substringBefore('$') == "persistNonActiveTransitionSync"
        }
        assertFalse(
            "persistNonActiveTransitionSync must not accept caller-supplied PerfumePartnerProfileEntity",
            persistNonActiveMethod.parameterTypes.contains(PerfumePartnerProfileEntity::class.java)
        )

        // Verify the only non-protected E12 write methods are the exact guarded final entrypoints
        val e12GuardedMethods = e12Methods
            .filter { !Modifier.isProtected(it.modifiers) }
            .filter { method ->
                val name = method.name.substringBefore('$')
                name.startsWith("insert") ||
                    name.startsWith("update") ||
                    name.startsWith("persist") ||
                    name.startsWith("stage") ||
                    name.startsWith("execute") ||
                    name.startsWith("delete") ||
                    name.startsWith("upsert")
            }
        assertEquals(
            setOf("stageUnverifiedRuleSync", "persistVerifiedCentralRuleSync"),
            e12GuardedMethods.map { it.name.substringBefore('$') }.toSet()
        )
        e12GuardedMethods.forEach { method ->
            assertTrue("${method.name} must be final", Modifier.isFinal(method.modifiers))
            assertEquals(
                "${method.name} must require E12PartnerRuleDaoWriteAccess as first parameter",
                com.nizamkhadijah.laundrymanagement.data.repository.E12PartnerRuleDaoWriteAccess::class.java,
                method.parameterTypes.firstOrNull()
            )
        }

        // VerifiedPartnerActivation has no raw mint* methods
        val e11TokenMethods = VerifiedPartnerActivation.Companion::class.java.declaredMethods.map { it.name }
        assertFalse(e11TokenMethods.any { it.startsWith("mint") })
    }

    @Test
    @OptIn(com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyPartnerDaoWrite::class)
    fun `forged DAO write-access witnesses cannot be proxied and repository blocks invalid E11 transitions and timestamps`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = PartnerTestSigningFixture.openInMemoryDb(context)
        val now = 1_700_000_000_000L
        val bizId = "biz-dao-guard"
        PartnerTestSigningFixture.seedBusiness(db, bizId, now)

        try {
            val e11AccessClass = com.nizamkhadijah.laundrymanagement.data.repository.E11PartnerProfileDaoWriteAccess::class.java
            val e12AccessClass = com.nizamkhadijah.laundrymanagement.data.repository.E12PartnerRuleDaoWriteAccess::class.java

            assertTrue(e11AccessClass.isSealed)
            assertEquals(
                setOf("${RoomPerfumePartnerProfileRepository::class.java.name}\$RepoWriteAccess"),
                e11AccessClass.permittedSubclasses?.map { it.name }?.toSet()
            )
            assertTrue(e12AccessClass.isSealed)
            assertEquals(
                setOf("${RoomPartnerProgramRuleRepository::class.java.name}\$RepoWriteAccess"),
                e12AccessClass.permittedSubclasses?.map { it.name }?.toSet()
            )

            var e11ProxyRejected = false
            try {
                java.lang.reflect.Proxy.newProxyInstance(
                    e11AccessClass.classLoader,
                    arrayOf(e11AccessClass)
                ) { _, _, _ -> null }
            } catch (_: IllegalArgumentException) {
                e11ProxyRejected = true
            }
            assertTrue("JVM must refuse Proxy implementation of sealed E11PartnerProfileDaoWriteAccess", e11ProxyRejected)

            var e12ProxyRejected = false
            try {
                java.lang.reflect.Proxy.newProxyInstance(
                    e12AccessClass.classLoader,
                    arrayOf(e12AccessClass)
                ) { _, _, _ -> null }
            } catch (_: IllegalArgumentException) {
                e12ProxyRejected = true
            }
            assertTrue("JVM must refuse Proxy implementation of sealed E12PartnerRuleDaoWriteAccess", e12ProxyRejected)

            // Repository paths enforce E11 lifecycle and timestamp invariants across API 26..36
            val clockMillis = AtomicLong(now)
            val profileRepo = RoomPerfumePartnerProfileRepository(
                database = db,
                syncAuthenticator = PartnerTestSigningFixture.createAuthenticator(emptyMap(), jcs),
                clock = PartnerClock { clockMillis.get() }
            )
            val pending = (profileRepo.createPendingProfile(
                CreatePendingPartnerProfileRequest(bizId, "GUARD-1")
            ) as PartnerProfileResult.Verified).value

            assertTrue(
                (profileRepo.suspendProfile(bizId, pending.id) as PartnerProfileResult.Rejected)
                    .failure is PartnerProfileFailure.ForbiddenStatusTransition
            )
            clockMillis.set(now - 1L)
            assertTrue(
                (profileRepo.terminateProfile(bizId, pending.id) as PartnerProfileResult.Rejected)
                    .failure is PartnerProfileFailure.InvalidTimestampInvariant
            )
            clockMillis.set(now + 100L)
            val terminated = (profileRepo.terminateProfile(bizId, pending.id) as PartnerProfileResult.Verified).value
            assertEquals(PartnerProfileStatus.TERMINATED, terminated.partnerStatus)
            assertEquals(now + 100L, terminated.terminatedAt)
            assertEquals(now + 100L, terminated.updatedAt)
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
