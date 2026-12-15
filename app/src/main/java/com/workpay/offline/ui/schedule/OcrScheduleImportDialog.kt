package com.workpay.offline.ui.schedule

import android.Manifest
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.workpay.offline.domain.logic.OcrBatchImportMath
import com.workpay.offline.domain.logic.OcrImportDraftItem
import com.workpay.offline.domain.logic.ScheduleOcrParser
import com.workpay.offline.domain.model.Job
import com.workpay.offline.domain.model.Shift
import com.workpay.offline.domain.model.ShiftConflict
import com.workpay.offline.ocr.OcrBitmapScanner
import com.workpay.offline.ui.common.Formatters
import com.workpay.offline.ui.common.TimePicker3In1Dialog
import com.workpay.offline.ui.common.WorkPayIcons
import com.workpay.offline.ui.jobs.MediaGalleryPermissionHelper
import com.workpay.offline.ui.theme.WorkPayBorders
import com.workpay.offline.ui.theme.WorkPayShapes
import com.workpay.offline.ui.theme.WorkPaySpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private data class EditableOcrDraftRow(
    val id: Int,
    val selected: Boolean,
    val date: LocalDate,
    val startMinuteOfDay: Int,
    val endMinuteOfDay: Int,
    val jobId: Long,
    val note: String,
    val rowLabel: String?,
    val conflicts: List<ShiftConflict> = emptyList()
)

private enum class OcrPermissionRationale {
    CAMERA,
    GALLERY
}

private enum class TimeEditSide {
    START,
    END
}

/**
 * Hộp thoại quét ảnh Lịch làm / Lịch học hoàn toàn Offline (ML Kit):
 * - Xin phép rõ ràng trước khi mở Camera hoặc Bộ sưu tầm ảnh.
 * - Hỗ trợ xoay ảnh 90°, chọn tuần gốc, lọc tên nhân viên trên bảng ca nhiều người,
 *   rà soát cảnh báo trùng giờ và lưu hàng loạt vào lịch.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OcrScheduleImportDialog(
    initialAnchorDate: LocalDate,
    availableJobs: List<Job>,
    allJobsById: Map<Long, Job>,
    onLoadExistingShiftsForDates: suspend (List<LocalDate>) -> List<Shift>,
    onImportConfirmed: (drafts: List<OcrImportDraftItem>, repeatWeeks: Int) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val shortDateFmt = remember { DateTimeFormatter.ofPattern("dd/MM") }

    var activeImageUri by remember { mutableStateOf<Uri?>(null) }
    var isTemporaryCameraFile by remember { mutableStateOf(false) }
    var pendingCaptureFile by remember { mutableStateOf<File?>(null) }
    var rotationDegrees by remember { mutableIntStateOf(0) }
    var anchorMonday by remember(initialAnchorDate) {
        mutableStateOf(initialAnchorDate.minusDays((initialAnchorDate.dayOfWeek.value - 1).toLong()))
    }

    var permissionRationale by remember { mutableStateOf<OcrPermissionRationale?>(null) }
    var deniedSettingsNotice by remember { mutableStateOf<String?>(null) }

    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isScanning by remember { mutableStateOf(false) }
    var scanError by remember { mutableStateOf<String?>(null) }
    var detectedRowLabels by remember { mutableStateOf<List<String>>(emptyList()) }
    var selectedRowFilter by remember { mutableStateOf<String?>(null) }
    var usedGridMode by remember { mutableStateOf(false) }
    var looksLikeSchool by remember { mutableStateOf(false) }
    var repeatWeeks by remember { mutableIntStateOf(1) }

    var draftRows by remember { mutableStateOf<List<EditableOcrDraftRow>>(emptyList()) }
    var existingDbShifts by remember { mutableStateOf<List<Shift>>(emptyList()) }
    var editingTimeTarget by remember { mutableStateOf<Pair<Int, TimeEditSide>?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            MediaGalleryPermissionHelper.cleanupOcrCaptureFiles(context)
        }
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val file = pendingCaptureFile
        if (success && file != null && file.exists()) {
            deniedSettingsNotice = null
            rotationDegrees = 0
            isTemporaryCameraFile = true
            activeImageUri = Uri.fromFile(file)
        } else {
            MediaGalleryPermissionHelper.cleanupOcrCaptureFiles(context)
        }
        pendingCaptureFile = null
    }

    val launchCameraCapture = {
        val tempFile = MediaGalleryPermissionHelper.createOcrCaptureFile(context)
        val contentUri = MediaGalleryPermissionHelper.getUriForCaptureFile(context, tempFile)
        pendingCaptureFile = tempFile
        takePictureLauncher.launch(contentUri)
    }

    val pickGalleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            deniedSettingsNotice = null
            rotationDegrees = 0
            isTemporaryCameraFile = false
            activeImageUri = uri
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchCameraCapture()
        } else {
            deniedSettingsNotice = "Bạn chưa cấp quyền Camera nên chưa thể chụp ảnh lịch."
        }
    }

    val galleryPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        if (MediaGalleryPermissionHelper.hasGrantedPhotoAccess(Build.VERSION.SDK_INT, results)) {
            pickGalleryLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        } else {
            deniedSettingsNotice = "Bạn chưa cấp quyền truy cập Ảnh nên chưa thể mở Bộ sưu tầm."
        }
    }

    // Tự động giải mã, xoay đúng góc và chạy OCR offline mỗi khi đổi ảnh, góc xoay hoặc tuần gốc
    LaunchedEffect(activeImageUri, rotationDegrees, anchorMonday) {
        val uri = activeImageUri ?: return@LaunchedEffect
        isScanning = true
        scanError = null
        try {
            val (bmp, parsed) = withContext(Dispatchers.IO) {
                val decoded = OcrBitmapScanner.decodeRotatedBitmapForOcr(
                    context = context,
                    imageUri = uri,
                    extraRotationDegrees = rotationDegrees
                ) ?: error("Không đọc được ảnh lịch đã chọn.")
                val blocks = OcrBitmapScanner.recognizeBlocks(decoded)
                val parsedRes = ScheduleOcrParser.parseScheduleBlocks(
                    blocks = blocks,
                    anchorWeekMonday = anchorMonday
                )
                decoded to parsedRes
            }
            previewBitmap = bmp
            detectedRowLabels = parsed.detectedRowLabels
            usedGridMode = parsed.usedGridColumns
            looksLikeSchool = parsed.looksLikeSchoolSchedule

            val defaultJobId = if (parsed.looksLikeSchoolSchedule) {
                availableJobs.firstOrNull { !it.isPaid }?.id
                    ?: availableJobs.firstOrNull()?.id
                    ?: 0L
            } else {
                availableJobs.firstOrNull { it.isPaid }?.id
                    ?: availableJobs.firstOrNull()?.id
                    ?: 0L
            }

            val candidateDates = parsed.shifts.map { it.date }.distinct()
            val nearby = onLoadExistingShiftsForDates(candidateDates)
            existingDbShifts = nearby

            val activeFilter = selectedRowFilter?.takeIf { it in parsed.detectedRowLabels }
            selectedRowFilter = activeFilter

            draftRows = parsed.shifts.map { shift ->
                val isMatchRow = activeFilter == null || shift.rowLabel == activeFilter
                val conflicts = OcrBatchImportMath.checkSingleDraftConflicts(
                    date = shift.date,
                    startMinuteOfDay = shift.startMinuteOfDay,
                    endMinuteOfDay = shift.endMinuteOfDay,
                    existingNearbyShifts = nearby,
                    jobsById = allJobsById
                )
                EditableOcrDraftRow(
                    id = shift.tempId,
                    selected = isMatchRow && conflicts.isEmpty(),
                    date = shift.date,
                    startMinuteOfDay = shift.startMinuteOfDay,
                    endMinuteOfDay = shift.endMinuteOfDay,
                    jobId = defaultJobId,
                    note = shift.suggestedNote,
                    rowLabel = shift.rowLabel,
                    conflicts = conflicts
                )
            }
        } catch (t: Throwable) {
            scanError = "Lỗi khi quét ảnh: ${t.message ?: "Không xác định"}"
        } finally {
            isScanning = false
            // Chỉ xóa ảnh chụp tạm từ Camera khi đã xoay đúng chiều?
            // Chú ý: Nếu người dùng cần bấm Xoay 90° trên ảnh Camera, ta giữ trong suốt phiên dialog và xóa sạch ở onDispose;
            // nếu là thao tác hủy hoặc lưu xong sẽ xóa tức thì trong onDispose.
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(WorkPaySpacing.md),
                verticalArrangement = Arrangement.spacedBy(WorkPaySpacing.sm)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Quét ảnh lịch tự xếp ca",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    TextButton(onClick = onDismiss) {
                        Text("Đóng")
                    }
                }

                if (activeImageUri == null) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Surface(
                            shape = WorkPayShapes.card,
                            color = MaterialTheme.colorScheme.surface,
                            border = WorkPayBorders.subtleCardBorder(),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(WorkPaySpacing.lg),
                                verticalArrangement = Arrangement.spacedBy(WorkPaySpacing.sm)
                            ) {
                                Text(
                                    text = "Chụp hoặc chọn ảnh lịch làm việc và thời khóa biểu",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Quá trình nhận diện chạy 100% offline trên máy, hỗ trợ cả bảng phân ca nhiều nhân viên và thời khóa biểu trường học.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(WorkPaySpacing.xs))

                                Button(
                                    onClick = {
                                        if (MediaGalleryPermissionHelper.hasCameraPermission(context)) {
                                            launchCameraCapture()
                                        } else {
                                            permissionRationale = OcrPermissionRationale.CAMERA
                                        }
                                    },
                                    shape = WorkPayShapes.button,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(WorkPaySpacing.primaryButtonHeight)
                                ) {
                                    Icon(WorkPayIcons.Camera, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Chụp ảnh lịch (Camera)", maxLines = 1)
                                }

                                OutlinedButton(
                                    onClick = {
                                        if (MediaGalleryPermissionHelper.hasUsablePhotoAccess(context)) {
                                            pickGalleryLauncher.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                            )
                                        } else {
                                            permissionRationale = OcrPermissionRationale.GALLERY
                                        }
                                    },
                                    shape = WorkPayShapes.button,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(WorkPaySpacing.primaryButtonHeight)
                                ) {
                                    Icon(WorkPayIcons.Gallery, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Tải ảnh từ Bộ sưu tầm", maxLines = 1)
                                }

                                deniedSettingsNotice?.let { notice ->
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                                    Text(
                                        text = notice,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                    TextButton(
                                        onClick = { MediaGalleryPermissionHelper.openAppPermissionSettings(context) }
                                    ) {
                                        Text("Mở Cài đặt quyền ứng dụng →")
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // Thanh xem trước ảnh, xoay 90 độ và chọn tuần gốc
                    Surface(
                        shape = WorkPayShapes.card,
                        color = MaterialTheme.colorScheme.surface,
                        border = WorkPayBorders.subtleCardBorder(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(WorkPaySpacing.sm),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(WorkPaySpacing.sm)
                        ) {
                            val bmp = previewBitmap
                            if (bmp != null) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "Ảnh lịch đang quét",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(width = 72.dp, height = 88.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(width = 72.dp, height = 88.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isScanning) CircularProgressIndicator(modifier = Modifier.size(22.dp))
                                }
                            }

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = when {
                                            isScanning -> "Đang đọc chữ trên ảnh..."
                                            looksLikeSchool -> "Nhận diện: Lịch học (${draftRows.size} ca)"
                                            usedGridMode -> "Nhận diện: Bảng ca (${draftRows.size} ca)"
                                            else -> "Nhận diện: Danh sách (${draftRows.size} ca)"
                                        },
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    OutlinedButton(
                                        enabled = !isScanning,
                                        onClick = { rotationDegrees = (rotationDegrees + 90) % 360 }
                                    ) {
                                        Icon(WorkPayIcons.RotateRight, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Xoay 90°", maxLines = 1)
                                    }
                                }

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("Tuần gốc:", style = MaterialTheme.typography.bodySmall)
                                    IconButton(
                                        onClick = { anchorMonday = anchorMonday.minusWeeks(1) },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(WorkPayIcons.ChevronLeft, contentDescription = "Tuần trước", modifier = Modifier.size(18.dp))
                                    }
                                    Text(
                                        text = "${anchorMonday.format(shortDateFmt)} – ${anchorMonday.plusDays(6).format(shortDateFmt)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1
                                    )
                                    IconButton(
                                        onClick = { anchorMonday = anchorMonday.plusWeeks(1) },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(WorkPayIcons.ChevronRight, contentDescription = "Tuần sau", modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }

                    // Nếu ảnh bảng có nhiều nhân viên (VD: Khang, Hế Mì), cho chọn nhanh 1 chạm
                    if (detectedRowLabels.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "Lọc nhanh theo dòng tên nhân viên phát hiện được:",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(WorkPaySpacing.xs),
                                verticalArrangement = Arrangement.spacedBy(WorkPaySpacing.xxs)
                            ) {
                                FilterChip(
                                    selected = selectedRowFilter == null,
                                    onClick = {
                                        selectedRowFilter = null
                                        draftRows = draftRows.map { it.copy(selected = it.conflicts.isEmpty()) }
                                    },
                                    label = { Text("Tất cả (${draftRows.size})", maxLines = 1) }
                                )
                                detectedRowLabels.forEach { label ->
                                    val count = draftRows.count { it.rowLabel == label }
                                    FilterChip(
                                        selected = selectedRowFilter == label,
                                        onClick = {
                                            selectedRowFilter = label
                                            draftRows = draftRows.map { row ->
                                                row.copy(selected = row.rowLabel == label && row.conflicts.isEmpty())
                                            }
                                        },
                                        label = { Text("$label ($count)", maxLines = 1) }
                                    )
                                }
                            }
                        }
                    }

                    scanError?.let { err ->
                        Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                    }

                    // Danh sách ca đã nhận diện để rà soát / chỉnh sửa trước khi lưu
                    val visibleRows = remember(draftRows, selectedRowFilter) {
                        if (selectedRowFilter == null) draftRows
                        else draftRows.filter { it.rowLabel == selectedRowFilter }
                    }

                    if (!isScanning && draftRows.isEmpty() && scanError == null) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(WorkPaySpacing.xs)
                            ) {
                                Text(
                                    text = "Chưa tìm thấy khung giờ nào trên ảnh này.",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = "Thử bấm \"Xoay 90°\" nếu ảnh bị chụp ngang, hoặc chọn ảnh rõ nét hơn.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(WorkPaySpacing.xs)
                        ) {
                            itemsIndexed(visibleRows, key = { _, item -> item.id }) { _, row ->
                                OcrDraftShiftCard(
                                    row = row,
                                    availableJobs = availableJobs,
                                    onToggleSelected = { isChecked ->
                                        draftRows = draftRows.map {
                                            if (it.id == row.id) it.copy(selected = isChecked) else it
                                        }
                                    },
                                    onShiftDateByDays = { delta ->
                                        val nextDate = row.date.plusDays(delta.toLong())
                                        val nextConflicts = OcrBatchImportMath.checkSingleDraftConflicts(
                                            date = nextDate,
                                            startMinuteOfDay = row.startMinuteOfDay,
                                            endMinuteOfDay = row.endMinuteOfDay,
                                            existingNearbyShifts = existingDbShifts,
                                            jobsById = allJobsById
                                        )
                                        draftRows = draftRows.map {
                                            if (it.id == row.id) it.copy(date = nextDate, conflicts = nextConflicts) else it
                                        }
                                    },
                                    onClickStartTime = { editingTimeTarget = row.id to TimeEditSide.START },
                                    onClickEndTime = { editingTimeTarget = row.id to TimeEditSide.END },
                                    onSelectJob = { newJobId ->
                                        draftRows = draftRows.map {
                                            if (it.id == row.id) it.copy(jobId = newJobId) else it
                                        }
                                    },
                                    onNoteChange = { newNote ->
                                        draftRows = draftRows.map {
                                            if (it.id == row.id) it.copy(note = newNote) else it
                                        }
                                    }
                                )
                            }
                        }
                    }

                    // Hàng lặp lại số tuần + nút Lưu hàng loạt
                    val selectedDrafts = remember(draftRows) { draftRows.filter { it.selected } }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Lặp thêm các tuần sau:", style = MaterialTheme.typography.bodyMedium)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { repeatWeeks = (repeatWeeks - 1).coerceAtLeast(1) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(WorkPayIcons.ChevronLeft, contentDescription = "Giảm tuần")
                            }
                            Text(
                                text = "$repeatWeeks tuần",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            IconButton(
                                onClick = { repeatWeeks = (repeatWeeks + 1).coerceAtMost(12) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(WorkPayIcons.ChevronRight, contentDescription = "Tăng tuần")
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(WorkPaySpacing.xs)
                    ) {
                        OutlinedButton(
                            onClick = {
                                if (isTemporaryCameraFile) {
                                    MediaGalleryPermissionHelper.cleanupOcrCaptureFiles(context)
                                }
                                activeImageUri = null
                                previewBitmap = null
                                draftRows = emptyList()
                                detectedRowLabels = emptyList()
                                selectedRowFilter = null
                            },
                            shape = WorkPayShapes.button,
                            modifier = Modifier
                                .weight(1f)
                                .height(WorkPaySpacing.primaryButtonHeight)
                        ) {
                            Text("Đổi ảnh", maxLines = 1)
                        }

                        Button(
                            enabled = !isScanning && selectedDrafts.isNotEmpty(),
                            onClick = {
                                val draftsToSave = selectedDrafts.map {
                                    OcrImportDraftItem(
                                        date = it.date,
                                        startMinuteOfDay = it.startMinuteOfDay,
                                        endMinuteOfDay = it.endMinuteOfDay,
                                        jobId = it.jobId,
                                        note = it.note
                                    )
                                }
                                if (isTemporaryCameraFile) {
                                    MediaGalleryPermissionHelper.cleanupOcrCaptureFiles(context)
                                }
                                onImportConfirmed(draftsToSave, repeatWeeks)
                            },
                            shape = WorkPayShapes.button,
                            modifier = Modifier
                                .weight(1.7f)
                                .height(WorkPaySpacing.primaryButtonHeight)
                        ) {
                            val totalSaving = selectedDrafts.size * repeatWeeks
                            Text(
                                text = "Lưu $totalSaving ca vào lịch",
                                maxLines = 1,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }

    permissionRationale?.let { rationale ->
        val isCam = rationale == OcrPermissionRationale.CAMERA
        AlertDialog(
            onDismissRequest = { permissionRationale = null },
            title = {
                Text(if (isCam) "Xin phép sử dụng Camera" else "Xin phép truy cập Bộ sưu tầm ảnh")
            },
            text = {
                Text(
                    if (isCam) {
                        "WorkPay Offline chỉ dùng Camera để chụp bảng lịch làm hoặc lịch học ngay trên máy, xử lý offline và tự xóa ảnh chụp tạm sau khi quét."
                    } else {
                        "WorkPay Offline chỉ đọc tấm ảnh lịch bạn chọn từ Bộ sưu tầm ngay trên máy, hoàn toàn không dùng Internet."
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        permissionRationale = null
                        if (isCam) {
                            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                        } else {
                            galleryPermissionLauncher.launch(
                                MediaGalleryPermissionHelper.requiredPhotoPermissionsForSdk().toTypedArray()
                            )
                        }
                    }
                ) {
                    Text(if (isCam) "Cho phép Camera" else "Cho phép chọn ảnh")
                }
            },
            dismissButton = {
                TextButton(onClick = { permissionRationale = null }) {
                    Text("Để sau")
                }
            }
        )
    }

    editingTimeTarget?.let { (rowId, side) ->
        val targetRow = draftRows.firstOrNull { it.id == rowId }
        if (targetRow != null) {
            TimePicker3In1Dialog(
                title = if (side == TimeEditSide.START) "Sửa giờ vào" else "Sửa giờ ra",
                initialMinuteOfDay = if (side == TimeEditSide.START) targetRow.startMinuteOfDay else targetRow.endMinuteOfDay % 1440,
                onConfirm = { picked ->
                    val newStart = if (side == TimeEditSide.START) picked else targetRow.startMinuteOfDay
                    val newEnd = if (side == TimeEditSide.END) {
                        if (picked <= newStart) picked + 1440 else picked
                    } else {
                        if (targetRow.endMinuteOfDay <= newStart) targetRow.endMinuteOfDay + 1440 else targetRow.endMinuteOfDay
                    }
                    val nextConflicts = OcrBatchImportMath.checkSingleDraftConflicts(
                        date = targetRow.date,
                        startMinuteOfDay = newStart,
                        endMinuteOfDay = newEnd,
                        existingNearbyShifts = existingDbShifts,
                        jobsById = allJobsById
                    )
                    draftRows = draftRows.map {
                        if (it.id == rowId) {
                            it.copy(
                                startMinuteOfDay = newStart,
                                endMinuteOfDay = newEnd,
                                conflicts = nextConflicts
                            )
                        } else {
                            it
                        }
                    }
                    editingTimeTarget = null
                },
                onDismiss = { editingTimeTarget = null }
            )
        }
    }
}

@Composable
private fun OcrDraftShiftCard(
    row: EditableOcrDraftRow,
    availableJobs: List<Job>,
    onToggleSelected: (Boolean) -> Unit,
    onShiftDateByDays: (Int) -> Unit,
    onClickStartTime: () -> Unit,
    onClickEndTime: () -> Unit,
    onSelectJob: (Long) -> Unit,
    onNoteChange: (String) -> Unit
) {
    var jobMenuExpanded by remember { mutableStateOf(false) }
    val selectedJob = availableJobs.firstOrNull { it.id == row.jobId }

    Surface(
        shape = WorkPayShapes.card,
        color = if (row.selected) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        border = WorkPayBorders.subtleCardBorder(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(WorkPaySpacing.sm),
            verticalArrangement = Arrangement.spacedBy(WorkPaySpacing.xxs)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(checked = row.selected, onCheckedChange = onToggleSelected)

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        IconButton(
                            onClick = { onShiftDateByDays(-1) },
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(WorkPayIcons.ChevronLeft, contentDescription = "Lùi 1 ngày", modifier = Modifier.size(16.dp))
                        }
                        Text(
                            text = Formatters.formatVietnameseDate(row.date.toString()),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                        IconButton(
                            onClick = { onShiftDateByDays(1) },
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(WorkPayIcons.ChevronRight, contentDescription = "Tăng 1 ngày", modifier = Modifier.size(16.dp))
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            shape = WorkPayShapes.badge,
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                            modifier = Modifier
                                .clip(WorkPayShapes.badge)
                                .clickable(onClick = onClickStartTime)
                        ) {
                            Text(
                                text = Formatters.formatMinuteOfDay(row.startMinuteOfDay),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                        Text("→", style = MaterialTheme.typography.labelMedium)
                        Surface(
                            shape = WorkPayShapes.badge,
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                            modifier = Modifier
                                .clip(WorkPayShapes.badge)
                                .clickable(onClick = onClickEndTime)
                        ) {
                            Text(
                                text = Formatters.formatMinuteOfDay(row.endMinuteOfDay),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                        if (!row.rowLabel.isNullOrBlank()) {
                            Text(
                                text = "• ${row.rowLabel}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                }

                Box {
                    FilterChip(
                        selected = true,
                        onClick = { jobMenuExpanded = true },
                        label = {
                            Text(
                                text = selectedJob?.name ?: "Chọn mục",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    )
                    DropdownMenu(
                        expanded = jobMenuExpanded,
                        onDismissRequest = { jobMenuExpanded = false }
                    ) {
                        availableJobs.forEach { job ->
                            DropdownMenuItem(
                                text = { Text(job.name) },
                                onClick = {
                                    onSelectJob(job.id)
                                    jobMenuExpanded = false
                                }
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                value = row.note,
                onValueChange = onNoteChange,
                label = { Text("Ghi chú / Môn học / Phòng") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            if (row.conflicts.isNotEmpty()) {
                val c = row.conflicts.first()
                Text(
                    text = "Trùng lịch với ${c.conflictingJobName} (${
                        Formatters.formatTimeRange(c.conflictingShift.startMinuteOfDay, c.conflictingShift.endMinuteOfDay)
                    })",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}
