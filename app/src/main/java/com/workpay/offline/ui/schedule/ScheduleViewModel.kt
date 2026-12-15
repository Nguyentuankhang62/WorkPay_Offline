package com.workpay.offline.ui.schedule

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.workpay.offline.data.repository.WorkPayRepository
import com.workpay.offline.domain.logic.ConflictDetector
import com.workpay.offline.domain.logic.OcrBatchImportMath
import com.workpay.offline.domain.logic.OcrImportDraftItem
import com.workpay.offline.domain.logic.RecurringShiftMatcher
import com.workpay.offline.domain.logic.SafeguardRules
import com.workpay.offline.domain.logic.ShiftAlarmCalculator
import com.workpay.offline.domain.logic.ShiftAlarmSaveOutcome
import com.workpay.offline.domain.logic.ShiftEditPatch
import com.workpay.offline.domain.logic.SimilarShiftCandidate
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
import com.workpay.offline.ui.common.WeeklyConflictPreview
import com.workpay.offline.ui.common.formatDispatchFeedback
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

data class ScheduleSheetTarget(
    val mode: ShiftEditorMode,
    val existingShift: Shift? = null
)

data class PendingRecurringSyncState(
    val originalShift: Shift,
    val editedDate: String,
    val job: Job,
    val patch: ShiftEditPatch,
    val candidates: List<SimilarShiftCandidate>,
    val summaryLines: List<String>
)

data class ScheduleUiState(
    val selectedDate: LocalDate = LocalDate.now(),
    val displayedMonth: YearMonth = YearMonth.now(),
    val isMonthOverviewExpanded: Boolean = false,
    val activeSelectableJobs: List<Job> = emptyList(),
    val allJobsById: Map<Long, Job> = emptyMap(),
    val shiftTemplates: List<ShiftTemplate> = emptyList(),
    val shiftsByDate: Map<String, List<Shift>> = emptyMap(),
    val selectedDayShifts: List<Shift> = emptyList(),
    val sheetTarget: ScheduleSheetTarget? = null,
    val banner: UiBannerState? = null,
    val pendingAlarmSync: AlarmSyncCommand? = null,
    val pendingRecurringSync: PendingRecurringSyncState? = null
)

/**
 * ViewModel cho Tab 2: Xếp lịch thông minh, kiểm tra trùng giờ, lặp lại hàng tuần và chốt ca nhanh.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ScheduleViewModel(
    private val repository: WorkPayRepository
) : ViewModel() {

    private val selectedDateFlow = MutableStateFlow(LocalDate.now())
    private val displayedMonthFlow = MutableStateFlow(YearMonth.now())
    private val monthExpandedFlow = MutableStateFlow(false)
    private val sheetTargetFlow = MutableStateFlow<ScheduleSheetTarget?>(null)
    private val bannerFlow = MutableStateFlow<UiBannerState?>(null)
    private val pendingAlarmSyncFlow = MutableStateFlow<AlarmSyncCommand?>(null)
    private val pendingRecurringSyncFlow = MutableStateFlow<PendingRecurringSyncState?>(null)

    // Quan sát rộng thêm 7 ngày hai đầu tháng để thanh tuần giao tháng luôn đủ dữ liệu chấm màu
    private val visibleShiftsFlow = displayedMonthFlow.flatMapLatest { ym ->
        val rangeStart = ym.atDay(1).minusDays(7).toString()
        val rangeEnd = ym.atEndOfMonth().plusDays(7).toString()
        repository.observeShiftsInRange(rangeStart, rangeEnd)
    }

    val uiState: StateFlow<ScheduleUiState> = combine(
        selectedDateFlow,
        displayedMonthFlow,
        monthExpandedFlow,
        combine(repository.observeAllJobs(), repository.observeAllTemplates()) { j, t -> j to t },
        combine(
            visibleShiftsFlow,
            sheetTargetFlow,
            bannerFlow,
            pendingAlarmSyncFlow,
            pendingRecurringSyncFlow
        ) { a, b, c, d, e ->
            Quintuple(a, b, c, d, e)
        }
    ) { selDate, dispMonth, expanded, (allJobs, templates), extras ->
        val jobsById = allJobs.associateBy { it.id }
        val activeJobs = allJobs.filter { it.isActive }
        val grouped = extras.first.groupBy { it.date }
        val dayShifts = grouped[selDate.toString()].orEmpty().sortedBy { it.startMinuteOfDay }

        ScheduleUiState(
            selectedDate = selDate,
            displayedMonth = dispMonth,
            isMonthOverviewExpanded = expanded,
            activeSelectableJobs = activeJobs,
            allJobsById = jobsById,
            shiftTemplates = templates,
            shiftsByDate = grouped,
            selectedDayShifts = dayShifts,
            sheetTarget = extras.second,
            banner = extras.third,
            pendingAlarmSync = extras.fourth,
            pendingRecurringSync = extras.fifth
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ScheduleUiState()
    )

    fun selectDate(date: LocalDate) {
        selectedDateFlow.value = date
        val ym = YearMonth.from(date)
        if (displayedMonthFlow.value != ym) {
            displayedMonthFlow.value = ym
        }
    }

    fun jumpToToday() {
        selectDate(LocalDate.now())
    }

    fun navigatePeriod(step: Int) {
        val (nextMonth, nextDate) = CalendarGridMath.computeNextPeriodSelection(
            displayedMonth = displayedMonthFlow.value,
            selectedDate = selectedDateFlow.value,
            isMonthExpanded = monthExpandedFlow.value,
            step = step
        )
        displayedMonthFlow.value = nextMonth
        selectedDateFlow.value = nextDate
    }

    fun toggleMonthOverview() {
        setMonthOverviewExpanded(!monthExpandedFlow.value)
    }

    fun setMonthOverviewExpanded(expanded: Boolean) {
        if (monthExpandedFlow.value != expanded) {
            monthExpandedFlow.value = expanded
        }
    }

    fun openCreateShiftSheet() {
        sheetTargetFlow.value = ScheduleSheetTarget(mode = ShiftEditorMode.SCHEDULE_CREATE)
    }

    fun openEditShiftSheet(shift: Shift) {
        sheetTargetFlow.value = ScheduleSheetTarget(
            mode = ShiftEditorMode.SCHEDULE_EDIT,
            existingShift = shift
        )
    }

    fun openCompletePlannedSheet(shift: Shift) {
        sheetTargetFlow.value = ScheduleSheetTarget(
            mode = ShiftEditorMode.COMPLETE_PLANNED,
            existingShift = shift
        )
    }

    fun dismissSheet() {
        sheetTargetFlow.value = null
    }

    suspend fun checkSingleConflicts(
        date: String,
        startMinute: Int,
        endMinute: Int,
        excludeId: Long?
    ): List<ShiftConflict> {
        return repository.checkConflicts(date, startMinute, endMinute, excludeId)
    }

    suspend fun previewWeeklyConflicts(
        anchorDateStr: String,
        days: Set<DayOfWeek>,
        weeks: Int,
        startMinute: Int,
        endMinute: Int,
        excludeShiftId: Long? = null
    ): WeeklyConflictPreview {
        val anchor = runCatching { LocalDate.parse(anchorDateStr) }.getOrNull()
            ?: return WeeklyConflictPreview(0, emptyList(), emptyList())
        val generatedDates = ConflictDetector.generateWeeklyDates(anchor, days, weeks)
        if (generatedDates.isEmpty()) {
            return WeeklyConflictPreview(0, emptyList(), emptyList())
        }

        val queryStart = generatedDates.first().minusDays(1).toString()
        val queryEnd = generatedDates.last().plusDays(1).toString()
        val existingInWindow = repository.getShiftsInRangeOnce(queryStart, queryEnd)
        val jobsById = repository.getAllJobsOnce().associateBy { it.id }

        val validDates = mutableListOf<String>()
        val allConflicts = mutableListOf<ShiftConflict>()

        for (d in generatedDates) {
            val dStr = d.toString()
            val found = ConflictDetector.findConflicts(
                candidateDate = dStr,
                newStartMinute = startMinute,
                newEndMinute = endMinute,
                nearbyShifts = existingInWindow,
                jobsById = jobsById,
                excludeShiftId = if (dStr == anchorDateStr) excludeShiftId else null
            )
            if (found.isEmpty()) {
                validDates.add(dStr)
            } else {
                allConflicts.addAll(found)
            }
        }

        return WeeklyConflictPreview(
            totalGeneratedDates = generatedDates.size,
            validDates = validDates,
            conflicts = allConflicts
        )
    }

    fun saveShiftSubmission(submission: ShiftEditorSubmission) {
        viewModelScope.launch {
            val job = uiState.value.allJobsById[submission.jobId] ?: return@launch
            val existing = uiState.value.sheetTarget?.existingShift

            val rateSnapshot = when {
                !job.isPaid -> 0L
                existing != null && existing.status == ShiftStatus.COMPLETED && existing.jobId == job.id -> {
                    existing.hourlyRateSnapshot
                }
                else -> job.hourlyRate
            }

            if (submission.repeatWeekly) {
                val excludeId = submission.shiftId.takeIf { it > 0L }
                val preview = previewWeeklyConflicts(
                    anchorDateStr = submission.date,
                    days = submission.repeatDays,
                    weeks = submission.repeatWeeks,
                    startMinute = submission.startMinuteOfDay,
                    endMinute = submission.endMinuteOfDay,
                    excludeShiftId = excludeId
                )
                val targetDates = if (submission.skipConflictingRepeatDays || preview.conflicts.isEmpty()) {
                    preview.validDates
                } else {
                    emptyList()
                }

                if (targetDates.isNotEmpty()) {
                    val targetStatus = if (job.isPaid) submission.status else ShiftStatus.PLANNED
                    val targetAlarm = if (targetStatus == ShiftStatus.PLANNED) submission.alarmMinuteOfDay else null
                    // Nếu đang chỉnh sửa một lịch sẵn có -> cập nhật chính lịch đó nếu ngày gốc hợp lệ, các tuần sau tạo mới
                    val toSave = targetDates.map { dateStr ->
                        val reuseExistingId = if (submission.shiftId > 0L && dateStr == submission.date) {
                            submission.shiftId
                        } else {
                            0L
                        }
                        Shift(
                            id = reuseExistingId,
                            jobId = job.id,
                            date = dateStr,
                            startMinuteOfDay = submission.startMinuteOfDay,
                            endMinuteOfDay = submission.endMinuteOfDay,
                            hourlyRateSnapshot = rateSnapshot,
                            multiplier = submission.multiplier,
                            bonusAmount = submission.bonusAmount,
                            status = targetStatus,
                            note = submission.note,
                            alarmMinuteOfDay = targetAlarm
                        )
                    }
                    val updates = toSave.filter { it.id > 0L }
                    val inserts = toSave.filter { it.id == 0L }
                    updates.forEach { repository.saveShift(it) }
                    if (inserts.isNotEmpty()) {
                        repository.saveShiftsBatch(inserts)
                    }
                    val suggestClock = ShiftAlarmCalculator.shouldSuggestOpenClockOnShiftChange(
                        existingShift = existing,
                        newStartMinuteOfDay = submission.startMinuteOfDay,
                        newAlarmMinuteOfDay = targetAlarm,
                        newStatus = targetStatus
                    )
                    applyAlarmOutcomeOnSave(
                        baseMessage = "Đã lưu và lặp ${toSave.size} buổi lịch cho ${job.name}.",
                        jobName = job.name,
                        shiftDate = targetDates.first(),
                        startMinuteOfDay = submission.startMinuteOfDay,
                        status = targetStatus,
                        alarmMinuteOfDay = targetAlarm,
                        repeatWeekly = true,
                        repeatDays = submission.repeatDays,
                        suggestOpenClock = suggestClock
                    )
                    selectDate(LocalDate.parse(targetDates.first()))
                }
            } else {
                val conflicts = repository.checkConflicts(
                    date = submission.date,
                    startMinute = submission.startMinuteOfDay,
                    endMinute = submission.endMinuteOfDay,
                    excludeShiftId = submission.shiftId.takeIf { it > 0L }
                )
                if (!SafeguardRules.canPersistSingleShift(conflicts, allowPlannedOverride = false)) {
                    bannerFlow.value = UiBannerState("Không thể lưu: Lịch bị trùng với ${conflicts.first().conflictingJobName}!")
                    return@launch
                }
                val targetStatus = if (job.isPaid) submission.status else ShiftStatus.PLANNED
                val targetAlarm = if (targetStatus == ShiftStatus.PLANNED) submission.alarmMinuteOfDay else null
                val currentMode = uiState.value.sheetTarget?.mode
                if (currentMode == ShiftEditorMode.SCHEDULE_EDIT &&
                    existing != null &&
                    existing.id > 0L &&
                    existing.status == ShiftStatus.PLANNED &&
                    targetStatus == ShiftStatus.PLANNED
                ) {
                    val patch = RecurringShiftMatcher.computeEditPatch(
                        originalShift = existing,
                        editedJobId = job.id,
                        editedRateSnapshot = rateSnapshot,
                        editedStartMinute = submission.startMinuteOfDay,
                        editedEndMinute = submission.endMinuteOfDay,
                        editedMultiplier = submission.multiplier,
                        editedBonusAmount = submission.bonusAmount,
                        editedNote = submission.note,
                        editedAlarmMinuteOfDay = targetAlarm
                    )
                    if (patch.hasAnyChange) {
                        val todayStr = LocalDate.now().toString()
                        val pool = repository.getPlannedShiftsFromDateOnce(todayStr)
                        val candidates = RecurringShiftMatcher.findMatchingFuturePlannedShifts(
                            originalShift = existing,
                            candidateShifts = pool,
                            todayDate = todayStr
                        )
                        if (candidates.isNotEmpty()) {
                            pendingRecurringSyncFlow.value = PendingRecurringSyncState(
                                originalShift = existing,
                                editedDate = submission.date,
                                job = job,
                                patch = patch,
                                candidates = candidates,
                                summaryLines = RecurringShiftMatcher.summarizePatchChanges(patch, uiState.value.allJobsById)
                            )
                            sheetTargetFlow.value = null
                            return@launch
                        }
                    }
                }
                val shift = Shift(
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
                repository.saveShift(shift)
                val baseMsg = if (uiState.value.sheetTarget?.mode == ShiftEditorMode.COMPLETE_PLANNED) {
                    "Đã chốt công ca ${job.name}!"
                } else {
                    "Đã lưu lịch ${job.name}."
                }
                val suggestClock = ShiftAlarmCalculator.shouldSuggestOpenClockOnShiftChange(
                    existingShift = existing,
                    newStartMinuteOfDay = submission.startMinuteOfDay,
                    newAlarmMinuteOfDay = targetAlarm,
                    newStatus = targetStatus
                )
                applyAlarmOutcomeOnSave(
                    baseMessage = baseMsg,
                    jobName = job.name,
                    shiftDate = submission.date,
                    startMinuteOfDay = submission.startMinuteOfDay,
                    status = targetStatus,
                    alarmMinuteOfDay = targetAlarm,
                    repeatWeekly = false,
                    repeatDays = emptySet(),
                    suggestOpenClock = suggestClock
                )
                selectDate(LocalDate.parse(submission.date))
            }
            sheetTargetFlow.value = null
        }
    }

    fun deleteShift(shiftId: Long) {
        viewModelScope.launch {
            val targetShift = uiState.value.selectedDayShifts.firstOrNull { it.id == shiftId }
                ?: uiState.value.sheetTarget?.existingShift?.takeIf { it.id == shiftId }
            repository.deleteShift(shiftId)
            sheetTargetFlow.value = null
            val suggestClock = ShiftAlarmCalculator.shouldSuggestOpenClockOnShiftChange(
                existingShift = targetShift,
                newStartMinuteOfDay = null,
                newAlarmMinuteOfDay = null,
                newStatus = null
            )
            bannerFlow.value = if (suggestClock) {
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
            bannerFlow.value = UiBannerState("Đã lưu nút ca mẫu \"${template.name}\"")
        }
    }

    fun deleteShiftTemplate(templateId: Long) {
        viewModelScope.launch {
            repository.deleteShiftTemplate(templateId)
        }
    }

    fun onAlarmSyncDispatched(command: AlarmSyncCommand, result: AlarmDispatchResult) {
        pendingAlarmSyncFlow.value = null
        val current = bannerFlow.value
        val resultMsg = formatDispatchFeedback(result, command.confirmationMessage)
        bannerFlow.value = UiBannerState(
            message = resultMsg,
            showOpenClockAction = current?.showOpenClockAction == true || result != AlarmDispatchResult.Dispatched
        )
    }

    fun postBanner(message: String, showOpenClockAction: Boolean = false) {
        bannerFlow.value = UiBannerState(message, showOpenClockAction)
    }

    fun clearBanner() {
        bannerFlow.value = null
    }

    fun dismissRecurringSync() {
        pendingRecurringSyncFlow.value = null
    }

    suspend fun loadExistingShiftsForDates(dates: List<LocalDate>): List<Shift> {
        if (dates.isEmpty()) return emptyList()
        val minDate = dates.minOrNull()!!.minusDays(1).toString()
        val maxDate = dates.maxOrNull()!!.plusDays(1).toString()
        return repository.getShiftsInRangeOnce(minDate, maxDate)
    }

    fun importOcrShifts(drafts: List<OcrImportDraftItem>, repeatWeeks: Int) {
        if (drafts.isEmpty()) return
        viewModelScope.launch {
            val safeWeeks = repeatWeeks.coerceIn(1, 12)
            val allCandidateDates = drafts.flatMap { d ->
                (0 until safeWeeks).map { w -> d.date.plusWeeks(w.toLong()) }
            }
            val existingShifts = loadExistingShiftsForDates(allCandidateDates)
            val jobsById = uiState.value.allJobsById
            val plan = OcrBatchImportMath.buildBatchImportPlan(
                drafts = drafts,
                repeatWeeks = safeWeeks,
                jobsById = jobsById,
                existingNearbyShifts = existingShifts
            )

            if (plan.shiftsToInsert.isEmpty()) {
                bannerFlow.value = UiBannerState(
                    "Không lưu được ca nào vì tất cả ${plan.skippedConflictDescriptions.size} ca đã bị trùng giờ với lịch hiện tại."
                )
                return@launch
            }

            repository.saveShiftsBatch(plan.shiftsToInsert)
            val hasAnyAlarm = plan.shiftsToInsert.any { it.alarmMinuteOfDay != null }
            val skippedSuffix = if (plan.skippedConflictDescriptions.isNotEmpty()) {
                " Bỏ qua ${plan.skippedConflictDescriptions.size} ca bị trùng giờ."
            } else {
                ""
            }
            val msg = "Đã quét và thêm ${plan.shiftsToInsert.size} ca vào lịch.$skippedSuffix"

            val firstDate = runCatching { LocalDate.parse(plan.shiftsToInsert.first().date) }.getOrNull()
            if (firstDate != null) {
                selectDate(firstDate)
            }

            val spec = plan.nearestAlarmSpec
            if (spec != null && plan.nearestAlarmMinute != null) {
                val timeStr = Formatters.formatMinuteOfDay(plan.nearestAlarmMinute)
                bannerFlow.value = UiBannerState(msg, showOpenClockAction = true)
                pendingAlarmSyncFlow.value = AlarmSyncCommand(
                    spec = spec,
                    confirmationMessage = "$msg Đã cài báo thức gần nhất $timeStr trên Đồng hồ."
                )
            } else {
                bannerFlow.value = UiBannerState(
                    message = if (hasAnyAlarm) "$msg Chạm chip báo thức trên từng ca để đẩy sang Đồng hồ." else msg,
                    showOpenClockAction = hasAnyAlarm
                )
            }
        }
    }

    fun confirmRecurringSync(selectedTargetIds: Set<Long>) {
        val pending = pendingRecurringSyncFlow.value ?: return
        pendingRecurringSyncFlow.value = null
        viewModelScope.launch {
            val selectedTargets = pending.candidates
                .map { it.shift }
                .filter { it.id in selectedTargetIds }

            val nearbyShifts = if (selectedTargets.isNotEmpty() && pending.patch.timeRange != null) {
                val minDate = minOf(pending.editedDate, selectedTargets.minOf { it.date })
                val maxDate = maxOf(pending.editedDate, selectedTargets.maxOf { it.date })
                val qStart = LocalDate.parse(minDate).minusDays(1).toString()
                val qEnd = LocalDate.parse(maxDate).plusDays(1).toString()
                repository.getShiftsInRangeOnce(qStart, qEnd)
            } else {
                emptyList()
            }

            val batchResult = RecurringShiftMatcher.applySyncBatch(
                originalShift = pending.originalShift,
                editedDate = pending.editedDate,
                patch = pending.patch,
                selectedTargets = selectedTargets,
                nearbyExistingShifts = nearbyShifts,
                jobsById = uiState.value.allJobsById
            )

            val allToPersist = listOf(batchResult.primaryShift) + batchResult.updatedTargets
            repository.updateShiftsBatch(allToPersist)

            val baseMsg = RecurringShiftMatcher.formatSyncResultMessage(
                jobName = pending.job.name,
                syncedTotalCount = if (batchResult.updatedTargets.isEmpty()) 1 else allToPersist.size,
                skippedConflictDates = batchResult.skippedConflictDates
            )

            val alarmRelevantChanged = pending.patch.alarmChanged ||
                pending.patch.timeRange != null ||
                pending.patch.jobId != null
            if (alarmRelevantChanged) {
                val syncedDows = buildSet {
                    runCatching { LocalDate.parse(batchResult.primaryShift.date).dayOfWeek }.getOrNull()?.let { add(it) }
                    batchResult.updatedTargets.forEach { s ->
                        runCatching { LocalDate.parse(s.date).dayOfWeek }.getOrNull()?.let { add(it) }
                    }
                }
                val suggestClock = ShiftAlarmCalculator.shouldSuggestOpenClockOnShiftChange(
                    existingShift = pending.originalShift,
                    newStartMinuteOfDay = batchResult.primaryShift.startMinuteOfDay,
                    newAlarmMinuteOfDay = batchResult.primaryShift.alarmMinuteOfDay,
                    newStatus = batchResult.primaryShift.status
                )
                applyAlarmOutcomeOnSave(
                    baseMessage = baseMsg,
                    jobName = pending.job.name,
                    shiftDate = batchResult.primaryShift.date,
                    startMinuteOfDay = batchResult.primaryShift.startMinuteOfDay,
                    status = batchResult.primaryShift.status,
                    alarmMinuteOfDay = batchResult.primaryShift.alarmMinuteOfDay,
                    repeatWeekly = batchResult.updatedTargets.isNotEmpty(),
                    repeatDays = syncedDows,
                    suggestOpenClock = suggestClock
                )
            } else {
                bannerFlow.value = UiBannerState(baseMsg)
            }
            selectDate(LocalDate.parse(batchResult.primaryShift.date))
        }
    }

    private fun applyAlarmOutcomeOnSave(
        baseMessage: String,
        jobName: String,
        shiftDate: String,
        startMinuteOfDay: Int,
        status: ShiftStatus,
        alarmMinuteOfDay: Int?,
        repeatWeekly: Boolean,
        repeatDays: Set<DayOfWeek>,
        suggestOpenClock: Boolean
    ) {
        val outcome = ShiftAlarmCalculator.evaluateShiftAlarmSaveOutcome(
            jobName = jobName,
            shiftDate = shiftDate,
            startMinuteOfDay = startMinuteOfDay,
            status = status,
            alarmMinuteOfDay = alarmMinuteOfDay,
            repeatWeekly = repeatWeekly,
            repeatDays = repeatDays
        )
        when (outcome) {
            is ShiftAlarmSaveOutcome.DispatchNow -> {
                val spec = AlarmClockLinker.buildAlarmIntentSpec(
                    alarmMinuteOfDay = outcome.alarmMinuteOfDay,
                    label = outcome.label,
                    weekdaysCalendarDays = outcome.weekdaysCalendarDays
                )
                val timeStr = Formatters.formatMinuteOfDay(outcome.alarmMinuteOfDay)
                val confirmMsg = if (outcome.weekdaysCalendarDays != null) {
                    "$baseMessage Đã đồng bộ báo thức $timeStr theo thứ sang Đồng hồ."
                } else {
                    "$baseMessage Đã cài báo thức $timeStr trên ứng dụng Đồng hồ."
                }
                bannerFlow.value = UiBannerState(baseMessage, suggestOpenClock)
                pendingAlarmSyncFlow.value = AlarmSyncCommand(spec, confirmMsg)
            }
            is ShiftAlarmSaveOutcome.DeferredFutureShift -> {
                val timeStr = Formatters.formatMinuteOfDay(outcome.alarmMinuteOfDay)
                bannerFlow.value = UiBannerState(
                    message = "$baseMessage Đã lưu giờ báo thức dự kiến $timeStr (chạm chip báo thức khi gần ngày làm để đẩy sang Đồng hồ).",
                    showOpenClockAction = suggestOpenClock
                )
            }
            ShiftAlarmSaveOutcome.None -> {
                val msg = if (suggestOpenClock) {
                    "$baseMessage Nếu cần tắt báo thức cũ cho ca này, hãy mở Đồng hồ."
                } else {
                    baseMessage
                }
                bannerFlow.value = UiBannerState(msg, suggestOpenClock)
            }
        }
    }
}

private data class Quintuple<A, B, C, D, E>(
    val first: A,
    val second: B,
    val third: C,
    val fourth: D,
    val fifth: E
)
