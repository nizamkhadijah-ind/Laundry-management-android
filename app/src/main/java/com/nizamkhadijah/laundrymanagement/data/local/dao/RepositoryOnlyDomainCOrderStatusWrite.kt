package com.nizamkhadijah.laundrymanagement.data.local.dao

@RequiresOptIn(
    level = RequiresOptIn.Level.ERROR,
    message = "Order status mutations from Domain C are restricted to authorized Domain C repositories."
)
@Retention(AnnotationRetention.BINARY)
annotation class RepositoryOnlyDomainCOrderStatusWrite
