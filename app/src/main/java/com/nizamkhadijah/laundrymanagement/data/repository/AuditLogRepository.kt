package com.nizamkhadijah.laundrymanagement.data.repository

import com.nizamkhadijah.laundrymanagement.data.local.dao.AuditLogDao
import com.nizamkhadijah.laundrymanagement.domain.model.AuditLogQueryResult

interface AuditLogRepository {
    suspend fun getAuditLogsForCurrentBusiness(
        businessId: String,
        limit: Int = AuditLogDao.DEFAULT_QUERY_LIMIT
    ): AuditLogQueryResult

    suspend fun getAuditLogsForEntity(
        businessId: String,
        entityType: String,
        entityId: String,
        limit: Int = AuditLogDao.DEFAULT_QUERY_LIMIT
    ): AuditLogQueryResult

    suspend fun getAuditLogsForActor(
        businessId: String,
        actorUserId: String,
        limit: Int = AuditLogDao.DEFAULT_QUERY_LIMIT
    ): AuditLogQueryResult
}
