package com.hxxp.sable.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.hxxp.sable.R
import com.hxxp.sable.ui.calendar.CalendarScreen
import com.hxxp.sable.ui.home.HomeScreen
import com.hxxp.sable.ui.insights.InsightsPlaceholderScreen
import com.hxxp.sable.ui.settings.SettingsSection

/** The three top-level destinations (UX-UI-GUIDE.md §1: 3–5 equal-importance destinations). */
private enum class Destination(val labelRes: Int, val icon: ImageVector) {
    TODAY(R.string.nav_today, Icons.Filled.Today),
    CALENDAR(R.string.nav_calendar, Icons.Filled.CalendarMonth),
    INSIGHTS(R.string.nav_insights, Icons.Filled.Insights),
}

/**
 * Root of the app UI: a Material 3 bottom-nav shell over the three destinations with a cross-fade
 * between them (UX §1: icons lead directly to destinations; cross-fade, not lateral slide). Back from
 * a non-Home destination returns Home (§1 depth budget). A single [SnackbarHostState] hosts the
 * discreet confirmation messages.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SableApp() {
    var selected by rememberSaveable { mutableStateOf(Destination.TODAY) }
    var inSettings by rememberSaveable { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    // Settings is a full-screen section (UX §1: behind a top-bar icon since there are 3 bottom-nav
    // destinations). It manages its own in-section back stack and exits back to the main app here.
    if (inSettings) {
        SettingsSection(onExit = { inSettings = false })
        return
    }

    // Back from a secondary destination goes Home (enabled only when not already Home).
    BackHandler(enabled = selected != Destination.TODAY) { selected = Destination.TODAY }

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
                Destination.TODAY -> HomeScreen(snackbarHostState = snackbarHostState, modifier = contentModifier)
                Destination.CALENDAR -> CalendarScreen(modifier = contentModifier)
                Destination.INSIGHTS -> InsightsPlaceholderScreen(modifier = contentModifier)
            }
        }
    }
}
