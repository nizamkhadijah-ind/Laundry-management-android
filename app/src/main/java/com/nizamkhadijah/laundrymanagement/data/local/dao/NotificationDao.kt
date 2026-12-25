package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.NotificationEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface NotificationDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insertSync(entity: NotificationEntity)

    @Query("SELECT * FROM notifications WHERE business_id = :businessId AND id = :notificationId LIMIT 1")
    fun getByIdSync(businessId: String, notificationId: String): NotificationEntity?

    @Query(
        """
        SELECT * FROM notifications
        WHERE business_id = :businessId
          AND (user_id IS NULL OR user_id = :userId)
          AND (:onlyUnread = 0 OR is_read = 0)
        ORDER BY created_at DESC, id DESC
        LIMIT :limit OFFSET :offset
        """
    )
    fun listForUserPagedSync(
        businessId: String,
        userId: String,
        onlyUnread: Boolean,
        limit: Int,
        offset: Int
    ): List<NotificationEntity>

    @Query(
        """
        SELECT COUNT(*) FROM notifications
        WHERE business_id = :businessId
          AND (user_id IS NULL OR user_id = :userId)
          AND is_read = 0
        """
    )
    fun countUnreadForUserSync(businessId: String, userId: String): Int

    @Query(
        """
        SELECT COUNT(*) FROM notifications
        WHERE business_id = :businessId
          AND (user_id IS NULL OR user_id = :userId)
          AND is_read = 0
        """
    )
    fun observeUnreadCountForUser(businessId: String, userId: String): Flow<Int>

    @Query(
        """
        UPDATE notifications
        SET is_read = 1,
            read_at = :readAtUtc
        WHERE business_id = :businessId
          AND id = :notificationId
          AND (user_id IS NULL OR user_id = :userId)
          AND is_read = 0
        """
    )
    fun markReadSync(
        businessId: String,
        notificationId: String,
        userId: String,
        readAtUtc: Long
    ): Int

    @Query(
        """
        UPDATE notifications
        SET is_read = 1,
            read_at = :readAtUtc
        WHERE business_id = :businessId
          AND (user_id IS NULL OR user_id = :userId)
          AND is_read = 0
        """
    )
    fun markAllReadForUserSync(
        businessId: String,
        userId: String,
        readAtUtc: Long
    ): Int

    @Query(
        """
        SELECT COUNT(*) FROM notifications
        WHERE business_id = :businessId
          AND reference_type = :referenceType
          AND reference_id = :referenceId
        """
    )
    fun countByReferenceSync(
        businessId: String,
        referenceType: String,
        referenceId: String
    ): Int
}
