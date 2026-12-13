package com.workpay.offline.domain.logic

import com.workpay.offline.domain.model.Job
import com.workpay.offline.domain.model.Shift
import com.workpay.offline.domain.model.ShiftStatus
import com.workpay.offline.domain.model.ShiftTemplate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Calendar

class ShiftAlarmCalculatorTest {

    @Test
    fun `computeAlarmMinuteOfDay handles normal early shift and midnight wraparound`() {
        assertEquals(315, ShiftAlarmCalculator.computeAlarmMinuteOfDay(360, 45)) // 06:00 - 45p = 05:15
        assertEquals(1415, ShiftAlarmCalculator.computeAlarmMinuteOfDay(20, 45)) // 00:20 - 45p = 23:35
        assertTrue(ShiftAlarmCalculator.isPreviousDayAlarm(startMinuteOfDay = 20, alarmMinuteOfDay = 1415))
        assertFalse(ShiftAlarmCalculator.isPreviousDayAlarm(startMinuteOfDay = 360, alarmMinuteOfDay = 315))
    }

    @Test
    fun `resolveEffectiveLeadMinutes honors template override and disableAlarm`() {
        val job = Job(id = 1L, name = "Cafe", hourlyRate = 30_000L, colorHex = "#0A6B4C", defaultAlarmLeadMinutes = 45)
        val inheritTpl = ShiftTemplate(id = 1L, jobId = 1L, name = "Sáng", startMinuteOfDay = 360, endMinuteOfDay = 660)
        val overrideTpl = ShiftTemplate(id = 2L, jobId = 1L, name = "Rất sớm", startMinuteOfDay = 300, endMinuteOfDay = 600, alarmLeadMinutes = 60)
        val disabledTpl = ShiftTemplate(id = 3L, jobId = 1L, name = "Chiều", startMinuteOfDay = 840, endMinuteOfDay = 1080, disableAlarm = true)

        assertEquals(45, ShiftAlarmCalculator.resolveEffectiveLeadMinutes(job, null))
        assertEquals(45, ShiftAlarmCalculator.resolveEffectiveLeadMinutes(job, inheritTpl))
        assertEquals(60, ShiftAlarmCalculator.resolveEffectiveLeadMinutes(job, overrideTpl))
        assertNull(ShiftAlarmCalculator.resolveEffectiveLeadMinutes(job, disabledTpl))
    }

    @Test
    fun `resolveAlarmTriggerDateTime and 24h auto dispatch window handle overnight boundaries`() {
        val shiftDate = LocalDate.of(2026, 12, 14)
        val trigger = ShiftAlarmCalculator.resolveAlarmTriggerDateTime(shiftDate, startMinuteOfDay = 20, alarmMinuteOfDay = 1415)
        assertEquals(LocalDateTime.of(2026, 12, 13, 23, 35), trigger)

        val nowWithin24h = LocalDateTime.of(2026, 12, 13, 8, 30)
        assertTrue(ShiftAlarmCalculator.shouldAutoDispatchSingleShift(shiftDate, 20, 1415, nowWithin24h))

        val alreadyPassed = LocalDateTime.of(2026, 12, 14, 0, 1)
        assertFalse(ShiftAlarmCalculator.shouldAutoDispatchSingleShift(shiftDate, 20, 1415, alreadyPassed))

        val farFuture = LocalDate.of(2026, 12, 20)
        assertFalse(ShiftAlarmCalculator.shouldAutoDispatchSingleShift(farFuture, 360, 315, nowWithin24h))
    }

    @Test
    fun `resolveAlarmCalendarDays shifts weekday back when alarm crosses midnight`() {
        val days = setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY)
        val sameDay = ShiftAlarmCalculator.resolveAlarmCalendarDays(days, startMinuteOfDay = 360, alarmMinuteOfDay = 315)
        assertEquals(arrayListOf(Calendar.MONDAY, Calendar.WEDNESDAY), sameDay)

        val prevDay = ShiftAlarmCalculator.resolveAlarmCalendarDays(days, startMinuteOfDay = 20, alarmMinuteOfDay = 1415)
        assertEquals(arrayListOf(Calendar.SUNDAY, Calendar.TUESDAY), prevDay)
    }

    @Test
    fun `buildAlarmLabel formats job name with start time`() {
        assertEquals("Phục vụ Cafe (06:00)", ShiftAlarmCalculator.buildAlarmLabel("  Phục vụ Cafe ", 360))
    }

    @Test
    fun `computeSyncableShiftAlarmAfterJobLeadChange preserves custom overrides, past shifts, and supports disabling`() {
        val prevJob = Job(id = 1L, name = "Cafe", hourlyRate = 30_000L, colorHex = "#0A6B4C", defaultAlarmLeadMinutes = 45)
        val newJob = prevJob.copy(defaultAlarmLeadMinutes = 30)
        val disabledJob = prevJob.copy(defaultAlarmLeadMinutes = null)
        val today = "2026-12-13"

        val autoPlanned = Shift(1L, 1L, "2026-12-14", 360, 660, 30_000L, status = ShiftStatus.PLANNED, alarmMinuteOfDay = 315)
        val customPlanned = autoPlanned.copy(id = 2L, alarmMinuteOfDay = 300) // tự chỉnh 05:00
        val pastPlanned = autoPlanned.copy(id = 3L, date = "2026-12-10")
        val completedShift = autoPlanned.copy(id = 4L, status = ShiftStatus.COMPLETED)

        assertEquals(AlarmSyncUpdate(330), ShiftAlarmCalculator.computeSyncableShiftAlarmAfterJobLeadChange(autoPlanned, prevJob, newJob, today))
        assertEquals(AlarmSyncUpdate(null), ShiftAlarmCalculator.computeSyncableShiftAlarmAfterJobLeadChange(autoPlanned, prevJob, disabledJob, today))
        assertNull(ShiftAlarmCalculator.computeSyncableShiftAlarmAfterJobLeadChange(customPlanned, prevJob, newJob, today))
        assertNull(ShiftAlarmCalculator.computeSyncableShiftAlarmAfterJobLeadChange(pastPlanned, prevJob, newJob, today))
        assertNull(ShiftAlarmCalculator.computeSyncableShiftAlarmAfterJobLeadChange(completedShift, prevJob, newJob, today))
    }
}
