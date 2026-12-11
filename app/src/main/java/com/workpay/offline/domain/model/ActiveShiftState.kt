package com.workpay.offline.domain.model

/**
 * Trạng thái ca đang bấm giờ lưu trong Preferences DataStore (cơ chế Timestamp Diffing).
 */
data class ActiveShiftState(
    val jobId: Long,
    val startEpochMillis: Long
)

/**
 * Bản nháp thông tin giờ ra tính toán từ Timestamp Diffing khi người dùng bấm "Kết thúc ca".
 */
data class ClockOutDraft(
    val date: String,
    val startMinuteOfDay: Int,
    val endMinuteOfDay: Int,
    val elapsedMillis: Long,
    val exceededMaxWindow: Boolean
)
