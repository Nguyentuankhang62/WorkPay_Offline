package com.workpay.offline.domain.logic

import com.workpay.offline.domain.model.Job
import com.workpay.offline.domain.model.Shift
import com.workpay.offline.domain.model.ShiftStatus
import com.workpay.offline.domain.model.ShiftTemplate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class PayrollV12Test {

    @Test
    fun calculateMonthlyReport_tracksTemplateVsCustomShifts_andProjectedPayWithAutoAllowance() {
        val job = Job(
            id = 1L,
            name = "Phục vụ Cafe",
            hourlyRate = 25_000L,
            colorHex = "#0A6B4C",
            isPaid = true,
            allowanceAmount = 20_000L,
            allowanceStartMinute = 5 * 60,
            allowanceEndMinute = 12 * 60
        )
        val templates = listOf(
            ShiftTemplate(
                id = 10L,
                jobId = 1L,
                name = "Ca 1 / Sáng",
                startMinuteOfDay = 7 * 60,
                endMinuteOfDay = 14 * 60
            )
        )
        val shifts = listOf(
            // Ca 1 đã chốt khớp đúng Ca mẫu (7h * 25.000 + 20.000 = 195.000)
            Shift(
                id = 1L, jobId = 1L, date = "2026-12-01",
                startMinuteOfDay = 7 * 60, endMinuteOfDay = 14 * 60,
                hourlyRateSnapshot = 25_000L, bonusAmount = 20_000L, status = ShiftStatus.COMPLETED
            ),
            // Ca 2 đã chốt tự điền khung giờ khác (4h * 25.000 = 100.000)
            Shift(
                id = 2L, jobId = 1L, date = "2026-12-02",
                startMinuteOfDay = 15 * 60, endMinuteOfDay = 19 * 60,
                hourlyRateSnapshot = 25_000L, bonusAmount = 0L, status = ShiftStatus.COMPLETED
            ),
            // Ca 3 dự kiến sáng mai (chưa chốt, bonusAmount = 0 -> dự kiến tự cộng phụ cấp sáng +20.000 = 195.000)
            Shift(
                id = 3L, jobId = 1L, date = "2026-12-13",
                startMinuteOfDay = 7 * 60, endMinuteOfDay = 14 * 60,
                hourlyRateSnapshot = 25_000L, bonusAmount = 0L, status = ShiftStatus.PLANNED
            )
        )

        val report = PayrollCalculator.calculateMonthlyReport(
            yearMonth = "2026-12",
            jobs = listOf(job),
            shifts = shifts,
            adjustments = emptyList(),
            shiftTemplates = templates
        )

        val summary = report.jobSummaries.single()
        assertEquals(295_000L, report.totalGrossIncome)
        assertEquals(1, report.totalPlannedShifts)
        assertEquals(490_000L, report.totalProjectedIncome)
        assertEquals(1, summary.templateMatchCount)
        assertEquals(1, summary.customShiftCount)
        assertEquals(1, summary.templateCountsByName["Ca 1 / Sáng"])
    }

    @Test
    fun lockscreenFormatter_todayAndTomorrow_andWeekGrid_hideAllSalaryAmounts() {
        val jobs = mapOf(
            1L to Job(id = 1L, name = "Koi chiều", hourlyRate = 30_000L, colorHex = "#0A6B4C", isPaid = true),
            2L to Job(id = 2L, name = "Học ĐH", hourlyRate = 0L, colorHex = "#475569", isPaid = false)
        )
        val today = LocalDate.of(2026, 12, 12)
        val shifts = listOf(
            Shift(id = 1L, jobId = 1L, date = "2026-12-12", startMinuteOfDay = 13 * 60, endMinuteOfDay = 17 * 60, hourlyRateSnapshot = 30_000L, bonusAmount = 25_000L, status = ShiftStatus.PLANNED),
            Shift(id = 2L, jobId = 2L, date = "2026-12-13", startMinuteOfDay = 8 * 60, endMinuteOfDay = 11 * 60, hourlyRateSnapshot = 0L, status = ShiftStatus.PLANNED)
        )

        val notif = LockscreenScheduleFormatter.formatTodayAndTomorrow(
            today = today,
            shifts = shifts,
            jobsById = jobs
        )
        val notifAllText = (listOf(notif.title, notif.collapsedText) + notif.expandedLines).joinToString(" ")
        assertTrue(notifAllText.contains("Hôm nay"))
        assertTrue(notifAllText.contains("Ngày mai"))
        assertTrue(notifAllText.contains("Koi chiều"))
        assertTrue(notifAllText.contains("Học ĐH"))
        assertFalse(notifAllText.contains("30000"))
        assertFalse(notifAllText.contains("25000"))

        val week = LockscreenScheduleFormatter.formatWeekColumns(
            anchorDate = today,
            shifts = shifts,
            jobsById = jobs
        )
        assertEquals(7, week.size)
        assertEquals(LocalDate.of(2026, 12, 7), week.first().date)
        assertEquals(LocalDate.of(2026, 12, 13), week.last().date)
        assertEquals(1, week[5].entries.size) // T.7 12/12
        assertEquals(1, week[6].entries.size) // CN 13/12
    }
}
