package com.workpay.offline.domain.logic

import com.workpay.offline.domain.model.Job
import com.workpay.offline.domain.model.Shift
import com.workpay.offline.domain.model.ShiftStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class OcrBatchImportMathTest {

    private val cafeJob = Job(
        id = 1L,
        name = "Cafe",
        hourlyRate = 25_000L,
        colorHex = "#0A6B4C",
        isPaid = true,
        allowanceAmount = 15_000L,
        allowanceStartMinute = 360,
        allowanceEndMinute = 600,
        defaultAlarmLeadMinutes = 45
    )
    private val studyJob = Job(
        id = 2L,
        name = "Lịch học",
        hourlyRate = 0L,
        colorHex = "#334155",
        isPaid = false,
        defaultAlarmLeadMinutes = 60
    )
    private val jobsById = mapOf(1L to cafeJob, 2L to studyJob)

    @Test
    fun buildBatchImportPlan_expandsWeeksSkipsDbAndIntraBatchConflicts_andPicksSingleNearest24hAlarm() {
        val existingOnDec16 = Shift(
            id = 50L, jobId = 1L, date = "2026-12-16",
            startMinuteOfDay = 420, endMinuteOfDay = 600,
            hourlyRateSnapshot = 25_000L, status = ShiftStatus.PLANNED
        )
        val drafts = listOf(
            // Ca 1: 15/12 lúc 14:00 (chuông 13:15 — trong 24h tính từ 08:00 15/12)
            OcrImportDraftItem(LocalDate.of(2026, 12, 15), 14 * 60, 21 * 60, 1L, "Khang"),
            // Ca 2: 16/12 lúc 07:00 (tuần 1 trùng DB, tuần 2 23/12 không trùng + nằm khung phụ cấp sáng 06:00-10:00)
            OcrImportDraftItem(LocalDate.of(2026, 12, 16), 7 * 60, 14 * 60, 1L, "Ca sáng"),
            // Ca trùng lặp ngay trong cùng lô nhập ở 15/12 18:00-20:00 -> phải bị bỏ qua cả 2 tuần
            OcrImportDraftItem(LocalDate.of(2026, 12, 15), 18 * 60, 20 * 60, 2L, "Trùng trong lô")
        )

        val plan = OcrBatchImportMath.buildBatchImportPlan(
            drafts = drafts,
            repeatWeeks = 2,
            jobsById = jobsById,
            existingNearbyShifts = listOf(existingOnDec16),
            now = LocalDateTime.of(2026, 12, 15, 8, 0)
        )

        // Tổng 6 khả năng (3 ca x 2 tuần):
        // 15/12 14-21 (lưu), 22/12 14-21 (lưu)
        // 16/12 7-14 (trùng DB -> bỏ), 23/12 7-14 (lưu kèm phụ cấp 15k)
        // 15/12 18-20 (trùng với 15/12 14-21 trong lô -> bỏ), 22/12 18-20 (trùng với 22/12 14-21 -> bỏ)
        assertEquals(3, plan.shiftsToInsert.size)
        assertEquals(3, plan.skippedConflictDescriptions.size)

        val dec23Morning = plan.shiftsToInsert.first { it.date == "2026-12-23" && it.startMinuteOfDay == 7 * 60 }
        assertEquals(15_000L, dec23Morning.bonusAmount)
        assertEquals(6 * 60 + 15, dec23Morning.alarmMinuteOfDay)

        // Chỉ đẩy duy nhất 1 báo thức gần nhất trong 24h (15/12 13:15 -> 795 phút)
        assertNotNull(plan.nearestAlarmSpec)
        assertEquals(13 * 60 + 15, plan.nearestAlarmMinute)
    }

    @Test
    fun buildBatchImportPlan_leavesNearestAlarmNullWhenAllShiftsAreBeyond24Hours() {
        val drafts = listOf(
            OcrImportDraftItem(LocalDate.of(2026, 12, 20), 7 * 60, 11 * 60, 2L, "An ninh mạng")
        )
        val plan = OcrBatchImportMath.buildBatchImportPlan(
            drafts = drafts,
            repeatWeeks = 1,
            jobsById = jobsById,
            existingNearbyShifts = emptyList(),
            now = LocalDateTime.of(2026, 12, 15, 8, 0)
        )

        assertEquals(1, plan.shiftsToInsert.size)
        assertEquals(6 * 60, plan.shiftsToInsert.single().alarmMinuteOfDay)
        assertNull(plan.nearestAlarmSpec)
    }
}
