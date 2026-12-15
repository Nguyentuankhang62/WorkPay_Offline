package com.workpay.offline.ui.schedule

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.hypot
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
import com.workpay.offline.ui.common.AlarmStatusBannerCard
import com.workpay.offline.ui.common.Formatters
import com.workpay.offline.ui.common.FutureShiftAlarmDialog
import com.workpay.offline.ui.common.RecurringShiftSyncDialog
import com.workpay.offline.ui.common.ShiftAlarmBadgeChip
import com.workpay.offline.ui.common.ShiftEditorMode
import com.workpay.offline.ui.common.ShiftEditorSheet
import com.workpay.offline.ui.common.WorkPayIcons
import com.workpay.offline.ui.common.dispatchWeeklyAlarmFromChip
import com.workpay.offline.ui.common.tryImmediateAlarmChipDispatch
import com.workpay.offline.ui.theme.WorkPayBorders
import com.workpay.offline.ui.theme.WorkPayShapes
import com.workpay.offline.ui.theme.WorkPaySpacing
import java.time.DayOfWeek
import java.time.LocalDate

/**
 * Giao diện Tab 2: Xếp lịch thông minh chuẩn Design System v1.1.
 * - Tách thanh tiêu đề tháng và thanh Segmented Pill [ Theo tuần | Cả tháng ] thành 2 hàng rộng thoáng,
 *   khắc phục triệt để lỗi ép vỡ chữ trên màn hình ~360dp.
 */
@Composable
fun ScheduleScreen(
    viewModel: ScheduleViewModel,
    onNavigateToJobs: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var today by remember { mutableStateOf(LocalDate.now()) }
    var futureAlarmTarget by remember { mutableStateOf<Shift?>(null) }
    var showOcrImportDialog by remember { mutableStateOf(false) }

    LaunchedEffect(state.pendingAlarmSync) {
        val cmd = state.pendingAlarmSync ?: return@LaunchedEffect
        val result = AlarmClockLinker.dispatchSetAlarm(context, cmd.spec)
        viewModel.onAlarmSyncDispatched(cmd, result)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) {
                today = LocalDate.now()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = {
            if (state.activeSelectableJobs.isNotEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = { viewModel.openCreateShiftSheet() },
                    shape = WorkPayShapes.button,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    icon = { Icon(WorkPayIcons.Plus, contentDescription = null) },
                    text = { Text("Xếp lịch", maxLines = 1, fontWeight = FontWeight.Bold) }
                )
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(
                start = WorkPaySpacing.md,
                end = WorkPaySpacing.md,
                top = WorkPaySpacing.sm,
                bottom = WorkPaySpacing.bottomFabClearance
            ),
            verticalArrangement = Arrangement.spacedBy(WorkPaySpacing.sm)
        ) {
            // HÀNG 1: Điều hướng Tháng/Tuần + Nút Hôm nay (Thoáng rộng, không bao giờ vỡ chữ)
            item {
                Column(verticalArrangement = Arrangement.spacedBy(WorkPaySpacing.xs)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { viewModel.navigatePeriod(-1) }) {
                                Icon(WorkPayIcons.ChevronLeft, contentDescription = "Trước")
                            }
                            Text(
                                text = Formatters.formatYearMonthTitle(state.displayedMonth),
                                style = MaterialTheme.typography.headlineMedium,
                                maxLines = 1,
                                softWrap = false
                            )
                            IconButton(onClick = { viewModel.navigatePeriod(1) }) {
                                Icon(WorkPayIcons.ChevronRight, contentDescription = "Sau")
                            }
                        }

                        Surface(
                            shape = WorkPayShapes.chip,
                            color = MaterialTheme.colorScheme.surface,
                            border = WorkPayBorders.subtleCardBorder(),
                            modifier = Modifier
                                .clip(WorkPayShapes.chip)
                                .clickable { viewModel.jumpToToday() }
                        ) {
                            Text(
                                text = "Hôm nay",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }

                    // HÀNG 2: Thanh Segmented Pill [ Theo tuần | Cả tháng ] + Nút Quét ảnh gọn gàng
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(WorkPaySpacing.xs),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ScheduleViewModeSwitcher(
                            isMonthExpanded = state.isMonthOverviewExpanded,
                            onSelectMonthMode = { wantMonth ->
                                viewModel.setMonthOverviewExpanded(wantMonth)
                            },
                            modifier = Modifier.weight(1f)
                        )

                        if (state.activeSelectableJobs.isNotEmpty()) {
                            Surface(
                                shape = WorkPayShapes.chip,
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                                border = WorkPayBorders.subtleCardBorder(),
                                modifier = Modifier
                                    .clip(WorkPayShapes.chip)
                                    .clickable { showOcrImportDialog = true }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = WorkPayIcons.Camera,
                                        contentDescription = "Quét ảnh lịch",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "Quét ảnh",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Lịch theo tuần hoặc Lưới tháng chi tiết (vuốt xuống để mở rộng, vuốt lên để thu gọn)
            item {
                SwipeableCalendarContainer(
                    isMonthExpanded = state.isMonthOverviewExpanded,
                    onExpandMonth = { expanded -> viewModel.setMonthOverviewExpanded(expanded) },
                    onToggleExpand = { viewModel.toggleMonthOverview() }
                ) {
                    if (state.isMonthOverviewExpanded) {
                        MonthOverviewGrid(
                            cells = remember(state.displayedMonth) {
                                CalendarGridMath.monthGridCells(state.displayedMonth)
                            },
                            selectedDate = state.selectedDate,
                            today = today,
                            shiftsByDate = state.shiftsByDate,
                            jobsById = state.allJobsById,
                            onSelectDate = { viewModel.selectDate(it) }
                        )
                    } else {
                        WeekStripBar(
                            weekDays = remember(state.selectedDate) {
                                CalendarGridMath.weekDaysForDate(state.selectedDate)
                            },
                            selectedDate = state.selectedDate,
                            today = today,
                            shiftsByDate = state.shiftsByDate,
                            jobsById = state.allJobsById,
                            onSelectDate = { viewModel.selectDate(it) }
                        )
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

            item {
                Text(
                    text = Formatters.formatVietnameseDate(state.selectedDate.toString()),
                    style = MaterialTheme.typography.titleLarge
                )
            }

            if (state.activeSelectableJobs.isEmpty()) {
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
                                text = "Hãy thêm hoặc kích hoạt ít nhất một Công việc / Lịch học để xếp lịch.",
                                style = MaterialTheme.typography.bodyLarge
                            )
                            Button(
                                onClick = onNavigateToJobs,
                                shape = WorkPayShapes.button
                            ) {
                                Text("Mở tab Công việc")
                            }
                        }
                    }
                }
            } else if (state.selectedDayShifts.isEmpty()) {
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
                                text = "Ngày này đang trống lịch",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedButton(
                                onClick = { viewModel.openCreateShiftSheet() },
                                shape = WorkPayShapes.button
                            ) {
                                Icon(WorkPayIcons.Plus, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Thêm ca làm / lịch học", maxLines = 1)
                            }
                        }
                    }
                }
            } else {
                items(state.selectedDayShifts, key = { it.id }) { shift ->
                    val job = state.allJobsById[shift.jobId]
                    ScheduleShiftCard(
                        shift = shift,
                        job = job,
                        onEdit = { viewModel.openEditShiftSheet(shift) },
                        onQuickComplete = { viewModel.openCompletePlannedSheet(shift) },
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
    }

    val target = state.sheetTarget
    if (target != null) {
        val existing = target.existingShift
        val candidateJobs = remember(state.activeSelectableJobs, state.allJobsById, existing) {
            if (existing != null) {
                val existingJob = state.allJobsById[existing.jobId]
                if (existingJob != null && state.activeSelectableJobs.none { it.id == existingJob.id }) {
                    state.activeSelectableJobs + existingJob
                } else {
                    state.activeSelectableJobs
                }
            } else {
                state.activeSelectableJobs
            }
        }

        if (candidateJobs.isNotEmpty()) {
            ShiftEditorSheet(
                mode = target.mode,
                availableJobs = candidateJobs,
                shiftTemplates = state.shiftTemplates,
                initialShiftId = existing?.id ?: 0L,
                initialJobId = existing?.jobId ?: candidateJobs.first().id,
                initialDate = existing?.date ?: state.selectedDate.toString(),
                initialStartMinute = existing?.startMinuteOfDay ?: (7 * 60),
                initialEndMinute = existing?.endMinuteOfDay ?: (14 * 60),
                initialMultiplier = existing?.multiplier ?: 1.0,
                initialBonusAmount = existing?.bonusAmount ?: 0L,
                initialStatus = when (target.mode) {
                    ShiftEditorMode.COMPLETE_PLANNED -> ShiftStatus.COMPLETED
                    ShiftEditorMode.SCHEDULE_CREATE -> ShiftStatus.PLANNED
                    else -> existing?.status ?: ShiftStatus.PLANNED
                },
                initialNote = existing?.note ?: "",
                initialAlarmMinute = existing?.alarmMinuteOfDay,
                onCheckSingleConflicts = { d, s, e, ex -> viewModel.checkSingleConflicts(d, s, e, ex) },
                onPreviewWeeklyConflicts = if (target.mode == ShiftEditorMode.SCHEDULE_CREATE || target.mode == ShiftEditorMode.SCHEDULE_EDIT) {
                    { anchor, days, weeks, s, e, ex ->
                        viewModel.previewWeeklyConflicts(anchor, days, weeks, s, e, ex)
                    }
                } else null,
                onSaveTemplate = { tpl -> viewModel.saveShiftTemplate(tpl) },
                onDeleteTemplate = { id -> viewModel.deleteShiftTemplate(id) },
                onSubmit = { submission -> viewModel.saveShiftSubmission(submission) },
                onDelete = if (existing != null && target.mode == ShiftEditorMode.SCHEDULE_EDIT) {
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

    state.pendingRecurringSync?.let { pendingSync ->
        RecurringShiftSyncDialog(
            pending = pendingSync,
            onConfirm = { selectedIds -> viewModel.confirmRecurringSync(selectedIds) },
            onDismiss = { viewModel.dismissRecurringSync() }
        )
    }

    if (showOcrImportDialog && state.activeSelectableJobs.isNotEmpty()) {
        OcrScheduleImportDialog(
            initialAnchorDate = state.selectedDate,
            availableJobs = state.activeSelectableJobs,
            allJobsById = state.allJobsById,
            onLoadExistingShiftsForDates = { dates -> viewModel.loadExistingShiftsForDates(dates) },
            onImportConfirmed = { drafts, weeks ->
                viewModel.importOcrShifts(drafts, weeks)
                showOcrImportDialog = false
            },
            onDismiss = { showOcrImportDialog = false }
        )
    }
}

@Composable
private fun ScheduleViewModeSwitcher(
    isMonthExpanded: Boolean,
    onSelectMonthMode: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = WorkPayShapes.chip,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(WorkPaySpacing.xxs),
            horizontalArrangement = Arrangement.spacedBy(WorkPaySpacing.xxs)
        ) {
            listOf(false to "Theo tuần", true to "Cả tháng").forEach { (monthMode, title) ->
                val selected = isMonthExpanded == monthMode
                Surface(
                    shape = WorkPayShapes.badge,
                    color = if (selected) MaterialTheme.colorScheme.surface else Color.Transparent,
                    shadowElevation = if (selected) 1.dp else 0.dp,
                    modifier = Modifier
                        .weight(1f)
                        .clip(WorkPayShapes.badge)
                        .clickable { onSelectMonthMode(monthMode) }
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(vertical = 8.dp, horizontal = 8.dp)
                    )
                }
            }
        }
    }
}

private val MonthCellShiftPillShape = RoundedCornerShape(4.dp)

@Composable
private fun SwipeableCalendarContainer(
    isMonthExpanded: Boolean,
    onExpandMonth: (Boolean) -> Unit,
    onToggleExpand: () -> Unit,
    content: @Composable () -> Unit
) {
    val dragThresholdPx = with(LocalDensity.current) { 28.dp.toPx() }
    val currentExpanded by rememberUpdatedState(isMonthExpanded)
    val currentOnExpand by rememberUpdatedState(onExpandMonth)

    Surface(
        shape = WorkPayShapes.card,
        color = MaterialTheme.colorScheme.surface,
        border = WorkPayBorders.subtleCardBorder(),
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize()
            .pointerInput(dragThresholdPx) {
                val touchSlop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var totalDx = 0f
                    var totalDy = 0f
                    var slopCrossed = false
                    var handled = false
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                        if (change == null || !change.pressed) break
                        if (change.isConsumed) break
                        val delta = change.positionChange()
                        totalDx += delta.x
                        totalDy += delta.y

                        if (!slopCrossed) {
                            if (hypot(totalDx, totalDy) >= touchSlop) {
                                slopCrossed = true
                            } else {
                                continue
                            }
                        }

                        if (handled) {
                            change.consume()
                            continue
                        }

                        when (
                            CalendarGridMath.decideVerticalSwipeAction(
                                isMonthExpanded = currentExpanded,
                                totalDx = totalDx,
                                totalDy = totalDy,
                                thresholdPx = dragThresholdPx
                            )
                        ) {
                            VerticalSwipeAction.PASS_THROUGH_TO_PARENT -> {
                                // Nhường cử chỉ cho LazyColumn cha cuộn bình thường hoặc thao tác ngang
                                break
                            }
                            VerticalSwipeAction.EXPAND_TO_MONTH -> {
                                handled = true
                                change.consume()
                                currentOnExpand(true)
                            }
                            VerticalSwipeAction.COLLAPSE_TO_WEEK -> {
                                handled = true
                                change.consume()
                                currentOnExpand(false)
                            }
                            VerticalSwipeAction.AWAIT_THRESHOLD -> {
                                change.consume()
                            }
                        }
                    }
                }
            }
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            content()
            val handleLabel = if (isMonthExpanded) {
                "Vuốt lên để thu gọn về tuần"
            } else {
                "Vuốt xuống để xem lưới tháng chi tiết"
            }
            // Tay cầm trực quan để vuốt xuống/lên hoặc chạm bật/tắt lưới tháng chi tiết
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        role = Role.Button,
                        onClickLabel = handleLabel,
                        onClick = onToggleExpand
                    )
                    .padding(top = 2.dp, bottom = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(38.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.outlineVariant)
                )
                Text(
                    text = handleLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun WeekStripBar(
    weekDays: List<LocalDate>,
    selectedDate: LocalDate,
    today: LocalDate,
    shiftsByDate: Map<String, List<Shift>>,
    jobsById: Map<Long, Job>,
    onSelectDate: (LocalDate) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = WorkPaySpacing.xs, vertical = WorkPaySpacing.xs),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        weekDays.forEach { day ->
            val isSelected = day == selectedDate
            val isToday = day == today
            val dayShifts = shiftsByDate[day.toString()].orEmpty()

            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(WorkPayShapes.chip)
                    .background(
                        when {
                            isSelected -> MaterialTheme.colorScheme.primary
                            isToday -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                            else -> Color.Transparent
                        }
                    )
                    .clickable { onSelectDate(day) }
                    .padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = Formatters.shortDayOfWeekVi(day.dayOfWeek),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    color = if (isSelected) MaterialTheme.colorScheme.onPrimary
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = day.dayOfMonth.toString(),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    color = if (isSelected) MaterialTheme.colorScheme.onPrimary
                    else MaterialTheme.colorScheme.onSurface
                )
                JobColorDotsRow(
                    shifts = dayShifts,
                    jobsById = jobsById,
                    selectedBackground = isSelected
                )
            }
        }
    }
}

@Composable
private fun MonthOverviewGrid(
    cells: List<LocalDate?>,
    selectedDate: LocalDate,
    today: LocalDate,
    shiftsByDate: Map<String, List<Shift>>,
    jobsById: Map<Long, Job>,
    onSelectDate: (LocalDate) -> Unit
) {
    val weekRows = remember(cells) { cells.chunked(7) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = WorkPaySpacing.xs),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            DayOfWeek.entries.forEach { dow ->
                Text(
                    text = Formatters.shortDayOfWeekVi(dow),
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        weekRows.forEach { weekRow ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                weekRow.forEach { date ->
                    if (date == null) {
                        Spacer(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 78.dp)
                                .fillMaxHeight()
                        )
                    } else {
                        val isSelected = date == selectedDate
                        val isToday = date == today
                        val dayShifts = shiftsByDate[date.toString()].orEmpty()
                        val summary = remember(dayShifts) {
                            CalendarGridMath.summarizeDayCellShifts(dayShifts, maxVisible = 2)
                        }
                        val cellModifier = Modifier
                            .weight(1f)
                            .heightIn(min = 78.dp)
                            .fillMaxHeight()
                            .clip(WorkPayShapes.badge)
                            .background(
                                when {
                                    isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                    isToday -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.22f)
                                    else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f)
                                }
                            )
                            .then(
                                if (isSelected) {
                                    Modifier.border(
                                        width = 1.5.dp,
                                        color = MaterialTheme.colorScheme.primary,
                                        shape = WorkPayShapes.badge
                                    )
                                } else {
                                    Modifier
                                }
                            )
                            .clickable { onSelectDate(date) }
                            .padding(horizontal = 2.dp, vertical = 3.dp)

                        Column(
                            modifier = cellModifier,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            // Đặt số ngày và chỉ báo +N cùng một hàng trên cùng để giữ trọn khoảng trống cho 2 thanh ca và tránh cắt khi tăng cỡ chữ
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(
                                            when {
                                                isSelected -> MaterialTheme.colorScheme.primary
                                                isToday -> MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                                else -> Color.Transparent
                                            }
                                        )
                                        .padding(horizontal = 4.dp, vertical = 1.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = date.dayOfMonth.toString(),
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        fontWeight = if (isSelected || isToday) FontWeight.Bold else FontWeight.Medium,
                                        color = when {
                                            isSelected -> MaterialTheme.colorScheme.onPrimary
                                            isToday -> MaterialTheme.colorScheme.primary
                                            else -> MaterialTheme.colorScheme.onSurface
                                        }
                                    )
                                }

                                if (summary.overflowCount > 0) {
                                    Text(
                                        text = "+${summary.overflowCount}",
                                        fontSize = 8.5.sp,
                                        lineHeight = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }

                            summary.visibleShifts.forEach { shift ->
                                val job = jobsById[shift.jobId]
                                val jobColor = Formatters.parseColorHex(job?.colorHex ?: "#0A6B4C")
                                val isCompletedPaid = shift.status == ShiftStatus.COMPLETED && job?.isPaid == true
                                val compactJob = CalendarGridMath.formatCompactJobName(job?.name ?: "Lịch")
                                val compactHours = CalendarGridMath.formatCompactHourRange(
                                    shift.startMinuteOfDay,
                                    shift.endMinuteOfDay
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(IntrinsicSize.Min)
                                        .clip(MonthCellShiftPillShape)
                                        .background(
                                            if (isCompletedPaid) jobColor.copy(alpha = 0.9f)
                                            else jobColor.copy(alpha = 0.18f)
                                        ),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (!isCompletedPaid) {
                                        Box(
                                            modifier = Modifier
                                                .width(2.5.dp)
                                                .fillMaxHeight()
                                                .background(jobColor)
                                        )
                                    }
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 2.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = compactJob,
                                            fontSize = 8.sp,
                                            lineHeight = 9.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (isCompletedPaid) Color.White else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = compactHours,
                                            fontSize = 7.5.sp,
                                            lineHeight = 8.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = if (isCompletedPaid) Color.White.copy(alpha = 0.92f)
                                            else MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Clip
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun JobColorDotsRow(
    shifts: List<Shift>,
    jobsById: Map<Long, Job>,
    selectedBackground: Boolean
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        modifier = Modifier.height(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        shifts.map { it.jobId }.distinct().take(3).forEach { jobId ->
            val rawColor = Formatters.parseColorHex(jobsById[jobId]?.colorHex ?: "#0A6B4C")
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(if (selectedBackground) Color.White else rawColor)
            )
        }
    }
}

@Composable
private fun ScheduleShiftCard(
    shift: Shift,
    job: Job?,
    onEdit: () -> Unit,
    onQuickComplete: () -> Unit,
    onAlarmChipClick: () -> Unit
) {
    val jobColor = Formatters.parseColorHex(job?.colorHex ?: "#0A6B4C")
    val isPaidJob = job?.isPaid != false
    val isCompleted = shift.status == ShiftStatus.COMPLETED && isPaidJob

    val containerColor = if (isCompleted) {
        jobColor.copy(alpha = 0.16f)
    } else {
        MaterialTheme.colorScheme.surface
    }

    val dashedModifier = if (!isCompleted) {
        Modifier.drawBehind {
            val stroke = Stroke(
                width = 1.6.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f), 0f)
            )
            drawRoundRect(
                color = jobColor.copy(alpha = 0.75f),
                cornerRadius = CornerRadius(18.dp.toPx()),
                style = stroke
            )
        }
    } else {
        Modifier
    }

    val autoAllowanceHint = if (isPaidJob && !isCompleted && shift.bonusAmount == 0L && job != null) {
        ShiftAllowanceMatcher.computeAutoAllowance(job, shift.startMinuteOfDay)
    } else {
        0L
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(WorkPayShapes.card)
            .background(containerColor)
            .then(dashedModifier)
            .clickable { onEdit() }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
        ) {
            if (isCompleted) {
                Box(
                    modifier = Modifier
                        .width(6.dp)
                        .fillMaxHeight()
                        .background(jobColor)
                )
            }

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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(11.dp)
                                .clip(CircleShape)
                                .background(jobColor)
                        )
                        Spacer(modifier = Modifier.width(WorkPaySpacing.xs))
                        Text(
                            text = job?.name ?: "Lịch trình",
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1
                        )
                    }

                    Surface(
                        color = when {
                            !isPaidJob -> MaterialTheme.colorScheme.surfaceVariant
                            isCompleted -> jobColor
                            else -> jobColor.copy(alpha = 0.14f)
                        },
                        shape = WorkPayShapes.badge
                    ) {
                        Text(
                            text = when {
                                !isPaidJob -> "Lịch cá nhân"
                                isCompleted -> "Đã chốt"
                                else -> "Dự kiến"
                            },
                            color = when {
                                !isPaidJob -> MaterialTheme.colorScheme.onSurfaceVariant
                                isCompleted -> Color.White
                                else -> jobColor
                            },
                            style = MaterialTheme.typography.labelMedium,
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

                    if (isCompleted) {
                        Text(
                            text = Formatters.formatVnd(PayrollCalculator.calculateShiftPay(shift)),
                            style = MaterialTheme.typography.titleMedium,
                            color = jobColor,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                if (autoAllowanceHint > 0L) {
                    Text(
                        text = "Phụ cấp ca tự động: +${Formatters.formatVnd(autoAllowanceHint)}",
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
                if (visibleAlarmMin != null || (isPaidJob && !isCompleted)) {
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

                        if (isPaidJob && !isCompleted) {
                            Button(
                                onClick = onQuickComplete,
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
