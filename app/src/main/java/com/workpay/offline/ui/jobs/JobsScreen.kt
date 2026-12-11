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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.workpay.offline.domain.model.Job
import com.workpay.offline.ui.common.Formatters
import com.workpay.offline.ui.common.WorkPayIcons
import com.workpay.offline.ui.theme.PresetJobColorHexes

/**
 * Giao diện Tab 4: Quản lý đa công việc tính lương, mục lịch bận không lương (đi học / đi chơi)
 * và khung mở rộng cho Bảo mật & Sao lưu dữ liệu cục bộ.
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
    var showInactive by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Công việc & Lịch bận", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        "Thêm không giới hạn việc làm và lịch học",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Button(
                    onClick = {
                        createDefaultPaid = true
                        showCreateDialog = true
                    }
                ) {
                    Icon(WorkPayIcons.Plus, contentDescription = null)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Thêm mới")
                }
            }
        }

        state.statusMessage?.let { msg ->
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
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { viewModel.clearStatusMessage() }) {
                            Text("Đóng")
                        }
                    }
                }
            }
        }

        // Nhóm 1: Công việc tính lương
        item {
            Text(
                text = "Công việc tính lương (${state.activePaidJobs.size})",
                style = MaterialTheme.typography.titleMedium
            )
        }

        if (state.activePaidJobs.isEmpty()) {
            item {
                EmptyJobGroupCard(
                    text = "Chưa có công việc tính lương nào (VD: Phục vụ Cafe, Gia sư).",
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
                    onEdit = { editingJob = job },
                    onToggleActive = { viewModel.toggleJobActive(job) },
                    onDelete = { viewModel.tryDeleteJob(job) }
                )
            }
        }

        // Nhóm 2: Lịch học / Lịch cá nhân (không lương — dùng chống trùng lịch)
        item {
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Lịch học / Cá nhân không lương (${state.activeUnpaidBlocks.size})",
                    style = MaterialTheme.typography.titleMedium
                )
                TextButton(
                    onClick = {
                        createDefaultPaid = false
                        showCreateDialog = true
                    }
                ) {
                    Text("+ Thêm lịch bận")
                }
            }
        }

        if (state.activeUnpaidBlocks.isEmpty()) {
            item {
                Text(
                    text = "Thêm mục như \"Lịch học ở trường\" hoặc \"Đi chơi\" để chống xếp trùng ca làm mà không hiện bên Bấm công & Bảng lương.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(state.activeUnpaidBlocks, key = { it.id }) { job ->
                JobItemCard(
                    job = job,
                    onEdit = { editingJob = job },
                    onToggleActive = { viewModel.toggleJobActive(job) },
                    onDelete = { viewModel.tryDeleteJob(job) }
                )
            }
        }

        // Nhóm 3: Đã ngừng hoạt động
        if (state.inactiveJobs.isNotEmpty()) {
            item {
                OutlinedButton(
                    onClick = { showInactive = !showInactive },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        if (showInactive) "Ẩn mục đã ngừng hoạt động (${state.inactiveJobs.size})"
                        else "Xem mục đã ngừng hoạt động (${state.inactiveJobs.size})"
                    )
                }
            }
            if (showInactive) {
                items(state.inactiveJobs, key = { it.id }) { job ->
                    JobItemCard(
                        job = job,
                        onEdit = { editingJob = job },
                        onToggleActive = { viewModel.toggleJobActive(job) },
                        onDelete = { viewModel.tryDeleteJob(job) }
                    )
                }
            }
        }

        if (extraBottomSection != null) {
            item {
                Spacer(modifier = Modifier.height(6.dp))
                extraBottomSection()
            }
        }
    }

    if (showCreateDialog) {
        JobEditDialog(
            initialJob = null,
            defaultIsPaid = createDefaultPaid,
            onDismiss = { showCreateDialog = false },
            onSave = { name, rate, color, isPaid ->
                viewModel.saveJob(
                    id = 0L,
                    name = name,
                    hourlyRate = rate,
                    colorHex = color,
                    isPaid = isPaid,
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
            onSave = { name, rate, color, isPaid ->
                viewModel.saveJob(
                    id = target.id,
                    name = name,
                    hourlyRate = rate,
                    colorHex = color,
                    isPaid = isPaid,
                    isActive = target.isActive
                )
                editingJob = null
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
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(text, style = MaterialTheme.typography.bodyMedium)
            OutlinedButton(onClick = onClick) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
private fun JobItemCard(
    job: Job,
    onEdit: () -> Unit,
    onToggleActive: () -> Unit,
    onDelete: () -> Unit
) {
    val badgeColor = Formatters.parseColorHex(job.colorHex)
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (job.isActive) MaterialTheme.colorScheme.surface
            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = if (job.isActive) 2.dp else 0.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(badgeColor)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = job.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = when {
                        !job.isPaid -> "Lịch không lương • Chỉ hiện trên Xếp lịch"
                        else -> "${Formatters.formatVnd(job.hourlyRate)} / giờ"
                    } + if (!job.isActive) " (Đã ngừng)" else "",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            IconButton(onClick = onEdit) {
                Icon(WorkPayIcons.Edit, contentDescription = "Sửa")
            }
            TextButton(onClick = onToggleActive) {
                Text(if (job.isActive) "Ẩn" else "Mở lại")
            }
            IconButton(onClick = onDelete) {
                Icon(
                    WorkPayIcons.Delete,
                    contentDescription = "Xóa nếu chưa có ca",
                    tint = MaterialTheme.colorScheme.error.copy(alpha = 0.8f)
                )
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
    onSave: (name: String, hourlyRate: Long, colorHex: String, isPaid: Boolean) -> Unit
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

    val rateValue = rateText.filter { it.isDigit() }.toLongOrNull() ?: 0L
    val isValid = name.trim().isNotEmpty() && (!isPaid || rateValue > 0L)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (initialJob == null) "Thêm công việc / lịch bận" else "Chỉnh sửa mục")
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = isPaid,
                        onClick = { isPaid = true },
                        label = { Text("Việc tính lương") }
                    )
                    FilterChip(
                        selected = !isPaid,
                        onClick = { isPaid = false },
                        label = { Text("Lịch học / Đi chơi") }
                    )
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = {
                        Text(if (isPaid) "Tên công việc (VD: Phục vụ Cafe)" else "Tên lịch bận (VD: Lịch học ĐH)")
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (isPaid) {
                    OutlinedTextField(
                        value = rateText,
                        onValueChange = { input -> rateText = input.filter { it.isDigit() } },
                        label = { Text("Mức lương theo giờ (VNĐ/giờ)") },
                        placeholder = { Text("25000") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (initialJob != null) {
                        Text(
                            text = "Lưu ý: Các ca đã chốt (COMPLETED) trước đây sẽ giữ nguyên mức lương cũ, chỉ các ca dự kiến (PLANNED) mới đổi sang mức mới.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Text("Màu hiển thị trên lịch:", style = MaterialTheme.typography.labelLarge)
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
                    onSave(name.trim(), if (isPaid) rateValue else 0L, selectedColor, isPaid)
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
}
