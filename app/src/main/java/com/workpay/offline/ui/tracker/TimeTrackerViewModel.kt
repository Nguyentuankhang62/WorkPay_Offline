package com.workpay.offline.ui.tracker

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.workpay.offline.data.prefs.UserPreferencesRepository
import com.workpay.offline.data.repository.WorkPayRepository
import com.workpay.offline.domain.logic.PayrollCalculator
import com.workpay.offline.domain.logic.SafeguardRules
import com.workpay.offline.domain.logic.ShiftAlarmCalculator
import com.workpay.offline.domain.logic.ShiftAlarmSaveOutcome
import com.workpay.offline.domain.model.Job
import com.workpay.offline.domain.model.Shift
import com.workpay.offline.domain.model.ShiftConflict
import com.workpay.offline.domain.model.ShiftStatus
import com.workpay.offline.domain.model.ShiftTemplate
import com.workpay.offline.notification.AlarmClockLinker
import com.workpay.offline.notification.AlarmDispatchResult
import com.workpay.offline.notification.AlarmSyncCommand
import com.workpay.offline.ui.common.Formatters
import com.workpay.offline.ui.common.ShiftEditorMode
import com.workpay.offline.ui.common.ShiftEditorSubmission
import com.workpay.offline.ui.common.UiBannerState
import com.workpay.offline.ui.common.formatDispatchFeedback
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
    val banner: UiBannerState? = null,
    val pendingAlarmSync: AlarmSyncCommand? = null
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
    private val bannerStateFlow = MutableStateFlow<UiBannerState?>(null)
    private val pendingAlarmSyncFlow = MutableStateFlow<AlarmSyncCommand?>(null)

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
        combine(sheetRequestFlow, bannerStateFlow, pendingAlarmSyncFlow) { a, b, c -> Triple(a, b, c) }
    ) { allJobs, templates, todayShifts, lockEnabled, (sheetReq, banner, pendingAlarm) ->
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
            banner = banner,
            pendingAlarmSync = pendingAlarm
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
                bannerStateFlow.value = UiBannerState("Không thể lưu: Trùng giờ với ${conflicts.first().conflictingJobName}!")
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
            val targetStatus = if (job.isPaid) submission.status else ShiftStatus.PLANNED
            val targetAlarm = if (targetStatus == ShiftStatus.PLANNED) submission.alarmMinuteOfDay else null

            val savedShift = Shift(
                id = submission.shiftId,
                jobId = job.id,
                date = submission.date,
                startMinuteOfDay = submission.startMinuteOfDay,
                endMinuteOfDay = submission.endMinuteOfDay,
                hourlyRateSnapshot = rateSnapshot,
                multiplier = submission.multiplier,
                bonusAmount = submission.bonusAmount,
                status = targetStatus,
                note = submission.note,
                alarmMinuteOfDay = targetAlarm
            )
            repository.saveShift(savedShift)
            sheetRequestFlow.value = null

            val baseMsg = if (job.isPaid && savedShift.status == ShiftStatus.COMPLETED) {
                "Đã chốt ca ${job.name} (+${Formatters.formatVnd(PayrollCalculator.calculateShiftPay(savedShift))})"
            } else {
                "Đã cập nhật lịch ${job.name}."
            }
            val suggestClock = ShiftAlarmCalculator.shouldSuggestOpenClockOnShiftChange(
                existingShift = existing,
                newStartMinuteOfDay = savedShift.startMinuteOfDay,
                newAlarmMinuteOfDay = savedShift.alarmMinuteOfDay,
                newStatus = savedShift.status
            )
            val outcome = ShiftAlarmCalculator.evaluateShiftAlarmSaveOutcome(
                jobName = job.name,
                shiftDate = savedShift.date,
                startMinuteOfDay = savedShift.startMinuteOfDay,
                status = savedShift.status,
                alarmMinuteOfDay = savedShift.alarmMinuteOfDay,
                repeatWeekly = false,
                repeatDays = emptySet()
            )
            when (outcome) {
                is ShiftAlarmSaveOutcome.DispatchNow -> {
                    val spec = AlarmClockLinker.buildAlarmIntentSpec(
                        alarmMinuteOfDay = outcome.alarmMinuteOfDay,
                        label = outcome.label,
                        weekdaysCalendarDays = outcome.weekdaysCalendarDays
                    )
                    val timeStr = Formatters.formatMinuteOfDay(outcome.alarmMinuteOfDay)
                    bannerStateFlow.value = UiBannerState(baseMsg, suggestClock)
                    pendingAlarmSyncFlow.value = AlarmSyncCommand(
                        spec = spec,
                        confirmationMessage = "$baseMsg Đã cài báo thức $timeStr trên ứng dụng Đồng hồ."
                    )
                }
                is ShiftAlarmSaveOutcome.DeferredFutureShift -> {
                    val timeStr = Formatters.formatMinuteOfDay(outcome.alarmMinuteOfDay)
                    bannerStateFlow.value = UiBannerState(
                        message = "$baseMsg Đã lưu báo thức $timeStr.",
                        showOpenClockAction = suggestClock
                    )
                }
                ShiftAlarmSaveOutcome.None -> {
                    val msg = if (suggestClock) {
                        "$baseMsg Nếu cần tắt báo thức cũ cho ca này, hãy mở Đồng hồ."
                    } else {
                        baseMsg
                    }
                    bannerStateFlow.value = UiBannerState(msg, suggestClock)
                }
            }
        }
    }

    fun deleteShift(shiftId: Long) {
        viewModelScope.launch {
            val targetShift = uiState.value.todayAllShifts.firstOrNull { it.id == shiftId }
                ?: uiState.value.sheetRequest?.shift?.takeIf { it.id == shiftId }
            repository.deleteShift(shiftId)
            sheetRequestFlow.value = null
            val suggestClock = ShiftAlarmCalculator.shouldSuggestOpenClockOnShiftChange(
                existingShift = targetShift,
                newStartMinuteOfDay = null,
                newAlarmMinuteOfDay = null,
                newStatus = null
            )
            bannerStateFlow.value = if (suggestClock) {
                UiBannerState(
                    message = "Đã xóa lịch. Nếu trước đó đã cài báo thức, hãy mở Đồng hồ để tắt chuông cũ.",
                    showOpenClockAction = true
                )
            } else {
                UiBannerState("Đã xóa lịch.")
            }
        }
    }

    fun saveShiftTemplate(template: ShiftTemplate) {
        viewModelScope.launch {
            repository.saveShiftTemplate(template)
            bannerStateFlow.value = UiBannerState("Đã lưu nút ca mẫu \"${template.name}\"")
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
                bannerStateFlow.value = UiBannerState(feedbackMessage)
            }
        }
    }

    fun onAlarmSyncDispatched(command: AlarmSyncCommand, result: AlarmDispatchResult) {
        pendingAlarmSyncFlow.value = null
        val current = bannerStateFlow.value
        val resultMsg = formatDispatchFeedback(result, command.confirmationMessage)
        bannerStateFlow.value = UiBannerState(
            message = resultMsg,
            showOpenClockAction = current?.showOpenClockAction == true || result != AlarmDispatchResult.Dispatched
        )
    }

    fun postBanner(message: String, showOpenClockAction: Boolean = false) {
        bannerStateFlow.value = UiBannerState(message, showOpenClockAction)
    }

    fun clearBanner() {
        bannerStateFlow.value = null
    }
}
