package com.workpay.offline.ui.tracker

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.workpay.offline.domain.logic.PayrollCalculator
import com.workpay.offline.domain.logic.ShiftAllowanceMatcher
import com.workpay.offline.domain.model.Job
import com.workpay.offline.domain.model.Shift
import com.workpay.offline.domain.model.ShiftStatus
import com.workpay.offline.notification.AlarmClockLinker
import com.workpay.offline.notification.LockscreenScheduleNotifier
import com.workpay.offline.ui.common.AlarmStatusBannerCard
import com.workpay.offline.ui.common.Formatters
import com.workpay.offline.ui.common.FutureShiftAlarmDialog
import com.workpay.offline.ui.common.ShiftAlarmBadgeChip
import com.workpay.offline.ui.common.ShiftEditorMode
import com.workpay.offline.ui.common.ShiftEditorSheet
import com.workpay.offline.ui.common.WorkPayIcons
import com.workpay.offline.ui.common.dispatchWeeklyAlarmFromChip
import com.workpay.offline.ui.common.tryImmediateAlarmChipDispatch
import com.workpay.offline.ui.theme.WorkPayBorders
import com.workpay.offline.ui.theme.WorkPayShapes
import com.workpay.offline.ui.theme.WorkPaySpacing

/**
 * Giao diện Tab 1 "Hôm nay" (phiên bản tinh gọn không đồng hồ đếm giây):
 * - Hiển thị rõ danh sách ca làm & lịch học đã xếp trong ngày để bấm "Chốt ca" 1 chạm.
 * - Nút ghim lịch lên màn hình khóa ngay trên đầu trang (tương thích Samsung One UI 8.5).
 * - Cụm nút thêm nhanh ca làm / ca bù ở dưới vùng ngón cái.
 */
@Composable
fun TimeTrackerScreen(
    viewModel: TimeTrackerViewModel,
    onNavigateToSchedule: () -> Unit,
    onNavigateToJobs: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var futureAlarmTarget by remember { mutableStateOf<Shift?>(null) }

    LaunchedEffect(state.pendingAlarmSync) {
        val cmd = state.pendingAlarmSync ?: return@LaunchedEffect
        val result = AlarmClockLinker.dispatchSetAlarm(context, cmd.spec)
        viewModel.onAlarmSyncDispatched(cmd, result)
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted && LockscreenScheduleNotifier.areSystemNotificationsEnabled(context)) {
            viewModel.setLockscreenScheduleEnabled(
                enabled = true,
                feedbackMessage = "Đã ghim lịch hôm nay lên màn hình khóa!"
            )
        } else {
            LockscreenScheduleNotifier.openAppNotificationSettings(context)
            viewModel.postBanner("Hãy bật công tắc 'Cho phép thông báo' trong trang cài đặt vừa mở để hiện lên màn hình khóa.")
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) {
                viewModel.refreshTodayIfChanged()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(WorkPaySpacing.md),
            verticalArrangement = Arrangement.spacedBy(WorkPaySpacing.sm)
        ) {
            // 1. Tiêu đề trang + Nút Ghim màn hình khóa ngay tầm mắt
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Hôm nay",
                            style = MaterialTheme.typography.headlineLarge
                        )
                        Text(
                            text = Formatters.formatVietnameseDate(state.todayDate),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }

                    val canShowNow = state.lockscreenEnabled &&
                        LockscreenScheduleNotifier.canPostNotificationsNow(context)
                    Surface(
                        shape = WorkPayShapes.chip,
                        color = if (canShowNow) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surface,
                        border = WorkPayBorders.subtleCardBorder(),
                        modifier = Modifier
                            .clip(WorkPayShapes.chip)
                            .clickable {
                                if (canShowNow) {
                                    viewModel.setLockscreenScheduleEnabled(
                                        enabled = false,
                                        feedbackMessage = "Đã gỡ lịch khỏi màn hình khóa."
                                    )
                                } else if (!LockscreenScheduleNotifier.hasNotificationPermission(context) &&
                                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                                ) {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else if (!LockscreenScheduleNotifier.canPostNotificationsNow(context)) {
                                    viewModel.setLockscreenScheduleEnabled(true)
                                    LockscreenScheduleNotifier.openAppNotificationSettings(context)
                                    viewModel.postBanner("Hãy bật 'Cho phép thông báo' và chọn Hiện trên Màn hình khóa trong cài đặt.")
                                } else {
                                    viewModel.setLockscreenScheduleEnabled(
                                        enabled = true,
                                        feedbackMessage = "Đã ghim lịch hôm nay lên màn hình khóa!"
                                    )
                                }
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = WorkPayIcons.LockscreenPin,
                                contentDescription = null,
                                tint = if (canShowNow) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (canShowNow) "Đã ghim khóa" else "Ghim màn khóa",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (canShowNow) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            state.banner?.let { banner ->
                item {
                    AlarmStatusBannerCard(
                        banner = banner,
                        onOpenClock = {
                            if (!AlarmClockLinker.openClockApp(context)) {
                                viewModel.postBanner("Không tìm thấy ứng dụng Đồng hồ trên thiết bị.")
                            }
                        },
                        onDismiss = { viewModel.clearBanner() }
                    )
                }
            }

            // 2. Thẻ Hero Tổng kết thu nhập & tiến độ ca hôm nay
            item {
                Card(
                    shape = WorkPayShapes.hero,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(WorkPaySpacing.lg),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(WorkPaySpacing.xxs)) {
                            Text(
                                text = "THU NHẬP ĐÃ CHỐT HÔM NAY",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
                            )
                            Text(
                                text = Formatters.formatVnd(state.todayEarnedTotal),
                                style = MaterialTheme.typography.headlineLarge,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        }
                        Surface(
                            shape = WorkPayShapes.card,
                            color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.16f)
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalAlignment = Alignment.End
                            ) {
                                Text(
                                    text = "${state.todayCompletedPaidCount}/${state.todayTotalPaidCount} ca làm",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    maxLines = 1
                                )
                                Text(
                                    text = "Đã làm ${Formatters.formatDurationMinutes(state.todayWorkedMinutes)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.9f),
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            // 3. Danh sách Lịch trình trong ngày
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Lịch trình hôm nay (${state.todayAllShifts.size})",
                        style = MaterialTheme.typography.titleLarge
                    )
                    TextButton(onClick = onNavigateToSchedule) {
                        Text("Xem tuần →", maxLines = 1)
                    }
                }
            }

            if (state.allJobsById.isEmpty()) {
                item {
                    Surface(
                        shape = WorkPayShapes.card,
                        color = MaterialTheme.colorScheme.surface,
                        border = WorkPayBorders.subtleCardBorder(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(WorkPaySpacing.lg),
                            verticalArrangement = Arrangement.spacedBy(WorkPaySpacing.sm)
                        ) {
                            Text(
                                text = "Chào bạn! Hãy tạo các Công việc và Lịch học để bắt đầu lên lịch tuần & chốt lương.",
                                style = MaterialTheme.typography.bodyLarge
                            )
                            Button(
                                onClick = onNavigateToJobs,
                                shape = WorkPayShapes.button
                            ) {
                                Icon(WorkPayIcons.Plus, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Tạo Công việc và Lịch học")
                            }
                        }
                    }
                }
            } else if (state.todayAllShifts.isEmpty()) {
                item {
                    Surface(
                        shape = WorkPayShapes.card,
                        color = MaterialTheme.colorScheme.surface,
                        border = WorkPayBorders.subtleCardBorder(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(WorkPaySpacing.xl),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(WorkPaySpacing.xs)
                        ) {
                            Text(
                                text = "Hôm nay bạn chưa xếp ca nào.",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "Bạn có thể xếp trước lịch cố định ở tab Xếp lịch hoặc ghi nhanh ca làm phát sinh bằng nút bên dưới.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(state.todayAllShifts, key = { it.id }) { shift ->
                    val job = state.allJobsById[shift.jobId]
                    TodayTimelineCard(
                        shift = shift,
                        job = job,
                        onCompleteClick = { viewModel.openCompletePlannedSheet(shift) },
                        onCardClick = { viewModel.openEditShiftSheet(shift) },
                        onAlarmChipClick = {
                            val immediateMsg = tryImmediateAlarmChipDispatch(context, shift, job)
                            if (immediateMsg != null) {
                                viewModel.postBanner(immediateMsg)
                            } else {
                                futureAlarmTarget = shift
                            }
                        }
                    )
                }
            }
        }

        // 4. Vùng thao tác 1 tay dưới cùng (Gọn gàng, không có đồng hồ đếm giờ rối mắt)
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 6.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = WorkPaySpacing.md, vertical = WorkPaySpacing.sm),
                horizontalArrangement = Arrangement.spacedBy(WorkPaySpacing.sm)
            ) {
                if (state.activePaidJobs.isEmpty()) {
                    Button(
                        onClick = onNavigateToJobs,
                        shape = WorkPayShapes.button,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(WorkPaySpacing.primaryButtonHeight)
                    ) {
                        Icon(WorkPayIcons.Plus, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Thêm công việc đầu tiên", fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                } else {
                    OutlinedButton(
                        onClick = onNavigateToSchedule,
                        shape = WorkPayShapes.button,
                        modifier = Modifier
                            .weight(1f)
                            .height(WorkPaySpacing.primaryButtonHeight)
                    ) {
                        Icon(WorkPayIcons.Calendar, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Xếp lịch", maxLines = 1)
                    }
                    Button(
                        onClick = { viewModel.openQuickLogSheet() },
                        shape = WorkPayShapes.button,
                        modifier = Modifier
                            .weight(1.45f)
                            .height(WorkPaySpacing.primaryButtonHeight)
                    ) {
                        Icon(WorkPayIcons.Plus, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Ghi ca làm / Ca bù", fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }
        }
    }

    val req = state.sheetRequest
    if (req != null) {
        val existing = req.shift
        val candidateJobs = remember(req, state.activePaidJobs, state.allJobsById) {
            if (existing != null) {
                listOfNotNull(state.allJobsById[existing.jobId])
            } else {
                state.activePaidJobs
            }
        }
        if (candidateJobs.isNotEmpty()) {
            ShiftEditorSheet(
                mode = req.mode,
                availableJobs = candidateJobs,
                shiftTemplates = state.shiftTemplates,
                initialShiftId = existing?.id ?: 0L,
                initialJobId = existing?.jobId ?: candidateJobs.first().id,
                initialDate = existing?.date ?: state.todayDate,
                initialStartMinute = existing?.startMinuteOfDay ?: (7 * 60),
                initialEndMinute = existing?.endMinuteOfDay ?: (14 * 60),
                initialMultiplier = existing?.multiplier ?: 1.0,
                initialBonusAmount = existing?.bonusAmount ?: 0L,
                initialStatus = if (req.mode == ShiftEditorMode.COMPLETE_PLANNED || req.mode == ShiftEditorMode.BACKFILL_COMPLETED) {
                    ShiftStatus.COMPLETED
                } else {
                    existing?.status ?: ShiftStatus.COMPLETED
                },
                initialNote = existing?.note ?: "",
                initialAlarmMinute = existing?.alarmMinuteOfDay,
                onCheckSingleConflicts = { d, s, e, ex -> viewModel.checkConflicts(d, s, e, ex) },
                onSaveTemplate = { tpl -> viewModel.saveShiftTemplate(tpl) },
                onDeleteTemplate = { id -> viewModel.deleteShiftTemplate(id) },
                onSubmit = { sub -> viewModel.saveShiftSubmission(sub) },
                onDelete = if (existing != null && req.mode == ShiftEditorMode.SCHEDULE_EDIT) {
                    { viewModel.deleteShift(existing.id) }
                } else null,
                onDismiss = { viewModel.dismissSheet() }
            )
        }
    }

    futureAlarmTarget?.let { targetShift ->
        val targetJob = state.allJobsById[targetShift.jobId]
        FutureShiftAlarmDialog(
            shift = targetShift,
            job = targetJob,
            onDismiss = { futureAlarmTarget = null },
            onSetWeeklyAlarm = {
                viewModel.postBanner(dispatchWeeklyAlarmFromChip(context, targetShift, targetJob))
                futureAlarmTarget = null
            },
            onOpenClockApp = {
                if (!AlarmClockLinker.openClockApp(context)) {
                    viewModel.postBanner("Không tìm thấy ứng dụng Đồng hồ trên thiết bị.")
                }
                futureAlarmTarget = null
            }
        )
    }
}

@Composable
private fun TodayTimelineCard(
    shift: Shift,
    job: Job?,
    onCompleteClick: () -> Unit,
    onCardClick: () -> Unit,
    onAlarmChipClick: () -> Unit
) {
    val jobColor = Formatters.parseColorHex(job?.colorHex ?: "#0A6B4C")
    val isPaid = job?.isPaid != false
    val isCompleted = shift.status == ShiftStatus.COMPLETED && isPaid

    val previewAllowance = if (isPaid && !isCompleted && shift.bonusAmount == 0L && job != null) {
        ShiftAllowanceMatcher.computeAutoAllowance(job, shift.startMinuteOfDay)
    } else {
        shift.bonusAmount
    }
    val expectedOrActualPay = if (isPaid) {
        PayrollCalculator.calculateShiftPay(shift.copy(bonusAmount = previewAllowance))
    } else {
        0L
    }

    Surface(
        shape = WorkPayShapes.card,
        color = MaterialTheme.colorScheme.surface,
        border = WorkPayBorders.subtleCardBorder(),
        modifier = Modifier
            .fillMaxWidth()
            .clip(WorkPayShapes.card)
            .clickable(onClick = onCardClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
        ) {
            Box(
                modifier = Modifier
                    .width(5.dp)
                    .fillMaxHeight()
                    .background(if (isCompleted) jobColor else jobColor.copy(alpha = 0.45f))
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(WorkPaySpacing.md),
                verticalArrangement = Arrangement.spacedBy(WorkPaySpacing.xs)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = job?.name ?: "Lịch trình",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f),
                        maxLines = 1
                    )
                    Surface(
                        shape = WorkPayShapes.badge,
                        color = when {
                            !isPaid -> MaterialTheme.colorScheme.surfaceVariant
                            isCompleted -> jobColor
                            else -> jobColor.copy(alpha = 0.14f)
                        }
                    ) {
                        Text(
                            text = when {
                                !isPaid -> "Lịch cá nhân"
                                isCompleted -> "Đã chốt"
                                else -> "Dự kiến"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = when {
                                !isPaid -> MaterialTheme.colorScheme.onSurfaceVariant
                                isCompleted -> Color.White
                                else -> jobColor
                            },
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${Formatters.formatTimeRange(shift.startMinuteOfDay, shift.endMinuteOfDay)} • ${
                            Formatters.formatDurationMinutes(shift.durationMinutes)
                        }",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (isPaid) {
                        Text(
                            text = Formatters.formatVnd(expectedOrActualPay),
                            style = MaterialTheme.typography.titleMedium,
                            color = if (isCompleted) jobColor else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                if (isPaid && previewAllowance > 0L) {
                    Text(
                        text = "Bao gồm phụ cấp / thưởng ca: +${Formatters.formatVnd(previewAllowance)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                if (shift.note.isNotBlank()) {
                    Text(
                        text = shift.note,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                val visibleAlarmMin = shift.alarmMinuteOfDay.takeIf { shift.status == ShiftStatus.PLANNED }
                if (visibleAlarmMin != null || (isPaid && !isCompleted)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (visibleAlarmMin != null) {
                            ShiftAlarmBadgeChip(
                                alarmMinuteOfDay = visibleAlarmMin,
                                startMinuteOfDay = shift.startMinuteOfDay,
                                onClick = onAlarmChipClick
                            )
                        } else {
                            Spacer(modifier = Modifier.width(1.dp))
                        }

                        if (isPaid && !isCompleted) {
                            Button(
                                onClick = onCompleteClick,
                                shape = WorkPayShapes.button
                            ) {
                                Icon(WorkPayIcons.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Chốt ca này", maxLines = 1, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}
