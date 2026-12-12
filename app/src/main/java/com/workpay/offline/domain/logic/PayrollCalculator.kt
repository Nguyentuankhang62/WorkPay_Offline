package com.workpay.offline.domain.logic

import com.workpay.offline.domain.model.Job
import com.workpay.offline.domain.model.JobPayrollSummary
import com.workpay.offline.domain.model.MonthlyAdjustment
import com.workpay.offline.domain.model.MonthlyPayrollReport
import com.workpay.offline.domain.model.Shift
import com.workpay.offline.domain.model.ShiftStatus
import com.workpay.offline.domain.model.ShiftTemplate
import kotlin.math.roundToLong

/**
 * Bộ máy tính lương cốt lõi dùng số nguyên Long (VNĐ) để chống sai số dấu phẩy động.
 * Hỗ trợ:
 * - Tính thực nhận các ca đã chốt (COMPLETED)
 * - Tính lương dự kiến nếu làm đủ các ca PLANNED đã xếp lịch trong tháng
 * - Thống kê số ca làm theo Ca mẫu vs Ca khác tự điền
 */
object PayrollCalculator {

    fun calculateBaseAndOtPay(
        startMinuteOfDay: Int,
        endMinuteOfDay: Int,
        hourlyRateSnapshot: Long,
        multiplier: Double
    ): Long {
        val workedMinutes = (endMinuteOfDay - startMinuteOfDay).coerceAtLeast(0)
        if (workedMinutes == 0 || hourlyRateSnapshot <= 0L || multiplier <= 0.0) return 0L
        return ((workedMinutes / 60.0) * hourlyRateSnapshot * multiplier).roundToLong()
    }

    fun calculateShiftPay(shift: Shift): Long {
        val baseAndOt = calculateBaseAndOtPay(
            startMinuteOfDay = shift.startMinuteOfDay,
            endMinuteOfDay = shift.endMinuteOfDay,
            hourlyRateSnapshot = shift.hourlyRateSnapshot,
            multiplier = shift.multiplier
        )
        return baseAndOt + shift.bonusAmount
    }

    fun calculateMonthlyReport(
        yearMonth: String,
        jobs: List<Job>,
        shifts: List<Shift>,
        adjustments: List<MonthlyAdjustment>,
        shiftTemplates: List<ShiftTemplate> = emptyList()
    ): MonthlyPayrollReport {
        val monthPrefix = "$yearMonth-"
        val paidJobs = jobs.filter { it.isPaid }
        val paidJobIds = paidJobs.map { it.id }.toSet()

        val monthPaidShifts = shifts.filter { shift ->
            shift.date.startsWith(monthPrefix) && shift.jobId in paidJobIds
        }
        val completedMonthShiftsByJob = monthPaidShifts
            .filter { it.status == ShiftStatus.COMPLETED }
            .groupBy { it.jobId }
        val plannedMonthShiftsByJob = monthPaidShifts
            .filter { it.status == ShiftStatus.PLANNED }
            .groupBy { it.jobId }

        val monthAdjustmentsByJob = adjustments
            .filter { adj -> adj.yearMonth == yearMonth && adj.jobId in paidJobIds }
            .groupBy { it.jobId }
        val templatesByJob = shiftTemplates.groupBy { it.jobId }

        val summaries = paidJobs.mapNotNull { job ->
            val jobCompletedShifts = completedMonthShiftsByJob[job.id].orEmpty()
            val jobPlannedShifts = plannedMonthShiftsByJob[job.id].orEmpty()
            val jobAdjustments = monthAdjustmentsByJob[job.id].orEmpty()
            val jobTemplates = templatesByJob[job.id].orEmpty()

            if (!job.isActive && jobCompletedShifts.isEmpty() && jobPlannedShifts.isEmpty() && jobAdjustments.isEmpty()) {
                return@mapNotNull null
            }

            val totalMinutes = jobCompletedShifts.sumOf { it.durationMinutes }
            val baseAndOtPay = jobCompletedShifts.sumOf {
                calculateBaseAndOtPay(
                    startMinuteOfDay = it.startMinuteOfDay,
                    endMinuteOfDay = it.endMinuteOfDay,
                    hourlyRateSnapshot = it.hourlyRateSnapshot,
                    multiplier = it.multiplier
                )
            }
            val totalShiftBonus = jobCompletedShifts.sumOf { it.bonusAmount }
            val totalAdjustments = jobAdjustments.sumOf { it.amount }
            val netPay = baseAndOtPay + totalShiftBonus + totalAdjustments

            // Tính lương dự kiến của các ca PLANNED trong tháng (tự áp dụng phụ cấp nếu ca chưa có bonus)
            val projectedPlannedPay = jobPlannedShifts.sumOf { planned ->
                val effectiveRate = if (planned.hourlyRateSnapshot > 0L) planned.hourlyRateSnapshot else job.hourlyRate
                val effectiveBonus = if (planned.bonusAmount > 0L) {
                    planned.bonusAmount
                } else {
                    ShiftAllowanceMatcher.computeAutoAllowance(job, planned.startMinuteOfDay)
                }
                calculateBaseAndOtPay(
                    startMinuteOfDay = planned.startMinuteOfDay,
                    endMinuteOfDay = planned.endMinuteOfDay,
                    hourlyRateSnapshot = effectiveRate,
                    multiplier = planned.multiplier
                ) + effectiveBonus
            }

            // Phân loại ca đã chốt theo Ca mẫu vs Ca khác tự điền
            var templateMatchCount = 0
            var customShiftCount = 0
            val countsByTemplateName = LinkedHashMap<String, Int>()
            jobCompletedShifts.forEach { shift ->
                val matchedTpl = jobTemplates.firstOrNull { tpl ->
                    tpl.startMinuteOfDay == shift.startMinuteOfDay &&
                        tpl.endMinuteOfDay == shift.endMinuteOfDay
                }
                if (matchedTpl != null) {
                    templateMatchCount++
                    countsByTemplateName[matchedTpl.name] = (countsByTemplateName[matchedTpl.name] ?: 0) + 1
                } else {
                    customShiftCount++
                }
            }

            JobPayrollSummary(
                job = job,
                completedShiftCount = jobCompletedShifts.size,
                totalMinutes = totalMinutes,
                baseAndOtPay = baseAndOtPay,
                totalShiftBonus = totalShiftBonus,
                adjustments = jobAdjustments,
                totalAdjustments = totalAdjustments,
                netPay = netPay,
                plannedShiftCount = jobPlannedShifts.size,
                projectedShiftPay = projectedPlannedPay,
                projectedTotalPay = netPay + projectedPlannedPay,
                templateMatchCount = templateMatchCount,
                customShiftCount = customShiftCount,
                templateCountsByName = countsByTemplateName
            )
        }

        return MonthlyPayrollReport(
            yearMonth = yearMonth,
            totalGrossIncome = summaries.sumOf { it.netPay },
            totalMinutes = summaries.sumOf { it.totalMinutes },
            totalCompletedShifts = summaries.sumOf { it.completedShiftCount },
            jobSummaries = summaries,
            totalPlannedShifts = summaries.sumOf { it.plannedShiftCount },
            totalProjectedIncome = summaries.sumOf { it.projectedTotalPay },
            totalTemplateMatches = summaries.sumOf { it.templateMatchCount },
            totalCustomShifts = summaries.sumOf { it.customShiftCount }
        )
    }
}
