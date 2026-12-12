package com.workpay.offline.ui.tracker

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.workpay.offline.data.prefs.UserPreferencesRepository
import com.workpay.offline.data.repository.WorkPayRepository
import com.workpay.offline.domain.logic.PayrollCalculator
import com.workpay.offline.domain.logic.SafeguardRules
import com.workpay.offline.domain.model.Job
import com.workpay.offline.domain.model.Shift
import com.workpay.offline.domain.model.ShiftConflict
import com.workpay.offline.domain.model.ShiftStatus
import com.workpay.offline.domain.model.ShiftTemplate
import com.workpay.offline.ui.common.Formatters
import com.workpay.offline.ui.common.ShiftEditorMode
import com.workpay.offline.ui.common.ShiftEditorSubmission
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

data class TodaySheetRequest(
    val mode: ShiftEditorMode,
    val shift: Shift? = null
)

data class TimeTrackerUiState(
    val todayDate: String = LocalDate.now().toString(),
    val activePaidJobs: List<Job> = emptyList(),
    val allJobsById: Map<Long, Job> = emptyMap(),
    val shiftTemplates: List<ShiftTemplate> = emptyList(),
    val todayAllShifts: List<Shift> = emptyList(),
    val todayEarnedTotal: Long = 0L,
    val todayCompletedPaidCount: Int = 0,
    val todayTotalPaidCount: Int = 0,
    val todayWorkedMinutes: Int = 0,
    val lockscreenEnabled: Boolean = false,
    val sheetRequest: TodaySheetRequest? = null,
    val bannerMessage: String? = null
)

/**
 * ViewModel cho Tab 1 "Hôm nay": Bỏ hoàn toàn đồng hồ đếm giây thừa, tập trung hiển thị lịch đã xếp trong ngày
 * để bấm "Chốt ca" 1 chạm (tự điền phụ cấp ca) hoặc thêm nhanh ca làm / ca bù.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TimeTrackerViewModel(
    private val repository: WorkPayRepository,
    private val prefs: UserPreferencesRepository
) : ViewModel() {

    private val currentDateFlow = MutableStateFlow(LocalDate.now().toString())
    private val sheetRequestFlow = MutableStateFlow<TodaySheetRequest?>(null)
    private val bannerMessageFlow = MutableStateFlow<String?>(null)

    private val todayShiftsFlow = currentDateFlow.flatMapLatest { today ->
        repository.observeShiftsInRange(today, today)
    }

    init {
        // Dọn sạch cờ phiên bấm giờ cũ nếu người dùng nâng cấp từ v1.0
        viewModelScope.launch { prefs.clearActiveShift() }
    }

    val uiState: StateFlow<TimeTrackerUiState> = combine(
        repository.observeAllJobs(),
        repository.observeAllTemplates(),
        todayShiftsFlow,
        prefs.lockscreenScheduleEnabledFlow,
        combine(sheetRequestFlow, bannerMessageFlow) { a, b -> a to b }
    ) { allJobs, templates, todayShifts, lockEnabled, (sheetReq, banner) ->
        val jobsById = allJobs.associateBy { it.id }
        val activePaidJobs = allJobs.filter { it.isActive && it.isPaid }
        val sortedToday = todayShifts.sortedBy { it.startMinuteOfDay }

        val paidToday = sortedToday.filter { jobsById[it.jobId]?.isPaid == true }
        val completedPaidToday = paidToday.filter { it.status == ShiftStatus.COMPLETED }

        TimeTrackerUiState(
            todayDate = currentDateFlow.value,
            activePaidJobs = activePaidJobs,
            allJobsById = jobsById,
            shiftTemplates = templates,
            todayAllShifts = sortedToday,
            todayEarnedTotal = completedPaidToday.sumOf { PayrollCalculator.calculateShiftPay(it) },
            todayCompletedPaidCount = completedPaidToday.size,
            todayTotalPaidCount = paidToday.size,
            todayWorkedMinutes = completedPaidToday.sumOf { it.durationMinutes },
            lockscreenEnabled = lockEnabled,
            sheetRequest = sheetReq,
            bannerMessage = banner
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = TimeTrackerUiState()
    )

    fun refreshTodayIfChanged() {
        val nowStr = LocalDate.now().toString()
        if (currentDateFlow.value != nowStr) {
            currentDateFlow.value = nowStr
        }
    }

    fun openCompletePlannedSheet(shift: Shift) {
        sheetRequestFlow.value = TodaySheetRequest(
            mode = ShiftEditorMode.COMPLETE_PLANNED,
            shift = shift
        )
    }

    fun openEditShiftSheet(shift: Shift) {
        sheetRequestFlow.value = TodaySheetRequest(
            mode = ShiftEditorMode.SCHEDULE_EDIT,
            shift = shift
        )
    }

    fun openQuickLogSheet() {
        refreshTodayIfChanged()
        sheetRequestFlow.value = TodaySheetRequest(mode = ShiftEditorMode.BACKFILL_COMPLETED)
    }

    fun dismissSheet() {
        sheetRequestFlow.value = null
    }

    suspend fun checkConflicts(
        date: String,
        startMinute: Int,
        endMinute: Int,
        excludeId: Long?
    ): List<ShiftConflict> {
        return repository.checkConflicts(date, startMinute, endMinute, excludeId)
    }

    fun saveShiftSubmission(submission: ShiftEditorSubmission) {
        viewModelScope.launch {
            val job = uiState.value.allJobsById[submission.jobId] ?: return@launch
            val conflicts = repository.checkConflicts(
                date = submission.date,
                startMinute = submission.startMinuteOfDay,
                endMinute = submission.endMinuteOfDay,
                excludeShiftId = submission.shiftId.takeIf { it > 0L }
            )
            if (!SafeguardRules.canPersistSingleShift(conflicts, allowPlannedOverride = false)) {
                bannerMessageFlow.value = "Không thể lưu: Trùng giờ với ${conflicts.first().conflictingJobName}!"
                return@launch
            }

            val existing = uiState.value.sheetRequest?.shift
            val rateSnapshot = when {
                !job.isPaid -> 0L
                existing != null && existing.status == ShiftStatus.COMPLETED && existing.jobId == job.id -> {
                    existing.hourlyRateSnapshot
                }
                else -> job.hourlyRate
            }

            val savedShift = Shift(
                id = submission.shiftId,
                jobId = job.id,
                date = submission.date,
                startMinuteOfDay = submission.startMinuteOfDay,
                endMinuteOfDay = submission.endMinuteOfDay,
                hourlyRateSnapshot = rateSnapshot,
                multiplier = submission.multiplier,
                bonusAmount = submission.bonusAmount,
                status = if (job.isPaid) submission.status else ShiftStatus.PLANNED,
                note = submission.note
            )
            repository.saveShift(savedShift)
            sheetRequestFlow.value = null
            bannerMessageFlow.value = if (job.isPaid && savedShift.status == ShiftStatus.COMPLETED) {
                "Đã chốt ca ${job.name} (+${Formatters.formatVnd(PayrollCalculator.calculateShiftPay(savedShift))})"
            } else {
                "Đã cập nhật lịch ${job.name}."
            }
        }
    }

    fun deleteShift(shiftId: Long) {
        viewModelScope.launch {
            repository.deleteShift(shiftId)
            sheetRequestFlow.value = null
            bannerMessageFlow.value = "Đã xóa lịch."
        }
    }

    fun saveShiftTemplate(template: ShiftTemplate) {
        viewModelScope.launch {
            repository.saveShiftTemplate(template)
            bannerMessageFlow.value = "Đã lưu nút ca mẫu \"${template.name}\""
        }
    }

    fun deleteShiftTemplate(templateId: Long) {
        viewModelScope.launch {
            repository.deleteShiftTemplate(templateId)
        }
    }

    fun setLockscreenScheduleEnabled(enabled: Boolean, feedbackMessage: String? = null) {
        viewModelScope.launch {
            prefs.setLockscreenScheduleEnabled(enabled)
            if (feedbackMessage != null) {
                bannerMessageFlow.value = feedbackMessage
            }
        }
    }

    fun postBanner(message: String) {
        bannerMessageFlow.value = message
    }

    fun clearBanner() {
        bannerMessageFlow.value = null
    }
}
