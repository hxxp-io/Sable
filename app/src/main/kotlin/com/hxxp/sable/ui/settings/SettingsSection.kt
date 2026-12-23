package com.hxxp.sable.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hxxp.sable.R

/** The Settings sub-pages. HOME is the entry list; the rest are the individual pages. */
enum class SettingsRoute { HOME, PROFILE, BIRTH_CONTROL, APPEARANCE, HEALTH_CONNECT, STORAGE, BACKUP, ABOUT, PRIVACY_POLICY }

/**
 * The Settings section, rendered full-screen over the main bottom-nav app. A tiny in-app back stack:
 * a sub-page's Back returns to HOME, and HOME's Back exits Settings ([onExit]) back to the main app.
 * One shared [SettingsViewModel] backs every sub-page.
 */
@Composable
fun SettingsSection(onExit: () -> Unit) {
    var route by rememberSaveable { mutableStateOf(SettingsRoute.HOME) }
    val viewModel: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory)

    // Reached from Profile as well as from the list, so Back has to remember which.
    var birthControlFrom by rememberSaveable { mutableStateOf(SettingsRoute.HOME) }

    BackHandler {
        when (route) {
            SettingsRoute.HOME -> onExit()
            SettingsRoute.BIRTH_CONTROL -> route = birthControlFrom
            else -> route = SettingsRoute.HOME
        }
    }

    Crossfade(targetState = route, label = "settings") { current ->
        when (current) {
            SettingsRoute.HOME -> SettingsHomeScreen(
                onOpen = {
                    birthControlFrom = SettingsRoute.HOME
                    route = it
                },
                onExit = onExit,
            )
            SettingsRoute.PROFILE -> ProfileScreen(
                viewModel = viewModel,
                onBack = { route = SettingsRoute.HOME },
                onOpenBirthControl = {
                    birthControlFrom = SettingsRoute.PROFILE
                    route = SettingsRoute.BIRTH_CONTROL
                },
            )
            SettingsRoute.BIRTH_CONTROL -> BirthControlScreen(viewModel = viewModel, onBack = { route = birthControlFrom })
            SettingsRoute.APPEARANCE -> AppearanceScreen(viewModel = viewModel, onBack = { route = SettingsRoute.HOME })
            SettingsRoute.HEALTH_CONNECT -> com.hxxp.sable.ui.health.HealthConnectScreen(onBack = { route = SettingsRoute.HOME })
            SettingsRoute.STORAGE -> StorageScreen(viewModel = viewModel, onBack = { route = SettingsRoute.HOME })
            SettingsRoute.BACKUP -> BackupScreen(viewModel = viewModel, onBack = { route = SettingsRoute.HOME })
            SettingsRoute.ABOUT -> AboutScreen(
                onBack = { route = SettingsRoute.HOME },
                onOpenPrivacyPolicy = { route = SettingsRoute.PRIVACY_POLICY },
            )
            // Back from the policy returns to ABOUT, not HOME: it is reached FROM About, and
            // dropping the user two levels would lose their place.
            SettingsRoute.PRIVACY_POLICY -> PrivacyPolicyScreen(onBack = { route = SettingsRoute.ABOUT })
        }
    }
}

/**
 * Shared scaffold for a Settings page: a top app bar with a Back arrow + title, and content already
 * inset for the system bars. [content] receives a Modifier pre-padded with the scaffold insets.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScaffold(
    titleRes: Int,
    onBack: () -> Unit,
    content: @Composable (Modifier) -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(titleRes)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        content(Modifier.padding(innerPadding).fillMaxSize())
    }
}
