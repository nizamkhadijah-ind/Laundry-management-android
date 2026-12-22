package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
import android.database.sqlite.SQLiteException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.local.dao.BusinessDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.UserDao
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessResult
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CompleteOwnerSetupInput
import com.nizamkhadijah.laundrymanagement.domain.model.CreateBusinessInput
import com.nizamkhadijah.laundrymanagement.domain.model.DEFAULT_BUSINESS_TIMEZONE
import com.nizamkhadijah.laundrymanagement.domain.model.InitialSetupInput
import com.nizamkhadijah.laundrymanagement.domain.model.InitialSetupResult
import com.nizamkhadijah.laundrymanagement.domain.model.RegistrationStatus
import com.nizamkhadijah.laundrymanagement.domain.model.SetupValidationField
import com.nizamkhadijah.laundrymanagement.domain.model.StartupSetupStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.security.PinHashVerificationOutcome
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OnboardingRepositoryTransactionTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var businessDao: BusinessDao
    private lateinit var userDao: UserDao
    private lateinit var pinHasher: PinHasher
    private lateinit var clockMillis: AtomicLong
    private lateinit var onboardingRepository: OnboardingRepositoryImpl

    @Before
    fun setUp() {
        ShadowLog.clear()
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(
            context,
            AppDatabase::class.java
        ).build()
        businessDao = database.businessDao()
        userDao = database.userDao()
        pinHasher = PinHasher.createForTesting(
            defaultIterations = 10_000,
            minAllowedIterations = 10_000
        )
        clockMillis = AtomicLong(1_735_689_600_000L)
        onboardingRepository = OnboardingRepositoryImpl(
            database = database,
            pinHasher = pinHasher,
            ioDispatcher = Dispatchers.IO,
            utcTimeProvider = { clockMillis.get() },
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `1_setup succeeds creating business and active OWNER atomically`() = runBlocking {
        assertEquals(StartupSetupStatus.NeedsFullSetup, onboardingRepository.checkStartupStatus())

        val result = onboardingRepository.submitInitialSetup(
            InitialSetupInput(
                businessName = "  Zamira Wash  ",
                businessAddress = " Jl. Merpati No. 8 ",
                businessTimezone = DEFAULT_BUSINESS_TIMEZONE,
                ownerName = "  Nizam Khadijah  ",
                ownerPhone = " 081234567890 ",
                pin = "246810",
                confirmPin = "246810"
            )
        )

        assertTrue(result is InitialSetupResult.Success)
        val outcome = (result as InitialSetupResult.Success).outcome

        assertEquals("Zamira Wash", outcome.business.businessName)
        assertEquals("Jl. Merpati No. 8", outcome.business.businessAddress)
        assertEquals("Asia/Jakarta", outcome.business.businessTimezone)
        assertEquals(BusinessStatus.ACTIVE, outcome.business.businessStatus)
        assertEquals(RegistrationStatus.LOCAL_ONLY, outcome.business.registrationStatus)

        assertEquals(outcome.business.id, outcome.owner.businessId)
        assertEquals("Nizam Khadijah", outcome.owner.displayName)
        assertEquals("081234567890", outcome.owner.phone)
        assertEquals(UserRole.OWNER, outcome.owner.role)
        assertEquals(UserStatus.ACTIVE, outcome.owner.status)

        assertEquals(1, businessDao.count())
        assertEquals(1, userDao.countAll())

        val storedUser = userDao.getUserById(outcome.owner.id)
        assertNotNull(storedUser)
        assertFalse(storedUser!!.pinHash.contains("246810"))
        assertEquals(
            PinHashVerificationOutcome.Match,
            pinHasher.verifyPin("246810", storedUser.pinHash, storedUser.pinSalt)
        )

        val statusAfter = onboardingRepository.checkStartupStatus()
        assertTrue(statusAfter is StartupSetupStatus.Completed)
        val completed = statusAfter as StartupSetupStatus.Completed
        assertEquals(outcome.business, completed.business)
        assertEquals(outcome.owner, completed.owner)
    }

    @Test
    fun `2_wrong confirmation PIN is rejected without persisting business or user`() = runBlocking {
        val result = onboardingRepository.submitInitialSetup(
            InitialSetupInput(
                businessName = "Zamira Wash",
                ownerName = "Nizam",
                pin = "123456",
                confirmPin = "654321"
            )
        )

        assertTrue(result is InitialSetupResult.ValidationError)
        assertEquals(SetupValidationField.CONFIRM_PIN, (result as InitialSetupResult.ValidationError).field)
        assertEquals(0, businessDao.count())
        assertEquals(0, userDao.countAll())
    }

    @Test
    fun `3_invalid PIN formats are rejected without persisting business or user`() = runBlocking {
        val invalidPins = listOf("", "12345", "1234567", "12a456", "12 456", "١٢٣٤٥٦")

        for (badPin in invalidPins) {
            val result = onboardingRepository.submitInitialSetup(
                InitialSetupInput(
                    businessName = "Zamira Wash",
                    ownerName = "Nizam",
                    pin = badPin,
                    confirmPin = badPin
                )
            )
            assertTrue("Expected ValidationError for PIN '$badPin'", result is InitialSetupResult.ValidationError)
            assertEquals(SetupValidationField.PIN, (result as InitialSetupResult.ValidationError).field)
            assertEquals(0, businessDao.count())
            assertEquals(0, userDao.countAll())
        }
    }

    @Test
    fun `4_blank business name is rejected without persisting business or user`() = runBlocking {
        val result = onboardingRepository.submitInitialSetup(
            InitialSetupInput(
                businessName = "   ",
                ownerName = "Nizam",
                pin = "123456",
                confirmPin = "123456"
            )
        )

        assertTrue(result is InitialSetupResult.ValidationError)
        assertEquals(SetupValidationField.BUSINESS_NAME, (result as InitialSetupResult.ValidationError).field)
        assertEquals(0, businessDao.count())
        assertEquals(0, userDao.countAll())
    }

    @Test
    fun `5_blank owner name is rejected without persisting business or user`() = runBlocking {
        val result = onboardingRepository.submitInitialSetup(
            InitialSetupInput(
                businessName = "Zamira Wash",
                ownerName = "   ",
                pin = "123456",
                confirmPin = "123456"
            )
        )

        assertTrue(result is InitialSetupResult.ValidationError)
        assertEquals(SetupValidationField.OWNER_NAME, (result as InitialSetupResult.ValidationError).field)
        assertEquals(0, businessDao.count())
        assertEquals(0, userDao.countAll())
    }

    @Test
    fun `6_owner insert failure rolls back business insert atomically in Room in-memory database`() = runBlocking {
        val failingRepository = OnboardingRepositoryImpl(
            database = database,
            businessDao = businessDao,
            userDao = userDao,
            pinHasher = pinHasher,
            ioDispatcher = Dispatchers.IO,
            utcTimeProvider = { clockMillis.get() },
            ownerEntityInserter = {
                throw SQLiteException("Simulasi kegagalan insert OWNER")
            },
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
        )

        val result = failingRepository.submitInitialSetup(
            InitialSetupInput(
                businessName = "Zamira Wash",
                ownerName = "Nizam",
                pin = "123456",
                confirmPin = "123456"
            )
        )

        assertTrue(result is InitialSetupResult.DatabaseError)
        assertEquals(0, businessDao.count())
        assertEquals(0, userDao.countAll())
        assertEquals(StartupSetupStatus.NeedsFullSetup, failingRepository.checkStartupStatus())
    }

    @Test
    fun `7_concurrent double submit does not create duplicate business or owner`() = runBlocking {
        val tempDbFile = File(context.cacheDir, "test_onboarding_conc_${UUID.randomUUID()}.db")
        val dbWalFile = File("${tempDbFile.absolutePath}-wal")
        val dbShmFile = File("${tempDbFile.absolutePath}-shm")

        val sharedDb = Room.databaseBuilder(
            context,
            AppDatabase::class.java,
            tempDbFile.absolutePath
        ).addMigrations(AppDatabase.MIGRATION_1_2).build()

        try {
            val repoA = OnboardingRepositoryImpl(
                database = sharedDb,
                pinHasher = pinHasher,
                ioDispatcher = Dispatchers.IO,
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            )
            val repoB = OnboardingRepositoryImpl(
                database = sharedDb,
                pinHasher = pinHasher,
                ioDispatcher = Dispatchers.IO,
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            )

            val input = InitialSetupInput(
                businessName = "Zamira Wash",
                ownerName = "Nizam",
                pin = "112233",
                confirmPin = "112233"
            )

            val gate = CompletableDeferred<Unit>()
            val first = async(Dispatchers.IO) {
                gate.await()
                repoA.submitInitialSetup(input)
            }
            val second = async(Dispatchers.IO) {
                gate.await()
                repoB.submitInitialSetup(input)
            }
            gate.complete(Unit)

            val results = awaitAll(first, second)
            val successes = results.filterIsInstance<InitialSetupResult.Success>()
            val alreadyExists = results.filter { it === InitialSetupResult.BusinessAlreadyExists }

            assertEquals(1, successes.size)
            assertEquals(1, alreadyExists.size)
            assertEquals(1, sharedDb.businessDao().count())
            assertEquals(1, sharedDb.userDao().countAll())
        } finally {
            sharedDb.close()
            tempDbFile.delete()
            dbWalFile.delete()
            dbShmFile.delete()
        }
    }

    @Test
    fun `8_rerunning setup does not create a second business or duplicate owner`() = runBlocking {
        val firstResult = onboardingRepository.submitInitialSetup(
            InitialSetupInput(
                businessName = "Zamira Wash Pertama",
                ownerName = "Pemilik Satu",
                pin = "123456",
                confirmPin = "123456"
            )
        )
        assertTrue(firstResult is InitialSetupResult.Success)

        val secondResult = onboardingRepository.submitInitialSetup(
            InitialSetupInput(
                businessName = "Zamira Wash Kedua",
                ownerName = "Pemilik Dua",
                pin = "654321",
                confirmPin = "654321"
            )
        )

        assertEquals(InitialSetupResult.BusinessAlreadyExists, secondResult)
        assertEquals(1, businessDao.count())
        assertEquals(1, userDao.countAll())
        assertEquals("Zamira Wash Pertama", businessDao.getPrimaryBusiness()?.businessName)
    }

    @Test
    fun `10_existing business without active OWNER creates OWNER only without creating second business`() = runBlocking {
        val businessRepo = BusinessRepositoryImpl(
            businessDao = businessDao,
            ioDispatcher = Dispatchers.IO,
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
        )
        val existingBusiness = (businessRepo.createPrimaryBusiness(
            CreateBusinessInput(
                businessName = "Zamira Wash Existing",
                ownerName = "Siti Aminah",
                ownerPhone = "081299998888",
                businessAddress = "Jl. Kenanga No. 5"
            )
        ) as BusinessResult.Success).data

        // Add a historical INACTIVE owner to confirm active-owner invariant still triggers NeedsOwnerSetup
        val oldHashed = pinHasher.hashPin("999999")
        userDao.insert(
            UserEntity(
                id = UUID.randomUUID().toString(),
                businessId = existingBusiness.id,
                displayName = "Owner Lama",
                phone = null,
                pinHash = oldHashed.pinHash,
                pinSalt = oldHashed.pinSalt,
                role = UserRole.OWNER.name,
                status = UserStatus.INACTIVE.name,
                createdAt = 1_735_689_500_000L,
                lastLoginAt = null
            )
        )

        val status = onboardingRepository.checkStartupStatus()
        assertTrue(status is StartupSetupStatus.NeedsOwnerSetup)
        assertEquals(existingBusiness, (status as StartupSetupStatus.NeedsOwnerSetup).existingBusiness)

        val result = onboardingRepository.completeOwnerSetupForExistingBusiness(
            CompleteOwnerSetupInput(
                pin = "778899",
                confirmPin = "778899"
            )
        )

        assertTrue(result is InitialSetupResult.Success)
        val outcome = (result as InitialSetupResult.Success).outcome
        assertEquals(existingBusiness.id, outcome.business.id)
        assertEquals(existingBusiness.id, outcome.owner.businessId)
        assertEquals("Siti Aminah", outcome.owner.displayName)
        assertEquals("081299998888", outcome.owner.phone)
        assertEquals(UserRole.OWNER, outcome.owner.role)
        assertEquals(UserStatus.ACTIVE, outcome.owner.status)

        assertEquals(1, businessDao.count())
        assertEquals(
            1,
            userDao.countUsersByRoleAndStatus(
                businessId = existingBusiness.id,
                role = UserRole.OWNER.name,
                status = UserStatus.ACTIVE.name
            )
        )

        val repeatResult = onboardingRepository.completeOwnerSetupForExistingBusiness(
            CompleteOwnerSetupInput(
                pin = "112233",
                confirmPin = "112233"
            )
        )
        assertEquals(InitialSetupResult.OwnerAlreadyExists, repeatResult)
    }

    @Test
    fun `raw PIN never appears in logs or input string representations`() = runBlocking {
        ShadowLog.clear()
        val secretPin = "492817"
        val input = InitialSetupInput(
            businessName = "Zamira Wash",
            ownerName = "Nizam",
            pin = secretPin,
            confirmPin = secretPin
        )
        assertFalse(input.toString().contains(secretPin))

        onboardingRepository.submitInitialSetup(input)

        val logs = ShadowLog.getLogs().joinToString("\n") { "${it.tag}:${it.msg}" }
        assertFalse(logs.contains(secretPin))
    }
}
