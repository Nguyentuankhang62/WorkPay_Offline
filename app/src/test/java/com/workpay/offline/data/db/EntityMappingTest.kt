package com.workpay.offline.data.db

import com.workpay.offline.domain.model.Job
import com.workpay.offline.domain.model.Shift
import com.workpay.offline.domain.model.ShiftStatus
import org.junit.Assert.assertEquals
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
}
