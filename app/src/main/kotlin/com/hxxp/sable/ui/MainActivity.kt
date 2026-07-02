package com.hxxp.sable.ui

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hxxp.sable.SableApplication
import com.hxxp.sable.data.db.entity.DarkModePref
import com.hxxp.sable.ui.theme.SableTheme
import com.hxxp.sable.ui.theme.isAppInDarkTheme

/**
 * The single-activity host. Draws the Compose UI ([SableApp]) inside [SableTheme], whose palette /
 * light-dark / dynamic-color come from the user's persisted appearance settings (UX-UI-GUIDE.md §4) —
 * so changing a theme in Settings re-themes the whole app instantly, INCLUDING the system-bar icon
 * contrast (which follows the app's resolved dark mode, not just the OS setting).
 *
 * PRIVACY (Part E, MASVS-PLATFORM): FLAG_SECURE is set by default so health data cannot be captured
 * in screenshots, screen recordings, or the recent-apps thumbnail. [JUDGMENT] default-on aligns with
 * the safety-critical audience; a user-facing toggle can relax it in a later phase.
 */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE,
        )
        setContent {
            val app = application as SableApplication
            // Remember the cold flow so we don't re-subscribe every recomposition.
            val appearanceFlow = remember { app.settingsRepository.observeAppearance() }
            val appearance by appearanceFlow.collectAsStateWithLifecycle(initialValue = null)
            val darkMode = DarkModePref.fromCode(appearance?.darkModeCode)
            val darkTheme = isAppInDarkTheme(darkMode)

            // Keep the status/nav-bar ICONS legible against the APP's resolved theme. enableEdgeToEdge()
            // defaults this to the OS dark mode; here we override it reactively to the app's choice so a
            // Light/Dark theme override never leaves invisible (same-colour) status-bar icons.
            val view = LocalView.current
            SideEffect {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !darkTheme
                controller.isAppearanceLightNavigationBars = !darkTheme
            }

            SableTheme(
                themeId = appearance?.themeId,
                darkMode = darkMode,
                dynamicColor = appearance?.dynamicColorEnabled == 1,
            ) {
                SableApp()
            }
        }
    }
}
