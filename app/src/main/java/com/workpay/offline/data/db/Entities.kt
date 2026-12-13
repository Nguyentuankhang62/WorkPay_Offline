package com.workpay.offline.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.workpay.offline.domain.logic.ShiftAlarmCalculator
import com.workpay.offline.domain.model.Job
import com.workpay.offline.domain.model.MonthlyAdjustment
import com.workpay.offline.domain.model.Shift
import com.workpay.offline.domain.model.ShiftStatus
import com.workpay.offline.domain.model.ShiftTemplate

/**
 * Bảng lưu công việc tính lương (isPaid = true) hoặc mục lịch bận không lương (isPaid = false).
 */
@Entity(tableName = "jobs")
data class JobEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val name: String,
    val hourlyRate: Long,
    val colorHex: String,
    val isPaid: Boolean = true,
    val isActive: Boolean = true,
    val allowanceAmount: Long = 0L,
    val allowanceStartMinute: Int = 300,
    val allowanceEndMinute: Int = 720,
    val defaultAlarmLeadMinutes: Int? = null
) {
    fun toDomain(): Job = Job(
        id = id,
        name = name,
        hourlyRate = hourlyRate,
        colorHex = colorHex,
        isPaid = isPaid,
        isActive = isActive,
        allowanceAmount = if (isPaid) allowanceAmount.coerceAtLeast(0L) else 0L,
        allowanceStartMinute = allowanceStartMinute.coerceIn(0, 1439),
        allowanceEndMinute = allowanceEndMinute.coerceIn(0, 1440),
        defaultAlarmLeadMinutes = ShiftAlarmCalculator.sanitizeLeadMinutes(defaultAlarmLeadMinutes)
    )

    companion object {
        fun fromDomain(job: Job): JobEntity = JobEntity(
            id = job.id,
            name = job.name.trim(),
            hourlyRate = if (job.isPaid) job.hourlyRate.coerceAtLeast(0L) else 0L,
            colorHex = job.colorHex,
            isPaid = job.isPaid,
            isActive = job.isActive,
            allowanceAmount = if (job.isPaid) job.allowanceAmount.coerceAtLeast(0L) else 0L,
            allowanceStartMinute = job.allowanceStartMinute.coerceIn(0, 1439),
            allowanceEndMinute = job.allowanceEndMinute.coerceIn(0, 1440),
            defaultAlarmLeadMinutes = ShiftAlarmCalculator.sanitizeLeadMinutes(job.defaultAlarmLeadMinutes)
        )
    }
}

/**
 * Bảng lưu ca làm việc và lịch trình cá nhân.
 * Dùng khóa ngoại RESTRICT để ngăn xóa nhầm công việc đã có dữ liệu lịch sử lương.
 */
@Entity(
    tableName = "shifts",
    foreignKeys = [
        ForeignKey(
            entity = JobEntity::class,
            parentColumns = ["id"],
            childColumns = ["jobId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index(value = ["date"]),
        Index(value = ["jobId"]),
        Index(value = ["date", "status"])
    ]
)
data class ShiftEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val jobId: Long,
    val date: String,
    val startMinuteOfDay: Int,
    val endMinuteOfDay: Int,
    val hourlyRateSnapshot: Long,
    val multiplier: Double = 1.0,
    val bonusAmount: Long = 0L,
    val status: ShiftStatus,
    val note: String = "",
    val alarmMinuteOfDay: Int? = null
) {
    fun toDomain(): Shift = Shift(
        id = id,
        jobId = jobId,
        date = date,
        startMinuteOfDay = startMinuteOfDay,
        endMinuteOfDay = endMinuteOfDay,
        hourlyRateSnapshot = hourlyRateSnapshot,
        multiplier = multiplier,
        bonusAmount = bonusAmount,
        status = status,
        note = note,
        alarmMinuteOfDay = alarmMinuteOfDay?.coerceIn(0, 1439)
    )

    companion object {
        fun fromDomain(shift: Shift): ShiftEntity = ShiftEntity(
            id = shift.id,
            jobId = shift.jobId,
            date = shift.date,
            startMinuteOfDay = shift.startMinuteOfDay,
            endMinuteOfDay = shift.endMinuteOfDay,
            hourlyRateSnapshot = shift.hourlyRateSnapshot.coerceAtLeast(0L),
            multiplier = shift.multiplier.coerceAtLeast(0.1),
            bonusAmount = shift.bonusAmount.coerceAtLeast(0L),
            status = shift.status,
            note = shift.note.trim(),
            alarmMinuteOfDay = shift.alarmMinuteOfDay?.coerceIn(0, 1439)
        )
    }
}

/**
 * Bảng lưu khoản thưởng, phụ cấp (số dương) hoặc khấu trừ (số âm) theo tháng của từng công việc.
 */
@Entity(
    tableName = "monthly_adjustments",
    foreignKeys = [
        ForeignKey(
            entity = JobEntity::class,
            parentColumns = ["id"],
            childColumns = ["jobId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index(value = ["yearMonth"]),
        Index(value = ["jobId", "yearMonth"])
    ]
)
data class MonthlyAdjustmentEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val jobId: Long,
    val yearMonth: String,
    val title: String,
    val amount: Long
) {
    fun toDomain(): MonthlyAdjustment = MonthlyAdjustment(
        id = id,
        jobId = jobId,
        yearMonth = yearMonth,
        title = title,
        amount = amount
    )

    companion object {
        fun fromDomain(adjustment: MonthlyAdjustment): MonthlyAdjustmentEntity = MonthlyAdjustmentEntity(
            id = adjustment.id,
            jobId = adjustment.jobId,
            yearMonth = adjustment.yearMonth,
            title = adjustment.title.trim(),
            amount = adjustment.amount
        )
    }
}

/**
 * Bảng lưu các nút Ca mẫu chọn nhanh (VD: "Ca 1 / Sáng: 07:00 – 14:00") của từng Công việc / Lịch học.
 */
@Entity(
    tableName = "shift_templates",
    foreignKeys = [
        ForeignKey(
            entity = JobEntity::class,
            parentColumns = ["id"],
            childColumns = ["jobId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["jobId"])]
)
data class ShiftTemplateEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val jobId: Long,
    val name: String,
    val startMinuteOfDay: Int,
    val endMinuteOfDay: Int,
    val defaultAllowance: Long = 0L,
    val alarmLeadMinutes: Int? = null,
    val disableAlarm: Boolean = false
) {
    fun toDomain(): ShiftTemplate = ShiftTemplate(
        id = id,
        jobId = jobId,
        name = name,
        startMinuteOfDay = startMinuteOfDay,
        endMinuteOfDay = endMinuteOfDay,
        defaultAllowance = defaultAllowance,
        alarmLeadMinutes = ShiftAlarmCalculator.sanitizeLeadMinutes(alarmLeadMinutes),
        disableAlarm = disableAlarm
    )

    companion object {
        fun fromDomain(template: ShiftTemplate): ShiftTemplateEntity = ShiftTemplateEntity(
            id = template.id,
            jobId = template.jobId,
            name = template.name.trim(),
            startMinuteOfDay = template.startMinuteOfDay.coerceIn(0, 1439),
            endMinuteOfDay = template.endMinuteOfDay.coerceIn(1, 2879),
            defaultAllowance = template.defaultAllowance.coerceAtLeast(0L),
            alarmLeadMinutes = ShiftAlarmCalculator.sanitizeLeadMinutes(template.alarmLeadMinutes),
            disableAlarm = template.disableAlarm
        )
    }
}
