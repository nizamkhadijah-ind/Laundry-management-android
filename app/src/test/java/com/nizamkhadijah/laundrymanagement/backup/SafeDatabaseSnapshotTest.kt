package com.nizamkhadijah.laundrymanagement.backup

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.backup.SafeDatabaseSnapshotter
import com.nizamkhadijah.laundrymanagement.data.backup.WalCheckpointResult
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMaintenanceInProgressException
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMaintenancePhase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMaintenanceTimeoutException
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.data.repository.BusinessRepositoryImpl
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupExecutionException
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupFailureReason
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.RegistrationStatus
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SafeDatabaseSnapshotTest {

    private lateinit var context: Context
    private val tempFiles = mutableListOf<File>()
    private val openDatabases = mutableListOf<AppDatabase>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        openDatabases.forEach { db ->
            if (db.isOpen) db.close()
        }
        openDatabases.clear()
        tempFiles.forEach { file ->
            file.delete()
            File("${file.path}-wal").delete()
            File("${file.path}-shm").delete()
            File("${file.path}-journal").delete()
            if (file.isDirectory) file.deleteRecursively()
        }
        tempFiles.clear()
    }

    @Test
    fun `B31 snapshot drains active writes, rejects new mutations, keeps AppDatabase open, and passes integrity_check`() =
        runBlocking {
            withTimeout(15_000L) {
                val db = createFileBackedDb()
                val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
                val businessRepo = BusinessRepositoryImpl(
                    businessDao = db.businessDao(),
                    database = db,
                    databaseOperationCoordinator = coordinator
                )

                val firstBizEntered = CompletableDeferred<Unit>()
                val allowFirstBizFinish = CompletableDeferred<Unit>()
                val seededAt = 1_767_225_600_000L

                val inFlightWrite = async(Dispatchers.IO) {
                    coordinator.withDatabaseOperation {
                        firstBizEntered.complete(Unit)
                        allowFirstBizFinish.await()
                        db.businessDao().insert(
                            BusinessEntity(
                                id = "biz-inflight",
                                centralBusinessId = null,
                                businessName = "Zamira Snapshot Inflight",
                                ownerName = "Owner",
                                ownerPhone = "081200000000",
                                businessAddress = "Jl. Drain",
                                businessStatus = BusinessStatus.ACTIVE.name,
                                registrationStatus = RegistrationStatus.LOCAL_ONLY.name,
                                identityVerifiedAt = null,
                                businessTimezone = "Asia/Jakarta",
                                createdAt = seededAt,
                                updatedAt = seededAt
                            )
                        )
                    }
                }
                firstBizEntered.await()

                val snapshotStarted = CompletableDeferred<Unit>()
                val releaseSnapshotCopyHook = CompletableDeferred<Unit>()
                val snapshotFile = createTempFile("snapshot_out_", ".sqlite")
                val snapshotter = SafeDatabaseSnapshotter(
                    database = db,
                    databaseOperationCoordinator = coordinator,
                    postCheckpointHook = {
                        snapshotStarted.complete(Unit)
                        runBlocking { releaseSnapshotCopyHook.await() }
                    }
                )

                val snapshotJob = async(Dispatchers.IO) {
                    coordinator.withMaintenanceWithAccess(timeoutMillis = 5_000L) { access ->
                        snapshotter.captureConsistentSnapshot(access, snapshotFile)
                    }
                }

                // While draining & before release, coordinator should reject new repository writes
                repeat(40) {
                    if (coordinator.maintenanceState.value.isBlockingNewOperations) return@repeat
                    kotlinx.coroutines.delay(15)
                }
                assertTrue(coordinator.maintenanceState.value.isBlockingNewOperations)
                try {
                    businessRepo.getPrimaryBusiness()
                    fail("Expected DatabaseMaintenanceInProgressException while snapshot gate is active")
                } catch (_: DatabaseMaintenanceInProgressException) {
                    // Expected
                }

                // Allow in-flight write to commit -> snapshot enters maintenance -> checkpoint hook runs
                allowFirstBizFinish.complete(Unit)
                inFlightWrite.await()
                snapshotStarted.await()
                assertEquals(DatabaseMaintenancePhase.MAINTENANCE_ACTIVE, coordinator.maintenanceState.value.phase)
                releaseSnapshotCopyHook.complete(Unit)

                val result = snapshotJob.await()
                assertTrue(result.integrityCheckPassed)
                assertEquals(AppDatabase.DATABASE_VERSION, result.userVersion)
                assertTrue(result.sizeBytes > 0L)
                assertTrue(result.sha256.length == 64)
                assertEquals(0, result.walCheckpoint.busy)

                // Verify singleton AppDatabase remained open and same instance
                assertTrue(db.isOpen)
                val persisted = (businessRepo.getPrimaryBusiness() as com.nizamkhadijah.laundrymanagement.domain.model.BusinessResult.Success).data
                assertNotNull(persisted)
                assertEquals("Zamira Snapshot Inflight", persisted?.businessName)
                assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)

                // Open snapshot standalone read-only and verify committed row exists inside snapshot
                val roDb = SQLiteDatabase.openDatabase(snapshotFile.path, null, SQLiteDatabase.OPEN_READONLY)
                try {
                    roDb.rawQuery("SELECT business_name FROM businesses WHERE id = ?", arrayOf("biz-inflight")).use { c ->
                        assertTrue(c.moveToFirst())
                        assertEquals("Zamira Snapshot Inflight", c.getString(0))
                    }
                } finally {
                    roDb.close()
                }
            }
        }

    @Test
    fun `B31 drain timeout cancels snapshot cleanly and reopens gate via finally`() = runBlocking {
        withTimeout(10_000L) {
            val db = createFileBackedDb()
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val snapshotter = SafeDatabaseSnapshotter(db, coordinator)
            val snapshotFile = createTempFile("timeout_snap_", ".sqlite")

            val entered = CompletableDeferred<Unit>()
            val releaseLongOp = CompletableDeferred<Unit>()
            val longOp = async(Dispatchers.IO) {
                coordinator.withDatabaseOperation {
                    entered.complete(Unit)
                    releaseLongOp.await()
                }
            }
            entered.await()

            try {
                kotlinx.coroutines.withContext(Dispatchers.IO) {
                    coordinator.withMaintenanceWithAccess(timeoutMillis = 120L) { access ->
                        snapshotter.captureConsistentSnapshot(access, snapshotFile)
                    }
                }
                fail("Expected DatabaseMaintenanceTimeoutException")
            } catch (_: DatabaseMaintenanceTimeoutException) {
                // Expected
            } finally {
                releaseLongOp.complete(Unit)
                longOp.await()
            }

            assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
            assertTrue(coordinator.maintenanceState.value.isAcceptingOperations)
            assertSame(db, openDatabases.first())
            assertTrue(db.isOpen)
        }
    }

    @Test
    fun `B31 WAL checkpoint busy fails closed and releases maintenance gate`() = runBlocking {
        withTimeout(10_000L) {
            val db = createFileBackedDb()
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val snapshotFile = createTempFile("wal_busy_", ".sqlite")
            val snapshotter = SafeDatabaseSnapshotter(
                database = db,
                databaseOperationCoordinator = coordinator,
                checkpointExecutor = { WalCheckpointResult(busy = 1, logPages = 4, checkpointedPages = 2) }
            )

            try {
                kotlinx.coroutines.withContext(Dispatchers.IO) {
                    coordinator.withMaintenanceWithAccess { access ->
                        snapshotter.captureConsistentSnapshot(access, snapshotFile)
                    }
                }
                fail("Expected DATABASE_WAL_CHECKPOINT_FAILED")
            } catch (e: BackupExecutionException) {
                assertEquals(BackupFailureReason.DATABASE_WAL_CHECKPOINT_FAILED, e.reason)
            }

            assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
            assertTrue(coordinator.maintenanceState.value.isAcceptingOperations)
        }
    }

    @Test
    fun `B31 cancellation during snapshot releases gate cleanly`() = runBlocking {
        withTimeout(10_000L) {
            val db = createFileBackedDb()
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val snapshotter = SafeDatabaseSnapshotter(db, coordinator)
            val snapshotFile = createTempFile("cancel_snap_", ".sqlite")

            try {
                kotlinx.coroutines.withContext(Dispatchers.IO) {
                    coordinator.withMaintenanceWithAccess { access ->
                        snapshotter.captureConsistentSnapshot(
                            databaseAccess = access,
                            targetSnapshotFile = snapshotFile,
                            checkCancelled = { throw CancellationException("User cancelled") }
                        )
                    }
                }
                fail("Expected CancellationException")
            } catch (_: CancellationException) {
                // Expected
            }

            assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
            assertEquals(0, coordinator.maintenanceState.value.activeOperationCount)
            assertTrue(db.isOpen)
        }
    }

    private fun createFileBackedDb(): AppDatabase {
        val dbFile = createTempFile("test_snapshot_db_", ".db")
        return Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
            .addCallback(AppDatabase.constraintCallback)
            .allowMainThreadQueries()
            .build()
            .also {
                openDatabases.add(it)
                it.openHelper.writableDatabase
            }
    }

    private fun createTempFile(prefix: String, suffix: String): File {
        return File(context.cacheDir, "$prefix${UUID.randomUUID()}$suffix").also {
            tempFiles.add(it)
        }
    }
}
