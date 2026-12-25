package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.NotificationDeliveryLogEntity

@Dao
interface NotificationDeliveryLogDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insertSync(entity: NotificationDeliveryLogEntity)

    @Query(
        """
        SELECT * FROM notification_delivery_logs
        WHERE business_id = :businessId
          AND notification_id = :notificationId
        ORDER BY COALESCE(attempted_at, 0) DESC, id DESC
        """
    )
    fun listByNotificationSync(
        businessId: String,
        notificationId: String
    ): List<NotificationDeliveryLogEntity>

    @Query(
        """
        SELECT * FROM notification_delivery_logs
        WHERE business_id = :businessId
          AND notification_id IN (:notificationIds)
        ORDER BY COALESCE(attempted_at, 0) DESC, id DESC
        """
    )
    fun listByNotificationsSync(
        businessId: String,
        notificationIds: List<String>
    ): List<NotificationDeliveryLogEntity>
}
