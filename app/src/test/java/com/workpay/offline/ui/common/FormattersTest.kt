package com.workpay.offline.ui.common

import org.junit.Assert.assertEquals
import org.junit.Test

class FormattersTest {

    @Test
    fun formatVnd_formatsPositiveZeroAndNegativeWithDotGrouping() {
        assertEquals("0 đ", Formatters.formatVnd(0L))
        assertEquals("25.000 đ", Formatters.formatVnd(25_000L))
        assertEquals("1.450.500 đ", Formatters.formatVnd(1_450_500L))
        assertEquals("-100.000 đ", Formatters.formatVnd(-100_000L))
    }

    @Test
    fun formatMinuteOfDay_handlesSameDayMidnightAndNextDayOverflow() {
        assertEquals("06:00", Formatters.formatMinuteOfDay(360))
        assertEquals("21:30", Formatters.formatMinuteOfDay(21 * 60 + 30))
        assertEquals("24:00", Formatters.formatMinuteOfDay(1440))
        assertEquals("01:30 (+1)", Formatters.formatMinuteOfDay(1440 + 90))
    }

    @Test
    fun formatDurationAndElapsed_formatsCleanVietnameseStrings() {
        assertEquals("45p", Formatters.formatDurationMinutes(45))
        assertEquals("4h", Formatters.formatDurationMinutes(240))
        assertEquals("4h 30p", Formatters.formatDurationMinutes(270))
        assertEquals("03:15:42", Formatters.formatElapsedMillis((3 * 3600 + 15 * 60 + 42) * 1000L))
    }
}
