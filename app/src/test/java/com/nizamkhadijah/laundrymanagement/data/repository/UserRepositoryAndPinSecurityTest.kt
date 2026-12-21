package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.ZamiraWashApplication
import com.nizamkhadijah.laundrymanagement.data.local.dao.BusinessDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.UserDao
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessResult
import com.nizamkhadijah.laundrymanagement.domain.model.CreateBusinessInput
import com.nizamkhadijah.laundrymanagement.domain.model.PinVerificationResult
import com.nizamkhadijah.laundrymanagement.domain.model.UserResult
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
import org.robolectric.shadows.ShadowLog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UserRepositoryAndPinSecurityTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var businessDao: BusinessDao
    private lateinit var userDao: UserDao
    private lateinit var businessRepository: BusinessRepositoryImpl
    private lateinit var userRepository: UserRepositoryImpl
    private lateinit var pinHasher: PinHasher
    private lateinit var clockMillis: AtomicLong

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
        clockMillis = AtomicLong(1_735_689_600_000L)
        pinHasher = PinHasher()
        businessRepository = BusinessRepositoryImpl(
            businessDao = businessDao,
            ioDispatcher = Dispatchers.IO,
            utcTimeProvider = { clockMillis.get() },
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
        )
        userRepository = UserRepositoryImpl(
            userDao = userDao,
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
            pinHasher = pinHasher,
            ioDispatcher = Dispatchers.IO,
            utcTimeProvider = { clockMillis.get() }
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    private suspend fun seedPrimaryBusiness(
        businessName: String = "Zamira Wash",
        ownerName: String = "Nizam Khadijah",
        ownerPhone: String? = "081234567890"
    ) = (businessRepository.createPrimaryBusiness(
        CreateBusinessInput(
            businessName = businessName,
            ownerName = ownerName,
            ownerPhone = ownerPhone,
            businessAddress = "Jl. Anggrek No. 12"
        )
    ) as BusinessResult.Success).data

    // =========================================================================
    // A. Struktur dan Persistensi Tabel users
    // =========================================================================

    @Test
    fun `A1_users table can be written and read back accurately`() = runBlocking {
        val business = seedPrimaryBusiness()
        val hashed = pinHasher.hashPin("123456")
        val entity = UserEntity(
            id = UUID.randomUUID().toString(),
            businessId = business.id,
            displayName = "Kasir Pagi",
            phone = "081299990000",
            pinHash = hashed.pinHash,
            pinSalt = hashed.pinSalt,
            role = UserRole.EMPLOYEE.name,
            status = UserStatus.ACTIVE.name,
            createdAt = 1_735_689_600_000L,
            lastLoginAt = null
        )

        userDao.insert(entity)

        val loaded = userDao.getUserById(entity.id)
        assertEquals(entity, loaded)

        val observed = userRepository.observeUsers(business.id).first()
        assertEquals(1, observed.size)
        assertEquals(entity.id, observed[0].id)
        assertEquals(UserRole.EMPLOYEE, observed[0].role)
        assertEquals(UserStatus.ACTIVE, observed[0].status)
    }

    @Test
    fun `A2_user data persists after closing and reopening database`() = runBlocking {
        val tempDbFile = File(context.cacheDir, "test_users_persist_${UUID.randomUUID()}.db")
        val dbWalFile = File("${tempDbFile.absolutePath}-wal")
        val dbShmFile = File("${tempDbFile.absolutePath}-shm")

        try {
            val dbFirst = Room.databaseBuilder(
                context,
                AppDatabase::class.java,
                tempDbFile.absolutePath
            ).build()

            val businessRepo1 = BusinessRepositoryImpl(
                businessDao = dbFirst.businessDao(),
                ioDispatcher = Dispatchers.IO,
                utcTimeProvider = { 1_735_689_600_000L },
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            )
            val userRepo1 = UserRepositoryImpl(
                userDao = dbFirst.userDao(),
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                ioDispatcher = Dispatchers.IO,
                utcTimeProvider = { 1_735_689_601_000L }
            )

            businessRepo1.createPrimaryBusiness(
                CreateBusinessInput(
                    businessName = "Zamira Wash",
                    ownerName = "Pemilik Tetap",
                    ownerPhone = "08111222333"
                )
            )
            val owner = (userRepo1.createInitialOwner("654321") as UserResult.Success).data
            dbFirst.close()

            val dbSecond = Room.databaseBuilder(
                context,
                AppDatabase::class.java,
                tempDbFile.absolutePath
            ).build()

            try {
                val userRepo2 = UserRepositoryImpl(
                    userDao = dbSecond.userDao(),
                    databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                    ioDispatcher = Dispatchers.IO
                )
                val restored = (userRepo2.getUserById(owner.id) as UserResult.Success).data
                assertEquals(owner, restored)
                assertTrue(userRepo2.verifyUserPin(owner.id, "654321") is PinVerificationResult.Verified)
            } finally {
                dbSecond.close()
            }
        } finally {
            tempDbFile.delete()
            dbWalFile.delete()
            dbShmFile.delete()
        }
    }

    @Test
    fun `A3_business_id is required NOT NULL at SQLite schema level`() {
        var failed = false
        try {
            database.openHelper.writableDatabase.execSQL(
                """
                INSERT INTO users (id, business_id, display_name, phone, pin_hash, pin_salt, role, status, created_at, last_login_at)
                VALUES ('${UUID.randomUUID()}', NULL, 'Tanpa Bisnis', NULL, 'h', 's', 'OWNER', 'ACTIVE', 1000, NULL)
                """.trimIndent()
            )
        } catch (_: SQLiteConstraintException) {
            failed = true
        }
        assertTrue(failed)
    }

    @Test
    fun `A4_foreign key rejects unknown business_id and restricts business deletion`() = runBlocking {
        val hashed = pinHasher.hashPin("123456")
        val orphanUser = UserEntity(
            id = UUID.randomUUID().toString(),
            businessId = UUID.randomUUID().toString(),
            displayName = "Orphan",
            phone = null,
            pinHash = hashed.pinHash,
            pinSalt = hashed.pinSalt,
            role = UserRole.OWNER.name,
            status = UserStatus.ACTIVE.name,
            createdAt = 1000L,
            lastLoginAt = null
        )

        var fkInsertRejected = false
        try {
            userDao.insert(orphanUser)
        } catch (_: SQLiteConstraintException) {
            fkInsertRejected = true
        }
        assertTrue(fkInsertRejected)

        // Verify ON DELETE RESTRICT prevents deleting a business that owns users
        val business = seedPrimaryBusiness()
        userRepository.createInitialOwner("123456")

        var restrictDeleteTriggered = false
        try {
            database.openHelper.writableDatabase.execSQL(
                "DELETE FROM businesses WHERE id = ?",
                arrayOf(business.id)
            )
        } catch (_: SQLiteConstraintException) {
            restrictDeleteTriggered = true
        }
        assertTrue(restrictDeleteTriggered)
    }

    @Test
    fun `A5_unique index on business_id and id is active`() {
        val indexes = mutableListOf<Pair<String, Boolean>>()
        val cursor = database.openHelper.writableDatabase.query("PRAGMA index_list('users')")
        cursor.use {
            val nameIdx = it.getColumnIndexOrThrow("name")
            val uniqueIdx = it.getColumnIndexOrThrow("unique")
            while (it.moveToNext()) {
                indexes.add(it.getString(nameIdx) to (it.getInt(uniqueIdx) == 1))
            }
        }
        val compositeIndex = indexes.firstOrNull { it.first == "index_users_business_id_id" }
        assertNotNull(compositeIndex)
        assertTrue(compositeIndex!!.second)

        val indexedCols = mutableListOf<String>()
        val infoCursor = database.openHelper.writableDatabase.query("PRAGMA index_info('index_users_business_id_id')")
        infoCursor.use {
            val colNameIdx = it.getColumnIndexOrThrow("name")
            while (it.moveToNext()) {
                indexedCols.add(it.getString(colNameIdx))
            }
        }
        assertEquals(listOf("business_id", "id"), indexedCols)
    }

    @Test
    fun `A6_phone can be stored and read as SQL NULL`() = runBlocking {
        seedPrimaryBusiness(ownerPhone = null)
        val owner = (userRepository.createInitialOwner("246810") as UserResult.Success).data
        assertNull(owner.phone)

        val cursor = database.openHelper.writableDatabase.query(
            "SELECT phone, last_login_at FROM users WHERE id = ?",
            arrayOf(owner.id)
        )
        cursor.use {
            assertTrue(it.moveToFirst())
            assertTrue(it.isNull(0))
            assertTrue(it.isNull(1))
        }
    }

    @Test
    fun `A7_phone and display_name are not forced unique`() = runBlocking {
        val business = seedPrimaryBusiness(ownerName = "Budi Santoso", ownerPhone = "081200001111")
        userRepository.createInitialOwner("111111")

        val hashed = pinHasher.hashPin("222222")
        val secondUserSameNameAndPhone = UserEntity(
            id = UUID.randomUUID().toString(),
            businessId = business.id,
            displayName = "Budi Santoso",
            phone = "081200001111",
            pinHash = hashed.pinHash,
            pinSalt = hashed.pinSalt,
            role = UserRole.EMPLOYEE.name,
            status = UserStatus.ACTIVE.name,
            createdAt = 1_735_689_700_000L,
            lastLoginAt = null
        )
        userDao.insert(secondUserSameNameAndPhone)

        assertEquals(2, userDao.countAll())
    }

    // =========================================================================
    // B. Pembuatan Akun OWNER
    // =========================================================================

    @Test
    fun `B1_B2_B3_createInitialOwner succeeds with business ownerName, phone, role OWNER, status ACTIVE, and UUID v4`() = runBlocking {
        val business = seedPrimaryBusiness(
            businessName = "Zamira Wash Pusat",
            ownerName = "Siti Khadijah",
            ownerPhone = "081345678901"
        )

        val result = userRepository.createInitialOwner("852963")
        assertTrue(result is UserResult.Success)
        val owner = (result as UserResult.Success).data

        val parsedId = UUID.fromString(owner.id)
        assertEquals(4, parsedId.version())
        assertEquals(2, parsedId.variant())

        assertEquals(business.id, owner.businessId)
        assertEquals("Siti Khadijah", owner.displayName)
        assertEquals("081345678901", owner.phone)
        assertEquals(UserRole.OWNER, owner.role)
        assertEquals(UserStatus.ACTIVE, owner.status)
        assertEquals(clockMillis.get(), owner.createdAt)
        assertNull(owner.lastLoginAt)

        // Business profile must remain unchanged
        val businessAfter = (businessRepository.getPrimaryBusiness() as BusinessResult.Success).data
        assertEquals(business, businessAfter)
    }

    @Test
    fun `B4_createInitialOwner returns PrimaryBusinessNotFound when no primary business exists`() = runBlocking {
        val result = userRepository.createInitialOwner("123456")
        assertEquals(UserResult.PrimaryBusinessNotFound, result)
        assertEquals(0, userDao.countAll())
    }

    @Test
    fun `B5_repeated createInitialOwner does not create duplicate OWNER`() = runBlocking {
        val business = seedPrimaryBusiness()
        val first = userRepository.createInitialOwner("123456")
        assertTrue(first is UserResult.Success)

        val second = userRepository.createInitialOwner("654321")
        assertEquals(UserResult.OwnerAlreadyExists, second)
        assertEquals(1, userDao.countUsersByRole(business.id, UserRole.OWNER.name))
    }

    @Test
    fun `B6_concurrent createInitialOwner across distinct repository instances creates at most one OWNER`() = runBlocking {
        repeat(5) { iteration ->
            val tempDbFile = File(context.cacheDir, "test_owner_conc_${iteration}_${UUID.randomUUID()}.db")
            val dbWalFile = File("${tempDbFile.absolutePath}-wal")
            val dbShmFile = File("${tempDbFile.absolutePath}-shm")

            val sharedDb = Room.databaseBuilder(
                context,
                AppDatabase::class.java,
                tempDbFile.absolutePath
            ).addMigrations(AppDatabase.MIGRATION_1_2).build()

            try {
                val bizRepo = BusinessRepositoryImpl(
                    businessDao = sharedDb.businessDao(),
                    ioDispatcher = Dispatchers.IO,
                    databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
                )
                val business = (bizRepo.createPrimaryBusiness(
                    CreateBusinessInput(
                        businessName = "Zamira Wash $iteration",
                        ownerName = "Owner $iteration"
                    )
                ) as BusinessResult.Success).data

                val testFastHasher = PinHasher.createForTesting(
                    defaultIterations = 10_000,
                    minAllowedIterations = 10_000
                )
                val userRepoA = UserRepositoryImpl(
                    userDao = sharedDb.userDao(),
                    databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                    pinHasher = testFastHasher,
                    ioDispatcher = Dispatchers.IO
                )
                val userRepoB = UserRepositoryImpl(
                    userDao = sharedDb.userDao(),
                    databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                    pinHasher = testFastHasher,
                    ioDispatcher = Dispatchers.IO
                )

                val gate = CompletableDeferred<Unit>()
                val callA = async(Dispatchers.IO) {
                    gate.await()
                    userRepoA.createInitialOwner("112233")
                }
                val callB = async(Dispatchers.IO) {
                    gate.await()
                    userRepoB.createInitialOwner("445566")
                }
                gate.complete(Unit)

                val results = awaitAll(callA, callB)
                val created = results.filterIsInstance<UserResult.Success<*>>()
                val alreadyExists = results.filter { it === UserResult.OwnerAlreadyExists }

                assertEquals(1, created.size)
                assertEquals(1, alreadyExists.size)
                assertEquals(1, sharedDb.userDao().countUsersByRoleAndStatus(business.id, UserRole.OWNER.name, UserStatus.ACTIVE.name))
            } finally {
                sharedDb.close()
                tempDbFile.delete()
                dbWalFile.delete()
                dbShmFile.delete()
            }
        }
    }

    @Test
    fun `B7_failure leaves no partial data`() = runBlocking {
        seedPrimaryBusiness()
        val invalidResult = userRepository.createInitialOwner("12ab56")
        assertTrue(invalidResult is UserResult.ValidationError)
        assertEquals(0, userDao.countAll())
    }

    // =========================================================================
    // C. Keamanan PIN
    // =========================================================================

    @Test
    fun `C1_to_C4_pin format validation enforces exact 6 ASCII digits`() = runBlocking {
        seedPrimaryBusiness()

        // Rejected formats
        val invalidPins = listOf(
            "",
            "12345",       // < 6
            "1234567",     // > 6
            "12a456",      // letters
            "12 456",      // space
            "12-456",      // symbol
            "12345!",      // symbol
            "١٢٣٤٥٦"       // non-ASCII Arabic-Indic digits
        )
        for (badPin in invalidPins) {
            assertFalse(pinHasher.isValidPinFormat(badPin))
            val createResult = userRepository.createInitialOwner(badPin)
            assertTrue("Expected ValidationError for PIN", createResult is UserResult.ValidationError)
            assertEquals(0, userDao.countAll())
        }

        // Accepted 6-digit ASCII PIN
        assertTrue(pinHasher.isValidPinFormat("004209"))
        val validResult = userRepository.createInitialOwner("004209")
        assertTrue(validResult is UserResult.Success)
    }

    @Test
    fun `C5_raw PIN is never stored in pin_hash or pin_salt`() = runBlocking {
        seedPrimaryBusiness()
        val rawPin = "739184"
        val owner = (userRepository.createInitialOwner(rawPin) as UserResult.Success).data

        val entity = userDao.getUserById(owner.id)!!
        assertNotEquals(rawPin, entity.pinHash)
        assertNotEquals(rawPin, entity.pinSalt)
        assertFalse(entity.pinHash.contains(rawPin))
        assertFalse(entity.pinSalt.contains(rawPin))
        assertTrue(entity.pinHash.startsWith("pbkdf2-sha256\$v1\$${PinHasher.DEFAULT_ITERATIONS}\$"))
    }

    @Test
    fun `C6_C7_two users with same PIN receive distinct random salts and distinct hashes`() {
        val hashed1 = pinHasher.hashPin("123456")
        val hashed2 = pinHasher.hashPin("123456")

        assertNotEquals(hashed1.pinSalt, hashed2.pinSalt)
        assertNotEquals(hashed1.pinHash, hashed2.pinHash)

        assertEquals(PinHashVerificationOutcome.Match, pinHasher.verifyPin("123456", hashed1.pinHash, hashed1.pinSalt))
        assertEquals(PinHashVerificationOutcome.Match, pinHasher.verifyPin("123456", hashed2.pinHash, hashed2.pinSalt))
    }

    @Test
    fun `C8_C9_verifyUserPin accepts correct PIN and rejects wrong PIN without mutating lastLoginAt`() = runBlocking {
        seedPrimaryBusiness()
        val owner = (userRepository.createInitialOwner("482910") as UserResult.Success).data

        val ok = userRepository.verifyUserPin(owner.id, "482910")
        assertTrue(ok is PinVerificationResult.Verified)
        assertEquals(owner, (ok as PinVerificationResult.Verified).user)

        val wrong = userRepository.verifyUserPin(owner.id, "482911")
        assertEquals(PinVerificationResult.InvalidCredentials, wrong)

        val badFormat = userRepository.verifyUserPin(owner.id, "4829")
        assertEquals(PinVerificationResult.InvalidPinFormat, badFormat)

        val missingUser = userRepository.verifyUserPin(UUID.randomUUID().toString(), "482910")
        assertEquals(PinVerificationResult.UserNotFound, missingUser)

        // Ensure verification does not mutate last_login_at
        assertNull(userDao.getUserById(owner.id)?.lastLoginAt)
    }

    @Test
    fun `C10_inactive user cannot pass PIN verification`() = runBlocking {
        val business = seedPrimaryBusiness()
        val hashed = pinHasher.hashPin("556677")
        val inactiveUser = UserEntity(
            id = UUID.randomUUID().toString(),
            businessId = business.id,
            displayName = "Staf Nonaktif",
            phone = null,
            pinHash = hashed.pinHash,
            pinSalt = hashed.pinSalt,
            role = UserRole.EMPLOYEE.name,
            status = UserStatus.INACTIVE.name,
            createdAt = 1_735_689_600_000L,
            lastLoginAt = null
        )
        userDao.insert(inactiveUser)

        val result = userRepository.verifyUserPin(inactiveUser.id, "556677")
        assertEquals(PinVerificationResult.UserInactive, result)
    }

    @Test
    fun `C11_unrecognized hash format, unsupported version, corrupt salt, wrong key size, and out-of-bounds iterations fail safely`() = runBlocking {
        val business = seedPrimaryBusiness()
        val validHashed = pinHasher.hashPin("123456")
        val shortDerivedBase64 = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(16) { 7 })
        val shortSaltBase64 = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(8) { 3 })

        val invalidEntries = listOf(
            "123456" to validHashed.pinSalt,
            "sha256\$v1\$600000\$${validHashed.pinHash.substringAfterLast('$')}" to validHashed.pinSalt,
            "pbkdf2-sha256\$v2\$600000\$${validHashed.pinHash.substringAfterLast('$')}" to validHashed.pinSalt,
            "pbkdf2-sha256\$v1\$0\$${validHashed.pinHash.substringAfterLast('$')}" to validHashed.pinSalt,
            "pbkdf2-sha256\$v1\$-100\$${validHashed.pinHash.substringAfterLast('$')}" to validHashed.pinSalt,
            "pbkdf2-sha256\$v1\$${PinHasher.MAX_ALLOWED_ITERATIONS + 1}\$${validHashed.pinHash.substringAfterLast('$')}" to validHashed.pinSalt,
            "pbkdf2-sha256\$v1\$notanumber\$abcdef" to validHashed.pinSalt,
            "pbkdf2-sha256\$v1\$600000\$!!!notbase64!!!" to validHashed.pinSalt,
            "pbkdf2-sha256\$v1\$600000\$$shortDerivedBase64" to validHashed.pinSalt,
            validHashed.pinHash to "!!!invalid-salt!!!",
            validHashed.pinHash to shortSaltBase64,
            validHashed.pinHash to ""
        )

        invalidEntries.forEachIndexed { idx, (badHash, badSalt) ->
            val userId = UUID.randomUUID().toString()
            userDao.insert(
                UserEntity(
                    id = userId,
                    businessId = business.id,
                    displayName = "Malformed $idx",
                    phone = null,
                    pinHash = badHash,
                    pinSalt = badSalt,
                    role = UserRole.EMPLOYEE.name,
                    status = UserStatus.ACTIVE.name,
                    createdAt = 1_735_689_600_000L + idx,
                    lastLoginAt = null
                )
            )

            val result = userRepository.verifyUserPin(userId, "123456")
            assertEquals("Expected UnrecognizedHashFormat for entry $idx", PinVerificationResult.UnrecognizedHashFormat, result)
        }
    }

    @Test
    fun `C11b_legacy hash below production minimum verifies PIN cryptographically and requires upgrade only on correct PIN`() = runBlocking {
        val business = seedPrimaryBusiness()
        val legacyHasher = PinHasher.createForTesting(
            defaultIterations = 120_000,
            minAllowedIterations = 120_000
        )
        val legacyHashed = legacyHasher.hashPin("123456")

        // Direct PinHasher verification against production policy:
        // Wrong PIN -> Mismatch; Right PIN -> ReauthenticationUpgradeRequired (never Match)
        assertEquals(
            PinHashVerificationOutcome.Mismatch,
            pinHasher.verifyPin("654321", legacyHashed.pinHash, legacyHashed.pinSalt)
        )
        assertEquals(
            PinHashVerificationOutcome.ReauthenticationUpgradeRequired,
            pinHasher.verifyPin("123456", legacyHashed.pinHash, legacyHashed.pinSalt)
        )

        val legacyUserId = UUID.randomUUID().toString()
        val legacyEntity = UserEntity(
            id = legacyUserId,
            businessId = business.id,
            displayName = "Owner Legacy Hash",
            phone = "081234567890",
            pinHash = legacyHashed.pinHash,
            pinSalt = legacyHashed.pinSalt,
            role = UserRole.OWNER.name,
            status = UserStatus.ACTIVE.name,
            createdAt = 1_735_689_600_000L,
            lastLoginAt = null
        )
        userDao.insert(legacyEntity)

        // Wrong PIN via repository must fail as InvalidCredentials and keep row untouched
        val wrongResult = userRepository.verifyUserPin(legacyUserId, "000000")
        assertEquals(PinVerificationResult.InvalidCredentials, wrongResult)
        assertEquals(legacyEntity, userDao.getUserById(legacyUserId))

        // Correct PIN via repository must yield ReauthenticationUpgradeRequired and keep row untouched
        val correctResult = userRepository.verifyUserPin(legacyUserId, "123456")
        assertEquals(PinVerificationResult.ReauthenticationUpgradeRequired, correctResult)
        assertEquals(legacyEntity, userDao.getUserById(legacyUserId))
    }

    @Test
    fun `C11c_production hash verifies Match for right PIN and Mismatch for wrong PIN`() {
        val prodHashed = pinHasher.hashPin("741852")
        assertTrue(prodHashed.pinHash.startsWith("pbkdf2-sha256\$v1\$${PinHasher.MIN_ALLOWED_ITERATIONS}\$"))
        assertEquals(
            PinHashVerificationOutcome.Match,
            pinHasher.verifyPin("741852", prodHashed.pinHash, prodHashed.pinSalt)
        )
        assertEquals(
            PinHashVerificationOutcome.Mismatch,
            pinHasher.verifyPin("741853", prodHashed.pinHash, prodHashed.pinSalt)
        )
    }

    @Test
    fun `C12_PIN and derived key never appear in logs or domain string representation`() = runBlocking {
        ShadowLog.clear()
        seedPrimaryBusiness()
        val secretPin = "908172"
        val owner = (userRepository.createInitialOwner(secretPin) as UserResult.Success).data
        val entity = userDao.getUserById(owner.id)!!

        userRepository.verifyUserPin(owner.id, secretPin)
        userRepository.verifyUserPin(owner.id, "000000")
        userRepository.createInitialOwner("12ab")

        val logs = ShadowLog.getLogs().joinToString("\n") { "${it.tag}:${it.msg}" }
        assertFalse(logs.contains(secretPin))
        assertFalse(logs.contains(entity.pinHash))
        assertFalse(logs.contains(entity.pinSalt))

        val domainString = owner.toString()
        assertFalse(domainString.contains(secretPin))
        assertFalse(domainString.contains(entity.pinHash))
        assertFalse(domainString.contains(entity.pinSalt))
    }

    @Test
    fun `C13_production PinHasher enforces strong defaults and exposes no public weak-parameter override`() {
        assertTrue(PinHasher.DEFAULT_ITERATIONS >= 600_000)
        assertTrue(PinHasher.MIN_ALLOWED_ITERATIONS >= 600_000)
        assertEquals(PinHasher.DEFAULT_ITERATIONS, PinHasher.MIN_ALLOWED_ITERATIONS)

        val publicConstructors = PinHasher::class.java.constructors.filter { !it.isSynthetic }
        assertTrue(publicConstructors.isNotEmpty())
        assertTrue(
            publicConstructors.none { ctor ->
                ctor.parameterTypes.any { it == Int::class.javaPrimitiveType || it == Int::class.java }
            }
        )

        val app = context as ZamiraWashApplication
        val prodHashed = app.appContainer.pinHasher.hashPin("135790")
        assertTrue(prodHashed.pinHash.startsWith("pbkdf2-sha256\$v1\$600000\$"))
        assertNotNull(app.appContainer.userRepository)
    }

    @Test
    fun `B_activeOwnerInvariant allows creating active owner when only inactive owner exists and preserves both across reopen`() = runBlocking {
        val tempDbFile = File(context.cacheDir, "test_inactive_owner_${UUID.randomUUID()}.db")
        val dbWalFile = File("${tempDbFile.absolutePath}-wal")
        val dbShmFile = File("${tempDbFile.absolutePath}-shm")

        val dbFirst = Room.databaseBuilder(
            context,
            AppDatabase::class.java,
            tempDbFile.absolutePath
        ).addMigrations(AppDatabase.MIGRATION_1_2).build()

        try {
            val fastHasher = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000)
            val bizRepo = BusinessRepositoryImpl(
                businessDao = dbFirst.businessDao(),
                ioDispatcher = Dispatchers.IO,
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            )
            val business = (bizRepo.createPrimaryBusiness(
                CreateBusinessInput(
                    businessName = "Zamira Wash",
                    ownerName = "Pemilik Baru",
                    ownerPhone = "081200009999"
                )
            ) as BusinessResult.Success).data

            val hashedInactive = fastHasher.hashPin("111111")
            val inactiveOwner = UserEntity(
                id = UUID.randomUUID().toString(),
                businessId = business.id,
                displayName = "Pemilik Lama Nonaktif",
                phone = "081100001111",
                pinHash = hashedInactive.pinHash,
                pinSalt = hashedInactive.pinSalt,
                role = UserRole.OWNER.name,
                status = UserStatus.INACTIVE.name,
                createdAt = 1_735_689_500_000L,
                lastLoginAt = null
            )
            dbFirst.userDao().insert(inactiveOwner)

            val repoA = UserRepositoryImpl(
                userDao = dbFirst.userDao(),
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                pinHasher = fastHasher,
                ioDispatcher = Dispatchers.IO
            )
            val repoB = UserRepositoryImpl(
                userDao = dbFirst.userDao(),
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                pinHasher = fastHasher,
                ioDispatcher = Dispatchers.IO
            )

            val gate = CompletableDeferred<Unit>()
            val callA = async(Dispatchers.IO) {
                gate.await()
                repoA.createInitialOwner("222222")
            }
            val callB = async(Dispatchers.IO) {
                gate.await()
                repoB.createInitialOwner("333333")
            }
            gate.complete(Unit)

            val results = awaitAll(callA, callB)
            val createdList = results.filterIsInstance<UserResult.Success<com.nizamkhadijah.laundrymanagement.domain.model.User>>()
            val alreadyExistsList = results.filter { it === UserResult.OwnerAlreadyExists }

            assertEquals(1, createdList.size)
            assertEquals(1, alreadyExistsList.size)
            val newActiveOwner = createdList.single().data
            assertEquals(UserRole.OWNER, newActiveOwner.role)
            assertEquals(UserStatus.ACTIVE, newActiveOwner.status)

            // Subsequent attempt while ACTIVE owner exists is rejected without changing existing ACTIVE owner
            val thirdAttempt = repoA.createInitialOwner("444444")
            assertEquals(UserResult.OwnerAlreadyExists, thirdAttempt)

            dbFirst.close()

            // Reopen database and verify both INACTIVE historical owner and new ACTIVE owner remain intact
            val dbReopened = Room.databaseBuilder(
                context,
                AppDatabase::class.java,
                tempDbFile.absolutePath
            ).addMigrations(AppDatabase.MIGRATION_1_2).build()

            try {
                val repoReopened = UserRepositoryImpl(
                    userDao = dbReopened.userDao(),
                    databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                    pinHasher = fastHasher,
                    ioDispatcher = Dispatchers.IO
                )
                assertEquals(2, dbReopened.userDao().countAll())
                assertEquals(1, dbReopened.userDao().countUsersByRoleAndStatus(business.id, UserRole.OWNER.name, UserStatus.ACTIVE.name))
                assertEquals(1, dbReopened.userDao().countUsersByRoleAndStatus(business.id, UserRole.OWNER.name, UserStatus.INACTIVE.name))
                assertEquals(inactiveOwner, dbReopened.userDao().getUserById(inactiveOwner.id))
                assertEquals(newActiveOwner, (repoReopened.getPrimaryBusinessOwner() as UserResult.Success).data)
            } finally {
                dbReopened.close()
            }
        } finally {
            tempDbFile.delete()
            dbWalFile.delete()
            dbShmFile.delete()
        }
    }
}
