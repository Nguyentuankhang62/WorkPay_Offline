package com.workpay.offline.data.repository

import androidx.room.withTransaction
import com.workpay.offline.data.db.AppDatabase
import com.workpay.offline.data.db.JobEntity
import com.workpay.offline.data.db.MonthlyAdjustmentEntity
import com.workpay.offline.data.db.ShiftEntity
import com.workpay.offline.domain.logic.ConflictDetector
import com.workpay.offline.domain.model.Job
import com.workpay.offline.domain.model.MonthlyAdjustment
import com.workpay.offline.domain.model.Shift
import com.workpay.offline.domain.model.ShiftConflict
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate

/**
 * Tầng điều phối dữ liệu trung tâm, bảo đảm tính toàn vẹn giao dịch (Transaction) và bảo toàn snapshot lương cũ.
 */
class WorkPayRepository(private val db: AppDatabase) {

    private val jobDao = db.jobDao()
    private val shiftDao = db.shiftDao()
    private val adjustmentDao = db.monthlyAdjustmentDao()

    fun observeAllJobs(): Flow<List<Job>> =
        jobDao.observeAllJobs().map { list -> list.map { it.toDomain() } }

    fun observeActivePaidJobs(): Flow<List<Job>> =
        jobDao.observeActivePaidJobs().map { list -> list.map { it.toDomain() } }

    fun observeShiftsInRange(startDate: String, endDate: String): Flow<List<Shift>> =
        shiftDao.observeShiftsInRange(startDate, endDate).map { list -> list.map { it.toDomain() } }

    fun observeAdjustmentsForMonth(yearMonth: String): Flow<List<MonthlyAdjustment>> =
        adjustmentDao.observeAdjustmentsForMonth(yearMonth).map { list -> list.map { it.toDomain() } }

    suspend fun getAllJobsOnce(): List<Job> =
        jobDao.getAllJobsOnce().map { it.toDomain() }

    suspend fun getShiftsInRangeOnce(startDate: String, endDate: String): List<Shift> =
        shiftDao.getShiftsInRangeOnce(startDate, endDate).map { it.toDomain() }

    suspend fun getAdjustmentsForMonthOnce(yearMonth: String): List<MonthlyAdjustment> =
        adjustmentDao.getAdjustmentsForMonthOnce(yearMonth).map { it.toDomain() }

    /**
     * Lưu mới hoặc cập nhật công việc.
     * Nếu thay đổi mức lương giờ của công việc đã tồn tại:
     * - Cập nhật đơn giá dự kiến cho các ca PLANNED chưa chốt.
     * - Giữ nguyên tuyệt đối đơn giá snapshot của các ca COMPLETED trong quá khứ.
     */
    suspend fun saveJob(job: Job): Long {
        val sanitizedRate = if (job.isPaid) job.hourlyRate.coerceAtLeast(0L) else 0L
        val entity = JobEntity.fromDomain(job.copy(hourlyRate = sanitizedRate))
        return db.withTransaction {
            if (entity.id == 0L) {
                jobDao.insertJob(entity)
            } else {
                val previous = jobDao.getJobById(entity.id)
                jobDao.updateJob(entity)
                if (previous != null && (previous.hourlyRate != entity.hourlyRate || previous.isPaid != entity.isPaid)) {
                    shiftDao.updatePlannedShiftsRate(entity.id, entity.hourlyRate)
                }
                entity.id
            }
        }
    }

    suspend fun setJobActive(jobId: Long, isActive: Boolean) {
        jobDao.setJobActive(jobId, isActive)
    }

    suspend fun canHardDeleteJob(jobId: Long): Boolean {
        val shiftCount = shiftDao.countShiftsForJob(jobId)
        val adjCount = adjustmentDao.countAdjustmentsForJob(jobId)
        return shiftCount == 0 && adjCount == 0
    }

    suspend fun deleteJobIfUnused(jobId: Long): Boolean {
        return db.withTransaction {
            if (canHardDeleteJob(jobId)) {
                jobDao.deleteJobById(jobId)
                true
            } else {
                false
            }
        }
    }

    /**
     * Kiểm tra trùng lịch trong vùng 3 ngày lân cận [D-1, D, D+1] để bắt cả ca trong ngày lẫn lịch qua đêm.
     */
    suspend fun checkConflicts(
        date: String,
        startMinute: Int,
        endMinute: Int,
        excludeShiftId: Long? = null
    ): List<ShiftConflict> {
        val targetDate = LocalDate.parse(date)
        val prevDate = targetDate.minusDays(1).toString()
        val nextDate = targetDate.plusDays(1).toString()

        val nearbyShifts = shiftDao.getShiftsInRangeOnce(prevDate, nextDate).map { it.toDomain() }
        val jobsById = jobDao.getAllJobsOnce().associate { it.id to it.toDomain() }

        return ConflictDetector.findConflicts(
            candidateDate = date,
            newStartMinute = startMinute,
            newEndMinute = endMinute,
            nearbyShifts = nearbyShifts,
            jobsById = jobsById,
            excludeShiftId = excludeShiftId
        )
    }

    suspend fun saveShift(shift: Shift): Long {
        val entity = ShiftEntity.fromDomain(shift)
        return if (entity.id == 0L) {
            shiftDao.insertShift(entity)
        } else {
            shiftDao.updateShift(entity)
            entity.id
        }
    }

    suspend fun saveShiftsBatch(shifts: List<Shift>) {
        if (shifts.isEmpty()) return
        db.withTransaction {
            shiftDao.insertShifts(shifts.map { ShiftEntity.fromDomain(it) })
        }
    }

    suspend fun deleteShift(shiftId: Long) {
        shiftDao.deleteShiftById(shiftId)
    }

    suspend fun saveMonthlyAdjustment(adjustment: MonthlyAdjustment): Long {
        return adjustmentDao.insertAdjustment(MonthlyAdjustmentEntity.fromDomain(adjustment))
    }

    suspend fun deleteMonthlyAdjustment(id: Long) {
        adjustmentDao.deleteAdjustmentById(id)
    }

    suspend fun exportAllSnapshot(): Triple<List<Job>, List<Shift>, List<MonthlyAdjustment>> {
        return db.withTransaction {
            val jobs = jobDao.getAllJobsOnce().map { it.toDomain() }
            val shifts = shiftDao.getAllShiftsOnce().map { it.toDomain() }
            val adjustments = adjustmentDao.getAllAdjustmentsOnce().map { it.toDomain() }
            Triple(jobs, shifts, adjustments)
        }
    }

    /**
     * Khôi phục toàn bộ bản sao lưu trong một Transaction nguyên tử (xóa bảng con trước bảng cha để tuân thủ khóa ngoại).
     */
    suspend fun restoreAllSnapshot(
        jobs: List<Job>,
        shifts: List<Shift>,
        adjustments: List<MonthlyAdjustment>
    ) {
        db.withTransaction {
            adjustmentDao.deleteAllAdjustments()
            shiftDao.deleteAllShifts()
            jobDao.deleteAllJobs()

            jobDao.insertJobs(jobs.map { JobEntity.fromDomain(it) })
            shiftDao.insertShifts(shifts.map { ShiftEntity.fromDomain(it) })
            adjustmentDao.insertAdjustments(adjustments.map { MonthlyAdjustmentEntity.fromDomain(it) })
        }
    }
}
