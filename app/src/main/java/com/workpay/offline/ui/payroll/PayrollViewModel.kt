package com.workpay.offline.ui.payroll

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.workpay.offline.data.prefs.UserPreferencesRepository
import com.workpay.offline.data.repository.WorkPayRepository
import com.workpay.offline.domain.logic.PayrollCalculator
import com.workpay.offline.domain.model.MonthlyAdjustment
import com.workpay.offline.domain.model.MonthlyPayrollReport
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.YearMonth

data class PayrollUiState(
    val selectedMonth: YearMonth = YearMonth.now(),
    val cycleLabel: String = "",
    val biometricEnabled: Boolean = false,
    val report: MonthlyPayrollReport = MonthlyPayrollReport(
        yearMonth = YearMonth.now().toString(),
        totalGrossIncome = 0L,
        totalMinutes = 0,
        totalCompletedShifts = 0,
        jobSummaries = emptyList()
    ),
    val bannerMessage: String? = null
)

/**
 * ViewModel cho Tab 3: Bảng lương chu kỳ tự động từ ngày 01 đến cuối tháng,
 * lưu trữ toàn bộ các tháng cũ qua bộ chọn < Tháng MM/YYYY >.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PayrollViewModel(
    private val repository: WorkPayRepository,
    private val prefs: UserPreferencesRepository
) : ViewModel() {

    private val selectedMonthFlow = MutableStateFlow(YearMonth.now())
    private val bannerFlow = MutableStateFlow<String?>(null)

    private val monthShiftsFlow = selectedMonthFlow.flatMapLatest { ym ->
        repository.observeShiftsInRange(
            startDate = ym.atDay(1).toString(),
            endDate = ym.atEndOfMonth().toString()
        )
    }

    private val monthAdjustmentsFlow = selectedMonthFlow.flatMapLatest { ym ->
        repository.observeAdjustmentsForMonth(ym.toString())
    }

    val uiState: StateFlow<PayrollUiState> = combine(
        selectedMonthFlow,
        prefs.biometricPayrollEnabledFlow,
        combine(repository.observeAllJobs(), repository.observeAllTemplates()) { j, t -> j to t },
        monthShiftsFlow,
        combine(monthAdjustmentsFlow, bannerFlow) { a, b -> a to b }
    ) { ym, bioEnabled, (allJobs, templates), shifts, (adjustments, banner) ->
        val ymStr = ym.toString()
        val report = PayrollCalculator.calculateMonthlyReport(
            yearMonth = ymStr,
            jobs = allJobs,
            shifts = shifts,
            adjustments = adjustments,
            shiftTemplates = templates
        )
        val cycleStr = "Chu kỳ: 01/%02d/%04d – %02d/%02d/%04d".format(
            ym.monthValue, ym.year,
            ym.lengthOfMonth(), ym.monthValue, ym.year
        )

        PayrollUiState(
            selectedMonth = ym,
            cycleLabel = cycleStr,
            biometricEnabled = bioEnabled,
            report = report,
            bannerMessage = banner
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = PayrollUiState()
    )

    fun changeMonth(offsetMonths: Long) {
        selectedMonthFlow.value = selectedMonthFlow.value.plusMonths(offsetMonths)
    }

    fun jumpToCurrentMonth() {
        selectedMonthFlow.value = YearMonth.now()
    }

    fun addMonthlyAdjustment(jobId: Long, title: String, amount: Long) {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty() || amount == 0L) return
        viewModelScope.launch {
            repository.saveMonthlyAdjustment(
                MonthlyAdjustment(
                    id = 0L,
                    jobId = jobId,
                    yearMonth = selectedMonthFlow.value.toString(),
                    title = cleanTitle,
                    amount = amount
                )
            )
            bannerFlow.value = "Đã lưu khoản điều chỉnh \"$cleanTitle\""
        }
    }

    fun deleteMonthlyAdjustment(adjustmentId: Long) {
        viewModelScope.launch {
            repository.deleteMonthlyAdjustment(adjustmentId)
            bannerFlow.value = "Đã xóa khoản điều chỉnh tháng."
        }
    }

    fun setBiometricEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setBiometricPayrollEnabled(enabled)
        }
    }

    suspend fun buildCurrentMonthExcel(): Pair<String, ByteArray> {
        val ym = selectedMonthFlow.value
        val ymStr = ym.toString()
        val jobs = repository.getAllJobsOnce()
        val shifts = repository.getShiftsInRangeOnce(
            startDate = ym.atDay(1).toString(),
            endDate = ym.atEndOfMonth().toString()
        )
        val adjustments = repository.getAdjustmentsForMonthOnce(ymStr)
        val templates = repository.getAllTemplatesOnce()
        val xlsxBytes = com.workpay.offline.data.backup.ExcelXlsxExporter.generateMonthlyWorkbookBytes(
            yearMonth = ymStr,
            jobs = jobs,
            shifts = shifts,
            adjustments = adjustments,
            shiftTemplates = templates
        )
        return "bang_luong_$ymStr.xlsx" to xlsxBytes
    }

    suspend fun buildCurrentMonthCsv(): Pair<String, String> {
        val ym = selectedMonthFlow.value
        val ymStr = ym.toString()
        val jobs = repository.getAllJobsOnce()
        val shifts = repository.getShiftsInRangeOnce(
            startDate = ym.atDay(1).toString(),
            endDate = ym.atEndOfMonth().toString()
        )
        val adjustments = repository.getAdjustmentsForMonthOnce(ymStr)
        val csvContent = com.workpay.offline.data.backup.CsvExporter.generateMonthlyCsv(
            yearMonth = ymStr,
            jobs = jobs,
            shifts = shifts,
            adjustments = adjustments
        )
        return "bang_cong_$ymStr.csv" to csvContent
    }

    fun showMessage(msg: String) {
        bannerFlow.value = msg
    }

    fun clearBanner() {
        bannerFlow.value = null
    }
}
