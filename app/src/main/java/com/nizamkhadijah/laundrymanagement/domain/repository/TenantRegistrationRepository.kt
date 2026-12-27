package com.nizamkhadijah.laundrymanagement.domain.repository

import com.nizamkhadijah.laundrymanagement.domain.registration.TenantRegistrationRequestResult
import com.nizamkhadijah.laundrymanagement.domain.registration.TenantRegistrationStateSnapshot

/**
 * Repository contract for M7-03 QR Tenant Registration Request lifecycle.
 *
 * Security invariants:
 * - Never generates a second tenant ID; always uses `businesses.id`.
 * - Never mutates `businesses.central_business_id`.
 * - Never transitions `businesses.registration_status` to `VERIFIED`.
 * - Preserves historical request rows (`EXPIRED`, `CONSUMED`, `CANCELLED`).
 */
interface TenantRegistrationRepository {
    suspend fun loadCurrentState(): TenantRegistrationRequestResult<TenantRegistrationStateSnapshot>

    suspend fun createOrReuseRequest(): TenantRegistrationRequestResult<TenantRegistrationStateSnapshot>

    suspend fun regenerateExpiredRequest(): TenantRegistrationRequestResult<TenantRegistrationStateSnapshot>
}
