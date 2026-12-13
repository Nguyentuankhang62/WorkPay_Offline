package com.workpay.offline.notification

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class AlarmClockLinkerTest {

    @Test
    fun `buildAlarmIntentSpec converts minutes to hour and minute with skipUi`() {
        val spec = AlarmClockLinker.buildAlarmIntentSpec(
            alarmMinuteOfDay = 315,
            label = "Phục vụ Cafe (06:00)"
        )
        assertEquals(5, spec.hour)
        assertEquals(15, spec.minutes)
        assertEquals("Phục vụ Cafe (06:00)", spec.message)
        assertNull(spec.days)
        assertTrue(spec.skipUi)
    }

    @Test
    fun `buildAlarmIntentSpec clamps bounds and attaches deduplicated calendar days`() {
        val spec = AlarmClockLinker.buildAlarmIntentSpec(
            alarmMinuteOfDay = 2000,
            label = "Ca tối",
            weekdaysCalendarDays = listOf(Calendar.MONDAY, Calendar.MONDAY, Calendar.FRIDAY)
        )
        assertEquals(23, spec.hour)
        assertEquals(59, spec.minutes)
        assertEquals(arrayListOf(Calendar.MONDAY, Calendar.FRIDAY), spec.days)
    }
}
