package com.nizamkhadijah.laundrymanagement.data.local.dao

import android.content.Context
import android.database.sqlite.SQLiteException
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.entity.AccountTransactionEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerCreditTransactionEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerDepositTransactionEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.FinancialTransactionEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.PaymentCreditAllocationEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.PaymentDepositAllocationEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.PaymentEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.PaymentOrderAllocationEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.PaymentSettlementEntity
import com.nizamkhadijah.laundrymanagement.data.repository.DomainDPaymentDaoWriteAccess
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentTestFixture.DEFAULT_TIME_MS
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentTestFixture.openInMemoryDb
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentTestFixture.seedStandardPaymentTenant
import java.lang.reflect.Modifier
import java.util.concurrent.Callable
import kotlin.reflect.KClass
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(RepositoryOnlyPaymentDaoWrite::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PaymentDaoContractTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var writeAccess: DomainDPaymentDaoWriteAccess

    private val hashA = "a".repeat(64)
    private val hashB = "b".repeat(64)

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = openInMemoryDb(context)
        writeAccess = PaymentRepositoryImpl.acquireWriteAccessForTesting()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `DAO reads and writes are strictly tenant-scoped across businesses`() {
        val tenantA = seedStandardPaymentTenant(db, suffix = "ta")
        val tenantB = seedStandardPaymentTenant(db, suffix = "tb")

        val settlementA = PaymentSettlementEntity(
            id = "stl-a",
            businessId = tenantA.businessId,
            settlementNumber = "STL-202601-000001",
            idempotencyKey = "idem-stl-shared",
            payloadHash = hashA,
            settlementStatus = "OPEN",
            createdByUserId = tenantA.ownerId,
            createdAt = DEFAULT_TIME_MS
        )
        db.paymentSettlementDao().insertSync(writeAccess, settlementA)

        val paymentA = PaymentEntity(
            id = "pay-a",
            businessId = tenantA.businessId,
            paymentNumber = "PAY-202601-000001",
            idempotencyKey = "idem-pay-shared",
            payloadHash = hashB,
            settlementId = settlementA.id,
            payerCustomerId = tenantA.customerId,
            paymentMethodId = tenantA.cashMethodId,
            financialAccountId = tenantA.cashAccountId,
            payerName = "Sari",
            payerType = "CUSTOMER",
            receivedAmount = 50_000L,
            changeAmount = 0L,
            netReceivedAmount = 50_000L,
            paymentStatus = "PENDING",
            receivedByUserId = tenantA.cashierUserId,
            receivedAt = DEFAULT_TIME_MS
        )
        db.paymentDao().insertSync(writeAccess, paymentA)

        // Tenant A sees its records; Tenant B gets null/empty even with matching ID or idempotency key
        assertNotNull(db.paymentSettlementDao().getByIdInBusinessSync(tenantA.businessId, settlementA.id))
        assertNull(db.paymentSettlementDao().getByIdInBusinessSync(tenantB.businessId, settlementA.id))
        assertNull(db.paymentSettlementDao().getByIdempotencyKeySync(tenantB.businessId, settlementA.idempotencyKey))

        assertNotNull(db.paymentDao().getByIdInBusinessSync(tenantA.businessId, paymentA.id))
        assertNull(db.paymentDao().getByIdInBusinessSync(tenantB.businessId, paymentA.id))
        assertNull(db.paymentDao().getByIdempotencyKeySync(tenantB.businessId, paymentA.idempotencyKey))
        assertTrue(db.paymentDao().listPaginatedHistorySync(tenantB.businessId, 50, 0).isEmpty())

        assertTrue(db.paymentMethodDao().listActiveByBusinessSync(tenantA.businessId).all { it.businessId == tenantA.businessId })
        assertTrue(db.financialAccountDao().listActiveByBusinessSync(tenantA.businessId).all { it.businessId == tenantA.businessId })
        assertNull(db.financialAccountDao().getByIdInBusinessSync(tenantB.businessId, tenantA.cashAccountId))
        assertNull(db.paymentMethodDao().getByIdInBusinessSync(tenantB.businessId, tenantA.cashMethodId))
    }

    @Test
    fun `cross-business foreign keys on payment, settlement, and allocations are rejected by SQLite`() {
        val tenantA = seedStandardPaymentTenant(db, suffix = "fka")
        val tenantB = seedStandardPaymentTenant(db, suffix = "fkb")

        val settlementA = PaymentSettlementEntity(
            id = "stl-fka",
            businessId = tenantA.businessId,
            settlementNumber = "STL-202601-000001",
            idempotencyKey = "idem-fka",
            payloadHash = hashA,
            settlementStatus = "OPEN",
            createdByUserId = tenantA.ownerId,
            createdAt = DEFAULT_TIME_MS
        )
        db.paymentSettlementDao().insertSync(writeAccess, settlementA)

        // Payment in tenantA referencing tenantB's paymentMethodId / financialAccountId must fail FK check
        assertAborted("cross-business method FK") {
            db.paymentDao().insertSync(
                writeAccess,
                PaymentEntity(
                    id = "pay-fk-method",
                    businessId = tenantA.businessId,
                    paymentNumber = "PAY-202601-000001",
                    idempotencyKey = "idem-fk-method",
                    payloadHash = hashA,
                    settlementId = settlementA.id,
                    payerCustomerId = tenantA.customerId,
                    paymentMethodId = tenantB.cashMethodId,
                    financialAccountId = tenantA.cashAccountId,
                    payerType = "CUSTOMER",
                    receivedAmount = 10_000L,
                    changeAmount = 0L,
                    netReceivedAmount = 10_000L,
                    paymentStatus = "PENDING",
                    receivedByUserId = tenantA.ownerId,
                    receivedAt = DEFAULT_TIME_MS
                )
            )
        }

        // Payment in tenantA referencing tenantB's settlement must fail
        assertAborted("cross-business settlement FK") {
            db.paymentDao().insertSync(
                writeAccess,
                PaymentEntity(
                    id = "pay-fk-stl",
                    businessId = tenantB.businessId,
                    paymentNumber = "PAY-202601-000001",
                    idempotencyKey = "idem-fk-stl",
                    payloadHash = hashA,
                    settlementId = settlementA.id,
                    payerCustomerId = tenantB.customerId,
                    paymentMethodId = tenantB.cashMethodId,
                    financialAccountId = tenantB.cashAccountId,
                    payerType = "CUSTOMER",
                    receivedAmount = 10_000L,
                    changeAmount = 0L,
                    netReceivedAmount = 10_000L,
                    paymentStatus = "PENDING",
                    receivedByUserId = tenantB.ownerId,
                    receivedAt = DEFAULT_TIME_MS
                )
            )
        }

        // Valid payment + D7 + D8 in tenantA, then D4 referencing tenantB's order must fail FK check
        val paymentA = PaymentEntity(
            id = "pay-fka-valid",
            businessId = tenantA.businessId,
            paymentNumber = "PAY-202601-000002",
            idempotencyKey = "idem-fka-valid",
            payloadHash = hashA,
            settlementId = settlementA.id,
            payerCustomerId = tenantA.customerId,
            paymentMethodId = tenantA.cashMethodId,
            financialAccountId = tenantA.cashAccountId,
            payerType = "CUSTOMER",
            receivedAmount = 20_000L,
            changeAmount = 0L,
            netReceivedAmount = 20_000L,
            paymentStatus = "PENDING",
            receivedByUserId = tenantA.ownerId,
            receivedAt = DEFAULT_TIME_MS
        )
        db.paymentDao().insertSync(writeAccess, paymentA)
        val ftA = FinancialTransactionEntity(
            id = "ft-fka-valid",
            businessId = tenantA.businessId,
            transactionType = "PAYMENT",
            paymentId = paymentA.id,
            amount = 20_000L,
            direction = "IN",
            status = "POSTED",
            idempotencyKey = "ft-idem-fka",
            createdAt = DEFAULT_TIME_MS
        )
        db.financialTransactionDao().insertSync(writeAccess, ftA)
        db.accountTransactionDao().insertSync(
            writeAccess,
            AccountTransactionEntity(
                id = "at-fka-valid",
                businessId = tenantA.businessId,
                financialTransactionId = ftA.id,
                financialAccountId = tenantA.cashAccountId,
                direction = "IN",
                amount = 20_000L,
                balanceAfter = 520_000L,
                createdAt = DEFAULT_TIME_MS
            )
        )

        assertAborted("cross-business order FK on D4") {
            db.paymentOrderAllocationDao().insertSync(
                writeAccess,
                PaymentOrderAllocationEntity(
                    id = "d4-cross-order",
                    businessId = tenantA.businessId,
                    paymentId = paymentA.id,
                    orderId = tenantB.orderId,
                    allocatedAmount = 20_000L,
                    allocationStatus = "PENDING",
                    approvalRequired = 1,
                    requestedByUserId = tenantA.ownerId,
                    createdAt = DEFAULT_TIME_MS
                )
            )
        }
    }

    @Test
    fun `canonical triggers reject illegal lifecycle transitions and enforce D7 D8 D4 D5 D6 contracts`() {
        val t = seedStandardPaymentTenant(db, suffix = "lc", orderGrandTotal = 50_000L)

        // D3A must start OPEN
        assertAborted("D3A direct COMPLETED insert") {
            db.paymentSettlementDao().insertSync(
                writeAccess,
                PaymentSettlementEntity(
                    id = "stl-bad",
                    businessId = t.businessId,
                    settlementNumber = "STL-BAD",
                    idempotencyKey = "idem-stl-bad",
                    payloadHash = hashA,
                    settlementStatus = "COMPLETED",
                    createdByUserId = t.ownerId,
                    createdAt = DEFAULT_TIME_MS
                )
            )
        }

        val stl = PaymentSettlementEntity(
            id = "stl-lc",
            businessId = t.businessId,
            settlementNumber = "STL-202601-000001",
            idempotencyKey = "idem-stl-lc",
            payloadHash = hashA,
            settlementStatus = "OPEN",
            createdByUserId = t.ownerId,
            createdAt = DEFAULT_TIME_MS
        )
        db.paymentSettlementDao().insertSync(writeAccess, stl)

        // Empty OPEN settlement cannot complete
        assertAborted("empty settlement completion") {
            db.paymentSettlementDao().markCompletedSync(writeAccess, t.businessId, stl.id, t.ownerId, DEFAULT_TIME_MS)
        }

        // D3 must start PENDING (direct CONFIRMED aborted)
        assertAborted("D3 direct CONFIRMED insert") {
            db.paymentDao().insertSync(
                writeAccess,
                PaymentEntity(
                    id = "pay-bad-conf",
                    businessId = t.businessId,
                    paymentNumber = "PAY-BAD",
                    idempotencyKey = "idem-pay-bad",
                    payloadHash = hashA,
                    settlementId = stl.id,
                    payerCustomerId = t.customerId,
                    paymentMethodId = t.cashMethodId,
                    financialAccountId = t.cashAccountId,
                    payerType = "CUSTOMER",
                    receivedAmount = 50_000L,
                    changeAmount = 0L,
                    netReceivedAmount = 50_000L,
                    paymentStatus = "CONFIRMED",
                    receivedByUserId = t.ownerId,
                    receivedAt = DEFAULT_TIME_MS
                )
            )
        }

        // Non-cash payment with non-zero change aborted
        assertAborted("non-cash change != 0") {
            db.paymentDao().insertSync(
                writeAccess,
                PaymentEntity(
                    id = "pay-bad-chg",
                    businessId = t.businessId,
                    paymentNumber = "PAY-BAD-CHG",
                    idempotencyKey = "idem-pay-chg",
                    payloadHash = hashA,
                    settlementId = stl.id,
                    payerCustomerId = t.customerId,
                    paymentMethodId = t.transferMethodId,
                    financialAccountId = t.bankAccountId,
                    payerType = "CUSTOMER",
                    receivedAmount = 50_000L,
                    changeAmount = 5_000L,
                    netReceivedAmount = 45_000L,
                    paymentStatus = "PENDING",
                    receivedByUserId = t.ownerId,
                    receivedAt = DEFAULT_TIME_MS
                )
            )
        }

        val pay = PaymentEntity(
            id = "pay-lc",
            businessId = t.businessId,
            paymentNumber = "PAY-202601-000001",
            idempotencyKey = "idem-pay-lc",
            payloadHash = hashA,
            settlementId = stl.id,
            payerCustomerId = t.customerId,
            paymentMethodId = t.cashMethodId,
            financialAccountId = t.cashAccountId,
            payerType = "CUSTOMER",
            receivedAmount = 60_000L,
            changeAmount = 10_000L,
            netReceivedAmount = 50_000L,
            paymentStatus = "PENDING",
            receivedByUserId = t.cashierUserId,
            receivedAt = DEFAULT_TIME_MS
        )
        db.paymentDao().insertSync(writeAccess, pay)

        // Confirming D3 without D7/D8 fails
        assertAborted("D3 confirm without D7/D8") {
            db.paymentDao().markConfirmedSync(writeAccess, t.businessId, pay.id, t.ownerId, DEFAULT_TIME_MS)
        }

        // D7 amount mismatch fails
        assertAborted("D7 amount mismatch") {
            db.financialTransactionDao().insertSync(
                writeAccess,
                FinancialTransactionEntity(
                    id = "ft-bad-amt",
                    businessId = t.businessId,
                    transactionType = "PAYMENT",
                    paymentId = pay.id,
                    amount = 49_000L,
                    direction = "IN",
                    status = "POSTED",
                    idempotencyKey = "ft-bad-amt",
                    createdAt = DEFAULT_TIME_MS
                )
            )
        }

        // D7 OUT direction on PAYMENT fails
        assertAborted("D7 wrong direction") {
            db.financialTransactionDao().insertSync(
                writeAccess,
                FinancialTransactionEntity(
                    id = "ft-bad-dir",
                    businessId = t.businessId,
                    transactionType = "PAYMENT",
                    paymentId = pay.id,
                    amount = 50_000L,
                    direction = "OUT",
                    status = "POSTED",
                    idempotencyKey = "ft-bad-dir",
                    createdAt = DEFAULT_TIME_MS
                )
            )
        }

        // D7 D20 supplier_payment_id blocked
        assertAborted("D7 supplier_payment_id D20 guard") {
            db.financialTransactionDao().insertSync(
                writeAccess,
                FinancialTransactionEntity(
                    id = "ft-d20",
                    businessId = t.businessId,
                    transactionType = "PAYMENT",
                    supplierPaymentId = "sup-pay-1",
                    amount = 50_000L,
                    direction = "IN",
                    status = "POSTED",
                    idempotencyKey = "ft-d20",
                    createdAt = DEFAULT_TIME_MS
                )
            )
        }

        // Insert valid POSTED D7
        val ft = FinancialTransactionEntity(
            id = "ft-lc",
            businessId = t.businessId,
            transactionType = "PAYMENT",
            paymentId = pay.id,
            amount = 50_000L,
            direction = "IN",
            status = "POSTED",
            idempotencyKey = "ft-lc",
            createdAt = DEFAULT_TIME_MS
        )
        db.financialTransactionDao().insertSync(writeAccess, ft)

        // D8 account mismatch & amount mismatch rejected
        assertAborted("D8 account mismatch") {
            db.accountTransactionDao().insertSync(
                writeAccess,
                AccountTransactionEntity(
                    id = "at-bad-acc",
                    businessId = t.businessId,
                    financialTransactionId = ft.id,
                    financialAccountId = t.bankAccountId,
                    direction = "IN",
                    amount = 50_000L,
                    balanceAfter = 1_050_000L,
                    createdAt = DEFAULT_TIME_MS
                )
            )
        }
        assertAborted("D8 amount mismatch") {
            db.accountTransactionDao().insertSync(
                writeAccess,
                AccountTransactionEntity(
                    id = "at-bad-amt",
                    businessId = t.businessId,
                    financialTransactionId = ft.id,
                    financialAccountId = t.cashAccountId,
                    direction = "IN",
                    amount = 10_000L,
                    balanceAfter = 510_000L,
                    createdAt = DEFAULT_TIME_MS
                )
            )
        }

        // Insert valid D8
        db.accountTransactionDao().insertSync(
            writeAccess,
            AccountTransactionEntity(
                id = "at-lc",
                businessId = t.businessId,
                financialTransactionId = ft.id,
                financialAccountId = t.cashAccountId,
                direction = "IN",
                amount = 50_000L,
                balanceAfter = 550_000L,
                createdAt = DEFAULT_TIME_MS
            )
        )

        // D4 with wrong approval_required (1 on same customer) rejected
        assertAborted("D4 wrong approval_required") {
            db.paymentOrderAllocationDao().insertSync(
                writeAccess,
                PaymentOrderAllocationEntity(
                    id = "d4-bad-flag",
                    businessId = t.businessId,
                    paymentId = pay.id,
                    orderId = t.orderId,
                    allocatedAmount = 50_000L,
                    allocationStatus = "PENDING",
                    approvalRequired = 1,
                    requestedByUserId = t.cashierUserId,
                    createdAt = DEFAULT_TIME_MS
                )
            )
        }

        // D4 exceeding net_received_amount rejected (order grandTotal = 50k, split with deposit 30k + order 25k)
        val depTx = CustomerDepositTransactionEntity(
            id = "d16-lc",
            businessId = t.businessId,
            depositId = t.depositId,
            transactionType = "TOP_UP",
            direction = "IN",
            amount = 30_000L,
            sourcePaymentId = pay.id,
            settlementId = stl.id,
            createdByUserId = t.cashierUserId,
            createdAt = DEFAULT_TIME_MS
        )
        db.runInTransaction(
            Callable {
                db.paymentDepositAllocationDao().insertDepositTransactionSync(writeAccess, depTx)
                db.paymentDepositAllocationDao().insertAllocationSync(
                    writeAccess,
                    PaymentDepositAllocationEntity(
                        id = "d5-lc",
                        businessId = t.businessId,
                        paymentId = pay.id,
                        depositTransactionId = depTx.id,
                        allocatedAmount = 30_000L,
                        createdAt = DEFAULT_TIME_MS
                    )
                )
            }
        )

        // Duplicate TOP_UP for same (business, payment, deposit) violates ux_d16_topup_payment_deposit
        assertAborted("duplicate D16 TOP_UP for same payment+deposit") {
            db.paymentDepositAllocationDao().insertDepositTransactionSync(
                writeAccess,
                depTx.copy(id = "d16-dup", amount = 5_000L)
            )
        }

        assertAborted("D4 allocation exceeding remaining net_received_amount") {
            db.paymentOrderAllocationDao().insertSync(
                writeAccess,
                PaymentOrderAllocationEntity(
                    id = "d4-over",
                    businessId = t.businessId,
                    paymentId = pay.id,
                    orderId = t.orderId,
                    allocatedAmount = 25_000L,
                    allocationStatus = "CONFIRMED",
                    approvalRequired = 0,
                    requestedByUserId = t.cashierUserId,
                    createdAt = DEFAULT_TIME_MS
                )
            )
        }

        // Complete valid D4 + confirm payment + complete settlement
        val credTx = CustomerCreditTransactionEntity(
            id = "d19-lc",
            businessId = t.businessId,
            creditId = t.creditId,
            transactionType = "TOP_UP",
            direction = "IN",
            amount = 10_000L,
            sourcePaymentId = pay.id,
            settlementId = stl.id,
            createdByUserId = t.cashierUserId,
            createdAt = DEFAULT_TIME_MS
        )
        db.runInTransaction(
            Callable {
                db.paymentCreditAllocationDao().insertCreditTransactionSync(writeAccess, credTx)
                db.paymentCreditAllocationDao().insertAllocationSync(
                    writeAccess,
                    PaymentCreditAllocationEntity(
                        id = "d6-lc",
                        businessId = t.businessId,
                        paymentId = pay.id,
                        creditTransactionId = credTx.id,
                        allocatedAmount = 10_000L,
                        createdAt = DEFAULT_TIME_MS
                    )
                )
                db.paymentOrderAllocationDao().insertSync(
                    writeAccess,
                    PaymentOrderAllocationEntity(
                        id = "d4-ok",
                        businessId = t.businessId,
                        paymentId = pay.id,
                        orderId = t.orderId,
                        allocatedAmount = 10_000L,
                        allocationStatus = "CONFIRMED",
                        approvalRequired = 0,
                        requestedByUserId = t.cashierUserId,
                        createdAt = DEFAULT_TIME_MS
                    )
                )
                assertEquals(
                    1,
                    db.paymentDao().markConfirmedSync(writeAccess, t.businessId, pay.id, t.cashierUserId, DEFAULT_TIME_MS)
                )
                assertEquals(
                    1,
                    db.paymentSettlementDao().markCompletedSync(writeAccess, t.businessId, stl.id, t.cashierUserId, DEFAULT_TIME_MS)
                )
            }
        )

        // Completed settlement cannot be cancelled or updated
        assertEquals(0, db.paymentSettlementDao().markCancelledSync(writeAccess, t.businessId, stl.id))
        assertAborted("immutable completed settlement") {
            db.openHelper.writableDatabase.execSQL(
                "UPDATE payment_settlements SET notes = 'tamper' WHERE id = ?",
                arrayOf(stl.id)
            )
        }
    }

    @Test
    fun `append-only ledger tables block raw SQL update or delete and DAOs expose zero mutating delete or ledger update methods`() {
        val t = seedStandardPaymentTenant(db, suffix = "ao")
        val stl = PaymentSettlementEntity(
            id = "stl-ao",
            businessId = t.businessId,
            settlementNumber = "STL-202601-000001",
            idempotencyKey = "idem-stl-ao",
            payloadHash = hashA,
            settlementStatus = "OPEN",
            createdByUserId = t.ownerId,
            createdAt = DEFAULT_TIME_MS
        )
        val pay = PaymentEntity(
            id = "pay-ao",
            businessId = t.businessId,
            paymentNumber = "PAY-202601-000001",
            idempotencyKey = "idem-pay-ao",
            payloadHash = hashA,
            settlementId = stl.id,
            payerCustomerId = t.customerId,
            paymentMethodId = t.cashMethodId,
            financialAccountId = t.cashAccountId,
            payerType = "CUSTOMER",
            receivedAmount = 20_000L,
            changeAmount = 0L,
            netReceivedAmount = 20_000L,
            paymentStatus = "PENDING",
            receivedByUserId = t.ownerId,
            receivedAt = DEFAULT_TIME_MS
        )
        val ft = FinancialTransactionEntity(
            id = "ft-ao",
            businessId = t.businessId,
            transactionType = "PAYMENT",
            paymentId = pay.id,
            amount = 20_000L,
            direction = "IN",
            status = "POSTED",
            idempotencyKey = "ft-ao",
            createdAt = DEFAULT_TIME_MS
        )
        val at = AccountTransactionEntity(
            id = "at-ao",
            businessId = t.businessId,
            financialTransactionId = ft.id,
            financialAccountId = t.cashAccountId,
            direction = "IN",
            amount = 20_000L,
            balanceAfter = 520_000L,
            createdAt = DEFAULT_TIME_MS
        )
        val d16 = CustomerDepositTransactionEntity(
            id = "d16-ao",
            businessId = t.businessId,
            depositId = t.depositId,
            transactionType = "TOP_UP",
            direction = "IN",
            amount = 10_000L,
            sourcePaymentId = pay.id,
            settlementId = stl.id,
            createdByUserId = t.ownerId,
            createdAt = DEFAULT_TIME_MS
        )
        val d5 = PaymentDepositAllocationEntity(
            id = "d5-ao",
            businessId = t.businessId,
            paymentId = pay.id,
            depositTransactionId = d16.id,
            allocatedAmount = 10_000L,
            createdAt = DEFAULT_TIME_MS
        )
        val d19 = CustomerCreditTransactionEntity(
            id = "d19-ao",
            businessId = t.businessId,
            creditId = t.creditId,
            transactionType = "TOP_UP",
            direction = "IN",
            amount = 10_000L,
            sourcePaymentId = pay.id,
            settlementId = stl.id,
            createdByUserId = t.ownerId,
            createdAt = DEFAULT_TIME_MS
        )
        val d6 = PaymentCreditAllocationEntity(
            id = "d6-ao",
            businessId = t.businessId,
            paymentId = pay.id,
            creditTransactionId = d19.id,
            allocatedAmount = 10_000L,
            createdAt = DEFAULT_TIME_MS
        )
        db.runInTransaction(
            Callable {
                db.paymentSettlementDao().insertSync(writeAccess, stl)
                db.paymentDao().insertSync(writeAccess, pay)
                db.financialTransactionDao().insertSync(writeAccess, ft)
                db.accountTransactionDao().insertSync(writeAccess, at)
                db.paymentDepositAllocationDao().insertDepositTransactionSync(writeAccess, d16)
                db.paymentDepositAllocationDao().insertAllocationSync(writeAccess, d5)
                db.paymentCreditAllocationDao().insertCreditTransactionSync(writeAccess, d19)
                db.paymentCreditAllocationDao().insertAllocationSync(writeAccess, d6)
                db.paymentDao().markConfirmedSync(writeAccess, t.businessId, pay.id, t.ownerId, DEFAULT_TIME_MS)
            }
        )

        val writable = db.openHelper.writableDatabase
        assertAborted("D8 update") {
            writable.execSQL("UPDATE account_transactions SET amount = 1 WHERE id = ?", arrayOf(at.id))
        }
        assertAborted("D8 delete") {
            writable.execSQL("DELETE FROM account_transactions WHERE id = ?", arrayOf(at.id))
        }
        assertAborted("D7 delete") {
            writable.execSQL("DELETE FROM financial_transactions WHERE id = ?", arrayOf(ft.id))
        }
        assertAborted("D5 update") {
            writable.execSQL("UPDATE payment_deposit_allocations SET allocated_amount = 1 WHERE id = ?", arrayOf(d5.id))
        }
        assertAborted("D5 delete") {
            writable.execSQL("DELETE FROM payment_deposit_allocations WHERE id = ?", arrayOf(d5.id))
        }
        assertAborted("D6 update") {
            writable.execSQL("UPDATE payment_credit_allocations SET allocated_amount = 1 WHERE id = ?", arrayOf(d6.id))
        }
        assertAborted("D6 delete") {
            writable.execSQL("DELETE FROM payment_credit_allocations WHERE id = ?", arrayOf(d6.id))
        }
        assertAborted("D16 update") {
            writable.execSQL("UPDATE customer_deposit_transactions SET amount = 1 WHERE id = ?", arrayOf(d16.id))
        }
        assertAborted("D19 update") {
            writable.execSQL("UPDATE customer_credit_transactions SET amount = 1 WHERE id = ?", arrayOf(d19.id))
        }

        // Reflection check: payment DAOs must NEVER expose @Delete/@Update or delete/update ledger methods
        val daoClasses: List<KClass<*>> = listOf(
            FinancialAccountDao::class,
            PaymentMethodDao::class,
            PaymentSettlementDao::class,
            PaymentDao::class,
            PaymentOrderAllocationDao::class,
            PaymentDepositAllocationDao::class,
            PaymentCreditAllocationDao::class,
            FinancialTransactionDao::class,
            AccountTransactionDao::class
        )
        val appDbReturnTypes = AppDatabase::class.java.declaredMethods.map { it.returnType }.toSet()
        daoClasses.forEach { daoClass ->
            assertTrue("${daoClass.simpleName} must be exposed on AppDatabase", appDbReturnTypes.contains(daoClass.java))
            assertNotNull(Class.forName("${daoClass.java.name}_Impl"))
            val forbiddenDeleteNames = daoClass.java.declaredMethods
                .map { it.name }
                .filter { name ->
                    name.contains("delete", ignoreCase = true) ||
                        name.contains("purge", ignoreCase = true) ||
                        name.contains("truncate", ignoreCase = true)
                }
            assertTrue("Unexpected delete methods on ${daoClass.simpleName}: $forbiddenDeleteNames", forbiddenDeleteNames.isEmpty())
        }

        listOf(
            AccountTransactionDao::class,
            FinancialTransactionDao::class,
            PaymentDepositAllocationDao::class,
            PaymentCreditAllocationDao::class
        ).forEach { ledgerDao ->
            val updateNames = ledgerDao.java.declaredMethods
                .map { it.name }
                .filter { it.contains("update", ignoreCase = true) }
            assertFalse("Append-only ${ledgerDao.simpleName} must not expose update: $updateNames", updateNames.isNotEmpty())
        }

        // Verify orders.payment_status mutation lives on OrderDao (protected raw primitive + private witness)
        // and NOT on PaymentOrderAllocationDao.
        val d4OrderUpdateMethods = PaymentOrderAllocationDao::class.java.declaredMethods
            .map { it.name }
            .filter { it.contains("order", ignoreCase = true) && it.contains("update", ignoreCase = true) }
        assertTrue("PaymentOrderAllocationDao must not mutate orders table: $d4OrderUpdateMethods", d4OrderUpdateMethods.isEmpty())

        val orderRawMethod = OrderDao::class.java.declaredMethods
            .single { it.name.substringBefore('$') == "updateOrderPaymentStatusRawSync" }
        assertTrue(Modifier.isProtected(orderRawMethod.modifiers))
        assertFalse(Modifier.isPublic(orderRawMethod.modifiers))

        assertTrue(Modifier.isFinal(PaymentRepositoryImpl::class.java.modifiers))
        val orderStatusWitnessClass = Class.forName(
            "com.nizamkhadijah.laundrymanagement.data.repository.DomainDOrderPaymentStatusWriteAccess"
        )
        val paymentOrderStatusWitness = PaymentRepositoryImpl::class.java.declaredClasses
            .single { orderStatusWitnessClass.isAssignableFrom(it) }
        assertTrue(Modifier.isPrivate(paymentOrderStatusWitness.modifiers))
    }

    private fun assertAborted(label: String, block: () -> Unit) {
        var failed = false
        try {
            block()
        } catch (_: SQLiteException) {
            failed = true
        }
        assertTrue("Expected SQLite abort for [$label], but succeeded", failed)
    }
}
