package com.workpay.offline.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MonthlyAdjustmentDao {

    @Query("SELECT * FROM monthly_adjustments WHERE yearMonth = :yearMonth ORDER BY id ASC")
    fun observeAdjustmentsForMonth(yearMonth: String): Flow<List<MonthlyAdjustmentEntity>>

    @Query("SELECT * FROM monthly_adjustments WHERE yearMonth = :yearMonth ORDER BY id ASC")
    suspend fun getAdjustmentsForMonthOnce(yearMonth: String): List<MonthlyAdjustmentEntity>

    @Query("SELECT * FROM monthly_adjustments ORDER BY yearMonth ASC, id ASC")
    suspend fun getAllAdjustmentsOnce(): List<MonthlyAdjustmentEntity>

    @Query("SELECT COUNT(*) FROM monthly_adjustments WHERE jobId = :jobId")
    suspend fun countAdjustmentsForJob(jobId: Long): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAdjustment(adjustment: MonthlyAdjustmentEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAdjustments(adjustments: List<MonthlyAdjustmentEntity>)

    @Query("DELETE FROM monthly_adjustments WHERE id = :id")
    suspend fun deleteAdjustmentById(id: Long)

    @Query("DELETE FROM monthly_adjustments")
    suspend fun deleteAllAdjustments()
}
