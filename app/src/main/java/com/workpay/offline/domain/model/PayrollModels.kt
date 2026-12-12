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
 * - netPay: Thực nhận từ các ca ĐÃ CHỐT (COMPLETED) và thưởng/khấu trừ tháng.
 * - projectedTotalPay: Lương dự kiến nếu làm đủ cả các ca PLANNED đã đăng ký trong tháng.
 * - templateMatchCount / customShiftCount: Số ca đã làm khớp với Ca mẫu vs Ca khác tự điền.
 */
data class JobPayrollSummary(
    val job: Job,
    val completedShiftCount: Int,
    val totalMinutes: Int,
    val baseAndOtPay: Long,
    val totalShiftBonus: Long,
    val adjustments: List<MonthlyAdjustment>,
    val totalAdjustments: Long,
    val netPay: Long,
    val plannedShiftCount: Int = 0,
    val projectedShiftPay: Long = 0L,
    val projectedTotalPay: Long = netPay,
    val templateMatchCount: Int = 0,
    val customShiftCount: Int = completedShiftCount,
    val templateCountsByName: Map<String, Int> = emptyMap()
)

/**
 * Báo cáo bảng lương gộp toàn bộ công việc có lương trong một chu kỳ tháng (YYYY-MM).
 */
data class MonthlyPayrollReport(
    val yearMonth: String,
    val totalGrossIncome: Long,
    val totalMinutes: Int,
    val totalCompletedShifts: Int,
    val jobSummaries: List<JobPayrollSummary>,
    val totalPlannedShifts: Int = 0,
    val totalProjectedIncome: Long = totalGrossIncome,
    val totalTemplateMatches: Int = 0,
    val totalCustomShifts: Int = totalCompletedShifts
)
