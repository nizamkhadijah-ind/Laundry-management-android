package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.ZamiraWashApplication
import com.nizamkhadijah.laundrymanagement.data.local.dao.BusinessDao
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMaintenanceInProgressException
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMaintenancePhase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessResult
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CreateBusinessInput
import com.nizamkhadijah.laundrymanagement.domain.model.DEFAULT_BUSINESS_TIMEZONE
import com.nizamkhadijah.laundrymanagement.domain.model.PrimaryBusinessCheckResult
import com.nizamkhadijah.laundrymanagement.domain.model.RegistrationStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UpdateBusinessProfileInput
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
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
    private lateinit var coordinator: DatabaseOperationCoordinator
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
        coordinator = DatabaseOperationCoordinator(isMainThread = { false })
        repository = BusinessRepositoryImpl(
            businessDao = businessDao,
            ioDispatcher = Dispatchers.IO,
            utcTimeProvider = { clockMillis.get() },
            databaseOperationCoordinator = coordinator
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `1_createPrimaryBusiness succeeds and updates hasPrimaryBusiness`() = runBlocking {
        assertEquals(PrimaryBusinessCheckResult.NotFound, repository.hasPrimaryBusiness())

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
        assertEquals(PrimaryBusinessCheckResult.Found, repository.hasPrimaryBusiness())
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
                utcTimeProvider = { 1_735_700_000_000L },
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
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
                    ioDispatcher = Dispatchers.IO,
                    databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
                )

                assertEquals(PrimaryBusinessCheckResult.Found, repoSecondSession.hasPrimaryBusiness())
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

    @Test
    fun `A_hasPrimaryBusiness distinguishes empty database, found business, database error, and caller guard`() = runBlocking {
        assertEquals(PrimaryBusinessCheckResult.NotFound, repository.hasPrimaryBusiness())

        repository.createPrimaryBusiness(
            CreateBusinessInput(businessName = "Zamira Wash", ownerName = "Nizam")
        )
        assertEquals(PrimaryBusinessCheckResult.Found, repository.hasPrimaryBusiness())

        val failingDao = object : BusinessDao {
            override suspend fun getPrimaryBusiness(): BusinessEntity? = error("unused")
            override fun getPrimaryBusinessSync(): BusinessEntity? = error("unused")
            override fun getBusinessByIdSync(id: String): BusinessEntity? = error("unused")
            override fun observePrimaryBusiness(): Flow<BusinessEntity?> = error("unused")
            override suspend fun count(): Int = throw IllegalStateException("Simulasi gagal baca database")
            override suspend fun insert(business: BusinessEntity) = error("unused")
            override suspend fun update(business: BusinessEntity): Int = error("unused")
            override fun updateRegistrationStatusToPendingSync(businessId: String, updatedAt: Long): Int = error("unused")
        }
        val failingRepository = BusinessRepositoryImpl(
            businessDao = failingDao,
            ioDispatcher = Dispatchers.IO,
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
        )

        val checkErrorResult = failingRepository.hasPrimaryBusiness()
        assertTrue(checkErrorResult is PrimaryBusinessCheckResult.DatabaseError)

        // Ensure caller handles all 3 outcomes and NEVER triggers business creation on error
        val createCallCount = AtomicInteger(0)
        val callerOutcome: BusinessResult<Unit> = when (val check = failingRepository.hasPrimaryBusiness()) {
            PrimaryBusinessCheckResult.Found -> BusinessResult.BusinessAlreadyExists
            PrimaryBusinessCheckResult.NotFound -> {
                createCallCount.incrementAndGet()
                BusinessResult.Success(Unit)
            }
            is PrimaryBusinessCheckResult.DatabaseError -> {
                BusinessResult.DatabaseError(message = check.message, cause = check.cause)
            }
        }

        assertEquals(0, createCallCount.get())
        assertTrue(callerOutcome is BusinessResult.DatabaseError)
    }

    @Test
    fun `A_hasPrimaryBusiness propagates CancellationException without returning NotFound`() = runBlocking {
        val cancellingDao = object : BusinessDao {
            override suspend fun getPrimaryBusiness(): BusinessEntity? = error("unused")
            override fun getPrimaryBusinessSync(): BusinessEntity? = error("unused")
            override fun getBusinessByIdSync(id: String): BusinessEntity? = error("unused")
            override fun observePrimaryBusiness(): Flow<BusinessEntity?> = error("unused")
            override suspend fun count(): Int = throw CancellationException("Coroutine cancelled")
            override suspend fun insert(business: BusinessEntity) = error("unused")
            override suspend fun update(business: BusinessEntity): Int = error("unused")
            override fun updateRegistrationStatusToPendingSync(businessId: String, updatedAt: Long): Int = error("unused")
        }
        val cancellingRepository = BusinessRepositoryImpl(
            businessDao = cancellingDao,
            ioDispatcher = Dispatchers.IO,
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
        )

        var caughtCancellation = false
        try {
            cancellingRepository.hasPrimaryBusiness()
        } catch (_: CancellationException) {
            caughtCancellation = true
        }
        assertTrue(caughtCancellation)
    }

    @Test
    fun `B_updatePrimaryBusinessProfile guarantees strictly increasing updatedAt on same or backward clock`() = runBlocking {
        val initialTime = 1_735_689_600_000L
        clockMillis.set(initialTime)

        val created = (repository.createPrimaryBusiness(
            CreateBusinessInput(
                businessName = "Zamira Wash",
                ownerName = "Nizam"
            )
        ) as BusinessResult.Success).data

        // Same clock millisecond -> updatedAt becomes previous + 1
        val sameClockUpdate = (repository.updatePrimaryBusinessProfile(
            UpdateBusinessProfileInput(
                businessName = "Zamira Wash Update 1",
                ownerName = "Nizam"
            )
        ) as BusinessResult.Success).data

        assertEquals(created.id, sameClockUpdate.id)
        assertEquals(created.createdAt, sameClockUpdate.createdAt)
        assertEquals(initialTime + 1L, sameClockUpdate.updatedAt)

        // Second update with same clock -> updatedAt becomes previous + 2
        val secondSameClockUpdate = (repository.updatePrimaryBusinessProfile(
            UpdateBusinessProfileInput(
                businessName = "Zamira Wash Update 2",
                ownerName = "Nizam"
            )
        ) as BusinessResult.Success).data

        assertEquals(created.id, secondSameClockUpdate.id)
        assertEquals(created.createdAt, secondSameClockUpdate.createdAt)
        assertEquals(initialTime + 2L, secondSameClockUpdate.updatedAt)

        // Backward clock jump -> updatedAt still strictly increases
        clockMillis.set(initialTime - 50_000L)
        val backwardClockUpdate = (repository.updatePrimaryBusinessProfile(
            UpdateBusinessProfileInput(
                businessName = "Zamira Wash Update 3",
                ownerName = "Nizam"
            )
        ) as BusinessResult.Success).data

        assertEquals(created.id, backwardClockUpdate.id)
        assertEquals(created.createdAt, backwardClockUpdate.createdAt)
        assertEquals(initialTime + 3L, backwardClockUpdate.updatedAt)
        assertTrue(backwardClockUpdate.updatedAt > secondSameClockUpdate.updatedAt)
    }

    @Test
    fun `B_updatePrimaryBusinessProfile guards against Long overflow`() = runBlocking {
        clockMillis.set(Long.MAX_VALUE)
        val created = (repository.createPrimaryBusiness(
            CreateBusinessInput(
                businessName = "Zamira Wash Max",
                ownerName = "Nizam"
            )
        ) as BusinessResult.Success).data

        val overflowAttempt = repository.updatePrimaryBusinessProfile(
            UpdateBusinessProfileInput(
                businessName = "Zamira Wash Overflow",
                ownerName = "Nizam"
            )
        )

        assertTrue(overflowAttempt is BusinessResult.DatabaseError)
        val persisted = (repository.getPrimaryBusiness() as BusinessResult.Success).data!!
        assertEquals(created.id, persisted.id)
        assertEquals(Long.MAX_VALUE, persisted.updatedAt)
        assertEquals("Zamira Wash Max", persisted.businessName)
    }

    @Test
    fun `B_concurrent updates across two repository instances produce strictly unique increasing timestamps`() = runBlocking {
        clockMillis.set(1_735_689_600_000L)
        val created = (repository.createPrimaryBusiness(
            CreateBusinessInput(
                businessName = "Zamira Wash Awal",
                ownerName = "Nizam"
            )
        ) as BusinessResult.Success).data

        val secondRepository = BusinessRepositoryImpl(
            businessDao = database.businessDao(),
            ioDispatcher = Dispatchers.IO,
            utcTimeProvider = { clockMillis.get() },
            databaseOperationCoordinator = coordinator
        )

        val startGate = CompletableDeferred<Unit>()
        val jobs = (1..6).map { index ->
            val targetRepo = if (index % 2 == 0) repository else secondRepository
            async(Dispatchers.IO) {
                startGate.await()
                targetRepo.updatePrimaryBusinessProfile(
                    UpdateBusinessProfileInput(
                        businessName = "Zamira Update $index",
                        ownerName = "Nizam"
                    )
                )
            }
        }
        startGate.complete(Unit)
        val results = jobs.awaitAll()

        assertTrue(results.all { it is BusinessResult.Success })
        val updatedModels = results.map { (it as BusinessResult.Success).data }
        val distinctTimestamps = updatedModels.map { it.updatedAt }.distinct()
        assertEquals(6, distinctTimestamps.size)
        assertTrue(updatedModels.all { it.id == created.id && it.createdAt == created.createdAt })
        assertTrue(updatedModels.all { it.updatedAt > created.updatedAt })

        val latestPersisted = (repository.getPrimaryBusiness() as BusinessResult.Success).data!!
        assertEquals(updatedModels.maxOf { it.updatedAt }, latestPersisted.updatedAt)
    }

    @Test
    fun `C_concurrent creation across two distinct repository instances sharing one Room database allows only one business`() = runBlocking {
        repeat(5) { iteration ->
            val tempDbFile = File(context.cacheDir, "test_concurrent_${iteration}_${UUID.randomUUID()}.db")
            val dbWalFile = File("${tempDbFile.absolutePath}-wal")
            val dbShmFile = File("${tempDbFile.absolutePath}-shm")

            val sharedDb = Room.databaseBuilder(
                context,
                AppDatabase::class.java,
                tempDbFile.absolutePath
            ).build()

            try {
                val sharedCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
                val repoInstanceA = BusinessRepositoryImpl(
                    businessDao = sharedDb.businessDao(),
                    ioDispatcher = Dispatchers.IO,
                    databaseOperationCoordinator = sharedCoordinator
                )
                val repoInstanceB = BusinessRepositoryImpl(
                    businessDao = sharedDb.businessDao(),
                    ioDispatcher = Dispatchers.IO,
                    databaseOperationCoordinator = sharedCoordinator
                )

                val startGate = CompletableDeferred<Unit>()
                val callA = async(Dispatchers.IO) {
                    startGate.await()
                    repoInstanceA.createPrimaryBusiness(
                        CreateBusinessInput(
                            businessName = "Usaha Instance A #$iteration",
                            ownerName = "Pemilik A"
                        )
                    )
                }
                val callB = async(Dispatchers.IO) {
                    startGate.await()
                    repoInstanceB.createPrimaryBusiness(
                        CreateBusinessInput(
                            businessName = "Usaha Instance B #$iteration",
                            ownerName = "Pemilik B"
                        )
                    )
                }

                startGate.complete(Unit)
                val results = awaitAll(callA, callB)

                val successResults = results.filterIsInstance<BusinessResult.Success<*>>()
                val alreadyExistsResults = results.filter { it === BusinessResult.BusinessAlreadyExists }

                assertEquals(1, successResults.size)
                assertEquals(1, alreadyExistsResults.size)
                assertEquals(1, sharedDb.businessDao().count())
                assertEquals(PrimaryBusinessCheckResult.Found, repoInstanceA.hasPrimaryBusiness())
                assertEquals(PrimaryBusinessCheckResult.Found, repoInstanceB.hasPrimaryBusiness())
            } finally {
                sharedDb.close()
                tempDbFile.delete()
                dbWalFile.delete()
                dbShmFile.delete()
            }
        }
    }

    @Test
    fun `M6_01B_01_all_four_suspend_methods_acquire_single_lease_and_release_on_success`() = runBlocking {
        val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
        val observedCounts = mutableMapOf<String, Int>()
        val observingDao = object : BusinessDao by businessDao {
            override suspend fun count(): Int {
                observedCounts["count"] = coordinator.activeOperationCount
                return businessDao.count()
            }

            override suspend fun insert(business: BusinessEntity) {
                observedCounts["insert"] = coordinator.activeOperationCount
                businessDao.insert(business)
            }

            override suspend fun insertIfEmpty(business: BusinessEntity): Boolean {
                observedCounts["insertIfEmpty"] = coordinator.activeOperationCount
                return businessDao.insertIfEmpty(business)
            }

            override suspend fun getPrimaryBusiness(): BusinessEntity? {
                observedCounts["getPrimaryBusiness"] = coordinator.activeOperationCount
                return businessDao.getPrimaryBusiness()
            }

            override suspend fun update(business: BusinessEntity): Int {
                observedCounts["update"] = coordinator.activeOperationCount
                return businessDao.update(business)
            }

            override suspend fun updatePrimaryBusinessProfileAtomically(
                businessName: String,
                ownerName: String,
                ownerPhone: String?,
                businessAddress: String?,
                businessTimezone: String,
                nowUtcMillisProvider: () -> Long
            ): BusinessEntity? {
                observedCounts["updateAtomically"] = coordinator.activeOperationCount
                return businessDao.updatePrimaryBusinessProfileAtomically(
                    businessName = businessName,
                    ownerName = ownerName,
                    ownerPhone = ownerPhone,
                    businessAddress = businessAddress,
                    businessTimezone = businessTimezone,
                    nowUtcMillisProvider = nowUtcMillisProvider
                )
            }
        }
        val coordinatedRepo = BusinessRepositoryImpl(
            businessDao = observingDao,
            ioDispatcher = Dispatchers.IO,
            utcTimeProvider = { clockMillis.get() },
            database = database,
            databaseOperationCoordinator = coordinator
        )

        val created = coordinatedRepo.createPrimaryBusiness(
            CreateBusinessInput(businessName = "Zamira Coordinated", ownerName = "Nizam")
        )
        assertTrue(created is BusinessResult.Success)
        assertEquals(1, observedCounts["insertIfEmpty"])
        assertEquals(0, coordinator.activeOperationCount)

        observedCounts.clear()
        val exists = coordinatedRepo.hasPrimaryBusiness()
        assertEquals(PrimaryBusinessCheckResult.Found, exists)
        assertEquals(1, observedCounts["count"])
        assertEquals(0, coordinator.activeOperationCount)

        observedCounts.clear()
        val loaded = coordinatedRepo.getPrimaryBusiness()
        assertTrue(loaded is BusinessResult.Success && loaded.data != null)
        assertEquals(1, observedCounts["getPrimaryBusiness"])
        assertEquals(0, coordinator.activeOperationCount)

        observedCounts.clear()
        val updated = coordinatedRepo.updatePrimaryBusinessProfile(
            UpdateBusinessProfileInput(businessName = "Zamira Updated", ownerName = "Nizam")
        )
        assertTrue(updated is BusinessResult.Success)
        assertEquals(1, observedCounts["updateAtomically"])
        assertEquals(0, coordinator.activeOperationCount)
        assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
    }

    @Test
    fun `M6_01B_01_exceptions_release_lease_and_preserve_database_error_mapping`() = runBlocking {
        val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
        val failingDao = object : BusinessDao {
            override suspend fun getPrimaryBusiness(): BusinessEntity? = throw IllegalStateException("fail-get")
            override fun getPrimaryBusinessSync(): BusinessEntity? = error("unused")
            override fun getBusinessByIdSync(id: String): BusinessEntity? = error("unused")
            override fun observePrimaryBusiness(): Flow<BusinessEntity?> = error("unused")
            override suspend fun count(): Int = throw IllegalStateException("fail-count")
            override suspend fun insert(business: BusinessEntity) = throw IllegalStateException("fail-insert")
            override suspend fun update(business: BusinessEntity): Int = throw IllegalStateException("fail-update")
            override fun updateRegistrationStatusToPendingSync(businessId: String, updatedAt: Long): Int = error("unused")
        }
        val failingRepo = BusinessRepositoryImpl(
            businessDao = failingDao,
            ioDispatcher = Dispatchers.IO,
            databaseOperationCoordinator = coordinator
        )

        assertTrue(
            failingRepo.createPrimaryBusiness(
                CreateBusinessInput(businessName = "Zamira", ownerName = "Nizam")
            ) is BusinessResult.DatabaseError
        )
        assertEquals(0, coordinator.activeOperationCount)

        assertTrue(failingRepo.getPrimaryBusiness() is BusinessResult.DatabaseError)
        assertEquals(0, coordinator.activeOperationCount)

        assertTrue(
            failingRepo.updatePrimaryBusinessProfile(
                UpdateBusinessProfileInput(businessName = "Zamira", ownerName = "Nizam")
            ) is BusinessResult.DatabaseError
        )
        assertEquals(0, coordinator.activeOperationCount)

        assertTrue(failingRepo.hasPrimaryBusiness() is PrimaryBusinessCheckResult.DatabaseError)
        assertEquals(0, coordinator.activeOperationCount)

        var maintRan = false
        coordinator.withMaintenance(timeoutMillis = 2_000L) {
            maintRan = true
        }
        assertTrue(maintRan)
    }

    @Test
    fun `M6_01B_01_cancellation_releases_lease_and_unblocks_waiting_maintenance`() = runBlocking {
        val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
        val daoEntered = CompletableDeferred<Unit>()
        val neverCompletes = CompletableDeferred<Unit>()

        val cancellingDao = object : BusinessDao by businessDao {
            override suspend fun count(): Int {
                daoEntered.complete(Unit)
                neverCompletes.await()
                return 0
            }

            override suspend fun getPrimaryBusiness(): BusinessEntity? {
                daoEntered.complete(Unit)
                neverCompletes.await()
                return null
            }
        }
        val repo = BusinessRepositoryImpl(
            businessDao = cancellingDao,
            ioDispatcher = Dispatchers.IO,
            databaseOperationCoordinator = coordinator
        )

        val opJob = launch(start = CoroutineStart.UNDISPATCHED) {
            repo.hasPrimaryBusiness()
        }
        daoEntered.await()
        assertEquals(1, coordinator.activeOperationCount)

        val maintEntered = CompletableDeferred<Unit>()
        val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
            coordinator.withMaintenance(timeoutMillis = 5_000L) {
                assertEquals(0, coordinator.activeOperationCount)
                maintEntered.complete(Unit)
            }
        }
        assertEquals(DatabaseMaintenancePhase.DRAINING, coordinator.maintenanceState.value.phase)
        assertFalse(maintEntered.isCompleted)

        opJob.cancel()
        opJob.join()
        assertEquals(0, coordinator.activeOperationCount)

        maintEntered.await()
        maintJob.join()
        assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
    }

    @Test
    fun `M6_01B_01_maintenance_waits_for_active_repository_operation_to_finish`() = runBlocking {
        withTimeout(10_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val createEntered = CompletableDeferred<Unit>()
            val allowCreateFinish = CompletableDeferred<Unit>()

            val gatedDao = object : BusinessDao by businessDao {
                override suspend fun insertIfEmpty(business: BusinessEntity): Boolean {
                    assertEquals(1, coordinator.activeOperationCount)
                    createEntered.complete(Unit)
                    allowCreateFinish.await()
                    return businessDao.insertIfEmpty(business)
                }
            }
            val repo = BusinessRepositoryImpl(
                businessDao = gatedDao,
                ioDispatcher = Dispatchers.IO,
                utcTimeProvider = { clockMillis.get() },
                database = database,
                databaseOperationCoordinator = coordinator
            )

            val createDeferred = async(Dispatchers.IO) {
                repo.createPrimaryBusiness(
                    CreateBusinessInput(businessName = "Zamira Waiting", ownerName = "Nizam")
                )
            }
            createEntered.await()
            assertEquals(1, coordinator.activeOperationCount)

            val maintEntered = CompletableDeferred<Unit>()
            val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
                coordinator.withMaintenance(timeoutMillis = 5_000L) {
                    assertEquals(0, coordinator.activeOperationCount)
                    maintEntered.complete(Unit)
                }
            }
            assertEquals(DatabaseMaintenancePhase.DRAINING, coordinator.maintenanceState.value.phase)
            assertFalse(maintEntered.isCompleted)

            allowCreateFinish.complete(Unit)
            val createResult = createDeferred.await()
            assertTrue(createResult is BusinessResult.Success)

            maintEntered.await()
            maintJob.join()
            assertEquals(0, coordinator.activeOperationCount)
            assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
        }
    }

    @Test
    fun `M6_01B_01_new_operations_rejected_during_active_maintenance_while_validation_still_works`() = runBlocking {
        val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
        val daoCallCount = AtomicInteger(0)
        val countingDao = object : BusinessDao by businessDao {
            override suspend fun count(): Int {
                daoCallCount.incrementAndGet()
                return businessDao.count()
            }

            override suspend fun getPrimaryBusiness(): BusinessEntity? {
                daoCallCount.incrementAndGet()
                return businessDao.getPrimaryBusiness()
            }

            override suspend fun insert(business: BusinessEntity) {
                daoCallCount.incrementAndGet()
                businessDao.insert(business)
            }

            override suspend fun insertIfEmpty(business: BusinessEntity): Boolean {
                daoCallCount.incrementAndGet()
                return businessDao.insertIfEmpty(business)
            }

            override suspend fun update(business: BusinessEntity): Int {
                daoCallCount.incrementAndGet()
                return businessDao.update(business)
            }

            override suspend fun updatePrimaryBusinessProfileAtomically(
                businessName: String,
                ownerName: String,
                ownerPhone: String?,
                businessAddress: String?,
                businessTimezone: String,
                nowUtcMillisProvider: () -> Long
            ): BusinessEntity? {
                daoCallCount.incrementAndGet()
                return businessDao.updatePrimaryBusinessProfileAtomically(
                    businessName = businessName,
                    ownerName = ownerName,
                    ownerPhone = ownerPhone,
                    businessAddress = businessAddress,
                    businessTimezone = businessTimezone,
                    nowUtcMillisProvider = nowUtcMillisProvider
                )
            }
        }
        val repo = BusinessRepositoryImpl(
            businessDao = countingDao,
            ioDispatcher = Dispatchers.IO,
            database = database,
            databaseOperationCoordinator = coordinator
        )

        val maintEntered = CompletableDeferred<Unit>()
        val releaseMaint = CompletableDeferred<Unit>()
        val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
            coordinator.withMaintenance(timeoutMillis = 5_000L) {
                maintEntered.complete(Unit)
                releaseMaint.await()
            }
        }
        maintEntered.await()
        assertEquals(DatabaseMaintenancePhase.MAINTENANCE_ACTIVE, coordinator.maintenanceState.value.phase)

        // All four valid suspend DB operations must be rejected without touching DAO.
        assertThrowsMaintenanceInProgress {
            repo.createPrimaryBusiness(CreateBusinessInput(businessName = "Zamira", ownerName = "Nizam"))
        }
        assertThrowsMaintenanceInProgress {
            repo.getPrimaryBusiness()
        }
        assertThrowsMaintenanceInProgress {
            repo.updatePrimaryBusinessProfile(UpdateBusinessProfileInput(businessName = "Zamira", ownerName = "Nizam"))
        }
        assertThrowsMaintenanceInProgress {
            repo.hasPrimaryBusiness()
        }
        assertEquals(0, daoCallCount.get())

        // Non-database input validation still succeeds without acquiring a lease.
        val invalidCreate = repo.createPrimaryBusiness(CreateBusinessInput(businessName = "  ", ownerName = "Nizam"))
        assertTrue(invalidCreate is BusinessResult.ValidationError)
        val invalidUpdate = repo.updatePrimaryBusinessProfile(UpdateBusinessProfileInput(businessName = "Zamira", ownerName = "  "))
        assertTrue(invalidUpdate is BusinessResult.ValidationError)
        assertEquals(0, daoCallCount.get())

        releaseMaint.complete(Unit)
        maintJob.join()
        assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
        assertEquals(PrimaryBusinessCheckResult.NotFound, repo.hasPrimaryBusiness())
        assertEquals(1, daoCallCount.get())
    }

    @Test
    fun `M6_01B_01_createPrimaryBusiness_remains_atomic_and_rolls_back_on_seed_failure_releasing_lease`() = runBlocking {
        // 1. Success path commits business row + v13/v14 default seeds under one lease.
        val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
        val coordinatedRepo = BusinessRepositoryImpl(
            businessDao = businessDao,
            ioDispatcher = Dispatchers.IO,
            utcTimeProvider = { clockMillis.get() },
            database = database,
            databaseOperationCoordinator = coordinator
        )
        val created = coordinatedRepo.createPrimaryBusiness(
            CreateBusinessInput(businessName = "Zamira Atomic", ownerName = "Nizam")
        )
        assertTrue(created is BusinessResult.Success)
        assertEquals(1, businessDao.count())
        assertEquals(0, coordinator.activeOperationCount)
        val settingsCount = queryInt("SELECT COUNT(*) FROM business_settings")
        val templatesCount = queryInt("SELECT COUNT(*) FROM receipt_templates")
        assertTrue("Expected default operating hours seed", settingsCount > 0)
        assertTrue("Expected default receipt templates seed", templatesCount > 0)

        // 2. Rollback path: failing default receipt template seed rolls back business row and releases lease.
        val rollbackDb = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            rollbackDb.openHelper.writableDatabase.execSQL(
                """
                CREATE TRIGGER fail_receipt_template_seed
                BEFORE INSERT ON receipt_templates
                BEGIN
                    SELECT RAISE(ABORT, 'simulated_seed_failure');
                END
                """.trimIndent()
            )
            val rollbackCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val rollbackRepo = BusinessRepositoryImpl(
                businessDao = rollbackDb.businessDao(),
                ioDispatcher = Dispatchers.IO,
                utcTimeProvider = { clockMillis.get() },
                database = rollbackDb,
                databaseOperationCoordinator = rollbackCoordinator
            )

            val failed = rollbackRepo.createPrimaryBusiness(
                CreateBusinessInput(businessName = "Zamira Rollback", ownerName = "Nizam")
            )
            assertTrue(failed is BusinessResult.DatabaseError)
            assertEquals(0, rollbackDb.businessDao().count())
            assertEquals(0, rollbackCoordinator.activeOperationCount)

            var maintSucceeded = false
            rollbackCoordinator.withMaintenance(timeoutMillis = 2_000L) {
                maintSucceeded = true
            }
            assertTrue(maintSucceeded)
        } finally {
            rollbackDb.close()
        }
    }

    @Test
    fun `M6_01B_01_appContainer_injects_singleton_coordinator_into_businessRepository`() = runBlocking {
        val app = context as ZamiraWashApplication
        val container = app.appContainer
        val maintEntered = CompletableDeferred<Unit>()
        val releaseMaint = CompletableDeferred<Unit>()

        val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
            container.databaseOperationCoordinator.withMaintenance(timeoutMillis = 5_000L) {
                maintEntered.complete(Unit)
                releaseMaint.await()
            }
        }
        maintEntered.await()

        assertThrowsMaintenanceInProgress {
            container.businessRepository.hasPrimaryBusiness()
        }

        releaseMaint.complete(Unit)
        maintJob.join()
        assertEquals(DatabaseMaintenancePhase.IDLE, container.databaseOperationCoordinator.maintenanceState.value.phase)
    }

    @Test
    fun `M6_01B_01_FIX_constructor_requires_explicit_databaseOperationCoordinator_without_default`() {
        val nonSyntheticConstructors = BusinessRepositoryImpl::class.java.declaredConstructors
            .filterNot { it.isSynthetic }
        assertTrue(
            "Expected exactly one non-synthetic constructor on BusinessRepositoryImpl",
            nonSyntheticConstructors.size == 1
        )
        val primaryConstructor = nonSyntheticConstructors.single()
        assertTrue(
            "Primary constructor must require DatabaseOperationCoordinator",
            primaryConstructor.parameterTypes.contains(DatabaseOperationCoordinator::class.java)
        )
        assertFalse(
            "No constructor overload may omit DatabaseOperationCoordinator",
            nonSyntheticConstructors.any { !it.parameterTypes.contains(DatabaseOperationCoordinator::class.java) }
        )
        // Confirm Kotlin rejects omitting databaseOperationCoordinator via the synthetic bridge
        // (no default branch is emitted for a required parameter, so null fails non-null check).
        val defaultBridge = BusinessRepositoryImpl::class.java.declaredConstructors
            .singleOrNull { it.isSynthetic }
        assertNotNull(defaultBridge)
        val args = arrayOfNulls<Any>(defaultBridge!!.parameterTypes.size)
        args[0] = businessDao
        // Bit 1..4 represent defaulted optional parameters; bit 5 (coordinator) has no default.
        args[defaultBridge.parameterTypes.size - 2] = 0b011110 or (1 shl 5)
        try {
            defaultBridge.newInstance(*args)
            fail("Expected failure when databaseOperationCoordinator is omitted")
        } catch (e: java.lang.reflect.InvocationTargetException) {
            assertTrue(
                "Expected NullPointerException for required coordinator parameter, got ${e.targetException}",
                e.targetException is NullPointerException
            )
        }
    }

    private fun queryInt(sql: String): Int {
        database.openHelper.writableDatabase.query(sql).use { cursor ->
            assertTrue(cursor.moveToFirst())
            return cursor.getInt(0)
        }
    }

    private suspend fun assertThrowsMaintenanceInProgress(block: suspend () -> Unit) {
        try {
            block()
            fail("Expected DatabaseMaintenanceInProgressException")
        } catch (_: DatabaseMaintenanceInProgressException) {
            // Expected
        }
    }
}
