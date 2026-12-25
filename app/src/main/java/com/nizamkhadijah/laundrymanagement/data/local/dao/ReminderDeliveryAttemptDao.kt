package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.ReminderDeliveryAttemptEntity

@Dao
interface ReminderDeliveryAttemptDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insertSync(entity: ReminderDeliveryAttemptEntity)

    @Query(
        """
        SELECT * FROM reminder_delivery_attempts
        WHERE business_id = :businessId
          AND reminder_instance_id = :instanceId
        ORDER BY attempted_at DESC, id DESC
        """
    )
    fun listByInstanceSync(
        businessId: String,
        instanceId: String
    ): List<ReminderDeliveryAttemptEntity>

    @Query(
        """
        SELECT * FROM reminder_delivery_attempts
        WHERE business_id = :businessId
          AND reminder_instance_id IN (:instanceIds)
        ORDER BY attempted_at DESC, id DESC
        """
    )
    fun listByInstancesSync(
        businessId: String,
        instanceIds: List<String>
    ): List<ReminderDeliveryAttemptEntity>
}
