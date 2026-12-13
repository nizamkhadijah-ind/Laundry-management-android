package com.nizamkhadijah.laundrymanagement.data.local.dao

/**
 * Compile-time opt-in gate (`level = ERROR`) ensuring that E11 and E12 DAO write methods and
 * their package-sealed capability interfaces cannot be referenced anywhere in `:app` without an
 * explicit opt-in, which is restricted exclusively to the owning repository implementations
 * ([com.nizamkhadijah.laundrymanagement.data.repository.RoomPerfumePartnerProfileRepository] and
 * [com.nizamkhadijah.laundrymanagement.data.repository.RoomPartnerProgramRuleRepository]).
 */
@RequiresOptIn(
    level = RequiresOptIn.Level.ERROR,
    message = "Direct writes to E11/E12 DAOs are restricted exclusively to their owning Room repositories."
)
@Retention(AnnotationRetention.BINARY)
annotation class RepositoryOnlyPartnerDaoWrite
