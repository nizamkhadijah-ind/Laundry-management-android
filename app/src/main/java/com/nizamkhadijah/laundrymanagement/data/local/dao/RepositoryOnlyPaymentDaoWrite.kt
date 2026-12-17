package com.nizamkhadijah.laundrymanagement.data.local.dao

/**
 * Opt-in marker restricting Domain D payment DAO mutation entrypoints strictly
 * to the atomic [com.nizamkhadijah.laundrymanagement.data.repository.PaymentRepositoryImpl]
 * orchestrator so payment headers, allocations, D7/D8 postings, and order payment
 * status updates share one Room transaction boundary.
 */
@RequiresOptIn(
    level = RequiresOptIn.Level.ERROR,
    message = "Payment DAO write primitives are restricted to PaymentRepositoryImpl."
)
@Retention(AnnotationRetention.BINARY)
annotation class RepositoryOnlyPaymentDaoWrite
