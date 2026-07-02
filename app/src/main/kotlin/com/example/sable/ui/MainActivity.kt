package com.example.sable.ui

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Placeholder launcher screen for the Phase-1 foundation. The real navigation (bottom nav: Today /
 * Calendar / Insights per UX-UI-GUIDE.md §1) and the warm-neutral Material 3 theme land in later
 * phases. This exists only so the app is a valid, launchable shell over the data layer.
 *
 * PRIVACY (Part E, MASVS-PLATFORM): FLAG_SECURE is set by default so health data cannot be captured
 * in screenshots, screen recordings, or the recent-apps thumbnail. [JUDGMENT] default-on aligns with
 * the safety-critical audience; a user-facing toggle can relax it in a later phase.
 *
 * UX conformance: color comes only from MaterialTheme roles (no raw hex), per UX-UI-GUIDE.md §7.
 */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE,
        )
        setContent { FoundationPlaceholder() }
    }
}

@Composable
private fun FoundationPlaceholder() {
    MaterialTheme {
        Surface(modifier = Modifier.fillMaxSize()) {
            Text(
                text = "Sable",
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier
                    .fillMaxSize()
                    .wrapContentSize(Alignment.Center)
                    .padding(24.dp),
            )
        }
    }
}
