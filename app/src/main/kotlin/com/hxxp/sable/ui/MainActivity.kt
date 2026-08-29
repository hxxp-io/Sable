package com.hxxp.sable.ui

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.hxxp.sable.SableApplication
import com.hxxp.sable.data.crypto.DatabaseKeyUnrecoverableException
import com.hxxp.sable.data.db.DataWipe
import com.hxxp.sable.data.db.entity.DarkModePref
import com.hxxp.sable.ui.recovery.DatabaseRecoveryScreen
import com.hxxp.sable.ui.settings.AppRestart
import com.hxxp.sable.ui.theme.SableTheme
import com.hxxp.sable.ui.theme.isAppInDarkTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The single-activity host. Draws the Compose UI ([SableApp]) inside [SableTheme], whose palette /
 * light-dark / dynamic-color come from the user's persisted appearance settings (UX-UI-GUIDE.md §4) —
 * so changing a theme in Settings re-themes the whole app instantly, INCLUDING the system-bar icon
 * contrast (which follows the app's resolved dark mode, not just the OS setting).
 *
 * STARTUP GATE (Part F.2): the encrypted database is opened BEFORE the app UI is composed, because
 * every screen reads it. If its key material is unrecoverable, [DatabaseKeyManager] fails safe by
 * throwing rather than re-keying over the user's data — previously that surfaced as an unhandled
 * crash on every launch. Now it routes to [DatabaseRecoveryScreen], which is the "honest recovery
 * path" the key manager's KDoc promises.
 *
 * PRIVACY (Part E, MASVS-PLATFORM): FLAG_SECURE is set by default so health data cannot be captured
 * in screenshots, screen recordings, or the recent-apps thumbnail. [JUDGMENT] default-on aligns with
 * the safety-critical audience; a user-facing toggle can relax it in a later phase.
 */
class MainActivity : ComponentActivity() {

    /** What the startup database probe found. Drives which surface is composed. */
    private sealed interface Startup {
        data object Probing : Startup
        data object Ready : Startup
        data object KeyUnrecoverable : Startup
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE,
        )
        setContent {
            val app = application as SableApplication
            var startup by remember { mutableStateOf<Startup>(Startup.Probing) }
            var erasing by remember { mutableStateOf(false) }

            // Opening the encrypted DB is disk I/O (and possibly a migration), so it must not run on
            // the main thread — see SableDatabaseFactory's THREADING note.
            LaunchedEffect(Unit) {
                startup = withContext(Dispatchers.IO) {
                    try {
                        app.database
                        Startup.Ready
                    } catch (_: DatabaseKeyUnrecoverableException) {
                        Startup.KeyUnrecoverable
                    }
                }
            }

            when (startup) {
                // A bare themed surface, not the app: composing SableApp here would immediately start
                // collecting flows off the database we have not finished opening.
                Startup.Probing -> SableTheme { LoadingSurface() }

                Startup.KeyUnrecoverable -> SableTheme {
                    DatabaseRecoveryScreen(
                        erasing = erasing,
                        onEraseAndRestart = {
                            erasing = true
                            // Same primitive as the user-initiated wipe: the data is already
                            // unreadable, so this removes the unusable artifacts and restarts clean.
                            eraseAndRestart(app)
                        },
                    )
                }

                Startup.Ready -> ThemedApp(app)
            }
        }
    }

    /** Wipes the orphaned database and relaunches into a clean first run. */
    private fun eraseAndRestart(app: SableApplication) {
        lifecycleScope.launch {
            withContext(Dispatchers.IO) { DataWipe.wipeEverything(app) }
            AppRestart.restartToFirstRun(app)
        }
    }
}

/** The real app, themed from the user's persisted appearance settings. */
@Composable
private fun ThemedApp(app: SableApplication) {
    // Remember the cold flow so we don't re-subscribe every recomposition.
    val appearanceFlow = remember { app.settingsRepository.observeAppearance() }
    val appearance by appearanceFlow.collectAsStateWithLifecycle(initialValue = null)
    val darkMode = DarkModePref.fromCode(appearance?.darkModeCode)
    val darkTheme = isAppInDarkTheme(darkMode)

    // Keep the status/nav-bar ICONS legible against the APP's resolved theme. enableEdgeToEdge()
    // defaults this to the OS dark mode; here we override it reactively to the app's choice so a
    // Light/Dark theme override never leaves invisible (same-colour) status-bar icons.
    val view = LocalView.current
    val window = (view.context as? android.app.Activity)?.window
    SideEffect {
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !darkTheme
            controller.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    SableTheme(
        themeId = appearance?.themeId,
        darkMode = darkMode,
        dynamicColor = appearance?.dynamicColorEnabled == 1,
    ) {
        SableApp()
    }
}

@Composable
private fun LoadingSurface() {
    Surface(modifier = Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
    }
}
