package com.nizamkhadijah.laundrymanagement.data.local.dao

@RequiresOptIn(
    level = RequiresOptIn.Level.ERROR,
    message = "Order payment_status updates from Domain D are restricted to PaymentRepositoryImpl."
)
@Retention(AnnotationRetention.BINARY)
annotation class RepositoryOnlyDomainDOrderPaymentStatusWrite
