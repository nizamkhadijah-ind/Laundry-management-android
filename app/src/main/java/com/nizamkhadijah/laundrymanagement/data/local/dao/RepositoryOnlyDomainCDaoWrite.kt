package com.nizamkhadijah.laundrymanagement.data.local.dao

@RequiresOptIn(
    level = RequiresOptIn.Level.ERROR,
    message = "Domain C DAO write primitives are restricted to Domain C repositories."
)
@Retention(AnnotationRetention.BINARY)
annotation class RepositoryOnlyDomainCDaoWrite
