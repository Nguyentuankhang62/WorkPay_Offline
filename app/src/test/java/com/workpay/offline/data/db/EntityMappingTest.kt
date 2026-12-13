package com.workpay.offline.data.db

import com.workpay.offline.domain.model.Job
import com.workpay.offline.domain.model.Shift
import com.workpay.offline.domain.model.ShiftStatus
import com.workpay.offline.domain.model.ShiftTemplate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EntityMappingTest {

    @Test
    fun jobEntityFromDomain_unpaidBusyBlock_forcesHourlyRateToZeroAndTrimsName() {
        val domainJob = Job(
            id = 5L,
            name = "  Lịch học Kinh tế  ",
            hourlyRate = 99_000L,
            colorHex = "#475569",
            isPaid = false,
            isActive = true
        )
        val entity = JobEntity.fromDomain(domainJob)
        assertEquals("Lịch học Kinh tế", entity.name)
        assertEquals(0L, entity.hourlyRate)
        assertEquals(false, entity.isPaid)
    }

    @Test
    fun shiftEntityRoundTrip_preservesSnapshotAndSanitizesNegativeInputs() {
        val domainShift = Shift(
            id = 12L,
            jobId = 1L,
            date = "2026-12-11",
            startMinuteOfDay = 360,
            endMinuteOfDay = 720,
            hourlyRateSnapshot = 28_000L,
            multiplier = 1.5,
            bonusAmount = -500L,
            status = ShiftStatus.COMPLETED,
            note = "  Ca sáng sớm  "
        )
        val restored = ShiftEntity.fromDomain(domainShift).toDomain()
        assertEquals(28_000L, restored.hourlyRateSnapshot)
        assertEquals(1.5, restored.multiplier, 0.0001)
        assertEquals(0L, restored.bonusAmount)
        assertEquals("Ca sáng sớm", restored.note)
    }

    @Test
    fun entityAlarmFields_roundTripAndClampOutOfRangeValues() {
        val job = Job(
            id = 1L, name = "Cafe", hourlyRate = 25_000L, colorHex = "#0A6B4C",
            defaultAlarmLeadMinutes = 500
        )
        assertEquals(360, JobEntity.fromDomain(job).toDomain().defaultAlarmLeadMinutes)

        val negativeLeadJob = job.copy(defaultAlarmLeadMinutes = -10)
        assertEquals(0, JobEntity.fromDomain(negativeLeadJob).toDomain().defaultAlarmLeadMinutes)

        val tpl = ShiftTemplate(
            id = 2L, jobId = 1L, name = "Ca sáng", startMinuteOfDay = 360, endMinuteOfDay = 720,
            alarmLeadMinutes = 45, disableAlarm = true
        )
        val restoredTpl = ShiftTemplateEntity.fromDomain(tpl).toDomain()
        assertEquals(45, restoredTpl.alarmLeadMinutes)
        assertTrue(restoredTpl.disableAlarm)

        val shift = Shift(
            id = 3L, jobId = 1L, date = "2026-12-14", startMinuteOfDay = 360, endMinuteOfDay = 720,
            hourlyRateSnapshot = 25_000L, status = ShiftStatus.PLANNED, alarmMinuteOfDay = 2000
        )
        assertEquals(1439, ShiftEntity.fromDomain(shift).toDomain().alarmMinuteOfDay)
        assertNull(ShiftEntity.fromDomain(shift.copy(alarmMinuteOfDay = null)).toDomain().alarmMinuteOfDay)
    }
}
