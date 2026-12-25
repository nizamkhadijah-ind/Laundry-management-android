package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.nizamkhadijah.laundrymanagement.data.local.entity.MessageTemplateEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface MessageTemplateDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insertSync(entity: MessageTemplateEntity)

    @Update
    fun updateSync(entity: MessageTemplateEntity): Int

    @Query("SELECT * FROM message_templates WHERE business_id = :businessId AND id = :templateId LIMIT 1")
    fun getByIdSync(businessId: String, templateId: String): MessageTemplateEntity?

    @Query("SELECT * FROM message_templates WHERE business_id = :businessId AND template_code = :templateCode LIMIT 1")
    fun getByCodeSync(businessId: String, templateCode: String): MessageTemplateEntity?

    @Query(
        """
        SELECT * FROM message_templates
        WHERE business_id = :businessId
          AND (:onlyActive = 0 OR status = 'ACTIVE')
          AND (:category IS NULL OR message_category = :category)
        ORDER BY message_category ASC, template_name ASC, id ASC
        """
    )
    fun listByBusinessSync(
        businessId: String,
        onlyActive: Boolean,
        category: String?
    ): List<MessageTemplateEntity>

    @Query(
        """
        SELECT * FROM message_templates
        WHERE business_id = :businessId
        ORDER BY message_category ASC, template_name ASC, id ASC
        """
    )
    fun observeByBusiness(businessId: String): Flow<List<MessageTemplateEntity>>

    @Query("SELECT COUNT(*) FROM message_templates WHERE business_id = :businessId AND template_code = :templateCode")
    fun countByCodeSync(businessId: String, templateCode: String): Int
}
