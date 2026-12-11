package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.OnboardingProgressEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface OnboardingProgressDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: OnboardingProgressEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insertSync(entity: OnboardingProgressEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insertOrIgnoreSync(entity: OnboardingProgressEntity): Long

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

    @Query(
        """
        SELECT * FROM onboarding_progress
        WHERE business_id = :businessId AND step_code = :stepCode
        LIMIT 1
        """
    )
    fun getByBusinessAndStepSync(
        businessId: String,
        stepCode: String
    ): OnboardingProgressEntity?

    @Query(
        """
        SELECT * FROM onboarding_progress
        WHERE business_id = :businessId
        """
    )
    suspend fun getByBusinessId(businessId: String): List<OnboardingProgressEntity>

    @Query(
        """
        SELECT * FROM onboarding_progress
        WHERE business_id = :businessId
        """
    )
    fun getByBusinessIdSync(businessId: String): List<OnboardingProgressEntity>

    @Query(
        """
        SELECT * FROM onboarding_progress
        WHERE business_id = :businessId
        """
    )
    fun observeByBusinessId(businessId: String): Flow<List<OnboardingProgressEntity>>

    @Query(
        """
        UPDATE onboarding_progress
        SET status = :newStatus,
            completed_at = :completedAt,
            updated_at = :updatedAt
        WHERE business_id = :businessId
          AND step_code = :stepCode
          AND status = :expectedStatus
        """
    )
    fun updateStepStatusConditionallySync(
        businessId: String,
        stepCode: String,
        expectedStatus: String,
        newStatus: String,
        completedAt: Long?,
        updatedAt: Long
    ): Int

    @Query("SELECT COUNT(*) FROM onboarding_progress")
    suspend fun countAll(): Int
}

