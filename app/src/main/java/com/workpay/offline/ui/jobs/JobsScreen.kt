package com.workpay.offline.ui.jobs

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.workpay.offline.domain.logic.ShiftAlarmCalculator
import com.workpay.offline.domain.model.Job
import com.workpay.offline.domain.model.ShiftTemplate
import com.workpay.offline.ui.common.Formatters
import com.workpay.offline.ui.common.TimePicker3In1Dialog
import com.workpay.offline.ui.common.WorkPayIcons
import com.workpay.offline.ui.theme.PresetJobColorHexes
import com.workpay.offline.ui.theme.WorkPayBorders
import com.workpay.offline.ui.theme.WorkPayShapes
import com.workpay.offline.ui.theme.WorkPaySpacing

/**
 * Giao diện Tab 4: Quản lý Công việc (kèm phụ cấp ca tự động & Ca mẫu) và Lịch học & cá nhân.
 */
@Composable
fun JobsScreen(
    viewModel: JobsViewModel,
    extraBottomSection: (@Composable () -> Unit)? = null
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var editingJob by remember { mutableStateOf<Job?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var createDefaultPaid by remember { mutableStateOf(true) }
    var addingTemplateForJob by remember { mutableStateOf<Job?>(null) }
    var showInactive by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(WorkPaySpacing.md),
        verticalArrangement = Arrangement.spacedBy(WorkPaySpacing.sm)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Danh mục và Cài đặt", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        "Công việc, ca mẫu và lịch học và cá nhân",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Button(
                    onClick = {
                        createDefaultPaid = true
                        showCreateDialog = true
                    },
                    shape = WorkPayShapes.button
                ) {
                    Icon(WorkPayIcons.Plus, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Thêm mới", maxLines = 1)
                }
            }
        }

        state.statusMessage?.let { msg ->
            item {
                Card(
                    shape = WorkPayShapes.card,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = WorkPaySpacing.sm, vertical = WorkPaySpacing.xs),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(msg, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        TextButton(onClick = { viewModel.clearStatusMessage() }) {
                            Text("Đóng", maxLines = 1)
                        }
                    }
                }
            }
        }

        // Nhóm 1: Công việc
        item {
            Text(
                text = "Công việc (${state.activePaidJobs.size})",
                style = MaterialTheme.typography.titleLarge
            )
        }

        if (state.activePaidJobs.isEmpty()) {
            item {
                EmptyJobGroupCard(
                    text = "Chưa có công việc nào (VD: Phục vụ Cafe, Gia sư).",
                    actionLabel = "Thêm công việc đầu tiên",
                    onClick = {
                        createDefaultPaid = true
                        showCreateDialog = true
                    }
                )
            }
        } else {
            items(state.activePaidJobs, key = { it.id }) { job ->
                JobItemCard(
                    job = job,
                    templates = state.templatesByJobId[job.id].orEmpty(),
                    onEdit = { editingJob = job },
                    onAddTemplate = { addingTemplateForJob = job },
                    onDeleteTemplate = { tplId -> viewModel.deleteShiftTemplate(tplId) },
                    onToggleActive = { viewModel.toggleJobActive(job) },
                    onDelete = { viewModel.tryDeleteJob(job) }
                )
            }
        }

        // Nhóm 2: Lịch học & cá nhân (Ngôn từ tinh gọn, không lặp chữ "không lương")
        item {
            Spacer(modifier = Modifier.height(WorkPaySpacing.xxs))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Lịch học và cá nhân (${state.activePersonalItems.size})",
                    style = MaterialTheme.typography.titleLarge
                )
                TextButton(
                    onClick = {
                        createDefaultPaid = false
                        showCreateDialog = true
                    }
                ) {
                    Text("+ Thêm lịch", maxLines = 1)
                }
            }
        }

        if (state.activePersonalItems.isEmpty()) {
            item {
                Text(
                    text = "Tạo mục như \"Lịch học ở trường\" hoặc \"Lịch cá nhân\" để xếp thời khóa biểu và chống trùng ca làm.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(state.activePersonalItems, key = { it.id }) { job ->
                JobItemCard(
                    job = job,
                    templates = state.templatesByJobId[job.id].orEmpty(),
                    onEdit = { editingJob = job },
                    onAddTemplate = { addingTemplateForJob = job },
                    onDeleteTemplate = { tplId -> viewModel.deleteShiftTemplate(tplId) },
                    onToggleActive = { viewModel.toggleJobActive(job) },
                    onDelete = { viewModel.tryDeleteJob(job) }
                )
            }
        }

        // Nhóm 3: Đã tạm ẩn
        if (state.inactiveJobs.isNotEmpty()) {
            item {
                OutlinedButton(
                    onClick = { showInactive = !showInactive },
                    shape = WorkPayShapes.button,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (showInactive) "Ẩn mục đã ngừng (${state.inactiveJobs.size})"
                        else "Xem mục đã ngừng (${state.inactiveJobs.size})",
                        maxLines = 1
                    )
                }
            }
            if (showInactive) {
                items(state.inactiveJobs, key = { it.id }) { job ->
                    JobItemCard(
                        job = job,
                        templates = state.templatesByJobId[job.id].orEmpty(),
                        onEdit = { editingJob = job },
                        onAddTemplate = { addingTemplateForJob = job },
                        onDeleteTemplate = { tplId -> viewModel.deleteShiftTemplate(tplId) },
                        onToggleActive = { viewModel.toggleJobActive(job) },
                        onDelete = { viewModel.tryDeleteJob(job) }
                    )
                }
            }
        }

        if (extraBottomSection != null) {
            item {
                Spacer(modifier = Modifier.height(WorkPaySpacing.xs))
                extraBottomSection()
            }
        }
    }

    if (showCreateDialog) {
        JobEditDialog(
            initialJob = null,
            defaultIsPaid = createDefaultPaid,
            onDismiss = { showCreateDialog = false },
            onSave = { name, rate, color, isPaid, allowAmt, allowStart, allowEnd, defaultAlarmLead ->
                viewModel.saveJob(
                    id = 0L,
                    name = name,
                    hourlyRate = rate,
                    colorHex = color,
                    isPaid = isPaid,
                    allowanceAmount = allowAmt,
                    allowanceStartMinute = allowStart,
                    allowanceEndMinute = allowEnd,
                    defaultAlarmLeadMinutes = defaultAlarmLead,
                    isActive = true
                )
                showCreateDialog = false
            }
        )
    }

    editingJob?.let { target ->
        JobEditDialog(
            initialJob = target,
            defaultIsPaid = target.isPaid,
            onDismiss = { editingJob = null },
            onSave = { name, rate, color, isPaid, allowAmt, allowStart, allowEnd, defaultAlarmLead ->
                viewModel.saveJob(
                    id = target.id,
                    name = name,
                    hourlyRate = rate,
                    colorHex = color,
                    isPaid = isPaid,
                    allowanceAmount = allowAmt,
                    allowanceStartMinute = allowStart,
                    allowanceEndMinute = allowEnd,
                    defaultAlarmLeadMinutes = defaultAlarmLead,
                    isActive = target.isActive
                )
                editingJob = null
            }
        )
    }

    addingTemplateForJob?.let { targetJob ->
        QuickTemplateCreateDialog(
            job = targetJob,
            onDismiss = { addingTemplateForJob = null },
            onSave = { tpl ->
                viewModel.saveShiftTemplate(tpl)
                addingTemplateForJob = null
            }
        )
    }
}

@Composable
private fun EmptyJobGroupCard(
    text: String,
    actionLabel: String,
    onClick: () -> Unit
) {
    Surface(
        shape = WorkPayShapes.card,
        color = MaterialTheme.colorScheme.surface,
        border = WorkPayBorders.subtleCardBorder(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(WorkPaySpacing.md),
            verticalArrangement = Arrangement.spacedBy(WorkPaySpacing.xs)
        ) {
            Text(text, style = MaterialTheme.typography.bodyMedium)
            OutlinedButton(onClick = onClick, shape = WorkPayShapes.button) {
                Text(actionLabel)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun JobItemCard(
    job: Job,
    templates: List<ShiftTemplate>,
    onEdit: () -> Unit,
    onAddTemplate: () -> Unit,
    onDeleteTemplate: (Long) -> Unit,
    onToggleActive: () -> Unit,
    onDelete: () -> Unit
) {
    val badgeColor = Formatters.parseColorHex(job.colorHex)
    Surface(
        shape = WorkPayShapes.card,
        color = if (job.isActive) MaterialTheme.colorScheme.surface
        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = WorkPayBorders.subtleCardBorder(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(WorkPaySpacing.md),
            verticalArrangement = Arrangement.spacedBy(WorkPaySpacing.xs)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(badgeColor)
                )
                Spacer(modifier = Modifier.width(WorkPaySpacing.sm))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = job.name,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1
                    )
                    Text(
                        text = when {
                            !job.isPaid -> "Lịch học và cá nhân"
                            else -> "${Formatters.formatVnd(job.hourlyRate)} / giờ"
                        } + if (!job.isActive) " • Đã ẩn" else "",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (job.isPaid && job.allowanceAmount > 0L) {
                        Text(
                            text = "Phụ cấp tự động +${Formatters.formatVnd(job.allowanceAmount)} (vào ca ${
                                Formatters.formatTimeRange(job.allowanceStartMinute, job.allowanceEndMinute)
                            })",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    job.defaultAlarmLeadMinutes?.let { lead ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = WorkPayIcons.Alarm,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Báo thức mặc định: trước $lead phút",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }
                }

                IconButton(onClick = onEdit) {
                    Icon(WorkPayIcons.Edit, contentDescription = "Sửa")
                }
                TextButton(onClick = onToggleActive) {
                    Text(if (job.isActive) "Ẩn" else "Mở", maxLines = 1)
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        WorkPayIcons.Delete,
                        contentDescription = "Xóa",
                        tint = MaterialTheme.colorScheme.error.copy(alpha = 0.85f)
                    )
                }
            }

            // Hàng hiển thị & thêm nhanh nút Ca mẫu cố định ngay trên thẻ Công việc / Lịch
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(WorkPaySpacing.xs),
                verticalArrangement = Arrangement.spacedBy(WorkPaySpacing.xxs)
            ) {
                templates.forEach { tpl ->
                    val alarmSuffix = when {
                        tpl.disableAlarm -> " • Tắt báo thức"
                        tpl.alarmLeadMinutes != null -> " • Báo trước ${tpl.alarmLeadMinutes}p"
                        else -> ""
                    }
                    Surface(
                        shape = WorkPayShapes.badge,
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier
                            .clip(WorkPayShapes.badge)
                            .clickable { onDeleteTemplate(tpl.id) }
                    ) {
                        Text(
                            text = "${tpl.name}: ${Formatters.formatTimeRange(tpl.startMinuteOfDay, tpl.endMinuteOfDay)}$alarmSuffix ✕",
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                        )
                    }
                }
                Surface(
                    shape = WorkPayShapes.badge,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    modifier = Modifier
                        .clip(WorkPayShapes.badge)
                        .clickable { onAddTemplate() }
                ) {
                    Text(
                        text = "+ Ca mẫu nhanh",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun JobEditDialog(
    initialJob: Job?,
    defaultIsPaid: Boolean,
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        hourlyRate: Long,
        colorHex: String,
        isPaid: Boolean,
        allowanceAmount: Long,
        allowanceStartMinute: Int,
        allowanceEndMinute: Int,
        defaultAlarmLeadMinutes: Int?
    ) -> Unit
) {
    var name by remember(initialJob) { mutableStateOf(initialJob?.name ?: "") }
    var isPaid by remember(initialJob, defaultIsPaid) {
        mutableStateOf(initialJob?.isPaid ?: defaultIsPaid)
    }
    var rateText by remember(initialJob) {
        mutableStateOf(
            if (initialJob != null && initialJob.hourlyRate > 0L) initialJob.hourlyRate.toString()
            else ""
        )
    }
    var selectedColor by remember(initialJob) {
        mutableStateOf(
            initialJob?.colorHex ?: if (defaultIsPaid) PresetJobColorHexes.first() else PresetJobColorHexes.last()
        )
    }

    var hasAutoAllowance by remember(initialJob) {
        mutableStateOf((initialJob?.allowanceAmount ?: 0L) > 0L)
    }
    var allowanceText by remember(initialJob) {
        mutableStateOf(
            if (initialJob != null && initialJob.allowanceAmount > 0L) initialJob.allowanceAmount.toString()
            else ""
        )
    }
    var allowanceStart by remember(initialJob) {
        mutableIntStateOf(initialJob?.allowanceStartMinute ?: 300) // 05:00
    }
    var allowanceEnd by remember(initialJob) {
        mutableIntStateOf(initialJob?.allowanceEndMinute ?: 720)   // 12:00
    }
    var pickAllowanceStart by remember { mutableStateOf(false) }
    var pickAllowanceEnd by remember { mutableStateOf(false) }

    var hasDefaultAlarm by remember(initialJob) {
        mutableStateOf(initialJob?.defaultAlarmLeadMinutes != null)
    }
    var alarmLeadText by remember(initialJob) {
        mutableStateOf((initialJob?.defaultAlarmLeadMinutes ?: 45).toString())
    }

    val rateValue = rateText.filter { it.isDigit() }.toLongOrNull() ?: 0L
    val allowanceValue = if (isPaid && hasAutoAllowance) {
        allowanceText.filter { it.isDigit() }.toLongOrNull() ?: 0L
    } else {
        0L
    }
    val alarmLeadValue = if (hasDefaultAlarm) {
        alarmLeadText.filter { it.isDigit() }.toIntOrNull()
    } else {
        null
    }
    val isValid = name.trim().isNotEmpty() &&
        (!isPaid || rateValue > 0L) &&
        (!isPaid || !hasAutoAllowance || allowanceValue > 0L) &&
        (!hasDefaultAlarm || (alarmLeadValue != null && alarmLeadValue in 0..ShiftAlarmCalculator.MAX_ALARM_LEAD_MINUTES))

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (initialJob == null) "Thêm danh mục mới" else "Chỉnh sửa danh mục")
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(WorkPaySpacing.sm)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(WorkPaySpacing.xs)) {
                    FilterChip(
                        selected = isPaid,
                        onClick = { isPaid = true },
                        label = { Text("Công việc", maxLines = 1) }
                    )
                    FilterChip(
                        selected = !isPaid,
                        onClick = { isPaid = false },
                        label = { Text("Lịch học và cá nhân", maxLines = 1) }
                    )
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = {
                        Text(if (isPaid) "Tên công việc (VD: Phục vụ Cafe)" else "Tên lịch (VD: Lịch học, Đi chơi)")
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (isPaid) {
                    OutlinedTextField(
                        value = rateText,
                        onValueChange = { input -> rateText = input.filter { it.isDigit() } },
                        label = { Text("Lương theo giờ (VNĐ/giờ)") },
                        placeholder = { Text("25000") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Khối cấu hình Phụ cấp tự động 1 khung giờ cố định (VD: Ca sáng)
                    Surface(
                        shape = WorkPayShapes.card,
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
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
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Phụ cấp ca tự động", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "Tự điền tiền phụ cấp khi ca bắt đầu trong khung giờ này",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = hasAutoAllowance,
                                    onCheckedChange = { hasAutoAllowance = it }
                                )
                            }

                            if (hasAutoAllowance) {
                                OutlinedTextField(
                                    value = allowanceText,
                                    onValueChange = { raw -> allowanceText = raw.filter { it.isDigit() } },
                                    label = { Text("Số tiền phụ cấp mỗi ca (VNĐ)") },
                                    placeholder = { Text("20000") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(WorkPaySpacing.xs)
                                ) {
                                    OutlinedButton(
                                        onClick = { pickAllowanceStart = true },
                                        shape = WorkPayShapes.button,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Từ ${Formatters.formatMinuteOfDay(allowanceStart)}", maxLines = 1)
                                    }
                                    OutlinedButton(
                                        onClick = { pickAllowanceEnd = true },
                                        shape = WorkPayShapes.button,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Đến ${Formatters.formatMinuteOfDay(allowanceEnd)}", maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }

                // Khối cấu hình báo thức đánh thức mặc định (áp dụng cho cả công việc và lịch học sớm)
                Surface(
                    shape = WorkPayShapes.card,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = WorkPayBorders.subtleCardBorder(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(WorkPaySpacing.sm),
                        verticalArrangement = Arrangement.spacedBy(WorkPaySpacing.xs)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = WorkPayIcons.Alarm,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Tự đặt báo thức trước ca",
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(
                                checked = hasDefaultAlarm,
                                onCheckedChange = { enabled ->
                                    hasDefaultAlarm = enabled
                                    if (enabled && alarmLeadText.isBlank()) {
                                        alarmLeadText = "45"
                                    }
                                }
                            )
                        }
                        if (hasDefaultAlarm) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                listOf(15, 30, 45, 60, 90).forEach { presetMin ->
                                    val selected = alarmLeadValue == presetMin
                                    FilterChip(
                                        selected = selected,
                                        onClick = { alarmLeadText = presetMin.toString() },
                                        label = { Text("${presetMin}p", maxLines = 1) }
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = alarmLeadText,
                                onValueChange = { raw -> alarmLeadText = raw.filter { it.isDigit() }.take(3) },
                                label = { Text("Báo trước giờ vào ca (phút, tối đa 360)") },
                                placeholder = { Text("45") },
                                isError = alarmLeadValue == null || alarmLeadValue > ShiftAlarmCalculator.MAX_ALARM_LEAD_MINUTES,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                text = "VD: Ca 06:00 báo trước ${alarmLeadValue ?: 45}p sẽ tự đặt Đồng hồ lúc ${
                                    Formatters.formatMinuteOfDay(
                                        ShiftAlarmCalculator.computeAlarmMinuteOfDay(360, alarmLeadValue ?: 45)
                                    )
                                }.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Text("Màu nhận diện:", style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    PresetJobColorHexes.forEach { hex ->
                        val color = Formatters.parseColorHex(hex)
                        val isChosen = selectedColor.equals(hex, ignoreCase = true)
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(color)
                                .border(
                                    width = if (isChosen) 3.dp else 1.dp,
                                    color = if (isChosen) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                    shape = CircleShape
                                )
                                .clickable { selectedColor = hex },
                            contentAlignment = Alignment.Center
                        ) {
                            if (isChosen) {
                                Icon(
                                    imageVector = WorkPayIcons.Check,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = isValid,
                onClick = {
                    onSave(
                        name.trim(),
                        if (isPaid) rateValue else 0L,
                        selectedColor,
                        isPaid,
                        allowanceValue,
                        allowanceStart,
                        allowanceEnd,
                        alarmLeadValue?.coerceIn(0, ShiftAlarmCalculator.MAX_ALARM_LEAD_MINUTES)
                    )
                }
            ) {
                Text("Lưu")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Hủy")
            }
        }
    )

    if (pickAllowanceStart) {
        TimePicker3In1Dialog(
            title = "Giờ bắt đầu khung phụ cấp",
            initialMinuteOfDay = allowanceStart,
            onConfirm = {
                allowanceStart = it
                pickAllowanceStart = false
            },
            onDismiss = { pickAllowanceStart = false }
        )
    }

    if (pickAllowanceEnd) {
        TimePicker3In1Dialog(
            title = "Giờ kết thúc khung phụ cấp",
            initialMinuteOfDay = allowanceEnd.coerceAtMost(1439),
            onConfirm = {
                allowanceEnd = it
                pickAllowanceEnd = false
            },
            onDismiss = { pickAllowanceEnd = false }
        )
    }
}

private enum class TemplateAlarmMode {
    INHERIT,
    CUSTOM,
    DISABLE
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickTemplateCreateDialog(
    job: Job,
    onDismiss: () -> Unit,
    onSave: (ShiftTemplate) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var startMin by remember { mutableIntStateOf(7 * 60) }
    var endMin by remember { mutableIntStateOf(14 * 60) }
    var allowanceText by remember { mutableStateOf("") }
    var alarmMode by remember(job) { mutableStateOf(TemplateAlarmMode.INHERIT) }
    var customLeadText by remember(job) {
        mutableStateOf((job.defaultAlarmLeadMinutes ?: 45).toString())
    }
    var pickStart by remember { mutableStateOf(false) }
    var pickEnd by remember { mutableStateOf(false) }

    val customLeadValue = customLeadText.filter { it.isDigit() }.toIntOrNull()
    val alarmValid = alarmMode != TemplateAlarmMode.CUSTOM ||
        (customLeadValue != null && customLeadValue in 0..ShiftAlarmCalculator.MAX_ALARM_LEAD_MINUTES)
    val valid = name.trim().isNotEmpty() && endMin > startMin && alarmValid

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Thêm nút Ca mẫu • ${job.name}") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(WorkPaySpacing.sm)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Tên nút (VD: Ca 1 / Sáng, Ca chiều)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(WorkPaySpacing.xs)
                ) {
                    OutlinedButton(
                        onClick = { pickStart = true },
                        shape = WorkPayShapes.button,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Vào: ${Formatters.formatMinuteOfDay(startMin)}", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { pickEnd = true },
                        shape = WorkPayShapes.button,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Ra: ${Formatters.formatMinuteOfDay(endMin)}", maxLines = 1)
                    }
                }
                if (job.isPaid) {
                    OutlinedTextField(
                        value = allowanceText,
                        onValueChange = { raw -> allowanceText = raw.filter { it.isDigit() } },
                        label = { Text("Phụ cấp riêng ca này (tùy chọn, VNĐ)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Text("Báo thức cho ca mẫu:", style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val inheritSuffix = job.defaultAlarmLeadMinutes?.let { " (${it}p)" } ?: " (Tắt)"
                    FilterChip(
                        selected = alarmMode == TemplateAlarmMode.INHERIT,
                        onClick = { alarmMode = TemplateAlarmMode.INHERIT },
                        label = { Text("Theo công việc$inheritSuffix", maxLines = 1) }
                    )
                    FilterChip(
                        selected = alarmMode == TemplateAlarmMode.CUSTOM,
                        onClick = { alarmMode = TemplateAlarmMode.CUSTOM },
                        label = { Text("Báo trước riêng", maxLines = 1) }
                    )
                    FilterChip(
                        selected = alarmMode == TemplateAlarmMode.DISABLE,
                        onClick = { alarmMode = TemplateAlarmMode.DISABLE },
                        label = { Text("Tắt báo thức", maxLines = 1) }
                    )
                }
                if (alarmMode == TemplateAlarmMode.CUSTOM) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        listOf(15, 30, 45, 60).forEach { preset ->
                            FilterChip(
                                selected = customLeadValue == preset,
                                onClick = { customLeadText = preset.toString() },
                                label = { Text("${preset}p", maxLines = 1) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = customLeadText,
                        onValueChange = { raw -> customLeadText = raw.filter { it.isDigit() }.take(3) },
                        label = { Text("Báo trước giờ vào ca (phút, 0..360)") },
                        isError = !alarmValid,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = valid,
                onClick = {
                    onSave(
                        ShiftTemplate(
                            id = 0L,
                            jobId = job.id,
                            name = name.trim(),
                            startMinuteOfDay = startMin,
                            endMinuteOfDay = endMin,
                            defaultAllowance = if (job.isPaid) {
                                allowanceText.filter { it.isDigit() }.toLongOrNull() ?: 0L
                            } else 0L,
                            alarmLeadMinutes = if (alarmMode == TemplateAlarmMode.CUSTOM) {
                                customLeadValue?.coerceIn(0, ShiftAlarmCalculator.MAX_ALARM_LEAD_MINUTES)
                            } else {
                                null
                            },
                            disableAlarm = alarmMode == TemplateAlarmMode.DISABLE
                        )
                    )
                }
            ) {
                Text("Lưu ca mẫu")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Hủy")
            }
        }
    )

    if (pickStart) {
        TimePicker3In1Dialog(
            title = "Giờ bắt đầu ca mẫu",
            initialMinuteOfDay = startMin,
            onConfirm = {
                startMin = it
                pickStart = false
            },
            onDismiss = { pickStart = false }
        )
    }

    if (pickEnd) {
        TimePicker3In1Dialog(
            title = "Giờ kết thúc ca mẫu",
            initialMinuteOfDay = endMin,
            onConfirm = {
                endMin = it
                pickEnd = false
            },
            onDismiss = { pickEnd = false }
        )
    }
}
