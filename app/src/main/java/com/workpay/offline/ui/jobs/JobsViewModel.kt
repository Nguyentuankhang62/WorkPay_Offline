package com.workpay.offline.ui.jobs

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.workpay.offline.data.backup.BackupPayload
import com.workpay.offline.data.backup.BackupSerializer
import com.workpay.offline.data.backup.CsvExporter
import com.workpay.offline.data.prefs.UserPreferencesRepository
import com.workpay.offline.data.repository.WorkPayRepository
import com.workpay.offline.domain.logic.SafeguardRules
import com.workpay.offline.domain.model.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.YearMonth

data class JobsUiState(
    val activePaidJobs: List<Job> = emptyList(),
    val activeUnpaidBlocks: List<Job> = emptyList(),
    val inactiveJobs: List<Job> = emptyList(),
    val biometricEnabled: Boolean = false,
    val lockscreenScheduleEnabled: Boolean = false,
    val pendingRestorePayload: BackupPayload? = null,
    val statusMessage: String? = null
)

/**
 * ViewModel cho Tab 4: Quản lý không giới hạn Công việc tính lương, Lịch học/cá nhân không lương,
 * cài đặt khóa sinh trắc học, lịch màn hình khóa và sao lưu/khôi phục JSON & CSV qua SAF.
 */
class JobsViewModel(
    private val repository: WorkPayRepository,
    private val prefs: UserPreferencesRepository
) : ViewModel() {

    private val statusMessageFlow = MutableStateFlow<String?>(null)
    private val pendingRestoreFlow = MutableStateFlow<BackupPayload?>(null)

    val uiState: StateFlow<JobsUiState> = combine(
        repository.observeAllJobs(),
        prefs.biometricPayrollEnabledFlow,
        prefs.lockscreenScheduleEnabledFlow,
        pendingRestoreFlow,
        statusMessageFlow
    ) { allJobs, biometricEnabled, lockscreenEnabled, pendingRestore, message ->
        JobsUiState(
            activePaidJobs = allJobs.filter { it.isActive && it.isPaid },
            activeUnpaidBlocks = allJobs.filter { it.isActive && !it.isPaid },
            inactiveJobs = allJobs.filter { !it.isActive },
            biometricEnabled = biometricEnabled,
            lockscreenScheduleEnabled = lockscreenEnabled,
            pendingRestorePayload = pendingRestore,
            statusMessage = message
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
        isActive: Boolean = true
    ) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            repository.saveJob(
                Job(
                    id = id,
                    name = trimmed,
                    hourlyRate = if (isPaid) hourlyRate.coerceAtLeast(0L) else 0L,
                    colorHex = colorHex,
                    isPaid = isPaid,
                    isActive = isActive
                )
            )
            statusMessageFlow.value = if (id == 0L) "Đã thêm \"$trimmed\"" else "Đã cập nhật \"$trimmed\""
        }
    }

    fun toggleJobActive(job: Job) {
        viewModelScope.launch {
            val nextActive = !job.isActive
            repository.setJobActive(job.id, nextActive)
            statusMessageFlow.value = if (nextActive) {
                "Đã kích hoạt lại \"${job.name}\""
            } else {
                "Đã tạm ẩn \"${job.name}\" (vẫn giữ nguyên lịch sử lương)"
            }
        }
    }

    fun tryDeleteJob(job: Job) {
        viewModelScope.launch {
            val activeShift = prefs.activeShiftFlow.first()
            if (!SafeguardRules.canHardDeleteJob(job.id, 0, 0, activeShift)) {
                statusMessageFlow.value = "Không thể xóa \"${job.name}\" khi đang bấm giờ làm việc cho mục này!"
                return@launch
            }
            val deleted = repository.deleteJobIfUnused(job.id)
            statusMessageFlow.value = if (deleted) {
                "Đã xóa \"${job.name}\""
            } else {
                "\"${job.name}\" đã có dữ liệu ca/lương nên không thể xóa hẳn — hãy dùng nút Ẩn để bảo toàn lịch sử."
            }
        }
    }

    fun setBiometricPayrollEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setBiometricPayrollEnabled(enabled)
            statusMessageFlow.value = if (enabled) {
                "Đã bật khóa sinh trắc học cho Bảng lương."
            } else {
                "Đã tắt khóa sinh trắc học Bảng lương."
            }
        }
    }

    fun setLockscreenScheduleEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setLockscreenScheduleEnabled(enabled)
            statusMessageFlow.value = if (enabled) {
                "Đã bật hiển thị lịch hôm nay trên màn hình khóa (ẩn số liệu lương)."
            } else {
                "Đã tắt hiển thị lịch trên màn hình khóa."
            }
        }
    }

    suspend fun buildBackupJson(): String {
        val (jobs, shifts, adjustments) = repository.exportAllSnapshot()
        return BackupSerializer.serialize(
            BackupPayload(
                schemaVersion = BackupSerializer.CURRENT_SCHEMA_VERSION,
                exportedAtEpochMillis = System.currentTimeMillis(),
                jobs = jobs,
                shifts = shifts,
                monthlyAdjustments = adjustments
            )
        )
    }

    fun parseAndStageRestoreJson(rawJson: String) {
        runCatching { BackupSerializer.deserialize(rawJson) }
            .onSuccess { payload ->
                pendingRestoreFlow.value = payload
            }
            .onFailure { err ->
                statusMessageFlow.value = "File sao lưu không hợp lệ: ${err.message}"
            }
    }

    fun cancelPendingRestore() {
        pendingRestoreFlow.value = null
    }

    fun confirmRestore() {
        val payload = pendingRestoreFlow.value ?: return
        viewModelScope.launch {
            runCatching {
                prefs.clearActiveShift()
                repository.restoreAllSnapshot(
                    jobs = payload.jobs,
                    shifts = payload.shifts,
                    adjustments = payload.monthlyAdjustments
                )
            }.onSuccess {
                pendingRestoreFlow.value = null
                statusMessageFlow.value = "Khôi phục thành công ${payload.jobs.size} mục và ${payload.shifts.size} ca!"
            }.onFailure { err ->
                pendingRestoreFlow.value = null
                statusMessageFlow.value = "Lỗi khi khôi phục dữ liệu: ${err.message}"
            }
        }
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
        statusMessageFlow.value = message
    }

    fun clearStatusMessage() {
        statusMessageFlow.value = null
    }
}
