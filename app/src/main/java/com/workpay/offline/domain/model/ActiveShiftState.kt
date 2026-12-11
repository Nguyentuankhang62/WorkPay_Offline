package com.workpay.offline.domain.model

/**
 * Trạng thái ca đang bấm giờ lưu trong Preferences DataStore (cơ chế Timestamp Diffing).
 */
data class ActiveShiftState(
    val jobId: Long,
    val startEpochMillis: Long,
    val linkedPlannedShiftId: Long? = null
)

/**
 * Bản nháp thông tin giờ ra tính toán từ Timestamp Diffing khi người dùng bấm "Kết thúc ca".
 * Nếu ca bấm giờ khớp với một ca dự kiến (PLANNED) của cùng công việc, resolvedShiftId lưu ID ca đó
 * để tự động nâng cấp ca dự kiến thành COMPLETED mà không tự báo trùng lịch với chính nó.
 */
data class ClockOutDraft(
    val date: String,
    val startMinuteOfDay: Int,
    val endMinuteOfDay: Int,
    val elapsedMillis: Long,
    val exceededMaxWindow: Boolean,
    val resolvedShiftId: Long = 0L
)
