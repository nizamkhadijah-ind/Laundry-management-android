package com.nizamkhadijah.laundrymanagement.data.local.dao

/**
 * Opt-in marker restricting D17 (`customer_deposit_transfers`) DAO mutation entrypoints
 * strictly to the atomic [com.nizamkhadijah.laundrymanagement.data.repository.CustomerDepositTransferRepositoryImpl]
 * orchestrator so header inserts always share one transaction with G3 `DEPOSIT_TRANSFER` allocation.
 */
@RequiresOptIn(
    level = RequiresOptIn.Level.ERROR,
    message = "CustomerDepositTransferDao write primitives are restricted to CustomerDepositTransferRepositoryImpl."
)
@Retention(AnnotationRetention.BINARY)
annotation class RepositoryOnlyCustomerDepositTransferDaoWrite
