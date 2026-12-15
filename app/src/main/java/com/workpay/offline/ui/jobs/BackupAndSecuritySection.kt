package com.workpay.offline.ui.jobs

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.workpay.offline.domain.model.AppColorPreset
import com.workpay.offline.domain.model.AppIconStyle
import com.workpay.offline.domain.model.AppThemeMode
import com.workpay.offline.domain.model.WidgetBgColor
import com.workpay.offline.notification.LockscreenScheduleNotifier
import com.workpay.offline.ui.common.Formatters
import com.workpay.offline.ui.common.WorkPayIcons
import com.workpay.offline.ui.payroll.BiometricAuthHelper
import com.workpay.offline.ui.theme.WorkPayBorders
import com.workpay.offline.ui.theme.WorkPayShapes
import com.workpay.offline.ui.theme.WorkPaySpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth

/**
 * Khối Bảo mật cục bộ, Lịch màn hình khóa One UI 8.5 & Sao lưu dữ liệu qua SAF.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BackupAndSecuritySection(viewModel: JobsViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var csvExportMonth by remember { mutableStateOf(YearMonth.now()) }
    var showPhotoPermissionRationale by remember { mutableStateOf(false) }
    var showPhotoDeniedSettingsAction by remember { mutableStateOf(false) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted && LockscreenScheduleNotifier.areSystemNotificationsEnabled(context)) {
            viewModel.setLockscreenScheduleEnabled(true)
        } else {
            LockscreenScheduleNotifier.openAppNotificationSettings(context)
            viewModel.postStatusMessage("Hãy bật 'Cho phép thông báo' và hiển thị trên Màn hình khóa trong cài đặt vừa mở.")
        }
    }

    val exportJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val res = runCatching {
                    val json = viewModel.buildBackupJson()
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { stream ->
                            stream.write(json.toByteArray(Charsets.UTF_8))
                        } ?: error("Không thể mở file đích.")
                    }
                }
                viewModel.postStatusMessage(
                    res.fold(
                        onSuccess = { "Đã xuất bản sao lưu JSON thành công!" },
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

    val exportExcelLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        )
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val targetMonth = csvExportMonth
                val res = runCatching {
                    val xlsxBytes = viewModel.buildMonthlyExcelBytes(targetMonth)
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { stream ->
                            stream.write(xlsxBytes)
                        } ?: error("Không thể mở file Excel đích.")
                    }
                }
                viewModel.postStatusMessage(
                    res.fold(
                        onSuccess = { "Đã xuất bảng công Excel (.xlsx) thành công!" },
                        onFailure = { "Lỗi xuất Excel: ${it.message}" }
                    )
                )
            }
        }
    }

    val exportCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val targetMonth = csvExportMonth
                val res = runCatching {
                    val csv = viewModel.buildMonthlyCsv(targetMonth)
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

    val pickGalleryPhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            showPhotoDeniedSettingsAction = false
            viewModel.openWallpaperEditor(context, uri)
        }
    }

    val photoPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        if (MediaGalleryPermissionHelper.hasGrantedPhotoAccess(Build.VERSION.SDK_INT, results)) {
            showPhotoDeniedSettingsAction = false
            pickGalleryPhotoLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        } else {
            showPhotoDeniedSettingsAction = true
            viewModel.postStatusMessage(
                "Bạn chưa cấp quyền truy cập Ảnh nên app chưa thể mở Bộ sưu tầm."
            )
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(WorkPaySpacing.sm)) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

        Text("Giao diện, màu nền và biểu tượng", style = MaterialTheme.typography.titleLarge)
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
                verticalArrangement = Arrangement.spacedBy(WorkPaySpacing.sm)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = WorkPayIcons.Palette,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Chế độ Sáng / Tối", style = MaterialTheme.typography.titleMedium)
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(WorkPaySpacing.xs),
                    verticalArrangement = Arrangement.spacedBy(WorkPaySpacing.xs)
                ) {
                    AppThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = state.appearance.themeMode == mode,
                            onClick = { viewModel.setThemeMode(mode) },
                            label = { Text(mode.label, maxLines = 1) }
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                Text("Màu chủ đạo và màu nền", style = MaterialTheme.typography.titleMedium)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(WorkPaySpacing.xs),
                    verticalArrangement = Arrangement.spacedBy(WorkPaySpacing.xs)
                ) {
                    AppColorPreset.entries.forEach { preset ->
                        val isChosen = state.appearance.colorPreset == preset
                        Surface(
                            shape = WorkPayShapes.chip,
                            color = if (isChosen) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier
                                .clip(WorkPayShapes.chip)
                                .clickable { viewModel.setColorPreset(preset) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clip(CircleShape)
                                        .background(Color(preset.primaryHex))
                                        .border(
                                            width = if (isChosen) 2.dp else 0.dp,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            shape = CircleShape
                                        )
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(preset.label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                Text("Phong cách biểu tượng (Icon)", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(WorkPaySpacing.xs)) {
                    AppIconStyle.entries.forEach { style ->
                        FilterChip(
                            selected = state.appearance.iconStyle == style,
                            onClick = { viewModel.setIconStyle(style) },
                            label = { Text(style.label, maxLines = 1) }
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                Text("Nền khung lịch tuần (Màn hình khóa và Widget)", style = MaterialTheme.typography.titleMedium)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(WorkPaySpacing.xs),
                    verticalArrangement = Arrangement.spacedBy(WorkPaySpacing.xs)
                ) {
                    WidgetBgColor.entries.forEach { bg ->
                        FilterChip(
                            selected = state.appearance.widgetBgColor == bg,
                            onClick = { viewModel.setWidgetBgColor(bg) },
                            label = { Text(bg.label, maxLines = 1) }
                        )
                    }
                }

                Text("Độ mờ nền khung lịch", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(WorkPaySpacing.xs)) {
                    listOf(0 to "Trong suốt", 35 to "Mờ 35%", 55 to "Mờ 55%", 80 to "Đậm 80%").forEach { (pct, lbl) ->
                        FilterChip(
                            selected = state.appearance.widgetOpacityPercent == pct,
                            onClick = { viewModel.setWidgetOpacityPercent(pct) },
                            label = { Text(lbl, maxLines = 1) }
                        )
                    }
                }

                Button(
                    onClick = {
                        if (MediaGalleryPermissionHelper.hasUsablePhotoAccess(context)) {
                            showPhotoDeniedSettingsAction = false
                            pickGalleryPhotoLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        } else {
                            showPhotoPermissionRationale = true
                        }
                    },
                    shape = WorkPayShapes.button,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(WorkPayIcons.LockscreenPin, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Chọn ảnh Bộ sưu tầm và Căn chỉnh lịch khóa", maxLines = 1)
                }

                if (showPhotoDeniedSettingsAction) {
                    TextButton(
                        onClick = { MediaGalleryPermissionHelper.openAppPermissionSettings(context) }
                    ) {
                        Text("Mở Cài đặt quyền Ảnh để cấp phép cho WorkPay →")
                    }
                }
            }
        }

        Text("Bảo mật và Màn hình khóa", style = MaterialTheme.typography.titleLarge)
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
                verticalArrangement = Arrangement.spacedBy(WorkPaySpacing.sm)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Khóa sinh trắc học Bảng lương", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Yêu cầu vân tay / khuôn mặt khi mở tab Bảng lương",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.biometricEnabled,
                        onCheckedChange = { wantEnable ->
                            if (wantEnable && !BiometricAuthHelper.canAuthenticate(context)) {
                                viewModel.postStatusMessage("Thiết bị chưa cài đặt vân tay, khuôn mặt hoặc mã khóa máy.")
                            } else {
                                viewModel.setBiometricPayrollEnabled(wantEnable)
                            }
                        }
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Ghim lịch hôm nay và ngày mai lên thông báo", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Thanh thông báo hiện lịch nay và mai; để hiện khung 1 tuần đè lên ảnh nền màn hình khóa hãy thêm Widget 'Lịch tuần • WorkPay'",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.lockscreenScheduleEnabled && LockscreenScheduleNotifier.canPostNotificationsNow(context),
                        onCheckedChange = { wantEnable ->
                            if (!wantEnable) {
                                viewModel.setLockscreenScheduleEnabled(false)
                            } else if (!LockscreenScheduleNotifier.hasNotificationPermission(context) &&
                                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                            ) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else if (!LockscreenScheduleNotifier.canPostNotificationsNow(context)) {
                                viewModel.setLockscreenScheduleEnabled(true)
                                LockscreenScheduleNotifier.openAppNotificationSettings(context)
                            } else {
                                viewModel.setLockscreenScheduleEnabled(true)
                            }
                        }
                    )
                }

                TextButton(
                    onClick = { LockscreenScheduleNotifier.openAppNotificationSettings(context) }
                ) {
                    Text("Mở cài đặt hiển thị thông báo trên Màn hình khóa Samsung →")
                }
            }
        }

        Text("Sao lưu và Xuất đối chiếu", style = MaterialTheme.typography.titleLarge)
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
                Button(
                    onClick = { exportJsonLauncher.launch("workpay_backup_${LocalDate.now()}.json") },
                    shape = WorkPayShapes.button,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(WorkPayIcons.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Xuất dữ liệu sao lưu (JSON)", maxLines = 1)
                }

                OutlinedButton(
                    onClick = { importJsonLauncher.launch(arrayOf("application/json", "*/*")) },
                    shape = WorkPayShapes.button,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(WorkPayIcons.Upload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Khôi phục dữ liệu từ file (JSON)", maxLines = 1)
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Tháng xuất bảng công:", style = MaterialTheme.typography.bodyMedium)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { csvExportMonth = csvExportMonth.minusMonths(1) }) {
                            Icon(WorkPayIcons.ChevronLeft, contentDescription = "Tháng trước")
                        }
                        Text(
                            text = Formatters.formatYearMonthTitle(csvExportMonth),
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1
                        )
                        IconButton(onClick = { csvExportMonth = csvExportMonth.plusMonths(1) }) {
                            Icon(WorkPayIcons.ChevronRight, contentDescription = "Tháng sau")
                        }
                    }
                }

                Button(
                    onClick = { exportExcelLauncher.launch("bang_luong_${csvExportMonth}.xlsx") },
                    shape = WorkPayShapes.button,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(WorkPayIcons.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Xuất bảng công Excel (.xlsx)", maxLines = 1)
                }

                TextButton(
                    onClick = { exportCsvLauncher.launch("bang_cong_${csvExportMonth}.csv") },
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    Text("Hoặc xuất bản CSV thô (.csv)", maxLines = 1)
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
                    "Bản sao lưu chứa ${payload.jobs.size} danh mục, ${payload.shifts.size} ca, ${payload.shiftTemplates.size} ca mẫu và ${payload.monthlyAdjustments.size} khoản tháng.\n\nDữ liệu hiện tại sẽ được thay thế bằng bản sao lưu này. Tiếp tục?"
                )
            },
            confirmButton = {
                Button(onClick = { viewModel.confirmRestore() }) {
                    Text("Ghi đè và Khôi phục")
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.cancelPendingRestore() }) {
                    Text("Hủy")
                }
            }
        )
    }

    if (showPhotoPermissionRationale) {
        AlertDialog(
            onDismissRequest = { showPhotoPermissionRationale = false },
            title = { Text("Xin phép truy cập Bộ sưu tầm ảnh") },
            text = {
                Text(
                    "WorkPay Offline chỉ dùng quyền đọc ảnh để mở đúng tấm ảnh bạn tự chọn làm nền Màn hình khóa ngay trên máy. Ứng dụng hoàn toàn ngoại tuyến và không tải ảnh đi đâu."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showPhotoPermissionRationale = false
                        val perms = MediaGalleryPermissionHelper.requiredPhotoPermissionsForSdk().toTypedArray()
                        photoPermissionLauncher.launch(perms)
                    }
                ) {
                    Text("Cho phép chọn ảnh")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPhotoPermissionRationale = false }) {
                    Text("Để sau")
                }
            }
        )
    }

    state.pendingWallpaperEdit?.let { pendingEdit ->
        LockscreenWallpaperEditorDialog(
            previewBitmap = pendingEdit.previewBitmap,
            weekColumns = pendingEdit.weekColumns,
            initialAppearance = state.appearance,
            isApplying = pendingEdit.isApplying,
            onDismiss = { viewModel.dismissWallpaperEditor() },
            onConfirmApply = { updatedAppearance ->
                viewModel.confirmWallpaperEditor(context, updatedAppearance)
            }
        )
    }
}
