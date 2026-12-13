package com.nizamkhadijah.laundrymanagement.domain.numbering

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.OrderEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DocumentNumberAllocationException.BusinessNotFoundException
import com.nizamkhadijah.laundrymanagement.domain.model.DocumentNumberAllocationException.InvalidAllocationInputException
import com.nizamkhadijah.laundrymanagement.domain.model.DocumentNumberAllocationException.InvalidBusinessTimezoneException
import com.nizamkhadijah.laundrymanagement.domain.model.DocumentNumberAllocationException.SequenceConfigurationConflictException
import com.nizamkhadijah.laundrymanagement.domain.model.DocumentNumberAllocationException.SequenceExhaustedException
import com.nizamkhadijah.laundrymanagement.domain.model.DocumentNumberAllocationException.TransactionRequiredException
import com.nizamkhadijah.laundrymanagement.domain.model.DocumentNumberAllocationRequest
import com.nizamkhadijah.laundrymanagement.domain.model.DocumentType
import com.nizamkhadijah.laundrymanagement.domain.model.RegistrationStatus
import com.nizamkhadijah.laundrymanagement.domain.model.SequenceResetPolicy
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import java.io.File
import java.time.Instant
import java.util.Collections
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DocumentNumberSequenceAllocatorTest {

    private fun isolatedDbName(prefix: String): String = "${prefix}_${UUID.randomUUID()}.db"

    private fun deleteDbFiles(context: Context, dbName: String) {
        val dbFile = context.getDatabasePath(dbName)
        dbFile.delete()
        File("${dbFile.absolutePath}-wal").delete()
        File("${dbFile.absolutePath}-shm").delete()
    }

    private fun openFreshDb(context: Context, dbName: String): AppDatabase {
        return Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addCallback(AppDatabase.constraintCallback)
            .allowMainThreadQueries()
            .build()
    }

    private fun seedBusiness(
        db: AppDatabase,
        businessId: String = "biz-${UUID.randomUUID()}",
        timezone: String = "Asia/Jakarta"
    ): String {
        db.openHelper.writableDatabase.execSQL(
            """
            INSERT INTO businesses (
                id, central_business_id, business_name, owner_name, owner_phone,
                business_address, business_status, registration_status, identity_verified_at,
                business_timezone, created_at, updated_at
            ) VALUES (
                ?, NULL, 'Zamira Test', 'Nizam', NULL,
                NULL, ?, ?, NULL,
                ?, 1735689600000, 1735689600000
            )
            """.trimIndent(),
            arrayOf(businessId, BusinessStatus.ACTIVE.name, RegistrationStatus.LOCAL_ONLY.name, timezone)
        )
        return businessId
    }

    private fun seedOrderPrerequisites(db: AppDatabase, businessId: String): Pair<String, String> {
        val sqlite = db.openHelper.writableDatabase
        val ownerId = "usr-${UUID.randomUUID()}"
        val custId = "cust-${UUID.randomUUID()}"
        val hash = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000).hashPin("123456")
        sqlite.execSQL(
            """
            INSERT INTO users (
                id, business_id, display_name, phone, pin_hash, pin_salt,
                role, status, created_at, last_login_at, must_change_pin
            ) VALUES (?, ?, 'Owner', NULL, ?, ?, ?, ?, 1735689601000, NULL, 0)
            """.trimIndent(),
            arrayOf(ownerId, businessId, hash.pinHash, hash.pinSalt, UserRole.OWNER.name, UserStatus.ACTIVE.name)
        )
        sqlite.execSQL(
            """
            INSERT INTO customers (
                id, business_id, customer_number, name, normalized_name,
                phone, normalized_phone, address, notes, status, credit_limit_amount, created_at, updated_at
            ) VALUES (?, ?, 'C-1', 'Budi', 'budi', NULL, NULL, NULL, NULL, 'ACTIVE', 0, 1735689602000, 1735689602000)
            """.trimIndent(),
            arrayOf(custId, businessId)
        )
        return ownerId to custId
    }

    @Test
    fun `G3-01 G3-02 G3-03 allocates first, second, and month-boundary MONTHLY order numbers in business timezone`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("g3_monthly")
        try {
            val db = openFreshDb(context, dbName)
            try {
                val bizId = seedBusiness(db, timezone = "Asia/Jakarta")
                val allocator = DocumentNumberSequenceAllocator(db)

                // 2026-12-31 23:59:59+07:00 == 2026-12-31T16:59:59Z -> period 2026-12
                val decLastSecondUtc = Instant.parse("2026-12-31T16:59:59Z").toEpochMilli()
                // 2027-01-01 00:00:00+07:00 == 2026-12-31T17:00:00Z -> period 2027-01
                val janFirstSecondUtc = Instant.parse("2026-12-31T17:00:00Z").toEpochMilli()

                val first = db.runInTransaction(Callable {
                    allocator.allocateNextOrderNumber(bizId, decLastSecondUtc)
                })
                assertEquals("ORD-202612-000001", first.formattedNumber)
                assertEquals(1L, first.sequenceValue)
                assertEquals("2026-12", first.periodKey)

                val second = db.runInTransaction(Callable {
                    allocator.allocateNextOrderNumber(bizId, decLastSecondUtc)
                })
                assertEquals("ORD-202612-000002", second.formattedNumber)
                assertEquals(2L, second.sequenceValue)

                val nextMonthFirst = db.runInTransaction(Callable {
                    allocator.allocateNextOrderNumber(bizId, janFirstSecondUtc)
                })
                assertEquals("ORD-202701-000001", nextMonthFirst.formattedNumber)
                assertEquals(1L, nextMonthFirst.sequenceValue)
                assertEquals("2027-01", nextMonthFirst.periodKey)
            } finally {
                db.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }

    @Test
    fun `G3-04 G3-20 allocates YEARLY and NEVER formats, expands beyond padding without truncation, and gives non-ORDER no implicit ORD defaults`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("g3_yearly_never")
        try {
            val db = openFreshDb(context, dbName)
            try {
                val bizYearly = seedBusiness(db, businessId = "biz-yearly", timezone = "Asia/Jakarta")
                val bizNever = seedBusiness(db, businessId = "biz-never", timezone = "Asia/Jakarta")
                val bizReceipt = seedBusiness(db, businessId = "biz-receipt", timezone = "Asia/Jakarta")
                val allocator = DocumentNumberSequenceAllocator(db)
                val decUtc = Instant.parse("2026-12-15T10:00:00Z").toEpochMilli()

                val yearly = db.runInTransaction(Callable {
                    allocator.allocateNextOrderNumber(
                        businessId = bizYearly,
                        orderCreatedAtUtcMillis = decUtc,
                        paddingLength = 6,
                        resetPolicy = SequenceResetPolicy.YEARLY
                    )
                })
                assertEquals("ORD-2026-000001", yearly.formattedNumber)
                assertEquals("2026", yearly.periodKey)

                val never = db.runInTransaction(Callable {
                    allocator.allocateNextOrderNumber(
                        businessId = bizNever,
                        orderCreatedAtUtcMillis = decUtc,
                        paddingLength = 6,
                        resetPolicy = SequenceResetPolicy.NEVER
                    )
                })
                assertEquals("ORD-000001", never.formattedNumber)
                assertEquals("", never.periodKey)

                // Sequence overflow beyond padding_length must expand naturally and NEVER truncate
                db.openHelper.writableDatabase.execSQL(
                    """
                    INSERT INTO document_number_sequences (
                        id, business_id, document_type, period_key, prefix, next_number, padding_length, reset_policy, updated_at
                    ) VALUES (?, ?, 'ORDER', '2026-12', NULL, 1234567, 6, 'MONTHLY', ?)
                    """.trimIndent(),
                    arrayOf(UUID.randomUUID().toString(), bizReceipt, decUtc)
                )
                val wideOrder = db.runInTransaction(Callable {
                    allocator.allocateNextOrderNumber(bizReceipt, decUtc)
                })
                assertEquals("ORD-202612-1234567", wideOrder.formattedNumber)

                // Non-ORDER types receive NO implicit ORD prefix
                val receiptWithExplicitPrefix = db.runInTransaction(Callable {
                    allocator.allocateNext(
                        DocumentNumberAllocationRequest(
                            businessId = bizReceipt,
                            documentType = DocumentType.RECEIPT,
                            documentCreatedAtUtcMillis = decUtc,
                            prefix = "REC",
                            paddingLength = 5,
                            resetPolicy = SequenceResetPolicy.MONTHLY
                        )
                    )
                })
                assertEquals("REC-202612-00001", receiptWithExplicitPrefix.formattedNumber)
                assertEquals("REC", receiptWithExplicitPrefix.effectivePrefix)

                val paymentNoPrefix = db.runInTransaction(Callable {
                    allocator.allocateNext(
                        DocumentNumberAllocationRequest(
                            businessId = bizReceipt,
                            documentType = DocumentType.PAYMENT,
                            documentCreatedAtUtcMillis = decUtc,
                            prefix = null,
                            paddingLength = 4,
                            resetPolicy = SequenceResetPolicy.MONTHLY
                        )
                    )
                })
                assertEquals("202612-0001", paymentNoPrefix.formattedNumber)
                assertNull(paymentNoPrefix.effectivePrefix)
            } finally {
                db.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }

    @Test
    fun `G3-05 G3-06 G3-10 isolated transaction-level idempotency contract and cancelled source number retention`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("g3_idempotency_cancel")
        val payloadHashA = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
        val payloadHashB = "fedcba9876543210fedcba9876543210fedcba9876543210fedcba9876543210"
        try {
            val db = openFreshDb(context, dbName)
            try {
                val bizId = seedBusiness(db)
                val (ownerId, custId) = seedOrderPrerequisites(db, bizId)
                val allocator = DocumentNumberSequenceAllocator(db)
                val createdUtc = Instant.parse("2026-12-10T05:00:00Z").toEpochMilli()

                fun submitOrderHarness(idempotencyKey: String, payloadHash: String): String {
                    return db.runInTransaction(Callable {
                        val sqlite = db.openHelper.writableDatabase
                        var existingOrderNumber: String? = null
                        var existingPayloadHash: String? = null
                        sqlite.query(
                            "SELECT order_number, payload_hash FROM orders WHERE business_id = ? AND idempotency_key = ? LIMIT 1",
                            arrayOf(bizId, idempotencyKey)
                        ).use { c ->
                            if (c.moveToFirst()) {
                                existingOrderNumber = c.getString(0)
                                existingPayloadHash = c.getString(1)
                            }
                        }

                        if (existingOrderNumber != null) {
                            if (existingPayloadHash == payloadHash) {
                                // G3-05: Same key + same hash -> return original number WITHOUT incrementing G3
                                return@Callable existingOrderNumber!!
                            }
                            // G3-06: Same key + different hash -> conflict; abort without any write
                            throw IllegalStateException("IDEMPOTENCY_CONFLICT")
                        }

                        val allocated = allocator.allocateNextOrderNumber(bizId, createdUtc)
                        sqlite.execSQL(
                            """
                            INSERT INTO orders (
                                id, business_id, customer_id, order_number, idempotency_key, payload_hash,
                                order_status, payment_status, subtotal, discount_total, additional_fee_total, grand_total,
                                estimated_completion_at, actual_completed_at, handed_over_at, notes,
                                created_by_user_id, created_at, updated_at
                            ) VALUES (?, ?, ?, ?, ?, ?, 'RECEIVED', 'UNPAID', 10000, 0, 0, 10000, NULL, NULL, NULL, NULL, ?, ?, ?)
                            """.trimIndent(),
                            arrayOf(
                                UUID.randomUUID().toString(),
                                bizId,
                                custId,
                                allocated.formattedNumber,
                                idempotencyKey,
                                payloadHash,
                                ownerId,
                                createdUtc,
                                createdUtc
                            )
                        )
                        allocated.formattedNumber
                    })
                }

                // Initial commit
                val order1 = submitOrderHarness("idem-1", payloadHashA)
                assertEquals("ORD-202612-000001", order1)

                // G3-05: Retry same key + same hash -> same order number, sequence stays at next_number = 2
                val retried = submitOrderHarness("idem-1", payloadHashA)
                assertEquals(order1, retried)
                assertEquals(
                    2L,
                    db.documentNumberSequenceDao().getByKeySync(bizId, "ORDER", "2026-12")!!.nextNumber
                )

                // G3-06: Retry same key + different hash -> conflict, sequence stays at next_number = 2, 1 order row
                var conflictThrown = false
                try {
                    submitOrderHarness("idem-1", payloadHashB)
                } catch (e: IllegalStateException) {
                    conflictThrown = e.message == "IDEMPOTENCY_CONFLICT"
                }
                assertTrue(conflictThrown)
                assertEquals(
                    2L,
                    db.documentNumberSequenceDao().getByKeySync(bizId, "ORDER", "2026-12")!!.nextNumber
                )

                // G3-10: Cancelling committed order keeps ORD-202612-000001 permanently unavailable
                db.openHelper.writableDatabase.execSQL(
                    "UPDATE orders SET order_status = 'CANCELLED' WHERE business_id = ? AND order_number = ?",
                    arrayOf(bizId, order1)
                )
                val order2 = submitOrderHarness("idem-2", payloadHashA)
                assertEquals("ORD-202612-000002", order2)
            } finally {
                db.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }

    @Test
    fun `G3-07 failure after increment before source insert rolls back sequence atomically`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("g3_rollback")
        try {
            val db = openFreshDb(context, dbName)
            try {
                val bizId = seedBusiness(db)
                val allocator = DocumentNumberSequenceAllocator(db)
                val createdUtc = Instant.parse("2026-12-10T05:00:00Z").toEpochMilli()

                // Rollback on first allocation before commit leaves 0 rows
                var rolledBack1 = false
                try {
                    db.runInTransaction(Callable<Unit> {
                        val allocated = allocator.allocateNextOrderNumber(bizId, createdUtc)
                        assertEquals("ORD-202612-000001", allocated.formattedNumber)
                        throw IllegalStateException("Simulated failure before source insert")
                    })
                } catch (_: IllegalStateException) {
                    rolledBack1 = true
                }
                assertTrue(rolledBack1)
                assertNull(db.documentNumberSequenceDao().getByKeySync(bizId, "ORDER", "2026-12"))

                // Committed allocation #1 now succeeds with 000001
                val committed1 = db.runInTransaction(Callable {
                    allocator.allocateNextOrderNumber(bizId, createdUtc)
                })
                assertEquals("ORD-202612-000001", committed1.formattedNumber)

                // Subsequent failure (e.g. broken order FK/constraint) rolls back increment back to next_number = 2
                var rolledBack2 = false
                try {
                    db.runInTransaction(Callable<Unit> {
                        val candidate = allocator.allocateNextOrderNumber(bizId, createdUtc)
                        assertEquals("ORD-202612-000002", candidate.formattedNumber)
                        db.openHelper.writableDatabase.execSQL(
                            """
                            INSERT INTO orders (
                                id, business_id, customer_id, order_number, idempotency_key, payload_hash,
                                order_status, payment_status, subtotal, discount_total, additional_fee_total, grand_total,
                                estimated_completion_at, actual_completed_at, handed_over_at, notes,
                                created_by_user_id, created_at, updated_at
                            ) VALUES ('o-bad', ?, 'missing-customer', ?, 'k-bad', '00', 'RECEIVED', 'UNPAID', 0, 0, 0, 0, NULL, NULL, NULL, NULL, 'missing-user', ?, ?)
                            """.trimIndent(),
                            arrayOf(bizId, candidate.formattedNumber, createdUtc, createdUtc)
                        )
                    })
                } catch (_: SQLiteConstraintException) {
                    rolledBack2 = true
                }
                assertTrue(rolledBack2)
                assertEquals(
                    2L,
                    db.documentNumberSequenceDao().getByKeySync(bizId, "ORDER", "2026-12")!!.nextNumber
                )

                // Next committed allocation reclaims 000002 cleanly
                val committed2 = db.runInTransaction(Callable {
                    allocator.allocateNextOrderNumber(bizId, createdUtc)
                })
                assertEquals("ORD-202612-000002", committed2.formattedNumber)
            } finally {
                db.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }

    @Test
    fun `G3-08 force-close before commit leaves zero partial writes after reopen while committed writes persist`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("g3_force_close")
        val createdUtc = Instant.parse("2026-12-10T05:00:00Z").toEpochMilli()
        val payloadHash = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"

        try {
            val bizId: String
            val ownerId: String
            val custId: String

            // Step 1: Seed prerequisites and perform an UNCOMMITTED transaction (simulating process crash/force-close)
            val db1 = openFreshDb(context, dbName)
            try {
                bizId = seedBusiness(db1)
                val prereqs = seedOrderPrerequisites(db1, bizId)
                ownerId = prereqs.first
                custId = prereqs.second
                val allocator = DocumentNumberSequenceAllocator(db1)

                val sqlite = db1.openHelper.writableDatabase
                sqlite.beginTransaction()
                try {
                    val allocated = allocator.allocateNextOrderNumber(bizId, createdUtc)
                    assertEquals("ORD-202612-000001", allocated.formattedNumber)
                    // Notice: NO setTransactionSuccessful() before ending/closing (crash before commit)
                } finally {
                    sqlite.endTransaction()
                }
            } finally {
                db1.close()
            }

            // Reopen after uncommitted crash: neither order nor sequence row may exist
            val db2 = openFreshDb(context, dbName)
            try {
                assertNull(db2.documentNumberSequenceDao().getByKeySync(bizId, "ORDER", "2026-12"))
                assertEquals(0, runBlocking { db2.orderReferenceDao().countAllOrders() })

                // Commit sequence allocation + order insertion atomically
                val allocator = DocumentNumberSequenceAllocator(db2)
                db2.runInTransaction {
                    val allocated = allocator.allocateNextOrderNumber(bizId, createdUtc)
                    assertEquals("ORD-202612-000001", allocated.formattedNumber)
                    db2.openHelper.writableDatabase.execSQL(
                        """
                        INSERT INTO orders (
                            id, business_id, customer_id, order_number, idempotency_key, payload_hash,
                            order_status, payment_status, subtotal, discount_total, additional_fee_total, grand_total,
                            estimated_completion_at, actual_completed_at, handed_over_at, notes,
                            created_by_user_id, created_at, updated_at
                        ) VALUES (?, ?, ?, ?, 'idem-commit', ?, 'RECEIVED', 'UNPAID', 5000, 0, 0, 5000, NULL, NULL, NULL, NULL, ?, ?, ?)
                        """.trimIndent(),
                        arrayOf(UUID.randomUUID().toString(), bizId, custId, allocated.formattedNumber, payloadHash, ownerId, createdUtc, createdUtc)
                    )
                }
            } finally {
                db2.close()
            }

            // Reopen after commit: BOTH order and sequence next_number = 2 persist
            val db3 = openFreshDb(context, dbName)
            try {
                val seq = db3.documentNumberSequenceDao().getByKeySync(bizId, "ORDER", "2026-12")
                assertNotNull(seq)
                assertEquals(2L, seq!!.nextNumber)
                assertEquals(1, runBlocking { db3.orderReferenceDao().countAllOrders() })
            } finally {
                db3.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }

    @Test
    fun `G3-09 concurrent allocations across threads produce zero duplicates and strictly contiguous sequence`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("g3_concurrency")
        try {
            val db = openFreshDb(context, dbName)
            try {
                val bizId = seedBusiness(db)
                val allocator = DocumentNumberSequenceAllocator(db)
                val createdUtc = Instant.parse("2026-12-10T05:00:00Z").toEpochMilli()

                val threadCount = 8
                val allocationsPerThread = 10
                val executor = Executors.newFixedThreadPool(threadCount)
                val startGate = CountDownLatch(1)
                val allocatedValues = Collections.synchronizedList(mutableListOf<Long>())
                val formattedNumbers = Collections.synchronizedList(mutableListOf<String>())
                val errors = Collections.synchronizedList(mutableListOf<Throwable>())

                val futures = (0 until threadCount).map {
                    executor.submit {
                        startGate.await(5, TimeUnit.SECONDS)
                        repeat(allocationsPerThread) {
                            try {
                                val res = db.runInTransaction(Callable {
                                    allocator.allocateNextOrderNumber(bizId, createdUtc)
                                })
                                allocatedValues.add(res.sequenceValue)
                                formattedNumbers.add(res.formattedNumber)
                            } catch (t: Throwable) {
                                errors.add(t)
                            }
                        }
                    }
                }
                startGate.countDown()
                futures.forEach { it.get(30, TimeUnit.SECONDS) }
                executor.shutdown()

                assertTrue("Unexpected concurrency errors: $errors", errors.isEmpty())
                val totalExpected = threadCount * allocationsPerThread
                assertEquals(totalExpected, allocatedValues.size)
                assertEquals(totalExpected, formattedNumbers.toSet().size)
                assertEquals((1L..totalExpected.toLong()).toList(), allocatedValues.sorted())
                assertEquals(
                    totalExpected + 1L,
                    db.documentNumberSequenceDao().getByKeySync(bizId, "ORDER", "2026-12")!!.nextNumber
                )
            } finally {
                db.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }

    @Test
    fun `G3-11 G3-12 uses business timezone over differing device timezone and fails closed on missing or invalid timezone and outside transaction`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("g3_timezone")
        val originalDefaultTz = TimeZone.getDefault()
        try {
            // Set device TZ to UTC-8 while business is UTC+9
            TimeZone.setDefault(TimeZone.getTimeZone("America/Los_Angeles"))

            val db = openFreshDb(context, dbName)
            try {
                val jayapuraBiz = seedBusiness(db, businessId = "biz-jayapura", timezone = "Asia/Jayapura")
                val invalidTzBiz = seedBusiness(db, businessId = "biz-bad-tz", timezone = "Invalid/Timezone")
                val blankTzBiz = seedBusiness(db, businessId = "biz-blank-tz", timezone = "   ")
                val allocator = DocumentNumberSequenceAllocator(db)

                // 2026-12-31T15:30:00Z:
                // - In America/Los_Angeles (UTC-8): 2026-12-31 07:30 -> 2026-12
                // - In Asia/Jayapura (UTC+9):       2027-01-01 00:30 -> 2027-01
                val instantUtc = Instant.parse("2026-12-31T15:30:00Z").toEpochMilli()

                val allocated = db.runInTransaction(Callable {
                    allocator.allocateNextOrderNumber(jayapuraBiz, instantUtc)
                })
                assertEquals("2027-01", allocated.periodKey)
                assertEquals("ORD-202701-000001", allocated.formattedNumber)

                // Missing / invalid / blank timezones fail closed with NO fallback and NO row creation
                listOf(
                    invalidTzBiz to InvalidBusinessTimezoneException::class.java,
                    blankTzBiz to InvalidBusinessTimezoneException::class.java,
                    "missing-biz" to BusinessNotFoundException::class.java
                ).forEach { (targetBiz, expectedEx) ->
                    var caught: Throwable? = null
                    try {
                        db.runInTransaction {
                            allocator.allocateNextOrderNumber(targetBiz, instantUtc)
                        }
                    } catch (t: Throwable) {
                        caught = t
                    }
                    assertTrue("Expected ${expectedEx.simpleName}, got $caught", expectedEx.isInstance(caught))
                    assertEquals(0, db.documentNumberSequenceDao().countByBusinessSync(targetBiz))
                }

                // Calling outside caller-owned Room transaction fails closed
                var outsideTxRejected = false
                try {
                    allocator.allocateNextOrderNumber(jayapuraBiz, instantUtc)
                } catch (_: TransactionRequiredException) {
                    outsideTxRejected = true
                }
                assertTrue(outsideTxRejected)

                // Disabled OTHER and invalid inputs fail closed in allocator
                var otherRejected = false
                try {
                    db.runInTransaction {
                        allocator.allocateNext(
                            DocumentNumberAllocationRequest(
                                businessId = jayapuraBiz,
                                documentType = DocumentType.OTHER,
                                documentCreatedAtUtcMillis = instantUtc,
                                prefix = null,
                                paddingLength = 6,
                                resetPolicy = SequenceResetPolicy.MONTHLY
                            )
                        )
                    }
                } catch (_: InvalidAllocationInputException) {
                    otherRejected = true
                }
                assertTrue(otherRejected)
            } finally {
                db.close()
            }
        } finally {
            TimeZone.setDefault(originalDefaultTz)
            deleteDbFiles(context, dbName)
        }
    }

    @Test
    fun `G3-14 G3-17 G3-19 equivalent ORD-NULL config, sentinel Long MAX_VALUE exhaustion, and unused period reconciliation enforcement`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = isolatedDbName("g3_reconcile_sentinel")
        try {
            val db = openFreshDb(context, dbName)
            try {
                val bizEquiv = seedBusiness(db, businessId = "biz-equiv")
                val bizUnusedConflict = seedBusiness(db, businessId = "biz-reconcile")
                val bizSentinel = seedBusiness(db, businessId = "biz-sentinel")
                val allocator = DocumentNumberSequenceAllocator(db)
                val decUtc = Instant.parse("2026-12-10T05:00:00Z").toEpochMilli()
                val janUtc = Instant.parse("2027-01-10T05:00:00Z").toEpochMilli()

                // G3-14: First allocation with prefix = null ('ORD'), then explicit 'ORD' in next period succeeds
                val first = db.runInTransaction(Callable {
                    allocator.allocateNextOrderNumber(bizEquiv, decUtc, prefix = null)
                })
                assertEquals("ORD-202612-000001", first.formattedNumber)
                val second = db.runInTransaction(Callable {
                    allocator.allocateNextOrderNumber(bizEquiv, janUtc, prefix = "ORD")
                })
                assertEquals("ORD-202701-000001", second.formattedNumber)

                // Mismatched config on already-frozen business+type throws SQLiteConstraintException from G3 freeze trigger and rolls back
                var dbRejectedFrozenMismatch = false
                try {
                    db.runInTransaction {
                        allocator.allocateNextOrderNumber(bizEquiv, decUtc, paddingLength = 8)
                    }
                } catch (_: SQLiteConstraintException) {
                    dbRejectedFrozenMismatch = true
                }
                assertTrue(dbRejectedFrozenMismatch)
                assertEquals(
                    2L,
                    db.documentNumberSequenceDao().getByKeySync(bizEquiv, "ORDER", "2026-12")!!.nextNumber
                )

                // Mismatched config on same-period unused row throws SequenceConfigurationConflictException and rolls back increment
                val bizSingleUnused = seedBusiness(db, businessId = "biz-single-unused")
                db.openHelper.writableDatabase.execSQL(
                    """
                    INSERT INTO document_number_sequences (
                        id, business_id, document_type, period_key, prefix, next_number, padding_length, reset_policy, updated_at
                    ) VALUES ('single-unused', ?, 'ORDER', '2026-12', NULL, 1, 8, 'MONTHLY', ?)
                    """.trimIndent(),
                    arrayOf(bizSingleUnused, decUtc)
                )
                var conflictOnSamePeriod = false
                try {
                    db.runInTransaction {
                        allocator.allocateNextOrderNumber(bizSingleUnused, decUtc, paddingLength = 6)
                    }
                } catch (_: SequenceConfigurationConflictException) {
                    conflictOnSamePeriod = true
                }
                assertTrue(conflictOnSamePeriod)
                assertEquals(
                    1L,
                    db.documentNumberSequenceDao().getByKeySync(bizSingleUnused, "ORDER", "2026-12")!!.nextNumber
                )

                // G3-19: Pre-existing unused row (next_number = 1) with padding = 8 while allocating period with padding = 6 MUST BE REJECTED
                val sqlite = db.openHelper.writableDatabase
                sqlite.execSQL(
                    """
                    INSERT INTO document_number_sequences (
                        id, business_id, document_type, period_key, prefix, next_number, padding_length, reset_policy, updated_at
                    ) VALUES ('unused-2026-11', ?, 'ORDER', '2026-11', NULL, 1, 8, 'MONTHLY', ?)
                    """.trimIndent(),
                    arrayOf(bizUnusedConflict, decUtc)
                )
                var unusedMismatchRejected = false
                try {
                    db.runInTransaction {
                        allocator.allocateNextOrderNumber(bizUnusedConflict, decUtc, paddingLength = 6)
                    }
                } catch (_: SQLiteConstraintException) {
                    unusedMismatchRejected = true
                }
                assertTrue("G3-19 must reject first allocation while another unused period row disagrees", unusedMismatchRejected)
                assertNull(db.documentNumberSequenceDao().getByKeySync(bizUnusedConflict, "ORDER", "2026-12"))

                // Reconcile the unused period row -> allocation then succeeds
                sqlite.execSQL(
                    "UPDATE document_number_sequences SET padding_length = 6, updated_at = ? WHERE id = 'unused-2026-11'",
                    arrayOf(decUtc + 1)
                )
                val afterReconcile = db.runInTransaction(Callable {
                    allocator.allocateNextOrderNumber(bizUnusedConflict, decUtc, paddingLength = 6)
                })
                assertEquals("ORD-202612-000001", afterReconcile.formattedNumber)

                // G3-17: Largest allocatable value is Long.MAX_VALUE - 1; next_number becomes Long.MAX_VALUE sentinel; subsequent call fails closed
                sqlite.execSQL(
                    """
                    INSERT INTO document_number_sequences (
                        id, business_id, document_type, period_key, prefix, next_number, padding_length, reset_policy, updated_at
                    ) VALUES ('sentinel-row', ?, 'ORDER', '2026-12', NULL, 9223372036854775806, 6, 'MONTHLY', ?)
                    """.trimIndent(),
                    arrayOf(bizSentinel, decUtc)
                )
                val maxAllocatable = db.runInTransaction(Callable {
                    allocator.allocateNextOrderNumber(bizSentinel, decUtc)
                })
                assertEquals(Long.MAX_VALUE - 1L, maxAllocatable.sequenceValue)
                assertEquals("ORD-202612-9223372036854775806", maxAllocatable.formattedNumber)
                assertEquals(
                    Long.MAX_VALUE,
                    db.documentNumberSequenceDao().getByKeySync(bizSentinel, "ORDER", "2026-12")!!.nextNumber
                )

                var exhaustedThrown = false
                try {
                    db.runInTransaction {
                        allocator.allocateNextOrderNumber(bizSentinel, decUtc)
                    }
                } catch (_: SequenceExhaustedException) {
                    exhaustedThrown = true
                }
                assertTrue("Sentinel Long.MAX_VALUE must fail closed and never allocate", exhaustedThrown)
                assertEquals(
                    Long.MAX_VALUE,
                    db.documentNumberSequenceDao().getByKeySync(bizSentinel, "ORDER", "2026-12")!!.nextNumber
                )
            } finally {
                db.close()
            }
        } finally {
            deleteDbFiles(context, dbName)
        }
    }
}
