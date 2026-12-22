package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.RegisteredDeviceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserPermissionEntity
import com.nizamkhadijah.laundrymanagement.domain.catalog.ServicePricingCalculator
import com.nizamkhadijah.laundrymanagement.domain.customer.CustomerNormalizer
import com.nizamkhadijah.laundrymanagement.domain.customer.CustomerPreferenceValidator
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.AuditEntityType
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CatalogDeleteResult
import com.nizamkhadijah.laundrymanagement.domain.model.CatalogStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerDetailResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerFollowUpMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerFollowUpStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerFollowUpType
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerNoteMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerNoteStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerNoteType
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerPageResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerPreferenceDeleteResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerPreferenceMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerPreferenceValueType
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerStatusFilter
import com.nizamkhadijah.laundrymanagement.domain.model.DuplicateMatchReason
import com.nizamkhadijah.laundrymanagement.domain.model.FeeApplicabilityScope
import com.nizamkhadijah.laundrymanagement.domain.model.FeeApplicationMode
import com.nizamkhadijah.laundrymanagement.domain.model.FeeCalculationType
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.model.RegistrationStatus
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceAdditionalFee
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceAdditionalFeeMutationResult
import com.nizamkhadijah.laundrymanagement.domain.catalog.FixedServiceCategory
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceCatalogQueryResult
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceItem
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.ServicePricingMode
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceUnitCode
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceVariant
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceVariantMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.model.VariantAdjustmentType
import com.nizamkhadijah.laundrymanagement.domain.model.VariantPricingMode
import com.nizamkhadijah.laundrymanagement.domain.model.WeightRoundingMode
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DomainBDomainLogicAndRepositoryTest {

    private fun deleteDbFiles(context: Context, dbName: String) {
        val dbFile = context.getDatabasePath(dbName)
        dbFile.delete()
        File("${dbFile.absolutePath}-wal").delete()
        File("${dbFile.absolutePath}-shm").delete()
    }

    private suspend fun seedBusinessAndStaff(
        db: AppDatabase,
        businessId: String,
        ownerId: String,
        employeeId: String,
        employeePermissions: Set<PermissionCode>
    ) {
        val fastHasher = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000)
        val hash = fastHasher.hashPin("123456")

        db.businessDao().insert(
            BusinessEntity(
                id = businessId,
                centralBusinessId = null,
                businessName = "Zamira Wash Test",
                ownerName = "Nizam",
                ownerPhone = "08123456789",
                businessAddress = "Jl. Uji Coba",
                businessStatus = BusinessStatus.ACTIVE.name,
                registrationStatus = RegistrationStatus.LOCAL_ONLY.name,
                identityVerifiedAt = null,
                businessTimezone = "Asia/Jakarta",
                createdAt = 1000L,
                updatedAt = 1000L
            )
        )
        db.userDao().insert(
            UserEntity(
                id = ownerId,
                businessId = businessId,
                displayName = "Nizam Owner",
                phone = "08123456789",
                pinHash = hash.pinHash,
                pinSalt = hash.pinSalt,
                role = UserRole.OWNER.name,
                status = UserStatus.ACTIVE.name,
                createdAt = 1000L,
                lastLoginAt = null,
                mustChangePin = 0
            )
        )
        db.userDao().insert(
            UserEntity(
                id = employeeId,
                businessId = businessId,
                displayName = "Kasir Siti",
                phone = "08129998888",
                pinHash = hash.pinHash,
                pinSalt = hash.pinSalt,
                role = UserRole.EMPLOYEE.name,
                status = UserStatus.ACTIVE.name,
                createdAt = 1000L,
                lastLoginAt = null,
                mustChangePin = 0
            )
        )
        employeePermissions.forEach { perm ->
            db.userPermissionDao().upsertPermissionAtomically(
                id = UUID.randomUUID().toString(),
                businessId = businessId,
                userId = employeeId,
                permissionCode = perm.name,
                isAllowed = 1,
                nowUtcMillis = 1000L
            )
        }
        db.registeredDeviceDao().insert(
            RegisteredDeviceEntity(
                id = "dev-$businessId",
                businessId = businessId,
                deviceName = "Tablet Utama",
                deviceType = "TABLET",
                appInstallationId = "inst-$businessId",
                centralDeviceId = null,
                isPrimary = 1,
                status = "ACTIVE",
                registeredAt = 1000L,
                lastSeenAt = 1000L
            )
        )
    }

    @Test
    fun `CustomerNormalizer enforces DEC-097 NFKC, whitespace folding, diacritics, and phone rules without guessing country code`() {
        assertEquals("budi santoso", CustomerNormalizer.normalizeName("  \uFF22udi\t\t \u00A0Santoso  "))
        assertEquals("café & laundry!", CustomerNormalizer.normalizeName("Café  &  LAUNDRY!"))

        val phone1 = CustomerNormalizer.normalizePhone("  +62 (0812) - 3456.7890 ") as CustomerNormalizer.PhoneNormalizationResult.Valid
        assertEquals("+62081234567890", phone1.normalizedPhone)
        assertEquals("+62 (0812) - 3456.7890", phone1.displayPhone)

        // Local 08xx stays 08xx without inferring +62
        val phone2 = CustomerNormalizer.normalizePhone("0812-3456") as CustomerNormalizer.PhoneNormalizationResult.Valid
        assertEquals("08123456", phone2.normalizedPhone)

        // Fullwidth & Arabic-Indic digits normalize to ASCII digits
        val phoneUnicode = CustomerNormalizer.normalizePhone("\uFF10\uFF18\u0661\u0662-345") as CustomerNormalizer.PhoneNormalizationResult.Valid
        assertEquals("0812345", phoneUnicode.normalizedPhone)

        // Blank/null phone becomes (null, null)
        val blank = CustomerNormalizer.normalizePhone("   ") as CustomerNormalizer.PhoneNormalizationResult.Valid
        assertNull(blank.displayPhone)
        assertNull(blank.normalizedPhone)

        // Invalid `+` placement and alphabetic characters rejected
        assertTrue(CustomerNormalizer.normalizePhone("0812+345") is CustomerNormalizer.PhoneNormalizationResult.Invalid)
        assertTrue(CustomerNormalizer.normalizePhone("0812abc") is CustomerNormalizer.PhoneNormalizationResult.Invalid)
        assertTrue(CustomerNormalizer.normalizePhone("+") is CustomerNormalizer.PhoneNormalizationResult.Invalid)
    }

    @Test
    fun `CustomerPreferenceValidator canonicalizes JSON without SQLite JSON1 and enforces 4096 UTF-8 byte cap`() {
        val strOk = CustomerPreferenceValidator.validateAndCanonicalize("detergen", "  Tanpa pewangi  ", CustomerPreferenceValueType.STRING)
        assertTrue(strOk is CustomerPreferenceValidator.ValidationResult.Valid)
        assertEquals("Tanpa pewangi", (strOk as CustomerPreferenceValidator.ValidationResult.Valid).canonicalValue)

        val intOk = CustomerPreferenceValidator.validateAndCanonicalize("suhu", " 40 ", CustomerPreferenceValueType.INTEGER)
        assertEquals("40", (intOk as CustomerPreferenceValidator.ValidationResult.Valid).canonicalValue)
        assertTrue(CustomerPreferenceValidator.validateAndCanonicalize("suhu", "40.5", CustomerPreferenceValueType.INTEGER) is CustomerPreferenceValidator.ValidationResult.Invalid)

        val boolOk = CustomerPreferenceValidator.validateAndCanonicalize("lipat", "TRUE", CustomerPreferenceValueType.BOOLEAN)
        assertEquals("true", (boolOk as CustomerPreferenceValidator.ValidationResult.Valid).canonicalValue)
        assertTrue(CustomerPreferenceValidator.validateAndCanonicalize("lipat", "ya", CustomerPreferenceValueType.BOOLEAN) is CustomerPreferenceValidator.ValidationResult.Invalid)

        val jsonOk = CustomerPreferenceValidator.validateAndCanonicalize(
            "pengiriman",
            " { \"z\": [ 2, 1 ], \"a\": \"pagi\" } ",
            CustomerPreferenceValueType.JSON
        )
        assertTrue(jsonOk is CustomerPreferenceValidator.ValidationResult.Valid)
        assertEquals("{\"a\":\"pagi\",\"z\":[2,1]}", (jsonOk as CustomerPreferenceValidator.ValidationResult.Valid).canonicalValue)
        assertTrue(CustomerPreferenceValidator.validateAndCanonicalize("pengiriman", "123", CustomerPreferenceValueType.JSON) is CustomerPreferenceValidator.ValidationResult.Invalid)

        val exact4096 = CustomerPreferenceValidator.validateAndCanonicalize("p4096", "x".repeat(4096), CustomerPreferenceValueType.STRING)
        assertTrue(exact4096 is CustomerPreferenceValidator.ValidationResult.Valid)
        val over4096 = CustomerPreferenceValidator.validateAndCanonicalize("p4097", "\u00e9".repeat(2049), CustomerPreferenceValueType.STRING)
        assertTrue(over4096 is CustomerPreferenceValidator.ValidationResult.Invalid)
    }

    @Test
    fun `ServicePricingCalculator executes pure 64-bit integer DEC-099 rounding, half-up division, min rules, and non-compounding fees`() {
        // Half-up division
        assertEquals(3L, ServicePricingCalculator.roundHalfUpDiv(5L, 2L))
        assertEquals(2L, ServicePricingCalculator.roundHalfUpDiv(4L, 2L))
        // 64-bit safety beyond 32-bit Int.MAX_VALUE
        assertEquals(5_000_000_000L, ServicePricingCalculator.roundHalfUpDiv(10_000_000_000L, 2L))

        // Weight rounding modes
        assertEquals(2350L, ServicePricingCalculator.applyWeightRounding(2350L, WeightRoundingMode.NONE, null))
        assertEquals(2500L, ServicePricingCalculator.applyWeightRounding(2350L, WeightRoundingMode.UP, 500L))
        assertEquals(2000L, ServicePricingCalculator.applyWeightRounding(2350L, WeightRoundingMode.DOWN, 500L))
        assertEquals(2500L, ServicePricingCalculator.applyWeightRounding(2250L, WeightRoundingMode.NEAREST, 500L))
        assertEquals(2000L, ServicePricingCalculator.applyWeightRounding(2249L, WeightRoundingMode.NEAREST, 500L))

        assertEquals(2350L, ServicePricingCalculator.parseKilogramsInputToGramsOrNull("2,35"))
        assertEquals(2350L, ServicePricingCalculator.parseKilogramsInputToGramsOrNull("2.350"))
        assertNull(ServicePricingCalculator.parseKilogramsInputToGramsOrNull("0"))
        assertNull(ServicePricingCalculator.parseKilogramsInputToGramsOrNull("1.2345"))

        val service = ServiceItem(
            id = "svc-1",
            businessId = "biz-1",
            categoryId = "cat-1",
            serviceCode = "CKG",
            name = "Cuci Kering",
            unitCode = ServiceUnitCode.KG,
            pricingMode = ServicePricingMode.PER_WEIGHT,
            basePrice = 7000L,
            estimatedDurationMinutes = 1440,
            description = null,
            status = CatalogStatus.ACTIVE,
            createdAt = 1L,
            updatedAt = 1L
        )
        val expressVariant = ServiceVariant(
            id = "var-1",
            businessId = "biz-1",
            serviceId = "svc-1",
            variantCode = "EXP",
            name = "Express",
            pricingMode = VariantPricingMode.PRICE_ADJUSTMENT,
            fixedPrice = null,
            adjustmentType = VariantAdjustmentType.PERCENTAGE,
            adjustmentValue = 5000L, // +50% => 10.500/kg
            minimumWeightGrams = 3000L, // min 3 kg
            minimumFee = 35_000L, // min Rp 35.000
            weightRoundingMode = WeightRoundingMode.UP,
            weightRoundingIncrementGrams = 500L,
            estimatedDurationMinutes = 360,
            cutoffTime = "14:00",
            status = CatalogStatus.ACTIVE,
            createdAt = 1L,
            updatedAt = 1L
        )
        val svcPctFee = ServiceAdditionalFee(
            id = "fee-1",
            businessId = "biz-1",
            serviceId = "svc-1",
            feeCode = "HGR",
            name = "Hanger",
            applicabilityScope = FeeApplicabilityScope.SERVICE_ITEM,
            calculationType = FeeCalculationType.FIXED,
            amount = 2000L,
            percentageBasisPoints = null,
            isOptional = true,
            applicationMode = FeeApplicationMode.MANUAL,
            description = null,
            status = CatalogStatus.ACTIVE
        )
        val orderPctFee = ServiceAdditionalFee(
            id = "fee-2",
            businessId = "biz-1",
            serviceId = null,
            feeCode = "TAX",
            name = "Layanan 10%",
            applicabilityScope = FeeApplicabilityScope.ORDER,
            calculationType = FeeCalculationType.PERCENTAGE,
            amount = null,
            percentageBasisPoints = 1000L, // 10% of lineSubtotal (non-compounding!)
            isOptional = false,
            applicationMode = FeeApplicationMode.AUTOMATIC,
            description = null,
            status = CatalogStatus.ACTIVE
        )

        val breakdown = ServicePricingCalculator.calculatePreview(
            ServicePricingCalculator.PricePreviewInput(
                service = service,
                variant = expressVariant,
                quantity = 1L,
                actualWeightGrams = 2350L,
                selectedServiceFees = listOf(svcPctFee),
                selectedOrderFees = listOf(orderPctFee)
            )
        )

        assertEquals(10_500L, breakdown.effectiveUnitPrice)
        assertEquals(2500L, breakdown.roundedWeightGrams)
        assertEquals(3000L, breakdown.billableWeightGrams)
        assertTrue(breakdown.minimumWeightApplied)
        assertEquals(31_500L, breakdown.rawLineAmount)
        assertTrue(breakdown.minimumFeeApplied)
        assertEquals(35_000L, breakdown.lineSubtotalAfterVariant)
        assertEquals(2000L, breakdown.serviceFeesTotal)
        // Non-compounding: 10% of 35_000 (not 37_000) = 3500
        assertEquals(3500L, breakdown.orderFeesTotal)
        assertEquals(40_500L, breakdown.finalTotal)
    }

    @Test
    fun `CustomerRepositoryImpl implements numbering, pagination, advisory duplicates, OWNER credit limit with A6 audit, CRM lifecycle, and permission gating`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "cust_repo_${UUID.randomUUID()}.db"
        val bizA = "biz-a"
        val bizB = "biz-b"
        val ownerA = "own-a"
        val empA = "emp-a"
        val ownerB = "own-b"
        val clock = AtomicLong(1_735_700_000_000L)

        try {
            val db1 = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
                .addCallback(AppDatabase.constraintCallback)
                .build()
            try {
                seedBusinessAndStaff(db1, bizA, ownerA, empA, emptySet())
                seedBusinessAndStaff(db1, bizB, ownerB, "emp-b", emptySet())

                val sessionStore = ProcessAuthSessionStore()
                sessionStore.markAuthenticated(bizA, ownerA, role = UserRole.OWNER, userSessionId = "sess-1")
                val repo = CustomerRepositoryImpl(
                    database = db1,
                    sessionStore = sessionStore,
                    databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                    utcTimeProvider = { clock.addAndGet(1000L) }
                )

                // Auto sequential numbering PEL-00001 & PEL-00002, nullable phone
                val c1 = (repo.createCustomer("Budi Santoso", "0812-1111-2222", "Jl. Merdeka", "Catatan awal") as CustomerMutationResult.Success).customer
                assertEquals("PEL-00001", c1.customerNumber)
                assertEquals("budi santoso", c1.normalizedName)
                assertEquals("081211112222", c1.normalizedPhone)
                assertEquals(0L, c1.creditLimitAmount)

                // Duplicate candidate advisory: still succeeds without auto-merge and reports duplicateWarnings
                val c2Res = repo.createCustomer("  BUDI   Santoso ", "0812 1111 2222", null, null) as CustomerMutationResult.Success
                assertEquals("PEL-00002", c2Res.customer.customerNumber)
                assertEquals(1, c2Res.duplicateWarnings.size)
                assertEquals(DuplicateMatchReason.BOTH, c2Res.duplicateWarnings[0].matchReason)

                val c3 = (repo.createCustomer("Siti Aminah", null, null, null, creditLimitAmount = null, creditLimitReason = "VIP langganan") as CustomerMutationResult.Success).customer
                assertEquals("PEL-00003", c3.customerNumber)
                assertNull(c3.phone)
                assertNull(c3.normalizedPhone)
                assertNull(c3.creditLimitAmount)

                // Independent numbering in business B starts at PEL-00001
                sessionStore.markAuthenticated(bizB, ownerB, role = UserRole.OWNER, userSessionId = "sess-b")
                val cBizB = (repo.createCustomer("Andi B", "0813", null, null) as CustomerMutationResult.Success).customer
                assertEquals("PEL-00001", cBizB.customerNumber)

                // Back to business A as OWNER
                sessionStore.markAuthenticated(bizA, ownerA, role = UserRole.OWNER, userSessionId = "sess-1")

                // Pagination & prefix search
                val page0 = (repo.listCustomers(query = "", statusFilter = CustomerStatusFilter.ACTIVE, page = 0, pageSize = 2) as CustomerPageResult.Success).page
                assertEquals(2, page0.items.size)
                assertTrue(page0.hasMore)
                assertEquals(3, page0.totalInBusiness)

                val page1 = (repo.listCustomers(query = "", statusFilter = CustomerStatusFilter.ACTIVE, page = 1, pageSize = 2) as CustomerPageResult.Success).page
                assertEquals(1, page1.items.size)
                assertFalse(page1.hasMore)

                val searchPhone = (repo.listCustomers(query = "081211", statusFilter = CustomerStatusFilter.ACTIVE) as CustomerPageResult.Success).page
                assertEquals(2, searchPhone.items.size)

                // Credit limit requires reason & OWNER
                assertEquals(CustomerMutationResult.ReasonRequired, repo.updateCreditLimit(c1.id, 100_000L, "   "))
                val updatedLimit = (repo.updateCreditLimit(c1.id, 100_000L, "Pelanggan korporat") as CustomerMutationResult.Success).customer
                assertEquals(100_000L, updatedLimit.creditLimitAmount)

                // CRM Notes, Preferences, FollowUps
                val note = (repo.addNote(c1.id, CustomerNoteType.COMPLAINT, "Jangan pakai pemutih") as CustomerNoteMutationResult.Success).note
                assertEquals(CustomerNoteType.COMPLAINT, note.noteType)
                val archivedNote = (repo.archiveNote(note.id) as CustomerNoteMutationResult.Success).note
                assertEquals(CustomerNoteStatus.ARCHIVED, archivedNote.status)

                val pref = (repo.upsertPreference(c1.id, "opsi", "{\"suhu\":30,\"pewangi\":true}", CustomerPreferenceValueType.JSON) as CustomerPreferenceMutationResult.Success).preference
                assertEquals("{\"pewangi\":true,\"suhu\":30}", pref.preferenceValue)

                val fu = (repo.createFollowUp(c1.id, CustomerFollowUpType.PAYMENT, "Tagih invoice", clock.get() + 3600_000L, empA) as CustomerFollowUpMutationResult.Success).followUp
                assertEquals(CustomerFollowUpStatus.PENDING, fu.status)
                val completedFu = (repo.completeFollowUp(fu.id) as CustomerFollowUpMutationResult.Success).followUp
                assertEquals(CustomerFollowUpStatus.COMPLETED, completedFu.status)
                assertEquals(CustomerFollowUpMutationResult.InvalidTransition, repo.cancelFollowUp(fu.id))

                // Archive & reactivate customer
                val archivedCust = (repo.archiveCustomer(c3.id) as CustomerMutationResult.Success).customer
                assertEquals(CustomerStatus.ARCHIVED, archivedCust.status)

                // Verify A6 audit logs recorded for credit limit & customer mutations
                val auditLogs = db1.auditLogDao().getByBusinessId(bizA, 50)
                val limitAudit = auditLogs.firstOrNull {
                    it.action == AuditAction.CUSTOMER_CREDIT_LIMIT_UPDATED && it.entityId == c1.id
                }!!
                assertEquals("Pelanggan korporat", limitAudit.reason)
                assertTrue(limitAudit.beforeData!!.contains("0"))
                assertTrue(limitAudit.afterData!!.contains("100000"))

                // Employee without CUSTOMER_VIEW is denied
                sessionStore.markAuthenticated(bizA, empA, role = UserRole.EMPLOYEE, userSessionId = "sess-emp")
                assertEquals(CustomerPageResult.PermissionDenied, repo.listCustomers())
                assertEquals(CustomerMutationResult.PermissionDenied, repo.createCustomer("X", null, null, null))

                // Grant CUSTOMER_VIEW -> employee can read, write CRM, and create/edit customer, STILL cannot edit credit limit!
                db1.userPermissionDao().upsertPermissionAtomically(
                    id = UUID.randomUUID().toString(),
                    businessId = bizA,
                    userId = empA,
                    permissionCode = PermissionCode.CUSTOMER_VIEW.name,
                    isAllowed = 1,
                    nowUtcMillis = clock.addAndGet(1000L)
                )
                assertTrue(repo.listCustomers() is CustomerPageResult.Success)
                val empDetail = (repo.getCustomerDetail(c1.id) as CustomerDetailResult.Success).detail
                assertFalse(empDetail.canEditCreditLimit)
                assertEquals(
                    CustomerMutationResult.OwnerRequiredForCreditLimit,
                    repo.updateCreditLimit(c1.id, 200_000L, "Coba ubah")
                )

                assertTrue(repo.deletePreference(pref.id) is CustomerPreferenceDeleteResult.Deleted)
            } finally {
                db1.close()
            }

            // Reopen DB to verify disk persistence
            val db2 = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
                .addCallback(AppDatabase.constraintCallback)
                .build()
            try {
                val sessionStore2 = ProcessAuthSessionStore()
                sessionStore2.markAuthenticated(bizA, ownerA, role = UserRole.OWNER, userSessionId = "sess-2")
                val repo2 = CustomerRepositoryImpl(
                    database = db2,
                    sessionStore = sessionStore2,
                    databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
                )
                val reloaded = (repo2.listCustomers(statusFilter = CustomerStatusFilter.ALL) as CustomerPageResult.Success).page
                assertEquals(3, reloaded.totalInBusiness)
                assertEquals(3, reloaded.items.size)
            } finally {
                db2.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }

    @Test
    fun `ServiceCatalogRepositoryImpl enforces SETTINGS_MANAGE permission gating, in-use delete guards, and A6 audits`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "cat_repo_${UUID.randomUUID()}.db"
        val bizA = "biz-cat"
        val ownerA = "own-cat"
        val empA = "emp-cat"
        val clock = AtomicLong(1_735_800_000_000L)

        try {
            val db = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
                .addCallback(AppDatabase.constraintCallback)
                .build()
            try {
                seedBusinessAndStaff(db, bizA, ownerA, empA, emptySet())
                val sessionStore = ProcessAuthSessionStore()
                sessionStore.markAuthenticated(bizA, ownerA, role = UserRole.OWNER, userSessionId = "sess-own")
                val repo = ServiceCatalogRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                    utcTimeProvider = { clock.addAndGet(1000L) }
                )

                val initialSnap = (repo.getCatalogSnapshot() as ServiceCatalogQueryResult.Success).snapshot
                assertEquals(
                    FixedServiceCategory.entries.map { it.displayName },
                    initialSnap.categories.map { it.name }
                )
                val cat = initialSnap.categories.first { it.code == FixedServiceCategory.KILOAN.code }

                val svc = (repo.createService(cat.id, "ckg", "Cuci Kering", ServiceUnitCode.KG, ServicePricingMode.PER_WEIGHT, 7000L, 1440, null) as ServiceMutationResult.Success).service
                assertEquals("CKG", svc.serviceCode)

                val variant = (repo.createVariant(
                    serviceId = svc.id,
                    variantCode = "exp",
                    name = "Express",
                    pricingMode = VariantPricingMode.FIXED_PRICE,
                    fixedPrice = 12_000L,
                    adjustmentType = null,
                    adjustmentValue = null,
                    minimumWeightGrams = 2000L,
                    minimumFee = 20_000L,
                    weightRoundingMode = WeightRoundingMode.UP,
                    weightRoundingIncrementGrams = 500L,
                    estimatedDurationMinutes = 360,
                    cutoffTime = "14:00"
                ) as ServiceVariantMutationResult.Success).variant
                assertEquals("EXP", variant.variantCode)

                // Invalid cutoff rejected before write
                assertTrue(
                    repo.createVariant(
                        svc.id, "bad", "Bad", VariantPricingMode.FIXED_PRICE, 1000L,
                        null, null, null, null, WeightRoundingMode.NONE, null, null, "99:00"
                    ) is ServiceVariantMutationResult.InvalidInput
                )

                val fee = (repo.createAdditionalFee(
                    serviceId = null,
                    feeCode = "ANT",
                    name = "Antar Jemput",
                    applicabilityScope = FeeApplicabilityScope.ORDER,
                    calculationType = FeeCalculationType.FIXED,
                    amount = 5000L,
                    percentageBasisPoints = null,
                    isOptional = true,
                    applicationMode = FeeApplicationMode.MANUAL,
                    description = null
                ) as ServiceAdditionalFeeMutationResult.Success).fee
                assertEquals(FeeApplicabilityScope.ORDER, fee.applicabilityScope)

                // Service in use by variant cannot be deleted
                assertTrue(repo.deleteUnusedService(svc.id) is CatalogDeleteResult.InUseBlocked)

                // Employee without SETTINGS_MANAGE can READ catalog (canManageCatalog = false), writes are PermissionDenied
                sessionStore.markAuthenticated(bizA, empA, role = UserRole.EMPLOYEE, userSessionId = "sess-emp")
                val empSnap = (repo.getCatalogSnapshot() as ServiceCatalogQueryResult.Success).snapshot
                assertFalse(empSnap.canManageCatalog)
                assertEquals(1, empSnap.services.size)
                assertEquals(
                    ServiceMutationResult.PermissionDenied,
                    repo.createService(cat.id, "sat", "Satuan", ServiceUnitCode.PCS, ServicePricingMode.PER_UNIT, 5000L, null, null)
                )
                assertEquals(CatalogDeleteResult.PermissionDenied, repo.deleteUnusedVariant(variant.id))

                // Grant SETTINGS_MANAGE -> employee can manage catalog
                db.userPermissionDao().upsertPermissionAtomically(
                    id = UUID.randomUUID().toString(),
                    businessId = bizA,
                    userId = empA,
                    permissionCode = PermissionCode.SETTINGS_MANAGE.name,
                    isAllowed = 1,
                    nowUtcMillis = clock.addAndGet(1000L)
                )
                assertTrue((repo.getCatalogSnapshot() as ServiceCatalogQueryResult.Success).snapshot.canManageCatalog)

                // Simulate an order referencing variant -> deleting variant must be InUseBlocked!
                sessionStore.markAuthenticated(bizA, ownerA, role = UserRole.OWNER, userSessionId = "sess-own")
                val sqlite = db.openHelper.writableDatabase
                sqlite.execSQL(
                    "INSERT INTO customers (id, business_id, customer_number, name, normalized_name, phone, normalized_phone, address, notes, status, credit_limit_amount, created_at, updated_at) VALUES ('cust-ref', ?, 'PEL-00001', 'Ref', 'ref', NULL, NULL, NULL, NULL, 'ACTIVE', 0, 1000, 1000)",
                    arrayOf(bizA)
                )
                val payloadHex = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
                sqlite.execSQL(
                    "INSERT INTO orders (id, business_id, customer_id, order_number, idempotency_key, payload_hash, order_status, payment_status, subtotal, discount_total, additional_fee_total, grand_total, estimated_completion_at, actual_completed_at, handed_over_at, notes, created_by_user_id, created_at, updated_at) VALUES ('ord-ref', ?, 'cust-ref', 'ORD-1', 'k1', ?, 'RECEIVED', 'UNPAID', 24000, 0, 0, 24000, NULL, NULL, NULL, NULL, ?, 1000, 1000)",
                    arrayOf(bizA, payloadHex, ownerA)
                )
                sqlite.execSQL(
                    "INSERT INTO order_items (id, business_id, order_id, service_id, service_name_snapshot, service_code_snapshot, unit_code_snapshot, variant_id, variant_name_snapshot, quantity, actual_weight_grams, billable_weight_grams, unit_price, base_price_snapshot, pricing_formula_snapshot, line_subtotal, line_discount, line_additional_fee, line_total, created_at) VALUES ('oi-ref', ?, 'ord-ref', ?, 'Cuci Kering', 'CKG', 'KG', ?, 'Express', 1, 2000, 2000, 12000, 7000, 'FIXED_PRICE', 24000, 0, 0, 24000, 1000)",
                    arrayOf(bizA, svc.id, variant.id)
                )
                assertTrue(repo.deleteUnusedVariant(variant.id) is CatalogDeleteResult.InUseBlocked)

                // Unused fee CAN be deleted, and A6 audit log captures it
                assertEquals(CatalogDeleteResult.Deleted, repo.deleteUnusedAdditionalFee(fee.id))
                val logs = db.auditLogDao().getByBusinessId(bizA, 50)
                assertTrue(
                    logs.any {
                        it.action == AuditAction.SERVICE_ADDITIONAL_FEE_DELETED &&
                            it.entityType == AuditEntityType.SERVICE_ADDITIONAL_FEE &&
                            it.entityId == fee.id
                    }
                )
            } finally {
                db.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }
}
