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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import com.workpay.offline.di.AppContainer
import com.workpay.offline.ui.jobs.JobsScreen
import com.workpay.offline.ui.jobs.JobsViewModel
import com.workpay.offline.ui.schedule.ScheduleScreen
import com.workpay.offline.ui.schedule.ScheduleViewModel
import com.workpay.offline.ui.tracker.TimeTrackerScreen
import com.workpay.offline.ui.tracker.TimeTrackerViewModel

/**
 * Khung điều hướng 4 Tab chính của ứng dụng WorkPay Offline.
 */
@Composable
fun WorkPayApp(container: AppContainer) {
    var currentTab by rememberSaveable { mutableStateOf(WorkPayDestination.TRACKER) }

    val trackerViewModel: TimeTrackerViewModel = viewModel(factory = container.viewModelFactory)
    val scheduleViewModel: ScheduleViewModel = viewModel(factory = container.viewModelFactory)
    val jobsViewModel: JobsViewModel = viewModel(factory = container.viewModelFactory)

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
                WorkPayDestination.JOBS -> {
                    JobsScreen(viewModel = jobsViewModel)
                }
                WorkPayDestination.PAYROLL -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Đang hoàn thiện tab ${currentTab.title}",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                }
            }
        }
    }
}
