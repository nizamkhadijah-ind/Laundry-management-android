package com.nizamkhadijah.laundrymanagement.domain.deposit

/**
 * Atomic D17 (`customer_deposit_transfers`) header creation repository contract for X-20.
 *
 * Allocates the `transfer_number` through G3 (`DocumentType.DEPOSIT_TRANSFER`, locked canonical
 * configuration `DTR` / padding `6` / `NEVER` per DEC-163) and inserts the D17 header inside a
 * single caller-owned Room transaction. Does not post D16 ledger entries or mutate deposit
 * balances (deferred to transfer settlement/completion milestones).
 */
interface CustomerDepositTransferRepository {
    suspend fun createTransferHeader(
        request: CreateCustomerDepositTransferRequest
    ): CreateCustomerDepositTransferResult

    suspend fun getTransferById(
        businessId: String,
        transferId: String
    ): CustomerDepositTransfer?
}
