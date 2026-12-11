package com.workpay.offline.domain.logic

import com.workpay.offline.domain.model.ActiveShiftState
import com.workpay.offline.domain.model.Job
import com.workpay.offline.domain.model.Shift
import com.workpay.offline.domain.model.ShiftStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class LockscreenScheduleFormatterTest {

    private val zone = ZoneId.of("Asia/Ho_Chi_Minh")
    private val jobs = mapOf(
        1L to Job(id = 1L, name = "Phục vụ Cafe", hourlyRate = 28_500L, colorHex = "#0B6E4F", isPaid = true),
        2L to Job(id = 2L, name = "Lịch học ĐH", hourlyRate = 0L, colorHex = "#475569", isPaid = false)
    )

    @Test
    fun formatTodaySchedule_sortsByTime_andNeverLeaksSalaryOrTipAmounts() {
        val shifts = listOf(
            Shift(
                id = 2L, jobId = 1L, date = "2026-12-11",
                startMinuteOfDay = 17 * 60, endMinuteOfDay = 21 * 60,
                hourlyRateSnapshot = 28_500L, multiplier = 2.0, bonusAmount = 55_000L,
                status = ShiftStatus.PLANNED, note = "Tip riêng 55000"
            ),
            Shift(
                id = 1L, jobId = 2L, date = "2026-12-11",
                startMinuteOfDay = 7 * 60 + 30, endMinuteOfDay = 11 * 60,
                hourlyRateSnapshot = 0L, multiplier = 1.0, bonusAmount = 0L,
                status = ShiftStatus.PLANNED
            )
        )

        val content = LockscreenScheduleFormatter.formatTodaySchedule(
            todayDate = "2026-12-11",
            todayShifts = shifts,
            jobsById = jobs,
            activeShift = null,
            zoneId = zone
        )

        assertEquals(2, content.expandedLines.size)
        assertTrue(content.expandedLines[0].startsWith("07:30 – 11:00 • Lịch học ĐH"))
        assertTrue(content.expandedLines[1].startsWith("17:00 – 21:00 • Phục vụ Cafe"))

        // Tuyệt đối không rò rỉ bất kỳ con số lương, thưởng, hệ số hay ghi chú riêng tư nào trên màn hình khóa
        val combinedText = (listOf(content.title, content.collapsedText) + content.expandedLines).joinToString(" ")
        assertFalse(combinedText.contains("28500"))
        assertFalse(combinedText.contains("28.500"))
        assertFalse(combinedText.contains("55000"))
        assertFalse(combinedText.contains("55.000"))
        assertFalse(combinedText.contains("đ"))
        assertFalse(combinedText.contains("Tip riêng"))
    }

    @Test
    fun formatTodaySchedule_includesActiveClockInHeader_andHandlesEmptyDayCleanly() {
        val emptyDay = LockscreenScheduleFormatter.formatTodaySchedule(
            todayDate = "2026-12-11",
            todayShifts = emptyList(),
            jobsById = jobs,
            activeShift = null,
            zoneId = zone
        )
        assertTrue(emptyDay.collapsedText.contains("trống lịch", ignoreCase = true))

        val startMillis = LocalDateTime.of(2026, 12, 11, 8, 15, 0).atZone(zone).toInstant().toEpochMilli()
        val activeDay = LockscreenScheduleFormatter.formatTodaySchedule(
            todayDate = "2026-12-11",
            todayShifts = emptyList(),
            jobsById = jobs,
            activeShift = ActiveShiftState(jobId = 1L, startEpochMillis = startMillis),
            zoneId = zone
        )
        assertTrue(activeDay.collapsedText.contains("Phục vụ Cafe"))
        assertTrue(activeDay.collapsedText.contains("08:15"))
    }
}
