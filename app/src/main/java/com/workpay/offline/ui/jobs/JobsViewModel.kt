package com.workpay.offline.ui.jobs

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.workpay.offline.data.prefs.UserPreferencesRepository
import com.workpay.offline.data.repository.WorkPayRepository
import com.workpay.offline.domain.model.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class JobsUiState(
    val activePaidJobs: List<Job> = emptyList(),
    val activeUnpaidBlocks: List<Job> = emptyList(),
    val inactiveJobs: List<Job> = emptyList(),
    val biometricEnabled: Boolean = false,
    val statusMessage: String? = null
)

/**
 * ViewModel cho Tab 4: Quản lý không giới hạn Công việc tính lương, Lịch học/cá nhân không lương và cài đặt.
 */
class JobsViewModel(
    private val repository: WorkPayRepository,
    private val prefs: UserPreferencesRepository
) : ViewModel() {

    private val statusMessageFlow = MutableStateFlow<String?>(null)

    val uiState: StateFlow<JobsUiState> = combine(
        repository.observeAllJobs(),
        prefs.biometricPayrollEnabledFlow,
        statusMessageFlow
    ) { allJobs, biometricEnabled, message ->
        JobsUiState(
            activePaidJobs = allJobs.filter { it.isActive && it.isPaid },
            activeUnpaidBlocks = allJobs.filter { it.isActive && !it.isPaid },
            inactiveJobs = allJobs.filter { !it.isActive },
            biometricEnabled = biometricEnabled,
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
            val deleted = repository.deleteJobIfUnused(job.id)
            statusMessageFlow.value = if (deleted) {
                "Đã xóa \"${job.name}\""
            } else {
                "\"${job.name}\" đã có dữ liệu ca/lương nên không thể xóa hẳn — hãy dùng nút Ngừng hoạt động để bảo toàn lịch sử."
            }
        }
    }

    fun setBiometricPayrollEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setBiometricPayrollEnabled(enabled)
        }
    }

    fun clearStatusMessage() {
        statusMessageFlow.value = null
    }
}
