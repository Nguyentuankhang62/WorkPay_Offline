package com.workpay.offline.ui.common

import androidx.compose.foundation.background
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.Surface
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
import com.workpay.offline.domain.logic.ShiftAlarmCalculator
import com.workpay.offline.domain.logic.ShiftAllowanceMatcher
import com.workpay.offline.domain.logic.TimeTrackerMath
import com.workpay.offline.domain.model.Job
import com.workpay.offline.domain.model.ShiftConflict
import com.workpay.offline.domain.model.ShiftStatus
import com.workpay.offline.domain.model.ShiftTemplate
import com.workpay.offline.ui.theme.WorkPayBorders
import com.workpay.offline.ui.theme.WorkPayShapes
import com.workpay.offline.ui.theme.WorkPaySpacing
import java.time.DayOfWeek
import java.time.LocalDate

enum class ShiftEditorMode {
    CLOCK_OUT_CONFIRM,
    BACKFILL_COMPLETED,
    COMPLETE_PLANNED,
    SCHEDULE_CREATE,
    SCHEDULE_EDIT
}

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
    val skipConflictingRepeatDays: Boolean = false,
    val alarmMinuteOfDay: Int? = null
)

data class WeeklyConflictPreview(
    val totalGeneratedDates: Int,
    val validDates: List<String>,
    val conflicts: List<ShiftConflict>
)

/**
 * BottomSheet chỉnh sửa / chốt công chuẩn Design System v1.1:
 * - Tích hợp hàng nút "Ca mẫu chọn nhanh" (VD: Ca 1 / Sáng 07:00-14:00) + lưu ca mẫu 1 chạm.
 * - Vẫn cho phép chọn hoặc thêm ca tự do ngoài khung cố định bằng bộ chọn giờ 3 trong 1 (Lướt / Nhập số / Mốc nhanh).
 * - Tự động điền tiền phụ cấp ca theo khung giờ công việc hoặc ca mẫu.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ShiftEditorSheet(
    mode: ShiftEditorMode,
    availableJobs: List<Job>,
    shiftTemplates: List<ShiftTemplate> = emptyList(),
    initialShiftId: Long = 0L,
    initialJobId: Long,
    initialDate: String,
    initialStartMinute: Int,
    initialEndMinute: Int,
    initialMultiplier: Double = 1.0,
    initialBonusAmount: Long = 0L,
    initialStatus: ShiftStatus = ShiftStatus.COMPLETED,
    initialNote: String = "",
    initialAlarmMinute: Int? = null,
    onCheckSingleConflicts: suspend (date: String, startMin: Int, endMin: Int, excludeId: Long?) -> List<ShiftConflict>,
    onPreviewWeeklyConflicts: (suspend (anchorDate: String, days: Set<DayOfWeek>, weeks: Int, startMin: Int, endMin: Int, excludeId: Long?) -> WeeklyConflictPreview)? = null,
    onSaveTemplate: ((ShiftTemplate) -> Unit)? = null,
    onDeleteTemplate: ((Long) -> Unit)? = null,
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
    val templatesForJob = remember(shiftTemplates, selectedJobId) {
        shiftTemplates.filter { it.jobId == selectedJobId }
    }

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
                ShiftEditorMode.SCHEDULE_CREATE,
                ShiftEditorMode.SCHEDULE_EDIT -> initialStatus
            }
        )
    }

    var multiplierOption by remember(initialMultiplier) { mutableStateOf(initialMultiplier) }
    var appliedTemplate by remember { mutableStateOf<ShiftTemplate?>(null) }

    // Giữ nguyên số tiền đã lưu khi đang mở sửa một ca cũ có sẵn tiền thưởng/phụ cấp
    var userManuallyEditedBonus by remember(initialShiftId, initialBonusAmount) {
        mutableStateOf(initialShiftId > 0L && initialBonusAmount > 0L)
    }
    var bonusText by remember(initialBonusAmount) {
        mutableStateOf(if (initialBonusAmount > 0L) initialBonusAmount.toString() else "")
    }
    var autoFilledAllowanceAmount by remember { mutableLongStateOf(0L) }

    // Tự động điền phụ cấp khi công việc hoặc giờ bắt đầu rơi vào khung phụ cấp ca (VD: ca sáng)
    LaunchedEffect(selectedJob, startMinute, appliedTemplate, userManuallyEditedBonus) {
        val job = selectedJob
        if (job == null || !job.isPaid) {
            autoFilledAllowanceAmount = 0L
            if (!userManuallyEditedBonus) bonusText = ""
            return@LaunchedEffect
        }
        val matchedAllowance = ShiftAllowanceMatcher.resolveEffectiveAllowance(
            job = job,
            startMinuteOfDay = startMinute,
            appliedTemplate = appliedTemplate
        )
        autoFilledAllowanceAmount = matchedAllowance
        if (!userManuallyEditedBonus) {
            bonusText = if (matchedAllowance > 0L) matchedAllowance.toString() else ""
        }
    }

    var noteText by remember(initialNote) { mutableStateOf(initialNote) }

    val supportsAlarmConfig = (mode == ShiftEditorMode.SCHEDULE_CREATE || mode == ShiftEditorMode.SCHEDULE_EDIT) &&
        status == ShiftStatus.PLANNED
    val initialDefaultLead = remember(availableJobs, initialJobId) {
        availableJobs.firstOrNull { it.id == initialJobId }?.defaultAlarmLeadMinutes
    }
    val initialExpectedAutoAlarm = remember(initialDefaultLead, initialStartMinute) {
        initialDefaultLead?.let { ShiftAlarmCalculator.computeAlarmMinuteOfDay(initialStartMinute, it) }
    }
    var hasCustomAlarmOverride by remember(initialShiftId, initialAlarmMinute, initialExpectedAutoAlarm) {
        mutableStateOf(initialShiftId > 0L && initialAlarmMinute != initialExpectedAutoAlarm)
    }
    var alarmEnabled by remember(initialShiftId, initialAlarmMinute, initialExpectedAutoAlarm) {
        mutableStateOf(
            if (initialShiftId > 0L) initialAlarmMinute != null
            else initialExpectedAutoAlarm != null
        )
    }
    var alarmMinuteOfDay by remember(initialShiftId, initialAlarmMinute, initialExpectedAutoAlarm) {
        mutableIntStateOf(
            initialAlarmMinute
                ?: initialExpectedAutoAlarm
                ?: ShiftAlarmCalculator.computeAlarmMinuteOfDay(initialStartMinute, 45)
        )
    }
    var editingAlarmTimeDialog by remember { mutableStateOf(false) }

    LaunchedEffect(selectedJob, startMinute, appliedTemplate, hasCustomAlarmOverride, supportsAlarmConfig) {
        if (!supportsAlarmConfig || hasCustomAlarmOverride) return@LaunchedEffect
        val job = selectedJob ?: return@LaunchedEffect
        val effectiveLead = ShiftAlarmCalculator.resolveEffectiveLeadMinutes(job, appliedTemplate)
        if (effectiveLead == null) {
            alarmEnabled = false
        } else {
            alarmEnabled = true
            alarmMinuteOfDay = ShiftAlarmCalculator.computeAlarmMinuteOfDay(startMinute, effectiveLead)
        }
    }

    var editingStartTimeDialog by remember { mutableStateOf(false) }
    var editingEndTimeDialog by remember { mutableStateOf(false) }
    var showSaveTemplateDialog by remember { mutableStateOf(false) }
    var manageDeleteTemplates by remember { mutableStateOf(false) }

    // Lặp lại hàng tuần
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

    LaunchedEffect(dateStr, startMinute, effectiveEndMinute, repeatWeekly, selectedDays, repeatWeeks, initialShiftId) {
        if (parsedDate == null || !timeOrderValid) {
            singleConflicts = emptyList()
            weeklyPreview = null
            isCheckingConflicts = false
            return@LaunchedEffect
        }
        isCheckingConflicts = true
        try {
            val excludeId = initialShiftId.takeIf { it > 0L }
            if (repeatWeekly && (mode == ShiftEditorMode.SCHEDULE_CREATE || mode == ShiftEditorMode.SCHEDULE_EDIT) && onPreviewWeeklyConflicts != null) {
                singleConflicts = emptyList()
                weeklyPreview = onPreviewWeeklyConflicts(
                    dateStr,
                    selectedDays,
                    repeatWeeks,
                    startMinute,
                    effectiveEndMinute,
                    excludeId
                )
            } else {
                weeklyPreview = null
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
        sheetState = sheetState,
        shape = WorkPayShapes.sheetTop,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = WorkPaySpacing.lg)
                .navigationBarsPadding()
                .imePadding(),
            verticalArrangement = Arrangement.spacedBy(WorkPaySpacing.md)
        ) {
            Text(
                text = when (mode) {
                    ShiftEditorMode.CLOCK_OUT_CONFIRM,
                    ShiftEditorMode.COMPLETE_PLANNED -> "Chốt công ca làm"
                    ShiftEditorMode.BACKFILL_COMPLETED -> "Ghi ca làm / Ca bù"
                    ShiftEditorMode.SCHEDULE_CREATE -> "Thêm lịch mới"
                    ShiftEditorMode.SCHEDULE_EDIT -> "Chỉnh sửa lịch"
                },
                style = MaterialTheme.typography.headlineMedium
            )

            // 1. Chọn Công việc hoặc Lịch học & cá nhân
            if (availableJobs.size > 1 && mode != ShiftEditorMode.COMPLETE_PLANNED) {
                Column(verticalArrangement = Arrangement.spacedBy(WorkPaySpacing.xs)) {
                    Text(
                        text = "Danh mục",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(WorkPaySpacing.xs),
                        verticalArrangement = Arrangement.spacedBy(WorkPaySpacing.xs)
                    ) {
                        availableJobs.forEach { job ->
                            val color = Formatters.parseColorHex(job.colorHex)
                            FilterChip(
                                selected = job.id == selectedJobId,
                                onClick = {
                                    selectedJobId = job.id
                                    appliedTemplate = null
                                    if (initialShiftId == 0L) {
                                        userManuallyEditedBonus = false
                                        hasCustomAlarmOverride = false
                                    }
                                },
                                label = { Text(job.name, maxLines = 1) },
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
                }
            } else if (selectedJob != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(Formatters.parseColorHex(selectedJob.colorHex))
                    )
                    Spacer(modifier = Modifier.width(WorkPaySpacing.xs))
                    Text(selectedJob.name, style = MaterialTheme.typography.titleLarge)
                }
            }

            // 2. Chọn ngày gọn thoáng
            Surface(
                shape = WorkPayShapes.card,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                border = WorkPayBorders.subtleCardBorder(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = WorkPaySpacing.sm, vertical = WorkPaySpacing.xxs),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Ngày", style = MaterialTheme.typography.labelLarge)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { parsedDate?.minusDays(1)?.let { dateStr = it.toString() } }) {
                            Icon(WorkPayIcons.ChevronLeft, contentDescription = "Ngày trước")
                        }
                        Text(
                            text = Formatters.formatVietnameseDate(dateStr),
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1
                        )
                        IconButton(onClick = { parsedDate?.plusDays(1)?.let { dateStr = it.toString() } }) {
                            Icon(WorkPayIcons.ChevronRight, contentDescription = "Ngày sau")
                        }
                    }
                }
            }

            // 3. HÀNG NÚT TỰ ĐIỀN CA MẪU (VD: Ca 1 / Sáng: 07:00 – 14:00) + vẫn sửa tay tự do bên dưới
            if (selectedJob != null) {
                Column(verticalArrangement = Arrangement.spacedBy(WorkPaySpacing.xs)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Nút tự điền ca nhanh",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(WorkPaySpacing.xs)) {
                            if (templatesForJob.isNotEmpty() && onDeleteTemplate != null) {
                                TextButton(
                                    onClick = { manageDeleteTemplates = !manageDeleteTemplates },
                                    contentPadding = ButtonDefaults.TextButtonContentPadding
                                ) {
                                    Text(
                                        text = if (manageDeleteTemplates) "Xong" else "Xóa mẫu",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            }
                            if (onSaveTemplate != null && timeOrderValid) {
                                TextButton(
                                    onClick = { showSaveTemplateDialog = true },
                                    contentPadding = ButtonDefaults.TextButtonContentPadding
                                ) {
                                    Icon(WorkPayIcons.Plus, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(2.dp))
                                    Text("Lưu làm ca mẫu", style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    }

                    if (templatesForJob.isEmpty()) {
                        Text(
                            text = "Chạm giờ bên dưới (VD 07:00 – 14:00) rồi bấm \"+ Lưu làm ca mẫu\" để lần sau chỉ cần chạm 1 nút.",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(WorkPaySpacing.xs)
                        ) {
                            templatesForJob.forEach { tpl ->
                                val isCurrentTpl = startMinute == tpl.startMinuteOfDay &&
                                    effectiveEndMinute == tpl.endMinuteOfDay
                                FilterChip(
                                    selected = isCurrentTpl,
                                    onClick = {
                                        if (manageDeleteTemplates && onDeleteTemplate != null) {
                                            onDeleteTemplate(tpl.id)
                                        } else {
                                            startMinute = tpl.startMinuteOfDay
                                            val split = SafeguardRules.splitEndMinuteForEditor(tpl.endMinuteOfDay)
                                            endsNextDay = split.endsNextDay
                                            endClockMinute = split.endClockMinute
                                            appliedTemplate = tpl
                                            userManuallyEditedBonus = false
                                            hasCustomAlarmOverride = false
                                        }
                                    },
                                    label = {
                                        Text(
                                            text = "${tpl.name} (${Formatters.formatTimeRange(tpl.startMinuteOfDay, tpl.endMinuteOfDay)})" +
                                                if (manageDeleteTemplates) " ✕" else "",
                                            maxLines = 1
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // 4. KHU CHỌN GIỜ BẮT ĐẦU & KẾT THÚC (Bấm mở Lướt bánh xe / Tự gõ số / Mốc nhanh — tự do ngoài ca mẫu)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(WorkPaySpacing.sm)
            ) {
                TimeFieldCard(
                    label = "Giờ bắt đầu",
                    timeText = Formatters.formatMinuteOfDay(startMinute),
                    onClick = { editingStartTimeDialog = true },
                    modifier = Modifier.weight(1f)
                )
                TimeFieldCard(
                    label = "Giờ kết thúc",
                    timeText = Formatters.formatMinuteOfDay(endClockMinute) + if (endsNextDay) " (+1)" else "",
                    onClick = { editingEndTimeDialog = true },
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Kết thúc sang ngày hôm sau (+1 ngày)",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Switch(
                    checked = endsNextDay,
                    onCheckedChange = {
                        endsNextDay = it
                        appliedTemplate = null
                    }
                )
            }

            if (!timeOrderValid) {
                Text(
                    text = "Giờ kết thúc phải lớn hơn giờ bắt đầu (bật '+1 ngày' nếu lịch qua nửa đêm).",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }

            // 5. Cấu hình riêng cho Công việc tính lương (Trạng thái, Hệ số OT, Phụ cấp & Tip)
            if (selectedJob?.isPaid == true) {
                if (mode == ShiftEditorMode.SCHEDULE_CREATE || mode == ShiftEditorMode.SCHEDULE_EDIT) {
                    Row(horizontalArrangement = Arrangement.spacedBy(WorkPaySpacing.xs)) {
                        FilterChip(
                            selected = status == ShiftStatus.PLANNED,
                            onClick = { status = ShiftStatus.PLANNED },
                            label = { Text("Lịch dự kiến", maxLines = 1) }
                        )
                        FilterChip(
                            selected = status == ShiftStatus.COMPLETED,
                            onClick = { status = ShiftStatus.COMPLETED },
                            label = { Text("Đã chốt công", maxLines = 1) }
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(WorkPaySpacing.xs)) {
                    Text(
                        text = "Hệ số lương",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(WorkPaySpacing.xs)) {
                        listOf(1.0 to "1.0x Thường", 1.5 to "1.5x Tăng ca", 2.0 to "2.0x Ngày lễ").forEach { (mult, title) ->
                            FilterChip(
                                selected = multiplierOption == mult,
                                onClick = { multiplierOption = mult },
                                label = { Text(title, maxLines = 1) }
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(WorkPaySpacing.xxs)) {
                    OutlinedTextField(
                        value = bonusText,
                        onValueChange = { input ->
                            userManuallyEditedBonus = true
                            bonusText = input.filter { it.isDigit() }
                        },
                        label = { Text("Phụ cấp ca / Thưởng nóng / Tip (VNĐ)") },
                        placeholder = { Text("0") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = WorkPayShapes.button,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (autoFilledAllowanceAmount > 0L && !userManuallyEditedBonus) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = WorkPayIcons.AutoAllowance,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Đã tự điền phụ cấp ca +${Formatters.formatVnd(autoFilledAllowanceAmount)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                value = noteText,
                onValueChange = { noteText = it },
                label = { Text("Ghi chú (tùy chọn)") },
                singleLine = true,
                shape = WorkPayShapes.button,
                modifier = Modifier.fillMaxWidth()
            )

            // 5.5 Báo thức đi làm (liên kết ứng dụng Đồng hồ khi lên lịch dự kiến)
            if (supportsAlarmConfig) {
                val activeEffectiveLead = selectedJob?.let {
                    ShiftAlarmCalculator.resolveEffectiveLeadMinutes(it, appliedTemplate)
                }
                val isPrevDayAlarm = ShiftAlarmCalculator.isPreviousDayAlarm(startMinute, alarmMinuteOfDay)
                Surface(
                    shape = WorkPayShapes.card,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                    border = WorkPayBorders.subtleCardBorder(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(WorkPaySpacing.sm),
                        verticalArrangement = Arrangement.spacedBy(WorkPaySpacing.xs)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = WorkPayIcons.Alarm,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text("Báo thức đi làm", style = MaterialTheme.typography.titleMedium)
                            }
                            Switch(
                                checked = alarmEnabled,
                                onCheckedChange = { enabled ->
                                    hasCustomAlarmOverride = true
                                    alarmEnabled = enabled
                                    if (enabled && initialShiftId == 0L && activeEffectiveLead != null) {
                                        alarmMinuteOfDay = ShiftAlarmCalculator.computeAlarmMinuteOfDay(
                                            startMinute,
                                            activeEffectiveLead
                                        )
                                    }
                                }
                            )
                        }

                        if (alarmEnabled) {
                            val alarmDesc = buildString {
                                if (!hasCustomAlarmOverride && activeEffectiveLead != null) {
                                    append("Tự động trước $activeEffectiveLead phút")
                                } else {
                                    append("Giờ tùy chỉnh riêng")
                                }
                                if (isPrevDayAlarm) {
                                    append(" (tối hôm trước)")
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = Formatters.formatMinuteOfDay(alarmMinuteOfDay),
                                        style = MaterialTheme.typography.headlineSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = alarmDesc,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    if (hasCustomAlarmOverride && activeEffectiveLead != null) {
                                        TextButton(onClick = { hasCustomAlarmOverride = false }) {
                                            Text("Mặc định", maxLines = 1)
                                        }
                                    }
                                    OutlinedButton(
                                        onClick = { editingAlarmTimeDialog = true },
                                        shape = WorkPayShapes.button
                                    ) {
                                        Text("Đổi giờ khác", maxLines = 1)
                                    }
                                }
                            }
                        } else {
                            Text(
                                text = if (activeEffectiveLead != null) {
                                    "Đang tắt riêng cho ca này (mặc định: trước $activeEffectiveLead phút)."
                                } else {
                                    "Chưa bật báo thức. Gạt công tắc để chọn giờ đánh thức."
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // 6. Lặp lại hàng tuần (hỗ trợ cả khi tạo mới và khi chỉnh sửa lịch sẵn có sang các tuần sau)
            if ((mode == ShiftEditorMode.SCHEDULE_CREATE || mode == ShiftEditorMode.SCHEDULE_EDIT) && onPreviewWeeklyConflicts != null) {
                Surface(
                    shape = WorkPayShapes.card,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                    border = WorkPayBorders.subtleCardBorder(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(WorkPaySpacing.sm),
                        verticalArrangement = Arrangement.spacedBy(WorkPaySpacing.xs)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (mode == ShiftEditorMode.SCHEDULE_EDIT) "Lặp lại cho những tuần sau"
                                else "Lặp lại hàng tuần",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Switch(
                                checked = repeatWeekly,
                                onCheckedChange = { repeatWeekly = it }
                            )
                        }

                        if (repeatWeekly) {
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
                                        label = { Text(Formatters.shortDayOfWeekVi(day), maxLines = 1) }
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
                                    OutlinedButton(onClick = { repeatWeeks = (repeatWeeks - 1).coerceAtLeast(1) }) {
                                        Text("-")
                                    }
                                    Text(
                                        text = "$repeatWeeks tuần",
                                        modifier = Modifier.padding(horizontal = WorkPaySpacing.sm),
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1
                                    )
                                    OutlinedButton(onClick = { repeatWeeks = (repeatWeeks + 1).coerceAtMost(16) }) {
                                        Text("+")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 7. Cảnh báo đỏ chống trùng lịch
            if (singleConflicts.isNotEmpty()) {
                ConflictAlertBanner(conflicts = singleConflicts)
            }
            val preview = weeklyPreview
            if (repeatWeekly && preview != null && preview.conflicts.isNotEmpty()) {
                ConflictAlertBanner(
                    conflicts = preview.conflicts,
                    headerText = "Phát hiện ${preview.conflicts.size}/${preview.totalGeneratedDates} ngày bị trùng lịch:"
                )
            }

            // 8. Thanh tóm tắt thời lượng & tiền ca
            if (timeOrderValid) {
                val durationStr = Formatters.formatDurationMinutes(effectiveEndMinute - startMinute)
                Surface(
                    shape = WorkPayShapes.card,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = WorkPaySpacing.md, vertical = WorkPaySpacing.sm),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Thời lượng: $durationStr",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        if (selectedJob?.isPaid == true) {
                            Text(
                                text = Formatters.formatVnd(estimatedPay),
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // 9. Cụm nút Lưu / Xóa / Hủy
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
                horizontalArrangement = Arrangement.spacedBy(WorkPaySpacing.xs)
            ) {
                if (onDelete != null && initialShiftId > 0L) {
                    OutlinedButton(
                        onClick = onDelete,
                        shape = WorkPayShapes.button,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.height(WorkPaySpacing.primaryButtonHeight)
                    ) {
                        Icon(WorkPayIcons.Delete, contentDescription = "Xóa")
                    }
                }

                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1f)
                        .height(WorkPaySpacing.primaryButtonHeight)
                ) {
                    Text("Hủy", maxLines = 1)
                }

                Button(
                    enabled = canSavePrimary,
                    shape = WorkPayShapes.button,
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
                                skipConflictingRepeatDays = false,
                                alarmMinuteOfDay = if (supportsAlarmConfig && alarmEnabled) alarmMinuteOfDay else null
                            )
                        )
                    },
                    modifier = Modifier
                        .weight(1.6f)
                        .height(WorkPaySpacing.primaryButtonHeight)
                ) {
                    Text(
                        text = when (mode) {
                            ShiftEditorMode.CLOCK_OUT_CONFIRM,
                            ShiftEditorMode.COMPLETE_PLANNED -> "Chốt công"
                            else -> "Lưu lịch"
                        },
                        maxLines = 1,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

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
                                skipConflictingRepeatDays = true,
                                alarmMinuteOfDay = if (supportsAlarmConfig && alarmEnabled) alarmMinuteOfDay else null
                            )
                        )
                    },
                    shape = WorkPayShapes.button,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Chỉ lưu ${preview.validDates.size} ngày không trùng", maxLines = 1)
                }
            }

            Spacer(modifier = Modifier.height(WorkPaySpacing.sm))
        }
    }

    if (editingStartTimeDialog) {
        TimePicker3In1Dialog(
            title = "Chọn giờ bắt đầu",
            initialMinuteOfDay = startMinute,
            onConfirm = { picked ->
                startMinute = picked
                appliedTemplate = null
                editingStartTimeDialog = false
            },
            onDismiss = { editingStartTimeDialog = false }
        )
    }

    if (editingEndTimeDialog) {
        TimePicker3In1Dialog(
            title = "Chọn giờ kết thúc",
            initialMinuteOfDay = endClockMinute,
            onConfirm = { picked ->
                endClockMinute = picked
                appliedTemplate = null
                editingEndTimeDialog = false
            },
            onDismiss = { editingEndTimeDialog = false }
        )
    }

    if (editingAlarmTimeDialog) {
        TimePicker3In1Dialog(
            title = "Chọn giờ báo thức đi làm",
            initialMinuteOfDay = alarmMinuteOfDay,
            onConfirm = { picked ->
                alarmMinuteOfDay = picked
                alarmEnabled = true
                hasCustomAlarmOverride = true
                editingAlarmTimeDialog = false
            },
            onDismiss = { editingAlarmTimeDialog = false }
        )
    }

    if (showSaveTemplateDialog && selectedJob != null && onSaveTemplate != null) {
        SaveShiftTemplateDialog(
            jobName = selectedJob.name,
            isPaidJob = selectedJob.isPaid,
            timeRangeText = Formatters.formatTimeRange(startMinute, effectiveEndMinute),
            initialAllowance = if (userManuallyEditedBonus) bonusAmount else 0L,
            onConfirm = { tplName, tplAllowance ->
                onSaveTemplate(
                    ShiftTemplate(
                        id = 0L,
                        jobId = selectedJob.id,
                        name = tplName,
                        startMinuteOfDay = startMinute,
                        endMinuteOfDay = effectiveEndMinute,
                        defaultAllowance = if (selectedJob.isPaid) tplAllowance else 0L
                    )
                )
                showSaveTemplateDialog = false
            },
            onDismiss = { showSaveTemplateDialog = false }
        )
    }
}

@Composable
private fun TimeFieldCard(
    label: String,
    timeText: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = WorkPayShapes.card,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = WorkPayBorders.subtleCardBorder(),
        modifier = modifier
            .clip(WorkPayShapes.card)
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(WorkPaySpacing.md),
            verticalArrangement = Arrangement.spacedBy(WorkPaySpacing.xxs)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
                Icon(
                    imageVector = WorkPayIcons.Timer,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
            }
            Text(
                text = timeText,
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1
            )
            Text(
                text = "Chạm để lướt / nhập số",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun SaveShiftTemplateDialog(
    jobName: String,
    isPaidJob: Boolean,
    timeRangeText: String,
    initialAllowance: Long,
    onConfirm: (name: String, allowance: Long) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    var allowanceText by remember(initialAllowance) {
        mutableStateOf(if (initialAllowance > 0L) initialAllowance.toString() else "")
    }
    val allowanceVal = allowanceText.filter { it.isDigit() }.toLongOrNull() ?: 0L

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Lưu nút Ca mẫu nhanh") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(WorkPaySpacing.sm)) {
                Text(
                    text = "$jobName • Khung giờ $timeRangeText",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Tên nút (VD: Ca 1 / Sáng, Ca tối)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (isPaidJob) {
                    OutlinedTextField(
                        value = allowanceText,
                        onValueChange = { raw -> allowanceText = raw.filter { it.isDigit() } },
                        label = { Text("Phụ cấp riêng ca này (để trống nếu theo khung giờ Job)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = name.trim().isNotEmpty(),
                onClick = { onConfirm(name.trim(), allowanceVal) }
            ) {
                Text("Lưu nút ca mẫu")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Hủy")
            }
        }
    )
}

@Composable
private fun ConflictAlertBanner(
    conflicts: List<ShiftConflict>,
    headerText: String = "Trùng khung giờ!"
) {
    Card(
        shape = WorkPayShapes.card,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(WorkPaySpacing.sm),
            verticalArrangement = Arrangement.spacedBy(WorkPaySpacing.xxs)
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
                    text = "• ${Formatters.formatVietnameseDate(conflict.conflictingShift.date)}: ${conflict.conflictingJobName} ($range)",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}
