package com.workpay.offline.ui.payroll

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.workpay.offline.domain.model.Job
import com.workpay.offline.domain.model.JobPayrollSummary
import com.workpay.offline.ui.common.Formatters
import com.workpay.offline.ui.common.WorkPayIcons
import com.workpay.offline.ui.theme.WorkPayBorders
import com.workpay.offline.ui.theme.WorkPayShapes
import com.workpay.offline.ui.theme.WorkPaySpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.YearMonth

/**
 * Giao diện Tab 3: Bảng lương & Chốt công chuẩn Design System v1.1.
 */
@Composable
fun PayrollScreen(viewModel: PayrollViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var isSessionUnlocked by remember { mutableStateOf(false) }
    var authErrorText by remember { mutableStateOf<String?>(null) }
    var adjustmentDialogJob by remember { mutableStateOf<Job?>(null) }

    val excelCreateLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        )
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val result = runCatching {
                    val (_, bytes) = viewModel.buildCurrentMonthExcel()
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(bytes)
                        } ?: error("Không mở được luồng ghi file.")
                    }
                }
                viewModel.showMessage(
                    result.fold(
                        onSuccess = { "Đã xuất bảng công Excel (.xlsx) thành công!" },
                        onFailure = { "Lỗi xuất Excel: ${it.message}" }
                    )
                )
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                isSessionUnlocked = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val triggerBiometricPrompt = {
        val activity = context as? FragmentActivity
        if (activity != null && BiometricAuthHelper.canAuthenticate(context)) {
            authErrorText = null
            BiometricAuthHelper.authenticate(
                activity = activity,
                onSuccess = {
                    isSessionUnlocked = true
                    authErrorText = null
                },
                onError = { err -> authErrorText = err }
            )
        } else {
            isSessionUnlocked = true
        }
    }

    LaunchedEffect(state.biometricEnabled) {
        if (state.biometricEnabled && !isSessionUnlocked) {
            triggerBiometricPrompt()
        }
    }

    if (state.biometricEnabled && !isSessionUnlocked) {
        LockedPayrollGate(
            errorMessage = authErrorText,
            onUnlockClick = triggerBiometricPrompt
        )
        return
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(WorkPaySpacing.md),
        verticalArrangement = Arrangement.spacedBy(WorkPaySpacing.sm)
    ) {
        // Thanh tiêu đề thoáng rộng chống ép chữ
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { viewModel.changeMonth(-1) }) {
                        Icon(WorkPayIcons.ChevronLeft, contentDescription = "Tháng trước")
                    }
                    Column {
                        Text(
                            text = Formatters.formatYearMonthTitle(state.selectedMonth),
                            style = MaterialTheme.typography.headlineMedium,
                            maxLines = 1,
                            softWrap = false
                        )
                        Text(
                            text = state.cycleLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                    IconButton(onClick = { viewModel.changeMonth(1) }) {
                        Icon(WorkPayIcons.ChevronRight, contentDescription = "Tháng sau")
                    }
                }

                OutlinedButton(
                    onClick = {
                        excelCreateLauncher.launch("bang_luong_${state.selectedMonth}.xlsx")
                    },
                    shape = WorkPayShapes.button
                ) {
                    Icon(WorkPayIcons.Download, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Excel", maxLines = 1, softWrap = false)
                }
            }
        }

        if (state.selectedMonth != YearMonth.now()) {
            item {
                TextButton(onClick = { viewModel.jumpToCurrentMonth() }) {
                    Text("← Quay về tháng hiện tại", maxLines = 1)
                }
            }
        }

        state.bannerMessage?.let { msg ->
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
                        TextButton(onClick = { viewModel.clearBanner() }) {
                            Text("Đóng", maxLines = 1)
                        }
                    }
                }
            }
        }

        // Thẻ Hero Tổng thu nhập gộp
        item {
            Card(
                shape = WorkPayShapes.hero,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(WorkPaySpacing.lg),
                    verticalArrangement = Arrangement.spacedBy(WorkPaySpacing.xs)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "TỔNG THU NHẬP GỘP",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
                        )
                        if (state.biometricEnabled) {
                            Icon(
                                imageVector = WorkPayIcons.Lock,
                                contentDescription = "Đang bật bảo vệ sinh trắc học",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Text(
                        text = Formatters.formatVnd(state.report.totalGrossIncome),
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onPrimary
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Tổng giờ: ${Formatters.formatDurationMinutes(state.report.totalMinutes)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.9f)
                        )
                        Text(
                            text = "${state.report.totalCompletedShifts} ca đã chốt",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.9f)
                        )
                    }

                    // Thống kê số ca theo Ca mẫu vs Ca khác tự điền + Tổng lương dự kiến nếu làm đủ lịch
                    Surface(
                        shape = WorkPayShapes.chip,
                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.14f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Theo ca mẫu: ${state.report.totalTemplateMatches} ca",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Text(
                                    text = "Ca tự điền: ${state.report.totalCustomShifts} ca",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Dự kiến cả tháng (${state.report.totalPlannedShifts} ca xếp):",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.9f)
                                )
                                Text(
                                    text = Formatters.formatVnd(state.report.totalProjectedIncome),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            }
                        }
                    }
                }
            }
        }

        if (state.report.jobSummaries.isEmpty()) {
            item {
                Surface(
                    shape = WorkPayShapes.card,
                    color = MaterialTheme.colorScheme.surface,
                    border = WorkPayBorders.subtleCardBorder(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Chưa có ca làm đã chốt trong ${Formatters.formatYearMonthTitle(state.selectedMonth)}.",
                        modifier = Modifier.padding(WorkPaySpacing.lg),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(state.report.jobSummaries, key = { it.job.id }) { summary ->
                JobPayrollCard(
                    summary = summary,
                    onAddAdjustmentClick = { adjustmentDialogJob = summary.job },
                    onDeleteAdjustment = { adjId -> viewModel.deleteMonthlyAdjustment(adjId) }
                )
            }
        }
    }

    adjustmentDialogJob?.let { targetJob ->
        MonthlyAdjustmentDialog(
            job = targetJob,
            yearMonth = state.selectedMonth,
            onDismiss = { adjustmentDialogJob = null },
            onSave = { title, signedAmount ->
                viewModel.addMonthlyAdjustment(
                    jobId = targetJob.id,
                    title = title,
                    amount = signedAmount
                )
                adjustmentDialogJob = null
            }
        )
    }
}

@Composable
private fun LockedPayrollGate(
    errorMessage: String?,
    onUnlockClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(WorkPaySpacing.xl),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = WorkPayShapes.hero,
            color = MaterialTheme.colorScheme.surface,
            border = WorkPayBorders.subtleCardBorder(),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(WorkPaySpacing.xl),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(WorkPaySpacing.sm)
            ) {
                Icon(
                    imageVector = WorkPayIcons.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(44.dp)
                )
                Text(
                    text = "Bảng lương đã khóa bảo mật",
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "Xác thực vân tay, khuôn mặt hoặc mã khóa máy để xem thu nhập cá nhân.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center
                    )
                }
                Button(
                    onClick = onUnlockClick,
                    shape = WorkPayShapes.button,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Xác thực mở khóa")
                }
            }
        }
    }
}

@Composable
private fun JobPayrollCard(
    summary: JobPayrollSummary,
    onAddAdjustmentClick: () -> Unit,
    onDeleteAdjustment: (Long) -> Unit
) {
    val jobColor = Formatters.parseColorHex(summary.job.colorHex)
    Surface(
        shape = WorkPayShapes.card,
        color = MaterialTheme.colorScheme.surface,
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
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(13.dp)
                            .clip(CircleShape)
                            .background(jobColor)
                    )
                    Spacer(modifier = Modifier.width(WorkPaySpacing.xs))
                    Column {
                        Text(
                            text = summary.job.name,
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1
                        )
                        Text(
                            text = "${summary.completedShiftCount} ca • ${Formatters.formatDurationMinutes(summary.totalMinutes)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Text(
                    text = Formatters.formatVnd(summary.netPay),
                    style = MaterialTheme.typography.titleLarge,
                    color = jobColor,
                    fontWeight = FontWeight.Bold
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

            PayrollMetricRow("Lương cơ bản và hệ số OT", Formatters.formatVnd(summary.baseAndOtPay))
            PayrollMetricRow("Phụ cấp ca và Thưởng/Tip", Formatters.formatVnd(summary.totalShiftBonus))
            PayrollMetricRow("Thưởng / Khấu trừ tháng", Formatters.formatVnd(summary.totalAdjustments))
            PayrollMetricRow(
                "Phân loại ca đã chốt",
                "${summary.templateMatchCount} theo mẫu • ${summary.customShiftCount} tự điền"
            )
            if (summary.templateCountsByName.isNotEmpty()) {
                val detail = summary.templateCountsByName.entries.joinToString(" • ") { "${it.key}: ${it.value}" }
                Text(
                    text = detail,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            if (summary.plannedShiftCount > 0) {
                PayrollMetricRow(
                    "Dự kiến nếu làm đủ (+${summary.plannedShiftCount} ca xếp)",
                    Formatters.formatVnd(summary.projectedTotalPay)
                )
            }

            if (summary.adjustments.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(WorkPayShapes.chip)
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                        .padding(WorkPaySpacing.xs),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    summary.adjustments.forEach { adj ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "• ${adj.title}",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = (if (adj.amount > 0) "+" else "") + Formatters.formatVnd(adj.amount),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = if (adj.amount >= 0) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.error
                            )
                            IconButton(
                                onClick = { onDeleteAdjustment(adj.id) },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    WorkPayIcons.Delete,
                                    contentDescription = "Xóa khoản này",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = onAddAdjustmentClick,
                shape = WorkPayShapes.button,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(WorkPayIcons.Plus, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Thêm thưởng tháng / khấu trừ", maxLines = 1)
            }
        }
    }
}

@Composable
private fun PayrollMetricRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun MonthlyAdjustmentDialog(
    job: Job,
    yearMonth: YearMonth,
    onDismiss: () -> Unit,
    onSave: (title: String, signedAmount: Long) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var amountText by remember { mutableStateOf("") }
    var isDeduction by remember { mutableStateOf(false) }

    val rawDigits = amountText.filter { it.isDigit() }.toLongOrNull() ?: 0L
    val signedAmount = if (isDeduction) -rawDigits else rawDigits
    val isValid = title.trim().isNotEmpty() && rawDigits > 0L

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Khoản tháng • ${Formatters.formatYearMonthTitle(yearMonth)}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(WorkPaySpacing.xs)) {
                Text(text = job.name, style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(WorkPaySpacing.xs)) {
                    FilterChip(
                        selected = !isDeduction,
                        onClick = { isDeduction = false },
                        label = { Text("+ Thưởng và Phụ cấp", maxLines = 1) }
                    )
                    FilterChip(
                        selected = isDeduction,
                        onClick = { isDeduction = true },
                        label = { Text("- Khấu trừ", maxLines = 1) }
                    )
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = {
                        Text(if (!isDeduction) "Tên khoản (VD: Chuyên cần)" else "Tên khoản trừ (VD: Đi trễ)")
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { input -> amountText = input.filter { it.isDigit() } },
                    label = { Text("Số tiền (VNĐ)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = isValid,
                onClick = { onSave(title.trim(), signedAmount) }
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
