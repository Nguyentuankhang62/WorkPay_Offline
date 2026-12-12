package com.workpay.offline.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.workpay.offline.di.AppContainer
import com.workpay.offline.domain.logic.SafeguardRules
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
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import java.time.LocalDate

/**
 * Khung điều hướng 4 Tab chuẩn Design System v1.2 của ứng dụng WorkPay Offline.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Composable
fun WorkPayApp(container: AppContainer) {
    var currentTab by rememberSaveable { mutableStateOf(WorkPayDestination.TRACKER) }
    val appContext = LocalContext.current.applicationContext
    val lifecycleOwner = LocalLifecycleOwner.current

    val trackerViewModel: TimeTrackerViewModel = viewModel(factory = container.viewModelFactory)
    val scheduleViewModel: ScheduleViewModel = viewModel(factory = container.viewModelFactory)
    val payrollViewModel: PayrollViewModel = viewModel(factory = container.viewModelFactory)
    val jobsViewModel: JobsViewModel = viewModel(factory = container.viewModelFactory)

    val observedTodayFlow = remember { MutableStateFlow(LocalDate.now().toString()) }
    var resumeTick by remember { mutableIntStateOf(0) }
    val resumeTickFlow = remember { MutableStateFlow(0) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START || event == Lifecycle.Event.ON_RESUME) {
                observedTodayFlow.value = SafeguardRules.resolveObservedToday(
                    previousSubscribedDate = observedTodayFlow.value,
                    currentSystemDate = LocalDate.now().toString()
                )
                resumeTick++
                resumeTickFlow.value = resumeTick
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Quan sát đủ khung tuần (T.2..CN) + Ngày mai để đồng bộ Thông báo (Nay và Mai) + Widget Tuần (7 ngày)
    LaunchedEffect(container) {
        observedTodayFlow.flatMapLatest { todayStr ->
            val today = runCatching { LocalDate.parse(todayStr) }.getOrElse { LocalDate.now() }
            val monday = today.minusDays((today.dayOfWeek.value - 1).toLong())
            val sunday = monday.plusDays(6)
            val rangeStart = minOf(monday, today).toString()
            val rangeEnd = maxOf(sunday, today.plusDays(1)).toString()

            combine(
                container.preferencesRepository.lockscreenScheduleEnabledFlow,
                container.preferencesRepository.appearanceConfigFlow,
                container.repository.observeAllJobs(),
                container.repository.observeShiftsInRange(rangeStart, rangeEnd),
                resumeTickFlow
            ) { enabled, appearance, jobs, shifts, _ ->
                LockscreenSyncSnapshot(enabled, todayStr, shifts, jobs.associateBy { it.id }, appearance)
            }
        }.collectLatest { snapshot ->
            val currentSysToday = LocalDate.now().toString()
            if (currentSysToday != snapshot.today) {
                observedTodayFlow.value = currentSysToday
            } else {
                LockscreenScheduleNotifier.renderOrCancel(
                    context = appContext,
                    enabled = snapshot.enabled,
                    todayDate = snapshot.today,
                    shiftsInWindow = snapshot.shifts,
                    jobsById = snapshot.jobsById,
                    appearance = snapshot.appearance
                )
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface,
                tonalElevation = 3.dp
            ) {
                WorkPayDestination.entries.forEach { destination ->
                    NavigationBarItem(
                        selected = currentTab == destination,
                        onClick = { currentTab = destination },
                        icon = {
                            Icon(
                                imageVector = destination.currentIcon(),
                                contentDescription = destination.title
                            )
                        },
                        label = {
                            Text(
                                text = destination.title,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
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
                        onNavigateToSchedule = { currentTab = WorkPayDestination.SCHEDULE },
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
    val appearance: com.workpay.offline.domain.model.AppAppearanceConfig
)
