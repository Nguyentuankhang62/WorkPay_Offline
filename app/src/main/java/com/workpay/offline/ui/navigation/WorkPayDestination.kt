package com.workpay.offline.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import com.workpay.offline.ui.common.WorkPayIcons

enum class WorkPayDestination(
    val title: String
) {
    TRACKER("Hôm nay"),
    SCHEDULE("Xếp lịch"),
    PAYROLL("Bảng lương"),
    JOBS("Công việc");

    @Composable
    fun currentIcon(): ImageVector = when (this) {
        TRACKER -> WorkPayIcons.Today
        SCHEDULE -> WorkPayIcons.Calendar
        PAYROLL -> WorkPayIcons.Wallet
        JOBS -> WorkPayIcons.Briefcase
    }
}
