package com.workpay.offline.ui.tracker

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.workpay.offline.domain.logic.PayrollCalculator
import com.workpay.offline.domain.logic.TimeTrackerMath
import com.workpay.offline.ui.common.Formatters
import com.workpay.offline.ui.common.ShiftEditorMode
import com.workpay.offline.ui.common.ShiftEditorSheet
import com.workpay.offline.ui.common.WorkPayIcons
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Giao diện Tab 1: Bấm công một tay tối ưu vùng ngón cái ở nửa dưới màn hình.
 * Đồng hồ hiển thị chỉ cập nhật khi Lifecycle ở trạng thái STARTED -> 0% CPU và 0% hao pin khi tắt màn hình.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TimeTrackerScreen(
    viewModel: TimeTrackerViewModel,
    onNavigateToJobs: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current

    var elapsedMillis by remember(state.activeShift) {
        mutableLongStateOf(
            state.activeShift?.let {
                TimeTrackerMath.computeElapsedMillis(it.startEpochMillis, System.currentTimeMillis())
            } ?: 0L
        )
    }

    // Tự động làm mới ngày hiện tại mỗi khi mở lại màn hình sau nửa đêm
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) {
                viewModel.refreshTodayIfChanged()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Vòng lặp UI tự đóng băng hoàn toàn khi tắt màn hình hoặc chuyển app xuống nền
    LaunchedEffect(state.activeShift, lifecycleOwner) {
        viewModel.refreshTodayIfChanged()
        val active = state.activeShift ?: run {
            elapsedMillis = 0L
            return@LaunchedEffect
        }
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                elapsedMillis = TimeTrackerMath.computeElapsedMillis(
                    startEpochMillis = active.startEpochMillis,
                    nowEpochMillis = System.currentTimeMillis()
                )
                delay(1_000L)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // NỬA TRÊN MÀN HÌNH: Tổng kết thu nhập hôm nay, lịch sử ca trong ngày & gợi ý ca dự kiến
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Chấm công hôm nay",
                style = MaterialTheme.typography.headlineMedium
            )
            Text(
                text = Formatters.formatVietnameseDate(state.todayDate),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            state.bannerMessage?.let { msg ->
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
                            Text("Ẩn")
                        }
                    }
                }
            }

            // Thẻ tổng kết thu nhập đã chốt trong ngày
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Thu nhập đã chốt hôm nay",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = Formatters.formatVnd(state.todayEarnedTotal),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = "${state.todayCompletedShifts.size} ca",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = Formatters.formatDurationMinutes(state.todayWorkedMinutes),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }

            // Gợi ý ca dự kiến trong ngày (nếu chưa bấm giờ)
            if (state.activeShift == null && state.todayPlannedPaidShifts.isNotEmpty()) {
                val nextPlanned = state.todayPlannedPaidShifts.first()
                val plannedJob = state.allJobsById[nextPlanned.jobId]
                if (plannedJob != null) {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Ca dự kiến hôm nay", style = MaterialTheme.typography.labelLarge)
                                Text(
                                    text = "${plannedJob.name} • ${
                                        Formatters.formatTimeRange(
                                            nextPlanned.startMinuteOfDay,
                                            nextPlanned.endMinuteOfDay
                                        )
                                    }",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    viewModel.startShift(
                                        jobIdOverride = plannedJob.id,
                                        plannedShiftId = nextPlanned.id
                                    )
                                }
                            ) {
                                Text("Vào ca")
                            }
                        }
                    }
                }
            }

            // Danh sách các ca đã hoàn tất trong hôm nay
            if (state.todayCompletedShifts.isNotEmpty()) {
                Text("Ca đã làm hôm nay", style = MaterialTheme.typography.titleMedium)
                state.todayCompletedShifts.forEach { shift ->
                    val job = state.allJobsById[shift.jobId]
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = job?.name ?: "Công việc",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = Formatters.formatTimeRange(shift.startMinuteOfDay, shift.endMinuteOfDay),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = Formatters.formatVnd(PayrollCalculator.calculateShiftPay(shift)),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // NỬA DƯỚI MÀN HÌNH (VÙNG THAO TÁC MỘT TAY): Đồng hồ trực tiếp, chọn Job, Nhập ca bù & Nút bấm lớn
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                val activeShift = state.activeShift
                if (activeShift != null) {
                    val startClockStr = remember(activeShift.startEpochMillis) {
                        Instant.ofEpochMilli(activeShift.startEpochMillis)
                            .atZone(ZoneId.systemDefault())
                            .format(DateTimeFormatter.ofPattern("HH:mm dd/MM"))
                    }
                    val activeRate = state.activeJob?.hourlyRate ?: 0L
                    val liveEstimate = ((elapsedMillis / 60_000.0 / 60.0) * activeRate).toLong()

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(
                                        Formatters.parseColorHex(state.activeJob?.colorHex ?: "#0B6E4F")
                                    )
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = state.activeJob?.name ?: "Đang trong ca",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = "Vào ca lúc $startClockStr",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        TextButton(onClick = { viewModel.cancelRunningShiftWithoutSaving() }) {
                            Text("Hủy ca", color = MaterialTheme.colorScheme.error)
                        }
                    }

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = Formatters.formatElapsedMillis(elapsedMillis),
                            style = MaterialTheme.typography.headlineLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Tạm tính: ${Formatters.formatVnd(liveEstimate)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Button(
                        onClick = { viewModel.requestClockOut() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error
                        ),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(72.dp)
                    ) {
                        Icon(WorkPayIcons.Check, contentDescription = null)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "KẾT THÚC CA & CHỐT CÔNG",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                } else if (state.activePaidJobs.isEmpty()) {
                    Text(
                        text = "Bạn chưa tạo công việc tính lương nào để bắt đầu bấm giờ.",
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Button(
                        onClick = onNavigateToJobs,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(60.dp)
                    ) {
                        Icon(WorkPayIcons.Plus, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Thêm công việc đầu tiên")
                    }
                } else {
                    Text("Chọn công việc để vào ca:", style = MaterialTheme.typography.labelLarge)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        state.activePaidJobs.forEach { job ->
                            FilterChip(
                                selected = job.id == state.selectedJobId,
                                onClick = { viewModel.selectJob(job.id) },
                                label = { Text(job.name) },
                                leadingIcon = {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(Formatters.parseColorHex(job.colorHex))
                                    )
                                }
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = { viewModel.openBackfillSheet() },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Icon(WorkPayIcons.Plus, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Nhập ca bù (thêm nhanh ca quá khứ)")
                    }

                    Button(
                        onClick = { viewModel.startShift() },
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(72.dp)
                    ) {
                        Icon(WorkPayIcons.Timer, contentDescription = null)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "BẮT ĐẦU CA LÀM",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }

    // BottomSheet Xác nhận kết thúc ca (chỉnh lại giờ ra thực tế + nhập thưởng nóng / Tip)
    val draft = state.clockOutDraft
    val activeShift = state.activeShift
    if (draft != null && activeShift != null) {
        ShiftEditorSheet(
            mode = ShiftEditorMode.CLOCK_OUT_CONFIRM,
            availableJobs = listOfNotNull(state.activeJob ?: state.activePaidJobs.firstOrNull()),
            initialShiftId = draft.resolvedShiftId,
            initialJobId = activeShift.jobId,
            initialDate = draft.date,
            initialStartMinute = draft.startMinuteOfDay,
            initialEndMinute = draft.endMinuteOfDay,
            exceededMaxWindowWarning = draft.exceededMaxWindow,
            onCheckSingleConflicts = { d, s, e, ex -> viewModel.checkConflicts(d, s, e, ex) },
            onSubmit = { submission -> viewModel.confirmClockOut(submission) },
            onDismiss = { viewModel.dismissClockOutSheet() }
        )
    }

    // BottomSheet Nhập ca bù trong quá khứ
    if (state.showBackfillSheet && state.activePaidJobs.isNotEmpty()) {
        ShiftEditorSheet(
            mode = ShiftEditorMode.BACKFILL_COMPLETED,
            availableJobs = state.activePaidJobs,
            initialJobId = state.selectedJobId,
            initialDate = state.todayDate,
            initialStartMinute = 8 * 60,
            initialEndMinute = 12 * 60,
            onCheckSingleConflicts = { d, s, e, ex -> viewModel.checkConflicts(d, s, e, ex) },
            onSubmit = { submission -> viewModel.saveBackfillShift(submission) },
            onDismiss = { viewModel.dismissBackfillSheet() }
        )
    }
}
