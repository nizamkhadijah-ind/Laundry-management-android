package com.nizamkhadijah.laundrymanagement.data.local.database

import java.util.Collections
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DatabaseOperationCoordinatorFlowTest {

    @Test
    fun `normal finite and reactive flows emit normally inside active lease`() = runTest {
        val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
        val observedCounts = mutableListOf<Int>()

        val finiteResult = coordinator.observeDatabaseFlow {
            flow {
                observedCounts.add(coordinator.activeOperationCount)
                emit("one")
                emit("two")
            }
        }.toList()

        assertEquals(listOf("one", "two"), finiteResult)
        assertEquals(listOf(1), observedCounts)
        assertEquals(0, coordinator.activeOperationCount)

        val backingState = MutableStateFlow("initial")
        val collected = Collections.synchronizedList(mutableListOf<String>())
        val firstSeen = CompletableDeferred<Unit>()
        val secondSeen = CompletableDeferred<Unit>()

        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            coordinator.observeDatabaseFlow { backingState }.collect { value ->
                collected.add(value)
                if (value == "initial") firstSeen.complete(Unit)
                if (value == "updated") secondSeen.complete(Unit)
            }
        }
        firstSeen.await()
        assertEquals(1, coordinator.activeOperationCount)
        assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)

        backingState.value = "updated"
        secondSeen.await()
        assertEquals(listOf("initial", "updated"), collected)
        assertEquals(1, coordinator.activeOperationCount)

        job.cancel()
        job.join()
        assertEquals(0, coordinator.activeOperationCount)
    }

    @Test
    fun `draining cancels active flow subscription, waits for upstream completion, and resubscribes on idle`() = runTest {
        val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
        val subscriptionCount = AtomicInteger(0)
        val upstreamCancelled = CompletableDeferred<Unit>()
        val upstreamCleanupDone = CompletableDeferred<Unit>()
        val firstSubEntered = CompletableDeferred<Unit>()
        val secondSubEntered = CompletableDeferred<Unit>()
        val currentValue = AtomicInteger(1)
        val emitted = Collections.synchronizedList(mutableListOf<Int>())

        val collectorJob = launch(start = CoroutineStart.UNDISPATCHED) {
            coordinator.observeDatabaseFlow {
                flow {
                    val sub = subscriptionCount.incrementAndGet()
                    assertEquals(1, coordinator.activeOperationCount)
                    emit(currentValue.get())
                    if (sub == 1) {
                        firstSubEntered.complete(Unit)
                    } else {
                        secondSubEntered.complete(Unit)
                    }
                    try {
                        awaitCancellation()
                    } catch (e: CancellationException) {
                        if (sub == 1) {
                            upstreamCancelled.complete(Unit)
                        }
                        throw e
                    } finally {
                        if (sub == 1) {
                            withContext(NonCancellable) {
                                upstreamCleanupDone.await()
                            }
                        }
                    }
                }
            }.collect { value ->
                emitted.add(value)
            }
        }

        firstSubEntered.await()
        assertEquals(listOf(1), emitted)
        assertEquals(1, coordinator.activeOperationCount)

        val maintEntered = CompletableDeferred<Unit>()
        val releaseMaint = CompletableDeferred<Unit>()
        val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
            coordinator.withMaintenance(timeoutMillis = 5_000L) {
                assertEquals(0, coordinator.activeOperationCount)
                maintEntered.complete(Unit)
                releaseMaint.await()
            }
        }
        runCurrent()

        // Upstream was structurally cancelled by DRAINING, yet maintenance MUST stay in DRAINING
        // until upstream cleanup in finally finishes and releases its lease.
        upstreamCancelled.await()
        assertEquals(DatabaseMaintenancePhase.DRAINING, coordinator.maintenanceState.value.phase)
        assertEquals(1, coordinator.activeOperationCount)
        assertFalse(maintEntered.isCompleted)

        // Allow upstream cleanup to finish -> lease releases -> maintenance enters MAINTENANCE_ACTIVE.
        upstreamCleanupDone.complete(Unit)
        runCurrent()
        maintEntered.await()
        assertEquals(DatabaseMaintenancePhase.MAINTENANCE_ACTIVE, coordinator.maintenanceState.value.phase)
        assertEquals(0, coordinator.activeOperationCount)
        assertEquals(1, subscriptionCount.get())

        // Mutate state during maintenance; flow must NOT query during MAINTENANCE_ACTIVE.
        currentValue.set(2)
        runCurrent()
        assertEquals(1, subscriptionCount.get())

        // Finish maintenance -> flow automatically resubscribes and emits latest data.
        releaseMaint.complete(Unit)
        maintJob.join()
        secondSubEntered.await()
        runCurrent()

        assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
        assertEquals(2, subscriptionCount.get())
        assertEquals(listOf(1, 2), emitted)

        collectorJob.cancel()
        collectorJob.join()
        assertEquals(0, coordinator.activeOperationCount)
    }

    @Test
    fun `flow starting during active maintenance does not query until maintenance finishes`() = runTest {
        val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
        val flowFactoryCalls = AtomicInteger(0)
        val dataVersion = AtomicInteger(10)
        val maintEntered = CompletableDeferred<Unit>()
        val releaseMaint = CompletableDeferred<Unit>()
        val firstEmitted = CompletableDeferred<Unit>()
        val collected = Collections.synchronizedList(mutableListOf<Int>())

        val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
            coordinator.withMaintenance(timeoutMillis = 5_000L) {
                maintEntered.complete(Unit)
                releaseMaint.await()
            }
        }
        maintEntered.await()
        assertEquals(DatabaseMaintenancePhase.MAINTENANCE_ACTIVE, coordinator.maintenanceState.value.phase)

        val collectorJob = launch(start = CoroutineStart.UNDISPATCHED) {
            coordinator.observeDatabaseFlow {
                flowFactoryCalls.incrementAndGet()
                flow {
                    emit(dataVersion.get())
                    awaitCancellation()
                }
            }.collect { value ->
                collected.add(value)
                firstEmitted.complete(Unit)
            }
        }
        runCurrent()

        assertEquals(0, flowFactoryCalls.get())
        assertTrue(collected.isEmpty())
        assertEquals(0, coordinator.activeOperationCount)

        dataVersion.set(42)
        releaseMaint.complete(Unit)
        maintJob.join()

        firstEmitted.await()
        assertEquals(1, flowFactoryCalls.get())
        assertEquals(listOf(42), collected)
        assertEquals(1, coordinator.activeOperationCount)

        collectorJob.cancel()
        collectorJob.join()
        assertEquals(0, coordinator.activeOperationCount)
    }

    @Test
    fun `outer cancellation and upstream exceptions propagate cleanly and always release lease`() = runTest {
        val coordinator = DatabaseOperationCoordinator(isMainThread = { false })

        // 1. Upstream runtime exception releases lease and propagates exception.
        try {
            coordinator.observeDatabaseFlow {
                flow<String> {
                    assertEquals(1, coordinator.activeOperationCount)
                    throw IllegalStateException("flow-query-failure")
                }
            }.toList()
            fail("Expected IllegalStateException")
        } catch (e: IllegalStateException) {
            assertEquals("flow-query-failure", e.message)
        }
        assertEquals(0, coordinator.activeOperationCount)

        // 2. Outer CancellationException cancels collection cleanly without swallowing, even during maintenance.
        val maintEntered = CompletableDeferred<Unit>()
        val releaseMaint = CompletableDeferred<Unit>()
        val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
            coordinator.withMaintenance(timeoutMillis = 5_000L) {
                maintEntered.complete(Unit)
                releaseMaint.await()
            }
        }
        maintEntered.await()

        var caughtCancellation: CancellationException? = null
        val waitingJob = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                coordinator.observeDatabaseFlow { flowOf("never") }.collect {}
            } catch (e: CancellationException) {
                caughtCancellation = e
                throw e
            }
        }
        runCurrent()
        waitingJob.cancel()
        waitingJob.join()
        assertTrue(caughtCancellation != null)
        assertEquals(0, coordinator.activeOperationCount)

        releaseMaint.complete(Unit)
        maintJob.join()

        // 3. Upstream non-drain CancellationException is NOT swallowed as a drain signal.
        try {
            coordinator.observeDatabaseFlow {
                flow<String> {
                    assertEquals(1, coordinator.activeOperationCount)
                    throw CancellationException("explicit-upstream-cancel")
                }
            }.toList()
            fail("Expected CancellationException")
        } catch (e: CancellationException) {
            assertEquals("explicit-upstream-cancel", e.message)
        }
        assertEquals(0, coordinator.activeOperationCount)
    }

    @Test
    fun `stale unconsumed emission before draining is dropped and replaced by fresh post-maintenance data`() = runTest {
        val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
        val subCount = AtomicInteger(0)
        val allowCollectorAdvance = CompletableDeferred<Unit>()
        val pauseAfterFirst = AtomicBoolean(true)
        val firstProcessed = CompletableDeferred<Unit>()
        val staleAttemptedSend = CompletableDeferred<Unit>()
        val freshReceived = CompletableDeferred<Unit>()
        val triggers = MutableSharedFlow<Int>(extraBufferCapacity = 4)
        val currentDbValue = AtomicInteger(1)
        val received = Collections.synchronizedList(mutableListOf<Int>())

        val collectorJob = launch(start = CoroutineStart.UNDISPATCHED) {
            coordinator.observeDatabaseFlow {
                val sub = subCount.incrementAndGet()
                flow {
                    emit(currentDbValue.get())
                    if (sub == 1) {
                        triggers.collect { next ->
                            staleAttemptedSend.complete(Unit)
                            emit(next)
                        }
                    } else {
                        awaitCancellation()
                    }
                }
            }.collect { value ->
                received.add(value)
                if (value == 1 && pauseAfterFirst.compareAndSet(true, false)) {
                    firstProcessed.complete(Unit)
                    // Suspend collector so subsequent emission "2" waits on RENDEZVOUS send.
                    allowCollectorAdvance.await()
                }
                if (value == 3) {
                    freshReceived.complete(Unit)
                }
            }
        }

        firstProcessed.await()
        assertEquals(listOf(1), received)

        // Attempt to emit stale value "2" while collector is busy; RENDEZVOUS keeps send suspended.
        currentDbValue.set(2)
        assertTrue(triggers.tryEmit(2))
        staleAttemptedSend.await()
        runCurrent()
        assertEquals(listOf(1), received)

        // Request maintenance -> DRAINING cancels pending send(2) cleanly without deadlock.
        val maintEntered = CompletableDeferred<Unit>()
        val releaseMaint = CompletableDeferred<Unit>()
        val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
            coordinator.withMaintenance(timeoutMillis = 5_000L) {
                maintEntered.complete(Unit)
                releaseMaint.await()
            }
        }
        runCurrent()
        maintEntered.await()

        // Collector wakes up AFTER maintenance started, updates DB to 3, and exits maintenance.
        allowCollectorAdvance.complete(Unit)
        currentDbValue.set(3)
        releaseMaint.complete(Unit)
        maintJob.join()
        freshReceived.await()

        // Value "2" MUST NOT appear as a delayed stale emission after maintenance!
        assertEquals(listOf(1, 3), received)

        collectorJob.cancel()
        collectorJob.join()
        assertEquals(0, coordinator.activeOperationCount)
    }

    @Test
    fun `nested collect inside active withDatabaseOperation reuses lease without deadlocking`() = runBlocking {
        val coordinator = DatabaseOperationCoordinator(isMainThread = { false })

        val result = coordinator.withDatabaseOperation {
            assertEquals(1, coordinator.activeOperationCount)
            coordinator.observeDatabaseFlow {
                flowOf("inside-parent-lease")
            }.first()
        }

        assertEquals("inside-parent-lease", result)
        assertEquals(0, coordinator.activeOperationCount)
    }

    @Test
    fun `many concurrent flows across rapid maintenance cycles never deadlock or leak leases`() = runBlocking {
        withTimeout(10_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val flowCount = 12
            val activeVersion = AtomicInteger(0)
            val allSubscribedInitially = CompletableDeferred<Unit>()
            val subscribedCount = AtomicInteger(0)
            val latestPerFlow = Array(flowCount) { AtomicInteger(-1) }

            val jobs = List(flowCount) { idx ->
                launch(Dispatchers.Default) {
                    coordinator.observeDatabaseFlow {
                        flow {
                            val v = activeVersion.get()
                            emit(v)
                            if (v == 0 && subscribedCount.incrementAndGet() == flowCount) {
                                allSubscribedInitially.complete(Unit)
                            }
                            awaitCancellation()
                        }
                    }.collect { value ->
                        latestPerFlow[idx].set(value)
                    }
                }
            }

            allSubscribedInitially.await()
            assertEquals(flowCount, coordinator.activeOperationCount)

            repeat(5) { round ->
                val nextVersion = round + 1
                coordinator.withMaintenance(timeoutMillis = 5_000L) {
                    assertEquals(0, coordinator.activeOperationCount)
                    assertEquals(
                        DatabaseMaintenancePhase.MAINTENANCE_ACTIVE,
                        coordinator.maintenanceState.value.phase
                    )
                    activeVersion.set(nextVersion)
                }
            }

            // Wait deterministically until every flow re-subscribes and receives final version 5.
            while (latestPerFlow.any { it.get() != 5 }) {
                kotlinx.coroutines.yield()
            }
            assertEquals(flowCount, coordinator.activeOperationCount)

            jobs.forEach { it.cancel() }
            jobs.forEach { it.join() }
            assertEquals(0, coordinator.activeOperationCount)
            assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
        }
    }
}
