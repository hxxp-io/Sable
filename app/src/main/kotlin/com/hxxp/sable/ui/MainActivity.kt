package com.hxxp.sable.ui

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hxxp.sable.SableApplication
import com.hxxp.sable.data.db.entity.DarkModePref
import com.hxxp.sable.ui.theme.SableTheme

/**
 * The single-activity host. Draws the Compose UI ([SableApp]) inside [SableTheme], whose palette /
 * light-dark / dynamic-color come from the user's persisted appearance settings (UX-UI-GUIDE.md §4) —
 * so changing a theme in Settings re-themes the whole app instantly. Navigation is in-Compose.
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

            SableTheme(
                themeId = appearance?.themeId,
                darkMode = DarkModePref.fromCode(appearance?.darkModeCode),
                dynamicColor = appearance?.dynamicColorEnabled == 1,
            ) {
                SableApp()
            }
        }
    }
}
