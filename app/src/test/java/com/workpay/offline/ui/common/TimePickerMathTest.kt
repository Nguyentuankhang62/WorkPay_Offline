package com.workpay.offline.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TimePickerMathTest {

    @Test
    fun parseTypedHourMinute_acceptsValid24HourInputs_andRejectsOutOfRangeValues() {
        assertEquals(6 * 60 + 30, TimePickerMath.parseTypedHourMinute("06", "30"))
        assertEquals(0, TimePickerMath.parseTypedHourMinute("0", "0"))
        assertEquals(23 * 60 + 59, TimePickerMath.parseTypedHourMinute("23", "59"))

        // Nhập vượt ngưỡng 24h hoặc 60p hoặc rỗng -> trả về null để UI báo lỗi nhẹ thay vì văng app
        assertNull(TimePickerMath.parseTypedHourMinute("24", "00"))
        assertNull(TimePickerMath.parseTypedHourMinute("29", "95"))
        assertNull(TimePickerMath.parseTypedHourMinute("", "15"))
    }

    @Test
    fun splitToHourAndMinute_clampsAndExtractsExactComponents() {
        assertEquals(7 to 45, TimePickerMath.splitToHourAndMinute(7 * 60 + 45))
        assertEquals(23 to 59, TimePickerMath.splitToHourAndMinute(1999))
        assertEquals(0 to 0, TimePickerMath.splitToHourAndMinute(-10))
    }
}
