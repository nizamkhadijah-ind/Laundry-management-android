package com.nizamkhadijah.laundrymanagement.domain.partner

import android.content.Context
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.repository.RoomPartnerProgramRuleRepository
import com.nizamkhadijah.laundrymanagement.data.repository.RoomPerfumePartnerProfileRepository
import com.nizamkhadijah.laundrymanagement.di.AppContainer
import com.nizamkhadijah.laundrymanagement.domain.license.Rfc8785JcsCanonicalizer
import java.io.File
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Multi-API (26..36), fresh v9 vs migrated v8->v9, concurrency serialization, and AppContainer DI
 * verification for M3-B3 (E11 + E12).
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
                val now = 1_700_000_000_000L
                val bizId = "biz-compat"
                PartnerTestSigningFixture.seedBusiness(db, bizId, now)

                val profileRepo = RoomPerfumePartnerProfileRepository(
                    database = db,
                    syncAuthenticator = PartnerTestSigningFixture.createAuthenticator(mapOf(keyId to keyPair), jcs),
                    clock = PartnerClock { now }
                )
                val ruleRepo = RoomPartnerProgramRuleRepository(
                    database = db,
                    jcsCanonicalizer = jcs,
                    clock = PartnerClock { now }
                )

                val p1 = (profileRepo.createPendingProfile(
                    CreatePendingPartnerProfileRequest(bizId, "COMPAT-1")
                ) as PartnerProfileResult.Verified).value
                val p2 = (profileRepo.createPendingProfile(
                    CreatePendingPartnerProfileRequest(bizId, "COMPAT-2")
                ) as PartnerProfileResult.Verified).value

                val claims1 = PartnerTestSigningFixture.buildE11SyncClaimsJson(
                    syncId = "s1-${UUID.randomUUID()}",
                    businessId = bizId,
                    partnerCode = "COMPAT-1",
                    profileId = p1.id,
                    issuedAt = now
                )
                val act1 = profileRepo.activateProfileFromServerSync(
                    AuthenticatedPartnerActivationRequest(
                        businessId = bizId,
                        partnerCode = "COMPAT-1",
                        profileId = p1.id,
                        syncProof = PartnerTestSigningFixture.buildSignedProof(jcs, keyId, keyPair, claims1)
                    )
                )
                assertTrue(act1 is PartnerProfileResult.Verified)

                val claims2 = PartnerTestSigningFixture.buildE11SyncClaimsJson(
                    syncId = "s2-${UUID.randomUUID()}",
                    businessId = bizId,
                    partnerCode = "COMPAT-2",
                    profileId = p2.id,
                    issuedAt = now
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

                val syncRule = ruleRepo.syncRule(
                    SyncPartnerProgramRuleRequest(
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
                assertEquals(
                    "compat-rule",
                    (ruleRepo.selectEffectiveCreditRule(bizId, now) as PartnerRuleResult.Verified).value.centralRuleId
                )
            }
        } finally {
            freshDb.close()
            migratedDb.close()
            deleteDbFiles(context, dbName)
        }
    }

    @Test
    fun `concurrent E11 activation and E12 rule sync serialize safely without invariant leaks`() {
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

            val activeCount = e11Results.count { it is PartnerProfileResult.Verified }
            val rejectedCount = e11Results.count {
                it is PartnerProfileResult.Rejected && it.failure is PartnerProfileFailure.ActiveProfileAlreadyExists
            }
            assertEquals(1, activeCount)
            assertEquals(workerCount - 1, rejectedCount)
            assertNotNull((profileRepo.getActiveProfile(bizId) as PartnerProfileResult.Verified).value)

            // Concurrent identical E12 rule sync -> 1 Persisted + (N-1) IdempotentNoOp
            val ruleStart = CountDownLatch(1)
            val ruleDone = CountDownLatch(workerCount)
            val e12Results = java.util.Collections.synchronizedList(mutableListOf<PartnerRuleResult<PartnerRuleSyncOutcome>>())
            repeat(workerCount) {
                executor.submit {
                    try {
                        ruleStart.await(5, TimeUnit.SECONDS)
                        e12Results.add(
                            ruleRepo.syncRule(
                                SyncPartnerProgramRuleRequest(
                                    businessId = bizId,
                                    centralRuleId = "conc-rule",
                                    ruleVersion = 1L,
                                    ruleType = "CREDIT",
                                    ruleConfig = """{"a":1,"b":2}""",
                                    effectiveFrom = 1_000L,
                                    effectiveUntil = 5_000L
                                )
                            )
                        )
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
    fun `AppContainer exposes fail-closed E11 and E12 repositories`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        AppDatabase.resetInstanceForTesting()
        val ioExecutor = Executors.newSingleThreadExecutor()
        try {
            val container = AppContainer(context)
            assertNotNull(container.partnerProfileSyncAuthenticator)
            assertNotNull(container.perfumePartnerProfileRepository)
            assertNotNull(container.partnerProgramRuleRepository)

            val localGuard = container.perfumePartnerProfileRepository.attemptLocalActivation("any", "any")
            assertTrue((localGuard as PartnerProfileResult.Rejected).failure is PartnerProfileFailure.UnauthorizedActivation)

            val noRule = ioExecutor.submit<PartnerRuleResult<PartnerProgramRule>> {
                container.partnerProgramRuleRepository.selectEffectiveCreditRule("missing-biz", 1_000L)
            }.get(10, TimeUnit.SECONDS)
            assertTrue((noRule as PartnerRuleResult.Rejected).failure is PartnerRuleFailure.NoEffectiveRuleFound)
        } finally {
            ioExecutor.shutdownNow()
            AppDatabase.resetInstanceForTesting()
        }
    }
}
