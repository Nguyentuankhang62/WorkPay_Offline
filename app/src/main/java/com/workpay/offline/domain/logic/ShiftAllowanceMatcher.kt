package com.workpay.offline.domain.logic

import com.workpay.offline.domain.model.Job

/**
 * Tự động kiểm tra xem ca làm có rơi vào khung giờ được hưởng phụ cấp cố định của Công việc hay không.
 * Ví dụ: Ca sáng (giờ bắt đầu nằm trong [05:00, 12:00)) tự động cộng phụ cấp +20.000đ/ca.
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
}
