package com.workpay.offline.domain.logic

import com.workpay.offline.domain.model.Job
import com.workpay.offline.domain.model.MonthlyAdjustment
import com.workpay.offline.domain.model.Shift
import com.workpay.offline.domain.model.ShiftStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PayrollCalculatorTest {

    @Test
    fun calculateBaseAndOtPay_oddMinutes_roundsToNearestVnd() {
        // 47 phút (08:00 -> 08:47) với mức 25.000đ/h * 1.0 = 19.583,33... -> 19.583đ
        val pay47m = PayrollCalculator.calculateBaseAndOtPay(
            startMinuteOfDay = 8 * 60,
            endMinuteOfDay = 8 * 60 + 47,
            hourlyRateSnapshot = 25_000L,
            multiplier = 1.0
        )
        assertEquals(19_583L, pay47m)

        // 73 phút (1h13p) với mức 28.000đ/h * 1.0 = 34.066,66... -> 34.067đ
        val pay73m = PayrollCalculator.calculateBaseAndOtPay(
            startMinuteOfDay = 9 * 60,
            endMinuteOfDay = 10 * 60 + 13,
            hourlyRateSnapshot = 28_000L,
            multiplier = 1.0
        )
        assertEquals(34_067L, pay73m)
    }

    @Test
    fun calculateShiftPay_appliesOtMultiplierAndAddsBonus() {
        // 193 phút (3h13p) * 30.000đ/h * hệ số lễ 1.5 = 144.750đ + tip 20.000đ = 164.750đ
        val shift = Shift(
            id = 1L,
            jobId = 10L,
            date = "2026-12-05",
            startMinuteOfDay = 17 * 60,
            endMinuteOfDay = 20 * 60 + 13,
            hourlyRateSnapshot = 30_000L,
            multiplier = 1.5,
            bonusAmount = 20_000L,
            status = ShiftStatus.COMPLETED
        )
        assertEquals(164_750L, PayrollCalculator.calculateShiftPay(shift))
    }

    @Test
    fun calculateMonthlyReport_separatesMultiJobs_ignoresPlannedAndUnpaidBlocks() {
        val cafeJob = Job(id = 1L, name = "Phục vụ Cafe", hourlyRate = 25_000L, colorHex = "#0B6E4F", isPaid = true)
        val tutorJob = Job(id = 2L, name = "Gia sư Toán", hourlyRate = 120_000L, colorHex = "#1D4ED8", isPaid = true)
        val studyBlock = Job(id = 3L, name = "Lịch học ĐH", hourlyRate = 0L, colorHex = "#6B7280", isPaid = false)

        val shifts = listOf(
            // Cafe ca 1: 4 giờ * 22.000 (snapshot lương cũ trước khi tăng lên 25.000) + tip 15.000 = 103.000
            Shift(
                id = 1L, jobId = 1L, date = "2026-12-02",
                startMinuteOfDay = 7 * 60, endMinuteOfDay = 11 * 60,
                hourlyRateSnapshot = 22_000L, multiplier = 1.0, bonusAmount = 15_000L,
                status = ShiftStatus.COMPLETED
            ),
            // Cafe ca 2 ngày lễ: 4 giờ * 25.000 * 2.0 + tip 10.000 = 210.000
            Shift(
                id = 2L, jobId = 1L, date = "2026-12-10",
                startMinuteOfDay = 17 * 60, endMinuteOfDay = 21 * 60,
                hourlyRateSnapshot = 25_000L, multiplier = 2.0, bonusAmount = 10_000L,
                status = ShiftStatus.COMPLETED
            ),
            // Cafe ca dự kiến PLANNED -> không được cộng vào bảng lương thực nhận
            Shift(
                id = 3L, jobId = 1L, date = "2026-12-20",
                startMinuteOfDay = 7 * 60, endMinuteOfDay = 12 * 60,
                hourlyRateSnapshot = 25_000L, multiplier = 1.0, bonusAmount = 0L,
                status = ShiftStatus.PLANNED
            ),
            // Gia sư: 90 phút * 120.000 = 180.000
            Shift(
                id = 4L, jobId = 2L, date = "2026-12-08",
                startMinuteOfDay = 18 * 60, endMinuteOfDay = 19 * 60 + 30,
                hourlyRateSnapshot = 120_000L, multiplier = 1.0, bonusAmount = 0L,
                status = ShiftStatus.COMPLETED
            ),
            // Lịch học (isPaid = false) dù mang trạng thái COMPLETED và dữ liệu nhiễu vẫn phải bị loại trừ tuyệt đối
            Shift(
                id = 5L, jobId = 3L, date = "2026-12-08",
                startMinuteOfDay = 8 * 60, endMinuteOfDay = 11 * 60,
                hourlyRateSnapshot = 50_000L, multiplier = 1.0, bonusAmount = 10_000L,
                status = ShiftStatus.COMPLETED
            )
        )

        val adjustments = listOf(
            MonthlyAdjustment(id = 1L, jobId = 1L, yearMonth = "2026-12", title = "Thưởng chuyên cần", amount = 100_000L),
            MonthlyAdjustment(id = 2L, jobId = 1L, yearMonth = "2026-12", title = "Trừ làm vỡ ly", amount = -30_000L),
            MonthlyAdjustment(id = 3L, jobId = 3L, yearMonth = "2026-12", title = "Nhiễu mục không lương", amount = 999_000L)
        )

        val report = PayrollCalculator.calculateMonthlyReport("2026-12", listOf(cafeJob, tutorJob, studyBlock), shifts, adjustments)

        // Cafe: base+OT = 88.000 + 200.000 = 288.000; tip = 25.000; adj = +70.000 -> net = 383.000
        // Gia sư: base+OT = 180.000; tip = 0; adj = 0 -> net = 180.000
        // Tổng thu nhập gộp = 563.000, tổng số ca chốt = 3, tổng phút = 240 + 240 + 90 = 570
        assertEquals(563_000L, report.totalGrossIncome)
        assertEquals(3, report.totalCompletedShifts)
        assertEquals(570, report.totalMinutes)
        assertEquals(2, report.jobSummaries.size)
        assertTrue(report.jobSummaries.none { !it.job.isPaid })
    }

    @Test
    fun calculateMonthlyReport_monthBoundaryOvernightAndNegativeNetPay() {
        val job = Job(id = 1L, name = "Phục vụ Tối", hourlyRate = 30_000L, colorHex = "#0B6E4F", isPaid = true)
        // Ca bắt đầu tối 30/11/2026 21:00 đến 01:00 sáng 01/12/2026 (1260..1500 = 4 giờ = 120.000đ)
        val novOvernight = Shift(
            id = 1L, jobId = 1L, date = "2026-11-30",
            startMinuteOfDay = 21 * 60, endMinuteOfDay = 25 * 60,
            hourlyRateSnapshot = 30_000L, multiplier = 1.0, bonusAmount = 0L,
            status = ShiftStatus.COMPLETED
        )
        val novReport = PayrollCalculator.calculateMonthlyReport("2026-11", listOf(job), listOf(novOvernight), emptyList())
        assertEquals(120_000L, novReport.totalGrossIncome)

        // Sang tháng 12/2026 không bị tính trùng ca của đêm 30/11, và nếu có khoản trừ cọc đồng phục -300.000 so với ca 200.000 thì giữ nguyên âm -100.000
        val decShift = Shift(
            id = 2L, jobId = 1L, date = "2026-12-03",
            startMinuteOfDay = 8 * 60, endMinuteOfDay = 12 * 60,
            hourlyRateSnapshot = 50_000L, multiplier = 1.0, bonusAmount = 0L,
            status = ShiftStatus.COMPLETED
        )
        val decAdj = MonthlyAdjustment(id = 1L, jobId = 1L, yearMonth = "2026-12", title = "Cọc đồng phục", amount = -300_000L)
        val decReport = PayrollCalculator.calculateMonthlyReport(
            "2026-12",
            listOf(job),
            listOf(novOvernight, decShift),
            listOf(decAdj)
        )
        assertEquals(-100_000L, decReport.totalGrossIncome)
        assertEquals(-100_000L, decReport.jobSummaries.single().netPay)
    }
}
