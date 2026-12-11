package com.workpay.offline.data.backup

import com.workpay.offline.domain.logic.PayrollCalculator
import com.workpay.offline.domain.model.Job
import com.workpay.offline.domain.model.MonthlyAdjustment
import com.workpay.offline.domain.model.Shift
import com.workpay.offline.domain.model.ShiftStatus
import com.workpay.offline.ui.common.Formatters
import java.util.Locale

/**
 * Bộ xuất bảng công CSV chuẩn RFC-4180 kèm ký tự UTF-8 BOM (\uFEFF) đầu file
 * để mở trực tiếp trên Microsoft Excel hiển thị đúng 100% tiếng Việt và dùng đối chiếu lương với quản lý.
 */
object CsvExporter {

    private const val UTF8_BOM = "\uFEFF"

    fun generateMonthlyCsv(
        yearMonth: String,
        jobs: List<Job>,
        shifts: List<Shift>,
        adjustments: List<MonthlyAdjustment>
    ): String {
        val paidJobsById = jobs.filter { it.isPaid }.associateBy { it.id }
        val monthPrefix = "$yearMonth-"

        val completedPaidShifts = shifts
            .filter {
                it.status == ShiftStatus.COMPLETED &&
                    it.date.startsWith(monthPrefix) &&
                    it.jobId in paidJobsById
            }
            .sortedWith(compareBy<Shift> { it.date }.thenBy { it.startMinuteOfDay })

        val report = PayrollCalculator.calculateMonthlyReport(yearMonth, jobs, shifts, adjustments)

        val sb = StringBuilder()
        sb.append(UTF8_BOM)

        // Dòng tiêu đề cột
        sb.appendRow(
            listOf(
                "Loại dòng",
                "Ngày / Tháng",
                "Công việc",
                "Giờ vào",
                "Giờ ra",
                "Số giờ",
                "Đơn giá (VNĐ/h)",
                "Hệ số OT",
                "Lương ca (VNĐ)",
                "Thưởng / Điều chỉnh (VNĐ)",
                "Thành tiền (VNĐ)",
                "Ghi chú"
            )
        )

        // Chi tiết từng ca đã chốt
        completedPaidShifts.forEach { shift ->
            val jobName = paidJobsById[shift.jobId]?.name ?: ""
            val hoursDecimal = String.format(Locale.US, "%.2f", shift.durationMinutes / 60.0)
            val baseOtPay = PayrollCalculator.calculateBaseAndOtPay(
                startMinuteOfDay = shift.startMinuteOfDay,
                endMinuteOfDay = shift.endMinuteOfDay,
                hourlyRateSnapshot = shift.hourlyRateSnapshot,
                multiplier = shift.multiplier
            )
            val totalShiftPay = baseOtPay + shift.bonusAmount

            sb.appendRow(
                listOf(
                    "Ca làm",
                    shift.date,
                    escapeTextCell(jobName),
                    Formatters.formatMinuteOfDay(shift.startMinuteOfDay),
                    Formatters.formatMinuteOfDay(shift.endMinuteOfDay),
                    hoursDecimal,
                    shift.hourlyRateSnapshot.toString(),
                    shift.multiplier.toString(),
                    baseOtPay.toString(),
                    shift.bonusAmount.toString(),
                    totalShiftPay.toString(),
                    escapeTextCell(shift.note)
                ),
                alreadySanitizedTextIndices = setOf(2, 11)
            )
        }

        // Các khoản thưởng / phụ cấp / khấu trừ cuối tháng
        adjustments
            .filter { it.yearMonth == yearMonth && it.jobId in paidJobsById }
            .forEach { adj ->
                val jobName = paidJobsById[adj.jobId]?.name ?: ""
                sb.appendRow(
                    listOf(
                        "Thưởng/Trừ tháng",
                        adj.yearMonth,
                        escapeTextCell(jobName),
                        "",
                        "",
                        "0.00",
                        "0",
                        "1.0",
                        "0",
                        adj.amount.toString(),
                        adj.amount.toString(),
                        escapeTextCell(adj.title)
                    ),
                    alreadySanitizedTextIndices = setOf(2, 11)
                )
            }

        // Dòng tổng kết theo từng Job và Tổng gộp toàn tháng
        report.jobSummaries.forEach { summary ->
            val hoursDecimal = String.format(Locale.US, "%.2f", summary.totalMinutes / 60.0)
            sb.appendRow(
                listOf(
                    "Tổng theo Job",
                    yearMonth,
                    escapeTextCell(summary.job.name),
                    "",
                    "",
                    hoursDecimal,
                    summary.job.hourlyRate.toString(),
                    "",
                    summary.baseAndOtPay.toString(),
                    (summary.totalShiftBonus + summary.totalAdjustments).toString(),
                    summary.netPay.toString(),
                    "${summary.completedShiftCount} ca đã chốt"
                ),
                alreadySanitizedTextIndices = setOf(2)
            )
        }

        val grandHours = String.format(Locale.US, "%.2f", report.totalMinutes / 60.0)
        sb.appendRow(
            listOf(
                "TỔNG THU NHẬP GỘP",
                yearMonth,
                "Tất cả công việc",
                "",
                "",
                grandHours,
                "",
                "",
                "",
                "",
                report.totalGrossIncome.toString(),
                "${report.totalCompletedShifts} ca hoàn tất"
            )
        )

        return sb.toString()
    }

    /**
     * Vô hiệu hóa ký tự kích hoạt công thức trên Excel (=, +, -, @) ở đầu ô văn bản do người dùng nhập.
     */
    private fun escapeTextCell(raw: String): String {
        if (raw.isEmpty()) return ""
        val first = raw.first()
        return if (first == '=' || first == '+' || first == '-' || first == '@') {
            "'$raw"
        } else {
            raw
        }
    }

    private fun StringBuilder.appendRow(
        cells: List<String>,
        alreadySanitizedTextIndices: Set<Int> = emptySet()
    ) {
        cells.forEachIndexed { index, value ->
            if (index > 0) append(',')
            val needsQuotes = value.contains(',') ||
                value.contains('"') ||
                value.contains('\n') ||
                value.contains('\r') ||
                (index in alreadySanitizedTextIndices && value.startsWith("'"))
            if (needsQuotes) {
                append('"')
                append(value.replace("\"", "\"\""))
                append('"')
            } else {
                append(value)
            }
        }
        append("\r\n")
    }
}
