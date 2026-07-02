package com.example.sable.ui

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.sable.ui.theme.SableTheme

/**
 * The single-activity host. Draws the Compose UI ([SableApp]) inside the warm-neutral [SableTheme]
 * (UX-UI-GUIDE.md §4). Navigation is in-Compose (bottom nav), so there is only one Activity.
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
            SableTheme {
                SableApp()
            }
        }
    }
}
