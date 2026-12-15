package com.workpay.offline.ui.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.workpay.offline.ui.schedule.PendingRecurringSyncState
import com.workpay.offline.ui.theme.WorkPayBorders
import com.workpay.offline.ui.theme.WorkPayShapes
import com.workpay.offline.ui.theme.WorkPaySpacing
import java.time.LocalDate

private enum class RecurringSyncMode {
    SINGLE_ONLY,
    ALL_SAME_WEEKDAY,
    CUSTOM_PICK
}

/**
 * Hộp thoại hỏi người dùng phạm vi đồng bộ khi chỉnh sửa một ca PLANNED
 * có các ca tương tự trong các tuần hiện tại và tương lai.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecurringShiftSyncDialog(
    pending: PendingRecurringSyncState,
    onConfirm: (selectedTargetIds: Set<Long>) -> Unit,
    onDismiss: () -> Unit
) {
    val sameDowCandidates = remember(pending) {
        pending.candidates.filter { it.sameDayOfWeekAsOriginal }
    }
    val sameDowIds = remember(sameDowCandidates) {
        sameDowCandidates.map { it.shift.id }.toSet()
    }
    val allCandidateIds = remember(pending) {
        pending.candidates.map { it.shift.id }.toSet()
    }
    val primaryDowLabel = remember(pending.originalShift.date) {
        runCatching {
            Formatters.shortDayOfWeekVi(LocalDate.parse(pending.originalShift.date).dayOfWeek)
        }.getOrDefault("")
    }

    var mode by remember(pending) {
        mutableStateOf(
            if (sameDowCandidates.isNotEmpty()) RecurringSyncMode.ALL_SAME_WEEKDAY
            else RecurringSyncMode.SINGLE_ONLY
        )
    }
    var customSelectedIds by remember(pending) {
        mutableStateOf(
            if (sameDowIds.isNotEmpty()) sameDowIds else allCandidateIds
        )
    }

    val effectiveTargetIds = when (mode) {
        RecurringSyncMode.SINGLE_ONLY -> emptySet()
        RecurringSyncMode.ALL_SAME_WEEKDAY -> sameDowIds
        RecurringSyncMode.CUSTOM_PICK -> customSelectedIds
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Đồng bộ các lịch giống nhau?") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 430.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(WorkPaySpacing.xs)
            ) {
                if (pending.summaryLines.isNotEmpty()) {
                    Surface(
                        shape = WorkPayShapes.card,
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(WorkPaySpacing.sm),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Thay đổi vừa chỉnh cho ${pending.job.name}:",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                            pending.summaryLines.forEach { line ->
                                Text("• $line", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }

                Text(
                    text = "Tìm thấy ${pending.candidates.size} buổi sắp tới cùng danh mục và khung giờ gốc:",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                SyncModeOptionRow(
                    selected = mode == RecurringSyncMode.SINGLE_ONLY,
                    title = "Chỉ cập nhật buổi này",
                    subtitle = Formatters.formatVietnameseDate(pending.editedDate),
                    onClick = { mode = RecurringSyncMode.SINGLE_ONLY }
                )

                if (sameDowCandidates.isNotEmpty()) {
                    SyncModeOptionRow(
                        selected = mode == RecurringSyncMode.ALL_SAME_WEEKDAY,
                        title = "Đồng bộ tất cả buổi cùng $primaryDowLabel sắp tới",
                        subtitle = "Gồm buổi này và ${sameDowCandidates.size} buổi $primaryDowLabel tuần sau",
                        onClick = { mode = RecurringSyncMode.ALL_SAME_WEEKDAY }
                    )
                }

                SyncModeOptionRow(
                    selected = mode == RecurringSyncMode.CUSTOM_PICK,
                    title = "Tự chọn từng buổi lặp cụ thể",
                    subtitle = "Đang chọn thêm ${customSelectedIds.size}/${pending.candidates.size} buổi",
                    onClick = { mode = RecurringSyncMode.CUSTOM_PICK }
                )

                if (mode == RecurringSyncMode.CUSTOM_PICK) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(WorkPaySpacing.xs),
                        verticalArrangement = Arrangement.spacedBy(WorkPaySpacing.xxs)
                    ) {
                        if (sameDowIds.isNotEmpty()) {
                            FilterChip(
                                selected = customSelectedIds == sameDowIds,
                                onClick = { customSelectedIds = sameDowIds },
                                label = { Text("Cùng $primaryDowLabel", maxLines = 1) }
                            )
                        }
                        FilterChip(
                            selected = customSelectedIds == allCandidateIds,
                            onClick = { customSelectedIds = allCandidateIds },
                            label = { Text("Tất cả (${allCandidateIds.size})", maxLines = 1) }
                        )
                        FilterChip(
                            selected = customSelectedIds.isEmpty(),
                            onClick = { customSelectedIds = emptySet() },
                            label = { Text("Bỏ chọn hết", maxLines = 1) }
                        )
                    }

                    pending.candidates.forEach { candidate ->
                        val s = candidate.shift
                        val checked = s.id in customSelectedIds
                        val timeRange = Formatters.formatTimeRange(s.startMinuteOfDay, s.endMinuteOfDay)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(WorkPayShapes.chip)
                                .clickable {
                                    customSelectedIds = if (checked) {
                                        customSelectedIds - s.id
                                    } else {
                                        customSelectedIds + s.id
                                    }
                                }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { isChecked ->
                                    customSelectedIds = if (isChecked) {
                                        customSelectedIds + s.id
                                    } else {
                                        customSelectedIds - s.id
                                    }
                                }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = Formatters.formatVietnameseDate(s.date),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1
                                    )
                                    if (candidate.sameDayOfWeekAsOriginal) {
                                        Surface(
                                            shape = WorkPayShapes.badge,
                                            color = MaterialTheme.colorScheme.secondaryContainer
                                        ) {
                                            Text(
                                                text = "Cùng thứ",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                }
                                val meta = buildString {
                                    append(timeRange)
                                    s.alarmMinuteOfDay?.let {
                                        append(" • Chuông ${Formatters.formatMinuteOfDay(it)}")
                                    }
                                    if (s.note.isNotBlank()) {
                                        append(" • ${s.note}")
                                    }
                                }
                                Text(
                                    text = meta,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(effectiveTargetIds) }) {
                val totalCount = 1 + effectiveTargetIds.size
                Text(if (totalCount == 1) "Lưu 1 buổi" else "Lưu $totalCount buổi")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Quay lại")
            }
        }
    )
}

@Composable
private fun SyncModeOptionRow(
    selected: Boolean,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Surface(
        shape = WorkPayShapes.chip,
        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
        border = WorkPayBorders.subtleCardBorder(),
        modifier = Modifier
            .fillMaxWidth()
            .clip(WorkPayShapes.chip)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RadioButton(selected = selected, onClick = onClick)
            Spacer(modifier = Modifier.width(4.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
