package com.workpay.offline.domain.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class TimeTrackerMathTest {

    private val zone = ZoneId.of("Asia/Ho_Chi_Minh")

    @Test
    fun computeClockOutDraft_sameDayShift_mapsExactStartAndEndMinutes() {
        val startMillis = LocalDateTime.of(2026, 12, 11, 8, 15, 0).atZone(zone).toInstant().toEpochMilli()
        val endMillis = LocalDateTime.of(2026, 12, 11, 12, 45, 0).atZone(zone).toInstant().toEpochMilli()

        val draft = TimeTrackerMath.computeClockOutDraft(startMillis, endMillis, zone)
        assertEquals("2026-12-11", draft.date)
        assertEquals(8 * 60 + 15, draft.startMinuteOfDay)
        assertEquals(12 * 60 + 45, draft.endMinuteOfDay)
        assertFalse(draft.exceededMaxWindow)
    }

    @Test
    fun computeClockOutDraft_forgottenStopOver24Hours_clampsTo2879AndFlagsWarning() {
        val startMillis = LocalDateTime.of(2026, 12, 11, 18, 0, 0).atZone(zone).toInstant().toEpochMilli()
        // Quên bấm kết thúc suốt 40 tiếng sau (Chủ nhật 10:00)
        val endMillis = LocalDateTime.of(2026, 12, 13, 10, 0, 0).atZone(zone).toInstant().toEpochMilli()

        val draft = TimeTrackerMath.computeClockOutDraft(startMillis, endMillis, zone)
        assertEquals("2026-12-11", draft.date)
        assertEquals(18 * 60, draft.startMinuteOfDay)
        assertEquals(2879, draft.endMinuteOfDay)
        assertTrue(draft.exceededMaxWindow)
    }

    @Test
    fun computeClockOutDraft_immediateStopUnderOneMinute_ensuresAtLeastOneMinuteDuration() {
        val startMillis = LocalDateTime.of(2026, 12, 11, 14, 0, 10).atZone(zone).toInstant().toEpochMilli()
        val endMillis = LocalDateTime.of(2026, 12, 11, 14, 0, 25).atZone(zone).toInstant().toEpochMilli()

        val draft = TimeTrackerMath.computeClockOutDraft(startMillis, endMillis, zone)
        assertEquals(14 * 60, draft.startMinuteOfDay)
        assertEquals(14 * 60 + 1, draft.endMinuteOfDay)
        assertFalse(draft.exceededMaxWindow)
    }
}
