package com.workpay.offline.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.workpay.offline.domain.logic.PayrollCalculator
import com.workpay.offline.domain.logic.SafeguardRules
import com.workpay.offline.domain.logic.TimeTrackerMath
import com.workpay.offline.domain.model.Job
import com.workpay.offline.domain.model.ShiftConflict
import com.workpay.offline.domain.model.ShiftStatus
import com.workpay.offline.ui.theme.WarningOrange
import com.workpay.offline.ui.theme.WarningOrangeContainer
import java.time.DayOfWeek
import java.time.LocalDate

enum class ShiftEditorMode {
    CLOCK_OUT_CONFIRM,
    BACKFILL_COMPLETED,
    COMPLETE_PLANNED,
    SCHEDULE_CREATE,
    SCHEDULE_EDIT
}

/**
 * Dữ liệu đầu ra từ BottomSheet chỉnh sửa / xác nhận ca làm việc.
 */
data class ShiftEditorSubmission(
    val shiftId: Long,
    val jobId: Long,
    val date: String,
    val startMinuteOfDay: Int,
    val endMinuteOfDay: Int,
    val multiplier: Double,
    val bonusAmount: Long,
    val status: ShiftStatus,
    val note: String,
    val repeatWeekly: Boolean = false,
    val repeatDays: Set<DayOfWeek> = emptySet(),
    val repeatWeeks: Int = 1,
    val skipConflictingRepeatDays: Boolean = false
)

/**
 * Kết quả kiểm tra trùng lịch cho chế độ lặp hàng tuần.
 */
data class WeeklyConflictPreview(
    val totalGeneratedDates: Int,
    val validDates: List<String>,
    val conflicts: List<ShiftConflict>
)

private val QuickStartHours = listOf(6, 7, 8, 9, 12, 13, 14, 17, 18)
private val QuickEndHours = listOf(10, 11, 12, 16, 17, 18, 20, 21, 22)

/**
 * BottomSheet đa năng dùng chung cho:
 * 1) Xác nhận kết thúc ca (sửa giờ ra thực tế + nhập Tip/thưởng nóng).
 * 2) Nhập ca bù trong quá khứ.
 * 3) Chốt nhanh ca dự kiến (PLANNED -> COMPLETED).
 * 4) Tạo mới / sửa ca & lịch học (hỗ trợ lặp hàng tuần + kiểm tra trùng lịch tức thì).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ShiftEditorSheet(
    mode: ShiftEditorMode,
    availableJobs: List<Job>,
    initialShiftId: Long = 0L,
    initialJobId: Long,
    initialDate: String,
    initialStartMinute: Int,
    initialEndMinute: Int,
    initialMultiplier: Double = 1.0,
    initialBonusAmount: Long = 0L,
    initialStatus: ShiftStatus = ShiftStatus.COMPLETED,
    initialNote: String = "",
    exceededMaxWindowWarning: Boolean = false,
    onCheckSingleConflicts: suspend (date: String, startMin: Int, endMin: Int, excludeId: Long?) -> List<ShiftConflict>,
    onPreviewWeeklyConflicts: (suspend (anchorDate: String, days: Set<DayOfWeek>, weeks: Int, startMin: Int, endMin: Int) -> WeeklyConflictPreview)? = null,
    onSubmit: (ShiftEditorSubmission) -> Unit,
    onDelete: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var selectedJobId by remember(initialJobId, availableJobs) {
        mutableLongStateOf(
            availableJobs.firstOrNull { it.id == initialJobId }?.id
                ?: availableJobs.firstOrNull()?.id
                ?: 0L
        )
    }
    val selectedJob = availableJobs.firstOrNull { it.id == selectedJobId }

    var dateStr by remember(initialDate) { mutableStateOf(initialDate) }
    var startMinute by remember(initialStartMinute) { mutableIntStateOf(initialStartMinute.coerceIn(0, 1439)) }

    val initialSplit = remember(initialEndMinute) {
        SafeguardRules.splitEndMinuteForEditor(initialEndMinute)
    }
    var endsNextDay by remember(initialEndMinute) { mutableStateOf(initialSplit.endsNextDay) }
    var endClockMinute by remember(initialEndMinute) { mutableIntStateOf(initialSplit.endClockMinute) }

    val effectiveEndMinute = if (endsNextDay) 1440 + endClockMinute else endClockMinute

    var status by remember(initialStatus, mode) {
        mutableStateOf(
            when (mode) {
                ShiftEditorMode.CLOCK_OUT_CONFIRM,
                ShiftEditorMode.BACKFILL_COMPLETED,
                ShiftEditorMode.COMPLETE_PLANNED -> ShiftStatus.COMPLETED
                ShiftEditorMode.SCHEDULE_CREATE -> initialStatus
                ShiftEditorMode.SCHEDULE_EDIT -> initialStatus
            }
        )
    }

    var multiplierOption by remember(initialMultiplier) { mutableStateOf(initialMultiplier) }
    var bonusText by remember(initialBonusAmount) {
        mutableStateOf(if (initialBonusAmount > 0L) initialBonusAmount.toString() else "")
    }
    var noteText by remember(initialNote) { mutableStateOf(initialNote) }

    // Trạng thái lặp lại hàng tuần (chỉ bật khi tạo mới ở Tab Xếp lịch)
    var repeatWeekly by remember { mutableStateOf(false) }
    var selectedDays by remember(dateStr) {
        val defaultDay = runCatching { LocalDate.parse(dateStr).dayOfWeek }.getOrDefault(DayOfWeek.MONDAY)
        mutableStateOf(setOf(defaultDay))
    }
    var repeatWeeks by remember { mutableIntStateOf(4) }

    var singleConflicts by remember { mutableStateOf<List<ShiftConflict>>(emptyList()) }
    var weeklyPreview by remember { mutableStateOf<WeeklyConflictPreview?>(null) }
    var isCheckingConflicts by remember { mutableStateOf(true) }

    val timeOrderValid = effectiveEndMinute > startMinute && effectiveEndMinute <= 2879
    val parsedDate = remember(dateStr) { runCatching { LocalDate.parse(dateStr) }.getOrNull() }

    // Tự động kiểm tra trùng lịch mỗi khi người dùng đổi ngày hoặc khung giờ
    LaunchedEffect(dateStr, startMinute, effectiveEndMinute, repeatWeekly, selectedDays, repeatWeeks, initialShiftId) {
        if (parsedDate == null || !timeOrderValid) {
            singleConflicts = emptyList()
            weeklyPreview = null
            isCheckingConflicts = false
            return@LaunchedEffect
        }
        isCheckingConflicts = true
        try {
            if (repeatWeekly && mode == ShiftEditorMode.SCHEDULE_CREATE && onPreviewWeeklyConflicts != null) {
                singleConflicts = emptyList()
                weeklyPreview = onPreviewWeeklyConflicts(
                    dateStr,
                    selectedDays,
                    repeatWeeks,
                    startMinute,
                    effectiveEndMinute
                )
            } else {
                weeklyPreview = null
                val excludeId = initialShiftId.takeIf { it > 0L }
                singleConflicts = onCheckSingleConflicts(dateStr, startMinute, effectiveEndMinute, excludeId)
            }
        } finally {
            isCheckingConflicts = false
        }
    }

    val bonusAmount = bonusText.filter { it.isDigit() }.toLongOrNull() ?: 0L
    val estimatedPay = if (selectedJob?.isPaid == true && timeOrderValid) {
        PayrollCalculator.calculateBaseAndOtPay(
            startMinuteOfDay = startMinute,
            endMinuteOfDay = effectiveEndMinute,
            hourlyRateSnapshot = selectedJob.hourlyRate,
            multiplier = multiplierOption
        ) + bonusAmount
    } else {
        0L
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .imePadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = when (mode) {
                    ShiftEditorMode.CLOCK_OUT_CONFIRM -> "Xác nhận kết thúc ca"
                    ShiftEditorMode.BACKFILL_COMPLETED -> "Nhập ca làm bù"
                    ShiftEditorMode.COMPLETE_PLANNED -> "Chốt công ca dự kiến"
                    ShiftEditorMode.SCHEDULE_CREATE -> "Thêm lịch làm / lịch học"
                    ShiftEditorMode.SCHEDULE_EDIT -> "Chỉnh sửa lịch"
                },
                style = MaterialTheme.typography.titleLarge
            )

            // Nhắc màu cam nếu quên bấm dừng quá 24 giờ
            if (exceededMaxWindowWarning) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = WarningOrangeContainer),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = WorkPayIcons.Warning,
                            contentDescription = null,
                            tint = WarningOrange
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Ca bấm giờ đã kéo dài quá 24 tiếng. Vui lòng chỉnh lại đúng Giờ ra thực tế trước khi lưu!",
                            style = MaterialTheme.typography.bodyMedium,
                            color = WarningOrange,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            // Chọn Công việc / Mục lịch
            if (availableJobs.size > 1 && mode != ShiftEditorMode.CLOCK_OUT_CONFIRM && mode != ShiftEditorMode.COMPLETE_PLANNED) {
                Text("Chọn công việc / lịch", style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    availableJobs.forEach { job ->
                        val color = Formatters.parseColorHex(job.colorHex)
                        FilterChip(
                            selected = job.id == selectedJobId,
                            onClick = { selectedJobId = job.id },
                            label = {
                                Text(
                                    if (job.isPaid) job.name else "${job.name} (Không lương)"
                                )
                            },
                            leadingIcon = {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(color)
                                )
                            }
                        )
                    }
                }
            } else if (selectedJob != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(Formatters.parseColorHex(selectedJob.colorHex))
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = selectedJob.name,
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }

            // Chọn ngày (có nút lùi/tiến 1 ngày cực nhanh cho Nhập ca bù & Xếp lịch)
            if (mode != ShiftEditorMode.CLOCK_OUT_CONFIRM) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Ngày:", style = MaterialTheme.typography.labelLarge)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                parsedDate?.minusDays(1)?.let { dateStr = it.toString() }
                            }
                        ) {
                            Icon(WorkPayIcons.ChevronLeft, contentDescription = "Ngày trước")
                        }
                        Text(
                            text = Formatters.formatVietnameseDate(dateStr),
                            style = MaterialTheme.typography.titleMedium
                        )
                        IconButton(
                            onClick = {
                                parsedDate?.plusDays(1)?.let { dateStr = it.toString() }
                            }
                        ) {
                            Icon(WorkPayIcons.ChevronRight, contentDescription = "Ngày sau")
                        }
                    }
                }
            } else {
                Text(
                    text = "Ngày vào ca: ${Formatters.formatVietnameseDate(dateStr)}",
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            // Bộ chỉnh Giờ vào (ưu tiên mốc nhanh 06:00 - 21:00 + tăng giảm 15p/5p)
            MinuteAdjusterCard(
                label = "Giờ bắt đầu",
                minuteOfDay = startMinute,
                quickHours = QuickStartHours,
                allowEdit = mode != ShiftEditorMode.CLOCK_OUT_CONFIRM || exceededMaxWindowWarning,
                onMinuteChange = { startMinute = it.coerceIn(0, 1439) }
            )

            // Bộ chỉnh Giờ ra thực tế + tùy chọn qua ngày hôm sau
            MinuteAdjusterCard(
                label = if (mode == ShiftEditorMode.CLOCK_OUT_CONFIRM) "Giờ ra thực tế (chỉnh được)" else "Giờ kết thúc",
                minuteOfDay = endClockMinute,
                suffixTag = if (endsNextDay) "(+1 ngày)" else null,
                quickHours = QuickEndHours,
                allowEdit = true,
                onMinuteChange = { endClockMinute = it.coerceIn(0, 1439) }
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Kết thúc sang ngày hôm sau (+1 ngày)",
                    style = MaterialTheme.typography.bodyMedium
                )
                Switch(
                    checked = endsNextDay,
                    onCheckedChange = { endsNextDay = it }
                )
            }

            if (!timeOrderValid) {
                Text(
                    text = "Giờ kết thúc phải lớn hơn giờ bắt đầu (bật '+1 ngày' nếu lịch kéo qua 00:00 đêm).",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }

            // Chọn trạng thái PLANNED vs COMPLETED khi ở Tab Xếp lịch
            if ((mode == ShiftEditorMode.SCHEDULE_CREATE || mode == ShiftEditorMode.SCHEDULE_EDIT) && selectedJob?.isPaid == true) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = status == ShiftStatus.PLANNED,
                        onClick = { status = ShiftStatus.PLANNED },
                        label = { Text("Lịch dự kiến") }
                    )
                    FilterChip(
                        selected = status == ShiftStatus.COMPLETED,
                        onClick = { status = ShiftStatus.COMPLETED },
                        label = { Text("Đã chốt công") }
                    )
                }
            }

            // Hệ số OT & Tiền thưởng nóng / Tip (chỉ hiện cho Công việc có tính lương)
            if (selectedJob?.isPaid == true) {
                Text("Hệ số lương ca này", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1.0 to "1.0x (Thường)", 1.5 to "1.5x (Tăng ca)", 2.0 to "2.0x (Ngày lễ)").forEach { (mult, title) ->
                        FilterChip(
                            selected = multiplierOption == mult,
                            onClick = { multiplierOption = mult },
                            label = { Text(title) }
                        )
                    }
                }

                OutlinedTextField(
                    value = bonusText,
                    onValueChange = { input -> bonusText = input.filter { it.isDigit() } },
                    label = { Text("Tiền thưởng nóng / Tip ca này (VNĐ)") },
                    placeholder = { Text("0") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            OutlinedTextField(
                value = noteText,
                onValueChange = { noteText = it },
                label = { Text("Ghi chú (tùy chọn)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            // Khối Lặp lại hàng tuần (chỉ dành cho tạo lịch mới ở Tab 2)
            if (mode == ShiftEditorMode.SCHEDULE_CREATE && onPreviewWeeklyConflicts != null) {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Lặp lại hàng tuần", style = MaterialTheme.typography.titleMedium)
                            Switch(
                                checked = repeatWeekly,
                                onCheckedChange = { repeatWeekly = it }
                            )
                        }

                        if (repeatWeekly) {
                            Text("Chọn các thứ trong tuần:", style = MaterialTheme.typography.bodyMedium)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                DayOfWeek.entries.forEach { day ->
                                    val isSelected = day in selectedDays
                                    FilterChip(
                                        selected = isSelected,
                                        onClick = {
                                            selectedDays = if (isSelected && selectedDays.size > 1) {
                                                selectedDays - day
                                            } else {
                                                selectedDays + day
                                            }
                                        },
                                        label = { Text(Formatters.shortDayOfWeekVi(day)) }
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Số tuần lặp:", style = MaterialTheme.typography.bodyMedium)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    OutlinedButton(
                                        onClick = { repeatWeeks = (repeatWeeks - 1).coerceAtLeast(1) }
                                    ) { Text("-") }
                                    Text(
                                        text = "$repeatWeeks tuần",
                                        modifier = Modifier.padding(horizontal = 12.dp),
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    OutlinedButton(
                                        onClick = { repeatWeeks = (repeatWeeks + 1).coerceAtMost(16) }
                                    ) { Text("+") }
                                }
                            }
                        }
                    }
                }
            }

            // Cảnh báo đỏ chống trùng lịch (Ca đơn)
            if (singleConflicts.isNotEmpty()) {
                ConflictAlertBanner(conflicts = singleConflicts)
            }

            // Cảnh báo đỏ chống trùng lịch (Lặp hàng tuần)
            val preview = weeklyPreview
            if (repeatWeekly && preview != null && preview.conflicts.isNotEmpty()) {
                ConflictAlertBanner(
                    conflicts = preview.conflicts,
                    headerText = "Phát hiện ${preview.conflicts.size}/${preview.totalGeneratedDates} ngày bị trùng lịch:"
                )
            }

            // Hộp xem trước thời lượng & thu nhập tạm tính của ca
            if (timeOrderValid) {
                val durationStr = Formatters.formatDurationMinutes(effectiveEndMinute - startMinute)
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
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
                        Text(
                            text = "Thời lượng: $durationStr",
                            style = MaterialTheme.typography.bodyLarge
                        )
                        if (selectedJob?.isPaid == true) {
                            Text(
                                text = Formatters.formatVnd(estimatedPay),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // Cụm nút hành động dưới cùng
            val blockingSingleConflicts = if (mode == ShiftEditorMode.CLOCK_OUT_CONFIRM) {
                TimeTrackerMath.filterBlockingClockOutConflicts(singleConflicts)
            } else {
                singleConflicts
            }
            val canSavePrimary = !isCheckingConflicts &&
                selectedJob != null &&
                parsedDate != null &&
                timeOrderValid &&
                (!repeatWeekly && blockingSingleConflicts.isEmpty() ||
                    repeatWeekly && preview != null && preview.conflicts.isEmpty() && preview.validDates.isNotEmpty())

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (onDelete != null && initialShiftId > 0L) {
                    OutlinedButton(
                        onClick = onDelete,
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        )
                    ) {
                        Icon(WorkPayIcons.Delete, contentDescription = null)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Xóa")
                    }
                }

                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Hủy")
                }

                Button(
                    enabled = canSavePrimary,
                    onClick = {
                        onSubmit(
                            ShiftEditorSubmission(
                                shiftId = initialShiftId,
                                jobId = selectedJobId,
                                date = dateStr,
                                startMinuteOfDay = startMinute,
                                endMinuteOfDay = effectiveEndMinute,
                                multiplier = if (selectedJob?.isPaid == true) multiplierOption else 1.0,
                                bonusAmount = if (selectedJob?.isPaid == true) bonusAmount else 0L,
                                status = if (selectedJob?.isPaid == true) status else ShiftStatus.PLANNED,
                                note = noteText,
                                repeatWeekly = repeatWeekly,
                                repeatDays = selectedDays,
                                repeatWeeks = repeatWeeks,
                                skipConflictingRepeatDays = false
                            )
                        )
                    },
                    modifier = Modifier.weight(1.4f)
                ) {
                    Text(
                        when (mode) {
                            ShiftEditorMode.CLOCK_OUT_CONFIRM,
                            ShiftEditorMode.COMPLETE_PLANNED -> "Chốt công"
                            else -> "Lưu lịch"
                        }
                    )
                }
            }

            // Nút phụ thông minh cho Lặp hàng tuần: chỉ lưu các ngày không bị đụng lịch
            if (repeatWeekly && preview != null && preview.conflicts.isNotEmpty() && preview.validDates.isNotEmpty() && timeOrderValid) {
                OutlinedButton(
                    onClick = {
                        onSubmit(
                            ShiftEditorSubmission(
                                shiftId = initialShiftId,
                                jobId = selectedJobId,
                                date = dateStr,
                                startMinuteOfDay = startMinute,
                                endMinuteOfDay = effectiveEndMinute,
                                multiplier = if (selectedJob?.isPaid == true) multiplierOption else 1.0,
                                bonusAmount = if (selectedJob?.isPaid == true) bonusAmount else 0L,
                                status = if (selectedJob?.isPaid == true) status else ShiftStatus.PLANNED,
                                note = noteText,
                                repeatWeekly = true,
                                repeatDays = selectedDays,
                                repeatWeeks = repeatWeeks,
                                skipConflictingRepeatDays = true
                            )
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Chỉ lưu ${preview.validDates.size} ngày không trùng")
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun MinuteAdjusterCard(
    label: String,
    minuteOfDay: Int,
    suffixTag: String? = null,
    quickHours: List<Int>,
    allowEdit: Boolean,
    onMinuteChange: (Int) -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(label, style = MaterialTheme.typography.labelLarge)
                Text(
                    text = buildString {
                        append(Formatters.formatMinuteOfDay(minuteOfDay))
                        if (suffixTag != null) append(" $suffixTag")
                    },
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (allowEdit) {
                // Hàng chọn nhanh các giờ sinh hoạt phổ biến (06h..21h)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    quickHours.forEach { h ->
                        val target = h * 60
                        val selected = minuteOfDay == target
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (selected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.surface
                                )
                                .border(
                                    width = 1.dp,
                                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
                                    shape = RoundedCornerShape(8.dp)
                                )
                                .clickable { onMinuteChange(target) }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "%02d:00".format(h),
                                color = if (selected) MaterialTheme.colorScheme.onPrimary
                                else MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }

                // Nút tinh chỉnh phút lẻ (-30p, -5p, +5p, +30p) để bấm 1 tay cực lẹ
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(-30 to "-30p", -5 to "-5p", -1 to "-1p", 1 to "+1p", 5 to "+5p", 30 to "+30p").forEach { (delta, text) ->
                        OutlinedButton(
                            onClick = { onMinuteChange((minuteOfDay + delta).coerceIn(0, 1439)) },
                            modifier = Modifier.weight(1f),
                            contentPadding = ButtonDefaults.TextButtonContentPadding
                        ) {
                            Text(text, maxLines = 1, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConflictAlertBanner(
    conflicts: List<ShiftConflict>,
    headerText: String = "Cảnh báo trùng lịch!"
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = WorkPayIcons.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = headerText,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            conflicts.take(5).forEach { conflict ->
                val range = Formatters.formatTimeRange(
                    conflict.conflictingShift.startMinuteOfDay,
                    conflict.conflictingShift.endMinuteOfDay
                )
                Text(
                    text = "• ${Formatters.formatVietnameseDate(conflict.conflictingShift.date)}: Trùng với ${conflict.conflictingJobName} ($range)",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            if (conflicts.size > 5) {
                Text(
                    text = "…và ${conflicts.size - 5} lịch trùng khác.",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}
