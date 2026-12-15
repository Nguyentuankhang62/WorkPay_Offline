package com.workpay.offline.ui.jobs

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.workpay.offline.data.backup.BackupPayload
import com.workpay.offline.data.backup.BackupSerializer
import com.workpay.offline.data.backup.CsvExporter
import com.workpay.offline.data.backup.ExcelXlsxExporter
import com.workpay.offline.data.prefs.UserPreferencesRepository
import com.workpay.offline.data.repository.WorkPayRepository
import com.workpay.offline.domain.logic.ShiftAlarmCalculator
import com.workpay.offline.domain.logic.WeekWidgetDayColumn
import com.workpay.offline.domain.model.AppAppearanceConfig
import com.workpay.offline.domain.model.AppColorPreset
import com.workpay.offline.domain.model.AppIconStyle
import com.workpay.offline.domain.model.AppThemeMode
import com.workpay.offline.domain.model.Job
import com.workpay.offline.domain.model.ShiftTemplate
import com.workpay.offline.domain.model.WidgetBgColor
import com.workpay.offline.notification.LockscreenWallpaperRenderer
import com.workpay.offline.ui.common.UiBannerState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth

data class PendingWallpaperEditState(
    val imageUri: Uri,
    val previewBitmap: Bitmap,
    val weekColumns: List<WeekWidgetDayColumn>,
    val isApplying: Boolean = false
)

data class JobsUiState(
    val activePaidJobs: List<Job> = emptyList(),
    val activePersonalItems: List<Job> = emptyList(),
    val inactiveJobs: List<Job> = emptyList(),
    val templatesByJobId: Map<Long, List<ShiftTemplate>> = emptyMap(),
    val biometricEnabled: Boolean = false,
    val lockscreenScheduleEnabled: Boolean = false,
    val appearance: AppAppearanceConfig = AppAppearanceConfig(),
    val pendingRestorePayload: BackupPayload? = null,
    val statusBanner: UiBannerState? = null,
    val pendingWallpaperEdit: PendingWallpaperEditState? = null
)

/**
 * ViewModel cho Tab 4: Quản lý Công việc (kèm phụ cấp ca tự động & Ca mẫu), Lịch học & cá nhân,
 * khóa sinh trắc học, lịch màn hình khóa và sao lưu JSON/CSV qua SAF.
 */
class JobsViewModel(
    private val repository: WorkPayRepository,
    private val prefs: UserPreferencesRepository
) : ViewModel() {

    private val statusBannerFlow = MutableStateFlow<UiBannerState?>(null)
    private val pendingRestoreFlow = MutableStateFlow<BackupPayload?>(null)
    private val pendingWallpaperEditFlow = MutableStateFlow<PendingWallpaperEditState?>(null)

    val uiState: StateFlow<JobsUiState> = combine(
        repository.observeAllJobs(),
        repository.observeAllTemplates(),
        prefs.biometricPayrollEnabledFlow,
        combine(prefs.lockscreenScheduleEnabledFlow, prefs.appearanceConfigFlow) { l, a -> l to a },
        combine(pendingRestoreFlow, statusBannerFlow, pendingWallpaperEditFlow) { a, b, c -> Triple(a, b, c) }
    ) { allJobs, templates, biometricEnabled, (lockscreenEnabled, appearance), (pendingRestore, banner, wallpaperEdit) ->
        JobsUiState(
            activePaidJobs = allJobs.filter { it.isActive && it.isPaid },
            activePersonalItems = allJobs.filter { it.isActive && !it.isPaid },
            inactiveJobs = allJobs.filter { !it.isActive },
            templatesByJobId = templates.groupBy { it.jobId },
            biometricEnabled = biometricEnabled,
            lockscreenScheduleEnabled = lockscreenEnabled,
            appearance = appearance,
            pendingRestorePayload = pendingRestore,
            statusBanner = banner,
            pendingWallpaperEdit = wallpaperEdit
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = JobsUiState()
    )

    fun saveJob(
        id: Long,
        name: String,
        hourlyRate: Long,
        colorHex: String,
        isPaid: Boolean,
        allowanceAmount: Long = 0L,
        allowanceStartMinute: Int = 300,
        allowanceEndMinute: Int = 720,
        defaultAlarmLeadMinutes: Int? = null,
        isActive: Boolean = true
    ) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val prevAlarmLead = uiState.value.activePaidJobs
                .plus(uiState.value.activePersonalItems)
                .plus(uiState.value.inactiveJobs)
                .firstOrNull { it.id == id }
                ?.defaultAlarmLeadMinutes
            repository.saveJob(
                Job(
                    id = id,
                    name = trimmed,
                    hourlyRate = if (isPaid) hourlyRate.coerceAtLeast(0L) else 0L,
                    colorHex = colorHex,
                    isPaid = isPaid,
                    isActive = isActive,
                    allowanceAmount = if (isPaid) allowanceAmount.coerceAtLeast(0L) else 0L,
                    allowanceStartMinute = allowanceStartMinute,
                    allowanceEndMinute = allowanceEndMinute,
                    defaultAlarmLeadMinutes = defaultAlarmLeadMinutes
                )
            )
            val notice = ShiftAlarmCalculator.buildJobSavedNotice(
                jobName = trimmed,
                isNewJob = id == 0L,
                prevAlarmLead = prevAlarmLead,
                newAlarmLead = defaultAlarmLeadMinutes
            )
            statusBannerFlow.value = UiBannerState(
                message = notice.message,
                showOpenClockAction = notice.suggestOpenClock
            )
        }
    }

    fun saveShiftTemplate(template: ShiftTemplate) {
        viewModelScope.launch {
            repository.saveShiftTemplate(template)
            statusBannerFlow.value = UiBannerState("Đã lưu ca mẫu \"${template.name}\"")
        }
    }

    fun deleteShiftTemplate(templateId: Long) {
        viewModelScope.launch {
            repository.deleteShiftTemplate(templateId)
        }
    }

    fun toggleJobActive(job: Job) {
        viewModelScope.launch {
            val nextActive = !job.isActive
            repository.setJobActive(job.id, nextActive)
            statusBannerFlow.value = UiBannerState(
                if (nextActive) {
                    "Đã mở lại \"${job.name}\""
                } else {
                    "Đã tạm ẩn \"${job.name}\" (giữ nguyên lịch sử lương)"
                }
            )
        }
    }

    fun tryDeleteJob(job: Job) {
        viewModelScope.launch {
            val deleted = repository.deleteJobIfUnused(job.id)
            statusBannerFlow.value = UiBannerState(
                if (deleted) {
                    "Đã xóa \"${job.name}\""
                } else {
                    "\"${job.name}\" đã có ca lưu nên không xóa hẳn — hãy bấm Ẩn để giữ lịch sử lương."
                }
            )
        }
    }

    fun setBiometricPayrollEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setBiometricPayrollEnabled(enabled)
            statusBannerFlow.value = UiBannerState(
                if (enabled) {
                    "Đã bật khóa sinh trắc học cho Bảng lương."
                } else {
                    "Đã tắt khóa sinh trắc học Bảng lương."
                }
            )
        }
    }

    fun setLockscreenScheduleEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setLockscreenScheduleEnabled(enabled)
            statusBannerFlow.value = UiBannerState(
                if (enabled) {
                    "Đã bật ghim lịch hôm nay và ngày mai lên thanh thông báo."
                } else {
                    "Đã tắt lịch trên thanh thông báo."
                }
            )
        }
    }

    fun setThemeMode(mode: AppThemeMode) {
        viewModelScope.launch { prefs.setThemeMode(mode) }
    }

    fun setColorPreset(preset: AppColorPreset) {
        viewModelScope.launch { prefs.setColorPreset(preset) }
    }

    fun setIconStyle(style: AppIconStyle) {
        viewModelScope.launch { prefs.setIconStyle(style) }
    }

    fun setWidgetBgColor(color: WidgetBgColor) {
        viewModelScope.launch { prefs.setWidgetBgColor(color) }
    }

    fun setWidgetOpacityPercent(percent: Int) {
        viewModelScope.launch { prefs.setWidgetOpacityPercent(percent) }
    }

    fun openWallpaperEditor(context: Context, imageUri: Uri) {
        viewModelScope.launch {
            val loaded = runCatching {
                val preview = withContext(Dispatchers.IO) {
                    LockscreenWallpaperRenderer.decodePreviewBitmap(context, imageUri)
                } ?: error("Không thể đọc ảnh vừa chọn từ Bộ sưu tầm.")
                val columns = loadCurrentWeekColumns()
                PendingWallpaperEditState(
                    imageUri = imageUri,
                    previewBitmap = preview,
                    weekColumns = columns
                )
            }
            loaded.onSuccess { editorState ->
                pendingWallpaperEditFlow.value = editorState
            }.onFailure { err ->
                statusBannerFlow.value = UiBannerState("Không thể mở ảnh đã chọn: ${err.message}")
            }
        }
    }

    fun dismissWallpaperEditor() {
        pendingWallpaperEditFlow.value = null
    }

    fun confirmWallpaperEditor(context: Context, updatedAppearance: AppAppearanceConfig) {
        val current = pendingWallpaperEditFlow.value ?: return
        pendingWallpaperEditFlow.value = current.copy(isApplying = true)
        viewModelScope.launch {
            val result = runCatching {
                prefs.setWidgetBgColor(updatedAppearance.widgetBgColor)
                prefs.setWidgetOpacityPercent(updatedAppearance.widgetOpacityPercent)
                prefs.setLockscreenOverlayPlacement(
                    centerXRatio = updatedAppearance.lockscreenCardCenterXRatio,
                    topRatio = updatedAppearance.lockscreenCardTopRatio,
                    widthFraction = updatedAppearance.lockscreenCardWidthFraction
                )
                withContext(Dispatchers.IO) {
                    LockscreenWallpaperRenderer.applyWeekScheduleToLockscreenWallpaper(
                        context = context,
                        imageUri = current.imageUri,
                        columns = current.weekColumns,
                        appearance = updatedAppearance
                    )
                }
            }
            pendingWallpaperEditFlow.value = null
            statusBannerFlow.value = UiBannerState(
                result.fold(
                    onSuccess = { "Đã đặt ảnh nền Màn hình khóa kèm khung lịch tuần theo đúng vị trí bạn vừa căn!" },
                    onFailure = { "Không thể đặt ảnh nền khóa: ${it.message}" }
                )
            )
        }
    }

    private suspend fun loadCurrentWeekColumns(): List<WeekWidgetDayColumn> {
        val today = LocalDate.now()
        val monday = today.minusDays((today.dayOfWeek.value - 1).toLong())
        val sunday = monday.plusDays(6)
        val jobs = repository.getAllJobsOnce()
        val shifts = repository.getShiftsInRangeOnce(monday.toString(), sunday.toString())
        return LockscreenWallpaperRenderer.buildColumnsForToday(shifts, jobs)
    }

    fun applyWeekScheduleToLockscreenWallpaper(context: Context, imageUri: Uri) {
        viewModelScope.launch {
            val result = runCatching {
                val columns = loadCurrentWeekColumns()
                val appearance = uiState.value.appearance
                withContext(Dispatchers.IO) {
                    LockscreenWallpaperRenderer.applyWeekScheduleToLockscreenWallpaper(
                        context = context,
                        imageUri = imageUri,
                        columns = columns,
                        appearance = appearance
                    )
                }
            }
            statusBannerFlow.value = UiBannerState(
                result.fold(
                    onSuccess = { "Đã đặt ảnh nền màn hình khóa kèm khung lịch tuần thành công! Hãy khóa màn hình để xem ngay." },
                    onFailure = { "Không thể đặt ảnh nền khóa: ${it.message}" }
                )
            )
        }
    }

    suspend fun buildBackupJson(): String {
        val payload = repository.exportBackupPayload()
        return BackupSerializer.serialize(payload)
    }

    fun parseAndStageRestoreJson(rawJson: String) {
        runCatching { BackupSerializer.deserialize(rawJson) }
            .onSuccess { payload -> pendingRestoreFlow.value = payload }
            .onFailure { err -> statusBannerFlow.value = UiBannerState("File sao lưu không hợp lệ: ${err.message}") }
    }

    fun cancelPendingRestore() {
        pendingRestoreFlow.value = null
    }

    fun confirmRestore() {
        val payload = pendingRestoreFlow.value ?: return
        viewModelScope.launch {
            runCatching {
                prefs.clearActiveShift()
                repository.restoreBackupPayload(payload)
            }.onSuccess {
                pendingRestoreFlow.value = null
                statusBannerFlow.value = UiBannerState("Khôi phục thành công ${payload.jobs.size} mục và ${payload.shifts.size} ca!")
            }.onFailure { err ->
                pendingRestoreFlow.value = null
                statusBannerFlow.value = UiBannerState("Lỗi khi khôi phục dữ liệu: ${err.message}")
            }
        }
    }

    suspend fun buildMonthlyExcelBytes(yearMonth: YearMonth): ByteArray {
        val ymStr = yearMonth.toString()
        val jobs = repository.getAllJobsOnce()
        val shifts = repository.getShiftsInRangeOnce(
            startDate = yearMonth.atDay(1).toString(),
            endDate = yearMonth.atEndOfMonth().toString()
        )
        val adjustments = repository.getAdjustmentsForMonthOnce(ymStr)
        val templates = repository.getAllTemplatesOnce()
        return ExcelXlsxExporter.generateMonthlyWorkbookBytes(
            yearMonth = ymStr,
            jobs = jobs,
            shifts = shifts,
            adjustments = adjustments,
            shiftTemplates = templates
        )
    }

    suspend fun buildMonthlyCsv(yearMonth: YearMonth): String {
        val ymStr = yearMonth.toString()
        val jobs = repository.getAllJobsOnce()
        val shifts = repository.getShiftsInRangeOnce(
            startDate = yearMonth.atDay(1).toString(),
            endDate = yearMonth.atEndOfMonth().toString()
        )
        val adjustments = repository.getAdjustmentsForMonthOnce(ymStr)
        return CsvExporter.generateMonthlyCsv(
            yearMonth = ymStr,
            jobs = jobs,
            shifts = shifts,
            adjustments = adjustments
        )
    }

    fun postStatusMessage(message: String) {
        statusBannerFlow.value = UiBannerState(message)
    }

    fun clearStatusMessage() {
        statusBannerFlow.value = null
    }
}
