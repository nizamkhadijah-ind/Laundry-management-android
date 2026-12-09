package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.ZamiraWashApplication
import com.nizamkhadijah.laundrymanagement.data.local.dao.BusinessDao
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessResult
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CreateBusinessInput
import com.nizamkhadijah.laundrymanagement.domain.model.DEFAULT_BUSINESS_TIMEZONE
import com.nizamkhadijah.laundrymanagement.domain.model.RegistrationStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UpdateBusinessProfileInput
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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
class BusinessRepositoryPersistenceTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var businessDao: BusinessDao
    private lateinit var clockMillis: AtomicLong
    private lateinit var repository: BusinessRepositoryImpl

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(
            context,
            AppDatabase::class.java
        ).build()
        businessDao = database.businessDao()
        clockMillis = AtomicLong(1_735_689_600_000L) // 2025-01-01T00:00:00Z
        repository = BusinessRepositoryImpl(
            businessDao = businessDao,
            ioDispatcher = Dispatchers.IO,
            utcTimeProvider = { clockMillis.get() }
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `1_createPrimaryBusiness succeeds and updates hasPrimaryBusiness`() = runBlocking {
        assertFalse(repository.hasPrimaryBusiness())

        val result = repository.createPrimaryBusiness(
            CreateBusinessInput(
                businessName = "Zamira Wash",
                ownerName = "Nizam",
                ownerPhone = "08123456789",
                businessAddress = "Jl. Melati No. 10"
            )
        )

        assertTrue(result is BusinessResult.Success)
        val created = (result as BusinessResult.Success).data
        assertEquals("Zamira Wash", created.businessName)
        assertEquals("Nizam", created.ownerName)
        assertEquals("08123456789", created.ownerPhone)
        assertEquals("Jl. Melati No. 10", created.businessAddress)
        assertNull(created.centralBusinessId)
        assertNull(created.identityVerifiedAt)
        assertTrue(repository.hasPrimaryBusiness())
    }

    @Test
    fun `2_primaryBusiness can be read back via getPrimaryBusiness and observePrimaryBusiness`() = runBlocking {
        assertNull(repository.observePrimaryBusiness().first())

        val created = (repository.createPrimaryBusiness(
            CreateBusinessInput(
                businessName = "Zamira Wash Cabang Utama",
                ownerName = "Khadijah",
                ownerPhone = "08199887766",
                businessAddress = "Jl. Kenanga No. 5",
                businessTimezone = "Asia/Makassar"
            )
        ) as BusinessResult.Success).data

        val fetchedResult = repository.getPrimaryBusiness()
        assertTrue(fetchedResult is BusinessResult.Success)
        val fetched = (fetchedResult as BusinessResult.Success).data
        assertEquals(created, fetched)

        val observed = repository.observePrimaryBusiness().first()
        assertEquals(created, observed)
    }

    @Test
    fun `3_updatePrimaryBusinessProfile preserves id createdAt statuses and centralBusinessId`() = runBlocking {
        val created = (repository.createPrimaryBusiness(
            CreateBusinessInput(
                businessName = "Zamira Wash",
                ownerName = "Nizam",
                ownerPhone = "08111111111",
                businessAddress = "Alamat Lama"
            )
        ) as BusinessResult.Success).data

        clockMillis.addAndGet(60_000L)

        val updateResult = repository.updatePrimaryBusinessProfile(
            UpdateBusinessProfileInput(
                businessName = "Zamira Wash Express",
                ownerName = "Nizam Khadijah",
                ownerPhone = "08222222222",
                businessAddress = "Alamat Baru No. 88",
                businessTimezone = "Asia/Jayapura"
            )
        )

        assertTrue(updateResult is BusinessResult.Success)
        val updated = (updateResult as BusinessResult.Success).data
        assertEquals(created.id, updated.id)
        assertEquals(created.createdAt, updated.createdAt)
        assertEquals(created.businessStatus, updated.businessStatus)
        assertEquals(created.registrationStatus, updated.registrationStatus)
        assertEquals(created.centralBusinessId, updated.centralBusinessId)
        assertEquals(created.identityVerifiedAt, updated.identityVerifiedAt)
        assertEquals("Zamira Wash Express", updated.businessName)
        assertEquals("Nizam Khadijah", updated.ownerName)
        assertEquals("08222222222", updated.ownerPhone)
        assertEquals("Alamat Baru No. 88", updated.businessAddress)
        assertEquals("Asia/Jayapura", updated.businessTimezone)
    }

    @Test
    fun `4_updatePrimaryBusinessProfile advances updatedAt timestamp`() = runBlocking {
        val created = (repository.createPrimaryBusiness(
            CreateBusinessInput(
                businessName = "Zamira Wash",
                ownerName = "Nizam"
            )
        ) as BusinessResult.Success).data

        assertEquals(created.createdAt, created.updatedAt)

        val updatedTimestamp = created.createdAt + 125_000L
        clockMillis.set(updatedTimestamp)

        val updated = (repository.updatePrimaryBusinessProfile(
            UpdateBusinessProfileInput(
                businessName = "Zamira Wash Plus",
                ownerName = "Nizam"
            )
        ) as BusinessResult.Success).data

        assertTrue(updated.updatedAt > created.updatedAt)
        assertEquals(updatedTimestamp, updated.updatedAt)
        assertEquals(created.createdAt, updated.createdAt)
    }

    @Test
    fun `5_generated business id is a valid UUID v4`() = runBlocking {
        val created = (repository.createPrimaryBusiness(
            CreateBusinessInput(
                businessName = "Zamira Wash",
                ownerName = "Nizam"
            )
        ) as BusinessResult.Success).data

        val parsedUuid = UUID.fromString(created.id)
        assertEquals(4, parsedUuid.version())
        assertEquals(2, parsedUuid.variant())
    }

    @Test
    fun `6_default businessTimezone is Asia Jakarta`() = runBlocking {
        val created = (repository.createPrimaryBusiness(
            CreateBusinessInput(
                businessName = "Zamira Wash",
                ownerName = "Nizam"
            )
        ) as BusinessResult.Success).data

        assertEquals(DEFAULT_BUSINESS_TIMEZONE, created.businessTimezone)
        assertEquals("Asia/Jakarta", created.businessTimezone)

        // Blank timezone input also falls back cleanly to default Asia/Jakarta
        val updated = (repository.updatePrimaryBusinessProfile(
            UpdateBusinessProfileInput(
                businessName = "Zamira Wash",
                ownerName = "Nizam",
                businessTimezone = "   "
            )
        ) as BusinessResult.Success).data

        assertEquals("Asia/Jakarta", updated.businessTimezone)
    }

    @Test
    fun `7_nullable fields can be stored and read back as SQL NULL`() = runBlocking {
        val created = (repository.createPrimaryBusiness(
            CreateBusinessInput(
                businessName = "Zamira Wash",
                ownerName = "Nizam",
                ownerPhone = null,
                businessAddress = "   "
            )
        ) as BusinessResult.Success).data

        assertNull(created.centralBusinessId)
        assertNull(created.ownerPhone)
        assertNull(created.businessAddress)
        assertNull(created.identityVerifiedAt)

        // Verify actual SQLite column nullability directly
        val cursor = database.openHelper.writableDatabase.query(
            """
            SELECT central_business_id, owner_phone, business_address, identity_verified_at
            FROM businesses
            WHERE id = ?
            """.trimIndent(),
            arrayOf(created.id)
        )
        cursor.use {
            assertTrue(it.moveToFirst())
            assertTrue(it.isNull(0))
            assertTrue(it.isNull(1))
            assertTrue(it.isNull(2))
            assertTrue(it.isNull(3))
        }
    }

    @Test
    fun `8_second business creation is rejected sequentially and concurrently`() = runBlocking {
        val first = repository.createPrimaryBusiness(
            CreateBusinessInput(
                businessName = "Zamira Wash Pertama",
                ownerName = "Nizam"
            )
        )
        assertTrue(first is BusinessResult.Success)

        val second = repository.createPrimaryBusiness(
            CreateBusinessInput(
                businessName = "Zamira Wash Kedua",
                ownerName = "Orang Lain"
            )
        )
        assertEquals(BusinessResult.BusinessAlreadyExists, second)
        assertEquals(1, businessDao.count())
        assertEquals(
            "Zamira Wash Pertama",
            (repository.getPrimaryBusiness() as BusinessResult.Success).data?.businessName
        )
    }

    @Test
    fun `8b_concurrent creation calls insert at most one primary business`() = runBlocking {
        val results = (1..8).map { index ->
            async(Dispatchers.IO) {
                repository.createPrimaryBusiness(
                    CreateBusinessInput(
                        businessName = "Usaha Paralel $index",
                        ownerName = "Pemilik $index"
                    )
                )
            }
        }.awaitAll()

        val successCount = results.count { it is BusinessResult.Success }
        val rejectedCount = results.count { it === BusinessResult.BusinessAlreadyExists }

        assertEquals(1, successCount)
        assertEquals(7, rejectedCount)
        assertEquals(1, businessDao.count())
    }

    @Test
    fun `9_businessStatus and registrationStatus remain strictly separate`() = runBlocking {
        val created = (repository.createPrimaryBusiness(
            CreateBusinessInput(
                businessName = "Zamira Wash",
                ownerName = "Nizam"
            )
        ) as BusinessResult.Success).data

        assertEquals(BusinessStatus.ACTIVE, created.businessStatus)
        assertEquals(RegistrationStatus.LOCAL_ONLY, created.registrationStatus)
        assertNotEquals(created.businessStatus.name, created.registrationStatus.name)

        // Verify distinct businessStatus and registrationStatus columns round-trip independently
        val entity = businessDao.getPrimaryBusiness()!!
        val mutatedEntity: BusinessEntity = entity.copy(
            businessStatus = BusinessStatus.SUSPENDED.name,
            registrationStatus = RegistrationStatus.VERIFIED.name,
            centralBusinessId = "central-001",
            identityVerifiedAt = 1_735_690_000_000L
        )
        businessDao.update(mutatedEntity)

        val reloaded = (repository.getPrimaryBusiness() as BusinessResult.Success).data!!
        assertEquals(BusinessStatus.SUSPENDED, reloaded.businessStatus)
        assertEquals(RegistrationStatus.VERIFIED, reloaded.registrationStatus)
        assertEquals("central-001", reloaded.centralBusinessId)
        assertEquals(1_735_690_000_000L, reloaded.identityVerifiedAt)
    }

    @Test
    fun `10_data persists across database close and reopen`() = runBlocking {
        val tempDbFile = File(context.cacheDir, "test_zamira_${UUID.randomUUID()}.db")
        val dbWalFile = File("${tempDbFile.absolutePath}-wal")
        val dbShmFile = File("${tempDbFile.absolutePath}-shm")

        try {
            val dbFirstSession = Room.databaseBuilder(
                context,
                AppDatabase::class.java,
                tempDbFile.absolutePath
            ).build()

            val repoFirstSession = BusinessRepositoryImpl(
                businessDao = dbFirstSession.businessDao(),
                ioDispatcher = Dispatchers.IO,
                utcTimeProvider = { 1_735_700_000_000L }
            )

            val created = (repoFirstSession.createPrimaryBusiness(
                CreateBusinessInput(
                    businessName = "Zamira Wash Persisted",
                    ownerName = "Nizam Khadijah",
                    ownerPhone = "08123450000",
                    businessAddress = "Jl. Merdeka No. 1",
                    businessTimezone = "Asia/Jakarta"
                )
            ) as BusinessResult.Success).data

            dbFirstSession.close()

            val dbSecondSession = Room.databaseBuilder(
                context,
                AppDatabase::class.java,
                tempDbFile.absolutePath
            ).build()

            try {
                val repoSecondSession = BusinessRepositoryImpl(
                    businessDao = dbSecondSession.businessDao(),
                    ioDispatcher = Dispatchers.IO
                )

                assertTrue(repoSecondSession.hasPrimaryBusiness())
                val restored = (repoSecondSession.getPrimaryBusiness() as BusinessResult.Success).data
                assertNotNull(restored)
                assertEquals(created, restored)
            } finally {
                dbSecondSession.close()
            }
        } finally {
            tempDbFile.delete()
            dbWalFile.delete()
            dbShmFile.delete()
        }
    }

    @Test
    fun `validation errors and missing business updates are handled cleanly`() = runBlocking {
        val blankName = repository.createPrimaryBusiness(
            CreateBusinessInput(businessName = "   ", ownerName = "Nizam")
        )
        assertTrue(blankName is BusinessResult.ValidationError)
        assertEquals("business_name", (blankName as BusinessResult.ValidationError).field)

        val blankOwner = repository.createPrimaryBusiness(
            CreateBusinessInput(businessName = "Zamira Wash", ownerName = "")
        )
        assertTrue(blankOwner is BusinessResult.ValidationError)
        assertEquals("owner_name", (blankOwner as BusinessResult.ValidationError).field)

        val badTimezone = repository.createPrimaryBusiness(
            CreateBusinessInput(
                businessName = "Zamira Wash",
                ownerName = "Nizam",
                businessTimezone = "Mars/Olympus"
            )
        )
        assertTrue(badTimezone is BusinessResult.ValidationError)
        assertEquals("business_timezone", (badTimezone as BusinessResult.ValidationError).field)

        val updateMissing = repository.updatePrimaryBusinessProfile(
            UpdateBusinessProfileInput(businessName = "Zamira Wash", ownerName = "Nizam")
        )
        assertEquals(BusinessResult.BusinessNotFound, updateMissing)
    }

    @Test
    fun `application exposes AppContainer with BusinessRepository`() {
        val app = context as ZamiraWashApplication
        assertNotNull(app.appContainer)
        assertNotNull(app.appContainer.businessRepository)
    }
}
