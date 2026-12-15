package com.nizamkhadijah.laundrymanagement.data.local.dao

@RequiresOptIn(
    level = RequiresOptIn.Level.ERROR,
    message = "G1/G2 DAO write primitives are restricted to Domain G repositories and atomic seed helpers."
)
@Retention(AnnotationRetention.BINARY)
annotation class RepositoryOnlyDomainGDaoWrite
