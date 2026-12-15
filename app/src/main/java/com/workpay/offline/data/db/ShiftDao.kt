package com.workpay.offline.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ShiftDao {

    @Query("SELECT * FROM shifts WHERE date BETWEEN :startDate AND :endDate ORDER BY date ASC, startMinuteOfDay ASC")
    fun observeShiftsInRange(startDate: String, endDate: String): Flow<List<ShiftEntity>>

    @Query("SELECT * FROM shifts WHERE date BETWEEN :startDate AND :endDate ORDER BY date ASC, startMinuteOfDay ASC")
    suspend fun getShiftsInRangeOnce(startDate: String, endDate: String): List<ShiftEntity>

    @Query("SELECT * FROM shifts ORDER BY date ASC, startMinuteOfDay ASC")
    suspend fun getAllShiftsOnce(): List<ShiftEntity>

    @Query("SELECT * FROM shifts WHERE status = 'PLANNED' AND date >= :fromDate ORDER BY date ASC, startMinuteOfDay ASC")
    suspend fun getPlannedShiftsFromDateOnce(fromDate: String): List<ShiftEntity>

    @Query("SELECT COUNT(*) FROM shifts WHERE jobId = :jobId")
    suspend fun countShiftsForJob(jobId: Long): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertShift(shift: ShiftEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertShifts(shifts: List<ShiftEntity>)

    @Update
    suspend fun updateShift(shift: ShiftEntity)

    /**
     * Khi tăng/giảm lương công việc, chỉ cập nhật các ca dự kiến (PLANNED),
     * giữ nguyên tuyệt đối snapshot lương của các ca đã chốt (COMPLETED).
     */
    @Query("UPDATE shifts SET hourlyRateSnapshot = :newRate WHERE jobId = :jobId AND status = 'PLANNED'")
    suspend fun updatePlannedShiftsRate(jobId: Long, newRate: Long)

    @Query("DELETE FROM shifts WHERE id = :shiftId")
    suspend fun deleteShiftById(shiftId: Long)

    @Query("DELETE FROM shifts")
    suspend fun deleteAllShifts()
}
