package com.nizamkhadijah.laundrymanagement.domain.partner

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.entity.PartnerProgramRuleEntity
import com.nizamkhadijah.laundrymanagement.data.repository.RoomPartnerProgramRuleRepository
import com.nizamkhadijah.laundrymanagement.domain.license.Rfc8785JcsCanonicalizer
import java.util.concurrent.atomic.AtomicLong
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class E12PartnerProgramRuleRepositoryTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var clockMillis: AtomicLong
    private lateinit var repository: RoomPartnerProgramRuleRepository
    private val jcs = Rfc8785JcsCanonicalizer()

    private val bizA = "biz-e12-a"
    private val bizB = "biz-e12-b"

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = PartnerTestSigningFixture.openInMemoryDb(context)
        clockMillis = AtomicLong(1_700_000_000_000L)

        PartnerTestSigningFixture.seedBusiness(db, bizA, clockMillis.get())
        PartnerTestSigningFixture.seedBusiness(db, bizB, clockMillis.get())

        repository = RoomPartnerProgramRuleRepository(
            database = db,
            jcsCanonicalizer = jcs,
            clock = PartnerClock { clockMillis.get() }
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `01 rejects non-positive rule_version 0 and negative`() {
        for (badVersion in listOf(0L, -1L, -99L)) {
            val res = repository.syncRule(
                SyncPartnerProgramRuleRequest(
                    businessId = bizA,
                    centralRuleId = "rule-1",
                    ruleVersion = badVersion,
                    ruleType = "CREDIT",
                    ruleConfig = """{"schema_version":1}""",
                    effectiveFrom = 1_000L,
                    effectiveUntil = 2_000L
                )
            )
            assertTrue(res is PartnerRuleResult.Rejected)
            assertTrue((res as PartnerRuleResult.Rejected).failure is PartnerRuleFailure.InvalidRuleVersion)
        }
    }

    @Test
    fun `02 rejects invalid or unknown rule_type`() {
        for (badType in listOf("", "DISCOUNT", "credit", "UNKNOWN")) {
            val res = repository.syncRule(
                SyncPartnerProgramRuleRequest(
                    businessId = bizA,
                    centralRuleId = "rule-1",
                    ruleVersion = 1L,
                    ruleType = badType,
                    ruleConfig = "{}",
                    effectiveFrom = 1_000L
                )
            )
            assertTrue(res is PartnerRuleResult.Rejected)
            assertTrue((res as PartnerRuleResult.Rejected).failure is PartnerRuleFailure.InvalidRuleType)
        }
    }

    @Test
    fun `03 rejects invalid effective intervals negative start equal bounds or inverted bounds`() {
        val invalidIntervals = listOf(
            -1L to 1_000L,
            1_000L to 1_000L,
            2_000L to 1_000L,
            0L to 0L
        )
        for ((from, until) in invalidIntervals) {
            val res = repository.syncRule(
                SyncPartnerProgramRuleRequest(
                    businessId = bizA,
                    centralRuleId = "rule-3",
                    ruleVersion = 1L,
                    ruleType = "CREDIT",
                    ruleConfig = "{}",
                    effectiveFrom = from,
                    effectiveUntil = until
                )
            )
            assertTrue("Expected failure for [$from, $until)", res is PartnerRuleResult.Rejected)
            assertTrue((res as PartnerRuleResult.Rejected).failure is PartnerRuleFailure.InvalidEffectiveInterval)
        }
    }

    @Test
    fun `04 rejects invalid rule_config JSON including malformed non-object trailing garbage duplicate keys and BOM`() {
        val badConfigs = listOf(
            "",
            "   ",
            "{bad}",
            "[]",
            "\"scalar\"",
            "123",
            """{"a":1,}""",
            """{"a":1} trailing""",
            """{"a":1,"a":2}""",
            "\uFEFF{\"a\":1}"
        )
        for (rawConfig in badConfigs) {
            val res = repository.syncRule(
                SyncPartnerProgramRuleRequest(
                    businessId = bizA,
                    centralRuleId = "rule-4",
                    ruleVersion = 1L,
                    ruleType = "CREDIT",
                    ruleConfig = rawConfig,
                    effectiveFrom = 1_000L
                )
            )
            assertTrue("Expected InvalidRuleConfigJson for: $rawConfig", res is PartnerRuleResult.Rejected)
            assertTrue((res as PartnerRuleResult.Rejected).failure is PartnerRuleFailure.InvalidRuleConfigJson)
        }
    }

    @Test
    fun `05 accepts valid strict JSON rule_config for CREDIT without assuming uncontracted fields`() {
        val emptyObjRes = repository.syncRule(
            SyncPartnerProgramRuleRequest(
                businessId = bizA,
                centralRuleId = "rule-5a",
                ruleVersion = 1L,
                ruleType = "CREDIT",
                ruleConfig = "{}",
                effectiveFrom = 1_000L,
                effectiveUntil = 2_000L
            )
        )
        assertTrue(emptyObjRes is PartnerRuleResult.Verified)
        val persisted = ((emptyObjRes as PartnerRuleResult.Verified).value as PartnerRuleSyncOutcome.Persisted).rule
        assertEquals("{}", persisted.canonicalRuleConfig)
        assertEquals(PartnerRuleType.CREDIT, persisted.ruleType)

        val nestedRes = repository.syncRule(
            SyncPartnerProgramRuleRequest(
                businessId = bizA,
                centralRuleId = "rule-5b",
                ruleVersion = 1L,
                ruleType = "CREDIT",
                ruleConfig = """{"b": 2, "a": {"z": true, "m": [1, 2]}}""",
                effectiveFrom = 1_000L
            )
        )
        assertTrue(nestedRes is PartnerRuleResult.Verified)
        val canonicalNested = ((nestedRes as PartnerRuleResult.Verified).value as PartnerRuleSyncOutcome.Persisted).rule.canonicalRuleConfig
        assertEquals("""{"a":{"m":[1,2],"z":true},"b":2}""", canonicalNested)
    }

    @Test
    fun `06 sync higher rule_version with adjacent non-overlapping half-open intervals succeeds`() {
        val v1 = repository.syncRule(
            SyncPartnerProgramRuleRequest(
                businessId = bizA,
                centralRuleId = "rule-6",
                ruleVersion = 1L,
                ruleType = "CREDIT",
                ruleConfig = """{"v":1}""",
                effectiveFrom = 1_000L,
                effectiveUntil = 2_000L
            )
        )
        val v2 = repository.syncRule(
            SyncPartnerProgramRuleRequest(
                businessId = bizA,
                centralRuleId = "rule-6",
                ruleVersion = 2L,
                ruleType = "CREDIT",
                ruleConfig = """{"v":2}""",
                effectiveFrom = 2_000L,
                effectiveUntil = 3_000L
            )
        )
        assertTrue(v1 is PartnerRuleResult.Verified)
        assertTrue(v2 is PartnerRuleResult.Verified)
        assertEquals(2, (repository.listRules(bizA) as PartnerRuleResult.Verified).value.size)
    }

    @Test
    fun `07 rejects lower rule_version rollback without overwriting higher version`() {
        repository.syncRule(
            SyncPartnerProgramRuleRequest(
                businessId = bizA,
                centralRuleId = "rule-7",
                ruleVersion = 5L,
                ruleType = "CREDIT",
                ruleConfig = """{"v":5}""",
                effectiveFrom = 5_000L,
                effectiveUntil = 6_000L
            )
        )

        val rollback = repository.syncRule(
            SyncPartnerProgramRuleRequest(
                businessId = bizA,
                centralRuleId = "rule-7",
                ruleVersion = 4L,
                ruleType = "CREDIT",
                ruleConfig = """{"v":4}""",
                effectiveFrom = 1_000L,
                effectiveUntil = 2_000L
            )
        )
        assertTrue(rollback is PartnerRuleResult.Rejected)
        val failure = (rollback as PartnerRuleResult.Rejected).failure
        assertTrue(failure is PartnerRuleFailure.VersionRollback)
        assertEquals(5L, (failure as PartnerRuleFailure.VersionRollback).storedMaxVersion)
        assertEquals(4L, failure.incomingVersion)
    }

    @Test
    fun `08 identical same-version resync even with reordered JSON keys is IdempotentNoOp`() {
        val first = repository.syncRule(
            SyncPartnerProgramRuleRequest(
                businessId = bizA,
                centralRuleId = "rule-8",
                ruleVersion = 1L,
                ruleType = "CREDIT",
                ruleConfig = """{"b":2,"a":1}""",
                effectiveFrom = 1_000L,
                effectiveUntil = 2_000L,
                syncedAt = 1_500L
            )
        )
        val persisted = ((first as PartnerRuleResult.Verified).value as PartnerRuleSyncOutcome.Persisted).rule

        val resync = repository.syncRule(
            SyncPartnerProgramRuleRequest(
                businessId = bizA,
                centralRuleId = "rule-8",
                ruleVersion = 1L,
                ruleType = "CREDIT",
                ruleConfig = """ { "a" : 1 , "b" : 2 } """,
                effectiveFrom = 1_000L,
                effectiveUntil = 2_000L,
                syncedAt = 9_999L
            )
        )
        assertTrue(resync is PartnerRuleResult.Verified)
        val outcome = (resync as PartnerRuleResult.Verified).value
        assertTrue(outcome is PartnerRuleSyncOutcome.IdempotentNoOp)
        assertEquals(persisted.id, (outcome as PartnerRuleSyncOutcome.IdempotentNoOp).existingRule.id)
        assertEquals(1, (repository.listRules(bizA) as PartnerRuleResult.Verified).value.size)
    }

    @Test
    fun `09 same-version conflict with differing payload is rejected and never overwrites LWW`() {
        repository.syncRule(
            SyncPartnerProgramRuleRequest(
                businessId = bizA,
                centralRuleId = "rule-9",
                ruleVersion = 3L,
                ruleType = "CREDIT",
                ruleConfig = """{"rate":1}""",
                effectiveFrom = 1_000L,
                effectiveUntil = 2_000L
            )
        )

        val conflicts = listOf(
            SyncPartnerProgramRuleRequest(bizA, "rule-9", 3L, "CREDIT", """{"rate":2}""", 1_000L, 2_000L),
            SyncPartnerProgramRuleRequest(bizA, "rule-9", 3L, "CREDIT", """{"rate":1}""", 1_001L, 2_000L),
            SyncPartnerProgramRuleRequest(bizA, "rule-9", 3L, "CREDIT", """{"rate":1}""", 1_000L, 2_500L),
            SyncPartnerProgramRuleRequest(bizA, "rule-9", 3L, "POINT", """{"rate":1}""", 1_000L, 2_000L)
        )
        for (req in conflicts) {
            val res = repository.syncRule(req)
            assertTrue(res is PartnerRuleResult.Rejected)
            assertTrue((res as PartnerRuleResult.Rejected).failure is PartnerRuleFailure.SameVersionConflict)
        }
    }

    @Test
    fun `10 overlapping intervals within same central_rule_id are rejected across bounded open and containment cases`() {
        repository.syncRule(
            SyncPartnerProgramRuleRequest(
                businessId = bizA,
                centralRuleId = "rule-10",
                ruleVersion = 1L,
                ruleType = "CREDIT",
                ruleConfig = """{"v":1}""",
                effectiveFrom = 1_000L,
                effectiveUntil = 2_000L
            )
        )
        // Partial end overlap [1500, 2500)
        val overlap1 = repository.syncRule(
            SyncPartnerProgramRuleRequest(bizA, "rule-10", 2L, "CREDIT", """{"v":2}""", 1_500L, 2_500L)
        )
        assertTrue((overlap1 as PartnerRuleResult.Rejected).failure is PartnerRuleFailure.OverlappingEffectiveInterval)

        // Open-ended starting before existing ends [1999, null)
        val overlap2 = repository.syncRule(
            SyncPartnerProgramRuleRequest(bizA, "rule-10", 2L, "CREDIT", """{"v":2}""", 1_999L, null)
        )
        assertTrue((overlap2 as PartnerRuleResult.Rejected).failure is PartnerRuleFailure.OverlappingEffectiveInterval)

        // Superset [500, 3000)
        val overlap3 = repository.syncRule(
            SyncPartnerProgramRuleRequest(bizA, "rule-10", 2L, "CREDIT", """{"v":2}""", 500L, 3_000L)
        )
        assertTrue((overlap3 as PartnerRuleResult.Rejected).failure is PartnerRuleFailure.OverlappingEffectiveInterval)

        // Valid open-ended starting right at 2000 [2000, null) succeeds, then later v3 overlapping [5000, 6000) fails
        assertTrue(
            repository.syncRule(
                SyncPartnerProgramRuleRequest(bizA, "rule-10", 2L, "CREDIT", """{"v":2}""", 2_000L, null)
            ) is PartnerRuleResult.Verified
        )
        val overlapOpen = repository.syncRule(
            SyncPartnerProgramRuleRequest(bizA, "rule-10", 3L, "CREDIT", """{"v":3}""", 5_000L, 6_000L)
        )
        assertTrue((overlapOpen as PartnerRuleResult.Rejected).failure is PartnerRuleFailure.OverlappingEffectiveInterval)
    }

    @Test
    fun `11 overlapping intervals across different central_rule_ids do not fail sync`() {
        val r1 = repository.syncRule(
            SyncPartnerProgramRuleRequest(bizA, "central-A", 1L, "CREDIT", """{"k":"A"}""", 1_000L, 5_000L)
        )
        val r2 = repository.syncRule(
            SyncPartnerProgramRuleRequest(bizA, "central-B", 1L, "CREDIT", """{"k":"B"}""", 2_000L, 6_000L)
        )
        assertTrue(r1 is PartnerRuleResult.Verified)
        assertTrue(r2 is PartnerRuleResult.Verified)
    }

    @Test
    fun `12 selectEffectiveRule rejects POINT EXCHANGE and REWARD for M3 even when valid rows exist`() {
        repository.syncRule(
            SyncPartnerProgramRuleRequest(bizA, "pt-1", 1L, "POINT", "{}", 1_000L, 9_000L)
        )
        repository.syncRule(
            SyncPartnerProgramRuleRequest(bizA, "ex-1", 1L, "EXCHANGE", "{}", 1_000L, 9_000L)
        )
        repository.syncRule(
            SyncPartnerProgramRuleRequest(bizA, "rw-1", 1L, "REWARD", "{}", 1_000L, 9_000L)
        )

        for (inactiveType in listOf(PartnerRuleType.POINT, PartnerRuleType.EXCHANGE, PartnerRuleType.REWARD)) {
            val res = repository.selectEffectiveRule(bizA, inactiveType, 2_000L)
            assertTrue(res is PartnerRuleResult.Rejected)
            assertTrue((res as PartnerRuleResult.Rejected).failure is PartnerRuleFailure.InactiveRuleTypeForM3)
        }
    }

    @Test
    fun `13 selectEffectiveCreditRule matches half-open interval start inclusive and open-ended until null`() {
        val bounded = ((repository.syncRule(
            SyncPartnerProgramRuleRequest(bizA, "c-13", 1L, "CREDIT", """{"slot":1}""", 1_000L, 2_000L)
        ) as PartnerRuleResult.Verified).value as PartnerRuleSyncOutcome.Persisted).rule

        val openEnded = ((repository.syncRule(
            SyncPartnerProgramRuleRequest(bizA, "c-13", 2L, "CREDIT", """{"slot":2}""", 2_000L, null)
        ) as PartnerRuleResult.Verified).value as PartnerRuleSyncOutcome.Persisted).rule

        assertEquals(
            bounded.id,
            (repository.selectEffectiveCreditRule(bizA, 1_000L) as PartnerRuleResult.Verified).value.id
        )
        assertEquals(
            bounded.id,
            (repository.selectEffectiveCreditRule(bizA, 1_999L) as PartnerRuleResult.Verified).value.id
        )
        // Exact boundary t == 2000 transitions cleanly from bounded to openEnded
        assertEquals(
            openEnded.id,
            (repository.selectEffectiveCreditRule(bizA, 2_000L) as PartnerRuleResult.Verified).value.id
        )
        assertEquals(
            openEnded.id,
            (repository.selectEffectiveCreditRule(bizA, 9_999_999L) as PartnerRuleResult.Verified).value.id
        )
    }

    @Test
    fun `14 rejects at half-open effective_until end and outside interval`() {
        repository.syncRule(
            SyncPartnerProgramRuleRequest(bizA, "c-14", 1L, "CREDIT", "{}", 1_000L, 2_000L)
        )

        val before = repository.selectEffectiveCreditRule(bizA, 999L)
        assertTrue((before as PartnerRuleResult.Rejected).failure is PartnerRuleFailure.NoEffectiveRuleFound)

        val atEnd = repository.selectEffectiveCreditRule(bizA, 2_000L)
        assertTrue((atEnd as PartnerRuleResult.Rejected).failure is PartnerRuleFailure.NoEffectiveRuleFound)
    }

    @Test
    fun `15 unsynced rule with synced_at null is ignored and fails closed even if covering timestamp`() {
        db.partnerProgramRuleDao().insertSync(
            PartnerProgramRuleEntity(
                id = "unsynced-rule-15",
                businessId = bizA,
                centralRuleId = "c-15",
                ruleVersion = 1L,
                ruleType = "CREDIT",
                ruleConfig = "{}",
                effectiveFrom = 1_000L,
                effectiveUntil = 5_000L,
                syncedAt = null,
                createdAt = 900L
            )
        )

        val res = repository.selectEffectiveCreditRule(bizA, 2_500L)
        assertTrue(res is PartnerRuleResult.Rejected)
        val failure = (res as PartnerRuleResult.Rejected).failure
        assertTrue(failure is PartnerRuleFailure.UnsyncedEffectiveRuleFound)
        assertEquals(listOf("unsynced-rule-15"), (failure as PartnerRuleFailure.UnsyncedEffectiveRuleFound).unsyncedRuleIds)
    }

    @Test
    fun `16 fail-closed when zero effective CREDIT rules exist`() {
        val res = repository.selectEffectiveCreditRule(bizA, 2_000L)
        assertTrue(res is PartnerRuleResult.Rejected)
        assertTrue((res as PartnerRuleResult.Rejected).failure is PartnerRuleFailure.NoEffectiveRuleFound)
    }

    @Test
    fun `17 fail-closed AmbiguousEffectiveRules when more than one effective CREDIT rule exists regardless of version`() {
        val rA = ((repository.syncRule(
            SyncPartnerProgramRuleRequest(bizA, "central-1", 1L, "CREDIT", """{"src":1}""", 1_000L, 5_000L)
        ) as PartnerRuleResult.Verified).value as PartnerRuleSyncOutcome.Persisted).rule

        val rB = ((repository.syncRule(
            SyncPartnerProgramRuleRequest(bizA, "central-2", 99L, "CREDIT", """{"src":2}""", 2_000L, 4_000L)
        ) as PartnerRuleResult.Verified).value as PartnerRuleSyncOutcome.Persisted).rule

        // Before overlap [1000..1999] -> uniquely resolves rA
        assertEquals(rA.id, (repository.selectEffectiveCreditRule(bizA, 1_500L) as PartnerRuleResult.Verified).value.id)

        // Inside overlap [2000..3999] -> fails closed (never picks highest version or newest)
        val ambiguous = repository.selectEffectiveCreditRule(bizA, 3_000L)
        assertTrue(ambiguous is PartnerRuleResult.Rejected)
        val failure = (ambiguous as PartnerRuleResult.Rejected).failure
        assertTrue(failure is PartnerRuleFailure.AmbiguousEffectiveRules)
        assertEquals(setOf(rA.id, rB.id), (failure as PartnerRuleFailure.AmbiguousEffectiveRules).candidateIds.toSet())

        // After rB ends [4000..4999] -> uniquely resolves rA again
        assertEquals(rA.id, (repository.selectEffectiveCreditRule(bizA, 4_500L) as PartnerRuleResult.Verified).value.id)
    }

    @Test
    fun `18 offline synced rule remains effective after long offline duration without arbitrary cache TTL`() {
        val syncTime = 1_700_000_000_000L
        val oneHundredEightyDaysMillis = 180L * 24L * 60L * 60L * 1000L
        repository.syncRule(
            SyncPartnerProgramRuleRequest(
                businessId = bizA,
                centralRuleId = "c-offline",
                ruleVersion = 1L,
                ruleType = "CREDIT",
                ruleConfig = """{"offline_ok":true}""",
                effectiveFrom = syncTime,
                effectiveUntil = syncTime + oneHundredEightyDaysMillis + 1_000_000L,
                syncedAt = syncTime
            )
        )

        val laterWhileOffline = syncTime + oneHundredEightyDaysMillis
        val selected = repository.selectEffectiveCreditRule(bizA, laterWhileOffline)
        assertTrue(selected is PartnerRuleResult.Verified)
        assertEquals(syncTime, (selected as PartnerRuleResult.Verified).value.syncedAt)
    }

    @Test
    fun `19 multi-tenant isolation and corrupted stored rule_config detection fail closed`() {
        val rA = ((repository.syncRule(
            SyncPartnerProgramRuleRequest(bizA, "shared-central", 1L, "CREDIT", """{"tenant":"A"}""", 1_000L, 5_000L)
        ) as PartnerRuleResult.Verified).value as PartnerRuleSyncOutcome.Persisted).rule

        val rB = ((repository.syncRule(
            SyncPartnerProgramRuleRequest(bizB, "shared-central", 1L, "CREDIT", """{"tenant":"B"}""", 1_000L, 5_000L)
        ) as PartnerRuleResult.Verified).value as PartnerRuleSyncOutcome.Persisted).rule

        assertNotEquals(rA.id, rB.id)
        assertEquals(rA.id, (repository.selectEffectiveCreditRule(bizA, 2_000L) as PartnerRuleResult.Verified).value.id)
        assertEquals(rB.id, (repository.selectEffectiveCreditRule(bizB, 2_000L) as PartnerRuleResult.Verified).value.id)
        assertNull((repository.getRuleById(bizA, rB.id) as PartnerRuleResult.Verified).value)

        // SQLite immutability trigger blocks direct UPDATE of rule_config
        var triggerBlockedUpdate = false
        try {
            db.openHelper.writableDatabase.execSQL(
                "UPDATE partner_program_rules SET rule_config = ? WHERE id = ?",
                arrayOf("""{"tampered":true}""", rA.id)
            )
        } catch (_: android.database.sqlite.SQLiteConstraintException) {
            triggerBlockedUpdate = true
        }
        assertTrue(triggerBlockedUpdate)

        // Duplicate-key JSON inserted via raw SQL passes SQLite json_valid/json_type but fails strict repository validation fail-closed
        db.openHelper.writableDatabase.execSQL(
            """
            INSERT INTO partner_program_rules (
                id, business_id, central_rule_id, rule_version, rule_type, rule_config,
                effective_from, effective_until, synced_at, created_at
            ) VALUES (?, ?, ?, 1, 'CREDIT', ?, 10000, 20000, 10000, 10000)
            """.trimIndent(),
            arrayOf("dup-key-corrupt-row", bizA, "corrupt-central", """{"a":1,"a":2}""")
        )
        val selectCorrupted = repository.selectEffectiveCreditRule(bizA, 15_000L)
        assertTrue((selectCorrupted as PartnerRuleResult.Rejected).failure is PartnerRuleFailure.CorruptedCachedRule)

        val readCorrupted = repository.getRuleById(bizA, "dup-key-corrupt-row")
        assertTrue((readCorrupted as PartnerRuleResult.Rejected).failure is PartnerRuleFailure.CorruptedCachedRule)
    }
}
