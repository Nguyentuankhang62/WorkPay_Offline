package com.workpay.offline.ui.schedule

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.workpay.offline.domain.logic.PayrollCalculator
import com.workpay.offline.domain.model.Job
import com.workpay.offline.domain.model.Shift
import com.workpay.offline.domain.model.ShiftStatus
import com.workpay.offline.ui.common.Formatters
import com.workpay.offline.ui.common.ShiftEditorMode
import com.workpay.offline.ui.common.ShiftEditorSheet
import com.workpay.offline.ui.common.WorkPayIcons
import java.time.DayOfWeek
import java.time.LocalDate

/**
 * Giao diện Tab 2: Xếp lịch thông minh (Thanh tuần & Lưới tháng, thẻ PLANNED viền nét đứt + "Chốt ca này",
 * thẻ COMPLETED nền đậm đã tính tiền, lặp hàng tuần và chống trùng lịch).
 */
@Composable
fun ScheduleScreen(
    viewModel: ScheduleViewModel,
    onNavigateToJobs: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    var today by remember { mutableStateOf(LocalDate.now()) }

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
        floatingActionButton = {
            if (state.activeSelectableJobs.isNotEmpty() || state.allJobsById.isNotEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = { viewModel.openCreateShiftSheet() },
                    icon = { Icon(WorkPayIcons.Plus, contentDescription = null) },
                    text = { Text("Xếp lịch") }
                )
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Thanh điều hướng Tháng / Tuần
            item {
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
                            style = MaterialTheme.typography.titleLarge
                        )
                        IconButton(onClick = { viewModel.navigatePeriod(1) }) {
                            Icon(WorkPayIcons.ChevronRight, contentDescription = "Sau")
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = { viewModel.jumpToToday() }) {
                            Text("Hôm nay")
                        }
                        FilterChip(
                            selected = state.isMonthOverviewExpanded,
                            onClick = { viewModel.toggleMonthOverview() },
                            label = {
                                Text(if (state.isMonthOverviewExpanded) "Lưới tháng" else "Theo tuần")
                            }
                        )
                    }
                }
            }

            // Chế độ xem: Thanh chọn ngày theo tuần HOẶC Lưới tổng quan cả tháng
            item {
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

            state.bannerMessage?.let { msg ->
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(msg, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            TextButton(onClick = { viewModel.clearBanner() }) {
                                Text("Đóng")
                            }
                        }
                    }
                }
            }

            // Tiêu đề danh sách ca của ngày đang chọn
            item {
                Text(
                    text = "Lịch ngày ${Formatters.formatVietnameseDate(state.selectedDate.toString())}",
                    style = MaterialTheme.typography.titleMedium
                )
            }

            if (state.allJobsById.isEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Hãy thêm ít nhất một Công việc hoặc Lịch học ở tab Công việc trước khi xếp lịch.",
                                style = MaterialTheme.typography.bodyLarge
                            )
                            Button(onClick = onNavigateToJobs) {
                                Text("Mở tab Công việc")
                            }
                        }
                    }
                }
            } else if (state.selectedDayShifts.isEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Ngày này đang trống lịch.",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedButton(onClick = { viewModel.openCreateShiftSheet() }) {
                                Icon(WorkPayIcons.Plus, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Thêm ca làm / lịch học")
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
                        onQuickComplete = { viewModel.openCompletePlannedSheet(shift) }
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
                initialShiftId = existing?.id ?: 0L,
                initialJobId = existing?.jobId ?: candidateJobs.first().id,
                initialDate = existing?.date ?: state.selectedDate.toString(),
                initialStartMinute = existing?.startMinuteOfDay ?: (7 * 60 + 30),
                initialEndMinute = existing?.endMinuteOfDay ?: (11 * 60 + 30),
                initialMultiplier = existing?.multiplier ?: 1.0,
                initialBonusAmount = existing?.bonusAmount ?: 0L,
                initialStatus = when (target.mode) {
                    ShiftEditorMode.COMPLETE_PLANNED -> ShiftStatus.COMPLETED
                    ShiftEditorMode.SCHEDULE_CREATE -> ShiftStatus.PLANNED
                    else -> existing?.status ?: ShiftStatus.PLANNED
                },
                initialNote = existing?.note ?: "",
                onCheckSingleConflicts = { d, s, e, ex -> viewModel.checkSingleConflicts(d, s, e, ex) },
                onPreviewWeeklyConflicts = if (target.mode == ShiftEditorMode.SCHEDULE_CREATE) {
                    { anchor, days, weeks, s, e ->
                        viewModel.previewWeeklyConflicts(anchor, days, weeks, s, e)
                    }
                } else null,
                onSubmit = { submission -> viewModel.saveShiftSubmission(submission) },
                onDelete = if (existing != null && target.mode == ShiftEditorMode.SCHEDULE_EDIT) {
                    { viewModel.deleteShift(existing.id) }
                } else null,
                onDismiss = { viewModel.dismissSheet() }
            )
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
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            weekDays.forEach { day ->
                val isSelected = day == selectedDate
                val isToday = day == today
                val dayShifts = shiftsByDate[day.toString()].orEmpty()

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            when {
                                isSelected -> MaterialTheme.colorScheme.primary
                                isToday -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                                else -> Color.Transparent
                            }
                        )
                        .clickable { onSelectDate(day) }
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = Formatters.shortDayOfWeekVi(day.dayOfWeek),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isSelected) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = day.dayOfMonth.toString(),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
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
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth()) {
                DayOfWeek.entries.forEach { dow ->
                    Text(
                        text = Formatters.shortDayOfWeekVi(dow),
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            cells.chunked(7).forEach { weekRow ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    weekRow.forEach { date ->
                        if (date == null) {
                            Spacer(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                            )
                        } else {
                            val isSelected = date == selectedDate
                            val isToday = date == today
                            val dayShifts = shiftsByDate[date.toString()].orEmpty()

                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        when {
                                            isSelected -> MaterialTheme.colorScheme.primary
                                            isToday -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                            else -> Color.Transparent
                                        }
                                    )
                                    .clickable { onSelectDate(date) }
                                    .padding(vertical = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = date.dayOfMonth.toString(),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isSelected || isToday) FontWeight.Bold else FontWeight.Normal,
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
            val rawColor = Formatters.parseColorHex(jobsById[jobId]?.colorHex ?: "#0B6E4F")
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(if (selectedBackground) Color.White else rawColor)
            )
        }
    }
}

/**
 * Thẻ hiển thị ca trên lịch:
 * - PLANNED: Viền nét đứt, nền nhạt trong suốt, có nút "Chốt ca này" đối với công việc tính lương.
 * - COMPLETED: Nền đậm đặc, thanh màu dọc bên trái và hiển thị số tiền đã kiếm được.
 */
@Composable
private fun ScheduleShiftCard(
    shift: Shift,
    job: Job?,
    onEdit: () -> Unit,
    onQuickComplete: () -> Unit
) {
    val jobColor = Formatters.parseColorHex(job?.colorHex ?: "#0B6E4F")
    val isPaidJob = job?.isPaid != false
    val isCompleted = shift.status == ShiftStatus.COMPLETED && isPaidJob

    val containerColor = if (isCompleted) {
        jobColor.copy(alpha = 0.20f)
    } else {
        jobColor.copy(alpha = 0.07f)
    }

    val dashedModifier = if (!isCompleted) {
        Modifier.drawBehind {
            val stroke = Stroke(
                width = 2.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f), 0f)
            )
            drawRoundRect(
                color = jobColor.copy(alpha = 0.85f),
                cornerRadius = CornerRadius(16.dp.toPx()),
                style = stroke
            )
        }
    } else {
        Modifier
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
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
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(11.dp)
                                .clip(CircleShape)
                                .background(jobColor)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = job?.name ?: "Lịch",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Surface(
                        color = if (isCompleted) jobColor else jobColor.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = when {
                                !isPaidJob -> "Lịch học / Bận"
                                isCompleted -> "Đã chốt"
                                else -> "Dự kiến"
                            },
                            color = if (isCompleted) Color.White else jobColor,
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${Formatters.formatTimeRange(shift.startMinuteOfDay, shift.endMinuteOfDay)} (${
                            Formatters.formatDurationMinutes(shift.durationMinutes)
                        })",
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

                if (shift.note.isNotBlank()) {
                    Text(
                        text = shift.note,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Nút "Chốt ca này" trên thẻ dự kiến của Công việc tính lương
                if (isPaidJob && !isCompleted) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        Button(
                            onClick = onQuickComplete,
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(WorkPayIcons.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Chốt ca này")
                        }
                    }
                }
            }
        }
    }
}
