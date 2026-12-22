package com.nizamkhadijah.laundrymanagement.domain.attachment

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
class AttachmentOperationCoordinatorTest {

    @Test
    fun `normal suspend and blocking operations acquire and release lease`() = runTest {
        val coordinator = AttachmentOperationCoordinator()

        assertEquals(AttachmentOperationPhase.IDLE, coordinator.operationState.value.phase)
        assertTrue(coordinator.operationState.value.isAcceptingOperations)
        assertEquals(0, coordinator.activeOperationCount)

        val suspendRes = coordinator.withAttachmentOperation {
            assertEquals(1, coordinator.activeOperationCount)
            assertEquals(1, coordinator.operationState.value.activeOperationCount)
            assertEquals(AttachmentOperationPhase.IDLE, coordinator.operationState.value.phase)
            "suspend-ok"
        }
        assertEquals("suspend-ok", suspendRes)
        assertEquals(0, coordinator.activeOperationCount)

        val blockingRes = coordinator.withAttachmentOperationBlocking {
            assertEquals(1, coordinator.activeOperationCount)
            "blocking-ok"
        }
        assertEquals("blocking-ok", blockingRes)
        assertEquals(0, coordinator.activeOperationCount)
        assertTrue(coordinator.operationState.value.isAcceptingOperations)
    }

    @Test
    fun `normal operations and competing snapshot cannot enter during draining or active snapshot`() = runTest {
        val coordinator = AttachmentOperationCoordinator()
        val opEntered = CompletableDeferred<Unit>()
        val releaseOp = CompletableDeferred<Unit>()
        val snapshotEntered = CompletableDeferred<Unit>()
        val releaseSnapshot = CompletableDeferred<Unit>()

        val opJob = launch(start = CoroutineStart.UNDISPATCHED) {
            coordinator.withAttachmentOperation {
                opEntered.complete(Unit)
                releaseOp.await()
            }
        }
        opEntered.await()

        val snapshotJob = launch(start = CoroutineStart.UNDISPATCHED) {
            coordinator.withSnapshotOperation(timeoutMillis = 5_000L) {
                snapshotEntered.complete(Unit)
                releaseSnapshot.await()
            }
        }
        runCurrent()

        assertEquals(AttachmentOperationPhase.DRAINING, coordinator.operationState.value.phase)
        assertTrue(coordinator.operationState.value.isBlockingNewOperations)
        assertThrowsSnapshotInProgress { coordinator.withAttachmentOperation { "blocked" } }
        assertThrowsSnapshotInProgressBlocking { coordinator.withAttachmentOperationBlocking { "blocked" } }
        assertThrowsSnapshotInProgress {
            coordinator.withSnapshotOperation(timeoutMillis = 500L) { "competing-snapshot" }
        }

        releaseOp.complete(Unit)
        opJob.join()
        snapshotEntered.await()

        assertEquals(AttachmentOperationPhase.SNAPSHOT_ACTIVE, coordinator.operationState.value.phase)
        assertTrue(coordinator.operationState.value.isSnapshotActive)
        assertThrowsSnapshotInProgress { coordinator.withAttachmentOperation { "blocked-active" } }
        assertThrowsSnapshotInProgressBlocking { coordinator.withAttachmentOperationBlocking { "blocked-active" } }
        assertThrowsSnapshotInProgress {
            coordinator.withSnapshotOperation(timeoutMillis = 500L) { "competing-snapshot-active" }
        }

        releaseSnapshot.complete(Unit)
        snapshotJob.join()

        assertEquals(AttachmentOperationPhase.IDLE, coordinator.operationState.value.phase)
        assertEquals("resumed", coordinator.withAttachmentOperation { "resumed" })
    }

    @Test
    fun `exclusive snapshot waits for all running normal operations including borrowed access`() = runBlocking {
        val coordinator = AttachmentOperationCoordinator()
        val op1Entered = CompletableDeferred<Unit>()
        val releaseOp1 = CompletableDeferred<Unit>()
        val borrowReady = CompletableDeferred<Unit>()
        val releaseBorrow = CompletableDeferred<Unit>()
        val snapshotEntered = CompletableDeferred<Unit>()
        val snapshotExit = CompletableDeferred<Unit>()
        val observedActiveDuringSnapshot = AtomicInteger(-1)

        val op1 = launch(Dispatchers.IO) {
            coordinator.withAttachmentOperationWithAccess { access ->
                op1Entered.complete(Unit)
                borrowReady.await()
                withContext(Dispatchers.Default) {
                    coordinator.withAttachmentOperationBlocking(access) {
                        assertEquals(1, coordinator.activeOperationCount)
                        releaseBorrow.awaitBlocking(timeoutSeconds = 5)
                    }
                }
                releaseOp1.await()
            }
        }
        op1Entered.await()

        val snapshotJob = launch(start = CoroutineStart.UNDISPATCHED) {
            coordinator.withSnapshotOperation(timeoutMillis = 5_000L) {
                observedActiveDuringSnapshot.set(coordinator.activeOperationCount)
                snapshotEntered.complete(Unit)
                snapshotExit.await()
            }
        }
        assertEquals(AttachmentOperationPhase.DRAINING, coordinator.operationState.value.phase)
        assertFalse(snapshotEntered.isCompleted)

        // Borrowed sub-call inside DRAINING must succeed and keep snapshot draining until released.
        borrowReady.complete(Unit)
        assertFalse(snapshotEntered.isCompleted)

        releaseBorrow.complete(Unit)
        releaseOp1.complete(Unit)
        op1.join()
        snapshotEntered.await()

        assertEquals(0, observedActiveDuringSnapshot.get())
        assertEquals(AttachmentOperationPhase.SNAPSHOT_ACTIVE, coordinator.operationState.value.phase)

        snapshotExit.complete(Unit)
        snapshotJob.join()
        assertEquals(AttachmentOperationPhase.IDLE, coordinator.operationState.value.phase)
        assertEquals(0, coordinator.activeOperationCount)
    }

    @Test
    fun `exceptions and timeouts release leases and reopen snapshot gate`() = runTest {
        val coordinator = AttachmentOperationCoordinator()

        try {
            coordinator.withAttachmentOperation<Unit> {
                assertEquals(1, coordinator.activeOperationCount)
                throw IllegalStateException("normal-boom")
            }
            fail("Expected exception")
        } catch (e: IllegalStateException) {
            assertEquals("normal-boom", e.message)
        }
        assertEquals(0, coordinator.activeOperationCount)

        try {
            coordinator.withSnapshotOperation<Unit>(timeoutMillis = 500L) {
                assertEquals(AttachmentOperationPhase.SNAPSHOT_ACTIVE, coordinator.operationState.value.phase)
                throw IllegalStateException("snapshot-boom")
            }
            fail("Expected snapshot exception")
        } catch (e: IllegalStateException) {
            assertEquals("snapshot-boom", e.message)
        }
        assertEquals(AttachmentOperationPhase.IDLE, coordinator.operationState.value.phase)
        assertTrue(coordinator.operationState.value.isAcceptingOperations)

        // Drain timeout reopens gate without interrupting the active normal op.
        val opEntered = CompletableDeferred<Unit>()
        val releaseOp = CompletableDeferred<Unit>()
        val opJob = launch(start = CoroutineStart.UNDISPATCHED) {
            coordinator.withAttachmentOperation {
                opEntered.complete(Unit)
                releaseOp.await()
            }
        }
        opEntered.await()

        val timedOut = async(start = CoroutineStart.UNDISPATCHED) {
            runCatching {
                coordinator.withSnapshotOperation(timeoutMillis = 200L) {
                    fail("Timed-out snapshot must not enter body")
                }
            }.exceptionOrNull()
        }
        runCurrent()
        assertEquals(AttachmentOperationPhase.DRAINING, coordinator.operationState.value.phase)

        advanceTimeBy(201L)
        runCurrent()
        assertTrue(timedOut.await() is AttachmentSnapshotTimeoutException)
        assertEquals(AttachmentOperationPhase.IDLE, coordinator.operationState.value.phase)
        assertTrue(coordinator.operationState.value.isAcceptingOperations)
        assertEquals(1, coordinator.activeOperationCount)

        releaseOp.complete(Unit)
        opJob.join()
        assertEquals(0, coordinator.activeOperationCount)
    }

    @Test
    fun `cancellation releases normal lease draining snapshot and active snapshot`() = runTest {
        val coordinator = AttachmentOperationCoordinator()

        // 1. Cancelled normal op unblocks waiting snapshot.
        val opEntered = CompletableDeferred<Unit>()
        val opJob = launch(start = CoroutineStart.UNDISPATCHED) {
            coordinator.withAttachmentOperation {
                opEntered.complete(Unit)
                CompletableDeferred<Unit>().await()
            }
        }
        opEntered.await()

        val snapshotEntered = CompletableDeferred<Unit>()
        val snapshotJob = launch(start = CoroutineStart.UNDISPATCHED) {
            coordinator.withSnapshotOperation(timeoutMillis = 5_000L) {
                snapshotEntered.complete(Unit)
            }
        }
        runCurrent()
        assertEquals(AttachmentOperationPhase.DRAINING, coordinator.operationState.value.phase)

        opJob.cancel()
        opJob.join()
        assertEquals(0, coordinator.activeOperationCount)
        snapshotEntered.await()
        snapshotJob.join()
        assertEquals(AttachmentOperationPhase.IDLE, coordinator.operationState.value.phase)

        // 2. Cancelled snapshot while DRAINING reopens gate.
        val op2Entered = CompletableDeferred<Unit>()
        val releaseOp2 = CompletableDeferred<Unit>()
        val op2Job = launch(start = CoroutineStart.UNDISPATCHED) {
            coordinator.withAttachmentOperation {
                op2Entered.complete(Unit)
                releaseOp2.await()
            }
        }
        op2Entered.await()

        val cancelledDrain = launch(start = CoroutineStart.UNDISPATCHED) {
            coordinator.withSnapshotOperation(timeoutMillis = 5_000L) {
                fail("Cancelled draining snapshot must not run body")
            }
        }
        runCurrent()
        assertEquals(AttachmentOperationPhase.DRAINING, coordinator.operationState.value.phase)
        cancelledDrain.cancel()
        cancelledDrain.join()

        assertEquals(AttachmentOperationPhase.IDLE, coordinator.operationState.value.phase)
        assertTrue(coordinator.operationState.value.isAcceptingOperations)
        releaseOp2.complete(Unit)
        op2Job.join()

        // 3. Cancelled active snapshot reopens gate.
        val activeSnapEntered = CompletableDeferred<Unit>()
        val activeSnapJob = launch(start = CoroutineStart.UNDISPATCHED) {
            coordinator.withSnapshotOperation(timeoutMillis = 5_000L) {
                activeSnapEntered.complete(Unit)
                CompletableDeferred<Unit>().await()
            }
        }
        activeSnapEntered.await()
        assertEquals(AttachmentOperationPhase.SNAPSHOT_ACTIVE, coordinator.operationState.value.phase)

        activeSnapJob.cancel()
        activeSnapJob.join()
        assertEquals(AttachmentOperationPhase.IDLE, coordinator.operationState.value.phase)
        assertTrue(coordinator.operationState.value.isAcceptingOperations)
        assertEquals("ok-after-cancel", coordinator.withAttachmentOperation { "ok-after-cancel" })
    }

    @Test
    fun `nested operations reentrant guards and access token boundaries behave safely`() = runBlocking {
        val coordA = AttachmentOperationCoordinator()
        val coordB = AttachmentOperationCoordinator()

        // Nested suspend reuse across dispatchers during DRAINING.
        val outerEntered = CompletableDeferred<Unit>()
        val proceedNested = CompletableDeferred<Unit>()
        val outerJob = launch(Dispatchers.IO) {
            coordA.withAttachmentOperationWithAccess { access ->
                assertEquals(1, coordA.activeOperationCount)
                outerEntered.complete(Unit)
                proceedNested.await()
                val nested = withContext(Dispatchers.Default) {
                    coordA.withAttachmentOperation(access) {
                        assertEquals(1, coordA.activeOperationCount)
                        "nested-ok"
                    }
                }
                assertEquals("nested-ok", nested)
            }
        }
        outerEntered.await()

        val snapEntered = CompletableDeferred<Unit>()
        val snapJob = launch(start = CoroutineStart.UNDISPATCHED) {
            coordA.withSnapshotOperation(timeoutMillis = 5_000L) {
                snapEntered.complete(Unit)
            }
        }
        assertEquals(AttachmentOperationPhase.DRAINING, coordA.operationState.value.phase)
        proceedNested.complete(Unit)
        outerJob.join()
        snapEntered.await()
        snapJob.join()

        // Reentrant snapshot upgrades rejected cleanly.
        try {
            coordA.withAttachmentOperation {
                coordA.withSnapshotOperation(timeoutMillis = 500L) { }
            }
            fail("Expected AttachmentSnapshotReentrantException")
        } catch (_: AttachmentSnapshotReentrantException) {
            // Expected
        }
        try {
            coordA.withSnapshotOperation(timeoutMillis = 500L) {
                coordA.withSnapshotOperation(timeoutMillis = 500L) { }
            }
            fail("Expected AttachmentSnapshotReentrantException")
        } catch (_: AttachmentSnapshotReentrantException) {
            // Expected
        }

        // Cross-coordinator and expired handle rejections.
        var leakedAccess: AttachmentOperationAccess? = null
        coordA.withAttachmentOperationWithAccess { accessA ->
            leakedAccess = accessA
            try {
                coordB.withAttachmentOperationBlocking(accessA) { "wrong-coord" }
                fail("Expected AttachmentOperationLeaseException")
            } catch (_: AttachmentOperationLeaseException) {
                // Expected
            }
        }
        assertFalse(leakedAccess!!.isActive)
        try {
            coordA.withAttachmentOperationBlocking(leakedAccess!!) { "expired" }
            fail("Expected AttachmentOperationLeaseException")
        } catch (_: AttachmentOperationLeaseException) {
            // Expected
        }

        // Leaked CoroutineContext cannot bypass snapshot gate.
        val leakedContext = coroutineScope {
            var captured: kotlin.coroutines.CoroutineContext? = null
            coordA.withAttachmentOperation {
                captured = kotlin.coroutines.coroutineContext.minusKey(kotlinx.coroutines.Job)
            }
            captured!!
        }
        val activeEntered = CompletableDeferred<Unit>()
        val releaseActive = CompletableDeferred<Unit>()
        val holder = launch(start = CoroutineStart.UNDISPATCHED) {
            coordA.withSnapshotOperation(timeoutMillis = 5_000L) {
                activeEntered.complete(Unit)
                releaseActive.await()
            }
        }
        activeEntered.await()
        withContext(leakedContext) {
            assertThrowsSnapshotInProgress {
                coordA.withAttachmentOperation { "must-not-bypass" }
            }
        }
        releaseActive.complete(Unit)
        holder.join()
    }

    @Test
    fun `concurrent normal ops and multi-thread snapshot race preserve strict mutual exclusion`() = runBlocking {
        val coordinator = AttachmentOperationCoordinator()
        val workerCount = 6
        val rounds = 40
        val executor = Executors.newFixedThreadPool(workerCount + 1)
        val violation = AtomicReference<String?>(null)
        val activeNormalOps = AtomicInteger(0)
        val snapshotActive = AtomicBoolean(false)
        val maxConcurrentNormal = AtomicInteger(0)

        try {
            repeat(rounds) {
                val barrier = CyclicBarrier(workerCount + 1)
                val done = CountDownLatch(workerCount + 1)

                repeat(workerCount) { idx ->
                    executor.execute {
                        try {
                            barrier.await(5, TimeUnit.SECONDS)
                            if (idx % 2 == 0) {
                                coordinator.withAttachmentOperationBlocking {
                                    val now = activeNormalOps.incrementAndGet()
                                    maxConcurrentNormal.updateAndGet { prev -> maxOf(prev, now) }
                                    if (snapshotActive.get()) {
                                        violation.compareAndSet(null, "Blocking op overlapped active snapshot")
                                    }
                                    Thread.yield()
                                    activeNormalOps.decrementAndGet()
                                }
                            } else {
                                runBlocking {
                                    coordinator.withAttachmentOperation {
                                        val now = activeNormalOps.incrementAndGet()
                                        maxConcurrentNormal.updateAndGet { prev -> maxOf(prev, now) }
                                        if (snapshotActive.get()) {
                                            violation.compareAndSet(null, "Suspend op overlapped active snapshot")
                                        }
                                        Thread.yield()
                                        activeNormalOps.decrementAndGet()
                                    }
                                }
                            }
                        } catch (_: AttachmentSnapshotInProgressException) {
                            // Expected when racing against DRAINING / SNAPSHOT_ACTIVE
                        } catch (t: Throwable) {
                            violation.compareAndSet(null, "Worker failed: $t")
                        } finally {
                            done.countDown()
                        }
                    }
                }

                executor.execute {
                    try {
                        barrier.await(5, TimeUnit.SECONDS)
                        runBlocking {
                            coordinator.withSnapshotOperation(timeoutMillis = 5_000L) {
                                if (!snapshotActive.compareAndSet(false, true)) {
                                    violation.compareAndSet(null, "Two snapshots overlapped")
                                }
                                if (activeNormalOps.get() != 0) {
                                    violation.compareAndSet(
                                        null,
                                        "Snapshot entered with activeNormalOps=${activeNormalOps.get()}"
                                    )
                                }
                                Thread.yield()
                                snapshotActive.set(false)
                            }
                        }
                    } catch (t: Throwable) {
                        violation.compareAndSet(null, "Snapshot failed: $t")
                    } finally {
                        done.countDown()
                    }
                }

                assertTrue("Timed out waiting for race round", done.await(10, TimeUnit.SECONDS))
                assertEquals(null, violation.get())
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(AttachmentOperationPhase.IDLE, coordinator.operationState.value.phase)
            }
            assertTrue("Expected concurrent normal ops during race", maxConcurrentNormal.get() >= 1)
        } finally {
            executor.shutdownNow()
        }
    }

    private suspend fun assertThrowsSnapshotInProgress(block: suspend () -> Unit) {
        try {
            block()
            fail("Expected AttachmentSnapshotInProgressException")
        } catch (_: AttachmentSnapshotInProgressException) {
            // Expected
        }
    }

    private fun assertThrowsSnapshotInProgressBlocking(block: () -> Unit) {
        try {
            block()
            fail("Expected AttachmentSnapshotInProgressException")
        } catch (_: AttachmentSnapshotInProgressException) {
            // Expected
        }
    }

    private fun CompletableDeferred<Unit>.awaitBlocking(timeoutSeconds: Long) {
        val latch = CountDownLatch(1)
        invokeOnCompletion { latch.countDown() }
        if (!latch.await(timeoutSeconds, TimeUnit.SECONDS)) {
            throw AssertionError("Timed out awaiting deferred")
        }
    }
}
