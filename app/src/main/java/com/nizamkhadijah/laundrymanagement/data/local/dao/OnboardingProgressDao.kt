package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.OnboardingProgressEntity

@Dao
interface OnboardingProgressDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: OnboardingProgressEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insertSync(entity: OnboardingProgressEntity)

    @Query(
        """
        SELECT * FROM onboarding_progress
        WHERE business_id = :businessId AND step_code = :stepCode
        LIMIT 1
        """
    )
    suspend fun getByBusinessAndStep(
        businessId: String,
        stepCode: String
    ): OnboardingProgressEntity?

    @Query("SELECT COUNT(*) FROM onboarding_progress")
    suspend fun countAll(): Int
}
