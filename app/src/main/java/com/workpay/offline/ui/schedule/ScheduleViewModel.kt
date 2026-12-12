package com.workpay.offline.ui.schedule

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.workpay.offline.data.repository.WorkPayRepository
import com.workpay.offline.domain.logic.ConflictDetector
import com.workpay.offline.domain.logic.SafeguardRules
import com.workpay.offline.domain.model.Job
import com.workpay.offline.domain.model.Shift
import com.workpay.offline.domain.model.ShiftConflict
import com.workpay.offline.domain.model.ShiftStatus
import com.workpay.offline.domain.model.ShiftTemplate
import com.workpay.offline.ui.common.ShiftEditorMode
import com.workpay.offline.ui.common.ShiftEditorSubmission
import com.workpay.offline.ui.common.WeeklyConflictPreview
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
    val bannerMessage: String? = null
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
    private val bannerFlow = MutableStateFlow<String?>(null)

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
        combine(visibleShiftsFlow, sheetTargetFlow, bannerFlow) { a, b, c -> Triple(a, b, c) }
    ) { selDate, dispMonth, expanded, (allJobs, templates), triple ->
        val jobsById = allJobs.associateBy { it.id }
        val activeJobs = allJobs.filter { it.isActive }
        val grouped = triple.first.groupBy { it.date }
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
            sheetTarget = triple.second,
            bannerMessage = triple.third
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
        if (monthExpandedFlow.value) {
            val nextYm = displayedMonthFlow.value.plusMonths(step.toLong())
            displayedMonthFlow.value = nextYm
            val clampedDay = selectedDateFlow.value.dayOfMonth.coerceAtMost(nextYm.lengthOfMonth())
            selectedDateFlow.value = nextYm.atDay(clampedDay)
        } else {
            selectDate(selectedDateFlow.value.plusWeeks(step.toLong()))
        }
    }

    fun toggleMonthOverview() {
        monthExpandedFlow.value = !monthExpandedFlow.value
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
                            status = if (job.isPaid) submission.status else ShiftStatus.PLANNED,
                            note = submission.note
                        )
                    }
                    val updates = toSave.filter { it.id > 0L }
                    val inserts = toSave.filter { it.id == 0L }
                    updates.forEach { repository.saveShift(it) }
                    if (inserts.isNotEmpty()) {
                        repository.saveShiftsBatch(inserts)
                    }
                    bannerFlow.value = "Đã lưu và lặp ${toSave.size} buổi lịch cho ${job.name}."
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
                    bannerFlow.value = "Không thể lưu: Lịch bị trùng với ${conflicts.first().conflictingJobName}!"
                    return@launch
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
                    status = if (job.isPaid) submission.status else ShiftStatus.PLANNED,
                    note = submission.note
                )
                repository.saveShift(shift)
                bannerFlow.value = if (uiState.value.sheetTarget?.mode == ShiftEditorMode.COMPLETE_PLANNED) {
                    "Đã chốt công ca ${job.name}!"
                } else {
                    "Đã lưu lịch ${job.name}."
                }
                selectDate(LocalDate.parse(submission.date))
            }
            sheetTargetFlow.value = null
        }
    }

    fun deleteShift(shiftId: Long) {
        viewModelScope.launch {
            repository.deleteShift(shiftId)
            sheetTargetFlow.value = null
            bannerFlow.value = "Đã xóa lịch."
        }
    }

    fun saveShiftTemplate(template: ShiftTemplate) {
        viewModelScope.launch {
            repository.saveShiftTemplate(template)
            bannerFlow.value = "Đã lưu nút ca mẫu \"${template.name}\""
        }
    }

    fun deleteShiftTemplate(templateId: Long) {
        viewModelScope.launch {
            repository.deleteShiftTemplate(templateId)
        }
    }

    fun clearBanner() {
        bannerFlow.value = null
    }
}
