package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserSessionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface UserSessionDao {

    @Query("SELECT * FROM user_sessions WHERE id = :sessionId LIMIT 1")
    suspend fun getSessionById(sessionId: String): UserSessionEntity?

    @Query("SELECT * FROM user_sessions WHERE id = :sessionId LIMIT 1")
    fun getSessionByIdSync(sessionId: String): UserSessionEntity?

    @Query(
        "SELECT * FROM user_sessions WHERE business_id = :businessId AND device_id = :deviceId AND status = 'ACTIVE' ORDER BY started_at DESC LIMIT 1"
    )
    suspend fun getActiveSessionOnDevice(
        businessId: String,
        deviceId: String
    ): UserSessionEntity?

    @Query(
        "SELECT * FROM user_sessions WHERE business_id = :businessId AND device_id = :deviceId AND status = 'ACTIVE' ORDER BY started_at DESC LIMIT 1"
    )
    fun getActiveSessionOnDeviceSync(
        businessId: String,
        deviceId: String
    ): UserSessionEntity?

    @Query(
        "SELECT * FROM user_sessions WHERE business_id = :businessId AND device_id = :deviceId AND status = 'ACTIVE' ORDER BY started_at DESC"
    )
    fun getActiveSessionsOnDeviceSync(
        businessId: String,
        deviceId: String
    ): List<UserSessionEntity>

    @Query(
        "SELECT * FROM user_sessions WHERE business_id = :businessId AND status = 'ACTIVE' ORDER BY started_at DESC"
    )
    suspend fun getActiveSessionsForBusiness(businessId: String): List<UserSessionEntity>

    @Query(
        "SELECT * FROM user_sessions WHERE business_id = :businessId AND status = 'ACTIVE' ORDER BY started_at DESC"
    )
    fun getActiveSessionsForBusinessSync(businessId: String): List<UserSessionEntity>

    @Query(
        "SELECT * FROM user_sessions WHERE business_id = :businessId AND user_id = :userId AND device_id = :deviceId AND status = 'LOCKED' ORDER BY locked_at DESC, started_at DESC LIMIT 1"
    )
    suspend fun getLatestLockedSessionForUserOnDevice(
        businessId: String,
        userId: String,
        deviceId: String
    ): UserSessionEntity?

    @Query(
        "SELECT * FROM user_sessions WHERE business_id = :businessId AND user_id = :userId AND device_id = :deviceId AND status = 'LOCKED' ORDER BY locked_at DESC, started_at DESC LIMIT 1"
    )
    fun getLatestLockedSessionForUserOnDeviceSync(
        businessId: String,
        userId: String,
        deviceId: String
    ): UserSessionEntity?

    @Query(
        "SELECT * FROM user_sessions WHERE business_id = :businessId AND device_id = :deviceId AND status IN ('ACTIVE', 'LOCKED') ORDER BY last_activity_at DESC LIMIT 1"
    )
    suspend fun getLatestNonEndedSessionOnDevice(
        businessId: String,
        deviceId: String
    ): UserSessionEntity?

    @Query(
        "SELECT * FROM user_sessions WHERE business_id = :businessId AND user_id = :userId ORDER BY started_at DESC"
    )
    suspend fun getSessionsForUser(businessId: String, userId: String): List<UserSessionEntity>

    @Query("SELECT * FROM user_sessions WHERE business_id = :businessId ORDER BY started_at DESC")
    suspend fun getSessionsForBusiness(businessId: String): List<UserSessionEntity>

    @Query(
        "SELECT * FROM user_sessions WHERE business_id = :businessId AND device_id = :deviceId AND status = 'ACTIVE' ORDER BY started_at DESC LIMIT 1"
    )
    fun observeActiveSessionOnDevice(
        businessId: String,
        deviceId: String
    ): Flow<UserSessionEntity?>

    @Query("SELECT * FROM user_sessions WHERE business_id = :businessId ORDER BY started_at DESC")
    fun observeSessionsForBusiness(businessId: String): Flow<List<UserSessionEntity>>

    @Query("SELECT COUNT(*) FROM user_sessions")
    suspend fun countAll(): Int

    @Query("SELECT COUNT(*) FROM user_sessions WHERE business_id = :businessId AND device_id = :deviceId AND status = 'ACTIVE'")
    suspend fun countActiveSessionsOnDevice(businessId: String, deviceId: String): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: UserSessionEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insertSync(entity: UserSessionEntity)

    @Query(
        """
        UPDATE user_sessions
        SET status = 'LOCKED',
            locked_at = :lockedAt
        WHERE id = :sessionId
          AND business_id = :businessId
          AND status = 'ACTIVE'
        """
    )
    fun lockActiveSessionSync(
        sessionId: String,
        businessId: String,
        lockedAt: Long
    ): Int

    @Query(
        """
        UPDATE user_sessions
        SET status = 'LOCKED',
            locked_at = :lockedAt
        WHERE business_id = :businessId
          AND device_id = :deviceId
          AND status = 'ACTIVE'
        """
    )
    fun lockAllActiveSessionsOnDeviceSync(
        businessId: String,
        deviceId: String,
        lockedAt: Long
    ): Int

    @Query(
        """
        UPDATE user_sessions
        SET status = 'LOCKED',
            locked_at = :lockedAt
        WHERE business_id = :businessId
          AND status = 'ACTIVE'
        """
    )
    suspend fun lockAllActiveSessionsForBusiness(
        businessId: String,
        lockedAt: Long
    ): Int

    @Query(
        """
        UPDATE user_sessions
        SET status = 'LOCKED',
            locked_at = :lockedAt
        WHERE business_id = :businessId
          AND status = 'ACTIVE'
        """
    )
    fun lockAllActiveSessionsForBusinessSync(
        businessId: String,
        lockedAt: Long
    ): Int

    @Query(
        """
        UPDATE user_sessions
        SET status = 'ACTIVE',
            locked_at = NULL,
            last_activity_at = :nowUtcMillis
        WHERE id = :sessionId
          AND business_id = :businessId
          AND status = 'LOCKED'
        """
    )
    fun resumeLockedSessionSync(
        sessionId: String,
        businessId: String,
        nowUtcMillis: Long
    ): Int

    @Query(
        """
        UPDATE user_sessions
        SET status = 'ENDED',
            ended_at = :endedAt
        WHERE id = :sessionId
          AND business_id = :businessId
          AND status IN ('ACTIVE', 'LOCKED')
        """
    )
    fun endSessionSync(
        sessionId: String,
        businessId: String,
        endedAt: Long
    ): Int

    @Query(
        """
        UPDATE user_sessions
        SET last_activity_at = :lastActivityAt
        WHERE id = :sessionId
          AND business_id = :businessId
          AND status = 'ACTIVE'
        """
    )
    suspend fun updateLastActivity(
        sessionId: String,
        businessId: String,
        lastActivityAt: Long
    ): Int

    @Query(
        """
        UPDATE user_sessions
        SET status = 'ENDED',
            ended_at = :endedAt
        WHERE business_id = :businessId
          AND user_id = :userId
          AND status IN ('ACTIVE', 'LOCKED')
        """
    )
    fun endAllSessionsForUserSync(
        businessId: String,
        userId: String,
        endedAt: Long
    ): Int
}
