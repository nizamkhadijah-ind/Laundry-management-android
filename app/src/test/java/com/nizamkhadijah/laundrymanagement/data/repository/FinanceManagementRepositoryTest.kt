package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentTestFixture.DEFAULT_TIME_MS
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentTestFixture.openInMemoryDb
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentTestFixture.seedStandardPaymentTenant
import com.nizamkhadijah.laundrymanagement.domain.finance.AccountAdjustmentCategory
import com.nizamkhadijah.laundrymanagement.domain.finance.CreateAccountAdjustmentInput
import com.nizamkhadijah.laundrymanagement.domain.finance.CreateAccountTransferInput
import com.nizamkhadijah.laundrymanagement.domain.finance.CreateExpenseInput
import com.nizamkhadijah.laundrymanagement.domain.finance.CreateOwnerFundingInput
import com.nizamkhadijah.laundrymanagement.domain.finance.CustomerBalanceTxDirection
import com.nizamkhadijah.laundrymanagement.domain.finance.FinanceMutationResult
import com.nizamkhadijah.laundrymanagement.domain.finance.FinanceReadResult
import com.nizamkhadijah.laundrymanagement.domain.finance.OwnerFundingType
import com.nizamkhadijah.laundrymanagement.domain.finance.RecordCashCountInput
import com.nizamkhadijah.laundrymanagement.domain.finance.SaveExpenseCategoryInput
import com.nizamkhadijah.laundrymanagement.domain.finance.SaveFinancialAccountInput
import com.nizamkhadijah.laundrymanagement.domain.finance.SavePaymentMethodInput
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.numbering.DocumentNumberSequenceAllocator
import com.nizamkhadijah.laundrymanagement.domain.payment.FinancialAccountType
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentMethodType
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FinanceManagementRepositoryTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var sessionStore: ProcessAuthSessionStore
    private lateinit var mgmtRepo: FinanceManagementRepositoryImpl

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = openInMemoryDb(context)
        sessionStore = ProcessAuthSessionStore()
        mgmtRepo = FinanceManagementRepositoryImpl(
            database = db,
            sessionStore = sessionStore,
            documentNumberSequenceAllocator = DocumentNumberSequenceAllocator(db),
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
            ioDispatcher = Dispatchers.IO,
            utcTimeProvider = { DEFAULT_TIME_MS + 60_000L }
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `owner manages accounts expenses transfers adjustments funding petty cash count and reconciliation while employee is denied`() = runBlocking {
        val t = seedStandardPaymentTenant(db, suffix = "mg1", orderGrandTotal = 50_000L, cashOpeningBalance = 500_000L)

        // Employee denied expenses & cash count (OWNER_ONLY)
        sessionStore.markAuthenticated(t.businessId, t.cashierUserId, UserRole.EMPLOYEE, t.cashierSessionId)
        val empCat = mgmtRepo.saveExpenseCategory(SaveExpenseCategoryInput(categoryCode = "EMP", categoryName = "Denied"))
        assertTrue(empCat is FinanceMutationResult.AuthorizationFailure)
        val empCount = mgmtRepo.recordCashCount(
            RecordCashCountInput(financialAccountId = t.cashAccountId, physicalAmount = 490_000L, reason = "Coba hitung")
        )
        assertTrue(empCount is FinanceMutationResult.AuthorizationFailure)

        // Owner flows
        sessionStore.markAuthenticated(t.businessId, t.ownerId, UserRole.OWNER, t.ownerSessionId)

        val newAcc = mgmtRepo.saveFinancialAccount(
            SaveFinancialAccountInput(
                accountCode = "EW-OVO",
                accountName = "OVO Kas",
                accountType = FinancialAccountType.EWALLET,
                openingBalance = 0L
            )
        )
        assertTrue("Expected Success, got $newAcc", newAcc is FinanceMutationResult.Success)
        val methodRes = mgmtRepo.savePaymentMethod(
            SavePaymentMethodInput(
                methodCode = "EW-OVO-PAY",
                methodName = "OVO",
                methodType = PaymentMethodType.EWALLET,
                requiresManualConfirmation = true,
                defaultAccountId = (newAcc as FinanceMutationResult.Success).data.account.id
            )
        )
        assertTrue("Expected Success, got $methodRes", methodRes is FinanceMutationResult.Success)

        val catRes = mgmtRepo.saveExpenseCategory(
            SaveExpenseCategoryInput(categoryCode = "OPS-DET", categoryName = "Deterjen")
        )
        assertTrue("Expected Success, got $catRes", catRes is FinanceMutationResult.Success)
        val catId = (catRes as FinanceMutationResult.Success).data.id

        // Expense paid immediately
        val expRes = mgmtRepo.createExpense(
            CreateExpenseInput(
                categoryId = catId,
                description = "Beli deterjen cair",
                totalAmount = 50_000L,
                payImmediately = true,
                paymentAccountId = t.cashAccountId,
                paymentMethodId = t.cashMethodId
            )
        )
        assertTrue("Expected Success, got $expRes", expRes is FinanceMutationResult.Success)

        // Account transfer with fee posting
        val trRes = mgmtRepo.createAndCompleteAccountTransfer(
            CreateAccountTransferInput(
                fromAccountId = t.cashAccountId,
                toAccountId = t.bankAccountId,
                transferAmount = 100_000L,
                transferFee = 2_500L,
                transferReason = "Setor tunai harian",
                idempotencyKey = "tr-daily-1",
                feeExpenseCategoryId = catId,
                feePaymentMethodId = t.cashMethodId
            )
        )
        assertTrue("Expected Success, got $trRes", trRes is FinanceMutationResult.Success)

        // Adjustment + post
        val adjRes = mgmtRepo.createAccountAdjustment(
            CreateAccountAdjustmentInput(
                financialAccountId = t.cashAccountId,
                direction = CustomerBalanceTxDirection.IN,
                category = AccountAdjustmentCategory.DATA_CORRECTION,
                amount = 10_000L,
                reason = "Koreksi selisih nota",
                postImmediately = true
            )
        )
        assertTrue("Expected Success, got $adjRes", adjRes is FinanceMutationResult.Success)

        // Owner funding + post
        val fundRes = mgmtRepo.createOwnerFunding(
            CreateOwnerFundingInput(
                financialAccountId = t.cashAccountId,
                type = OwnerFundingType.CAPITAL_CONTRIBUTION,
                amount = 200_000L,
                description = "Tambah modal operasional",
                idempotencyKey = "fund-1",
                postImmediately = true
            )
        )
        assertTrue("Expected Success, got $fundRes", fundRes is FinanceMutationResult.Success)

        // D23 petty cash count only applies to PETTY_CASH accounts
        val pettyAccRes = mgmtRepo.saveFinancialAccount(
            SaveFinancialAccountInput(
                accountCode = "PC-MAIN",
                accountName = "Kas Kecil Operasional",
                accountType = FinancialAccountType.PETTY_CASH,
                openingBalance = 500_000L
            )
        )
        assertTrue("Expected Success, got $pettyAccRes", pettyAccRes is FinanceMutationResult.Success)
        val pettyAccountId = (pettyAccRes as FinanceMutationResult.Success).data.account.id

        // Petty cash count with 7,500 shortage -> auto-adjusts on approve
        val countRes = mgmtRepo.recordCashCount(
            RecordCashCountInput(
                financialAccountId = pettyAccountId,
                physicalAmount = 492_500L,
                reason = "Opname akhir hari"
            )
        )
        assertTrue("Expected Success, got $countRes", countRes is FinanceMutationResult.Success)
        val approveCount = mgmtRepo.approveAndAdjustCashCount((countRes as FinanceMutationResult.Success).data.id)
        assertTrue("Expected Success, got $approveCount", approveCount is FinanceMutationResult.Success)

        val accounts = (mgmtRepo.listAllFinancialAccounts() as FinanceReadResult.Success).data
        val cashBal = accounts.first { it.account.id == t.cashAccountId }.currentBalance
        assertEquals(557_500L, cashBal)
        val pettyBal = accounts.first { it.account.id == pettyAccountId }.currentBalance
        assertEquals(492_500L, pettyBal)

        val recon = (mgmtRepo.getReconciliationSummary() as FinanceReadResult.Success).data
        assertTrue("Expected balanced ledger reconciliation", recon.isConsistent)
    }
}
