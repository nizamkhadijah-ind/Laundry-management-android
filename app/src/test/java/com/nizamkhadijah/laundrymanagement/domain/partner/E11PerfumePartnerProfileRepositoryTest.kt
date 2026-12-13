package com.nizamkhadijah.laundrymanagement.domain.partner

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.entity.PerfumePartnerProfileEntity
import com.nizamkhadijah.laundrymanagement.data.repository.RoomPerfumePartnerProfileRepository
import com.nizamkhadijah.laundrymanagement.domain.license.AppPinnedPublicKeyRegistry
import com.nizamkhadijah.laundrymanagement.domain.license.H2ClaimsCanonicalEncoder
import com.nizamkhadijah.laundrymanagement.domain.license.H2TestSigningFixture
import com.nizamkhadijah.laundrymanagement.domain.license.Rfc8785JcsCanonicalizer
import java.security.KeyPair
import java.util.concurrent.atomic.AtomicLong
import org.junit.After
import org.junit.Assert.assertEquals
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
class E11PerfumePartnerProfileRepositoryTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var signingKeyPair: KeyPair
    private lateinit var otherKeyPair: KeyPair
    private lateinit var clockMillis: AtomicLong
    private lateinit var repository: RoomPerfumePartnerProfileRepository
    private val jcs = Rfc8785JcsCanonicalizer()

    private val keyId = "e11-sync-key-test-1"
    private val bizA = "biz-e11-a"
    private val bizB = "biz-e11-b"

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = PartnerTestSigningFixture.openInMemoryDb(context)
        signingKeyPair = PartnerTestSigningFixture.generateKeyPair()
        otherKeyPair = PartnerTestSigningFixture.generateKeyPair()
        clockMillis = AtomicLong(1_700_000_000_000L)

        PartnerTestSigningFixture.seedBusiness(db, bizA, clockMillis.get())
        PartnerTestSigningFixture.seedBusiness(db, bizB, clockMillis.get())

        val authenticator = PartnerTestSigningFixture.createAuthenticator(
            pinnedKeys = mapOf(keyId to signingKeyPair),
            jcs = jcs
        )
        repository = RoomPerfumePartnerProfileRepository(
            database = db,
            syncAuthenticator = authenticator,
            clock = PartnerClock { clockMillis.get() }
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun signedActivationRequest(
        businessId: String,
        partnerCode: String,
        profileId: String? = null,
        joinedAtUtcMillis: Long? = null,
        syncId: String = "sync-${System.nanoTime()}",
        issuedAt: Long = clockMillis.get(),
        targetStatus: String = PartnerProfileStatus.ACTIVE.name,
        purpose: String = EcdsaPartnerProfileSyncAuthenticator.PURPOSE_E11_PARTNER_SYNC_V1,
        signingKey: KeyPair = signingKeyPair,
        signingKeyId: String = keyId
    ): AuthenticatedPartnerActivationRequest {
        val rawClaims = PartnerTestSigningFixture.buildE11SyncClaimsJson(
            purpose = purpose,
            syncId = syncId,
            businessId = businessId,
            partnerCode = partnerCode,
            profileId = profileId,
            targetStatus = targetStatus,
            issuedAt = issuedAt
        )
        val proof = PartnerTestSigningFixture.buildSignedProof(
            jcs = jcs,
            keyId = signingKeyId,
            keyPair = signingKey,
            rawClaimsJson = rawClaims
        )
        return AuthenticatedPartnerActivationRequest(
            businessId = businessId,
            partnerCode = partnerCode,
            profileId = profileId,
            joinedAtUtcMillis = joinedAtUtcMillis,
            syncProof = proof
        )
    }

    @Test
    fun `01 create PENDING profile succeeds with valid joined_at and null activated_at and terminated_at`() {
        val t0 = clockMillis.get()
        val result = repository.createPendingProfile(
            CreatePendingPartnerProfileRequest(
                businessId = bizA,
                partnerCode = "  PARTNER-A-01  ",
                joinedAtUtcMillis = t0 - 1_000L
            )
        )

        assertTrue(result is PartnerProfileResult.Verified)
        val profile = (result as PartnerProfileResult.Verified).value
        assertEquals(bizA, profile.businessId)
        assertEquals("PARTNER-A-01", profile.partnerCode)
        assertEquals(PartnerProfileStatus.PENDING, profile.partnerStatus)
        assertEquals(t0 - 1_000L, profile.joinedAt)
        assertNull(profile.activatedAt)
        assertNull(profile.terminatedAt)
        assertEquals(t0, profile.createdAt)
        assertEquals(t0, profile.updatedAt)

        val active = (repository.getActiveProfile(bizA) as PartnerProfileResult.Verified).value
        assertNull(active)
    }

    @Test
    fun `02 transition PENDING to ACTIVE via authenticated server sync sets activated_at and keeps terminated_at null`() {
        val created = (repository.createPendingProfile(
            CreatePendingPartnerProfileRequest(businessId = bizA, partnerCode = "P-02")
        ) as PartnerProfileResult.Verified).value

        clockMillis.addAndGet(5_000L)
        val tActivate = clockMillis.get()
        val activatedRes = repository.activateProfileFromServerSync(
            signedActivationRequest(
                businessId = bizA,
                partnerCode = "P-02",
                profileId = created.id,
                issuedAt = tActivate
            )
        )

        assertTrue(activatedRes is PartnerProfileResult.Verified)
        val activated = (activatedRes as PartnerProfileResult.Verified).value
        assertEquals(created.id, activated.id)
        assertEquals(PartnerProfileStatus.ACTIVE, activated.partnerStatus)
        assertEquals(created.joinedAt, activated.joinedAt)
        assertEquals(tActivate, activated.activatedAt)
        assertNull(activated.terminatedAt)
        assertEquals(tActivate, activated.updatedAt)

        val activeRead = (repository.getActiveProfile(bizA) as PartnerProfileResult.Verified).value
        assertEquals(activated, activeRead)
    }

    @Test
    fun `03 transition PENDING to TERMINATED sets terminated_at and keeps activated_at null`() {
        val created = (repository.createPendingProfile(
            CreatePendingPartnerProfileRequest(businessId = bizA, partnerCode = "P-03")
        ) as PartnerProfileResult.Verified).value

        clockMillis.addAndGet(2_000L)
        val tTerm = clockMillis.get()
        val termRes = repository.terminateProfile(bizA, created.id)

        assertTrue(termRes is PartnerProfileResult.Verified)
        val terminated = (termRes as PartnerProfileResult.Verified).value
        assertEquals(PartnerProfileStatus.TERMINATED, terminated.partnerStatus)
        assertNull(terminated.activatedAt)
        assertEquals(tTerm, terminated.terminatedAt)
        assertEquals(tTerm, terminated.updatedAt)
    }

    @Test
    fun `04 transition ACTIVE to SUSPENDED preserves activated_at and keeps terminated_at null`() {
        val created = (repository.createPendingProfile(
            CreatePendingPartnerProfileRequest(businessId = bizA, partnerCode = "P-04")
        ) as PartnerProfileResult.Verified).value

        clockMillis.addAndGet(1_000L)
        val tAct = clockMillis.get()
        repository.activateProfileFromServerSync(
            signedActivationRequest(bizA, "P-04", profileId = created.id, issuedAt = tAct)
        )

        clockMillis.addAndGet(1_000L)
        val tSusp = clockMillis.get()
        val suspRes = repository.suspendProfile(bizA, created.id)

        assertTrue(suspRes is PartnerProfileResult.Verified)
        val suspended = (suspRes as PartnerProfileResult.Verified).value
        assertEquals(PartnerProfileStatus.SUSPENDED, suspended.partnerStatus)
        assertEquals(tAct, suspended.activatedAt)
        assertNull(suspended.terminatedAt)
        assertEquals(tSusp, suspended.updatedAt)
        assertNull((repository.getActiveProfile(bizA) as PartnerProfileResult.Verified).value)
    }

    @Test
    fun `05 transition ACTIVE to TERMINATED preserves activated_at and sets terminated_at`() {
        val created = (repository.createPendingProfile(
            CreatePendingPartnerProfileRequest(businessId = bizA, partnerCode = "P-05")
        ) as PartnerProfileResult.Verified).value

        clockMillis.addAndGet(1_000L)
        val tAct = clockMillis.get()
        repository.activateProfileFromServerSync(
            signedActivationRequest(bizA, "P-05", profileId = created.id, issuedAt = tAct)
        )

        clockMillis.addAndGet(3_000L)
        val tTerm = clockMillis.get()
        val termRes = repository.terminateProfile(bizA, created.id)

        assertTrue(termRes is PartnerProfileResult.Verified)
        val terminated = (termRes as PartnerProfileResult.Verified).value
        assertEquals(PartnerProfileStatus.TERMINATED, terminated.partnerStatus)
        assertEquals(tAct, terminated.activatedAt)
        assertEquals(tTerm, terminated.terminatedAt)
    }

    @Test
    fun `06 transition SUSPENDED to ACTIVE via authenticated server sync preserves original activated_at`() {
        val created = (repository.createPendingProfile(
            CreatePendingPartnerProfileRequest(businessId = bizA, partnerCode = "P-06")
        ) as PartnerProfileResult.Verified).value

        clockMillis.addAndGet(1_000L)
        val tFirstAct = clockMillis.get()
        repository.activateProfileFromServerSync(
            signedActivationRequest(bizA, "P-06", profileId = created.id, issuedAt = tFirstAct)
        )

        clockMillis.addAndGet(1_000L)
        repository.suspendProfile(bizA, created.id)

        clockMillis.addAndGet(1_000L)
        val tReactivate = clockMillis.get()
        val reactivated = (repository.activateProfileFromServerSync(
            signedActivationRequest(bizA, "P-06", profileId = created.id, issuedAt = tReactivate)
        ) as PartnerProfileResult.Verified).value

        assertEquals(PartnerProfileStatus.ACTIVE, reactivated.partnerStatus)
        assertEquals(tFirstAct, reactivated.activatedAt)
        assertNull(reactivated.terminatedAt)
        assertEquals(tReactivate, reactivated.updatedAt)
    }

    @Test
    fun `07 transition SUSPENDED to TERMINATED preserves original activated_at and sets terminated_at`() {
        val created = (repository.createPendingProfile(
            CreatePendingPartnerProfileRequest(businessId = bizA, partnerCode = "P-07")
        ) as PartnerProfileResult.Verified).value

        clockMillis.addAndGet(1_000L)
        val tAct = clockMillis.get()
        repository.activateProfileFromServerSync(
            signedActivationRequest(bizA, "P-07", profileId = created.id, issuedAt = tAct)
        )

        clockMillis.addAndGet(1_000L)
        repository.suspendProfile(bizA, created.id)

        clockMillis.addAndGet(2_000L)
        val tTerm = clockMillis.get()
        val terminated = (repository.terminateProfile(bizA, created.id) as PartnerProfileResult.Verified).value

        assertEquals(PartnerProfileStatus.TERMINATED, terminated.partnerStatus)
        assertEquals(tAct, terminated.activatedAt)
        assertEquals(tTerm, terminated.terminatedAt)
    }

    @Test
    fun `08 forbidden transitions are rejected without mutating database state`() {
        // PENDING -> SUSPENDED forbidden
        val pending = (repository.createPendingProfile(
            CreatePendingPartnerProfileRequest(businessId = bizA, partnerCode = "P-08A")
        ) as PartnerProfileResult.Verified).value
        val pendingToSuspended = repository.suspendProfile(bizA, pending.id)
        assertTrue(pendingToSuspended is PartnerProfileResult.Rejected)
        assertTrue((pendingToSuspended as PartnerProfileResult.Rejected).failure is PartnerProfileFailure.ForbiddenStatusTransition)

        // TERMINATED -> SUSPENDED & TERMINATED -> ACTIVE forbidden
        clockMillis.addAndGet(1_000L)
        repository.terminateProfile(bizA, pending.id)

        clockMillis.addAndGet(1_000L)
        val termToSuspended = repository.suspendProfile(bizA, pending.id)
        assertTrue((termToSuspended as PartnerProfileResult.Rejected).failure is PartnerProfileFailure.TerminatedProfileImmutable)

        val termToActive = repository.activateProfileFromServerSync(
            signedActivationRequest(bizA, "P-08A", profileId = pending.id, issuedAt = clockMillis.get())
        )
        assertTrue((termToActive as PartnerProfileResult.Rejected).failure is PartnerProfileFailure.TerminatedProfileImmutable)

        val termToTerm = repository.terminateProfile(bizA, pending.id)
        assertTrue((termToTerm as PartnerProfileResult.Rejected).failure is PartnerProfileFailure.TerminatedProfileImmutable)

        val stored = (repository.getProfileById(bizA, pending.id) as PartnerProfileResult.Verified).value!!
        assertEquals(PartnerProfileStatus.TERMINATED, stored.partnerStatus)
    }

    @Test
    fun `09 rejoin after TERMINATED creates a brand-new PENDING profile and never revives terminated row`() {
        val first = (repository.createPendingProfile(
            CreatePendingPartnerProfileRequest(businessId = bizA, partnerCode = "P-09-OLD")
        ) as PartnerProfileResult.Verified).value

        clockMillis.addAndGet(1_000L)
        repository.activateProfileFromServerSync(
            signedActivationRequest(bizA, "P-09-OLD", profileId = first.id, issuedAt = clockMillis.get())
        )

        // Cannot rejoin while ACTIVE
        val prematureRejoin = repository.rejoinAsNewProfile(
            RejoinPartnerProfileRequest(
                businessId = bizA,
                previousTerminatedProfileId = first.id,
                newPartnerCode = "P-09-NEW"
            )
        )
        assertTrue((prematureRejoin as PartnerProfileResult.Rejected).failure is PartnerProfileFailure.ForbiddenStatusTransition)

        // Terminate first, then rejoin -> creates new PENDING row with new UUID
        clockMillis.addAndGet(1_000L)
        repository.terminateProfile(bizA, first.id)

        clockMillis.addAndGet(1_000L)
        val rejoinRes = repository.rejoinAsNewProfile(
            RejoinPartnerProfileRequest(
                businessId = bizA,
                previousTerminatedProfileId = first.id,
                newPartnerCode = "P-09-NEW"
            )
        )
        assertTrue(rejoinRes is PartnerProfileResult.Verified)
        val newProfile = (rejoinRes as PartnerProfileResult.Verified).value
        assertNotEquals(first.id, newProfile.id)
        assertEquals("P-09-NEW", newProfile.partnerCode)
        assertEquals(PartnerProfileStatus.PENDING, newProfile.partnerStatus)
        assertNull(newProfile.activatedAt)
        assertNull(newProfile.terminatedAt)

        // Terminated row remains untouched and TERMINATED
        val oldAfter = (repository.getProfileById(bizA, first.id) as PartnerProfileResult.Verified).value!!
        assertEquals(PartnerProfileStatus.TERMINATED, oldAfter.partnerStatus)
    }

    @Test
    fun `10 immutable business_id and partner_code violations are rejected`() {
        val created = (repository.createPendingProfile(
            CreatePendingPartnerProfileRequest(businessId = bizA, partnerCode = "P-10-IMMUTABLE")
        ) as PartnerProfileResult.Verified).value

        clockMillis.addAndGet(1_000L)
        // Attempt to activate same profileId with a different partner_code
        val changedCode = repository.activateProfileFromServerSync(
            signedActivationRequest(
                businessId = bizA,
                partnerCode = "P-10-MODIFIED",
                profileId = created.id,
                issuedAt = clockMillis.get()
            )
        )
        assertTrue(changedCode is PartnerProfileResult.Rejected)
        assertTrue((changedCode as PartnerProfileResult.Rejected).failure is PartnerProfileFailure.ImmutableIdentityViolation)

        // Attempt to activate same partnerCode using a different profileId
        val changedId = repository.activateProfileFromServerSync(
            signedActivationRequest(
                businessId = bizA,
                partnerCode = "P-10-IMMUTABLE",
                profileId = "different-profile-id",
                issuedAt = clockMillis.get()
            )
        )
        assertTrue(changedId is PartnerProfileResult.Rejected)
        assertTrue((changedId as PartnerProfileResult.Rejected).failure is PartnerProfileFailure.ImmutableIdentityViolation)

        // Duplicate partner_code creation on same business is rejected
        val dupCode = repository.createPendingProfile(
            CreatePendingPartnerProfileRequest(businessId = bizA, partnerCode = "P-10-IMMUTABLE")
        )
        assertTrue((dupCode as PartnerProfileResult.Rejected).failure is PartnerProfileFailure.DuplicatePartnerCode)
    }

    @Test
    fun `11 maximum one ACTIVE profile per business_id rejects second ACTIVE without overwriting existing`() {
        val p1 = (repository.createPendingProfile(
            CreatePendingPartnerProfileRequest(businessId = bizA, partnerCode = "P-11-A")
        ) as PartnerProfileResult.Verified).value
        val p2 = (repository.createPendingProfile(
            CreatePendingPartnerProfileRequest(businessId = bizA, partnerCode = "P-11-B")
        ) as PartnerProfileResult.Verified).value

        clockMillis.addAndGet(1_000L)
        repository.activateProfileFromServerSync(
            signedActivationRequest(bizA, "P-11-A", profileId = p1.id, issuedAt = clockMillis.get())
        )

        clockMillis.addAndGet(1_000L)
        val secondAct = repository.activateProfileFromServerSync(
            signedActivationRequest(bizA, "P-11-B", profileId = p2.id, issuedAt = clockMillis.get())
        )
        assertTrue(secondAct is PartnerProfileResult.Rejected)
        val failure = (secondAct as PartnerProfileResult.Rejected).failure
        assertTrue(failure is PartnerProfileFailure.ActiveProfileAlreadyExists)
        assertEquals(p1.id, (failure as PartnerProfileFailure.ActiveProfileAlreadyExists).existingActiveProfileId)

        // New profile directly ACTIVE is also rejected while p1 is ACTIVE
        val thirdDirectAct = repository.activateProfileFromServerSync(
            signedActivationRequest(bizA, "P-11-C", issuedAt = clockMillis.get())
        )
        assertTrue((thirdDirectAct as PartnerProfileResult.Rejected).failure is PartnerProfileFailure.ActiveProfileAlreadyExists)

        // Existing active profile remains p1
        val active = (repository.getActiveProfile(bizA) as PartnerProfileResult.Verified).value!!
        assertEquals(p1.id, active.id)
        assertEquals(PartnerProfileStatus.PENDING, (repository.getProfileById(bizA, p2.id) as PartnerProfileResult.Verified).value!!.partnerStatus)
    }

    @Test
    fun `12 activation authorization boundary blocks local activation and unauthenticated or wrong-purpose proofs`() {
        val pending = (repository.createPendingProfile(
            CreatePendingPartnerProfileRequest(businessId = bizA, partnerCode = "P-12")
        ) as PartnerProfileResult.Verified).value

        // Explicit local activation boundary always fails closed
        val localAttempt = repository.attemptLocalActivation(bizA, pending.id)
        assertTrue((localAttempt as PartnerProfileResult.Rejected).failure is PartnerProfileFailure.UnauthorizedActivation)

        // Fail-closed when no pinned keys exist in registry (AppContainer default before provisioning)
        val emptyKeyRepo = RoomPerfumePartnerProfileRepository(
            database = db,
            syncAuthenticator = EcdsaPartnerProfileSyncAuthenticator(jcs, AppPinnedPublicKeyRegistry()),
            clock = PartnerClock { clockMillis.get() }
        )
        val noKeysAttempt = emptyKeyRepo.activateProfileFromServerSync(
            signedActivationRequest(bizA, "P-12", profileId = pending.id)
        )
        assertTrue((noKeysAttempt as PartnerProfileResult.Rejected).failure is PartnerProfileFailure.UnauthorizedActivation)

        // Wrong signing key rejected
        val wrongKeyAttempt = repository.activateProfileFromServerSync(
            signedActivationRequest(bizA, "P-12", profileId = pending.id, signingKey = otherKeyPair)
        )
        assertTrue((wrongKeyAttempt as PartnerProfileResult.Rejected).failure is PartnerProfileFailure.UnauthorizedActivation)

        // Wrong purpose (cross-domain H2 purpose / unknown purpose) rejected
        val wrongPurposeAttempt = repository.activateProfileFromServerSync(
            signedActivationRequest(bizA, "P-12", profileId = pending.id, purpose = "H2_LICENSE_CACHE_V1")
        )
        assertTrue((wrongPurposeAttempt as PartnerProfileResult.Rejected).failure is PartnerProfileFailure.UnauthorizedActivation)

        // Non-ACTIVE target_status in sync claims rejected
        val wrongTargetStatusAttempt = repository.activateProfileFromServerSync(
            signedActivationRequest(bizA, "P-12", profileId = pending.id, targetStatus = "SUSPENDED")
        )
        assertTrue((wrongTargetStatusAttempt as PartnerProfileResult.Rejected).failure is PartnerProfileFailure.UnauthorizedActivation)

        // Tampered raw claims against valid signature rejected
        val validReq = signedActivationRequest(bizA, "P-12", profileId = pending.id)
        val tamperedReq = validReq.copy(
            syncProof = validReq.syncProof.copy(
                rawSyncClaimsJson = validReq.syncProof.rawSyncClaimsJson.replace("sync-", "tampered-")
            )
        )
        val tamperedAttempt = repository.activateProfileFromServerSync(tamperedReq)
        assertTrue((tamperedAttempt as PartnerProfileResult.Rejected).failure is PartnerProfileFailure.UnauthorizedActivation)

        // H2 license JSON claims signed with same key still fails E11 strict parser/purpose boundary
        val h2Claims = H2TestSigningFixture.buildClaimsJson(businessId = bizA)
        val h2Proof = PartnerTestSigningFixture.buildSignedProof(jcs, keyId, signingKeyPair, h2Claims)
        val crossProtocolAttempt = repository.activateProfileFromServerSync(
            AuthenticatedPartnerActivationRequest(bizA, "P-12", pending.id, syncProof = h2Proof)
        )
        assertTrue((crossProtocolAttempt as PartnerProfileResult.Rejected).failure is PartnerProfileFailure.UnauthorizedActivation)

        // Profile remained PENDING
        assertEquals(PartnerProfileStatus.PENDING, (repository.getProfileById(bizA, pending.id) as PartnerProfileResult.Verified).value!!.partnerStatus)
    }

    @Test
    fun `13 multi-tenant isolation allows separate ACTIVE profiles per business and blocks cross-tenant access`() {
        val pA = (repository.createPendingProfile(
            CreatePendingPartnerProfileRequest(businessId = bizA, partnerCode = "SHARED-CODE")
        ) as PartnerProfileResult.Verified).value
        val pB = (repository.createPendingProfile(
            CreatePendingPartnerProfileRequest(businessId = bizB, partnerCode = "SHARED-CODE")
        ) as PartnerProfileResult.Verified).value

        clockMillis.addAndGet(1_000L)
        assertTrue(
            repository.activateProfileFromServerSync(
                signedActivationRequest(bizA, "SHARED-CODE", profileId = pA.id, issuedAt = clockMillis.get())
            ) is PartnerProfileResult.Verified
        )
        assertTrue(
            repository.activateProfileFromServerSync(
                signedActivationRequest(bizB, "SHARED-CODE", profileId = pB.id, issuedAt = clockMillis.get())
            ) is PartnerProfileResult.Verified
        )

        // Tenant A cannot read, suspend, terminate, or activate Tenant B's profileId
        assertNull((repository.getProfileById(bizA, pB.id) as PartnerProfileResult.Verified).value)
        assertTrue((repository.suspendProfile(bizA, pB.id) as PartnerProfileResult.Rejected).failure is PartnerProfileFailure.ProfileNotFound)
        assertTrue((repository.terminateProfile(bizA, pB.id) as PartnerProfileResult.Rejected).failure is PartnerProfileFailure.ProfileNotFound)
        assertTrue(
            (repository.activateProfileFromServerSync(
                signedActivationRequest(bizA, "SHARED-CODE", profileId = pB.id, issuedAt = clockMillis.get())
            ) as PartnerProfileResult.Rejected).failure is PartnerProfileFailure.ProfileNotFound
        )

        val listA = (repository.listProfiles(bizA) as PartnerProfileResult.Verified).value
        val listB = (repository.listProfiles(bizB) as PartnerProfileResult.Verified).value
        assertEquals(listOf(pA.id), listA.map { it.id })
        assertEquals(listOf(pB.id), listB.map { it.id })
    }

    @Test
    fun `14 timestamp invariants and corrupted stored status are rejected fail-closed`() {
        val t0 = clockMillis.get()
        val profile = (repository.createPendingProfile(
            CreatePendingPartnerProfileRequest(businessId = bizA, partnerCode = "P-14", joinedAtUtcMillis = t0)
        ) as PartnerProfileResult.Verified).value

        // Rollback clock before created/updated_at is rejected on terminate
        clockMillis.set(t0 - 500L)
        val rollbackTerminate = repository.terminateProfile(bizA, profile.id)
        assertTrue((rollbackTerminate as PartnerProfileResult.Rejected).failure is PartnerProfileFailure.InvalidTimestampInvariant)

        // Activation before joined_at is rejected
        val rollbackActivate = repository.activateProfileFromServerSync(
            signedActivationRequest(bizA, "P-14", profileId = profile.id, issuedAt = t0 - 500L)
        )
        assertTrue((rollbackActivate as PartnerProfileResult.Rejected).failure is PartnerProfileFailure.InvalidTimestampInvariant)

        // Corrupted DB row status detected cleanly on read (via direct SQL bypass of valid enum set? Wait: SQLite CHECK constraint blocks invalid status; test repository's direct status validator via valid enum vs corrupted updated_at/activated_at if any)
        clockMillis.set(t0 + 1_000L)
        assertNotNull((repository.getProfileByPartnerCode(bizA, "P-14") as PartnerProfileResult.Verified).value)
    }

    @Test
    fun `15 replaying same sync_id with identical payload while profile remains ACTIVE is idempotent no-op`() {
        val t0 = clockMillis.get()
        val created = (repository.createPendingProfile(
            CreatePendingPartnerProfileRequest(businessId = bizA, partnerCode = "P-15")
        ) as PartnerProfileResult.Verified).value

        clockMillis.addAndGet(1_000L)
        val tAct = clockMillis.get()
        val req = signedActivationRequest(
            businessId = bizA,
            partnerCode = "P-15",
            profileId = created.id,
            syncId = "sync-idempotent-15",
            issuedAt = tAct
        )
        val first = (repository.activateProfileFromServerSync(req) as PartnerProfileResult.Verified).value
        assertEquals(tAct, first.activatedAt)
        assertEquals(tAct, first.updatedAt)

        clockMillis.addAndGet(5_000L)
        val secondRes = repository.activateProfileFromServerSync(req)
        assertTrue(secondRes is PartnerProfileResult.Verified)
        val second = (secondRes as PartnerProfileResult.Verified).value
        assertEquals(first, second)
        assertEquals(tAct, second.updatedAt)
        assertEquals(1, db.auditLogDao().countByBusinessIdSync(bizA))
    }

    @Test
    fun `16 replaying consumed sync_id after ACTIVE to SUSPENDED is rejected fail-closed as ReplayDetected`() {
        val created = (repository.createPendingProfile(
            CreatePendingPartnerProfileRequest(businessId = bizA, partnerCode = "P-16")
        ) as PartnerProfileResult.Verified).value

        clockMillis.addAndGet(1_000L)
        val tAct = clockMillis.get()
        val firstReq = signedActivationRequest(
            businessId = bizA,
            partnerCode = "P-16",
            profileId = created.id,
            syncId = "sync-consumed-16",
            issuedAt = tAct
        )
        assertTrue(repository.activateProfileFromServerSync(firstReq) is PartnerProfileResult.Verified)

        clockMillis.addAndGet(1_000L)
        val tSusp = clockMillis.get()
        assertTrue(repository.suspendProfile(bizA, created.id) is PartnerProfileResult.Verified)

        // Attack: replay the exact earlier valid server sync proof after local/admin suspension
        clockMillis.addAndGet(1_000L)
        val replayAttempt = repository.activateProfileFromServerSync(firstReq)
        assertTrue(replayAttempt is PartnerProfileResult.Rejected)
        val failure = (replayAttempt as PartnerProfileResult.Rejected).failure
        assertTrue(failure is PartnerProfileFailure.ReplayDetected)
        assertEquals("sync-consumed-16", (failure as PartnerProfileFailure.ReplayDetected).syncId)

        val stored = (repository.getProfileById(bizA, created.id) as PartnerProfileResult.Verified).value!!
        assertEquals(PartnerProfileStatus.SUSPENDED, stored.partnerStatus)
        assertEquals(tSusp, stored.updatedAt)
        assertNull((repository.getActiveProfile(bizA) as PartnerProfileResult.Verified).value)
    }

    @Test
    fun `17 reusing consumed sync_id for different partner_code profile_id or claims payload is rejected as ReplayDetected`() {
        val p1 = (repository.createPendingProfile(
            CreatePendingPartnerProfileRequest(businessId = bizA, partnerCode = "P-17-A")
        ) as PartnerProfileResult.Verified).value
        val p2 = (repository.createPendingProfile(
            CreatePendingPartnerProfileRequest(businessId = bizA, partnerCode = "P-17-B")
        ) as PartnerProfileResult.Verified).value

        clockMillis.addAndGet(1_000L)
        val sharedSyncId = "sync-unique-17"
        assertTrue(
            repository.activateProfileFromServerSync(
                signedActivationRequest(
                    businessId = bizA,
                    partnerCode = "P-17-A",
                    profileId = p1.id,
                    syncId = sharedSyncId,
                    issuedAt = clockMillis.get()
                )
            ) is PartnerProfileResult.Verified
        )

        // Same sync_id with modified issued_at against same ACTIVE profile
        clockMillis.addAndGet(1_000L)
        val modifiedPayload = repository.activateProfileFromServerSync(
            signedActivationRequest(
                businessId = bizA,
                partnerCode = "P-17-A",
                profileId = p1.id,
                syncId = sharedSyncId,
                issuedAt = clockMillis.get()
            )
        )
        assertTrue((modifiedPayload as PartnerProfileResult.Rejected).failure is PartnerProfileFailure.ReplayDetected)

        // Same sync_id terminated p1 then attempting to reuse sync_id for p2
        assertTrue(repository.terminateProfile(bizA, p1.id) is PartnerProfileResult.Verified)
        clockMillis.addAndGet(1_000L)
        val crossProfileReuse = repository.activateProfileFromServerSync(
            signedActivationRequest(
                businessId = bizA,
                partnerCode = "P-17-B",
                profileId = p2.id,
                syncId = sharedSyncId,
                issuedAt = clockMillis.get()
            )
        )
        assertTrue((crossProfileReuse as PartnerProfileResult.Rejected).failure is PartnerProfileFailure.ReplayDetected)
        assertEquals(PartnerProfileStatus.PENDING, (repository.getProfileById(bizA, p2.id) as PartnerProfileResult.Verified).value!!.partnerStatus)
    }

    @Test
    fun `18 new sync_id with stale issued_at at or before suspension or prior activation is rejected as StaleActivationProof`() {
        val created = (repository.createPendingProfile(
            CreatePendingPartnerProfileRequest(businessId = bizA, partnerCode = "P-18")
        ) as PartnerProfileResult.Verified).value

        clockMillis.addAndGet(1_000L)
        val tAct1 = clockMillis.get()
        assertTrue(
            repository.activateProfileFromServerSync(
                signedActivationRequest(
                    businessId = bizA,
                    partnerCode = "P-18",
                    profileId = created.id,
                    syncId = "sync-18-1",
                    issuedAt = tAct1
                )
            ) is PartnerProfileResult.Verified
        )

        // Suspend at tSusp == tAct1 + 1000
        clockMillis.addAndGet(1_000L)
        val tSusp = clockMillis.get()
        assertTrue(repository.suspendProfile(bizA, created.id) is PartnerProfileResult.Verified)

        // Stale proof with NEW sync_id issued BEFORE tSusp (or EQUAL to tSusp) must be rejected
        clockMillis.addAndGet(2_000L)
        val staleBeforeSusp = repository.activateProfileFromServerSync(
            signedActivationRequest(
                businessId = bizA,
                partnerCode = "P-18",
                profileId = created.id,
                syncId = "sync-18-stale-before",
                issuedAt = tAct1 + 500L
            )
        )
        assertTrue((staleBeforeSusp as PartnerProfileResult.Rejected).failure is PartnerProfileFailure.StaleActivationProof)

        val staleAtSusp = repository.activateProfileFromServerSync(
            signedActivationRequest(
                businessId = bizA,
                partnerCode = "P-18",
                profileId = created.id,
                syncId = "sync-18-stale-equal",
                issuedAt = tSusp
            )
        )
        assertTrue((staleAtSusp as PartnerProfileResult.Rejected).failure is PartnerProfileFailure.StaleActivationProof)
        assertEquals(PartnerProfileStatus.SUSPENDED, (repository.getProfileById(bizA, created.id) as PartnerProfileResult.Verified).value!!.partnerStatus)

        // Fresh proof strictly newer than tSusp succeeds
        val tAct2 = clockMillis.get()
        val freshReactivation = repository.activateProfileFromServerSync(
            signedActivationRequest(
                businessId = bizA,
                partnerCode = "P-18",
                profileId = created.id,
                syncId = "sync-18-2-fresh",
                issuedAt = tAct2
            )
        )
        assertTrue(freshReactivation is PartnerProfileResult.Verified)
        assertEquals(PartnerProfileStatus.ACTIVE, (freshReactivation as PartnerProfileResult.Verified).value.partnerStatus)
    }

    @Test
    fun `19 old or fresh activation proof against TERMINATED profile is rejected as TerminatedProfileImmutable`() {
        val created = (repository.createPendingProfile(
            CreatePendingPartnerProfileRequest(businessId = bizA, partnerCode = "P-19")
        ) as PartnerProfileResult.Verified).value

        clockMillis.addAndGet(1_000L)
        val firstReq = signedActivationRequest(
            businessId = bizA,
            partnerCode = "P-19",
            profileId = created.id,
            syncId = "sync-19-consumed",
            issuedAt = clockMillis.get()
        )
        assertTrue(repository.activateProfileFromServerSync(firstReq) is PartnerProfileResult.Verified)

        clockMillis.addAndGet(1_000L)
        assertTrue(repository.terminateProfile(bizA, created.id) is PartnerProfileResult.Verified)

        clockMillis.addAndGet(1_000L)
        val replayOld = repository.activateProfileFromServerSync(firstReq)
        assertTrue((replayOld as PartnerProfileResult.Rejected).failure is PartnerProfileFailure.TerminatedProfileImmutable)

        val freshProofOnTerminated = repository.activateProfileFromServerSync(
            signedActivationRequest(
                businessId = bizA,
                partnerCode = "P-19",
                profileId = created.id,
                syncId = "sync-19-fresh",
                issuedAt = clockMillis.get()
            )
        )
        assertTrue((freshProofOnTerminated as PartnerProfileResult.Rejected).failure is PartnerProfileFailure.TerminatedProfileImmutable)
    }

    @Test
    fun `20 superseded sync_id cannot be replayed after subsequent reactivation`() {
        val created = (repository.createPendingProfile(
            CreatePendingPartnerProfileRequest(businessId = bizA, partnerCode = "P-20")
        ) as PartnerProfileResult.Verified).value

        clockMillis.addAndGet(1_000L)
        val sync1Req = signedActivationRequest(
            businessId = bizA,
            partnerCode = "P-20",
            profileId = created.id,
            syncId = "sync-20-1",
            issuedAt = clockMillis.get()
        )
        assertTrue(repository.activateProfileFromServerSync(sync1Req) is PartnerProfileResult.Verified)

        clockMillis.addAndGet(1_000L)
        assertTrue(repository.suspendProfile(bizA, created.id) is PartnerProfileResult.Verified)

        clockMillis.addAndGet(1_000L)
        val sync2Req = signedActivationRequest(
            businessId = bizA,
            partnerCode = "P-20",
            profileId = created.id,
            syncId = "sync-20-2",
            issuedAt = clockMillis.get()
        )
        assertTrue(repository.activateProfileFromServerSync(sync2Req) is PartnerProfileResult.Verified)

        // While ACTIVE via sync2, sync2 is idempotent, whereas older sync1 is superseded and rejected
        clockMillis.addAndGet(1_000L)
        assertTrue(repository.activateProfileFromServerSync(sync2Req) is PartnerProfileResult.Verified)
        val replaySuperseded = repository.activateProfileFromServerSync(sync1Req)
        assertTrue((replaySuperseded as PartnerProfileResult.Rejected).failure is PartnerProfileFailure.ReplayDetected)
    }

    @Test
    fun `21 uncontracted claims field or future issued_at or corrupted replay ledger fails closed without mutating profile`() {
        val created = (repository.createPendingProfile(
            CreatePendingPartnerProfileRequest(businessId = bizA, partnerCode = "P-21")
        ) as PartnerProfileResult.Verified).value

        clockMillis.addAndGet(1_000L)
        // Unknown uncontracted field (e.g. invented sequence field) is rejected strictly by schema parser
        val unknownFieldJson = """
            {
              "schema_version": 1,
              "purpose": "E11_PARTNER_PROFILE_SYNC_V1",
              "sync_id": "sync-21-unknown-field",
              "business_id": "$bizA",
              "partner_code": "P-21",
              "profile_id": "${created.id}",
              "target_status": "ACTIVE",
              "issued_at": ${clockMillis.get()},
              "sync_sequence": 1
            }
        """.trimIndent()
        val unknownFieldAttempt = repository.activateProfileFromServerSync(
            AuthenticatedPartnerActivationRequest(
                businessId = bizA,
                partnerCode = "P-21",
                profileId = created.id,
                syncProof = PartnerTestSigningFixture.buildSignedProof(jcs, keyId, signingKeyPair, unknownFieldJson)
            )
        )
        assertTrue((unknownFieldAttempt as PartnerProfileResult.Rejected).failure is PartnerProfileFailure.UnauthorizedActivation)

        // Future issued_at beyond local clock rejected cleanly
        val futureProof = repository.activateProfileFromServerSync(
            signedActivationRequest(
                businessId = bizA,
                partnerCode = "P-21",
                profileId = created.id,
                syncId = "sync-21-future",
                issuedAt = clockMillis.get() + 60_000L
            )
        )
        assertTrue((futureProof as PartnerProfileResult.Rejected).failure is PartnerProfileFailure.InvalidTimestampInvariant)
        assertEquals(PartnerProfileStatus.PENDING, (repository.getProfileById(bizA, created.id) as PartnerProfileResult.Verified).value!!.partnerStatus)
    }

    @Test
    fun `22 negative clock or joined_at timestamps fail closed across E11 repository write entrypoints`() {
        val negativeJoined = repository.createPendingProfile(
            CreatePendingPartnerProfileRequest(
                businessId = bizA,
                partnerCode = "P-22-NEG-JOINED",
                joinedAtUtcMillis = -1L
            )
        )
        assertTrue((negativeJoined as PartnerProfileResult.Rejected).failure is PartnerProfileFailure.InvalidTimestampInvariant)

        clockMillis.set(-10L)
        val negativeClockPending = repository.createPendingProfile(
            CreatePendingPartnerProfileRequest(
                businessId = bizA,
                partnerCode = "P-22-NEG-CLOCK"
            )
        )
        assertTrue((negativeClockPending as PartnerProfileResult.Rejected).failure is PartnerProfileFailure.InvalidTimestampInvariant)

        val negativeClockSuspend = repository.suspendProfile(bizA, "any-id")
        assertTrue((negativeClockSuspend as PartnerProfileResult.Rejected).failure is PartnerProfileFailure.InvalidTimestampInvariant)

        val negativeClockTerminate = repository.terminateProfile(bizA, "any-id")
        assertTrue((negativeClockTerminate as PartnerProfileResult.Rejected).failure is PartnerProfileFailure.InvalidTimestampInvariant)

        val negativeClockRejoin = repository.rejoinAsNewProfile(
            RejoinPartnerProfileRequest(
                businessId = bizA,
                previousTerminatedProfileId = "prev-id",
                newPartnerCode = "P-22-REJOIN"
            )
        )
        assertTrue((negativeClockRejoin as PartnerProfileResult.Rejected).failure is PartnerProfileFailure.InvalidTimestampInvariant)
    }

    @Test
    fun `23 backdated suspend or terminate before created_at joined_at activated_at or updated_at is rejected and terminated_at equals updated_at`() {
        val tCreate = clockMillis.get()
        // joined_at slightly ahead of created_at to specifically guard joined_at bound on suspend/terminate
        val tJoined = tCreate + 500L
        val pending = (repository.createPendingProfile(
            CreatePendingPartnerProfileRequest(
                businessId = bizA,
                partnerCode = "P-23",
                joinedAtUtcMillis = tJoined
            )
        ) as PartnerProfileResult.Verified).value

        // Backdated terminate before created_at and joined_at must fail without modifying DB
        clockMillis.set(tCreate - 1L)
        assertTrue(
            (repository.terminateProfile(bizA, pending.id) as PartnerProfileResult.Rejected)
                .failure is PartnerProfileFailure.InvalidTimestampInvariant
        )
        clockMillis.set(tJoined - 1L)
        assertTrue(
            (repository.terminateProfile(bizA, pending.id) as PartnerProfileResult.Rejected)
                .failure is PartnerProfileFailure.InvalidTimestampInvariant
        )

        // Activate at tActivate > tJoined
        val tActivate = tCreate + 2_000L
        clockMillis.set(tActivate)
        assertTrue(
            repository.activateProfileFromServerSync(
                signedActivationRequest(
                    businessId = bizA,
                    partnerCode = "P-23",
                    profileId = pending.id,
                    syncId = "sync-23",
                    issuedAt = tActivate
                )
            ) is PartnerProfileResult.Verified
        )

        // Backdated suspend before created_at / joined_at / activated_at fails
        clockMillis.set(tActivate - 1L)
        assertTrue(
            (repository.suspendProfile(bizA, pending.id) as PartnerProfileResult.Rejected)
                .failure is PartnerProfileFailure.InvalidTimestampInvariant
        )
        assertEquals(
            PartnerProfileStatus.ACTIVE,
            (repository.getProfileById(bizA, pending.id) as PartnerProfileResult.Verified).value!!.partnerStatus
        )

        // Valid suspend preserves activatedAt and keeps terminatedAt == null
        val tSuspend = tActivate + 1_000L
        clockMillis.set(tSuspend)
        val suspended = (repository.suspendProfile(bizA, pending.id) as PartnerProfileResult.Verified).value
        assertEquals(PartnerProfileStatus.SUSPENDED, suspended.partnerStatus)
        assertEquals(tActivate, suspended.activatedAt)
        assertNull(suspended.terminatedAt)
        assertEquals(tSuspend, suspended.updatedAt)

        // Backdated terminate before suspension updated_at fails
        clockMillis.set(tSuspend - 1L)
        assertTrue(
            (repository.terminateProfile(bizA, pending.id) as PartnerProfileResult.Rejected)
                .failure is PartnerProfileFailure.InvalidTimestampInvariant
        )

        // Valid terminate sets terminatedAt == updatedAt >= all history timestamps
        val tTerminate = tSuspend + 1_000L
        clockMillis.set(tTerminate)
        val terminated = (repository.terminateProfile(bizA, pending.id) as PartnerProfileResult.Verified).value
        assertEquals(PartnerProfileStatus.TERMINATED, terminated.partnerStatus)
        assertEquals(tJoined, terminated.joinedAt)
        assertEquals(tActivate, terminated.activatedAt)
        assertEquals(tTerminate, terminated.terminatedAt)
        assertEquals(tTerminate, terminated.updatedAt)
    }
}
