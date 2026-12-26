package com.nizamkhadijah.laundrymanagement.data.local.dao

@RequiresOptIn(
    level = RequiresOptIn.Level.ERROR,
    message = "Domain D finance DAO write primitives are restricted to authorized finance repositories."
)
@Retention(AnnotationRetention.BINARY)
@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION)
annotation class RepositoryOnlyFinanceDaoWrite
