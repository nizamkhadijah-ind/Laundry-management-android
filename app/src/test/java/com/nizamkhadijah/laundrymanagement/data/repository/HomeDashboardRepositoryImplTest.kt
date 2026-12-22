package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.domain.dashboard.HomeDashboardReadResult
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.numbering.DocumentNumberSequenceAllocator
import com.nizamkhadijah.laundrymanagement.domain.order.OrderStatus
import com.nizamkhadijah.laundrymanagement.domain.order.PaymentStatus
import com.nizamkhadijah.laundrymanagement.domain.payment.ConfirmNonCashPaymentRequest
import com.nizamkhadijah.laundrymanagement.domain.payment.CreatePaymentComponentInput
import com.nizamkhadijah.laundrymanagement.domain.payment.CreateSettlementWithPaymentsRequest
import com.nizamkhadijah.laundrymanagement.domain.payment.OrderAllocationInput
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentAllocationsInput
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentMutationResult
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentPayerType
import com.nizamkhadijah.laundrymanagement.domain.payment.RejectPendingPaymentRequest
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HomeDashboardRepositoryImplTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var sessionStore: ProcessAuthSessionStore
    private lateinit var clockMillis: AtomicLong
    private lateinit var paymentRepo: PaymentRepositoryImpl
    private lateinit var homeRepo: HomeDashboardRepositoryImpl

    private val jakartaZone = ZoneId.of("Asia/Jakarta")
    private val makassarZone = ZoneId.of("Asia/Makassar")
    private val todayLocalDate = LocalDate.of(2026, 6, 15)
    private val todayStartJakarta = todayLocalDate.atStartOfDay(jakartaZone).toInstant().toEpochMilli()
    private val tomorrowStartJakarta = todayLocalDate.plusDays(1).atStartOfDay(jakartaZone).toInstant().toEpochMilli()
    private val todayNoonJakarta = todayLocalDate.atTime(12, 0).atZone(jakartaZone).toInstant().toEpochMilli()
    private val yesterdayNoonJakarta = todayLocalDate.minusDays(1).atTime(12, 0).atZone(jakartaZone).toInstant().toEpochMilli()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = PaymentTestFixture.openInMemoryDb(context)
        sessionStore = ProcessAuthSessionStore()
        clockMillis = AtomicLong(todayNoonJakarta)
        paymentRepo = PaymentRepositoryImpl(
            database = db,
            sessionStore = sessionStore,
            documentNumberSequenceAllocator = DocumentNumberSequenceAllocator(db),
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
            ioDispatcher = testDispatcher,
            utcTimeProvider = { clockMillis.get() }
        )
        homeRepo = HomeDashboardRepositoryImpl(
            database = db,
            sessionStore = sessionStore,
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
            ioDispatcher = testDispatcher,
            utcTimeProvider = { clockMillis.get() }
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `empty business returns Rp0 and 0 without error`() = runTest(testDispatcher) {
        val t = PaymentTestFixture.seedStandardPaymentTenant(db, suffix = "empty")
        updateOrderCreatedAt(t.businessId, t.orderId, yesterdayNoonJakarta)
        updateOrderCreatedAt(t.businessId, t.secondOrderId, yesterdayNoonJakarta)
        sessionStore.markAuthenticated(t.businessId, t.ownerId, UserRole.OWNER, t.ownerSessionId)

        assertEquals(HomeDashboardReadResult.Success(0L), homeRepo.getConfirmedCashInToday())
        assertEquals(HomeDashboardReadResult.Success(0), homeRepo.getOrdersCreatedTodayCount())
    }

    @Test
    fun `cash in counts confirmed cash and non-cash today ignores pending rejected and change`() = runTest(testDispatcher) {
        val t = PaymentTestFixture.seedStandardPaymentTenant(
            db,
            suffix = "mix",
            orderGrandTotal = 300_000L,
            secondOrderGrandTotal = 200_000L
        )
        val order3 = "ord-3-mix"
        val order4 = "ord-4-mix"
        PaymentTestFixture.seedOrder(db, order3, t.businessId, t.customerId, t.ownerId, 100_000L)
        PaymentTestFixture.seedOrder(db, order4, t.businessId, t.customerId, t.ownerId, 100_000L)
        sessionStore.markAuthenticated(t.businessId, t.ownerId, UserRole.OWNER, t.ownerSessionId)

        // 1. Direct cash payment with change: received 100k, change 25k -> net 75k (partial vs grand_total 300k).
        clockMillis.set(todayStartJakarta + 10_000L)
        val cashPay = paymentRepo.createSettlementWithPayments(
            CreateSettlementWithPaymentsRequest(
                settlementIdempotencyKey = "stl-cash-change",
                components = listOf(
                    CreatePaymentComponentInput(
                        idempotencyKey = "cmp-cash-change",
                        paymentMethodId = t.cashMethodId,
                        financialAccountId = t.cashAccountId,
                        payerType = PaymentPayerType.CUSTOMER,
                        payerCustomerId = t.customerId,
                        receivedAmount = 100_000L,
                        changeAmount = 25_000L,
                        allocations = PaymentAllocationsInput(
                            orderAllocations = listOf(OrderAllocationInput(t.orderId, 75_000L))
                        )
                    )
                )
            )
        )
        assertTrue("Expected cashPay success, got $cashPay", cashPay is PaymentMutationResult.Success)

        // 2. Non-cash payment received YESTERDAY, confirmed TODAY -> must count TODAY (50k).
        clockMillis.set(yesterdayNoonJakarta)
        val transferPendingYesterday = paymentRepo.createSettlementWithPayments(
            CreateSettlementWithPaymentsRequest(
                settlementIdempotencyKey = "stl-trf-yday",
                components = listOf(
                    CreatePaymentComponentInput(
                        idempotencyKey = "cmp-trf-yday",
                        paymentMethodId = t.transferMethodId,
                        financialAccountId = t.bankAccountId,
                        payerType = PaymentPayerType.CUSTOMER,
                        payerCustomerId = t.customerId,
                        receivedAmount = 50_000L,
                        changeAmount = 0L,
                        allocations = PaymentAllocationsInput()
                    )
                )
            )
        )
        assertTrue("Expected pending transfer success, got $transferPendingYesterday", transferPendingYesterday is PaymentMutationResult.Success)
        val transferPaymentId = (transferPendingYesterday as PaymentMutationResult.Success).data.payments.single().id

        clockMillis.set(todayNoonJakarta)
        val confirmResult = paymentRepo.confirmNonCashPayment(
            ConfirmNonCashPaymentRequest(
                paymentId = transferPaymentId,
                idempotencyKey = "cfm-trf-today",
                allocations = PaymentAllocationsInput(
                    orderAllocations = listOf(OrderAllocationInput(t.orderId, 50_000L))
                )
            )
        )
        assertTrue("Expected confirm success, got $confirmResult", confirmResult is PaymentMutationResult.Success)

        // 3. PENDING non-cash payment today -> ignored.
        val pendingToday = paymentRepo.createSettlementWithPayments(
            CreateSettlementWithPaymentsRequest(
                settlementIdempotencyKey = "stl-pending-today",
                components = listOf(
                    CreatePaymentComponentInput(
                        idempotencyKey = "cmp-pending-today",
                        paymentMethodId = t.qrisMethodId,
                        financialAccountId = t.bankAccountId,
                        payerType = PaymentPayerType.CUSTOMER,
                        payerCustomerId = t.customerId,
                        receivedAmount = 40_000L,
                        changeAmount = 0L,
                        allocations = PaymentAllocationsInput()
                    )
                )
            )
        )
        assertTrue("Expected pending QRIS success, got $pendingToday", pendingToday is PaymentMutationResult.Success)

        // 4. REJECTED non-cash payment today -> ignored.
        val toReject = paymentRepo.createSettlementWithPayments(
            CreateSettlementWithPaymentsRequest(
                settlementIdempotencyKey = "stl-reject-today",
                components = listOf(
                    CreatePaymentComponentInput(
                        idempotencyKey = "cmp-reject-today",
                        paymentMethodId = t.transferMethodId,
                        financialAccountId = t.bankAccountId,
                        payerType = PaymentPayerType.CUSTOMER,
                        payerCustomerId = t.customerId,
                        receivedAmount = 60_000L,
                        changeAmount = 0L,
                        allocations = PaymentAllocationsInput()
                    )
                )
            )
        )
        assertTrue("Expected reject-candidate success, got $toReject", toReject is PaymentMutationResult.Success)
        val rejectPaymentId = (toReject as PaymentMutationResult.Success).data.payments.single().id
        val rejectResult = paymentRepo.rejectPendingPayment(RejectPendingPaymentRequest(paymentId = rejectPaymentId))
        assertTrue("Expected reject success, got $rejectResult", rejectResult is PaymentMutationResult.Success)

        // 5. Confirmed cash payment with TWO order allocations (20k + 30k = 50k) -> must count 50k ONCE, not doubled.
        val multiAllocPay = paymentRepo.createSettlementWithPayments(
            CreateSettlementWithPaymentsRequest(
                settlementIdempotencyKey = "stl-multi-alloc",
                components = listOf(
                    CreatePaymentComponentInput(
                        idempotencyKey = "cmp-multi-alloc",
                        paymentMethodId = t.cashMethodId,
                        financialAccountId = t.cashAccountId,
                        payerType = PaymentPayerType.CUSTOMER,
                        payerCustomerId = t.customerId,
                        receivedAmount = 50_000L,
                        changeAmount = 0L,
                        allocations = PaymentAllocationsInput(
                            orderAllocations = listOf(
                                OrderAllocationInput(t.orderId, 20_000L),
                                OrderAllocationInput(order3, 30_000L)
                            )
                        )
                    )
                )
            )
        )
        assertTrue("Expected multiAllocPay success, got $multiAllocPay", multiAllocPay is PaymentMutationResult.Success)

        // Total confirmed today = 75_000 + 50_000 + 50_000 = 175_000.
        clockMillis.set(todayNoonJakarta)
        assertEquals(HomeDashboardReadResult.Success(175_000L), homeRepo.getConfirmedCashInToday())

        // Yesterday must NOT include the payment confirmed today!
        clockMillis.set(yesterdayNoonJakarta)
        assertEquals(HomeDashboardReadResult.Success(0L), homeRepo.getConfirmedCashInToday())
    }

    @Test
    fun `cash in respects exact start and end-of-day UTC boundaries`() = runTest(testDispatcher) {
        val t = PaymentTestFixture.seedStandardPaymentTenant(db, suffix = "bnd", orderGrandTotal = 500_000L)
        sessionStore.markAuthenticated(t.businessId, t.ownerId, UserRole.OWNER, t.ownerSessionId)

        // Before start of today (excluded).
        createCashPaymentAt(t, "before", todayStartJakarta - 1L, 11_000L)
        // Exact start of today (included).
        createCashPaymentAt(t, "start", todayStartJakarta, 20_000L)
        // 1 ms before tomorrow start (included).
        createCashPaymentAt(t, "end-minus-1", tomorrowStartJakarta - 1L, 30_000L)
        // Exact start of tomorrow (excluded).
        createCashPaymentAt(t, "next-start", tomorrowStartJakarta, 40_000L)

        clockMillis.set(todayNoonJakarta)
        assertEquals(HomeDashboardReadResult.Success(50_000L), homeRepo.getConfirmedCashInToday())
    }

    @Test
    fun `orders today counts all statuses inside half-open day boundaries and excludes other days`() = runTest(testDispatcher) {
        val t = PaymentTestFixture.seedStandardPaymentTenant(db, suffix = "ord")
        // Move seeded orders to yesterday.
        updateOrderCreatedAt(t.businessId, t.orderId, todayStartJakarta - 1L)
        updateOrderCreatedAt(t.businessId, t.secondOrderId, tomorrowStartJakarta)

        val statuses = listOf(
            OrderStatus.RECEIVED to PaymentStatus.UNPAID,
            OrderStatus.IN_PROGRESS to PaymentStatus.PARTIAL,
            OrderStatus.READY_FOR_HANDOVER to PaymentStatus.PAID,
            OrderStatus.PARTIALLY_HANDED_OVER to PaymentStatus.PARTIAL,
            OrderStatus.HANDED_OVER to PaymentStatus.PAID,
            OrderStatus.CANCELLED to PaymentStatus.UNPAID
        )
        statuses.forEachIndexed { index, (orderStatus, paymentStatus) ->
            val orderId = "t$index-ord-stat"
            PaymentTestFixture.seedOrder(
                db = db,
                orderId = orderId,
                businessId = t.businessId,
                customerId = t.customerId,
                createdByUserId = t.ownerId,
                grandTotal = 25_000L,
                orderStatus = orderStatus,
                paymentStatus = paymentStatus
            )
            val createdAt = when (index) {
                0 -> todayStartJakarta
                statuses.lastIndex -> tomorrowStartJakarta - 1L
                else -> todayNoonJakarta + index * 1_000L
            }
            updateOrderCreatedAt(t.businessId, orderId, createdAt)
        }

        sessionStore.markAuthenticated(t.businessId, t.ownerId, UserRole.OWNER, t.ownerSessionId)
        clockMillis.set(todayNoonJakarta)

        assertEquals(HomeDashboardReadResult.Success(statuses.size), homeRepo.getOrdersCreatedTodayCount())
    }

    @Test
    fun `business timezone determines which local day a UTC timestamp belongs to`() = runTest(testDispatcher) {
        val t = PaymentTestFixture.seedStandardPaymentTenant(db, suffix = "tz", orderGrandTotal = 500_000L)
        // Instant: 2026-06-15 16:30:00 UTC
        // In Asia/Jakarta (UTC+7): 2026-06-15 23:30:00 -> June 15
        // In Asia/Makassar (UTC+8): 2026-06-16 00:30:00 -> June 16
        val testInstantUtc = Instant.parse("2026-06-15T16:30:00Z").toEpochMilli()
        val orderOnBoundary = "ord-tz-boundary"
        PaymentTestFixture.seedOrder(db, orderOnBoundary, t.businessId, t.customerId, t.ownerId, 50_000L)
        updateOrderCreatedAt(t.businessId, orderOnBoundary, testInstantUtc)
        updateOrderCreatedAt(t.businessId, t.orderId, yesterdayNoonJakarta)
        updateOrderCreatedAt(t.businessId, t.secondOrderId, yesterdayNoonJakarta)

        sessionStore.markAuthenticated(t.businessId, t.ownerId, UserRole.OWNER, t.ownerSessionId)
        createCashPaymentAt(t, "tz-pay", testInstantUtc, 88_000L)

        // Clock is 2026-06-15 12:00 UTC (19:00 WIB / 20:00 WITA — June 15 in both zones).
        val queryClockUtc = Instant.parse("2026-06-15T12:00:00Z").toEpochMilli()
        clockMillis.set(queryClockUtc)

        // In Asia/Jakarta, 16:30Z is still June 15 -> INCLUDED.
        updateBusinessTimezone(t.businessId, jakartaZone.id)
        assertEquals(HomeDashboardReadResult.Success(88_000L), homeRepo.getConfirmedCashInToday())
        assertEquals(HomeDashboardReadResult.Success(1), homeRepo.getOrdersCreatedTodayCount())

        // In Asia/Makassar, 16:30Z is already June 16 -> EXCLUDED from June 15!
        updateBusinessTimezone(t.businessId, makassarZone.id)
        assertEquals(HomeDashboardReadResult.Success(0L), homeRepo.getConfirmedCashInToday())
        assertEquals(HomeDashboardReadResult.Success(0), homeRepo.getOrdersCreatedTodayCount())

        // Verify range helper directly for Makassar.
        val makassarRange = HomeDashboardRepositoryImpl.computeBusinessDayUtcRange(queryClockUtc, makassarZone)
        assertEquals(
            LocalDate.of(2026, 6, 15).atStartOfDay(makassarZone).toInstant().toEpochMilli(),
            makassarRange.startUtcMillis
        )
        assertEquals(
            LocalDate.of(2026, 6, 16).atStartOfDay(makassarZone).toInstant().toEpochMilli(),
            makassarRange.endUtcMillis
        )
    }

    @Test
    fun `employee can read today metrics while unauthenticated session and other business are blocked`() = runTest(testDispatcher) {
        val bizA = PaymentTestFixture.seedStandardPaymentTenant(db, suffix = "scopa", orderGrandTotal = 100_000L)
        val bizB = PaymentTestFixture.seedStandardPaymentTenant(db, suffix = "scopb", orderGrandTotal = 100_000L)
        updateOrderCreatedAt(bizA.businessId, bizA.orderId, todayNoonJakarta)
        updateOrderCreatedAt(bizA.businessId, bizA.secondOrderId, yesterdayNoonJakarta)
        updateOrderCreatedAt(bizB.businessId, bizB.orderId, todayNoonJakarta)
        updateOrderCreatedAt(bizB.businessId, bizB.secondOrderId, todayNoonJakarta)

        sessionStore.markAuthenticated(bizA.businessId, bizA.ownerId, UserRole.OWNER, bizA.ownerSessionId)
        createCashPaymentAt(bizA, "a-pay", todayNoonJakarta, 35_000L)

        sessionStore.markAuthenticated(bizB.businessId, bizB.ownerId, UserRole.OWNER, bizB.ownerSessionId)
        createCashPaymentAt(bizB, "b-pay", todayNoonJakarta, 99_000L)

        // Employee in bizA (even without PAYMENT_RECEIVE permission) can read bizA's summary only.
        sessionStore.markAuthenticated(
            bizA.businessId,
            bizA.cashierNoPermUserId,
            UserRole.EMPLOYEE,
            bizA.cashierNoPermSessionId
        )
        clockMillis.set(todayNoonJakarta)
        assertEquals(HomeDashboardReadResult.Success(35_000L), homeRepo.getConfirmedCashInToday())
        assertEquals(HomeDashboardReadResult.Success(1), homeRepo.getOrdersCreatedTodayCount())

        // Inactive user or unauthenticated session returns AuthorizationFailure, never 0.
        sessionStore.clear()
        assertTrue(homeRepo.getConfirmedCashInToday() is HomeDashboardReadResult.AuthorizationFailure)
        assertTrue(homeRepo.getOrdersCreatedTodayCount() is HomeDashboardReadResult.AuthorizationFailure)

        val inactiveUserId = "usr-inactive-scopa"
        val inactiveSessId = "sess-inactive-scopa"
        PaymentTestFixture.seedUser(db, inactiveUserId, bizA.businessId, UserRole.EMPLOYEE, UserStatus.INACTIVE, "Off")
        PaymentTestFixture.seedSession(db, inactiveSessId, bizA.businessId, inactiveUserId)
        sessionStore.markAuthenticated(bizA.businessId, inactiveUserId, UserRole.EMPLOYEE, inactiveSessId)
        assertTrue(homeRepo.getConfirmedCashInToday() is HomeDashboardReadResult.AuthorizationFailure)
        assertTrue(homeRepo.getOrdersCreatedTodayCount() is HomeDashboardReadResult.AuthorizationFailure)
    }

    private suspend fun createCashPaymentAt(
        t: PaymentTestFixture.PaymentTenantSeed,
        key: String,
        timestampMillis: Long,
        amount: Long
    ) {
        clockMillis.set(timestampMillis)
        val res = paymentRepo.createSettlementWithPayments(
            CreateSettlementWithPaymentsRequest(
                settlementIdempotencyKey = "stl-$key-${UUID.randomUUID()}",
                components = listOf(
                    CreatePaymentComponentInput(
                        idempotencyKey = "cmp-$key-${UUID.randomUUID()}",
                        paymentMethodId = t.cashMethodId,
                        financialAccountId = t.cashAccountId,
                        payerType = PaymentPayerType.CUSTOMER,
                        payerCustomerId = t.customerId,
                        receivedAmount = amount,
                        changeAmount = 0L,
                        allocations = PaymentAllocationsInput(
                            orderAllocations = listOf(OrderAllocationInput(t.orderId, amount))
                        )
                    )
                )
            )
        )
        assertTrue("Expected cash payment $key success, got $res", res is PaymentMutationResult.Success)
    }

    private fun updateOrderCreatedAt(businessId: String, orderId: String, createdAt: Long) {
        db.openHelper.writableDatabase.execSQL(
            "UPDATE orders SET created_at = ? WHERE business_id = ? AND id = ?",
            arrayOf<Any>(createdAt, businessId, orderId)
        )
    }

    private fun updateBusinessTimezone(businessId: String, timezoneId: String) {
        db.openHelper.writableDatabase.execSQL(
            "UPDATE businesses SET business_timezone = ? WHERE id = ?",
            arrayOf<Any>(timezoneId, businessId)
        )
    }
}
