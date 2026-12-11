package com.workpay.offline.ui.tracker

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.workpay.offline.data.prefs.UserPreferencesRepository
import com.workpay.offline.data.repository.WorkPayRepository
import com.workpay.offline.domain.logic.PayrollCalculator
import com.workpay.offline.domain.logic.SafeguardRules
import com.workpay.offline.domain.logic.TimeTrackerMath
import com.workpay.offline.domain.model.ActiveShiftState
import com.workpay.offline.domain.model.ClockOutDraft
import com.workpay.offline.domain.model.Job
import com.workpay.offline.domain.model.Shift
import com.workpay.offline.domain.model.ShiftConflict
import com.workpay.offline.domain.model.ShiftStatus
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

data class TimeTrackerUiState(
    val todayDate: String = LocalDate.now().toString(),
    val activePaidJobs: List<Job> = emptyList(),
    val allJobsById: Map<Long, Job> = emptyMap(),
    val selectedJobId: Long = 0L,
    val activeShift: ActiveShiftState? = null,
    val activeJob: Job? = null,
    val todayCompletedShifts: List<Shift> = emptyList(),
    val todayPlannedPaidShifts: List<Shift> = emptyList(),
    val todayEarnedTotal: Long = 0L,
    val todayWorkedMinutes: Int = 0,
    val clockOutDraft: ClockOutDraft? = null,
    val showBackfillSheet: Boolean = false,
    val bannerMessage: String? = null
)

/**
 * ViewModel cho Tab 1: Bấm công bằng Timestamp Diffing (0% CPU & 0% pin khi tắt màn hình).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TimeTrackerViewModel(
    private val repository: WorkPayRepository,
    private val prefs: UserPreferencesRepository
) : ViewModel() {

    private val currentDateFlow = MutableStateFlow(LocalDate.now().toString())
    private val selectedJobIdFlow = MutableStateFlow(0L)
    private val clockOutDraftFlow = MutableStateFlow<ClockOutDraft?>(null)
    private val showBackfillFlow = MutableStateFlow(false)
    private val bannerMessageFlow = MutableStateFlow<String?>(null)

    private val todayShiftsFlow = currentDateFlow.flatMapLatest { today ->
        repository.observeShiftsInRange(today, today)
    }

    val uiState: StateFlow<TimeTrackerUiState> = combine(
        repository.observeAllJobs(),
        prefs.activeShiftFlow,
        todayShiftsFlow,
        selectedJobIdFlow,
        combine(clockOutDraftFlow, showBackfillFlow, bannerMessageFlow) { a, b, c -> Triple(a, b, c) }
    ) { allJobs, activeShift, todayShifts, chosenJobId, overlays ->
        val jobsById = allJobs.associateBy { it.id }
        val activePaidJobs = allJobs.filter { it.isActive && it.isPaid }

        val effectiveSelectedJobId = when {
            activeShift != null -> activeShift.jobId
            activePaidJobs.any { it.id == chosenJobId } -> chosenJobId
            else -> activePaidJobs.firstOrNull()?.id ?: 0L
        }

        val completedPaidToday = todayShifts.filter {
            it.status == ShiftStatus.COMPLETED && jobsById[it.jobId]?.isPaid == true
        }
        val plannedPaidToday = todayShifts.filter {
            it.status == ShiftStatus.PLANNED && jobsById[it.jobId]?.isPaid == true
        }

        TimeTrackerUiState(
            todayDate = currentDateFlow.value,
            activePaidJobs = activePaidJobs,
            allJobsById = jobsById,
            selectedJobId = effectiveSelectedJobId,
            activeShift = activeShift,
            activeJob = activeShift?.let { jobsById[it.jobId] },
            todayCompletedShifts = completedPaidToday,
            todayPlannedPaidShifts = plannedPaidToday,
            todayEarnedTotal = completedPaidToday.sumOf { PayrollCalculator.calculateShiftPay(it) },
            todayWorkedMinutes = completedPaidToday.sumOf { it.durationMinutes },
            clockOutDraft = overlays.first,
            showBackfillSheet = overlays.second,
            bannerMessage = overlays.third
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

    fun selectJob(jobId: Long) {
        selectedJobIdFlow.value = jobId
    }

    /**
     * Bắt đầu ca làm: Chỉ ghi mốc thời gian vào Preferences DataStore (kèm plannedShiftId nếu vào từ ca dự kiến).
     */
    fun startShift(jobIdOverride: Long? = null, plannedShiftId: Long? = null) {
        val jobId = jobIdOverride ?: uiState.value.selectedJobId
        if (jobId <= 0L) return
        viewModelScope.launch {
            prefs.startShift(
                jobId = jobId,
                startEpochMillis = System.currentTimeMillis(),
                linkedPlannedShiftId = plannedShiftId
            )
            bannerMessageFlow.value = null
        }
    }

    /**
     * Mở BottomSheet xác nhận kết thúc ca, tự động khớp với ca dự kiến PLANNED (nếu có) để không tự chặn trùng lịch.
     */
    fun requestClockOut() {
        val active = uiState.value.activeShift ?: return
        viewModelScope.launch {
            val rawDraft = TimeTrackerMath.computeClockOutDraft(
                startEpochMillis = active.startEpochMillis,
                endEpochMillis = System.currentTimeMillis()
            )
            val startLocal = LocalDate.parse(rawDraft.date)
            val nearby = repository.getShiftsInRangeOnce(
                startDate = startLocal.minusDays(1).toString(),
                endDate = startLocal.plusDays(1).toString()
            )
            val resolvedId = TimeTrackerMath.resolveClockOutTargetShiftId(
                jobId = active.jobId,
                candidateDate = rawDraft.date,
                startMinuteOfDay = rawDraft.startMinuteOfDay,
                endMinuteOfDay = rawDraft.endMinuteOfDay,
                nearbyShifts = nearby,
                linkedPlannedShiftId = active.linkedPlannedShiftId
            )
            clockOutDraftFlow.value = rawDraft.copy(resolvedShiftId = resolvedId)
        }
    }

    fun dismissClockOutSheet() {
        clockOutDraftFlow.value = null
    }

    fun cancelRunningShiftWithoutSaving() {
        viewModelScope.launch {
            prefs.clearActiveShift()
            clockOutDraftFlow.value = null
            bannerMessageFlow.value = "Đã hủy phiên bấm giờ hiện tại."
        }
    }

    fun openBackfillSheet() {
        refreshTodayIfChanged()
        showBackfillFlow.value = true
    }

    fun dismissBackfillSheet() {
        showBackfillFlow.value = false
    }

    suspend fun checkConflicts(
        date: String,
        startMinute: Int,
        endMinute: Int,
        excludeId: Long?
    ): List<ShiftConflict> {
        return repository.checkConflicts(date, startMinute, endMinute, excludeId)
    }

    /**
     * Lưu ca COMPLETED khi xác nhận kết thúc ca (nâng cấp ca dự kiến nếu khớp ID) và xóa trạng thái DataStore.
     */
    fun confirmClockOut(submission: ShiftEditorSubmission) {
        viewModelScope.launch {
            val job = uiState.value.allJobsById[submission.jobId] ?: return@launch
            val conflicts = repository.checkConflicts(
                date = submission.date,
                startMinute = submission.startMinuteOfDay,
                endMinute = submission.endMinuteOfDay,
                excludeShiftId = submission.shiftId.takeIf { it > 0L }
            )
            if (!SafeguardRules.canPersistSingleShift(conflicts, allowPlannedOverride = true)) {
                bannerMessageFlow.value = "Không thể lưu: Khung giờ bị trùng với một ca đã chốt công trước đó!"
                return@launch
            }
            val savedShift = Shift(
                id = submission.shiftId,
                jobId = job.id,
                date = submission.date,
                startMinuteOfDay = submission.startMinuteOfDay,
                endMinuteOfDay = submission.endMinuteOfDay,
                hourlyRateSnapshot = job.hourlyRate,
                multiplier = submission.multiplier,
                bonusAmount = submission.bonusAmount,
                status = ShiftStatus.COMPLETED,
                note = submission.note
            )
            repository.saveShift(savedShift)
            prefs.clearActiveShift()
            clockOutDraftFlow.value = null
            bannerMessageFlow.value = "Đã chốt ca ${job.name} (+${
                com.workpay.offline.ui.common.Formatters.formatVnd(
                    PayrollCalculator.calculateShiftPay(savedShift)
                )
            })"
        }
    }

    /**
     * Lưu ca làm bù trong quá khứ trực tiếp dưới dạng COMPLETED mà không cần chạy đồng hồ.
     */
    fun saveBackfillShift(submission: ShiftEditorSubmission) {
        viewModelScope.launch {
            val job = uiState.value.allJobsById[submission.jobId] ?: return@launch
            val conflicts = repository.checkConflicts(
                date = submission.date,
                startMinute = submission.startMinuteOfDay,
                endMinute = submission.endMinuteOfDay,
                excludeShiftId = null
            )
            if (!SafeguardRules.canPersistSingleShift(conflicts, allowPlannedOverride = false)) {
                bannerMessageFlow.value = "Không thể lưu ca bù do bị trùng lịch trong ngày ${submission.date}."
                return@launch
            }
            val savedShift = Shift(
                id = 0L,
                jobId = job.id,
                date = submission.date,
                startMinuteOfDay = submission.startMinuteOfDay,
                endMinuteOfDay = submission.endMinuteOfDay,
                hourlyRateSnapshot = job.hourlyRate,
                multiplier = submission.multiplier,
                bonusAmount = submission.bonusAmount,
                status = ShiftStatus.COMPLETED,
                note = submission.note
            )
            repository.saveShift(savedShift)
            showBackfillFlow.value = false
            bannerMessageFlow.value = "Đã lưu ca bù ngày ${submission.date}"
        }
    }

    fun clearBanner() {
        bannerMessageFlow.value = null
    }
}
