package com.workpay.offline.ui.common

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.workpay.offline.domain.logic.ShiftAlarmCalculator
import com.workpay.offline.domain.model.Job
import com.workpay.offline.domain.model.Shift
import com.workpay.offline.notification.AlarmClockLinker
import com.workpay.offline.notification.AlarmDispatchResult
import com.workpay.offline.ui.theme.WorkPayShapes
import com.workpay.offline.ui.theme.WorkPaySpacing
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * Thông báo trạng thái dùng chung trên Tab Hôm nay và Tab Xếp lịch,
 * hỗ trợ nút mở nhanh ứng dụng Đồng hồ khi chỉnh/xóa ca có gắn báo thức.
 */
data class UiBannerState(
    val message: String,
    val showOpenClockAction: Boolean = false
)

@Composable
fun AlarmStatusBannerCard(
    banner: UiBannerState,
    onOpenClock: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        shape = WorkPayShapes.card,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = WorkPaySpacing.sm, vertical = WorkPaySpacing.xs),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = banner.message,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onDismiss) {
                    Text("Đóng", maxLines = 1)
                }
            }
            if (banner.showOpenClockAction) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onOpenClock) {
                        Icon(
                            imageVector = WorkPayIcons.Alarm,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Mở Đồng hồ", maxLines = 1, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
fun ShiftAlarmBadgeChip(
    alarmMinuteOfDay: Int,
    startMinuteOfDay: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isPrevDay = ShiftAlarmCalculator.isPreviousDayAlarm(startMinuteOfDay, alarmMinuteOfDay)
    Surface(
        shape = WorkPayShapes.badge,
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f),
        modifier = modifier
            .clip(WorkPayShapes.badge)
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = WorkPayIcons.Alarm,
                contentDescription = "Báo thức",
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = Formatters.formatMinuteOfDay(alarmMinuteOfDay) +
                    if (isPrevDay) " (hôm trước)" else "",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

@Composable
fun FutureShiftAlarmDialog(
    shift: Shift,
    job: Job?,
    onDismiss: () -> Unit,
    onSetWeeklyAlarm: () -> Unit,
    onOpenClockApp: () -> Unit
) {
    val alarmMin = shift.alarmMinuteOfDay ?: return
    val parsedDate = runCatching { LocalDate.parse(shift.date) }.getOrNull()
    val alarmTimeStr = Formatters.formatMinuteOfDay(alarmMin)
    val alarmDay = parsedDate?.let {
        ShiftAlarmCalculator.resolveAlarmDayOfWeek(it, shift.startMinuteOfDay, alarmMin)
    }
    val dayLabel = alarmDay?.let { Formatters.shortDayOfWeekVi(it) } ?: ""

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Báo thức ${job?.name ?: "Ca làm"} • $alarmTimeStr") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(WorkPaySpacing.xs)) {
                Text(
                    text = "Ứng dụng Đồng hồ Android chỉ hỗ trợ đặt báo thức lẻ trong vòng 24 giờ tới hoặc lặp theo thứ hàng tuần.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Khi gần tới ngày làm bạn có thể chạm lại vào chip $alarmTimeStr để đẩy 1 lần, hoặc đặt lặp sẵn vào $dayLabel hàng tuần ngay bây giờ.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(onClick = onSetWeeklyAlarm) {
                Text("Đặt lặp $dayLabel lúc $alarmTimeStr")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedButton(onClick = onOpenClockApp) {
                    Text("Mở Đồng hồ")
                }
                TextButton(onClick = onDismiss) {
                    Text("Đóng")
                }
            }
        }
    )
}

/**
 * Xử lý đồng bộ nhanh khi chạm vào chip báo thức trên thẻ ca:
 * - Nếu báo thức rơi vào 24h tới -> gọi ACTION_SET_ALARM ngay và trả về thông báo trạng thái.
 * - Nếu xa hơn 24h -> trả null để UI mở FutureShiftAlarmDialog.
 */
fun tryImmediateAlarmChipDispatch(
    context: Context,
    shift: Shift,
    job: Job?,
    now: LocalDateTime = LocalDateTime.now()
): String? {
    val alarmMin = shift.alarmMinuteOfDay ?: return null
    val parsedDate = runCatching { LocalDate.parse(shift.date) }.getOrNull() ?: return null
    if (!ShiftAlarmCalculator.shouldAutoDispatchSingleShift(parsedDate, shift.startMinuteOfDay, alarmMin, now)) {
        return null
    }
    val label = ShiftAlarmCalculator.buildAlarmLabel(job?.name ?: "Ca làm", shift.startMinuteOfDay)
    val spec = AlarmClockLinker.buildAlarmIntentSpec(alarmMin, label)
    return formatDispatchFeedback(
        result = AlarmClockLinker.dispatchSetAlarm(context, spec),
        successText = "Đã cài báo thức ${Formatters.formatMinuteOfDay(alarmMin)} trên ứng dụng Đồng hồ."
    )
}

fun dispatchWeeklyAlarmFromChip(
    context: Context,
    shift: Shift,
    job: Job?
): String {
    val alarmMin = shift.alarmMinuteOfDay
        ?: return "Ca này chưa bật giờ báo thức."
    val parsedDate = runCatching { LocalDate.parse(shift.date) }.getOrNull()
        ?: return "Ngày ca làm không hợp lệ."
    val calDays = ShiftAlarmCalculator.resolveAlarmCalendarDays(
        shiftDays = setOf(parsedDate.dayOfWeek),
        startMinuteOfDay = shift.startMinuteOfDay,
        alarmMinuteOfDay = alarmMin
    )
    val label = ShiftAlarmCalculator.buildAlarmLabel(
        jobName = job?.name ?: "Ca làm",
        startMinuteOfDay = shift.startMinuteOfDay
    )
    val spec = AlarmClockLinker.buildAlarmIntentSpec(alarmMin, label, calDays)
    val result = AlarmClockLinker.dispatchSetAlarm(context, spec)
    return formatDispatchFeedback(
        result = result,
        successText = "Đã đặt báo thức ${Formatters.formatMinuteOfDay(alarmMin)} lặp hàng tuần trên Đồng hồ."
    )
}

fun formatDispatchFeedback(result: AlarmDispatchResult, successText: String): String = when (result) {
    AlarmDispatchResult.Dispatched -> successText
    AlarmDispatchResult.NoClockApp -> "Không tìm thấy ứng dụng Đồng hồ trên thiết bị."
    is AlarmDispatchResult.Error -> "Chưa đặt được báo thức: ${result.detail}"
}
