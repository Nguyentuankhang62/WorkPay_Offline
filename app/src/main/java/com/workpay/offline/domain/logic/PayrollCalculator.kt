package com.workpay.offline.domain.logic

import com.workpay.offline.domain.model.Job
import com.workpay.offline.domain.model.JobPayrollSummary
import com.workpay.offline.domain.model.MonthlyAdjustment
import com.workpay.offline.domain.model.MonthlyPayrollReport
import com.workpay.offline.domain.model.Shift
import com.workpay.offline.domain.model.ShiftStatus
import kotlin.math.roundToLong

/**
 * Bộ máy tính lương cốt lõi dùng số nguyên Long (VNĐ) để chống sai số dấu phẩy động.
 */
object PayrollCalculator {

    /**
     * Tính lương cơ bản (đã nhân hệ số OT/lễ) theo đúng công thức:
     * ((endMinute - startMinute) / 60.0 * hourlyRateSnapshot * multiplier).roundToLong()
     */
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

    /**
     * Tổng tiền một ca = Lương cơ bản (có hệ số) + Tiền thưởng nóng / Tip của ca đó.
     */
    fun calculateShiftPay(shift: Shift): Long {
        val baseAndOt = calculateBaseAndOtPay(
            startMinuteOfDay = shift.startMinuteOfDay,
            endMinuteOfDay = shift.endMinuteOfDay,
            hourlyRateSnapshot = shift.hourlyRateSnapshot,
            multiplier = shift.multiplier
        )
        return baseAndOt + shift.bonusAmount
    }

    /**
     * Tổng hợp báo cáo bảng lương tháng (chu kỳ YYYY-MM, từ ngày 01 đến cuối tháng).
     * Chỉ tính các công việc có lương (isPaid == true) và các ca đã chốt (COMPLETED).
     */
    fun calculateMonthlyReport(
        yearMonth: String,
        jobs: List<Job>,
        shifts: List<Shift>,
        adjustments: List<MonthlyAdjustment>
    ): MonthlyPayrollReport {
        val monthPrefix = "$yearMonth-"
        val paidJobs = jobs.filter { it.isPaid }
        val paidJobIds = paidJobs.map { it.id }.toSet()

        // Chỉ gom các ca COMPLETED thuộc đúng tháng đang xem và thuộc Job có tính lương
        val completedMonthShiftsByJob = shifts
            .filter { shift ->
                shift.status == ShiftStatus.COMPLETED &&
                    shift.date.startsWith(monthPrefix) &&
                    shift.jobId in paidJobIds
            }
            .groupBy { it.jobId }

        val monthAdjustmentsByJob = adjustments
            .filter { adj -> adj.yearMonth == yearMonth && adj.jobId in paidJobIds }
            .groupBy { it.jobId }

        val summaries = paidJobs.mapNotNull { job ->
            val jobShifts = completedMonthShiftsByJob[job.id].orEmpty()
            val jobAdjustments = monthAdjustmentsByJob[job.id].orEmpty()

            // Giữ lại Job đang hoạt động hoặc Job cũ có phát sinh dữ liệu lương trong tháng đó
            if (!job.isActive && jobShifts.isEmpty() && jobAdjustments.isEmpty()) {
                return@mapNotNull null
            }

            val totalMinutes = jobShifts.sumOf { it.durationMinutes }
            val baseAndOtPay = jobShifts.sumOf {
                calculateBaseAndOtPay(
                    startMinuteOfDay = it.startMinuteOfDay,
                    endMinuteOfDay = it.endMinuteOfDay,
                    hourlyRateSnapshot = it.hourlyRateSnapshot,
                    multiplier = it.multiplier
                )
            }
            val totalShiftBonus = jobShifts.sumOf { it.bonusAmount }
            val totalAdjustments = jobAdjustments.sumOf { it.amount }
            val netPay = baseAndOtPay + totalShiftBonus + totalAdjustments

            JobPayrollSummary(
                job = job,
                completedShiftCount = jobShifts.size,
                totalMinutes = totalMinutes,
                baseAndOtPay = baseAndOtPay,
                totalShiftBonus = totalShiftBonus,
                adjustments = jobAdjustments,
                totalAdjustments = totalAdjustments,
                netPay = netPay
            )
        }

        return MonthlyPayrollReport(
            yearMonth = yearMonth,
            totalGrossIncome = summaries.sumOf { it.netPay },
            totalMinutes = summaries.sumOf { it.totalMinutes },
            totalCompletedShifts = summaries.sumOf { it.completedShiftCount },
            jobSummaries = summaries
        )
    }
}
