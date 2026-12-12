package com.workpay.offline.domain.logic

import com.workpay.offline.domain.model.Job
import com.workpay.offline.domain.model.ShiftTemplate

/**
 * Tự động kiểm tra xem ca làm có rơi vào khung giờ được hưởng phụ cấp cố định của Công việc hay không,
 * đồng thời kết hợp phụ cấp của nút Ca mẫu (ShiftTemplate) nếu người dùng bấm chọn nhanh ca mẫu.
 */
object ShiftAllowanceMatcher {

    fun computeAutoAllowance(job: Job, startMinuteOfDay: Int): Long {
        if (!job.isPaid || job.allowanceAmount <= 0L) return 0L
        val normalizedStart = startMinuteOfDay.coerceIn(0, 1439)
        val winStart = job.allowanceStartMinute.coerceIn(0, 1439)
        val winEnd = job.allowanceEndMinute.coerceIn(0, 1440)

        val matches = when {
            winStart < winEnd -> normalizedStart in winStart until winEnd
            winStart == winEnd -> normalizedStart == winStart
            else -> normalizedStart >= winStart || normalizedStart < winEnd
        }
        return if (matches) job.allowanceAmount else 0L
    }

    fun resolveEffectiveAllowance(
        job: Job,
        startMinuteOfDay: Int,
        appliedTemplate: ShiftTemplate? = null
    ): Long {
        if (!job.isPaid) return 0L
        if (appliedTemplate != null && appliedTemplate.defaultAllowance > 0L) {
            return appliedTemplate.defaultAllowance
        }
        return computeAutoAllowance(job, startMinuteOfDay)
    }
}
