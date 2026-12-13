package com.nizamkhadijah.laundrymanagement.data.local.dao

/**
 * Compile-time opt-in gate (`level = ERROR`) ensuring that E13 `partner_credit_lots` grant
 * persistence primitives and the package-sealed capability interface cannot be referenced outside
 * [com.nizamkhadijah.laundrymanagement.data.repository.RoomPartnerCreditLotRepository].
 */
@RequiresOptIn(
    level = RequiresOptIn.Level.ERROR,
    message = "Direct grant writes to PartnerCreditLotDao are restricted exclusively to RoomPartnerCreditLotRepository."
)
@Retention(AnnotationRetention.BINARY)
annotation class RepositoryOnlyCreditLotDaoWrite
