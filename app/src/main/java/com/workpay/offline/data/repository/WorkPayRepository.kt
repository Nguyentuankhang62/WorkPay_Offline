package com.workpay.offline.data.repository

import androidx.room.withTransaction
import com.workpay.offline.data.backup.BackupPayload
import com.workpay.offline.data.backup.BackupSerializer
import com.workpay.offline.data.db.AppDatabase
import com.workpay.offline.data.db.JobEntity
import com.workpay.offline.data.db.MonthlyAdjustmentEntity
import com.workpay.offline.data.db.ShiftEntity
import com.workpay.offline.data.db.ShiftTemplateEntity
import com.workpay.offline.domain.logic.ConflictDetector
import com.workpay.offline.domain.logic.ShiftAlarmCalculator
import com.workpay.offline.domain.logic.ShiftAllowanceMatcher
import com.workpay.offline.domain.model.Job
import com.workpay.offline.domain.model.MonthlyAdjustment
import com.workpay.offline.domain.model.Shift
import com.workpay.offline.domain.model.ShiftConflict
import com.workpay.offline.domain.model.ShiftStatus
import com.workpay.offline.domain.model.ShiftTemplate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.YearMonth

/**
 * Tầng điều phối dữ liệu trung tâm, bảo đảm tính toàn vẹn giao dịch (Transaction) và bảo toàn snapshot lương cũ.
 */
class WorkPayRepository(private val db: AppDatabase) {

    private val jobDao = db.jobDao()
    private val shiftDao = db.shiftDao()
    private val adjustmentDao = db.monthlyAdjustmentDao()
    private val templateDao = db.shiftTemplateDao()

    fun observeAllJobs(): Flow<List<Job>> =
        jobDao.observeAllJobs().map { list -> list.map { it.toDomain() } }

    fun observeActivePaidJobs(): Flow<List<Job>> =
        jobDao.observeActivePaidJobs().map { list -> list.map { it.toDomain() } }

    fun observeAllTemplates(): Flow<List<ShiftTemplate>> =
        templateDao.observeAllTemplates().map { list -> list.map { it.toDomain() } }

    fun observeShiftsInRange(startDate: String, endDate: String): Flow<List<Shift>> =
        shiftDao.observeShiftsInRange(startDate, endDate).map { list -> list.map { it.toDomain() } }

    fun observeAdjustmentsForMonth(yearMonth: String): Flow<List<MonthlyAdjustment>> =
        adjustmentDao.observeAdjustmentsForMonth(yearMonth).map { list -> list.map { it.toDomain() } }

    suspend fun getAllJobsOnce(): List<Job> =
        jobDao.getAllJobsOnce().map { it.toDomain() }

    suspend fun getAllTemplatesOnce(): List<ShiftTemplate> =
        templateDao.getAllTemplatesOnce().map { it.toDomain() }

    suspend fun getPlannedShiftsFromDateOnce(fromDate: String): List<Shift> =
        shiftDao.getPlannedShiftsFromDateOnce(fromDate).map { it.toDomain() }

    suspend fun getShiftsInRangeOnce(startDate: String, endDate: String): List<Shift> =
        shiftDao.getShiftsInRangeOnce(startDate, endDate).map { it.toDomain() }

    suspend fun getAdjustmentsForMonthOnce(yearMonth: String): List<MonthlyAdjustment> =
        adjustmentDao.getAdjustmentsForMonthOnce(yearMonth).map { it.toDomain() }

    suspend fun saveJob(job: Job, todayDate: String = LocalDate.now().toString()): Long {
        val sanitizedRate = if (job.isPaid) job.hourlyRate.coerceAtLeast(0L) else 0L
        val sanitizedAllowance = if (job.isPaid) job.allowanceAmount.coerceAtLeast(0L) else 0L
        val entity = JobEntity.fromDomain(
            job.copy(
                hourlyRate = sanitizedRate,
                allowanceAmount = sanitizedAllowance,
                defaultAlarmLeadMinutes = ShiftAlarmCalculator.sanitizeLeadMinutes(job.defaultAlarmLeadMinutes)
            )
        )
        return db.withTransaction {
            if (entity.id == 0L) {
                jobDao.insertJob(entity)
            } else {
                val previousEntity = jobDao.getJobById(entity.id)
                jobDao.updateJob(entity)
                if (previousEntity != null) {
                    val prevJob = previousEntity.toDomain()
                    val newJob = entity.toDomain()
                    if (prevJob.hourlyRate != newJob.hourlyRate || prevJob.isPaid != newJob.isPaid) {
                        shiftDao.updatePlannedShiftsRate(entity.id, entity.hourlyRate)
                    }
                    // Khi cập nhật phụ cấp theo ca hoặc quy tắc báo thức mặc định của công việc:
                    // đồng bộ các ca chưa chỉnh sửa thủ công trong một vòng quét duy nhất.
                    val allowanceChanged = prevJob.isPaid != newJob.isPaid ||
                        prevJob.allowanceAmount != newJob.allowanceAmount ||
                        prevJob.allowanceStartMinute != newJob.allowanceStartMinute ||
                        prevJob.allowanceEndMinute != newJob.allowanceEndMinute
                    val alarmLeadChanged = prevJob.defaultAlarmLeadMinutes != newJob.defaultAlarmLeadMinutes

                    if (allowanceChanged || alarmLeadChanged) {
                        val ym = YearMonth.now()
                        val monthStart = ym.atDay(1).toString()
                        val allJobShifts = shiftDao.getAllShiftsOnce()
                            .filter { it.jobId == entity.id }
                            .map { it.toDomain() }
                        allJobShifts.forEach { s ->
                            var updated = s
                            var dirty = false

                            if (allowanceChanged) {
                                val oldAuto = ShiftAllowanceMatcher.computeAutoAllowance(prevJob, s.startMinuteOfDay)
                                val newAuto = ShiftAllowanceMatcher.computeAutoAllowance(newJob, s.startMinuteOfDay)
                                val shouldSyncAllowance = when (s.status) {
                                    ShiftStatus.PLANNED -> s.bonusAmount == 0L || s.bonusAmount == oldAuto
                                    ShiftStatus.COMPLETED -> s.date >= monthStart && (s.bonusAmount == 0L || s.bonusAmount == oldAuto)
                                }
                                if (shouldSyncAllowance && s.bonusAmount != newAuto) {
                                    updated = updated.copy(bonusAmount = newAuto)
                                    dirty = true
                                }
                            }

                            if (alarmLeadChanged) {
                                val alarmSync = ShiftAlarmCalculator.computeSyncableShiftAlarmAfterJobLeadChange(
                                    shift = updated,
                                    prevJob = prevJob,
                                    newJob = newJob,
                                    todayDate = todayDate
                                )
                                if (alarmSync != null) {
                                    updated = updated.copy(alarmMinuteOfDay = alarmSync.newAlarmMinute)
                                    dirty = true
                                }
                            }

                            if (dirty) {
                                shiftDao.updateShift(ShiftEntity.fromDomain(updated))
                            }
                        }
                    }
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

    suspend fun saveShiftTemplate(template: ShiftTemplate): Long {
        if (template.name.trim().isEmpty() || template.endMinuteOfDay <= template.startMinuteOfDay) {
            return 0L
        }
        return templateDao.insertTemplate(ShiftTemplateEntity.fromDomain(template))
    }

    suspend fun deleteShiftTemplate(templateId: Long) {
        templateDao.deleteTemplateById(templateId)
    }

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

    suspend fun updateShiftsBatch(shifts: List<Shift>) {
        if (shifts.isEmpty()) return
        db.withTransaction {
            shifts.forEach { shiftDao.updateShift(ShiftEntity.fromDomain(it)) }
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

    suspend fun exportBackupPayload(): BackupPayload {
        return db.withTransaction {
            BackupPayload(
                schemaVersion = BackupSerializer.CURRENT_SCHEMA_VERSION,
                exportedAtEpochMillis = System.currentTimeMillis(),
                jobs = jobDao.getAllJobsOnce().map { it.toDomain() },
                shifts = shiftDao.getAllShiftsOnce().map { it.toDomain() },
                monthlyAdjustments = adjustmentDao.getAllAdjustmentsOnce().map { it.toDomain() },
                shiftTemplates = templateDao.getAllTemplatesOnce().map { it.toDomain() }
            )
        }
    }

    suspend fun restoreBackupPayload(payload: BackupPayload) {
        db.withTransaction {
            templateDao.deleteAllTemplates()
            adjustmentDao.deleteAllAdjustments()
            shiftDao.deleteAllShifts()
            jobDao.deleteAllJobs()

            jobDao.insertJobs(payload.jobs.map { JobEntity.fromDomain(it) })
            shiftDao.insertShifts(payload.shifts.map { ShiftEntity.fromDomain(it) })
            adjustmentDao.insertAdjustments(payload.monthlyAdjustments.map { MonthlyAdjustmentEntity.fromDomain(it) })
            if (payload.shiftTemplates.isNotEmpty()) {
                templateDao.insertTemplates(payload.shiftTemplates.map { ShiftTemplateEntity.fromDomain(it) })
            }
        }
    }
}
