package com.workpay.offline.ui.jobs

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.workpay.offline.notification.LockscreenScheduleNotifier
import com.workpay.offline.ui.common.Formatters
import com.workpay.offline.ui.common.WorkPayIcons
import com.workpay.offline.ui.payroll.BiometricAuthHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth

/**
 * Khối Bảo mật cục bộ, Lịch màn hình khóa 0% pin ngầm & Sao lưu dữ liệu qua SAF.
 */
@Composable
fun BackupAndSecuritySection(viewModel: JobsViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var csvExportMonth by remember { mutableStateOf(YearMonth.now()) }
    var pendingJsonOut by remember { mutableStateOf<String?>(null) }
    var pendingCsvOut by remember { mutableStateOf<String?>(null) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.setLockscreenScheduleEnabled(true)
        } else {
            viewModel.setLockscreenScheduleEnabled(false)
            viewModel.postStatusMessage("Cần cấp quyền Thông báo để hiển thị lịch trên màn hình khóa.")
        }
    }

    val exportJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val json = pendingJsonOut
        pendingJsonOut = null
        if (uri != null && json != null) {
            scope.launch {
                val res = runCatching {
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { stream ->
                            stream.write(json.toByteArray(Charsets.UTF_8))
                        } ?: error("Không thể mở file đích.")
                    }
                }
                viewModel.postStatusMessage(
                    res.fold(
                        onSuccess = { "Đã xuất bản sao lưu JSON an toàn!" },
                        onFailure = { "Lỗi xuất JSON: ${it.message}" }
                    )
                )
            }
        }
    }

    val importJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val rawResult = runCatching {
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
                            it.readText()
                        } ?: error("Không thể đọc nội dung file đã chọn.")
                    }
                }
                rawResult.onSuccess { rawJson ->
                    viewModel.parseAndStageRestoreJson(rawJson)
                }.onFailure { err ->
                    viewModel.postStatusMessage("Lỗi đọc file: ${err.message}")
                }
            }
        }
    }

    val exportCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        val csv = pendingCsvOut
        pendingCsvOut = null
        if (uri != null && csv != null) {
            scope.launch {
                val res = runCatching {
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { stream ->
                            stream.write(csv.toByteArray(Charsets.UTF_8))
                        } ?: error("Không thể mở file CSV đích.")
                    }
                }
                viewModel.postStatusMessage(
                    res.fold(
                        onSuccess = { "Đã xuất bảng công Excel (CSV) thành công!" },
                        onFailure = { "Lỗi xuất CSV: ${it.message}" }
                    )
                )
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        HorizontalDivider()

        Text("Bảo mật & Tiện ích cục bộ", style = MaterialTheme.typography.titleMedium)
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Khóa sinh trắc học Bảng lương",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Yêu cầu vân tay / khuôn mặt / mã PIN khi mở tab Bảng lương",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.biometricEnabled,
                        onCheckedChange = { wantEnable ->
                            if (wantEnable && !BiometricAuthHelper.canAuthenticate(context)) {
                                viewModel.postStatusMessage(
                                    "Thiết bị chưa cài đặt vân tay, khuôn mặt hoặc mã khóa màn hình."
                                )
                            } else {
                                viewModel.setBiometricPayrollEnabled(wantEnable)
                            }
                        }
                    )
                }

                HorizontalDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Hiện lịch hôm nay trên màn hình khóa",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Chỉ hiện khung giờ làm & lịch học hôm nay (ẩn toàn bộ số tiền lương), 0% hao pin ngầm",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.lockscreenScheduleEnabled,
                        onCheckedChange = { wantEnable ->
                            if (!wantEnable) {
                                viewModel.setLockscreenScheduleEnabled(false)
                            } else if (LockscreenScheduleNotifier.hasNotificationPermission(context)) {
                                viewModel.setLockscreenScheduleEnabled(true)
                            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                viewModel.setLockscreenScheduleEnabled(true)
                            }
                        }
                    )
                }
            }
        }

        Text("Sao lưu & Xuất đối chiếu (100% Offline SAF)", style = MaterialTheme.typography.titleMedium)
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        scope.launch {
                            pendingJsonOut = viewModel.buildBackupJson()
                            exportJsonLauncher.launch("workpay_backup_${LocalDate.now()}.json")
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(WorkPayIcons.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Xuất dữ liệu sao lưu (JSON)")
                }

                OutlinedButton(
                    onClick = {
                        importJsonLauncher.launch(arrayOf("application/json", "*/*"))
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(WorkPayIcons.Upload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Khôi phục dữ liệu từ file (JSON)")
                }

                HorizontalDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Tháng xuất CSV:", style = MaterialTheme.typography.bodyMedium)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { csvExportMonth = csvExportMonth.minusMonths(1) }) {
                            Icon(WorkPayIcons.ChevronLeft, contentDescription = "Tháng trước")
                        }
                        Text(
                            text = Formatters.formatYearMonthTitle(csvExportMonth),
                            style = MaterialTheme.typography.titleMedium
                        )
                        IconButton(onClick = { csvExportMonth = csvExportMonth.plusMonths(1) }) {
                            Icon(WorkPayIcons.ChevronRight, contentDescription = "Tháng sau")
                        }
                    }
                }

                OutlinedButton(
                    onClick = {
                        scope.launch {
                            pendingCsvOut = viewModel.buildMonthlyCsv(csvExportMonth)
                            exportCsvLauncher.launch("bang_cong_${csvExportMonth}.csv")
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(WorkPayIcons.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Xuất bảng công CSV (mở chuẩn trên Excel)")
                }
            }
        }
    }

    state.pendingRestorePayload?.let { payload ->
        AlertDialog(
            onDismissRequest = { viewModel.cancelPendingRestore() },
            title = { Text("Xác nhận khôi phục dữ liệu") },
            text = {
                Text(
                    "Bản sao lưu chứa ${payload.jobs.size} mục công việc/lịch, ${payload.shifts.size} ca và ${payload.monthlyAdjustments.size} khoản điều chỉnh tháng.\n\nToàn bộ dữ liệu hiện tại trên máy sẽ được thay thế bằng bản sao lưu này. Bạn chắc chắn muốn tiếp tục?"
                )
            },
            confirmButton = {
                Button(onClick = { viewModel.confirmRestore() }) {
                    Text("Ghi đè & Khôi phục")
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.cancelPendingRestore() }) {
                    Text("Hủy")
                }
            }
        )
    }
}
