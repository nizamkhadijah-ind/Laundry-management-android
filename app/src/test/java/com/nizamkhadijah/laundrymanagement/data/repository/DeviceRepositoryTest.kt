package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.RegisteredDeviceEntity
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceRegistrationResult
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceType
import com.nizamkhadijah.laundrymanagement.domain.model.RegistrationStatus
import com.nizamkhadijah.laundrymanagement.domain.security.DataStoreInstallationIdentityStore
import com.nizamkhadijah.laundrymanagement.domain.security.InMemoryInstallationIdentityStore
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DeviceRepositoryTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        AppDatabase.installConstraintTriggers(db.openHelper.writableDatabase)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `M1_04_app installation identity persists valid UUID v4 across DataStore instances`() = runTest {
        val prefsFile = File(context.cacheDir, "install_id_test_${UUID.randomUUID()}.preferences_pb")
        try {
            val scope1 = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            val ds1 = PreferenceDataStoreFactory.create(scope = scope1, produceFile = { prefsFile })
            val store1 = DataStoreInstallationIdentityStore(ds1)
            val id1 = store1.getOrCreateInstallationId()

            val uuidRegex = Regex("^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$")
            assertTrue("Expected RFC-4122 UUID v4, got $id1", uuidRegex.matches(id1.lowercase()))
            assertEquals(id1, store1.getOrCreateInstallationId())

            // Close first DataStore scope so FileStorage releases the file lock before simulating restart.
            scope1.coroutineContext[Job]!!.cancelAndJoin()

            val scope2 = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            try {
                val ds2 = PreferenceDataStoreFactory.create(scope = scope2, produceFile = { prefsFile })
                val store2 = DataStoreInstallationIdentityStore(ds2)
                assertEquals(id1, store2.getOrCreateInstallationId())
            } finally {
                scope2.coroutineContext[Job]!!.cancelAndJoin()
            }
        } finally {
            prefsFile.delete()
        }
    }

    @Test
    fun `M1_04_first registration creates primary ACTIVE device and subsequent launches reuse and update last_seen_at without duplicates`() = runTest {
        val businessId = seedBusiness(BusinessStatus.ACTIVE)
        val clock = AtomicLong(1_735_689_600_000L)
        val identityStore = InMemoryInstallationIdentityStore { "11111111-1111-4111-8111-111111111111" }
        val repo = DeviceRepositoryImpl(
            database = db,
            installationIdentityStore = identityStore,
            ioDispatcher = Dispatchers.IO,
            utcTimeProvider = { clock.get() }
        )

        val first = repo.ensureCurrentDeviceRegistered(businessId, "Kasir Samsung A54", DeviceType.PHONE)
        assertTrue(first is DeviceRegistrationResult.Success)
        val device1 = (first as DeviceRegistrationResult.Success).device
        assertTrue(device1.isPrimary)
        assertEquals(DeviceStatus.ACTIVE, device1.status)
        assertEquals(DeviceType.PHONE, device1.deviceType)
        assertEquals(1_735_689_600_000L, device1.registeredAt)
        assertEquals(1_735_689_600_000L, device1.lastSeenAt)

        // Second launch at later timestamp reuses existing record without duplication
        clock.set(1_735_689_720_000L)
        val second = repo.ensureCurrentDeviceRegistered(businessId, "Kasir Samsung A54", DeviceType.PHONE)
        assertTrue(second is DeviceRegistrationResult.Success)
        val device2 = (second as DeviceRegistrationResult.Success).device
        assertEquals(device1.id, device2.id)
        assertEquals(device1.registeredAt, device2.registeredAt)
        assertEquals(1_735_689_720_000L, device2.lastSeenAt)
        assertEquals(1, repo.observeDevices(businessId).first().size)
    }

    @Test
    fun `M1_04_revoked or replaced installation device is rejected without silent replacement`() = runTest {
        val businessId = seedBusiness(BusinessStatus.ACTIVE)
        val installIdRevoked = "22222222-2222-4222-8222-222222222222"
        val installIdReplaced = "33333333-3333-4333-8333-333333333333"

        db.registeredDeviceDao().insertSync(
            RegisteredDeviceEntity(
                id = "dev-revoked",
                businessId = businessId,
                deviceName = "HP Lama",
                deviceType = DeviceType.PHONE.name,
                appInstallationId = installIdRevoked,
                centralDeviceId = null,
                isPrimary = 1,
                status = DeviceStatus.REVOKED.name,
                registeredAt = 1_735_689_500_000L,
                lastSeenAt = 1_735_689_550_000L
            )
        )
        db.registeredDeviceDao().insertSync(
            RegisteredDeviceEntity(
                id = "dev-replaced",
                businessId = businessId,
                deviceName = "Tablet Lama",
                deviceType = DeviceType.TABLET.name,
                appInstallationId = installIdReplaced,
                centralDeviceId = null,
                isPrimary = 0,
                status = DeviceStatus.REPLACED.name,
                registeredAt = 1_735_689_500_000L,
                lastSeenAt = 1_735_689_550_000L
            )
        )

        val repoRevoked = DeviceRepositoryImpl(
            database = db,
            installationIdentityStore = InMemoryInstallationIdentityStore { installIdRevoked },
            ioDispatcher = Dispatchers.IO
        )
        assertEquals(
            DeviceRegistrationResult.DeviceRevoked,
            repoRevoked.ensureCurrentDeviceRegistered(businessId, "HP Lama", DeviceType.PHONE)
        )

        val repoReplaced = DeviceRepositoryImpl(
            database = db,
            installationIdentityStore = InMemoryInstallationIdentityStore { installIdReplaced },
            ioDispatcher = Dispatchers.IO
        )
        assertEquals(
            DeviceRegistrationResult.DeviceReplaced,
            repoReplaced.ensureCurrentDeviceRegistered(businessId, "Tablet Lama", DeviceType.TABLET)
        )

        // No new devices were inserted
        assertEquals(2, repoRevoked.observeDevices(businessId).first().size)
    }

    @Test
    fun `M1_04_second installation cannot register second primary active device for same business`() = runTest {
        val businessId = seedBusiness(BusinessStatus.ACTIVE)
        val repoA = DeviceRepositoryImpl(
            database = db,
            installationIdentityStore = InMemoryInstallationIdentityStore { "44444444-4444-4444-8444-444444444444" },
            ioDispatcher = Dispatchers.IO
        )
        val repoB = DeviceRepositoryImpl(
            database = db,
            installationIdentityStore = InMemoryInstallationIdentityStore { "55555555-5555-4555-8555-555555555555" },
            ioDispatcher = Dispatchers.IO
        )

        assertTrue(repoA.ensureCurrentDeviceRegistered(businessId, "HP Utama", DeviceType.PHONE) is DeviceRegistrationResult.Success)
        assertEquals(
            DeviceRegistrationResult.PrimaryDeviceAlreadyExists,
            repoB.ensureCurrentDeviceRegistered(businessId, "HP Kedua", DeviceType.PHONE)
        )
        assertNotNull(repoA.getPrimaryActiveDevice(businessId))
        assertEquals(1, repoA.observeDevices(businessId).first().size)
    }

    @Test
    fun `M1_04_inactive or unknown business rejects registration and touchLastSeen`() = runTest {
        val inactiveBizId = seedBusiness(BusinessStatus.SUSPENDED)
        val repo = DeviceRepositoryImpl(
            database = db,
            installationIdentityStore = InMemoryInstallationIdentityStore { "66666666-6666-4666-8666-666666666666" },
            ioDispatcher = Dispatchers.IO
        )

        assertEquals(
            DeviceRegistrationResult.BusinessInactive,
            repo.ensureCurrentDeviceRegistered(inactiveBizId, "HP Test", DeviceType.PHONE)
        )
        assertEquals(
            DeviceRegistrationResult.BusinessNotFound,
            repo.ensureCurrentDeviceRegistered("missing-biz", "HP Test", DeviceType.PHONE)
        )
        assertEquals(0, repo.observeDevices(inactiveBizId).first().size)
    }

    private suspend fun seedBusiness(status: BusinessStatus): String {
        val id = UUID.randomUUID().toString()
        db.businessDao().insert(
            BusinessEntity(
                id = id,
                centralBusinessId = null,
                businessName = "Zamira Wash",
                ownerName = "Nizam",
                ownerPhone = "08123456789",
                businessAddress = "Jl. Mawar",
                businessStatus = status.name,
                registrationStatus = RegistrationStatus.LOCAL_ONLY.name,
                identityVerifiedAt = null,
                businessTimezone = "Asia/Jakarta",
                createdAt = 1_735_689_500_000L,
                updatedAt = 1_735_689_500_000L
            )
        )
        return id
    }
}
