package com.nizamkhadijah.laundrymanagement.data.local.dao

/**
 * Compile-time opt-in gate (`level = ERROR`) ensuring that E14 `partner_credit_transactions`
 * and E15 `partner_credit_usage_allocations` write primitives and their package-sealed capability
 * interface cannot be referenced outside
 * [com.nizamkhadijah.laundrymanagement.data.repository.RoomPartnerCreditLedgerRepository].
 */
@RequiresOptIn(
    level = RequiresOptIn.Level.ERROR,
    message = "Direct writes to E14/E15 credit ledger DAOs are restricted exclusively to RoomPartnerCreditLedgerRepository."
)
@Retention(AnnotationRetention.BINARY)
annotation class RepositoryOnlyCreditLedgerDaoWrite
