package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.RegisteredDeviceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerDetailResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerNoteMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerNoteStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerNoteType
import com.nizamkhadijah.laundrymanagement.domain.model.RegistrationStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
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
class CustomerNotePermanentDeleteTest {

    private lateinit var db: AppDatabase
    private lateinit var sessionStore: ProcessAuthSessionStore
    private lateinit var repository: CustomerRepositoryImpl

    private val businessId = "biz-test-1"
    private val ownerId = "owner-test-1"
    private val deviceId = "dev-test-1"

    @Before
    fun setUp() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = context.getDatabasePath("test_customer_note_delete.db")
        dbFile.delete()

        db = Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
            .allowMainThreadQueries()
            .build()

        sessionStore = ProcessAuthSessionStore()
        val clock = AtomicLong(1000L)
        val uuidCounter = AtomicLong(100L)

        repository = CustomerRepositoryImpl(
            database = db,
            sessionStore = sessionStore,
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
            uuidGenerator = { "uuid-${uuidCounter.incrementAndGet()}" },
            utcTimeProvider = { clock.get() }
        )

        // Seed initial business, owner, device
        db.businessDao().insert(
            BusinessEntity(
                id = businessId,
                centralBusinessId = null,
                businessName = "Laundry Maju",
                ownerName = "Owner Test",
                ownerPhone = "081234567890",
                businessAddress = "Jl. Merdeka",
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
                role = UserRole.OWNER.name,
                status = UserStatus.ACTIVE.name,
                displayName = "Owner Test",
                phone = "081234567890",
                pinHash = "hash",
                pinSalt = "salt",
                mustChangePin = 0,
                createdAt = 1000L,
                lastLoginAt = null
            )
        )
        db.registeredDeviceDao().insertSync(
            RegisteredDeviceEntity(
                id = deviceId,
                businessId = businessId,
                deviceName = "POS Terminal",
                deviceType = "POS",
                appInstallationId = "inst-1",
                centralDeviceId = null,
                status = "ACTIVE",
                isPrimary = 1,
                registeredAt = 1000L,
                lastSeenAt = 1000L
            )
        )

        sessionStore.markAuthenticated(
            businessId = businessId,
            userId = ownerId,
            role = UserRole.OWNER,
            deviceId = deviceId,
            userSessionId = null
        )
    }

    @After
    fun tearDown() {
        if (::db.isInitialized) {
            db.close()
        }
    }

    @Test
    fun testPermanentDeleteNoteAndAuditLogging() = runBlocking {
        // 1. Create a customer
        val custResult = repository.createCustomer(
            name = "Budi Pelanggan",
            phone = "08111122233",
            address = "Jl. Merdeka",
            notes = null
        )
        assertTrue(custResult is CustomerMutationResult.Success)
        val customer = (custResult as CustomerMutationResult.Success).customer

        // 2. Add a note
        val addResult = repository.addNote(
            customerId = customer.id,
            noteType = CustomerNoteType.COMPLAINT,
            content = "Pakaian luntur saat dicuci"
        )
        assertTrue(addResult is CustomerNoteMutationResult.Success)
        val note = (addResult as CustomerNoteMutationResult.Success).note

        // Verify note exists in database
        val noteEntityBefore = db.customerNoteDao().getByIdSync(businessId, note.id)
        assertNotNull(noteEntityBefore)
        assertEquals(CustomerNoteStatus.ACTIVE.name, noteEntityBefore?.status)

        // 3. Delete note permanently
        val deleteResult = repository.deleteNote(note.id)
        assertTrue(deleteResult is CustomerNoteMutationResult.Success)

        // 4. Verify record is completely removed from customer_notes table
        val noteEntityAfter = db.customerNoteDao().getByIdSync(businessId, note.id)
        assertNull(noteEntityAfter)

        // 5. Verify audit log was recorded with CUSTOMER_NOTE_DELETED and full snapshot
        val auditLogs = db.auditLogDao().getByBusinessId(businessId, 10)
        val deleteAudit = auditLogs.firstOrNull { it.action == AuditAction.CUSTOMER_NOTE_DELETED }
        assertNotNull(deleteAudit)
        assertEquals(note.id, deleteAudit?.entityId)
        assertNotNull(deleteAudit?.beforeData)
        assertNull(deleteAudit?.afterData)
        assertTrue(deleteAudit?.beforeData?.contains("Pakaian luntur") == true)
        assertTrue(deleteAudit?.beforeData?.contains(customer.id) == true)

        // 6. Verify customer detail list no longer contains the deleted note
        val detailResult = repository.getCustomerDetail(customer.id)
        assertTrue(detailResult is CustomerDetailResult.Success)
        val detail = (detailResult as CustomerDetailResult.Success).detail
        assertTrue(detail.notes.isEmpty())
    }

    @Test
    fun testArchiveAndPermanentDeleteAreDistinct() = runBlocking {
        val custResult = repository.createCustomer("Siti", "08222233344", null, null)
        val customer = (custResult as CustomerMutationResult.Success).customer

        val noteResult = repository.addNote(
            customerId = customer.id,
            noteType = CustomerNoteType.GENERAL,
            content = "Catatan biasa"
        )
        val note = (noteResult as CustomerNoteMutationResult.Success).note

        // Archive note
        val archiveResult = repository.archiveNote(note.id)
        assertTrue(archiveResult is CustomerNoteMutationResult.Success)

        val archivedEntity = db.customerNoteDao().getByIdSync(businessId, note.id)
        assertNotNull(archivedEntity)
        assertEquals(CustomerNoteStatus.ARCHIVED.name, archivedEntity?.status)

        // Now delete it permanently
        val deleteResult = repository.deleteNote(note.id)
        assertTrue(deleteResult is CustomerNoteMutationResult.Success)

        assertNull(db.customerNoteDao().getByIdSync(businessId, note.id))
    }

    @Test
    fun testDeleteNonExistentNoteReturnsNotFound() = runBlocking {
        val deleteResult = repository.deleteNote("non-existent-note-id")
        assertEquals(CustomerNoteMutationResult.NotFound, deleteResult)
    }
}
