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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.YearMonth

/**
 * Giao diện Tab 3: Bảng lương & Chốt công.
 * - Tự động khóa bằng BiometricPrompt khi bật chế độ bảo vệ thu nhập và tự khóa lại khi thoát tab / ẩn app.
 * - Chu kỳ tháng tự động từ ngày 01 đến cuối tháng (< Tháng MM/YYYY >).
 * - Hiển thị Tổng thu nhập gộp trên cùng và thẻ chi tiết tách bạch từng Job bên dưới.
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
    var pendingCsvContent by remember { mutableStateOf<String?>(null) }

    val csvCreateLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        val content = pendingCsvContent
        pendingCsvContent = null
        if (uri != null && content != null) {
            scope.launch {
                val result = runCatching {
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(content.toByteArray(Charsets.UTF_8))
                        } ?: error("Không mở được luồng ghi file.")
                    }
                }
                viewModel.showMessage(
                    result.fold(
                        onSuccess = { "Đã xuất bảng công CSV thành công!" },
                        onFailure = { "Lỗi xuất CSV: ${it.message}" }
                    )
                )
            }
        }
    }

    // Tự động khóa lại bảng lương mỗi khi người dùng ẩn ứng dụng xuống nền
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                isSessionUnlocked = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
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
                onError = { err ->
                    authErrorText = err
                }
            )
        } else {
            // Nếu thiết bị đã tắt khóa màn hình hệ thống sau khi bật cờ, mở khóa để tránh kẹt người dùng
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
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Bộ chọn chu kỳ tháng < Tháng MM/YYYY > + Nút Xuất CSV nhanh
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
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = Formatters.formatYearMonthTitle(state.selectedMonth),
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = state.cycleLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { viewModel.changeMonth(1) }) {
                        Icon(WorkPayIcons.ChevronRight, contentDescription = "Tháng sau")
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (state.selectedMonth != YearMonth.now()) {
                        TextButton(onClick = { viewModel.jumpToCurrentMonth() }) {
                            Text("Tháng này")
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                val (fileName, csv) = viewModel.buildCurrentMonthCsv()
                                pendingCsvContent = csv
                                csvCreateLauncher.launch(fileName)
                            }
                        }
                    ) {
                        Icon(WorkPayIcons.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("CSV")
                    }
                }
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

        // THẺ TỔNG THU NHẬP GỘP TRÊN CÙNG
        item {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primary
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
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
                            text = "${state.report.totalCompletedShifts} ca đã chốt công",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.9f)
                        )
                    }
                }
            }
        }

        // DANH SÁCH THẺ CHI TIẾT TỪNG CÔNG VIỆC BÊN DƯỚI
        if (state.report.jobSummaries.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Chưa có dữ liệu công việc tính lương trong ${Formatters.formatYearMonthTitle(state.selectedMonth)}.",
                        modifier = Modifier.padding(20.dp),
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
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier.fillMaxWidth(),
            elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Icon(
                    imageVector = WorkPayIcons.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(48.dp)
                )
                Text(
                    text = "Bảng lương đã được khóa bảo mật",
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "Xác thực vân tay, khuôn mặt hoặc mã khóa thiết bị để xem chi tiết thu nhập cá nhân.",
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
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(jobColor)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = summary.job.name,
                            style = MaterialTheme.typography.titleLarge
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

            HorizontalDivider()

            PayrollMetricRow("Lương cơ bản & hệ số OT", Formatters.formatVnd(summary.baseAndOtPay))
            PayrollMetricRow("Tổng thưởng ca / Tip", Formatters.formatVnd(summary.totalShiftBonus))
            PayrollMetricRow("Thưởng / Khấu trừ tháng", Formatters.formatVnd(summary.totalAdjustments))

            if (summary.adjustments.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                        .padding(10.dp),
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
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(WorkPayIcons.Plus, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Thêm thưởng chuyên cần / phụ cấp / khấu trừ")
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
        title = {
            Text("Thưởng / Phụ cấp ${Formatters.formatYearMonthTitle(yearMonth)}")
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Công việc: ${job.name}",
                    style = MaterialTheme.typography.titleMedium
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !isDeduction,
                        onClick = { isDeduction = false },
                        label = { Text("+ Thưởng / Phụ cấp") }
                    )
                    FilterChip(
                        selected = isDeduction,
                        onClick = { isDeduction = true },
                        label = { Text("- Khấu trừ") }
                    )
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = {
                        Text(
                            if (!isDeduction) "Tên khoản (VD: Thưởng chuyên cần, Gửi xe)"
                            else "Tên khoản trừ (VD: Cọc đồng phục, Đi trễ)"
                        )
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
