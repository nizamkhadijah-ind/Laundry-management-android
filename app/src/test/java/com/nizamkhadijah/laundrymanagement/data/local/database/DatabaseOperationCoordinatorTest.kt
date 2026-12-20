package com.nizamkhadijah.laundrymanagement.data.local.database

import java.util.concurrent.CountDownLatch
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DatabaseOperationCoordinatorTest {

    @Test
    fun `normal suspend and blocking operations acquire and release lease`() = runTest {
        val coordinator = DatabaseOperationCoordinator()

        assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
        assertTrue(coordinator.maintenanceState.value.isAcceptingOperations)
        assertEquals(0, coordinator.activeOperationCount)

        val suspendResult = coordinator.withDatabaseOperation {
            assertEquals(1, coordinator.activeOperationCount)
            assertEquals(1, coordinator.maintenanceState.value.activeOperationCount)
            assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
            "suspend-ok"
        }
        assertEquals("suspend-ok", suspendResult)
        assertEquals(0, coordinator.activeOperationCount)

        val blockingResult = coordinator.withDatabaseOperationBlocking {
            assertEquals(1, coordinator.activeOperationCount)
            assertEquals(1, coordinator.maintenanceState.value.activeOperationCount)
            "blocking-ok"
        }
        assertEquals("blocking-ok", blockingResult)
        assertEquals(0, coordinator.activeOperationCount)
        assertTrue(coordinator.maintenanceState.value.isAcceptingOperations)
    }

    @Test
    fun `two operations run concurrently when not in maintenance`() = runTest {
        val coordinator = DatabaseOperationCoordinator()
        val bothEntered = CompletableDeferred<Unit>()
        val releaseBoth = CompletableDeferred<Unit>()
        val enteredCount = AtomicInteger(0)

        val job1 = launch {
            coordinator.withDatabaseOperation {
                if (enteredCount.incrementAndGet() == 2) {
                    bothEntered.complete(Unit)
                }
                releaseBoth.await()
            }
        }
        val job2 = launch {
            coordinator.withDatabaseOperation {
                if (enteredCount.incrementAndGet() == 2) {
                    bothEntered.complete(Unit)
                }
                releaseBoth.await()
            }
        }

        bothEntered.await()
        assertEquals(2, coordinator.activeOperationCount)
        assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)

        releaseBoth.complete(Unit)
        job1.join()
        job2.join()
        assertEquals(0, coordinator.activeOperationCount)
    }

    @Test
    fun `maintenance rejects new suspend and blocking operations during draining and active phases`() = runTest {
        val coordinator = DatabaseOperationCoordinator()
        val activeEntered = CompletableDeferred<Unit>()
        val allowActiveExit = CompletableDeferred<Unit>()
        val maintenanceEntered = CompletableDeferred<Unit>()
        val allowMaintenanceExit = CompletableDeferred<Unit>()

        val activeOp = launch(start = CoroutineStart.UNDISPATCHED) {
            coordinator.withDatabaseOperation {
                activeEntered.complete(Unit)
                allowActiveExit.await()
            }
        }
        activeEntered.await()

        val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
            coordinator.withMaintenance(timeoutMillis = 5_000L) {
                maintenanceEntered.complete(Unit)
                allowMaintenanceExit.await()
            }
        }
        runCurrent()

        // While DRAINING, both suspend and blocking ops must be rejected immediately.
        assertEquals(DatabaseMaintenancePhase.DRAINING, coordinator.maintenanceState.value.phase)
        assertFalse(coordinator.maintenanceState.value.isAcceptingOperations)
        assertTrue(coordinator.maintenanceState.value.isBlockingNewOperations)
        assertThrowsMaintenanceInProgress { coordinator.withDatabaseOperation { "should-not-run" } }
        assertThrowsMaintenanceInProgressBlocking { coordinator.withDatabaseOperationBlocking { "should-not-run" } }

        // Release active op so maintenance enters MAINTENANCE_ACTIVE.
        allowActiveExit.complete(Unit)
        activeOp.join()
        maintenanceEntered.await()

        assertEquals(DatabaseMaintenancePhase.MAINTENANCE_ACTIVE, coordinator.maintenanceState.value.phase)
        assertTrue(coordinator.maintenanceState.value.isMaintenanceActive)
        assertThrowsMaintenanceInProgress { coordinator.withDatabaseOperation { "should-not-run" } }
        assertThrowsMaintenanceInProgressBlocking { coordinator.withDatabaseOperationBlocking { "should-not-run" } }

        allowMaintenanceExit.complete(Unit)
        maintJob.join()

        // Once maintenance completes, gate reopens cleanly.
        assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
        assertTrue(coordinator.maintenanceState.value.isAcceptingOperations)
        assertEquals("ok", coordinator.withDatabaseOperation { "ok" })
    }

    @Test
    fun `maintenance waits for all active operations and acquires exclusive access only after drain`() = runTest {
        val coordinator = DatabaseOperationCoordinator()
        val op1Entered = CompletableDeferred<Unit>()
        val op2Entered = CompletableDeferred<Unit>()
        val releaseOp1 = CompletableDeferred<Unit>()
        val releaseOp2 = CompletableDeferred<Unit>()
        val maintenanceEntered = CompletableDeferred<Unit>()
        val maintenanceExit = CompletableDeferred<Unit>()
        val observedActiveDuringMaintenance = AtomicInteger(-1)

        val op1 = launch(start = CoroutineStart.UNDISPATCHED) {
            coordinator.withDatabaseOperation {
                op1Entered.complete(Unit)
                releaseOp1.await()
            }
        }
        val op2 = launch(start = CoroutineStart.UNDISPATCHED) {
            coordinator.withDatabaseOperation {
                op2Entered.complete(Unit)
                releaseOp2.await()
            }
        }
        op1Entered.await()
        op2Entered.await()
        assertEquals(2, coordinator.activeOperationCount)

        val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
            coordinator.withMaintenance(timeoutMillis = 5_000L) {
                observedActiveDuringMaintenance.set(coordinator.activeOperationCount)
                maintenanceEntered.complete(Unit)
                maintenanceExit.await()
            }
        }
        runCurrent()

        assertEquals(DatabaseMaintenancePhase.DRAINING, coordinator.maintenanceState.value.phase)
        assertFalse(maintenanceEntered.isCompleted)

        // Release only op1 — maintenance must still wait for op2.
        releaseOp1.complete(Unit)
        op1.join()
        runCurrent()
        assertEquals(1, coordinator.activeOperationCount)
        assertEquals(DatabaseMaintenancePhase.DRAINING, coordinator.maintenanceState.value.phase)
        assertFalse(maintenanceEntered.isCompleted)

        // Release op2 — now maintenance enters immediately with 0 active ops.
        releaseOp2.complete(Unit)
        op2.join()
        maintenanceEntered.await()
        assertEquals(0, observedActiveDuringMaintenance.get())
        assertEquals(DatabaseMaintenancePhase.MAINTENANCE_ACTIVE, coordinator.maintenanceState.value.phase)

        maintenanceExit.complete(Unit)
        maintJob.join()
        assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
    }

    @Test
    fun `maintenance timeout does not leave gate closed or interrupt active operation`() = runTest {
        val coordinator = DatabaseOperationCoordinator()
        val opEntered = CompletableDeferred<Unit>()
        val releaseOp = CompletableDeferred<Unit>()
        val opCompletedNormally = AtomicBoolean(false)
        val maintenanceBodyExecuted = AtomicBoolean(false)

        val opJob = launch(start = CoroutineStart.UNDISPATCHED) {
            coordinator.withDatabaseOperation {
                opEntered.complete(Unit)
                releaseOp.await()
                opCompletedNormally.set(true)
            }
        }
        opEntered.await()

        val maintDeferred = async(start = CoroutineStart.UNDISPATCHED) {
            try {
                coordinator.withMaintenance(timeoutMillis = 250L) {
                    maintenanceBodyExecuted.set(true)
                }
                null
            } catch (t: Throwable) {
                t
            }
        }
        runCurrent()
        assertEquals(DatabaseMaintenancePhase.DRAINING, coordinator.maintenanceState.value.phase)

        advanceTimeBy(251L)
        runCurrent()

        val failure = maintDeferred.await()
        assertTrue(failure is DatabaseMaintenanceTimeoutException)
        assertFalse(maintenanceBodyExecuted.get())

        // Gate must be reopened and active op must still be alive.
        assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
        assertTrue(coordinator.maintenanceState.value.isAcceptingOperations)
        assertFalse(coordinator.maintenanceState.value.isMaintenanceRequested)
        assertEquals(1, coordinator.activeOperationCount)

        // New operations must be accepted again.
        assertEquals("accepted-after-timeout", coordinator.withDatabaseOperation { "accepted-after-timeout" })
        assertEquals(1, coordinator.activeOperationCount)

        // Original active op finishes normally without interruption.
        releaseOp.complete(Unit)
        opJob.join()
        assertTrue(opCompletedNormally.get())
        assertEquals(0, coordinator.activeOperationCount)
    }

    @Test
    fun `operation exception releases lease without leak`() = runTest {
        val coordinator = DatabaseOperationCoordinator()

        try {
            coordinator.withDatabaseOperation<Unit> {
                assertEquals(1, coordinator.activeOperationCount)
                throw IllegalStateException("boom-suspend")
            }
            fail("Expected exception")
        } catch (e: IllegalStateException) {
            assertEquals("boom-suspend", e.message)
        }
        assertEquals(0, coordinator.activeOperationCount)

        try {
            coordinator.withDatabaseOperationBlocking<Unit> {
                assertEquals(1, coordinator.activeOperationCount)
                throw IllegalStateException("boom-blocking")
            }
            fail("Expected exception")
        } catch (e: IllegalStateException) {
            assertEquals("boom-blocking", e.message)
        }
        assertEquals(0, coordinator.activeOperationCount)

        // Maintenance must succeed immediately with no leaked leases.
        val maintRan = AtomicBoolean(false)
        coordinator.withMaintenance(timeoutMillis = 500L) {
            maintRan.set(true)
        }
        assertTrue(maintRan.get())
    }

    @Test
    fun `coroutine cancellation releases operation lease and reopens maintenance gate`() = runTest {
        val coordinator = DatabaseOperationCoordinator()

        // 1. Cancel active operation while maintenance is waiting -> maintenance proceeds.
        val opEntered = CompletableDeferred<Unit>()
        val opNeverFinishes = CompletableDeferred<Unit>()
        val opCancelled = AtomicBoolean(false)
        val opJob = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                coordinator.withDatabaseOperation {
                    opEntered.complete(Unit)
                    opNeverFinishes.await()
                }
            } catch (e: CancellationException) {
                opCancelled.set(true)
                throw e
            }
        }
        opEntered.await()

        val maintEntered = CompletableDeferred<Unit>()
        val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
            coordinator.withMaintenance(timeoutMillis = 5_000L) {
                maintEntered.complete(Unit)
            }
        }
        runCurrent()
        assertEquals(DatabaseMaintenancePhase.DRAINING, coordinator.maintenanceState.value.phase)

        opJob.cancel()
        opJob.join()
        assertTrue(opCancelled.get())
        assertEquals(0, coordinator.activeOperationCount)

        maintEntered.await()
        maintJob.join()
        assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)

        // 2. Cancel maintenance while draining -> gate reopens safely.
        val op2Entered = CompletableDeferred<Unit>()
        val op2Release = CompletableDeferred<Unit>()
        val op2Job = launch(start = CoroutineStart.UNDISPATCHED) {
            coordinator.withDatabaseOperation {
                op2Entered.complete(Unit)
                op2Release.await()
            }
        }
        op2Entered.await()

        val cancelledMaint = launch(start = CoroutineStart.UNDISPATCHED) {
            coordinator.withMaintenance(timeoutMillis = 5_000L) {
                fail("Cancelled maintenance must not run body")
            }
        }
        runCurrent()
        assertEquals(DatabaseMaintenancePhase.DRAINING, coordinator.maintenanceState.value.phase)

        cancelledMaint.cancel()
        cancelledMaint.join()
        assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
        assertTrue(coordinator.maintenanceState.value.isAcceptingOperations)
        assertFalse(coordinator.maintenanceState.value.isMaintenanceRequested)

        op2Release.complete(Unit)
        op2Job.join()
        assertEquals(0, coordinator.activeOperationCount)
    }

    @Test
    fun `exception inside maintenance block reopens admission gate`() = runTest {
        val coordinator = DatabaseOperationCoordinator()

        try {
            coordinator.withMaintenance<Unit>(timeoutMillis = 500L) {
                assertEquals(DatabaseMaintenancePhase.MAINTENANCE_ACTIVE, coordinator.maintenanceState.value.phase)
                throw IllegalStateException("maintenance-boom")
            }
            fail("Expected maintenance exception")
        } catch (e: IllegalStateException) {
            assertEquals("maintenance-boom", e.message)
        }

        assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
        assertTrue(coordinator.maintenanceState.value.isAcceptingOperations)
        assertFalse(coordinator.maintenanceState.value.isMaintenanceRequested)
        assertEquals("recovered", coordinator.withDatabaseOperation { "recovered" })
    }

    @Test
    fun `two maintenance requests cannot run concurrently and reentrant maintenance is rejected`() = runTest {
        val coordinator = DatabaseOperationCoordinator()
        val firstEntered = CompletableDeferred<Unit>()
        val releaseFirst = CompletableDeferred<Unit>()

        val firstMaint = launch(start = CoroutineStart.UNDISPATCHED) {
            coordinator.withMaintenance(timeoutMillis = 5_000L) {
                firstEntered.complete(Unit)
                releaseFirst.await()
            }
        }
        firstEntered.await()

        // Independent concurrent maintenance request must be rejected immediately.
        assertThrowsMaintenanceInProgress {
            coordinator.withMaintenance(timeoutMillis = 500L) {
                "second-should-not-run"
            }
        }

        releaseFirst.complete(Unit)
        firstMaint.join()

        // Re-entrant maintenance from inside maintenance must throw DatabaseMaintenanceReentrantException.
        try {
            coordinator.withMaintenance(timeoutMillis = 500L) {
                coordinator.withMaintenance(timeoutMillis = 500L) {
                    "reentrant-should-not-run"
                }
            }
            fail("Expected DatabaseMaintenanceReentrantException")
        } catch (_: DatabaseMaintenanceReentrantException) {
            // Expected
        }

        // Acquiring maintenance while holding an active operation lease must also throw.
        try {
            coordinator.withDatabaseOperation {
                coordinator.withMaintenance(timeoutMillis = 500L) {
                    "upgrade-should-not-run"
                }
            }
            fail("Expected DatabaseMaintenanceReentrantException")
        } catch (_: DatabaseMaintenanceReentrantException) {
            // Expected
        }

        assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
        assertEquals(0, coordinator.activeOperationCount)
    }

    @Test
    fun `nested database operations do not double count or deadlock across dispatchers or draining`() = runBlocking {
        val coordinator = DatabaseOperationCoordinator()
        val outerEntered = CompletableDeferred<Unit>()
        val startNested = CompletableDeferred<Unit>()
        val maintEntered = CompletableDeferred<Unit>()
        val outerThreadName = AtomicReference<String?>(null)
        val nestedThreadName = AtomicReference<String?>(null)

        val outerJob = launch(Dispatchers.IO) {
            coordinator.withDatabaseOperation {
                outerThreadName.set(Thread.currentThread().name)
                assertEquals(1, coordinator.activeOperationCount)
                outerEntered.complete(Unit)
                startNested.await()

                // Nested operation after maintenance began draining AND on a different thread/dispatcher
                // must reuse the active lease without double counting or deadlocking.
                val nestedResult = withContext(Dispatchers.Default) {
                    nestedThreadName.set(Thread.currentThread().name)
                    coordinator.withDatabaseOperation {
                        assertEquals(1, coordinator.activeOperationCount)
                        "nested-ok"
                    }
                }
                assertEquals("nested-ok", nestedResult)
                assertEquals(1, coordinator.activeOperationCount)
            }
        }
        outerEntered.await()

        val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
            coordinator.withMaintenance(timeoutMillis = 5_000L) {
                // Nested operation owned by the maintenance coroutine itself is allowed.
                val inner = coordinator.withDatabaseOperation { "maint-helper-ok" }
                assertEquals("maint-helper-ok", inner)
                maintEntered.complete(Unit)
            }
        }
        // Deterministically confirm maintenance has entered DRAINING (gate closed).
        assertEquals(DatabaseMaintenancePhase.DRAINING, coordinator.maintenanceState.value.phase)

        // Allow nested operation to execute while gate is DRAINING.
        startNested.complete(Unit)
        outerJob.join()
        maintEntered.await()
        maintJob.join()

        assertEquals(0, coordinator.activeOperationCount)
        assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
    }

    @Test
    fun `blocking operation never waits on main thread`() = runTest {
        val mainThreadCoordinator = DatabaseOperationCoordinator(isMainThread = { true })
        val blockRan = AtomicBoolean(false)

        try {
            mainThreadCoordinator.withDatabaseOperationBlocking {
                blockRan.set(true)
            }
            fail("Expected DatabaseMainThreadAccessException on main thread")
        } catch (_: DatabaseMainThreadAccessException) {
            // Expected — must fail immediately before touching locks
        }
        assertFalse(blockRan.get())
        assertEquals(0, mainThreadCoordinator.activeOperationCount)

        // Even while maintenance is active, main-thread blocking call fails immediately without waiting.
        val maintEntered = CompletableDeferred<Unit>()
        val releaseMaint = CompletableDeferred<Unit>()
        val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
            mainThreadCoordinator.withMaintenance(timeoutMillis = 5_000L) {
                maintEntered.complete(Unit)
                releaseMaint.await()
            }
        }
        maintEntered.await()

        try {
            mainThreadCoordinator.withDatabaseOperationBlocking {
                blockRan.set(true)
            }
            fail("Expected immediate rejection on main thread during maintenance")
        } catch (_: DatabaseMainThreadAccessException) {
            // Expected
        }
        assertFalse(blockRan.get())

        releaseMaint.complete(Unit)
        maintJob.join()
    }

    @Test
    fun `race between incoming operations and maintenance preserves strict mutual exclusion`() = runBlocking {
        val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
        val workerCount = 6
        val rounds = 40
        val executor = Executors.newFixedThreadPool(workerCount + 1)
        val violation = AtomicReference<String?>(null)
        val activeOpCounter = AtomicInteger(0)
        val maintenanceActiveFlag = AtomicBoolean(false)
        val totalAcceptedOps = AtomicInteger(0)
        val totalRejectedOps = AtomicInteger(0)
        val totalCompletedMaint = AtomicInteger(0)

        try {
            repeat(rounds) {
                val startBarrier = CyclicBarrier(workerCount + 1)
                val doneLatch = CountDownLatch(workerCount + 1)

                // Worker threads hammer suspend & blocking operations simultaneously with maintenance.
                repeat(workerCount) { workerIdx ->
                    executor.execute {
                        try {
                            startBarrier.await(5, TimeUnit.SECONDS)
                            if (workerIdx % 2 == 0) {
                                coordinator.withDatabaseOperationBlocking {
                                    val nowActive = activeOpCounter.incrementAndGet()
                                    if (maintenanceActiveFlag.get()) {
                                        violation.compareAndSet(null, "Blocking op overlapped with active maintenance")
                                    }
                                    totalAcceptedOps.incrementAndGet()
                                    // Deterministic check; short yield to maximize interleaving.
                                    Thread.yield()
                                    if (nowActive <= 0) {
                                        violation.compareAndSet(null, "Invalid activeOpCounter=$nowActive")
                                    }
                                    activeOpCounter.decrementAndGet()
                                }
                            } else {
                                runBlocking {
                                    coordinator.withDatabaseOperation {
                                        activeOpCounter.incrementAndGet()
                                        if (maintenanceActiveFlag.get()) {
                                            violation.compareAndSet(null, "Suspend op overlapped with active maintenance")
                                        }
                                        totalAcceptedOps.incrementAndGet()
                                        Thread.yield()
                                        activeOpCounter.decrementAndGet()
                                    }
                                }
                            }
                        } catch (_: DatabaseMaintenanceInProgressException) {
                            totalRejectedOps.incrementAndGet()
                        } catch (t: Throwable) {
                            violation.compareAndSet(null, "Worker failed unexpectedly: $t")
                        } finally {
                            doneLatch.countDown()
                        }
                    }
                }

                // Maintenance thread races directly against the worker barrier.
                executor.execute {
                    try {
                        startBarrier.await(5, TimeUnit.SECONDS)
                        runBlocking {
                            coordinator.withMaintenance(timeoutMillis = 5_000L) {
                                if (!maintenanceActiveFlag.compareAndSet(false, true)) {
                                    violation.compareAndSet(null, "Two maintenance blocks ran simultaneously")
                                }
                                val activeNow = activeOpCounter.get()
                                if (activeNow != 0) {
                                    violation.compareAndSet(null, "Maintenance entered with activeOpCounter=$activeNow")
                                }
                                Thread.yield()
                                maintenanceActiveFlag.set(false)
                                totalCompletedMaint.incrementAndGet()
                            }
                        }
                    } catch (t: Throwable) {
                        violation.compareAndSet(null, "Maintenance failed unexpectedly: $t")
                    } finally {
                        doneLatch.countDown()
                    }
                }

                assertTrue("Round timed out waiting for workers", doneLatch.await(10, TimeUnit.SECONDS))
                assertEquals(null, violation.get())
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
                assertTrue(coordinator.maintenanceState.value.isAcceptingOperations)
            }

            assertEquals(rounds, totalCompletedMaint.get())
            assertEquals(rounds * workerCount, totalAcceptedOps.get() + totalRejectedOps.get())
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun `invalid timeout leaked context and separate coordinators behave safely`() = runTest {
        val coordA = DatabaseOperationCoordinator()
        val coordB = DatabaseOperationCoordinator()

        // Invalid timeout rejected before closing gate.
        try {
            coordA.withMaintenance(timeoutMillis = 0L) { }
            fail("Expected IllegalArgumentException for zero timeout")
        } catch (_: IllegalArgumentException) {
            // Expected
        }
        assertEquals(DatabaseMaintenancePhase.IDLE, coordA.maintenanceState.value.phase)
        assertTrue(coordA.maintenanceState.value.isAcceptingOperations)

        // Separate coordinators have independent context keys.
        coordA.withDatabaseOperation {
            assertEquals(1, coordA.activeOperationCount)
            assertEquals(0, coordB.activeOperationCount)
            coordB.withMaintenance(timeoutMillis = 500L) {
                assertEquals(DatabaseMaintenancePhase.MAINTENANCE_ACTIVE, coordB.maintenanceState.value.phase)
                assertEquals(DatabaseMaintenancePhase.IDLE, coordA.maintenanceState.value.phase)
            }
        }

        // Captured/leaked context from a completed operation must NOT bypass maintenance gate.
        val capturedContext = coroutineScope {
            var leaked: kotlin.coroutines.CoroutineContext? = null
            coordA.withDatabaseOperation {
                leaked = kotlin.coroutines.coroutineContext.minusKey(kotlinx.coroutines.Job)
            }
            leaked!!
        }
        val maintEntered = CompletableDeferred<Unit>()
        val releaseMaint = CompletableDeferred<Unit>()
        val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
            coordA.withMaintenance(timeoutMillis = 5_000L) {
                maintEntered.complete(Unit)
                releaseMaint.await()
            }
        }
        maintEntered.await()

        withContext(capturedContext) {
            assertThrowsMaintenanceInProgress {
                coordA.withDatabaseOperation { "must-not-bypass-gate" }
            }
        }

        releaseMaint.complete(Unit)
        maintJob.join()
        assertEquals(0, coordA.activeOperationCount)
    }

    private suspend fun assertThrowsMaintenanceInProgress(block: suspend () -> Unit) {
        try {
            block()
            fail("Expected DatabaseMaintenanceInProgressException")
        } catch (_: DatabaseMaintenanceInProgressException) {
            // Expected
        }
    }

    private fun assertThrowsMaintenanceInProgressBlocking(block: () -> Unit) {
        try {
            block()
            fail("Expected DatabaseMaintenanceInProgressException")
        } catch (_: DatabaseMaintenanceInProgressException) {
            // Expected
        }
    }
}
