package com.hxxp.sable.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.DonutLarge
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hxxp.sable.R
import com.hxxp.sable.ui.calendar.CalendarScreen
import com.hxxp.sable.ui.home.CycleScreen
import com.hxxp.sable.ui.home.HomeMessage
import com.hxxp.sable.ui.home.HomeScreen
import com.hxxp.sable.ui.home.HomeViewModel
import com.hxxp.sable.ui.health.TemperatureScreen
import com.hxxp.sable.ui.insights.InsightsScreen
import com.hxxp.sable.ui.settings.SettingsSection
import com.hxxp.sable.ui.weight.WeightScreen

/**
 * The top-level destinations (UX-UI-GUIDE.md §1: 3–5 equal-importance destinations). CYCLE is the
 * leftmost and the launch home — the glanceable cycle graphic; TODAY is the one-tap logging surface.
 */
private enum class Destination(val labelRes: Int, val icon: ImageVector) {
    CYCLE(R.string.nav_cycle, Icons.Filled.DonutLarge),
    TODAY(R.string.nav_today, Icons.Filled.Today),
    CALENDAR(R.string.nav_calendar, Icons.Filled.CalendarMonth),
    INSIGHTS(R.string.nav_insights, Icons.Filled.Insights),
}

/**
 * Root of the app UI: a Material 3 bottom-nav shell over the destinations with a cross-fade between
 * them (UX §1: icons lead directly to destinations; cross-fade, not lateral slide). The app LAUNCHES to
 * CYCLE (the cycle graphic). Back from a non-home destination returns to CYCLE (§1 depth budget). One
 * shared [HomeViewModel] backs both Cycle and Today so their state stays in sync; a single
 * [SnackbarHostState] hosts the discreet confirmation messages from either.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SableApp() {
    var selected by rememberSaveable { mutableStateOf(Destination.CYCLE) }
    var inSettings by rememberSaveable { mutableStateOf(false) }
    var inWeight by rememberSaveable { mutableStateOf(false) }
    var inTemperature by rememberSaveable { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val homeViewModel: HomeViewModel = viewModel(factory = HomeViewModel.Factory)
    val resources = LocalResources.current

    // Confirmation snackbars from the shared Home VM (logging is on Today; the first-run log is on Cycle).
    LaunchedEffect(homeViewModel) {
        homeViewModel.messages.collect { message ->
            snackbarHostState.showSnackbar(resources.getString(message.toStringRes()))
        }
    }

    // Settings is a full-screen section (UX §1: behind a top-bar icon). It manages its own in-section
    // back stack and exits back to the main app here.
    if (inSettings) {
        SettingsSection(onExit = { inSettings = false })
        return
    }

    // Weight is a full-screen section opened from the Today card (Task 5). Same pattern as Settings.
    if (inWeight) {
        WeightScreen(onExit = { inWeight = false })
        return
    }

    // Temperature (BBT) full-screen section, opened from the Today card (Task 6).
    if (inTemperature) {
        TemperatureScreen(onExit = { inTemperature = false })
        return
    }

    // Back from a secondary destination goes to the home (Cycle), enabled only when not already there.
    BackHandler(enabled = selected != Destination.CYCLE) { selected = Destination.CYCLE }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(stringResource(selected.labelRes)) },
                actions = {
                    IconButton(onClick = { inSettings = true }) {
                        Icon(
                            imageVector = Icons.Filled.Settings,
                            contentDescription = stringResource(R.string.settings_open),
                        )
                    }
                },
            )
        },
        bottomBar = {
            NavigationBar {
                Destination.entries.forEach { destination ->
                    val label = stringResource(destination.labelRes)
                    NavigationBarItem(
                        selected = selected == destination,
                        onClick = { selected = destination },
                        icon = { Icon(imageVector = destination.icon, contentDescription = null) },
                        label = { Text(label) },
                    )
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Crossfade(targetState = selected, label = "destination") { destination ->
            val contentModifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
            when (destination) {
                Destination.CYCLE -> CycleScreen(viewModel = homeViewModel, modifier = contentModifier)
                Destination.TODAY -> HomeScreen(
                    viewModel = homeViewModel,
                    onOpenWeight = { inWeight = true },
                    onOpenTemperature = { inTemperature = true },
                    modifier = contentModifier,
                )
                Destination.CALENDAR -> CalendarScreen(modifier = contentModifier)
                Destination.INSIGHTS -> InsightsScreen(modifier = contentModifier)
            }
        }
    }
}

/** Map a one-off Home outcome to its discreet confirmation string. */
private fun HomeMessage.toStringRes(): Int = when (this) {
    HomeMessage.PERIOD_STARTED -> R.string.msg_period_started
    HomeMessage.PERIOD_ALREADY_LOGGED -> R.string.msg_period_already
    HomeMessage.PERIOD_INSIDE_EXISTING -> R.string.msg_period_inside_existing
    HomeMessage.PERIOD_ENDED -> R.string.msg_period_ended
    HomeMessage.PERIOD_REOPENED -> R.string.msg_period_reopened
    HomeMessage.FLOW_SAVED -> R.string.msg_flow_saved
    HomeMessage.FLOW_CLEARED -> R.string.msg_flow_cleared
}
