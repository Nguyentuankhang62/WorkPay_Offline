package com.workpay.offline.domain.model

/**
 * Thông tin cảnh báo trùng lịch giữa ca dự định lưu và ca/lịch đã có.
 */
data class ShiftConflict(
    val conflictingShift: Shift,
    val conflictingJobName: String,
    val candidateDate: String
)

/**
 * Tổng kết lương tháng của một công việc cụ thể.
 */
data class JobPayrollSummary(
    val job: Job,
    val completedShiftCount: Int,
    val totalMinutes: Int,
    val baseAndOtPay: Long,
    val totalShiftBonus: Long,
    val adjustments: List<MonthlyAdjustment>,
    val totalAdjustments: Long,
    val netPay: Long
)

/**
 * Báo cáo bảng lương gộp toàn bộ công việc có lương trong một chu kỳ tháng (YYYY-MM).
 */
data class MonthlyPayrollReport(
    val yearMonth: String,
    val totalGrossIncome: Long,
    val totalMinutes: Int,
    val totalCompletedShifts: Int,
    val jobSummaries: List<JobPayrollSummary>
)
