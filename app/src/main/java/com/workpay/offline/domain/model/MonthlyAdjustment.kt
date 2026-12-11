package com.workpay.offline.domain.model

/**
 * Khoản thưởng thêm, phụ cấp hoặc khấu trừ (số âm) theo tháng cho từng công việc.
 */
data class MonthlyAdjustment(
    val id: Long = 0L,
    val jobId: Long,
    val yearMonth: String,
    val title: String,
    val amount: Long
)
