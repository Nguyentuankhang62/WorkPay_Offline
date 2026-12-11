package com.workpay.offline.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import com.workpay.offline.di.AppContainer
import com.workpay.offline.notification.LockscreenScheduleNotifier
import com.workpay.offline.ui.jobs.BackupAndSecuritySection
import com.workpay.offline.ui.jobs.JobsScreen
import com.workpay.offline.ui.jobs.JobsViewModel
import com.workpay.offline.ui.payroll.PayrollScreen
import com.workpay.offline.ui.payroll.PayrollViewModel
import com.workpay.offline.ui.schedule.ScheduleScreen
import com.workpay.offline.ui.schedule.ScheduleViewModel
import com.workpay.offline.ui.tracker.TimeTrackerScreen
import com.workpay.offline.ui.tracker.TimeTrackerViewModel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import java.time.LocalDate

/**
 * Khung điều hướng 4 Tab hoàn chỉnh của ứng dụng WorkPay Offline.
 */
@Composable
fun WorkPayApp(container: AppContainer) {
    var currentTab by rememberSaveable { mutableStateOf(WorkPayDestination.TRACKER) }
    val appContext = LocalContext.current.applicationContext

    val trackerViewModel: TimeTrackerViewModel = viewModel(factory = container.viewModelFactory)
    val scheduleViewModel: ScheduleViewModel = viewModel(factory = container.viewModelFactory)
    val payrollViewModel: PayrollViewModel = viewModel(factory = container.viewModelFactory)
    val jobsViewModel: JobsViewModel = viewModel(factory = container.viewModelFactory)

    // Đồng bộ thông báo tĩnh trên màn hình khóa mỗi khi lịch hôm nay, ca đang chạy hoặc công tắc thay đổi
    LaunchedEffect(container) {
        val today = LocalDate.now().toString()
        combine(
            container.preferencesRepository.lockscreenScheduleEnabledFlow,
            container.preferencesRepository.activeShiftFlow,
            container.repository.observeAllJobs(),
            container.repository.observeShiftsInRange(today, today)
        ) { enabled, activeShift, jobs, shifts ->
            LockscreenSyncSnapshot(enabled, today, shifts, jobs.associateBy { it.id }, activeShift)
        }.collectLatest { snapshot ->
            LockscreenScheduleNotifier.renderOrCancel(
                context = appContext,
                enabled = snapshot.enabled,
                todayDate = snapshot.today,
                todayShifts = snapshot.shifts,
                jobsById = snapshot.jobsById,
                activeShift = snapshot.activeShift
            )
        }
    }

    Scaffold(
        bottomBar = {
            NavigationBar {
                WorkPayDestination.entries.forEach { destination ->
                    NavigationBarItem(
                        selected = currentTab == destination,
                        onClick = { currentTab = destination },
                        icon = {
                            Icon(
                                imageVector = destination.icon,
                                contentDescription = destination.title
                            )
                        },
                        label = { Text(destination.title) }
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (currentTab) {
                WorkPayDestination.TRACKER -> {
                    TimeTrackerScreen(
                        viewModel = trackerViewModel,
                        onNavigateToJobs = { currentTab = WorkPayDestination.JOBS }
                    )
                }
                WorkPayDestination.SCHEDULE -> {
                    ScheduleScreen(
                        viewModel = scheduleViewModel,
                        onNavigateToJobs = { currentTab = WorkPayDestination.JOBS }
                    )
                }
                WorkPayDestination.PAYROLL -> {
                    PayrollScreen(viewModel = payrollViewModel)
                }
                WorkPayDestination.JOBS -> {
                    JobsScreen(
                        viewModel = jobsViewModel,
                        extraBottomSection = {
                            BackupAndSecuritySection(viewModel = jobsViewModel)
                        }
                    )
                }
            }
        }
    }
}

private data class LockscreenSyncSnapshot(
    val enabled: Boolean,
    val today: String,
    val shifts: List<com.workpay.offline.domain.model.Shift>,
    val jobsById: Map<Long, com.workpay.offline.domain.model.Job>,
    val activeShift: com.workpay.offline.domain.model.ActiveShiftState?
)
